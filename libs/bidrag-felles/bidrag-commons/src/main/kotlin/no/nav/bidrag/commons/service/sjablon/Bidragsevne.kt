package no.nav.bidrag.commons.service.sjablon

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import no.nav.bidrag.domene.tid.DatoFomDatoTomDatoperiodisertInklusiv
import java.math.BigDecimal
import java.time.LocalDate

@JsonIgnoreProperties(ignoreUnknown = true)
data class Bidragsevne(
    val bostatus: String? = null,
    override val datoFom: LocalDate? = null,
    override val datoTom: LocalDate? = null,
    val belopBoutgift: BigDecimal? = null,
    val belopUnderhold: BigDecimal? = null,
) : SjablonDto, DatoFomDatoTomDatoperiodisertInklusiv
