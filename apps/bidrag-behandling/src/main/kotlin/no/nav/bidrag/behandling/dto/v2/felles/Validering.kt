@file:Suppress("ktlint:standard:filename")

package no.nav.bidrag.behandling.dto.v2.felles

import com.fasterxml.jackson.annotation.JsonAlias
import io.swagger.v3.oas.annotations.media.Schema
import no.nav.bidrag.domene.tid.Datoperiode
import no.nav.bidrag.domene.tid.FomTomDatoperiodisertInklusiv
import no.nav.bidrag.domene.tid.til2tom
import java.time.LocalDate

data class OverlappendePeriode(
    val periode: DatoperiodeInklusivDto,
    @get:Schema(description = "Teknisk id på inntekter som overlapper")
    val idListe: MutableSet<Long>,
) {
    constructor(periode: Datoperiode, idListe: MutableSet<Long>) : this(DatoperiodeInklusivDto(periode), idListe)
}
