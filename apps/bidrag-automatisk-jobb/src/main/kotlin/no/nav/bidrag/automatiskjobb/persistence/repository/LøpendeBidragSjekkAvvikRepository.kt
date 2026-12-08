package no.nav.bidrag.automatiskjobb.persistence.repository

import no.nav.bidrag.automatiskjobb.persistence.entity.LøpendeBidragSjekkAvvik
import org.springframework.data.jpa.repository.JpaRepository

interface LøpendeBidragSjekkAvvikRepository : JpaRepository<LøpendeBidragSjekkAvvik, Int> {
    fun deleteAllBySjekkId(sjekkId: Int)

    fun findAllByOrderByVedtaksidAscPeriodeFomAsc(): List<LøpendeBidragSjekkAvvik>
}
