package no.nav.bidrag.automatiskjobb.service

import com.fasterxml.jackson.databind.node.POJONode
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.bidrag.automatiskjobb.consumer.BidragVedtakConsumer
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.HentLøpendeBidragService
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragMedBeregning
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragPeriodeMedBeregning
import no.nav.bidrag.commons.service.sjablon.Samværsfradrag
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
import no.nav.bidrag.transport.behandling.beregning.felles.BidragBeregningResponsDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.Person
import no.nav.bidrag.transport.behandling.felles.grunnlag.ValutaPar
import no.nav.bidrag.transport.behandling.felles.grunnlag.ValutakursGrunnlag
import no.nav.bidrag.transport.behandling.vedtak.response.StønadsendringDto
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakDto
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakPeriodeDto
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

class SjekkLøpendeBidragServiceTest {
    private val bidragVedtakConsumer: BidragVedtakConsumer = mockk()
    private val hentLøpendeBidragService: HentLøpendeBidragService = mockk()
    private val persistenceService: LøpendeBidragSjekkPersistenceService = mockk(relaxed = true)
    private lateinit var service: SjekkLøpendeBidragService

    private val sjablonListe = listOf(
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
        Samværsfradrag(
            samvaersklasse = "02",
            alderTom = 10,
            datoFom = LocalDate.of(2024, 7, 1),
            datoTom = LocalDate.of(2025, 6, 30),
            belopFradrag = BigDecimal("1800.00"),
        ),
    )

    @BeforeEach
    fun setup() {
        service = SjekkLøpendeBidragService(
            bidragVedtakConsumer = bidragVedtakConsumer,
            hentLøpendeBidragService = hentLøpendeBidragService,
            persistenceService = persistenceService,
        )
    }

    @Test
    fun `skal rapportere avvik i samværsklasse med beregnet total U og diff i NOK`() {
        // Given
        val bpIdent = Personident("11111111111")
        val løpendeBarnIdent = Personident("22222222222")
        val søknadsbarnIdent = Personident("33333333333")
        val vedtak = opprettVedtak(
            vedtaksid = 100,
            saksnummer = "2400001",
            bpIdent = bpIdent,
            søknadsbarnIdent = søknadsbarnIdent,
            løpendeBarnIdent = løpendeBarnIdent,
            løpendeBarnFødselsdato = LocalDate.of(2021, 3, 15),
            løpendePeriode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 6)),
            gammelSamværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
            gammeltLøpendeBeløp = BigDecimal("3000.00"),
        )

        every {
            hentLøpendeBidragService.hentLøpendeBidragForBehandling(eq(bpIdent), any(), any())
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
                            samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                            vedtaksid = 55,
                        ),
                        periodeVedtaksid = 55,
                    ),
                ),
            ),
        )

        // When
        val avvik = service.sammenlignLøpendeBidrag(vedtak, "2400001", sjablonListe)

        // Then
        avvik.shouldHaveSize(1)
        val rad = avvik.first()
        rad.vedtaksid shouldBe 100
        rad.saksnummer shouldBe "2400001"
        rad.løpendeSaksnummer shouldBe "2300009"
        rad.løpendeVedtaksid shouldBe 55
        rad.periodeFom shouldBe "2025-01"
        rad.periodeTom shouldBe "2025-06"
        rad.samværsklasseGammel shouldBe "SAMVÆRSKLASSE_2"
        rad.samværsklasseNy shouldBe "SAMVÆRSKLASSE_1"
        rad.samværsfradragGammelNok?.compareTo(BigDecimal("1200.00")) shouldBe 0
        rad.samværsfradragNyNok?.compareTo(BigDecimal("500.00")) shouldBe 0
        rad.totalUGammelNok?.compareTo(BigDecimal("4200.00")) shouldBe 0
        rad.totalUNyNok?.compareTo(BigDecimal("3500.00")) shouldBe 0
        rad.totalUDiffNok?.compareTo(BigDecimal("-700.00")) shouldBe 0
    }

    @Test
    fun `skal returnere tom liste når samværsklasse er lik`() {
        // Given
        val bpIdent = Personident("11111111111")
        val løpendeBarnIdent = Personident("22222222222")
        val søknadsbarnIdent = Personident("33333333333")
        val vedtak = opprettVedtak(
            vedtaksid = 101,
            saksnummer = "2400002",
            bpIdent = bpIdent,
            søknadsbarnIdent = søknadsbarnIdent,
            løpendeBarnIdent = løpendeBarnIdent,
            løpendeBarnFødselsdato = LocalDate.of(2021, 3, 15),
            løpendePeriode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
            gammelSamværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
            gammeltLøpendeBeløp = BigDecimal("3000.00"),
        )

        every {
            hentLøpendeBidragService.hentLøpendeBidragForBehandling(eq(bpIdent), any(), any())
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
        val avvik = service.sammenlignLøpendeBidrag(vedtak, "2400002", sjablonListe)

        // Then
        avvik.shouldBeEmpty()
    }

    @Test
    fun `skal håndtere utenlandsk valuta med valutakurs og manglende ny samværsklasse`() {
        // Given
        val bpIdent = Personident("11111111111")
        val løpendeBarnIdent = Personident("22222222222")
        val søknadsbarnIdent = Personident("33333333333")
        val vedtak = opprettVedtak(
            vedtaksid = 102,
            saksnummer = "2400003",
            bpIdent = bpIdent,
            søknadsbarnIdent = søknadsbarnIdent,
            løpendeBarnIdent = løpendeBarnIdent,
            løpendeBarnFødselsdato = LocalDate.of(2021, 3, 15),
            løpendePeriode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
            gammelSamværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
            gammeltLøpendeBeløp = BigDecimal("200.00"),
            valutakode = Valutakode.EUR,
            valutakursTilNok = BigDecimal("11.50"),
        )

        every {
            hentLøpendeBidragService.hentLøpendeBidragForBehandling(eq(bpIdent), any(), any())
        } returns listOf(
            LøpendeBidragMedBeregning(
                sak = Saksnummer("2300009"),
                type = Stønadstype.BIDRAG,
                kravhaver = løpendeBarnIdent,
                periodeListe = listOf(
                    LøpendeBidragPeriodeMedBeregning(
                        periode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
                        løpendeBeløp = BigDecimal("200.00"),
                        valutakode = "EUR",
                        beregning = null,
                        periodeVedtaksid = 77,
                    ),
                ),
            ),
        )

        // When
        val avvik = service.sammenlignLøpendeBidrag(vedtak, "2400003", sjablonListe)

        // Then
        avvik.shouldHaveSize(1)
        val rad = avvik.first()
        rad.periodeTom.shouldBeNull()
        rad.samværsklasseGammel shouldBe "SAMVÆRSKLASSE_2"
        rad.samværsklasseNy.shouldBeNull()
        rad.totalUGammelNok?.compareTo(BigDecimal("3500.00")) shouldBe 0
        rad.totalUNyNok?.compareTo(BigDecimal("2300.00")) shouldBe 0
        rad.totalUDiffNok?.compareTo(BigDecimal("-1200.00")) shouldBe 0
    }

    @Test
    fun `skal sette total U til null når valutakurs mangler for ikke-NOK valuta`() {
        // Given
        val bpIdent = Personident("11111111111")
        val løpendeBarnIdent = Personident("22222222222")
        val søknadsbarnIdent = Personident("33333333333")
        val vedtak = opprettVedtak(
            vedtaksid = 103,
            saksnummer = "2400004",
            bpIdent = bpIdent,
            søknadsbarnIdent = søknadsbarnIdent,
            løpendeBarnIdent = løpendeBarnIdent,
            løpendeBarnFødselsdato = LocalDate.of(2021, 3, 15),
            løpendePeriode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
            gammelSamværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
            gammeltLøpendeBeløp = BigDecimal("200.00"),
            valutakode = Valutakode.EUR,
            valutakursTilNok = null,
        )

        every {
            hentLøpendeBidragService.hentLøpendeBidragForBehandling(eq(bpIdent), any(), any())
        } returns listOf(
            LøpendeBidragMedBeregning(
                sak = Saksnummer("2300009"),
                type = Stønadstype.BIDRAG,
                kravhaver = løpendeBarnIdent,
                periodeListe = listOf(
                    LøpendeBidragPeriodeMedBeregning(
                        periode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
                        løpendeBeløp = BigDecimal("200.00"),
                        valutakode = "EUR",
                        beregning = null,
                        periodeVedtaksid = 77,
                    ),
                ),
            ),
        )

        // When
        val avvik = service.sammenlignLøpendeBidrag(vedtak, "2400004", sjablonListe)

        // Then
        avvik.shouldHaveSize(1)
        val rad = avvik.first()
        rad.totalUGammelNok.shouldBeNull()
        rad.totalUNyNok.shouldBeNull()
        rad.totalUDiffNok.shouldBeNull()
    }

    @Test
    fun `skal hoppe over allerede sjekket vedtak når sjekkPåNytt er false`() {
        // Given
        every { persistenceService.erSjekket(200) } returns true

        // When
        val avvik = service.sjekkVedtak(200, sjekkPåNytt = false)

        // Then
        avvik.shouldBeEmpty()
        verify(exactly = 0) { bidragVedtakConsumer.hentVedtak(any()) }
    }

    @Test
    fun `skal lagre feil når vedtak ikke finnes i bidrag-vedtak`() {
        // Given
        every { persistenceService.erSjekket(201) } returns false
        every { bidragVedtakConsumer.hentVedtak(201) } returns null

        // When
        val avvik = service.sjekkVedtak(201, sjekkPåNytt = false)

        // Then
        avvik.shouldBeEmpty()
        verify(exactly = 1) { persistenceService.lagreFeil(201, null, any()) }
    }

    private fun opprettVedtak(
        vedtaksid: Int,
        saksnummer: String,
        bpIdent: Personident,
        søknadsbarnIdent: Personident,
        løpendeBarnIdent: Personident,
        løpendeBarnFødselsdato: LocalDate,
        løpendePeriode: ÅrMånedsperiode,
        gammelSamværsklasse: Samværsklasse?,
        gammeltLøpendeBeløp: BigDecimal,
        valutakode: Valutakode = Valutakode.NOK,
        valutakursTilNok: BigDecimal? = null,
    ): VedtakDto {
        val grunnlag = mutableListOf(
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
                innhold = POJONode(Person(ident = løpendeBarnIdent, fødselsdato = løpendeBarnFødselsdato)),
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
                        løpendeBeløp = gammeltLøpendeBeløp,
                        valutakode = valutakode,
                        samværsklasse = gammelSamværsklasse,
                        beregnetBeløp = gammeltLøpendeBeløp,
                        faktiskBeløp = gammeltLøpendeBeløp,
                        vedtaksid = 55,
                    ),
                ),
            ),
        )
        if (valutakursTilNok != null) {
            grunnlag.add(
                GrunnlagDto(
                    referanse = "valutakurs_1",
                    type = Grunnlagstype.VALUTAKURS_GRUNNLAG,
                    innhold = POJONode(
                        ValutakursGrunnlag(
                            valutakursListe = listOf(
                                ValutaPar(
                                    valutakode1 = valutakode,
                                    valutakode2 = Valutakode.NOK,
                                    valutakurs = valutakursTilNok,
                                ),
                            ),
                        ),
                    ),
                ),
            )
        }

        return VedtakDto(
            vedtaksid = vedtaksid,
            kilde = Vedtakskilde.MANUELT,
            type = Vedtakstype.FASTSETTELSE,
            opprettetAv = "Z999999",
            opprettetAvNavn = "Test",
            kildeapplikasjon = "bidrag-behandling",
            vedtakstidspunkt = LocalDateTime.of(2025, 2, 1, 12, 0),
            enhetsnummer = Enhetsnummer("4806"),
            innkrevingUtsattTilDato = null,
            fastsattILand = null,
            opprettetTidspunkt = LocalDateTime.of(2025, 2, 1, 12, 0),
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
