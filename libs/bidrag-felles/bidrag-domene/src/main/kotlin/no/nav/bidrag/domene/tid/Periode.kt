@file:Suppress("unused")

package no.nav.bidrag.domene.tid

import java.time.temporal.Temporal

sealed class Periode<T> : Comparable<Periode<T>> where T : Comparable<T>, T : Temporal {
    abstract val fom: T
    abstract val til: T?

    protected fun validate() {
        require(tilEllerMax() >= fom) { "Til før fra-og-med: $fom > $til" }
    }

    abstract fun tilEllerMax(): T

    fun erTom() : Boolean = fom == til

    infix fun inneholder(dato: T): Boolean = contains(dato)

    infix fun inneholder(annen: Periode<T>): Boolean = annen.fom >= this.fom && annen.tilEllerMax() <= this.tilEllerMax()

    infix fun inneholder(periodisert: Periodisert<T>) = inneholder(periodisert.periode)

    infix operator fun contains(dato: T): Boolean = this.fom <= dato && dato <= tilEllerMax()

    infix fun omsluttesAv(annen: Periode<T>): Boolean = annen.fom <= fom && annen.tilEllerMax() >= tilEllerMax()

    infix fun overlapper(other: Periode<T>): Boolean = !erTom() && !other.erTom() && fom < other.tilEllerMax() && other.fom < tilEllerMax()

    /**
     * Finner snittet av to perioder, altså den delen av de to periodene som overlapper.
     */
    open infix fun snitt(annen: Periode<T>): Periode<T>? = when {
        this == annen -> this

        this overlapper annen -> lagPeriode(
            maxOf(fom, annen.fom),
            if (til == null && annen.til == null) null else minOf(tilEllerMax(), annen.tilEllerMax()),
        )

        else -> null
    }

    /**
     * Finner en periode som er en union av to perioder som overlapper eller påfølger hverandre.
     */
    open infix fun union(annen: Periode<T>): Periode<T> = if (overlapper(annen) || this.påfølgesAv(annen) || annen.påfølgesAv(this)) {
        this utvidTil annen
    } else {
        error("Kan ikke lage union av perioder som $this og $annen som ikke overlapper eller direkte følger hverandre.")
    }

    /**
     * Finner en periode som akkurat omfavner to perioder.
     */
    open infix fun utvidTil(annen: Periode<T>): Periode<T> = if (this == annen) {
        this
    } else {
        lagPeriode(
            minOf(fom, annen.fom),
            if (til == null || annen.til == null) null else maxOf(tilEllerMax(), annen.tilEllerMax()),
        )
    }

    infix fun overlapperKunIStartenAv(annen: Periode<T>) = annen.fom >= fom &&
        annen.fom < tilEllerMax() &&
        tilEllerMax() < annen.tilEllerMax()

    infix fun overlapperKunISluttenAv(annen: Periode<T>) = overlapper(annen) &&
        fom > annen.fom &&
        tilEllerMax() > annen.tilEllerMax()

    abstract infix fun påfølgesAv(påfølgende: Periode<T>): Boolean

    abstract fun lengdeIHeleMåneder(): Long

    override fun compareTo(other: Periode<T>): Int = Comparator.comparing(Periode<T>::fom).thenComparing(Periode<T>::tilEllerMax).compare(this, other)

    abstract fun lagPeriode(
        fom: T,
        til: T?,
    ): Periode<T>
}

interface Periodisert<T> where T : Comparable<T>, T : Temporal {
    val periode: Periode<T>

    infix fun inneholder(dato: T): Boolean = periode inneholder dato
    infix fun inneholder(annen: Periode<T>): Boolean = periode inneholder annen
    infix fun inneholder(periodisert: Periodisert<T>): Boolean = periode inneholder periodisert

    infix fun overlapper(other: Periodisert<T>): Boolean = periode overlapper other.periode
    infix fun overlapper(other: Periode<T>): Boolean = periode overlapper other
}

fun <T> List<Periode<T>>.erSammenhengende(): Boolean where T : Comparable<T>, T : Temporal = this.sorted().foldIndexed(true) { index, acc, periode ->
    if (index == 0) {
        acc
    } else {
        val forrigePeriode = this[index - 1]
        when {
            forrigePeriode påfølgesAv periode -> acc
            else -> false
        }
    }
}

fun <T> List<Periode<T>>.harOverlappende(): Boolean where T : Comparable<T>, T : Temporal = this
    .sorted()
    .zipWithNext { a, b ->
        a overlapper b
    }.any { it }
