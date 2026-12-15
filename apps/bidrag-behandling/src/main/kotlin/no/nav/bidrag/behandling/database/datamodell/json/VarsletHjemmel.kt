package no.nav.bidrag.behandling.database.datamodell.json

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import io.swagger.v3.oas.annotations.media.Schema
import no.nav.bidrag.domene.enums.behandling.HjemmelEgetTiltak
import java.time.YearMonth

/** En hjemmel som saksbehandler har varslet partene om, for et barn der Nav har tatt opp bidraget på eget initiativ. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class VarsletHjemmel(
    val hjemmel: HjemmelEgetTiltak,
    @get:Schema(description = "Første måned beregningen kan bruke hjemmelen", type = "string", format = "yyyy-MM", example = "2025-01")
    val gjelderFra: YearMonth,
)
