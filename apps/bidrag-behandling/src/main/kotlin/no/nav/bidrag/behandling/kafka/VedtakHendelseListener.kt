package no.nav.bidrag.behandling.kafka

import io.github.oshai.kotlinlogging.KotlinLogging
import jakarta.transaction.Transactional
import no.nav.bidrag.behandling.KunneIkkeLeseMeldingFraHendelse
import no.nav.bidrag.behandling.consumer.BidragVedtakConsumer
import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.database.repository.BehandlingRepository
import no.nav.bidrag.behandling.dto.grunnlag.PersonStønad
import no.nav.bidrag.behandling.dto.v1.forsendelse.InitalizeForsendelseRequest
import no.nav.bidrag.behandling.service.BehandlingService
import no.nav.bidrag.behandling.service.ForsendelseService
import no.nav.bidrag.behandling.service.GrunnlagService
import no.nav.bidrag.behandling.service.NotatOpplysningerService
import no.nav.bidrag.behandling.service.forholdsmessigfordeling.ForholdsmessigFordelingService
import no.nav.bidrag.behandling.transformers.erBidrag
import no.nav.bidrag.behandling.transformers.identverdier
import no.nav.bidrag.behandling.transformers.kanoniskPersonidentitet
import no.nav.bidrag.behandling.transformers.tilForsendelseRolleDto
import no.nav.bidrag.behandling.transformers.vedtak.engangsbeløptype
import no.nav.bidrag.behandling.transformers.vedtak.erOpphørEllerInnkreving
import no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak.finnBeregnTilDato
import no.nav.bidrag.behandling.transformers.vedtak.stønadstype
import no.nav.bidrag.commons.util.IdentConsumer
import no.nav.bidrag.commons.util.IdentIkkeKjentIPdlException
import no.nav.bidrag.commons.util.KanoniskPersonidentitetException
import no.nav.bidrag.commons.util.secureLogger
import no.nav.bidrag.domene.enums.behandling.tilStønadstype
import no.nav.bidrag.domene.enums.vedtak.Innkrevingstype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.transport.behandling.felles.grunnlag.hentSøknadFraGrunnlagsreferanseListe
import no.nav.bidrag.transport.behandling.vedtak.Stønadsendring
import no.nav.bidrag.transport.behandling.vedtak.VedtakHendelse
import no.nav.bidrag.transport.behandling.vedtak.behandlingId
import no.nav.bidrag.transport.behandling.vedtak.erDelvedtak
import no.nav.bidrag.transport.behandling.vedtak.erFattetGjennomBidragBehandling
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakDto
import no.nav.bidrag.transport.behandling.vedtak.saksnummer
import no.nav.bidrag.transport.dokument.forsendelse.BehandlingInfoDto
import no.nav.bidrag.transport.felles.commonObjectmapper
import no.nav.bidrag.transport.felles.toYearMonth
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component

private val log = KotlinLogging.logger {}

@Component
class VedtakHendelseListener(
    val forsendelseService: ForsendelseService,
    val behandlingService: BehandlingService,
    val notatOpplysningerService: NotatOpplysningerService,
    val grunnlagService: GrunnlagService,
    val behandlingRepository: BehandlingRepository,
    val forholdsmessigFordelingService: ForholdsmessigFordelingService,
    val vedtakConsumer: BidragVedtakConsumer,
    val identConsumer: IdentConsumer? = null,
) {
    @KafkaListener(groupId = "bidrag-behandling2", topics = [$$"${TOPIC_VEDTAK}"])
    @Transactional
    fun prossesserVedtakHendelse(melding: ConsumerRecord<String, String>) {
        val vedtak = parseVedtakHendelse(melding)
        try {
            vedtak.oppdaterÅpenFFBehandlingHvisOpphørEllerInnkreving()
        } catch (e: KanoniskPersonidentitetException) {
            // Uten identene til BP kan åpne FF-behandlinger lagret på en tidligere ident bli oversett.
            // Feiler bidrag-person, kastes feilen videre slik at Kafka prøver meldingen på nytt.
            // Kjenner ikke PDL identen, hjelper ikke et nytt forsøk, og feilen logges som før.
            if (e !is IdentIkkeKjentIPdlException) throw e
            secureLogger.error(e) { "Det skjedde en feil ved behandling ${vedtak.behandlingId} for vedtaksid ${vedtak.id}" }
        } catch (e: Exception) {
            secureLogger.error(e) { "Det skjedde en feil ved behandling ${vedtak.behandlingId} for vedtaksid ${vedtak.id}" }
        }

        if (!vedtak.erFattetGjennomBidragBehandling()) {
            log.info {
                "Mottok hendelse for vedtak ${vedtak.id} med type ${vedtak.type}. " +
                    "Vedtak er ikke fattet gjennom bidrag-behandling. Ignorer hendelse"
            }
            return
        }
        if (vedtak.erDelvedtak()) {
            log.info { "Vedtak ${vedtak.id} er delvedtak, oppretter ikke forsendelse eller oppdaterer behandling" }
            return
        }

        secureLogger.info {
            "Mottok hendelse for vedtak ${vedtak.id} med type ${vedtak.type}, " +
                "behandlingId ${vedtak.behandlingId} og saksnummer ${vedtak.saksnummer}: $vedtak"
        }
        behandlingRepository.låsBehandlingForOppdatering(vedtak.behandlingId!!)
        val behandling = behandlingService.hentBehandlingById(vedtak.behandlingId!!)

        if (vedtak.erInnkrevingAvBidragOmgjøringsvedtak(behandling)) {
            log.info {
                "Vedtak ${vedtak.id} er innkreving av omgjøringsvedtak ${behandling.vedtakDetaljer?.vedtaksid}, avslutter behandling av vedtakhendelse"
            }
            return
        }

        // Dette gjøres synkront etter fatte vedtak
//        opprettNotat(behandling)

        log.info {
            "Mottok hendelse for vedtak ${vedtak.id}. Lagrer vedtakId ${vedtak.id} på behandling ${vedtak.behandlingId} og oppretter forsendelse vedtaket"
        }
        opprettForsendelse(vedtak, behandling)
        behandlingService.oppdaterVedtakFattetStatus(
            vedtak.behandlingId!!,
            vedtaksid = vedtak.id,
            vedtak.enhetsnummer?.verdi ?: behandling.behandlerEnhet,
        )
    }

    private fun VedtakHendelse.oppdaterÅpenFFBehandlingHvisOpphørEllerInnkreving() {
        val stønadsendringerBidrag =
            stønadsendringListe?.filter { it.type == Stønadstype.BIDRAG || it.type == Stønadstype.BIDRAG18AAR } ?: emptyList()
        if (stønadsendringerBidrag.isEmpty()) return
        stønadsendringerBidrag
            .filter { it.innkreving == Innkrevingstype.MED_INNKREVING }
            .forEach { stønadsendring ->

                val bp = stønadsendring.skyldner
                // Henter bare id slik at behandlingen lastes etter at den er låst og dermed har siste committede tilstand
                behandlingRepository
                    .finnIdÅpneBidragsbehandlingerForBpMedFF(identConsumer.kanoniskPersonidentitet(bp.verdi).identverdier())
                    .sorted()
                    .forEach { behandlingId ->
                        behandlingRepository.låsBehandlingForOppdatering(behandlingId)
                        val behandling = behandlingRepository.findBehandlingById(behandlingId).get()
                        behandleBehandlingHvisOpphorEllerInnkreving(stønadsendring, behandling)
                    }
            }
    }

    private fun VedtakHendelse.behandleBehandlingHvisOpphorEllerInnkreving(
        stønadsendring: Stønadsendring,
        behandling: Behandling,
    ) {
        // Vedtak uten innkreving har ingen effekt på beløpshistorikk og vil derfor ikke føre til noe endring i behandling FF
        if (stønadsendring.innkreving != Innkrevingstype.MED_INNKREVING) return
        // Ikke gjør endringer hvis vedtaket ikke er opphør/innkreving eller om behandling ikke er klage
        if (!behandling.erKlageEllerOmgjøring && !erOpphørEllerInnkreving) {
            grunnlagService.lagreBeløpshistorikkGrunnlag(behandling)
            grunnlagService.lagreBeløpshistorikkFraOpprinneligVedtakstidspunktGrunnlag(behandling)
            return
        }

        // Hent grunnlag beløpshistorikk slik at det er oppdatert
        grunnlagService.lagreBeløpshistorikkGrunnlag(behandling)
        grunnlagService.lagreBeløpshistorikkFraOpprinneligVedtakstidspunktGrunnlag(behandling)
        forholdsmessigFordelingService.oppdaterSøknadStatuserForAlleRoller(behandling)
        val opphørsperiode =
            stønadsendring.periodeListe
                .filter { it.beløp == null }
                .maxByOrNull {
                    it.periode.fom
                }
        val erVedtakInnkreving =
            stønadsendring.periodeListe.isNotEmpty() &&
                stønadsendring.periodeListe
                    .filter {
                        it.periode.fom.isBefore(behandling.finnBeregnTilDato().toYearMonth())
                    }.maxByOrNull { it.periode.fom }
                    ?.beløp !=
                null
        if (opphørsperiode != null) {
            forholdsmessigFordelingService
                .oppdaterBarnEtterOpphør(
                    behandling,
                    stønadsendring.kravhaver,
                    stønadsendring.type,
                    opphørsperiode,
                )
        }
        if (type != Vedtakstype.OPPHØR && erVedtakInnkreving) {
            if (behandling.søknadsbarn.any { it.erSammeRolle(stønadsendring.kravhaver.verdi, stønadsendring.type) }) {
                forholdsmessigFordelingService.oppdaterBarnEtterInnkrevingsvedtak(
                    behandling,
                    PersonStønad(stønadsendring.kravhaver, stønadsendring.type),
                )
            }
        } else {
            forholdsmessigFordelingService.synkroniserSøknadsbarnOgRevurderingsbarnForFFBehandling(behandling)
        }
    }

    private fun VedtakHendelse.erInnkrevingAvBidragOmgjøringsvedtak(behandling: Behandling): Boolean {
        if (type != Vedtakstype.INNKREVING) return false
        return behandling.innkrevingstype == Innkrevingstype.UTEN_INNKREVING && behandling.erKlageEllerOmgjøring && behandling.erBidrag()
    }

    private fun opprettForsendelse(
        vedtakHendelse: VedtakHendelse,
        behandling: Behandling,
    ) {
        if (vedtakHendelse.type == Vedtakstype.ALDERSJUSTERING) return
        val saker = if (vedtakHendelse.stønadsendringListe != null && vedtakHendelse.stønadsendringListe?.isNotEmpty() == true) {
            vedtakHendelse.stønadsendringListe!!.map { it.sak.verdi }.distinct()
        } else {
            behandling.saker
        }
        val vedtakDto = hentVedtak(vedtakHendelse.id)
        saker.forEach { sak ->
            val søknadsiderIVedtak = vedtakDto?.hentSøknadsiderForSak(sak) ?: emptySet()
            // Oppretter bare forsendelse for søknader som tilhører vedtaket. Hvis vedtaket ikke har søknadsid så beholdes alle
            val søknader =
                behandling.søknadForSak(sak).filter {
                    søknadsiderIVedtak.isEmpty() || søknadsiderIVedtak.contains(it.søknadsid)
                }

            søknader.forEach { opprettForSøknad ->

                forsendelseService.slettEllerOpprettForsendelse(
                    InitalizeForsendelseRequest(
                        saksnummer = sak,
                        enhet = vedtakHendelse.enhetsnummer?.verdi ?: opprettForSøknad.enhet,
                        behandlingInfo =
                        BehandlingInfoDto(
                            soknadId = opprettForSøknad.søknadsid.toString(),
                            vedtakId = vedtakHendelse.id.toString(),
                            behandlingId = behandling.id!!.toString(),
                            soknadFra = opprettForSøknad.søktAvType,
                            stonadType = opprettForSøknad.behandlingstema?.tilStønadstype() ?: vedtakHendelse.stønadstype,
                            engangsBelopType = if (vedtakHendelse.stønadstype == null) vedtakHendelse.engangsbeløptype else null,
                            erFattetBeregnet = true,
                            vedtakType = opprettForSøknad.behandlingstype?.tilVedtakstype() ?: vedtakHendelse.type,
                        ),
                        roller = behandling.tilForsendelseRolleDto(sak, opprettForSøknad),
                    ),
                )
            }
        }
    }

    private fun hentVedtak(vedtaksid: Int): VedtakDto? = try {
        vedtakConsumer.hentVedtak(vedtaksid)
    } catch (e: Exception) {
        log.warn(e) { "Kunne ikke hente vedtak $vedtaksid. Oppretter forsendelse for alle søknader i saken" }
        null
    }

    private fun VedtakDto.hentSøknadsiderForSak(saksnummer: String): Set<Long> {
        val grunnlagsreferanser =
            stønadsendringListe.filter { it.sak.verdi == saksnummer }.map { it.grunnlagReferanseListe } +
                engangsbeløpListe.filter { it.sak.verdi == saksnummer }.map { it.grunnlagReferanseListe }
        return grunnlagsreferanser
            .flatMap { referanser ->
                referanser.mapNotNull { referanse ->
                    grunnlagListe.hentSøknadFraGrunnlagsreferanseListe(listOf(referanse))?.søknadsid
                }
            }
            .toSet()
    }

    private fun parseVedtakHendelse(melding: ConsumerRecord<String, String>): VedtakHendelse {
        try {
            return commonObjectmapper.readValue(melding.value(), VedtakHendelse::class.java)
        } catch (e: Exception) {
            log.error(e) { "Det skjedde en feil ved konverting av melding fra hendelse" }
            throw KunneIkkeLeseMeldingFraHendelse(e.message, e)
        }
    }
}
