package no.nav.bidrag.automatiskjobb.service

import no.nav.bidrag.automatiskjobb.persistence.entity.LøpendeBidragAvvikData
import no.nav.bidrag.automatiskjobb.persistence.entity.LøpendeBidragSjekk
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.LøpendeBidragSjekkStatus
import no.nav.bidrag.automatiskjobb.persistence.repository.LøpendeBidragSjekkRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.sql.Timestamp

@Service
class LøpendeBidragSjekkPersistenceService(
    private val sjekkRepository: LøpendeBidragSjekkRepository,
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

        return if (eksisterende != null) {
            eksisterende.saksnummer = saksnummer
            eksisterende.status = status
            eksisterende.antallAvvik = avvikListe.size
            eksisterende.avvik = avvikListe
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
                    avvik = avvikListe,
                    opprettetTidspunkt = nå,
                    oppdatertTidspunkt = nå,
                ),
            )
        }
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
