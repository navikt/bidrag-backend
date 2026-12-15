package no.nav.bidrag.arbeidsflyt.hendelse

import com.github.tomakehurst.wiremock.client.WireMock
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.equalToJson
import com.github.tomakehurst.wiremock.client.WireMock.findAll
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.stubFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.urlMatching
import com.github.tomakehurst.wiremock.client.WireMock.verify
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import no.nav.bidrag.arbeidsflyt.UnleashFeatures
import no.nav.bidrag.arbeidsflyt.persistence.entity.DLQKafka
import no.nav.bidrag.arbeidsflyt.persistence.entity.Sak
import no.nav.bidrag.arbeidsflyt.service.BehandleSakHendelseService
import no.nav.bidrag.arbeidsflyt.utils.disableUnleashFeature
import no.nav.bidrag.arbeidsflyt.utils.enableUnleashFeature
import no.nav.bidrag.domene.enums.sak.Bidragssakstatus
import no.nav.bidrag.domene.enums.sak.Fogdårsak
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.enums.sak.Tilgangstype
import no.nav.bidrag.domene.organisasjon.Enhetsnummer
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.transport.felles.Sporingsdata
import no.nav.bidrag.transport.felles.commonObjectmapper
import no.nav.bidrag.transport.sak.BidragssakDto
import no.nav.bidrag.transport.sak.FogdhistorikkDto
import no.nav.bidrag.transport.sak.SakHendelse
import no.nav.bidrag.transport.sak.SakKafkaHendelsestype
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.HttpServerErrorException
import java.io.File
import java.time.LocalDate

@Transactional(propagation = Propagation.NOT_SUPPORTED)
internal class SakHendelseTest : AbstractBehandleHendelseTest() {
    @Autowired
    lateinit var service: BehandleSakHendelseService

    @Autowired
    lateinit var scheduler: KafkaDLQRetryScheduler

    @Autowired
    lateinit var transactionManager: PlatformTransactionManager

    private val sak = BidragssakDto(
        eierfogd = Enhetsnummer("4806"),
        saksnummer = Saksnummer("1234567"),
        saksstatus = Bidragssakstatus.IN,
        kategori = Sakskategori.NASJONAL,
        opprettetDato = LocalDate.parse("2026-01-01"),
        levdeAdskilt = false,
        ukjentPart = false,
    )
    private val hendelse = SakHendelse(sak.saksnummer, SakKafkaHendelsestype.ENDRING)

    @BeforeEach
    fun settOppSak() {
        stubHentSak(sak)
        stubFor(post(FLYTT_BEHANDLINGER_URL).willReturn(aResponse().withStatus(204)))
        stubFor(post(FLYTT_BBM_URL).willReturn(aResponse().withStatus(204)))
        stubFor(post(FLYTT_URL).willReturn(aResponse().withStatus(204)))
        stubFor(post(OPPRETT_SØKNADSOPPGAVE_URL).willReturn(aResponse().withStatus(204)))
        testDataGenerator.opprettSak("1234567", "4833")
        enableUnleashFeature(UnleashFeatures.SAKSHENDELSER)
    }

    @Test
    fun `oppretter søknadsoppgave ved ny sak selv om flagget er av`() {
        disableUnleashFeature(UnleashFeatures.SAKSHENDELSER)
        val sporing = Sporingsdata(brukerident = "Z123456", enhetsnummer = "4811")

        service.behandleHendelse(hendelse.copy(hendelsestype = SakKafkaHendelsestype.OPPRETTELSE, sporing = sporing))

        verify(
            1,
            postRequestedFor(urlEqualTo(OPPRETT_SØKNADSOPPGAVE_URL))
                .withRequestBody(matchingJsonPath("$.saksnummer", equalTo("1234567")))
                .withRequestBody(matchingJsonPath("$.brukerident", equalTo("Z123456")))
                .withRequestBody(matchingJsonPath("$.enhetsnummer", equalTo("4811"))),
        )
    }

    @Test
    fun `leser sporingsdata i sakshendelse fra Bisys`() {
        val json = """
            {"saksnummer":"1234567","hendelsestype":"OPPRETTELSE","bidragspliktig":"00000000001",
             "bidragsmottaker":"00000000002","barn":[],"sporing":{"correlationId":"sporing-123",
             "brukerident":"Z123456","saksbehandlersNavn":null,"enhetsnummer":"4806"}}
        """.trimIndent()

        val mottatt = commonObjectmapper.readValue(json, SakHendelse::class.java)

        mottatt.saksnummer.verdi shouldBe "1234567"
        mottatt.hendelsestype shouldBe SakKafkaHendelsestype.OPPRETTELSE
        mottatt.sporing?.brukerident shouldBe "Z123456"
        mottatt.sporing?.enhetsnummer shouldBe "4806"
    }

    @Test
    fun `oppretter søknadsoppgave etter vellykket flytting når flagget er på`() {
        service.behandleHendelse(hendelse.copy(hendelsestype = SakKafkaHendelsestype.OPPRETTELSE))

        verify(1, postRequestedFor(urlEqualTo(FLYTT_URL)))
        verify(1, postRequestedFor(urlEqualTo(OPPRETT_SØKNADSOPPGAVE_URL)))
    }

    @Test
    fun `oppretter ikke søknadsoppgave når flytting feiler`() {
        stubFor(post(FLYTT_URL).willReturn(aResponse().withStatus(500)))

        shouldThrow<HttpServerErrorException> {
            service.behandleHendelse(hendelse.copy(hendelsestype = SakKafkaHendelsestype.OPPRETTELSE))
        }

        verify(0, postRequestedFor(urlEqualTo(OPPRETT_SØKNADSOPPGAVE_URL)))
    }

    @Test
    fun `oppgaveopprettelse prøves på nytt når flytting venter`() {
        testDataGenerator.sakRepository.deleteAll()
        testDataGenerator.sakRepository.save(Sak(saksnummer = "1234567", eierfogd = "4806", flytterFraEierfogder = setOf("4833")))
        disableUnleashFeature(UnleashFeatures.SAKSHENDELSER)

        shouldThrow<IllegalStateException> {
            service.behandleHendelse(hendelse.copy(hendelsestype = SakKafkaHendelsestype.OPPRETTELSE))
        }

        verify(0, postRequestedFor(urlEqualTo(OPPRETT_SØKNADSOPPGAVE_URL)))
    }

    @Test
    fun `videresender sporingsdata for sak som eies av Vikafossen`() {
        disableUnleashFeature(UnleashFeatures.SAKSHENDELSER)
        stubHentSak(sak.copy(eierfogd = Enhetsnummer("2103")))
        val sporing = Sporingsdata(brukerident = "Z123456", enhetsnummer = "4811")

        service.behandleHendelse(hendelse.copy(hendelsestype = SakKafkaHendelsestype.OPPRETTELSE, sporing = sporing))

        verify(
            1,
            postRequestedFor(urlEqualTo(OPPRETT_SØKNADSOPPGAVE_URL))
                .withRequestBody(matchingJsonPath("$.brukerident", equalTo("Z123456")))
                .withRequestBody(matchingJsonPath("$.enhetsnummer", equalTo("4811"))),
        )
    }

    @Test
    fun `tildeler oppgaven til eierenheten når innlogget enhet mangler`() {
        disableUnleashFeature(UnleashFeatures.SAKSHENDELSER)

        service.behandleHendelse(hendelse.copy(hendelsestype = SakKafkaHendelsestype.OPPRETTELSE))

        verify(
            1,
            postRequestedFor(urlEqualTo(OPPRETT_SØKNADSOPPGAVE_URL)),
        )
    }

    @Test
    fun `oppretter ikke oppgave ved endring av sak`() {
        service.behandleHendelse(hendelse)

        verify(0, postRequestedFor(urlEqualTo(OPPRETT_SØKNADSOPPGAVE_URL)))
    }

    @Test
    fun `sender feil ved oppgaveopprettelse videre til feilhåndteringen`() {
        disableUnleashFeature(UnleashFeatures.SAKSHENDELSER)
        stubFor(post(OPPRETT_SØKNADSOPPGAVE_URL).willReturn(aResponse().withStatus(HttpStatus.INTERNAL_SERVER_ERROR.value())))

        shouldThrow<HttpServerErrorException> {
            service.behandleHendelse(hendelse.copy(hendelsestype = SakKafkaHendelsestype.OPPRETTELSE))
        }
    }

    @Test
    fun `skal bruke sporingsdata fra første forsøk ved retry`() {
        val opprinneligSporing = Sporingsdata(
            correlationId = "første-forsøk",
            brukerident = "Z123456",
            saksbehandlersNavn = "Test Saksbehandler",
            enhetsnummer = "4806",
        )
        val retrySporing = opprinneligSporing.copy(correlationId = "retry")
        WireMock.reset()
        stubHentSak(sak)
        stubFor(post(FLYTT_BBM_URL).willReturn(aResponse().withStatus(204)))
        stubFor(post(FLYTT_BEHANDLINGER_URL).willReturn(aResponse().withStatus(204)))
        stubFor(post(FLYTT_URL).willReturn(aResponse().withStatus(500)))

        shouldThrow<HttpServerErrorException> {
            service.behandleHendelse(hendelse.copy(sporing = opprinneligSporing))
        }
        WireMock.reset()
        stubHentSak(sak)
        stubFor(post(FLYTT_BBM_URL).willReturn(aResponse().withStatus(204)))
        stubFor(post(FLYTT_BEHANDLINGER_URL).willReturn(aResponse().withStatus(204)))
        stubFor(post(FLYTT_URL).willReturn(aResponse().withStatus(204)))
        service.behandleHendelse(hendelse.copy(sporing = retrySporing))

        verify(
            1,
            postRequestedFor(urlEqualTo(FLYTT_URL))
                .withRequestBody(
                    equalToJson(
                        """{"saksnummer":"1234567","fraEnheter":["4833"],"tilEnhet":"4806","sporing":{"correlationId":"første-forsøk","brukerident":"Z123456","saksbehandlersNavn":"Test Saksbehandler","enhetsnummer":"4806"}}""",
                    ),
                ),
        )
        lagretSak().sporing shouldBe null
        lagretSak().flytterFraEierfogder shouldBe emptySet()
    }

    @Test
    fun `skal fortsatt flytte uten sporing når første forsøk manglet sporing`() {
        val sporing = Sporingsdata(correlationId = "senere-hendelse", brukerident = "Z123456", enhetsnummer = "4806")
        stubFor(post(FLYTT_BBM_URL).willReturn(aResponse().withStatus(500)))
        shouldThrow<HttpServerErrorException> { service.behandleHendelse(hendelse) }
        stubFor(post(FLYTT_BBM_URL).willReturn(aResponse().withStatus(204)))

        service.behandleHendelse(hendelse.copy(sporing = sporing))

        verify(
            1,
            postRequestedFor(urlEqualTo(FLYTT_URL))
                .withRequestBody(equalToJson("""{"saksnummer":"1234567","fraEnheter":["4833"],"tilEnhet":"4806","sporing":null}""")),
        )
    }

    @Test
    fun `skal bruke den nye hendelsens sporing når en avbrutt flytting får ny målenhet`() {
        val førsteSporing = Sporingsdata(correlationId = "første-hendelse", brukerident = "Z123456", enhetsnummer = "4806")
        val nySporing = førsteSporing.copy(correlationId = "ny-hendelse", brukerident = "Z654321", enhetsnummer = "4802")
        stubFor(post(FLYTT_BBM_URL).willReturn(aResponse().withStatus(500)))
        shouldThrow<HttpServerErrorException> { service.behandleHendelse(hendelse.copy(sporing = førsteSporing)) }
        stubFor(post(FLYTT_BBM_URL).willReturn(aResponse().withStatus(204)))
        stubHentSak(sak.copy(eierfogd = Enhetsnummer("4802")))

        service.behandleHendelse(hendelse.copy(sporing = nySporing))

        verify(
            1,
            postRequestedFor(urlEqualTo(FLYTT_URL))
                .withRequestBody(matchingJsonPath("$.tilEnhet", equalTo("4802")))
                .withRequestBody(matchingJsonPath("$.sporing.correlationId", equalTo("ny-hendelse")))
                .withRequestBody(matchingJsonPath("$.sporing.brukerident", equalTo("Z654321"))),
        )
    }

    @Test
    fun `skal bevare en avbrutt flytting og sporingsdata når flagget slås av`() {
        val opprinneligSporing = Sporingsdata(
            correlationId = "første-hendelse",
            brukerident = "Z123456",
            saksbehandlersNavn = "Test Saksbehandler",
            enhetsnummer = "4806",
        )
        stubFor(post(FLYTT_BBM_URL).willReturn(aResponse().withStatus(500)))
        shouldThrow<HttpServerErrorException> { service.behandleHendelse(hendelse.copy(sporing = opprinneligSporing)) }
        disableUnleashFeature(UnleashFeatures.SAKSHENDELSER)

        service.behandleHendelse(hendelse)

        lagretSak().sporing shouldBe opprinneligSporing
        lagretSak().flytterFraEierfogder shouldBe setOf("4833")
        stubFor(post(FLYTT_BBM_URL).willReturn(aResponse().withStatus(204)))
        enableUnleashFeature(UnleashFeatures.SAKSHENDELSER)
        service.behandleHendelse(hendelse)

        verify(
            1,
            postRequestedFor(urlEqualTo(FLYTT_URL))
                .withRequestBody(
                    equalToJson(
                        """{"saksnummer":"1234567","fraEnheter":["4833"],"tilEnhet":"4806","sporing":{"correlationId":"første-hendelse","brukerident":"Z123456","saksbehandlersNavn":"Test Saksbehandler","enhetsnummer":"4806"}}""",
                    ),
                ),
        )
    }

    @Test
    fun `skal beholde avbrutt flytting når målenheten endres mens flagget er av`() {
        val førsteSporing = Sporingsdata(correlationId = "første-hendelse", brukerident = "Z123456", enhetsnummer = "4806")
        val nySporing = førsteSporing.copy(correlationId = "ny-hendelse", enhetsnummer = "4802")
        stubFor(post(FLYTT_BBM_URL).willReturn(aResponse().withStatus(500)))
        shouldThrow<HttpServerErrorException> { service.behandleHendelse(hendelse.copy(sporing = førsteSporing)) }
        disableUnleashFeature(UnleashFeatures.SAKSHENDELSER)
        stubHentSak(sak.copy(eierfogd = Enhetsnummer("4802")))

        service.behandleHendelse(hendelse.copy(sporing = nySporing))

        lagretSak().eierfogd shouldBe "4802"
        lagretSak().flytterFraEierfogder shouldBe setOf("4833", "4806")
        lagretSak().sporing shouldBe nySporing
        stubFor(post(FLYTT_BBM_URL).willReturn(aResponse().withStatus(204)))
        enableUnleashFeature(UnleashFeatures.SAKSHENDELSER)

        service.behandleHendelse(hendelse)

        verify(
            1,
            postRequestedFor(urlEqualTo(FLYTT_URL))
                .withRequestBody(matchingJsonPath("$.tilEnhet", equalTo("4802")))
                .withRequestBody(matchingJsonPath("$.sporing.correlationId", equalTo("ny-hendelse"))),
        )
    }

    @Nested
    inner class Flytting {
        @Test
        fun `prøver ikke BBM på nytt ved konflikt`() {
            stubFor(post(FLYTT_BBM_URL).willReturn(aResponse().withStatus(409)))

            shouldThrow<HttpClientErrorException.Conflict> { service.behandleHendelse(hendelse) }

            verify(1, postRequestedFor(urlEqualTo(FLYTT_BBM_URL)))
            verify(0, postRequestedFor(urlEqualTo(FLYTT_BEHANDLINGER_URL)))
            verify(0, postRequestedFor(urlEqualTo(FLYTT_URL)))
        }

        @Test
        fun `prøver ikke behandling på nytt ved konflikt`() {
            stubFor(post(FLYTT_BEHANDLINGER_URL).willReturn(aResponse().withStatus(409)))

            shouldThrow<HttpClientErrorException.Conflict> { service.behandleHendelse(hendelse) }

            verify(1, postRequestedFor(urlEqualTo(FLYTT_BBM_URL)))
            verify(1, postRequestedFor(urlEqualTo(FLYTT_BEHANDLINGER_URL)))
            verify(0, postRequestedFor(urlEqualTo(FLYTT_URL)))
        }

        @Test
        fun `skal be bidrag-oppgave flytte oppgavene fra forrige eierfogd`() {
            service.behandleHendelse(hendelse)

            verify(
                1,
                postRequestedFor(urlEqualTo(FLYTT_BEHANDLINGER_URL))
                    .withRequestBody(equalToJson("""{"saksnummer":"1234567","fraEnheter":["4833"],"tilEnhet":"4806"}""")),
            )
            verify(
                1,
                postRequestedFor(urlEqualTo(FLYTT_BBM_URL))
                    .withRequestBody(equalToJson("""{"saksnummer":"1234567","fraEnheter":["4833"],"tilEnhet":"4806"}""")),
            )
            verify(
                1,
                postRequestedFor(urlEqualTo(FLYTT_URL))
                    .withRequestBody(equalToJson(File(KONTRAKT_BIDRAG_OPPGAVE).readText())),
            )
            findAll(postRequestedFor(urlMatching("$FLYTT_BEHANDLINGER_URL|$FLYTT_BBM_URL|$FLYTT_URL")))
                .map { it.url } shouldBe listOf(FLYTT_BBM_URL, FLYTT_BEHANDLINGER_URL, FLYTT_URL)
            lagretSak().eierfogd shouldBe "4806"
            lagretSak().flytterFraEierfogder shouldBe emptySet()
        }

        @Test
        fun `skal sende hendelsens sporingsdata bare til bidrag-oppgave`() {
            val sporing = Sporingsdata(
                correlationId = "test-correlation-id",
                brukerident = "Z123456",
                saksbehandlersNavn = "Test Saksbehandler",
                enhetsnummer = "4806",
            )
            service.behandleHendelse(hendelse.copy(sporing = sporing))

            verify(
                1,
                postRequestedFor(urlEqualTo(FLYTT_BEHANDLINGER_URL))
                    .withRequestBody(equalToJson("""{"saksnummer":"1234567","fraEnheter":["4833"],"tilEnhet":"4806"}""")),
            )
            verify(
                1,
                postRequestedFor(urlEqualTo(FLYTT_BBM_URL))
                    .withRequestBody(equalToJson("""{"saksnummer":"1234567","fraEnheter":["4833"],"tilEnhet":"4806"}""")),
            )
            verify(
                1,
                postRequestedFor(urlEqualTo(FLYTT_URL))
                    .withRequestBody(
                        equalToJson(
                            """{"saksnummer":"1234567","fraEnheter":["4833"],"tilEnhet":"4806","sporing":{"correlationId":"test-correlation-id","brukerident":"Z123456","saksbehandlersNavn":"Test Saksbehandler","enhetsnummer":"4806"}}""",
                        ),
                    ),
            )
        }

        @Test
        fun `skal bare lagre eierfogd når flagget er av`() {
            disableUnleashFeature(UnleashFeatures.SAKSHENDELSER)

            service.behandleHendelse(hendelse)

            verify(0, postRequestedFor(urlEqualTo(FLYTT_URL)))
            lagretSak().eierfogd shouldBe "4806"
            lagretSak().flytterFraEierfogder shouldBe emptySet()
        }

        @Test
        fun `skal lagre ny sak uten ventende flytting når flagget er av`() {
            testDataGenerator.sakRepository.deleteAll()
            disableUnleashFeature(UnleashFeatures.SAKSHENDELSER)

            service.behandleHendelse(hendelse)

            lagretSak().eierfogd shouldBe "4806"
            lagretSak().flytterFraEierfogder shouldBe emptySet()
            verify(0, postRequestedFor(urlEqualTo(FLYTT_URL)))
        }

        @Test
        fun `skal ikke etterflytte fra enheter som ble forlatt mens flagget var av`() {
            val enhetA = "4801"
            val enhetB = "4802"
            val enhetC = "4803"
            val enhetD = "4804"
            testDataGenerator.sakRepository.deleteAll()
            testDataGenerator.sakRepository.save(Sak(saksnummer = "1234567", eierfogd = enhetA))
            disableUnleashFeature(UnleashFeatures.SAKSHENDELSER)

            stubHentSak(sak.copy(eierfogd = Enhetsnummer(enhetB)))
            service.behandleHendelse(hendelse)

            stubHentSak(sak.copy(eierfogd = Enhetsnummer(enhetC)))
            service.behandleHendelse(hendelse)

            enableUnleashFeature(UnleashFeatures.SAKSHENDELSER)
            stubHentSak(sak.copy(eierfogd = Enhetsnummer(enhetD)))
            service.behandleHendelse(hendelse)

            val forventetForespørsel = """{"saksnummer":"1234567","fraEnheter":["$enhetC"],"tilEnhet":"$enhetD"}"""
            val forventetOppgaveforespørsel = """{"saksnummer":"1234567","fraEnheter":["$enhetC"],"tilEnhet":"$enhetD","sporing":null}"""
            verify(
                1,
                postRequestedFor(urlEqualTo(FLYTT_BEHANDLINGER_URL))
                    .withRequestBody(equalToJson(forventetForespørsel, true, false)),
            )
            verify(
                1,
                postRequestedFor(urlEqualTo(FLYTT_BBM_URL))
                    .withRequestBody(equalToJson(forventetForespørsel, true, false)),
            )
            verify(
                1,
                postRequestedFor(urlEqualTo(FLYTT_URL))
                    .withRequestBody(equalToJson(forventetOppgaveforespørsel, true, false)),
            )
        }

        @Test
        fun `skal bruke fogdhistorikk når saken ikke er lagret`() {
            testDataGenerator.sakRepository.deleteAll()
            stubFogdhistorikk(
                listOf(
                    eier(1, "4802", LocalDate.now().minusYears(1)),
                    eier(2, "4833", LocalDate.now()),
                    eier(3, "4806", null),
                ),
            )

            service.behandleHendelse(hendelse)

            verify(1, postRequestedFor(urlEqualTo(FLYTT_URL)).withRequestBody(matchingJsonPath("$.fraEnheter[0]", equalTo("4833"))))
            lagretSak().eierfogd shouldBe "4806"
        }

        @Test
        fun `skal ikke flytte når saken ikke er lagret og eierfogd ikke er endret nylig`() {
            testDataGenerator.sakRepository.deleteAll()
            stubFogdhistorikk(
                listOf(
                    eier(1, "4833", LocalDate.now().minusYears(1)),
                    eier(2, "4806", null),
                ),
            )

            service.behandleHendelse(hendelse)

            verify(0, postRequestedFor(urlEqualTo(FLYTT_URL)))
            lagretSak().eierfogd shouldBe "4806"
        }

        @Test
        fun `skal ikke flytte oppgaver når saken er flyttet tilbake`() {
            stubHentSak(sak.copy(eierfogd = Enhetsnummer("4833")))

            service.behandleHendelse(hendelse)

            verify(0, postRequestedFor(urlEqualTo(FLYTT_URL)))
        }

        @Test
        fun `skal beholde ventende fra-enheter når flyttingen feiler`() {
            stubFor(post(FLYTT_URL).willReturn(aResponse().withStatus(500)))

            shouldThrow<HttpServerErrorException> { service.behandleHendelse(hendelse) }

            lagretSak().eierfogd shouldBe "4806"
            lagretSak().flytterFraEierfogder shouldBe setOf("4833")
        }

        @Test
        fun `skal beholde ventende fra-enheter nar BBM-flyttingen feiler`() {
            stubFor(post(FLYTT_BBM_URL).willReturn(aResponse().withStatus(500)))

            shouldThrow<HttpServerErrorException> { service.behandleHendelse(hendelse) }

            lagretSak().eierfogd shouldBe "4806"
            lagretSak().flytterFraEierfogder shouldBe setOf("4833")
            verify(0, postRequestedFor(urlEqualTo(FLYTT_BEHANDLINGER_URL)))
            verify(postRequestedFor(urlEqualTo(FLYTT_BBM_URL)))
            verify(0, postRequestedFor(urlEqualTo(FLYTT_URL)))
        }
    }

    @Nested
    inner class AvbruttFlytting {
        @BeforeEach
        fun lagreAvbruttFlytting() {
            testDataGenerator.sakRepository.deleteAll()
            testDataGenerator.sakRepository.save(Sak(saksnummer = "1234567", eierfogd = "4806", flytterFraEierfogder = setOf("4833")))
        }

        @Test
        fun `skal flytte fra alle ventende enheter når flytting er avbrutt`() {
            stubHentSak(sak.copy(eierfogd = Enhetsnummer("4802")))

            service.behandleHendelse(hendelse)

            verify(
                1,
                postRequestedFor(urlEqualTo(FLYTT_URL))
                    .withRequestBody(equalToJson("""{"saksnummer":"1234567","fraEnheter":["4833","4806"],"tilEnhet":"4802","sporing":null}""", true, false)),
            )
            lagretSak().eierfogd shouldBe "4802"
            lagretSak().flytterFraEierfogder shouldBe emptySet()
        }

        @Test
        fun `skal flytte oppgaver tilbake når avbrutt flytting går tilbake til forrige eierfogd`() {
            stubHentSak(sak.copy(eierfogd = Enhetsnummer("4833")))

            service.behandleHendelse(hendelse)

            verify(
                1,
                postRequestedFor(urlEqualTo(FLYTT_URL))
                    .withRequestBody(equalToJson("""{"saksnummer":"1234567","fraEnheter":["4806"],"tilEnhet":"4833","sporing":null}""")),
            )
            lagretSak().eierfogd shouldBe "4833"
            lagretSak().flytterFraEierfogder shouldBe emptySet()
        }
    }

    @Nested
    inner class ReprosesseringFraDLQ {
        @BeforeEach
        fun opprettDLQMelding() {
            testDataGenerator.opprettDLQMelding(
                DLQKafka(
                    messageKey = "1234567",
                    topicName = "topic_sak",
                    payload = objectMapper.writeValueAsString(hendelse),
                    retry = true,
                ),
            )
        }

        @Test
        fun `skal reprosessere sakshendelse fra DLQ`() {
            scheduler.processMessages()

            testDataGenerator.hentDlKafka() shouldBe emptyList()
            verify(1, postRequestedFor(urlEqualTo(FLYTT_URL)))
        }

        @Test
        fun `skal vente med avbrutt flytting i DLQ til flagget er på`() {
            stubFor(post(FLYTT_BBM_URL).willReturn(aResponse().withStatus(500)))
            shouldThrow<HttpServerErrorException> { service.behandleHendelse(hendelse) }
            disableUnleashFeature(UnleashFeatures.SAKSHENDELSER)

            scheduler.processMessages()

            testDataGenerator.hentDlKafka().size shouldBe 1
            verify(0, postRequestedFor(urlEqualTo(FLYTT_URL)))
            stubFor(post(FLYTT_BBM_URL).willReturn(aResponse().withStatus(204)))
            enableUnleashFeature(UnleashFeatures.SAKSHENDELSER)

            scheduler.processMessages()

            testDataGenerator.hentDlKafka() shouldBe emptyList()
            verify(1, postRequestedFor(urlEqualTo(FLYTT_URL)))
        }

        @Test
        fun `skal oppdatere eierfogd fra DLQ når flagget er av og ingen flytting venter`() {
            disableUnleashFeature(UnleashFeatures.SAKSHENDELSER)

            scheduler.processMessages()

            testDataGenerator.hentDlKafka() shouldBe emptyList()
            lagretSak().eierfogd shouldBe "4806"
            lagretSak().flytterFraEierfogder shouldBe emptySet()
            verify(0, postRequestedFor(urlEqualTo(FLYTT_URL)))
        }

        @Test
        fun `skal beholde påbegynt flytting når DLQ-batchen rulles tilbake`() {
            stubFor(post(FLYTT_URL).willReturn(aResponse().withStatus(500)))

            TransactionTemplate(transactionManager).executeWithoutResult {
                scheduler.processMessages()
                it.setRollbackOnly()
            }

            lagretSak().eierfogd shouldBe "4806"
            lagretSak().flytterFraEierfogder shouldBe setOf("4833")
        }
    }

    private fun lagretSak() = testDataGenerator.hentSak("1234567")!!

    private fun eier(tilgangId: Int, enhetsnummer: String, tilgangTomDato: LocalDate?) = FogdhistorikkDto(
        tilgangId = tilgangId,
        enhetsnummer = enhetsnummer,
        tilgangFomDato = LocalDate.parse("2020-01-01"),
        tilgangTomDato = tilgangTomDato,
        arsak = Fogdårsak.EIER,
        type = Tilgangstype.EIER,
    )

    private fun stubFogdhistorikk(historikk: List<FogdhistorikkDto>) {
        stubFor(
            get("/sak/sak/1234567/fogdhistorikk").willReturn(
                aResponse()
                    .withHeader("Content-Type", "application/json")
                    .withBody(objectMapper.writeValueAsString(historikk)),
            ),
        )
    }

    private companion object {
        const val FLYTT_BEHANDLINGER_URL = "/behandling/api/v2/behandling/enhetsbytte"
        const val FLYTT_BBM_URL = "/bbm/api/beregning/enhetsbytte"
        const val FLYTT_URL = "/bidrag-oppgave/api/oppgaver/enhetsbytte"
        const val OPPRETT_SØKNADSOPPGAVE_URL = "/bidrag-oppgave/api/oppgaver/soknadsoppgave"
        const val KONTRAKT_BIDRAG_OPPGAVE = "../bidrag-oppgave/src/test/resources/kontrakt/flytt-oppgaver-ved-enhetsbytte.json"
    }
}
