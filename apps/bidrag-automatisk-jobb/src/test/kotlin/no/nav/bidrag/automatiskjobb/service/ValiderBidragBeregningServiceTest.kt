package no.nav.bidrag.automatiskjobb.service

import com.fasterxml.jackson.databind.node.POJONode
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningAvvikData
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningResultatData
import no.nav.bidrag.beregn.barnebidrag.BeregnBarnebidragApi
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragMedBeregning
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragPeriodeMedBeregning
import no.nav.bidrag.beregn.core.exception.IkkeFullBidragsevneOgUfullstendigeGrunnlagBeregningException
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
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningAndelAvBidragsevne
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.Person
import no.nav.bidrag.transport.behandling.felles.grunnlag.SluttberegningBarnebidragV2
import no.nav.bidrag.transport.behandling.felles.grunnlag.VirkningstidspunktGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
import no.nav.bidrag.transport.behandling.vedtak.response.StønadsendringDto
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakDto
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakPeriodeDto
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

class ValiderBidragBeregningServiceTest {
    private val beregnBarnebidragApi: BeregnBarnebidragApi = mockk()
    private lateinit var service: ValiderBidragBeregningService

    @BeforeEach
    fun setup() {
        service = ValiderBidragBeregningService(beregnBarnebidragApi)
    }

    @Test
    fun `skal lese gammel evnesprekk og beløp fra grunnlag, kalle beregnV2 én gang og berike avvik`() {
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
            gammelSamværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
            gammelBeløp = BigDecimal("4000.00"),
            gammelEvnesprekk = false,
        )

        val avvikInput = listOf(
            ValiderBeregningAvvikData(
                periode = ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 6)),
                saksnummer = "2300009",
                barnIdent = løpendeBarnIdent.verdi,
                stønadstype = Stønadstype.BIDRAG,
                vedtaksidLøpendeBidrag = 55,
                løpendeBidrag = BigDecimal("3000.00"),
                resultatVedtak = ValiderBeregningResultatData(samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2),
                resultatNyBeregning = ValiderBeregningResultatData(samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1),
            ),
        )

        val nyeLøpendeBidrag = listOf(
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
        val resultat = service.berikAvvikMedBeregning(vedtak, nyeLøpendeBidrag, avvikInput)

        // Then
        verify(exactly = 1) { beregnBarnebidragApi.beregnV2(any(), any(), any(), any(), any(), any()) }
        beregningsperiodeSlot.captured shouldBe ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 4))
        resultat.shouldHaveSize(1)

        val avvik = resultat.first()
        avvik.beregningFeilmelding.shouldBeNull()
        avvik.resultatVedtak.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_2
        avvik.resultatNyBeregning.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_1
        avvik.resultatVedtak.evnesprekk shouldBe false
        avvik.resultatNyBeregning.evnesprekk shouldBe true
        avvik.resultatVedtak.beregnetBeløp shouldBe BigDecimal("4000.00")
        avvik.resultatNyBeregning.beregnetBeløp shouldBe BigDecimal("3400.00")
        avvik.beregnetBeløpDiff shouldBe BigDecimal("-600.00")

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
            gammelSamværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
            gammelBeløp = BigDecimal("3500"),
            gammelEvnesprekk = false,
        )
        val avvikInput = listOf(
            ValiderBeregningAvvikData(
                periode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 3)),
                saksnummer = "2300009",
            ),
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
        val resultat = service.berikAvvikMedBeregning(vedtak, emptyList(), avvikInput)

        // Then
        resultat.shouldHaveSize(1)
        val avvik = resultat.first()
        avvik.beregningFeilmelding.shouldBeNull()
        avvik.resultatVedtak.evnesprekk shouldBe false
        avvik.resultatNyBeregning.evnesprekk shouldBe true
        avvik.beregnetBeløpDiff shouldBe BigDecimal("-500.00")
    }

    @Test
    fun `skal gi beregnetBeløpDiff 0 når beløp kun har ulik BigDecimal-skala`() {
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
            gammelSamværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
            gammelBeløp = BigDecimal("3500.00"),
            gammelEvnesprekk = false,
        )
        val avvikInput = listOf(
            ValiderBeregningAvvikData(
                periode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 3)),
                saksnummer = "2300009",
            ),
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
        val resultat = service.berikAvvikMedBeregning(vedtak, emptyList(), avvikInput)

        // Then
        resultat.shouldHaveSize(1)
        val avvik = resultat.first()
        avvik.beregningFeilmelding.shouldBeNull()
        avvik.resultatVedtak.evnesprekk shouldBe false
        avvik.resultatNyBeregning.evnesprekk shouldBe false
        avvik.beregnetBeløpDiff shouldBe BigDecimal("0.00")
    }

    @Test
    fun `skal fange uventet beregningsfeil i beregningFeilmelding på avvik`() {
        // Given
        val vedtak = opprettVedtak(
            bpIdent = Personident("11111111111"),
            søknadsbarnIdent = Personident("33333333333"),
            løpendeBarnIdent = Personident("22222222222"),
            virkningstidspunkt = LocalDate.of(2025, 1, 1),
            beregnTilDato = YearMonth.of(2025, 3),
            vedtakstidspunkt = LocalDateTime.of(2025, 3, 1, 12, 0),
            gammelSamværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
        )
        val avvikInput = listOf(
            ValiderBeregningAvvikData(
                periode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 3)),
                saksnummer = "2300009",
            ),
        )
        every {
            beregnBarnebidragApi.beregnV2(any(), any(), any(), any(), any(), any())
        } throws IllegalStateException("Mangler inntektsgrunnlag")

        // When
        val resultat = service.berikAvvikMedBeregning(vedtak, emptyList(), avvikInput)

        // Then
        resultat.shouldHaveSize(1)
        resultat.first().beregningFeilmelding.shouldNotBeNull()
        resultat.first().beregningFeilmelding shouldBe "Mangler inntektsgrunnlag"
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

    private fun opprettVedtak(
        bpIdent: Personident,
        søknadsbarnIdent: Personident,
        løpendeBarnIdent: Personident,
        virkningstidspunkt: LocalDate,
        beregnTilDato: YearMonth?,
        vedtakstidspunkt: LocalDateTime,
        gammelSamværsklasse: Samværsklasse,
        gammelBeløp: BigDecimal = BigDecimal("4000"),
        gammelEvnesprekk: Boolean = false,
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
                            samværsklasse = gammelSamværsklasse,
                            beregnetBeløp = BigDecimal("3000.00"),
                            faktiskBeløp = BigDecimal("3000.00"),
                            vedtaksid = 55,
                        ),
                    ),
                ),
                GrunnlagDto(
                    referanse = "delberegning_evne_gammel",
                    type = Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE,
                    gjelderBarnReferanse = søknadsbarnRef,
                    innhold = POJONode(
                        DelberegningAndelAvBidragsevne(
                            periode = periode,
                            andelAvSumBidragTilFordelingFaktor = BigDecimal.ONE,
                            andelAvEvneBeløp = BigDecimal("4000"),
                            bidragEtterFordeling = BigDecimal("4000"),
                            harBPFullEvne = !gammelEvnesprekk,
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
                            beregnetBeløp = gammelBeløp,
                            resultatBeløp = gammelBeløp,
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
                            beløp = gammelBeløp,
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
