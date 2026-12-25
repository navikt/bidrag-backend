package no.nav.bidrag.oppgave.service

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micrometer.core.instrument.MeterRegistry
import no.nav.bidrag.oppgave.consumer.oppgaveapi.MappeDto
import no.nav.bidrag.oppgave.consumer.oppgaveapi.OppgaveClient
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.FellesKodeverkTema
import no.nav.bidrag.oppgave.consumer.oppgaveapi.model.OppgaveDto
import no.nav.bidrag.oppgave.consumer.organisasjon.OrganisasjonClient
import no.nav.bidrag.oppgave.consumer.sak.BidragSakConsumer
import no.nav.bidrag.oppgave.controller.FlyttOppgaverRequest
import no.nav.bidrag.oppgave.secureLogger
import no.nav.bidrag.transport.felles.Sporingsdata
import org.springframework.http.HttpStatus
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClientException
import org.springframework.web.server.ResponseStatusException
import java.time.Clock
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val LOGGER = KotlinLogging.logger {}
private const val METRIKK = "bidrag.oppgaver.enhetsbytte"
private val ÅPNE_STATUSER = setOf(OppgaveDto.Status.OPPRETTET, OppgaveDto.Status.AAPNET, OppgaveDto.Status.UNDER_BEHANDLING)
private val BISYS_TEMAER = listOf(FellesKodeverkTema.BID, FellesKodeverkTema.BII, FellesKodeverkTema.MOT, FellesKodeverkTema.OVR)
private val TIDSPUNKT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
private val SAKSBEHANDLERIDENT = Regex("[A-Z][0-9]{6}")
private val ENHETSNUMMER = Regex("[0-9]{4}")

class FlyttOppgaverService(
    private val sakConsumer: BidragSakConsumer,
    private val oppgaveClient: OppgaveClient,
    private val organisasjonClient: OrganisasjonClient,
    private val clock: Clock,
    private val meterRegistry: MeterRegistry,
) {
    fun flytt(request: FlyttOppgaverRequest) {
        try {
            flyttÅpneOppgaver(request)
            meterRegistry.counter(METRIKK, "resultat", "fullfort").increment()
        } catch (e: HttpClientErrorException.Conflict) {
            secureLogger.warn(e) { "Flytting av oppgaver i sak ${request.saksnummer} feilet: oppgaven ble endret under flytting" }
            meterRegistry.counter(METRIKK, "resultat", "konflikt").increment()
            throw ResponseStatusException(HttpStatus.CONFLICT, "Oppgaven ble endret under flytting")
        } catch (e: RestClientException) {
            secureLogger.warn(e) { "Flytting av oppgaver i sak ${request.saksnummer} feilet mot Oppgave-API-et" }
            meterRegistry.counter(METRIKK, "resultat", "feilet").increment()
            throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Kunne ikke fullføre oppgaveflytting")
        } catch (e: ResponseStatusException) {
            secureLogger.warn(e) { "Flytting av oppgaver i sak ${request.saksnummer} feilet" }
            meterRegistry.counter(METRIKK, "resultat", "feilet").increment()
            throw e
        }
    }

    private fun flyttÅpneOppgaver(request: FlyttOppgaverRequest) {
        val eierfogd = sakConsumer.hentEierfogd(request.saksnummer).eierfogd.verdi
        if (eierfogd != request.tilEnhet) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "Målenheten er ikke sakens eierfogd")
        }
        val oppgaver = oppgaveClient.hentAlleÅpneOppgaverForSak(request.saksnummer, BISYS_TEMAER).filter { it.skalFlyttes(request) }
        val saksbehandlere = oppgaver.mapNotNull { it.saksbehandler }.toSet()
        val saksbehandlereSomBeholdes = saksbehandlere.filter { request.tilEnhet in organisasjonClient.hentEnheter(it) }.toSet()
        val mappebytter = oppgaver.mappebytter(request.tilEnhet)
        val fjernedeSaksbehandlere = (saksbehandlere - saksbehandlereSomBeholdes).associateWith { visningsnavn(it) }
        val overførtAv by lazy { saksbehandlerInfo(request.sporing) }
        oppgaver.forEach { oppgave ->
            flyttOppgave(
                oppgave = oppgave,
                request = request,
                mappebytte = mappebytter[oppgave],
                beholdSaksbehandler = oppgave.saksbehandler?.let { it in saksbehandlereSomBeholdes } == true,
                fjernetSaksbehandler = oppgave.saksbehandler?.let { fjernedeSaksbehandlere[it] },
                overførtAv = overførtAv,
            )
        }
    }

    private fun OppgaveDto.skalFlyttes(request: FlyttOppgaverRequest) = saksreferanse == request.saksnummer &&
        BISYS_TEMAER.any { it.name == tema } &&
        tildeltEnhetsnr.verdi in request.fraEnheter &&
        tildeltEnhetsnr.verdi != request.tilEnhet &&
        status in ÅPNE_STATUSER

    private fun List<OppgaveDto>.mappebytter(tilEnhet: String): Map<OppgaveDto, Mappebytte> {
        val mappeIder = mapNotNull { oppgave -> oppgave.mappeId?.let { oppgave to it } }.toMap()
        val gamleMapper = mappeIder.values.distinct().associateWith { oppgaveClient.hentMappe(it) }
        val mapperITilEnhet = mappeIder.keys.map { it.tema }.distinct().associateWith { oppgaveClient.hentMapper(tilEnhet, it) }
        return mappeIder.mapValues { (oppgave, mappeId) ->
            val navn = gamleMapper.getValue(mappeId).navn ?: throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Mappen mangler navn")
            Mappebytte(navn, mapperITilEnhet.getValue(oppgave.tema).firstOrNull { it.navn == navn })
        }
    }

    private fun visningsnavn(ident: String) = organisasjonClient.hentNavn(ident)?.let { "$it ($ident)" } ?: ident

    private fun saksbehandlerInfo(sporing: Sporingsdata?): String {
        val ident = sporing?.brukerident ?: return "Automatisk jobb"
        if (!SAKSBEHANDLERIDENT.matches(ident)) {
            LOGGER.warn { "Ugyldig saksbehandlerident i sporingsdata" }
            return "Automatisk jobb"
        }
        val enhet = sporing.enhetsnummer
        if (enhet != null && !ENHETSNUMMER.matches(enhet)) {
            LOGGER.warn { "Ugyldig enhet i sporingsdata" }
        }
        val navn = organisasjonClient.hentNavn(ident) ?: "Ukjent $ident"
        return "$navn ($ident, ${enhet?.takeIf(ENHETSNUMMER::matches) ?: "ukjent enhet"})"
    }

    private fun flyttOppgave(
        oppgave: OppgaveDto,
        request: FlyttOppgaverRequest,
        mappebytte: Mappebytte?,
        beholdSaksbehandler: Boolean,
        fjernetSaksbehandler: String?,
        overførtAv: String,
    ) {
        val endringer = buildMap {
            put("tildeltEnhetsnr", request.tilEnhet)
            put("status", OppgaveDto.Status.OPPRETTET.name)
            put("beskrivelse", beskrivelse(oppgave, request.tilEnhet, mappebytte, fjernetSaksbehandler, overførtAv))
            if (!beholdSaksbehandler) put("tilordnetRessurs", "")
            mappebytte?.let { put("mappeId", it.nyMappe?.id) }
        }
        oppgaveClient.flyttOppgave(oppgave, endringer)
        meterRegistry.counter(METRIKK, "resultat", "flyttet").increment()
        LOGGER.info { "Flyttet oppgave ${oppgave.id.verdi} i sak ${request.saksnummer} fra enhet ${oppgave.tildeltEnhetsnr} til ${request.tilEnhet}" }
    }

    private fun beskrivelse(oppgave: OppgaveDto, tilEnhet: String, mappebytte: Mappebytte?, fjernetSaksbehandler: String?, overførtAv: String): String {
        val linjer = listOfNotNull(
            "Ansvarlig enhet endret fra ${oppgave.tildeltEnhetsnr} til $tilEnhet",
            mappebytte?.takeIf { it.nyMappe == null }?.let { "Mappe endret fra ${it.gammeltNavn} til ikke valgt" },
            fjernetSaksbehandler?.let { "Saksbehandler endret fra $it til ikke valgt" },
        ).joinToString("") { "\u00B7 $it\r\n" }
        return "--- ${LocalDateTime.now(clock).format(TIDSPUNKT)} $overførtAv ---\r\n$linjer\r\n\r\n${oppgave.beskrivelse.orEmpty()}"
    }

    private val OppgaveDto.saksbehandler: String?
        get() = tilordnetRessurs?.verdi?.takeIf(String::isNotBlank)

    private data class Mappebytte(val gammeltNavn: String, val nyMappe: MappeDto?)
}
