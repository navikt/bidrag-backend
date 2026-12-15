package no.nav.bidrag.automatiskjobb.persistence.entity

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.LøpendeBidragSjekkStatus
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.proxy.HibernateProxy
import org.hibernate.type.SqlTypes
import java.math.BigDecimal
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
    @Column(name = "antall_avvik", nullable = false)
    var antallAvvik: Int = 0,
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    var status: LøpendeBidragSjekkStatus,
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "avvik", columnDefinition = "jsonb", nullable = false)
    var avvik: List<LøpendeBidragAvvikData> = emptyList(),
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

@JsonIgnoreProperties(ignoreUnknown = true)
data class LøpendeBidragAvvikData(
    val periode: ÅrMånedsperiode,
    val saksnummer: String,
    val barnIdent: String? = null,
    val stønadstype: Stønadstype? = null,
    val vedtaksidLøpendeBidrag: Int? = null,
    val løpendeBidrag: BigDecimal? = null,
    val samværsklasseGammel: Samværsklasse? = null,
    val samværsklasseNy: Samværsklasse? = null,
    val beregnetTotalbidragGammel: BigDecimal? = null,
    val beregnetTotalbidragNy: BigDecimal? = null,
    val beregnetTotalbidragDiff: BigDecimal? = null,
    val evnesprekkGammel: Boolean? = null,
    val evnesprekkNy: Boolean? = null,
    val beregnetBeløpGammel: BigDecimal? = null,
    val beregnetBeløpNy: BigDecimal? = null,
    val beregnetBeløpDiff: BigDecimal? = null,
    val beregningFeilmelding: String? = null,
)
