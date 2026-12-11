package no.nav.bidrag.grunnlag.persistence.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.PrePersist
import jakarta.persistence.PreUpdate
import jakarta.persistence.Table
import jakarta.persistence.Transient
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.transport.grunnlag.ValutakursgrunnlagDto
import no.nav.bidrag.transport.grunnlag.ValutakursgrunnlagKilde
import no.nav.bidrag.transport.grunnlag.ValutakursgrunnlagStatus
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import kotlin.reflect.full.memberProperties

@Entity
@Table(name = "valutakursgrunnlag")
data class Valutakursgrunnlag(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "valutakursgrunnlag_id")
    val valutakursgrunnlagId: Int = 0,

    @Column(nullable = false, name = "bruk_fra")
    val brukFra: LocalDateTime = LocalDateTime.now(),

    @Column(name = "bruk_til")
    var brukTil: LocalDateTime? = null,

    @Column(nullable = false, name = "hentet_tidspunkt")
    val hentetTidspunkt: LocalDateTime = LocalDateTime.now(),

    @Column(nullable = true, name = "kurs", precision = 38, scale = 16)
    val kurs: BigDecimal? = null,

    @Column(nullable = true, name = "multiplikator")
    val multiplikator: Int? = null,

    @Column(nullable = false, name = "basisvaluta")
    @Enumerated(value = EnumType.STRING)
    val basisvaluta: Valutakode,

    @Column(nullable = false, name = "kvoteringsvaluta")
    @Enumerated(value = EnumType.STRING)
    val kvoteringsvaluta: Valutakode = Valutakode.NOK,

    @Column(nullable = false, name = "feilet_henting")
    val feiletHenting: Boolean = false,

    @Column(name = "kilde", length = 20)
    @Enumerated(EnumType.STRING)
    val kilde: ValutakursgrunnlagKilde? = null,

    @Column(name = "observasjonsdato")
    val observasjonsdato: LocalDate? = null,
) {
    @get:Transient
    val aktiv: Boolean
        get() {
            val nå = LocalDateTime.now()
            val til = brukTil
            return !nå.isBefore(brukFra) && (til == null || nå.isBefore(til))
        }

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, name = "status", length = 10)
    var status: ValutakursgrunnlagStatus = if (feiletHenting) ValutakursgrunnlagStatus.FEILET else ValutakursgrunnlagStatus.HENTET

    @Column(name = "oppdatert_tidspunkt", nullable = false)
    var oppdatertTidspunkt: LocalDateTime = LocalDateTime.now()

    @PrePersist
    fun validerPeriode() {
        val til = brukTil
        require(
            (brukFra.month == Month.JANUARY || brukFra.month == Month.JULY) &&
                brukFra.dayOfMonth == 1 &&
                brukFra.toLocalTime() == LocalTime.MIDNIGHT &&
                (
                    til == null ||
                        (
                            til.isAfter(brukFra) &&
                                (til.month == Month.JANUARY || til.month == Month.JULY) &&
                                til.dayOfMonth == 1 && til.toLocalTime() == LocalTime.MIDNIGHT
                            )
                    ),
        ) { "Valutakursgrunnlag må avgrenses av kalenderhalvår" }
    }

    @PreUpdate
    fun oppdaterTidspunkt() {
        validerPeriode()
        oppdatertTidspunkt = LocalDateTime.now()
    }
}

fun ValutakursgrunnlagDto.toValutakursgrunnlagEntity() = with(::Valutakursgrunnlag) {
    val propertiesByName = ValutakursgrunnlagDto::class.memberProperties.associateBy { it.name }
    callBy(
        parameters.mapNotNull { parameter ->
            val name = parameter.name ?: return@mapNotNull null
            propertiesByName[name]?.let { parameter to it.get(this@toValutakursgrunnlagEntity) }
        }.toMap(),
    ).also { it.status = status }
}

fun Valutakursgrunnlag.toValutakursgrunnlagBo() = with(::ValutakursgrunnlagDto) {
    val propertiesByName = Valutakursgrunnlag::class.memberProperties.associateBy { it.name }
    callBy(
        parameters.mapNotNull { parameter ->
            val name = parameter.name ?: return@mapNotNull null
            propertiesByName[name]?.let { parameter to it.get(this@toValutakursgrunnlagBo) }
        }.toMap(),
    )
}
