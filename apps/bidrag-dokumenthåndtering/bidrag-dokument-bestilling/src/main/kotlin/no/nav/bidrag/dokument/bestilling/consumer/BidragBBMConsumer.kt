package no.nav.bidrag.dokument.bestilling.consumer

import no.nav.bidrag.commons.web.client.AbstractRestClient
import no.nav.bidrag.transport.behandling.beregning.felles.HentSøknadRequest
import no.nav.bidrag.transport.behandling.beregning.felles.HentSøknadResponse
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import org.springframework.web.client.RestOperations
import org.springframework.web.util.UriComponentsBuilder
import java.net.URI

@Service
class BidragBBMConsumer(
    @Value($$"${BIDRAG_BBM_URL}") private val url: URI,
    @Qualifier("azure") restTemplate: RestOperations,
) : AbstractRestClient(restTemplate, "bidrag-bbm") {
    fun hentSøknad(søknadId: Long): HentSøknadResponse = postForNonNullEntity(
        UriComponentsBuilder.fromUri(url).pathSegment("api", "beregning", "hentsoknad").build().toUri(),
        HentSøknadRequest(søknadId),
    )
}
