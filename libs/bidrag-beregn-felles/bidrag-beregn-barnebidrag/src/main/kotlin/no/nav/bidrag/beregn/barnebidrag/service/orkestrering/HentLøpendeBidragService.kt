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
    ): List<LøpendeBidragMedBeregning> {
        try {
            // Søknadsbarn med full beregningsperiode beregnes i sin helhet i denne behandlingen,
            // og skal derfor ikke inkluderes som løpende bidrag.
            val søknadsbarnMedFullBeregningsperiode = request.beregningBarn
                .filter { it.beregningsperiode.fom == beregningsperiode.fom }
                .mapNotNull { beregningBarn ->
                    request.grunnlagsliste
                        .find {
                            it.type == Grunnlagstype.PERSON_SØKNADSBARN &&
                                it.referanse == beregningBarn.søknadsbarnreferanse
                        }
                        ?.innholdTilObjekt<Person>()
                        ?.ident
                        ?.let {
                            PersonStønad(
                                ident = it.verdi,
                                stønadstype = beregningBarn.stønadstype,
                            )
                        }
                }

            // Henter løpende bidrag for BP i beregningsperioden og ekskluderer søknadsbarn med full beregningsperiode.
            // Sammenligner både ident og stønadstype for å skille f.eks. ordinært barnebidrag og 18-årsbidrag.
            val løpendeBidragIPerioden = vedtakService.hentAlleStønaderForBidragspliktig(
                LøpendeBidragPeriodeRequest(bpIdent, beregningsperiode),
            ).filtrerForPeriode(beregningsperiode)
                .filterNot {
                    PersonStønad(ident = it.kravhaver.verdi, stønadstype = it.type) in søknadsbarnMedFullBeregningsperiode
                }

            secureLogger.info {
                "Hentet løpende bidrag i perioden: ${løpendeBidragIPerioden.joinToString { it.toString() }} " +
                    "for BP: ${bpIdent.verdi}"
            }

            if (løpendeBidragIPerioden.isEmpty()) {
                secureLogger.info { "Ingen løpende bidrag funnet i perioden for BP: ${bpIdent.verdi}. Returnerer tomt resultat." }
                return emptyList()
            }

            // Henter alle manuelle vedtak for BP (uavhengig av beregningsperiode) for stønadene som løper i perioden.
            // Hele historikken trengs slik at automatiske justeringsvedtak kan finne et eldre grunnlagsvedtak før perioden.
            val alleManuelleVedtakForLøpendeBidrag = vedtakService.finnAlleManuelleVedtakForBp(
                HentManuelleVedtakRequest(
                    skyldner = bpIdent,
                ),
            ).filter { vedtak ->
                løpendeBidragIPerioden.any {
                    it.sak == vedtak.stønadsendring.sak &&
                        it.type == vedtak.stønadsendring.type &&
                        it.kravhaver == vedtak.stønadsendring.kravhaver
                }
            }

            secureLogger.info {
                "Hentede manuelle vedtak filtrert mot løpende bidrag: ${
                    alleManuelleVedtakForLøpendeBidrag.joinToString {
                        it.toString()
                    }
                } for BP: ${bpIdent.verdi}"
            }

            // Begrenser manuelle vedtak til de som dekker beregningsperioden, slik at vi ikke henter beregninger for gamle vedtak unødvendig.
            val manuelleVedtakIBeregningsperioden = alleManuelleVedtakForLøpendeBidrag
                .sortedByDescending { it.vedtakstidspunkt }
                .groupBy {
                    Stønadsid(
                        type = it.stønadsendring.type,
                        kravhaver = it.stønadsendring.kravhaver,
                        skyldner = it.stønadsendring.skyldner,
                        sak = it.stønadsendring.sak,
                    )
                }
                .filtrerVedtakMotBeregningsperiode(beregningsperiode)

            // Perioder som peker på vedtak utenfor listen av manuelle vedtak (f.eks. automatiske justeringsvedtak eller
            // innkrevingsvedtak med RESULTAT_FRA_VEDTAK). Finner enten egen/referert beregning på vedtaket eller nærmeste
            // tidligere manuelle grunnlagsvedtak som overlapper den løpende perioden.
            val beregningsgrunnlagForAutomatiskeVedtak = finnBeregningsgrunnlagForAutomatiskeVedtak(
                bpIdent = bpIdent,
                løpendeBidragIPerioden = løpendeBidragIPerioden,
                alleManuelleVedtakForLøpendeBidrag = alleManuelleVedtakForLøpendeBidrag,
            )

            // Beholder også manuelle vedtak som eksplisitt refereres av overlevende løpende perioder, selv om
            // datofilteret over stoppet ved et nyere tidsavgrenset vedtak (f.eks. når beløpshistorikk beholder
            // opprinnelig vedtaksid for resten av perioden).
            val referertePeriodevedtak = løpendeBidragIPerioden
                .flatMap { løpendeBidrag ->
                    val stønadsid = løpendeBidrag.tilStønadsid(bpIdent)
                    løpendeBidrag.periodeListe.mapNotNull { periode ->
                        periode.vedtaksid?.let { vedtaksid ->
                            Beregningsreferanse(vedtaksid = vedtaksid, stønadsid = stønadsid)
                        }
                    }
                }
                .toSet()
            val manuelleVedtakReferertAvLøpendePerioder = alleManuelleVedtakForLøpendeBidrag
                .filter { it.tilBeregningsreferanse(bpIdent) in referertePeriodevedtak }

            // Slår sammen manuelle vedtak i beregningsperioden, manuelt refererte periodevedtak og grunnlagsvedtakene for automatiske vedtak.
            val manuelleVedtakSomSkalHentes = (
                manuelleVedtakIBeregningsperioden +
                    manuelleVedtakReferertAvLøpendePerioder +
                    beregningsgrunnlagForAutomatiskeVedtak.grunnlagsvedtakPerAutomatiskPeriode.values
                ).distinctBy { it.tilBeregningsreferanse(bpIdent) }

            val beregningerPerPeriodevedtak =
                manuelleVedtakSomSkalHentes.hentBeregningerPerVedtak(bpIdent, alleManuelleVedtakForLøpendeBidrag) +
                    beregningsgrunnlagForAutomatiskeVedtak.direkteBeregningerPerPeriodevedtak
            secureLogger.info { "Hentede beregningsdata i manuelle vedtak: $beregningerPerPeriodevedtak" }

            // Kartlegger automatiske periodevedtak per løpende periode til referansen for sitt grunnlagsvedtak ved oppslag av beregningsdata.
            val grunnlagsvedtakPerAutomatiskPeriode =
                beregningsgrunnlagForAutomatiskeVedtak.grunnlagsvedtakPerAutomatiskPeriode.mapValues { (_, grunnlagsvedtak) ->
                    grunnlagsvedtak.tilBeregningsreferanse(bpIdent)
                }

            return løpendeBidragIPerioden.medBeregning(
                bpIdent = bpIdent,
                beregningerPerPeriodevedtak = beregningerPerPeriodevedtak,
                grunnlagsvedtakPerAutomatiskPeriode = grunnlagsvedtakPerAutomatiskPeriode,
            )
        } catch (e: Exception) {
            log.error(e) { "Det skjedde en feil ved opprettelse av grunnlag for løpende bidrag for BP evnevurdering: ${e.message}" }
            throw e
        }
    }

    private fun finnBeregningsgrunnlagForAutomatiskeVedtak(
        bpIdent: Personident,
        løpendeBidragIPerioden: List<LøpendeBidrag>,
        alleManuelleVedtakForLøpendeBidrag: List<VedtakForStønad>,
    ): BeregningsgrunnlagForAutomatiskeVedtak {
        val kjenteManuelleVedtak = alleManuelleVedtakForLøpendeBidrag
            .map { it.tilBeregningsreferanse(bpIdent) }
            .toSet()

        val ukjentePeriodevedtakPerVedtaksid = løpendeBidragIPerioden
            .flatMap { løpendeBidrag ->
                val stønadsid = løpendeBidrag.tilStønadsid(bpIdent)
                løpendeBidrag.periodeListe.mapNotNull { periode ->
                    periode.vedtaksid?.let { vedtaksid ->
                        PeriodevedtakReferanse(
                            beregningsreferanse = Beregningsreferanse(vedtaksid = vedtaksid, stønadsid = stønadsid),
                            periode = periode.periode,
                        )
                    }
                }
            }
            .distinct()
            .filterNot { it.beregningsreferanse in kjenteManuelleVedtak }
            .groupBy { it.beregningsreferanse.vedtaksid }

        if (ukjentePeriodevedtakPerVedtaksid.isEmpty()) {
            return BeregningsgrunnlagForAutomatiskeVedtak(emptyMap(), emptyMap())
        }

        val manuelleVedtakPerStønad = alleManuelleVedtakForLøpendeBidrag.grupperSortertPerStønad(bpIdent)
        val manuelleVedtakPerReferanse = alleManuelleVedtakForLøpendeBidrag
            .associateBy { it.tilBeregningsreferanse(bpIdent) }

        val direkteBeregningerPerPeriodevedtak = mutableMapOf<Beregningsreferanse, List<BidragBeregningResponsDto.BidragBeregning>>()
        val grunnlagsvedtakPerAutomatiskPeriode = mutableMapOf<PeriodevedtakReferanse, VedtakForStønad>()

        ukjentePeriodevedtakPerVedtaksid.forEach { (vedtaksid, periodevedtakListe) ->
            val vedtakDto = vedtakService.hentVedtak(vedtaksid)?.justerVedtakstidspunktVedtak() ?: return@forEach
            val erAutomatiskJusteringsvedtak = vedtakDto.erAutomatiskJusteringsvedtak()

            periodevedtakListe.groupBy { it.beregningsreferanse }.forEach { (beregningsreferanse, perioderForVedtak) ->
                if (!erAutomatiskJusteringsvedtak || vedtakDto.type == Vedtakstype.ALDERSJUSTERING) {
                    val egneBeregninger = ekstraherBeregningerFraVedtakDto(
                        vedtakDto = vedtakDto,
                        sak = beregningsreferanse.stønadsid.sak,
                        stønadstype = beregningsreferanse.stønadsid.type,
                        kravhaver = beregningsreferanse.stønadsid.kravhaver,
                        bpIdent = bpIdent,
                        manuelleVedtakPerReferanse = manuelleVedtakPerReferanse,
                        manuelleVedtakPerStønad = manuelleVedtakPerStønad,
                    ).sortedByDescending { it.periode?.fom }

                    if (egneBeregninger.isNotEmpty()) {
                        direkteBeregningerPerPeriodevedtak[beregningsreferanse] = egneBeregninger
                        return@forEach
                    }
                }

                if (!erAutomatiskJusteringsvedtak) return@forEach

                perioderForVedtak.forEach { periodevedtak ->
                    val grunnlagsvedtak = finnTidligereManueltGrunnlagsvedtak(
                        justeringsvedtak = vedtakDto,
                        stønadsid = beregningsreferanse.stønadsid,
                        periode = periodevedtak.periode,
                        manuelleVedtakPerStønad = manuelleVedtakPerStønad,
                    )

                    if (grunnlagsvedtak != null) {
                        grunnlagsvedtakPerAutomatiskPeriode[periodevedtak] = grunnlagsvedtak
                    }
                }
            }
        }

        return BeregningsgrunnlagForAutomatiskeVedtak(
            direkteBeregningerPerPeriodevedtak = direkteBeregningerPerPeriodevedtak,
            grunnlagsvedtakPerAutomatiskPeriode = grunnlagsvedtakPerAutomatiskPeriode,
        )
    }

    private fun List<VedtakForStønad>.grupperSortertPerStønad(bpIdent: Personident): Map<Stønadsid, List<VedtakForStønad>> = sortedWith(compareByDescending<VedtakForStønad> { it.vedtakstidspunkt }.thenByDescending { it.vedtaksid })
        .groupBy { it.tilStønadsid(bpIdent) }

    private fun finnTidligereManueltGrunnlagsvedtak(
        justeringsvedtak: VedtakDto,
        stønadsid: Stønadsid,
        periode: ÅrMånedsperiode,
        manuelleVedtakPerStønad: Map<Stønadsid, List<VedtakForStønad>>,
    ): VedtakForStønad? {
        val justeringsvedtakTidspunkt = justeringsvedtak.vedtakstidspunkt ?: justeringsvedtak.opprettetTidspunkt
        return manuelleVedtakPerStønad[stønadsid]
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

    // Henter beregninger for manuelle vedtak og grupperer dem per stønad. Vedtak fattet i bidrag-behandling hentes fra bidrag-vedtak,
    // øvrige vedtak hentes fra BBM.
    private fun List<VedtakForStønad>.hentBeregningerPerVedtak(
        bpIdent: Personident,
        alleManuelleVedtakForLøpendeBidrag: List<VedtakForStønad>,
    ): Map<Beregningsreferanse, List<BidragBeregningResponsDto.BidragBeregning>> {
        val (vedtakFraBehandling, vedtakFraBBM) = partition { vedtak ->
            vedtak.behandlingsreferanser.any { it.kilde == BehandlingsrefKilde.BEHANDLING_ID }
        }
        val manuelleVedtakPerReferanse = alleManuelleVedtakForLøpendeBidrag
            .associateBy { it.tilBeregningsreferanse(bpIdent) }
        val manuelleVedtakPerStønad = alleManuelleVedtakForLøpendeBidrag.grupperSortertPerStønad(bpIdent)

        val beregningerFraBidragVedtak = vedtakFraBehandling.map { vedtak ->
            secureLogger.info { "Henter beregning fra bidrag-vedtak for VedtakForStønad: $vedtak" }
            vedtak.tilBeregningsreferanse(bpIdent) to finnAlleBeregningerIBidragVedtak(
                vedtakForStønad = vedtak,
                bpIdent = bpIdent,
                manuelleVedtakPerReferanse = manuelleVedtakPerReferanse,
                manuelleVedtakPerStønad = manuelleVedtakPerStønad,
            )
        }

        val beregningerFraBBM = vedtakFraBBM.hentBeregningerFraBBM(bpIdent)

        return (beregningerFraBidragVedtak + beregningerFraBBM)
            .groupBy(keySelector = { it.first }, valueTransform = { it.second })
            .mapValues { (_, beregningListe) -> beregningListe.flatten().sortedByDescending { it.periode?.fom } }
    }

    // Henter beregninger fra BBM basert på søknadens mottatt dato. Vedtak der siste vedtakshendelse for søknaden ikke er registrert
    // med beregning i BBM (FRA_BBM = 0) filtreres bort. Vedtak der søknad eller vedtakshendelse ikke finnes beholdes.
    private fun List<VedtakForStønad>.hentBeregningerFraBBM(
        bpIdent: Personident,
    ): List<Pair<Beregningsreferanse, List<BidragBeregningResponsDto.BidragBeregning>>> {
        val (vedtakMedSøknadsid, vedtakUtenSøknadsid) = partition { it.behandlingsreferanser.søknadsid != null }
        vedtakUtenSøknadsid.forEach {
            log.warn { "Manuelt vedtak ${it.vedtaksid} mangler søknadsid og kan ikke kobles mot beregning i BBM" }
        }
        if (vedtakMedSøknadsid.isEmpty()) return emptyList()

        val request = HentBeregningForSøknaderRequest(
            vedtakMedSøknadsid.map {
                HentBeregningForSøknad(
                    søknadsid = it.behandlingsreferanser.søknadsid!!,
                    saksnummer = it.stønadsendring.sak.verdi,
                    personidentBarn = it.stønadsendring.kravhaver,
                    stønadstype = it.stønadsendring.type,
                )
            },
        )
        secureLogger.info { "Henter beregninger fra BBM: $request" }
        val respons = bbmConsumer.hentBeregningForSøknader(request)
        secureLogger.info { "Respons fra BBM: $respons" }

        check(respons.søknadListe.size == vedtakMedSøknadsid.size) {
            "Antall søknader i respons fra BBM (${respons.søknadListe.size}) samsvarer ikke med antall i forespørselen (${vedtakMedSøknadsid.size})"
        }

        // BBM returnerer ett element per element i forespørselen i samme rekkefølge
        return vedtakMedSøknadsid.zip(respons.søknadListe).mapNotNull { (vedtak, beregningForSøknad) ->
            when {
                // Hvis hendelse ikke er funnet så er det heller ikke mulig å vite om det er manuell vedtak. Sjekker reskode
                !beregningForSøknad.hendelseFunnet -> {
                    val erManuellVedtak = vedtak.stønadsendring.periodeListe.all { resultatkoderManuellVedtakUtenBeregning.contains(Resultatkode.fraKode(it.resultatkode)) }
                    if (erManuellVedtak) {
                        log.warn {
                            "Fant ikke søknad eller vedtakshendelse i BBM for søknad ${beregningForSøknad.søknadsid} " +
                                "og vedtak ${vedtak.vedtaksid}. Vedtak inneholder bare perioder resultat som ikke krever beregning. Hopper over"
                        }
                        null
                    } else {
                        log.warn {
                            "Fant ikke søknad eller vedtakshendelse i BBM for søknad ${beregningForSøknad.søknadsid} " +
                                "og vedtak ${vedtak.vedtaksid}. Beholder vedtaket"
                        }
                        vedtak.tilBeregningsreferanse(bpIdent) to beregningForSøknad.beregningerForMottattDato(vedtak.vedtaksid)
                    }
                }

                beregningForSøknad.erVedtakMedBeregning ->
                    vedtak.tilBeregningsreferanse(bpIdent) to beregningForSøknad.beregningerForMottattDato(vedtak.vedtaksid)

                else -> {
                    log.info {
                        "Filtrerer bort vedtak ${vedtak.vedtaksid} fordi siste vedtakshendelse for søknad " +
                            "${beregningForSøknad.søknadsid} ikke er registrert med beregning i BBM"
                    }
                    null
                }
            }
        }
    }

    private fun BeregningForSøknad.beregningerForMottattDato(vedtaksid: Int): List<BidragBeregningResponsDto.BidragBeregning> {
        val mottattDato = søknadMottattDato ?: return emptyList()
        return beregningListe
            .filter { it.datoSøknad == mottattDato }
            .map { it.copy(vedtaksid = vedtaksid) }
    }

    fun finnAlleBeregningerIBidragVedtak(vedtakForStønad: VedtakForStønad): List<BidragBeregningResponsDto.BidragBeregning> = finnAlleBeregningerIBidragVedtak(vedtakForStønad, vedtakForStønad.stønadsendring.skyldner, emptyMap(), emptyMap())

    private fun finnAlleBeregningerIBidragVedtak(
        vedtakForStønad: VedtakForStønad,
        bpIdent: Personident,
        manuelleVedtakPerReferanse: Map<Beregningsreferanse, VedtakForStønad>,
        manuelleVedtakPerStønad: Map<Stønadsid, List<VedtakForStønad>>,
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
            manuelleVedtakPerReferanse = manuelleVedtakPerReferanse,
            manuelleVedtakPerStønad = manuelleVedtakPerStønad,
        )
    }

    private fun ekstraherBeregningerFraVedtakDto(
        vedtakDto: VedtakDto,
        sak: Saksnummer,
        stønadstype: Stønadstype,
        kravhaver: Personident,
        skyldner: Personident? = null,
        bpIdent: Personident? = skyldner,
        manuelleVedtakPerReferanse: Map<Beregningsreferanse, VedtakForStønad> = emptyMap(),
        manuelleVedtakPerStønad: Map<Stønadsid, List<VedtakForStønad>> = emptyMap(),
        besøkteVedtaksider: Set<Int> = emptySet(),
    ): List<BidragBeregningResponsDto.BidragBeregning> {
        if (vedtakDto.vedtaksid in besøkteVedtaksider) return emptyList()
        val bidragBeregningListe = mutableListOf<BidragBeregningResponsDto.BidragBeregning>()

        val stønadsendringDto =
            vedtakDto.stønadsendringListe.firstOrNull { stønadsendringDto ->
                stønadsendringDto.type == stønadstype &&
                    stønadsendringDto.sak == sak &&
                    (skyldner == null || stønadsendringDto.skyldner == skyldner) &&
                    stønadsendringDto.kravhaver == kravhaver
            }
        if (stønadsendringDto == null) {
            secureLogger.warn { "Fant ikke stønadsendring for vedtak ${vedtakDto.vedtaksid} i bidrag-vedtak." }
            return emptyList()
        }
        secureLogger.info { "Fant stønadsendring for vedtak ${vedtakDto.vedtaksid} i bidrag-vedtak: $stønadsendringDto" }

        val nesteBesøkteVedtaksider = besøkteVedtaksider + vedtakDto.vedtaksid
        val hentedeKildevedtak = mutableMapOf<Int, VedtakDto?>()
        val oppløsteKildevedtak = mutableMapOf<Pair<Int, ÅrMånedsperiode>, List<BidragBeregningResponsDto.BidragBeregning>>()

        stønadsendringDto.periodeListe.forEach { periode ->
            // Finner sluttberegning-grunnlaget. Hvis perioden kun refererer til et annet vedtak (RESULTAT_FRA_VEDTAK),
            // løses beregningen fra kildevedtaket (inkludert automatiske justeringsvedtak) og avgrenses til denne perioden.
            val sluttberegningGrunnlag =
                vedtakDto.grunnlagListe.finnSluttberegningIReferanser(periode.grunnlagReferanseListe)
            if (sluttberegningGrunnlag == null) {
                val kildeVedtaksid =
                    vedtakDto.grunnlagListe.finnResultatFraAnnenVedtak(periode.grunnlagReferanseListe)?.vedtaksid ?: return@forEach
                val kildeBeregninger = oppløsteKildevedtak.getOrPut(kildeVedtaksid to periode.periode) {
                    val kildeVedtak = hentedeKildevedtak.getOrPut(kildeVedtaksid) {
                        vedtakService.hentVedtak(kildeVedtaksid)?.justerVedtakstidspunktVedtak()
                    }
                    val fraBidragVedtak = kildeVedtak?.let {
                        ekstraherBeregningerFraVedtakDto(
                            vedtakDto = it,
                            sak = sak,
                            stønadstype = stønadstype,
                            kravhaver = kravhaver,
                            skyldner = skyldner,
                            bpIdent = bpIdent,
                            manuelleVedtakPerReferanse = manuelleVedtakPerReferanse,
                            manuelleVedtakPerStønad = manuelleVedtakPerStønad,
                            besøkteVedtaksider = nesteBesøkteVedtaksider,
                        )
                    }.orEmpty()

                    if (fraBidragVedtak.isNotEmpty() || bpIdent == null) {
                        fraBidragVedtak
                    } else {
                        val stønadsid = Stønadsid(type = stønadstype, kravhaver = kravhaver, skyldner = bpIdent, sak = sak)
                        val grunnlagsvedtak = if (kildeVedtak != null && kildeVedtak.erAutomatiskJusteringsvedtak()) {
                            finnTidligereManueltGrunnlagsvedtak(
                                justeringsvedtak = kildeVedtak,
                                stønadsid = stønadsid,
                                periode = periode.periode,
                                manuelleVedtakPerStønad = manuelleVedtakPerStønad,
                            )
                        } else {
                            manuelleVedtakPerReferanse[Beregningsreferanse(vedtaksid = kildeVedtaksid, stønadsid = stønadsid)]
                                ?.takeIf { vedtak -> vedtak.behandlingsreferanser.none { it.kilde == BehandlingsrefKilde.BEHANDLING_ID } }
                        }

                        when {
                            grunnlagsvedtak == null -> emptyList()

                            grunnlagsvedtak.behandlingsreferanser.any { it.kilde == BehandlingsrefKilde.BEHANDLING_ID } -> {
                                val grunnlagsvedtakDto = hentedeKildevedtak.getOrPut(grunnlagsvedtak.vedtaksid) {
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
                                        manuelleVedtakPerReferanse = manuelleVedtakPerReferanse,
                                        manuelleVedtakPerStønad = manuelleVedtakPerStønad,
                                        besøkteVedtaksider = nesteBesøkteVedtaksider + kildeVedtaksid,
                                    )
                                }.orEmpty()
                            }

                            else -> listOf(grunnlagsvedtak)
                                .hentBeregningerFraBBM(bpIdent)
                                .flatMap { (_, beregninger) -> beregninger }
                        }
                    }
                }
                kildeBeregninger.forEach { kildeBeregning ->
                    val snittPeriode = kildeBeregning.periode?.snittHalvåpent(periode.periode) ?: return@forEach
                    bidragBeregningListe.add(kildeBeregning.copy(periode = snittPeriode))
                }
                return@forEach
            }

            when (sluttberegningGrunnlag.type) {
                Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG -> {
                    val beregningsdetaljer = vedtakDto.grunnlagListe.byggSluttberegningBarnebidragDetaljer(periode.grunnlagReferanseListe)

                    // Hent av samvær skal bare gjøres hvis barnet ikke er regnet som selvforsørget i perioden
                    val hentSamvær = beregningsdetaljer?.barnetErSelvforsørget != true

                    val samværsklasse = if (hentSamvær) vedtakDto.grunnlagListe.finnSamværsklasse(sluttberegningGrunnlag) else null

                    bidragBeregningListe.add(
                        BidragBeregningResponsDto.BidragBeregning(
                            periode = periode.periode,
                            saksnummer = sak.verdi,
                            personidentBarn = kravhaver,
                            datoSøknad = LocalDate.now(), // Brukes ikke
                            beregnetBeløp = beregningsdetaljer?.beregnetBeløp ?: BigDecimal.ZERO,
                            faktiskBeløp = beregningsdetaljer?.resultatBeløp ?: BigDecimal.ZERO,
                            beløpSamvær = BigDecimal.ZERO, // Brukes ikke
                            stønadstype = Stønadstype.BIDRAG,
                            samværsklasse = samværsklasse,
                            vedtaksid = vedtakDto.vedtaksid,
                            bidragJustertForNettoBarnetilleggBP = beregningsdetaljer?.bidragJustertForNettoBarnetilleggBP,
                            bruttoBidragEtterBarnetilleggBM = beregningsdetaljer?.bruttoBidragEtterBarnetilleggBM,
                            bruttoBidragEtterBarnetilleggBP = beregningsdetaljer?.bruttoBidragEtterBarnetilleggBP,
                            erVedtakKildeBBM = false,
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

                    bidragBeregningListe.add(
                        BidragBeregningResponsDto.BidragBeregning(
                            periode = periode.periode,
                            saksnummer = sak.verdi,
                            personidentBarn = kravhaver,
                            datoSøknad = LocalDate.now(), // Brukes ikke
                            beregnetBeløp = aldersjustering.beregnetBeløp,
                            faktiskBeløp = aldersjustering.resultatBeløp,
                            beløpSamvær = BigDecimal.ZERO, // Brukes ikke
                            stønadstype = stønadstype,
                            samværsklasse = samværsklasse,
                            vedtaksid = vedtakDto.vedtaksid,
                            erVedtakKildeBBM = false,
                        ),
                    )
                }

                else -> return@forEach
            }
        }
        return bidragBeregningListe
    }

    private fun LøpendeBidragPeriodeResponse.filtrerForPeriode(beregningsperiode: ÅrMånedsperiode): List<LøpendeBidrag> = // Fjerner perioder som ikke overlapper med beregningsperioden
        bidragListe.mapNotNull { bidrag ->
            val beregningsperiodeTil = beregningsperiode.til
            val periodeListe = bidrag.periodeListe.filter {
                it.periode.overlapper(beregningsperiode) &&
                    it.periode.fom != beregningsperiode.til &&
                    it.periode.til != beregningsperiode.fom
            }.map { periode ->
                // Justerer periode.til til beregningsperiode.til hvis til er null eller etter beregningsperiode.til
                val periodeTil = periode.periode.til
                val justerTil = beregningsperiodeTil != null && (periodeTil == null || periodeTil.isAfter(beregningsperiodeTil))

                // Justerer periode.fom til beregningsperiode.fom hvis fom er før beregningsperiode.fom
                val justerFom = periode.periode.fom.isBefore(beregningsperiode.fom)

                if (justerFom || justerTil) {
                    val nyFom = if (justerFom) beregningsperiode.fom else periode.periode.fom
                    val nyTil = if (justerTil) beregningsperiodeTil else periodeTil
                    periode.copy(periode = periode.periode.copy(fom = nyFom, til = nyTil))
                } else {
                    periode
                }
            }
            if (periodeListe.isNotEmpty()) {
                LøpendeBidrag(
                    sak = bidrag.sak,
                    type = bidrag.type,
                    kravhaver = bidrag.kravhaver,
                    mottaker = bidrag.mottaker,
                    periodeListe = periodeListe,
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
    beregningerPerPeriodevedtak: Map<Beregningsreferanse, List<BidragBeregningResponsDto.BidragBeregning>>,
    grunnlagsvedtakPerAutomatiskPeriode: Map<PeriodevedtakReferanse, Beregningsreferanse> = emptyMap(),
): List<LøpendeBidragMedBeregning> = map { løpendeBidrag ->
    val stønadsid = løpendeBidrag.tilStønadsid(bpIdent)
    LøpendeBidragMedBeregning(
        sak = løpendeBidrag.sak,
        type = løpendeBidrag.type,
        kravhaver = løpendeBidrag.kravhaver,
        mottaker = løpendeBidrag.mottaker,
        periodeListe = løpendeBidrag.periodeListe.flatMap { løpendeBidragPeriode ->
            val periodevedtak =
                løpendeBidragPeriode.vedtaksid?.let {
                    Beregningsreferanse(vedtaksid = it, stønadsid = stønadsid)
                }
            val oppslagsreferanse = periodevedtak?.let {
                grunnlagsvedtakPerAutomatiskPeriode[PeriodevedtakReferanse(it, løpendeBidragPeriode.periode)] ?: it
            }
            val beregningListe = beregningerPerPeriodevedtak[oppslagsreferanse].orEmpty()
            løpendeBidragPeriode.splittMotBeregninger(beregningListe)
        },
    )
}

private fun BidragPeriode.splittMotBeregninger(
    beregningListe: List<BidragBeregningResponsDto.BidragBeregning>,
): List<LøpendeBidragPeriodeMedBeregning> {
    val overlappendeBeregninger = beregningListe
        .filter { it.periode?.overlapperHalvåpent(periode) == true }
        .sortedWith(
            compareBy<BidragBeregningResponsDto.BidragBeregning> { it.periode!!.fom }
                .thenBy { it.periode!!.til ?: YearMonth.of(9999, 12) },
        )

    if (overlappendeBeregninger.isEmpty()) {
        return listOf(
            LøpendeBidragPeriodeMedBeregning(
                periode = periode,
                løpendeBeløp = løpendeBeløp,
                valutakode = valutakode,
                beregning = beregningListe.firstOrNull(),
            ),
        )
    }

    val resultat = mutableListOf<LøpendeBidragPeriodeMedBeregning>()
    var gjeldendeFom = periode.fom
    val løpendeTil = periode.til

    overlappendeBeregninger.forEach { beregning ->
        if (løpendeTil != null && gjeldendeFom >= løpendeTil) return@forEach

        val beregningsperiode = beregning.periode!!
        val segmentFom = maxOf(gjeldendeFom, beregningsperiode.fom)
        val segmentTil = when {
            løpendeTil == null -> beregningsperiode.til
            beregningsperiode.til == null -> løpendeTil
            else -> minOf(løpendeTil, beregningsperiode.til!!)
        }

        if (gjeldendeFom < segmentFom) {
            resultat.add(
                LøpendeBidragPeriodeMedBeregning(
                    periode = ÅrMånedsperiode(gjeldendeFom, segmentFom),
                    løpendeBeløp = løpendeBeløp,
                    valutakode = valutakode,
                    beregning = null,
                ),
            )
        }

        if (segmentTil == null || segmentFom < segmentTil) {
            resultat.add(
                LøpendeBidragPeriodeMedBeregning(
                    periode = ÅrMånedsperiode(segmentFom, segmentTil),
                    løpendeBeløp = løpendeBeløp,
                    valutakode = valutakode,
                    beregning = beregning,
                ),
            )
            if (segmentTil == null) {
                return resultat
            }
            gjeldendeFom = segmentTil
        }
    }

    if (løpendeTil == null || gjeldendeFom < løpendeTil) {
        resultat.add(
            LøpendeBidragPeriodeMedBeregning(
                periode = ÅrMånedsperiode(gjeldendeFom, løpendeTil),
                løpendeBeløp = løpendeBeløp,
                valutakode = valutakode,
                beregning = null,
            ),
        )
    }

    return resultat
}

private fun ÅrMånedsperiode.overlapperHalvåpent(annen: ÅrMånedsperiode): Boolean = (til == null || annen.fom < til) && (annen.til == null || fom < annen.til)

private fun ÅrMånedsperiode.snittHalvåpent(annen: ÅrMånedsperiode): ÅrMånedsperiode? {
    if (!overlapperHalvåpent(annen)) return null
    val snittFom = maxOf(fom, annen.fom)
    val snittTil = when {
        til == null -> annen.til
        annen.til == null -> til
        else -> minOf(til!!, annen.til!!)
    }
    return ÅrMånedsperiode(snittFom, snittTil)
}

private data class BeregningsgrunnlagForAutomatiskeVedtak(
    val direkteBeregningerPerPeriodevedtak: Map<Beregningsreferanse, List<BidragBeregningResponsDto.BidragBeregning>>,
    val grunnlagsvedtakPerAutomatiskPeriode: Map<PeriodevedtakReferanse, VedtakForStønad>,
)

private data class Beregningsreferanse(
    val vedtaksid: Int,
    val stønadsid: Stønadsid,
)

private data class PeriodevedtakReferanse(
    val beregningsreferanse: Beregningsreferanse,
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

private fun VedtakForStønad.tilBeregningsreferanse(bpIdent: Personident) = Beregningsreferanse(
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
