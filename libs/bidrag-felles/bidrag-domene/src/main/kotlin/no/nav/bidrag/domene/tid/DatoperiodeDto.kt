package no.nav.bidrag.domene.tid

import com.fasterxml.jackson.annotation.JsonAlias
import java.time.LocalDate

data class DatoperiodeDto(
    override var fom: LocalDate,
    override var tom: LocalDate? = null,
) : FomTomDatoperiodisertInklusiv {
    constructor(datoperiode: Datoperiode) : this(datoperiode.fom, datoperiode.til?.til2tom())
}

@Deprecated(
    "Denne klassen er opprettet for å brukes i stedet for Datoperiode fordi den er brukt inklusiv til tross for at feltnavnet er `til`. " +
            "Nye APIer bør benytte Datoperiode eller ÅrMånedsperiode direkte i stedet.")
data class DatoperiodeInklusivDto(
    override val fom: LocalDate,
    @JsonAlias("tom")
    @Deprecated("Feltet er tom selv om det heter til")
    val til: LocalDate?,
) : FomTomDatoperiodisertInklusiv {
    constructor(datoperiode: Datoperiode) : this(datoperiode.fom, datoperiode.til?.til2tom())

    override val tom get() = til
}
