package no.nav.bidrag.oppgave.consumer.organisasjon

import no.nav.bidrag.oppgave.secureLogger
import org.springframework.http.HttpStatus
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.body
import org.springframework.web.server.ResponseStatusException

class OrganisasjonClient(private val restClient: RestClient) {
    fun hentEnheter(ident: String): List<String> = utenPersondataIFeil {
        restClient.get()
            .uri("/saksbehandler/enhetsliste/{ident}", ident)
            .retrieve()
            .body<List<Enhet>>()?.map { it.nummer }.orEmpty()
    }.orEmpty()

    fun hentNavn(ident: String): String? = utenPersondataIFeil {
        restClient.get()
            .uri("/saksbehandler/info/{ident}", ident)
            .retrieve()
            .body<Saksbehandler>()?.navn?.takeIf(String::isNotBlank)
    }

    private fun <T> utenPersondataIFeil(kall: () -> T): T? = try {
        kall()
    } catch (_: HttpClientErrorException.NotFound) {
        null
    } catch (e: RestClientException) {
        secureLogger.warn(e) { "Kall til bidrag-organisasjon feilet" }
        // URI og respons kan inneholde personopplysninger. Ikke viderefør exception eller cause.
        throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Kunne ikke hente saksbehandlerinformasjon")
    }

    private data class Enhet(val nummer: String)
    private data class Saksbehandler(val navn: String?)
}
