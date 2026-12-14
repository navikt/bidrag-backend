package no.nav.bidrag.beregn.core.consumer

import no.nav.bidrag.commons.web.client.AbstractRestClient
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.transport.grunnlag.ValutakursgrunnlagDto
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.web.client.RestTemplate
import org.springframework.web.util.UriComponentsBuilder
import java.net.URI
import java.time.LocalDate

class ValutakursConsumer(
    @Value($$"${BIDRAG_GRUNNLAG_URL}") private val url: URI,
    @Qualifier("azure") restTemplate: RestTemplate,
) : AbstractRestClient(restTemplate, "bidrag-grunnlag") {
    fun hentValutakurs(valutakode: Valutakode, dato: LocalDate): ValutakursgrunnlagDto = getForNonNullEntity(
        UriComponentsBuilder.fromUri(url)
            .pathSegment("valutakursgrunnlag")
            .queryParam("valutakode", valutakode)
            .queryParam("dato", dato)
            .build()
            .toUri(),
    )
}
