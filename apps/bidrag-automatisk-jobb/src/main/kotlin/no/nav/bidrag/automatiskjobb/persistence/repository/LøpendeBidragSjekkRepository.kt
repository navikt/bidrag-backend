package no.nav.bidrag.automatiskjobb.persistence.repository

import no.nav.bidrag.automatiskjobb.persistence.entity.LøpendeBidragSjekk
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.LøpendeBidragSjekkStatus
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface LøpendeBidragSjekkRepository : JpaRepository<LøpendeBidragSjekk, Int> {
    fun findByVedtaksid(vedtaksid: Int): LøpendeBidragSjekk?

    fun existsByVedtaksid(vedtaksid: Int): Boolean

    fun countByStatus(status: LøpendeBidragSjekkStatus): Long

    @Query("select coalesce(max(s.vedtaksid), 0) from lopende_bidrag_sjekk s")
    fun finnHøyesteVedtaksid(): Int
}
