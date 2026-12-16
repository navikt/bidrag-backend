package no.nav.bidrag.dokument.bestilling.consumer

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import no.nav.bidrag.domene.enums.rolle.Rolletype
import org.junit.jupiter.api.Test
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.ResponseActions
import org.springframework.test.web.client.match.MockRestRequestMatchers.content
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.HttpServerErrorException
import org.springframework.web.client.RestTemplate
import java.net.URI

class BidragBBMConsumerTest {
    private val url = URI("http://localhost/bbm")
    private val søknadId = 123L
    private val restTemplate = RestTemplate()
    private val server = MockRestServiceServer.createServer(restTemplate)
    private val consumer = BidragBBMConsumer(url, restTemplate)
    private val endepunkt = "$url/api/beregning/hentsoknad"

    @Test
    fun `skal sende søknadsid og lese parter fra responsen`() {
        forventSøknadsoppslag().andRespond(
            withSuccess(
                """
                {
                  "søknad": {
                    "søknadsid": $søknadId,
                    "søknadMottattDato": "2026-01-01",
                    "behandlingstema": "BIDRAG",
                    "saksnummer": "123456",
                    "innkreving": true,
                    "søktAvType": "BIDRAGSMOTTAKER",
                    "behandlingStatusType": "UNDER_BEHANDLING",
                    "partISøknadListe": [{"personident": "12345678901", "rolletype": "BARN"}]
                  }
                }
                """.trimIndent(),
                MediaType.APPLICATION_JSON,
            ),
        )

        val søknad = consumer.hentSøknad(søknadId).søknad

        søknad.søknadsid shouldBe søknadId
        søknad.partISøknadListe.single().rolletype shouldBe Rolletype.BARN
        søknad.partISøknadListe.single().personident shouldBe "12345678901"
        server.verify()
    }

    @Test
    fun `skal propagere klientfeil`() {
        forventSøknadsoppslag().andRespond(withStatus(HttpStatus.BAD_REQUEST))

        shouldThrow<HttpClientErrorException> { consumer.hentSøknad(søknadId) }
        server.verify()
    }

    @Test
    fun `skal propagere tjenestefeil`() {
        forventSøknadsoppslag().andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE))

        shouldThrow<HttpServerErrorException> { consumer.hentSøknad(søknadId) }
        server.verify()
    }

    private fun forventSøknadsoppslag(): ResponseActions = server.expect(requestTo(endepunkt))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("""{"søknadsid": $søknadId}"""))
}
