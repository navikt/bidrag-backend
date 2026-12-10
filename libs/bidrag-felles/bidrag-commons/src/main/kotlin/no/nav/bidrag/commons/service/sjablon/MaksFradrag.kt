package no.nav.bidrag.commons.service.sjablon

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import no.nav.bidrag.domene.tid.DatoFomDatoTomDatoperiodisertInklusiv
import java.math.BigDecimal
import java.time.LocalDate

@JsonIgnoreProperties(ignoreUnknown = true)
data class MaksFradrag(
    @JsonProperty("antBarnTom")
    val antallBarnTom: Int? = null,
    override val datoFom: LocalDate? = null,
    override val datoTom: LocalDate? = null,
    @JsonProperty("maksBelopFradrag")
    val maksBeløpFradrag: BigDecimal? = null,
) : SjablonDto, DatoFomDatoTomDatoperiodisertInklusiv
