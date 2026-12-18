package no.nav.bidrag.automatiskjobb.service

import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregning
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningAvvikData
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.ValiderBeregningStatus
import no.nav.bidrag.automatiskjobb.persistence.repository.ValiderBeregningRepository
import no.nav.bidrag.domene.enums.vedtak.Engangsbeløptype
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
        enhetsnummer: String? = null,
        stønadstype: Stønadstype? = null,
        engangsbeløpstype: Engangsbeløptype? = null,
        evnesprekkIMinstEnPeriodeOpprinnelig: Boolean? = null,
        evnesprekkIMinstEnPeriodeNyBeregning: Boolean? = null,
        avvikListe: List<ValiderBeregningAvvikData>,
    ): ValiderBeregning {
        val nå = Timestamp(System.currentTimeMillis())
        val status = if (avvikListe.isEmpty()) ValiderBeregningStatus.OK else ValiderBeregningStatus.AVVIK
        val eksisterende = validerBeregningRepository.findByVedtaksid(vedtaksid)

        return if (eksisterende != null) {
            eksisterende.saksnummer = saksnummer
            eksisterende.enhetsnummer = enhetsnummer
            eksisterende.stønadstype = stønadstype ?: eksisterende.stønadstype
            eksisterende.engangsbeløpstype = engangsbeløpstype ?: eksisterende.engangsbeløpstype
            eksisterende.status = status
            eksisterende.evnesprekkIMinstEnPeriodeOpprinnelig = evnesprekkIMinstEnPeriodeOpprinnelig
            eksisterende.evnesprekkIMinstEnPeriodeNyBeregning = evnesprekkIMinstEnPeriodeNyBeregning
            eksisterende.avvik = avvikListe
            eksisterende.feilmelding = null
            eksisterende.oppdatertTidspunkt = nå
            validerBeregningRepository.save(eksisterende)
        } else {
            validerBeregningRepository.save(
                ValiderBeregning(
                    vedtaksid = vedtaksid,
                    saksnummer = saksnummer,
                    enhetsnummer = enhetsnummer,
                    stønadstype = stønadstype,
                    engangsbeløpstype = engangsbeløpstype,
                    status = status,
                    evnesprekkIMinstEnPeriodeOpprinnelig = evnesprekkIMinstEnPeriodeOpprinnelig,
                    evnesprekkIMinstEnPeriodeNyBeregning = evnesprekkIMinstEnPeriodeNyBeregning,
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
        enhetsnummer: String? = null,
        stønadstype: Stønadstype? = null,
        engangsbeløpstype: Engangsbeløptype? = null,
    ): ValiderBeregning {
        val nå = Timestamp(System.currentTimeMillis())
        val eksisterende = validerBeregningRepository.findByVedtaksid(vedtaksid)
        return if (eksisterende != null) {
            eksisterende.saksnummer = saksnummer ?: eksisterende.saksnummer
            eksisterende.enhetsnummer = enhetsnummer ?: eksisterende.enhetsnummer
            eksisterende.stønadstype = stønadstype ?: eksisterende.stønadstype
            eksisterende.engangsbeløpstype = engangsbeløpstype ?: eksisterende.engangsbeløpstype
            eksisterende.status = ValiderBeregningStatus.FEILET
            eksisterende.evnesprekkIMinstEnPeriodeOpprinnelig = null
            eksisterende.evnesprekkIMinstEnPeriodeNyBeregning = null
            eksisterende.avvik = emptyList()
            eksisterende.feilmelding = feilmelding.take(1000)
            eksisterende.oppdatertTidspunkt = nå
            validerBeregningRepository.save(eksisterende)
        } else {
            validerBeregningRepository.save(
                ValiderBeregning(
                    vedtaksid = vedtaksid,
                    saksnummer = saksnummer,
                    enhetsnummer = enhetsnummer,
                    stønadstype = stønadstype,
                    engangsbeløpstype = engangsbeløpstype,
                    status = ValiderBeregningStatus.FEILET,
                    feilmelding = feilmelding.take(1000),
                    opprettetTidspunkt = nå,
                    oppdatertTidspunkt = nå,
                ),
            )
        }
    }
}
