package no.nav.bidrag.behandling.controller

import io.swagger.v3.oas.annotations.security.SecurityRequirement
import jakarta.validation.Valid
import no.nav.bidrag.behandling.service.FlyttBehandlingerVedEnhetsbytteRequest
import no.nav.bidrag.behandling.service.FlyttBehandlingerVedEnhetsbytteService
import no.nav.security.token.support.core.api.ProtectedWithClaims
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v2")
class FlyttBehandlingerController(
    private val flyttBehandlingerService: FlyttBehandlingerVedEnhetsbytteService,
) {
    @PostMapping("/behandling/enhetsbytte")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ProtectedWithClaims(issuer = "aad", claimMap = ["idtyp=app", "roles=flytt-behandlinger"])
    @io.swagger.v3.oas.annotations.Operation(security = [SecurityRequirement(name = "bearer-key")])
    fun flyttBehandlinger(
        @Valid @RequestBody request: FlyttBehandlingerVedEnhetsbytteRequest,
    ) = flyttBehandlingerService.flytt(request)
}
