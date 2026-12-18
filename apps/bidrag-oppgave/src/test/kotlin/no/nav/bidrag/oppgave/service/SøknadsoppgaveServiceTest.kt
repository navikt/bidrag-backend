package no.nav.bidrag.oppgave.service

import no.nav.bidrag.oppgave.OppgaveTestData.oppgaveDto
import no.nav.bidrag.oppgave.consumer.oppgaveapi.OppgaveClient
import no.nav.bidrag.oppgave.consumer.sak.BidragSakConsumer
import no.nav.bidrag.transport.sak.EierfogdDto
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.web.client.RestClient
import org.springframework.web.server.ResponseStatusException
import tools.jackson.databind.json.JsonMapper
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import no.nav.bidrag.domene.organisasjon.Enhetsnummer as SakEnhetsnummer

class SøknadsoppgaveServiceTest {
    private val mapper = JsonMapper.builder().findAndAddModules().build()
    private val oppgaveBuilder = RestClient.builder()
    private val oppgaveServer = MockRestServiceServer.bindTo(oppgaveBuilder).build()
    private val sakBuilder = RestClient.builder()
    private val sakServer = MockRestServiceServer.bindTo(sakBuilder).build()
    private val service = SøknadsoppgaveService(
        BidragSakConsumer(sakBuilder.build()),
        OppgaveClient(oppgaveBuilder.build()),
        Clock.fixed(Instant.parse("2026-03-01T12:00:00Z"), ZoneOffset.UTC),
    )

    @Test
    fun `oppretter søknadsoppgave med sporingsenhet og saksbehandler`() {
        svarSak("4806")
        oppgaveServer.expect(requestTo("/api/v1/oppgaver"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(jsonPath("$.saksreferanse").value("1234567"))
            .andExpect(jsonPath("$.tema").value("BID"))
            .andExpect(jsonPath("$.oppgavetype").value("BEH_SAK"))
            .andExpect(jsonPath("$.beskrivelse").value("Registrer ny søknad"))
            .andExpect(jsonPath("$.prioritet").value("HOY"))
            .andExpect(jsonPath("$.fristFerdigstillelse").value("2026-03-15"))
            .andExpect(jsonPath("$.aktivDato").value("2026-03-01"))
            .andExpect(jsonPath("$.tildeltEnhetsnr").value("4811"))
            .andExpect(jsonPath("$.opprettetAvEnhetsnr").value("4811"))
            .andExpect(jsonPath("$.tilordnetRessurs").value("Z123456"))
            .andRespond(
                withStatus(HttpStatus.CREATED)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(mapper.writeValueAsString(oppgaveDto)),
            )

        service.opprettSøknadsoppgave("1234567", "Z123456", "4811")

        sakServer.verify()
        oppgaveServer.verify()
    }

    @Test
    fun `bruker eierenhet og automatisk oppretter når innlogget enhet mangler`() {
        svarSak("4806")
        oppgaveServer.expect(requestTo("/api/v1/oppgaver"))
            .andExpect(jsonPath("$.tildeltEnhetsnr").value("4806"))
            .andExpect(jsonPath("$.opprettetAvEnhetsnr").value("9999"))
            .andExpect(jsonPath("$.tilordnetRessurs").value("Z123456"))
            .andRespond(opprettetOppgaveRespons())

        service.opprettSøknadsoppgave("1234567", "Z123456", null)

        sakServer.verify()
        oppgaveServer.verify()
    }

    @Test
    fun `tildeler Vikafossen uten saksbehandler`() {
        svarSak("2103")
        oppgaveServer.expect(requestTo("/api/v1/oppgaver"))
            .andExpect(jsonPath("$.tildeltEnhetsnr").value("2103"))
            .andExpect(jsonPath("$.opprettetAvEnhetsnr").value("4811"))
            .andExpect(jsonPath("$.tilordnetRessurs").value(org.hamcrest.Matchers.nullValue()))
            .andRespond(opprettetOppgaveRespons())

        service.opprettSøknadsoppgave("1234567", "Z123456", "4811")

        sakServer.verify()
        oppgaveServer.verify()
    }

    @Test
    fun `mapper feil fra oppgave-API til trygg gateway-feil`() {
        svarSak("4806")
        oppgaveServer.expect(requestTo("/api/v1/oppgaver"))
            .andRespond(
                withStatus(HttpStatus.BAD_REQUEST)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("""{"detail":"upstream intern feil"}"""),
            )

        val exception = assertThrows(ResponseStatusException::class.java) {
            service.opprettSøknadsoppgave("1234567", null, null)
        }

        assertThat(exception.statusCode).isEqualTo(HttpStatus.BAD_GATEWAY)
        assertThat(exception.reason).isEqualTo("Kunne ikke opprette søknadsoppgave")
        sakServer.verify()
        oppgaveServer.verify()
    }

    private fun svarSak(eierfogd: String) {
        val sak = EierfogdDto(eierfogd = SakEnhetsnummer(eierfogd))
        sakServer.expect(requestTo("/bidrag-sak/sak/1234567/eierfogd"))
            .andRespond(
                withStatus(HttpStatus.OK)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(mapper.writeValueAsString(sak)),
            )
    }

    private fun opprettetOppgaveRespons() = withStatus(HttpStatus.CREATED)
        .contentType(MediaType.APPLICATION_JSON)
        .body(mapper.writeValueAsString(oppgaveDto))
}
