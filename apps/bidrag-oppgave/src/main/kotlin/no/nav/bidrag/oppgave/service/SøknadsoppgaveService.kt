package no.nav.bidrag.oppgave.service

import io.github.oshai.kotlinlogging.KotlinLogging
import java.time.Clock
import java.time.LocalDate
import no.nav.bidrag.oppgave.consumer.oppgaveapi.OppgaveClient
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.FellesKodeverkTema
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.NavIdent
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.OppgaveDto
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.OpprettOppgaveRequest
import no.nav.bidrag.oppgave.consumer.sak.BidragSakConsumer
import no.nav.bidrag.oppgave.secureLogger
import org.springframework.http.HttpStatus
import org.springframework.web.client.RestClientException
import org.springframework.web.server.ResponseStatusException

private val LOGGER = KotlinLogging.logger {}
private const val ENHET_VIKAFOSSEN = "2103"
private const val ENHET_AUTOMATISK = "9999"
private const val OPPGAVETYPE_BEH_SAK = "BEH_SAK"
private const val BESKRIVELSE_SØKNADSOPPGAVE = "Registrer ny søknad"
private const val FRIST_DAGER = 14L

class SøknadsoppgaveService(
    private val sakConsumer: BidragSakConsumer,
    private val oppgaveClient: OppgaveClient,
    private val clock: Clock,
) {
    fun opprettSøknadsoppgave(saksnummer: String, brukerident: String?, enhetsnummer: String?) {
        val eierfogd = sakConsumer.hentEierfogd(saksnummer).eierfogd.verdi
        val erVikafossen = eierfogd == ENHET_VIKAFOSSEN
        val tildeltEnhetsnr = if (erVikafossen) ENHET_VIKAFOSSEN else enhetsnummer ?: eierfogd

        if (enhetsnummer == null && !erVikafossen) {
            LOGGER.warn { "Mangler innlogget enhet ved opprettelse av søknadsoppgave. Bruker eierenheten." }
        }

        val today = LocalDate.now(clock)
        try {
            val oppgave = oppgaveClient.opprettOppgave(
                OpprettOppgaveRequest(
                    tildeltEnhetsnr = tildeltEnhetsnr,
                    opprettetAvEnhetsnr = enhetsnummer ?: ENHET_AUTOMATISK,
                    saksreferanse = saksnummer,
                    beskrivelse = BESKRIVELSE_SØKNADSOPPGAVE,
                    tema = FellesKodeverkTema.BID.name,
                    oppgavetype = OPPGAVETYPE_BEH_SAK,
                    aktivDato = today,
                    fristFerdigstillelse = today.plusDays(FRIST_DAGER),
                    prioritet = OppgaveDto.Prioritet.HOY,
                    tilordnetRessurs = brukerident.takeUnless { erVikafossen }?.let(::NavIdent),
                ),
            )
            LOGGER.info { "Opprettet søknadsoppgave ${oppgave.id.verdi}" }
        } catch (e: RestClientException) {
            secureLogger.warn(e) { "Oppretting av søknadsoppgave i sak $saksnummer feilet mot Oppgave-API-et" }
            throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Kunne ikke opprette søknadsoppgave")
        }
    }
}
