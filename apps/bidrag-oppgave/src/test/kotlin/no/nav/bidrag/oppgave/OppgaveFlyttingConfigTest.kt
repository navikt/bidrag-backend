package no.nav.bidrag.oppgave

import no.nav.bidrag.oppgave.config.OppgaveFlyttingConfig
import no.nav.bidrag.texas.NaisTokenService
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoMoreInteractions
import org.mockito.Mockito.`when`
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.web.client.RestClient

class OppgaveFlyttingConfigTest {
    @Test
    fun `maskinklient bruker m2m og beholder basepath uten OBO`() {
        val tokenService = mock(NaisTokenService::class.java)
        `when`(tokenService.m2mToken("api://organisasjon/.default")).thenReturn("test-token")
        val builder = RestClient.builder()
        val server = MockRestServiceServer.bindTo(builder).build()
        val client = OppgaveFlyttingConfig().maskinKlient(
            builder,
            "https://organisasjon.example/bidrag-organisasjon",
            "api://organisasjon/.default",
            tokenService,
        )
        server.expect(requestTo("https://organisasjon.example/bidrag-organisasjon/saksbehandler/enhetsliste/Z000001"))
            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
            .andRespond(withStatus(HttpStatus.NO_CONTENT))

        client.get().uri("/saksbehandler/enhetsliste/{ident}", "Z000001").retrieve().toBodilessEntity()

        server.verify()
        verify(tokenService).m2mToken("api://organisasjon/.default")
        verifyNoMoreInteractions(tokenService)
    }
}
