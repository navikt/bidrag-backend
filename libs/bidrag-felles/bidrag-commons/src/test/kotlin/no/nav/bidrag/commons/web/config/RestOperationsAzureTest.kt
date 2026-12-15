package no.nav.bidrag.commons.web.config

import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.micrometer.observation.ObservationRegistry
import io.mockk.every
import io.mockk.mockk
import no.nav.bidrag.commons.util.CustomJacksonHttpMessageConverter
import no.nav.bidrag.commons.web.interceptor.ConsumerIdClientInterceptor
import no.nav.bidrag.commons.web.interceptor.MdcValuesPropagatingClientInterceptor
import no.nav.bidrag.commons.web.interceptor.ServiceUserAuthTokenInterceptor
import org.junit.jupiter.api.Test
import org.springframework.core.ParameterizedTypeReference
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpInputMessage
import org.springframework.http.HttpRequest
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.client.ClientHttpRequestExecution
import org.springframework.http.client.ClientHttpResponse
import org.springframework.http.converter.GenericHttpMessageConverter
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.lang.reflect.Method

class RestOperationsAzureTest {
    @Test
    fun `azureServiceRestClient skal bruke serviceinterceptoren etter felles interceptorene`() {
        val mdcInterceptor = mockk<MdcValuesPropagatingClientInterceptor>()
        every { mdcInterceptor.intercept(any(), any(), any()) } answers {
            val request = firstArg<HttpRequest>()
            request.headers.add("Nav-Call-Id", "test-kall")
            thirdArg<ClientHttpRequestExecution>().execute(request, secondArg())
        }
        val response = mockk<ClientHttpResponse>(relaxed = true)
        every { response.statusCode } returns HttpStatus.NO_CONTENT
        every { response.headers } returns HttpHeaders()
        val serviceInterceptor = mockk<ServiceUserAuthTokenInterceptor>()
        every { serviceInterceptor.intercept(any(), any(), any()) } answers {
            val request = firstArg<HttpRequest>()
            request.headers.getFirst("Nav-Consumer-Id") shouldBe "test-app"
            request.headers.getFirst("Nav-Call-Id") shouldBe "test-kall"
            response
        }
        val client = RestOperationsAzure().azureServiceRestClient(
            ConsumerIdClientInterceptor("test-app", ""),
            mdcInterceptor,
            serviceInterceptor,
            ObservationRegistry.NOOP,
            null,
            15,
            15,
        )

        client.get().uri("https://tjeneste.example").retrieve().toBodilessEntity().statusCode shouldBe HttpStatus.NO_CONTENT
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun `custom jackson converter deserializes generic list response`() {
        val converter = CustomJacksonHttpMessageConverter()
        val listType = object : ParameterizedTypeReference<List<TestDto>>() {}.type
        val body = """[{"id":"1"},{"id":"2"}]"""

        converter.canRead(listType, null, MediaType.APPLICATION_JSON) shouldBe true

        val result = converter.read(listType, null, TestHttpInputMessage(body, MediaType.APPLICATION_JSON)) as List<*>

        result.shouldHaveSize(2)
        result[0] shouldBe TestDto("1")
        result[1] shouldBe TestDto("2")
    }

    private data class TestDto(
        val id: String,
    )

    private class TestHttpInputMessage(
        body: String,
        mediaType: MediaType,
    ) : HttpInputMessage {
        private val bodyBytes = body.toByteArray(Charsets.UTF_8)
        private val headers = HttpHeaders()

        init {
            headers.contentType = mediaType
        }

        override fun getHeaders(): HttpHeaders = headers

        override fun getBody(): InputStream = ByteArrayInputStream(bodyBytes)
    }
}
