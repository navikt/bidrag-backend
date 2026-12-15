package no.nav.bidrag.arbeidsflyt.consumer

import no.nav.bidrag.commons.web.client.AbstractRestClient
import no.nav.bidrag.transport.felles.Sporingsdata
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.retry.annotation.Backoff
import org.springframework.retry.annotation.Retryable
import org.springframework.stereotype.Service
import org.springframework.web.client.RestOperations
import org.springframework.web.util.UriComponentsBuilder
import java.net.URI

data class FlyttOppgaverVedEnhetsbytteRequest(
    val saksnummer: String,
    val fraEnheter: Set<String>,
    val tilEnhet: String,
    val sporing: Sporingsdata? = null,
)

data class OpprettSøknadsoppgaveRequest(
    val saksnummer: String,
    val brukerident: String?,
    val enhetsnummer: String?,
)

@Service
class BidragOppgaveConsumer(
    @param:Value($$"${BIDRAG_OPPGAVE_URL}") val url: URI,
    @Qualifier("azure") restTemplate: RestOperations,
) : AbstractRestClient(restTemplate, "bidrag-oppgave") {
    @Retryable(maxAttempts = 3, backoff = Backoff(delay = 500, maxDelay = 1500, multiplier = 2.0))
    fun flyttOppgaverVedEnhetsbytte(request: FlyttOppgaverVedEnhetsbytteRequest) {
        postForEntity<Unit>(UriComponentsBuilder.fromUri(url).path("/api/oppgaver/enhetsbytte").build().toUri(), request)
    }

    fun opprettSøknadsoppgave(saksnummer: String, brukerident: String?, enhetsnummer: String?) {
        val request = OpprettSøknadsoppgaveRequest(saksnummer, brukerident, enhetsnummer)
        postForEntity<Unit>(UriComponentsBuilder.fromUri(url).path("/api/oppgaver/soknadsoppgave").build().toUri(), request)
    }
}
