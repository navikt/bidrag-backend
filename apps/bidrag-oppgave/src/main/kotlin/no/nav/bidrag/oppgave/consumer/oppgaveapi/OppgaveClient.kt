package no.nav.bidrag.oppgave.consumer.oppgaveapi

import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.EksternOppgaveId
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.FellesKodeverkTema
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.FinnOppgaverParams
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.OppgaveDto
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.OpprettOppgaveRequest
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.PatchOppgaveRequest
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.SokOppgaverResponse
import org.springframework.http.HttpStatus
import org.springframework.web.client.RestClient
import org.springframework.web.client.body
import org.springframework.web.server.ResponseStatusException

/**
 *  Client for Oppgave API. Hentet fra https://oppgave.intern.dev.nav.no/
 *
 *  Krever at header X-Correlation-ID settes i RestClient
 */

class OppgaveClient(
    private val restClient: RestClient,
) {

    fun opprettOppgave(request: OpprettOppgaveRequest): OppgaveDto = restClient.post()
        .uri("/api/v1/oppgaver")
        .body(request)
        .retrieve()
        .body<OppgaveDto>()
        ?: throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Oppgave-API-et mangler svar ved opprettelse")

    fun hentOppgave(oppgaveId: EksternOppgaveId): OppgaveDto? = restClient.get()
        .uri("/api/v1/oppgaver/{id}", oppgaveId)
        .retrieve()
        .onStatus({ status -> status.value() == 404 }) { _, _ -> }
        .body<OppgaveDto>()

    fun patchOppgave(oppgaveId: EksternOppgaveId, request: PatchOppgaveRequest): OppgaveDto = restClient.patch()
        .uri("/api/v1/oppgaver/{id}", oppgaveId)
        .body(request)
        .retrieve()
        .body<OppgaveDto>()!!

    fun finnOppgaver(params: FinnOppgaverParams): SokOppgaverResponse = restClient.get()
        .uri { uriBuilder ->
            val builder = uriBuilder.path("/api/v1/oppgaver")
            params.statuskategori?.let { builder.queryParam("statuskategori", it) }
            params.tema?.let { builder.queryParam("tema", *it.toTypedArray()) }
            params.oppgavetype?.let { builder.queryParam("oppgavetype", *it.toTypedArray()) }
            params.tildeltEnhetsnr?.let { builder.queryParam("tildeltEnhetsnr", it) }
            params.tilordnetRessurs?.let { builder.queryParam("tilordnetRessurs", it) }
            params.behandlingstema?.let { builder.queryParam("behandlingstema", it) }
            params.behandlingstype?.let { builder.queryParam("behandlingstype", it) }
            params.aktoerId?.let { builder.queryParam("aktoerId", *it.toTypedArray()) }
            params.journalpostId?.let { builder.queryParam("journalpostId", *it.toTypedArray()) }
            params.saksreferanse?.let { builder.queryParam("saksreferanse", *it.toTypedArray()) }
            params.ferdigstiltFom?.let { builder.queryParam("ferdigstiltFom", it) }
            params.ferdigstiltTom?.let { builder.queryParam("ferdigstiltTom", it) }
            params.orgnr?.let { builder.queryParam("orgnr", *it.toTypedArray()) }
            params.limit?.let { builder.queryParam("limit", it) }
            params.offset?.let { builder.queryParam("offset", it) }
            builder.build()
        }
        .retrieve()
        .body<SokOppgaverResponse>()
        ?: throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Oppgavesøket mangler svar")

    fun hentAlleÅpneOppgaverForSak(saksnummer: String, temaer: List<FellesKodeverkTema>? = null): List<OppgaveDto> {
        val oppgaver = mutableListOf<OppgaveDto>()
        do {
            val respons = finnOppgaver(
                FinnOppgaverParams(
                    saksreferanse = listOf(saksnummer),
                    statuskategori = "AAPEN",
                    tema = temaer,
                    limit = 100,
                    offset = oppgaver.size,
                ),
            )
            val side = respons.oppgaver
                ?: throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Oppgavesøket mangler oppgaveliste")
            val antall = respons.antallTreffTotalt
                ?: throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Oppgavesøket mangler totalt antall")
            if (antall < 0 || (side.isEmpty() && oppgaver.size < antall)) {
                throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Oppgavesøket er ufullstendig")
            }
            oppgaver.addAll(side)
        } while (oppgaver.size < antall)
        return oppgaver.distinctBy { it.id }
    }

    fun hentMappe(mappeId: Long): MappeDto = restClient.get()
        .uri("/api/v1/mapper/{id}", mappeId)
        .retrieve()
        .body<MappeDto>()
        ?: throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Mappesøket mangler svar")

    fun hentMapper(enhet: String, tema: String): List<MappeDto> {
        val mapper = mutableListOf<MappeDto>()
        do {
            val respons = restClient.get()
                .uri { builder ->
                    builder.path("/api/v1/mapper")
                        .queryParam("enhetsnr", enhet)
                        .queryParam("tema", tema)
                        .queryParam("limit", 100)
                        .queryParam("offset", mapper.size)
                        .build()
                }
                .retrieve()
                .body<MapperResponse>()
                ?: throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Mappesøket mangler svar")
            if (respons.antallTreffTotalt < 0 || (respons.mapper.isEmpty() && mapper.size < respons.antallTreffTotalt)) {
                throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Mappesøket er ufullstendig")
            }
            mapper.addAll(respons.mapper)
        } while (mapper.size < respons.antallTreffTotalt)
        return mapper
    }

    fun flyttOppgave(oppgave: OppgaveDto, endringer: Map<String, Any?>) {
        restClient.patch()
            .uri("/api/v1/oppgaver/{id}", oppgave.id.verdi)
            .body(endringer + ("versjon" to oppgave.versjon))
            .retrieve()
            .toBodilessEntity()
    }
}

data class MappeDto(val id: Long, val navn: String?)
data class MapperResponse(val antallTreffTotalt: Int, val mapper: List<MappeDto>)
