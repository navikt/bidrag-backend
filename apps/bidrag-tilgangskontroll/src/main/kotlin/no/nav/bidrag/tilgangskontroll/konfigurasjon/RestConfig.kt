package no.nav.bidrag.tilgangskontroll.konfigurasjon

import no.nav.bidrag.commons.web.config.ObjectmapperBuilder
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.http.client.observation.DefaultClientRequestObservationConvention

@Configuration
@Import(ObjectmapperBuilder::class)
class RestConfig {
    @Bean
    fun clientRequestObservationConvention() = DefaultClientRequestObservationConvention()
}
