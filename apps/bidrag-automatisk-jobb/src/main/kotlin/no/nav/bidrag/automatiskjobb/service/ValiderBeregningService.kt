package no.nav.bidrag.automatiskjobb.service

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.automatiskjobb.consumer.BidragBeløpshistorikkConsumer
import no.nav.bidrag.automatiskjobb.consumer.BidragVedtakConsumer
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningAvvikData
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningResultatData
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.HentLøpendeBidragService
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragMedBeregning
import no.nav.bidrag.commons.service.sjablon.SjablonProvider
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.domene.sak.Stønadsid
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.belopshistorikk.request.HentStønadHistoriskRequest
import no.nav.bidrag.transport.behandling.belopshistorikk.response.BidragPeriode
import no.nav.bidrag.transport.behandling.belopshistorikk.response.LøpendeBidrag
import no.nav.bidrag.transport.behandling.belopshistorikk.response.StønadDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragTilFordelingLøpendeBidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragspliktigesBeregnedeTotalbidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.ValutakursGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.VirkningstidspunktGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.hentPersonMedReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.personObjekt
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakDto
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit

private val log = KotlinLogging.logger {}

@Service
class ValiderBeregningService(
    private val bidragVedtakConsumer: BidragVedtakConsumer,
    private val bidragBeløpshistorikkConsumer: BidragBeløpshistorikkConsumer,
    private val hentLøpendeBidragService: HentLøpendeBidragService,
    private val persistenceService: ValiderBeregningPersistenceService,
    private val validerBidragBeregningService: ValiderBidragBeregningService,
) {
    fun validerVedtak(
        vedtaksid: Int,
        sjekkPåNytt: Boolean = false,
    ): List<ValiderBeregningAvvikData> {
        if (!sjekkPåNytt && persistenceService.erValidert(vedtaksid)) {
            log.debug { "Vedtak $vedtaksid er allerede validert, hopper over" }
            return emptyList()
        }

        val vedtak = bidragVedtakConsumer.hentVedtak(vedtaksid)
        if (vedtak == null) {
            persistenceService.lagreFeil(vedtaksid, null, "Fant ikke vedtak i bidrag-vedtak")
            return emptyList()
        }

        val førsteStønadsendring = vedtak.stønadsendringListe.firstOrNull()
        val saksnummer = førsteStønadsendring?.sak?.verdi ?: UKJENT_SAKSNUMMER
        val stønadstype = førsteStønadsendring?.type

        return try {
            val avvik = validerBidragVedtak(vedtak)
            persistenceService.lagreResultat(
                vedtaksid = vedtaksid,
                saksnummer = saksnummer,
                stønadstype = stønadstype,
                avvikListe = avvik,
            )
            if (avvik.isNotEmpty()) {
                log.info {
                    "Fant ${avvik.size} avvik for vedtak $vedtaksid (sak $saksnummer) " +
                        "(evnesprekkEndring=${avvik.any { it.resultatVedtak.evnesprekk != it.resultatNyBeregning.evnesprekk }}, " +
                        "beløpEndring=${avvik.any { it.beregnetBeløpDiff != null && it.beregnetBeløpDiff.compareTo(BigDecimal.ZERO) != 0 }})"
                }
            }
            avvik
        } catch (e: Exception) {
            log.error(e) { "Feil ved validering av beregning for vedtak $vedtaksid (sak $saksnummer): ${e.message}" }
            persistenceService.lagreFeil(
                vedtaksid = vedtaksid,
                saksnummer = saksnummer,
                feilmelding = e.message ?: e::class.simpleName ?: "Ukjent feil",
                stønadstype = stønadstype,
            )
            emptyList()
        }
    }

    internal fun validerBidragVedtak(vedtak: VedtakDto): List<ValiderBeregningAvvikData> {
        val gamleLøpendeGrunnlag = vedtak.grunnlagListe
            .filter { it.type == Grunnlagstype.LØPENDE_BIDRAG_PERIODE }
        if (gamleLøpendeGrunnlag.isEmpty()) {
            return emptyList()
        }

        val bpIdent = vedtak.stønadsendringListe.first().skyldner

        val gamlePerioder = gamleLøpendeGrunnlag.map { grunnlag ->
            val innhold = grunnlag.innholdTilObjekt<LøpendeBidragPeriode>()
            val barn = vedtak.grunnlagListe.hentPersonMedReferanse(grunnlag.gjelderBarnReferanse)!!.personObjekt
            GammelLøpendePeriode(
                grunnlagReferanse = grunnlag.referanse,
                barnReferanse = grunnlag.gjelderBarnReferanse,
                periode = innhold.periode,
                saksnummer = innhold.saksnummer.verdi,
                stønadstype = innhold.stønadstype,
                barnIdent = barn.ident?.verdi,
                barnFødselsdato = barn.fødselsdato,
                samværsklasse = innhold.samværsklasse,
                vedtaksid = innhold.vedtaksid,
            )
        }

        val gyldigTidspunkt = (vedtak.vedtakstidspunkt ?: vedtak.opprettetTidspunkt).minusSeconds(1)
        val beregningsperiode = finnBeregningsperiode(vedtak.grunnlagListe, gamlePerioder)
        val historiskeLøpendeBidrag = hentHistoriskeLøpendeBidrag(
            bpIdent = bpIdent,
            gamlePerioder = gamlePerioder,
            gyldigTidspunkt = gyldigTidspunkt,
        )

        val nyeLøpendeBidrag = hentLøpendeBidragService.hentLøpendeBidragMedBeregning(
            bpIdent = bpIdent,
            løpendeBidrag = historiskeLøpendeBidrag,
            beregningsperiode = beregningsperiode,
            gyldigTidspunkt = gyldigTidspunkt,
        )

        val avvik = finnSamværsavvik(
            gamlePerioder = gamlePerioder,
            nyeLøpendeBidrag = nyeLøpendeBidrag,
            grunnlagListe = vedtak.grunnlagListe,
        )

        return if (avvik.isNotEmpty()) {
            validerBidragBeregningService.berikAvvikMedBeregning(vedtak, nyeLøpendeBidrag, avvik)
        } else {
            avvik
        }
    }

    private fun hentHistoriskeLøpendeBidrag(
        bpIdent: Personident,
        gamlePerioder: List<GammelLøpendePeriode>,
        gyldigTidspunkt: LocalDateTime,
    ): List<LøpendeBidrag> {
        val unikeStønader = gamlePerioder
            .mapNotNull { gammel ->
                val barnIdent = gammel.barnIdent ?: return@mapNotNull null
                Stønadsid(
                    type = gammel.stønadstype,
                    kravhaver = Personident(barnIdent),
                    skyldner = bpIdent,
                    sak = Saksnummer(gammel.saksnummer),
                )
            }
            .distinct()

        return unikeStønader.mapNotNull { stønadsid ->
            bidragBeløpshistorikkConsumer.hentHistoriskeStønader(
                HentStønadHistoriskRequest(
                    type = stønadsid.type,
                    sak = stønadsid.sak,
                    skyldner = stønadsid.skyldner,
                    kravhaver = stønadsid.kravhaver,
                    gyldigTidspunkt = gyldigTidspunkt,
                ),
            )?.tilLøpendeBidrag()
        }
    }

    internal fun finnSamværsavvik(
        gamlePerioder: List<GammelLøpendePeriode>,
        nyeLøpendeBidrag: List<LøpendeBidragMedBeregning>,
        grunnlagListe: List<GrunnlagDto> = emptyList(),
    ): List<ValiderBeregningAvvikData> {
        val nyePerioder = nyeLøpendeBidrag.flatMap { bidrag ->
            bidrag.periodeListe.map { periode ->
                NyLøpendePeriode(
                    periode = periode.periode,
                    saksnummer = bidrag.sak.verdi,
                    stønadstype = bidrag.type,
                    barnIdent = bidrag.kravhaver.verdi,
                    samværsklasse = periode.beregning?.samværsklasse,
                    løpendeBeløp = periode.løpendeBeløp,
                    valutakode = runCatching { Valutakode.valueOf(periode.valutakode) }.getOrDefault(Valutakode.NOK),
                    vedtaksid = periode.beregning?.vedtaksid ?: periode.periodeVedtaksid,
                )
            }
        }

        val delberegningerFordeling = grunnlagListe
            .filter { it.type == Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG }
            .mapNotNull { grunnlag ->
                runCatching {
                    DelberegningFordelingOppslag(
                        grunnlagsreferanseListe = grunnlag.grunnlagsreferanseListe,
                        gjelderBarnReferanse = grunnlag.gjelderBarnReferanse,
                        innhold = grunnlag.innholdTilObjekt<DelberegningBidragTilFordelingLøpendeBidrag>(),
                    )
                }.getOrNull()
            }

        val delberegningerTotalbidrag = grunnlagListe
            .filter { it.type == Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG }
            .mapNotNull { grunnlag ->
                runCatching { grunnlag.innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>() }.getOrNull()
            }

        val valutakursGrunnlag = grunnlagListe
            .filter { it.type == Grunnlagstype.VALUTAKURS_GRUNNLAG }
            .mapNotNull { runCatching { it.innholdTilObjekt<ValutakursGrunnlag>() }.getOrNull() }

        val avvik = mutableListOf<ValiderBeregningAvvikData>()

        gamlePerioder.forEach { gammel ->
            val matchendeNye = nyePerioder.filter { ny ->
                ny.saksnummer == gammel.saksnummer &&
                    ny.stønadstype == gammel.stønadstype &&
                    (gammel.barnIdent == null || ny.barnIdent == gammel.barnIdent)
            }

            matchendeNye.forEach { nyLøpendePeriode ->
                val periode = snittHalvåpent(gammel.periode, nyLøpendePeriode.periode) ?: return@forEach
                if (gammel.samværsklasse == nyLøpendePeriode.samværsklasse) return@forEach

                val totalbidragGammel = finnTotalbidragForPeriode(
                    gammel = gammel,
                    periode = periode,
                    delberegningerFordeling = delberegningerFordeling,
                    delberegningerTotalbidrag = delberegningerTotalbidrag,
                )
                val totalbidragNy = beregnTotalbidrag(
                    nyLøpendePeriode = nyLøpendePeriode,
                    barnFødselsdato = gammel.barnFødselsdato,
                    periode = periode,
                    valutakursGrunnlag = valutakursGrunnlag,
                )
                val totalbidragDiff = if (totalbidragGammel != null && totalbidragNy != null) {
                    (totalbidragNy - totalbidragGammel).setScale(2, RoundingMode.HALF_UP)
                } else {
                    null
                }

                avvik.add(
                    ValiderBeregningAvvikData(
                        periode = periode,
                        saksnummer = gammel.saksnummer,
                        barnIdent = nyLøpendePeriode.barnIdent,
                        stønadstype = gammel.stønadstype,
                        vedtaksidLøpendeBidrag = nyLøpendePeriode.vedtaksid ?: gammel.vedtaksid,
                        løpendeBidrag = nyLøpendePeriode.løpendeBeløp,
                        resultatVedtak = ValiderBeregningResultatData(
                            samværsklasse = gammel.samværsklasse,
                            beregnetTotalbidrag = totalbidragGammel,
                        ),
                        resultatNyBeregning = ValiderBeregningResultatData(
                            samværsklasse = nyLøpendePeriode.samværsklasse,
                            beregnetTotalbidrag = totalbidragNy,
                        ),
                        beregnetTotalbidragDiff = totalbidragDiff,
                    ),
                )
            }
        }

        return avvik
    }

    private fun finnTotalbidragForPeriode(
        gammel: GammelLøpendePeriode,
        periode: ÅrMånedsperiode,
        delberegningerFordeling: List<DelberegningFordelingOppslag>,
        delberegningerTotalbidrag: List<DelberegningBidragspliktigesBeregnedeTotalbidrag>,
    ): BigDecimal? {
        val delberegningBarn = delberegningerFordeling.firstOrNull { delberegning ->
            gammel.barnReferanse != null &&
                delberegning.gjelderBarnReferanse == gammel.barnReferanse &&
                snittHalvåpent(periode, delberegning.innhold.periode) != null
        }

        if (delberegningBarn != null) {
            return delberegningBarn.innhold.bidragTilFordelingNOK.setScale(2, RoundingMode.HALF_UP)
        }

        val delberegningTotalbidragBarn = delberegningerTotalbidrag
            .filter { snittHalvåpent(periode, it.periode) != null }
            .flatMap { it.beregnetBidragPerBarnListe }
            .firstOrNull { barn ->
                barn.saksnummer.verdi == gammel.saksnummer &&
                    (gammel.barnReferanse == null || barn.gjelderBarn == gammel.barnReferanse)
            }

        return delberegningTotalbidragBarn?.let { (it.beregnetBidragNOK ?: it.beregnetBidrag).setScale(2, RoundingMode.HALF_UP) }
    }

    private fun beregnTotalbidrag(
        nyLøpendePeriode: NyLøpendePeriode,
        barnFødselsdato: LocalDate?,
        periode: ÅrMånedsperiode,
        valutakursGrunnlag: List<ValutakursGrunnlag>,
    ): BigDecimal? {
        val samværsfradrag = beregnSamværsfradrag(nyLøpendePeriode.samværsklasse, barnFødselsdato, periode.fom)
        val valutakurs = finnValutakursTilNok(nyLøpendePeriode.valutakode, periode.fom, valutakursGrunnlag)
        if (valutakurs == null || (nyLøpendePeriode.samværsklasse != null && samværsfradrag == null)) {
            return null
        }
        return nyLøpendePeriode.løpendeBeløp.multiply(valutakurs)
            .add(samværsfradrag ?: BigDecimal.ZERO)
            .setScale(2, RoundingMode.HALF_UP)
    }

    private fun finnValutakursTilNok(
        valutakode: Valutakode,
        måned: YearMonth,
        valutakursGrunnlag: List<ValutakursGrunnlag>,
    ): BigDecimal? {
        if (valutakode == Valutakode.NOK) return BigDecimal.ONE
        val relevante = valutakursGrunnlag.filter { grunnlag ->
            val periode = grunnlag.periode ?: return@filter true
            !måned.isBefore(periode.fom) && (periode.til == null || måned.isBefore(periode.til))
        }.ifEmpty { valutakursGrunnlag }

        val parListe = relevante.flatMap { it.valutakursListe }
        val direkte = parListe.firstOrNull {
            it.valutakode1 == valutakode && it.valutakode2 == Valutakode.NOK
        }?.valutakurs
        if (direkte != null) return direkte

        val omvendt = parListe.firstOrNull {
            it.valutakode1 == Valutakode.NOK && it.valutakode2 == valutakode && it.valutakurs.compareTo(BigDecimal.ZERO) > 0
        }?.valutakurs
        return omvendt?.let { BigDecimal.ONE.divide(it, 10, RoundingMode.HALF_UP) }
    }

    private fun beregnSamværsfradrag(
        samværsklasse: Samværsklasse?,
        barnFødselsdato: LocalDate?,
        måned: YearMonth,
    ): BigDecimal? {
        if (samværsklasse == null) return BigDecimal.ZERO
        if (barnFødselsdato == null) return null

        val dato = måned.atDay(1)
        val alder = ChronoUnit.YEARS.between(barnFødselsdato, dato).toInt().coerceAtLeast(0)
        val sjabloner = runCatching { SjablonProvider.hentSjablonSamværsfradrag() }.getOrElse { return null }

        val match = sjabloner.firstOrNull { sjablon ->
            sjablon.samvaersklasse == samværsklasse.bisysKode &&
                (sjablon.datoFom == null || !dato.isBefore(sjablon.datoFom)) &&
                (sjablon.datoTom == null || !dato.isAfter(sjablon.datoTom)) &&
                (sjablon.alderTom == null || alder <= sjablon.alderTom!!)
        } ?: sjabloner
            .filter {
                it.samvaersklasse == samværsklasse.bisysKode &&
                    (it.datoFom == null || !dato.isBefore(it.datoFom)) &&
                    (it.datoTom == null || !dato.isAfter(it.datoTom))
            }
            .sortedBy { it.alderTom ?: Int.MAX_VALUE }
            .firstOrNull { alder <= (it.alderTom ?: Int.MAX_VALUE) }

        return match?.belopFradrag
    }

    internal fun finnBeregningsperiode(
        grunnlagListe: List<GrunnlagDto>,
        gamlePerioder: List<GammelLøpendePeriode>,
    ): ÅrMånedsperiode {
        val virkningstidspunkter = grunnlagListe
            .filter { it.type == Grunnlagstype.VIRKNINGSTIDSPUNKT }
            .mapNotNull { runCatching { it.innholdTilObjekt<VirkningstidspunktGrunnlag>() }.getOrNull() }

        if (virkningstidspunkter.isNotEmpty()) {
            val fom = virkningstidspunkter.minOf { YearMonth.from(it.virkningstidspunkt) }
            val til = virkningstidspunkter.mapNotNull { it.beregnTilDato }.maxOrNull()
            return ÅrMånedsperiode(fom = fom, til = til)
        }

        val fom = gamlePerioder.minOf { it.periode.fom }
        val til = if (gamlePerioder.any { it.periode.til == null }) {
            null
        } else {
            gamlePerioder.maxOf { it.periode.til!! }
        }
        return ÅrMånedsperiode(fom = fom, til = til)
    }

    private fun StønadDto.tilLøpendeBidrag(): LøpendeBidrag = LøpendeBidrag(
        sak = sak,
        type = type,
        kravhaver = kravhaver,
        mottaker = mottaker,
        periodeListe = periodeListe.map { periode ->
            BidragPeriode(
                periode = periode.periode,
                vedtaksid = periode.vedtaksid,
                løpendeBeløp = periode.beløp ?: BigDecimal.ZERO,
                valutakode = periode.valutakode ?: "NOK",
            )
        },
    )

    private fun snittHalvåpent(
        a: ÅrMånedsperiode,
        b: ÅrMånedsperiode,
    ): ÅrMånedsperiode? {
        val fom = maxOf(a.fom, b.fom)
        val til = when {
            a.til == null -> b.til
            b.til == null -> a.til
            else -> minOf(a.til!!, b.til!!)
        }
        return if (til == null || fom.isBefore(til)) ÅrMånedsperiode(fom = fom, til = til) else null
    }

    companion object {
        private const val UKJENT_SAKSNUMMER = "UKJENT"
    }
}

private data class DelberegningFordelingOppslag(
    val grunnlagsreferanseListe: List<String>,
    val gjelderBarnReferanse: String?,
    val innhold: DelberegningBidragTilFordelingLøpendeBidrag,
)

data class GammelLøpendePeriode(
    val grunnlagReferanse: String,
    val barnReferanse: String?,
    val periode: ÅrMånedsperiode,
    val saksnummer: String,
    val stønadstype: Stønadstype,
    val barnIdent: String?,
    val barnFødselsdato: LocalDate?,
    val samværsklasse: Samværsklasse?,
    val vedtaksid: Int?,
)

private data class NyLøpendePeriode(
    val periode: ÅrMånedsperiode,
    val saksnummer: String,
    val stønadstype: Stønadstype,
    val barnIdent: String,
    val samværsklasse: Samværsklasse?,
    val løpendeBeløp: BigDecimal,
    val valutakode: Valutakode,
    val vedtaksid: Int?,
)
