package no.nav.bidrag.behandling.controller

import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import no.nav.bidrag.behandling.aop.DefaultExceptionHandler
import no.nav.bidrag.behandling.service.ValutakodeService
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import java.time.LocalDate

class ValutakodeControllerTest {
    private val mockMvc =
        MockMvcBuilders
            .standaloneSetup(ValutakodeController(ValutakodeService()))
            .setControllerAdvice(DefaultExceptionHandler())
            .build()

    @Test
    fun `skal returnere valutakoder gyldige for hele perioden`() {
        // When
        val response =
            mockMvc
                .perform(get("/api/v1/valutakoder?fom=2025-12-01&tom=2026-01-01"))
                .andExpect(status().isOk)
                .andReturn()
                .response

        // Then
        ObjectMapper().readTree(response.contentAsString).map { it["kode"].asText() }.apply {
            this shouldContain Valutakode.USD.name
            this shouldNotContain Valutakode.BGN.name
        }
    }

    @Test
    fun `skal filtrere på fom når tom mangler`() {
        // Given
        val fom = "2016-06-30"

        // When
        val response =
            mockMvc
                .perform(get("/api/v1/valutakoder?fom=$fom"))
                .andExpect(status().isOk)
                .andReturn()
                .response

        // Then
        val forventedeKoder = Valutakode.entries.filter { it.aktiv(LocalDate.parse(fom)) }.map { it.name }
        ObjectMapper().readTree(response.contentAsString).map { it["kode"].asText() } shouldBe forventedeKoder
    }

    @Test
    fun `skal feile når tom er før fom`() {
        // When
        mockMvc
            .perform(get("/api/v1/valutakoder?fom=2025-02-01&tom=2025-01-31"))
            .andExpect(status().isBadRequest)
    }

    @Test
    fun `skal feile når fom mangler`() {
        // When
        mockMvc
            .perform(get("/api/v1/valutakoder?tom=2025-01-31"))
            .andExpect(status().isBadRequest)
    }

    @Test
    fun `skal feile når dato er ugyldig`() {
        // When
        mockMvc
            .perform(get("/api/v1/valutakoder?fom=2025-13-01"))
            .andExpect(status().isBadRequest)
    }
}
