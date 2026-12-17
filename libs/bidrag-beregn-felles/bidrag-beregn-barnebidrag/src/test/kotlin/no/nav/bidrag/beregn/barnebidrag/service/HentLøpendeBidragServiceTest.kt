package no.nav.bidrag.beregn.barnebidrag.service

import com.fasterxml.jackson.databind.node.POJONode
import io.kotest.assertions.assertSoftly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.bidrag.beregn.barnebidrag.felles.FellesTest
import no.nav.bidrag.beregn.barnebidrag.service.external.BeregningBBMConsumer
import no.nav.bidrag.beregn.barnebidrag.service.external.BeregningPersonConsumer
import no.nav.bidrag.beregn.barnebidrag.service.external.BeregningVedtakConsumer
import no.nav.bidrag.beregn.barnebidrag.service.external.VedtakService
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.HentLøpendeBidragService
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragMedBeregning
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragPeriodeMedBeregning
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.filtrerVedtakMotBeregningsperiode
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.tilBeregnGrunnlag
import no.nav.bidrag.beregn.barnebidrag.testdata.hentVedtak3
import no.nav.bidrag.beregn.barnebidrag.testdata.hentVedtak5
import no.nav.bidrag.beregn.barnebidrag.testdata.opprettBeregningResponsBBM
import no.nav.bidrag.beregn.barnebidrag.testdata.opprettBidragBeregningResponsDto
import no.nav.bidrag.beregn.barnebidrag.testdata.opprettFlereVedtakBBMOgBehandlingBarn1
import no.nav.bidrag.beregn.barnebidrag.testdata.opprettFlereVedtakBBMOgBehandlingBarn2
import no.nav.bidrag.beregn.barnebidrag.testdata.opprettFlereVedtakBBMOgBehandlingBarn3
import no.nav.bidrag.beregn.barnebidrag.testdata.opprettGrunnlagobjektForBidragspliktig
import no.nav.bidrag.beregn.barnebidrag.testdata.opprettGrunnlagsobjektForSøknadsbarn
import no.nav.bidrag.beregn.barnebidrag.testdata.opprettLøpendeBidrag
import no.nav.bidrag.beregn.barnebidrag.testdata.opprettLøpendeOppfostringsOgUtlandsBidrag
import no.nav.bidrag.beregn.barnebidrag.testdata.opprettVedtakDtoForLøpendeBidrag
import no.nav.bidrag.beregn.barnebidrag.testdata.opprettVedtakForStønad
import no.nav.bidrag.beregn.barnebidrag.testdata.opprettVedtakForStønadBidragsberegning
import no.nav.bidrag.beregn.barnebidrag.testdata.opprettVedtakOppfostringBarn1
import no.nav.bidrag.beregn.barnebidrag.testdata.opprettVedtakUtlandBarn2
import no.nav.bidrag.beregn.barnebidrag.testdata.personIdentAnnetbarn
import no.nav.bidrag.beregn.barnebidrag.testdata.personIdentAnnetbarn2
import no.nav.bidrag.beregn.barnebidrag.testdata.personIdentBidragsmottaker
import no.nav.bidrag.beregn.barnebidrag.testdata.personIdentBidragsmottaker2
import no.nav.bidrag.beregn.barnebidrag.testdata.personIdentBidragspliktig
import no.nav.bidrag.beregn.barnebidrag.testdata.personIdentSøknadsbarn1
import no.nav.bidrag.beregn.barnebidrag.testdata.personIdentSøknadsbarn2
import no.nav.bidrag.beregn.barnebidrag.testdata.saksnummer
import no.nav.bidrag.beregn.barnebidrag.testdata.saksnummer2
import no.nav.bidrag.beregn.barnebidrag.testdata.saksnummer3
import no.nav.bidrag.beregn.vedtak.Vedtaksfiltrering
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.enums.vedtak.BehandlingsrefKilde
import no.nav.bidrag.domene.enums.vedtak.Beslutningstype
import no.nav.bidrag.domene.enums.vedtak.Innkrevingstype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.Vedtakskilde
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.domene.sak.Stønadsid
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.belopshistorikk.response.BidragPeriode
import no.nav.bidrag.transport.behandling.belopshistorikk.response.LøpendeBidrag
import no.nav.bidrag.transport.behandling.belopshistorikk.response.LøpendeBidragPeriodeResponse
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BeregningGrunnlagV2
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BidragsberegningOrkestratorRequestV2
import no.nav.bidrag.transport.behandling.beregning.felles.BeregningForSøknad
import no.nav.bidrag.transport.behandling.beregning.felles.BidragBeregningResponsDto
import no.nav.bidrag.transport.behandling.beregning.felles.HentBeregningForSøknad
import no.nav.bidrag.transport.behandling.beregning.felles.HentBeregningForSøknaderRequest
import no.nav.bidrag.transport.behandling.beregning.felles.HentBeregningForSøknaderRespons
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.ResultatFraVedtakGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.filtrerOgKonverterBasertPåEgenReferanse
import no.nav.bidrag.transport.behandling.vedtak.request.HentManuelleVedtakRequest
import no.nav.bidrag.transport.behandling.vedtak.response.BehandlingsreferanseDto
import no.nav.bidrag.transport.behandling.vedtak.response.StønadsendringDto
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakDto
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakForStønad
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakPeriodeDto
import no.nav.bidrag.transport.person.PersonStønad
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

internal class HentLøpendeBidragServiceTest : FellesTest() {
    private lateinit var vedtakService: VedtakService
    private lateinit var bbmConsumer: BeregningBBMConsumer
    private lateinit var hentLøpendeBidragService: HentLøpendeBidragService
    private lateinit var personConsumer: BeregningPersonConsumer
    private lateinit var vedtakFilter: Vedtaksfiltrering
    private lateinit var vedtakConsumer: BeregningVedtakConsumer

    @BeforeEach
    fun setup() {
        vedtakService = mockk()
        bbmConsumer = mockk()
        hentLøpendeBidragService = HentLøpendeBidragService(vedtakService, bbmConsumer)
        personConsumer = mockk()
        vedtakFilter = mockk()
        vedtakConsumer = mockk()
        every { personConsumer.hentFødselsdatoForPerson(any()) }.answers {
            LocalDate.now().minusYears(30)
        }
        every { vedtakService.erSammeIdent(any(), any()) } answers {
            firstArg<Personident>() == secondArg<Personident>()
        }
    }

    @Test
    fun `skal bare bruke beregning som dekker vurderingsmåneden for særbidrag`() {
        val måned = YearMonth.of(2024, 7)
        val bidragspliktig = Personident(personIdentBidragspliktig)
        val manueltVedtak = opprettManueltBbmVedtakForBarn1(
            vedtaksid = 1,
            søknadsid = "101",
            vedtakstidspunkt = LocalDateTime.of(2023, 5, 1, 10, 0),
            fom = YearMonth.of(2023, 5),
            beløp = BigDecimal(2500),
        )
        every { vedtakService.hentAlleStønaderForBidragspliktig(any()) } returns LøpendeBidragPeriodeResponse(
            listOf(
                LøpendeBidrag(
                    sak = Saksnummer(saksnummer),
                    type = Stønadstype.BIDRAG,
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    periodeListe = listOf(
                        BidragPeriode(
                            periode = ÅrMånedsperiode(YearMonth.of(2023, 5), null),
                            vedtaksid = 1,
                            løpendeBeløp = BigDecimal(3100),
                        ),
                    ),
                ),
            ),
        )
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns listOf(manueltVedtak)
        mockBeregningerFraBBM(
            listOf(
                BidragBeregningResponsDto.BidragBeregning(
                    periode = ÅrMånedsperiode(YearMonth.of(2023, 5), måned),
                    saksnummer = saksnummer,
                    personidentBarn = Personident(personIdentSøknadsbarn1),
                    datoSøknad = SØKNAD_MOTTATT_DATO,
                    beregnetBeløp = BigDecimal(2500),
                    faktiskBeløp = BigDecimal(2500),
                    beløpSamvær = BigDecimal.ZERO,
                ),
            ),
        )

        val resultat =
            hentLøpendeBidragService.hentLøpendeBidragForPeriode(
                bidragspliktig,
                ÅrMånedsperiode(måned, måned.plusMonths(1)),
            )

        resultat.single().periodeListe.single().beregning.shouldBeNull()
        resultat.single().periodeListe.single().løpendeBeløp shouldBe BigDecimal(3100)

        mockBeregningerFraBBM(
            listOf(
                BidragBeregningResponsDto.BidragBeregning(
                    periode = ÅrMånedsperiode(YearMonth.of(2023, 5), måned),
                    saksnummer = saksnummer,
                    personidentBarn = Personident(personIdentSøknadsbarn1),
                    datoSøknad = SØKNAD_MOTTATT_DATO,
                    beregnetBeløp = BigDecimal(2500),
                    faktiskBeløp = BigDecimal(2500),
                    beløpSamvær = BigDecimal.ZERO,
                ),
                BidragBeregningResponsDto.BidragBeregning(
                    periode = ÅrMånedsperiode(måned, null),
                    saksnummer = saksnummer,
                    personidentBarn = Personident(personIdentSøknadsbarn1),
                    datoSøknad = SØKNAD_MOTTATT_DATO,
                    beregnetBeløp = BigDecimal(2700),
                    faktiskBeløp = BigDecimal(2700),
                    beløpSamvær = BigDecimal.ZERO,
                ),
            ),
        )
        val valgtPeriode =
            hentLøpendeBidragService.hentLøpendeBidragForPeriode(
                bidragspliktig,
                ÅrMånedsperiode(måned, måned.plusMonths(1)),
            ).single().periodeListe.single()

        valgtPeriode.periode shouldBe ÅrMånedsperiode(måned, måned.plusMonths(1))
        valgtPeriode.beregning.shouldNotBeNull()
        valgtPeriode.beregning.beregnetBeløp shouldBe BigDecimal(2700)
        verify(exactly = 2) {
            vedtakService.hentAlleStønaderForBidragspliktig(
                match { it.skyldner == bidragspliktig && it.periode == ÅrMånedsperiode(måned, måned.plusMonths(1)) },
            )
        }
    }

    @Test
    fun `skal bruke lagret ident for direkte oppslag etter identbytte`() {
        val måned = YearMonth.of(2024, 7)
        val tidligereBpIdent = Personident("01010012345")
        val gjeldendeBpIdent = Personident(personIdentBidragspliktig)
        val manueltVedtak =
            opprettManueltBehandlingVedtakForBarn1(
                vedtaksid = 3,
                vedtakstidspunkt = LocalDateTime.of(2023, 6, 1, 10, 0),
                fom = YearMonth.of(2023, 7),
                til = måned.plusMonths(1),
                beløp = BigDecimal(2500),
            ).copy(
                stønadsendring =
                opprettManueltBehandlingVedtakForBarn1(
                    vedtaksid = 3,
                    vedtakstidspunkt = LocalDateTime.of(2023, 6, 1, 10, 0),
                    fom = YearMonth.of(2023, 7),
                    til = måned.plusMonths(1),
                    beløp = BigDecimal(2500),
                ).stønadsendring.copy(skyldner = tidligereBpIdent),
            )

        every { vedtakService.hentAlleStønaderForBidragspliktig(any()) } returns LøpendeBidragPeriodeResponse(
            listOf(
                LøpendeBidrag(
                    sak = Saksnummer(saksnummer),
                    type = Stønadstype.BIDRAG,
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    periodeListe =
                    listOf(
                        BidragPeriode(
                            periode = ÅrMånedsperiode(måned, måned.plusMonths(1)),
                            vedtaksid = 3,
                            løpendeBeløp = BigDecimal(2500),
                        ),
                    ),
                ),
            ),
        )
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns listOf(manueltVedtak)
        every { vedtakService.erSammeIdent(any(), any()) } answers {
            val lagretIdent = firstArg<Personident>()
            val søktIdent = secondArg<Personident>()
            lagretIdent == søktIdent ||
                (lagretIdent == tidligereBpIdent && søktIdent == gjeldendeBpIdent)
        }
        every { vedtakService.hentVedtak(vedtaksId = 3) } returns
            hentVedtak3().copy(
                vedtaksid = 3,
                stønadsendringListe =
                hentVedtak3().stønadsendringListe.map {
                    it.copy(skyldner = tidligereBpIdent)
                },
            )

        val periode =
            hentLøpendeBidragService.hentLøpendeBidragForPeriode(
                gjeldendeBpIdent,
                ÅrMånedsperiode(måned, måned.plusMonths(1)),
            ).single().periodeListe.single()

        periode.beregning.shouldNotBeNull()
        periode.beregning.vedtaksid shouldBe 3
        periode.beregning.beregnetBeløp shouldBe BigDecimal(32450)
        periode.beregning.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_0
    }

    @Test
    fun `skal finne grunnlagsvedtak bak indeksregulering for særbidrag`() {
        val måned = YearMonth.of(2024, 7)
        val bp = Personident(personIdentBidragspliktig)
        val opprinneligVedtak = opprettManueltBehandlingVedtakForBarn1(
            vedtaksid = 3,
            vedtakstidspunkt = LocalDateTime.of(2023, 6, 1, 10, 0),
            fom = YearMonth.of(2023, 7),
            til = måned.plusMonths(1),
            beløp = BigDecimal(32450),
        )
        val klage = opprettManueltBehandlingVedtakForBarn1(
            vedtaksid = 60,
            vedtakstidspunkt = LocalDateTime.of(2024, 8, 1, 10, 0),
            fom = måned,
            beløp = BigDecimal(33500),
            type = Vedtakstype.KLAGE,
        )
        val referanse = "resultat_fra_vedtak_10"
        val klageDto = opprettAutomatiskVedtakDto(
            vedtaksid = 60,
            type = Vedtakstype.KLAGE,
            kilde = Vedtakskilde.MANUELT,
            kildeapplikasjon = "bidrag-behandling",
            vedtakstidspunkt = LocalDateTime.of(2024, 8, 1, 10, 0),
            fom = måned,
            beløp = BigDecimal(33500),
            grunnlagListe = listOf(
                GrunnlagDto(
                    referanse = referanse,
                    type = Grunnlagstype.RESULTAT_FRA_VEDTAK,
                    innhold = POJONode(ResultatFraVedtakGrunnlag(vedtaksid = 10, vedtakstype = Vedtakstype.INDEKSREGULERING)),
                ),
            ),
            periodeGrunnlagReferanser = listOf(referanse),
        )
        val indeksregulering = opprettAutomatiskVedtakDto(
            vedtaksid = 10,
            type = Vedtakstype.INDEKSREGULERING,
            vedtakstidspunkt = LocalDateTime.of(2024, 7, 1, 8, 0),
            fom = måned,
            beløp = BigDecimal(33500),
        )
        every { vedtakService.hentAlleStønaderForBidragspliktig(any()) } returns LøpendeBidragPeriodeResponse(
            listOf(
                LøpendeBidrag(
                    sak = Saksnummer(saksnummer),
                    type = Stønadstype.BIDRAG,
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    periodeListe = listOf(BidragPeriode(ÅrMånedsperiode(måned, null), 60, BigDecimal(33500))),
                ),
            ),
        )
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns listOf(opprinneligVedtak, klage)
        every { vedtakService.hentVedtak(vedtaksId = 60) } returns klageDto
        every { vedtakService.hentVedtak(vedtaksId = 10) } returns indeksregulering
        every { vedtakService.hentVedtak(vedtaksId = 3) } returns hentVedtak3().copy(vedtaksid = 3)

        val periode =
            hentLøpendeBidragService.hentLøpendeBidragForPeriode(
                bp,
                ÅrMånedsperiode(måned, måned.plusMonths(1)),
            ).single().periodeListe.single()

        periode.løpendeBeløp shouldBe BigDecimal(33500)
        periode.beregning.shouldNotBeNull()
        periode.beregning.vedtaksid shouldBe 3
        periode.beregning.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_0
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal hente løpende bidrag for behandling uten manuelle vedtak`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 1), YearMonth.of(2024, 12))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)

        val bidragPeriode = BidragPeriode(
            periode = ÅrMånedsperiode(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 12, 1)),
            løpendeBeløp = BigDecimal.valueOf(5000),
            valutakode = "NOK",
        )

        val løpendeBidrag = LøpendeBidrag(
            sak = Saksnummer(saksnummer),
            type = Stønadstype.BIDRAG,
            kravhaver = Personident(personIdentSøknadsbarn1),
            mottaker = Personident(personIdentBidragsmottaker),
            periodeListe = listOf(bidragPeriode),
        )

        every {
            vedtakService.hentAlleStønaderForBidragspliktig(any())
        } returns LøpendeBidragPeriodeResponse(listOf(løpendeBidrag))

        every {
            vedtakService.finnAlleManuelleVedtakForBp(any())
        } returns emptyList()

        val søknadsbarn1Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn1Referanse,
                periode = ÅrMånedsperiode("2024-07", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-07", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-07"),
                opphørsdato = YearMonth.parse("2024-12"),
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(
                mapOf(
                    Personident(personIdentSøknadsbarn1) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1",
                ),
            ) + opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            bidragberegningOrkestratorRequestV2,
        )

        assertAll(
            { assertThat(resultat).isNotNull() },
            { assertThat(resultat).hasSize(1) },
            { assertThat(resultat[0].sak).isEqualTo(Saksnummer(saksnummer)) },
            { assertThat(resultat.beregninger()).isEmpty() },
        )

        verify { vedtakService.hentAlleStønaderForBidragspliktig(any()) }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal hente løpende bidrag med manuelle vedtak fra BBM`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)

        val bidragPeriode = BidragPeriode(
            periode = ÅrMånedsperiode(LocalDate.of(2024, 7, 1), LocalDate.of(2024, 12, 1)),
            vedtaksid = 1,
            løpendeBeløp = BigDecimal.valueOf(5160),
            valutakode = "NOK",
        )

        val løpendeBidrag = LøpendeBidrag(
            sak = Saksnummer(saksnummer),
            type = Stønadstype.BIDRAG,
            kravhaver = Personident(personIdentSøknadsbarn1),
            mottaker = Personident(personIdentBidragsmottaker),
            periodeListe = listOf(bidragPeriode),
        )

        val vedtakForStønad = opprettVedtakForStønad(
            kravhaver = personIdentSøknadsbarn1,
            stønadstype = Stønadstype.BIDRAG,
        )

        val beregningRespons = opprettBidragBeregningResponsDto(
            kravhaver = personIdentSøknadsbarn1,
            sak = saksnummer,
            beregnetBeløp = BigDecimal.valueOf(5160),
            faktiskBeløp = BigDecimal.valueOf(4500),
        )

        every {
            vedtakService.hentAlleStønaderForBidragspliktig(any())
        } returns LøpendeBidragPeriodeResponse(listOf(løpendeBidrag))

        every {
            vedtakService.finnAlleManuelleVedtakForBp(any())
        } returns listOf(vedtakForStønad)

        mockBeregningerFraBBM(beregningRespons)

        val søknadsbarn1Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn1Referanse,
                periode = ÅrMånedsperiode("2024-09", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-09", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-09"),
                opphørsdato = null,
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(
                mapOf(
                    Personident(personIdentSøknadsbarn1) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1",
                ),
            ) + opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            bidragberegningOrkestratorRequestV2,
        )

        assertAll(
            { assertThat(resultat).isNotNull() },
            { assertThat(resultat).hasSize(1) },
            { assertThat(resultat.beregninger()).hasSize(1) },
            { assertThat(resultat.beregninger()[0].beregnetBeløp).isEqualTo(BigDecimal.valueOf(5160)) },
        )

        verify { bbmConsumer.hentBeregningForSøknader(any()) }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal hente løpende bidrag med manuelle vedtak fra bidrag-vedtak`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 5), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val beregnetBeløp = BigDecimal.valueOf(5160)
        val resultatBeløp = BigDecimal.valueOf(5000)
        val bruttoBidragEtterBarnetilleggBM = BigDecimal.valueOf(2000)
        val bruttoBidragEtterBarnetilleggBP = BigDecimal.valueOf(1000)

        val løpendeBidrag = LøpendeBidrag(
            sak = Saksnummer(saksnummer),
            type = Stønadstype.BIDRAG,
            kravhaver = Personident(personIdentSøknadsbarn1),
            mottaker = Personident(personIdentBidragsmottaker),
            periodeListe = listOf(
                BidragPeriode(
                    periode = ÅrMånedsperiode(LocalDate.of(2024, 5, 1), null),
                    vedtaksid = 1,
                    løpendeBeløp = beregnetBeløp,
                    valutakode = "NOK",
                ),
            ),
        )

        val vedtakForStønad = opprettVedtakForStønadBidragsberegning(
            skyldner = personIdentBidragspliktig,
            kravhaver = personIdentSøknadsbarn1,
            mottaker = personIdentBidragsmottaker,
            sak = saksnummer,
            beregnetBeløp = beregnetBeløp,
        )

        val vedtakDto = opprettVedtakDtoForLøpendeBidrag(
            skyldner = personIdentBidragspliktig,
            kravhaver = personIdentSøknadsbarn1,
            mottaker = personIdentBidragsmottaker,
            sak = saksnummer,
            beregnetBeløp = beregnetBeløp,
            resultatBeløp = resultatBeløp,
        )

        every {
            vedtakService.hentAlleStønaderForBidragspliktig(any())
        } returns LøpendeBidragPeriodeResponse(listOf(løpendeBidrag))

        every {
            vedtakService.finnAlleManuelleVedtakForBp(any())
        } returns listOf(vedtakForStønad)

        every {
            vedtakService.hentVedtak(vedtakForStønad.vedtaksid)
        } returns vedtakDto

        val søknadsbarn1Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn1Referanse,
                periode = ÅrMånedsperiode("2024-07", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-07", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-07"),
                opphørsdato = YearMonth.parse("2024-12"),
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(
                mapOf(
                    Personident(personIdentSøknadsbarn1) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1",
                ),
            ) + opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            bidragberegningOrkestratorRequestV2,
        )

        assertAll(
            { assertThat(resultat).isNotNull() },
            { assertThat(resultat).hasSize(1) },
            { assertThat(resultat.beregninger()).hasSize(1) },
            { assertThat(resultat.beregninger()[0].beregnetBeløp).isEqualTo(beregnetBeløp) },
            { assertThat(resultat.beregninger()[0].faktiskBeløp).isEqualTo(resultatBeløp) },
            { assertThat(resultat.beregninger()[0].samværsklasse).isEqualTo(Samværsklasse.SAMVÆRSKLASSE_0) },
            { assertThat(resultat.beregninger()[0].bruttoBidragEtterBarnetilleggBM).isEqualTo(bruttoBidragEtterBarnetilleggBM) },
            { assertThat(resultat.beregninger()[0].bruttoBidragEtterBarnetilleggBP).isEqualTo(bruttoBidragEtterBarnetilleggBP) },
            { assertThat(resultat.beregninger()[0].erVedtakKildeBBM).isFalse },
        )

        verify { vedtakService.hentVedtak(vedtakForStønad.vedtaksid) }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal filtrere bort perioder utenfor beregningsperioden`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 6), YearMonth.of(2024, 12))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)

        val løpendeBidrag = LøpendeBidrag(
            sak = Saksnummer(saksnummer),
            type = Stønadstype.BIDRAG,
            kravhaver = Personident(personIdentSøknadsbarn1),
            mottaker = Personident(personIdentBidragsmottaker),
            periodeListe = listOf(
                BidragPeriode(
                    periode = ÅrMånedsperiode(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 5, 1)),
                    løpendeBeløp = BigDecimal.valueOf(3000),
                    valutakode = "NOK",
                ),
                BidragPeriode(
                    periode = ÅrMånedsperiode(LocalDate.of(2024, 6, 1), LocalDate.of(2024, 12, 1)),
                    løpendeBeløp = BigDecimal.valueOf(5000),
                    valutakode = "NOK",
                ),
                BidragPeriode(
                    periode = ÅrMånedsperiode(LocalDate.of(2025, 1, 1), null),
                    løpendeBeløp = BigDecimal.valueOf(6000),
                    valutakode = "NOK",
                ),
            ),
        )

        every {
            vedtakService.hentAlleStønaderForBidragspliktig(any())
        } returns LøpendeBidragPeriodeResponse(listOf(løpendeBidrag))

        every {
            vedtakService.finnAlleManuelleVedtakForBp(any())
        } returns emptyList()

        val søknadsbarn1Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn1Referanse,
                periode = ÅrMånedsperiode("2024-07", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-07", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-07"),
                opphørsdato = YearMonth.parse("2024-12"),
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(
                mapOf(
                    Personident(personIdentSøknadsbarn1) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1",
                ),
            ) + opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            bidragberegningOrkestratorRequestV2,
        )

        assertAll(
            { assertThat(resultat).isNotNull() },
            { assertThat(resultat).hasSize(1) },
            { assertThat(resultat[0].periodeListe).hasSize(1) },
            { assertThat(resultat[0].periodeListe[0].periode.fom).isEqualTo(YearMonth.of(2024, 6)) },
        )
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal returnere tom liste når ingen stønader finnes`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 1), YearMonth.of(2024, 12))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)

        every {
            vedtakService.hentAlleStønaderForBidragspliktig(any())
        } returns LøpendeBidragPeriodeResponse(emptyList())

        val søknadsbarn1Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn1Referanse,
                periode = ÅrMånedsperiode("2024-07", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-07", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-07"),
                opphørsdato = YearMonth.parse("2024-12"),
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(
                mapOf(
                    Personident(personIdentSøknadsbarn1) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1",
                ),
            ) + opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            bidragberegningOrkestratorRequestV2,
        )

        assertAll(
            { assertThat(resultat).isNotNull() },
            { assertThat(resultat).isEmpty() },
            { assertThat(resultat.beregninger()).isEmpty() },
        )
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `filtrerVedtakMotBeregningsperiode skal returnere vedtak som dekker starten av beregningsperioden`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 6))
        val stønadOgVedtakListe: Map<Stønadsid, List<VedtakForStønad>> = mapOf(
            Stønadsid(
                type = Stønadstype.BIDRAG,
                kravhaver = Personident(personIdentSøknadsbarn1),
                skyldner = Personident(personIdentBidragspliktig),
                sak = Saksnummer(saksnummer),
            ) to listOf(
                opprettVedtakForStønadBidragsberegning(
                    skyldner = personIdentBidragspliktig,
                    kravhaver = personIdentSøknadsbarn1,
                    mottaker = personIdentBidragsmottaker,
                    sak = saksnummer,
                    beregnetBeløp = BigDecimal.valueOf(5000),
                ),
            ),
        )

        val resultat = stønadOgVedtakListe.filtrerVedtakMotBeregningsperiode(beregningsperiode)

        assertAll(
            { assertThat(resultat).hasSize(1) },
            { assertThat(resultat[0].stønadsendring.periodeListe[0].periode.fom).isEqualTo(YearMonth.of(2024, 7)) },
        )
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal håndtere flere kravhavere`() {
        val bpReferanse = "person_PERSON_BIDRAGSPLIKTIG_12345"
        val bMIdent1 = Personident(personIdentBidragsmottaker)
        val bMIdent2 = Personident(personIdentBidragsmottaker2)
        val søknadsbarn1Ident = Personident(personIdentSøknadsbarn1)
        val søknadsbarn2Ident = Personident(personIdentSøknadsbarn2)
        val annetBarnIdent = Personident(personIdentAnnetbarn)
        val søknadsbarnIdentMap = mapOf(
            søknadsbarn1Ident to "person_PERSON_SØKNADSBARN_${søknadsbarn1Ident.verdi}",
            søknadsbarn2Ident to "person_PERSON_SØKNADSBARN_${søknadsbarn2Ident.verdi}",
        )
        val søknadsbarnListe = listOf(
            PersonStønad(
                ident = søknadsbarn1Ident.verdi,
                stønadstype = Stønadstype.BIDRAG,
            ),
            PersonStønad(
                ident = søknadsbarn2Ident.verdi,
                stønadstype = Stønadstype.BIDRAG,
            ),
        )
        val løpendeBarnFødselsdatoMap = mapOf(
            søknadsbarn1Ident to LocalDate.now().minusYears(10),
            søknadsbarn2Ident to LocalDate.now().minusYears(8),
            annetBarnIdent to LocalDate.now().minusYears(12),
        )
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 6), YearMonth.of(2024, 12))

        val løpendeBidragListe = listOf(
            LøpendeBidrag(
                sak = Saksnummer(saksnummer),
                type = Stønadstype.BIDRAG,
                kravhaver = søknadsbarn1Ident,
                mottaker = bMIdent1,
                periodeListe = listOf(
                    BidragPeriode(
                        periode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2024, 12)),
                        løpendeBeløp = BigDecimal.valueOf(5000),
                        valutakode = "NOK",
                    ),
                ),
            ),
            LøpendeBidrag(
                sak = Saksnummer(saksnummer),
                type = Stønadstype.BIDRAG,
                kravhaver = søknadsbarn2Ident,
                mottaker = bMIdent1,
                periodeListe = listOf(
                    BidragPeriode(
                        periode = ÅrMånedsperiode(YearMonth.of(2024, 6), YearMonth.of(2024, 12)),
                        løpendeBeløp = BigDecimal.valueOf(3000),
                        valutakode = "NOK",
                    ),
                ),
            ),
            LøpendeBidrag(
                sak = Saksnummer(saksnummer2),
                type = Stønadstype.BIDRAG18AAR,
                kravhaver = annetBarnIdent,
                mottaker = bMIdent2,
                periodeListe = listOf(
                    BidragPeriode(
                        periode = ÅrMånedsperiode(YearMonth.of(2024, 8), YearMonth.of(2024, 10)),
                        løpendeBeløp = BigDecimal.valueOf(1700),
                        valutakode = "NOK",
                    ),
                ),
            ),
        )

        val beregninger = listOf(
            BidragBeregningResponsDto.BidragBeregning(
                periode = ÅrMånedsperiode(YearMonth.of(2024, 7), null),
                saksnummer = saksnummer,
                personidentBarn = søknadsbarn1Ident,
                datoSøknad = LocalDate.now(),
                beregnetBeløp = BigDecimal.valueOf(5160),
                faktiskBeløp = BigDecimal.valueOf(5000),
                beløpSamvær = BigDecimal.ZERO,
                stønadstype = Stønadstype.BIDRAG,
                samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
            ),
            BidragBeregningResponsDto.BidragBeregning(
                periode = ÅrMånedsperiode(YearMonth.of(2024, 6), null),
                saksnummer = saksnummer,
                personidentBarn = søknadsbarn2Ident,
                datoSøknad = LocalDate.now(),
                beregnetBeløp = BigDecimal.valueOf(3200),
                faktiskBeløp = BigDecimal.valueOf(3000),
                beløpSamvær = BigDecimal.ZERO,
                stønadstype = Stønadstype.BIDRAG,
                samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0,
            ),
            BidragBeregningResponsDto.BidragBeregning(
                periode = ÅrMånedsperiode(YearMonth.of(2024, 8), null),
                saksnummer = saksnummer2,
                personidentBarn = annetBarnIdent,
                datoSøknad = LocalDate.now(),
                beregnetBeløp = BigDecimal.valueOf(1500),
                faktiskBeløp = BigDecimal.valueOf(1600),
                beløpSamvær = BigDecimal.valueOf(1000),
                stønadstype = Stønadstype.BIDRAG18AAR,
                samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
            ),
        )

        val løpendeBidragMedBeregningListe = løpendeBidragListe.map { løpendeBidrag ->
            LøpendeBidragMedBeregning(
                sak = løpendeBidrag.sak,
                type = løpendeBidrag.type,
                kravhaver = løpendeBidrag.kravhaver,
                mottaker = løpendeBidrag.mottaker,
                periodeListe = løpendeBidrag.periodeListe.map { periode ->
                    LøpendeBidragPeriodeMedBeregning(
                        periode = periode.periode,
                        løpendeBeløp = periode.løpendeBeløp,
                        valutakode = periode.valutakode,
                        beregning = beregninger.first { it.personidentBarn == løpendeBidrag.kravhaver },
                        periodeVedtaksid = periode.vedtaksid,
                    )
                },
            )
        }

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarnIdentMap[søknadsbarn1Ident]!!,
                periode = ÅrMånedsperiode("2024-06", "2024-12"),
                beregningsperiode = ÅrMånedsperiode("2024-06", "2024-12"),
                virkningstidspunkt = YearMonth.parse("2024-06"),
                opphørsdato = null,
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarnIdentMap[søknadsbarn2Ident]!!,
                periode = ÅrMånedsperiode("2024-06", "2024-12"),
                beregningsperiode = ÅrMånedsperiode("2024-06", "2024-12"),
                virkningstidspunkt = YearMonth.parse("2024-06"),
                opphørsdato = null,
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(søknadsbarnIdentMap) +
                opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),

        )

        val resultat = løpendeBidragMedBeregningListe.tilBeregnGrunnlag(
            bpReferanse = bpReferanse,
            søknadsbarnListe = søknadsbarnListe,
            løpendeBarnFødselsdatoMap = løpendeBarnFødselsdatoMap,
            personConsumer = personConsumer,
            request = bidragberegningOrkestratorRequestV2,
            utlandssakerListe = emptyList(),
        )

        assertSoftly {
            resultat shouldHaveSize 1
            resultat[0].stønadstype shouldBe Stønadstype.BIDRAG18AAR
            resultat[0].grunnlagListe shouldHaveSize 3
        }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal hente beregning fra BBM når vedtak er fattet i Bisys`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)

        val løpendeBidrag = LøpendeBidrag(
            sak = Saksnummer(saksnummer),
            type = Stønadstype.BIDRAG,
            kravhaver = Personident(personIdentSøknadsbarn1),
            mottaker = Personident(personIdentBidragsmottaker),
            periodeListe = listOf(
                BidragPeriode(
                    periode = ÅrMånedsperiode(LocalDate.of(2024, 7, 1), null),
                    vedtaksid = 1,
                    løpendeBeløp = BigDecimal.valueOf(5000),
                    valutakode = "NOK",
                ),
            ),
        )

        val vedtakForStønad = opprettVedtakForStønad(
            kravhaver = personIdentSøknadsbarn1,
            stønadstype = Stønadstype.BIDRAG,
        )

        val beregningRespons = opprettBidragBeregningResponsDto(
            kravhaver = personIdentSøknadsbarn1,
            sak = saksnummer,
            beregnetBeløp = BigDecimal.valueOf(5000),
            faktiskBeløp = BigDecimal.valueOf(4500),
        )

        every {
            vedtakService.hentAlleStønaderForBidragspliktig(any())
        } returns LøpendeBidragPeriodeResponse(listOf(løpendeBidrag))

        every {
            vedtakService.finnAlleManuelleVedtakForBp(any())
        } returns listOf(vedtakForStønad)

        mockBeregningerFraBBM(beregningRespons)

        val søknadsbarn1Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn1Referanse,
                periode = ÅrMånedsperiode("2024-09", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-09", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-09"),
                opphørsdato = null,
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(
                mapOf(
                    Personident(personIdentSøknadsbarn1) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1",
                ),
            ) + opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            bidragberegningOrkestratorRequestV2,
        )

        assertAll(
            { assertThat(resultat.beregninger()).hasSize(1) },
            { assertThat(resultat.beregninger()[0].beregnetBeløp).isEqualTo(BigDecimal.valueOf(5000)) },
            { assertThat(resultat.beregninger()[0].faktiskBeløp).isEqualTo(BigDecimal.valueOf(4500)) },
            { assertThat(resultat.beregninger()[0].beløpSamvær).isEqualTo(BigDecimal.ZERO) },
            { assertThat(resultat.beregninger()[0].samværsklasse).isEqualTo(Samværsklasse.SAMVÆRSKLASSE_0) },
        )

        verify(exactly = 1) { bbmConsumer.hentBeregningForSøknader(any()) }
        verify(exactly = 0) { vedtakService.hentVedtak(any()) }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal hente beregning fra bidrag-vedtak når vedtak har behandlingsreferanse`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val beregnetBeløp = BigDecimal.valueOf(5160)
        val resultatBeløp = BigDecimal.valueOf(5000)

        val løpendeBidrag = LøpendeBidrag(
            sak = Saksnummer(saksnummer),
            type = Stønadstype.BIDRAG,
            kravhaver = Personident(personIdentSøknadsbarn1),
            mottaker = Personident(personIdentBidragsmottaker),
            periodeListe = listOf(
                BidragPeriode(
                    periode = ÅrMånedsperiode(LocalDate.of(2024, 7, 1), null),
                    vedtaksid = 1,
                    løpendeBeløp = beregnetBeløp,
                    valutakode = "NOK",
                ),
            ),
        )

        val vedtakForStønad = opprettVedtakForStønadBidragsberegning(
            skyldner = personIdentBidragspliktig,
            kravhaver = personIdentSøknadsbarn1,
            mottaker = personIdentBidragsmottaker,
            sak = saksnummer,
            beregnetBeløp = beregnetBeløp,
        )

        val vedtakDto = opprettVedtakDtoForLøpendeBidrag(
            skyldner = personIdentBidragspliktig,
            kravhaver = personIdentSøknadsbarn1,
            mottaker = personIdentBidragsmottaker,
            sak = saksnummer,
            beregnetBeløp = beregnetBeløp,
            resultatBeløp = resultatBeløp,
        )

        every {
            vedtakService.hentAlleStønaderForBidragspliktig(any())
        } returns LøpendeBidragPeriodeResponse(listOf(løpendeBidrag))

        every {
            vedtakService.finnAlleManuelleVedtakForBp(any())
        } returns listOf(vedtakForStønad)

        every {
            vedtakService.hentVedtak(vedtakForStønad.vedtaksid)
        } returns vedtakDto

        val søknadsbarn1Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn1Referanse,
                periode = ÅrMånedsperiode("2024-09", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-09", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-09"),
                opphørsdato = null,
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(
                mapOf(
                    Personident(personIdentSøknadsbarn1) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1",
                ),
            ) + opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            bidragberegningOrkestratorRequestV2,
        )

        assertAll(
            { assertThat(resultat.beregninger()).hasSize(1) },
            { assertThat(resultat.beregninger()[0].beregnetBeløp).isEqualTo(beregnetBeløp) },
            { assertThat(resultat.beregninger()[0].faktiskBeløp).isEqualTo(resultatBeløp) },
        )

        verify(exactly = 2) { vedtakService.hentVedtak(vedtakForStønad.vedtaksid) }
        verify(exactly = 0) { bbmConsumer.hentBeregningForSøknader(any()) }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal returnere tom beregningsliste når ingen manuelle vedtak finnes`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 1), YearMonth.of(2024, 12))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)

        val løpendeBidrag = LøpendeBidrag(
            sak = Saksnummer(saksnummer),
            type = Stønadstype.BIDRAG,
            kravhaver = Personident(personIdentSøknadsbarn1),
            mottaker = Personident(personIdentBidragsmottaker),
            periodeListe = listOf(
                BidragPeriode(
                    periode = ÅrMånedsperiode(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 12, 1)),
                    løpendeBeløp = BigDecimal.valueOf(5000),
                    valutakode = "NOK",
                ),
            ),
        )

        every {
            vedtakService.hentAlleStønaderForBidragspliktig(any())
        } returns LøpendeBidragPeriodeResponse(listOf(løpendeBidrag))

        every {
            vedtakService.finnAlleManuelleVedtakForBp(any())
        } returns emptyList()

        val søknadsbarn1Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn1Referanse,
                periode = ÅrMånedsperiode("2024-07", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-07", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-07"),
                opphørsdato = YearMonth.parse("2024-12"),
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(
                mapOf(
                    Personident(personIdentSøknadsbarn1) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1",
                ),
            ) + opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            bidragberegningOrkestratorRequestV2,
        )

        assertAll(
            { assertThat(resultat.beregninger()).isEmpty() },
        )

        verify(exactly = 0) { bbmConsumer.hentBeregningForSøknader(any()) }
        verify(exactly = 0) { vedtakService.hentVedtak(any()) }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal returnere tom beregningsliste når vedtak ikke finnes i bidrag-vedtak`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)

        val løpendeBidrag = LøpendeBidrag(
            sak = Saksnummer(saksnummer),
            type = Stønadstype.BIDRAG,
            kravhaver = Personident(personIdentSøknadsbarn1),
            mottaker = Personident(personIdentBidragsmottaker),
            periodeListe = listOf(
                BidragPeriode(
                    periode = ÅrMånedsperiode(LocalDate.of(2024, 7, 1), null),
                    vedtaksid = 1,
                    løpendeBeløp = BigDecimal.valueOf(5000),
                    valutakode = "NOK",
                ),
            ),
        )

        val vedtakForStønad = opprettVedtakForStønadBidragsberegning(
            skyldner = personIdentBidragspliktig,
            kravhaver = personIdentSøknadsbarn1,
            mottaker = personIdentBidragsmottaker,
            sak = saksnummer,
            beregnetBeløp = BigDecimal.valueOf(5000),
        )

        every {
            vedtakService.hentAlleStønaderForBidragspliktig(any())
        } returns LøpendeBidragPeriodeResponse(listOf(løpendeBidrag))

        every {
            vedtakService.finnAlleManuelleVedtakForBp(any())
        } returns listOf(vedtakForStønad)

        every {
            vedtakService.hentVedtak(vedtakForStønad.vedtaksid)
        } returns null

        val søknadsbarn1Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn1Referanse,
                periode = ÅrMånedsperiode("2024-07", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-07", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-07"),
                opphørsdato = YearMonth.parse("2024-12"),
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(
                mapOf(
                    Personident(personIdentSøknadsbarn1) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1",
                ),
            ) + opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            bidragberegningOrkestratorRequestV2,
        )

        assertAll(
            { assertThat(resultat.beregninger()).isEmpty() },
        )
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal slå sammen beregninger fra BBM og bidrag-vedtak`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)

        val løpendeBidragListe = listOf(
            LøpendeBidrag(
                sak = Saksnummer(saksnummer),
                type = Stønadstype.BIDRAG,
                kravhaver = Personident(personIdentSøknadsbarn1),
                mottaker = Personident(personIdentBidragsmottaker),
                periodeListe = listOf(
                    BidragPeriode(
                        periode = ÅrMånedsperiode(LocalDate.of(2024, 7, 1), null),
                        vedtaksid = 1,
                        løpendeBeløp = BigDecimal.valueOf(5000),
                        valutakode = "NOK",
                    ),
                ),
            ),
            LøpendeBidrag(
                sak = Saksnummer(saksnummer),
                type = Stønadstype.BIDRAG,
                kravhaver = Personident(personIdentSøknadsbarn2),
                mottaker = Personident(personIdentBidragsmottaker),
                periodeListe = listOf(
                    BidragPeriode(
                        periode = ÅrMånedsperiode(LocalDate.of(2024, 7, 1), null),
                        vedtaksid = 1,
                        løpendeBeløp = BigDecimal.valueOf(3000),
                        valutakode = "NOK",
                    ),
                ),
            ),
        )

        val vedtakForStønadFraBBM = opprettVedtakForStønad(
            kravhaver = personIdentSøknadsbarn1,
            stønadstype = Stønadstype.BIDRAG,
        )

        val vedtakForStønadFraBidragVedtak = opprettVedtakForStønadBidragsberegning(
            skyldner = personIdentBidragspliktig,
            kravhaver = personIdentSøknadsbarn2,
            mottaker = personIdentBidragsmottaker,
            sak = saksnummer,
            beregnetBeløp = BigDecimal.valueOf(3000),
        ).copy(vedtaksid = 1)

        val vedtakDto = opprettVedtakDtoForLøpendeBidrag(
            skyldner = personIdentBidragspliktig,
            kravhaver = personIdentSøknadsbarn2,
            mottaker = personIdentBidragsmottaker,
            sak = saksnummer,
            beregnetBeløp = BigDecimal.valueOf(3200),
            resultatBeløp = BigDecimal.valueOf(3000),
        )

        val beregningResponsFraBBM = opprettBidragBeregningResponsDto(
            kravhaver = personIdentSøknadsbarn1,
            sak = saksnummer,
            beregnetBeløp = BigDecimal.valueOf(5000),
            faktiskBeløp = BigDecimal.valueOf(4500),
        )

        every {
            vedtakService.hentAlleStønaderForBidragspliktig(any())
        } returns LøpendeBidragPeriodeResponse(løpendeBidragListe)

        every {
            vedtakService.finnAlleManuelleVedtakForBp(any())
        } returns listOf(vedtakForStønadFraBBM, vedtakForStønadFraBidragVedtak)

        mockBeregningerFraBBM(beregningResponsFraBBM)

        every {
            vedtakService.hentVedtak(vedtakForStønadFraBidragVedtak.vedtaksid)
        } returns vedtakDto

        val søknadsbarn1Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn1Referanse,
                periode = ÅrMånedsperiode("2024-10", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-10", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-10"),
                opphørsdato = null,
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(
                mapOf(
                    Personident(personIdentSøknadsbarn1) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1",
                ),
            ) + opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            bidragberegningOrkestratorRequestV2,
        )

        assertAll(
            { assertThat(resultat.beregninger()).hasSize(2) },
            {
                assertThat(
                    resultat.single { it.kravhaver == Personident(personIdentSøknadsbarn1) }
                        .periodeListe.single().beregning?.beregnetBeløp,
                ).isEqualTo(BigDecimal.valueOf(5000))
            },
            {
                assertThat(
                    resultat.single { it.kravhaver == Personident(personIdentSøknadsbarn1) }
                        .periodeListe.single().beregning?.samværsklasse,
                ).isEqualTo(Samværsklasse.SAMVÆRSKLASSE_0)
            },
            {
                assertThat(
                    resultat.single { it.kravhaver == Personident(personIdentSøknadsbarn2) }
                        .periodeListe.single().beregning?.beregnetBeløp,
                ).isEqualTo(BigDecimal.valueOf(3200))
            },
            {
                assertThat(
                    resultat.single { it.kravhaver == Personident(personIdentSøknadsbarn2) }
                        .periodeListe.single().beregning?.samværsklasse,
                ).isEqualTo(Samværsklasse.SAMVÆRSKLASSE_0)
            },
        )

        verify(exactly = 1) { bbmConsumer.hentBeregningForSøknader(any()) }
        verify(exactly = 2) { vedtakService.hentVedtak(any()) }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal håndtere kombinasjon av manuelle vedtak fra BBM og bidrag-vedtak`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2023, 7), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val søknadsbarn1Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"
        val søknadsbarn2Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn2"

        val løpendeBidragListe = opprettLøpendeBidrag()

        every {
            vedtakService.hentAlleStønaderForBidragspliktig(any())
        } returns LøpendeBidragPeriodeResponse(løpendeBidragListe)

        every {
            vedtakService.finnAlleManuelleVedtakForBp(
                HentManuelleVedtakRequest(
                    skyldner = Personident(personIdentBidragspliktig),
                ),
            )
        } returns opprettFlereVedtakBBMOgBehandlingBarn1() + opprettFlereVedtakBBMOgBehandlingBarn2() + opprettFlereVedtakBBMOgBehandlingBarn3()

        mockBeregningerFraBBM(opprettBeregningResponsBBM())

        every {
            vedtakService.hentVedtak(vedtaksId = 3)
        } returns hentVedtak3()

        every {
            vedtakService.hentVedtak(vedtaksId = 5)
        } returns hentVedtak5()

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn1Referanse,
                periode = ÅrMånedsperiode("2023-07", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2023-07", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2023-07"),
                opphørsdato = null,
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn2Referanse,
                periode = ÅrMånedsperiode("2024-08", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-08", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-08"),
                opphørsdato = null,
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(
                mapOf(
                    Personident(personIdentSøknadsbarn1) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1",
                    Personident(personIdentSøknadsbarn2) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn2",
                ),
            ) + opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )

        val løpendeBidragMedBeregningListe = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            bidragberegningOrkestratorRequestV2,
        )

        val resultatGrunnlagsobjekter = løpendeBidragMedBeregningListe.tilBeregnGrunnlag(
            bpReferanse = "bPReferanse",
            søknadsbarnListe = listOf(
                PersonStønad(personIdentSøknadsbarn1, Stønadstype.BIDRAG),
                PersonStønad(personIdentSøknadsbarn2, Stønadstype.BIDRAG),
            ),
            løpendeBarnFødselsdatoMap = mapOf(
                Personident(personIdentAnnetbarn) to LocalDate.now().minusYears(10),
            ),
            personConsumer = personConsumer,
            request = bidragberegningOrkestratorRequestV2,
            utlandssakerListe = listOf("1234567"),
        ).sortedBy { it.søknadsbarnReferanse }

        val løpendeBidragPeriodeListe = resultatGrunnlagsobjekter.flatMap { it.grunnlagListe }
            .filtrerOgKonverterBasertPåEgenReferanse<LøpendeBidragPeriode>(Grunnlagstype.LØPENDE_BIDRAG_PERIODE)
            .map {
                LøpendeBidragPeriode(
                    periode = it.innhold.periode,
                    saksnummer = it.innhold.saksnummer,
                    stønadstype = it.innhold.stønadstype,
                    løpendeBeløp = it.innhold.løpendeBeløp,
                    valutakode = it.innhold.valutakode,
                    samværsklasse = it.innhold.samværsklasse,
                    beregnetBeløp = it.innhold.beregnetBeløp,
                    faktiskBeløp = it.innhold.faktiskBeløp,
                    sakskategori = it.innhold.sakskategori,
                    manueltRegistrert = it.innhold.manueltRegistrert,
                )
            }

        assertAll(
            //

            { assertThat(resultatGrunnlagsobjekter).hasSize(2) },
            { assertThat(resultatGrunnlagsobjekter[0].periode.fom).isEqualTo(YearMonth.of(2023, 7)) },
            { assertThat(resultatGrunnlagsobjekter[0].periode.til).isEqualTo(YearMonth.of(2025, 6)) },
            { assertThat(resultatGrunnlagsobjekter[0].søknadsbarnReferanse).contains("person_PERSON_BARN_BIDRAGSPLIKTIG") },
            { assertThat(resultatGrunnlagsobjekter[0].stønadstype).isEqualTo(Stønadstype.BIDRAG) },
            { assertThat(resultatGrunnlagsobjekter[0].grunnlagListe).hasSize(4) },

            { assertThat(resultatGrunnlagsobjekter[1].periode.fom).isEqualTo(YearMonth.of(2024, 5)) },
            { assertThat(resultatGrunnlagsobjekter[1].periode.til).isEqualTo(YearMonth.of(2024, 8)) },
            { assertThat(resultatGrunnlagsobjekter[1].søknadsbarnReferanse).isEqualTo("person_PERSON_SØKNADSBARN_44444") },
            { assertThat(resultatGrunnlagsobjekter[1].stønadstype).isEqualTo(Stønadstype.BIDRAG) },
            { assertThat(resultatGrunnlagsobjekter[1].grunnlagListe).hasSize(4) },

            { assertThat(løpendeBidragPeriodeListe[0].periode.fom).isEqualTo(YearMonth.of(2023, 7)) },
            { assertThat(løpendeBidragPeriodeListe[0].periode.til).isEqualTo(YearMonth.of(2024, 2)) },
            { assertThat(løpendeBidragPeriodeListe[0].saksnummer.verdi).isEqualTo(saksnummer2) },
            { assertThat(løpendeBidragPeriodeListe[0].løpendeBeløp).isEqualTo(BigDecimal.valueOf(52020)) },
            { assertThat(løpendeBidragPeriodeListe[0].samværsklasse).isNull() },
            { assertThat(løpendeBidragPeriodeListe[0].beregnetBeløp).isEqualTo(BigDecimal.valueOf(52020)) },
            { assertThat(løpendeBidragPeriodeListe[0].faktiskBeløp).isEqualTo(BigDecimal.valueOf(52020)) },
            { assertThat(løpendeBidragPeriodeListe[0].sakskategori).isEqualTo(Sakskategori.UTLAND) },

            { assertThat(løpendeBidragPeriodeListe[1].periode.fom).isEqualTo(YearMonth.of(2024, 2)) },
            { assertThat(løpendeBidragPeriodeListe[1].periode.til).isEqualTo(YearMonth.of(2025, 6)) },
            { assertThat(løpendeBidragPeriodeListe[1].saksnummer.verdi).isEqualTo(saksnummer2) },
            { assertThat(løpendeBidragPeriodeListe[1].løpendeBeløp).isEqualTo(BigDecimal.valueOf(52420)) },
            { assertThat(løpendeBidragPeriodeListe[1].samværsklasse).isNull() },
            { assertThat(løpendeBidragPeriodeListe[1].beregnetBeløp).isEqualTo(BigDecimal.valueOf(52420)) },
            { assertThat(løpendeBidragPeriodeListe[1].faktiskBeløp).isEqualTo(BigDecimal.valueOf(52420)) },
            { assertThat(løpendeBidragPeriodeListe[1].sakskategori).isEqualTo(Sakskategori.UTLAND) },

            { assertThat(løpendeBidragPeriodeListe[2].periode.fom).isEqualTo(YearMonth.of(2024, 5)) },
            { assertThat(løpendeBidragPeriodeListe[2].periode.til).isEqualTo(YearMonth.of(2024, 7)) },
            { assertThat(løpendeBidragPeriodeListe[2].saksnummer.verdi).isEqualTo(saksnummer) },
            { assertThat(løpendeBidragPeriodeListe[2].løpendeBeløp).isEqualTo(BigDecimal.valueOf(42450)) },
            { assertThat(løpendeBidragPeriodeListe[2].samværsklasse).isEqualTo(Samværsklasse.SAMVÆRSKLASSE_0) },
            { assertThat(løpendeBidragPeriodeListe[2].beregnetBeløp).isEqualTo(BigDecimal.valueOf(42450)) },
            { assertThat(løpendeBidragPeriodeListe[2].faktiskBeløp).isEqualTo(BigDecimal.valueOf(42450)) },
            { assertThat(løpendeBidragPeriodeListe[2].sakskategori).isEqualTo(Sakskategori.NASJONAL) },

            { assertThat(løpendeBidragPeriodeListe[3].periode.fom).isEqualTo(YearMonth.of(2024, 7)) },
            { assertThat(løpendeBidragPeriodeListe[3].periode.til).isEqualTo(YearMonth.of(2024, 8)) },
            { assertThat(løpendeBidragPeriodeListe[3].saksnummer.verdi).isEqualTo(saksnummer) },
            { assertThat(løpendeBidragPeriodeListe[3].løpendeBeløp).isEqualTo(BigDecimal.valueOf(42470)) },
            { assertThat(løpendeBidragPeriodeListe[3].samværsklasse).isEqualTo(Samværsklasse.SAMVÆRSKLASSE_0) },
            { assertThat(løpendeBidragPeriodeListe[3].beregnetBeløp).isEqualTo(BigDecimal.valueOf(42470)) },
            { assertThat(løpendeBidragPeriodeListe[3].faktiskBeløp).isEqualTo(BigDecimal.valueOf(42470)) },
            { assertThat(løpendeBidragPeriodeListe[3].sakskategori).isEqualTo(Sakskategori.NASJONAL) },

        )
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal begrense løpende bidrag til opphørsdato`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 1), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val søknadsbarn1Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"

        val løpendeBidragListe = listOf(
            LøpendeBidrag(
                sak = Saksnummer(saksnummer),
                type = Stønadstype.BIDRAG,
                kravhaver = Personident(personIdentSøknadsbarn1),
                mottaker = Personident(personIdentBidragsmottaker),
                periodeListe = listOf(
                    BidragPeriode(
                        periode = ÅrMånedsperiode(YearMonth.of(2024, 5), null),
                        vedtaksid = 3,
                        løpendeBeløp = BigDecimal.valueOf(32450),
                        valutakode = "NOK",
                    ),
                ),
            ),
        )

        every {
            vedtakService.hentAlleStønaderForBidragspliktig(any())
        } returns LøpendeBidragPeriodeResponse(løpendeBidragListe)

        every {
            vedtakService.finnAlleManuelleVedtakForBp(
                HentManuelleVedtakRequest(
                    skyldner = Personident(personIdentBidragspliktig),
                ),
            )
        } returns listOf(
            VedtakForStønad(
                vedtaksid = 3,
                type = Vedtakstype.FASTSETTELSE,
                kilde = Vedtakskilde.MANUELT,
                vedtakstidspunkt = LocalDateTime.now().minusMonths(5),
                behandlingsreferanser =
                listOf(
                    BehandlingsreferanseDto(
                        kilde = BehandlingsrefKilde.BISYS_SØKNAD,
                        referanse = "3",
                    ),
                    BehandlingsreferanseDto(
                        kilde = BehandlingsrefKilde.BEHANDLING_ID,
                        referanse = "33",
                    ),
                ),
                kildeapplikasjon = "",
                stønadsendring =
                StønadsendringDto(
                    type = Stønadstype.BIDRAG,
                    sak = Saksnummer(saksnummer),
                    skyldner = Personident(personIdentBidragspliktig),
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    mottaker = Personident(personIdentBidragsmottaker),
                    førsteIndeksreguleringsår = 0,
                    innkreving = Innkrevingstype.MED_INNKREVING,
                    beslutning = Beslutningstype.ENDRING,
                    omgjørVedtakId = null,
                    eksternReferanse = "123456",
                    grunnlagReferanseListe = emptyList(),
                    sisteVedtaksid = null,
                    periodeListe = listOf(
                        VedtakPeriodeDto(
                            periode = ÅrMånedsperiode(LocalDate.parse("2024-05-01"), null),
                            beløp = BigDecimal(32450),
                            valutakode = "NOK",
                            resultatkode = "KBB",
                            delytelseId = null,
                            grunnlagReferanseListe = emptyList(),
                        ),
                    ),
                ),
            ),
        )

        every {
            vedtakService.hentVedtak(vedtaksId = 3)
        } returns hentVedtak3()

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn1Referanse,
                periode = ÅrMånedsperiode("2024-08", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-09", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-09"),
                opphørsdato = YearMonth.parse("2024-07"),
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(
                mapOf(
                    Personident(personIdentSøknadsbarn1) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1",
                ),
            ) + opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )

        val løpendeBidragMedBeregningListe = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            bidragberegningOrkestratorRequestV2,
        )

        val resultatGrunnlagsobjekter = løpendeBidragMedBeregningListe.tilBeregnGrunnlag(
            bpReferanse = "bPReferanse",
            søknadsbarnListe = listOf(
                PersonStønad(ident = personIdentSøknadsbarn1, stønadstype = Stønadstype.BIDRAG),
            ),
            løpendeBarnFødselsdatoMap = emptyMap(),
            personConsumer = personConsumer,
            request = bidragberegningOrkestratorRequestV2,
            utlandssakerListe = emptyList(),
        ).sortedBy { it.søknadsbarnReferanse }

        val løpendeBidragPeriodeListe = resultatGrunnlagsobjekter.flatMap { it.grunnlagListe }
            .filtrerOgKonverterBasertPåEgenReferanse<LøpendeBidragPeriode>(Grunnlagstype.LØPENDE_BIDRAG_PERIODE)
            .map {
                LøpendeBidragPeriode(
                    periode = it.innhold.periode,
                    saksnummer = it.innhold.saksnummer,
                    stønadstype = it.innhold.stønadstype,
                    løpendeBeløp = it.innhold.løpendeBeløp,
                    valutakode = it.innhold.valutakode,
                    samværsklasse = it.innhold.samværsklasse,
                    beregnetBeløp = it.innhold.beregnetBeløp,
                    faktiskBeløp = it.innhold.faktiskBeløp,
                    manueltRegistrert = it.innhold.manueltRegistrert,
                )
            }

        assertAll(
            //
            { assertThat(løpendeBidragPeriodeListe[0].periode.fom).isEqualTo(YearMonth.of(2024, 5)) },
            { assertThat(løpendeBidragPeriodeListe[0].periode.til).isEqualTo(YearMonth.of(2024, 7)) },
            { assertThat(løpendeBidragPeriodeListe[0].saksnummer.verdi).isEqualTo(saksnummer) },
            { assertThat(løpendeBidragPeriodeListe[0].løpendeBeløp).isEqualTo(BigDecimal.valueOf(32450)) },
            { assertThat(løpendeBidragPeriodeListe[0].samværsklasse).isEqualTo(Samværsklasse.SAMVÆRSKLASSE_0) },
            { assertThat(løpendeBidragPeriodeListe[0].beregnetBeløp).isEqualTo(BigDecimal.valueOf(32450)) },
            { assertThat(løpendeBidragPeriodeListe[0].faktiskBeløp).isEqualTo(BigDecimal.valueOf(32450)) },

        )
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal ikke begrense løpende bidrag til opphørsdato når den er etter beregningsperiodens start`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 6), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val søknadsbarn1Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"

        val løpendeBidragListe = listOf(
            LøpendeBidrag(
                sak = Saksnummer(saksnummer),
                type = Stønadstype.BIDRAG,
                kravhaver = Personident(personIdentSøknadsbarn1),
                mottaker = Personident(personIdentBidragsmottaker),
                periodeListe = listOf(
                    BidragPeriode(
                        periode = ÅrMånedsperiode(YearMonth.of(2024, 5), null),
                        vedtaksid = 3,
                        løpendeBeløp = BigDecimal.valueOf(32450),
                        valutakode = "NOK",
                    ),
                ),
            ),
        )

        every {
            vedtakService.hentAlleStønaderForBidragspliktig(any())
        } returns LøpendeBidragPeriodeResponse(løpendeBidragListe)

        every {
            vedtakService.finnAlleManuelleVedtakForBp(
                HentManuelleVedtakRequest(
                    skyldner = Personident(personIdentBidragspliktig),
                ),
            )
        } returns listOf(
            VedtakForStønad(
                vedtaksid = 3,
                type = Vedtakstype.FASTSETTELSE,
                kilde = Vedtakskilde.MANUELT,
                vedtakstidspunkt = LocalDateTime.now().minusMonths(5),
                behandlingsreferanser =
                listOf(
                    BehandlingsreferanseDto(
                        kilde = BehandlingsrefKilde.BISYS_SØKNAD,
                        referanse = "3",
                    ),
                    BehandlingsreferanseDto(
                        kilde = BehandlingsrefKilde.BEHANDLING_ID,
                        referanse = "33",
                    ),
                ),
                kildeapplikasjon = "",
                stønadsendring =
                StønadsendringDto(
                    type = Stønadstype.BIDRAG,
                    sak = Saksnummer(saksnummer),
                    skyldner = Personident(personIdentBidragspliktig),
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    mottaker = Personident(personIdentBidragsmottaker),
                    førsteIndeksreguleringsår = 0,
                    innkreving = Innkrevingstype.MED_INNKREVING,
                    beslutning = Beslutningstype.ENDRING,
                    omgjørVedtakId = null,
                    eksternReferanse = "123456",
                    grunnlagReferanseListe = emptyList(),
                    sisteVedtaksid = null,
                    periodeListe = listOf(
                        VedtakPeriodeDto(
                            periode = ÅrMånedsperiode(LocalDate.parse("2024-05-01"), null),
                            beløp = BigDecimal(32450),
                            valutakode = "NOK",
                            resultatkode = "KBB",
                            delytelseId = null,
                            grunnlagReferanseListe = emptyList(),
                        ),
                    ),
                ),
            ),
        )

        every {
            vedtakService.hentVedtak(vedtaksId = 3)
        } returns hentVedtak3()

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn1Referanse,
                periode = ÅrMånedsperiode("2024-06", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-08", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-12"),
                opphørsdato = YearMonth.parse("2024-12"),
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(
                mapOf(
                    Personident(personIdentSøknadsbarn1) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1",
                ),
            ) + opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )

        val løpendeBidragMedBeregningListe = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            bidragberegningOrkestratorRequestV2,
        )

        val resultatGrunnlagsobjekter = løpendeBidragMedBeregningListe.tilBeregnGrunnlag(
            bpReferanse = "bPReferanse",
            søknadsbarnListe = listOf(
                PersonStønad(ident = personIdentSøknadsbarn1, stønadstype = Stønadstype.BIDRAG),
            ),
            løpendeBarnFødselsdatoMap = emptyMap(),
            personConsumer = personConsumer,
            request = bidragberegningOrkestratorRequestV2,
            utlandssakerListe = emptyList(),
        ).sortedBy { it.søknadsbarnReferanse }

        val løpendeBidragPeriodeListe = resultatGrunnlagsobjekter.flatMap { it.grunnlagListe }
            .filtrerOgKonverterBasertPåEgenReferanse<LøpendeBidragPeriode>(Grunnlagstype.LØPENDE_BIDRAG_PERIODE)
            .map {
                LøpendeBidragPeriode(
                    periode = it.innhold.periode,
                    saksnummer = it.innhold.saksnummer,
                    stønadstype = it.innhold.stønadstype,
                    løpendeBeløp = it.innhold.løpendeBeløp,
                    valutakode = it.innhold.valutakode,
                    samværsklasse = it.innhold.samværsklasse,
                    beregnetBeløp = it.innhold.beregnetBeløp,
                    faktiskBeløp = it.innhold.faktiskBeløp,
                    manueltRegistrert = it.innhold.manueltRegistrert,
                )
            }

        assertAll(
            //
            { assertThat(løpendeBidragPeriodeListe[0].periode.fom).isEqualTo(YearMonth.of(2024, 6)) },
            { assertThat(løpendeBidragPeriodeListe[0].periode.til).isEqualTo(YearMonth.of(2024, 8)) },
            { assertThat(løpendeBidragPeriodeListe[0].saksnummer.verdi).isEqualTo(saksnummer) },
            { assertThat(løpendeBidragPeriodeListe[0].løpendeBeløp).isEqualTo(BigDecimal.valueOf(32450)) },
            { assertThat(løpendeBidragPeriodeListe[0].samværsklasse).isEqualTo(Samværsklasse.SAMVÆRSKLASSE_0) },
            { assertThat(løpendeBidragPeriodeListe[0].beregnetBeløp).isEqualTo(BigDecimal.valueOf(32450)) },
            { assertThat(løpendeBidragPeriodeListe[0].faktiskBeløp).isEqualTo(BigDecimal.valueOf(32450)) },

        )
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal ikke hente løpende bidrag for barn med beregningsperiodeBarn_fom lik beregningsperiode_fom for alle barn `() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val søknadsbarn1Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"
        val annetBarnReferanse = "person_innhentet_barn_$personIdentAnnetbarn"

        val løpendeBidragListe = listOf(
            LøpendeBidrag(
                sak = Saksnummer(saksnummer),
                type = Stønadstype.BIDRAG,
                kravhaver = Personident(personIdentSøknadsbarn1),
                mottaker = Personident(personIdentBidragsmottaker),
                periodeListe = listOf(
                    BidragPeriode(
                        periode = ÅrMånedsperiode(YearMonth.of(2024, 5), null),
                        løpendeBeløp = BigDecimal.valueOf(1111),
                        valutakode = "NOK",
                    ),
                ),
            ),
            LøpendeBidrag(
                sak = Saksnummer(saksnummer),
                type = Stønadstype.BIDRAG,
                kravhaver = Personident(personIdentAnnetbarn),
                mottaker = Personident(personIdentBidragsmottaker),
                periodeListe = listOf(
                    BidragPeriode(
                        periode = ÅrMånedsperiode(YearMonth.of(2024, 5), null),
                        løpendeBeløp = BigDecimal.valueOf(2222),
                        valutakode = "NOK",
                    ),
                ),
            ),
        )

        every {
            vedtakService.hentAlleStønaderForBidragspliktig(any())
        } returns LøpendeBidragPeriodeResponse(løpendeBidragListe)

        every {
            vedtakService.finnAlleManuelleVedtakForBp(
                HentManuelleVedtakRequest(
                    skyldner = Personident(personIdentBidragspliktig),
                ),
            )
        } returns listOf(
            VedtakForStønad(
                vedtaksid = 3,
                type = Vedtakstype.FASTSETTELSE,
                kilde = Vedtakskilde.MANUELT,
                vedtakstidspunkt = LocalDateTime.now().minusMonths(5),
                behandlingsreferanser =
                listOf(
                    BehandlingsreferanseDto(
                        kilde = BehandlingsrefKilde.BISYS_SØKNAD,
                        referanse = "3",
                    ),
                    BehandlingsreferanseDto(
                        kilde = BehandlingsrefKilde.BEHANDLING_ID,
                        referanse = "33",
                    ),
                ),
                kildeapplikasjon = "",
                stønadsendring =
                StønadsendringDto(
                    type = Stønadstype.BIDRAG,
                    sak = Saksnummer(saksnummer),
                    skyldner = Personident(personIdentBidragspliktig),
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    mottaker = Personident(personIdentBidragsmottaker),
                    førsteIndeksreguleringsår = 0,
                    innkreving = Innkrevingstype.MED_INNKREVING,
                    beslutning = Beslutningstype.ENDRING,
                    omgjørVedtakId = null,
                    eksternReferanse = "123456",
                    grunnlagReferanseListe = emptyList(),
                    sisteVedtaksid = null,
                    periodeListe = listOf(
                        VedtakPeriodeDto(
                            periode = ÅrMånedsperiode(LocalDate.parse("2024-05-01"), null),
                            beløp = BigDecimal(1111),
                            valutakode = "NOK",
                            resultatkode = "KBB",
                            delytelseId = null,
                            grunnlagReferanseListe = emptyList(),
                        ),
                    ),
                ),
            ),
        )

        every {
            vedtakService.finnAlleManuelleVedtakForBp(
                HentManuelleVedtakRequest(
                    skyldner = Personident(personIdentBidragspliktig),
                ),
            )
        } returns listOf(
            VedtakForStønad(
                vedtaksid = 5,
                type = Vedtakstype.FASTSETTELSE,
                kilde = Vedtakskilde.MANUELT,
                vedtakstidspunkt = LocalDateTime.now().minusMonths(5),
                behandlingsreferanser =
                listOf(
                    BehandlingsreferanseDto(
                        kilde = BehandlingsrefKilde.BISYS_SØKNAD,
                        referanse = "5",
                    ),
                    BehandlingsreferanseDto(
                        kilde = BehandlingsrefKilde.BEHANDLING_ID,
                        referanse = "55",
                    ),
                ),
                kildeapplikasjon = "",
                stønadsendring =
                StønadsendringDto(
                    type = Stønadstype.BIDRAG,
                    sak = Saksnummer(saksnummer),
                    skyldner = Personident(personIdentBidragspliktig),
                    kravhaver = Personident(personIdentAnnetbarn),
                    mottaker = Personident(personIdentBidragsmottaker),
                    førsteIndeksreguleringsår = 0,
                    innkreving = Innkrevingstype.MED_INNKREVING,
                    beslutning = Beslutningstype.ENDRING,
                    omgjørVedtakId = null,
                    eksternReferanse = "123456",
                    grunnlagReferanseListe = emptyList(),
                    sisteVedtaksid = null,
                    periodeListe = listOf(
                        VedtakPeriodeDto(
                            periode = ÅrMånedsperiode(LocalDate.parse("2024-05-01"), null),
                            beløp = BigDecimal(2222),
                            valutakode = "NOK",
                            resultatkode = "KBB",
                            delytelseId = null,
                            grunnlagReferanseListe = emptyList(),
                        ),
                    ),
                ),
            ),
        )

        every {
            vedtakService.hentVedtak(vedtaksId = 3)
        } returns hentVedtak3()

        every {
            vedtakService.hentVedtak(vedtaksId = 5)
        } returns hentVedtak5()

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn1Referanse,
                periode = ÅrMånedsperiode("2024-07", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-07", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-07"),
                opphørsdato = null,
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
            BeregningGrunnlagV2(
                søknadsbarnreferanse = annetBarnReferanse,
                periode = ÅrMånedsperiode("2024-12", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-12", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-12"),
                opphørsdato = null,
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(
                mapOf(
                    Personident(personIdentSøknadsbarn1) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1",
                ),
            ) + opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )

        val løpendeBidragMedBeregningListe = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            bidragberegningOrkestratorRequestV2,
        )

        assertAll(
            { assertThat(løpendeBidragMedBeregningListe).hasSize(1) },
            { assertThat(løpendeBidragMedBeregningListe.first().kravhaver.verdi).isEqualTo(personIdentAnnetbarn) },
        )
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal håndtere løpende bidrag uten beregningsdata, utland og oppfostring`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 5), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val søknadsbarn1Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"

        val løpendeBidragListe = opprettLøpendeOppfostringsOgUtlandsBidrag()

        every {
            vedtakService.hentAlleStønaderForBidragspliktig(any())
        } returns LøpendeBidragPeriodeResponse(løpendeBidragListe)

        every {
            vedtakService.finnAlleManuelleVedtakForBp(
                HentManuelleVedtakRequest(
                    skyldner = Personident(personIdentBidragspliktig),
                ),
            )
        } returns opprettVedtakOppfostringBarn1() + opprettVedtakUtlandBarn2()

        mockBeregningerFraBBM(emptyList())

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn1Referanse,
                periode = ÅrMånedsperiode("2024-02", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-02", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-02"),
                opphørsdato = null,
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(
                mapOf(
                    Personident(personIdentSøknadsbarn1) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1",
                ),
            ) + opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )

        val løpendeBidragMedBeregningListe = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            bidragberegningOrkestratorRequestV2,
        )

        val resultatGrunnlagsobjekter = løpendeBidragMedBeregningListe.tilBeregnGrunnlag(
            bpReferanse = "bPReferanse",
            søknadsbarnListe = listOf(
                PersonStønad(ident = personIdentSøknadsbarn1, stønadstype = Stønadstype.BIDRAG),
            ),
            løpendeBarnFødselsdatoMap = mapOf(
                Personident(personIdentAnnetbarn) to LocalDate.now().minusYears(10),
                Personident(personIdentAnnetbarn2) to LocalDate.now().minusYears(17),
            ),
            personConsumer = personConsumer,
            request = bidragberegningOrkestratorRequestV2,
            utlandssakerListe = listOf(saksnummer3),
        ).sortedBy { it.søknadsbarnReferanse }

        val løpendeBidragPeriodeListe = resultatGrunnlagsobjekter.flatMap { it.grunnlagListe }
            .filtrerOgKonverterBasertPåEgenReferanse<LøpendeBidragPeriode>(Grunnlagstype.LØPENDE_BIDRAG_PERIODE)
            .map {
                LøpendeBidragPeriode(
                    periode = it.innhold.periode,
                    saksnummer = it.innhold.saksnummer,
                    stønadstype = it.innhold.stønadstype,
                    løpendeBeløp = it.innhold.løpendeBeløp,
                    valutakode = it.innhold.valutakode,
                    samværsklasse = it.innhold.samværsklasse,
                    beregnetBeløp = it.innhold.beregnetBeløp,
                    faktiskBeløp = it.innhold.faktiskBeløp,
                    sakskategori = it.innhold.sakskategori,
                    manueltRegistrert = it.innhold.manueltRegistrert,
                )
            }.sortedBy { it.saksnummer }

        assertAll(
            //
            { assertThat(løpendeBidragPeriodeListe[0].periode.fom).isEqualTo(YearMonth.of(2024, 5)) },
            { assertThat(løpendeBidragPeriodeListe[0].periode.til).isEqualTo(YearMonth.of(2025, 6)) },
            { assertThat(løpendeBidragPeriodeListe[0].saksnummer.verdi).isEqualTo(saksnummer2) },
            { assertThat(løpendeBidragPeriodeListe[0].løpendeBeløp).isEqualTo(BigDecimal.valueOf(1000)) },
            { assertThat(løpendeBidragPeriodeListe[0].samværsklasse).isNull() },
            { assertThat(løpendeBidragPeriodeListe[0].beregnetBeløp).isEqualTo(BigDecimal.valueOf(1000)) },
            { assertThat(løpendeBidragPeriodeListe[0].faktiskBeløp).isEqualTo(BigDecimal.valueOf(1000)) },
            { assertThat(løpendeBidragPeriodeListe[0].sakskategori).isEqualTo(Sakskategori.NASJONAL) },

            { assertThat(løpendeBidragPeriodeListe[1].periode.fom).isEqualTo(YearMonth.of(2024, 5)) },
            { assertThat(løpendeBidragPeriodeListe[1].periode.til).isEqualTo(YearMonth.of(2025, 6)) },
            { assertThat(løpendeBidragPeriodeListe[1].saksnummer.verdi).isEqualTo(saksnummer3) },
            { assertThat(løpendeBidragPeriodeListe[1].løpendeBeløp).isEqualTo(BigDecimal.valueOf(2000)) },
            { assertThat(løpendeBidragPeriodeListe[1].samværsklasse).isNull() },
            { assertThat(løpendeBidragPeriodeListe[1].beregnetBeløp).isEqualTo(BigDecimal.valueOf(2000)) },
            { assertThat(løpendeBidragPeriodeListe[1].faktiskBeløp).isEqualTo(BigDecimal.valueOf(2000)) },
            { assertThat(løpendeBidragPeriodeListe[1].sakskategori).isEqualTo(Sakskategori.UTLAND) },

        )
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal hente filtrere bort manuelle vedtak for stønader som ikke er funnet som løpende bidrag`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)

        val bidragPeriode = BidragPeriode(
            periode = ÅrMånedsperiode(LocalDate.of(2024, 7, 1), LocalDate.of(2024, 12, 1)),
            vedtaksid = 1,
            løpendeBeløp = BigDecimal.valueOf(5160),
            valutakode = "NOK",
        )

        val løpendeBidrag = LøpendeBidrag(
            sak = Saksnummer(saksnummer),
            type = Stønadstype.BIDRAG,
            kravhaver = Personident(personIdentSøknadsbarn1),
            mottaker = Personident(personIdentBidragsmottaker),
            periodeListe = listOf(bidragPeriode),
        )

        val vedtakForStønad = opprettVedtakForStønad(
            kravhaver = personIdentSøknadsbarn1,
            stønadstype = Stønadstype.BIDRAG,
        )

        // Vedtak for stønad som skal ignoreres. Er ikke løpende bidrag.
        val vedtakForStønad2 = opprettVedtakForStønad(
            kravhaver = personIdentSøknadsbarn2,
            stønadstype = Stønadstype.BIDRAG,
        )

        val beregningRespons = opprettBidragBeregningResponsDto(
            kravhaver = personIdentSøknadsbarn1,
            sak = saksnummer,
            beregnetBeløp = BigDecimal.valueOf(5160),
            faktiskBeløp = BigDecimal.valueOf(4500),
        )

        every {
            vedtakService.hentAlleStønaderForBidragspliktig(any())
        } returns LøpendeBidragPeriodeResponse(listOf(løpendeBidrag))

        every {
            vedtakService.finnAlleManuelleVedtakForBp(any())
        } returns listOf(vedtakForStønad, vedtakForStønad2)

        mockBeregningerFraBBM(beregningRespons)

        val søknadsbarn1Referanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"

        val beregningBarnListe = listOf(
            BeregningGrunnlagV2(
                søknadsbarnreferanse = søknadsbarn1Referanse,
                periode = ÅrMånedsperiode("2024-09", "2025-06"),
                beregningsperiode = ÅrMånedsperiode("2024-09", "2025-06"),
                virkningstidspunkt = YearMonth.parse("2024-09"),
                opphørsdato = null,
                stønadstype = Stønadstype.BIDRAG,
                erDirekteAvslag = false,
                omgjøringOrkestratorGrunnlag = null,
            ),
        )

        val bidragberegningOrkestratorRequestV2 = BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = beregningBarnListe,
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(
                mapOf(
                    Personident(personIdentSøknadsbarn1) to "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1",
                ),
            ) + opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            bidragberegningOrkestratorRequestV2,
        )

        assertAll(
            { assertThat(resultat).isNotNull() },
            { assertThat(resultat).hasSize(1) },
            { assertThat(resultat.beregninger()).hasSize(1) },
            { assertThat(resultat.beregninger()[0].beregnetBeløp).isEqualTo(BigDecimal.valueOf(5160)) },
        )

        verify { bbmConsumer.hentBeregningForSøknader(any()) }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal filtrere bort manuelt vedtak når siste vedtakshendelse i BBM ikke har beregning`() {
        mockBeregningerFraBBM(
            opprettBidragBeregningResponsDto(
                kravhaver = personIdentSøknadsbarn1,
                sak = saksnummer,
                beregnetBeløp = BigDecimal.valueOf(5000),
                faktiskBeløp = BigDecimal.valueOf(4500),
            ),
            erVedtakMedBeregning = { false },
        )

        val resultat = hentLøpendeBidrag(
            løpendeBidragListe = listOf(opprettLøpendeBidragForBarn(personIdentSøknadsbarn1, ÅrMånedsperiode(YearMonth.of(2024, 7), null))),
            vedtakListe = listOf(opprettVedtakForStønad(kravhaver = personIdentSøknadsbarn1, stønadstype = Stønadstype.BIDRAG)),
        )

        resultat shouldHaveSize 1
        resultat[0].periodeListe shouldHaveSize 1
        resultat[0].periodeListe[0].beregning shouldBe null
        verify(exactly = 1) { bbmConsumer.hentBeregningForSøknader(any()) }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal beholde manuelt vedtak når søknad eller vedtakshendelse ikke finnes i BBM`() {
        mockBeregningerFraBBM(
            opprettBidragBeregningResponsDto(
                kravhaver = personIdentSøknadsbarn1,
                sak = saksnummer,
                beregnetBeløp = BigDecimal.valueOf(5000),
                faktiskBeløp = BigDecimal.valueOf(4500),
            ),
            erVedtakMedBeregning = { false },
            hendelseFunnet = { false },
        )

        val resultat = hentLøpendeBidrag(
            løpendeBidragListe = listOf(opprettLøpendeBidragForBarn(personIdentSøknadsbarn1, ÅrMånedsperiode(YearMonth.of(2024, 7), null))),
            vedtakListe = listOf(opprettVedtakForStønad(kravhaver = personIdentSøknadsbarn1, stønadstype = Stønadstype.BIDRAG)),
        )

        resultat shouldHaveSize 1
        resultat[0].periodeListe[0].beregning?.beregnetBeløp shouldBe BigDecimal.valueOf(5000)
        resultat[0].periodeListe[0].beregning?.faktiskBeløp shouldBe BigDecimal.valueOf(4500)
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal ikke bruke beregning fra et annet søknadsdato for samme vedtak`() {
        mockBeregningerFraBBM(
            opprettBidragBeregningResponsDto(
                kravhaver = personIdentSøknadsbarn1,
                sak = saksnummer,
                beregnetBeløp = BigDecimal.valueOf(5000),
                faktiskBeløp = BigDecimal.valueOf(4500),
            ),
            datoSøknadIBeregning = SØKNAD_MOTTATT_DATO.minusDays(1),
        )

        val resultat = hentLøpendeBidrag(
            løpendeBidragListe = listOf(opprettLøpendeBidragForBarn(personIdentSøknadsbarn1, ÅrMånedsperiode(YearMonth.of(2024, 7), null))),
            vedtakListe = listOf(opprettVedtakForStønad(kravhaver = personIdentSøknadsbarn1, stønadstype = Stønadstype.BIDRAG)),
        )

        resultat.single().periodeListe.single().beregning shouldBe null
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal koble vedtakets beregningsperioder til løpende bidrag etter mottatt dato`() {
        mockBeregningerFraBBM(
            opprettBidragBeregningResponsDto(
                periode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2024, 9)),
                kravhaver = personIdentSøknadsbarn1,
                sak = saksnummer,
                beregnetBeløp = BigDecimal.valueOf(5000),
                faktiskBeløp = BigDecimal.valueOf(5000),
            ) + opprettBidragBeregningResponsDto(
                periode = ÅrMånedsperiode(YearMonth.of(2024, 9), null),
                kravhaver = personIdentSøknadsbarn1,
                sak = saksnummer,
                beregnetBeløp = BigDecimal.valueOf(6000),
                faktiskBeløp = BigDecimal.valueOf(6000),
            ),
        )

        val resultat = hentLøpendeBidrag(
            løpendeBidragListe = listOf(
                opprettLøpendeBidragForBarn(
                    personIdentSøknadsbarn1,
                    ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2024, 9)),
                    ÅrMånedsperiode(YearMonth.of(2024, 9), null),
                ),
            ),
            vedtakListe = listOf(opprettVedtakForStønad(kravhaver = personIdentSøknadsbarn1, stønadstype = Stønadstype.BIDRAG)),
        )

        val periodeListe = resultat.single().periodeListe
        periodeListe shouldHaveSize 2
        periodeListe[0].periode.fom shouldBe YearMonth.of(2024, 7)
        periodeListe[0].beregning?.beregnetBeløp shouldBe BigDecimal.valueOf(5000)
        periodeListe[1].periode.fom shouldBe YearMonth.of(2024, 9)
        periodeListe[1].beregning?.beregnetBeløp shouldBe BigDecimal.valueOf(6000)
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal bruke nyeste beregning for samme stønad når ingen beregning gjaldt ved periodens start`() {
        mockBeregningerFraBBM(
            opprettBidragBeregningResponsDto(
                periode = ÅrMånedsperiode(YearMonth.of(2024, 9), YearMonth.of(2024, 11)),
                kravhaver = personIdentSøknadsbarn1,
                sak = saksnummer,
                beregnetBeløp = BigDecimal.valueOf(5000),
                faktiskBeløp = BigDecimal.valueOf(5000),
            ) + opprettBidragBeregningResponsDto(
                periode = ÅrMånedsperiode(YearMonth.of(2024, 11), null),
                kravhaver = personIdentSøknadsbarn1,
                sak = saksnummer,
                beregnetBeløp = BigDecimal.valueOf(6000),
                faktiskBeløp = BigDecimal.valueOf(6000),
            ),
        )

        val resultat = hentLøpendeBidrag(
            løpendeBidragListe = listOf(opprettLøpendeBidragForBarn(personIdentSøknadsbarn1, ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2024, 9)))),
            vedtakListe = listOf(opprettVedtakForStønad(kravhaver = personIdentSøknadsbarn1, stønadstype = Stønadstype.BIDRAG)),
        )

        resultat.single().periodeListe.single().beregning?.beregnetBeløp shouldBe BigDecimal.valueOf(6000)
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal ikke bruke beregning for et annet barn når barnet mangler beregning`() {
        mockBeregningerFraBBM(
            opprettBidragBeregningResponsDto(
                kravhaver = personIdentSøknadsbarn1,
                sak = saksnummer,
                beregnetBeløp = BigDecimal.valueOf(5000),
                faktiskBeløp = BigDecimal.valueOf(5000),
            ),
        )

        val resultat = hentLøpendeBidrag(
            løpendeBidragListe = listOf(
                opprettLøpendeBidragForBarn(personIdentSøknadsbarn1, ÅrMånedsperiode(YearMonth.of(2024, 7), null)),
                opprettLøpendeBidragForBarn(personIdentSøknadsbarn2, ÅrMånedsperiode(YearMonth.of(2024, 7), null)),
            ),
            vedtakListe = listOf(
                opprettVedtakForStønad(kravhaver = personIdentSøknadsbarn1, stønadstype = Stønadstype.BIDRAG),
                opprettVedtakForStønad(kravhaver = personIdentSøknadsbarn2, stønadstype = Stønadstype.BIDRAG)
                    .copy(vedtaksid = 2),
            ),
        ).associateBy { it.kravhaver.verdi }

        resultat.getValue(personIdentSøknadsbarn1).periodeListe.single().beregning?.beregnetBeløp shouldBe BigDecimal.valueOf(5000)
        resultat.getValue(personIdentSøknadsbarn2).periodeListe.single().beregning shouldBe null
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal ikke hente beregning fra BBM for manuelt vedtak uten søknadsid`() {
        val resultat = hentLøpendeBidrag(
            løpendeBidragListe = listOf(opprettLøpendeBidragForBarn(personIdentSøknadsbarn1, ÅrMånedsperiode(YearMonth.of(2024, 7), null))),
            vedtakListe = listOf(
                opprettVedtakForStønad(kravhaver = personIdentSøknadsbarn1, stønadstype = Stønadstype.BIDRAG)
                    .copy(behandlingsreferanser = emptyList()),
            ),
        )

        resultat.single().periodeListe.single().beregning shouldBe null
        verify(exactly = 0) { bbmConsumer.hentBeregningForSøknader(any()) }
        verify(exactly = 0) { vedtakService.hentVedtak(any()) }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal hente beregning fra bidrag-vedtak i stedet for BBM når manuelt vedtak har inneholderGrunnlag true`() {
        // Given
        every { vedtakService.hentVedtak(vedtaksId = 5) } returns hentVedtak5()

        val løpendeBidrag = LøpendeBidrag(
            sak = Saksnummer(saksnummer2),
            type = Stønadstype.BIDRAG,
            kravhaver = Personident(personIdentAnnetbarn),
            mottaker = Personident(personIdentBidragsmottaker2),
            periodeListe = listOf(
                BidragPeriode(
                    periode = ÅrMånedsperiode(YearMonth.of(2024, 7), null),
                    vedtaksid = 5,
                    løpendeBeløp = BigDecimal.valueOf(5000),
                    valutakode = "NOK",
                ),
            ),
        )
        val vedtakMedGrunnlag = opprettVedtakForStønad(
            kravhaver = personIdentAnnetbarn,
            stønadstype = Stønadstype.BIDRAG,
        ).let {
            it.copy(
                vedtaksid = 5,
                inneholderGrunnlag = true,
                stønadsendring = it.stønadsendring.copy(sak = Saksnummer(saksnummer2)),
            )
        }

        // When
        val resultat = hentLøpendeBidrag(
            løpendeBidragListe = listOf(løpendeBidrag),
            vedtakListe = listOf(vedtakMedGrunnlag),
        )

        // Then
        resultat.single().periodeListe.single().beregning?.beregnetBeløp shouldBe BigDecimal(52420)
        verify(exactly = 2) { vedtakService.hentVedtak(vedtaksId = 5) }
        verify(exactly = 0) { bbmConsumer.hentBeregningForSøknader(any()) }
    }

    private fun opprettLøpendeBidragForBarn(kravhaver: String, vararg perioder: ÅrMånedsperiode) = LøpendeBidrag(
        sak = Saksnummer(saksnummer),
        type = Stønadstype.BIDRAG,
        kravhaver = Personident(kravhaver),
        mottaker = Personident(personIdentBidragsmottaker),
        periodeListe = perioder.map {
            BidragPeriode(
                periode = it,
                vedtaksid = if (kravhaver == personIdentSøknadsbarn2) 2 else 1,
                løpendeBeløp = BigDecimal.valueOf(5000),
                valutakode = "NOK",
            )
        },
    )

    // Søknadsbarnet har senere beregningsperiode enn behandlingen slik at løpende bidrag for alle barn tas med
    private fun hentLøpendeBidrag(løpendeBidragListe: List<LøpendeBidrag>, vedtakListe: List<VedtakForStønad>): List<LøpendeBidragMedBeregning> {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 6))
        val søknadsbarnReferanse = "person_PERSON_SØKNADSBARN_$personIdentSøknadsbarn1"

        every { vedtakService.hentAlleStønaderForBidragspliktig(any()) } returns LøpendeBidragPeriodeResponse(løpendeBidragListe)
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns vedtakListe

        return hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            Personident(personIdentBidragspliktig),
            beregningsperiode,
            BidragsberegningOrkestratorRequestV2(
                beregningsperiode = beregningsperiode,
                beregningBarn = listOf(
                    BeregningGrunnlagV2(
                        søknadsbarnreferanse = søknadsbarnReferanse,
                        periode = ÅrMånedsperiode("2024-09", "2025-06"),
                        beregningsperiode = ÅrMånedsperiode("2024-09", "2025-06"),
                        virkningstidspunkt = YearMonth.parse("2024-09"),
                        opphørsdato = null,
                        stønadstype = Stønadstype.BIDRAG,
                        erDirekteAvslag = false,
                        omgjøringOrkestratorGrunnlag = null,
                    ),
                ),
                grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(mapOf(Personident(personIdentSøknadsbarn1) to søknadsbarnReferanse)) +
                    opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
            ),
        )
    }

    @Test
    fun `skal dekke indeksregulert periode med flere vedtaksperioder i manuelt grunnlagsvedtak`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val manueltVedtak =
            opprettManueltBehandlingVedtakForBarn1(
                vedtaksid = 3,
                vedtakstidspunkt = LocalDateTime.of(2024, 3, 15, 10, 0),
                fom = YearMonth.of(2024, 1),
                beløp = BigDecimal(32450),
            ).copy(
                stønadsendring =
                opprettManueltBehandlingVedtakForBarn1(
                    vedtaksid = 3,
                    vedtakstidspunkt = LocalDateTime.of(2024, 3, 15, 10, 0),
                    fom = YearMonth.of(2024, 1),
                    beløp = BigDecimal(32450),
                ).stønadsendring.copy(
                    periodeListe =
                    listOf(
                        VedtakPeriodeDto(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 1), YearMonth.of(2024, 9)),
                            beløp = BigDecimal(32450),
                            valutakode = "NOK",
                            resultatkode = "BEREGNET_BIDRAG",
                            delytelseId = null,
                            grunnlagReferanseListe = emptyList(),
                        ),
                        VedtakPeriodeDto(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 9), null),
                            beløp = BigDecimal(32450),
                            valutakode = "NOK",
                            resultatkode = "BEREGNET_BIDRAG",
                            delytelseId = null,
                            grunnlagReferanseListe = emptyList(),
                        ),
                    ),
                ),
            )

        every { vedtakService.hentAlleStønaderForBidragspliktig(any()) } returns LøpendeBidragPeriodeResponse(
            listOf(
                LøpendeBidrag(
                    sak = Saksnummer(saksnummer),
                    type = Stønadstype.BIDRAG,
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    mottaker = Personident(personIdentBidragsmottaker),
                    periodeListe =
                    listOf(
                        BidragPeriode(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 7), null),
                            vedtaksid = 10,
                            løpendeBeløp = BigDecimal(34000),
                            valutakode = "NOK",
                        ),
                    ),
                ),
            ),
        )
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns listOf(manueltVedtak)

        val referanse = "resultat_fra_vedtak_3"
        val indeksregulertVedtak =
            opprettAutomatiskVedtakDto(
                vedtaksid = 10,
                type = Vedtakstype.INDEKSREGULERING,
                vedtakstidspunkt = LocalDateTime.of(2024, 7, 1, 8, 0),
                fom = YearMonth.of(2024, 7),
                beløp = BigDecimal(34000),
                grunnlagListe =
                listOf(
                    GrunnlagDto(
                        referanse = referanse,
                        type = Grunnlagstype.RESULTAT_FRA_VEDTAK,
                        innhold = POJONode(ResultatFraVedtakGrunnlag(vedtaksid = 3, vedtakstype = Vedtakstype.FASTSETTELSE)),
                    ),
                ),
                periodeGrunnlagReferanser = listOf(referanse),
            )
        val fullstendigManueltVedtak =
            hentVedtak3().copy(
                vedtaksid = 3,
                stønadsendringListe =
                hentVedtak3().stønadsendringListe.map {
                    it.copy(
                        periodeListe =
                        listOf(
                            VedtakPeriodeDto(
                                periode = ÅrMånedsperiode(YearMonth.of(2024, 1), YearMonth.of(2024, 9)),
                                beløp = BigDecimal(32450),
                                valutakode = "NOK",
                                resultatkode = "BEREGNET_BIDRAG",
                                delytelseId = null,
                                grunnlagReferanseListe =
                                listOf(hentVedtak3().grunnlagListe.first().referanse),
                            ),
                            VedtakPeriodeDto(
                                periode = ÅrMånedsperiode(YearMonth.of(2024, 9), null),
                                beløp = BigDecimal(32450),
                                valutakode = "NOK",
                                resultatkode = "BEREGNET_BIDRAG",
                                delytelseId = null,
                                grunnlagReferanseListe =
                                listOf(hentVedtak3().grunnlagListe.first().referanse),
                            ),
                        ),
                    )
                },
            )

        every { vedtakService.hentVedtak(vedtaksId = 10) } returns indeksregulertVedtak
        every { vedtakService.hentVedtak(vedtaksId = 3) } returns fullstendigManueltVedtak

        val periode =
            hentLøpendeBidragService.hentLøpendeBidragForBehandling(
                bidragspliktigIdent,
                beregningsperiode,
                opprettOrkestratorRequestForAnnetBarn(beregningsperiode),
            ).single().periodeListe.single()

        periode.beregning.shouldNotBeNull()
        periode.beregning.vedtaksid shouldBe 3
        periode.beregning.beregnetBeløp shouldBe BigDecimal(32450)
        periode.beregning.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_0
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal bruke beregning fra grunnlagsvedtak ved indeksregulering og beholde indeksregulert løpende beløp`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 5), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val manueltVedtak = opprettManueltBehandlingVedtakForBarn1(
            vedtaksid = 3,
            vedtakstidspunkt = LocalDateTime.of(2024, 3, 15, 10, 0),
            fom = YearMonth.of(2024, 5),
            beløp = BigDecimal(32450),
        )

        every { vedtakService.hentAlleStønaderForBidragspliktig(any()) } returns LøpendeBidragPeriodeResponse(
            listOf(
                LøpendeBidrag(
                    sak = Saksnummer(saksnummer),
                    type = Stønadstype.BIDRAG,
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    mottaker = Personident(personIdentBidragsmottaker),
                    periodeListe = listOf(
                        BidragPeriode(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 7), null),
                            vedtaksid = 10,
                            løpendeBeløp = BigDecimal(34000),
                            valutakode = "NOK",
                        ),
                    ),
                ),
            ),
        )
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns listOf(manueltVedtak)
        every { vedtakService.hentVedtak(vedtaksId = 10) } returns
            opprettAutomatiskVedtakDto(
                vedtaksid = 10,
                type = Vedtakstype.INDEKSREGULERING,
                vedtakstidspunkt = LocalDateTime.of(2024, 7, 1, 8, 0),
                fom = YearMonth.of(2024, 7),
                beløp = BigDecimal(34000),
            )
        every { vedtakService.hentVedtak(vedtaksId = 3) } returns hentVedtak3().copy(vedtaksid = 3)

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            opprettOrkestratorRequestForAnnetBarn(beregningsperiode),
        )

        val periode = resultat.single().periodeListe.single()
        assertSoftly(periode) {
            løpendeBeløp shouldBe BigDecimal(34000)
            beregning.shouldNotBeNull()
            beregning.vedtaksid shouldBe 3
            beregning.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_0
            beregning.erVedtakKildeBBM shouldBe false
        }
        verify(exactly = 2) { vedtakService.hentVedtak(vedtaksId = 3) }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal bruke beregning fra manuelt grunnlagsvedtak ved aldersjustering og beholde aldersjustert løpende beløp`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 5), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val manueltVedtak = opprettManueltBehandlingVedtakForBarn1(
            vedtaksid = 3,
            vedtakstidspunkt = LocalDateTime.of(2024, 3, 15, 10, 0),
            fom = YearMonth.of(2024, 5),
            beløp = BigDecimal(32450),
        )

        every { vedtakService.hentAlleStønaderForBidragspliktig(any()) } returns LøpendeBidragPeriodeResponse(
            listOf(
                LøpendeBidrag(
                    sak = Saksnummer(saksnummer),
                    type = Stønadstype.BIDRAG,
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    mottaker = Personident(personIdentBidragsmottaker),
                    periodeListe = listOf(
                        BidragPeriode(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 7), null),
                            vedtaksid = 11,
                            løpendeBeløp = BigDecimal(36000),
                            valutakode = "NOK",
                        ),
                    ),
                ),
            ),
        )
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns listOf(manueltVedtak)
        every { vedtakService.hentVedtak(vedtaksId = 11) } returns
            opprettAutomatiskVedtakDto(
                vedtaksid = 11,
                type = Vedtakstype.ALDERSJUSTERING,
                vedtakstidspunkt = LocalDateTime.of(2024, 7, 1, 8, 0),
                fom = YearMonth.of(2024, 7),
                beløp = BigDecimal(36000),
            )
        every { vedtakService.hentVedtak(vedtaksId = 3) } returns hentVedtak3().copy(vedtaksid = 3)

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            opprettOrkestratorRequestForAnnetBarn(beregningsperiode),
        )

        val periode = resultat.single().periodeListe.single()
        assertSoftly(periode) {
            løpendeBeløp shouldBe BigDecimal(36000)
            beregning.shouldNotBeNull()
            beregning.vedtaksid shouldBe 3
            beregning.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_0
            beregning.erVedtakKildeBBM shouldBe false
        }
        verify(exactly = 2) { vedtakService.hentVedtak(vedtaksId = 3) }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal falle tilbake til grunnlagsvedtak fra BBM når Bisys-aldersjustering mangler sluttberegning`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 5), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val manueltBbmVedtak = opprettManueltBbmVedtakForBarn1(
            vedtaksid = 1,
            søknadsid = "101",
            vedtakstidspunkt = LocalDateTime.of(2023, 5, 1, 10, 0),
            fom = YearMonth.of(2023, 5),
            beløp = BigDecimal(2500),
        )
        val bisysAldersjustering = opprettAutomatiskVedtakDto(
            vedtaksid = 12,
            type = Vedtakstype.ALDERSJUSTERING,
            vedtakstidspunkt = LocalDateTime.of(2024, 7, 1, 8, 0),
            fom = YearMonth.of(2024, 7),
            beløp = BigDecimal(3100),
            kildeapplikasjon = "bisys",
        )

        every { vedtakService.hentAlleStønaderForBidragspliktig(any()) } returns LøpendeBidragPeriodeResponse(
            listOf(
                LøpendeBidrag(
                    sak = Saksnummer(saksnummer),
                    type = Stønadstype.BIDRAG,
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    mottaker = Personident(personIdentBidragsmottaker),
                    periodeListe = listOf(
                        BidragPeriode(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 7), null),
                            vedtaksid = 12,
                            løpendeBeløp = BigDecimal(3100),
                            valutakode = "NOK",
                        ),
                    ),
                ),
            ),
        )
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns listOf(manueltBbmVedtak)
        every { vedtakService.hentVedtak(vedtaksId = 12) } returns bisysAldersjustering
        mockBeregningerFraBBM(
            listOf(
                BidragBeregningResponsDto.BidragBeregning(
                    periode = ÅrMånedsperiode(YearMonth.of(2023, 5), null),
                    saksnummer = saksnummer,
                    personidentBarn = Personident(personIdentSøknadsbarn1),
                    datoSøknad = SØKNAD_MOTTATT_DATO,
                    beregnetBeløp = BigDecimal(2500),
                    faktiskBeløp = BigDecimal(2500),
                    beløpSamvær = BigDecimal.ZERO,
                    stønadstype = Stønadstype.BIDRAG,
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                    vedtaksid = null,
                    erVedtakKildeBBM = true,
                ),
            ),
        )

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            opprettOrkestratorRequestForAnnetBarn(beregningsperiode),
        )

        val periode = resultat.single().periodeListe.single()
        assertSoftly(periode) {
            løpendeBeløp shouldBe BigDecimal(3100)
            beregning.shouldNotBeNull()
            beregning.vedtaksid shouldBe 1
            beregning.erVedtakKildeBBM shouldBe true
            beregning.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_2
        }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal velge grunnlagsvedtak før indeksregulering og ikke nyere etterfølgende manuelt vedtak`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 5), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val eldreBbmVedtak = opprettManueltBbmVedtakForBarn1(
            vedtaksid = 1,
            søknadsid = "101",
            vedtakstidspunkt = LocalDateTime.of(2023, 5, 1, 10, 0),
            fom = YearMonth.of(2023, 5),
            beløp = BigDecimal(2400),
        )
        val nyereBehandlingVedtak = opprettManueltBehandlingVedtakForBarn1(
            vedtaksid = 3,
            vedtakstidspunkt = LocalDateTime.of(2024, 9, 15, 10, 0),
            fom = YearMonth.of(2024, 10),
            beløp = BigDecimal(32450),
        )
        val indeksreguleringsVedtak = opprettAutomatiskVedtakDto(
            vedtaksid = 10,
            type = Vedtakstype.INDEKSREGULERING,
            vedtakstidspunkt = LocalDateTime.of(2024, 7, 1, 8, 0),
            fom = YearMonth.of(2024, 7),
            beløp = BigDecimal(2500),
        )

        every { vedtakService.hentAlleStønaderForBidragspliktig(any()) } returns LøpendeBidragPeriodeResponse(
            listOf(
                LøpendeBidrag(
                    sak = Saksnummer(saksnummer),
                    type = Stønadstype.BIDRAG,
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    mottaker = Personident(personIdentBidragsmottaker),
                    periodeListe = listOf(
                        BidragPeriode(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2024, 10)),
                            vedtaksid = 10,
                            løpendeBeløp = BigDecimal(2500),
                            valutakode = "NOK",
                        ),
                        BidragPeriode(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 10), null),
                            vedtaksid = 3,
                            løpendeBeløp = BigDecimal(32450),
                            valutakode = "NOK",
                        ),
                    ),
                ),
            ),
        )
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns listOf(eldreBbmVedtak, nyereBehandlingVedtak)
        every { vedtakService.hentVedtak(vedtaksId = 10) } returns indeksreguleringsVedtak
        every { vedtakService.hentVedtak(vedtaksId = 3) } returns hentVedtak3().copy(vedtaksid = 3)
        mockBeregningerFraBBM(
            listOf(
                BidragBeregningResponsDto.BidragBeregning(
                    periode = ÅrMånedsperiode(YearMonth.of(2023, 5), null),
                    saksnummer = saksnummer,
                    personidentBarn = Personident(personIdentSøknadsbarn1),
                    datoSøknad = SØKNAD_MOTTATT_DATO,
                    beregnetBeløp = BigDecimal(2400),
                    faktiskBeløp = BigDecimal(2400),
                    beløpSamvær = BigDecimal.ZERO,
                    stønadstype = Stønadstype.BIDRAG,
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                    vedtaksid = null,
                    erVedtakKildeBBM = true,
                ),
            ),
        )

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            opprettOrkestratorRequestForAnnetBarn(beregningsperiode),
        )

        val perioder = resultat.single().periodeListe
        perioder shouldHaveSize 2
        assertSoftly(perioder[0]) {
            løpendeBeløp shouldBe BigDecimal(2500)
            beregning.shouldNotBeNull()
            beregning.erVedtakKildeBBM shouldBe true
            beregning.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_2
        }
        assertSoftly(perioder[1]) {
            løpendeBeløp shouldBe BigDecimal(32450)
            beregning.shouldNotBeNull()
            beregning.vedtaksid shouldBe 3
            beregning.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_0
        }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal filtrere bort manuelle vedtak fattet etter gyldigTidspunkt ved historisk oppslag`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 5), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val gyldigTidspunkt = LocalDateTime.of(2024, 8, 1, 12, 0)
        val eldreBbmVedtak = opprettManueltBbmVedtakForBarn1(
            vedtaksid = 1,
            søknadsid = "101",
            vedtakstidspunkt = LocalDateTime.of(2023, 5, 1, 10, 0),
            fom = YearMonth.of(2023, 5),
            beløp = BigDecimal(2400),
        )
        val fremtidigBehandlingVedtak = opprettManueltBehandlingVedtakForBarn1(
            vedtaksid = 3,
            vedtakstidspunkt = LocalDateTime.of(2024, 9, 15, 10, 0),
            fom = YearMonth.of(2024, 5),
            beløp = BigDecimal(32450),
        )
        val indeksreguleringsVedtak = opprettAutomatiskVedtakDto(
            vedtaksid = 10,
            type = Vedtakstype.INDEKSREGULERING,
            vedtakstidspunkt = LocalDateTime.of(2024, 7, 1, 8, 0),
            fom = YearMonth.of(2024, 7),
            beløp = BigDecimal(2500),
        )

        val historiskeLøpendeBidrag = listOf(
            LøpendeBidrag(
                sak = Saksnummer(saksnummer),
                type = Stønadstype.BIDRAG,
                kravhaver = Personident(personIdentSøknadsbarn1),
                mottaker = Personident(personIdentBidragsmottaker),
                periodeListe = listOf(
                    BidragPeriode(
                        periode = ÅrMånedsperiode(YearMonth.of(2024, 7), null),
                        vedtaksid = 10,
                        løpendeBeløp = BigDecimal(2500),
                        valutakode = "NOK",
                    ),
                ),
            ),
        )
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns listOf(eldreBbmVedtak, fremtidigBehandlingVedtak)
        every { vedtakService.hentVedtak(vedtaksId = 10) } returns indeksreguleringsVedtak
        mockBeregningerFraBBM(
            listOf(
                BidragBeregningResponsDto.BidragBeregning(
                    periode = ÅrMånedsperiode(YearMonth.of(2023, 5), null),
                    saksnummer = saksnummer,
                    personidentBarn = Personident(personIdentSøknadsbarn1),
                    datoSøknad = SØKNAD_MOTTATT_DATO,
                    beregnetBeløp = BigDecimal(2400),
                    faktiskBeløp = BigDecimal(2400),
                    beløpSamvær = BigDecimal.ZERO,
                    stønadstype = Stønadstype.BIDRAG,
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                    vedtaksid = null,
                    erVedtakKildeBBM = true,
                ),
            ),
        )

        val resultat = hentLøpendeBidragService.hentLøpendeBidragMedBeregning(
            bpIdent = bidragspliktigIdent,
            løpendeBidrag = historiskeLøpendeBidrag,
            beregningsperiode = beregningsperiode,
            gyldigTidspunkt = gyldigTidspunkt,
        )

        val periode = resultat.single().periodeListe.single()
        assertSoftly(periode) {
            beregning.shouldNotBeNull()
            beregning.vedtaksid shouldBe 1
            beregning.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_2
        }
        verify(exactly = 0) { vedtakService.hentVedtak(vedtaksId = 3) }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal stoppe ved manuelt vedtak uten beregning og ikke falle tilbake til eldre beregnet vedtak ved indeksregulering`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 5), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val eldreBeregnetVedtak = opprettManueltBbmVedtakForBarn1(
            vedtaksid = 1,
            søknadsid = "101",
            vedtakstidspunkt = LocalDateTime.of(2023, 1, 10, 10, 0),
            fom = YearMonth.of(2023, 1),
            beløp = BigDecimal(2000),
        )
        val nyerePrivatAvtaleVedtak = opprettManueltBbmVedtakForBarn1(
            vedtaksid = 2,
            søknadsid = "102",
            vedtakstidspunkt = LocalDateTime.of(2024, 1, 10, 10, 0),
            fom = YearMonth.of(2024, 1),
            beløp = BigDecimal(2700),
        )
        val indeksreguleringsVedtak = opprettAutomatiskVedtakDto(
            vedtaksid = 10,
            type = Vedtakstype.INDEKSREGULERING,
            vedtakstidspunkt = LocalDateTime.of(2024, 7, 1, 8, 0),
            fom = YearMonth.of(2024, 7),
            beløp = BigDecimal(2800),
        )

        every { vedtakService.hentAlleStønaderForBidragspliktig(any()) } returns LøpendeBidragPeriodeResponse(
            listOf(
                LøpendeBidrag(
                    sak = Saksnummer(saksnummer),
                    type = Stønadstype.BIDRAG,
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    mottaker = Personident(personIdentBidragsmottaker),
                    periodeListe = listOf(
                        BidragPeriode(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 7), null),
                            vedtaksid = 10,
                            løpendeBeløp = BigDecimal(2800),
                            valutakode = "NOK",
                        ),
                    ),
                ),
            ),
        )
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns listOf(eldreBeregnetVedtak, nyerePrivatAvtaleVedtak)
        every { vedtakService.hentVedtak(vedtaksId = 10) } returns indeksreguleringsVedtak
        mockBeregningerFraBBM(
            beregningListe = listOf(
                BidragBeregningResponsDto.BidragBeregning(
                    periode = ÅrMånedsperiode(YearMonth.of(2023, 1), null),
                    saksnummer = saksnummer,
                    personidentBarn = Personident(personIdentSøknadsbarn1),
                    datoSøknad = SØKNAD_MOTTATT_DATO,
                    beregnetBeløp = BigDecimal(2000),
                    faktiskBeløp = BigDecimal(2000),
                    beløpSamvær = BigDecimal.ZERO,
                    stønadstype = Stønadstype.BIDRAG,
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                    vedtaksid = null,
                    erVedtakKildeBBM = true,
                ),
            ),
            erVedtakMedBeregning = { it.søknadsid != 102L },
        )

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            opprettOrkestratorRequestForAnnetBarn(beregningsperiode),
        )

        val periode = resultat.single().periodeListe.single()
        assertSoftly(periode) {
            løpendeBeløp shouldBe BigDecimal(2800)
            beregning.shouldBeNull()
        }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal velge tidligere manuelt vedtak som overlapper justert periode og ignorere nyere historisk vedtak ved indeksregulering`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val eldreLøpendeVedtak = opprettManueltBbmVedtakForBarn1(
            vedtaksid = 1,
            søknadsid = "101",
            vedtakstidspunkt = LocalDateTime.of(2023, 6, 1, 10, 0),
            fom = YearMonth.of(2023, 7),
            til = null,
            beløp = BigDecimal(2400),
        )
        val nyereHistoriskVedtak = opprettManueltBbmVedtakForBarn1(
            vedtaksid = 2,
            søknadsid = "102",
            vedtakstidspunkt = LocalDateTime.of(2024, 6, 15, 10, 0),
            fom = YearMonth.of(2024, 1),
            til = YearMonth.of(2024, 4),
            beløp = BigDecimal(9999),
        )
        val indeksreguleringsVedtak = opprettAutomatiskVedtakDto(
            vedtaksid = 10,
            type = Vedtakstype.INDEKSREGULERING,
            vedtakstidspunkt = LocalDateTime.of(2024, 7, 1, 8, 0),
            fom = YearMonth.of(2024, 7),
            beløp = BigDecimal(2500),
        )

        every { vedtakService.hentAlleStønaderForBidragspliktig(any()) } returns LøpendeBidragPeriodeResponse(
            listOf(
                LøpendeBidrag(
                    sak = Saksnummer(saksnummer),
                    type = Stønadstype.BIDRAG,
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    mottaker = Personident(personIdentBidragsmottaker),
                    periodeListe = listOf(
                        BidragPeriode(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 7), null),
                            vedtaksid = 10,
                            løpendeBeløp = BigDecimal(2500),
                            valutakode = "NOK",
                        ),
                    ),
                ),
            ),
        )
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns listOf(eldreLøpendeVedtak, nyereHistoriskVedtak)
        every { vedtakService.hentVedtak(vedtaksId = 10) } returns indeksreguleringsVedtak
        every { bbmConsumer.hentBeregningForSøknader(any()) } answers {
            val req = firstArg<HentBeregningForSøknaderRequest>()
            HentBeregningForSøknaderRespons(
                req.søknadListe.map { søknad ->
                    val beregning = when (søknad.søknadsid) {
                        101L -> BidragBeregningResponsDto.BidragBeregning(
                            periode = ÅrMånedsperiode(YearMonth.of(2023, 7), null),
                            saksnummer = saksnummer,
                            personidentBarn = Personident(personIdentSøknadsbarn1),
                            datoSøknad = SØKNAD_MOTTATT_DATO,
                            beregnetBeløp = BigDecimal(2400),
                            faktiskBeløp = BigDecimal(2400),
                            beløpSamvær = BigDecimal.ZERO,
                            stønadstype = Stønadstype.BIDRAG,
                            samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                            vedtaksid = null,
                            erVedtakKildeBBM = true,
                        )

                        else -> BidragBeregningResponsDto.BidragBeregning(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 1), YearMonth.of(2024, 4)),
                            saksnummer = saksnummer,
                            personidentBarn = Personident(personIdentSøknadsbarn1),
                            datoSøknad = SØKNAD_MOTTATT_DATO,
                            beregnetBeløp = BigDecimal(9999),
                            faktiskBeløp = BigDecimal(9999),
                            beløpSamvær = BigDecimal.ZERO,
                            stønadstype = Stønadstype.BIDRAG,
                            samværsklasse = Samværsklasse.SAMVÆRSKLASSE_4,
                            vedtaksid = null,
                            erVedtakKildeBBM = true,
                        )
                    }
                    BeregningForSøknad(
                        søknadsid = søknad.søknadsid,
                        erVedtakMedBeregning = true,
                        hendelseFunnet = true,
                        søknadMottattDato = SØKNAD_MOTTATT_DATO,
                        beregningListe = listOf(beregning),
                    )
                },
            )
        }

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            opprettOrkestratorRequestForAnnetBarn(beregningsperiode),
        )

        val periode = resultat.single().periodeListe.single()
        assertSoftly(periode) {
            løpendeBeløp shouldBe BigDecimal(2500)
            beregning.shouldNotBeNull()
            beregning.vedtaksid shouldBe 1
            beregning.beregnetBeløp shouldBe BigDecimal(2400)
            beregning.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_2
        }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal løse beregning via RESULTAT_FRA_VEDTAK for beholdt innkrevingsvedtak`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val innkrevingsvedtakForStønad = opprettManueltBehandlingVedtakForBarn1(
            vedtaksid = 50,
            vedtakstidspunkt = LocalDateTime.of(2024, 8, 1, 10, 0),
            fom = YearMonth.of(2024, 9),
            beløp = BigDecimal(32450),
            type = Vedtakstype.INNKREVING,
        )
        val innkrevingsvedtakDto = opprettAutomatiskVedtakDto(
            vedtaksid = 50,
            type = Vedtakstype.INNKREVING,
            kilde = Vedtakskilde.MANUELT,
            kildeapplikasjon = "bidrag-behandling",
            vedtakstidspunkt = LocalDateTime.of(2024, 8, 1, 10, 0),
            fom = YearMonth.of(2024, 9),
            beløp = BigDecimal(32450),
            grunnlagListe = listOf(
                GrunnlagDto(
                    referanse = "resultat_fra_vedtak_3",
                    type = Grunnlagstype.RESULTAT_FRA_VEDTAK,
                    innhold = POJONode(ResultatFraVedtakGrunnlag(vedtaksid = 3, vedtakstype = Vedtakstype.FASTSETTELSE)),
                ),
            ),
            periodeGrunnlagReferanser = listOf("resultat_fra_vedtak_3"),
        )

        every { vedtakService.hentAlleStønaderForBidragspliktig(any()) } returns LøpendeBidragPeriodeResponse(
            listOf(
                LøpendeBidrag(
                    sak = Saksnummer(saksnummer),
                    type = Stønadstype.BIDRAG,
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    mottaker = Personident(personIdentBidragsmottaker),
                    periodeListe = listOf(
                        BidragPeriode(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 9), null),
                            vedtaksid = 50,
                            løpendeBeløp = BigDecimal(32450),
                            valutakode = "NOK",
                        ),
                    ),
                ),
            ),
        )
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns listOf(innkrevingsvedtakForStønad)
        every { vedtakService.hentVedtak(vedtaksId = 50) } returns innkrevingsvedtakDto
        every { vedtakService.hentVedtak(vedtaksId = 3) } returns hentVedtak3().copy(vedtaksid = 3)

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            opprettOrkestratorRequestForAnnetBarn(beregningsperiode),
        )

        val periode = resultat.single().periodeListe.single()
        assertSoftly(periode) {
            periode.periode shouldBe ÅrMånedsperiode(YearMonth.of(2024, 9), YearMonth.of(2025, 6))
            beregning.shouldNotBeNull()
            beregning.vedtaksid shouldBe 3
            beregning.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_0
            beregning.beregnetBeløp shouldBe BigDecimal(32450)
        }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal beholde eldre manuelt vedtak som refereres av overlevende løpende periode selv om nyere tidsavgrenset vedtak stopper datofilteret`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val eldreLøpendeVedtak = opprettManueltBbmVedtakForBarn1(
            vedtaksid = 1,
            søknadsid = "101",
            vedtakstidspunkt = LocalDateTime.of(2023, 12, 1, 10, 0),
            fom = YearMonth.of(2024, 1),
            til = null,
            beløp = BigDecimal(2400),
        )
        val nyereTidsavgrensetVedtak = opprettManueltBbmVedtakForBarn1(
            vedtaksid = 2,
            søknadsid = "102",
            vedtakstidspunkt = LocalDateTime.of(2024, 6, 15, 10, 0),
            fom = YearMonth.of(2024, 6),
            til = YearMonth.of(2024, 9),
            beløp = BigDecimal(3100),
        )

        every { vedtakService.hentAlleStønaderForBidragspliktig(any()) } returns LøpendeBidragPeriodeResponse(
            listOf(
                LøpendeBidrag(
                    sak = Saksnummer(saksnummer),
                    type = Stønadstype.BIDRAG,
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    mottaker = Personident(personIdentBidragsmottaker),
                    periodeListe = listOf(
                        BidragPeriode(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 6), YearMonth.of(2024, 9)),
                            vedtaksid = 2,
                            løpendeBeløp = BigDecimal(3100),
                            valutakode = "NOK",
                        ),
                        BidragPeriode(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 9), null),
                            vedtaksid = 1,
                            løpendeBeløp = BigDecimal(2400),
                            valutakode = "NOK",
                        ),
                    ),
                ),
            ),
        )
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns listOf(eldreLøpendeVedtak, nyereTidsavgrensetVedtak)
        every { bbmConsumer.hentBeregningForSøknader(any()) } answers {
            val req = firstArg<HentBeregningForSøknaderRequest>()
            HentBeregningForSøknaderRespons(
                req.søknadListe.map { søknad ->
                    val beregning = when (søknad.søknadsid) {
                        101L -> BidragBeregningResponsDto.BidragBeregning(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 1), null),
                            saksnummer = saksnummer,
                            personidentBarn = Personident(personIdentSøknadsbarn1),
                            datoSøknad = SØKNAD_MOTTATT_DATO,
                            beregnetBeløp = BigDecimal(2400),
                            faktiskBeløp = BigDecimal(2400),
                            beløpSamvær = BigDecimal.ZERO,
                            stønadstype = Stønadstype.BIDRAG,
                            samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                            vedtaksid = null,
                            erVedtakKildeBBM = true,
                        )

                        else -> BidragBeregningResponsDto.BidragBeregning(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 6), YearMonth.of(2024, 9)),
                            saksnummer = saksnummer,
                            personidentBarn = Personident(personIdentSøknadsbarn1),
                            datoSøknad = SØKNAD_MOTTATT_DATO,
                            beregnetBeløp = BigDecimal(3100),
                            faktiskBeløp = BigDecimal(3100),
                            beløpSamvær = BigDecimal.ZERO,
                            stønadstype = Stønadstype.BIDRAG,
                            samværsklasse = Samværsklasse.SAMVÆRSKLASSE_3,
                            vedtaksid = null,
                            erVedtakKildeBBM = true,
                        )
                    }
                    BeregningForSøknad(
                        søknadsid = søknad.søknadsid,
                        erVedtakMedBeregning = true,
                        hendelseFunnet = true,
                        søknadMottattDato = SØKNAD_MOTTATT_DATO,
                        beregningListe = listOf(beregning),
                    )
                },
            )
        }

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            opprettOrkestratorRequestForAnnetBarn(beregningsperiode),
        )

        val periodeListe = resultat.single().periodeListe
        periodeListe shouldHaveSize 2
        assertSoftly(periodeListe[0]) {
            periode shouldBe ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2024, 9))
            beregning.shouldNotBeNull()
            beregning.vedtaksid shouldBe 2
            beregning.beregnetBeløp shouldBe BigDecimal(3100)
            beregning.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_3
        }
        assertSoftly(periodeListe[1]) {
            periode shouldBe ÅrMånedsperiode(YearMonth.of(2024, 9), YearMonth.of(2025, 6))
            beregning.shouldNotBeNull()
            beregning.vedtaksid shouldBe 1
            beregning.beregnetBeløp shouldBe BigDecimal(2400)
            beregning.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_1
        }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal løse beregning via RESULTAT_FRA_VEDTAK når orkestrert vedtak peker på indeksregulering`() {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 6))
        val bidragspliktigIdent = Personident(personIdentBidragspliktig)
        val eldreManueltVedtak = opprettManueltBehandlingVedtakForBarn1(
            vedtaksid = 3,
            vedtakstidspunkt = LocalDateTime.of(2023, 6, 1, 10, 0),
            fom = YearMonth.of(2023, 7),
            beløp = BigDecimal(32450),
        )
        val nyereHistoriskVedtak = opprettManueltBehandlingVedtakForBarn1(
            vedtaksid = 4,
            vedtakstidspunkt = LocalDateTime.of(2024, 6, 15, 10, 0),
            fom = YearMonth.of(2024, 1),
            til = YearMonth.of(2024, 4),
            beløp = BigDecimal(9999),
        )
        val indeksreguleringsVedtak = opprettAutomatiskVedtakDto(
            vedtaksid = 10,
            type = Vedtakstype.INDEKSREGULERING,
            vedtakstidspunkt = LocalDateTime.of(2024, 7, 1, 8, 0),
            fom = YearMonth.of(2024, 7),
            beløp = BigDecimal(33500),
        )
        val orkestrertVedtakForStønad = opprettManueltBehandlingVedtakForBarn1(
            vedtaksid = 60,
            vedtakstidspunkt = LocalDateTime.of(2024, 8, 1, 10, 0),
            fom = YearMonth.of(2024, 7),
            beløp = BigDecimal(33500),
            type = Vedtakstype.KLAGE,
        )
        val orkestrertVedtakDto = opprettAutomatiskVedtakDto(
            vedtaksid = 60,
            type = Vedtakstype.KLAGE,
            kilde = Vedtakskilde.MANUELT,
            kildeapplikasjon = "bidrag-behandling",
            vedtakstidspunkt = LocalDateTime.of(2024, 8, 1, 10, 0),
            fom = YearMonth.of(2024, 7),
            beløp = BigDecimal(33500),
            grunnlagListe = listOf(
                GrunnlagDto(
                    referanse = "resultat_fra_vedtak_10",
                    type = Grunnlagstype.RESULTAT_FRA_VEDTAK,
                    innhold = POJONode(ResultatFraVedtakGrunnlag(vedtaksid = 10, vedtakstype = Vedtakstype.INDEKSREGULERING)),
                ),
            ),
            periodeGrunnlagReferanser = listOf("resultat_fra_vedtak_10"),
        )

        every { vedtakService.hentAlleStønaderForBidragspliktig(any()) } returns LøpendeBidragPeriodeResponse(
            listOf(
                LøpendeBidrag(
                    sak = Saksnummer(saksnummer),
                    type = Stønadstype.BIDRAG,
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    mottaker = Personident(personIdentBidragsmottaker),
                    periodeListe = listOf(
                        BidragPeriode(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 7), null),
                            vedtaksid = 60,
                            løpendeBeløp = BigDecimal(33500),
                            valutakode = "NOK",
                        ),
                    ),
                ),
            ),
        )
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns listOf(
            eldreManueltVedtak,
            nyereHistoriskVedtak,
            orkestrertVedtakForStønad,
        )
        every { vedtakService.hentVedtak(vedtaksId = 60) } returns orkestrertVedtakDto
        every { vedtakService.hentVedtak(vedtaksId = 10) } returns indeksreguleringsVedtak
        every { vedtakService.hentVedtak(vedtaksId = 3) } returns hentVedtak3().copy(vedtaksid = 3)

        val resultat = hentLøpendeBidragService.hentLøpendeBidragForBehandling(
            bidragspliktigIdent,
            beregningsperiode,
            opprettOrkestratorRequestForAnnetBarn(beregningsperiode),
        )

        val periode = resultat.single().periodeListe.single()
        assertSoftly(periode) {
            periode.periode shouldBe ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 6))
            løpendeBeløp shouldBe BigDecimal(33500)
            beregning.shouldNotBeNull()
            beregning.vedtaksid shouldBe 3
            beregning.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_0
            beregning.beregnetBeløp shouldBe BigDecimal(32450)
        }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal hente beregning fra vedtaket før når perioden har uendret bidrag`() {
        val vedtakFør = opprettManueltBehandlingVedtakForBarn1(3, LocalDateTime.of(2024, 1, 1, 10, 0), YearMonth.of(2024, 1), BigDecimal(32450))
        val vedtakMedUendretBidrag = opprettManueltBehandlingVedtakForBarn1(50, LocalDateTime.of(2024, 8, 1, 10, 0), YearMonth.of(2024, 9), BigDecimal(32450))
            .medUendretBidrag()
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns listOf(vedtakMedUendretBidrag, vedtakFør)
        every { vedtakService.hentVedtak(vedtaksId = 50) } returns opprettVedtakDtoMedUendretBidrag(50, LocalDateTime.of(2024, 8, 1, 10, 0))
        every { vedtakService.hentVedtak(vedtaksId = 3) } returns hentVedtak3().copy(vedtaksid = 3)

        val periode = hentLøpendePeriodeForBarn1(vedtaksid = 50)

        assertSoftly(periode) {
            beregning.shouldNotBeNull()
            beregning.vedtaksid shouldBe 3
            beregning.beregnetBeløp shouldBe BigDecimal(32450)
        }
    }

    @Test
    @Suppress("NonAsciiCharacters")
    fun `skal hente beregning fra vedtaket før det omgjorte vedtaket når omgjøringen har uendret bidrag`() {
        val vedtakFør = opprettManueltBehandlingVedtakForBarn1(3, LocalDateTime.of(2024, 1, 1, 10, 0), YearMonth.of(2024, 1), BigDecimal(32450))
        val omgjortVedtak = opprettManueltBehandlingVedtakForBarn1(40, LocalDateTime.of(2024, 6, 1, 10, 0), YearMonth.of(2024, 9), BigDecimal(40000))
        val omgjøringMedUendretBidrag =
            opprettManueltBehandlingVedtakForBarn1(50, LocalDateTime.of(2024, 8, 1, 10, 0), YearMonth.of(2024, 9), BigDecimal(32450))
                .medUendretBidrag(omgjørVedtakId = 40)
        every { vedtakService.finnAlleManuelleVedtakForBp(any()) } returns listOf(omgjøringMedUendretBidrag, omgjortVedtak, vedtakFør)
        every { vedtakService.hentVedtak(vedtaksId = 50) } returns opprettVedtakDtoMedUendretBidrag(50, LocalDateTime.of(2024, 8, 1, 10, 0))
        every { vedtakService.hentVedtak(vedtaksId = 40) } returns hentVedtak3().copy(vedtaksid = 40)
        every { vedtakService.hentVedtak(vedtaksId = 3) } returns hentVedtak3().copy(vedtaksid = 3)

        val periode = hentLøpendePeriodeForBarn1(vedtaksid = 50)

        periode.beregning.shouldNotBeNull().vedtaksid shouldBe 3
    }

    private fun VedtakForStønad.medUendretBidrag(omgjørVedtakId: Int? = null) = copy(
        stønadsendring = stønadsendring.copy(
            omgjørVedtakId = omgjørVedtakId,
            periodeListe = stønadsendring.periodeListe.map { it.copy(resultatkode = "UEB") },
        ),
    )

    private fun opprettVedtakDtoMedUendretBidrag(vedtaksid: Int, vedtakstidspunkt: LocalDateTime): VedtakDto {
        val vedtak = opprettAutomatiskVedtakDto(
            vedtaksid = vedtaksid,
            type = Vedtakstype.ENDRING,
            kilde = Vedtakskilde.MANUELT,
            kildeapplikasjon = "bidrag-behandling",
            vedtakstidspunkt = vedtakstidspunkt,
            fom = YearMonth.of(2024, 9),
            beløp = BigDecimal(32450),
        )
        return vedtak.copy(
            stønadsendringListe = vedtak.stønadsendringListe.map { stønadsendring ->
                stønadsendring.copy(periodeListe = stønadsendring.periodeListe.map { it.copy(resultatkode = "UEB") })
            },
        )
    }

    private fun hentLøpendePeriodeForBarn1(vedtaksid: Int): LøpendeBidragPeriodeMedBeregning {
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 6))
        every { vedtakService.hentAlleStønaderForBidragspliktig(any()) } returns LøpendeBidragPeriodeResponse(
            listOf(
                LøpendeBidrag(
                    sak = Saksnummer(saksnummer),
                    type = Stønadstype.BIDRAG,
                    kravhaver = Personident(personIdentSøknadsbarn1),
                    mottaker = Personident(personIdentBidragsmottaker),
                    periodeListe = listOf(
                        BidragPeriode(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 9), null),
                            vedtaksid = vedtaksid,
                            løpendeBeløp = BigDecimal(32450),
                            valutakode = "NOK",
                        ),
                    ),
                ),
            ),
        )
        return hentLøpendeBidragService
            .hentLøpendeBidragForBehandling(
                Personident(personIdentBidragspliktig),
                beregningsperiode,
                opprettOrkestratorRequestForAnnetBarn(beregningsperiode),
            ).single()
            .periodeListe
            .single()
    }
    private fun opprettOrkestratorRequestForAnnetBarn(beregningsperiode: ÅrMånedsperiode): BidragsberegningOrkestratorRequestV2 {
        val annetBarnReferanse = "person_PERSON_SØKNADSBARN_$personIdentAnnetbarn"
        return BidragsberegningOrkestratorRequestV2(
            beregningsperiode = beregningsperiode,
            beregningBarn = listOf(
                BeregningGrunnlagV2(
                    søknadsbarnreferanse = annetBarnReferanse,
                    periode = beregningsperiode,
                    beregningsperiode = beregningsperiode,
                    virkningstidspunkt = beregningsperiode.fom,
                    opphørsdato = null,
                    stønadstype = Stønadstype.BIDRAG,
                    erDirekteAvslag = false,
                    omgjøringOrkestratorGrunnlag = null,
                ),
            ),
            grunnlagsliste = opprettGrunnlagsobjektForSøknadsbarn(mapOf(Personident(personIdentAnnetbarn) to annetBarnReferanse)) +
                opprettGrunnlagobjektForBidragspliktig(personIdentBidragspliktig),
        )
    }

    private fun opprettManueltBehandlingVedtakForBarn1(
        vedtaksid: Int,
        vedtakstidspunkt: LocalDateTime,
        fom: YearMonth,
        beløp: BigDecimal,
        til: YearMonth? = null,
        type: Vedtakstype = Vedtakstype.FASTSETTELSE,
    ) = VedtakForStønad(
        vedtaksid = vedtaksid,
        type = type,
        kilde = Vedtakskilde.MANUELT,
        vedtakstidspunkt = vedtakstidspunkt,
        behandlingsreferanser = listOf(
            BehandlingsreferanseDto(kilde = BehandlingsrefKilde.BEHANDLING_ID, referanse = "33"),
        ),
        kildeapplikasjon = "bidrag-behandling",
        stønadsendring = StønadsendringDto(
            type = Stønadstype.BIDRAG,
            sak = Saksnummer(saksnummer),
            skyldner = Personident(personIdentBidragspliktig),
            kravhaver = Personident(personIdentSøknadsbarn1),
            mottaker = Personident(personIdentBidragsmottaker),
            førsteIndeksreguleringsår = null,
            innkreving = Innkrevingstype.MED_INNKREVING,
            beslutning = Beslutningstype.ENDRING,
            omgjørVedtakId = null,
            eksternReferanse = null,
            grunnlagReferanseListe = emptyList(),
            sisteVedtaksid = null,
            periodeListe = listOf(
                VedtakPeriodeDto(
                    periode = ÅrMånedsperiode(fom, til),
                    beløp = beløp,
                    valutakode = "NOK",
                    resultatkode = "KBB",
                    delytelseId = null,
                    grunnlagReferanseListe = emptyList(),
                ),
            ),
        ),
    )

    private fun opprettManueltBbmVedtakForBarn1(
        vedtaksid: Int,
        søknadsid: String,
        vedtakstidspunkt: LocalDateTime,
        fom: YearMonth,
        beløp: BigDecimal,
        til: YearMonth? = null,
    ) = VedtakForStønad(
        vedtaksid = vedtaksid,
        type = Vedtakstype.FASTSETTELSE,
        kilde = Vedtakskilde.MANUELT,
        vedtakstidspunkt = vedtakstidspunkt,
        behandlingsreferanser = listOf(
            BehandlingsreferanseDto(kilde = BehandlingsrefKilde.BISYS_SØKNAD, referanse = søknadsid),
        ),
        kildeapplikasjon = "bisys",
        stønadsendring = StønadsendringDto(
            type = Stønadstype.BIDRAG,
            sak = Saksnummer(saksnummer),
            skyldner = Personident(personIdentBidragspliktig),
            kravhaver = Personident(personIdentSøknadsbarn1),
            mottaker = Personident(personIdentBidragsmottaker),
            førsteIndeksreguleringsår = null,
            innkreving = Innkrevingstype.MED_INNKREVING,
            beslutning = Beslutningstype.ENDRING,
            omgjørVedtakId = null,
            eksternReferanse = null,
            grunnlagReferanseListe = emptyList(),
            sisteVedtaksid = null,
            periodeListe = listOf(
                VedtakPeriodeDto(
                    periode = ÅrMånedsperiode(fom, til),
                    beløp = beløp,
                    valutakode = "NOK",
                    resultatkode = "KBB",
                    delytelseId = null,
                    grunnlagReferanseListe = emptyList(),
                ),
            ),
        ),
    )

    private fun opprettAutomatiskVedtakDto(
        vedtaksid: Int,
        type: Vedtakstype,
        vedtakstidspunkt: LocalDateTime,
        fom: YearMonth,
        beløp: BigDecimal,
        kilde: Vedtakskilde = Vedtakskilde.AUTOMATISK,
        kildeapplikasjon: String = "bidrag-automatisk-jobb",
        grunnlagListe: List<GrunnlagDto> = emptyList(),
        periodeGrunnlagReferanser: List<String> = emptyList(),
    ) = VedtakDto(
        vedtaksid = vedtaksid,
        kilde = kilde,
        type = type,
        opprettetAv = "srvbidrag",
        opprettetAvNavn = null,
        kildeapplikasjon = kildeapplikasjon,
        vedtakstidspunkt = vedtakstidspunkt,
        enhetsnummer = null,
        innkrevingUtsattTilDato = null,
        fastsattILand = null,
        opprettetTidspunkt = vedtakstidspunkt,
        engangsbeløpListe = emptyList(),
        behandlingsreferanseListe = emptyList(),
        grunnlagListe = grunnlagListe,
        unikReferanse = null,
        stønadsendringListe = listOf(
            StønadsendringDto(
                type = Stønadstype.BIDRAG,
                kravhaver = Personident(personIdentSøknadsbarn1),
                mottaker = Personident(personIdentBidragsmottaker),
                skyldner = Personident(personIdentBidragspliktig),
                sak = Saksnummer(saksnummer),
                førsteIndeksreguleringsår = null,
                innkreving = Innkrevingstype.MED_INNKREVING,
                beslutning = Beslutningstype.ENDRING,
                omgjørVedtakId = null,
                eksternReferanse = null,
                grunnlagReferanseListe = emptyList(),
                sisteVedtaksid = null,
                periodeListe = listOf(
                    VedtakPeriodeDto(
                        periode = ÅrMånedsperiode(fom, null),
                        resultatkode = "KBB",
                        beløp = beløp,
                        delytelseId = null,
                        valutakode = "NOK",
                        grunnlagReferanseListe = periodeGrunnlagReferanser,
                    ),
                ),
            ),
        ),
    )

    private fun List<LøpendeBidragMedBeregning>.beregninger() = flatMap { løpendeBidrag -> løpendeBidrag.periodeListe.mapNotNull { it.beregning } }.distinct()

    // Etterligner BBM: returnerer ett element per søknad i forespørselen, med beregninger for samme sak, barn og stønadstype
    private fun mockBeregningerFraBBM(
        beregningListe: List<BidragBeregningResponsDto.BidragBeregning>,
        erVedtakMedBeregning: (HentBeregningForSøknad) -> Boolean = { true },
        hendelseFunnet: (HentBeregningForSøknad) -> Boolean = { true },
        datoSøknadIBeregning: LocalDate = SØKNAD_MOTTATT_DATO,
    ) {
        every { bbmConsumer.hentBeregningForSøknader(any()) } answers {
            HentBeregningForSøknaderRespons(
                firstArg<HentBeregningForSøknaderRequest>().søknadListe.map { søknad ->
                    BeregningForSøknad(
                        søknadsid = søknad.søknadsid,
                        søknadMottattDato = SØKNAD_MOTTATT_DATO,
                        erVedtakMedBeregning = erVedtakMedBeregning(søknad),
                        hendelseFunnet = hendelseFunnet(søknad),
                        beregningListe = beregningListe
                            .filter {
                                it.saksnummer == søknad.saksnummer &&
                                    it.personidentBarn == søknad.personidentBarn &&
                                    it.stønadstype == søknad.stønadstype
                            }.map { it.copy(datoSøknad = datoSøknadIBeregning) },
                    )
                },
            )
        }
    }

    companion object {
        private val SØKNAD_MOTTATT_DATO = LocalDate.parse("2024-06-15")
    }
}
