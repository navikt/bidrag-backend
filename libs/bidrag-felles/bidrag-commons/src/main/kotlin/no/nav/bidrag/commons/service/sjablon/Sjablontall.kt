package no.nav.bidrag.commons.service.sjablon

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import no.nav.bidrag.domene.tid.DatoFomDatoTomDatoperiodisertInklusiv
import java.math.BigDecimal
import java.time.LocalDate

@JsonIgnoreProperties(ignoreUnknown = true)
data class Sjablontall(
    var typeSjablon: String? = null,
    override var datoFom: LocalDate? = null,
    override var datoTom: LocalDate? = null,
    var verdi: BigDecimal? = null,
) : SjablonDto, DatoFomDatoTomDatoperiodisertInklusiv
