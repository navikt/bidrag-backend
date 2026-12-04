package no.nav.bidrag.beregn.barnebidrag.service.orkestrering

import com.fasterxml.jackson.databind.node.POJONode
import io.github.oshai.kotlinlogging.KotlinLogging
import io.micrometer.core.annotation.Timed
import no.nav.bidrag.beregn.barnebidrag.service.external.BeregningBBMConsumer
import no.nav.bidrag.beregn.barnebidrag.service.external.BeregningPersonConsumer
import no.nav.bidrag.beregn.barnebidrag.service.external.VedtakService
import no.nav.bidrag.beregn.core.util.justerVedtakstidspunktVedtak
import no.nav.bidrag.beregn.vedtak.Vedtaksfiltrering
import no.nav.bidrag.commons.util.secureLogger
import no.nav.bidrag.domene.enums.beregning.Resultatkode
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.enums.vedtak.BehandlingsrefKilde
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.Vedtakskilde
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.domene.sak.Stønadsid
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.domene.util.avrundetTilNærmesteTier
import no.nav.bidrag.transport.behandling.belopshistorikk.request.LøpendeBidragPeriodeRequest
import no.nav.bidrag.transport.behandling.belopshistorikk.response.BidragPeriode
import no.nav.bidrag.transport.behandling.belopshistorikk.response.LøpendeBidrag
import no.nav.bidrag.transport.behandling.belopshistorikk.response.LøpendeBidragPeriodeResponse
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BidragsberegningOrkestratorRequestV2
import no.nav.bidrag.transport.behandling.beregning.felles.BeregnGrunnlag
import no.nav.bidrag.transport.behandling.beregning.felles.BeregningForSøknad
import no.nav.bidrag.transport.behandling.beregning.felles.BidragBeregningResponsDto
import no.nav.bidrag.transport.behandling.beregning.felles.HentBeregningForSøknad
import no.nav.bidrag.transport.behandling.beregning.felles.HentBeregningForSøknaderRequest
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.KopiSamværsperiodeGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.Person
import no.nav.bidrag.transport.behandling.felles.grunnlag.SluttberegningBarnebidragAldersjustering
import no.nav.bidrag.transport.behandling.felles.grunnlag.bidragspliktig
import no.nav.bidrag.transport.behandling.felles.grunnlag.byggSluttberegningBarnebidragDetaljer
import no.nav.bidrag.transport.behandling.felles.grunnlag.erPerson
import no.nav.bidrag.transport.behandling.felles.grunnlag.finnGrunnlagSomErReferertFraGrunnlagsreferanseListe
import no.nav.bidrag.transport.behandling.felles.grunnlag.finnSamværsklasse
import no.nav.bidrag.transport.behandling.felles.grunnlag.finnSluttberegningIReferanser
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.personIdent
import no.nav.bidrag.transport.behandling.felles.grunnlag.tilPersonreferanse
import no.nav.bidrag.transport.behandling.vedtak.request.HentManuelleVedtakRequest
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakDto
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakForStønad
import no.nav.bidrag.transport.behandling.vedtak.response.finnResultatFraAnnenVedtak
import no.nav.bidrag.transport.behandling.vedtak.response.søknadsid
import no.nav.bidrag.transport.dokumentmaler.DokumentmalSluttberegningBarnebidragDetaljer
import no.nav.bidrag.transport.felles.toCompactString
import no.nav.bidrag.transport.person.PersonStønad
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClientResponseException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlin.collections.set

private val log = KotlinLogging.logger {}

val resultatkoderManuellVedtakUtenBeregning = listOf(
    Resultatkode.INNVILGET_VEDTAK,
    Resultatkode.PRIVAT_AVTALE,
    Resultatkode.SKJØNN_UTLANDET,
    Resultatkode.UTENLANDSK_AVGJORELSE,
)

@Service
@Import(Vedtaksfiltrering::class)
class HentLøpendeBidragService(private val vedtakService: VedtakService, private val bbmConsumer: BeregningBBMConsumer) {
    @Timed
    fun hentLøpendeBidragForBehandling(
        bpIdent: Personident,
        beregningsperiode: ÅrMånedsperiode,
        request: BidragsberegningOrkestratorRequestV2,
    ): List<LøpendeBidragMedBeregning> = try {
        val løpendeBidrag = hentLøpendeBidragSomIkkeBeregnesIBehandlingen(bpIdent, beregningsperiode, request)
        if (løpendeBidrag.isEmpty()) {
            emptyList()
        } else {
            val manuelleVedtakForLøpendeBidrag = hentManuelleVedtakForLøpendeBidrag(bpIdent, løpendeBidrag)
            val beregninger = hentBeregningerForLøpendeBidrag(bpIdent, beregningsperiode, løpendeBidrag, manuelleVedtakForLøpendeBidrag)
            løpendeBidrag.medBeregning(bpIdent, beregninger)
        }
    } catch (e: Exception) {
        log.error(e) { "Det skjedde en feil ved opprettelse av grunnlag for løpende bidrag for BP evnevurdering: ${e.message}" }
        throw e
    }

    // Henter løpende bidrag for BP i beregningsperioden og ekskluderer søknadsbarn med full beregningsperiode.
    // Sammenligner både ident og stønadstype for å skille f.eks. ordinært barnebidrag og 18-årsbidrag.
    private fun hentLøpendeBidragSomIkkeBeregnesIBehandlingen(
        bpIdent: Personident,
        beregningsperiode: ÅrMånedsperiode,
        request: BidragsberegningOrkestratorRequestV2,
    ): List<LøpendeBidrag> {
        val søknadsbarnMedFullBeregningsperiode = request.søknadsbarnMedFullBeregningsperiode(beregningsperiode)
        val løpendeBidrag = vedtakService.hentAlleStønaderForBidragspliktig(
            LøpendeBidragPeriodeRequest(bpIdent, beregningsperiode),
        ).filtrerForPeriode(beregningsperiode)
            .filterNot { PersonStønad(ident = it.kravhaver.verdi, stønadstype = it.type) in søknadsbarnMedFullBeregningsperiode }

        secureLogger.info { "Hentet løpende bidrag i perioden: ${løpendeBidrag.joinToString()} for BP: ${bpIdent.verdi}" }
        if (løpendeBidrag.isEmpty()) {
            secureLogger.info { "Ingen løpende bidrag funnet i perioden for BP: ${bpIdent.verdi}. Returnerer tomt resultat." }
        }
        return løpendeBidrag
    }

    // Henter alle manuelle vedtak for BP (uavhengig av beregningsperiode) for stønadene som løper i perioden.
    // Hele historikken trengs slik at automatiske justeringsvedtak kan finne et eldre grunnlagsvedtak før perioden.
    private fun hentManuelleVedtakForLøpendeBidrag(
        bpIdent: Personident,
        løpendeBidrag: List<LøpendeBidrag>,
    ): List<VedtakForStønad> {
        val løpendeStønader = løpendeBidrag.mapTo(mutableSetOf()) { it.tilStønadsid(bpIdent) }
        return vedtakService.finnAlleManuelleVedtakForBp(HentManuelleVedtakRequest(skyldner = bpIdent))
            .filter { it.tilStønadsid(bpIdent) in løpendeStønader }
            .also {
                secureLogger.info { "Hentede manuelle vedtak filtrert mot løpende bidrag: ${it.joinToString()} for BP: ${bpIdent.verdi}" }
            }
    }

    private fun hentBeregningerForLøpendeBidrag(
        bpIdent: Personident,
        beregningsperiode: ÅrMånedsperiode,
        løpendeBidrag: List<LøpendeBidrag>,
        manuelleVedtakForLøpendeBidrag: List<VedtakForStønad>,
    ): BeregningerForLøpendeBidrag {
        val manuelleVedtakOppslag = manuelleVedtakForLøpendeBidrag.tilOppslag(bpIdent)
        // Finn vedtaksid og stønadsid per periode for løpende bidrag
        val periodevedtakForLøpendePerioder = løpendeBidrag.tilVedtaksidPerPeriode(bpIdent)
        val beregningsgrunnlagUtenforManuelleVedtak = finnBeregningsgrunnlagForPeriodevedtakUtenforManuelleVedtak(
            bpIdent = bpIdent,
            periodevedtak = periodevedtakForLøpendePerioder,
            manuelleVedtakOppslag = manuelleVedtakOppslag,
        )
        val manuelleVedtakSomSkalHentes = manuelleVedtakSomSkalHentes(
            manuelleVedtakOppslag = manuelleVedtakOppslag,
            beregningsperiode = beregningsperiode,
            periodevedtak = periodevedtakForLøpendePerioder,
            beregningsgrunnlagUtenforManuelleVedtak = beregningsgrunnlagUtenforManuelleVedtak,
            bpIdent = bpIdent,
        )

        // Nøklene fra manuelle vedtak og direkte beregninger på periodevedtak utenfor manuelle vedtak er disjunkte, så + overskriver ingenting.
        val beregningerPerVedtak =
            manuelleVedtakSomSkalHentes.hentBeregningerPerVedtak(bpIdent, manuelleVedtakOppslag) +
                beregningsgrunnlagUtenforManuelleVedtak.direkteBeregningerPerPeriodevedtak
        secureLogger.info { "Hentede beregningsdata i manuelle vedtak: $beregningerPerVedtak" }

        return BeregningerForLøpendeBidrag(
            beregningerPerVedtak = beregningerPerVedtak,
            grunnlagsvedtakNøkkelPerAutomatiskPeriode =
            beregningsgrunnlagUtenforManuelleVedtak.grunnlagForAutomatiskeVedtakPeriode.mapValues { (_, grunnlagsvedtak) ->
                grunnlagsvedtak.tilVedtakForStønadNøkkel(bpIdent)
            },
        )
    }

    // Tre grunner til å hente beregning for et manuelt vedtak:
    // 1) det dekker beregningsperioden,
    // 2) en løpende periode peker direkte på det (selv om datofilteret stoppet ved et nyere tidsavgrenset vedtak),
    // 3) det er grunnlagsvedtak for et automatisk justeringsvedtak.
    private fun manuelleVedtakSomSkalHentes(
        manuelleVedtakOppslag: ManuelleVedtakOppslag,
        beregningsperiode: ÅrMånedsperiode,
        periodevedtak: List<PeriodevedtakReferanse>,
        beregningsgrunnlagUtenforManuelleVedtak: BeregningsgrunnlagForPeriodevedtakUtenforManuelleVedtak,
        bpIdent: Personident,
    ): List<VedtakForStønad> = buildList {
        addAll(manuelleVedtakOppslag.vedtakPerStønadNyesteFørst.filtrerVedtakMotBeregningsperiode(beregningsperiode))
        addAll(periodevedtak.mapNotNull { manuelleVedtakOppslag.vedtakPerNøkkel[it.vedtakNøkkel] })
        addAll(beregningsgrunnlagUtenforManuelleVedtak.grunnlagForAutomatiskeVedtakPeriode.values)
    }.distinctBy { it.tilVedtakForStønadNøkkel(bpIdent) }

    // Perioder som peker på vedtak utenfor listen av manuelle vedtak (f.eks. automatiske justeringsvedtak eller
    // innkrevingsvedtak med RESULTAT_FRA_VEDTAK). Finner enten egen/referert beregning på vedtaket eller nærmeste
    // tidligere manuelle grunnlagsvedtak som overlapper den løpende perioden.
    private fun finnBeregningsgrunnlagForPeriodevedtakUtenforManuelleVedtak(
        bpIdent: Personident,
        periodevedtak: List<PeriodevedtakReferanse>,
        manuelleVedtakOppslag: ManuelleVedtakOppslag,
    ): BeregningsgrunnlagForPeriodevedtakUtenforManuelleVedtak {
        val periodevedtakUtenforManuelleVedtakPerVedtaksid = periodevedtak
            .filterNot { it.vedtakNøkkel in manuelleVedtakOppslag.vedtakPerNøkkel }
            .groupBy { it.vedtakNøkkel.vedtaksid }

        if (periodevedtakUtenforManuelleVedtakPerVedtaksid.isEmpty()) {
            return BeregningsgrunnlagForPeriodevedtakUtenforManuelleVedtak(emptyMap(), emptyMap())
        }

        val direkteBeregningerPerPeriodevedtak = mutableMapOf<VedtakForStønadNøkkel, List<BidragBeregningResponsDto.BidragBeregning>>()
        val grunnlagForAutomatiskeVedtakPeriode = mutableMapOf<PeriodevedtakReferanse, VedtakForStønad>()

        for ((vedtaksid, periodevedtakForVedtaksid) in periodevedtakUtenforManuelleVedtakPerVedtaksid) {
            val vedtakDto = vedtakService.hentVedtak(vedtaksid)?.justerVedtakstidspunktVedtak()
            if (vedtakDto == null) {
                log.warn { "Fant ikke vedtak $vedtaksid i bidrag-vedtak. Løpende perioder for vedtaket får ikke beregning" }
                continue
            }

            for ((vedtakNøkkel, periodevedtakForNøkkel) in periodevedtakForVedtaksid.groupBy { it.vedtakNøkkel }) {
                when {
                    vedtakDto.type == Vedtakstype.ALDERSJUSTERING -> {
                        val egneBeregninger = hentBeregningerIVedtak(vedtakDto, vedtakNøkkel.stønadsid, bpIdent, manuelleVedtakOppslag)
                        if (egneBeregninger.isNotEmpty()) {
                            direkteBeregningerPerPeriodevedtak[vedtakNøkkel] = egneBeregninger
                        } else {
                            grunnlagForAutomatiskeVedtakPeriode += finnGrunnlagsvedtakPerPeriode(
                                vedtakDto,
                                vedtakNøkkel.stønadsid,
                                periodevedtakForNøkkel,
                                manuelleVedtakOppslag,
                            )
                        }
                    }

                    vedtakDto.erAutomatiskJusteringsvedtak() -> {
                        grunnlagForAutomatiskeVedtakPeriode += finnGrunnlagsvedtakPerPeriode(
                            vedtakDto,
                            vedtakNøkkel.stønadsid,
                            periodevedtakForNøkkel,
                            manuelleVedtakOppslag,
                        )
                    }

                    else -> {
                        val beregningerIVedtak = hentBeregningerIVedtak(vedtakDto, vedtakNøkkel.stønadsid, bpIdent, manuelleVedtakOppslag)
                        if (beregningerIVedtak.isNotEmpty()) {
                            direkteBeregningerPerPeriodevedtak[vedtakNøkkel] = beregningerIVedtak
                        }
                    }
                }
            }
        }

        return BeregningsgrunnlagForPeriodevedtakUtenforManuelleVedtak(
            direkteBeregningerPerPeriodevedtak = direkteBeregningerPerPeriodevedtak,
            grunnlagForAutomatiskeVedtakPeriode = grunnlagForAutomatiskeVedtakPeriode,
        )
    }

    private fun hentBeregningerIVedtak(
        vedtakDto: VedtakDto,
        stønadsid: Stønadsid,
        bpIdent: Personident,
        manuelleVedtakOppslag: ManuelleVedtakOppslag,
    ): List<BidragBeregningResponsDto.BidragBeregning> = ekstraherBeregningerFraVedtakDto(
        vedtakDto = vedtakDto,
        sak = stønadsid.sak,
        stønadstype = stønadsid.type,
        kravhaver = stønadsid.kravhaver,
        bpIdent = bpIdent,
        manuelleVedtakOppslag = manuelleVedtakOppslag,
    ).sortedByDescending { it.periode?.fom }

    private fun finnGrunnlagsvedtakPerPeriode(
        justeringsvedtak: VedtakDto,
        stønadsid: Stønadsid,
        periodevedtakListe: List<PeriodevedtakReferanse>,
        manuelleVedtakOppslag: ManuelleVedtakOppslag,
    ): Map<PeriodevedtakReferanse, VedtakForStønad> = periodevedtakListe.mapNotNull { periodevedtak ->
        finnTidligereManueltGrunnlagsvedtak(
            justeringsvedtak = justeringsvedtak,
            stønadsid = stønadsid,
            periode = periodevedtak.periode,
            manuelleVedtakOppslag = manuelleVedtakOppslag,
        )?.let { grunnlagsvedtak -> periodevedtak to grunnlagsvedtak }
    }.toMap()

    private fun finnTidligereManueltGrunnlagsvedtak(
        justeringsvedtak: VedtakDto,
        stønadsid: Stønadsid,
        periode: ÅrMånedsperiode,
        manuelleVedtakOppslag: ManuelleVedtakOppslag,
    ): VedtakForStønad? {
        val justeringsvedtakTidspunkt = justeringsvedtak.vedtakstidspunkt ?: justeringsvedtak.opprettetTidspunkt
        return manuelleVedtakOppslag.vedtakPerStønadNyesteFørst[stønadsid]
            .orEmpty()
            .firstOrNull { manueltVedtak ->
                val erFørJusteringsvedtak =
                    manueltVedtak.vedtakstidspunkt.isBefore(justeringsvedtakTidspunkt) ||
                        (manueltVedtak.vedtakstidspunkt.isEqual(justeringsvedtakTidspunkt) && manueltVedtak.vedtaksid < justeringsvedtak.vedtaksid)
                val overlapperPeriode =
                    manueltVedtak.stønadsendring.periodeListe.any { it.periode.overlapperHalvåpent(periode) }
                erFørJusteringsvedtak && overlapperPeriode
            }
    }

    // Henter beregninger for manuelle vedtak og grupperer dem per stønad. Vedtak fattet i bidrag-behandling eller med grunnlag hentes fra
    // bidrag-vedtak, øvrige vedtak hentes fra BBM.
    private fun List<VedtakForStønad>.hentBeregningerPerVedtak(
        bpIdent: Personident,
        manuelleVedtakOppslag: ManuelleVedtakOppslag,
    ): Map<VedtakForStønadNøkkel, List<BidragBeregningResponsDto.BidragBeregning>> {
        val (vedtakFraBidragVedtak, vedtakFraBBM) = partition { it.skalHenteBeregningFraBidragVedtak() }

        val beregningerFraBidragVedtak = vedtakFraBidragVedtak.map { vedtak ->
            secureLogger.info { "Henter beregning fra bidrag-vedtak for VedtakForStønad: $vedtak" }
            vedtak.tilVedtakForStønadNøkkel(bpIdent) to finnAlleBeregningerIBidragVedtak(
                vedtakForStønad = vedtak,
                bpIdent = bpIdent,
                manuelleVedtakOppslag = manuelleVedtakOppslag,
            )
        }

        val beregningerFraBBM = vedtakFraBBM.hentBeregningerFraBBM(bpIdent)

        return (beregningerFraBidragVedtak + beregningerFraBBM)
            .groupBy(keySelector = { it.first }, valueTransform = { it.second })
            .mapValues { (_, beregningerPerKilde) -> beregningerPerKilde.flatten().sortedByDescending { it.periode?.fom } }
    }

    // Henter beregninger fra BBM basert på søknadens mottatt dato. Vedtak der siste vedtakshendelse for søknaden ikke er registrert
    // med beregning i BBM (FRA_BBM = 0) filtreres bort. Vedtak der søknad eller vedtakshendelse ikke finnes beholdes.
    private fun List<VedtakForStønad>.hentBeregningerFraBBM(
        bpIdent: Personident,
    ): List<Pair<VedtakForStønadNøkkel, List<BidragBeregningResponsDto.BidragBeregning>>> {
        val vedtakMedSøknadsid = mapNotNull { vedtak ->
            val søknadsid = vedtak.behandlingsreferanser.søknadsid
            if (søknadsid == null) {
                log.warn { "Manuelt vedtak ${vedtak.vedtaksid} mangler søknadsid og kan ikke kobles mot beregning i BBM" }
            }
            søknadsid?.let { vedtak to it }
        }
        if (vedtakMedSøknadsid.isEmpty()) return emptyList()

        val bbmForespørsel = HentBeregningForSøknaderRequest(
            vedtakMedSøknadsid.map { (vedtak, søknadsid) ->
                HentBeregningForSøknad(
                    søknadsid = søknadsid,
                    saksnummer = vedtak.stønadsendring.sak.verdi,
                    personidentBarn = vedtak.stønadsendring.kravhaver,
                    stønadstype = vedtak.stønadsendring.type,
                )
            },
        )
        secureLogger.info { "Henter beregninger fra BBM: $bbmForespørsel" }
        val bbmRespons = bbmConsumer.hentBeregningForSøknader(bbmForespørsel)
        secureLogger.info { "Respons fra BBM: $bbmRespons" }

        check(bbmRespons.søknadListe.size == vedtakMedSøknadsid.size) {
            "Antall søknader i respons fra BBM (${bbmRespons.søknadListe.size}) samsvarer ikke med antall i forespørselen (${vedtakMedSøknadsid.size})"
        }

        // BBM returnerer ett element per element i forespørselen i samme rekkefølge
        return vedtakMedSøknadsid.zip(bbmRespons.søknadListe).mapNotNull { (vedtakOgSøknadsid, beregningForSøknad) ->
            val vedtak = vedtakOgSøknadsid.first
            if (beregningForSøknad.skalBeholde(vedtak)) {
                vedtak.tilVedtakForStønadNøkkel(bpIdent) to beregningForSøknad.beregningerForMottattDato(vedtak.vedtaksid)
            } else {
                null
            }
        }
    }

    private fun BeregningForSøknad.skalBeholde(vedtak: VedtakForStønad): Boolean = when {
        // Uten vedtakshendelse er det ikke mulig å vite om vedtaket har beregning. Sjekker resultatkodene i stedet.
        !hendelseFunnet -> {
            val harKunResultatUtenBeregning = vedtak.stønadsendring.periodeListe.all {
                Resultatkode.fraKode(it.resultatkode) in resultatkoderManuellVedtakUtenBeregning
            }
            log.warn {
                "Fant ikke søknad eller vedtakshendelse i BBM for søknad $søknadsid og vedtak ${vedtak.vedtaksid}. " +
                    if (harKunResultatUtenBeregning) {
                        "Vedtak inneholder bare perioder resultat som ikke krever beregning. Hopper over"
                    } else {
                        "Beholder vedtaket"
                    }
            }
            !harKunResultatUtenBeregning
        }

        erVedtakMedBeregning -> true

        else -> {
            log.info {
                "Filtrerer bort vedtak ${vedtak.vedtaksid} fordi siste vedtakshendelse for søknad " +
                    "$søknadsid ikke er registrert med beregning i BBM"
            }
            false
        }
    }

    private fun BeregningForSøknad.beregningerForMottattDato(vedtaksid: Int): List<BidragBeregningResponsDto.BidragBeregning> {
        val mottattDato = søknadMottattDato ?: return emptyList()
        return beregningListe
            .filter { it.datoSøknad == mottattDato }
            .map { it.copy(vedtaksid = vedtaksid) }
    }

    private fun finnAlleBeregningerIBidragVedtak(
        vedtakForStønad: VedtakForStønad,
        bpIdent: Personident,
        manuelleVedtakOppslag: ManuelleVedtakOppslag,
    ): List<BidragBeregningResponsDto.BidragBeregning> {
        // Henter vedtak fra bidrag-vedtak (med fullstendige opplysninger)
        val vedtakDto = vedtakService.hentVedtak(vedtakForStønad.vedtaksid)
        if (vedtakDto == null) {
            secureLogger.warn { "Fant ikke vedtak for vedtaksid ${vedtakForStønad.vedtaksid} i bidrag-vedtak." }
            return emptyList()
        }

        return ekstraherBeregningerFraVedtakDto(
            vedtakDto = vedtakDto,
            sak = vedtakForStønad.stønadsendring.sak,
            stønadstype = vedtakForStønad.stønadsendring.type,
            kravhaver = vedtakForStønad.stønadsendring.kravhaver,
            skyldner = vedtakForStønad.stønadsendring.skyldner,
            bpIdent = bpIdent,
            manuelleVedtakOppslag = manuelleVedtakOppslag,
        )
    }

    private fun ekstraherBeregningerFraVedtakDto(
        vedtakDto: VedtakDto,
        sak: Saksnummer,
        stønadstype: Stønadstype,
        kravhaver: Personident,
        bpIdent: Personident,
        manuelleVedtakOppslag: ManuelleVedtakOppslag,
        skyldner: Personident? = null,
        besøkteVedtaksider: Set<Int> = emptySet(),
    ): List<BidragBeregningResponsDto.BidragBeregning> {
        if (vedtakDto.vedtaksid in besøkteVedtaksider) return emptyList()
        val beregninger = mutableListOf<BidragBeregningResponsDto.BidragBeregning>()

        val stønadsendring =
            vedtakDto.stønadsendringListe.firstOrNull { kandidat ->
                kandidat.type == stønadstype &&
                    kandidat.sak == sak &&
                    (skyldner == null || kandidat.skyldner == skyldner) &&
                    kandidat.kravhaver == kravhaver
            }
        if (stønadsendring == null) {
            secureLogger.warn { "Fant ikke stønadsendring for vedtak ${vedtakDto.vedtaksid} i bidrag-vedtak." }
            return emptyList()
        }
        secureLogger.info { "Fant stønadsendring for vedtak ${vedtakDto.vedtaksid} i bidrag-vedtak: $stønadsendring" }

        val nesteBesøkteVedtaksider = besøkteVedtaksider + vedtakDto.vedtaksid
        val kildevedtakCache = mutableMapOf<Int, VedtakDto?>()
        val kildeberegningerPerVedtakOgPeriode = mutableMapOf<Pair<Int, ÅrMånedsperiode>, List<BidragBeregningResponsDto.BidragBeregning>>()

        stønadsendring.periodeListe.forEach { vedtaksperiode ->
            fun lagBeregning(
                beregnetBeløp: BigDecimal,
                faktiskBeløp: BigDecimal,
                stønadstype: Stønadstype,
                samværsklasse: Samværsklasse?,
                detaljer: DokumentmalSluttberegningBarnebidragDetaljer? = null,
            ) = BidragBeregningResponsDto.BidragBeregning(
                periode = vedtaksperiode.periode,
                saksnummer = sak.verdi,
                personidentBarn = kravhaver,
                datoSøknad = LocalDate.now(), // Brukes ikke
                beregnetBeløp = beregnetBeløp,
                faktiskBeløp = faktiskBeløp,
                beløpSamvær = BigDecimal.ZERO, // Brukes ikke
                stønadstype = stønadstype,
                samværsklasse = samværsklasse,
                vedtaksid = vedtakDto.vedtaksid,
                bidragJustertForNettoBarnetilleggBP = detaljer?.bidragJustertForNettoBarnetilleggBP,
                bruttoBidragEtterBarnetilleggBM = detaljer?.bruttoBidragEtterBarnetilleggBM,
                bruttoBidragEtterBarnetilleggBP = detaljer?.bruttoBidragEtterBarnetilleggBP,
                erVedtakKildeBBM = false,
            )

            // Finner sluttberegning-grunnlaget. Hvis perioden kun refererer til et annet vedtak (RESULTAT_FRA_VEDTAK),
            // løses beregningen fra kildevedtaket (inkludert automatiske justeringsvedtak) og avgrenses til denne perioden.
            val sluttberegningGrunnlag =
                vedtakDto.grunnlagListe.finnSluttberegningIReferanser(vedtaksperiode.grunnlagReferanseListe)
            if (sluttberegningGrunnlag == null) {
                val kildeVedtaksid =
                    vedtakDto.grunnlagListe.finnResultatFraAnnenVedtak(vedtaksperiode.grunnlagReferanseListe)?.vedtaksid ?: return@forEach
                val kildeBeregninger = kildeberegningerPerVedtakOgPeriode.getOrPut(kildeVedtaksid to vedtaksperiode.periode) {
                    val kildeVedtak = kildevedtakCache.getOrPut(kildeVedtaksid) {
                        vedtakService.hentVedtak(kildeVedtaksid)?.justerVedtakstidspunktVedtak()
                    }
                    val beregningerFraKildevedtak = kildeVedtak?.let {
                        ekstraherBeregningerFraVedtakDto(
                            vedtakDto = it,
                            sak = sak,
                            stønadstype = stønadstype,
                            kravhaver = kravhaver,
                            skyldner = skyldner,
                            bpIdent = bpIdent,
                            manuelleVedtakOppslag = manuelleVedtakOppslag,
                            besøkteVedtaksider = nesteBesøkteVedtaksider,
                        )
                    }.orEmpty()

                    if (beregningerFraKildevedtak.isNotEmpty()) {
                        beregningerFraKildevedtak
                    } else {
                        val stønadsid = Stønadsid(type = stønadstype, kravhaver = kravhaver, skyldner = bpIdent, sak = sak)
                        val grunnlagsvedtak = if (kildeVedtak != null && kildeVedtak.erAutomatiskJusteringsvedtak()) {
                            finnTidligereManueltGrunnlagsvedtak(
                                justeringsvedtak = kildeVedtak,
                                stønadsid = stønadsid,
                                periode = vedtaksperiode.periode,
                                manuelleVedtakOppslag = manuelleVedtakOppslag,
                            )
                        } else {
                            manuelleVedtakOppslag.vedtakPerNøkkel[VedtakForStønadNøkkel(vedtaksid = kildeVedtaksid, stønadsid = stønadsid)]
                                ?.takeUnless { it.skalHenteBeregningFraBidragVedtak() }
                        }

                        when {
                            grunnlagsvedtak == null -> emptyList()

                            grunnlagsvedtak.skalHenteBeregningFraBidragVedtak() -> {
                                val grunnlagsvedtakDto = kildevedtakCache.getOrPut(grunnlagsvedtak.vedtaksid) {
                                    vedtakService.hentVedtak(grunnlagsvedtak.vedtaksid)?.justerVedtakstidspunktVedtak()
                                }
                                grunnlagsvedtakDto?.let {
                                    ekstraherBeregningerFraVedtakDto(
                                        vedtakDto = it,
                                        sak = sak,
                                        stønadstype = stønadstype,
                                        kravhaver = kravhaver,
                                        skyldner = skyldner,
                                        bpIdent = bpIdent,
                                        manuelleVedtakOppslag = manuelleVedtakOppslag,
                                        besøkteVedtaksider = nesteBesøkteVedtaksider + kildeVedtaksid,
                                    )
                                }.orEmpty()
                            }

                            else -> listOf(grunnlagsvedtak)
                                .hentBeregningerFraBBM(bpIdent)
                                .flatMap { (_, bbmBeregninger) -> bbmBeregninger }
                        }
                    }
                }
                kildeBeregninger.forEach { kildeBeregning ->
                    val overlappendePeriode = kildeBeregning.periode?.snittHalvåpent(vedtaksperiode.periode) ?: return@forEach
                    beregninger.add(kildeBeregning.copy(periode = overlappendePeriode))
                }
                return@forEach
            }

            when (sluttberegningGrunnlag.type) {
                Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG -> {
                    val beregningsdetaljer = vedtakDto.grunnlagListe.byggSluttberegningBarnebidragDetaljer(vedtaksperiode.grunnlagReferanseListe)

                    // Hent av samvær skal bare gjøres hvis barnet ikke er regnet som selvforsørget i perioden
                    val skalHenteSamværsklasse = beregningsdetaljer?.barnetErSelvforsørget != true

                    val samværsklasse = if (skalHenteSamværsklasse) vedtakDto.grunnlagListe.finnSamværsklasse(sluttberegningGrunnlag) else null

                    beregninger.add(
                        lagBeregning(
                            beregnetBeløp = beregningsdetaljer?.beregnetBeløp ?: BigDecimal.ZERO,
                            faktiskBeløp = beregningsdetaljer?.resultatBeløp ?: BigDecimal.ZERO,
                            stønadstype = Stønadstype.BIDRAG,
                            samværsklasse = samværsklasse,
                            detaljer = beregningsdetaljer,
                        ),
                    )
                }

                Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG_ALDERSJUSTERING -> {
                    val aldersjustering = sluttberegningGrunnlag.innholdTilObjekt<SluttberegningBarnebidragAldersjustering>()
                    val samværsklasse = vedtakDto.grunnlagListe
                        .finnGrunnlagSomErReferertFraGrunnlagsreferanseListe(
                            Grunnlagstype.KOPI_SAMVÆRSPERIODE,
                            sluttberegningGrunnlag.grunnlagsreferanseListe,
                        )
                        .firstOrNull()
                        ?.innholdTilObjekt<KopiSamværsperiodeGrunnlag>()
                        ?.samværsklasse

                    beregninger.add(
                        lagBeregning(
                            beregnetBeløp = aldersjustering.beregnetBeløp,
                            faktiskBeløp = aldersjustering.resultatBeløp,
                            stønadstype = stønadstype,
                            samværsklasse = samværsklasse,
                        ),
                    )
                }

                else -> return@forEach
            }
        }
        return beregninger
    }

    private fun LøpendeBidragPeriodeResponse.filtrerForPeriode(beregningsperiode: ÅrMånedsperiode): List<LøpendeBidrag> = // Fjerner perioder som ikke overlapper med beregningsperioden
        bidragListe.mapNotNull { bidrag ->
            val beregningsperiodeTil = beregningsperiode.til
            val perioderIBeregningsperioden = bidrag.periodeListe.filter {
                it.periode.overlapper(beregningsperiode) &&
                    it.periode.fom != beregningsperiode.til &&
                    it.periode.til != beregningsperiode.fom
            }.map { løpendePeriode ->
                // Justerer periode.til til beregningsperiode.til hvis til er null eller etter beregningsperiode.til
                val periodeTil = løpendePeriode.periode.til
                val skalAvkorteTil = beregningsperiodeTil != null && (periodeTil == null || periodeTil.isAfter(beregningsperiodeTil))

                // Justerer periode.fom til beregningsperiode.fom hvis fom er før beregningsperiode.fom
                val skalAvkorteFom = løpendePeriode.periode.fom.isBefore(beregningsperiode.fom)

                if (skalAvkorteFom || skalAvkorteTil) {
                    val nyFom = if (skalAvkorteFom) beregningsperiode.fom else løpendePeriode.periode.fom
                    val nyTil = if (skalAvkorteTil) beregningsperiodeTil else periodeTil
                    løpendePeriode.copy(periode = løpendePeriode.periode.copy(fom = nyFom, til = nyTil))
                } else {
                    løpendePeriode
                }
            }
            if (perioderIBeregningsperioden.isNotEmpty()) {
                LøpendeBidrag(
                    sak = bidrag.sak,
                    type = bidrag.type,
                    kravhaver = bidrag.kravhaver,
                    mottaker = bidrag.mottaker,
                    periodeListe = perioderIBeregningsperioden,
                )
            } else {
                null
            }
        }
}

data class LøpendeBidragMedBeregning(
    val sak: Saksnummer,
    val type: Stønadstype,
    val kravhaver: Personident,
    val mottaker: Personident? = null,
    val periodeListe: List<LøpendeBidragPeriodeMedBeregning>,
)

data class LøpendeBidragPeriodeMedBeregning(
    val periode: ÅrMånedsperiode,
    val løpendeBeløp: BigDecimal,
    val valutakode: String,
    val beregning: BidragBeregningResponsDto.BidragBeregning?,
)

// Kobler løpende bidrag til beregningen fra det aktuelle vedtaket og splitter perioden dersom flere beregningsperioder overlapper.
// BBM-listen er allerede filtrert på søknadens mottatt dato.
private fun List<LøpendeBidrag>.medBeregning(
    bpIdent: Personident,
    beregninger: BeregningerForLøpendeBidrag,
): List<LøpendeBidragMedBeregning> = map { løpendeBidrag ->
    val stønadsid = løpendeBidrag.tilStønadsid(bpIdent)
    LøpendeBidragMedBeregning(
        sak = løpendeBidrag.sak,
        type = løpendeBidrag.type,
        kravhaver = løpendeBidrag.kravhaver,
        mottaker = løpendeBidrag.mottaker,
        periodeListe = løpendeBidrag.periodeListe.flatMap { løpendePeriode ->
            val beregningerForPerioden = løpendePeriode.tilPeriodevedtakReferanse(stønadsid)
                ?.let(beregninger::beregningerFor)
                .orEmpty()
            løpendePeriode.splittMotBeregninger(beregningerForPerioden)
        },
    )
}

/**
 * Splitter den løpende bidragsperioden i delperioder slik at hver delperiode kobles til
 * beregningen som gjelder for det tidsrommet.
 *
 * Hvorfor vi splitter:
 * Et vedtak kan ha flere beregningsperioder (f.eks. ved endring i samværsklasse eller
 * underholdskostnad), mens beløpshistorikken likevel kan ha én sammenhengende løpende periode
 * (f.eks. når løpende beløp er likt eller etter indeksregulering). For å få med riktige
 * beregningsdetaljer per tidsrom må den løpende perioden splittes ved beregningsgrensene.
 *
 * Eksempel:
 * Et vedtak fattes med to beregningsperioder:
 * - `[2024-07, 2024-09)`: samværsklasse 1 (beregning B1)
 * - `[2024-09, null)`: samværsklasse 2 (beregning B2)
 * Hvis løpende bidrag fra beløpshistorikk kommer inn som én periode `[2024-07, null)`,
 * splittes den i `[2024-07, 2024-09)` med B1 og `[2024-09, null)` med B2.
 *
 * Delperioder som ingen beregning dekker (hull før, mellom eller etter beregningene, f.eks.
 * når et senere justeringsvedtak peker tilbake på et eldre grunnlagsvedtak) får nyeste
 * beregning som fallback. [beregninger] forventes sortert synkende på fom.
 * Perioder er halvåpne `[fom, til)`, der `til == null` betyr åpen slutt.
 */
private fun BidragPeriode.splittMotBeregninger(
    beregninger: List<BidragBeregningResponsDto.BidragBeregning>,
): List<LøpendeBidragPeriodeMedBeregning> {
    fun lagDelperiode(
        delperiode: ÅrMånedsperiode,
        beregning: BidragBeregningResponsDto.BidragBeregning?,
    ) = LøpendeBidragPeriodeMedBeregning(
        periode = delperiode,
        løpendeBeløp = løpendeBeløp,
        valutakode = valutakode,
        beregning = beregning,
    )

    val nyesteBeregning = beregninger.firstOrNull()

    // Klipp beregningene til denne bidragsperioden og sorter kronologisk (tidligste fom først).
    val overlappendeBeregninger = beregninger
        .mapNotNull { beregning -> beregning.periode?.snittHalvåpent(periode)?.let { overlapp -> overlapp to beregning } }
        .sortedWith(compareBy<Pair<ÅrMånedsperiode, *>> { it.first.fom }.thenBy(nullsLast()) { it.first.til })

    if (overlappendeBeregninger.isEmpty()) {
        return listOf(lagDelperiode(periode, nyesteBeregning))
    }

    val delperioder = mutableListOf<LøpendeBidragPeriodeMedBeregning>()
    var nesteUdekketeFom = periode.fom
    val periodeTil = periode.til

    for ((overlapp, beregning) in overlappendeBeregninger) {
        // Stopp når hele bidragsperioden er dekket.
        if (periodeTil != null && nesteUdekketeFom >= periodeTil) break

        // Fyll eventuelt hull før denne beregningen med nyeste beregning (fallback).
        if (nesteUdekketeFom < overlapp.fom) {
            delperioder.add(lagDelperiode(ÅrMånedsperiode(nesteUdekketeFom, overlapp.fom), nyesteBeregning))
            nesteUdekketeFom = overlapp.fom
        }

        // To beregninger kan overlappe hverandre; hopp over denne hvis den allerede er dekket.
        val overlappTil = overlapp.til
        if (overlappTil != null && nesteUdekketeFom >= overlappTil) continue

        delperioder.add(lagDelperiode(ÅrMånedsperiode(nesteUdekketeFom, overlappTil), beregning))

        // Åpen slutt (til == null) dekker resten av bidragsperioden.
        if (overlappTil == null) return delperioder
        nesteUdekketeFom = overlappTil
    }

    // Fyll eventuell gjenstående del på slutten av bidragsperioden med nyeste beregning (fallback).
    if (periodeTil == null || nesteUdekketeFom < periodeTil) {
        delperioder.add(lagDelperiode(ÅrMånedsperiode(nesteUdekketeFom, periodeTil), nyesteBeregning))
    }

    return delperioder
}

private fun ÅrMånedsperiode.overlapperHalvåpent(annenPeriode: ÅrMånedsperiode): Boolean = (til == null || annenPeriode.fom < til) && (annenPeriode.til == null || fom < annenPeriode.til)

private fun ÅrMånedsperiode.snittHalvåpent(annenPeriode: ÅrMånedsperiode): ÅrMånedsperiode? {
    if (!overlapperHalvåpent(annenPeriode)) return null
    return ÅrMånedsperiode(maxOf(fom, annenPeriode.fom), listOfNotNull(til, annenPeriode.til).minOrNull())
}

// Søknadsbarn med full beregningsperiode beregnes i sin helhet i denne behandlingen,
// og skal derfor ikke inkluderes som løpende bidrag.
private fun BidragsberegningOrkestratorRequestV2.søknadsbarnMedFullBeregningsperiode(
    beregningsperiode: ÅrMånedsperiode,
): Set<PersonStønad> = beregningBarn
    .filter { it.beregningsperiode.fom == beregningsperiode.fom }
    .mapNotNullTo(mutableSetOf()) { barn ->
        grunnlagsliste
            .find { it.type == Grunnlagstype.PERSON_SØKNADSBARN && it.referanse == barn.søknadsbarnreferanse }
            ?.innholdTilObjekt<Person>()
            ?.ident
            ?.let { PersonStønad(ident = it.verdi, stønadstype = barn.stønadstype) }
    }

// Oppslag i manuelle vedtak. Vedtakstidspunktet for Bisys-vedtak er allerede justert i Vedtaksfiltrering.
private data class ManuelleVedtakOppslag(
    val vedtakPerNøkkel: Map<VedtakForStønadNøkkel, VedtakForStønad>,
    /** Sortert nyeste først (vedtakstidspunkt, deretter vedtaksid). */
    val vedtakPerStønadNyesteFørst: Map<Stønadsid, List<VedtakForStønad>>,
)

private fun List<VedtakForStønad>.tilOppslag(bpIdent: Personident) = ManuelleVedtakOppslag(
    vedtakPerNøkkel = associateBy { it.tilVedtakForStønadNøkkel(bpIdent) },
    vedtakPerStønadNyesteFørst = sortedWith(compareByDescending<VedtakForStønad> { it.vedtakstidspunkt }.thenByDescending { it.vedtaksid })
        .groupBy { it.tilStønadsid(bpIdent) },
)

private fun List<LøpendeBidrag>.tilVedtaksidPerPeriode(bpIdent: Personident): List<PeriodevedtakReferanse> = flatMap { løpendeBidrag ->
    val stønadsid = løpendeBidrag.tilStønadsid(bpIdent)
    løpendeBidrag.periodeListe.mapNotNull { it.tilPeriodevedtakReferanse(stønadsid) }
}.distinct()

private fun BidragPeriode.tilPeriodevedtakReferanse(stønadsid: Stønadsid): PeriodevedtakReferanse? = vedtaksid?.let {
    PeriodevedtakReferanse(
        vedtakNøkkel = VedtakForStønadNøkkel(vedtaksid = it, stønadsid = stønadsid),
        periode = periode,
    )
}

private fun VedtakForStønad.skalHenteBeregningFraBidragVedtak() = erFattetIBidragBehandling() || inneholderGrunnlag

private fun VedtakForStønad.erFattetIBidragBehandling() = behandlingsreferanser.any { it.kilde == BehandlingsrefKilde.BEHANDLING_ID }

private data class BeregningerForLøpendeBidrag(
    val beregningerPerVedtak: Map<VedtakForStønadNøkkel, List<BidragBeregningResponsDto.BidragBeregning>>,
    val grunnlagsvedtakNøkkelPerAutomatiskPeriode: Map<PeriodevedtakReferanse, VedtakForStønadNøkkel>,
) {
    // Automatiske justeringsvedtak har ingen egen beregning og bruker beregningen fra grunnlagsvedtaket.
    fun beregningerFor(periodevedtak: PeriodevedtakReferanse): List<BidragBeregningResponsDto.BidragBeregning> {
        val vedtakNøkkelMedBeregning = grunnlagsvedtakNøkkelPerAutomatiskPeriode[periodevedtak] ?: periodevedtak.vedtakNøkkel
        return beregningerPerVedtak[vedtakNøkkelMedBeregning].orEmpty()
    }
}

private data class BeregningsgrunnlagForPeriodevedtakUtenforManuelleVedtak(
    val direkteBeregningerPerPeriodevedtak: Map<VedtakForStønadNøkkel, List<BidragBeregningResponsDto.BidragBeregning>>,
    val grunnlagForAutomatiskeVedtakPeriode: Map<PeriodevedtakReferanse, VedtakForStønad>,
)

private data class VedtakForStønadNøkkel(
    val vedtaksid: Int,
    val stønadsid: Stønadsid,
)

private data class PeriodevedtakReferanse(
    val vedtakNøkkel: VedtakForStønadNøkkel,
    val periode: ÅrMånedsperiode,
)

private fun LøpendeBidrag.tilStønadsid(bpIdent: Personident) = Stønadsid(
    type = type,
    kravhaver = kravhaver,
    skyldner = bpIdent,
    sak = sak,
)

private fun VedtakForStønad.tilStønadsid(bpIdent: Personident) = Stønadsid(
    type = stønadsendring.type,
    kravhaver = stønadsendring.kravhaver,
    skyldner = bpIdent,
    sak = stønadsendring.sak,
)

private fun VedtakDto.erAutomatiskJusteringsvedtak(): Boolean = kilde == Vedtakskilde.AUTOMATISK ||
    type == Vedtakstype.INDEKSREGULERING ||
    type == Vedtakstype.ALDERSJUSTERING

private fun VedtakForStønad.tilVedtakForStønadNøkkel(bpIdent: Personident) = VedtakForStønadNøkkel(
    vedtaksid = vedtaksid,
    stønadsid = tilStønadsid(bpIdent),
)

// Skal returnere alle vedtak som overlapper med beregningsperioden. Listen med vedtak er sortert på vedtakstidspunkt descending slik at
// nyeste kommer først.
fun Map<Stønadsid, List<VedtakForStønad>>.filtrerVedtakMotBeregningsperiode(beregningsperiode: ÅrMånedsperiode): List<VedtakForStønad> {
    val relevanteVedtakListe = mutableListOf<VedtakForStønad>()
    this.forEach { (_, vedtakListe) ->
        run {
            vedtakListe.forEach { vedtak ->
                if (vedtak.stønadsendring.periodeListe.firstOrNull()?.periode?.fom?.isBefore(beregningsperiode.fom.plusMonths(1)) == true) {
                    // vedtaket dekker starten av beregningsperioden og vi kan avslutte søket
                    relevanteVedtakListe.add(vedtak)
                    return@run
                }
                relevanteVedtakListe.add(vedtak)
            }
        }
    }
    return relevanteVedtakListe
}

fun List<LøpendeBidragMedBeregning>.tilBeregnGrunnlag(
    bpReferanse: String,
    søknadsbarnListe: List<PersonStønad>,
    løpendeBarnFødselsdatoMap: Map<Personident, LocalDate?>,
    personConsumer: BeregningPersonConsumer,
    request: BidragsberegningOrkestratorRequestV2,
    utlandssakerListe: List<String>,
): List<BeregnGrunnlag> {
    val beregnGrunnlagListe = mutableListOf<BeregnGrunnlag>()

    this.sortedBy { it.kravhaver }.forEach { løpendeBidrag ->
        val grunnlagListe = mutableListOf<GrunnlagDto>()

        val utlandssak = utlandssakerListe.contains(løpendeBidrag.sak.verdi)
        val oppfostringsbidrag = løpendeBidrag.type == Stønadstype.OPPFOSTRINGSBIDRAG

        var bMReferanse: String

        if (utlandssak || oppfostringsbidrag) {
            // Sjekker om referanse for BM ligger i grunnlaget, ellers oppretter vi en ny referanse. Egen logikk for oppfostring og utland siden
            // fødselsdato ikke ligger i PDL.
            bMReferanse = request.grunnlagsliste.filter { it.erPerson() }.find {
                it.personIdent == løpendeBidrag.mottaker?.verdi
            }?.referanse ?: Grunnlagstype.PERSON_BIDRAGSMOTTAKER.tilPersonreferanse(
                (løpendeBidrag.mottaker.hashCode().toString()),
                (løpendeBidrag.mottaker!!.verdi + 1).hashCode(),
            )
        } else {
            // For utlandssaker og oppfostringsbidrag skal det ikke hentes inn løpende bidrag, da disse ikke skal påvirke beregningen.
            // Det opprettes likevel et grunnlagsobjekt for å unngå feil i beregningen
            val bMFødselsdato = løpendeBidrag.mottaker?.let {
                try {
                    personConsumer.hentFødselsdatoForPerson(løpendeBidrag.mottaker!!)
                } catch (e: RestClientResponseException) {
                    if (e.statusCode == HttpStatus.FORBIDDEN) {
                        // Hvis SB ikke har tilgang til person så bør ikke det feile i løpende bidrag sjekken.
                        // Fødselsdato er ikke viktig å lagre for BM så ignorerer
                        return@let null
                    }
                    throw e
                }
            } ?: LocalDate.MAX

            // Sjekker om referanse for BM ligger i grunnlaget, ellers oppretter vi en ny referanse
            bMReferanse = request.grunnlagsliste.find {
                it.erPerson() && it.personIdent == løpendeBidrag.mottaker?.verdi
            }?.referanse ?: Grunnlagstype.PERSON_BIDRAGSMOTTAKER.tilPersonreferanse(
                (bMFødselsdato.toCompactString()),
                (løpendeBidrag.mottaker!!.verdi + 1).hashCode(),
            )
        }

        val grunnlagsobjektBP = request.grunnlagsliste.bidragspliktig as GrunnlagDto

        // Henter referanser for barn som er søknadsbarn. Andre barn (ikke søknadsbarn) vil få generert egen referanse
        val barnetErSøknadsbarn = PersonStønad(ident = løpendeBidrag.kravhaver.verdi, stønadstype = løpendeBidrag.type) in søknadsbarnListe

        val søknadsbarnRef: String? = if (barnetErSøknadsbarn) {
            request.grunnlagsliste
                .firstOrNull { it.type == Grunnlagstype.PERSON_SØKNADSBARN && it.personIdent == løpendeBidrag.kravhaver.verdi }
                ?.referanse
        } else {
            null
        }

        // For barn som ikke er søknadsbarn skal det ikke gjøres noen avgrensning av løpendeBidragsperioder.
        val beregningsperiodeBarn = if (!barnetErSøknadsbarn) {
            null
        } else {
            // For søknadsbarn så skal det bare returneres løpende bidrag utenfor barnets beregningsperiode.
            request.beregningBarn.firstOrNull { it.søknadsbarnreferanse == søknadsbarnRef }?.beregningsperiode
        }
        var løpendeBarnReferanse: String? = null
        if (!barnetErSøknadsbarn) {
            // barnet er ikke søknadsbarn, hent fødselsdato fra løpendeBarnFødselsdatoMap
            // Sjekker om barnet ligger som grunnlagsobjekt fra før. Hvis ikke så skal det genereres et grunnlagsobjekt for barnet.
            val grunnlagsobjektKravhaverFraInput = request.grunnlagsliste.find {
                it.erPerson() && it.personIdent == løpendeBidrag.kravhaver.verdi
            }
            val fødselsdato = løpendeBarnFødselsdatoMap[løpendeBidrag.kravhaver]
            løpendeBarnReferanse = grunnlagsobjektKravhaverFraInput?.referanse ?: Grunnlagstype.PERSON_BARN_BIDRAGSPLIKTIG.tilPersonreferanse(
                (fødselsdato.toCompactString() + "_innhentet"),
                (løpendeBidrag.kravhaver.verdi + 1).hashCode(),
            )

            val grunnlagsobjektKravhaver = grunnlagsobjektKravhaverFraInput
                ?: GrunnlagDto(
                    referanse = løpendeBarnReferanse,
                    gjelderReferanse = bpReferanse,
                    gjelderBarnReferanse = null,
                    type = Grunnlagstype.PERSON_BARN_BIDRAGSPLIKTIG,
                    innhold = POJONode(
                        Person(
                            ident = løpendeBidrag.kravhaver,
                            navn = null,
                            fødselsdato = fødselsdato ?: LocalDate.parse("2021-01-01"),
                            bidragsmottaker = bMReferanse,
                            delAvOpprinneligBehandling = false,
                        ),
                    ),
                )

            grunnlagListe.add(grunnlagsobjektKravhaver)
        }

        // Sjekker om det er angitt en opphørsdato for barnet og bruker eventuelt denne til å begrense løpende bidrag. Hvis ikke så brukes fom-dato i
        // barnets beregningsperiode.
        val opphørsdato = request.beregningBarn.firstOrNull { it.søknadsbarnreferanse == søknadsbarnRef }?.opphørsdato

        val begrensTilÅrMåned = when {
            opphørsdato != null && (beregningsperiodeBarn?.fom == null || opphørsdato.isBefore(beregningsperiodeBarn.fom)) -> opphørsdato
            else -> beregningsperiodeBarn?.fom
        }

        var justertLøpendeBidragFørsteFom: YearMonth? = null
        var justertLøpendeBidragSisteTil: YearMonth? = null

        løpendeBidrag.periodeListe.forEach { løpendeBidragPeriode ->
            // Sjekker løpendeBidragPerioder mot beregningsperiodeBarn. Perioder som helt overlapper beregningsperiodeBarn skal ignoreres
            // og perioder som delvis overlapper skal avkortes slik at det ikke finnes doble perioder.
            val justertPeriode = if (!barnetErSøknadsbarn) {
                løpendeBidragPeriode.periode
            } else {
                justerPeriodeMotBegrensTilÅrMåned(
                    periode = løpendeBidragPeriode.periode,
                    begrensTilÅrMåned = begrensTilÅrMåned,
                )
            }

            // Fortsett kun hvis det finnes justert periode
            if (justertPeriode == null) return@forEach

            if (justertLøpendeBidragFørsteFom == null) {
                justertLøpendeBidragFørsteFom = justertPeriode.fom
            }
            justertLøpendeBidragSisteTil = justertPeriode.til

            // Utlandsvedtak og oppfostringsvedtak skal ikke ha beregningsdata.
            val beregning = løpendeBidragPeriode.beregning.takeUnless { utlandssak || oppfostringsbidrag }

            // Opprett grunnlag for hver justerte periode
            val gjelderBarnReferanse = søknadsbarnRef ?: løpendeBarnReferanse

            grunnlagListe.add(
                GrunnlagDto(
                    referanse = "innhentet_løpende_bidrag_${bpReferanse}_$gjelderBarnReferanse" +
                        "_${justertPeriode.fom.toCompactString()}${
                            justertPeriode.til?.let {
                                "_${it.toCompactString()}"
                            } ?: ""
                        }",
                    gjelderReferanse = bpReferanse,
                    gjelderBarnReferanse = gjelderBarnReferanse,
                    type = Grunnlagstype.LØPENDE_BIDRAG_PERIODE,
                    innhold = POJONode(
                        LøpendeBidragPeriode(
                            periode = justertPeriode,
                            saksnummer = Saksnummer(løpendeBidrag.sak.verdi),
                            stønadstype = løpendeBidrag.type,
                            løpendeBeløp = løpendeBidragPeriode.løpendeBeløp,
                            valutakode = Valutakode.valueOf(løpendeBidragPeriode.valutakode),
                            samværsklasse = beregning?.samværsklasse,
                            beregnetBeløp = beregning?.beregnetBeløp?.avrundetTilNærmesteTier ?: løpendeBidragPeriode.løpendeBeløp,
                            faktiskBeløp = beregning?.faktiskBeløp ?: løpendeBidragPeriode.løpendeBeløp,
                            sakskategori = if (utlandssak) Sakskategori.UTLAND else Sakskategori.NASJONAL,
                            vedtaksid = beregning?.vedtaksid,
                            bidragJustertForNettoBarnetilleggBP = beregning?.bidragJustertForNettoBarnetilleggBP,
                            bruttoBidragEtterBarnetilleggBM = beregning?.bruttoBidragEtterBarnetilleggBM,
                            bruttoBidragEtterBarnetilleggBP = beregning?.bruttoBidragEtterBarnetilleggBP,
                            erVedtakKildeBBM = beregning?.erVedtakKildeBBM ?: false,
                        ),
                    ),
                ),
            )
        }

        if (grunnlagListe.any { it.type == Grunnlagstype.LØPENDE_BIDRAG_PERIODE }) {
            grunnlagListe.add(grunnlagsobjektBP)

            beregnGrunnlagListe.add(
                BeregnGrunnlag(
                    periode = ÅrMånedsperiode(
                        fom = justertLøpendeBidragFørsteFom!!,
                        til = justertLøpendeBidragSisteTil,
                    ),
                    opphørsdato = null,
                    stønadstype = løpendeBidrag.type,
                    søknadsbarnReferanse = søknadsbarnRef ?: løpendeBarnReferanse!!,
                    grunnlagListe = grunnlagListe,
                ),
            )
            if (barnetErSøknadsbarn) {
                val grunnlagsobjektSøknadsbarn = request.grunnlagsliste.first {
                    it.type == Grunnlagstype.PERSON_SØKNADSBARN &&
                        it.referanse == søknadsbarnRef
                }
                grunnlagListe.add(grunnlagsobjektSøknadsbarn)
            }
        }
    }
    return beregnGrunnlagListe
}

/**
 * Justerer en periode med løpende bidrag mot år og måned som løpende bidrag skal begrenses til. BegrensTilÅrMåned er enten fomdato i barnets
 * beregningsperiode eller opphørsdato.
 * - Perioder som starter etter begrensTilÅrMåned ignoreres (returnerer tom liste)
 * - Perioder som delvis overlapper avkortes slik at de ikke overlapper
 * - Perioder uten overlapp returneres uendret
 *
 * @return Liste med justerte perioder (kan være tom, én eller to perioder)
 */
private fun justerPeriodeMotBegrensTilÅrMåned(periode: ÅrMånedsperiode, begrensTilÅrMåned: YearMonth?): ÅrMånedsperiode? {
    // Hvis beregningsperiodeBarn er null er barnet ikke et søknadsbarn
    if (begrensTilÅrMåned == null) {
        return periode
    }

    // Sjekk om perioden helt overlapper med beregningsperiodeBarn (skal ignoreres)
    if (erHeltInnenfor(periode.fom, begrensTilÅrMåned)) {
        return null
    }

    // Sjekk om det er noen overlapp
    if (!harOverlapp(periode.til, begrensTilÅrMåned)) {
        return periode
    }

    // Delvis overlapp - avkort perioden
    var resultat: ÅrMånedsperiode? = null

    // Del før begrensTilÅrMåned
    if (periode.fom.isBefore(begrensTilÅrMåned)) {
        resultat = ÅrMånedsperiode(periode.fom, begrensTilÅrMåned)
    }

    return resultat
}

/**
 * Sjekker om en periode starter samtidig som eller etter begrensTilÅrMåned. Skal da ikke returneres
 */
private fun erHeltInnenfor(periodeFom: YearMonth, begrensTilÅrMåned: YearMonth): Boolean = !periodeFom.isBefore(begrensTilÅrMåned)

/**
 * Sjekker om perioden overlapper med begrensTilÅrMåned. Overlapp hvis periodeTil er null eller etter begrensTilÅrMåned.
 */
private fun harOverlapp(periodeTil: YearMonth?, begrensTilÅrMåned: YearMonth): Boolean = periodeTil == null || periodeTil.isAfter(begrensTilÅrMåned)
