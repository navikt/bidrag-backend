package no.nav.bidrag.bbm.consumer

import no.nav.bidrag.commons.web.client.AbstractRestClient
import no.nav.bidrag.transport.sak.BidragssakDto
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Service
import org.springframework.web.client.RestOperations
import org.springframework.web.util.UriComponentsBuilder
import java.net.URI

@Service
@Profile("nais", "lokal-nais")
class BidragSakConsumer(
    @Value($$"${BIDRAG_SAK_URL}") private val url: URI,
    @Qualifier("azure") restTemplate: RestOperations,
) : AbstractRestClient(restTemplate, "bidrag-sak") {
    fun hentSakUtenCache(saksnummer: String): BidragssakDto = getForNonNullEntity(
        UriComponentsBuilder.fromUri(url).path("/bidrag-sak/sak/$saksnummer").build().toUri(),
    )
}
