package no.nav.bidrag.behandling.service

import io.micrometer.core.instrument.MeterRegistry
import no.nav.bidrag.behandling.consumer.BidragSakConsumer
import no.nav.bidrag.behandling.database.repository.BehandlingRepository
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException

private const val METRIKK = "bidrag.behandling.enhetsbytte"

@Service
class FlyttBehandlingerVedEnhetsbytteService(
    private val sakConsumer: BidragSakConsumer,
    private val flytting: FlyttBehandlingerTransaksjon,
) {
    fun flytt(request: FlyttBehandlingerVedEnhetsbytteRequest) {
        val eierfogd = sakConsumer.hentSakUtenCache(request.saksnummer).eierfogd.verdi
        if (eierfogd != request.tilEnhet) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "Målenheten er ikke sakens eierfogd")
        }
        flytting.flytt(request)
    }
}

@Service
class FlyttBehandlingerTransaksjon(
    private val behandlingRepository: BehandlingRepository,
    private val behandlingService: BehandlingService,
    private val meterRegistry: MeterRegistry,
) {
    @Transactional
    fun flytt(request: FlyttBehandlingerVedEnhetsbytteRequest) {
        val egne = behandlingRepository.finnÅpneBehandlingerForEnhetsbytte(request.saksnummer, request.fraEnheter)
        val ffIder = behandlingRepository.finnÅpneBehandlingerMedFFRolleForSak(request.saksnummer)
        val behandlinger = (egne + behandlingRepository.findAllById(ffIder)).distinctBy { it.id }
        var antallBehandlinger = 0
        var antallRoller = 0
        behandlinger.forEach { behandling ->
            var endret = false
            var behandlingEndret = false
            if (behandling.saksnummer == request.saksnummer) {
                if (behandling.behandlerEnhet in request.fraEnheter) {
                    behandling.behandlerEnhet = request.tilEnhet
                    behandlingEndret = true
                }
                val ff = behandling.forholdsmessigFordeling
                if (ff?.overførtTilEnhet in request.fraEnheter) {
                    behandling.forholdsmessigFordeling = ff?.copy(overførtTilEnhet = request.tilEnhet)
                    behandlingEndret = true
                }
            }
            if (behandlingEndret) {
                antallBehandlinger++
                endret = true
            }
            behandling.roller.forEach { rolle ->
                val ff = rolle.forholdsmessigFordeling
                if (!rolle.deleted && ff?.tilhørerSak == request.saksnummer && ff.behandlerenhet in request.fraEnheter) {
                    rolle.forholdsmessigFordeling = ff.copy(behandlerenhet = request.tilEnhet)
                    antallRoller++
                    endret = true
                }
            }
            if (endret) {
                behandlingService.lagreBehandling(behandling, forceSave = true)
            }
        }
        meterRegistry.counter(METRIKK, "resultat", "behandling_flyttet").increment(antallBehandlinger.toDouble())
        meterRegistry.counter(METRIKK, "resultat", "ff_rolle_flyttet").increment(antallRoller.toDouble())
    }
}
