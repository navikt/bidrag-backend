package no.nav.bidrag.bbm.consumer

import no.nav.bidrag.commons.web.client.AbstractRestClient
import no.nav.bidrag.transport.sak.EierfogdDto
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Service
import org.springframework.web.client.RestOperations
import org.springframework.web.util.UriComponentsBuilder
import java.net.URI

@Service
@Profile("nais")
class BidragSakConsumer(
    @Value($$"${BIDRAG_SAK_URL}") private val url: URI,
    @Qualifier("azure") restTemplate: RestOperations,
) : AbstractRestClient(restTemplate, "bidrag-sak") {
    fun hentEierfogd(saksnummer: String): EierfogdDto = getForNonNullEntity(
        UriComponentsBuilder.fromUri(url).path("/bidrag-sak/sak/$saksnummer/eierfogd").build().toUri(),
    )
}
