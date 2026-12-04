package no.nav.bidrag.oppgave.service

import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import no.nav.bidrag.domene.enums.sak.Bidragssakstatus
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.oppgave.OppgaveTestData.oppgaveDto
import no.nav.bidrag.oppgave.consumer.oppgaveapi.OppgaveClient
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.EksternOppgaveId
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.Enhetsnummer
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.NavIdent
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.OppgaveDto
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.SokOppgaverResponse
import no.nav.bidrag.oppgave.consumer.organisasjon.OrganisasjonClient
import no.nav.bidrag.oppgave.consumer.sak.BidragSakConsumer
import no.nav.bidrag.oppgave.controller.FlyttOppgaverRequest
import no.nav.bidrag.transport.dokument.Sporingsdata
import no.nav.bidrag.transport.sak.BidragssakDto
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.not
import org.hamcrest.CoreMatchers.startsWith
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.content
import org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.web.client.RestClient
import org.springframework.web.server.ResponseStatusException
import tools.jackson.databind.json.JsonMapper
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import no.nav.bidrag.domene.organisasjon.Enhetsnummer as SakEnhetsnummer

class FlyttOppgaverServiceTest {
    private val mapper = JsonMapper.builder().findAndAddModules().build()
    private val oppgaveBuilder = RestClient.builder()
    private val oppgaveServer = MockRestServiceServer.bindTo(oppgaveBuilder).build()
    private val organisasjonBuilder = RestClient.builder()
    private val organisasjonServer = MockRestServiceServer.bindTo(organisasjonBuilder).build()
    private val sakBuilder = RestClient.builder()
    private val sakServer = MockRestServiceServer.bindTo(sakBuilder).build()
    private val metrics = SimpleMeterRegistry()
    private val service = FlyttOppgaverService(
        BidragSakConsumer(sakBuilder.build()),
        OppgaveClient(oppgaveBuilder.build()),
        OrganisasjonClient(organisasjonBuilder.build()),
        Clock.fixed(Instant.parse("2026-11-26T12:00:00Z"), ZoneOffset.UTC),
        metrics,
    )
    private val request = FlyttOppgaverRequest("1234567", setOf("4100", "4806"), "4812")
    private val oppgave = oppgaveDto.copy(saksreferanse = "1234567", tema = "BID", beskrivelse = "Tidligere beskrivelse")

    @org.junit.jupiter.api.BeforeEach
    fun sakMedEierfogd4812() {
        svarSak("4812")
    }

    @org.junit.jupiter.api.AfterEach
    fun verifiserSaksoppslag() {
        sakServer.verify()
    }

    @Test
    fun `flytter bare apne oppgaver pa samme sak og fra-enhet`() {
        søk(
            listOf(
                oppgave,
                oppgave.copy(id = EksternOppgaveId(6), tema = "FAR"),
                oppgave.copy(id = EksternOppgaveId(2), saksreferanse = "7654321"),
                oppgave.copy(id = EksternOppgaveId(3), tildeltEnhetsnr = Enhetsnummer("9999")),
                oppgave.copy(id = EksternOppgaveId(4), status = OppgaveDto.Status.FERDIGSTILT),
                oppgave.copy(id = EksternOppgaveId(5), tildeltEnhetsnr = Enhetsnummer("4812")),
            ),
        )
        oppgaveServer.expect(requestTo("/api/v1/oppgaver/${oppgave.id.verdi}"))
            .andExpect(method(HttpMethod.PATCH))
            .andExpect(jsonPath("$.versjon").value(1))
            .andExpect(jsonPath("$.tildeltEnhetsnr").value("4812"))
            .andExpect(jsonPath("$.status").value("OPPRETTET"))
            .andExpect(jsonPath("$.tilordnetRessurs").value(""))
            .andExpect(jsonPath("$.mappeId").doesNotExist())
            .andExpect(
                jsonPath("$.beskrivelse").value(
                    "--- 26.11.2026 12:00 Automatisk jobb ---\r\n\u00B7 Ansvarlig enhet endret fra 4100 til 4812\r\n\r\n\r\nTidligere beskrivelse",
                ),
            )
            .andRespond(withStatus(HttpStatus.NO_CONTENT))

        service.flytt(request)

        oppgaveServer.verify()
        organisasjonServer.verify()
        assertThat(metrics.counter("bidrag.oppgaver.enhetsbytte", "resultat", "flyttet").count()).isEqualTo(1.0)
    }

    @Test
    fun `viser navn og ident fra organisasjon for sporingsident`() {
        søk(listOf(oppgave))
        organisasjonServer.expect(requestTo("/saksbehandler/info/Z123456"))
            .andRespond(json("""{"navn":"Testbruker"}"""))
        oppgaveServer.expect(requestTo("/api/v1/oppgaver/${oppgave.id.verdi}"))
            .andExpect(
                jsonPath("$.beskrivelse").value(
                    "--- 26.11.2026 12:00 Testbruker (Z123456, 1701) ---\r\n" +
                        "\u00B7 Ansvarlig enhet endret fra 4100 til 4812\r\n" +
                        "\r\n\r\nTidligere beskrivelse",
                ),
            )
            .andRespond(withStatus(HttpStatus.NO_CONTENT))

        service.flytt(request.copy(sporing = Sporingsdata(brukerident = "Z123456", enhetsnummer = "1701", saksbehandlersNavn = null)))

        oppgaveServer.verify()
        organisasjonServer.verify()
    }

    @Test
    fun `viser ukjent enhet nar enhet mangler i sporingsdata`() {
        søk(listOf(oppgave))
        organisasjonServer.expect(requestTo("/saksbehandler/info/Z123456"))
            .andRespond(json("""{"navn":"Testbruker"}"""))
        oppgaveServer.expect(requestTo("/api/v1/oppgaver/${oppgave.id.verdi}"))
            .andExpect(
                jsonPath("$.beskrivelse").value(
                    "--- 26.11.2026 12:00 Testbruker (Z123456, ukjent enhet) ---\r\n" +
                        "\u00B7 Ansvarlig enhet endret fra 4100 til 4812\r\n" +
                        "\r\n\r\nTidligere beskrivelse",
                ),
            )
            .andRespond(withStatus(HttpStatus.NO_CONTENT))

        service.flytt(request.copy(sporing = Sporingsdata(brukerident = "Z123456", saksbehandlersNavn = null)))

        oppgaveServer.verify()
        organisasjonServer.verify()
    }

    @Nested
    @DisplayName("Som Bisys BehandleOppgaveServiceImpl.overforOppgaver, commit 4732018a")
    inner class SomBisys {
        @Test
        fun `flytter oppgaver med Bisys-tema og ikke andre temaer`() {
            søk(
                listOf(
                    oppgave.copy(id = EksternOppgaveId(2), tema = "BII"),
                    oppgave.copy(id = EksternOppgaveId(3), tema = "MOT"),
                    oppgave.copy(id = EksternOppgaveId(4), tema = "OVR"),
                    oppgave.copy(id = EksternOppgaveId(5), tema = "FAR"),
                ),
            )
            oppgaveServer.expect(requestTo("/api/v1/oppgaver/2"))
                .andExpect(jsonPath("$.tildeltEnhetsnr").value("4812"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT))
            oppgaveServer.expect(requestTo("/api/v1/oppgaver/3"))
                .andExpect(jsonPath("$.tildeltEnhetsnr").value("4812"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT))
            oppgaveServer.expect(requestTo("/api/v1/oppgaver/4"))
                .andExpect(jsonPath("$.tildeltEnhetsnr").value("4812"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT))

            service.flytt(request)

            oppgaveServer.verify()
            organisasjonServer.verify()
        }

        @Test
        fun `flytter alle oppgavetyper pa fra-enheten`() {
            søk(listOf(oppgave.copy(oppgavetype = "JFR"), oppgave.copy(id = EksternOppgaveId(2), oppgavetype = "VUR")))
            oppgaveServer.expect(requestTo("/api/v1/oppgaver/${oppgave.id.verdi}"))
                .andExpect(jsonPath("$.tildeltEnhetsnr").value("4812"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT))
            oppgaveServer.expect(requestTo("/api/v1/oppgaver/2"))
                .andExpect(jsonPath("$.tildeltEnhetsnr").value("4812"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT))

            service.flytt(request)

            oppgaveServer.verify()
        }

        @Test
        fun `rorer ikke oppgave som allerede ligger pa ny enhet`() {
            søk(listOf(oppgave.copy(tildeltEnhetsnr = Enhetsnummer("4812"))))

            service.flytt(request)

            oppgaveServer.verify()
            organisasjonServer.verify()
        }

        @Test
        fun `setter oppgaven til ulest`() {
            søk(listOf(oppgave.copy(status = OppgaveDto.Status.AAPNET)))
            oppgaveServer.expect(requestTo("/api/v1/oppgaver/${oppgave.id.verdi}"))
                .andExpect(jsonPath("$.status").value("OPPRETTET"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT))

            service.flytt(request)

            oppgaveServer.verify()
        }

        @Test
        fun `beholder saksbehandler som er i ny enhet`() {
            søk(listOf(oppgave.copy(tilordnetRessurs = NavIdent("Z000001"))))
            organisasjonServer.expect(requestTo("/saksbehandler/enhetsliste/Z000001"))
                .andRespond(json("""[{"nummer":"4812"}]"""))
            oppgaveServer.expect(requestTo("/api/v1/oppgaver/${oppgave.id.verdi}"))
                .andExpect(jsonPath("$.tilordnetRessurs").doesNotExist())
                .andExpect(jsonPath("$.beskrivelse").value(not(containsString("Saksbehandler endret"))))
                .andRespond(withStatus(HttpStatus.NO_CONTENT))

            service.flytt(request)

            oppgaveServer.verify()
            organisasjonServer.verify()
        }

        @Test
        fun `bruker mappe med samme navn i ny enhet`() {
            søk(listOf(oppgave.copy(mappeId = 12)))
            oppgaveServer.expect(requestTo("/api/v1/mapper/12"))
                .andRespond(json("""{"id":12,"navn":"Arbeidsmappe"}"""))
            mapper()
            oppgaveServer.expect(requestTo("/api/v1/oppgaver/${oppgave.id.verdi}"))
                .andExpect(jsonPath("$.mappeId").value(34))
                .andExpect(jsonPath("$.beskrivelse").value(not(containsString("Mappe endret"))))
                .andRespond(withStatus(HttpStatus.NO_CONTENT))

            service.flytt(request)

            oppgaveServer.verify()
        }

        @Test
        fun `fjerner saksbehandler som ikke er i ny enhet og mappe som mangler`() {
            søk(listOf(oppgave.copy(tilordnetRessurs = NavIdent("Z000001"), mappeId = 12)))
            organisasjonServer.expect(requestTo("/saksbehandler/enhetsliste/Z000001"))
                .andRespond(json("""[{"nummer":"4100"}]"""))
            organisasjonServer.expect(requestTo("/saksbehandler/info/Z000001"))
                .andRespond(json("""{"navn":"Testbruker"}"""))
            oppgaveServer.expect(requestTo("/api/v1/mapper/12"))
                .andRespond(json("""{"id":12,"navn":"Arbeidsmappe"}"""))
            oppgaveServer.expect(requestTo(startsWith("/api/v1/mapper?")))
                .andRespond(json("""{"antallTreffTotalt":0,"mapper":[]}"""))
            oppgaveServer.expect(requestTo("/api/v1/oppgaver/${oppgave.id.verdi}"))
                .andExpect(content().string(containsString("\"mappeId\":null")))
                .andExpect(jsonPath("$.tilordnetRessurs").value(""))
                .andExpect(
                    jsonPath("$.beskrivelse").value(
                        "--- 26.11.2026 12:00 Automatisk jobb ---\r\n" +
                            "\u00B7 Ansvarlig enhet endret fra 4100 til 4812\r\n" +
                            "\u00B7 Mappe endret fra Arbeidsmappe til ikke valgt\r\n" +
                            "\u00B7 Saksbehandler endret fra Testbruker (Z000001) til ikke valgt\r\n" +
                            "\r\n\r\n" +
                            "Tidligere beskrivelse",
                    ),
                )
                .andRespond(withStatus(HttpStatus.NO_CONTENT))

            service.flytt(request)

            oppgaveServer.verify()
            organisasjonServer.verify()
        }
    }

    @Test
    fun `nytt forsok flytter bare gjenstaende oppgaver etter delvis feil`() {
        val andreOppgave = oppgave.copy(id = EksternOppgaveId(2))
        søk(listOf(oppgave, andreOppgave))
        oppgaveServer.expect(requestTo("/api/v1/oppgaver/${oppgave.id.verdi}"))
            .andRespond(withStatus(HttpStatus.NO_CONTENT))
        oppgaveServer.expect(requestTo("/api/v1/oppgaver/2"))
            .andRespond(withStatus(HttpStatus.CONFLICT).body("sensitiv respons"))
        assertThatThrownBy { service.flytt(request) }
            .isInstanceOf(ResponseStatusException::class.java).hasNoCause().hasMessageNotContaining("sensitiv respons")
        oppgaveServer.verify()
        oppgaveServer.reset()

        sakServer.verify()
        sakServer.reset()
        svarSak("4812")
        søk(listOf(oppgave.copy(tildeltEnhetsnr = Enhetsnummer("4812")), andreOppgave))
        oppgaveServer.expect(requestTo("/api/v1/oppgaver/2"))
            .andRespond(withStatus(HttpStatus.NO_CONTENT))
        service.flytt(request)
        oppgaveServer.verify()
    }

    @Test
    fun `feil i organisasjon stopper flytting uten ident eller respons i exception`() {
        søk(listOf(oppgave.copy(tilordnetRessurs = NavIdent("Z000001"))))
        organisasjonServer.expect(requestTo("/saksbehandler/enhetsliste/Z000001"))
            .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("sensitiv respons"))

        assertThatThrownBy { service.flytt(request) }
            .isInstanceOf(ResponseStatusException::class.java).hasNoCause()
            .hasMessageNotContaining("Z000001").hasMessageNotContaining("sensitiv respons")
        oppgaveServer.verify()
        organisasjonServer.verify()
    }

    @Test
    fun `avviser flytting nar malsenheten ikke er sakens ferske eierfogd`() {
        sakServer.reset()
        svarSak("4100")

        assertThatThrownBy { service.flytt(request) }
            .isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining("Målenheten er ikke sakens eierfogd")
        oppgaveServer.verify()
        organisasjonServer.verify()
    }

    private fun søk(oppgaver: List<OppgaveDto>) {
        oppgaveServer.expect(requestTo(startsWith("/api/v1/oppgaver?")))
            .andExpect(queryParam("saksreferanse", "1234567"))
            .andExpect(queryParam("statuskategori", "AAPEN"))
            .andExpect(queryParam("tema", "BID", "BII", "MOT", "OVR"))
            .andExpect(queryParam("offset", "0"))
            .andRespond(json(mapper.writeValueAsString(SokOppgaverResponse(oppgaver.size.toLong(), oppgaver))))
    }

    private fun svarSak(eierfogd: String) {
        val sak = BidragssakDto(
            eierfogd = SakEnhetsnummer(eierfogd),
            saksnummer = Saksnummer("1234567"),
            saksstatus = Bidragssakstatus.IN,
            kategori = Sakskategori.NASJONAL,
            opprettetDato = LocalDate.parse("2026-01-01"),
            levdeAdskilt = false,
            ukjentPart = false,
        )
        sakServer.expect(requestTo("/bidrag-sak/sak/1234567"))
            .andRespond(json(mapper.writeValueAsString(sak)))
    }

    private fun mapper() {
        oppgaveServer.expect(requestTo(startsWith("/api/v1/mapper?")))
            .andExpect(queryParam("enhetsnr", "4812"))
            .andExpect(queryParam("tema", "BID"))
            .andRespond(json("""{"antallTreffTotalt":1,"mapper":[{"id":34,"navn":"Arbeidsmappe"}]}"""))
    }

    private fun json(body: String) = withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON).body(body)
}
