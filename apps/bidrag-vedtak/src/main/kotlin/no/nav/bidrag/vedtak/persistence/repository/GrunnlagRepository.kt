package no.nav.bidrag.vedtak.persistence.repository

import no.nav.bidrag.vedtak.persistence.entity.Grunnlag
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface GrunnlagRepository : JpaRepository<Grunnlag, Int> {

    @Query(
        "select gr from Grunnlag gr where gr.vedtak.id = :vedtaksid order by gr.id",
    )
    fun hentAlleGrunnlagForVedtak(vedtaksid: Int): List<Grunnlag>

    @Query(
        "select gr.vedtak.id from Grunnlag gr where gr.vedtak.id in :vedtaksidListe group by gr.vedtak.id having count(gr) > 1",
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

    @Modifying
    @Query(
        "delete from Grunnlag gr where gr.vedtak.id = :vedtaksid",
    )
    fun slettAlleGrunnlagForVedtak(@Param("vedtaksid") vedtaksid: Int): Int
}
