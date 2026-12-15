package no.nav.bidrag.automatiskjobb.service

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.automatiskjobb.consumer.BidragBeløpshistorikkConsumer
import no.nav.bidrag.automatiskjobb.consumer.BidragVedtakConsumer
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningAvvikData
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningResultatData
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.HentLøpendeBidragService
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.domene.sak.Stønadsid
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.belopshistorikk.request.HentStønadHistoriskRequest
import no.nav.bidrag.transport.behandling.belopshistorikk.response.BidragPeriode
import no.nav.bidrag.transport.behandling.belopshistorikk.response.LøpendeBidrag
import no.nav.bidrag.transport.behandling.belopshistorikk.response.StønadDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.VirkningstidspunktGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.hentPersonMedReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.personObjekt
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakDto
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.YearMonth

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
        val førsteStønadsendring = vedtak.stønadsendringListe.firstOrNull() ?: return emptyList()
        val bpIdent = førsteStønadsendring.skyldner

        val vedtakPerioder = hentLøpendeBidragPerioder(vedtak.grunnlagListe, vedtak.grunnlagListe)

        val løpendeBidragNyBeregning = if (vedtakPerioder.isNotEmpty()) {
            val gyldigTidspunkt = (vedtak.vedtakstidspunkt ?: vedtak.opprettetTidspunkt).minusSeconds(1)
            val beregningsperiode = finnBeregningsperiode(vedtak.grunnlagListe, vedtakPerioder)
            val historiskeLøpendeBidrag = hentHistoriskeLøpendeBidrag(
                bpIdent = bpIdent,
                vedtakPerioder = vedtakPerioder,
                gyldigTidspunkt = gyldigTidspunkt,
            )
            hentLøpendeBidragService.hentLøpendeBidragMedBeregning(
                bpIdent = bpIdent,
                løpendeBidrag = historiskeLøpendeBidrag,
                beregningsperiode = beregningsperiode,
                gyldigTidspunkt = gyldigTidspunkt,
            )
        } else {
            emptyList()
        }

        val nyBeregningResultat = validerBidragBeregningService.beregnPåNytt(vedtak, løpendeBidragNyBeregning)
        if (nyBeregningResultat.feilmelding != null) {
            throw IllegalStateException(nyBeregningResultat.feilmelding)
        }

        return validerBidragBeregningService.finnBeregningsavvik(nyBeregningResultat)
            .map { avvik ->
                val barnIdent = nyBeregningResultat.søknadsbarnIdentPerReferanse[avvik.søknadsbarnReferanse]
                val stønadsendring = vedtak.stønadsendringListe.firstOrNull { it.kravhaver.verdi == barnIdent }
                    ?: førsteStønadsendring
                ValiderBeregningAvvikData(
                    periode = avvik.periode,
                    saksnummer = stønadsendring.sak.verdi,
                    barnIdent = barnIdent,
                    stønadstype = stønadsendring.type,
                    vedtaksidLøpendeBidrag = avvik.vedtaksidLøpendeBidrag,
                    løpendeBidrag = avvik.løpendeBidrag,
                    resultatVedtak = ValiderBeregningResultatData(
                        samværsklasse = avvik.samværsklasseVedtak,
                        beregnetTotalbidrag = avvik.beregnetTotalbidragVedtak,
                        evnesprekk = avvik.evnesprekkVedtak,
                        beregnetBeløp = avvik.beløpVedtak,
                    ),
                    resultatNyBeregning = ValiderBeregningResultatData(
                        samværsklasse = avvik.samværsklasseNyBeregning,
                        beregnetTotalbidrag = avvik.beregnetTotalbidragNyBeregning,
                        evnesprekk = avvik.evnesprekkNyBeregning,
                        beregnetBeløp = avvik.beløpNyBeregning,
                    ),
                    beregnetTotalbidragDiff = avvik.beregnetTotalbidragDiff,
                    beregnetBeløpDiff = avvik.beløpDiff,
                )
            }
            .sortedWith(compareBy({ it.saksnummer }, { it.barnIdent }, { it.periode.fom }))
    }

    private fun hentLøpendeBidragPerioder(
        grunnlagListe: List<GrunnlagDto>,
        personGrunnlagListe: List<GrunnlagDto>,
    ): List<LøpendeBidragPeriodeInfo> = grunnlagListe
        .filter { it.type == Grunnlagstype.LØPENDE_BIDRAG_PERIODE }
        .map { grunnlag ->
            val innhold = grunnlag.innholdTilObjekt<LøpendeBidragPeriode>()
            val barnIdent = personGrunnlagListe.hentPersonMedReferanse(grunnlag.gjelderBarnReferanse)?.personObjekt?.ident?.verdi
            LøpendeBidragPeriodeInfo(
                grunnlagReferanse = grunnlag.referanse,
                barnReferanse = grunnlag.gjelderBarnReferanse,
                periode = innhold.periode,
                saksnummer = innhold.saksnummer.verdi,
                stønadstype = innhold.stønadstype,
                barnIdent = barnIdent,
                samværsklasse = innhold.samværsklasse,
                løpendeBeløp = innhold.løpendeBeløp,
                vedtaksid = innhold.vedtaksid,
            )
        }

    private fun hentHistoriskeLøpendeBidrag(
        bpIdent: Personident,
        vedtakPerioder: List<LøpendeBidragPeriodeInfo>,
        gyldigTidspunkt: LocalDateTime,
    ): List<LøpendeBidrag> {
        val unikeStønader = vedtakPerioder
            .mapNotNull { vedtakPeriode ->
                val barnIdent = vedtakPeriode.barnIdent ?: return@mapNotNull null
                Stønadsid(
                    type = vedtakPeriode.stønadstype,
                    kravhaver = Personident(barnIdent),
                    skyldner = bpIdent,
                    sak = Saksnummer(vedtakPeriode.saksnummer),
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

    internal fun finnBeregningsperiode(
        grunnlagListe: List<GrunnlagDto>,
        vedtakPerioder: List<LøpendeBidragPeriodeInfo>,
    ): ÅrMånedsperiode {
        val virkningstidspunkter = grunnlagListe
            .filter { it.type == Grunnlagstype.VIRKNINGSTIDSPUNKT }
            .mapNotNull { runCatching { it.innholdTilObjekt<VirkningstidspunktGrunnlag>() }.getOrNull() }

        if (virkningstidspunkter.isNotEmpty()) {
            val fom = virkningstidspunkter.minOf { YearMonth.from(it.virkningstidspunkt) }
            val til = virkningstidspunkter.mapNotNull { it.beregnTilDato }.maxOrNull()
            return ÅrMånedsperiode(fom = fom, til = til)
        }

        val fom = vedtakPerioder.minOf { it.periode.fom }
        val til = if (vedtakPerioder.any { it.periode.til == null }) {
            null
        } else {
            vedtakPerioder.maxOf { it.periode.til!! }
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

    companion object {
        private const val UKJENT_SAKSNUMMER = "UKJENT"
    }
}

data class LøpendeBidragPeriodeInfo(
    val grunnlagReferanse: String,
    val barnReferanse: String?,
    val periode: ÅrMånedsperiode,
    val saksnummer: String,
    val stønadstype: Stønadstype,
    val barnIdent: String?,
    val samværsklasse: Samværsklasse?,
    val løpendeBeløp: BigDecimal?,
    val vedtaksid: Int?,
)
