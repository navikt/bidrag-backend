@file:Suppress("unused")

package no.nav.bidrag.domene.tid

import java.time.LocalDate
import java.time.YearMonth

data class Datoperiode(
    override val fom: LocalDate,
    override val til: LocalDate?,
) : Periode<LocalDate>() {
    init {
        validate()
    }

    constructor(fom: YearMonth, til: YearMonth?) : this(fom.atDay(1), til?.atDay(1))
    constructor(fom: String, til: String?) : this(LocalDate.parse(fom), til?.let { LocalDate.parse(til) })
    constructor(periode: Pair<String, String?>) : this(periode.first, periode.second)

    override fun lagPeriode(
        fom: LocalDate,
        til: LocalDate?,
    ): Datoperiode = Datoperiode(fom, til)

    override infix fun union(annen: Periode<LocalDate>): Datoperiode = super.union(annen) as Datoperiode

    override infix fun snitt(annen: Periode<LocalDate>): Datoperiode? = super.snitt(annen) as Datoperiode?

    override infix fun utvidTil(annen: Periode<LocalDate>): Datoperiode = super.utvidTil(annen) as Datoperiode

    override infix fun påfølgesAv(påfølgende: Periode<LocalDate>): Boolean = this.til == påfølgende.fom

    override fun tilEllerMax() = til ?: LocalDate.MAX

    override fun lengdeIHeleMåneder(): Long {
        require(fom.dayOfMonth == 1 && til == YearMonth.from(tilEllerMax()).atDay(1)) {
            "Forsøk på å beregne lengde i hele måneder for en periode som ikke er hele måneder: $fom - $til"
        }
        return (tilEllerMax().year * 12 + tilEllerMax().monthValue) - (fom.year * 12 + fom.monthValue).toLong()
    }

    fun toMånedsperiode() = ÅrMånedsperiode(fom, til)
}

val åpenTomDato = LocalDate.of(9999, 12, 31)!!

fun LocalDate?.tom2til(): LocalDate? = when {
    this == null -> null
    this >= åpenTomDato -> null
    else -> this.plusDays(1)
}

fun LocalDate?.til2tom(): LocalDate? = when {
    this == null -> null
    else -> this.minusDays(1)
}

operator fun LocalDate.rangeTo(tom: LocalDate?) = Datoperiode(this, tom.tom2til())
operator fun LocalDate.rangeUntil(til: LocalDate?) = Datoperiode(this, til)

interface Datoperiodisert : Periodisert<LocalDate> {
    override val periode: Datoperiode
    val årmånedsperiode: ÅrMånedsperiode get() = periode.toMånedsperiode()
}

// TODO: Bruke Datoperiode direkte i objektene i stedet for periodeFra og periodeTil
interface PeriodeFraPeriodeTilDatoperiodisert : Datoperiodisert {
    val periodeFra: LocalDate
    val periodeTil: LocalDate?
    override val periode get() = periodeFra..<periodeTil
}

// TODO: Datoperioder skal ha til-dato, ikke tom.
interface FomTomDatoperiodisertInklusiv : Datoperiodisert {
    val fom: LocalDate
    val tom: LocalDate?
    override val periode: Datoperiode get() = fom..tom
}

// TODO: Datoperioder skal ha til-dato, ikke tom.
interface DatoFomDatoTomDatoperiodisertInklusiv : Datoperiodisert {
    val datoFom: LocalDate?
    val datoTom: LocalDate?
    override val periode: Datoperiode get() = datoFom!!..datoTom
}