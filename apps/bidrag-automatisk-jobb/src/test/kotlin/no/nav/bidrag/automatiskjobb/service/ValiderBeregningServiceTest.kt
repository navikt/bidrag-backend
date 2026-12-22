package no.nav.bidrag.automatiskjobb.service

import com.fasterxml.jackson.databind.node.POJONode
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import no.nav.bidrag.automatiskjobb.consumer.BidragBeløpshistorikkConsumer
import no.nav.bidrag.automatiskjobb.consumer.BidragVedtakConsumer
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.HentLøpendeBidragService
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragMedBeregning
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragPeriodeMedBeregning
import no.nav.bidrag.beregn.særbidrag.BeregnSærbidragApi
import no.nav.bidrag.domene.enums.beregning.Resultatkode
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.enums.vedtak.Beslutningstype
import no.nav.bidrag.domene.enums.vedtak.Engangsbeløptype
import no.nav.bidrag.domene.enums.vedtak.Innkrevingstype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.Vedtakskilde
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.organisasjon.Enhetsnummer
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.belopshistorikk.request.HentStønadHistoriskRequest
import no.nav.bidrag.transport.behandling.belopshistorikk.response.BidragPeriode
import no.nav.bidrag.transport.behandling.belopshistorikk.response.LøpendeBidrag
import no.nav.bidrag.transport.behandling.belopshistorikk.response.StønadDto
import no.nav.bidrag.transport.behandling.belopshistorikk.response.StønadPeriodeDto
import no.nav.bidrag.transport.behandling.beregning.felles.BeregnGrunnlag
import no.nav.bidrag.transport.behandling.beregning.felles.BidragBeregningResponsDto
import no.nav.bidrag.transport.behandling.beregning.særbidrag.BeregnetSærbidragResultat
import no.nav.bidrag.transport.behandling.beregning.særbidrag.ResultatBeregning
import no.nav.bidrag.transport.behandling.beregning.særbidrag.ResultatPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.BeregnetBidragPerBarn
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragTilFordelingLøpendeBidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragspliktigesBeregnedeTotalbidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.Person
import no.nav.bidrag.transport.behandling.felles.grunnlag.UtgiftDirekteBetaltGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.VirkningstidspunktGrunnlag
import no.nav.bidrag.transport.behandling.vedtak.response.EngangsbeløpDto
import no.nav.bidrag.transport.behandling.vedtak.response.StønadsendringDto
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakDto
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakPeriodeDto
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidrag as LøpendeBidragGrunnlagItem

class ValiderBeregningServiceTest {
    private val bidragVedtakConsumer: BidragVedtakConsumer = mockk()
    private val bidragBeløpshistorikkConsumer: BidragBeløpshistorikkConsumer = mockk()
    private val hentLøpendeBidragService: HentLøpendeBidragService = mockk()
    private val validerBidragBeregningService: ValiderBidragBeregningService = mockk()
    private val beregnSærbidragApi: BeregnSærbidragApi = mockk()
    private val persistenceService: ValiderBeregningPersistenceService = mockk(relaxed = true)
    private lateinit var service: ValiderBeregningService

    @BeforeEach
    fun setup() {
        every { validerBidragBeregningService.beregnPåNytt(any(), any()) } returns ValiderBidragBeregningService.NyBeregningResultat()
        every { validerBidragBeregningService.finnBeregningsavvik(any()) } returns emptyList()
        every { beregnSærbidragApi.beregn(any(), any()) } returns opprettSærbidragResultat(
            beløp = BigDecimal("2500.00"),
            resultatkode = Resultatkode.SÆRBIDRAG_INNVILGET,
        )
        service = ValiderBeregningService(
            bidragVedtakConsumer = bidragVedtakConsumer,
            bidragBeløpshistorikkConsumer = bidragBeløpshistorikkConsumer,
            hentLøpendeBidragService = hentLøpendeBidragService,
            validerBidragBeregningService = validerBidragBeregningService,
            persistenceService = persistenceService,
            beregnSærbidragApi = beregnSærbidragApi,
        )
    }

    @Test
    fun `skal hente historisk stønad med gyldigTidspunkt og rapportere avvik i samværsklasse`() {
        // Given
        val bpIdent = Personident("11111111111")
        val løpendeBarnIdent = Personident("22222222222")
        val søknadsbarnIdent = Personident("33333333333")
        val mottakerIdent = Personident("44444444444")
        val vedtakstidspunkt = LocalDateTime.of(2025, 2, 1, 12, 0)
        val vedtak = opprettVedtak(
            vedtaksid = 100,
            saksnummer = "2400001",
            bpIdent = bpIdent,
            søknadsbarnIdent = søknadsbarnIdent,
            løpendeBarnIdent = løpendeBarnIdent,
            løpendePeriode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 6)),
            gammelSamværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
            vedtakstidspunkt = vedtakstidspunkt,
        )

        val historiskStønad = opprettHistoriskStønad(
            sak = "2300009",
            bpIdent = bpIdent,
            kravhaver = løpendeBarnIdent,
            mottaker = mottakerIdent,
            periode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
            vedtaksid = 55,
            vedtakstidspunkt = vedtakstidspunkt,
        )

        every {
            bidragBeløpshistorikkConsumer.hentHistoriskeStønader(
                HentStønadHistoriskRequest(
                    type = Stønadstype.BIDRAG,
                    sak = Saksnummer("2300009"),
                    skyldner = bpIdent,
                    kravhaver = løpendeBarnIdent,
                    gyldigTidspunkt = vedtakstidspunkt.minusSeconds(1),
                ),
            )
        } returns historiskStønad

        val forventetHistoriskLøpendeBidrag = listOf(
            LøpendeBidrag(
                sak = Saksnummer("2300009"),
                type = Stønadstype.BIDRAG,
                kravhaver = løpendeBarnIdent,
                mottaker = mottakerIdent,
                periodeListe = listOf(
                    BidragPeriode(
                        periode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
                        vedtaksid = 55,
                        løpendeBeløp = BigDecimal("3000.00"),
                        valutakode = "NOK",
                    ),
                ),
            ),
        )

        every {
            hentLøpendeBidragService.hentLøpendeBidragMedBeregning(
                bpIdent = bpIdent,
                løpendeBidrag = forventetHistoriskLøpendeBidrag,
                beregningsperiode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 6)),
                gyldigTidspunkt = vedtakstidspunkt.minusSeconds(1),
            )
        } returns listOf(
            LøpendeBidragMedBeregning(
                sak = Saksnummer("2300009"),
                type = Stønadstype.BIDRAG,
                kravhaver = løpendeBarnIdent,
                periodeListe = listOf(
                    LøpendeBidragPeriodeMedBeregning(
                        periode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 6)),
                        løpendeBeløp = BigDecimal("3000.00"),
                        valutakode = "NOK",
                        beregning = BidragBeregningResponsDto.BidragBeregning(
                            periode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 6)),
                            saksnummer = "2300009",
                            personidentBarn = løpendeBarnIdent,
                            datoSøknad = LocalDate.of(2024, 12, 1),
                            beregnetBeløp = BigDecimal("3000.00"),
                            faktiskBeløp = BigDecimal("3000.00"),
                            beløpSamvær = BigDecimal.ZERO,
                            stønadstype = Stønadstype.BIDRAG,
                            samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                            vedtaksid = 55,
                        ),
                        periodeVedtaksid = 55,
                    ),
                ),
            ),
        )

        val nyBeregningResultat = ValiderBidragBeregningService.NyBeregningResultat(
            beregningsperiode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 6)),
            søknadsbarnIdentPerReferanse = mapOf("person_søknadsbarn" to søknadsbarnIdent.verdi),
        )
        every {
            validerBidragBeregningService.beregnPåNytt(vedtak, any())
        } returns nyBeregningResultat
        every {
            validerBidragBeregningService.finnBeregningsavvik(nyBeregningResultat)
        } returns listOf(
            ValiderBidragBeregningService.Beregningsavvik(
                periode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 6)),
                søknadsbarnReferanse = "person_søknadsbarn",
                evnesprekkVedtak = false,
                erRevurderingsbarn = false,
                evnesprekkNyBeregning = false,
                beløpVedtak = BigDecimal("2500.00"),
                beløpNyBeregning = BigDecimal("2500.00"),
                beløpDiff = BigDecimal("0.00"),
                løpendeBidragVedtak = listOf(
                    opprettLøpendeBidragResultat(
                        samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                        samværsfradrag = BigDecimal("1200.00"),
                        sum = BigDecimal("4200.00"),
                    ),
                ),
                løpendeBidragNyBeregning = listOf(
                    opprettLøpendeBidragResultat(
                        samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                        samværsfradrag = BigDecimal("500.00"),
                        sum = BigDecimal("3500.00"),
                    ),
                ),
                sumBeregnetTotalbidragVedtak = BigDecimal("4200.00"),
                sumBeregnetTotalbidragNyBeregning = BigDecimal("3500.00"),
                sumBeregnetTotalbidragDiff = BigDecimal("-700.00"),
                harAvvik = true,
            ),
        )

        // When
        val avvik = service.validerBidragVedtak(vedtak).avvik

        // Then
        avvik.shouldHaveSize(1)
        val rad = avvik.first()
        rad.saksnummer shouldBe "2400001"
        rad.barnIdent shouldBe søknadsbarnIdent.verdi
        rad.stønadstype shouldBe Stønadstype.BIDRAG
        rad.periode shouldBe ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 6))
        rad.gjeldendeVedtak.løpendeBidragAndreBarn.single().vedtaksid shouldBe 55
        rad.gjeldendeVedtak.løpendeBidragAndreBarn.single().løpendeBidrag shouldBe BigDecimal("3000.00")
        rad.gjeldendeVedtak.løpendeBidragAndreBarn.single().samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_2
        rad.nyBeregning.løpendeBidragAndreBarn.single().samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_1
        rad.gjeldendeVedtak.sumBeregnetTotalbidrag shouldBe BigDecimal("4200.00")
        rad.nyBeregning.sumBeregnetTotalbidrag shouldBe BigDecimal("3500.00")
        rad.sumBeregnetTotalbidragDiff shouldBe BigDecimal("-700.00")
    }

    @Test
    fun `skal returnere tom liste når samværsklasse er lik`() {
        // Given
        val bpIdent = Personident("11111111111")
        val løpendeBarnIdent = Personident("22222222222")
        val søknadsbarnIdent = Personident("33333333333")
        val vedtakstidspunkt = LocalDateTime.of(2025, 2, 1, 12, 0)
        val vedtak = opprettVedtak(
            vedtaksid = 101,
            saksnummer = "2400002",
            bpIdent = bpIdent,
            søknadsbarnIdent = søknadsbarnIdent,
            løpendeBarnIdent = løpendeBarnIdent,
            løpendePeriode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
            gammelSamværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
            vedtakstidspunkt = vedtakstidspunkt,
        )

        every {
            bidragBeløpshistorikkConsumer.hentHistoriskeStønader(any())
        } returns opprettHistoriskStønad(
            sak = "2300009",
            bpIdent = bpIdent,
            kravhaver = løpendeBarnIdent,
            mottaker = Personident("44444444444"),
            periode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
            vedtaksid = 55,
            vedtakstidspunkt = vedtakstidspunkt,
        )

        every {
            hentLøpendeBidragService.hentLøpendeBidragMedBeregning(eq(bpIdent), any(), any(), eq(vedtakstidspunkt.minusSeconds(1)))
        } returns listOf(
            LøpendeBidragMedBeregning(
                sak = Saksnummer("2300009"),
                type = Stønadstype.BIDRAG,
                kravhaver = løpendeBarnIdent,
                periodeListe = listOf(
                    LøpendeBidragPeriodeMedBeregning(
                        periode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
                        løpendeBeløp = BigDecimal("3000.00"),
                        valutakode = "NOK",
                        beregning = BidragBeregningResponsDto.BidragBeregning(
                            periode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
                            saksnummer = "2300009",
                            personidentBarn = løpendeBarnIdent,
                            datoSøknad = LocalDate.of(2024, 12, 1),
                            beregnetBeløp = BigDecimal("3000.00"),
                            faktiskBeløp = BigDecimal("3000.00"),
                            beløpSamvær = BigDecimal.ZERO,
                            stønadstype = Stønadstype.BIDRAG,
                            samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                            vedtaksid = 55,
                        ),
                        periodeVedtaksid = 55,
                    ),
                ),
            ),
        )

        every {
            validerBidragBeregningService.beregnPåNytt(vedtak, any())
        } returns ValiderBidragBeregningService.NyBeregningResultat(
            beregningsperiode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
            nyGrunnlagListe = listOf(
                GrunnlagDto(
                    referanse = "lopende_bidrag_ny_1",
                    type = Grunnlagstype.LØPENDE_BIDRAG_PERIODE,
                    gjelderReferanse = "person_bp",
                    gjelderBarnReferanse = "person_barn_bp",
                    innhold = POJONode(
                        LøpendeBidragPeriode(
                            periode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
                            saksnummer = Saksnummer("2300009"),
                            stønadstype = Stønadstype.BIDRAG,
                            løpendeBeløp = BigDecimal("3000.00"),
                            valutakode = Valutakode.NOK,
                            samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                            beregnetBeløp = BigDecimal("3000.00"),
                            faktiskBeløp = BigDecimal("3000.00"),
                            vedtaksid = 55,
                        ),
                    ),
                ),
                GrunnlagDto(
                    referanse = "delberegning_bidrag_til_fordeling_ny_1",
                    type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG,
                    gjelderReferanse = "person_bp",
                    gjelderBarnReferanse = "person_barn_bp",
                    grunnlagsreferanseListe = listOf("lopende_bidrag_ny_1"),
                    innhold = POJONode(
                        DelberegningBidragTilFordelingLøpendeBidrag(
                            periode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
                            valutakode = Valutakode.NOK,
                            reduksjonUnderholdskostnad = BigDecimal.ZERO,
                            samværsfradrag = BigDecimal("1200.00"),
                            bidragTilFordeling = BigDecimal("4200.00"),
                            bidragTilFordelingNOK = BigDecimal("4200.00"),
                        ),
                    ),
                ),
            ),
        )

        // When
        val avvik = service.validerBidragVedtak(vedtak).avvik

        // Then
        avvik.shouldBeEmpty()
        verify(exactly = 1) { validerBidragBeregningService.beregnPåNytt(vedtak, any()) }
    }

    @Test
    fun `skal bruke opprettetTidspunkt når vedtakstidspunkt er null og håndtere manglende ny samværsklasse`() {
        // Given
        val bpIdent = Personident("11111111111")
        val løpendeBarnIdent = Personident("22222222222")
        val søknadsbarnIdent = Personident("33333333333")
        val opprettetTidspunkt = LocalDateTime.of(2025, 3, 10, 8, 30)
        val vedtak = opprettVedtak(
            vedtaksid = 102,
            saksnummer = "2400003",
            bpIdent = bpIdent,
            søknadsbarnIdent = søknadsbarnIdent,
            løpendeBarnIdent = løpendeBarnIdent,
            løpendePeriode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
            gammelSamværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
            vedtakstidspunkt = null,
            opprettetTidspunkt = opprettetTidspunkt,
        )

        every {
            bidragBeløpshistorikkConsumer.hentHistoriskeStønader(
                match { it.gyldigTidspunkt == opprettetTidspunkt.minusSeconds(1) },
            )
        } returns opprettHistoriskStønad(
            sak = "2300009",
            bpIdent = bpIdent,
            kravhaver = løpendeBarnIdent,
            mottaker = Personident("44444444444"),
            periode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
            vedtaksid = 77,
            vedtakstidspunkt = opprettetTidspunkt,
        )

        every {
            hentLøpendeBidragService.hentLøpendeBidragMedBeregning(eq(bpIdent), any(), any(), eq(opprettetTidspunkt.minusSeconds(1)))
        } returns listOf(
            LøpendeBidragMedBeregning(
                sak = Saksnummer("2300009"),
                type = Stønadstype.BIDRAG,
                kravhaver = løpendeBarnIdent,
                periodeListe = listOf(
                    LøpendeBidragPeriodeMedBeregning(
                        periode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
                        løpendeBeløp = BigDecimal("3000.00"),
                        valutakode = "NOK",
                        beregning = null,
                        periodeVedtaksid = 77,
                    ),
                ),
            ),
        )

        val nyBeregningResultat = ValiderBidragBeregningService.NyBeregningResultat(
            beregningsperiode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
            søknadsbarnIdentPerReferanse = mapOf("person_søknadsbarn" to søknadsbarnIdent.verdi),
        )
        every {
            validerBidragBeregningService.beregnPåNytt(vedtak, any())
        } returns nyBeregningResultat
        every {
            validerBidragBeregningService.finnBeregningsavvik(nyBeregningResultat)
        } returns listOf(
            ValiderBidragBeregningService.Beregningsavvik(
                periode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
                søknadsbarnReferanse = "person_søknadsbarn",
                evnesprekkVedtak = false,
                evnesprekkNyBeregning = false,
                erRevurderingsbarn = false,
                løpendeBidragVedtak = listOf(
                    opprettLøpendeBidragResultat(
                        vedtaksid = 77,
                        samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                        samværsfradrag = BigDecimal("1200.00"),
                        sum = BigDecimal("4200.00"),
                    ),
                ),
                løpendeBidragNyBeregning = listOf(
                    opprettLøpendeBidragResultat(
                        vedtaksid = 77,
                        samværsklasse = null,
                        samværsfradrag = BigDecimal.ZERO,
                        sum = BigDecimal("3000.00"),
                    ),
                ),
                sumBeregnetTotalbidragVedtak = BigDecimal("4200.00"),
                sumBeregnetTotalbidragNyBeregning = BigDecimal("3000.00"),
                sumBeregnetTotalbidragDiff = BigDecimal("-1200.00"),
                harAvvik = true,
            ),
        )

        // When
        val avvik = service.validerBidragVedtak(vedtak).avvik

        // Then
        avvik.shouldHaveSize(1)
        val rad = avvik.first()
        rad.saksnummer shouldBe "2400003"
        rad.barnIdent shouldBe søknadsbarnIdent.verdi
        rad.periode.til.shouldBeNull()
        rad.gjeldendeVedtak.løpendeBidragAndreBarn.single().vedtaksid shouldBe 77
        rad.gjeldendeVedtak.løpendeBidragAndreBarn.single().samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_2
        rad.nyBeregning.løpendeBidragAndreBarn.single().samværsklasse.shouldBeNull()
        rad.gjeldendeVedtak.sumBeregnetTotalbidrag shouldBe BigDecimal("4200.00")
        rad.nyBeregning.sumBeregnetTotalbidrag shouldBe BigDecimal("3000.00")
        rad.sumBeregnetTotalbidragDiff shouldBe BigDecimal("-1200.00")
    }

    @Test
    fun `skal fange generelt beregningsavvik for vedtak uten løpende bidrag`() {
        // Given
        val bpIdent = Personident("11111111111")
        val søknadsbarnIdent = Personident("33333333333")
        val vedtak = VedtakDto(
            vedtaksid = 103,
            kilde = Vedtakskilde.MANUELT,
            type = Vedtakstype.FASTSETTELSE,
            opprettetAv = "Z999999",
            opprettetAvNavn = "Test",
            kildeapplikasjon = "bidrag-behandling",
            vedtakstidspunkt = LocalDateTime.of(2025, 3, 1, 12, 0),
            enhetsnummer = Enhetsnummer("4806"),
            innkrevingUtsattTilDato = null,
            fastsattILand = null,
            opprettetTidspunkt = LocalDateTime.of(2025, 3, 1, 12, 0),
            unikReferanse = null,
            grunnlagListe = emptyList(),
            stønadsendringListe = listOf(
                StønadsendringDto(
                    type = Stønadstype.BIDRAG,
                    sak = Saksnummer("2400004"),
                    skyldner = bpIdent,
                    kravhaver = søknadsbarnIdent,
                    mottaker = Personident("44444444444"),
                    førsteIndeksreguleringsår = 2026,
                    innkreving = Innkrevingstype.MED_INNKREVING,
                    beslutning = Beslutningstype.ENDRING,
                    omgjørVedtakId = null,
                    eksternReferanse = null,
                    grunnlagReferanseListe = emptyList(),
                    periodeListe = listOf(
                        VedtakPeriodeDto(
                            periode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 4)),
                            beløp = BigDecimal("4000.00"),
                            valutakode = "NOK",
                            resultatkode = "KOSTNADSBEREGNET_BIDRAG",
                            delytelseId = "1",
                            grunnlagReferanseListe = emptyList(),
                        ),
                    ),
                    sisteVedtaksid = null,
                ),
            ),
            engangsbeløpListe = emptyList(),
            behandlingsreferanseListe = emptyList(),
        )

        val nyResultat = ValiderBidragBeregningService.NyBeregningResultat(
            beregningsperiode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 4)),
            søknadsbarnIdentPerReferanse = mapOf("søknadsbarn" to søknadsbarnIdent.verdi),
        )
        every { validerBidragBeregningService.beregnPåNytt(vedtak, emptyList()) } returns nyResultat
        every { validerBidragBeregningService.finnBeregningsavvik(nyResultat) } returns listOf(
            ValiderBidragBeregningService.Beregningsavvik(
                periode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 4)),
                søknadsbarnReferanse = "søknadsbarn",
                evnesprekkVedtak = false,
                erRevurderingsbarn = false,
                evnesprekkNyBeregning = true,
                beløpVedtak = BigDecimal("4000.00"),
                beløpNyBeregning = BigDecimal("3400.00"),
                beløpDiff = BigDecimal("-600.00"),
                harAvvik = true,
            ),
            ValiderBidragBeregningService.Beregningsavvik(
                periode = ÅrMånedsperiode(YearMonth.of(2025, 4), YearMonth.of(2025, 7)),
                søknadsbarnReferanse = "søknadsbarn",
                evnesprekkVedtak = false,
                erRevurderingsbarn = false,
                evnesprekkNyBeregning = false,
                beløpVedtak = BigDecimal("4000.00"),
                beløpNyBeregning = BigDecimal("4000.00"),
                beløpDiff = BigDecimal("0.00"),
                harAvvik = false,
            ),
        )

        // When
        val resultat = service.validerBidragVedtak(vedtak)

        // Then
        resultat.avvik.shouldHaveSize(2)
        val rad = resultat.avvik.first()
        rad.saksnummer shouldBe "2400004"
        rad.barnIdent shouldBe søknadsbarnIdent.verdi
        rad.stønadstype shouldBe Stønadstype.BIDRAG
        rad.gjeldendeVedtak.løpendeBidragAndreBarn.shouldBeEmpty()
        rad.gjeldendeVedtak.evnesprekk shouldBe false
        rad.nyBeregning.evnesprekk shouldBe true
        rad.gjeldendeVedtak.beregnetBeløp shouldBe BigDecimal("4000.00")
        rad.nyBeregning.beregnetBeløp shouldBe BigDecimal("3400.00")
        rad.beregnetBeløpDiff shouldBe BigDecimal("-600.00")
        verify(exactly = 0) { hentLøpendeBidragService.hentLøpendeBidragMedBeregning(any(), any(), any(), any()) }

        every { bidragVedtakConsumer.hentVedtak(103) } returns vedtak

        service.validerVedtak(103, sjekkPåNytt = true)

        verify(exactly = 1) {
            persistenceService.lagreResultat(
                vedtaksid = 103,
                saksnummer = setOf("2400004"),
                enhetsnummer = "4806",
                stønadstype = Stønadstype.BIDRAG,
                avvikListe = match { it.size == 2 },
            )
        }
    }

    @Test
    fun `skal mappe saksnummer og barnIdent per søknadsbarn ved flere søknadsbarn`() {
        // Given
        val bpIdent = Personident("11111111111")
        val barn1Ident = Personident("33333333333")
        val barn2Ident = Personident("55555555555")
        val periode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 4))
        val vedtak = VedtakDto(
            vedtaksid = 104,
            kilde = Vedtakskilde.MANUELT,
            type = Vedtakstype.FASTSETTELSE,
            opprettetAv = "Z999999",
            opprettetAvNavn = "Test",
            kildeapplikasjon = "bidrag-behandling",
            vedtakstidspunkt = LocalDateTime.of(2025, 3, 1, 12, 0),
            enhetsnummer = Enhetsnummer("4806"),
            innkrevingUtsattTilDato = null,
            fastsattILand = null,
            opprettetTidspunkt = LocalDateTime.of(2025, 3, 1, 12, 0),
            unikReferanse = null,
            grunnlagListe = emptyList(),
            stønadsendringListe = listOf(
                StønadsendringDto(
                    type = Stønadstype.BIDRAG,
                    sak = Saksnummer("2400010"),
                    skyldner = bpIdent,
                    kravhaver = barn1Ident,
                    mottaker = Personident("44444444444"),
                    førsteIndeksreguleringsår = 2026,
                    innkreving = Innkrevingstype.MED_INNKREVING,
                    beslutning = Beslutningstype.ENDRING,
                    omgjørVedtakId = null,
                    eksternReferanse = null,
                    grunnlagReferanseListe = emptyList(),
                    periodeListe = emptyList(),
                    sisteVedtaksid = null,
                ),
                StønadsendringDto(
                    type = Stønadstype.BIDRAG,
                    sak = Saksnummer("2400011"),
                    skyldner = bpIdent,
                    kravhaver = barn2Ident,
                    mottaker = Personident("44444444444"),
                    førsteIndeksreguleringsår = 2026,
                    innkreving = Innkrevingstype.MED_INNKREVING,
                    beslutning = Beslutningstype.ENDRING,
                    omgjørVedtakId = null,
                    eksternReferanse = null,
                    grunnlagReferanseListe = emptyList(),
                    periodeListe = emptyList(),
                    sisteVedtaksid = null,
                ),
            ),
            engangsbeløpListe = emptyList(),
            behandlingsreferanseListe = emptyList(),
        )

        val nyResultat = ValiderBidragBeregningService.NyBeregningResultat(
            beregningsperiode = periode,
            søknadsbarnIdentPerReferanse = mapOf(
                "barn_1" to barn1Ident.verdi,
                "barn_2" to barn2Ident.verdi,
            ),
        )
        every { validerBidragBeregningService.beregnPåNytt(vedtak, emptyList()) } returns nyResultat
        every { validerBidragBeregningService.finnBeregningsavvik(nyResultat) } returns listOf(
            ValiderBidragBeregningService.Beregningsavvik(
                periode = periode,
                søknadsbarnReferanse = "barn_2",
                evnesprekkVedtak = false,
                erRevurderingsbarn = false,
                evnesprekkNyBeregning = true,
                beløpDiff = BigDecimal("-300.00"),
                harAvvik = true,
            ),
            ValiderBidragBeregningService.Beregningsavvik(
                periode = periode,
                erRevurderingsbarn = false,
                søknadsbarnReferanse = "barn_1",
                evnesprekkVedtak = false,
                evnesprekkNyBeregning = true,
                beløpDiff = BigDecimal("-600.00"),
                harAvvik = true,
            ),
        )

        // When
        val avvik = service.validerBidragVedtak(vedtak).avvik

        // Then
        avvik.shouldHaveSize(2)
        avvik[0].saksnummer shouldBe "2400010"
        avvik[0].barnIdent shouldBe barn1Ident.verdi
        avvik[0].beregnetBeløpDiff shouldBe BigDecimal("-600.00")
        avvik[1].saksnummer shouldBe "2400011"
        avvik[1].barnIdent shouldBe barn2Ident.verdi
        avvik[1].beregnetBeløpDiff shouldBe BigDecimal("-300.00")
    }

    @Test
    fun `skal hoppe over allerede validert vedtak når sjekkPåNytt er false`() {
        // Given
        every { persistenceService.erValidert(200) } returns true

        // When
        val avvik = service.validerVedtak(200, sjekkPåNytt = false)

        // Then
        avvik.shouldBeEmpty()
        verify(exactly = 0) { bidragVedtakConsumer.hentVedtak(any()) }
    }

    @Test
    fun `skal finne beregningsperiode fra eldste virkningstidspunkt og nyeste beregnTilDato`() {
        // Given
        val grunnlagListe = listOf(
            GrunnlagDto(
                referanse = "virkning_1",
                type = Grunnlagstype.VIRKNINGSTIDSPUNKT,
                innhold = POJONode(
                    VirkningstidspunktGrunnlag(
                        virkningstidspunkt = LocalDate.of(2024, 9, 1),
                        beregnTilDato = YearMonth.of(2025, 5),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "virkning_2",
                type = Grunnlagstype.VIRKNINGSTIDSPUNKT,
                innhold = POJONode(
                    VirkningstidspunktGrunnlag(
                        virkningstidspunkt = LocalDate.of(2024, 6, 1),
                        beregnTilDato = YearMonth.of(2025, 8),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "virkning_3",
                type = Grunnlagstype.VIRKNINGSTIDSPUNKT,
                innhold = POJONode(
                    VirkningstidspunktGrunnlag(
                        virkningstidspunkt = LocalDate.of(2025, 1, 1),
                        beregnTilDato = null,
                    ),
                ),
            ),
        )

        // When
        val periode = service.finnBeregningsperiode(grunnlagListe, emptyList())

        // Then
        periode shouldBe ÅrMånedsperiode(YearMonth.of(2024, 6), YearMonth.of(2025, 8))
    }

    @Test
    fun `skal lagre feil når vedtak ikke finnes i bidrag-vedtak`() {
        // Given
        every { persistenceService.erValidert(201) } returns false
        every { bidragVedtakConsumer.hentVedtak(201) } returns null

        // When
        val avvik = service.validerVedtak(201, sjekkPåNytt = false)

        // Then
        avvik.shouldBeEmpty()
        verify(exactly = 1) { persistenceService.lagreFeil(201, null, any()) }
    }

    @Test
    fun `skal validere særbidrag med engangsbeløp og lagre avvik på løpende bidrag uten full beregning`() {
        // Given
        val bpIdent = Personident("11111111111")
        val løpendeBarnIdent = Personident("22222222222")
        val søknadsbarnIdent = Personident("33333333333")
        val mottakerIdent = Personident("44444444444")
        val vedtakstidspunkt = LocalDateTime.of(2025, 2, 10, 12, 0)
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 3))
        val vedtak = opprettSærbidragVedtak(
            vedtaksid = 300,
            saksnummer = "2400050",
            bpIdent = bpIdent,
            søknadsbarnIdent = søknadsbarnIdent,
            løpendeBarnIdent = løpendeBarnIdent,
            beregningsperiode = beregningsperiode,
            vedtakstidspunkt = vedtakstidspunkt,
        )

        val historiskStønad = opprettHistoriskStønad(
            sak = "2300009",
            bpIdent = bpIdent,
            kravhaver = løpendeBarnIdent,
            mottaker = mottakerIdent,
            periode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
            vedtaksid = 55,
            vedtakstidspunkt = vedtakstidspunkt,
        )
        every { persistenceService.erValidert(300) } returns false
        every { bidragVedtakConsumer.hentVedtak(300) } returns vedtak
        every {
            bidragBeløpshistorikkConsumer.hentHistoriskeStønader(
                HentStønadHistoriskRequest(
                    type = Stønadstype.BIDRAG,
                    sak = Saksnummer("2300009"),
                    skyldner = bpIdent,
                    kravhaver = løpendeBarnIdent,
                    gyldigTidspunkt = vedtakstidspunkt.minusSeconds(1),
                ),
            )
        } returns historiskStønad

        val nyBeregningListe = listOf(
            LøpendeBidragMedBeregning(
                sak = Saksnummer("2300009"),
                type = Stønadstype.BIDRAG,
                kravhaver = løpendeBarnIdent,
                periodeListe = listOf(
                    LøpendeBidragPeriodeMedBeregning(
                        periode = beregningsperiode,
                        løpendeBeløp = BigDecimal("3000.00"),
                        valutakode = "NOK",
                        beregning = BidragBeregningResponsDto.BidragBeregning(
                            periode = beregningsperiode,
                            saksnummer = "2300009",
                            personidentBarn = løpendeBarnIdent,
                            datoSøknad = LocalDate.of(2024, 12, 1),
                            beregnetBeløp = BigDecimal("3000.00"),
                            faktiskBeløp = BigDecimal("3000.00"),
                            beløpSamvær = BigDecimal("500.00"),
                            stønadstype = Stønadstype.BIDRAG,
                            samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                            vedtaksid = 55,
                        ),
                        periodeVedtaksid = 55,
                    ),
                ),
            ),
        )
        every {
            hentLøpendeBidragService.hentLøpendeBidragMedBeregning(
                bpIdent = bpIdent,
                løpendeBidrag = any(),
                beregningsperiode = beregningsperiode,
                gyldigTidspunkt = vedtakstidspunkt.minusSeconds(1),
            )
        } returns nyBeregningListe

        every {
            validerBidragBeregningService.finnLøpendeBidragAvvikForSærbidrag(
                vedtak = vedtak,
                løpendeBidragNyBeregning = nyBeregningListe,
                beregningsperiode = beregningsperiode,
            )
        } returns ValiderBidragBeregningService.SærbidragLøpendeBidragAvvik(
            periode = beregningsperiode,
            løpendeBidragVedtak = listOf(
                opprettLøpendeBidragResultat(
                    vedtaksid = 55,
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                    samværsfradrag = BigDecimal("1200.00"),
                    sum = BigDecimal("4200.00"),
                ),
            ),
            løpendeBidragNyBeregning = listOf(
                opprettLøpendeBidragResultat(
                    vedtaksid = 55,
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                    samværsfradrag = BigDecimal("500.00"),
                    sum = BigDecimal("3500.00"),
                ),
            ),
            sumBeregnetTotalbidragVedtak = BigDecimal("4200.00"),
            sumBeregnetTotalbidragNyBeregning = BigDecimal("3500.00"),
            sumBeregnetTotalbidragDiff = BigDecimal("-700.00"),
            harAvvik = true,
        )

        // When
        val avvik = service.validerVedtak(300, sjekkPåNytt = false)

        // Then
        avvik.shouldHaveSize(1)
        val rad = avvik.single()
        rad.saksnummer shouldBe "2400050"
        rad.barnIdent shouldBe søknadsbarnIdent.verdi
        rad.stønadstype.shouldBeNull()
        rad.engangsbeløpstype shouldBe Engangsbeløptype.SÆRBIDRAG
        rad.periode shouldBe beregningsperiode
        rad.sumBeregnetTotalbidragDiff shouldBe BigDecimal("-700.00")
        rad.gjeldendeVedtak.evnesprekk.shouldBeNull()
        rad.nyBeregning.evnesprekk.shouldBeNull()
        verify(exactly = 0) { validerBidragBeregningService.beregnPåNytt(any(), any()) }
        verify(exactly = 1) {
            persistenceService.lagreResultat(
                vedtaksid = 300,
                saksnummer = setOf("2400050"),
                enhetsnummer = "4806",
                stønadstype = null,
                engangsbeløpstype = Engangsbeløptype.SÆRBIDRAG,
                avvikListe = avvik,
            )
        }
    }

    @Test
    fun `skal lagre OK for særbidrag uten avvik på løpende bidrag`() {
        // Given
        val bpIdent = Personident("11111111111")
        val løpendeBarnIdent = Personident("22222222222")
        val søknadsbarnIdent = Personident("33333333333")
        val vedtakstidspunkt = LocalDateTime.of(2025, 2, 10, 12, 0)
        val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 3))
        val vedtak = opprettSærbidragVedtak(
            vedtaksid = 301,
            saksnummer = "2400051",
            bpIdent = bpIdent,
            søknadsbarnIdent = søknadsbarnIdent,
            løpendeBarnIdent = løpendeBarnIdent,
            beregningsperiode = beregningsperiode,
            vedtakstidspunkt = vedtakstidspunkt,
        )

        every { persistenceService.erValidert(301) } returns false
        every { bidragVedtakConsumer.hentVedtak(301) } returns vedtak
        every { bidragBeløpshistorikkConsumer.hentHistoriskeStønader(any()) } returns null
        every {
            hentLøpendeBidragService.hentLøpendeBidragMedBeregning(any(), any(), any(), any())
        } returns emptyList()
        every {
            validerBidragBeregningService.finnLøpendeBidragAvvikForSærbidrag(vedtak, emptyList(), beregningsperiode)
        } returns ValiderBidragBeregningService.SærbidragLøpendeBidragAvvik(
            periode = beregningsperiode,
            løpendeBidragVedtak = emptyList(),
            løpendeBidragNyBeregning = emptyList(),
            harAvvik = false,
        )

        // When
        val avvik = service.validerVedtak(301, sjekkPåNytt = false)

        // Then
        avvik.shouldBeEmpty()
        verify(exactly = 1) {
            persistenceService.lagreResultat(
                vedtaksid = 301,
                saksnummer = setOf("2400051"),
                enhetsnummer = "4806",
                stønadstype = null,
                engangsbeløpstype = Engangsbeløptype.SÆRBIDRAG,
                avvikListe = emptyList(),
            )
        }
    }

    @Test
    fun `skal rapportere avvik i særbidragsberegning uten løpende bidrag`() {
        // Given
        val vedtakstidspunkt = LocalDateTime.of(2025, 2, 10, 12, 0)
        val vedtak = opprettSærbidragVedtak(
            vedtaksid = 302,
            saksnummer = "2400052",
            bpIdent = Personident("11111111111"),
            søknadsbarnIdent = Personident("33333333333"),
            løpendeBarnIdent = Personident("22222222222"),
            beregningsperiode = ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 3)),
            vedtakstidspunkt = vedtakstidspunkt,
        ).let { it.copy(grunnlagListe = it.grunnlagListe.filterNot { grunnlag -> grunnlag.type == Grunnlagstype.LØPENDE_BIDRAG }) }
        val beregnGrunnlag = slot<BeregnGrunnlag>()
        every {
            beregnSærbidragApi.beregn(capture(beregnGrunnlag), Vedtakstype.FASTSETTELSE)
        } returns opprettSærbidragResultat(
            beløp = BigDecimal("2400.00"),
            resultatkode = Resultatkode.SÆRBIDRAG_INNVILGET,
        )

        // When
        val avvik = service.validerSærbidragVedtak(vedtak, vedtak.engangsbeløpListe.single())

        // Then
        avvik.avvik.shouldHaveSize(1)
        avvik.avvik.single().beregnetBeløpDiff.shouldBe(BigDecimal("-100.00"))
        avvik.avvik.single().gjeldendeVedtak.særbidragBeregning.single().resultatkode.shouldBe(Resultatkode.SÆRBIDRAG_INNVILGET)
        avvik.avvik.single().nyBeregning.særbidragBeregning.single().beløp.shouldBe(BigDecimal("2400.00"))
        beregnGrunnlag.captured.søknadsbarnReferanse.shouldBe("person_særbidrag_barn")
        verify(exactly = 1) { beregnSærbidragApi.beregn(any(), Vedtakstype.FASTSETTELSE) }
    }

    @Test
    fun `skal rapportere avslag selv når beløpsdifferansen er null`() {
        // Given
        val vedtak = opprettSærbidragVedtak(
            vedtaksid = 303,
            saksnummer = "2400053",
            bpIdent = Personident("11111111111"),
            søknadsbarnIdent = Personident("33333333333"),
            løpendeBarnIdent = Personident("22222222222"),
            beregningsperiode = ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 3)),
            vedtakstidspunkt = LocalDateTime.of(2025, 2, 10, 12, 0),
        ).let { vedtak ->
            vedtak.copy(
                grunnlagListe = vedtak.grunnlagListe.filterNot { it.type == Grunnlagstype.LØPENDE_BIDRAG },
                engangsbeløpListe = vedtak.engangsbeløpListe.map { it.copy(beløp = BigDecimal.ZERO) },
            )
        }
        every { beregnSærbidragApi.beregn(any(), any()) } returns opprettSærbidragResultat(
            beløp = null,
            resultatkode = Resultatkode.SÆRBIDRAG_IKKE_FULL_BIDRAGSEVNE,
        )

        // When
        val avvik = service.validerSærbidragVedtak(vedtak, vedtak.engangsbeløpListe.single())

        // Then
        avvik.avvik.shouldHaveSize(1)
        avvik.avvik.single().beregnetBeløpDiff.shouldBe(BigDecimal("0.00"))
        avvik.avvik.single().nyBeregning.særbidragBeregning.single().resultatkode.shouldBe(Resultatkode.SÆRBIDRAG_IKKE_FULL_BIDRAGSEVNE)
    }

    @Test
    fun `skal normalisere direkte betalt beløp ved sammenligning av særbidrag`() {
        // Given
        val vedtak = opprettSærbidragVedtak(
            vedtaksid = 304,
            saksnummer = "2400054",
            bpIdent = Personident("11111111111"),
            søknadsbarnIdent = Personident("33333333333"),
            løpendeBarnIdent = Personident("22222222222"),
            beregningsperiode = ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 3)),
            vedtakstidspunkt = LocalDateTime.of(2025, 2, 10, 12, 0),
        ).let { vedtak ->
            vedtak.copy(
                grunnlagListe = vedtak.grunnlagListe.filterNot { it.type == Grunnlagstype.LØPENDE_BIDRAG } + GrunnlagDto(
                    referanse = "direkte_betalt",
                    type = Grunnlagstype.UTGIFT_DIREKTE_BETALT,
                    innhold = POJONode(UtgiftDirekteBetaltGrunnlag(BigDecimal("200.00"))),
                    gjelderBarnReferanse = "person_særbidrag_barn",
                ),
                engangsbeløpListe = vedtak.engangsbeløpListe.map { it.copy(beløp = BigDecimal("2300.00")) },
            )
        }

        // When
        val avvik = service.validerSærbidragVedtak(vedtak, vedtak.engangsbeløpListe.single())

        // Then
        avvik.avvik.shouldBeEmpty()
    }

    @Test
    fun `skal validere alle særbidrag i samme vedtak`() {
        // Given
        val vedtak = opprettSærbidragVedtak(
            vedtaksid = 305,
            saksnummer = "2400055",
            bpIdent = Personident("11111111111"),
            søknadsbarnIdent = Personident("33333333333"),
            løpendeBarnIdent = Personident("22222222222"),
            beregningsperiode = ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 3)),
            vedtakstidspunkt = LocalDateTime.of(2025, 2, 10, 12, 0),
        ).let { vedtak ->
            vedtak.copy(
                grunnlagListe = vedtak.grunnlagListe.filterNot { it.type == Grunnlagstype.LØPENDE_BIDRAG },
                engangsbeløpListe = vedtak.engangsbeløpListe + vedtak.engangsbeløpListe.single().copy(
                    sak = Saksnummer("2400056"),
                    beløp = BigDecimal("2000.00"),
                ),
            )
        }

        // When
        val avvik = service.validerSærbidragVedtak(vedtak, vedtak.engangsbeløpListe)

        // Then
        avvik.avvik.shouldHaveSize(1)
        avvik.avvik.single().saksnummer.shouldBe("2400056")
    }

    private fun opprettSærbidragVedtak(
        vedtaksid: Int,
        saksnummer: String,
        bpIdent: Personident,
        søknadsbarnIdent: Personident,
        løpendeBarnIdent: Personident,
        beregningsperiode: ÅrMånedsperiode,
        vedtakstidspunkt: LocalDateTime,
    ): VedtakDto = VedtakDto(
        vedtaksid = vedtaksid,
        kilde = Vedtakskilde.MANUELT,
        type = Vedtakstype.FASTSETTELSE,
        opprettetAv = "Z999999",
        opprettetAvNavn = "Test",
        kildeapplikasjon = "bidrag-behandling",
        vedtakstidspunkt = vedtakstidspunkt,
        enhetsnummer = Enhetsnummer("4806"),
        innkrevingUtsattTilDato = null,
        fastsattILand = null,
        opprettetTidspunkt = vedtakstidspunkt,
        unikReferanse = null,
        grunnlagListe = listOf(
            GrunnlagDto(
                referanse = "person_bp",
                type = Grunnlagstype.PERSON_BIDRAGSPLIKTIG,
                innhold = POJONode(Person(ident = bpIdent, fødselsdato = LocalDate.of(1985, 1, 1))),
            ),
            GrunnlagDto(
                referanse = "person_bm",
                type = Grunnlagstype.PERSON_BIDRAGSMOTTAKER,
                innhold = POJONode(Person(ident = Personident("44444444444"), fødselsdato = LocalDate.of(1985, 1, 1))),
            ),
            GrunnlagDto(
                referanse = "person_særbidrag_barn",
                type = Grunnlagstype.PERSON_SØKNADSBARN,
                innhold = POJONode(
                    Person(
                        ident = søknadsbarnIdent,
                        fødselsdato = LocalDate.of(2016, 1, 1),
                        bidragsmottaker = "person_bm",
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "person_lopende_barn",
                type = Grunnlagstype.PERSON_SØKNADSBARN,
                innhold = POJONode(Person(ident = løpendeBarnIdent, fødselsdato = LocalDate.of(2016, 1, 1))),
            ),
            GrunnlagDto(
                referanse = "lopende_bidrag",
                type = Grunnlagstype.LØPENDE_BIDRAG,
                innhold = POJONode(
                    LøpendeBidragGrunnlag(
                        løpendeBidragListe = listOf(
                            LøpendeBidragGrunnlagItem(
                                saksnummer = Saksnummer("2300009"),
                                type = Stønadstype.BIDRAG,
                                løpendeBeløp = BigDecimal("3000.00"),
                                valutakode = Valutakode.NOK,
                                samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                                beregnetBeløp = BigDecimal("3000.00"),
                                faktiskBeløp = BigDecimal("3000.00"),
                                gjelderBarn = "person_lopende_barn",
                                vedtaksid = 55,
                            ),
                        ),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "delberegning_totalbidrag",
                type = Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG,
                innhold = POJONode(
                    DelberegningBidragspliktigesBeregnedeTotalbidrag(
                        periode = beregningsperiode,
                        bidragspliktigesBeregnedeTotalbidrag = BigDecimal("4200.00"),
                        beregnetBidragPerBarnListe = listOf(
                            BeregnetBidragPerBarn(
                                gjelderBarn = "person_lopende_barn",
                                saksnummer = Saksnummer("2300009"),
                                løpendeBeløp = BigDecimal("3000.00"),
                                valutakode = Valutakode.NOK,
                                samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                                samværsfradrag = BigDecimal("1200.00"),
                                beregnetBeløp = BigDecimal("3000.00"),
                                faktiskBeløp = BigDecimal("3000.00"),
                                reduksjonUnderholdskostnad = BigDecimal.ZERO,
                                beregnetBidrag = BigDecimal("4200.00"),
                                beregnetBidragNOK = BigDecimal("4200.00"),
                                vedtaksid = 55,
                            ),
                        ),
                    ),
                ),
            ),
        ),
        stønadsendringListe = emptyList(),
        engangsbeløpListe = listOf(
            EngangsbeløpDto(
                type = Engangsbeløptype.SÆRBIDRAG,
                sak = Saksnummer(saksnummer),
                skyldner = bpIdent,
                kravhaver = søknadsbarnIdent,
                mottaker = Personident("44444444444"),
                beløp = BigDecimal("2500.00"),
                valutakode = "NOK",
                resultatkode = "SÆRBIDRAG_INNVILGET",
                innkreving = Innkrevingstype.MED_INNKREVING,
                beslutning = Beslutningstype.ENDRING,
                omgjørVedtakId = null,
                referanse = "ref_1",
                delytelseId = null,
                eksternReferanse = null,
                grunnlagReferanseListe = emptyList(),
                betaltBeløp = null,
            ),
        ),
        behandlingsreferanseListe = emptyList(),
    )

    private fun opprettSærbidragResultat(
        beløp: BigDecimal?,
        resultatkode: Resultatkode,
    ) = BeregnetSærbidragResultat(
        beregnetSærbidragPeriodeListe = listOf(
            ResultatPeriode(
                periode = ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 3)),
                resultat = ResultatBeregning(beløp = beløp, resultatkode = resultatkode),
                grunnlagsreferanseListe = emptyList(),
            ),
        ),
    )

    private fun opprettHistoriskStønad(
        sak: String,
        bpIdent: Personident,
        kravhaver: Personident,
        mottaker: Personident,
        periode: ÅrMånedsperiode,
        vedtaksid: Int,
        vedtakstidspunkt: LocalDateTime,
    ): StønadDto = StønadDto(
        stønadsid = 1,
        type = Stønadstype.BIDRAG,
        sak = Saksnummer(sak),
        skyldner = bpIdent,
        kravhaver = kravhaver,
        mottaker = mottaker,
        førsteIndeksreguleringsår = 2026,
        nesteIndeksreguleringsår = 2026,
        innkreving = Innkrevingstype.MED_INNKREVING,
        opprettetAv = "Z999999",
        opprettetTidspunkt = vedtakstidspunkt,
        endretAv = null,
        endretTidspunkt = null,
        periodeListe = listOf(
            StønadPeriodeDto(
                periodeid = 10,
                periode = periode,
                stønadsid = 1,
                vedtaksid = vedtaksid,
                gyldigFra = vedtakstidspunkt.minusDays(10),
                gyldigTil = null,
                periodeGjortUgyldigAvVedtaksid = null,
                beløp = BigDecimal("3000.00"),
                valutakode = "NOK",
                resultatkode = "KOSTNADSBEREGNET_BIDRAG",
            ),
        ),
    )

    private fun opprettLøpendeBidragResultat(
        vedtaksid: Int = 55,
        samværsklasse: Samværsklasse?,
        samværsfradrag: BigDecimal,
        sum: BigDecimal,
    ) = ValiderBidragBeregningService.LøpendeBidragPeriodeResultat(
        saksnummer = "2300009",
        barnIdent = "22222222222",
        stønadstype = Stønadstype.BIDRAG,
        vedtaksid = vedtaksid,
        løpendeBeløp = BigDecimal("3000.00"),
        samværsklasse = samværsklasse,
        samværsfradrag = samværsfradrag,
        reduksjonUnderholdskostnad = BigDecimal.ZERO,
        beregnetTotalbidrag = sum,
    )

    private fun opprettVedtak(
        vedtaksid: Int,
        saksnummer: String,
        bpIdent: Personident,
        søknadsbarnIdent: Personident,
        løpendeBarnIdent: Personident,
        løpendePeriode: ÅrMånedsperiode,
        gammelSamværsklasse: Samværsklasse?,
        vedtakstidspunkt: LocalDateTime?,
        opprettetTidspunkt: LocalDateTime = LocalDateTime.of(2025, 2, 1, 12, 0),
    ): VedtakDto {
        val grunnlag = listOf(
            GrunnlagDto(
                referanse = "person_bp",
                type = Grunnlagstype.PERSON_BIDRAGSPLIKTIG,
                innhold = POJONode(Person(ident = bpIdent, fødselsdato = LocalDate.of(1985, 1, 1))),
            ),
            GrunnlagDto(
                referanse = "person_søknadsbarn",
                type = Grunnlagstype.PERSON_SØKNADSBARN,
                innhold = POJONode(Person(ident = søknadsbarnIdent, fødselsdato = LocalDate.of(2018, 5, 10))),
            ),
            GrunnlagDto(
                referanse = "person_barn_bp",
                type = Grunnlagstype.PERSON_BARN_BIDRAGSPLIKTIG,
                innhold = POJONode(Person(ident = løpendeBarnIdent, fødselsdato = LocalDate.of(2021, 3, 15))),
            ),
            GrunnlagDto(
                referanse = "lopende_bidrag_1",
                type = Grunnlagstype.LØPENDE_BIDRAG_PERIODE,
                gjelderReferanse = "person_bp",
                gjelderBarnReferanse = "person_barn_bp",
                innhold = POJONode(
                    LøpendeBidragPeriode(
                        periode = løpendePeriode,
                        saksnummer = Saksnummer("2300009"),
                        stønadstype = Stønadstype.BIDRAG,
                        løpendeBeløp = BigDecimal("3000.00"),
                        valutakode = Valutakode.NOK,
                        samværsklasse = gammelSamværsklasse,
                        beregnetBeløp = BigDecimal("3000.00"),
                        faktiskBeløp = BigDecimal("3000.00"),
                        vedtaksid = 55,
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "delberegning_bidrag_til_fordeling_lopende_1",
                type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG,
                gjelderReferanse = "person_bp",
                gjelderBarnReferanse = "person_barn_bp",
                grunnlagsreferanseListe = listOf("lopende_bidrag_1"),
                innhold = POJONode(
                    DelberegningBidragTilFordelingLøpendeBidrag(
                        periode = løpendePeriode,
                        valutakode = Valutakode.NOK,
                        reduksjonUnderholdskostnad = BigDecimal.ZERO,
                        samværsfradrag = BigDecimal("1200.00"),
                        bidragTilFordeling = BigDecimal("4200.00"),
                        bidragTilFordelingNOK = BigDecimal("4200.00"),
                    ),
                ),
            ),
        )

        return VedtakDto(
            vedtaksid = vedtaksid,
            kilde = Vedtakskilde.MANUELT,
            type = Vedtakstype.FASTSETTELSE,
            opprettetAv = "Z999999",
            opprettetAvNavn = "Test",
            kildeapplikasjon = "bidrag-behandling",
            vedtakstidspunkt = vedtakstidspunkt,
            enhetsnummer = Enhetsnummer("4806"),
            innkrevingUtsattTilDato = null,
            fastsattILand = null,
            opprettetTidspunkt = opprettetTidspunkt,
            unikReferanse = "unik-$vedtaksid",
            grunnlagListe = grunnlag,
            stønadsendringListe = listOf(
                StønadsendringDto(
                    type = Stønadstype.BIDRAG,
                    sak = Saksnummer(saksnummer),
                    skyldner = bpIdent,
                    kravhaver = søknadsbarnIdent,
                    mottaker = Personident("44444444444"),
                    førsteIndeksreguleringsår = 2026,
                    innkreving = Innkrevingstype.MED_INNKREVING,
                    beslutning = Beslutningstype.ENDRING,
                    omgjørVedtakId = null,
                    eksternReferanse = null,
                    sisteVedtaksid = null,
                    grunnlagReferanseListe = emptyList(),
                    periodeListe = listOf(
                        VedtakPeriodeDto(
                            periode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
                            beløp = BigDecimal("2500.00"),
                            valutakode = "NOK",
                            resultatkode = "KOSTNADSBEREGNET_BIDRAG",
                            delytelseId = null,
                            grunnlagReferanseListe = emptyList(),
                        ),
                    ),
                ),
            ),
            engangsbeløpListe = emptyList(),
            behandlingsreferanseListe = emptyList(),
        )
    }
}
