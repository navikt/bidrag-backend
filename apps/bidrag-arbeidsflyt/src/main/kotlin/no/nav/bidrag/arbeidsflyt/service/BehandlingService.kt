package no.nav.bidrag.arbeidsflyt.service

import no.nav.bidrag.arbeidsflyt.consumer.BidragBehandlingConsumer
import no.nav.bidrag.arbeidsflyt.dto.OppgaveData
import no.nav.bidrag.arbeidsflyt.persistence.entity.Behandling
import no.nav.bidrag.arbeidsflyt.persistence.repository.BehandlingRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class BehandlingService(
    private val behandlingRepository: BehandlingRepository,
    private val behandlingConsumer: BidragBehandlingConsumer,
) {
    @Transactional
    fun finnBehandling(oppgave: OppgaveData): Behandling? = finnForBehandlingsidEllerSøknadsid(oppgave.behandlingsid?.toLong(), oppgave.søknadsid?.toLong())

    @Transactional
    fun finnForBehandlingsidEllerSøknadsid(
        behandlingId: Long?,
        søknadsid: Long?,
    ): Behandling? = behandlingId?.let(behandlingRepository::finnForBehandlingId)
        ?: søknadsid?.let(behandlingRepository::finnForSøknadId)

    @Transactional
    fun lagre(behandling: Behandling) = behandlingRepository.save(behandling)

    @Transactional
    fun oppdaterBehandlingEnhet(oppgave: OppgaveData) {
        val behandling = finnForBehandlingsidEllerSøknadsid(oppgave.behandlingsid?.toLong(), oppgave.søknadsid!!.toLong()) ?: return

        behandling.enhet = oppgave.tildeltEnhetsnr ?: behandling.enhet
        behandling.oppgave?.oppgaver?.forEach {
            it.enhet = oppgave.tildeltEnhetsnr ?: it.enhet
        }
    }

    @Transactional
    fun oppdaterEnhetEtterEnhetsbytte(oppgave: OppgaveData) {
        val enhet = oppgave.tildeltEnhetsnr ?: return
        val behandling = finnBehandling(oppgave) ?: return

        behandling.oppgave = behandling.oppgave?.let { oppgavedetaljer ->
            oppgavedetaljer.copy(
                oppgaver = oppgavedetaljer.oppgaver.map { if (it.oppgaveId == oppgave.id) it.copy(enhet = enhet) else it }.toSet(),
            )
        }

        val behandlingsid = behandling.behandlingsid ?: oppgave.behandlingsid?.toLong()
        if (behandlingsid == null ||
            (oppgave.saksreferanse != null && behandlingConsumer.hentBehandling(behandlingsid)?.saksnummer == oppgave.saksreferanse)
        ) {
            behandling.enhet = enhet
        }
    }

    @Transactional
    fun oppdaterStatusPåOppgaverBehandlingTilFerdigstilt(oppgave: OppgaveData) {
        if (!oppgave.erStatusKategoriAvsluttet) return
        val behandlinger = behandlingRepository.finnBehandlingSomHarOppgave(oppgave.id.toString())

        behandlinger.forEach { behandling ->
            behandling.oppgave?.oppgaver?.forEach {
                if (it.oppgaveId == oppgave.id) {
                    it.ferdigstilt = true
                }
            }
        }
    }
}
