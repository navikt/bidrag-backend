package no.nav.bidrag.vedtak.persistence.repository

import no.nav.bidrag.vedtak.persistence.entity.Grunnlag
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface GrunnlagRepository : JpaRepository<Grunnlag, Int> {

    @Query(
        "select gr from Grunnlag gr where gr.vedtak.id = :vedtaksid order by gr.id",
    )
    fun hentAlleGrunnlagForVedtak(vedtaksid: Int): List<Grunnlag>

    @Query(
        "select gr.vedtak.id from Grunnlag gr where gr.vedtak.id in :vedtaksidListe group by gr.vedtak.id having count(gr) > 0",
    )
    fun hentVedtaksiderMedMerEnnEttGrunnlag(@Param("vedtaksidListe") vedtaksidListe: List<Int>): List<Int>

    @Query(
        """
        select distinct gr.vedtak.id
        from Grunnlag gr
        where gr.type = :grunnlagstype
          and gr.vedtak.vedtakstidspunkt is not null
          and gr.vedtak.id > :fraVedtaksid
        order by gr.vedtak.id asc
        """,
    )
    fun hentVedtaksiderMedGrunnlagstype(
        @Param("grunnlagstype") grunnlagstype: String,
        @Param("fraVedtaksid") fraVedtaksid: Int,
        pageable: Pageable,
    ): List<Int>

    @Query(
        value = """
        select distinct vedtaksid
        from (
            select sum_2a.vedtaksid
            from grunnlag sum_2a
            join vedtak v on v.vedtaksid = sum_2a.vedtaksid
            join grunnlag lopende_delberegning
              on lopende_delberegning.vedtaksid = sum_2a.vedtaksid
             and lopende_delberegning.referanse = any(sum_2a.grunnlagsreferanse_liste)
            join grunnlag lopende_periode
              on lopende_periode.vedtaksid = sum_2a.vedtaksid
             and lopende_periode.referanse = any(lopende_delberegning.grunnlagsreferanse_liste)
            where v.vedtakstidspunkt is not null
              and (cast(:fraVedtakstidspunkt as timestamp) is null or v.vedtakstidspunkt >= cast(:fraVedtakstidspunkt as timestamp))
              and sum_2a.vedtaksid > :fraVedtaksid
              and sum_2a.vedtaksid <= :tilVedtaksid
              and sum_2a.type = 'DELBEREGNING_SUM_BIDRAG_TIL_FORDELING'
              and right(sum_2a.referanse, 3) = '_2A'
              and lopende_delberegning.type = 'DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG'
              and right(lopende_delberegning.referanse, 3) = '_2A'
              and lopende_periode.type = 'LØPENDE_BIDRAG_PERIODE'
              and right(lopende_periode.referanse, 3) = '_2A'
            union
            select lopende.vedtaksid
            from grunnlag lopende
            join vedtak v on v.vedtaksid = lopende.vedtaksid
            join engangsbeløp e on e.vedtaksid = lopende.vedtaksid
            where v.vedtakstidspunkt is not null
              and (cast(:fraVedtakstidspunkt as timestamp) is null or v.vedtakstidspunkt >= cast(:fraVedtakstidspunkt as timestamp))
              and lopende.vedtaksid > :fraVedtaksid
              and lopende.vedtaksid <= :tilVedtaksid
              and lopende.type = 'LØPENDE_BIDRAG'
              and e.type in ('SÆRBIDRAG', 'SÆRTILSKUDD', 'SAERTILSKUDD')
        ) resultat
        order by vedtaksid asc
        """,
        nativeQuery = true,
    )
    fun hentVedtaksiderMedLøpendeBidragIEvnesprekk(
        @Param("fraVedtaksid") fraVedtaksid: Int,
        @Param("fraVedtakstidspunkt") fraVedtakstidspunkt: LocalDateTime?,
        @Param("tilVedtaksid") tilVedtaksid: Int,
    ): List<Int>

    @Query(
        value = """
        select max(vedtaksid)
        from (
            select vedtaksid
            from vedtak
            where vedtaksid > :fraVedtaksid
              and (cast(:fraVedtakstidspunkt as timestamp) is null or vedtakstidspunkt >= cast(:fraVedtakstidspunkt as timestamp))
            order by vedtaksid asc
            limit :scanSize
        ) vedtaksvindu
        """,
        nativeQuery = true,
    )
    fun finnSistSkannetVedtaksid(
        @Param("fraVedtaksid") fraVedtaksid: Int,
        @Param("fraVedtakstidspunkt") fraVedtakstidspunkt: LocalDateTime?,
        @Param("scanSize") scanSize: Int,
    ): Int?

    @Query(
        """
        select min(v.id)
        from Vedtak v
        where v.vedtakstidspunkt >= :fraVedtakstidspunkt
        """,
    )
    fun finnFørsteVedtaksidFraVedtakstidspunkt(
        @Param("fraVedtakstidspunkt") fraVedtakstidspunkt: LocalDateTime,
    ): Int?

    @Modifying
    @Query(
        "delete from Grunnlag gr where gr.vedtak.id = :vedtaksid",
    )
    fun slettAlleGrunnlagForVedtak(@Param("vedtaksid") vedtaksid: Int): Int
}
