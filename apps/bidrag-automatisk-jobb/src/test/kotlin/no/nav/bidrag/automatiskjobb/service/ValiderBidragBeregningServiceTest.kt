package no.nav.bidrag.automatiskjobb.service

import com.fasterxml.jackson.databind.node.POJONode
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.verify
import no.nav.bidrag.beregn.barnebidrag.BeregnBarnebidragApi
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragMedBeregning
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragPeriodeMedBeregning
import no.nav.bidrag.beregn.barnebidrag.unleash.BarnebidragUnleashFeatures
import no.nav.bidrag.beregn.core.exception.IkkeFullBidragsevneOgUfullstendigeGrunnlagBeregningException
import no.nav.bidrag.commons.unleash.UnleashFeaturesProvider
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
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BeregnetBarnebidragResultat
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BeregnetBarnebidragResultatV2
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.ResultatBeregning
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.ResultatPeriode
import no.nav.bidrag.transport.behandling.beregning.felles.BeregnGrunnlag
import no.nav.bidrag.transport.behandling.beregning.felles.BidragBeregningResponsDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.BeregnetBidragPerBarn
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningAndelAvBidragsevne
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragTilFordelingLøpendeBidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragspliktigesBeregnedeTotalbidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningEvne25ProsentAvInntekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningSumBidragTilFordeling
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.Person
import no.nav.bidrag.transport.behandling.felles.grunnlag.SjablonSamværsfradragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.SluttberegningBarnebidragV2
import no.nav.bidrag.transport.behandling.felles.grunnlag.ValutaPar
import no.nav.bidrag.transport.behandling.felles.grunnlag.ValutakursGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.VirkningstidspunktGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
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
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidrag as LøpendeBidragGrunnlagItem

class ValiderBidragBeregningServiceTest {
    private val beregnBarnebidragApi: BeregnBarnebidragApi = mockk()
    private lateinit var service: ValiderBidragBeregningService

    @BeforeEach
    fun setup() {
        service = ValiderBidragBeregningService(beregnBarnebidragApi)
        mockkObject(UnleashFeaturesProvider)
        every { UnleashFeaturesProvider.isEnabled(any(), any(), any()) } returns false
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(UnleashFeaturesProvider)
    }

    @Test
    fun `skal lese vedtakets evnesprekk og beløp fra grunnlag, kalle beregnV2 én gang og finne beregningsavvik`() {
        // Given
        val bpIdent = Personident("11111111111")
        val løpendeBarnIdent = Personident("22222222222")
        val søknadsbarnIdent = Personident("33333333333")
        val vedtakstidspunkt = LocalDateTime.of(2025, 3, 15, 10, 0)
        val vedtak = opprettVedtak(
            bpIdent = bpIdent,
            søknadsbarnIdent = søknadsbarnIdent,
            løpendeBarnIdent = løpendeBarnIdent,
            virkningstidspunkt = LocalDate.of(2025, 1, 1),
            beregnTilDato = null,
            vedtakstidspunkt = vedtakstidspunkt,
            samværsklasseVedtak = Samværsklasse.SAMVÆRSKLASSE_2,
            beløpVedtak = BigDecimal("4000.00"),
            evnesprekkVedtak = false,
        )

        val løpendeBidragNyBeregning = listOf(
            LøpendeBidragMedBeregning(
                sak = Saksnummer("2300009"),
                type = Stønadstype.BIDRAG,
                kravhaver = løpendeBarnIdent,
                periodeListe = listOf(
                    LøpendeBidragPeriodeMedBeregning(
                        periode = ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 6)),
                        løpendeBeløp = BigDecimal("3000.00"),
                        valutakode = "NOK",
                        beregning = BidragBeregningResponsDto.BidragBeregning(
                            periode = ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 6)),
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

        val fangetLøpendeSlot = slot<List<BeregnGrunnlag>>()
        val beregningsperiodeSlot = slot<ÅrMånedsperiode>()
        every {
            beregnBarnebidragApi.beregnV2(
                beregningsperiode = capture(beregningsperiodeSlot),
                grunnlagSøknadsbarnListe = any(),
                grunnlagLøpendeBidragListe = capture(fangetLøpendeSlot),
                grunnlagPrivatAvtaleListe = any(),
                grunnlagValutakursListe = any(),
                grunnlagOpprinneligBeregningListe = any(),
            )
        } returns listOf(
            opprettBeregningResultat(
                barnIdent = søknadsbarnIdent,
                perioder = listOf(
                    ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 2)) to BigDecimal("4000"),
                    ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 4)) to BigDecimal("3400"),
                ),
                evnesprekkPerioder = listOf(
                    ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 2)) to false,
                    ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 4)) to true,
                ),
            ),
        )

        // When
        val beregningResultat = service.beregnPåNytt(vedtak, løpendeBidragNyBeregning)
        val beregningsAvvik = service.finnBeregningsavvik(beregningResultat).filter { it.harAvvik }

        // Then
        verify(exactly = 1) { beregnBarnebidragApi.beregnV2(any(), any(), any(), any(), any(), any()) }
        beregningsperiodeSlot.captured shouldBe ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 4))

        beregningsAvvik.shouldHaveSize(1)
        val avvik = beregningsAvvik.single()
        avvik.periode shouldBe ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 4))
        avvik.evnesprekkVedtak shouldBe false
        avvik.evnesprekkNyBeregning shouldBe true
        avvik.beløpVedtak shouldBe BigDecimal("4000.00")
        avvik.beløpNyBeregning shouldBe BigDecimal("3400.00")
        avvik.beløpDiff shouldBe BigDecimal("-600.00")

        val nyttLøpendeBeregnGrunnlag = fangetLøpendeSlot.captured.single()
        nyttLøpendeBeregnGrunnlag.periode shouldBe ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 4))
        val nyeLøpendePerioder = nyttLøpendeBeregnGrunnlag
            .grunnlagListe
            .filter { it.type == Grunnlagstype.LØPENDE_BIDRAG_PERIODE }
            .map { it.innholdTilObjekt<LøpendeBidragPeriode>() }
        nyeLøpendePerioder.shouldHaveSize(1)
        nyeLøpendePerioder[0].periode shouldBe ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 4))
        nyeLøpendePerioder[0].samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_1
        nyeLøpendePerioder[0].løpendeBeløp shouldBe BigDecimal("3000.00")
        nyeLøpendePerioder[0].vedtaksid shouldBe 55
    }

    @Test
    fun `skal trekke ut evnesprekk fra IkkeFullBidragsevneOgUfullstendigeGrunnlagBeregningException`() {
        // Given
        val bpIdent = Personident("11111111111")
        val løpendeBarnIdent = Personident("22222222222")
        val søknadsbarnIdent = Personident("33333333333")
        val vedtak = opprettVedtak(
            bpIdent = bpIdent,
            søknadsbarnIdent = søknadsbarnIdent,
            løpendeBarnIdent = løpendeBarnIdent,
            virkningstidspunkt = LocalDate.of(2025, 1, 1),
            beregnTilDato = YearMonth.of(2025, 3),
            vedtakstidspunkt = LocalDateTime.of(2025, 3, 1, 12, 0),
            samværsklasseVedtak = Samværsklasse.SAMVÆRSKLASSE_2,
            beløpVedtak = BigDecimal("3500"),
            evnesprekkVedtak = false,
        )

        val resultatMedEvnesprekk = listOf(
            opprettBeregningResultat(
                barnIdent = søknadsbarnIdent,
                perioder = listOf(
                    ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 3)) to BigDecimal("3000"),
                ),
                evnesprekkPerioder = listOf(
                    ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 3)) to true,
                ),
            ),
        )

        every {
            beregnBarnebidragApi.beregnV2(any(), any(), any(), any(), any(), any())
        } throws IkkeFullBidragsevneOgUfullstendigeGrunnlagBeregningException(
            melding = "Evnesprekk med ufullstendige grunnlag",
            data = resultatMedEvnesprekk,
        )

        // When
        val beregningResultat = service.beregnPåNytt(vedtak, emptyList())
        val beregningsAvvik = service.finnBeregningsavvik(beregningResultat).filter { it.harAvvik }

        // Then
        beregningsAvvik.shouldHaveSize(1)
        val avvik = beregningsAvvik.single()
        avvik.evnesprekkVedtak shouldBe false
        avvik.evnesprekkNyBeregning shouldBe true
        avvik.beløpDiff shouldBe BigDecimal("-500.00")
    }

    @Test
    fun `skal gi beløpDiff 0 når beløp kun har ulik BigDecimal-skala`() {
        // Given
        val bpIdent = Personident("11111111111")
        val løpendeBarnIdent = Personident("22222222222")
        val søknadsbarnIdent = Personident("33333333333")
        val vedtak = opprettVedtak(
            bpIdent = bpIdent,
            søknadsbarnIdent = søknadsbarnIdent,
            løpendeBarnIdent = løpendeBarnIdent,
            virkningstidspunkt = LocalDate.of(2025, 1, 1),
            beregnTilDato = YearMonth.of(2025, 3),
            vedtakstidspunkt = LocalDateTime.of(2025, 3, 1, 12, 0),
            samværsklasseVedtak = Samværsklasse.SAMVÆRSKLASSE_2,
            beløpVedtak = BigDecimal("3500.00"),
            evnesprekkVedtak = false,
        )

        every {
            beregnBarnebidragApi.beregnV2(any(), any(), any(), any(), any(), any())
        } returns listOf(
            opprettBeregningResultat(
                barnIdent = søknadsbarnIdent,
                perioder = listOf(ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 3)) to BigDecimal("3500")),
                evnesprekkPerioder = listOf(ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 3)) to false),
            ),
        )

        // When
        val beregningResultat = service.beregnPåNytt(vedtak, emptyList())
        val beregningsAvvik = service.finnBeregningsavvik(beregningResultat).filter { it.harAvvik }

        // Then
        beregningsAvvik.shouldHaveSize(0)
    }

    @Test
    fun `skal fange uventet beregningsfeil i feilmelding`() {
        // Given
        val vedtak = opprettVedtak(
            bpIdent = Personident("11111111111"),
            søknadsbarnIdent = Personident("33333333333"),
            løpendeBarnIdent = Personident("22222222222"),
            virkningstidspunkt = LocalDate.of(2025, 1, 1),
            beregnTilDato = YearMonth.of(2025, 3),
            vedtakstidspunkt = LocalDateTime.of(2025, 3, 1, 12, 0),
            samværsklasseVedtak = Samværsklasse.SAMVÆRSKLASSE_2,
        )
        every {
            beregnBarnebidragApi.beregnV2(any(), any(), any(), any(), any(), any())
        } throws IllegalStateException("Mangler inntektsgrunnlag")

        // When
        val beregningResultat = service.beregnPåNytt(vedtak, emptyList())

        // Then
        beregningResultat.feilmelding.shouldNotBeNull()
        beregningResultat.feilmelding shouldBe "Mangler inntektsgrunnlag"
    }

    @Test
    fun `skal finne beregningsavvik per delperiode`() {
        // Given
        val bpIdent = Personident("11111111111")
        val løpendeBarnIdent = Personident("22222222222")
        val søknadsbarnIdent = Personident("33333333333")
        val vedtak = opprettVedtak(
            bpIdent = bpIdent,
            søknadsbarnIdent = søknadsbarnIdent,
            løpendeBarnIdent = løpendeBarnIdent,
            virkningstidspunkt = LocalDate.of(2025, 1, 1),
            beregnTilDato = YearMonth.of(2025, 4),
            vedtakstidspunkt = LocalDateTime.of(2025, 3, 15, 10, 0),
            samværsklasseVedtak = Samværsklasse.SAMVÆRSKLASSE_2,
            beløpVedtak = BigDecimal("4000.00"),
            evnesprekkVedtak = false,
        )

        every {
            beregnBarnebidragApi.beregnV2(any(), any(), any(), any(), any(), any())
        } returns listOf(
            opprettBeregningResultat(
                barnIdent = søknadsbarnIdent,
                perioder = listOf(
                    ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 2)) to BigDecimal("4000"),
                    ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 4)) to BigDecimal("3400"),
                ),
                evnesprekkPerioder = listOf(
                    ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 2)) to false,
                    ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 4)) to true,
                ),
            ),
        )

        // When
        val beregningResultat = service.beregnPåNytt(vedtak, emptyList())
        val beregningsAvvik = service.finnBeregningsavvik(beregningResultat).filter { it.harAvvik }

        // Then
        beregningsAvvik.shouldHaveSize(1)
        val avvik = beregningsAvvik.first()
        avvik.periode shouldBe ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 4))
        avvik.evnesprekkVedtak shouldBe false
        avvik.evnesprekkNyBeregning shouldBe true
        avvik.beløpVedtak shouldBe BigDecimal("4000.00")
        avvik.beløpNyBeregning shouldBe BigDecimal("3400.00")
        avvik.beløpDiff shouldBe BigDecimal("-600.00")
    }

    @Test
    fun `skal beregne beløpavvik separat for hvert søknadsbarn`() {
        // Given
        val beregningsperiode = ÅrMånedsperiode(
            YearMonth.of(2026, 1),
            YearMonth.of(2026, 3),
        )
        val beregningResultat = ValiderBidragBeregningService.NyBeregningResultat(
            beregningsperiode = beregningsperiode,
            søknadsbarnReferanser = listOf("barn-1", "barn-2"),
            sluttberegningPerBarnVedtak = mapOf(
                "barn-1" to listOf(
                    ValiderBidragBeregningService.PeriodeBeløp(
                        beregningsperiode,
                        BigDecimal("4000"),
                    ),
                ),
                "barn-2" to listOf(
                    ValiderBidragBeregningService.PeriodeBeløp(
                        beregningsperiode,
                        BigDecimal("3000"),
                    ),
                ),
            ),
            sluttberegningPerBarnNyBeregning = mapOf(
                "barn-1" to listOf(
                    ValiderBidragBeregningService.PeriodeBeløp(
                        beregningsperiode,
                        BigDecimal("3800"),
                    ),
                ),
                "barn-2" to listOf(
                    ValiderBidragBeregningService.PeriodeBeløp(
                        beregningsperiode,
                        BigDecimal("3000"),
                    ),
                ),
            ),
        )

        // When
        val beregningsAvvik = service.finnBeregningsavvik(beregningResultat).filter { it.harAvvik }

        // Then
        beregningsAvvik.shouldHaveSize(1)
        val avvikBarn1 = beregningsAvvik.single { it.søknadsbarnReferanse == "barn-1" }
        avvikBarn1.beløpVedtak shouldBe BigDecimal("4000.00")
        avvikBarn1.beløpNyBeregning shouldBe BigDecimal("3800.00")
        avvikBarn1.beløpDiff shouldBe BigDecimal("-200.00")
    }

    @Test
    fun `skal splitte beregningsavvik ved alle periodebrudd`() {
        // Given
        val beregningsperiode = ÅrMånedsperiode(
            YearMonth.of(2026, 1),
            YearMonth.of(2027, 1),
        )
        val beregningResultat = ValiderBidragBeregningService.NyBeregningResultat(
            beregningsperiode = beregningsperiode,
            søknadsbarnReferanser = listOf("søknadsbarn"),
            sluttberegningPerBarnVedtak = mapOf(
                "søknadsbarn" to listOf(
                    ValiderBidragBeregningService.PeriodeBeløp(
                        ÅrMånedsperiode(YearMonth.of(2026, 1), YearMonth.of(2026, 7)),
                        BigDecimal("4000"),
                    ),
                    ValiderBidragBeregningService.PeriodeBeløp(
                        ÅrMånedsperiode(YearMonth.of(2026, 7), YearMonth.of(2027, 1)),
                        BigDecimal("4000"),
                    ),
                ),
            ),
            sluttberegningPerBarnNyBeregning = mapOf(
                "søknadsbarn" to listOf(
                    ValiderBidragBeregningService.PeriodeBeløp(
                        ÅrMånedsperiode(YearMonth.of(2026, 1), YearMonth.of(2026, 2)),
                        BigDecimal("4000"),
                    ),
                    ValiderBidragBeregningService.PeriodeBeløp(
                        ÅrMånedsperiode(YearMonth.of(2026, 2), YearMonth.of(2026, 10)),
                        BigDecimal("3400"),
                    ),
                    ValiderBidragBeregningService.PeriodeBeløp(
                        ÅrMånedsperiode(YearMonth.of(2026, 10), YearMonth.of(2027, 1)),
                        BigDecimal("3400"),
                    ),
                ),
            ),
        )

        // When
        val beregningsAvvik = service.finnBeregningsavvik(beregningResultat).filter { it.harAvvik }

        // Then
        beregningsAvvik.map { it.periode } shouldBe listOf(
            ÅrMånedsperiode(YearMonth.of(2026, 2), YearMonth.of(2026, 7)),
            ÅrMånedsperiode(YearMonth.of(2026, 7), YearMonth.of(2026, 10)),
            ÅrMånedsperiode(YearMonth.of(2026, 10), YearMonth.of(2027, 1)),
        )
        beregningsAvvik.map { it.beløpDiff } shouldBe listOf(
            BigDecimal("-600.00"),
            BigDecimal("-600.00"),
            BigDecimal("-600.00"),
        )
    }

    @Test
    fun `skal hente løpende bidrag og evnesprekk fra _2A i vedtak og koble direkte mot ny beregningsperiode`() {
        // Given
        every {
            UnleashFeaturesProvider.isEnabled(
                BarnebidragUnleashFeatures.BIDRAG_REDUKSJON_UNDERHOLDSKOSTNAD.featureName,
                false,
                false,
            )
        } returns true
        val bpRef = "person_bp"
        val søknadsbarnRef = "person_soknadsbarn"
        val løpendeBarnRef = "person_lopende_barn"
        val løpendeBarn2Ref = "person_lopende_barn_2"
        val periode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 4))
        val p2A = BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX

        val vedtakSluttberegning = GrunnlagDto(
            referanse = "sluttberegning_vedtak",
            type = Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG,
            gjelderBarnReferanse = søknadsbarnRef,
            grunnlagsreferanseListe = listOf("sum_fordeling$p2A", "sum_fordeling_2B", "evne$p2A"),
            innhold = POJONode(
                SluttberegningBarnebidragV2(
                    periode = periode,
                    beregnetBeløp = BigDecimal("4000"),
                    resultatBeløp = BigDecimal("4000"),
                ),
            ),
        )
        val vedtakGrunnlag = listOf(
            GrunnlagDto(
                referanse = løpendeBarnRef,
                type = Grunnlagstype.PERSON_BARN_BIDRAGSPLIKTIG,
                innhold = POJONode(Person(ident = Personident("22222222222"), fødselsdato = LocalDate.of(2019, 3, 1))),
            ),
            GrunnlagDto(
                referanse = løpendeBarn2Ref,
                type = Grunnlagstype.PERSON_BARN_BIDRAGSPLIKTIG,
                innhold = POJONode(Person(ident = Personident("44444444444"), fødselsdato = LocalDate.of(2018, 3, 1))),
            ),
            GrunnlagDto(
                referanse = "lopende_vedtak$p2A",
                type = Grunnlagstype.LØPENDE_BIDRAG_PERIODE,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = løpendeBarnRef,
                innhold = POJONode(
                    LøpendeBidragPeriode(
                        periode = periode,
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
                referanse = "fordeling_lopende_vedtak$p2A",
                type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = løpendeBarnRef,
                grunnlagsreferanseListe = listOf("lopende_vedtak$p2A"),
                innhold = POJONode(
                    DelberegningBidragTilFordelingLøpendeBidrag(
                        periode = periode,
                        valutakode = Valutakode.NOK,
                        reduksjonUnderholdskostnad = BigDecimal.ZERO,
                        samværsfradrag = BigDecimal("1200.00"),
                        bidragTilFordeling = BigDecimal("4200.00"),
                        bidragTilFordelingNOK = BigDecimal("4200.00"),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "sum_fordeling$p2A",
                type = Grunnlagstype.DELBEREGNING_SUM_BIDRAG_TIL_FORDELING,
                gjelderReferanse = bpRef,
                grunnlagsreferanseListe = listOf("fordeling_lopende_vedtak$p2A", "fordeling_lopende_vedtak_2$p2A"),
                innhold = POJONode(
                    DelberegningSumBidragTilFordeling(
                        periode = periode,
                        sumBidragTilFordeling = BigDecimal("9900.00"),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "lopende_vedtak_2$p2A",
                type = Grunnlagstype.LØPENDE_BIDRAG_PERIODE,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = løpendeBarn2Ref,
                innhold = POJONode(
                    LøpendeBidragPeriode(
                        periode = periode,
                        saksnummer = Saksnummer("2300010"),
                        stønadstype = Stønadstype.BIDRAG,
                        løpendeBeløp = BigDecimal("1500.00"),
                        valutakode = Valutakode.SEK,
                        samværsklasse = Samværsklasse.SAMVÆRSKLASSE_3,
                        beregnetBeløp = BigDecimal("1500.00"),
                        faktiskBeløp = BigDecimal("1500.00"),
                        vedtaksid = 56,
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "fordeling_lopende_vedtak_2$p2A",
                type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = løpendeBarn2Ref,
                grunnlagsreferanseListe = listOf("lopende_vedtak_2$p2A", "valutakurs_vedtak"),
                innhold = POJONode(
                    DelberegningBidragTilFordelingLøpendeBidrag(
                        periode = periode,
                        valutakode = Valutakode.SEK,
                        reduksjonUnderholdskostnad = BigDecimal.ZERO,
                        samværsfradrag = BigDecimal("200.00"),
                        bidragTilFordeling = BigDecimal("1700.00"),
                        bidragTilFordelingNOK = BigDecimal("3400.00"),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "valutakurs_vedtak",
                type = Grunnlagstype.VALUTAKURS_GRUNNLAG,
                innhold = POJONode(
                    ValutakursGrunnlag(
                        periode = periode,
                        valutakursListe = listOf(
                            ValutaPar(Valutakode.SEK, Valutakode.NOK, BigDecimal("2.00")),
                        ),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "lopende_vedtak_2B",
                type = Grunnlagstype.LØPENDE_BIDRAG_PERIODE,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = løpendeBarnRef,
                innhold = POJONode(
                    LøpendeBidragPeriode(
                        periode = periode,
                        saksnummer = Saksnummer("2300009"),
                        stønadstype = Stønadstype.BIDRAG,
                        løpendeBeløp = BigDecimal("3000.00"),
                        valutakode = Valutakode.NOK,
                        samværsklasse = Samværsklasse.SAMVÆRSKLASSE_4,
                        beregnetBeløp = BigDecimal("3000.00"),
                        faktiskBeløp = BigDecimal("3000.00"),
                        vedtaksid = 55,
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "fordeling_lopende_2B",
                type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = løpendeBarnRef,
                grunnlagsreferanseListe = listOf("lopende_vedtak_2B"),
                innhold = POJONode(
                    DelberegningBidragTilFordelingLøpendeBidrag(
                        periode = periode,
                        valutakode = Valutakode.NOK,
                        reduksjonUnderholdskostnad = BigDecimal.ZERO,
                        samværsfradrag = BigDecimal("2000.00"),
                        bidragTilFordeling = BigDecimal("5000.00"),
                        bidragTilFordelingNOK = BigDecimal("5000.00"),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "sum_fordeling_2B",
                type = Grunnlagstype.DELBEREGNING_SUM_BIDRAG_TIL_FORDELING,
                gjelderReferanse = bpRef,
                grunnlagsreferanseListe = listOf("fordeling_lopende_2B"),
                innhold = POJONode(
                    DelberegningSumBidragTilFordeling(
                        periode = periode,
                        sumBidragTilFordeling = BigDecimal("9000.00"),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "evne$p2A",
                type = Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE,
                gjelderBarnReferanse = søknadsbarnRef,
                innhold = POJONode(
                    DelberegningAndelAvBidragsevne(
                        periode = periode,
                        andelAvSumBidragTilFordelingFaktor = BigDecimal.ONE,
                        andelAvEvneBeløp = BigDecimal("4000"),
                        bidragEtterFordeling = BigDecimal("4000"),
                        harBPFullEvne = true,
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "bp_evne$p2A",
                type = Grunnlagstype.DELBEREGNING_EVNE_25PROSENTAVINNTEKT,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = søknadsbarnRef,
                innhold = POJONode(
                    DelberegningEvne25ProsentAvInntekt(
                        periode = periode,
                        evneJustertFor25ProsentAvInntekt = BigDecimal("12500"),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "evne_2B",
                type = Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE,
                gjelderBarnReferanse = søknadsbarnRef,
                innhold = POJONode(
                    DelberegningAndelAvBidragsevne(
                        periode = periode,
                        andelAvSumBidragTilFordelingFaktor = BigDecimal.ONE,
                        andelAvEvneBeløp = BigDecimal("4000"),
                        bidragEtterFordeling = BigDecimal("4000"),
                        harBPFullEvne = false,
                    ),
                ),
            ),
            vedtakSluttberegning,
        )

        val nySluttberegning = GrunnlagDto(
            referanse = "sluttberegning_ny",
            type = Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG,
            gjelderBarnReferanse = søknadsbarnRef,
            grunnlagsreferanseListe = listOf("sum_fordeling_ny", "evne_ny"),
            innhold = POJONode(
                SluttberegningBarnebidragV2(
                    periode = periode,
                    beregnetBeløp = BigDecimal("3400"),
                    resultatBeløp = BigDecimal("3400"),
                ),
            ),
        )
        val nyGrunnlag = listOf(
            GrunnlagDto(
                referanse = løpendeBarn2Ref,
                type = Grunnlagstype.PERSON_BARN_BIDRAGSPLIKTIG,
                innhold = POJONode(Person(ident = Personident("44444444444"), fødselsdato = LocalDate.of(2018, 3, 1))),
            ),
            GrunnlagDto(
                referanse = "lopende_ny",
                type = Grunnlagstype.LØPENDE_BIDRAG_PERIODE,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = løpendeBarnRef,
                innhold = POJONode(
                    LøpendeBidragPeriode(
                        periode = periode,
                        saksnummer = Saksnummer("2300009"),
                        stønadstype = Stønadstype.BIDRAG,
                        løpendeBeløp = BigDecimal("3000.00"),
                        valutakode = Valutakode.NOK,
                        samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                        beregnetBeløp = BigDecimal("3000.00"),
                        faktiskBeløp = BigDecimal("3000.00"),
                        vedtaksid = 55,
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "fordeling_lopende_ny",
                type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = løpendeBarnRef,
                grunnlagsreferanseListe = listOf("lopende_ny"),
                innhold = POJONode(
                    DelberegningBidragTilFordelingLøpendeBidrag(
                        periode = periode,
                        valutakode = Valutakode.NOK,
                        reduksjonUnderholdskostnad = BigDecimal.ZERO,
                        samværsfradrag = BigDecimal("500.00"),
                        bidragTilFordeling = BigDecimal("3500.00"),
                        bidragTilFordelingNOK = BigDecimal("3500.00"),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "sum_fordeling_ny",
                type = Grunnlagstype.DELBEREGNING_SUM_BIDRAG_TIL_FORDELING,
                gjelderReferanse = bpRef,
                grunnlagsreferanseListe = listOf("fordeling_lopende_ny", "fordeling_lopende_ny_2"),
                innhold = POJONode(
                    DelberegningSumBidragTilFordeling(
                        periode = periode,
                        sumBidragTilFordeling = BigDecimal("8900.00"),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "lopende_ny_2",
                type = Grunnlagstype.LØPENDE_BIDRAG_PERIODE,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = løpendeBarn2Ref,
                innhold = POJONode(
                    LøpendeBidragPeriode(
                        periode = periode,
                        saksnummer = Saksnummer("2300010"),
                        stønadstype = Stønadstype.BIDRAG,
                        løpendeBeløp = BigDecimal("1500.00"),
                        valutakode = Valutakode.SEK,
                        samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                        beregnetBeløp = BigDecimal("1500.00"),
                        faktiskBeløp = BigDecimal("1500.00"),
                        vedtaksid = 56,
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "fordeling_lopende_ny_2",
                type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = løpendeBarn2Ref,
                grunnlagsreferanseListe = listOf("lopende_ny_2", "valutakurs_ny"),
                innhold = POJONode(
                    DelberegningBidragTilFordelingLøpendeBidrag(
                        periode = periode,
                        valutakode = Valutakode.SEK,
                        reduksjonUnderholdskostnad = BigDecimal("400.00"),
                        samværsfradrag = BigDecimal("0.00"),
                        bidragTilFordeling = BigDecimal("1900.00"),
                        bidragTilFordelingNOK = BigDecimal("3800.00"),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "valutakurs_ny",
                type = Grunnlagstype.VALUTAKURS_GRUNNLAG,
                innhold = POJONode(
                    ValutakursGrunnlag(
                        periode = periode,
                        valutakursListe = listOf(
                            ValutaPar(Valutakode.SEK, Valutakode.NOK, BigDecimal("2.00")),
                        ),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "evne_ny",
                type = Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE,
                gjelderBarnReferanse = søknadsbarnRef,
                innhold = POJONode(
                    DelberegningAndelAvBidragsevne(
                        periode = periode,
                        andelAvSumBidragTilFordelingFaktor = BigDecimal.ONE,
                        andelAvEvneBeløp = BigDecimal("3400"),
                        bidragEtterFordeling = BigDecimal("3400"),
                        harBPFullEvne = false,
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "bp_evne_ny$p2A",
                type = Grunnlagstype.DELBEREGNING_EVNE_25PROSENTAVINNTEKT,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = søknadsbarnRef,
                innhold = POJONode(
                    DelberegningEvne25ProsentAvInntekt(
                        periode = periode,
                        evneJustertFor25ProsentAvInntekt = BigDecimal("12000"),
                    ),
                ),
            ),
            nySluttberegning,
        )

        val beregningResultat = ValiderBidragBeregningService.NyBeregningResultat(
            beregningsperiode = periode,
            søknadsbarnReferanser = listOf(søknadsbarnRef),
            vedtakGrunnlagListe = vedtakGrunnlag,
            nyGrunnlagListe = nyGrunnlag,
            løpendeBidragNyBeregning = listOf(
                opprettNyberegnetLøpendeBidrag(
                    periode = periode,
                    saksnummer = "2300009",
                    barnIdent = "22222222222",
                    løpendeBeløp = BigDecimal("3000.00"),
                    valutakode = "NOK",
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                    beløpSamvær = BigDecimal("500.00"),
                ),
                opprettNyberegnetLøpendeBidrag(
                    periode = periode,
                    saksnummer = "2300010",
                    barnIdent = "44444444444",
                    løpendeBeløp = BigDecimal("1500.00"),
                    valutakode = "SEK",
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                    beløpSamvær = BigDecimal.ZERO,
                    bruttoBidragEtterBarnetilleggBM = BigDecimal("400.00"),
                ),
            ),
            valutakursGrunnlagListe = nyGrunnlag.filter { it.type == Grunnlagstype.VALUTAKURS_GRUNNLAG },
            sluttberegningPerBarnVedtak = mapOf(
                søknadsbarnRef to listOf(
                    ValiderBidragBeregningService.PeriodeBeløp(periode, BigDecimal("4000"), vedtakSluttberegning),
                ),
            ),
            sluttberegningPerBarnNyBeregning = mapOf(
                søknadsbarnRef to listOf(
                    ValiderBidragBeregningService.PeriodeBeløp(periode, BigDecimal("3400"), nySluttberegning),
                ),
            ),
        )

        // When
        val beregningsAvvik = service.finnBeregningsavvik(beregningResultat).filter { it.harAvvik }

        // Then
        beregningsAvvik.shouldHaveSize(1)
        val avvik = beregningsAvvik.single()
        avvik.periode shouldBe periode
        avvik.evnesprekkVedtak shouldBe false
        avvik.evnesprekkNyBeregning shouldBe true
        avvik.bpEvneVedtak shouldBe BigDecimal("12500.00")
        avvik.bpEvneNyBeregning shouldBe BigDecimal("12000.00")
        avvik.beløpVedtak shouldBe BigDecimal("4000.00")
        avvik.beløpNyBeregning shouldBe BigDecimal("3400.00")
        avvik.beløpDiff shouldBe BigDecimal("-600.00")
        avvik.løpendeBidragVedtak.shouldHaveSize(2)
        avvik.løpendeBidragNyBeregning.shouldHaveSize(2)
        val vedtakBarn = avvik.løpendeBidragVedtak.single { it.saksnummer == "2300009" }
        val nyBeregningBarn = avvik.løpendeBidragNyBeregning.single { it.saksnummer == "2300009" }
        val vedtakBarn2 = avvik.løpendeBidragVedtak.single { it.saksnummer == "2300010" }
        vedtakBarn.vedtaksid shouldBe 55
        vedtakBarn.løpendeBeløp shouldBe BigDecimal("3000.00")
        vedtakBarn.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_2
        nyBeregningBarn.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_1
        vedtakBarn.samværsfradrag shouldBe BigDecimal("1200.00")
        nyBeregningBarn.samværsfradrag shouldBe BigDecimal("500.00")
        avvik.løpendeBidragNyBeregning.single { it.saksnummer == "2300010" }.reduksjonUnderholdskostnad shouldBe
            BigDecimal("800.00")
        vedtakBarn2.løpendeBeløp shouldBe BigDecimal("3000.00")
        vedtakBarn2.samværsfradrag shouldBe BigDecimal("400.00")
        avvik.sumBeregnetTotalbidragVedtak shouldBe BigDecimal("7600.00")
        avvik.sumBeregnetTotalbidragNyBeregning shouldBe BigDecimal("7300.00")
        avvik.sumBeregnetTotalbidragDiff shouldBe BigDecimal("-300.00")
    }

    @Test
    fun `skal splitte ved delperiodebrudd i sum bidrag til fordeling og rapportere samværsklasseavvik selv uten beløpsendring`() {
        // Given
        val bpRef = "person_bp"
        val søknadsbarnRef = "person_soknadsbarn"
        val løpendeBarnRef = "person_lopende_barn"
        val helPeriode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 4))
        val førsteDel = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 2))
        val andreDel = ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 4))
        val p2A = BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX

        val vedtakGrunnlag = listOf(
            GrunnlagDto(
                referanse = løpendeBarnRef,
                type = Grunnlagstype.PERSON_BARN_BIDRAGSPLIKTIG,
                innhold = POJONode(Person(ident = Personident("22222222222"), fødselsdato = LocalDate.of(2019, 3, 1))),
            ),
            GrunnlagDto(
                referanse = "lopende_vedtak$p2A",
                type = Grunnlagstype.LØPENDE_BIDRAG_PERIODE,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = løpendeBarnRef,
                innhold = POJONode(
                    LøpendeBidragPeriode(
                        periode = helPeriode,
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
                referanse = "fordeling_vedtak$p2A",
                type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = løpendeBarnRef,
                grunnlagsreferanseListe = listOf("lopende_vedtak$p2A"),
                innhold = POJONode(
                    DelberegningBidragTilFordelingLøpendeBidrag(
                        periode = helPeriode,
                        valutakode = Valutakode.NOK,
                        reduksjonUnderholdskostnad = BigDecimal.ZERO,
                        samværsfradrag = BigDecimal("1200.00"),
                        bidragTilFordeling = BigDecimal("4200.00"),
                        bidragTilFordelingNOK = BigDecimal("4200.00"),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "sum_vedtak$p2A",
                type = Grunnlagstype.DELBEREGNING_SUM_BIDRAG_TIL_FORDELING,
                gjelderReferanse = bpRef,
                grunnlagsreferanseListe = listOf("fordeling_vedtak$p2A"),
                innhold = POJONode(DelberegningSumBidragTilFordeling(periode = helPeriode, sumBidragTilFordeling = BigDecimal("8200.00"))),
            ),
        )

        val nyGrunnlag = listOf(
            GrunnlagDto(
                referanse = "lopende_ny_1",
                type = Grunnlagstype.LØPENDE_BIDRAG_PERIODE,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = løpendeBarnRef,
                innhold = POJONode(
                    LøpendeBidragPeriode(
                        periode = førsteDel,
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
                referanse = "fordeling_ny_1",
                type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = løpendeBarnRef,
                grunnlagsreferanseListe = listOf("lopende_ny_1"),
                innhold = POJONode(
                    DelberegningBidragTilFordelingLøpendeBidrag(
                        periode = førsteDel,
                        valutakode = Valutakode.NOK,
                        reduksjonUnderholdskostnad = BigDecimal.ZERO,
                        samværsfradrag = BigDecimal("1200.00"),
                        bidragTilFordeling = BigDecimal("4200.00"),
                        bidragTilFordelingNOK = BigDecimal("4200.00"),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "sum_ny_1",
                type = Grunnlagstype.DELBEREGNING_SUM_BIDRAG_TIL_FORDELING,
                gjelderReferanse = bpRef,
                grunnlagsreferanseListe = listOf("fordeling_ny_1"),
                innhold = POJONode(DelberegningSumBidragTilFordeling(periode = førsteDel, sumBidragTilFordeling = BigDecimal("8200.00"))),
            ),
            GrunnlagDto(
                referanse = "lopende_ny_2",
                type = Grunnlagstype.LØPENDE_BIDRAG_PERIODE,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = løpendeBarnRef,
                innhold = POJONode(
                    LøpendeBidragPeriode(
                        periode = andreDel,
                        saksnummer = Saksnummer("2300009"),
                        stønadstype = Stønadstype.BIDRAG,
                        løpendeBeløp = BigDecimal("3000.00"),
                        valutakode = Valutakode.NOK,
                        samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                        beregnetBeløp = BigDecimal("3000.00"),
                        faktiskBeløp = BigDecimal("3000.00"),
                        vedtaksid = 55,
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "fordeling_ny_2",
                type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG,
                gjelderReferanse = bpRef,
                gjelderBarnReferanse = løpendeBarnRef,
                grunnlagsreferanseListe = listOf("lopende_ny_2"),
                innhold = POJONode(
                    DelberegningBidragTilFordelingLøpendeBidrag(
                        periode = andreDel,
                        valutakode = Valutakode.NOK,
                        reduksjonUnderholdskostnad = BigDecimal.ZERO,
                        samværsfradrag = BigDecimal("500.00"),
                        bidragTilFordeling = BigDecimal("3500.00"),
                        bidragTilFordelingNOK = BigDecimal("3500.00"),
                    ),
                ),
            ),
            GrunnlagDto(
                referanse = "sum_ny_2",
                type = Grunnlagstype.DELBEREGNING_SUM_BIDRAG_TIL_FORDELING,
                gjelderReferanse = bpRef,
                grunnlagsreferanseListe = listOf("fordeling_ny_2"),
                innhold = POJONode(DelberegningSumBidragTilFordeling(periode = andreDel, sumBidragTilFordeling = BigDecimal("7500.00"))),
            ),
        )

        val beregningResultat = ValiderBidragBeregningService.NyBeregningResultat(
            beregningsperiode = helPeriode,
            søknadsbarnReferanser = listOf(søknadsbarnRef),
            vedtakGrunnlagListe = vedtakGrunnlag,
            nyGrunnlagListe = nyGrunnlag,
            løpendeBidragNyBeregning = listOf(
                LøpendeBidragMedBeregning(
                    sak = Saksnummer("2300009"),
                    type = Stønadstype.BIDRAG,
                    kravhaver = Personident("22222222222"),
                    periodeListe = listOf(
                        LøpendeBidragPeriodeMedBeregning(
                            periode = førsteDel,
                            løpendeBeløp = BigDecimal("3000.00"),
                            valutakode = "NOK",
                            beregning = opprettBidragBeregning(
                                periode = førsteDel,
                                samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                                beløpSamvær = BigDecimal("1200.00"),
                            ),
                            periodeVedtaksid = 55,
                        ),
                        LøpendeBidragPeriodeMedBeregning(
                            periode = andreDel,
                            løpendeBeløp = BigDecimal("3000.00"),
                            valutakode = "NOK",
                            beregning = opprettBidragBeregning(
                                periode = andreDel,
                                samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                                beløpSamvær = BigDecimal("500.00"),
                            ),
                            periodeVedtaksid = 55,
                        ),
                    ),
                ),
            ),
            sluttberegningPerBarnVedtak = mapOf(
                søknadsbarnRef to listOf(ValiderBidragBeregningService.PeriodeBeløp(helPeriode, BigDecimal("4000"))),
            ),
            sluttberegningPerBarnNyBeregning = mapOf(
                søknadsbarnRef to listOf(ValiderBidragBeregningService.PeriodeBeløp(helPeriode, BigDecimal("4000"))),
            ),
        )

        // When
        val beregningsAvvik = service.finnBeregningsavvik(beregningResultat).filter { it.harAvvik }

        // Then
        beregningsAvvik.shouldHaveSize(1)
        val avvik = beregningsAvvik.single()
        avvik.periode shouldBe andreDel
        avvik.beløpDiff shouldBe BigDecimal("0.00")
        avvik.løpendeBidragVedtak.single().samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_2
        avvik.løpendeBidragNyBeregning.single().samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_1
        avvik.sumBeregnetTotalbidragDiff shouldBe BigDecimal("-700.00")
    }

    @Test
    fun `skal finne avvik på løpende bidrag for særbidrag inkludert valutaomregning`() {
        // Given
        val periode = ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 3))
        val barnRef1 = "person_barn_1"
        val barnRef2 = "person_barn_2"
        val vedtak = VedtakDto(
            vedtaksid = 300,
            kilde = Vedtakskilde.MANUELT,
            type = Vedtakstype.FASTSETTELSE,
            opprettetAv = "Z999999",
            opprettetAvNavn = "Test",
            kildeapplikasjon = "bidrag-behandling",
            vedtakstidspunkt = LocalDateTime.of(2025, 2, 10, 12, 0),
            enhetsnummer = Enhetsnummer("4806"),
            innkrevingUtsattTilDato = null,
            fastsattILand = null,
            opprettetTidspunkt = LocalDateTime.of(2025, 2, 10, 12, 0),
            unikReferanse = null,
            grunnlagListe = listOf(
                GrunnlagDto(
                    referanse = barnRef1,
                    type = Grunnlagstype.PERSON_SØKNADSBARN,
                    innhold = POJONode(Person(ident = Personident("22222222222"), fødselsdato = LocalDate.of(2016, 1, 1))),
                ),
                GrunnlagDto(
                    referanse = barnRef2,
                    type = Grunnlagstype.PERSON_SØKNADSBARN,
                    innhold = POJONode(Person(ident = Personident("44444444444"), fødselsdato = LocalDate.of(2018, 1, 1))),
                ),
                GrunnlagDto(
                    referanse = "valutakurs_sek",
                    type = Grunnlagstype.VALUTAKURS_GRUNNLAG,
                    innhold = POJONode(
                        ValutakursGrunnlag(
                            periode = periode,
                            valutakursListe = listOf(
                                ValutaPar(Valutakode.SEK, Valutakode.NOK, BigDecimal("2.00")),
                            ),
                        ),
                    ),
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
                                    gjelderBarn = barnRef1,
                                    vedtaksid = 55,
                                ),
                                LøpendeBidragGrunnlagItem(
                                    saksnummer = Saksnummer("2300010"),
                                    type = Stønadstype.BIDRAG,
                                    løpendeBeløp = BigDecimal("1500.00"),
                                    valutakode = Valutakode.SEK,
                                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                                    beregnetBeløp = BigDecimal("1500.00"),
                                    faktiskBeløp = BigDecimal("1500.00"),
                                    gjelderBarn = barnRef2,
                                    vedtaksid = 56,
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
                            periode = periode,
                            bidragspliktigesBeregnedeTotalbidrag = BigDecimal("7600.00"),
                            beregnetBidragPerBarnListe = listOf(
                                BeregnetBidragPerBarn(
                                    gjelderBarn = barnRef1,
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
                                BeregnetBidragPerBarn(
                                    gjelderBarn = barnRef2,
                                    saksnummer = Saksnummer("2300010"),
                                    løpendeBeløp = BigDecimal("1500.00"),
                                    valutakode = Valutakode.SEK,
                                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                                    samværsfradrag = BigDecimal("400.00"),
                                    beregnetBeløp = BigDecimal("1500.00"),
                                    faktiskBeløp = BigDecimal("1500.00"),
                                    reduksjonUnderholdskostnad = BigDecimal.ZERO,
                                    beregnetBidrag = BigDecimal("1700.00"),
                                    beregnetBidragNOK = BigDecimal("3400.00"),
                                    vedtaksid = 56,
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            stønadsendringListe = emptyList(),
            engangsbeløpListe = emptyList(),
            behandlingsreferanseListe = emptyList(),
        )
        val nyBeregning = listOf(
            opprettNyberegnetLøpendeBidrag(
                periode = periode,
                saksnummer = "2300009",
                barnIdent = "22222222222",
                løpendeBeløp = BigDecimal("3000.00"),
                valutakode = "NOK",
                samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                beløpSamvær = BigDecimal("500.00"),
            ),
            opprettNyberegnetLøpendeBidrag(
                periode = periode,
                saksnummer = "2300010",
                barnIdent = "44444444444",
                løpendeBeløp = BigDecimal("1500.00"),
                valutakode = "SEK",
                samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                beløpSamvær = BigDecimal("400.00"),
            ),
        )

        // When
        val resultat = service.finnLøpendeBidragAvvikForSærbidrag(vedtak, nyBeregning, periode)

        // Then
        resultat.harAvvik shouldBe true
        resultat.periode shouldBe periode
        resultat.sumBeregnetTotalbidragVedtak shouldBe BigDecimal("7600.00")
        resultat.sumBeregnetTotalbidragNyBeregning shouldBe BigDecimal("6900.00")
        resultat.sumBeregnetTotalbidragDiff shouldBe BigDecimal("-700.00")
        resultat.løpendeBidragVedtak.single { it.saksnummer == "2300010" }.løpendeBeløp shouldBe BigDecimal("3000.00")
        resultat.løpendeBidragNyBeregning.single { it.saksnummer == "2300010" }.samværsfradrag shouldBe BigDecimal("400.00")
    }

    @Test
    fun `skal ikke rapportere avvik for særbidrag når løpende bidrag er likt`() {
        // Given
        val periode = ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 3))
        val barnRef = "person_barn_1"
        val vedtak = VedtakDto(
            vedtaksid = 301,
            kilde = Vedtakskilde.MANUELT,
            type = Vedtakstype.FASTSETTELSE,
            opprettetAv = "Z999999",
            opprettetAvNavn = "Test",
            kildeapplikasjon = "bidrag-behandling",
            vedtakstidspunkt = LocalDateTime.of(2025, 2, 10, 12, 0),
            enhetsnummer = Enhetsnummer("4806"),
            innkrevingUtsattTilDato = null,
            fastsattILand = null,
            opprettetTidspunkt = LocalDateTime.of(2025, 2, 10, 12, 0),
            unikReferanse = null,
            grunnlagListe = listOf(
                GrunnlagDto(
                    referanse = barnRef,
                    type = Grunnlagstype.PERSON_SØKNADSBARN,
                    innhold = POJONode(Person(ident = Personident("22222222222"), fødselsdato = LocalDate.of(2016, 1, 1))),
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
                                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                                    beregnetBeløp = BigDecimal("3000.00"),
                                    faktiskBeløp = BigDecimal("3000.00"),
                                    gjelderBarn = barnRef,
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
                            periode = periode,
                            bidragspliktigesBeregnedeTotalbidrag = BigDecimal("3500.00"),
                            beregnetBidragPerBarnListe = listOf(
                                BeregnetBidragPerBarn(
                                    gjelderBarn = barnRef,
                                    saksnummer = Saksnummer("2300009"),
                                    løpendeBeløp = BigDecimal("3000.00"),
                                    valutakode = Valutakode.NOK,
                                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                                    samværsfradrag = BigDecimal("500.00"),
                                    beregnetBeløp = BigDecimal("3000.00"),
                                    faktiskBeløp = BigDecimal("3000.00"),
                                    reduksjonUnderholdskostnad = BigDecimal.ZERO,
                                    beregnetBidrag = BigDecimal("3500.00"),
                                    beregnetBidragNOK = BigDecimal("3500.00"),
                                    vedtaksid = 55,
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            stønadsendringListe = emptyList(),
            engangsbeløpListe = emptyList(),
            behandlingsreferanseListe = emptyList(),
        )
        val nyBeregning = listOf(
            opprettNyberegnetLøpendeBidrag(
                periode = periode,
                saksnummer = "2300009",
                barnIdent = "22222222222",
                løpendeBeløp = BigDecimal("3000.00"),
                valutakode = "NOK",
                samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                beløpSamvær = BigDecimal("500.00"),
            ),
        )

        // When
        val resultat = service.finnLøpendeBidragAvvikForSærbidrag(vedtak, nyBeregning, periode)

        // Then
        resultat.harAvvik shouldBe false
        resultat.sumBeregnetTotalbidragDiff shouldBe BigDecimal("0.00")
    }

    @Test
    fun `skal inkludere reduksjonUnderholdskostnad med avrundet beregnetBeløp og sjablon samværsfradrag for særbidrag`() {
        // Given
        val periode = ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 3))
        val barnRef = "person_barn_1"
        val vedtak = VedtakDto(
            vedtaksid = 302,
            kilde = Vedtakskilde.MANUELT,
            type = Vedtakstype.FASTSETTELSE,
            opprettetAv = "Z999999",
            opprettetAvNavn = "Test",
            kildeapplikasjon = "bidrag-behandling",
            vedtakstidspunkt = LocalDateTime.of(2025, 2, 10, 12, 0),
            enhetsnummer = Enhetsnummer("4806"),
            innkrevingUtsattTilDato = null,
            fastsattILand = null,
            opprettetTidspunkt = LocalDateTime.of(2025, 2, 10, 12, 0),
            unikReferanse = null,
            grunnlagListe = listOf(
                GrunnlagDto(
                    referanse = barnRef,
                    type = Grunnlagstype.PERSON_SØKNADSBARN,
                    innhold = POJONode(Person(ident = Personident("22222222222"), fødselsdato = LocalDate.of(2016, 1, 1))),
                ),
                GrunnlagDto(
                    referanse = "sjablon_samvaer",
                    type = Grunnlagstype.SJABLON_SAMVARSFRADRAG,
                    innhold = POJONode(
                        SjablonSamværsfradragPeriode(
                            periode = ÅrMånedsperiode(YearMonth.of(2024, 7), YearMonth.of(2025, 7)),
                            samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2.bisysKode,
                            alderTom = 10,
                            antallDagerTom = 8,
                            antallNetterTom = 8,
                            beløpFradrag = BigDecimal("1200.00"),
                        ),
                    ),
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
                                    løpendeBeløp = BigDecimal("2000.00"),
                                    valutakode = Valutakode.NOK,
                                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                                    beregnetBeløp = BigDecimal("2604.00"),
                                    faktiskBeløp = BigDecimal("2000.00"),
                                    gjelderBarn = barnRef,
                                    vedtaksid = 55,
                                    erVedtakKildeBBM = true,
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
                            periode = periode,
                            bidragspliktigesBeregnedeTotalbidrag = BigDecimal("3800.00"),
                            beregnetBidragPerBarnListe = listOf(
                                BeregnetBidragPerBarn(
                                    gjelderBarn = barnRef,
                                    saksnummer = Saksnummer("2300009"),
                                    løpendeBeløp = BigDecimal("2000.00"),
                                    valutakode = Valutakode.NOK,
                                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                                    samværsfradrag = BigDecimal("1200.00"),
                                    beregnetBeløp = BigDecimal("2600.00"),
                                    faktiskBeløp = BigDecimal("2000.00"),
                                    reduksjonUnderholdskostnad = BigDecimal("600.00"),
                                    beregnetBidrag = BigDecimal("3800.00"),
                                    beregnetBidragNOK = BigDecimal("3800.00"),
                                    vedtaksid = 55,
                                    erVedtakKildeBBM = true,
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            stønadsendringListe = emptyList(),
            engangsbeløpListe = emptyList(),
            behandlingsreferanseListe = emptyList(),
        )
        val nyBeregning = listOf(
            opprettNyberegnetLøpendeBidrag(
                periode = periode,
                saksnummer = "2300009",
                barnIdent = "22222222222",
                løpendeBeløp = BigDecimal("2000.00"),
                valutakode = "NOK",
                samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                beløpSamvær = BigDecimal.ZERO,
                beregnetBeløp = BigDecimal("2604.00"),
                faktiskBeløp = BigDecimal("2000.00"),
            ),
        )

        // When
        val resultat = service.finnLøpendeBidragAvvikForSærbidrag(vedtak, nyBeregning, periode)

        // Then
        resultat.harAvvik shouldBe false
        resultat.sumBeregnetTotalbidragVedtak shouldBe BigDecimal("3800.00")
        resultat.sumBeregnetTotalbidragNyBeregning shouldBe BigDecimal("3800.00")
        resultat.sumBeregnetTotalbidragDiff shouldBe BigDecimal("0.00")
        resultat.løpendeBidragNyBeregning.single().reduksjonUnderholdskostnad shouldBe BigDecimal("600.00")
        resultat.løpendeBidragNyBeregning.single().samværsfradrag shouldBe BigDecimal("1200.00")
    }

    private fun opprettBeregningResultat(
        barnIdent: Personident,
        perioder: List<Pair<ÅrMånedsperiode, BigDecimal>>,
        evnesprekkPerioder: List<Pair<ÅrMånedsperiode, Boolean>>,
    ): BeregnetBarnebidragResultatV2 {
        val barnRef = "person_soknadsbarn"
        val delberegningGrunnlag = evnesprekkPerioder.mapIndexed { idx, (periode, evnesprekk) ->
            GrunnlagDto(
                referanse = "delberegning_evne_$idx",
                type = Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE,
                gjelderBarnReferanse = barnRef,
                innhold = POJONode(
                    DelberegningAndelAvBidragsevne(
                        periode = periode,
                        andelAvSumBidragTilFordelingFaktor = BigDecimal.ONE,
                        andelAvEvneBeløp = BigDecimal("4000"),
                        bidragEtterFordeling = BigDecimal("4000"),
                        harBPFullEvne = !evnesprekk,
                    ),
                ),
            )
        }
        return BeregnetBarnebidragResultatV2(
            søknadsbarnreferanse = barnRef,
            beregnetBarnebidragResultat = BeregnetBarnebidragResultat(
                beregnetBarnebidragPeriodeListe = perioder.map { (periode, beløp) ->
                    ResultatPeriode(
                        periode = periode,
                        resultat = ResultatBeregning(beløp = beløp),
                        grunnlagsreferanseListe = emptyList(),
                    )
                },
                grunnlagListe = listOf(
                    GrunnlagDto(
                        referanse = barnRef,
                        type = Grunnlagstype.PERSON_SØKNADSBARN,
                        innhold = POJONode(Person(ident = barnIdent, fødselsdato = LocalDate.of(2020, 5, 1))),
                    ),
                ) + delberegningGrunnlag,
            ),
        )
    }

    private fun opprettNyberegnetLøpendeBidrag(
        periode: ÅrMånedsperiode,
        saksnummer: String,
        barnIdent: String,
        løpendeBeløp: BigDecimal,
        valutakode: String,
        samværsklasse: Samværsklasse,
        beløpSamvær: BigDecimal,
        bruttoBidragEtterBarnetilleggBM: BigDecimal? = null,
        beregnetBeløp: BigDecimal = BigDecimal("3000.00"),
        faktiskBeløp: BigDecimal = BigDecimal("3000.00"),
    ) = LøpendeBidragMedBeregning(
        sak = Saksnummer(saksnummer),
        type = Stønadstype.BIDRAG,
        kravhaver = Personident(barnIdent),
        periodeListe = listOf(
            LøpendeBidragPeriodeMedBeregning(
                periode = periode,
                løpendeBeløp = løpendeBeløp,
                valutakode = valutakode,
                beregning = opprettBidragBeregning(
                    periode = periode,
                    saksnummer = saksnummer,
                    barnIdent = barnIdent,
                    samværsklasse = samværsklasse,
                    beløpSamvær = beløpSamvær,
                    bruttoBidragEtterBarnetilleggBM = bruttoBidragEtterBarnetilleggBM,
                    beregnetBeløp = beregnetBeløp,
                    faktiskBeløp = faktiskBeløp,
                ),
                periodeVedtaksid = 55,
            ),
        ),
    )

    private fun opprettBidragBeregning(
        periode: ÅrMånedsperiode,
        saksnummer: String = "2300009",
        barnIdent: String = "22222222222",
        samværsklasse: Samværsklasse,
        beløpSamvær: BigDecimal,
        bruttoBidragEtterBarnetilleggBM: BigDecimal? = null,
        beregnetBeløp: BigDecimal = BigDecimal("3000.00"),
        faktiskBeløp: BigDecimal = BigDecimal("3000.00"),
    ) = BidragBeregningResponsDto.BidragBeregning(
        periode = periode,
        saksnummer = saksnummer,
        personidentBarn = Personident(barnIdent),
        datoSøknad = LocalDate.of(2024, 12, 1),
        beregnetBeløp = beregnetBeløp,
        faktiskBeløp = faktiskBeløp,
        beløpSamvær = beløpSamvær,
        stønadstype = Stønadstype.BIDRAG,
        samværsklasse = samværsklasse,
        vedtaksid = 55,
        bruttoBidragEtterBarnetilleggBM = bruttoBidragEtterBarnetilleggBM,
        bruttoBidragEtterBarnetilleggBP = BigDecimal.ZERO,
        erVedtakKildeBBM = bruttoBidragEtterBarnetilleggBM == null,
    )

    private fun opprettVedtak(
        bpIdent: Personident,
        søknadsbarnIdent: Personident,
        løpendeBarnIdent: Personident,
        virkningstidspunkt: LocalDate,
        beregnTilDato: YearMonth?,
        vedtakstidspunkt: LocalDateTime,
        samværsklasseVedtak: Samværsklasse,
        beløpVedtak: BigDecimal = BigDecimal("4000"),
        evnesprekkVedtak: Boolean = false,
    ): VedtakDto {
        val bpRef = "person_bp"
        val bmRef = "person_bm"
        val søknadsbarnRef = "person_soknadsbarn"
        val løpendeBarnRef = "person_lopende_barn"
        val sluttberegningRef = "sluttberegning_1"
        val periode = ÅrMånedsperiode(YearMonth.from(virkningstidspunkt), beregnTilDato)
        return VedtakDto(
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
                    referanse = bpRef,
                    type = Grunnlagstype.PERSON_BIDRAGSPLIKTIG,
                    innhold = POJONode(Person(ident = bpIdent, fødselsdato = LocalDate.of(1985, 1, 1))),
                ),
                GrunnlagDto(
                    referanse = bmRef,
                    type = Grunnlagstype.PERSON_BIDRAGSMOTTAKER,
                    innhold = POJONode(Person(ident = Personident("44444444444"), fødselsdato = LocalDate.of(1987, 2, 2))),
                ),
                GrunnlagDto(
                    referanse = søknadsbarnRef,
                    type = Grunnlagstype.PERSON_SØKNADSBARN,
                    innhold = POJONode(
                        Person(
                            ident = søknadsbarnIdent,
                            fødselsdato = LocalDate.of(2020, 5, 1),
                            bidragsmottaker = bmRef,
                            delAvOpprinneligBehandling = true,
                        ),
                    ),
                ),
                GrunnlagDto(
                    referanse = "virkning_1",
                    type = Grunnlagstype.VIRKNINGSTIDSPUNKT,
                    gjelderBarnReferanse = søknadsbarnRef,
                    innhold = POJONode(
                        VirkningstidspunktGrunnlag(
                            virkningstidspunkt = virkningstidspunkt,
                            beregnTilDato = beregnTilDato,
                        ),
                    ),
                ),
                GrunnlagDto(
                    referanse = løpendeBarnRef,
                    type = Grunnlagstype.PERSON_BARN_BIDRAGSPLIKTIG,
                    innhold = POJONode(Person(ident = løpendeBarnIdent, fødselsdato = LocalDate.of(2019, 3, 1))),
                ),
                GrunnlagDto(
                    referanse = "lopende_1",
                    type = Grunnlagstype.LØPENDE_BIDRAG_PERIODE,
                    gjelderReferanse = bpRef,
                    gjelderBarnReferanse = løpendeBarnRef,
                    innhold = POJONode(
                        LøpendeBidragPeriode(
                            periode = periode,
                            saksnummer = Saksnummer("2300009"),
                            stønadstype = Stønadstype.BIDRAG,
                            løpendeBeløp = BigDecimal("3000.00"),
                            valutakode = Valutakode.NOK,
                            samværsklasse = samværsklasseVedtak,
                            beregnetBeløp = BigDecimal("3000.00"),
                            faktiskBeløp = BigDecimal("3000.00"),
                            vedtaksid = 55,
                        ),
                    ),
                ),
                GrunnlagDto(
                    referanse = "delberegning_evne_vedtak",
                    type = Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE,
                    gjelderBarnReferanse = søknadsbarnRef,
                    innhold = POJONode(
                        DelberegningAndelAvBidragsevne(
                            periode = periode,
                            andelAvSumBidragTilFordelingFaktor = BigDecimal.ONE,
                            andelAvEvneBeløp = BigDecimal("4000"),
                            bidragEtterFordeling = BigDecimal("4000"),
                            harBPFullEvne = !evnesprekkVedtak,
                        ),
                    ),
                ),
                GrunnlagDto(
                    referanse = sluttberegningRef,
                    type = Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG,
                    gjelderBarnReferanse = søknadsbarnRef,
                    innhold = POJONode(
                        SluttberegningBarnebidragV2(
                            periode = periode,
                            beregnetBeløp = beløpVedtak,
                            resultatBeløp = beløpVedtak,
                        ),
                    ),
                ),
            ),
            stønadsendringListe = listOf(
                StønadsendringDto(
                    type = Stønadstype.BIDRAG,
                    sak = Saksnummer("2400001"),
                    skyldner = bpIdent,
                    kravhaver = søknadsbarnIdent,
                    mottaker = Personident("44444444444"),
                    førsteIndeksreguleringsår = null,
                    innkreving = Innkrevingstype.MED_INNKREVING,
                    beslutning = Beslutningstype.ENDRING,
                    omgjørVedtakId = null,
                    eksternReferanse = null,
                    grunnlagReferanseListe = emptyList(),
                    sisteVedtaksid = null,
                    periodeListe = listOf(
                        VedtakPeriodeDto(
                            periode = periode,
                            beløp = beløpVedtak,
                            valutakode = "NOK",
                            resultatkode = "KOSTNADSBEREGNET_BIDRAG",
                            delytelseId = null,
                            grunnlagReferanseListe = listOf(sluttberegningRef),
                        ),
                    ),
                ),
            ),
            engangsbeløpListe = emptyList(),
            behandlingsreferanseListe = emptyList(),
        )
    }
}
