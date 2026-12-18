package no.nav.bidrag.behandling.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.responses.ApiResponse
import no.nav.bidrag.behandling.dto.v1.valuta.ValutakodeDto
import no.nav.bidrag.behandling.service.ValutakodeService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import java.time.LocalDate

@BehandlingRestControllerV1
class ValutakodeController(
    private val valutakodeService: ValutakodeService,
) {
    @GetMapping("/valutakoder")
    @Operation(
        summary = "Hent valutakoder gyldige for en periode",
        description =
        "Returnerer valutakoder som er gyldige for hele perioden. " +
            "Dersom tom ikke er oppgitt, returneres valutakoder som er gyldige på fom.",
        responses = [
            ApiResponse(responseCode = "200", description = "Gyldige valutakoder"),
            ApiResponse(responseCode = "400", description = "Ugyldig periode eller datoformat"),
        ],
    )
    fun hentValutakoder(
        @Parameter(description = "Første dag i perioden, inklusiv", required = true)
        @RequestParam fom: LocalDate,
        @Parameter(description = "Siste dag i perioden, inklusiv")
        @RequestParam(required = false) tom: LocalDate?,
    ): List<ValutakodeDto> = valutakodeService.hentGyldigeValutakoder(fom, tom)
}
