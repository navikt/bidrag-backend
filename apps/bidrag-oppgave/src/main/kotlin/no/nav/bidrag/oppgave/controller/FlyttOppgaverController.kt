package no.nav.bidrag.oppgave.controller

import com.fasterxml.jackson.annotation.JsonIgnore
import jakarta.validation.Valid
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import no.nav.bidrag.oppgave.service.FlyttOppgaverService
import no.nav.bidrag.transport.dokument.Sporingsdata
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
class FlyttOppgaverController(private val flyttOppgaverService: FlyttOppgaverService) {
    @PostMapping("/api/oppgaver/enhetsbytte")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun flyttOppgaver(@RequestBody @Valid request: FlyttOppgaverRequest) {
        flyttOppgaverService.flytt(request)
    }
}

data class FlyttOppgaverRequest(
    @field:Pattern(regexp = "[0-9]{7}", message = "Ugyldig saksnummer")
    val saksnummer: String,
    @field:Size(min = 1, max = 100, message = "Oppgi mellom 1 og 100 fra-enheter")
    val fraEnheter: Set<String>,
    @field:Pattern(regexp = "[0-9]{4}", message = "Ugyldig mål-enhet")
    val tilEnhet: String,
    val sporing: Sporingsdata? = null,
) {
    @AssertTrue(message = "Ugyldig fra-enhet")
    @JsonIgnore
    fun isFraEnheterGyldige(): Boolean = fraEnheter.all { enhet: String? -> enhet?.matches(Regex("[0-9]{4}")) == true }

    override fun toString(): String = "FlyttOppgaverRequest"
}
