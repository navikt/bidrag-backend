package no.nav.bidrag.automatiskjobb.persistence.repository

import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregning
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.ValiderBeregningStatus
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface ValiderBeregningRepository : JpaRepository<ValiderBeregning, Int> {
    fun findByVedtaksid(vedtaksid: Int): ValiderBeregning?

    fun existsByVedtaksid(vedtaksid: Int): Boolean

    fun countByStatus(status: ValiderBeregningStatus): Long

    fun findAllByStatusOrderByVedtaksidAsc(status: ValiderBeregningStatus): List<ValiderBeregning>

    @Query("select coalesce(max(s.vedtaksid), 0) from valider_beregning s")
    fun finnHøyesteVedtaksid(): Int
}
