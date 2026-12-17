package no.nav.bidrag.automatiskjobb.service

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import no.nav.bidrag.automatiskjobb.consumer.BidragBehandlingConsumer
import no.nav.bidrag.automatiskjobb.consumer.BidragSakConsumer
import no.nav.bidrag.automatiskjobb.consumer.OppgaveConsumer
import no.nav.bidrag.automatiskjobb.domene.Endringsmelding
import no.nav.bidrag.automatiskjobb.persistence.entity.Barn
import no.nav.bidrag.automatiskjobb.persistence.repository.BarnRepository
import no.nav.bidrag.automatiskjobb.service.model.AdresseEndretResultat
import no.nav.bidrag.automatiskjobb.utils.UnleashFeatures
import no.nav.bidrag.commons.unleash.UnleashFeaturesProvider
import no.nav.bidrag.commons.util.IdentConsumer
import no.nav.bidrag.commons.util.IdentUtils
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.transport.person.Identgruppe
import no.nav.bidrag.transport.person.PersonidentDto
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.web.client.HttpStatusCodeException
import org.springframework.web.client.RestTemplate
import java.net.URI

class SensitiveLoggingTest {
    private val regularAppender = ListAppender<ILoggingEvent>()
    private val secureAppender = ListAppender<ILoggingEvent>()
    private val rootLogger = LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as Logger
    private val secureLogger = LoggerFactory.getLogger("secureLogger") as Logger
    private var rootLevel: Level? = null
    private var secureLevel: Level? = null

    @BeforeEach
    fun startLoggingCapture() {
        rootLevel = rootLogger.level
        secureLevel = secureLogger.level
        rootLogger.level = Level.DEBUG
        secureLogger.level = Level.DEBUG
        regularAppender.start()
        secureAppender.start()
        rootLogger.addAppender(regularAppender)
        secureLogger.addAppender(secureAppender)
    }

    @AfterEach
    fun stopLoggingCapture() {
        rootLogger.detachAppender(regularAppender)
        secureLogger.detachAppender(secureAppender)
        regularAppender.stop()
        secureAppender.stop()
        rootLogger.level = rootLevel
        secureLogger.level = secureLevel
        unmockkObject(UnleashFeaturesProvider)
    }

    @Test
    fun `skal kun logge identendringer til sikker logg`() {
        val gammelIdent = "gammel-personident"
        val nyIdent = "ny-personident"
        val barnRepository = mockk<BarnRepository>()
        val identConsumer = mockk<IdentConsumer>()
        val identUtils = mockk<IdentUtils>()
        every { barnRepository.findAllByKravhaver(gammelIdent) } returns listOf(Barn(kravhaver = gammelIdent))
        every { barnRepository.findAllBySkyldner(gammelIdent) } returns emptyList()
        every { identConsumer.hentGjeldendeIdent(gammelIdent) } returns nyIdent
        every { identConsumer.hentPersonidenterBulk(setOf(gammelIdent)) } returns mapOf(gammelIdent to listOf(PersonidentDto(nyIdent, false, Identgruppe.FOLKEREGISTERIDENT)))
        every { barnRepository.save(any()) } answers { firstArg() }

        PersonHendelseService(barnRepository, identConsumer).behandlePersonHendelse(
            Endringsmelding(aktørid = gammelIdent, personidenter = setOf(gammelIdent)),
        )

        regularMessages().none { it.contains(gammelIdent) || it.contains(nyIdent) } shouldBe true
        secureMessages().any { it.contains(gammelIdent) && it.contains(nyIdent) } shouldBe true
    }

    @Test
    fun `skal kun logge komplett resultat til sikker logg når feature toggle er av`() {
        val barnIdent = "sensitiv-barnident"
        val mottakerIdent = "sensitiv-mottakerident"
        val resultat = AdresseEndretResultat("1234567", "4806", mottakerIdent, barnIdent)
        val revurderForskuddService = mockk<RevurderForskuddService>()
        mockkObject(UnleashFeaturesProvider)
        every {
            UnleashFeaturesProvider.isEnabled(
                UnleashFeatures.OPPRETT_REVURDER_FORSKUDD_OPPGAVE.featureName,
                any(),
            )
        } returns false
        every {
            revurderForskuddService.skalBMFortsattMottaForskuddForSøknadsbarnEtterAdresseendring(any())
        } returns listOf(resultat)
        val service = OppgaveService(mockk(), mockk(), revurderForskuddService)

        service.sjekkOgOpprettRevurderForskuddOppgaveEtterBarnFlyttetFraBM(adresseendring(barnIdent))

        regularMessages().joinToString() shouldNotContain barnIdent
        regularMessages().joinToString() shouldNotContain mottakerIdent
        secureMessages().joinToString() shouldContain barnIdent
        secureMessages().joinToString() shouldContain mottakerIdent
    }

    @Test
    fun `skal kun sende hendelse og throwable fra oppgavebehandling til sikker logg`() {
        val aktørid = "sensitiv-aktørid"
        val feiltekst = "sensitiv feiltekst"
        val revurderForskuddService = mockk<RevurderForskuddService>()
        every {
            revurderForskuddService.skalBMFortsattMottaForskuddForSøknadsbarnEtterAdresseendring(any())
        } throws RuntimeException(feiltekst)

        shouldThrow<RuntimeException> {
            OppgaveService(mockk<OppgaveConsumer>(), mockk<BidragSakConsumer>(), revurderForskuddService)
                .sjekkOgOpprettRevurderForskuddOppgaveEtterBarnFlyttetFraBM(adresseendring(aktørid))
        }

        regularEvents().any { it.throwableProxy != null } shouldBe false
        regularMessages().joinToString() shouldNotContain aktørid
        regularMessages().joinToString() shouldNotContain feiltekst
        secureMessages().joinToString() shouldContain aktørid
        secureEvents().single { it.throwableProxy != null }.throwableProxy?.message shouldBe feiltekst
    }

    @Test
    fun `skal kun sende personident og throwable fra sakhenting til sikker logg`() {
        val personident = "sensitiv-personident"
        val restTemplate = RestTemplate()
        val mockServer = MockRestServiceServer.bindTo(restTemplate).build()
        mockServer
            .expect(requestTo("http://bidrag-sak/person/sak"))
            .andExpect(method(HttpMethod.POST))
            .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("""{"person":"$personident"}"""))
        val consumer = BidragSakConsumer(URI("http://bidrag-sak"), restTemplate)

        shouldThrow<HttpStatusCodeException> { consumer.hentSakerForPerson(Personident(personident)) }

        regularEvents().any { it.throwableProxy != null } shouldBe false
        regularMessages().joinToString() shouldNotContain personident
        secureMessages().joinToString() shouldContain personident
        secureEvents().single().throwableProxy shouldNotBe null
        mockServer.verify()
    }

    @Test
    fun `skal kun sende barnident og throwable fra behandlingshenting til sikker logg`() {
        val barnIdent = "sensitiv-barnident"
        val restTemplate = RestTemplate()
        val mockServer = MockRestServiceServer.bindTo(restTemplate).build()
        mockServer
            .expect(requestTo("http://bidrag-behandling/api/v2/behandling/apnebehandlinger"))
            .andExpect(method(HttpMethod.POST))
            .andRespond(
                withStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("""{"barn":"$barnIdent"}"""),
            )
        val consumer = BidragBehandlingConsumer(URI("http://bidrag-behandling"), restTemplate)

        shouldThrow<HttpStatusCodeException> { consumer.hentÅpneBehandlingerForBarn(barnIdent) }

        regularEvents().any { it.throwableProxy != null } shouldBe false
        regularMessages().joinToString() shouldNotContain barnIdent
        secureMessages().joinToString() shouldContain barnIdent
        secureEvents().shouldHaveSize(1)
        secureEvents().single().throwableProxy shouldNotBe null
        mockServer.verify()
    }

    private fun adresseendring(aktørid: String) = Endringsmelding(
        aktørid = aktørid,
        personidenter = emptySet(),
        endringer = listOf(
            Endringsmelding.Endring(
                adresseendring = Endringsmelding.Adresseendring(
                    type = Endringsmelding.Opplysningstype.OPPHOLDSADRESSE,
                ),
            ),
        ),
    )

    private fun regularEvents() = regularAppender.list.filter {
        it.loggerName.startsWith("no.nav.bidrag.automatiskjobb")
    }

    private fun secureEvents() = secureAppender.list.toList()

    private fun regularMessages() = regularEvents().map(ILoggingEvent::getFormattedMessage)

    private fun secureMessages() = secureEvents().map(ILoggingEvent::getFormattedMessage)
}
