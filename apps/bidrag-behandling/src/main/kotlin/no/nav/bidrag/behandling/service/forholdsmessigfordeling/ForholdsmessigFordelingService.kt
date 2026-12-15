package no.nav.bidrag.behandling.service.forholdsmessigfordeling

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.behandling.config.UnleashFeatures
import no.nav.bidrag.behandling.consumer.BidragBBMConsumer
import no.nav.bidrag.behandling.consumer.BidragBeløpshistorikkConsumer
import no.nav.bidrag.behandling.consumer.BidragSakConsumer
import no.nav.bidrag.behandling.consumer.BidragVedtakConsumer
import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.database.datamodell.GebyrRolleSøknad
import no.nav.bidrag.behandling.database.datamodell.Rolle
import no.nav.bidrag.behandling.database.datamodell.extensions.BehandlingMetadataDo.Companion.FF_SIST_SYNKRONISERT
import no.nav.bidrag.behandling.database.datamodell.fjernGebyrForSøknad
import no.nav.bidrag.behandling.database.datamodell.hentSisteGrunnlagLøpendeBidragFF
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordeling
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordelingRolle
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordelingSøknadBarn
import no.nav.bidrag.behandling.database.datamodell.leggTilGebyr
import no.nav.bidrag.behandling.database.repository.BehandlingRepository
import no.nav.bidrag.behandling.dto.grunnlag.LøpendeBidragGrunnlagForholdsmessigFordeling
import no.nav.bidrag.behandling.dto.grunnlag.PersonStønad
import no.nav.bidrag.behandling.dto.v1.behandling.OpprettRolleDto
import no.nav.bidrag.behandling.dto.v1.beregning.ResultatBidragsberegning
import no.nav.bidrag.behandling.dto.v2.forholdsmessigfordeling.OppdaterRevurderingsdatoFFRequest
import no.nav.bidrag.behandling.dto.v2.forholdsmessigfordeling.OpprettFFRequest
import no.nav.bidrag.behandling.dto.v2.forholdsmessigfordeling.SjekkForholdmessigFordelingResponse
import no.nav.bidrag.behandling.dto.v2.forholdsmessigfordeling.SøknadRevurdering
import no.nav.bidrag.behandling.service.BehandlingService
import no.nav.bidrag.behandling.service.BeregningService
import no.nav.bidrag.behandling.service.ForsendelseService
import no.nav.bidrag.behandling.service.GrunnlagService
import no.nav.bidrag.behandling.service.UnderholdService
import no.nav.bidrag.behandling.service.VirkningstidspunktService
import no.nav.bidrag.behandling.service.hentPersonFødselsdato
import no.nav.bidrag.behandling.service.hentSak
import no.nav.bidrag.behandling.transformers.behandling.erSamme
import no.nav.bidrag.behandling.transformers.behandling.erSammePerson
import no.nav.bidrag.behandling.transformers.behandling.oppdaterBehandlingEtterOppdatertRoller
import no.nav.bidrag.behandling.transformers.finnPeriodeLøperBidrag
import no.nav.bidrag.behandling.transformers.finnSistePeriodeLøpendePeriodeInnenforSøktFomDato
import no.nav.bidrag.behandling.transformers.grunnlagsreferanseSimulert
import no.nav.bidrag.behandling.transformers.harLøpendeBidragFørOpphørEllerLøpende
import no.nav.bidrag.behandling.transformers.harSlåttUtTilForholdsmessigFordeling
import no.nav.bidrag.behandling.transformers.mapTilBeregnetBidragDto
import no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak.finnBeregnTilDato
import no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak.finnBeregningsperiode
import no.nav.bidrag.behandling.ugyldigForespørsel
import no.nav.bidrag.commons.security.utils.TokenUtils
import no.nav.bidrag.commons.service.forsendelse.bidragsmottaker
import no.nav.bidrag.commons.util.IdentConsumer
import no.nav.bidrag.commons.util.hentGjeldendeIdenter
import no.nav.bidrag.commons.util.secureLogger
import no.nav.bidrag.domene.enums.behandling.Behandlingstatus
import no.nav.bidrag.domene.enums.behandling.tilStønadstype
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.rolle.Rolletype
import no.nav.bidrag.domene.enums.vedtak.Innkrevingstype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.domene.ident.Ident
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.beregning.felles.FeilregistrerSøknadRequest
import no.nav.bidrag.transport.behandling.beregning.felles.HentSøknad
import no.nav.bidrag.transport.behandling.beregning.felles.OppdaterBehandlerenhetRequest
import no.nav.bidrag.transport.behandling.beregning.felles.OppdaterBehandlingsidRequest
import no.nav.bidrag.transport.behandling.beregning.felles.PartISøknad
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragTilFordelingLøpendeBidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.InntektsrapporteringPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.filtrerOgKonverterBasertPåEgenReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.hentPersonMedReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.personIdent
import no.nav.bidrag.transport.behandling.hendelse.BehandlingStatusType
import no.nav.bidrag.transport.behandling.vedtak.Periode
import no.nav.bidrag.transport.felles.toYearMonth
import no.nav.bidrag.transport.sak.BidragssakDto
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.interceptor.TransactionAspectSupport
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate
import java.time.LocalDateTime

private val LOGGER = KotlinLogging.logger {}

@Service
class ForholdsmessigFordelingService(
    private val sakConsumer: BidragSakConsumer,
    private val behandlingRepository: BehandlingRepository,
    private val behandlingService: BehandlingService,
    private val beløpshistorikkConsumer: BidragBeløpshistorikkConsumer,
    private val grunnlagService: GrunnlagService,
    private val bbmConsumer: BidragBBMConsumer,
    private val vedtakConsumer: BidragVedtakConsumer,
    private val forsendelseService: ForsendelseService,
    private val beregningService: BeregningService,
    private val virkningstidspunktService: VirkningstidspunktService,
    private val underholdService: UnderholdService,
    private val transactionManager: PlatformTransactionManager? = null,
    private val identConsumer: IdentConsumer? = null,
) {
    @Value($$"${min-antall-minutter-siden-synkroniser-forholdsmessig-fordeling:60}")
    lateinit var grenseSynkroniserFF: String

    private val kravhaverService =
        ForholdsmessigFordelingKravhaverService(
            sakConsumer = sakConsumer,
            behandlingRepository = behandlingRepository,
            beløpshistorikkConsumer = beløpshistorikkConsumer,
            bbmConsumer = bbmConsumer,
            identConsumer = identConsumer,
        )

    private val søknadService =
        ForholdsmessigFordelingSøknadService(
            bbmConsumer = bbmConsumer,
            sakConsumer = sakConsumer,
            forsendelseService = forsendelseService,
            kravhaverService = kravhaverService,
            virkningstidspunktService = virkningstidspunktService,
        )

    private val overføringService =
        ForholdsmessigFordelingOverføringService(
            bbmConsumer = bbmConsumer,
            sakConsumer = sakConsumer,
            behandlingService = behandlingService,
            behandlingRepository = behandlingRepository,
            kravhaverService = kravhaverService,
        )

    private val klageService =
        ForholdsmessigFordelingKlageService(
            vedtakConsumer = vedtakConsumer,
            bbmConsumer = bbmConsumer,
            behandlingService = behandlingService,
            grunnlagService = grunnlagService,
            underholdService = underholdService,
            virkningstidspunktService = virkningstidspunktService,
            kravhaverService = kravhaverService,
            søknadService = søknadService,
            overføringService = overføringService,
        )

    private val barnService =
        ForholdsmessigFordelingBarnService(
            bbmConsumer = bbmConsumer,
            behandlingService = behandlingService,
            virkningstidspunktService = virkningstidspunktService,
            underholdService = underholdService,
            kravhaverService = kravhaverService,
            søknadService = søknadService,
        )

    private val revurderingsdatoService =
        ForholdsmessigFordelingRevurderingsdatoService(
            bbmConsumer = bbmConsumer,
            søknadService = søknadService,
            virkningstidspunktService = virkningstidspunktService,
        )

    // ═══════════════════════════════════════════════════════════════════
    // region Opprett forholdsmessig fordeling flow
    // ═══════════════════════════════════════════════════════════════════

    fun fjernSammeknytningHovedsøknad(behandling: Behandling) {
        bbmConsumer.fjernSammeknytningHovedsøknad(behandling.soknadsid!!)
    }

    @Transactional
    fun oppdaterRevurderingsdato(
        behandlingId: Long,
        request: OppdaterRevurderingsdatoFFRequest,
    ) {
        behandlingRepository.låsBehandlingForOppdatering(behandlingId)
        val behandling = behandlingRepository.findBehandlingById(behandlingId).get()
        revurderingsdatoService.oppdaterRevurderingsdato(behandling, request)
        behandlingService.sendOppdatertHendelse(behandling.id!!, false)
    }

    /**
     * Feilregistrerer åpne FF-søknader knyttet til en slettet behandling hvor opprettelse av FF feilet,
     * og nullstiller feilmarkeringen slik at behandlingen ikke plukkes opp igjen.
     */
    @Transactional
    fun ryddOppFFSøknaderForSlettetBehandling(behandlingId: Long) {
        søknadService.slettAlleSøknaderKnyttetTilBehandling(behandlingId)
        behandlingRepository.resetOpprettelseAvFFFeilet(behandlingId)
    }

    @Transactional
    fun opprettEllerOppdaterForholdsmessigFordeling(
        behandlingId: Long,
        reevaluerSøkndasbarn: Pair<String, Stønadstype?>? = null,
        request: OpprettFFRequest? = null,
        opprettetAvSaksbehandler: String? = null,
    ) {
        bbmConsumer.startSporingAvEndringer()
        try {
            if (TokenUtils.hentBruker() != null && !UnleashFeatures.TILGANG_OPPRETTE_FF.isEnabled) {
                LOGGER.info { "Opprettelse av forholdsmessig fordeling er deaktivert" }
                ugyldigForespørsel("Opprettelse av forholdsmessig fordeling er deaktivert")
            }
            behandlingRepository.låsBehandlingForOppdatering(behandlingId)
            val behandling = behandlingRepository.findBehandlingById(behandlingId).get()

            val erOppdateringAvBehandlingSomErIFF = behandling.erIForholdsmessigFordeling
            val nyesteLøpendeBidragGrunnlag = sjekkBeregningKreverForholdsmessigFordeling(behandling, maskerSensitivInfo = false).løpendeBidragBarn
            if (behandling.erKlageEllerOmgjøring) {
                klageService.opprettSøknaderForKlageEllerOmgjøring(
                    behandling,
                    behandling.soknadsid!!,
                    request,
                    nyesteLøpendeBidragGrunnlag,
                    true,
                )
                return
            }

            val originalBM = behandling.bidragsmottaker!!.ident

            behandling.alleBidragsmottakere.filter { it.forholdsmessigFordeling == null }.forEach {
                it.forholdsmessigFordeling = behandling.tilFFDetaljerBM()
            }
            val behandlerEnhet = kravhaverService.finnEnhetForBarnIBehandling(behandling, request?.opprettetAvEnhet)
            val relevanteKravhavere = kravhaverService.hentAlleRelevanteKravhavere(behandling).toMutableSet()
            leggTilManglendeSøknadsbarnIKravhavere(reevaluerSøkndasbarn, relevanteKravhavere, behandling)

            val nøkkel = barnNøkkel(behandling, relevanteKravhavere)
            val eksisterendeSøknadsbarn = finnEksisterendeSøknadsbarn(behandling, reevaluerSøkndasbarn, nøkkel)

            val relevanteKravhavereIkkeSøknadsbarn =
                relevanteKravhavere
                    .filter { !eksisterendeSøknadsbarn.contains(nøkkel.kravhaver(it)) }
                    .toSet()

            overføringService.overførÅpneBehandlingTilHovedbehandling(behandling, relevanteKravhavereIkkeSøknadsbarn)
            LOGGER.debug { "Overførte åpne behandlinger til hovedbehandling for behandlingId=$behandlingId" }
            overføringService.overførÅpneBisysSøknaderTilBehandling(behandling, relevanteKravhavereIkkeSøknadsbarn)
            LOGGER.debug { "Overførte åpne Bisys-søknader til behandlingId=$behandlingId" }

            opprettRevurderingsbarnOgSøknaderForNyeKravhavere(
                behandling,
                relevanteKravhavereIkkeSøknadsbarn,
                behandlerEnhet,
                request,
                erOppdateringAvBehandlingSomErIFF,
            )

            if (behandling.forholdsmessigFordeling == null) {
                behandling.forholdsmessigFordeling =
                    ForholdsmessigFordeling(
                        erHovedbehandling = true,
                        opprettetAvSaksbehandler = opprettetAvSaksbehandler ?: TokenUtils.hentSaksbehandlerIdent(),
                        oppprettetAvEnhet = request?.opprettetAvEnhet,
                    )
            }

            oppdaterGebyrDetaljerRollerIBehandling(behandling, relevanteKravhavere)
            oppdaterFFDetaljerPåSøknadsbarn(behandling, relevanteKravhavere, eksisterendeSøknadsbarn, originalBM, nøkkel)

            overføringService.giSakTilgangTilEnhet(behandling, behandlerEnhet)
            syncGebyrSøknadReferanse(behandling)
            lagreOgOppdaterGrunnlag(behandling, nyesteLøpendeBidragGrunnlag)
            behandlingService.sendOppdatertHendelse(behandling.id!!, false)
        } catch (e: Exception) {
            LOGGER.error {
                "Feil ved opprettelse/oppdatering av FF for behandlingId=$behandlingId. " +
                    "Transaksjonen rulles tilbake. Se secureLogger for detaljer."
            }
            secureLogger.error(e) { "Det skjedde en feil ved opprettelse eller oppdatering av FF for behandling $behandlingId" }
            rullTilbakeOpprettelseAvFF(behandlingId)
            throw e
        } finally {
            bbmConsumer.stoppSporingAvEndringer()
        }
    }

    /**
     * Ruller tilbake databaseendringene, men lagrer at opprettelsen feilet i egen transaksjon etter tilbakerulling.
     * Endringer gjort i BBM rulles tilbake manuelt ved å feilregistrere nye FF-søknader og tilbakestille behandlingsid.
     */
    private fun rullTilbakeOpprettelseAvFF(behandlingId: Long) {
        val endringer = bbmConsumer.stoppSporingAvEndringer()
        tilbakestillBehandlingsidISøknader(endringer.behandlingsid)
        tilbakestillBehandlerenhetISøknader(endringer.behandlerenhet)
        fjernSammenknytningHovedsøknad(behandlingId)
        if (transactionManager == null || !TransactionSynchronizationManager.isSynchronizationActive()) {
            behandlingRepository.markerOpprettelseAvFFFeilet(behandlingId)
            return
        }
        TransactionAspectSupport.currentTransactionStatus().setRollbackOnly()
        val markerFeiletINyTransaksjon =
            TransactionTemplate(transactionManager).apply {
                propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
            }
        TransactionSynchronizationManager.registerSynchronization(
            object : TransactionSynchronization {
                override fun afterCompletion(status: Int) {
                    markerFeiletINyTransaksjon.executeWithoutResult {
                        behandlingRepository.markerOpprettelseAvFFFeilet(behandlingId)
                    }
                }
            },
        )
    }

    fun feilregistrerNyeFFSøknader(
        behandlingId: Long,
        eksisterendeFFSøknadsider: Set<Long> = emptySet(),
    ) {
        try {
            if (behandlingRepository.erBehandlingSlettet(behandlingId) != true) {
                LOGGER.info { "Behandling $behandlingId er ikke slettet. Feilregistrerer derfor ikke noen søknader" }
                return
            }
            bbmConsumer
                .hentÅpneSøknaderForBehandling(behandlingId)
                .søknader
                .filter { it.behandlingStatusType.erÅpenStatus }
                .filter { it.behandlingstype.erForholdsmessigFordeling && !eksisterendeFFSøknadsider.contains(it.søknadsid) }
                .forEach {
                    try {
                        LOGGER.info { "Feilregistrerer FF-søknad ${it.søknadsid} for behandlingId=$behandlingId etter feilet opprettelse av FF" }
                        bbmConsumer.feilregistrerSøknad(FeilregistrerSøknadRequest(it.søknadsid))
                    } catch (e: Exception) {
                        LOGGER.error { "Klarte ikke å feilregistrere FF-søknad ${it.søknadsid} for behandlingId=$behandlingId" }
                        secureLogger.error(e) { "Klarte ikke å feilregistrere FF-søknad ${it.søknadsid} for behandlingId=$behandlingId" }
                    }
                }
        } catch (e: Exception) {
            LOGGER.error { "Klarte ikke å hente søknader for behandlingId=$behandlingId for å feilregistrere FF-søknader" }
            secureLogger.error(e) { "Klarte ikke å hente søknader for behandlingId=$behandlingId for å feilregistrere FF-søknader" }
        }
    }
    private fun fjernSammenknytningHovedsøknad(behandlingId: Long) {
        try {
            val behandling = behandlingRepository.findBehandlingById(behandlingId).get()
            bbmConsumer.fjernSammeknytningHovedsøknad(behandling.soknadsid!!)
        } catch (e: Exception) {
            LOGGER.error { "Klarte ikke å fjerne sammenknytning for hovedsøknad for behandlingId=$behandlingId" }
            secureLogger.error(e) { "Klarte ikke å fjerne sammenknytning for hovedsøknad for behandlingId=$behandlingId" }
        }
    }
    private fun tilbakestillBehandlerenhetISøknader(forrigeBehandlerenheter: Map<Long, String?>) {
        forrigeBehandlerenheter.forEach { (søknadsid, forrigeBehandlerenhet) ->
            if (forrigeBehandlerenhet == null) {
                LOGGER.warn { "Kan ikke tilbakestille behandlerenhet for søknad $søknadsid da forrige behandlerenhet er ukjent" }
                return@forEach
            }
            try {
                LOGGER.info { "Tilbakestiller behandlerenhet for søknad $søknadsid til $forrigeBehandlerenhet" }
                bbmConsumer.lagreBehandlerEnhet(OppdaterBehandlerenhetRequest(søknadsid, forrigeBehandlerenhet))
            } catch (e: Exception) {
                LOGGER.error { "Klarte ikke å tilbakestille behandlerenhet for søknad $søknadsid" }
                secureLogger.error(e) { "Klarte ikke å tilbakestille behandlerenhet for søknad $søknadsid" }
            }
        }
    }

    private fun tilbakestillBehandlingsidISøknader(endringer: List<OppdaterBehandlingsidRequest>) {
        endringer.reversed().forEach { endring ->
            val forrigeBehandlingsid = endring.eksisterendeBehandlingsid
            LOGGER.info { "Tilbakestiller behandlingsid for søknad ${endring.søknadsid} fra ${endring.nyBehandlingsid} til $forrigeBehandlingsid" }
            bbmConsumer.lagreBehandlingsid(
                OppdaterBehandlingsidRequest(
                    søknadsid = endring.søknadsid,
                    eksisterendeBehandlingsid = endring.nyBehandlingsid,
                    nyBehandlingsid = forrigeBehandlingsid,
                ),
            )
        }
    }

    @Transactional
    fun leggTilEllerSlettBarnFraBehandlingSomErIFF(request: OppdaterBarnFraFFRequest) = barnService.leggTilEllerSlettBarnFraBehandlingSomErIFF(request)

    /**
     * Nøkler for barn med gjeldende ident i stedet for den lagrede identen, slik at et søknadsbarn og en kravhaver som er samme
     * barn med ulike identer, gir samme nøkkel. Formatet er ellers det samme som `identStønadstypeNøkkel` og `distinctKey`.
     */
    class BarnNøkkel(
        private val gjeldendeIdent: (String) -> String,
    ) {
        fun søknadsbarn(rolle: Rolle) = "${gjeldendeIdent(rolle.ident!!)}_${rolle.stønadstype ?: rolle.behandling.stonadstype ?: "null"}"

        fun kravhaver(kravhaver: SakKravhaver) = "${gjeldendeIdent(kravhaver.kravhaver)}_${kravhaver.stønadstype ?: "null"}"

        /** Kravhaveren for [barn], også når kravhaveren og barnet har ulike identer for samme person. */
        fun finnKravhaver(
            kravhavere: Collection<SakKravhaver>,
            barn: Rolle,
        ) = kravhavere.find { erSammePerson(gjeldendeIdent(barn.ident!!), barn.stønadstype, gjeldendeIdent(it.kravhaver), it.stønadstype) }
    }

    private fun barnNøkkel(
        behandling: Behandling,
        kravhavere: Collection<SakKravhaver>,
    ): BarnNøkkel {
        val identer =
            (behandling.søknadsbarn.mapNotNull { it.ident } + kravhavere.map { it.kravhaver })
                .filter { it.isNotEmpty() && Ident(it).erPersonIdent() }
        if (identConsumer == null || identer.isEmpty()) return BarnNøkkel { it }
        val gjeldende = identConsumer.hentGjeldendeIdenter(identer)
        return BarnNøkkel { ident -> gjeldende[ident] ?: ident }
    }

    /**
     * Gir gjeldende ident for identene til rollene i behandlingen, partene i søknadene og [andreIdenter]. BBM og beløpshistorikken
     * kan ha en person på en annen ident enn rollen i behandlingen, og da må de regnes som samme person.
     */
    private fun gjeldendeIdent(
        behandling: Behandling,
        søknader: Collection<HentSøknad>,
        andreIdenter: Collection<String> = emptyList(),
    ): (String) -> String {
        val søknadsparter = søknader.flatMap { søknad -> søknad.partISøknadListe.mapNotNull { it.personident } }
        val identer =
            (behandling.roller.mapNotNull { it.ident } + søknadsparter + andreIdenter)
                .filter { it.isNotEmpty() && Ident(it).erPersonIdent() }
        if (identConsumer == null || identer.isEmpty()) return { it }
        val gjeldende = identConsumer.hentGjeldendeIdenter(identer)
        return { ident -> gjeldende[ident] ?: ident }
    }

    /** Samme rolle som [Rolle.erSammeRolle], men [ident] kan være en annen ident for samme person */
    private fun Rolle.erSammeRolle(
        ident: String,
        stønadstype: Stønadstype?,
        gjeldende: (String) -> String,
    ) = this.ident != null && erSammeRolle(this.ident!!, stønadstype) && gjeldende(this.ident!!) == gjeldende(ident)

    /** Løpende bidrag for barnet, også når beløpshistorikken har barnet på en annen ident enn rollen */
    internal fun finnLøpendeBidragForBarn(
        rolle: Rolle,
        løpendeBidraggsakerBP: List<LøpendeBidragSakPeriode>,
        gjeldende: (String) -> String,
    ) = løpendeBidraggsakerBP.find { rolle.erSammeRolle(it.kravhaver.verdi, it.type, gjeldende) }

    /** Identen rollen har i behandlingen hvis personen allerede er der med en annen ident, ellers identen fra søknaden */
    private fun Behandling.identIBehandling(
        ident: String,
        rolletype: Rolletype,
        gjeldende: (String) -> String,
        stønadstype: Stønadstype? = null,
    ): String = roller
        .find {
            it.rolletype == rolletype &&
                it.ident != null &&
                gjeldende(it.ident!!) == gjeldende(ident) &&
                (stønadstype == null || it.stønadstype == null || it.stønadstype == stønadstype)
        }?.ident ?: ident

    private fun finnEksisterendeSøknadsbarn(
        behandling: Behandling,
        reevaluerSøkndasbarn: Pair<String, Stønadstype?>?,
        nøkkel: BarnNøkkel,
    ): List<String> = behandling.søknadsbarn
        .filter {
            reevaluerSøkndasbarn == null ||
                (!reevaluerSøkndasbarn.erSamme(it.ident!!, it.stønadstype))
        }.map { nøkkel.søknadsbarn(it) }

    private fun leggTilManglendeSøknadsbarnIKravhavere(
        reevaluerSøkndasbarn: Pair<String, Stønadstype?>?,
        relevanteKravhavere: MutableSet<SakKravhaver>,
        behandling: Behandling,
    ) {
        if (reevaluerSøkndasbarn != null && relevanteKravhavere.none { reevaluerSøkndasbarn.erSamme(it.kravhaver, it.stønadstype) }) {
            val søknadsbarn = behandling.søknadsbarn.find { it.erSammeRolle(reevaluerSøkndasbarn.first, reevaluerSøkndasbarn.second) }
            relevanteKravhavere.add(
                SakKravhaver(
                    kravhaver = reevaluerSøkndasbarn.first,
                    stønadstype = reevaluerSøkndasbarn.second,
                    saksnummer = søknadsbarn!!.saksnummer,
                    bidragsmottaker = søknadsbarn.bidragsmottaker!!.ident,
                ),
            )
        }
    }

    private fun opprettRevurderingsbarnOgSøknaderForNyeKravhavere(
        behandling: Behandling,
        relevanteKravhavereIkkeSøknadsbarn: Set<SakKravhaver>,
        behandlerEnhet: String,
        request: OpprettFFRequest?,
        erOppdateringAvBehandlingSomErIFF: Boolean,
    ) {
        val bidragssakerBpUtenÅpenBehandling =
            relevanteKravhavereIkkeSøknadsbarn.filter {
                it.åpneSøknader.isEmpty() && it.åpneBehandlinger.isEmpty()
            }

        bidragssakerBpUtenÅpenBehandling
            .filter { !it.saksnummer.isNullOrEmpty() }
            .sortedByDescending { it.stønadstype }
            .groupBy { kravhaverSak ->
                val søktFomDato =
                    finnSøktFomDatoForKravhaver(
                        relevanteKravhavereIkkeSøknadsbarn,
                        kravhaverSak,
                        behandling,
                        request,
                    )
                Triple(kravhaverSak.saksnummer!!, kravhaverSak.stønadstype, søktFomDato)
            }.forEach { (saksnummerLøpendeBidrag, løpendebidragssaker) ->
                søknadService.opprettRollerOgRevurderingssøknadForSak(
                    behandling,
                    saksnummerLøpendeBidrag.first,
                    løpendebidragssaker,
                    behandlerEnhet,
                    saksnummerLøpendeBidrag.second,
                    saksnummerLøpendeBidrag.third,
                    erOppdateringAvBehandlingSomErIFF,
                )
            }
    }

    private fun oppdaterFFDetaljerPåSøknadsbarn(
        behandling: Behandling,
        relevanteKravhavere: Set<SakKravhaver>,
        eksisterendeSøknadsbarn: List<String>,
        originalBM: String?,
        nøkkel: BarnNøkkel,
    ) {
        val søknaderSøknadsbarn = relevanteKravhavere.filter { eksisterendeSøknadsbarn.contains(nøkkel.kravhaver(it)) }.toSet()

        behandling.søknadsbarn.forEach { barn ->
            if (barn.forholdsmessigFordeling == null) {
                val sakKravhaverSøknadsbarn = nøkkel.finnKravhaver(søknaderSøknadsbarn, barn)

                val søknadsdetaljer =
                    if (sakKravhaverSøknadsbarn != null) {
                        overføringService.overførÅpneBehandlingerOgSøknaderSøknadsbarn(sakKravhaverSøknadsbarn, behandling)
                        val søknader =
                            sakKravhaverSøknadsbarn.åpneSøknader
                                .filter { it.søknadsid != behandling.soknadsid }
                                .map { it.tilForholdsmessigFordelingSøknad() }
                        val behandlinger =
                            sakKravhaverSøknadsbarn.åpneBehandlinger
                                .filter { it.id != behandling.id && it.soknadsid != behandling.soknadsid }
                                .map { it.tilFFBarnDetaljer() }
                        søknader + behandlinger
                    } else {
                        emptyList()
                    } + behandling.tilFFBarnDetaljer()

                val løpendeBidrag = behandling.finnSistePeriodeLøpendePeriodeInnenforSøktFomDato(barn)
                barn.forholdsmessigFordeling =
                    ForholdsmessigFordelingRolle(
                        delAvOpprinneligBehandling = true,
                        tilhørerSak = behandling.saksnummer,
                        behandlingsid = behandling.id,
                        behandlerenhet = behandling.behandlerEnhet,
                        bidragsmottaker = originalBM,
                        erRevurdering = false,
                        søknader = søknadsdetaljer.toMutableSet(),
                        løperBidragFra = løpendeBidrag?.periode?.fom,
                        løperBidragTil = løpendeBidrag?.periode?.til,
                        harLøpendeBidrag = løpendeBidrag?.løperBidragEtterDato(behandling.finnBeregnTilDato().toYearMonth()) == true,
                    )
            }
        }
    }

    private fun oppdaterGebyrDetaljerRollerIBehandling(
        behandling: Behandling,
        relevanteKravhavere: Set<SakKravhaver>,
    ) {
        behandling.roller.forEach { rolle ->
            val sakKravhavere =
                relevanteKravhavere.filter {
                    rolle.rolletype == Rolletype.BIDRAGSPLIKTIG ||
                        it.kravhaver == rolle.ident ||
                        it.bidragsmottaker == rolle.ident
                }

            val gebyrDetaljerRolle =
                if (sakKravhavere.isNotEmpty()) {
                    val gebyrFraBehandlinger =
                        sakKravhavere.flatMap {
                            it.åpneBehandlinger
                                .filter { it.id != behandling.id && it.soknadsid != behandling.soknadsid }
                                .flatMap { it.roller.find { it.erSammeRolle(rolle) }?.gebyrSøknader ?: emptySet() }
                        }
                    val gebyrFraSøknader =
                        sakKravhavere.flatMap {
                            it.åpneSøknader
                                .filter { it.søknadsid != behandling.soknadsid }
                                .mapNotNull {
                                    val rolleISøknad =
                                        it.partISøknadListe.find { ps ->
                                            rolle.erSammeRolle(ps.personident!!, it.behandlingstema.tilStønadstype())
                                        }
                                    if (rolleISøknad != null && rolleISøknad.gebyr) {
                                        GebyrRolleSøknad(
                                            søknadsid = it.søknadsid,
                                            saksnummer = it.saksnummer,
                                            referanse = rolleISøknad.referanseGebyr,
                                            manueltOverstyrtGebyr = null,
                                        )
                                    } else {
                                        null
                                    }
                                }
                        }
                    gebyrFraSøknader + gebyrFraBehandlinger
                } else {
                    emptyList()
                }

            if (rolle.rolletype == Rolletype.BIDRAGSPLIKTIG && sakKravhavere.isNotEmpty()) {
                val søknader =
                    sakKravhavere.flatMap { it.åpneBehandlinger.map { it.tilFFBarnDetaljer() } } +
                        sakKravhavere.flatMap { it.åpneSøknader.map { it.tilForholdsmessigFordelingSøknad() } }
                if (rolle.forholdsmessigFordeling == null) {
                    rolle.forholdsmessigFordeling = behandling.tilFFDetaljerBP()
                }
                rolle.forholdsmessigFordeling!!.søknader.addAll(søknader.toMutableSet())
                LOGGER.info { "Legger til ${søknader.size} søknader for bidragspliktig rolleId=${rolle.id}" }
                secureLogger.info { "Legger til $søknader for bidragspliktig ${rolle.ident}" }
            }
            LOGGER.info {
                "Legger til ${gebyrDetaljerRolle.size} gebyrsøknader for rolleId=${rolle.id}, rolletype=${rolle.rolletype}"
            }
            secureLogger.info { "Legger til gebyrdetaljer $gebyrDetaljerRolle for ${rolle.ident} - ${rolle.rolletype}" }

            rolle.leggTilGebyr(gebyrDetaljerRolle)
        }
    }

    private fun syncGebyrSøknadReferanse(behandling: Behandling) {
        behandling.roller.forEach { rolle ->
            rolle.hentEllerOpprettGebyr().gebyrSøknader.forEach { gebyrSøknad ->
                if (gebyrSøknad.referanse.isNullOrEmpty()) {
                    val søknad = bbmConsumer.hentSøknad(gebyrSøknad.søknadsid)
                    gebyrSøknad.referanse =
                        søknad
                            ?.søknad
                            ?.partISøknadListe
                            ?.find { rolle.erSammeRolle(it.personident!!, søknad.søknad.behandlingstema.tilStønadstype()) }
                            ?.referanseGebyr
                }
            }
        }
    }

    internal fun lagreOgOppdaterGrunnlag(
        behandling: Behandling,
        nyesteLøpendeBidragGrunnlag: List<LøpendeBidragGrunnlagForholdsmessigFordeling>,
    ) {
        kravhaverService.opprettGrunnlagLøpendeBidrag(behandling, nyesteLøpendeBidragGrunnlag)
        // Tving ny grunnlagsinnhenting slik at nye roller (bidragsmottaker og barn) får hentet inn grunnlag selv om grunnlag ble nylig ble innhentet for behandlingen.
        behandling.grunnlagSistInnhentet = null
        grunnlagService.oppdatereGrunnlagForBehandling(behandling)
        oppdaterBehandlingEtterOppdatertRoller(
            behandling,
            underholdService,
            virkningstidspunktService,
            behandling.søknadsbarn.map { it.tilOpprettRolleDto() },
            emptyList(),
        )
    }

    fun skalSynkronisereFF(behandling: Behandling): Boolean = behandling.erIForholdsmessigFordeling &&
        !behandling.erVedtakFattet &&
        behandling.vedtakDetaljer == null &&
        foretaNySynkroniseringAvFF(behandling, grenseSynkroniserFF.toLong())

    private fun foretaNySynkroniseringAvFF(
        behandling: Behandling,
        antallMinutter: Long,
    ): Boolean {
        val ffSistSynkronisert = behandling.metadata?.getFFSistSynkronisert() ?: return true
        return LocalDateTime.now().minusMinutes(antallMinutter) > ffSistSynkronisert
    }

    /** Opprett forholdsmessig fordeling objekt for rolle hvis det mangler
     *  Dette er en feilhåndtering hvis det av en eller annen grunn har feilet i opprettelse av FF og det ikke har blitt håndtert riktig
     * */
    private fun opprettForholdsmessigFordelingForRollerSomDetManglerFor(
        behandling: Behandling,
        alleSøknaderRelevantForBehandling: List<HentSøknad>,
    ) {
        val alleSaker = alleSøknaderRelevantForBehandling.map { it.saksnummer }.distinct()
        val alleSakerDetaljer = mutableListOf<BidragssakDto>()
        var sakerDetaljerHentet = false
        behandling.roller.filter { it.forholdsmessigFordeling == null }.forEach { rolle ->
            val ident = rolle.ident ?: return@forEach
            if (!sakerDetaljerHentet) {
                // Ikke hent sak hvis ikke nødvendig for å unngå unødvendig nettverkskall
                sakerDetaljerHentet = true
                alleSakerDetaljer.addAll(alleSaker.mapNotNull { hentSak(it) })
            }
            val sakRolle = alleSakerDetaljer.find { sak -> sak.roller.any { it.fødselsnummer?.verdi == ident } } ?: return@forEach
            val sakBm = sakRolle.roller.find { it.type == Rolletype.BIDRAGSMOTTAKER }
            rolle.forholdsmessigFordeling = ForholdsmessigFordelingRolle(
                delAvOpprinneligBehandling = true,
                tilhørerSak = sakRolle.saksnummer.verdi,
                behandlingsid = behandling.id,
                behandlerenhet = sakRolle.eierfogd.verdi,
                bidragsmottaker = sakBm?.fødselsnummer?.verdi,
                erRevurdering = false,
                søknader = mutableSetOf(),
            )
        }
    }

    fun synkroniserSøknadsbarnOgRevurderingsbarnForFFBehandling(
        behandling: Behandling,
        ignorerSynkTimer: Boolean = false,
    ): Boolean {
        if (!behandling.erIForholdsmessigFordeling) return false
        if (!ignorerSynkTimer && !foretaNySynkroniseringAvFF(behandling, grenseSynkroniserFF.toLong())) return false
        val erVedtakFattet = behandling.erVedtakFattet || behandling.vedtakDetaljer != null
        if (erVedtakFattet) return false

        val løpendeBidraggsakerBP =
            kravhaverService.hentSisteLøpendeStønader(Personident(behandling.bidragspliktig!!.ident!!), behandling.finnBeregningsperiode())

        grunnlagService.lagreBeløpshistorikkGrunnlag(behandling)
        grunnlagService.lagreBeløpshistorikkFraOpprinneligVedtakstidspunktGrunnlag(behandling)

        val alleSøknaderRelevantForBehandling =
            kravhaverService.hentÅpneSøknader(
                behandling.bidragspliktig!!.ident!!,
                behandling.behandlingstypeForFF,
                behandling.omgjøringsdetaljer,
            )

        opprettForholdsmessigFordelingForRollerSomDetManglerFor(behandling, alleSøknaderRelevantForBehandling)

        // Feilhåndtering hvis opprettelse av FF feilet
        if (behandling.metadata?.getOpprettelseEllerOppdateringAvFFFeilet() == true) {
            oppdaterFFDetaljerPåSøknadsbarn(behandling, emptySet(), emptyList(), null, BarnNøkkel { it })
            val nyesteLøpendeBidragGrunnlag = sjekkBeregningKreverForholdsmessigFordeling(behandling, maskerSensitivInfo = false).løpendeBidragBarn
            val behandlerEnhet = kravhaverService.finnEnhetForBarnIBehandling(behandling)
            overføringService.giSakTilgangTilEnhet(behandling, behandlerEnhet)
            syncGebyrSøknadReferanse(behandling)
            lagreOgOppdaterGrunnlag(behandling, nyesteLøpendeBidragGrunnlag)
            behandlingRepository.resetOpprettelseAvFFFeilet(requireNotNull(behandling.id))
        }

        val søknaderKnyttetTilBehandling =
            if (behandling.erKlageEllerOmgjøring) klageService.knyttSøknaderUtenBehandlingsidTilBehandling(behandling) else emptyList()
        leggTilManglendeBarnFraSøknaderIBehandling(behandling, løpendeBidraggsakerBP, søknaderKnyttetTilBehandling)

        val gjeldende = gjeldendeIdent(behandling, alleSøknaderRelevantForBehandling, løpendeBidraggsakerBP.map { it.kravhaver.verdi })
        behandling.søknadsbarn.forEach { rolle ->
            val løpendeBidrag = finnLøpendeBidragForBarn(rolle, løpendeBidraggsakerBP, gjeldende)

            rolle.forholdsmessigFordeling?.let {
                it.løperBidragFra = løpendeBidrag?.periodeFra
                it.løperBidragTil = løpendeBidrag?.periodeTil
                it.harLøpendeBidrag =
                    løpendeBidrag?.løperBidragEtterDato(behandling.finnBeregnTilDato().toYearMonth()) ?: false
            }
        }

        oppdaterSøknadStatuserForAlleRoller(behandling)
        slettDuplikatForholdsmessigFordelingSøknader(behandling)
        fjernGebyrForFeilregistrerteSøknader(behandling)
        if (behandling.erKlageEllerOmgjøring) {
            klageService.korrigerHovedsøknad(behandling)
            klageService.korrigerKlagesøknader(behandling)
            opprettSøknaderForKlageEllerOmgjøring(behandling, behandling.soknadsid!!)
            søknadService.knyttSammenManglendeSøknadsknytningerIBehandling(behandling)
            barnService.fjernSakerUtenSøknadsbarn(behandling)
            behandling.oppdaterFFSistSynkronisert()
            return true
        }

        leggTilRollerFraRelevanteSøknaderSomIkkeErIBehandling(behandling, alleSøknaderRelevantForBehandling, gjeldende)

        behandling.søknadsbarn.forEach { rolle ->
            sjekkOgSynkroniserSøknadsstatusForBarn(rolle, behandling, løpendeBidraggsakerBP, alleSøknaderRelevantForBehandling, gjeldende)
        }

        // Feilhåndtering, lagre rolle på PA hvis det er opprettet rolle. Bør ikke kunne opprette "midlertidlig" PA for en barn som er i behandlingen
        behandling.privatAvtale.filter { it.rolle == null }.forEach {
            val eksisterendeRolle = behandling.roller.find { r -> r.erSammeRolle(it.personIdent!!, it.stønadstype) }
            if (eksisterendeRolle != null) {
                it.rolle = eksisterendeRolle
                it.person = null
            }
        }

        val hovedsøknad = bbmConsumer.hentSøknad(behandling.soknadsid!!)
        if (hovedsøknad != null && hovedsøknad.søknad.behandlingStatusType == BehandlingStatusType.AVBRUTT) {
            søknadService.endreHovedsøknadIFFEtterHovedsøknadBleSlettet(behandling, hovedsøknad.søknad.søknadsid)
        }

        søknadService.knyttSammenManglendeSøknadsknytningerIBehandling(behandling)
        barnService.fjernSakerUtenSøknadsbarn(behandling)

        behandling.oppdaterFFSistSynkronisert()
        return true
    }

    /**
     * Feilhåndtering: Fjerner gebyrsøknader (for BP, BM og barn) som tilhører søknader som er feilregistrert i BBM.
     * Søknaden regnes som feilregistrert hvis den er avbrutt eller alle barn i søknaden er feilregistrert.
     * Gebyr fjernes ikke hvis søknaden ikke kan hentes fra BBM.
     */
    internal fun fjernGebyrForFeilregistrerteSøknader(behandling: Behandling) {
        behandling.roller
            .flatMap { rolle -> rolle.gebyrSøknader.map { it.søknadsid } }
            .distinct()
            .forEach { søknadsid ->
                val søknad =
                    try {
                        bbmConsumer.hentSøknad(søknadsid)?.søknad ?: return@forEach
                    } catch (e: Exception) {
                        LOGGER.warn { "Kunne ikke hente søknad $søknadsid fra BBM. Beholder gebyrsøknaden." }
                        secureLogger.warn(e) { "Feil ved henting av gebyrsøknad $søknadsid fra BBM" }
                        return@forEach
                    }
                val erFeilregistrert =
                    søknad.behandlingStatusType == BehandlingStatusType.AVBRUTT ||
                        søknad.barnAlle.let { barn -> barn.isNotEmpty() && barn.all { it.behandlingstatus?.erFeilregistrert == true } }
                if (!erFeilregistrert) return@forEach
                val roller = behandling.fjernGebyrForSøknad(søknadsid)
                LOGGER.info {
                    "Fjernet gebyrsøknad for feilregistrert søknad $søknadsid fra ${roller.map { it.rolletype }} i behandling ${behandling.id}"
                }
            }
    }

    /**
     * Feilhåndtering: Sørger for at barn under behandling i åpne søknader knyttet til behandlingen finnes i behandlingen.
     * - Barn i FF-søknad legges til som revurderingsbarn med samme søkt fom dato som i FF-søknaden.
     *   Dette kan skje hvis feks systemet har opprettet FF søknad men det skjedde en feil ved opprettelse av rolle i behandlingen
     * - Barn i andre søknader (feks opprettet av saksbehandler) legges til som søknadsbarn
     *
     * @param søknaderKnyttetTilBehandling søknader som nettopp er knyttet til behandlingen og derfor kanskje ikke returneres fra BBM ennå
     */
    internal fun leggTilManglendeBarnFraSøknaderIBehandling(
        behandling: Behandling,
        løpendeBidraggsakerBP: List<LøpendeBidragSakPeriode>,
        søknaderKnyttetTilBehandling: List<HentSøknad> = emptyList(),
    ) {
        val (åpneFFSøknader, åpneAndreSøknader) =
            (bbmConsumer.hentÅpneSøknaderForBehandling(behandling.id!!).søknader + søknaderKnyttetTilBehandling)
                .filter { it.behandlingStatusType.erÅpenStatus }
                .distinctBy { it.søknadsid }
                .partition { it.behandlingstype.erForholdsmessigFordeling }

        val gjeldende = gjeldendeIdent(behandling, åpneFFSøknader + åpneAndreSøknader)
        leggTilRollerFraRelevanteSøknaderSomIkkeErIBehandling(behandling, åpneAndreSøknader, gjeldende)

        val nyeRevurderingsbarn = mutableListOf<Rolle>()
        åpneFFSøknader.forEach { søknad ->
            val stønadstype = søknad.behandlingstema.tilStønadstype() ?: Stønadstype.BIDRAG
            val manglendeBarn =
                søknad.parterUnderBehandling
                    .mapNotNull { it.personident }
                    .filter { ident -> behandling.roller.none { it.erSammeRolle(ident, stønadstype, gjeldende) } }
            if (manglendeBarn.isEmpty()) return@forEach

            val søknadsdetaljer = søknad.tilForholdsmessigFordelingSøknad()
            val bmIdent =
                søknad.partISøknadListe.find { it.rolletype == Rolletype.BIDRAGSMOTTAKER }?.personident
                    ?.let { behandling.identIBehandling(it, Rolletype.BIDRAGSMOTTAKER, gjeldende) }
                    ?: behandling.finnBidragsmottakerForSak(søknad.saksnummer)?.ident
            val ffDetaljer =
                ForholdsmessigFordelingRolle(
                    delAvOpprinneligBehandling = false,
                    erRevurdering = true,
                    tilhørerSak = søknad.saksnummer,
                    behandlerenhet = søknadsdetaljer.enhet,
                    bidragsmottaker = bmIdent,
                    revurderingsdatoVedOpprettelseAvFF = søknad.søknadFomDato,
                    søknader = mutableSetOf(),
                )

            manglendeBarn.forEach { barnIdent ->
                val løpendeBidrag = løpendeBidraggsakerBP.find { it.kravhaver.verdi == barnIdent && it.type == stønadstype }
                val partISøknad = søknad.finnPartISøknad(barnIdent, Rolletype.BARN)
                LOGGER.info {
                    "Legger til manglende revurderingsbarn fra FF-søknad ${søknad.søknadsid} i behandling ${behandling.id} " +
                        "med søkt fom dato ${søknad.søknadFomDato}"
                }
                nyeRevurderingsbarn.add(
                    opprettEllerOppdaterRolle(
                        behandling,
                        Rolletype.BARN,
                        barnIdent,
                        stønadstype = stønadstype,
                        harGebyrSøknad = søknad.tilGebyrRolleSøknad(partISøknad),
                        innbetaltBeløp = partISøknad?.innbetaltBeløp,
                        innkrevesFraDato = if (søknad.innkreving) løpendeBidrag?.periodeFra else null,
                        medInnkreving = søknad.innkreving,
                        opphørsdato = løpendeBidrag?.periodeTil,
                        ffDetaljer = ffDetaljer.copy(søknader = mutableSetOf(søknadsdetaljer.copy())),
                    ),
                )
            }

            if (bmIdent != null) leggTilBidragsmottakerFraSøknad(behandling, søknad, bmIdent, ffDetaljer)
            behandling.bidragspliktig?.let { bp ->
                if (bp.forholdsmessigFordeling == null) bp.forholdsmessigFordeling = behandling.tilFFDetaljerBP()
                val ff = bp.forholdsmessigFordeling!!
                if (ff.søknader.none { it.søknadsid == søknad.søknadsid }) ff.søknader.add(søknadsdetaljer.copy())
                bp.leggTilGebyrHvisMangler(søknad.tilGebyrRolleSøknad(søknad.finnPartISøknad(bp.ident, Rolletype.BIDRAGSPLIKTIG)))
            }
        }

        if (nyeRevurderingsbarn.isNotEmpty()) {
            oppdaterBehandlingEtterOppdatertRoller(
                behandling,
                underholdService,
                virkningstidspunktService,
                nyeRevurderingsbarn.map { it.tilOpprettRolleDto() },
                emptyList(),
            )
        }
    }

    /** Oppretter BM fra søknaden hvis den mangler, og knytter søknaden og eventuell gebyrsøknad til BM */
    private fun leggTilBidragsmottakerFraSøknad(
        behandling: Behandling,
        søknad: HentSøknad,
        bmIdent: String,
        ffDetaljer: ForholdsmessigFordelingRolle,
    ): Rolle {
        val søknadsdetaljer = søknad.tilForholdsmessigFordelingSøknad()
        val bm =
            opprettEllerOppdaterRolle(
                behandling,
                Rolletype.BIDRAGSMOTTAKER,
                bmIdent,
                ffDetaljer = ffDetaljer.copy(søknader = mutableSetOf(søknadsdetaljer.copy())),
            )
        bm.forholdsmessigFordeling?.let { ff ->
            if (ff.søknader.none { it.søknadsid == søknad.søknadsid }) ff.søknader.add(søknadsdetaljer.copy())
        }
        bm.leggTilGebyrHvisMangler(søknad.tilGebyrRolleSøknad(søknad.finnPartISøknad(bmIdent, Rolletype.BIDRAGSMOTTAKER)))
        return bm
    }

    private fun HentSøknad.finnPartISøknad(
        ident: String?,
        rolletype: Rolletype,
    ) = partISøknadListe.find { it.personident == ident && it.rolletype == rolletype }

    private fun HentSøknad.tilGebyrRolleSøknad(partISøknad: PartISøknad?) = partISøknad?.takeIf { it.gebyr }?.let {
        GebyrRolleSøknad(saksnummer = saksnummer, søknadsid = søknadsid, referanse = it.referanseGebyr)
    }

    /** Legger til gebyrsøknad hvis rollen ikke allerede har gebyr for søknaden, slik at eksisterende overstyring beholdes */
    private fun Rolle.leggTilGebyrHvisMangler(gebyrSøknad: GebyrRolleSøknad?) {
        if (gebyrSøknad == null) return
        val gebyr = hentEllerOpprettGebyr()
        if (gebyr.gebyrSøknader.none { it.søknadsid == gebyrSøknad.søknadsid }) gebyr.gebyrSøknader.add(gebyrSøknad)
        this.gebyr = gebyr
        harGebyrsøknad = true
    }

    private fun Behandling.oppdaterFFSistSynkronisert() {
        behandlingRepository.lagreMetadataObjekt(
            behandlingId = checkNotNull(id),
            metadataKey = FF_SIST_SYNKRONISERT,
            jsonValue = LocalDateTime.now().toString(),
        )
    }

    @Transactional
    fun oppdaterSøknadStatuserForAlleRoller(behandling: Behandling) {
        søknadService.oppdaterSøknadStatuserForAlleRoller(behandling)
    }

    @Transactional
    fun slettDuplikatForholdsmessigFordelingSøknader(behandling: Behandling) {
        søknadService.slettDuplikatForholdsmessigFordelingSøknader(behandling)
    }

    fun sjekkOgSynkroniserSøknadsstatusForBarn(
        rolle: Rolle,
        behandling: Behandling,
        løpendeBidraggsakerBP: List<LøpendeBidragSakPeriode>,
        alleSøknaderRelevantForBehandling: List<HentSøknad>,
        gjeldende: (String) -> String = { it },
    ) {
        val ffDetaljer = rolle.forholdsmessigFordeling ?: return
        val beløpshistorikk = finnLøpendeBidragForBarn(rolle, løpendeBidraggsakerBP, gjeldende)
        val løperBidrag =
            beløpshistorikk?.løperBidragEtterDato(
                behandling.finnBeregnTilDato().toYearMonth(),
            ) ?: false

        val eldsteSøknad = rolle.forholdsmessigFordeling!!.eldsteSøknad
        val erMedInnkreving =
            (eldsteSøknad != null && eldsteSøknad.innkreving) || rolle.innkrevingstype == Innkrevingstype.MED_INNKREVING
        if (!erMedInnkreving && løperBidrag) {
            barnService.oppdaterBarnEtterInnkrevingsvedtak(behandling, PersonStønad(rolle.personident, rolle.stønadstype))
        }
        if (erMedInnkreving && rolle.innkrevingstype == Innkrevingstype.UTEN_INNKREVING) {
            rolle.innkrevingstype = Innkrevingstype.MED_INNKREVING
        }

        if (erMedInnkreving && !løperBidrag && rolle.erRevurderingsbarn) {
            barnService.oppdaterRevurderingsbarnFraInnkrevingTilUtenInnkreving(behandling, rolle)
            rolle.innkrevingstype = Innkrevingstype.UTEN_INNKREVING
        }

        val lagretSøknader = ffDetaljer.søknader
        val søknaderForBarn = søknadService.finnApneSoknaderForBarn(alleSøknaderRelevantForBehandling, rolle, gjeldende)
        val åpneSøknaderIkkeFF = søknaderForBarn.filter { !it.behandlingstype.erForholdsmessigFordeling }
        val åpneSøknaderFF = søknaderForBarn.filter { it.behandlingstype.erForholdsmessigFordeling }

        sjekkOgOppdaterStatusPåRevurderingOgSøknadsbarn(
            åpneSøknaderIkkeFF = åpneSøknaderIkkeFF,
            rolle = rolle,
            behandling = behandling,
            åpneSøknaderFF = åpneSøknaderFF,
            lagretSøknader = lagretSøknader,
        )
    }

    // ═══════════════════════════════════════════════════════════════════
    // region Status-overganger barn (søknadsbarn ↔ revurderingsbarn)
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Avgjør om et barn skal være søknadsbarn eller revurderingsbarn basert på åpne søknader.
     * Kaller direkte opprettEllerOppdaterForholdsmessigFordeling uten lambda-indirektion.
     */
    private fun sjekkOgOppdaterStatusPåRevurderingOgSøknadsbarn(
        åpneSøknaderIkkeFF: List<HentSøknad>,
        rolle: Rolle,
        behandling: Behandling,
        åpneSøknaderFF: List<HentSøknad>,
        lagretSøknader: MutableSet<ForholdsmessigFordelingSøknadBarn>,
    ) {
        if (behandling.erKlageEllerOmgjøring) {
            if (rolle.erRevurderingsbarn && åpneSøknaderFF.isEmpty()) {
                LOGGER.info {
                    "Barn rolleId=${rolle.id} i behandling ${behandling.id} er markert som revurderingsbarn men har ingen åpne FF søknader. " +
                        "Oppretter eller legger til i eksisterende FF søknad"
                }
                secureLogger.info {
                    "Barn ${rolle.ident} i behandling ${behandling.id} er markert som revurderingsbarn men har ingen åpne FF søknader"
                }
                håndterBarnSomSkalVæreRevurderingsbarn(behandling, rolle, lagretSøknader)
            }
            return
        }

        if (åpneSøknaderIkkeFF.isNotEmpty() && rolle.erRevurderingsbarn) {
            håndterBarnSomSkalVæreSøknadsbarn(behandling, rolle, åpneSøknaderIkkeFF.first())
        } else if (åpneSøknaderFF.isNotEmpty() && !rolle.erRevurderingsbarn) {
            barnService.feilregistrerBarnFraFFSøknad(rolle)
        } else if (!rolle.erRevurderingsbarn && åpneSøknaderIkkeFF.isEmpty()) {
            if (rolle.harLøpendeBidragFørOpphørEllerLøpende()) {
                LOGGER.info {
                    "Barn rolleId=${rolle.id} i behandling ${behandling.id} er ikke markert som revurderingsbarn men har ingen åpne søknader. " +
                        "Oppretter eller legger til i eksisterende FF søknad og endrer barnet til revurderingsbarn"
                }
                secureLogger.info {
                    "Barn ${rolle.ident} i behandling ${behandling.id} er ikke markert som revurderingsbarn men har ingen åpne søknader"
                }
                håndterBarnSomSkalVæreRevurderingsbarn(behandling, rolle, lagretSøknader)
            } else {
                barnService.slettSøknadsbarnUtenÅpenSøknad(behandling, rolle)
            }
        } else if (
            rolle.erRevurderingsbarn &&
            åpneSøknaderFF.isEmpty() &&
            åpneSøknaderIkkeFF.isEmpty() &&
            rolle.harLøpendeBidragFørOpphørEllerLøpende()
        ) {
            LOGGER.info {
                "Barn rolleId=${rolle.id} i behandling ${behandling.id} er markert som revurderingsbarn men har ingen åpne FF søknader. " +
                    "Oppretter eller legger til i eksisterende FF søknad"
            }
            secureLogger.info {
                "Barn ${rolle.ident} i behandling ${behandling.id} er markert som revurderingsbarn men har ingen åpne FF søknader"
            }
            håndterBarnSomSkalVæreRevurderingsbarn(behandling, rolle, lagretSøknader)
        } else if (rolle.erRevurderingsbarn && !rolle.harLøpendeBidragFørOpphørEllerLøpende()) {
            barnService.slettRevurderingsbarn(behandling, rolle)
        }
    }

    private fun håndterBarnSomSkalVæreSøknadsbarn(
        behandling: Behandling,
        rolle: Rolle,
        førsteSøknad: HentSøknad,
    ) {
        barnService.leggTilEllerSlettBarnFraBehandlingSomErIFF(
            OppdaterBarnFraFFRequest(
                rollerSomSkalLeggesTilDto = listOf(rolle.tilOpprettRolleDto()),
                behandling = behandling,
                medInnkreving = førsteSøknad.innkreving,
                søktFraDato = førsteSøknad.søknadFomDato,
                stønadstype = førsteSøknad.behandlingstema.tilStønadstype(),
                behandlerenhet = førsteSøknad.behandlerenhet!!,
                søknadsid = førsteSøknad.søknadsid,
                saksnummer = førsteSøknad.saksnummer,
            ),
        )
    }

    private fun håndterBarnSomSkalVæreRevurderingsbarn(
        behandling: Behandling,
        rolle: Rolle,
        lagretSøknader: MutableSet<ForholdsmessigFordelingSøknadBarn>,
    ) {
        val sisteFfSøknad = finnSisteFFSøknad(lagretSøknader)
        val aktivFfSøknad = finnAktivFFSøknad(lagretSøknader)

        val søknadSomSkalBeholdes =
            when {
                aktivFfSøknad != null -> {
                    rolle.forholdsmessigFordeling?.erRevurdering = true
                    aktivFfSøknad
                }

                sisteFfSøknad == null -> {
                    opprettFfSøknadForRevurderingsbarn(behandling, rolle, lagretSøknader)
                }

                else -> {
                    opprettEllerGjenopprettFfSøknadForRevurderingsbarn(
                        behandling = behandling,
                        rolle = rolle,
                        lagretSøknader = lagretSøknader,
                        referanseSøknad = sisteFfSøknad,
                    )
                }
            }

        feilregistrerAndreSøknader(lagretSøknader, søknadSomSkalBeholdes, behandling, rolle)
    }

    private fun leggTilRollerFraRelevanteSøknaderSomIkkeErIBehandling(
        behandling: Behandling,
        alleSøknaderRelevantForBehandling: List<HentSøknad>,
        gjeldende: (String) -> String = { it },
    ) {
        val alleIdenterIBehandling = behandling.roller.mapNotNull { rolle -> rolle.ident?.let { gjeldende(it) to rolle.stønadstype } }.toSet()
        val alleRollerRelevantSomIkkeErIBehandling =
            alleSøknaderRelevantForBehandling
                .flatMap { søknad ->
                    søknad.parterUnderBehandling
                        .filter { it.rolletype != Rolletype.BIDRAGSPLIKTIG }
                        .map { ps -> PersonStønad(Personident(ps.personident!!), søknad.behandlingstema.tilStønadstype()) }
                }.distinct()
                .filter { !alleIdenterIBehandling.contains(gjeldende(it.personident!!.verdi) to it.stønadstype) }

        alleRollerRelevantSomIkkeErIBehandling.forEach { rolle ->
            val søknad =
                alleSøknaderRelevantForBehandling.find { søknad ->
                    søknad.parterUnderBehandling.any { ps ->
                        rolle.personident!!.verdi == ps.personident &&
                            (rolle.stønadstype == null || rolle.stønadstype == søknad.behandlingstema.tilStønadstype())
                    }
                }!!
            // parterUnderBehandling inneholder bare barn, så BM må hentes fra alle parter i søknaden
            val bmIdent =
                søknad.partISøknadListe
                    .find { it.rolletype == Rolletype.BIDRAGSMOTTAKER }
                    ?.personident
                    ?.let { behandling.identIBehandling(it, Rolletype.BIDRAGSMOTTAKER, gjeldende) }
            if (bmIdent != null && behandling.roller.none { it.rolletype == Rolletype.BIDRAGSMOTTAKER && it.ident == bmIdent }) {
                val søknadsdetaljer = søknad.tilForholdsmessigFordelingSøknad()
                LOGGER.info {
                    "Legger til manglende bidragsmottaker fra søknad ${søknad.søknadsid} i sak ${søknad.saksnummer} i behandling ${behandling.id}"
                }
                leggTilBidragsmottakerFraSøknad(
                    behandling,
                    søknad,
                    bmIdent,
                    ForholdsmessigFordelingRolle(
                        delAvOpprinneligBehandling = true,
                        behandlingsid = behandling.id,
                        erRevurdering = false,
                        tilhørerSak = søknad.saksnummer,
                        behandlerenhet = søknadsdetaljer.enhet,
                        bidragsmottaker = bmIdent,
                        søknader = mutableSetOf(),
                    ),
                )
            }
            barnService.leggTilEllerSlettBarnFraBehandlingSomErIFF(
                OppdaterBarnFraFFRequest(
                    behandling = behandling,
                    søknadsid = søknad.søknadsid,
                    saksnummer = søknad.saksnummer,
                    bmIdent = bmIdent,
                    søktFraDato = søknad.søknadFomDato,
                    stønadstype = søknad.behandlingstema.tilStønadstype(),
                    søknadsdetaljer = søknad.tilForholdsmessigFordelingSøknad(),
                    rollerSomSkalLeggesTilDto =
                    søknad.parterUnderBehandling.map {
                        OpprettRolleDto(
                            rolletype = it.rolletype,
                            fødselsdato = hentPersonFødselsdato(it.personident!!),
                            // Identen til rollen i behandlingen, hvis barnet er der på en annen ident, slik at barnet ikke legges til på nytt.
                            ident = Personident(behandling.identIBehandling(it.personident!!, it.rolletype, gjeldende, søknad.behandlingstema.tilStønadstype())),
                            behandlingstema = søknad.behandlingstema,
                        )
                    },
                ),
            )
        }
    }

    private fun opprettEllerGjenopprettFfSøknadForRevurderingsbarn(
        behandling: Behandling,
        rolle: Rolle,
        lagretSøknader: MutableSet<ForholdsmessigFordelingSøknadBarn>,
        referanseSøknad: ForholdsmessigFordelingSøknadBarn,
    ): ForholdsmessigFordelingSøknadBarn {
        val nyEllerEksisterendeSøknad =
            søknadService.leggTilEllerOpprettSøknadForRevurderingsbarn(
                behandling,
                rolle.ident!!,
                rolle.stønadstype,
                referanseSøknad.saksnummer ?: rolle.forholdsmessigFordeling!!.tilhørerSak,
                referanseSøknad.søknadFomDato ?: LocalDate.now().plusMonths(1).withDayOfMonth(1),
                rolle.innkrevingstype == Innkrevingstype.MED_INNKREVING,
            )

        val eksisterendeSøknad = lagretSøknader.find { it.søknadsid == nyEllerEksisterendeSøknad.søknadsid }
        val søknadSomSkalBeholdes =
            if (eksisterendeSøknad != null) {
                eksisterendeSøknad.status = Behandlingstatus.UNDER_BEHANDLING
                eksisterendeSøknad
            } else {
                lagretSøknader.add(nyEllerEksisterendeSøknad)
                nyEllerEksisterendeSøknad
            }
        rolle.forholdsmessigFordeling?.erRevurdering = true
        return søknadSomSkalBeholdes
    }

    private fun opprettFfSøknadForRevurderingsbarn(
        behandling: Behandling,
        rolle: Rolle,
        lagretSøknader: MutableSet<ForholdsmessigFordelingSøknadBarn>,
    ): ForholdsmessigFordelingSøknadBarn {
        val bidragsmottaker = rolle.bidragsmottaker
        val sakKravhaver =
            SakKravhaver(
                kravhaver = rolle.ident!!,
                stønadstype = rolle.stønadstype,
                saksnummer = rolle.saksnummer,
                bidragsmottaker = bidragsmottaker?.ident,
            )
        val søktFomDato = finnSøktFomDatoForKravhaver(setOf(sakKravhaver), sakKravhaver, behandling, null)
        val medInnkreving = rolle.forholdsmessigFordeling?.harLøpendeBidrag == true

        val søknad =
            søknadService.leggTilEllerOpprettSøknadForRevurderingsbarn(
                behandling = behandling,
                barnIdent = rolle.ident!!,
                stønadstype = rolle.stønadstype,
                saksnummer = rolle.saksnummer,
                søktFomDato = søktFomDato,
                medInnkreving = medInnkreving,
            )
        LOGGER.info { "Opprettet eller gjenbrukte FF-søknad ${søknad.søknadsid} for revurderingsbarn i behandling ${behandling.id}" }

        lagretSøknader.add(søknad)
        rolle.forholdsmessigFordeling?.erRevurdering = true
        rolle.innkrevingstype = if (medInnkreving) Innkrevingstype.MED_INNKREVING else Innkrevingstype.UTEN_INNKREVING

        listOfNotNull(bidragsmottaker, behandling.bidragspliktig).forEach { part ->
            val ffDetaljer = part.forholdsmessigFordeling ?: return@forEach
            if (ffDetaljer.søknader.none { it.søknadsid == søknad.søknadsid }) {
                ffDetaljer.søknader.add(søknad.copy())
            }
        }

        if (bidragsmottaker?.ident != null) {
            søknadService.opprettForsendelseForNySøknad(rolle.saksnummer, behandling, bidragsmottaker.ident!!, søknad)
        }
        return søknad
    }

    private fun finnAktivFFSøknad(lagretSøknader: MutableSet<ForholdsmessigFordelingSøknadBarn>) = lagretSøknader
        .filter { it.behandlingstype?.erForholdsmessigFordeling == true }
        .filter { it.status == Behandlingstatus.UNDER_BEHANDLING || it.status == null }
        .maxByOrNull { it.søknadsid ?: Long.MIN_VALUE }

    private fun finnSisteFFSøknad(lagretSøknader: MutableSet<ForholdsmessigFordelingSøknadBarn>) = lagretSøknader
        .filter { it.behandlingstype?.erForholdsmessigFordeling == true }
        .maxByOrNull { it.søknadsid ?: Long.MIN_VALUE }

    private fun feilregistrerAndreSøknader(
        lagretSøknader: MutableSet<ForholdsmessigFordelingSøknadBarn>,
        søknadSomSkalBeholdes: ForholdsmessigFordelingSøknadBarn,
        behandling: Behandling,
        rolle: Rolle,
    ) {
        lagretSøknader
            .filter { it.søknadsid != null && it.søknadsid != søknadSomSkalBeholdes.søknadsid }
            .filter { it.innkreving == søknadSomSkalBeholdes.innkreving }
            .filter { it.status == Behandlingstatus.UNDER_BEHANDLING || it.status == null }
            .filter { it.behandlingstype?.erForholdsmessigFordeling == true }
            // Søknader opprettet av saksbehandler skal aldri feilregistreres automatisk
            .filter { !behandling.erSøknadOpprettetAvSaksbehandler(it.søknadsid) }
            .forEach { lagretSøknad ->
                søknadService.feilregistrerBarnEllerHeleSøknad(rolle, lagretSøknad, behandling)
            }
    }

    // endregion

    // endregion

    // ═══════════════════════════════════════════════════════════════════
    // region Klage og omgjøring flow
    // ═══════════════════════════════════════════════════════════════════

    @Transactional
    fun opprettSøknaderForKlageEllerOmgjøring(
        behandling: Behandling,
        opprettetEllerOppdaterSøknadsid: Long,
        opprettetAvEnhet: String? = null,
        søknadOpprettetAvSaksbehandler: Boolean = false,
    ) = klageService.opprettSøknaderForKlageEllerOmgjøring(
        behandling,
        opprettetEllerOppdaterSøknadsid,
        request = OpprettFFRequest(opprettetAvEnhet = opprettetAvEnhet),
        søknadOpprettetAvSaksbehandler = søknadOpprettetAvSaksbehandler,
    )

    @Transactional
    fun slettEllerGjennopprettKlageSøknader(
        behandling: Behandling,
        søknadsidSomSlettes: Long,
    ) = klageService.slettEllerGjennopprettKlageSøknader(behandling, søknadsidSomSlettes)

    @Transactional(readOnly = true)
    fun kanEndreSøknadStatus(søknadsid: Long): Boolean = klageService.kanEndreSøknadStatus(søknadsid)

    // endregion

    // ═══════════════════════════════════════════════════════════════════
    // region Barn-operasjoner flow (kalt fra andre services)
    // ═══════════════════════════════════════════════════════════════════

    @Transactional
    fun oppdaterBarnEtterInnkrevingsvedtak(
        behandling: Behandling,
        barn: PersonStønad,
    ) = barnService.oppdaterBarnEtterInnkrevingsvedtak(behandling, barn)

    @Transactional
    fun oppdaterBarnEtterOpphør(
        behandling: Behandling,
        barnIdent: Personident,
        stønadstype: Stønadstype?,
        periode: Periode,
    ) = barnService.oppdaterBarnEtterOpphør(behandling, barnIdent, stønadstype, periode)

    @Transactional
    fun slettRevurderingsbarn(
        behandling: Behandling,
        rolle: Rolle,
    ) = barnService.slettRevurderingsbarn(behandling, rolle)

    @Transactional
    fun slettBarnEllerBehandling(
        slettBarn: List<Rolle>,
        behandling: Behandling,
        søknadsid: Long,
        søknadBleSlettet: Boolean = false,
    ) {
        barnService.slettBarnEllerBehandling(slettBarn, behandling, søknadsid, søknadBleSlettet)
        if (søknadBleSlettet) {
            søknadService.endreHovedsøknadIFFEtterHovedsøknadBleSlettet(behandling, søknadsid)
        }
    }

    @Transactional
    fun avsluttForholdsmessigFordeling(
        behandling: Behandling,
        slettBarn: List<Rolle>,
    ) = barnService.avsluttForholdsmessigFordeling(behandling, slettBarn)

    @Transactional
    fun sjekkSkalOppretteForholdsmessigFordeling(behandlingId: Long, opprettetAvEnhet: String?): SjekkForholdmessigFordelingResponse {
        val behandling = behandlingRepository.findBehandlingById(behandlingId).get()
        if (behandling.vedtakstype == Vedtakstype.ALDERSJUSTERING) {
            return SjekkForholdmessigFordelingResponse(
                skalBehandlesAvEnhet = "",
                eldsteSøktFraDato = behandling.søktFomDato,
            )
        }
        val finnesLøpendeBidragSomOverlapperMedEldsteVirkning =
            !behandling.erVirkningstidspunktLiktForAlle &&
                behandling.søknadsbarn.any {
                    val periodeLøperBidrag = behandling.finnPeriodeLøperBidrag(it)
                    val periodeBeregning = ÅrMånedsperiode(behandling.eldsteVirkningstidspunkt.toYearMonth(), it.opphørsdato?.toYearMonth())
                    periodeLøperBidrag != null && periodeLøperBidrag.fom < it.virkningstidspunktRolle.toYearMonth() &&
                        periodeLøperBidrag.overlapper(periodeBeregning)
                }
        val behandlesAvEnhet = kravhaverService.finnEnhetForBarnIBehandling(behandling, opprettetAvEnhet)

        val relevanteKravhavere = kravhaverService.hentAlleRelevanteKravhavere(behandling)
        val nøkkel = barnNøkkel(behandling, relevanteKravhavere)
        val eksisterendeSøknadsbarn = behandling.søknadsbarn.map { nøkkel.søknadsbarn(it) }
        val relevanteKravhavereIkkeSøknadsbarn = relevanteKravhavere.filter { !eksisterendeSøknadsbarn.contains(nøkkel.kravhaver(it)) }
        val alleRelevanteKravhavere = relevanteKravhavereIkkeSøknadsbarn + relevanteKravhavere
        val bpsBarnMedLøpendeBidragEllerPrivatAvtale =
            if (relevanteKravhavereIkkeSøknadsbarn.isEmpty() && finnesLøpendeBidragSomOverlapperMedEldsteVirkning) {
                relevanteKravhavere
            } else {
                relevanteKravhavereIkkeSøknadsbarn
            }.toSet()
                .map { lb ->
                    val sak = lb.saksnummer?.let { sakConsumer.hentSak(it) }
                    lb.mapSakKravhaverTilForholdsmessigFordelingDto(
                        sak,
                        behandling,
                        lb.løperBidragEtterDato(alleRelevanteKravhavere.finnSøktFomRevurderingSøknad(behandling).toYearMonth()),
                    )
                }
        val resultat = sjekkBeregningKreverForholdsmessigFordeling(behandling, maskerSensitivInfo = true)
        return SjekkForholdmessigFordelingResponse(
            søknaderRevurdering = hentÅpneSøknaderRevurdering(behandling.bidragspliktig!!.ident!!, behandling.erKlageEllerOmgjøring),
            skalBehandlesAvEnhet = behandlesAvEnhet,
            kanOppretteForholdsmessigFordeling =
            (
                relevanteKravhavereIkkeSøknadsbarn.isNotEmpty() ||
                    (!behandling.erIForholdsmessigFordeling && finnesLøpendeBidragSomOverlapperMedEldsteVirkning)
                ),
            simulertGrunnlag = resultat.simulertGrunnlag,
            måOppretteForholdsmessigFordeling = resultat.beregningManglerGrunnlag,
            harSlåttUtTilForholdsmessigFordeling = resultat.harSlåttUtTilFF,
            eldsteSøktFraDato = relevanteKravhavere.finnEldsteSøktFomDato(behandling),
            barn = bpsBarnMedLøpendeBidragEllerPrivatAvtale,
            løpendeBidragBarn = resultat.løpendeBidragBarn,
        )
    }

    private fun hentÅpneSøknaderRevurdering(bidragspliktig: String, erKlageEllerOmgjøring: Boolean): List<SøknadRevurdering> {
        val åpneSøknaderRevurdering = kravhaverService.hentÅpneSøknaderRevurdering(bidragspliktig)
        return åpneSøknaderRevurdering.mapNotNull {
            val sammenknytninger = bbmConsumer.finnSammenknytningerHovedsøknad(it.søknadsid)
            val hovedsøknad = sammenknytninger.søknader.find { it.søknadsid == sammenknytninger.hovedsøknadsid }
            if (hovedsøknad != null && hovedsøknad.behandlingstype.erKlageEllerOmgjøring != erKlageEllerOmgjøring) return@mapNotNull null
            SøknadRevurdering(
                it,
                erDelAvFF = sammenknytninger.søknader.isNotEmpty(),
                hovedsøknadsid = sammenknytninger.søknader.firstOrNull()?.søknadsid,
            )
        }
    }

    @Transactional
    fun skalLeggeTilBarnFraAndreSøknaderEllerBehandlinger(behandlingId: Long): Boolean {
        val behandling = behandlingRepository.findBehandlingById(behandlingId).get()
        if (behandling.forholdsmessigFordeling == null || !behandling.forholdsmessigFordeling!!.erHovedbehandling) return false

        return harLøpendeBidragForBarnIkkeIBehandling(behandling)
    }

    private fun sjekkBeregningKreverForholdsmessigFordeling(behandling: Behandling, maskerSensitivInfo: Boolean = false): FFBeregningResultat = try {
        val resultat =
            try {
                beregningService.beregneBidrag(behandling, true, simulerBeregning = true)
            } catch (e: Exception) {
                ResultatBidragsberegning(vedtakstype = behandling.vedtakstype)
            }
        val lagretLøpendeBidrag = behandling.grunnlag.hentSisteGrunnlagLøpendeBidragFF(behandling) ?: emptyList()
        val grunnlagsliste = resultat.grunnlagsliste.toSet().toList()

        val simulertInntektGrunnlag =
            grunnlagsliste
                .filter {
                    it.type == Grunnlagstype.INNTEKT_RAPPORTERING_PERIODE &&
                        it.referanse.contains(grunnlagsreferanseSimulert)
                }.map {
                    SimulertInntektGrunnlag(
                        type = it.type,
                        gjelder = grunnlagsliste.hentPersonMedReferanse(it.gjelderReferanse!!)!!.personIdent!!,
                        beløp = it.innholdTilObjekt<InntektsrapporteringPeriode>().beløp,
                        inntektstype = it.innholdTilObjekt<InntektsrapporteringPeriode>().inntektsrapportering,
                    )
                }

        val løpendeBidrag =
            grunnlagsliste.filtrerOgKonverterBasertPåEgenReferanse<DelberegningBidragTilFordelingLøpendeBidrag>(
                Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG,
            )
        val lagretLøpendeBidragBarnIdenter = lagretLøpendeBidrag.map { it.gjelderBarnIdent to it.gjelderStønadstype }
        val løpendeBidragBarn =
            grunnlagsliste
                .mapTilBeregnetBidragDto(løpendeBidrag, maskerSensitivInfo)
                .filter { !lagretLøpendeBidragBarnIdenter.contains(it.barn.ident?.verdi to it.stønadstype) }
                .groupBy { it.barn.ident?.verdi to it.stønadstype }
                .map { (identStønad, løpendeBidrag) ->
                    LøpendeBidragGrunnlagForholdsmessigFordeling(
                        identStønad.first ?: "",
                        identStønad.second,
                        løpendeBidrag.mapNotNull { it.beregnetBidrag },
                    )
                }

        FFBeregningResultat(
            harSlåttUtTilFF = grunnlagsliste.harSlåttUtTilForholdsmessigFordeling(),
            beregningManglerGrunnlag = resultat.alleUgyldigBeregninger.isNotEmpty(),
            simulertGrunnlag = simulertInntektGrunnlag,
            løpendeBidragBarn = løpendeBidragBarn + lagretLøpendeBidrag,
        )
    } catch (e: Exception) {
        // Valideringsfeil
        FFBeregningResultat(false, false)
    }

    private fun harLøpendeBidragForBarnIkkeIBehandling(behandling: Behandling): Boolean {
        val bidraggsakerBP =
            kravhaverService.hentSisteLøpendeStønader(Personident(behandling.bidragspliktig!!.ident!!), behandling.finnBeregningsperiode())
        return bidraggsakerBP.any { lb ->
            val sak = sakConsumer.hentSak(lb.sak.verdi)
            val bmFødselsnummer = sak.bidragsmottaker?.fødselsnummer?.verdi
            behandling.roller.none { it.erSammeRolle(lb.kravhaver.verdi, lb.type) } ||
                behandling.roller.none { it.ident == bmFødselsnummer }
        }
    }

    fun hentAlleÅpneEllerLøpendeBidraggsakerForBP(
        behandling: Behandling,
        eksisterendeRelevanteKravhavere: Set<SakKravhaver>? = null,
    ): Set<SakKravhaver> = kravhaverService.hentAlleÅpneEllerLøpendeBidraggsakerForBP(behandling, eksisterendeRelevanteKravhavere)

    /** Brukes bare i dev */
    @Transactional
    fun lukkAllFFSaker(behandlingsid: Long) {
        val behandling = behandlingRepository.findBehandlingById(behandlingsid).get()
        val åpneSaker =
            kravhaverService.hentÅpneSøknader(
                behandling.bidragspliktig!!.ident!!,
                behandling.behandlingstypeForFF,
                omgjøringsdetaljer = behandling.omgjøringsdetaljer,
            )
        åpneSaker.filter { it.behandlingstype == behandling.behandlingstypeForFF }.forEach {
            bbmConsumer.feilregistrerSøknad(FeilregistrerSøknadRequest(it.søknadsid))
            bbmConsumer.fjernSammenknytning(it.søknadsid)
        }
    }

    // endregion
}
