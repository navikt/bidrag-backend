package no.nav.bidrag.behandling.controller

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import io.mockk.mockk
import jakarta.validation.Validation
import no.nav.bidrag.behandling.aop.DefaultExceptionHandler
import no.nav.bidrag.behandling.service.FlyttBehandlingerVedEnhetsbytteService
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.validation.beanvalidation.SpringValidatorAdapter

class FlyttBehandlingerControllerTest {
    private val validator = SpringValidatorAdapter(Validation.buildDefaultValidatorFactory().validator)
    private val mockMvc: MockMvc =
        MockMvcBuilders
            .standaloneSetup(FlyttBehandlingerController(mockk<FlyttBehandlingerVedEnhetsbytteService>()))
            .setControllerAdvice(DefaultExceptionHandler())
            .setValidator(validator)
            .setMessageConverters(MappingJackson2HttpMessageConverter(ObjectMapper().registerKotlinModule()))
            .build()

    @Test
    fun `returnerer bad request for null fra-enhet`() {
        mockMvc
            .perform(
                post("/api/v2/behandling/enhetsbytte")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"saksnummer":"1234567","fraEnheter":[null],"tilEnhet":"4806"}"""),
            ).andExpect(status().isBadRequest)
    }
}
