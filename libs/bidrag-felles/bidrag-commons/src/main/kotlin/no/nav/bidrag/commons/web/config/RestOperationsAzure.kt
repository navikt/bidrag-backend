package no.nav.bidrag.commons.web.config

import io.micrometer.observation.ObservationRegistry
import no.nav.bidrag.commons.util.CustomJacksonHttpMessageConverter
import no.nav.bidrag.commons.web.interceptor.BearerTokenClientInterceptor
import no.nav.bidrag.commons.web.interceptor.ConsumerIdClientInterceptor
import no.nav.bidrag.commons.web.interceptor.MdcValuesPropagatingClientInterceptor
import no.nav.bidrag.commons.web.interceptor.ServiceUserAuthTokenInterceptor
import no.nav.bidrag.transport.felles.commonObjectmapper
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder
import org.springframework.boot.http.client.HttpClientSettings
import org.springframework.boot.restclient.RestTemplateBuilder
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Scope
import org.springframework.http.client.ClientHttpRequestInterceptor
import org.springframework.http.client.observation.ClientRequestObservationConvention
import org.springframework.http.converter.ByteArrayHttpMessageConverter
import org.springframework.http.converter.FormHttpMessageConverter
import org.springframework.http.converter.HttpMessageConverter
import org.springframework.http.converter.ResourceHttpMessageConverter
import org.springframework.http.converter.StringHttpMessageConverter
import org.springframework.http.converter.support.AllEncompassingFormHttpMessageConverter
import org.springframework.http.converter.xml.Jaxb2RootElementHttpMessageConverter
import org.springframework.http.converter.xml.MarshallingHttpMessageConverter
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestTemplate
import java.time.Duration

@Suppress("SpringFacetCodeInspection")
@Configuration
@Import(RestTemplateBuilderBean::class, BearerTokenClientInterceptor::class, ServiceUserAuthTokenInterceptor::class)
class RestOperationsAzure {
    @Bean("azureRestClient")
    @Scope("prototype")
    fun azureRestClient(
        consumerIdClientInterceptor: ConsumerIdClientInterceptor,
        mdcValuesPropagatingClientInterceptor: MdcValuesPropagatingClientInterceptor,
        bearerTokenClientInterceptor: BearerTokenClientInterceptor,
        observationRegistry: ObservationRegistry,
        observationConvention: ClientRequestObservationConvention?,
        @Value($$"${bidrag.rest.connect.timeout.seconds:15}") connectTimeoutSeconds: Long,
        @Value($$"${bidrag.rest.read.timeout.seconds:15}") readTimeoutSeconds: Long,
    ): RestClient = byggRestClient(
        consumerIdClientInterceptor,
        mdcValuesPropagatingClientInterceptor,
        bearerTokenClientInterceptor,
        observationRegistry,
        observationConvention,
        connectTimeoutSeconds,
        readTimeoutSeconds,
    )

    @Bean("azureServiceRestClient")
    @Scope("prototype")
    fun azureServiceRestClient(
        consumerIdClientInterceptor: ConsumerIdClientInterceptor,
        mdcValuesPropagatingClientInterceptor: MdcValuesPropagatingClientInterceptor,
        serviceUserAuthTokenInterceptor: ServiceUserAuthTokenInterceptor,
        observationRegistry: ObservationRegistry,
        observationConvention: ClientRequestObservationConvention?,
        @Value($$"${bidrag.rest.connect.timeout.seconds:15}") connectTimeoutSeconds: Long,
        @Value($$"${bidrag.rest.read.timeout.seconds:15}") readTimeoutSeconds: Long,
    ): RestClient = byggRestClient(
        consumerIdClientInterceptor,
        mdcValuesPropagatingClientInterceptor,
        serviceUserAuthTokenInterceptor,
        observationRegistry,
        observationConvention,
        connectTimeoutSeconds,
        readTimeoutSeconds,
    )

    private fun byggRestClient(
        consumerIdClientInterceptor: ConsumerIdClientInterceptor,
        mdcValuesPropagatingClientInterceptor: MdcValuesPropagatingClientInterceptor,
        tokenInterceptor: ClientHttpRequestInterceptor,
        observationRegistry: ObservationRegistry,
        observationConvention: ClientRequestObservationConvention?,
        connectTimeoutSeconds: Long,
        readTimeoutSeconds: Long,
    ): RestClient = RestClient.builder()
        .requestFactory(
            ClientHttpRequestFactoryBuilder.detect().build(
                HttpClientSettings.defaults()
                    .withConnectTimeout(Duration.ofSeconds(connectTimeoutSeconds))
                    .withReadTimeout(Duration.ofSeconds(readTimeoutSeconds)),
            ),
        ).requestInterceptor(consumerIdClientInterceptor)
        .requestInterceptor(mdcValuesPropagatingClientInterceptor)
        .requestInterceptor(tokenInterceptor)
        .configureMessageConverters { it.withJsonConverter(CustomJacksonHttpMessageConverter(commonObjectmapper)) }
        .observationRegistry(observationRegistry)
        .also { builder -> observationConvention?.let(builder::observationConvention) }
        .build()

    @Deprecated("Bruk RestClient med @Qualifier(\"azureRestClient\") i stedet.")
    @Bean("azure")
    @Scope("prototype")
    fun restOperationsJwtBearer(
        restTemplateBuilder: RestTemplateBuilder,
        bearerTokenClientInterceptor: BearerTokenClientInterceptor,
    ): RestTemplate = restTemplateBuilder
        .additionalInterceptors(bearerTokenClientInterceptor)
        .messageConverters(createMessageConverters())
        .build()

    @Deprecated("Bruk RestClient med @Qualifier(\"azureServiceRestClient\") i stedet.")
    @Bean("azureService")
    @Scope("prototype")
    fun restOperationsServiceJwtBearer(
        restTemplateBuilder: RestTemplateBuilder,
        bearerTokenClientInterceptor: ServiceUserAuthTokenInterceptor,
    ): RestTemplate = restTemplateBuilder
        .additionalInterceptors(bearerTokenClientInterceptor)
        .messageConverters(createMessageConverters())
        .build()

    /**
     * Creates a complete list of message converters that replaces Spring defaults.
     * Order matters — more specific converters (ByteArray, String) must come before
     * the JSON converter to avoid [CustomJacksonHttpMessageConverter] intercepting
     * binary/string responses it cannot handle.
     *
     * [ByteArrayHttpMessageConverter] is configured to also accept [MediaType.APPLICATION_PDF]
     * so that PDF responses can be consumed as raw bytes.
     */
    private fun createMessageConverters(): List<HttpMessageConverter<*>> = listOf(
        ByteArrayHttpMessageConverter(),
        StringHttpMessageConverter(),
        ResourceHttpMessageConverter(false),
        AllEncompassingFormHttpMessageConverter(),
        CustomJacksonHttpMessageConverter(commonObjectmapper),
        Jaxb2RootElementHttpMessageConverter(),
        MarshallingHttpMessageConverter(),
        FormHttpMessageConverter(),
    )
}
