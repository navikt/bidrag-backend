package no.nav.bidrag.automatiskjobb.service

import no.nav.bidrag.automatiskjobb.persistence.entity.LøpendeBidragSjekk
import no.nav.bidrag.automatiskjobb.persistence.entity.LøpendeBidragSjekkAvvik
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.LøpendeBidragSjekkStatus
import no.nav.bidrag.automatiskjobb.persistence.repository.LøpendeBidragSjekkAvvikRepository
import no.nav.bidrag.automatiskjobb.persistence.repository.LøpendeBidragSjekkRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.sql.Timestamp

data class LøpendeBidragAvvikData(
    val vedtaksid: Int,
    val saksnummer: String,
    val løpendeSaksnummer: String,
    val løpendeVedtaksid: Int?,
    val periodeFom: String,
    val periodeTom: String?,
    val samværsklasseGammel: String?,
    val samværsklasseNy: String?,
    val valutakode: String?,
    val løpendeBeløpGammel: BigDecimal?,
    val løpendeBeløpNy: BigDecimal?,
    val samværsfradragGammelNok: BigDecimal?,
    val samværsfradragNyNok: BigDecimal?,
    val totalUGammelNok: BigDecimal?,
    val totalUNyNok: BigDecimal?,
    val totalUDiffNok: BigDecimal?,
)

@Service
class LøpendeBidragSjekkPersistenceService(
    private val sjekkRepository: LøpendeBidragSjekkRepository,
    private val avvikRepository: LøpendeBidragSjekkAvvikRepository,
) {
    @Transactional(readOnly = true)
    fun erSjekket(vedtaksid: Int): Boolean = sjekkRepository.existsByVedtaksid(vedtaksid)

    @Transactional
    fun lagreResultat(
        vedtaksid: Int,
        saksnummer: String?,
        avvikListe: List<LøpendeBidragAvvikData>,
    ): LøpendeBidragSjekk {
        val nå = Timestamp(System.currentTimeMillis())
        val status = if (avvikListe.isEmpty()) LøpendeBidragSjekkStatus.OK else LøpendeBidragSjekkStatus.AVVIK
        val eksisterende = sjekkRepository.findByVedtaksid(vedtaksid)

        val sjekk = if (eksisterende != null) {
            eksisterende.id?.let { avvikRepository.deleteAllBySjekkId(it) }
            eksisterende.saksnummer = saksnummer
            eksisterende.status = status
            eksisterende.antallAvvik = avvikListe.size
            eksisterende.feilmelding = null
            eksisterende.oppdatertTidspunkt = nå
            sjekkRepository.save(eksisterende)
        } else {
            sjekkRepository.save(
                LøpendeBidragSjekk(
                    vedtaksid = vedtaksid,
                    saksnummer = saksnummer,
                    status = status,
                    antallAvvik = avvikListe.size,
                    opprettetTidspunkt = nå,
                    oppdatertTidspunkt = nå,
                ),
            )
        }

        if (avvikListe.isNotEmpty()) {
            avvikRepository.saveAll(
                avvikListe.map { avvik ->
                    LøpendeBidragSjekkAvvik(
                        sjekk = sjekk,
                        vedtaksid = avvik.vedtaksid,
                        saksnummer = avvik.saksnummer,
                        løpendeSaksnummer = avvik.løpendeSaksnummer,
                        løpendeVedtaksid = avvik.løpendeVedtaksid,
                        periodeFom = avvik.periodeFom,
                        periodeTom = avvik.periodeTom,
                        samværsklasseGammel = avvik.samværsklasseGammel,
                        samværsklasseNy = avvik.samværsklasseNy,
                        valutakode = avvik.valutakode,
                        løpendeBeløpGammel = avvik.løpendeBeløpGammel,
                        løpendeBeløpNy = avvik.løpendeBeløpNy,
                        samværsfradragGammelNok = avvik.samværsfradragGammelNok,
                        samværsfradragNyNok = avvik.samværsfradragNyNok,
                        totalUGammelNok = avvik.totalUGammelNok,
                        totalUNyNok = avvik.totalUNyNok,
                        totalUDiffNok = avvik.totalUDiffNok,
                        opprettetTidspunkt = nå,
                    )
                },
            )
        }

        return sjekk
    }

    @Transactional
    fun lagreFeil(
        vedtaksid: Int,
        saksnummer: String?,
        feilmelding: String,
    ): LøpendeBidragSjekk {
        val nå = Timestamp(System.currentTimeMillis())
        val eksisterende = sjekkRepository.findByVedtaksid(vedtaksid)
        return if (eksisterende != null) {
            eksisterende.saksnummer = saksnummer ?: eksisterende.saksnummer
            eksisterende.status = LøpendeBidragSjekkStatus.FEILET
            eksisterende.feilmelding = feilmelding.take(1000)
            eksisterende.oppdatertTidspunkt = nå
            sjekkRepository.save(eksisterende)
        } else {
            sjekkRepository.save(
                LøpendeBidragSjekk(
                    vedtaksid = vedtaksid,
                    saksnummer = saksnummer,
                    status = LøpendeBidragSjekkStatus.FEILET,
                    antallAvvik = 0,
                    feilmelding = feilmelding.take(1000),
                    opprettetTidspunkt = nå,
                    oppdatertTidspunkt = nå,
                ),
            )
        }
    }
}
