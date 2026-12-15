package no.nav.bidrag.behandling.service

import io.micrometer.core.instrument.MeterRegistry
import no.nav.bidrag.behandling.consumer.BidragSakConsumer
import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.database.datamodell.Rolle
import no.nav.bidrag.behandling.database.repository.BehandlingRepository
import no.nav.bidrag.domene.enums.behandling.Behandlingstatus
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
        val behandlinger = låsOgLastBehandlinger(request.saksnummer)
        var antallBehandlinger = 0
        var antallRoller = 0
        behandlinger.filter { !it.deleted && it.vedtakDetaljer == null }.forEach { behandling ->
            val behandlingEndret = flyttBehandlingensEnheter(behandling, request)
            val flyttedeRoller = behandling.roller.count { flyttFFRollensEnhet(it, request) }
            val rollerMedFlyttedeSøknader = behandling.roller.count { flyttFFSøknader(it, request) }
            val harEndringer = behandlingEndret || flyttedeRoller > 0 || rollerMedFlyttedeSøknader > 0
            if (harEndringer) behandlingService.lagreBehandling(behandling, forceSave = true)
            if (behandlingEndret) antallBehandlinger++
            antallRoller += flyttedeRoller
        }
        meterRegistry.counter(METRIKK, "resultat", "behandling_flyttet").increment(antallBehandlinger.toDouble())
        meterRegistry.counter(METRIKK, "resultat", "ff_rolle_flyttet").increment(antallRoller.toDouble())
    }

    private fun låsOgLastBehandlinger(saksnummer: String): Iterable<Behandling> {
        val behandlingIder =
            behandlingRepository
                .finnÅpneBehandlingerForEnhetsbytte(saksnummer)
                .distinct()
                .sorted()
        behandlingIder.forEach { behandlingRepository.låsBehandlingForOppdatering(it) }
        behandlingRepository.tømPersistenceContext()
        return behandlingRepository.findAllById(behandlingIder)
    }

    private fun flyttBehandlingensEnheter(behandling: Behandling, request: FlyttBehandlingerVedEnhetsbytteRequest): Boolean {
        if (behandling.saksnummer != request.saksnummer) return false
        var endret = false
        if (behandling.behandlerEnhet in request.fraEnheter) {
            behandling.behandlerEnhet = request.tilEnhet
            endret = true
        }
        val ff = behandling.forholdsmessigFordeling
        if (ff != null && ff.overførtTilEnhet in request.fraEnheter) {
            behandling.forholdsmessigFordeling = ff.copy(overførtTilEnhet = request.tilEnhet)
            endret = true
        }
        return endret
    }

    private fun flyttFFRollensEnhet(rolle: Rolle, request: FlyttBehandlingerVedEnhetsbytteRequest): Boolean {
        if (rolle.deleted) return false
        val ff = rolle.forholdsmessigFordeling ?: return false
        if (ff.tilhørerSak != request.saksnummer || ff.behandlerenhet !in request.fraEnheter) return false
        rolle.forholdsmessigFordeling = ff.copy(behandlerenhet = request.tilEnhet)
        return true
    }

    private fun flyttFFSøknader(rolle: Rolle, request: FlyttBehandlingerVedEnhetsbytteRequest): Boolean {
        if (rolle.deleted) return false
        val ff = rolle.forholdsmessigFordeling ?: return false
        val søknader =
            ff.søknader
                .map { søknad ->
                    if (
                        søknad.saksnummer == request.saksnummer &&
                        (søknad.status == null || søknad.status == Behandlingstatus.UNDER_BEHANDLING) &&
                        søknad.enhet in request.fraEnheter
                    ) {
                        søknad.copy(enhet = request.tilEnhet)
                    } else {
                        søknad
                    }
                }.toMutableSet()
        if (søknader == ff.søknader) return false
        rolle.forholdsmessigFordeling = ff.copy(søknader = søknader)
        return true
    }
}
