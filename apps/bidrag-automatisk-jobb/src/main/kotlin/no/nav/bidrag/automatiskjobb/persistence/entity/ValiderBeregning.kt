package no.nav.bidrag.automatiskjobb.persistence.entity

import com.fasterxml.jackson.annotation.JsonAlias
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.databind.DeserializationContext
import com.fasterxml.jackson.databind.JsonDeserializer
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.annotation.JsonDeserialize
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.ValiderBeregningStatus
import no.nav.bidrag.domene.enums.beregning.Resultatkode
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.vedtak.Engangsbeløptype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.proxy.HibernateProxy
import org.hibernate.type.SqlTypes
import java.math.BigDecimal
import java.sql.Timestamp

@Entity(name = "valider_beregning")
data class ValiderBeregning(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    override var id: Int? = null,
    @Column(name = "vedtaksid", nullable = false, unique = true)
    var vedtaksid: Int,
    @Column(name = "saksnummer")
    var saksnummer: Set<String>? = null,
    @Column(name = "enhetsnummer")
    var enhetsnummer: String? = null,
    @Enumerated(EnumType.STRING)
    @Column(name = "stonadstype")
    var stønadstype: Stønadstype? = null,
    @Enumerated(EnumType.STRING)
    @Column(name = "engangsbelopstype")
    var engangsbeløpstype: Engangsbeløptype? = null,
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    var status: ValiderBeregningStatus,
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "avvik", columnDefinition = "jsonb", nullable = false)
    var avvik: List<ValiderBeregningAvvikData> = emptyList(),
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
        other as ValiderBeregning
        return id != null && id == other.id
    }

    override fun hashCode(): Int = javaClass.hashCode()
}

@JsonIgnoreProperties(ignoreUnknown = true)
data class ValiderBeregningResultatData(
    val løpendeBidragAndreBarn: List<LøpendeBidragAndreBarnData> = emptyList(),
    val sumBeregnetTotalbidrag: BigDecimal? = null,
    val bpEvne: BigDecimal? = null,
    val evnesprekk: Boolean? = null,
    val beregnetBeløp: BigDecimal? = null,
    @JsonDeserialize(using = ValiderSærbidragBeregningDataDeserializer::class)
    val særbidragBeregning: ValiderSærbidragBeregningData? = null,
    val manglerVurderingAvRimeligÅInnvilge: Boolean? = null,
)

class ValiderSærbidragBeregningDataDeserializer : JsonDeserializer<ValiderSærbidragBeregningData>() {
    override fun deserialize(
        parser: JsonParser,
        context: DeserializationContext,
    ): ValiderSærbidragBeregningData? {
        val node = parser.codec.readTree<JsonNode>(parser)
        val resultat = if (node.isArray) node.firstOrNull() else node
        return if (resultat == null || resultat.isNull) {
            null
        } else {
            context.readTreeAsValue(resultat, ValiderSærbidragBeregningData::class.java)
        }
    }
}

@JsonIgnoreProperties(ignoreUnknown = true)
data class ValiderSærbidragBeregningData(
    val periode: ÅrMånedsperiode,
    val beløp: BigDecimal?,
    val resultatkode: Resultatkode,
    val manglerVurderingAvRimeligÅInnvilge: Boolean? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class ValiderBeregningAvvikData(
    val periode: ÅrMånedsperiode,
    val saksnummer: String,
    val erRevurderingsbarn: Boolean = false,
    val barnIdent: String? = null,
    val stønadstype: Stønadstype? = null,
    val engangsbeløpstype: Engangsbeløptype? = null,
    @JsonAlias("resultatVedtak")
    val gjeldendeVedtak: ValiderBeregningResultatData = ValiderBeregningResultatData(),
    @JsonAlias("resultatNyBeregning")
    val nyBeregning: ValiderBeregningResultatData = ValiderBeregningResultatData(),
    val sumBeregnetTotalbidragDiff: BigDecimal? = null,
    val beregnetBeløpDiff: BigDecimal? = null,
    val beregningFeilmelding: String? = null,
    val manglerVurderingAvRimeligÅInnvilge: Boolean? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class LøpendeBidragAndreBarnData(
    val saksnummer: String,
    val barnIdent: String? = null,
    val stønadstype: Stønadstype? = null,
    val vedtaksid: Int? = null,
    val løpendeBidrag: BigDecimal? = null,
    val samværsklasse: Samværsklasse? = null,
    val samværsfradrag: BigDecimal? = null,
    val reduksjonUnderholdskostnad: BigDecimal? = null,
    val sum: BigDecimal? = null,
)
