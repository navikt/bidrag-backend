@file:Suppress("ktlint:standard:filename")

package no.nav.bidrag.behandling.dto.v1.behandling

import io.swagger.v3.oas.annotations.media.Schema
import no.nav.bidrag.behandling.database.datamodell.json.VarsletHjemmel

data class OppdaterVarsletHjemmelRequestDto(
    @get:Schema(description = "Id til søknadsbarnet hjemlene gjelder for. Uten id gjelder hjemlene alle søknadsbarna, eller søknadsbarna i saken når saksnummer er angitt.")
    val idRolle: Long? = null,
    @get:Schema(description = "Saksnummeret hjemlene gjelder for når id til søknadsbarnet ikke er angitt")
    val saksnummer: String? = null,
    @get:Schema(description = "Alle hjemler partene er varslet om for barnet. Erstatter det som er lagret fra før. Tom liste fjerner alle.")
    val varsletHjemmel: List<VarsletHjemmel> = emptyList(),
)
