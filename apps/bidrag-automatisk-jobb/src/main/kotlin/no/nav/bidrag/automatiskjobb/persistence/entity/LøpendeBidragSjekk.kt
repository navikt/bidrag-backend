package no.nav.bidrag.automatiskjobb.persistence.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.LøpendeBidragSjekkStatus
import org.hibernate.proxy.HibernateProxy
import java.sql.Timestamp

@Entity(name = "lopende_bidrag_sjekk")
data class LøpendeBidragSjekk(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    override var id: Int? = null,
    @Column(name = "vedtaksid", nullable = false, unique = true)
    var vedtaksid: Int,
    @Column(name = "saksnummer")
    var saksnummer: String? = null,
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    var status: LøpendeBidragSjekkStatus,
    @Column(name = "antall_avvik", nullable = false)
    var antallAvvik: Int = 0,
    @Column(name = "feilmelding")
    var feilmelding: String? = null,
    @Column(name = "opprettet_tidspunkt", nullable = false, updatable = false)
    var opprettetTidspunkt: Timestamp = Timestamp(System.currentTimeMillis()),
    @Column(name = "oppdatert_tidspunkt", nullable = false)
    var oppdatertTidspunkt: Timestamp = Timestamp(System.currentTimeMillis()),
) : EntityObject {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null) return false
        val oEffectiveClass =
            if (other is HibernateProxy) other.hibernateLazyInitializer.persistentClass else other.javaClass
        val thisEffectiveClass = this.javaClass
        if (thisEffectiveClass != oEffectiveClass) return false
        other as LøpendeBidragSjekk
        return id != null && id == other.id
    }

    override fun hashCode(): Int = javaClass.hashCode()
}
