package no.nav.bidrag.behandling.service

import com.fasterxml.jackson.annotation.JsonIgnore
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import java.util.Objects

data class FlyttBehandlingerVedEnhetsbytteRequest(
    @field:Pattern(regexp = "[0-9]{7}", message = "Ugyldig saksnummer")
    val saksnummer: String,
    @field:Size(min = 1, max = 100, message = "Oppgi mellom 1 og 100 fra-enheter")
    val fraEnheter: Set<String>,
    @field:Pattern(regexp = "[0-9]{4}", message = "Ugyldig mål-enhet")
    val tilEnhet: String,
) {
    @AssertTrue(message = "Ugyldig fra-enhet")
    @JsonIgnore
    fun isFraEnheterGyldige(): Boolean = fraEnheter.all { Objects.nonNull(it) && it.matches(Regex("[0-9]{4}")) }
}
