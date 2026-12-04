package no.nav.bidrag.oppgave.consumer.sak

import no.nav.bidrag.transport.sak.BidragssakDto
import org.springframework.http.HttpStatus
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.body
import org.springframework.web.server.ResponseStatusException

class BidragSakConsumer(private val restClient: RestClient) {
    fun hentSakUtenCache(saksnummer: String): BidragssakDto = try {
        restClient.get()
            .uri("/bidrag-sak/sak/{saksnummer}", saksnummer)
            .retrieve()
            .body<BidragssakDto>()
            ?: throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Saksoppslaget mangler svar")
    } catch (_: RestClientException) {
        throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Kunne ikke kontrollere sakens eierfogd")
    }
}
