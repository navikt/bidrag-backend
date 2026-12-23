package no.nav.bidrag.oppgave.consumer.sak

import no.nav.bidrag.oppgave.secureLogger
import no.nav.bidrag.transport.sak.EierfogdDto
import org.springframework.http.HttpStatus
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.body
import org.springframework.web.server.ResponseStatusException

class BidragSakConsumer(private val restClient: RestClient) {
    fun hentEierfogd(saksnummer: String): EierfogdDto = try {
        restClient.get()
            .uri("/bidrag-sak/sak/{saksnummer}/eierfogd", saksnummer)
            .retrieve()
            .body<EierfogdDto>()
            ?: throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Saksoppslaget mangler svar")
    } catch (e: RestClientException) {
        secureLogger.warn(e) { "Kall til bidrag-sak /eierfogd for sak $saksnummer feilet" }
        throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Kunne ikke kontrollere sakens eierfogd")
    }
}
