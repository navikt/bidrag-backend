package no.nav.bidrag.tilgangskontroll.konfigurasjon

import io.micrometer.observation.ObservationRegistry
import no.nav.bidrag.commons.util.CustomJacksonHttpMessageConverter
import no.nav.bidrag.commons.web.config.ObjectmapperBuilder
import no.nav.bidrag.commons.web.interceptor.BearerTokenClientInterceptor
import no.nav.bidrag.commons.web.interceptor.ConsumerIdClientInterceptor
import no.nav.bidrag.commons.web.interceptor.MdcValuesPropagatingClientInterceptor
import no.nav.bidrag.transport.felles.commonObjectmapper
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder
import org.springframework.boot.http.client.HttpClientSettings
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.http.client.observation.ClientRequestObservationConvention
import org.springframework.http.client.observation.DefaultClientRequestObservationConvention
import org.springframework.web.client.RestClient
import java.time.Duration

@Configuration
@Import(ObjectmapperBuilder::class)
class RestConfig {
    @Bean
    fun clientRequestObservationConvention() = DefaultClientRequestObservationConvention()

    @Bean("entraProxyRestClient")
    fun entraProxyRestClient(
        consumerIdClientInterceptor: ConsumerIdClientInterceptor,
        mdcValuesPropagatingClientInterceptor: MdcValuesPropagatingClientInterceptor,
        bearerTokenClientInterceptor: BearerTokenClientInterceptor,
        observationRegistry: ObservationRegistry,
        observationConvention: ClientRequestObservationConvention,
        @Value($$"${bidrag.rest.connect.timeout.seconds:15}") connectTimeoutSeconds: Long,
        @Value($$"${bidrag.rest.read.timeout.seconds:15}") readTimeoutSeconds: Long,
    ): RestClient = RestClient.builder()
        .requestFactory(
            ClientHttpRequestFactoryBuilder.detect().build(
                HttpClientSettings.defaults()
                    .withConnectTimeout(Duration.ofSeconds(connectTimeoutSeconds))
                    .withReadTimeout(Duration.ofSeconds(readTimeoutSeconds)),
            ),
        ).requestInterceptor(consumerIdClientInterceptor)
        .requestInterceptor(mdcValuesPropagatingClientInterceptor)
        .requestInterceptor(bearerTokenClientInterceptor)
        .configureMessageConverters { it.withJsonConverter(CustomJacksonHttpMessageConverter(commonObjectmapper)) }
        .observationRegistry(observationRegistry)
        .observationConvention(observationConvention)
        .build()
}
