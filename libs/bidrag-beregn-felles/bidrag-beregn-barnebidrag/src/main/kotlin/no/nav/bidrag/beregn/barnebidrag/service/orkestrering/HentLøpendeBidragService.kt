package no.nav.bidrag.beregn.barnebidrag.service.orkestrering

import com.fasterxml.jackson.databind.node.POJONode
import io.github.oshai.kotlinlogging.KotlinLogging
import io.micrometer.core.annotation.Timed
import no.nav.bidrag.beregn.barnebidrag.service.external.BeregningBBMConsumer
import no.nav.bidrag.beregn.barnebidrag.service.external.BeregningPersonConsumer
import no.nav.bidrag.beregn.barnebidrag.service.external.VedtakService
import no.nav.bidrag.beregn.core.util.justerVedtakstidspunkt
import no.nav.bidrag.beregn.core.util.justerVedtakstidspunktVedtak
import no.nav.bidrag.beregn.vedtak.erUendretBidrag
import no.nav.bidrag.beregn.vedtak.Vedtaksfiltrering
import no.nav.bidrag.commons.util.secureLogger
import no.nav.bidrag.domene.enums.beregning.Resultatkode
import no.nav.bidrag.domene.enums.beregning.Resultatkode.Companion.erAvslag
import no.nav.bidrag.domene.enums.beregning.Resultatkode.Companion.erManuellVedtak
import no.nav.bidrag.domene.enums.beregning.Resultatkode.Companion.erOpphør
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
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BeregningGrunnlagV2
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
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakPeriodeDto
import no.nav.bidrag.transport.behandling.vedtak.response.finnResultatFraAnnenVedtak
import no.nav.bidrag.transport.behandling.vedtak.response.søknadsid
import no.nav.bidrag.transport.behandling.vedtak.response.tilStønadsid
import no.nav.bidrag.transport.dokumentmaler.DokumentmalSluttberegningBarnebidragDetaljer
import no.nav.bidrag.transport.felles.toCompactString
import no.nav.bidrag.transport.person.PersonStønad
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClientResponseException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

private val log = KotlinLogging.logger {}

val resultatkoderManuellVedtakUtenBeregning = listOf(
    Resultatkode.INNVILGET_VEDTAK,
    Resultatkode.PRIVAT_AVTALE,
    Resultatkode.SKJØNN_UTLANDET,
    Resultatkode.UTENLANDSK_AVGJØRELSE,
)

@Service
@Import(Vedtaksfiltrering::class)
class HentLøpendeBidragService(private val vedtakService: VedtakService, private val bbmConsumer: BeregningBBMConsumer) {
    fun hentLøpendeBidragForPeriode(bpIdent: Personident, periode: ÅrMånedsperiode): List<LøpendeBidragMedBeregning> {
        val løpendeBidrag = vedtakService.hentAlleStønaderForBidragspliktig(
            LøpendeBidragPeriodeRequest(bpIdent, periode),
        ).filtrerForPeriode(periode)
        if (løpendeBidrag.isEmpty()) return emptyList()

        val manuelleVedtak = hentManuelleVedtakForLøpendeBidrag(bpIdent, løpendeBidrag).tilOppslag(bpIdent)
        val beregninger = hentBeregningerForLøpendeBidrag(bpIdent, løpendeBidrag, manuelleVedtak, periode)
        return løpendeBidrag.medBeregning(bpIdent, manuelleVedtak, beregninger, krevMatchendePeriode = true)
    }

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
            val manuelleVedtakOppslag = hentManuelleVedtakForLøpendeBidrag(bpIdent, løpendeBidrag).tilOppslag(bpIdent)
            val beregningerPerVedtak = hentBeregningerForLøpendeBidrag(bpIdent, løpendeBidrag, manuelleVedtakOppslag)
            løpendeBidrag.medBeregning(bpIdent, manuelleVedtakOppslag, beregningerPerVedtak)
        }
    } catch (e: Exception) {
        log.error(e) { "Det skjedde en feil ved opprettelse av grunnlag for løpende bidrag for BP evnevurdering: ${e.message}" }
        throw e
    }

    @Timed
    fun hentLøpendeBidragMedBeregning(
        bpIdent: Personident,
        løpendeBidrag: List<LøpendeBidrag>,
        beregningsperiode: ÅrMånedsperiode,
        gyldigTidspunkt: LocalDateTime? = null,
    ): List<LøpendeBidragMedBeregning> {
        val filtrerteLøpendeBidrag = LøpendeBidragPeriodeResponse(løpendeBidrag).filtrerForPeriode(beregningsperiode)
        if (filtrerteLøpendeBidrag.isEmpty()) {
            return emptyList()
        }
        val manuelleVedtakOppslag = hentManuelleVedtakForLøpendeBidrag(
            bpIdent = bpIdent,
            løpendeBidrag = filtrerteLøpendeBidrag,
            gyldigTidspunkt = gyldigTidspunkt,
        ).tilOppslag(bpIdent)
        val beregningerPerVedtak = hentBeregningerForLøpendeBidrag(bpIdent, filtrerteLøpendeBidrag, manuelleVedtakOppslag)
        return filtrerteLøpendeBidrag.medBeregning(bpIdent, manuelleVedtakOppslag, beregningerPerVedtak)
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
        gyldigTidspunkt: LocalDateTime? = null,
    ): List<VedtakForStønad> {
        val løpendeStønader = løpendeBidrag.mapTo(mutableSetOf()) { it.tilStønadsid(bpIdent) }
        return vedtakService.finnAlleManuelleVedtakForBp(HentManuelleVedtakRequest(skyldner = bpIdent))
            .filter { it.tilStønadsid(bpIdent) in løpendeStønader }
            .filter { gyldigTidspunkt == null || !it.justerVedtakstidspunkt().vedtakstidspunkt.isAfter(gyldigTidspunkt) }
            .also {
                secureLogger.info { "Hentede manuelle vedtak filtrert mot løpende bidrag: ${it.joinToString()} for BP: ${bpIdent.verdi}" }
            }
    }

    private fun hentBeregningerForLøpendeBidrag(
        bpIdent: Personident,
        løpendeBidrag: List<LøpendeBidrag>,
        manuelleVedtakData: ManuelleVedtakData,
        // Beregningsperiode brukes i feks særbidrag hvor det skal bare hente løpende bidrag for en periode
        // Istedenfor å hente for siste løpende periode så kan det hentes for en spesifik periode pga klage
        beregningsperiode: ÅrMånedsperiode? = null,
    ): Map<VedtakStønadsid, List<BidragBeregningResponsDto.BidragBeregning>> {
        // Finn unike manuelle vedtak som matcher de løpende periodene og hent beregninger kun for disse.
        val relevanteManuelleVedtak = løpendeBidrag.flatMap { bidrag ->
            val stønadsid = bidrag.tilStønadsid(bpIdent)
            bidrag.periodeListe.mapNotNull {
                manuelleVedtakData.finnManueltVedtakFor(stønadsid, it)
                    ?: manuelleVedtakData.finnNyesteOverlappendeVedtak(stønadsid, it.periode)
            }
        }.distinctBy { it.tilVedtakStønadsid(bpIdent) }
            .filter { it.stønadsendring.periodeListe.isNotEmpty() }
            .filter {
                val erManuellVedtak = it.stønadsendring.periodeListe.all {
                    Resultatkode.fraKode(it.resultatkode)?.erManuellVedtak() == true
                }
                !erManuellVedtak
            }

        return relevanteManuelleVedtak.hentBeregningerPerVedtak(bpIdent, manuelleVedtakData, beregningsperiode).also {
            secureLogger.info { "Hentede beregningsdata i manuelle vedtak: $it" }
        }
    }

    // Henter beregninger for manuelle vedtak og grupperer dem per vedtak. Vedtak fattet i bidrag-behandling eller med grunnlag hentes fra
    // bidrag-vedtak, øvrige vedtak hentes fra BBM.
    private fun List<VedtakForStønad>.hentBeregningerPerVedtak(
        bpIdent: Personident,
        manuelleVedtakData: ManuelleVedtakData,
        beregningsperiode: ÅrMånedsperiode? = null,
    ): Map<VedtakStønadsid, List<BidragBeregningResponsDto.BidragBeregning>> {
        val (vedtakFraBidragVedtak, vedtakFraBBM) = partition { it.skalHenteBeregningFraBidragVedtak() }
            .let { (a, b) -> a.toMutableList() to b.toMutableList() }

        val beregningerFraBidragVedtak = vedtakFraBidragVedtak.mapNotNull { vedtak ->
            secureLogger.info { "Henter beregning fra bidrag-vedtak for VedtakForStønad: $vedtak" }
            val vedtakDto = vedtakService.hentVedtak(vedtak.vedtaksid)
            val harSluttberegning = vedtakDto?.grunnlagListe?.any { it.type.name.startsWith("SLUTTBEREGNING_", ignoreCase = true) } ?: false
            if (!harSluttberegning && vedtak.kildeapplikasjon == "bisys") {
                secureLogger.info { "Vedtak $vedtak fra Bisys har ingen sluttberegning eller er manuell vedtak uten grunnlag, henter beregning fra BBM" }
                vedtakFraBBM.add(vedtak)
                return@mapNotNull null
            }

            vedtak.tilVedtakStønadsid(bpIdent) to finnAlleBeregningerIBidragVedtak(
                vedtakForStønad = vedtak,
                bpIdent = bpIdent,
                manuelleVedtakData = manuelleVedtakData,
                beregningsperiode = beregningsperiode,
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
    ): List<Pair<VedtakStønadsid, List<BidragBeregningResponsDto.BidragBeregning>>> {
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
        log.info { "Henter beregninger fra BBM for ${bbmForespørsel.søknadListe.size} søknader" }
        val bbmRespons = bbmConsumer.hentBeregningForSøknader(bbmForespørsel)
        log.info { "Mottok beregninger fra BBM for ${bbmRespons.søknadListe.size} søknader" }

        check(bbmRespons.søknadListe.size == vedtakMedSøknadsid.size) {
            "Antall søknader i respons fra BBM (${bbmRespons.søknadListe.size}) samsvarer ikke med antall i forespørselen (${vedtakMedSøknadsid.size})"
        }

        // BBM returnerer ett element per element i forespørselen i samme rekkefølge
        return vedtakMedSøknadsid.zip(bbmRespons.søknadListe).mapNotNull { (vedtakOgSøknadsid, beregningForSøknad) ->
            val vedtak = vedtakOgSøknadsid.first
            if (beregningForSøknad.skalBeholde(vedtak)) {
                vedtak.tilVedtakStønadsid(bpIdent) to beregningForSøknad.beregningerForMottattDato(vedtak.vedtaksid)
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
        manuelleVedtakData: ManuelleVedtakData,
        vedtakDto: VedtakDto? = null,
        beregningsperiode: ÅrMånedsperiode? = null,
    ): List<BidragBeregningResponsDto.BidragBeregning> {
        // Henter vedtak fra bidrag-vedtak (med fullstendige opplysninger)
        val vedtakDto = vedtakDto ?: vedtakService.hentVedtak(vedtakForStønad.vedtaksid)
        if (vedtakDto == null) {
            secureLogger.warn { "Fant ikke vedtak for vedtaksid ${vedtakForStønad.vedtaksid} i bidrag-vedtak." }
            return emptyList()
        }

        return hentBeregningerFraVedtakDto(
            vedtakDto = vedtakDto,
            stønadsid = vedtakForStønad.tilStønadsid(bpIdent),
            manuelleVedtakData = manuelleVedtakData,
            beregningsperiode = beregningsperiode,
        )
    }

    /**
     * Trekker ut beregninger per periode i [vedtakDto] for [stønadsid].
     *
     * - Perioder med egen sluttberegning mappes direkte til en beregning.
     * - Perioder uten sluttberegning som refererer til et annet vedtak (`RESULTAT_FRA_VEDTAK`, f.eks. orkestrerte vedtak
     *   eller innkrevingsvedtak) hentes fra kildevedtaket og avgrenses til vedtaksperioden.
     *
     * [sjekketVedtaksider] hindrer uendelig rekursjon ved sykliske referanser.
     */
    private fun hentBeregningerFraVedtakDto(
        vedtakDto: VedtakDto,
        stønadsid: Stønadsid,
        manuelleVedtakData: ManuelleVedtakData,
        sjekketVedtaksider: Set<Int> = emptySet(),
        beregningsperiode: ÅrMånedsperiode? = null,
    ): List<BidragBeregningResponsDto.BidragBeregning> {
        if (vedtakDto.vedtaksid in sjekketVedtaksider) return emptyList()

        val stønadsendring =
            vedtakDto.stønadsendringListe.firstOrNull { it.tilStønadsid() == stønadsid }
                ?: vedtakDto.stønadsendringListe.firstOrNull {
                    it.type == stønadsid.type &&
                        it.sak == stønadsid.sak &&
                        vedtakService.erSammeIdent(it.skyldner, stønadsid.skyldner) &&
                        vedtakService.erSammeIdent(it.kravhaver, stønadsid.kravhaver)
                }
        if (stønadsendring == null) {
            secureLogger.warn { "Fant ikke stønadsendring for vedtak ${vedtakDto.vedtaksid} i bidrag-vedtak." }
            return emptyList()
        }
        secureLogger.info { "Fant stønadsendring for vedtak ${vedtakDto.vedtaksid} i bidrag-vedtak: $stønadsendring" }
        val nesteSjekketVedtaksider = sjekketVedtaksider + vedtakDto.vedtaksid
        val kildevedtakCache = mutableMapOf<Int, VedtakDto?>()

        return stønadsendring.periodeListe.flatMap { vedtaksperiode ->
            if (beregningsperiode != null && vedtaksperiode.periode.snittHalvåpent(beregningsperiode) == null) return@flatMap emptyList()
            val referanser = vedtaksperiode.grunnlagReferanseListe
            val sluttberegning = vedtakDto.grunnlagListe.finnSluttberegningIReferanser(referanser)
            val resultatFraAnnenVedtaksid = vedtakDto.grunnlagListe.finnResultatFraAnnenVedtak(referanser)?.vedtaksid
            val resultatkode = vedtaksperiode.resultatkode.takeIf { it.isNotEmpty() }?.let { Resultatkode.fraKode(it) }
            val erOpphørsperiode = vedtaksperiode.beløp == null || (resultatkode != null && (resultatkode.erAvslag() || resultatkode.erOpphør()))
            when {
                // En periode med uendret bidrag har ingen egen beregning. Bidraget løper som før, og beregningen hentes fra vedtaket før.
                vedtaksperiode.erUendretBidrag() -> hentBeregningerFraVedtaketFør(
                    vedtakDto = vedtakDto,
                    vedtaksperiode = vedtaksperiode.periode,
                    stønadsid = stønadsid,
                    manuelleVedtakData = manuelleVedtakData,
                    besøkteVedtaksider = nesteSjekketVedtaksider,
                )

                sluttberegning != null -> listOfNotNull(vedtakDto.tilBeregning(vedtaksperiode, sluttberegning, stønadsid))

                resultatFraAnnenVedtaksid != null -> hentBeregningerFraReferertVedtak(
                    referertVedtaksid = resultatFraAnnenVedtaksid,
                    vedtakDto = kildevedtakCache.getOrPut(resultatFraAnnenVedtaksid) { hentVedtakMedJustertVedtakstidspunkt(resultatFraAnnenVedtaksid) },
                    vedtaksperiode = vedtaksperiode.periode,
                    stønadsid = stønadsid,
                    manuelleVedtakData = manuelleVedtakData,
                    besøkteVedtaksider = nesteSjekketVedtaksider,
                    beregningsperiode = beregningsperiode,
                ).mapNotNull { beregning ->
                    // Filtrerer bort irrelevante perioder fra det refererte vedtaket og avkorter overlappende perioder
                    // til vedtaksperioden, så en åpen periode fra kildevedtaket ikke overskygger etterfølgende perioder.
                    beregning.periode?.snittHalvåpent(vedtaksperiode.periode)?.let { beregning.copy(periode = it) }
                }

                erOpphørsperiode -> emptySet()

                vedtakDto.erAutomatiskJusteringsvedtak() -> emptyList()

                else -> throw IllegalArgumentException("Fant ikke grunnlag i vedtaket for periode ${vedtaksperiode.periode} i vedtak ${vedtakDto.vedtaksid}")
            }
        }
    }

    // Henter beregningene fra kildevedtaket. Har kildevedtaket ingen egen sluttberegning, brukes det manuelle vedtaket
    // beregningen egentlig kommer fra:
    // - Automatisk justering (indeksregulering/aldersjustering): nyeste manuelle vedtak som omslutter vedtaksperioden.
    // - Ellers: kildevedtaket selv hvis det er et manuelt vedtak fra Bisys/BBM.
    private fun hentBeregningerFraReferertVedtak(
        referertVedtaksid: Int,
        vedtakDto: VedtakDto?,
        vedtaksperiode: ÅrMånedsperiode,
        stønadsid: Stønadsid,
        manuelleVedtakData: ManuelleVedtakData,
        besøkteVedtaksider: Set<Int>,
        beregningsperiode: ÅrMånedsperiode? = null,
    ): List<BidragBeregningResponsDto.BidragBeregning> {
        val beregningerFraKildevedtak = vedtakDto
            ?.let { hentBeregningerFraVedtakDto(it, stønadsid, manuelleVedtakData, besøkteVedtaksider, beregningsperiode) }
            .orEmpty()
        if (beregningerFraKildevedtak.isNotEmpty()) return beregningerFraKildevedtak

        val forsøkteVedtaksider = besøkteVedtaksider + referertVedtaksid
        val grunnlagsvedtak = if (vedtakDto?.erAutomatiskJusteringsvedtak() == true) {
            val grunnlagsperiode = if (beregningsperiode != null) {
                vedtaksperiode.snittHalvåpent(beregningsperiode) ?: return emptyList()
            } else {
                vedtaksperiode
            }
            manuelleVedtakData.finnNyesteOverlappendeVedtak(stønadsid, grunnlagsperiode, ekskluderVedtaksider = forsøkteVedtaksider)
        } else {
            manuelleVedtakData.vedtakStønadsider[VedtakStønadsid(vedtaksid = referertVedtaksid, stønadsid = stønadsid)]
        } ?: return emptyList()

        return when {
            !grunnlagsvedtak.skalHenteBeregningFraBidragVedtak() -> listOf(grunnlagsvedtak)
                .hentBeregningerFraBBM(stønadsid.skyldner)
                .flatMap { (_, bbmBeregninger) -> bbmBeregninger }

            grunnlagsvedtak.vedtaksid in forsøkteVedtaksider -> emptyList()

            else -> hentVedtakMedJustertVedtakstidspunkt(grunnlagsvedtak.vedtaksid)
                ?.let { hentBeregningerFraVedtakDto(it, stønadsid, manuelleVedtakData, forsøkteVedtaksider, beregningsperiode) }
                .orEmpty()
        }
    }

    // Finner beregningene som gjelder i en periode med uendret bidrag: beregningene i det nyeste manuelle vedtaket før, avgrenset til
    // perioden. Er vedtaket med uendret bidrag en omgjøring, er det vedtaket før det omgjorte vedtaket som gjelder, også når det
    // omgjorte vedtaket selv er en omgjøring. Har vedtaket før også uendret bidrag i perioden, gjentas søket derfra.
    private fun hentBeregningerFraVedtaketFør(
        vedtakDto: VedtakDto,
        vedtaksperiode: ÅrMånedsperiode,
        stønadsid: Stønadsid,
        manuelleVedtakData: ManuelleVedtakData,
        besøkteVedtaksider: Set<Int>,
    ): List<BidragBeregningResponsDto.BidragBeregning> {
        val vedtakstidspunkt = manuelleVedtakData.vedtakStønadsider[VedtakStønadsid(vedtakDto.vedtaksid, stønadsid)]?.vedtakstidspunkt
        val utelatteVedtaksider = besøkteVedtaksider + manuelleVedtakData.finnOmgjorteVedtakIKjeden(vedtakDto.vedtaksid, stønadsid)
        val vedtaketFør = manuelleVedtakData.stønadsidVedtakNyesteFørst[stønadsid]
            .orEmpty()
            .firstOrNull { manueltVedtak ->
                manueltVedtak.vedtaksid !in utelatteVedtaksider &&
                    (vedtakstidspunkt == null || manueltVedtak.vedtakstidspunkt.isBefore(vedtakstidspunkt)) &&
                    manueltVedtak.stønadsendring.periodeListe.any { it.periode.snittHalvåpent(vedtaksperiode) != null }
            } ?: return emptyList()

        val beregninger = if (vedtaketFør.skalHenteBeregningFraBidragVedtak()) {
            hentVedtakMedJustertVedtakstidspunkt(vedtaketFør.vedtaksid)
                ?.let { hentBeregningerFraVedtakDto(it, stønadsid, manuelleVedtakData, utelatteVedtaksider) }
                .orEmpty()
        } else {
            listOf(vedtaketFør).hentBeregningerFraBBM(stønadsid.skyldner).flatMap { (_, bbmBeregninger) -> bbmBeregninger }
        }
        return beregninger.mapNotNull { beregning ->
            beregning.periode?.snittHalvåpent(vedtaksperiode)?.let { beregning.copy(periode = it) }
        }
    }

    private fun hentVedtakMedJustertVedtakstidspunkt(vedtaksid: Int) = vedtakService.hentVedtak(vedtaksid)?.justerVedtakstidspunktVedtak()

    private fun VedtakDto.tilBeregning(
        vedtaksperiode: VedtakPeriodeDto,
        sluttberegning: GrunnlagDto,
        stønadsid: Stønadsid,
    ): BidragBeregningResponsDto.BidragBeregning? {
        fun lagBeregning(
            beregnetBeløp: BigDecimal,
            faktiskBeløp: BigDecimal,
            stønadstype: Stønadstype,
            samværsklasse: Samværsklasse?,
            detaljer: DokumentmalSluttberegningBarnebidragDetaljer? = null,
        ) = BidragBeregningResponsDto.BidragBeregning(
            periode = vedtaksperiode.periode,
            saksnummer = stønadsid.sak.verdi,
            personidentBarn = stønadsid.kravhaver,
            datoSøknad = LocalDate.now(), // Brukes ikke
            beregnetBeløp = beregnetBeløp,
            faktiskBeløp = faktiskBeløp,
            beløpSamvær = BigDecimal.ZERO, // Brukes ikke
            stønadstype = stønadstype,
            samværsklasse = samværsklasse,
            vedtaksid = vedtaksid,
            bidragJustertForNettoBarnetilleggBP = detaljer?.bidragJustertForNettoBarnetilleggBP,
            bruttoBidragEtterBarnetilleggBM = detaljer?.bruttoBidragEtterBarnetilleggBM,
            bruttoBidragEtterBarnetilleggBP = detaljer?.bruttoBidragEtterBarnetilleggBP,
            erVedtakKildeBBM = false,
        )

        return when (sluttberegning.type) {
            Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG -> {
                val detaljer = grunnlagListe.byggSluttberegningBarnebidragDetaljer(vedtaksperiode.grunnlagReferanseListe)
                // Samvær hentes bare hvis barnet ikke er regnet som selvforsørget i perioden
                val samværsklasse = if (detaljer?.barnetErSelvforsørget == true) null else grunnlagListe.finnSamværsklasse(sluttberegning)
                lagBeregning(
                    beregnetBeløp = detaljer?.beregnetBeløp ?: BigDecimal.ZERO,
                    faktiskBeløp = detaljer?.resultatBeløp ?: BigDecimal.ZERO,
                    stønadstype = Stønadstype.BIDRAG,
                    samværsklasse = samværsklasse,
                    detaljer = detaljer,
                )
            }

            Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG_ALDERSJUSTERING -> {
                val aldersjustering = sluttberegning.innholdTilObjekt<SluttberegningBarnebidragAldersjustering>()
                val samværsklasse = grunnlagListe
                    .finnGrunnlagSomErReferertFraGrunnlagsreferanseListe(Grunnlagstype.KOPI_SAMVÆRSPERIODE, sluttberegning.grunnlagsreferanseListe)
                    .firstOrNull()
                    ?.innholdTilObjekt<KopiSamværsperiodeGrunnlag>()
                    ?.samværsklasse
                lagBeregning(
                    beregnetBeløp = aldersjustering.beregnetBeløp,
                    faktiskBeløp = aldersjustering.resultatBeløp,
                    stønadstype = stønadsid.type,
                    samværsklasse = samværsklasse,
                )
            }

            else -> null
        }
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
            }.groupBy { it.periode }
                .values
                .map { perioder -> perioder.maxBy { it.vedtaksid ?: Int.MIN_VALUE } }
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
    val periodeVedtaksid: Int?,
)

// Kobler løpende bidrag til beregningen fra det aktuelle vedtaket og splitter perioden dersom flere beregningsperioder overlapper.
// BBM-listen er allerede filtrert på søknadens mottatt dato.
private fun List<LøpendeBidrag>.medBeregning(
    bpIdent: Personident,
    manuelleVedtakData: ManuelleVedtakData,
    beregningerPerVedtak: Map<VedtakStønadsid, List<BidragBeregningResponsDto.BidragBeregning>>,
    krevMatchendePeriode: Boolean = false,
): List<LøpendeBidragMedBeregning> = map { løpendeBidrag ->
    val stønadsid = løpendeBidrag.tilStønadsid(bpIdent)
    LøpendeBidragMedBeregning(
        sak = løpendeBidrag.sak,
        type = løpendeBidrag.type,
        kravhaver = løpendeBidrag.kravhaver,
        mottaker = løpendeBidrag.mottaker,
        periodeListe = løpendeBidrag.periodeListe.map { løpendePeriode ->
            val manueltVedtak =
                manuelleVedtakData.finnManueltVedtakFor(stønadsid, løpendePeriode)
                    ?: manuelleVedtakData.finnNyesteOverlappendeVedtak(stønadsid, løpendePeriode.periode)
            val beregningerForPerioden = manueltVedtak
                ?.let { beregningerPerVedtak[it.tilVedtakStønadsid(bpIdent)] }
                .orEmpty()
            val beregning = beregningerForPerioden.firstOrNull { beregning ->
                beregning.periode?.let { løpendePeriode.periode.omsluttesAv(it) } == true
            } ?: if (krevMatchendePeriode) null else beregningerForPerioden.firstOrNull()
            LøpendeBidragPeriodeMedBeregning(
                periode = løpendePeriode.periode,
                løpendeBeløp = løpendePeriode.løpendeBeløp,
                valutakode = løpendePeriode.valutakode,
                beregning = beregning,
                periodeVedtaksid = løpendePeriode.vedtaksid,
            )
        },
    )
}

/**
 * Beregner snittet mellom to halvåpne månedsperioder `[fom, til)`, der `til` er eksklusiv og `null` betyr åpen periode.
 *
 * Kan ikke erstattes av [ÅrMånedsperiode.snitt], fordi den behandler `til` som inklusiv:
 * for tilstøtende perioder som `[2025-01, 2025-04)` og `[2025-04, 2025-08)` returnerer `snitt` en tom/feilaktig
 * periode `2025-04..2025-04`, mens `snittHalvåpent` returnerer `null`.
 *
 * Brukes til å avkorte beregninger hentet fra et referert kildevedtak til den delen som faktisk overlapper med
 * vedtaksperioden i det gjeldende vedtaket. Eksempel på klagevedtak som overskriver vedtak 100 (`[2023-07, null)`, beløp 3000):
 * - `[2023-07, 2024-01)`: `RESULTAT_FRA_VEDTAK(vedtak 100)`
 * - `[2024-01, 2024-07)`: egen sluttberegning (beløp 4500)
 * - `[2024-07, null)`: `RESULTAT_FRA_VEDTAK(indeksregulering)` (faller tilbake til vedtak 100)
 *
 * Uten avkorting på første periode vil `[2023-07, null)` ligge først i listen og feilaktig matche
 * `omsluttesAv` for klageperioden `[2024-01, 2024-07)` i `medBeregning` (gir 3000 i stedet for 4500).
 */
private fun ÅrMånedsperiode.snittHalvåpent(annenPeriode: ÅrMånedsperiode): ÅrMånedsperiode? {
    val overlapper = (til == null || annenPeriode.fom < til) && (annenPeriode.til == null || fom < annenPeriode.til)
    if (!overlapper) return null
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
private data class ManuelleVedtakData(
    val vedtakStønadsider: Map<VedtakStønadsid, VedtakForStønad>,
    /** Sortert nyeste først (vedtakstidspunkt, deretter vedtaksid). */
    val stønadsidVedtakNyesteFørst: Map<Stønadsid, List<VedtakForStønad>>,
) {
    // Matcher først direkte på vedtaksid; ellers nyeste manuelle vedtak som overlapper perioden
    // (f.eks. når den løpende perioden skyldes indeksregulering eller aldersjustering).
    fun finnManueltVedtakFor(stønadsid: Stønadsid, løpendePeriode: BidragPeriode): VedtakForStønad? {
        val vedtaksid = løpendePeriode.vedtaksid ?: return null
        return løpendePeriode.vedtaksid
            ?.let { vedtakStønadsider[VedtakStønadsid(vedtaksid = it, stønadsid = stønadsid)] }
    }

    // Vedtakene et vedtak omgjør, direkte og gjennom omgjorte vedtak som selv er omgjøringer
    fun finnOmgjorteVedtakIKjeden(vedtaksid: Int, stønadsid: Stønadsid): Set<Int> {
        val omgjorteVedtaksider = mutableSetOf<Int>()
        var omgjortVedtaksid = vedtakStønadsider[VedtakStønadsid(vedtaksid, stønadsid)]?.stønadsendring?.omgjørVedtakId
        while (omgjortVedtaksid != null && omgjorteVedtaksider.add(omgjortVedtaksid)) {
            omgjortVedtaksid = vedtakStønadsider[VedtakStønadsid(omgjortVedtaksid, stønadsid)]?.stønadsendring?.omgjørVedtakId
        }
        return omgjorteVedtaksider
    }

    fun finnNyesteOverlappendeVedtak(
        stønadsid: Stønadsid,
        periode: ÅrMånedsperiode,
        ekskluderVedtaksider: Set<Int> = emptySet(),
    ): VedtakForStønad? = stønadsidVedtakNyesteFørst[stønadsid]
        .orEmpty()
        .firstOrNull { manueltVedtak ->
            manueltVedtak.vedtaksid !in ekskluderVedtaksider &&
                periode.omsluttesAvForAllePerioder(
                    manueltVedtak.stønadsendring.periodeListe
                        .map { it.periode },
                )
        }
}

private fun List<VedtakForStønad>.tilOppslag(bpIdent: Personident) = ManuelleVedtakData(
    vedtakStønadsider = associateBy { it.tilVedtakStønadsid(bpIdent) },
    stønadsidVedtakNyesteFørst = sortedWith(compareByDescending<VedtakForStønad> { it.vedtakstidspunkt }.thenByDescending { it.vedtaksid })
        .groupBy { it.tilStønadsid(bpIdent) },
)

private fun VedtakForStønad.skalHenteBeregningFraBidragVedtak() = erFattetIBidragBehandling() || inneholderGrunnlag

private fun VedtakForStønad.erFattetIBidragBehandling() = behandlingsreferanser.any { it.kilde == BehandlingsrefKilde.BEHANDLING_ID }

private data class VedtakStønadsid(
    val vedtaksid: Int,
    val stønadsid: Stønadsid,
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

private fun VedtakForStønad.tilVedtakStønadsid(bpIdent: Personident) = VedtakStønadsid(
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
): List<BeregnGrunnlag> = tilBeregnGrunnlag(
    bpReferanse = bpReferanse,
    søknadsbarnListe = søknadsbarnListe,
    løpendeBarnFødselsdatoMap = løpendeBarnFødselsdatoMap,
    grunnlagsliste = request.grunnlagsliste,
    beregningBarn = request.beregningBarn,
    utlandssakerListe = utlandssakerListe,
    hentFødselsdatoForPerson = personConsumer::hentFødselsdatoForPerson,
)

fun List<LøpendeBidragMedBeregning>.tilBeregnGrunnlag(
    bpReferanse: String,
    søknadsbarnListe: List<PersonStønad>,
    løpendeBarnFødselsdatoMap: Map<Personident, LocalDate?>,
    grunnlagsliste: List<GrunnlagDto>,
    beregningBarn: List<BeregningGrunnlagV2>,
    utlandssakerListe: List<String>,
    hentFødselsdatoForPerson: (Personident) -> LocalDate? = { null },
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
            bMReferanse = grunnlagsliste.filter { it.erPerson() }.find {
                it.personIdent == løpendeBidrag.mottaker?.verdi
            }?.referanse ?: Grunnlagstype.PERSON_BIDRAGSMOTTAKER.tilPersonreferanse(
                (løpendeBidrag.mottaker.hashCode().toString()),
                ((løpendeBidrag.mottaker?.verdi ?: "") + 1).hashCode(),
            )
        } else {
            // For utlandssaker og oppfostringsbidrag skal det ikke hentes inn løpende bidrag, da disse ikke skal påvirke beregningen.
            // Det opprettes likevel et grunnlagsobjekt for å unngå feil i beregningen
            val bMFødselsdato = løpendeBidrag.mottaker?.let {
                try {
                    hentFødselsdatoForPerson(it)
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
            bMReferanse = grunnlagsliste.find {
                it.erPerson() && it.personIdent == løpendeBidrag.mottaker?.verdi
            }?.referanse ?: Grunnlagstype.PERSON_BIDRAGSMOTTAKER.tilPersonreferanse(
                (bMFødselsdato.toCompactString()),
                ((løpendeBidrag.mottaker?.verdi ?: "") + 1).hashCode(),
            )
        }

        val grunnlagsobjektBP = grunnlagsliste.bidragspliktig as GrunnlagDto

        // Henter referanser for barn som er søknadsbarn. Andre barn (ikke søknadsbarn) vil få generert egen referanse
        val barnetErSøknadsbarn = PersonStønad(ident = løpendeBidrag.kravhaver.verdi, stønadstype = løpendeBidrag.type) in søknadsbarnListe

        val søknadsbarnRef: String? = if (barnetErSøknadsbarn) {
            grunnlagsliste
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
            beregningBarn.firstOrNull { it.søknadsbarnreferanse == søknadsbarnRef }?.beregningsperiode
        }
        var løpendeBarnReferanse: String? = null
        if (!barnetErSøknadsbarn) {
            // barnet er ikke søknadsbarn, hent fødselsdato fra løpendeBarnFødselsdatoMap
            // Sjekker om barnet ligger som grunnlagsobjekt fra før. Hvis ikke så skal det genereres et grunnlagsobjekt for barnet.
            val grunnlagsobjektKravhaverFraInput = grunnlagsliste.find {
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
        val opphørsdato = beregningBarn.firstOrNull { it.søknadsbarnreferanse == søknadsbarnRef }?.opphørsdato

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
                            vedtaksid = beregning?.vedtaksid ?: løpendeBidragPeriode.periodeVedtaksid,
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
                val grunnlagsobjektSøknadsbarn = grunnlagsliste.first {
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
