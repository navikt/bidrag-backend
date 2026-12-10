package no.nav.bidrag.commons.service.sjablon

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import no.nav.bidrag.domene.tid.DatoFomDatoTomDatoperiodisertInklusiv
import java.math.BigDecimal
import java.time.LocalDate

@JsonIgnoreProperties(ignoreUnknown = true)
data class TrinnvisSkattesats(
    override val datoFom: LocalDate? = null,
    override val datoTom: LocalDate? = null,
    val inntektgrense: BigDecimal? = null,
    val sats: BigDecimal? = null,
) : SjablonDto, DatoFomDatoTomDatoperiodisertInklusiv
