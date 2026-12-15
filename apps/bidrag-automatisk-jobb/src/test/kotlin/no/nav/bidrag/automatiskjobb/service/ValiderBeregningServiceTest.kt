package no.nav.bidrag.automatiskjobb.service

import com.fasterxml.jackson.databind.node.POJONode
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import no.nav.bidrag.automatiskjobb.consumer.BidragBeløpshistorikkConsumer
import no.nav.bidrag.automatiskjobb.consumer.BidragVedtakConsumer
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.HentLøpendeBidragService
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragMedBeregning
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragPeriodeMedBeregning
import no.nav.bidrag.commons.service.sjablon.Samværsfradrag
import no.nav.bidrag.commons.service.sjablon.SjablonProvider
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.enums.vedtak.Beslutningstype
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
import no.nav.bidrag.transport.behandling.beregning.felles.BidragBeregningResponsDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragTilFordelingLøpendeBidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.Person
import no.nav.bidrag.transport.behandling.felles.grunnlag.VirkningstidspunktGrunnlag
import no.nav.bidrag.transport.behandling.vedtak.response.StønadsendringDto
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakDto
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakPeriodeDto
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

class ValiderBeregningServiceTest {
    private val bidragVedtakConsumer: BidragVedtakConsumer = mockk()
    private val bidragBeløpshistorikkConsumer: BidragBeløpshistorikkConsumer = mockk()
    private val hentLøpendeBidragService: HentLøpendeBidragService = mockk()
    private val validerBidragBeregningService: ValiderBidragBeregningService = mockk()
    private val persistenceService: ValiderBeregningPersistenceService = mockk(relaxed = true)
    private lateinit var service: ValiderBeregningService

    @BeforeEach
    fun setup() {
        mockkObject(SjablonProvider)
        every { SjablonProvider.hentSjablonSamværsfradrag() } returns listOf(
            Samværsfradrag(
                samvaersklasse = "01",
                alderTom = 5,
                datoFom = LocalDate.of(2024, 7, 1),
                datoTom = LocalDate.of(2025, 6, 30),
                belopFradrag = BigDecimal("500.00"),
            ),
            Samværsfradrag(
                samvaersklasse = "02",
                alderTom = 5,
                datoFom = LocalDate.of(2024, 7, 1),
                datoTom = LocalDate.of(2025, 6, 30),
                belopFradrag = BigDecimal("1200.00"),
            ),
        )
        every { validerBidragBeregningService.beregnPåNytt(any(), any()) } returns ValiderBidragBeregningService.NyBeregningResultat()
        every { validerBidragBeregningService.sammenlignPeriode(any(), any()) } returns ValiderBidragBeregningService.PeriodeBeregningSammenligning()
        service = ValiderBeregningService(
            bidragVedtakConsumer = bidragVedtakConsumer,
            bidragBeløpshistorikkConsumer = bidragBeløpshistorikkConsumer,
            hentLøpendeBidragService = hentLøpendeBidragService,
            validerBidragBeregningService = validerBidragBeregningService,
            persistenceService = persistenceService,
        )
    }

    @AfterEach
    fun teardown() {
        unmockkObject(SjablonProvider)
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

        // When
        val avvik = service.validerBidragVedtak(vedtak)

        // Then
        avvik.shouldHaveSize(1)
        val rad = avvik.first()
        rad.saksnummer shouldBe "2300009"
        rad.barnIdent shouldBe løpendeBarnIdent.verdi
        rad.stønadstype shouldBe Stønadstype.BIDRAG
        rad.vedtaksidLøpendeBidrag shouldBe 55
        rad.periode shouldBe ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 6))
        rad.løpendeBidrag shouldBe BigDecimal("3000.00")
        rad.resultatVedtak.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_2
        rad.resultatNyBeregning.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_1
        rad.resultatVedtak.beregnetTotalbidrag shouldBe BigDecimal("4200.00")
        rad.resultatNyBeregning.beregnetTotalbidrag shouldBe BigDecimal("3500.00")
        rad.beregnetTotalbidragDiff shouldBe BigDecimal("-700.00")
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

        // When
        val avvik = service.validerBidragVedtak(vedtak)

        // Then
        avvik.shouldBeEmpty()
        verify(exactly = 0) { validerBidragBeregningService.beregnPåNytt(any(), any()) }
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

        // When
        val avvik = service.validerBidragVedtak(vedtak)

        // Then
        avvik.shouldHaveSize(1)
        val rad = avvik.first()
        rad.periode.til.shouldBeNull()
        rad.vedtaksidLøpendeBidrag shouldBe 77
        rad.resultatVedtak.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_2
        rad.resultatNyBeregning.samværsklasse.shouldBeNull()
        rad.resultatVedtak.beregnetTotalbidrag shouldBe BigDecimal("4200.00")
        rad.resultatNyBeregning.beregnetTotalbidrag shouldBe BigDecimal("3000.00")
        rad.beregnetTotalbidragDiff shouldBe BigDecimal("-1200.00")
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
