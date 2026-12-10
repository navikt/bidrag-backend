package no.nav.bidrag.commons.service.sjablon

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import no.nav.bidrag.domene.tid.DatoFomDatoTomDatoperiodisertInklusiv
import java.math.BigDecimal
import java.time.LocalDate

@JsonIgnoreProperties(ignoreUnknown = true)
data class Samværsfradrag(
    val samvaersklasse: String? = null,
    val alderTom: Int? = null,
    override val datoFom: LocalDate? = null,
    override val datoTom: LocalDate? = null,
    val antDagerTom: Int? = null,
    val antNetterTom: Int? = null,
    val belopFradrag: BigDecimal? = null,
) : SjablonDto, DatoFomDatoTomDatoperiodisertInklusiv
