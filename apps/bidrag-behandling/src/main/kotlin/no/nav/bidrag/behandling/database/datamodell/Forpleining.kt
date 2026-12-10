package no.nav.bidrag.behandling.database.datamodell

import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import no.nav.bidrag.domene.tid.FomTomDatoperiodisertInklusiv
import java.math.BigDecimal
import java.time.LocalDate

@Entity
class Forpleining(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    open var id: Long? = null,
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "underholdskostnad_id", nullable = false)
    open var underholdskostnad: Underholdskostnad,
    override var fom: LocalDate,
    override var tom: LocalDate? = null,
    open var beløp: BigDecimal,
) : FomTomDatoperiodisertInklusiv {
    override fun toString(): String = "Forpleining(id=$id, underholdskostnad=${underholdskostnad.id}, fom=$fom, tom=$tom, beløp=$beløp)"
}
