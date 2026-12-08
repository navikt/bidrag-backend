package no.nav.bidrag.automatiskjobb.persistence.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import org.hibernate.proxy.HibernateProxy
import java.math.BigDecimal
import java.sql.Timestamp

@Entity(name = "lopende_bidrag_sjekk_avvik")
data class LøpendeBidragSjekkAvvik(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    override var id: Int? = null,
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sjekk_id", nullable = false)
    var sjekk: LøpendeBidragSjekk,
    @Column(name = "vedtaksid", nullable = false)
    var vedtaksid: Int,
    @Column(name = "saksnummer", nullable = false)
    var saksnummer: String,
    @Column(name = "lopende_saksnummer", nullable = false)
    var løpendeSaksnummer: String,
    @Column(name = "lopende_vedtaksid")
    var løpendeVedtaksid: Int? = null,
    @Column(name = "periode_fom", nullable = false)
    var periodeFom: String,
    @Column(name = "periode_tom")
    var periodeTom: String? = null,
    @Column(name = "samvaersklasse_gammel")
    var samværsklasseGammel: String? = null,
    @Column(name = "samvaersklasse_ny")
    var samværsklasseNy: String? = null,
    @Column(name = "valutakode")
    var valutakode: String? = null,
    @Column(name = "lopende_belop_gammel")
    var løpendeBeløpGammel: BigDecimal? = null,
    @Column(name = "lopende_belop_ny")
    var løpendeBeløpNy: BigDecimal? = null,
    @Column(name = "samvaersfradrag_gammel_nok")
    var samværsfradragGammelNok: BigDecimal? = null,
    @Column(name = "samvaersfradrag_ny_nok")
    var samværsfradragNyNok: BigDecimal? = null,
    @Column(name = "total_u_gammel_nok")
    var totalUGammelNok: BigDecimal? = null,
    @Column(name = "total_u_ny_nok")
    var totalUNyNok: BigDecimal? = null,
    @Column(name = "total_u_diff_nok")
    var totalUDiffNok: BigDecimal? = null,
    @Column(name = "opprettet_tidspunkt", nullable = false, updatable = false)
    var opprettetTidspunkt: Timestamp = Timestamp(System.currentTimeMillis()),
) : EntityObject {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null) return false
        val oEffectiveClass =
            if (other is HibernateProxy) other.hibernateLazyInitializer.persistentClass else other.javaClass
        val thisEffectiveClass = this.javaClass
        if (thisEffectiveClass != oEffectiveClass) return false
        other as LøpendeBidragSjekkAvvik
        return id != null && id == other.id
    }

    override fun hashCode(): Int = javaClass.hashCode()
}
