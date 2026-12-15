package no.nav.bidrag.behandling.service

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.behandling.behandlingNotFoundException
import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.database.datamodell.GrunnlagFraVedtak
import no.nav.bidrag.behandling.database.datamodell.Rolle
import no.nav.bidrag.behandling.database.datamodell.hentSisteGrunnlagSomGjelderBarn
import no.nav.bidrag.behandling.database.datamodell.konvertereData
import no.nav.bidrag.behandling.database.repository.BehandlingRepository
import no.nav.bidrag.behandling.dto.v1.behandling.ManuellVedtakDto
import no.nav.bidrag.behandling.dto.v1.behandling.OppdaterBeregnTilDatoRequestDto
import no.nav.bidrag.behandling.dto.v1.behandling.OppdaterManuellVedtakRequest
import no.nav.bidrag.behandling.dto.v1.behandling.OppdaterOpphørsdatoRequestDto
import no.nav.bidrag.behandling.dto.v1.behandling.OppdaterVarsletHjemmelRequestDto
import no.nav.bidrag.behandling.dto.v1.behandling.OppdatereVirkningstidspunkt
import no.nav.bidrag.behandling.dto.v1.behandling.OppdatereVirkningstidspunktBegrunnelseDto
import no.nav.bidrag.behandling.dto.v2.behandling.Grunnlagsdatatype
import no.nav.bidrag.behandling.service.forholdsmessigfordeling.ForholdsmessigFordelingService
import no.nav.bidrag.behandling.transformers.erBidrag
import no.nav.bidrag.behandling.transformers.hjemlerSomKanVarsles
import no.nav.bidrag.behandling.transformers.tilType
import no.nav.bidrag.behandling.transformers.valider
import no.nav.bidrag.behandling.transformers.validerKanOppdatere
import no.nav.bidrag.behandling.transformers.vedtak.finnStønadsendringNyesteIdent
import no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak.finnBeregnTilDatoBehandling
import no.nav.bidrag.behandling.ugyldigForespørsel
import no.nav.bidrag.commons.util.secureLogger
import no.nav.bidrag.domene.enums.behandling.HjemmelEgetTiltak
import no.nav.bidrag.domene.enums.behandling.TypeBehandling
import no.nav.bidrag.domene.enums.beregning.Resultatkode
import no.nav.bidrag.domene.enums.vedtak.BeregnTil
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.VirkningstidspunktÅrsakstype
import no.nav.bidrag.transport.behandling.felles.grunnlag.ManuellVedtakGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.NotatGrunnlag
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakPeriodeDto
import org.springframework.context.annotation.Lazy
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

private val log = KotlinLogging.logger {}

@Service
class VirkningstidspunktService(
    private val behandlingRepository: BehandlingRepository,
    private val boforholdService: BoforholdService,
    private val notatService: NotatService,
    private val grunnlagService: GrunnlagService,
    private val inntektService: InntektService,
    private val samværService: SamværService,
    private val underholdService: UnderholdService,
    private val gebyrService: GebyrService,
    @Lazy private val forholdsmessigFordelingService: ForholdsmessigFordelingService,
) {
    fun hentManuelleVedtakForBehandling(behandlingsid: Long): List<ManuellVedtakDto> {
        log.info { "Henter manuelle vedtak for behandling $behandlingsid" }
        secureLogger.info { "Henter manuelle vedtak for behandling $behandlingsid" }

        val behandling =
            behandlingRepository
                .findBehandlingById(behandlingsid)
                .orElseThrow { behandlingNotFoundException(behandlingsid) }

        val søknadsbarn = behandling.søknadsbarn.first()
        val grunnlag =
            behandling.grunnlag.hentSisteGrunnlagSomGjelderBarn(
                søknadsbarn.personident!!.verdi,
                Grunnlagsdatatype.MANUELLE_VEDTAK,
            )
        return grunnlag
            .konvertereData<List<ManuellVedtakGrunnlag>>()
            ?.map {
                ManuellVedtakDto(
                    valgt = søknadsbarn.beregningGrunnlagFraVedtak == it.vedtaksid,
                    vedtaksid = it.vedtaksid,
                    barnId = søknadsbarn.id!!,
                    fattetTidspunkt = it.fattetTidspunkt,
                    virkningsDato = it.virkningsDato,
                    vedtakstype = it.vedtakstype,
                    privatAvtale = it.privatAvtale,
                    begrensetRevurdering = it.begrensetRevurdering,
                    resultatSistePeriode = it.resultatSistePeriode,
                    manglerGrunnlag = it.manglerGrunnlag,
                    innkrevingstype = it.innkrevingstype,
                )
            }?.sortedByDescending { it.fattetTidspunkt } ?: emptyList()
    }

    @Transactional
    fun oppdaterBeregnManuellVedtak(
        behandlingsid: Long,
        request: OppdaterManuellVedtakRequest,
    ) {
        secureLogger.info { "Oppdaterer manuell vedtak for behandling $behandlingsid, forespørsel=$request" }

        val behandling =
            behandlingRepository
                .findBehandlingById(behandlingsid)
                .orElseThrow { behandlingNotFoundException(behandlingsid) }

        if (request.barnId == null) {
            behandling.privatAvtale.find { it.rolle == null && it.personIdent == request.barnIdent }?.let {
                it.grunnlagFraVedtak =
                    if (request.vedtaksid != null) {
                        GrunnlagFraVedtak(
                            aldersjusteringForÅr = request.aldersjusteringForÅr,
                            vedtak = request.vedtaksid,
                            grunnlagFraOmgjøringsvedtak = request.grunnlagFraOmgjøringsvedtak ?: false,
                            perioder = hentPerioderVedtak(behandling, request),
                            vedtakstidspunkt =
                            request.vedtaksid.let {
                                hentVedtak(it)?.vedtakstidspunkt
                            },
                        )
                    } else {
                        null
                    }
            }
        } else {
            behandling.søknadsbarn
                .find {
                    it.id == request.barnId
                }!!
                .let {
                    it.grunnlagFraVedtak = request.vedtaksid
                    val grunnlagFraVedtakListe =
                        it.grunnlagFraVedtakListe
                            .filter { it.aldersjusteringForÅr != request.aldersjusteringForÅr }
                    it.grunnlagFraVedtakListe =
                        grunnlagFraVedtakListe +
                        listOf(
                            GrunnlagFraVedtak(
                                aldersjusteringForÅr = request.aldersjusteringForÅr,
                                vedtak = request.vedtaksid,
                                grunnlagFraOmgjøringsvedtak = request.grunnlagFraOmgjøringsvedtak ?: false,
                                perioder = hentPerioderVedtak(behandling, request),
                                vedtakstidspunkt =
                                request.vedtaksid?.let {
                                    hentVedtak(it)?.vedtakstidspunkt
                                },
                            ),
                        )
                }
        }
    }

    private fun hentPerioderVedtak(
        behandling: Behandling,
        request: OppdaterManuellVedtakRequest,
    ): List<VedtakPeriodeDto> {
        if (request.vedtaksid == null) return emptyList()
        val stønadsid =
            if (request.barnId == null) {
                val personPrivatAvtale =
                    behandling.privatAvtale
                        .find { it.rolle == null && it.personIdent == request.barnIdent }!!
                        .person!!
                behandling.tilStønadsid(personPrivatAvtale)
            } else {
                val søknadsbarn =
                    behandling.søknadsbarn.first { it.id == request.barnId }
                behandling.tilStønadsid(søknadsbarn)
            }

        val vedtak = hentVedtak(request.vedtaksid)!!
        val stønadsendring = vedtak.finnStønadsendringNyesteIdent(stønadsid)
        return stønadsendring!!.periodeListe
    }

    @Transactional
    fun oppdaterBeregnTilDato(
        behandlingsid: Long,
        request: OppdaterBeregnTilDatoRequestDto,
    ): Behandling = behandlingRepository
        .findBehandlingById(behandlingsid)
        .orElseThrow { behandlingNotFoundException(behandlingsid) }
        .let { behandling ->
            oppdaterBeregnTilDato(request, behandling)
            behandling
        }

    @Transactional
    fun oppdaterVarsletHjemmel(
        behandlingsid: Long,
        request: OppdaterVarsletHjemmelRequestDto,
    ): Behandling = behandlingRepository
        .findBehandlingById(behandlingsid)
        .orElseThrow { behandlingNotFoundException(behandlingsid) }
        .let { behandling ->
            behandling.validerKanOppdatere()
            val søknadsbarn = request.validerOgFinnSøknadsbarn(behandling)
            søknadsbarn.forEach { barn ->
                barn.varsletHjemmelListe = request.varsletHjemmel.filter { it.hjemmel in behandling.hjemlerSomKanVarsles(barn) }
            }
            behandling
        }

    @Transactional
    fun oppdaterOpphørsdato(
        behandlingsid: Long,
        request: OppdaterOpphørsdatoRequestDto,
    ): Behandling = behandlingRepository
        .findBehandlingById(behandlingsid)
        .orElseThrow { behandlingNotFoundException(behandlingsid) }
        .let { behandling ->
            request.valider(behandling)
            oppdaterOpphørsdato(request, behandling)
            behandling
        }

    @Transactional
    fun oppdatereVirkningstidspunktBegrunnelse(
        behandlingsid: Long,
        request: OppdatereVirkningstidspunktBegrunnelseDto,
    ) = behandlingRepository
        .findBehandlingById(behandlingsid)
        .orElseThrow { behandlingNotFoundException(behandlingsid) }
        .let {
            secureLogger.info { "Oppdaterer begrunnelse for virkningstidspunkt for behandling $behandlingsid, forespørsel=$request" }
            val gjelderBarnRolle =
                request.rolleId?.let { rolleId ->
                    it.søknadsbarn.find { it.id == rolleId }
                }
            request.valider(it)

            val stønadstype = gjelderBarnRolle?.stønadstype ?: it.stonadstype
            if (stønadstype == Stønadstype.BIDRAG18AAR) {
                request.oppdaterBegrunnelseVurderingAvSkolegang?.let { n ->
                    gjelderBarnRolle?.let { rolle ->
                        notatService.oppdatereNotat(
                            it,
                            NotatGrunnlag.NotatType.VIRKNINGSTIDSPUNKT_VURDERING_AV_SKOLEGANG,
                            n.nyBegrunnelse,
                            rolle,
                        )
                    }
                }
            }

            val notat = request.oppdatereBegrunnelse
            if (notat != null) {
                if (gjelderBarnRolle != null) {
                    notatService.oppdatereNotat(
                        it,
                        NotatGrunnlag.NotatType.VIRKNINGSTIDSPUNKT,
                        notat.nyBegrunnelse,
                        gjelderBarnRolle,
                    )
                    notatService.oppdatereNotat(
                        it,
                        NotatGrunnlag.NotatType.VIRKNINGSTIDSPUNKT,
                        "",
                        it.bidragsmottakerForSak(gjelderBarnRolle.saksnummer),
                    )
                } else {
                    // Når saksnummer er angitt oppdateres begrunnelsen kun for barn i den aktuelle saken, ellers for alle barn
                    it.finnSøknadsbarnForSak(request.saksnummer).forEach { barn ->
                        notatService.oppdatereNotat(
                            it,
                            NotatGrunnlag.NotatType.VIRKNINGSTIDSPUNKT,
                            notat.nyBegrunnelse,
                            barn,
                        )
                    }
                    notatService.oppdatereNotat(
                        it,
                        NotatGrunnlag.NotatType.VIRKNINGSTIDSPUNKT,
                        notat.nyBegrunnelse,
                        it.bidragsmottakerForSak(request.saksnummer),
                    )
                }
            }

            it
        }

    @Transactional
    fun oppdatereVirkningstidspunkt(
        behandlingsid: Long,
        request: OppdatereVirkningstidspunkt,
    ) {
        behandlingRepository.låsBehandlingForOppdatering(behandlingsid)
        val behandling =
            behandlingRepository
                .findBehandlingById(behandlingsid)
                .orElseThrow { behandlingNotFoundException(behandlingsid) }
        log.info { "Oppdaterer informasjon om virkningstidspunkt for behandling $behandlingsid" }
        secureLogger.info { "Oppdaterer informasjon om virkningstidspunkt for behandling $behandlingsid, forespørsel=$request" }
        request.valider(behandling)
        oppdaterAvslagÅrsak(behandling, request)
        oppdaterVurderingAvSkolegang(behandling, request)
        oppdaterVirkningstidspunkt(request.rolleId, request.virkningstidspunkt, behandling, saksnummer = request.saksnummer)
        forholdsmessigFordelingService.synkroniserSøknadsbarnOgRevurderingsbarnForFFBehandling(behandling, ignorerSynkTimer = true)
    }

    private fun oppdaterVurderingAvSkolegang(
        behandling: Behandling,
        request: OppdatereVirkningstidspunkt,
    ) {
        val begrunnelse = request.oppdaterBegrunnelseVurderingAvSkolegang ?: return
        val valgtBarn = request.rolleId?.let { rolleId -> behandling.søknadsbarn.find { it.id == rolleId } }
        val enesteBarnISak = behandling.finnSøknadsbarnForSak(request.saksnummer).singleOrNull()
        val barn = valgtBarn ?: enesteBarnISak ?: return
        if ((barn.stønadstype ?: behandling.stonadstype) != Stønadstype.BIDRAG18AAR) return

        notatService.oppdatereNotat(
            behandling,
            NotatGrunnlag.NotatType.VIRKNINGSTIDSPUNKT_VURDERING_AV_SKOLEGANG,
            begrunnelse.nyBegrunnelse,
            barn,
        )
    }

    @Transactional
    fun oppdaterAvslagÅrsak(
        behandling: Behandling,
        request: OppdatereVirkningstidspunkt,
        tvingEndring: Boolean = false,
    ) {
        fun oppdaterGebyr() {
            log.info { "Virkningstidspunkt årsak/avslag er endret. Oppdaterer gebyr detaljer ${behandling.id}" }
            gebyrService.oppdaterGebyrEtterEndringÅrsakAvslag(behandling)
        }
        val forRolle = if (behandling.erBidrag()) {
            request.rolleId?.let { behandling.roller.find { it.id == request.rolleId } }
        } else {
            null
        }
        val gjelderSak = behandling.erBidrag() && forRolle == null && request.saksnummer != null
        val søknadsbarnISak = behandling.finnSøknadsbarnForSak(request.saksnummer).filter { !it.erRevurderingsbarn }

        val forrigeÅrsak = forRolle?.årsak ?: behandling.årsak
        val forrigeAvslag = forRolle?.avslag ?: behandling.avslag
        // Barna i saken kan ha ulik årsak/avslag hvis de er endret enkeltvis. Sammenlign derfor mot hvert barn i saken
        val erAvslagÅrsakEndret =
            tvingEndring ||
                if (gjelderSak) {
                    søknadsbarnISak.any {
                        // Bakoverkompatibilitet: eldre behandlinger har årsak/avslag lagret på behandling og ikke på barnet
                        val harVerdiPåBarn = it.årsak != null || it.avslag != null
                        val årsak = if (harVerdiPåBarn) it.årsak else behandling.årsak
                        val avslag = if (harVerdiPåBarn) it.avslag else behandling.avslag
                        årsak != request.årsak || avslag != request.avslag
                    }
                } else {
                    request.årsak != forrigeÅrsak || request.avslag != forrigeAvslag
                }

        if (request.avslag == null && request.årsak == null) {
            log.warn { "Både avslag og årsak mangler i input for behandling ${behandling.id}. Minst ett av vediene må setttes" }
            return
        }

        val erBidragFlereBarn = behandling.erBidrag() && behandling.søknadsbarn.size > 1
        val gjelderUtvalgteBarn = forRolle != null || gjelderSak
        if (gjelderUtvalgteBarn && forrigeAvslag == Resultatkode.BIDRAGSPLIKTIG_ER_DØD && erBidragFlereBarn) {
            log.info {
                "Avslag endret bort fra ${Resultatkode.BIDRAGSPLIKTIG_ER_DØD}, fjerner avslagsgrunn for alle barn ${behandling.id}"
            }
            // Gjelder alle barn uavhengig av sak. rolleId og saksnummer må nullstilles for å unngå uendelig rekursjon
            oppdaterAvslagÅrsak(behandling, request.copy(rolleId = null, saksnummer = null), true)
            oppdaterVirkningstidspunkt(
                null,
                behandling.eldsteVirkningstidspunkt,
                behandling,
                tvingEndring = true,
                rekalkulerOpplysningerVedEndring = true,
            )
            return
        }
        if (gjelderUtvalgteBarn && request.avslag == Resultatkode.BIDRAGSPLIKTIG_ER_DØD && erBidragFlereBarn) {
            log.info {
                "Avslag er satt til ${Resultatkode.BIDRAGSPLIKTIG_ER_DØD} for ene barnet, setter automatisk samme avslag for alle barn ${behandling.id}"
            }
            oppdaterAvslagÅrsak(behandling, request.copy(rolleId = null, saksnummer = null), true)
            oppdaterVirkningstidspunkt(
                null,
                behandling.eldsteVirkningstidspunkt,
                behandling,
                tvingEndring = true,
                rekalkulerOpplysningerVedEndring = true,
            )
            return
        }

        if (erAvslagÅrsakEndret) {
            if (forRolle != null) {
                forRolle.årsak = if (request.avslag != null) null else request.årsak ?: forRolle.årsak
                forRolle.avslag = if (request.årsak != null) null else request.avslag ?: forRolle.avslag
            } else {
                behandling.finnSøknadsbarnForSak(request.saksnummer).forEach {
                    val nyÅrsak =
                        if (request.årsak != null && it.erRevurderingsbarn) {
                            VirkningstidspunktÅrsakstype.REVURDERING_MÅNEDEN_ETTER
                        } else {
                            request.årsak
                        }
                    it.årsak = if (request.avslag != null) null else nyÅrsak ?: it.årsak
                    it.avslag = if (nyÅrsak != null) null else request.avslag ?: it.avslag
                }
            }
            if (behandling.erAvslagForAlleIkkeRevurdering) {
                behandling.revurderingdsbarn.forEach {
                    it.årsak = null
                    it.avslag =
                        if (request.avslag == Resultatkode.BIDRAGSPLIKTIG_ER_DØD) {
                            Resultatkode.BIDRAGSPLIKTIG_ER_DØD
                        } else {
                            Resultatkode.AVSLAG
                        }
                }
            } else {
                behandling.revurderingdsbarn.forEach {
                    it.årsak = VirkningstidspunktÅrsakstype.REVURDERING_MÅNEDEN_ETTER
                    it.avslag = null
                }
            }
            if (behandling.erBidrag()) {
                behandling.årsak = if (!behandling.erAvslagForAlle && request.årsak != null) request.årsak else null
                behandling.avslag = if (behandling.erAvslagForAlle && request.avslag != null) request.avslag else null
            } else {
                behandling.årsak = if (request.avslag != null) null else request.årsak ?: behandling.årsak
                behandling.avslag = if (request.årsak != null) null else request.avslag ?: behandling.avslag
            }

            when (behandling.tilType()) {
                TypeBehandling.BIDRAG -> {
                    oppdaterGebyr()
                    if (behandling.avslag != null) {
                        behandling.finnSøknadsbarnForSak(request.saksnummer).forEach {
                            // Nå er virkningstidspunkt/avslag/årsak ikke knyttet mot rolle. I V3 av bidrag skal det knyttes mot hver søknadsbarn
                            // Da må dette bare endre for søknadsbarn det endres for
                            oppdaterOpphørsdato(
                                OppdaterOpphørsdatoRequestDto(it.id!!, null),
                                behandling,
                            )
                        }
                    } else if (forRolle?.avslag != null) {
                        oppdaterOpphørsdato(
                            OppdaterOpphørsdatoRequestDto(forRolle.id!!, null),
                            behandling,
                        )
                    } else if (gjelderSak && søknadsbarnISak.isNotEmpty() && søknadsbarnISak.all { it.avslag != null }) {
                        oppdaterOpphørsdato(
                            OppdaterOpphørsdatoRequestDto(null, null, saksnummer = request.saksnummer),
                            behandling,
                        )
                    }
                }

                else -> {}
            }
        }
    }

    @Transactional
    fun oppdaterVirkningstidspunkt(
        rolleId: Long?,
        nyVirkningstidspunkt: LocalDate?,
        behandling: Behandling,
        tvingEndring: Boolean = false,
        rekalkulerOpplysningerVedEndring: Boolean = true,
        forrigeVirkningstidspunkt: LocalDate? = null,
        saksnummer: String? = null,
    ) {
        val gjelderBarn = behandling.søknadsbarn.find { it.id == rolleId }
        // Forrige virkningstidspunkt settes fra input til metoden hvis det var en revurderingsbarn som får ny virkningstidspunkt etter ny søknad
        // Ved oppdatering for sak brukes eldste virkningstidspunkt i saken istedenfor global virkningstidspunkt
        val forrigeVirkningstidspunkt =
            forrigeVirkningstidspunkt
                ?: gjelderBarn?.virkningstidspunkt
                ?: saksnummer?.let { behandling.finnSøknadsbarnForSak(it).minOfOrNull { barn -> barn.virkningstidspunktRolle } }
                ?: behandling.eldsteVirkningstidspunkt
        val erVirkningstidspunktEndret = tvingEndring || nyVirkningstidspunkt != forrigeVirkningstidspunkt
        // Perioder som starter på forrige virkningstidspunkt flyttes kun for berørte barn når oppdateringen gjelder én rolle/sak.
        // Hvis saken hadde eldste virkningstidspunkt kan endringen påvirke alle, og alle perioder justeres som før.
        val søknadsbarnSomEndres =
            when {
                forrigeVirkningstidspunkt == behandling.eldsteVirkningstidspunkt -> null
                gjelderBarn != null -> setOf(gjelderBarn)
                saksnummer != null -> behandling.finnSøknadsbarnForSak(saksnummer).toSet()
                else -> null
            }

        fun oppdatereUnderhold() {
            log.info { "Tilpasse perioder for underhold til ny virkningsdato i behandling ${behandling.id}" }
            underholdService.tilpasseUnderholdEtterVirkningsdato(
                behandling,
                forrigeVirkningstidspunkt = forrigeVirkningstidspunkt,
                søknadsbarnSomEndres = søknadsbarnSomEndres,
            )
        }

        fun oppdaterBoforhold() {
            log.info { "Virkningstidspunkt er endret. Beregner husstandsmedlemsperioder på ny for behandling ${behandling.id}" }
            grunnlagService.oppdaterAktiveBoforholdEtterEndretVirkningstidspunkt(behandling)
            grunnlagService.oppdaterIkkeAktiveBoforholdEtterEndretVirkningstidspunkt(behandling)
            grunnlagService.oppdaterAktiveBoforholdBMEtterEndretVirkningstidspunkt(behandling)
            grunnlagService.oppdaterIkkeAktiveBoforholdBMEtterEndretVirkningstidspunkt(behandling)
            boforholdService.rekalkulerOgLagreHusstandsmedlemPerioder(behandling)
            grunnlagService.aktiverGrunnlagForBoforholdHvisIngenEndringerMåAksepteres(behandling)
            grunnlagService.aktiverGrunnlagForBoforholdTilBMSøknadsbarnHvisIngenEndringerMåAksepteres(behandling)
        }

        fun oppdaterSivilstand() {
            log.info { "Virkningstidspunkt er endret. Bygger sivilstandshistorikk på ny for behandling ${behandling.id}" }
            grunnlagService.oppdatereAktivSivilstandEtterEndretVirkningstidspunkt(behandling)
            grunnlagService.oppdatereIkkeAktivSivilstandEtterEndretVirkningsdato(behandling)
            boforholdService.oppdatereSivilstandshistorikk(behandling)
            grunnlagService.aktivereSivilstandHvisEndringIkkeKreverGodkjenning(behandling)
        }

        fun oppdaterSamvær() {
            log.info { "Virkningstidspunkt er endret. Oppdaterer perioder på samvær for behandling ${behandling.id}" }
            samværService.rekalkulerPerioderSamvær(
                behandling,
                forrigeVirkningstidspunkt = forrigeVirkningstidspunkt,
                søknadsbarnSomEndres = søknadsbarnSomEndres,
            )
        }

        fun oppdaterInntekter() {
            log.info { "Virkningstidspunkt er endret. Oppdaterer perioder på inntekter for behandling ${behandling.id}" }
            grunnlagService.oppdatereIkkeAktiveInntekterEtterEndretVirkningstidspunkt(behandling)
            inntektService.rekalkulerPerioderInntekter(
                behandling,
                forrigeVirkningstidspunkt = forrigeVirkningstidspunkt,
                søknadsbarnSomEndres = søknadsbarnSomEndres,
            )
        }

        fun oppdaterAndreVoksneIHusstanden() {
            log.info { "Virkningstidspunkt er endret. Beregner andre voksne i husstanden perioder på nytt for behandling ${behandling.id}" }
            grunnlagService.oppdatereAktiveBoforholdAndreVoksneIHusstandenEtterEndretVirkningstidspunkt(behandling)
            grunnlagService.oppdatereIkkeAktiveBoforholdAndreVoksneIHusstandenEtterEndretVirkningstidspunkt(behandling)
            boforholdService.rekalkulerOgLagreAndreVoksneIHusstandPerioder(behandling)
            grunnlagService.aktivereGrunnlagForBoforholdAndreVoksneIHusstandenHvisIngenEndringerMåAksepteres(behandling)
        }

        if (erVirkningstidspunktEndret) {
            val barnSomOppdateres = gjelderBarn?.let { listOf(it) } ?: behandling.finnSøknadsbarnForSak(saksnummer)
            barnSomOppdateres.forEach { barn ->
                barn.virkningstidspunkt =
                    maxOf(barn.tidligsteVirkningstidspunkt, nyVirkningstidspunkt ?: barn.virkningstidspunkt ?: behandling.søktFomDato)
            }

            behandling.virkningstidspunkt = behandling.eldsteVirkningstidspunkt

            if (rekalkulerOpplysningerVedEndring) {
                when (behandling.tilType()) {
                    TypeBehandling.FORSKUDD -> {
                        oppdaterBoforhold()
                        oppdaterSivilstand()
                        oppdaterInntekter()
                    }

                    TypeBehandling.SÆRBIDRAG -> {
                        oppdaterBoforhold()
                        oppdaterAndreVoksneIHusstanden()
                        oppdaterInntekter()
                    }

                    TypeBehandling.BIDRAG, TypeBehandling.BIDRAG_18_ÅR -> {
                        if (!behandling.erAvslagForAlle) {
                            oppdaterBoforhold()
                            oppdaterAndreVoksneIHusstanden()
                            oppdaterInntekter()
                            oppdatereUnderhold()
                            oppdaterSamvær()
                        }
                    }
                }
            }
        }
    }

    @Transactional
    fun oppdaterBeregnTilDato(
        request: OppdaterBeregnTilDatoRequestDto,
        behandling: Behandling,
        tvingEndring: Boolean = false,
        rekalkulerOpplysningerVedEndring: Boolean = true,
    ) {
        val requestBeregnTil = request.beregnTil
        val rolle = behandling.roller.find { it.id == request.idRolle }
        val gjelderBarn = rolle?.let { listOf(it) } ?: behandling.finnSøknadsbarnForSak(request.saksnummer)
        val erBeregnTilDatoEndret = tvingEndring || gjelderBarn.any { it.beregnTil != requestBeregnTil }
        val forrigeBeregnTilDato = behandling.finnBeregnTilDatoBehandling(rolle)

        val erBeregnTilEndretTilInneværende =
            request.beregnTil == BeregnTil.INNEVÆRENDE_MÅNED && gjelderBarn.any { it.beregnTil != BeregnTil.INNEVÆRENDE_MÅNED }

        fun oppdatereUnderhold() {
            log.info { "Tilpasse perioder for underhold til ny opphørsdato i behandling ${behandling.id}" }
            underholdService.oppdatereUnderholdsperioderEtterEndretOpphørsdato(
                behandling,
                erBeregnTilEndretTilInneværende,
                forrigeBeregnTilDato,
            )
        }

        fun oppdaterBoforhold() {
            log.info { "Opphørsdato er endret. Beregner husstandsmedlemsperioder på ny for behandling ${behandling.id}" }
            grunnlagService.oppdaterAktiveBoforholdEtterEndretVirkningstidspunkt(behandling)
            grunnlagService.oppdaterIkkeAktiveBoforholdEtterEndretVirkningstidspunkt(behandling)
            grunnlagService.oppdaterAktiveBoforholdBMEtterEndretVirkningstidspunkt(behandling)
            grunnlagService.oppdaterIkkeAktiveBoforholdBMEtterEndretVirkningstidspunkt(behandling)
            boforholdService.rekalkulerOgLagreHusstandsmedlemPerioder(behandling)
            grunnlagService.aktiverGrunnlagForBoforholdHvisIngenEndringerMåAksepteres(behandling)
            grunnlagService.aktiverGrunnlagForBoforholdTilBMSøknadsbarnHvisIngenEndringerMåAksepteres(behandling)
        }

        fun oppdaterSamvær() {
            log.info { "Opphørsdato er endret. Oppdaterer perioder på samvær for behandling ${behandling.id}" }
            samværService.rekalkulerPerioderSamvær(behandling, erBeregnTilEndretTilInneværende)
        }

        fun oppdaterInntekter() {
            log.info { "Opphørsdato er endret. Oppdaterer perioder på inntekter for behandling ${behandling.id}" }
            inntektService.rekalkulerPerioderInntekter(behandling.id!!, erBeregnTilEndretTilInneværende, forrigeBeregnTilDato)
        }

        fun oppdaterAndreVoksneIHusstanden() {
            log.info { "Opphørsdato er endret. Beregner andre voksne i husstanden perioder på nytt for behandling ${behandling.id}" }
            grunnlagService.oppdatereAktiveBoforholdAndreVoksneIHusstandenEtterEndretVirkningstidspunkt(behandling)
            grunnlagService.oppdatereIkkeAktiveBoforholdAndreVoksneIHusstandenEtterEndretVirkningstidspunkt(behandling)
            boforholdService.rekalkulerOgLagreAndreVoksneIHusstandPerioder(behandling)
            grunnlagService.aktivereGrunnlagForBoforholdAndreVoksneIHusstandenHvisIngenEndringerMåAksepteres(behandling)
        }

        if (erBeregnTilDatoEndret) {
            if (rolle != null) {
                rolle.beregnTil = request.beregnTil
            } else {
                behandling.finnSøknadsbarnForSak(request.saksnummer).forEach {
                    it.beregnTil = request.beregnTil
                }
            }
            if (rekalkulerOpplysningerVedEndring) {
                if (!behandling.erAvslagForAlle) {
                    oppdaterBoforhold()
                    oppdaterAndreVoksneIHusstanden()
                    oppdaterInntekter()
                    oppdatereUnderhold()
                    oppdaterSamvær()
                }
            }
        }
    }

    @Transactional
    @JvmOverloads
    fun brukSammeVirkningstidspunktForAlleBarn(behandlingId: Long, saksnummer: String? = null) {
        val behandling =
            behandlingRepository
                .findBehandlingById(behandlingId)
                .orElseThrow { behandlingNotFoundException(behandlingId) }
        val søknadsbarn = behandling.finnSøknadsbarnForSak(saksnummer)
        val barnMedEldstVirkningstidspunkt = søknadsbarn.minBy { it.virkningstidspunktRolle }
        // Bakoverkompatibilitet: eldre behandlinger har årsak/avslag lagret på behandling og ikke på barnet
        val harÅrsakAvslagPåBarn = barnMedEldstVirkningstidspunkt.årsak != null || barnMedEldstVirkningstidspunkt.avslag != null

        // Med saksnummer oppdateres kun barna i saken, ellers alle barn (idRolle = null)
        oppdaterOpphørsdato(
            OppdaterOpphørsdatoRequestDto(null, søknadsbarn.opphørsdatoForBarn(), saksnummer = saksnummer),
            behandling,
            tvingEndring = true,
            rekalkulerOpplysningerVedEndring = false,
        )
        oppdaterVirkningstidspunkt(
            null,
            barnMedEldstVirkningstidspunkt.virkningstidspunktRolle,
            behandling,
            tvingEndring = true,
            rekalkulerOpplysningerVedEndring = false,
            saksnummer = saksnummer,
        )
        oppdaterAvslagÅrsak(
            behandling,
            OppdatereVirkningstidspunkt(
                saksnummer = saksnummer,
                årsak = if (harÅrsakAvslagPåBarn) barnMedEldstVirkningstidspunkt.årsak else behandling.årsak,
                avslag = if (harÅrsakAvslagPåBarn) barnMedEldstVirkningstidspunkt.avslag else behandling.avslag,
            ),
            tvingEndring = true,
        )
        oppdaterBeregnTilDato(
            OppdaterBeregnTilDatoRequestDto(null, barnMedEldstVirkningstidspunkt.beregnTil, saksnummer = saksnummer),
            behandling,
            tvingEndring = true,
        )
        // Varslet hjemmel hentes fra et barn som er tatt opp etter forskotteringsloven, og hvert barn får hjemlene som kan varsles for barnet
        val barnMedVarsletHjemmel = søknadsbarn.filter { behandling.hjemlerSomKanVarsles(it).isNotEmpty() }
        val barnTattOppEtterForskotteringsloven = barnMedVarsletHjemmel.filter { !it.erRevurderingsbarn }
        val varsletHjemmel =
            (
                barnMedEldstVirkningstidspunkt.takeIf { it in barnTattOppEtterForskotteringsloven }
                    ?: barnTattOppEtterForskotteringsloven.firstOrNull()
                    ?: barnMedVarsletHjemmel.firstOrNull()
                )?.varsletHjemmelListe
        if (varsletHjemmel != null) {
            barnMedVarsletHjemmel.forEach { barn ->
                barn.varsletHjemmelListe = varsletHjemmel.filter { it.hjemmel in behandling.hjemlerSomKanVarsles(barn) }
            }
        }
        var nyNotat = barnMedEldstVirkningstidspunkt.notat.find { it.type == NotatGrunnlag.NotatType.VIRKNINGSTIDSPUNKT }?.innhold ?: ""
        søknadsbarn.forEach {
            if (it.id != barnMedEldstVirkningstidspunkt.id) {
                val begrunnelse = it.notat.find { it.type == NotatGrunnlag.NotatType.VIRKNINGSTIDSPUNKT }?.innhold ?: ""
                nyNotat +=
                    begrunnelse.replace(nyNotat, "").let {
                        if (it.isNotEmpty()) {
                            "<br> $it"
                        } else {
                            ""
                        }
                    }
            }
        }
        søknadsbarn.forEach {
            notatService.oppdatereNotat(behandling, NotatGrunnlag.NotatType.VIRKNINGSTIDSPUNKT, nyNotat, it)
        }
    }

    @Transactional
    fun oppdaterOpphørsdato(
        request: OppdaterOpphørsdatoRequestDto,
        behandling: Behandling,
        tvingEndring: Boolean = false,
        rekalkulerOpplysningerVedEndring: Boolean = true,
    ) {
        val requestOpphørsmåned = request.opphørsdato?.withDayOfMonth(1)
        val rolle = behandling.roller.find { it.id == request.idRolle }
        val søknadsbarnISak = behandling.finnSøknadsbarnForSak(request.saksnummer)
        // Ved oppdatering for sak brukes opphørsdato til barna i saken istedenfor global opphørsdato
        val forrigeOpphørsdato =
            if (rolle == null && request.saksnummer != null) {
                søknadsbarnISak.opphørsdatoForBarn()
            } else {
                rolle?.opphørsdato ?: behandling.globalOpphørsdato
            }
        val erOpphørsdatoEndret = tvingEndring || requestOpphørsmåned != forrigeOpphørsdato || request.simulerEndring
        val erOpphørSlettet = requestOpphørsmåned == null && forrigeOpphørsdato != null

        fun oppdatereUnderhold() {
            log.info { "Tilpasse perioder for underhold til ny opphørsdato i behandling ${behandling.id}" }
            underholdService.oppdatereUnderholdsperioderEtterEndretOpphørsdato(behandling, erOpphørSlettet, forrigeOpphørsdato)
        }

        fun oppdaterBoforhold() {
            log.info { "Opphørsdato er endret. Beregner husstandsmedlemsperioder på ny for behandling ${behandling.id}" }
            grunnlagService.oppdaterAktiveBoforholdEtterEndretVirkningstidspunkt(behandling)
            grunnlagService.oppdaterIkkeAktiveBoforholdEtterEndretVirkningstidspunkt(behandling)
            grunnlagService.oppdaterAktiveBoforholdBMEtterEndretVirkningstidspunkt(behandling)
            grunnlagService.oppdaterIkkeAktiveBoforholdBMEtterEndretVirkningstidspunkt(behandling)
            boforholdService.rekalkulerOgLagreHusstandsmedlemPerioder(behandling)
            grunnlagService.aktiverGrunnlagForBoforholdHvisIngenEndringerMåAksepteres(behandling)
            grunnlagService.aktiverGrunnlagForBoforholdTilBMSøknadsbarnHvisIngenEndringerMåAksepteres(behandling)
        }

        fun oppdaterSamvær() {
            log.info { "Opphørsdato er endret. Oppdaterer perioder på samvær for behandling ${behandling.id}" }
            samværService.rekalkulerPerioderSamvær(behandling, erOpphørSlettet)
        }

        fun oppdaterInntekter() {
            log.info { "Opphørsdato er endret. Oppdaterer perioder på inntekter for behandling ${behandling.id}" }
            inntektService.rekalkulerPerioderInntekter(behandling, erOpphørSlettet, forrigeOpphørsdato)
        }

        fun oppdaterAndreVoksneIHusstanden() {
            log.info { "Opphørsdato er endret. Beregner andre voksne i husstanden perioder på nytt for behandling ${behandling.id}" }
            grunnlagService.oppdatereAktiveBoforholdAndreVoksneIHusstandenEtterEndretVirkningstidspunkt(behandling)
            grunnlagService.oppdatereIkkeAktiveBoforholdAndreVoksneIHusstandenEtterEndretVirkningstidspunkt(behandling)
            boforholdService.rekalkulerOgLagreAndreVoksneIHusstandPerioder(behandling)
            grunnlagService.aktivereGrunnlagForBoforholdAndreVoksneIHusstandenHvisIngenEndringerMåAksepteres(behandling)
        }

        if (erOpphørsdatoEndret) {
            if (rolle != null) {
                rolle.opphørsdato = requestOpphørsmåned
            } else {
                søknadsbarnISak.forEach {
                    it.opphørsdato = requestOpphørsmåned
                }
            }
            if (rekalkulerOpplysningerVedEndring) {
                if (!behandling.erAvslagForAlle) {
                    oppdaterBoforhold()
                    oppdaterAndreVoksneIHusstanden()
                    oppdaterInntekter()
                    oppdatereUnderhold()
                    oppdaterSamvær()
                }
            }
        }
    }

    // Virkningstidspunkt skal alltid være lik det som var i opprinnelig vedtaket.
    // Oppdaterer derfor ikke virkningstidspunkt hvis behandlingen er klage eller omgjøring
    fun Behandling.skalOppdatereVirkningstidspunktSærbidrag(): Boolean = tilType() == TypeBehandling.SÆRBIDRAG &&
        virkningstidspunkt != LocalDate.now().withDayOfMonth(1) &&
        !erKlageEllerOmgjøring

    @Transactional
    fun Behandling.oppdatereVirkningstidspunktSærbidrag() {
        val nyVirkningstidspunkt = LocalDate.now().withDayOfMonth(1)
        if (skalOppdatereVirkningstidspunktSærbidrag()) {
            log.info {
                "Virkningstidspunkt $virkningstidspunkt på særbidrag er ikke riktig som følge av ny kalendermåned." +
                    " Endrer virkningstidspunkt til starten av nåværende kalendermåned $nyVirkningstidspunkt"
            }
            oppdaterVirkningstidspunkt(null, nyVirkningstidspunkt, this)
        }
    }
}

// Forskotteringsloven § 3 følger av søknadstypen og skal ikke varsles som egen hjemmel. De andre hjemlene bygger på at bidraget er tatt opp
// etter § 3.
// Uten rolle-id gjelder hjemlene alle søknadsbarna, slik at de kan vurderes samlet.
private fun OppdaterVarsletHjemmelRequestDto.validerOgFinnSøknadsbarn(behandling: Behandling): List<Rolle> {
    val søknadsbarn =
        if (idRolle == null) {
            behandling.finnSøknadsbarnForSak(saksnummer).filter { behandling.hjemlerSomKanVarsles(it).isNotEmpty() }
        } else {
            listOf(
                behandling.søknadsbarn.find { it.id == idRolle }
                    ?: ugyldigForespørsel("Fant ikke søknadsbarn med id $idRolle i behandling ${behandling.id}"),
            )
        }
    if (søknadsbarn.isEmpty() || søknadsbarn.any { behandling.hjemlerSomKanVarsles(it).isEmpty() }) {
        ugyldigForespørsel("Varslet hjemmel kan bare settes når bidraget er tatt opp etter forskotteringsloven § 3")
    }
    if (varsletHjemmel.any { it.hjemmel == HjemmelEgetTiltak.FORSKOTTERINGSLOVEN_PARAGRAF_3 }) {
        ugyldigForespørsel("Forskotteringsloven § 3 følger av søknadstypen og kan ikke settes som varslet hjemmel")
    }
    // Uten rolle-id lagres bare hjemlene som kan varsles for hvert barn
    if (idRolle != null && varsletHjemmel.any { it.hjemmel !in behandling.hjemlerSomKanVarsles(søknadsbarn.single()) }) {
        ugyldigForespørsel("Hjemmelen kan ikke varsles for barnet")
    }
    if (varsletHjemmel.distinctBy { it.hjemmel }.size != varsletHjemmel.size) {
        ugyldigForespørsel("Samme hjemmel kan bare varsles én gang per barn")
    }
    return søknadsbarn
}

// Opphørsdato gjelder kun hvis alle barna har opphørsdato. Da brukes seneste opphørsdato
private fun List<Rolle>.opphørsdatoForBarn() = if (any { it.opphørsdato == null }) null else maxOfOrNull { it.opphørsdato!! }
