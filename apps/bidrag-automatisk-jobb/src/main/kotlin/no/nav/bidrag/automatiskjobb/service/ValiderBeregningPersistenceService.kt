package no.nav.bidrag.automatiskjobb.service

import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregning
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningAvvikData
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.ValiderBeregningStatus
import no.nav.bidrag.automatiskjobb.persistence.repository.ValiderBeregningRepository
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.sql.Timestamp

@Service
class ValiderBeregningPersistenceService(
    private val validerBeregningRepository: ValiderBeregningRepository,
) {
    @Transactional(readOnly = true)
    fun erValidert(vedtaksid: Int): Boolean = validerBeregningRepository.existsByVedtaksid(vedtaksid)

    @Transactional
    fun lagreResultat(
        vedtaksid: Int,
        saksnummer: String?,
        stønadstype: Stønadstype? = null,
        avvikListe: List<ValiderBeregningAvvikData>,
    ): ValiderBeregning {
        val nå = Timestamp(System.currentTimeMillis())
        val status = if (avvikListe.isEmpty()) ValiderBeregningStatus.OK else ValiderBeregningStatus.AVVIK
        val eksisterende = validerBeregningRepository.findByVedtaksid(vedtaksid)

        return if (eksisterende != null) {
            eksisterende.saksnummer = saksnummer
            eksisterende.stønadstype = stønadstype ?: eksisterende.stønadstype
            eksisterende.status = status
            eksisterende.avvik = avvikListe
            eksisterende.feilmelding = null
            eksisterende.oppdatertTidspunkt = nå
            validerBeregningRepository.save(eksisterende)
        } else {
            validerBeregningRepository.save(
                ValiderBeregning(
                    vedtaksid = vedtaksid,
                    saksnummer = saksnummer,
                    stønadstype = stønadstype,
                    status = status,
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
        stønadstype: Stønadstype? = null,
    ): ValiderBeregning {
        val nå = Timestamp(System.currentTimeMillis())
        val eksisterende = validerBeregningRepository.findByVedtaksid(vedtaksid)
        return if (eksisterende != null) {
            eksisterende.saksnummer = saksnummer ?: eksisterende.saksnummer
            eksisterende.stønadstype = stønadstype ?: eksisterende.stønadstype
            eksisterende.status = ValiderBeregningStatus.FEILET
            eksisterende.feilmelding = feilmelding.take(1000)
            eksisterende.oppdatertTidspunkt = nå
            validerBeregningRepository.save(eksisterende)
        } else {
            validerBeregningRepository.save(
                ValiderBeregning(
                    vedtaksid = vedtaksid,
                    saksnummer = saksnummer,
                    stønadstype = stønadstype,
                    status = ValiderBeregningStatus.FEILET,
                    feilmelding = feilmelding.take(1000),
                    opprettetTidspunkt = nå,
                    oppdatertTidspunkt = nå,
                ),
            )
        }
    }
}
