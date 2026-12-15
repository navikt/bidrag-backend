package no.nav.bidrag.tilgangskontroll.konsumer

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import no.nav.bidrag.commons.security.utils.TokenUtils
import no.nav.bidrag.tilgangskontroll.model.graph.Gruppe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.HttpServerErrorException
import org.springframework.web.client.RestClient
import java.net.URI

class EntraProxyConsumerTest {
    private val baseUrl = "https://entra-proxy.example"
    private val clientBuilder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(clientBuilder).build()
    private val consumer = EntraProxyConsumer(URI.create(baseUrl), clientBuilder.build())

    @BeforeEach
    fun settOpp() {
        mockkStatic(TokenUtils::class)
    }

    @AfterEach
    fun ryddOpp() {
        unmockkStatic(TokenUtils::class)
        server.verify()
    }

    @Test
    fun `brukerkall skal hente grupper for tokenidenten selv om en annen ident er oppgitt`() {
        every { TokenUtils.erApplikasjonsbruker() } returns false
        every { TokenUtils.hentSaksbehandlerIdent() } returns "Z123456"
        server.expect(requestTo("$baseUrl/api/v1/ansatt/tilganger/Z123456")).andRespond(
            withSuccess(
                """[{"rolle":"0000-GA-TEMA_BID","gruppeId":"00000000-0000-0000-0000-000000000001","beskrivelse":"Bidrag"}]""",
                MediaType.APPLICATION_JSON,
            ),
        )

        val svar = consumer.hentGrupperForBruker("Z654321")

        svar?.value shouldBe listOf(Gruppe(id = "00000000-0000-0000-0000-000000000001", navn = "0000-GA-TEMA_BID", beskrivelse = "Bidrag"))
    }

    @Test
    fun `applikasjonskall skal hente grupper for den oppgitte identen`() {
        every { TokenUtils.erApplikasjonsbruker() } returns true
        server.expect(requestTo("$baseUrl/api/v1/ansatt/tilganger/Z654321")).andRespond(withSuccess("[]", MediaType.APPLICATION_JSON))

        consumer.hentGrupperForBruker("Z654321")?.value shouldBe emptyList()
    }

    @Test
    fun `enheter for brukerkall skal avledes fra enhetsgruppene til tokenidenten`() {
        every { TokenUtils.erApplikasjonsbruker() } returns false
        every { TokenUtils.hentSaksbehandlerIdent() } returns "Z123456"
        server.expect(requestTo("$baseUrl/api/v1/ansatt/tilganger/Z123456")).andRespond(
            withSuccess("""[{"rolle":"0000-GA-ENHET_1234"},{"rolle":"0000-GA-TEMA_BID"}]""", MediaType.APPLICATION_JSON),
        )

        consumer.hentEnheterForBruker("Z654321").enhetIder shouldBe listOf("1234")
    }

    @Test
    fun `applikasjonskall uten ident skal ikke gjøre et oppslag`() {
        every { TokenUtils.erApplikasjonsbruker() } returns true

        consumer.hentGrupperForBruker(null) shouldBe null
    }

    @Test
    fun `ugyldig Nav-ident skal gi 400 uten oppslag mot Entra-proxy`() {
        every { TokenUtils.erApplikasjonsbruker() } returns true

        listOf("123", "1234567", "ZABCDEF", "Z12345", "Z1234567").forEach { ident ->
            shouldThrow<HttpClientErrorException> { consumer.hentBrukerinformasjon(ident) }.statusCode shouldBe HttpStatus.BAD_REQUEST
            shouldThrow<HttpClientErrorException> { consumer.hentGrupperForBruker(ident) }.statusCode shouldBe HttpStatus.BAD_REQUEST
        }
    }

    @Test
    fun `gruppeoppslag skal ikke tolke feil fra proxyen som tomme grupper`() {
        every { TokenUtils.erApplikasjonsbruker() } returns true
        server.expect(requestTo("$baseUrl/api/v1/ansatt/tilganger/Z654321")).andRespond(
            withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("Respons som ikke skal sendes videre"),
        )

        val feil = shouldThrow<HttpServerErrorException> { consumer.hentGrupperForBruker("Z654321") }

        feil.statusCode shouldBe HttpStatus.BAD_GATEWAY
        feil.responseBodyAsString shouldBe ""
    }

    @Test
    fun `enhetsoppslag skal bare returnere ansatte som også er i TEMA BID`() {
        server.expect(requestTo("$baseUrl/api/v1/enhet/1234")).andRespond(
            withSuccess("""[{"navIdent":"Z123456","visningNavn":"Test Person"},{"navIdent":"Z654321"}]""", MediaType.APPLICATION_JSON),
        )
        server.expect(requestTo("$baseUrl/api/v1/gruppe/medlemmer?gruppeNavn=0000-GA-TEMA_BID")).andRespond(
            withSuccess("""[{"navIdent":"z123456"},{"navIdent":"Z999999"}]""", MediaType.APPLICATION_JSON),
        )

        val svar = consumer.hentBrukereForEnhet("1234")

        svar.value?.map { it.onPremisesSamAccountName } shouldBe listOf("Z123456")
        svar.value?.single()?.fulltNavn shouldBe "Test Person"
    }

    @Test
    fun `ansattoppslag skal lese feltene fra Entra-proxy direkte`() {
        server.expect(requestTo("$baseUrl/api/v1/ansatt/Z123456")).andRespond(
            withSuccess(
                """{"navIdent":"Z123456","visningNavn":"Test Person","fornavn":"Test","etternavn":"Person","epost":"test@example.org","tIdent":"000000","enhet":{"enhetnummer":"1234","navn":"Testenhet"}}""",
                MediaType.APPLICATION_JSON,
            ),
        )

        val svar = consumer.hentBrukerinformasjon("Z123456")
        val ansatt = svar.value?.single()

        ansatt?.fulltNavn shouldBe "Test Person"
        ansatt?.fornavnMellomnavn shouldBe "Test"
        ansatt?.etternavn shouldBe "Person"
        ansatt?.epost shouldBe "test@example.org"
        ansatt?.onPremisesSamAccountName shouldBe "Z123456"
    }

    @Test
    fun `ukjent Nav-ident skal gi tom liste når ansattoppslaget svarer uten innhold`() {
        server.expect(requestTo("$baseUrl/api/v1/ansatt/Z999999")).andRespond(withStatus(HttpStatus.OK))

        consumer.hentBrukerinformasjon("Z999999").value shouldBe emptyList()
    }

    @Test
    fun `ansattoppslag skal ikke tolke proxyfeil uten innhold som ukjent Nav-ident`() {
        server.expect(requestTo("$baseUrl/api/v1/ansatt/Z999999")).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR))

        val feil = shouldThrow<HttpServerErrorException> { consumer.hentBrukerinformasjon("Z999999") }

        feil.statusCode shouldBe HttpStatus.BAD_GATEWAY
    }

    @Test
    fun `gruppeoppslag skal fortsatt gi 502 ved vellykket svar uten innhold`() {
        every { TokenUtils.erApplikasjonsbruker() } returns true
        server.expect(requestTo("$baseUrl/api/v1/ansatt/tilganger/Z999999")).andRespond(withStatus(HttpStatus.OK))

        val feil = shouldThrow<HttpServerErrorException> { consumer.hentGrupperForBruker("Z999999") }

        feil.statusCode shouldBe HttpStatus.BAD_GATEWAY
    }
}
