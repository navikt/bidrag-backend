package no.nav.bidrag.bbm.api

import io.swagger.v3.oas.annotations.security.SecurityRequirement
import jakarta.validation.Valid
import no.nav.bidrag.bbm.service.FlyttSøknaderVedEnhetsbytteRequest
import no.nav.bidrag.bbm.service.FlyttSøknaderVedEnhetsbytteService
import no.nav.security.token.support.core.api.ProtectedWithClaims
import org.springframework.context.annotation.Profile
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/beregning")
@Profile("nais", "lokal-nais")
class FlyttSøknaderController(
    private val flyttSøknaderService: FlyttSøknaderVedEnhetsbytteService,
) {
    @PostMapping("/enhetsbytte")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ProtectedWithClaims(issuer = "aad", claimMap = ["idtyp=app", "roles=flytt-soknader"])
    @io.swagger.v3.oas.annotations.Operation(security = [SecurityRequirement(name = "bearer-key")])
    fun flyttSøknader(
        @Valid @RequestBody request: FlyttSøknaderVedEnhetsbytteRequest,
    ) {
        flyttSøknaderService.flytt(request)
    }
}
