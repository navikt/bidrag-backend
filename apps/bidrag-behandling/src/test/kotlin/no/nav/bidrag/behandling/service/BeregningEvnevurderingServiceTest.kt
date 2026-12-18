package no.nav.bidrag.behandling.service

import com.ninjasquad.springmockk.MockkBean
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.verify
import no.nav.bidrag.behandling.transformers.beregning.ValiderBeregning
import no.nav.bidrag.behandling.transformers.grunnlag.tilGrunnlagsreferanse
import no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak.BehandlingTilGrunnlagMappingV2
import no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak.VedtakGrunnlagMapper
import no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak.grunnlagsreferanse_løpende_bidrag
import no.nav.bidrag.behandling.utils.stubPersonConsumer
import no.nav.bidrag.behandling.utils.testdata.SAKSNUMMER
import no.nav.bidrag.behandling.utils.testdata.SOKNAD_ID
import no.nav.bidrag.behandling.utils.testdata.SOKNAD_ID_2
import no.nav.bidrag.behandling.utils.testdata.SOKNAD_ID_3
import no.nav.bidrag.behandling.utils.testdata.opprettGyldigBehandlingForBeregningOgVedtak
import no.nav.bidrag.behandling.utils.testdata.testdataBM
import no.nav.bidrag.behandling.utils.testdata.testdataBP
import no.nav.bidrag.behandling.utils.testdata.testdataBarn1
import no.nav.bidrag.behandling.utils.testdata.testdataBarn2
import no.nav.bidrag.behandling.utils.testdata.testdataHusstandsmedlem1
import no.nav.bidrag.beregn.barnebidrag.BeregnGebyrApi
import no.nav.bidrag.beregn.barnebidrag.BeregnSamværsklasseApi
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.HentLøpendeBidragService
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragMedBeregning
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragPeriodeMedBeregning
import no.nav.bidrag.commons.service.sjablon.SjablonService
import no.nav.bidrag.commons.web.mock.stubSjablonProvider
import no.nav.bidrag.commons.web.mock.stubSjablonService
import no.nav.bidrag.domene.enums.behandling.TypeBehandling
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.vedtak.BehandlingsrefKilde
import no.nav.bidrag.domene.enums.vedtak.Beslutningstype
import no.nav.bidrag.domene.enums.vedtak.Innkrevingstype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.Vedtakskilde
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.belopshistorikk.response.LøpendeBidragssak
import no.nav.bidrag.transport.behandling.beregning.felles.BidragBeregningResponsDto.BidragBeregning
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.bidragspliktig
import no.nav.bidrag.transport.behandling.felles.grunnlag.erPerson
import no.nav.bidrag.transport.behandling.felles.grunnlag.hentAllePersoner
import no.nav.bidrag.transport.behandling.felles.grunnlag.hentPerson
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.personIdent
import no.nav.bidrag.transport.behandling.felles.grunnlag.personObjekt
import no.nav.bidrag.transport.behandling.vedtak.response.BehandlingsreferanseDto
import no.nav.bidrag.transport.behandling.vedtak.response.HentVedtakForStønadResponse
import no.nav.bidrag.transport.behandling.vedtak.response.StønadsendringDto
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakForStønad
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakPeriodeDto
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.test.context.junit.jupiter.SpringExtension
import org.springframework.web.client.HttpClientErrorException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime

@ExtendWith(SpringExtension::class)
class BeregningEvnevurderingServiceTest {
    @MockkBean
    lateinit var barnebidragGrunnlagInnhenting: BarnebidragGrunnlagInnhenting

    lateinit var evnevurderingService: BeregningEvnevurderingService
    lateinit var vedtakGrunnlagMapper: VedtakGrunnlagMapper
    lateinit var behandlingTilGrunnlagMapping: BehandlingTilGrunnlagMappingV2
    lateinit var personService: PersonService
    lateinit var sjablonService: SjablonService
    lateinit var validerBeregning: ValiderBeregning
    val hentLøpendeBidragService: HentLøpendeBidragService = io.mockk.mockk()

    @BeforeEach
    fun init() {
        clearAllMocks(recordedCalls = true)
        personService = PersonService(stubPersonConsumer())
        sjablonService = stubSjablonService()
        validerBeregning = ValiderBeregning()
        behandlingTilGrunnlagMapping = BehandlingTilGrunnlagMappingV2(personService, BeregnSamværsklasseApi(sjablonService))

        evnevurderingService =
            BeregningEvnevurderingService(hentLøpendeBidragService)
        vedtakGrunnlagMapper = VedtakGrunnlagMapper(behandlingTilGrunnlagMapping, validerBeregning, evnevurderingService, barnebidragGrunnlagInnhenting, personService, BeregnGebyrApi(sjablonService))
        stubSjablonProvider()
        initMockTestdata()
    }

    @Test
    fun `skal opprette grunnlag for løpende bidrag`(): Unit = vedtakGrunnlagMapper.run {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.SÆRBIDRAG, generateId = true)
        val personobjekter = behandling.tilPersonobjekter().toList().toMutableList()
        val resultat = evnevurderingService.hentLøpendeBidragForBehandling(behandling).tilGrunnlagDto(behandling.tilPersonobjekter())

        resultat shouldHaveSize 3
        personobjekter.addAll(resultat.filter { it.erPerson() })
        val løpendeBidrag = resultat.find { it.type == Grunnlagstype.LØPENDE_BIDRAG }
        assertSoftly(løpendeBidrag!!) {
            it.referanse shouldBe grunnlagsreferanse_løpende_bidrag
            it.gjelderReferanse shouldBe behandling.tilPersonobjekter().bidragspliktig!!.referanse
            it.grunnlagsreferanseListe.shouldBeEmpty()
            val innhold = this.innholdTilObjekt<LøpendeBidragGrunnlag>()
            innhold.løpendeBidragListe shouldHaveSize 3
            val barn1Objekt = personobjekter.hentPerson(testdataBarn1.ident)
            val barn2Objekt = personobjekter.hentPerson(testdataBarn2.ident)
            val husstandsmedlemObjekt = personobjekter.hentPerson(testdataHusstandsmedlem1.ident)
            assertSoftly(
                innhold.løpendeBidragListe.find { it.gjelderBarn == barn1Objekt!!.referanse }!!,
            ) {
                type shouldBe Stønadstype.BIDRAG
                løpendeBeløp shouldBe BigDecimal(5111)
                samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_1
                beregnetBeløp shouldBe BigDecimal(4515)
                faktiskBeløp shouldBe BigDecimal(5160)
                gjelderBarn shouldBe barn1Objekt!!.referanse
            }
            assertSoftly(
                innhold.løpendeBidragListe.find { it.gjelderBarn == barn2Objekt!!.referanse }!!,
            ) {
                type shouldBe Stønadstype.BIDRAG
                løpendeBeløp shouldBe BigDecimal(5222)
                samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_1
                beregnetBeløp shouldBe BigDecimal(5934)
                faktiskBeløp shouldBe BigDecimal(5930)
                gjelderBarn shouldBe barn2Objekt!!.referanse
            }
            assertSoftly(
                innhold.løpendeBidragListe.find {
                    it.gjelderBarn == husstandsmedlemObjekt!!.referanse
                }!!,
            ) {
                type shouldBe Stønadstype.BIDRAG18AAR
                løpendeBeløp shouldBe BigDecimal(5333)
                samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_0
                beregnetBeløp shouldBe BigDecimal(7533)
                faktiskBeløp shouldBe BigDecimal(4433)
                gjelderBarn shouldBe husstandsmedlemObjekt!!.referanse
            }
        }

        verify(exactly = 1) {
            hentLøpendeBidragService.hentLøpendeBidragForPeriode(Personident(testdataBP.ident), ÅrMånedsperiode(behandling.virkningstidspunkt!!, behandling.virkningstidspunkt!!.plusMonths(1)))
        }
    }

    @Test
    fun `skal hente løpende bidrag for måneden med virkningstidspunkt`() {
        val dato = LocalDate.of(2024, 7, 17)
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(
            typeBehandling = TypeBehandling.SÆRBIDRAG,
            generateId = true,
            virkningstidspunkt = dato,
        )

        val resultat = evnevurderingService.hentLøpendeBidragForBehandling(behandling)

        resultat.løpendeBidragsaker.map { it.løpendeBeløp } shouldBe listOf(BigDecimal(5111), BigDecimal(5222), BigDecimal(5333))
        verify(exactly = 1) {
            hentLøpendeBidragService.hentLøpendeBidragForPeriode(Personident(testdataBP.ident), ÅrMånedsperiode(java.time.YearMonth.of(2024, 7), java.time.YearMonth.of(2024, 7).plusMonths(1)))
        }
    }

    @Test
    fun `skal avvise beregning når virkningstidspunkt mangler`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.SÆRBIDRAG)
        behandling.virkningstidspunkt = null

        shouldThrow<HttpClientErrorException> {
            evnevurderingService.hentLøpendeBidragForBehandling(behandling)
        }.statusCode shouldBe org.springframework.http.HttpStatus.BAD_REQUEST
        verify(exactly = 0) { hentLøpendeBidragService.hentLøpendeBidragForPeriode(any(), any()) }
    }

    @Test
    fun `skal koble beregning til riktig sak og stønadstype for samme barn`(): Unit = vedtakGrunnlagMapper.run {
        val opprinnelig = testLøpendeBidrag().first()
        val annenSak = opprinnelig.copy(
            sak = Saksnummer("9999999"),
            periodeListe = opprinnelig.periodeListe.map {
                it.copy(beregning = it.beregning!!.copy(beregnetBeløp = BigDecimal(2200)))
            },
        )
        val annenType = opprinnelig.copy(
            type = Stønadstype.BIDRAG18AAR,
            periodeListe = opprinnelig.periodeListe.map {
                it.copy(beregning = it.beregning!!.copy(beregnetBeløp = BigDecimal(3300)))
            },
        )
        every { hentLøpendeBidragService.hentLøpendeBidragForPeriode(any(), any()) } returns listOf(opprinnelig, annenSak, annenType)
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.SÆRBIDRAG)

        val grunnlag = evnevurderingService.hentLøpendeBidragForBehandling(behandling)
            .tilGrunnlagDto(behandling.tilPersonobjekter())
            .single { it.type == Grunnlagstype.LØPENDE_BIDRAG }
            .innholdTilObjekt<LøpendeBidragGrunnlag>()

        grunnlag.løpendeBidragListe.single { it.saksnummer == opprinnelig.sak && it.type == Stønadstype.BIDRAG }.beregnetBeløp shouldBe BigDecimal(4515)
        grunnlag.løpendeBidragListe.single { it.saksnummer == annenSak.sak }.beregnetBeløp shouldBe BigDecimal(2200)
        grunnlag.løpendeBidragListe.single { it.type == Stønadstype.BIDRAG18AAR }.beregnetBeløp shouldBe BigDecimal(3300)
    }

    @Test
    fun `skal opprette grunnlag for barn som ikke er i personobjekter listen`(): Unit = vedtakGrunnlagMapper.run {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.SÆRBIDRAG, generateId = true)
        val personobjekter = behandling.tilPersonobjekter().toList().toMutableList()
        val resultat = evnevurderingService.hentLøpendeBidragForBehandling(behandling).tilGrunnlagDto(behandling.tilPersonobjekter())

        resultat shouldHaveSize 3
        personobjekter.addAll(resultat.filter { it.erPerson() })
        val løpendeBidrag = resultat.find { it.type == Grunnlagstype.LØPENDE_BIDRAG }
        assertSoftly(løpendeBidrag!!) {
            it.referanse shouldBe grunnlagsreferanse_løpende_bidrag
            it.gjelderReferanse shouldBe behandling.tilPersonobjekter().bidragspliktig!!.referanse
            it.grunnlagsreferanseListe.shouldBeEmpty()
            val innhold = this.innholdTilObjekt<LøpendeBidragGrunnlag>()
            innhold.løpendeBidragListe shouldHaveSize 3

            val barn1Objekt = personobjekter.hentPerson(testdataBarn1.ident)
            barn1Objekt shouldNotBe null
            assertSoftly(barn1Objekt!!) {
                it.type shouldBe Grunnlagstype.PERSON_SØKNADSBARN
                val personobjekt = it.personObjekt
                personobjekt.ident shouldBe Personident(testdataBarn1.ident)
                personobjekt.fødselsdato shouldBe testdataBarn1.fødselsdato
                personobjekt.navn shouldBe null
            }

            val barn2Objekt = personobjekter.hentPerson(testdataBarn2.ident)
            barn2Objekt shouldNotBe null
            assertSoftly(barn2Objekt!!) {
                it.type shouldBe Grunnlagstype.PERSON_BARN_BIDRAGSPLIKTIG
                val personobjekt = it.personObjekt
                personobjekt.ident shouldBe Personident(testdataBarn2.ident)
                personobjekt.fødselsdato shouldBe testdataBarn2.fødselsdato
                personobjekt.navn shouldBe null
            }

            val husstandsmedlemObjekt = personobjekter.hentPerson(testdataHusstandsmedlem1.ident)
            husstandsmedlemObjekt shouldNotBe null
            assertSoftly(husstandsmedlemObjekt!!) {
                it.type shouldBe Grunnlagstype.PERSON_BARN_BIDRAGSPLIKTIG
                val personobjekt = it.personObjekt
                personobjekt.ident shouldBe Personident(testdataHusstandsmedlem1.ident)
                personobjekt.fødselsdato shouldBe testdataHusstandsmedlem1.fødselsdato
                personobjekt.navn shouldBe null
            }
        }
    }

    @Test
    fun `skal opprette grunnlag for løpende bidrag uten tilhørende beregning`(): Unit = vedtakGrunnlagMapper.run {
        every { hentLøpendeBidragService.hentLøpendeBidragForPeriode(any(), any()) } returns testLøpendeBidrag().map {
            if (it.kravhaver.verdi == testdataBarn2.ident) {
                it.copy(periodeListe = it.periodeListe.map { periode -> periode.copy(beregning = null) })
            } else {
                it
            }
        }

        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.SÆRBIDRAG, generateId = true)
        val resultat = evnevurderingService.hentLøpendeBidragForBehandling(behandling).tilGrunnlagDto(behandling.tilPersonobjekter())

        resultat shouldHaveSize 3
        val løpendeBidrag = resultat.find { it.type == Grunnlagstype.LØPENDE_BIDRAG }
        assertSoftly(løpendeBidrag!!) {
            it.referanse shouldBe grunnlagsreferanse_løpende_bidrag
            it.gjelderReferanse shouldBe behandling.tilPersonobjekter().bidragspliktig!!.referanse
            it.grunnlagsreferanseListe.shouldBeEmpty()
            val innhold = this.innholdTilObjekt<LøpendeBidragGrunnlag>()
            innhold.løpendeBidragListe shouldHaveSize 3
            assertSoftly(innhold.løpendeBidragListe[0]) {
                type shouldBe Stønadstype.BIDRAG
                faktiskBeløp shouldNotBe BigDecimal.ZERO
                beregnetBeløp shouldNotBe BigDecimal.ZERO
                samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_1
            }
            assertSoftly(innhold.løpendeBidragListe[1]) {
                type shouldBe Stønadstype.BIDRAG
                faktiskBeløp shouldBe BigDecimal.ZERO
                beregnetBeløp shouldBe BigDecimal.ZERO
                samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_0
            }
            assertSoftly(innhold.løpendeBidragListe[2]) {
                type shouldBe Stønadstype.BIDRAG18AAR
                faktiskBeløp shouldNotBe BigDecimal.ZERO
                beregnetBeløp shouldNotBe BigDecimal.ZERO
                samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_0
            }
        }
    }

    @Test
    fun `skal opprette grunnlag for løpende bidrag hvis BP ikke har noen løpende bidrag`(): Unit = vedtakGrunnlagMapper.run {
        every {
            hentLøpendeBidragService.hentLøpendeBidragForPeriode(any(), any())
        } returns emptyList()

        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.SÆRBIDRAG, generateId = true)
        val resultat = evnevurderingService.hentLøpendeBidragForBehandling(behandling).tilGrunnlagDto(behandling.tilPersonobjekter())

        resultat shouldHaveSize 1
        val løpendeBidrag = resultat.find { it.type == Grunnlagstype.LØPENDE_BIDRAG }
        assertSoftly(løpendeBidrag!!) {
            val innhold = this.innholdTilObjekt<LøpendeBidragGrunnlag>()
            innhold.løpendeBidragListe shouldHaveSize 0
        }
    }

    @Test
    fun `skal opprette grunnlag for løpende bidrag hvis det ikke finnes noen beregning i BBM`(): Unit = vedtakGrunnlagMapper.run {
        every {
            hentLøpendeBidragService.hentLøpendeBidragForPeriode(any(), any())
        } returns testLøpendeBidrag().map { it.copy(periodeListe = it.periodeListe.map { periode -> periode.copy(beregning = null) }) }

        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.SÆRBIDRAG, generateId = true)
        val resultat = evnevurderingService.hentLøpendeBidragForBehandling(behandling).tilGrunnlagDto(behandling.tilPersonobjekter())

        resultat shouldHaveSize 3
        val løpendeBidrag = resultat.find { it.type == Grunnlagstype.LØPENDE_BIDRAG }
        val personer = resultat.hentAllePersoner().toList()
        val person1 = personer.find { testdataBarn2.ident == it.personIdent }
        val person2 = personer.find { testdataHusstandsmedlem1.ident == it.personIdent }
        val søknadsbarn = behandling.søknadsbarn.first()
        assertSoftly(løpendeBidrag!!) {
            val innhold = this.innholdTilObjekt<LøpendeBidragGrunnlag>()
            innhold.løpendeBidragListe shouldHaveSize 3
            assertSoftly(innhold.løpendeBidragListe.finnForKravhaver(person1!!.referanse)!!) {
                it.type shouldBe Stønadstype.BIDRAG
                it.gjelderBarn shouldBe person1.referanse
                it.faktiskBeløp shouldBe BigDecimal.ZERO
                it.beregnetBeløp shouldBe BigDecimal.ZERO
                it.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_0
                it.løpendeBeløp shouldBe BigDecimal(5222)
                it.saksnummer shouldBe Saksnummer(SAKSNUMMER)
            }
            assertSoftly(innhold.løpendeBidragListe.finnForKravhaver(person2!!.referanse)!!) {
                it.type shouldBe Stønadstype.BIDRAG18AAR
                it.gjelderBarn shouldBe person2.referanse
                it.faktiskBeløp shouldBe BigDecimal.ZERO
                it.beregnetBeløp shouldBe BigDecimal.ZERO
                it.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_0
                it.løpendeBeløp shouldBe BigDecimal(5333)
                it.saksnummer shouldBe Saksnummer(SAKSNUMMER)
            }
            assertSoftly(innhold.løpendeBidragListe.finnForKravhaver(søknadsbarn.tilGrunnlagsreferanse())!!) {
                it.type shouldBe Stønadstype.BIDRAG
                it.gjelderBarn shouldBe søknadsbarn.tilGrunnlagsreferanse()
                it.faktiskBeløp shouldBe BigDecimal.ZERO
                it.beregnetBeløp shouldBe BigDecimal.ZERO
                it.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_0
                it.løpendeBeløp shouldBe BigDecimal(5111)
                it.saksnummer shouldBe Saksnummer(SAKSNUMMER)
            }
        }
    }

    private fun initMockTestdata() {
        every { hentLøpendeBidragService.hentLøpendeBidragForPeriode(any(), any()) } returns testLøpendeBidrag()
    }

    private fun testLøpendeBidrag(): List<LøpendeBidragMedBeregning> = listOf(
        Triple(testdataBarn1.ident, Stønadstype.BIDRAG, BigDecimal(5111)),
        Triple(testdataBarn2.ident, Stønadstype.BIDRAG, BigDecimal(5222)),
        Triple(testdataHusstandsmedlem1.ident, Stønadstype.BIDRAG18AAR, BigDecimal(5333)),
    ).map { (ident, type, beløp) ->
        LøpendeBidragMedBeregning(
            sak = Saksnummer(SAKSNUMMER),
            type = type,
            kravhaver = Personident(ident),
            periodeListe = listOf(
                LøpendeBidragPeriodeMedBeregning(
                    periode = ÅrMånedsperiode(java.time.YearMonth.of(2024, 1), null),
                    løpendeBeløp = beløp,
                    valutakode = "NOK",
                    beregning = opprettBidragBeregning(ident, type),
                    periodeVedtaksid = 1,
                ),
            ),
        )
    }
}

fun opprettBidragBeregning(
    kravhaver: String,
    stønadstype: Stønadstype,
) = BidragBeregning(
    saksnummer = SAKSNUMMER,
    stønadstype = stønadstype,
    personidentBarn = Personident(kravhaver),
    beregnetBeløp =
    if (kravhaver == testdataBarn1.ident) {
        BigDecimal(4515)
    } else if (kravhaver == testdataBarn2.ident) {
        BigDecimal(5934)
    } else {
        BigDecimal(7533)
    },
    faktiskBeløp =
    if (kravhaver == testdataBarn1.ident) {
        BigDecimal(5160)
    } else if (kravhaver == testdataBarn2.ident) {
        BigDecimal(5930)
    } else {
        BigDecimal(4433)
    },
    beløpSamvær =
    if (kravhaver == testdataBarn1.ident) {
        BigDecimal(450)
    } else if (kravhaver == testdataBarn2.ident) {
        BigDecimal(489)
    } else {
        BigDecimal(0)
    },
    samværsklasse =
    if (kravhaver == testdataBarn1.ident) {
        Samværsklasse.SAMVÆRSKLASSE_1
    } else if (kravhaver == testdataBarn2.ident) {
        Samværsklasse.SAMVÆRSKLASSE_1
    } else {
        Samværsklasse.SAMVÆRSKLASSE_0
    },
    datoSøknad = LocalDate.parse("2024-07-01"),
)

fun opprettVedtakForStønadRespons(
    kravhaver: String,
    stønadstype: Stønadstype,
) = HentVedtakForStønadResponse(
    listOf(
        opprettVedtakForStønad(kravhaver, stønadstype),
    ),
)

fun opprettVedtakForStønad(
    kravhaver: String,
    stønadstype: Stønadstype,
) = VedtakForStønad(
    vedtaksid = 1,
    type = Vedtakstype.FASTSETTELSE,
    kilde = Vedtakskilde.MANUELT,
    vedtakstidspunkt = LocalDateTime.parse("2024-01-01T00:00:00"),
    behandlingsreferanser =
    listOf(
        BehandlingsreferanseDto(
            kilde = BehandlingsrefKilde.BISYS_SØKNAD,
            referanse =
            if (kravhaver == testdataBarn1.ident) {
                SOKNAD_ID.toString()
            } else if (kravhaver == testdataBarn2.ident) {
                SOKNAD_ID_2.toString()
            } else {
                SOKNAD_ID_3.toString()
            },
        ),
    ),
    kildeapplikasjon = "",
    stønadsendring =
    StønadsendringDto(
        type = stønadstype,
        sak = Saksnummer(SAKSNUMMER),
        skyldner = Personident(testdataBP.ident),
        kravhaver = Personident(kravhaver),
        mottaker = Personident(testdataBM.ident),
        førsteIndeksreguleringsår = 0,
        innkreving = Innkrevingstype.MED_INNKREVING,
        beslutning = Beslutningstype.ENDRING,
        omgjørVedtakId = null,
        eksternReferanse = "123456",
        grunnlagReferanseListe = emptyList(),
        sisteVedtaksid = null,
        periodeListe =
        listOf(
            VedtakPeriodeDto(
                periode = ÅrMånedsperiode(LocalDate.parse("2024-07-01"), null),
                beløp = BigDecimal(5160),
                valutakode = "NOK",
                resultatkode = "KBB",
                delytelseId = null,
                grunnlagReferanseListe = emptyList(),
            ),
        ),
    ),
)

fun opprettLøpendeBidraggsak(
    kravhaver: String = testdataBarn1.ident,
    type: Stønadstype = Stønadstype.BIDRAG,
) = LøpendeBidragssak(
    sak = Saksnummer(SAKSNUMMER),
    type = type,
    kravhaver = Personident(kravhaver),
    løpendeBeløp = BigDecimal(5160),
)

private fun List<LøpendeBidrag>.finnForKravhaver(gjelderBarnReferanse: String) = find { it.gjelderBarn == gjelderBarnReferanse }
