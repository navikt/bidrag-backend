package no.nav.bidrag.automatiskjobb.service

import com.fasterxml.jackson.databind.node.POJONode
import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.automatiskjobb.consumer.BidragBeløpshistorikkConsumer
import no.nav.bidrag.automatiskjobb.consumer.BidragVedtakConsumer
import no.nav.bidrag.automatiskjobb.persistence.entity.LøpendeBidragAndreBarnData
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningAvvikData
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningResultatData
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderSærbidragBeregningData
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.HentLøpendeBidragService
import no.nav.bidrag.beregn.core.util.justerVedtakstidspunktVedtak
import no.nav.bidrag.beregn.særbidrag.BeregnSærbidragApi
import no.nav.bidrag.beregn.særbidrag.ManglerVurderingAvRimeligÅInnvilgeException
import no.nav.bidrag.domene.enums.beregning.Resultatkode
import no.nav.bidrag.domene.enums.beregning.Resultatkode.Companion.erAvslag
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.vedtak.Engangsbeløptype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.konverterFraDeprekerteVerdier
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.domene.sak.Stønadsid
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.belopshistorikk.request.HentStønadHistoriskRequest
import no.nav.bidrag.transport.behandling.belopshistorikk.response.BidragPeriode
import no.nav.bidrag.transport.behandling.belopshistorikk.response.LøpendeBidrag
import no.nav.bidrag.transport.behandling.belopshistorikk.response.StønadDto
import no.nav.bidrag.transport.behandling.beregning.felles.BeregnGrunnlag
import no.nav.bidrag.transport.behandling.beregning.særbidrag.ResultatPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragspliktigesBeregnedeTotalbidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.SærbidragRimeligÅInnvilgeGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.VirkningstidspunktGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.hentPersonMedReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.personObjekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.stønadstype
import no.nav.bidrag.transport.behandling.felles.grunnlag.utgiftDirekteBetalt
import no.nav.bidrag.transport.behandling.vedtak.response.EngangsbeløpDto
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakDto
import org.springframework.context.annotation.Import
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDateTime
import java.time.YearMonth

private val log = KotlinLogging.logger {}

@Service
@Import(BeregnSærbidragApi::class)
class ValiderBeregningService(
    private val bidragVedtakConsumer: BidragVedtakConsumer,
    private val bidragBeløpshistorikkConsumer: BidragBeløpshistorikkConsumer,
    private val hentLøpendeBidragService: HentLøpendeBidragService,
    private val persistenceService: ValiderBeregningPersistenceService,
    private val validerBidragBeregningService: ValiderBidragBeregningService,
    private val beregnSærbidragApi: BeregnSærbidragApi,
) {
    fun validerVedtak(
        vedtaksid: Int,
        sjekkPåNytt: Boolean = false,
    ): List<ValiderBeregningAvvikData> {
        if (!sjekkPåNytt && persistenceService.erValidert(vedtaksid)) {
            log.debug { "Vedtak $vedtaksid er allerede validert, hopper over" }
            return emptyList()
        }

        val vedtak = try {
            bidragVedtakConsumer.hentVedtak(vedtaksid)?.justerVedtakstidspunktVedtak()
        } catch (e: Exception) {
            no.nav.bidrag.commons.util.secureLogger.error(e) { "Kunne ikke hente vedtak $vedtaksid for validering" }
            persistenceService.lagreFeil(vedtaksid, null, "Kunne ikke hente vedtak. Se sikker logg for detaljer.")
            return emptyList()
        }
        if (vedtak == null) {
            persistenceService.lagreFeil(vedtaksid, null, "Fant ikke vedtak i bidrag-vedtak")
            return emptyList()
        }

        val førsteStønadsendring = vedtak.stønadsendringListe.firstOrNull { it.type in listOf(Stønadstype.BIDRAG, Stønadstype.BIDRAG18AAR) }
        val stønadsendringSaker = vedtak.stønadsendringListe.map { it.sak.verdi }.takeIf { it.isNotEmpty() }
        val særbidragEngangsbeløp = vedtak.engangsbeløpListe.firstOrNull {
            it.type.konverterFraDeprekerteVerdier() == Engangsbeløptype.SÆRBIDRAG
        }
        // Ved FF med flere saker så tar den en tilfeldig saksummer
        val saksnummer = stønadsendringSaker ?: særbidragEngangsbeløp?.let { listOf(it.sak.verdi) }?.takeIf { it.isNotEmpty() } ?: listOf(UKJENT_SAKSNUMMER)
        val stønadstype = førsteStønadsendring?.type
        val engangsbeløpstype = if (førsteStønadsendring == null) {
            særbidragEngangsbeløp?.type?.konverterFraDeprekerteVerdier()
        } else {
            null
        }

        return try {
            val validering = when {
                førsteStønadsendring != null -> validerBidragVedtak(vedtak)
                særbidragEngangsbeløp != null -> validerSærbidragVedtak(vedtak, særbidragEngangsbeløp)
                else -> ValiderVedtakResultat()
            }
            persistenceService.lagreResultat(
                vedtaksid = vedtaksid,
                saksnummer = saksnummer.toSet(),
                enhetsnummer = vedtak.enhetsnummer?.verdi,
                stønadstype = stønadstype,
                engangsbeløpstype = engangsbeløpstype,
                avvikListe = validering.avvik,
            )
            if (validering.avvik.isNotEmpty()) {
                log.info {
                    "Fant ${validering.avvik.size} perioder for vedtak $vedtaksid med avvik (sak $saksnummer) " +
                        "(evnesprekkEndring=${
                            validering.avvik.any { it.gjeldendeVedtak.evnesprekk != it.nyBeregning.evnesprekk }
                        }, " +
                        "beløpEndring=${
                            validering.avvik.any {
                                it.beregnetBeløpDiff != null && it.beregnetBeløpDiff.compareTo(BigDecimal.ZERO) != 0
                            }
                        })"
                }
            }
            validering.avvik
        } catch (e: Exception) {
            no.nav.bidrag.commons.util.secureLogger.error(e) { "Feil ved validering av beregning for vedtak $vedtaksid (sak $saksnummer)" }
            log.error { "Feil ved validering av beregning for vedtak $vedtaksid (sak $saksnummer). Se sikker logg for detaljer." }
            persistenceService.lagreFeil(
                vedtaksid = vedtaksid,
                saksnummer = saksnummer.toSet(),
                feilmelding = "Validering av beregning feilet. Se sikker logg for detaljer.",
                enhetsnummer = vedtak.enhetsnummer?.verdi,
                stønadstype = stønadstype,
                engangsbeløpstype = engangsbeløpstype,
            )
            emptyList()
        }
    }

    internal fun validerSærbidragVedtak(
        vedtak: VedtakDto,
        særbidrag: EngangsbeløpDto,
    ): ValiderVedtakResultat {
        val beregningsperiode = finnSærbidragBeregningsperiode(vedtak)
        val særbidragBeregning = beregnSærbidragPåNytt(vedtak, særbidrag, beregningsperiode)
        val vedtakPerioder = hentLøpendeBidragFraSærbidrag(vedtak.grunnlagListe, beregningsperiode)
        val løpendeBidragAvvik = if (vedtakPerioder.isEmpty()) {
            null
        } else {
            val gyldigTidspunkt = (vedtak.vedtakstidspunkt ?: vedtak.opprettetTidspunkt).minusSeconds(1)
            val historiskeLøpendeBidrag = hentHistoriskeLøpendeBidrag(
                bpIdent = særbidrag.skyldner,
                vedtakPerioder = vedtakPerioder,
                gyldigTidspunkt = gyldigTidspunkt,
            )
            val løpendeBidragNyBeregning = hentLøpendeBidragService.hentLøpendeBidragMedBeregning(
                bpIdent = særbidrag.skyldner,
                løpendeBidrag = historiskeLøpendeBidrag,
                beregningsperiode = beregningsperiode,
                gyldigTidspunkt = gyldigTidspunkt,
            )

            val resultat = validerBidragBeregningService.finnLøpendeBidragAvvikForSærbidrag(
                vedtak = vedtak,
                løpendeBidragNyBeregning = løpendeBidragNyBeregning,
                beregningsperiode = beregningsperiode,
            )
            resultat
        }

        if (!særbidragBeregning.harAvvik) return ValiderVedtakResultat()

        return ValiderVedtakResultat(
            avvik = listOf(
                ValiderBeregningAvvikData(
                    periode = særbidragBeregning.periode,
                    saksnummer = særbidrag.sak.verdi,
                    barnIdent = særbidrag.kravhaver.verdi,
                    engangsbeløpstype = særbidrag.type.konverterFraDeprekerteVerdier(),
                    gjeldendeVedtak = ValiderBeregningResultatData(
                        løpendeBidragAndreBarn = løpendeBidragAvvik?.løpendeBidragVedtak.orEmpty()
                            .map { it.tilLøpendeBidragAndreBarnData() },
                        sumBeregnetTotalbidrag = løpendeBidragAvvik?.sumBeregnetTotalbidragVedtak,
                        beregnetBeløp = særbidragBeregning.beløpVedtak,
                        særbidragBeregning = særbidragBeregning.resultatVedtak,
                    ),
                    nyBeregning = ValiderBeregningResultatData(
                        løpendeBidragAndreBarn = løpendeBidragAvvik?.løpendeBidragNyBeregning.orEmpty()
                            .map { it.tilLøpendeBidragAndreBarnData() },
                        sumBeregnetTotalbidrag = løpendeBidragAvvik?.sumBeregnetTotalbidragNyBeregning,
                        beregnetBeløp = særbidragBeregning.beløpNyBeregning,
                        særbidragBeregning = særbidragBeregning.resultatNyBeregning,

                    ),
                    sumBeregnetTotalbidragDiff = løpendeBidragAvvik?.sumBeregnetTotalbidragDiff,
                    beregnetBeløpDiff = særbidragBeregning.beløpDiff,
                    manglerVurderingAvRimeligÅInnvilge = særbidragBeregning.manglerVurderingAvRimeligÅInnvilge,
                ),
            ),
        )
    }

    private fun beregnSærbidragPåNytt(
        vedtak: VedtakDto,
        særbidrag: EngangsbeløpDto,
        beregningsperiode: ÅrMånedsperiode,
    ): SærbidragBeregningAvvik {
        val grunnlagsliste = vedtak.grunnlagListe.filterNot { it.erGrunnlagFraBeregning() && it.type !in listOf(Grunnlagstype.DELBEREGNING_UTGIFT, Grunnlagstype.SÆRBIDRAG_RIMELIG_Å_INNVILGE) }
        val søknadsbarn = grunnlagsliste.firstOrNull {
            it.type == Grunnlagstype.PERSON_SØKNADSBARN && it.personObjekt.ident == særbidrag.kravhaver
        } ?: error("Finner ikke søknadsbarn i vedtakets grunnlagsliste for særbidragsberegning")
        val beregnGrunnlag = BeregnGrunnlag(
            periode = beregningsperiode,
            stønadstype = søknadsbarn.stønadstype ?: Stønadstype.BIDRAG,
            søknadsbarnReferanse = søknadsbarn.referanse,
            grunnlagListe = grunnlagsliste,
        )
        var manglerVurderingAvRimeligÅInnvilge = false
        val resultat = try {
            beregnSærbidragApi.beregn(beregnGrunnlag, vedtak.type)
        } catch (e: ManglerVurderingAvRimeligÅInnvilgeException) {
            manglerVurderingAvRimeligÅInnvilge = true
            beregnSærbidragApi.beregn(
                beregnGrunnlag
                    .copy(grunnlagListe = beregnGrunnlag.grunnlagListe + opprettRimeligÅInnvilgeGrunnlag()),
                vedtak.type,
            )
        }
        val resultatPeriode = resultat.beregnetSærbidragPeriodeListe.firstOrNull()
            ?: error("Beregning av særbidrag ga ingen resultatperioder")
        val resultatkodeVedtak = Resultatkode.fraKode(særbidrag.resultatkode)
            ?: error("Ukjent resultatkode for særbidrag")
        val direkteBetalt = grunnlagsliste.utgiftDirekteBetalt?.beløpDirekteBetalt ?: BigDecimal.ZERO
        val beløpVedtak = særbidrag.beløp?.let {
            if (direkteBetalt.compareTo(BigDecimal.ZERO) > 0 && særbidrag.betaltBeløp == null) it + direkteBetalt else it
        }
        val beløpNyBeregning = resultatPeriode.resultat.beløp
        val beløpDiff = ((beløpNyBeregning ?: BigDecimal.ZERO) - (beløpVedtak ?: BigDecimal.ZERO))
            .setScale(2, RoundingMode.HALF_UP)
        val harAvvik = resultatkodeVedtak.erAvslag() != resultatPeriode.resultat.resultatkode.erAvslag() ||
            beløpDiff.compareTo(BigDecimal.ZERO) != 0

        return SærbidragBeregningAvvik(
            særbidrag = særbidrag,
            periode = beregningsperiode,
            beløpVedtak = beløpVedtak,
            beløpNyBeregning = beløpNyBeregning,
            beløpDiff = beløpDiff,
            manglerVurderingAvRimeligÅInnvilge = manglerVurderingAvRimeligÅInnvilge,
            resultatVedtak = ValiderSærbidragBeregningData(
                periode = beregningsperiode,
                beløp = beløpVedtak,
                resultatkode = resultatkodeVedtak,
            ),
            resultatNyBeregning = resultatPeriode.tilValiderSærbidragBeregningPeriodeData(),
            harAvvik = harAvvik,
        )
    }

    private fun opprettRimeligÅInnvilgeGrunnlag(): GrunnlagDto = GrunnlagDto(
        referanse = "grunnlagsreferanse_særbidrag_rimelig_å_innvilge",
        type = Grunnlagstype.SÆRBIDRAG_RIMELIG_Å_INNVILGE,
        innhold =
        POJONode(
            SærbidragRimeligÅInnvilgeGrunnlag(
                rimeligÅInnvilge = false,
                begrunnelse = "Dummy begrunnelse",
            ),
        ),
    )
    private fun ResultatPeriode.tilValiderSærbidragBeregningPeriodeData() = ValiderSærbidragBeregningData(
        periode = periode,
        beløp = resultat.beløp,
        resultatkode = resultat.resultatkode,
    )

    private data class SærbidragBeregningAvvik(
        val særbidrag: EngangsbeløpDto,
        val periode: ÅrMånedsperiode,
        val beløpVedtak: BigDecimal?,
        val beløpNyBeregning: BigDecimal?,
        val beløpDiff: BigDecimal,
        val manglerVurderingAvRimeligÅInnvilge: Boolean,
        val resultatVedtak: ValiderSærbidragBeregningData,
        val resultatNyBeregning: ValiderSærbidragBeregningData,
        val harAvvik: Boolean,
    )

    internal fun validerBidragVedtak(vedtak: VedtakDto): ValiderVedtakResultat {
        val førsteStønadsendring = vedtak.stønadsendringListe.firstOrNull()
            ?: return ValiderVedtakResultat()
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

        val beregningsresultater = validerBidragBeregningService.finnBeregningsavvik(nyBeregningResultat)
        val harAvvik = beregningsresultater.any { it.harAvvik }
        val avvik = if (harAvvik) {
            beregningsresultater.filter { it.harAvvik }.map { resultat ->
                val barnIdent = nyBeregningResultat.søknadsbarnIdentPerReferanse[resultat.søknadsbarnReferanse]
                val stønadstypeForBarn = vedtak.grunnlagListe.hentPersonMedReferanse(resultat.søknadsbarnReferanse)?.personObjekt?.stønadstype
                val stønadsendring = vedtak.stønadsendringListe.firstOrNull {
                    it.kravhaver.verdi == barnIdent && (stønadstypeForBarn == null || it.type == stønadstypeForBarn)
                } ?: førsteStønadsendring
                ValiderBeregningAvvikData(
                    periode = resultat.periode,
                    saksnummer = stønadsendring.sak.verdi,
                    barnIdent = barnIdent,
                    erRevurderingsbarn = resultat.erRevurderingsbarn,
                    stønadstype = stønadsendring.type,
                    gjeldendeVedtak = ValiderBeregningResultatData(
                        løpendeBidragAndreBarn = resultat.løpendeBidragVedtak.map { it.tilLøpendeBidragAndreBarnData() },
                        sumBeregnetTotalbidrag = resultat.sumBeregnetTotalbidragVedtak,
                        bpEvne = resultat.bpEvneVedtak,
                        evnesprekk = resultat.evnesprekkVedtak,
                        beregnetBeløp = resultat.beløpVedtak,
                    ),
                    nyBeregning = ValiderBeregningResultatData(
                        løpendeBidragAndreBarn = resultat.løpendeBidragNyBeregning.map { it.tilLøpendeBidragAndreBarnData() },
                        sumBeregnetTotalbidrag = resultat.sumBeregnetTotalbidragNyBeregning,
                        bpEvne = resultat.bpEvneNyBeregning,
                        evnesprekk = resultat.evnesprekkNyBeregning,
                        beregnetBeløp = resultat.beløpNyBeregning,
                    ),
                    sumBeregnetTotalbidragDiff = resultat.sumBeregnetTotalbidragDiff,
                    beregnetBeløpDiff = resultat.beløpDiff,
                )
            }
                .sortedWith(compareBy({ it.saksnummer }, { it.barnIdent }, { it.periode.fom }))
        } else {
            emptyList()
        }

        return ValiderVedtakResultat(
            avvik = avvik,
        )
    }

    private fun ValiderBidragBeregningService.LøpendeBidragPeriodeResultat.tilLøpendeBidragAndreBarnData() = LøpendeBidragAndreBarnData(
        saksnummer = saksnummer,
        barnIdent = barnIdent,
        stønadstype = stønadstype,
        vedtaksid = vedtaksid,
        løpendeBidrag = løpendeBeløp,
        samværsklasse = samværsklasse,
        samværsfradrag = samværsfradrag,
        reduksjonUnderholdskostnad = reduksjonUnderholdskostnad,
        sum = beregnetTotalbidrag,
    )

    private fun hentLøpendeBidragFraSærbidrag(
        grunnlagListe: List<GrunnlagDto>,
        beregningsperiode: ÅrMånedsperiode,
    ): List<LøpendeBidragPeriodeInfo> = grunnlagListe
        .filter { it.type == Grunnlagstype.LØPENDE_BIDRAG }
        .flatMap { grunnlag ->
            grunnlag.innholdTilObjekt<LøpendeBidragGrunnlag>().løpendeBidragListe.map { løpendeBidrag ->
                val barnIdent = grunnlagListe.hentPersonMedReferanse(løpendeBidrag.gjelderBarn)?.personObjekt?.ident?.verdi
                LøpendeBidragPeriodeInfo(
                    grunnlagReferanse = grunnlag.referanse,
                    barnReferanse = løpendeBidrag.gjelderBarn,
                    periode = beregningsperiode,
                    saksnummer = løpendeBidrag.saksnummer.verdi,
                    stønadstype = løpendeBidrag.type,
                    barnIdent = barnIdent,
                    samværsklasse = løpendeBidrag.samværsklasse,
                    løpendeBeløp = løpendeBidrag.løpendeBeløp,
                    vedtaksid = løpendeBidrag.vedtaksid,
                )
            }
        }

    private fun finnSærbidragBeregningsperiode(vedtak: VedtakDto): ÅrMånedsperiode {
        val totalbidragPeriode = vedtak.grunnlagListe
            .firstOrNull { it.type == Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG }
            ?.let { runCatching { it.innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>() }.getOrNull() }
            ?.periode
        if (totalbidragPeriode != null) {
            return ÅrMånedsperiode(
                fom = totalbidragPeriode.fom,
                til = totalbidragPeriode.til ?: totalbidragPeriode.fom.plusMonths(1),
            )
        }

        val virkningstidspunkt = vedtak.grunnlagListe
            .filter { it.type == Grunnlagstype.VIRKNINGSTIDSPUNKT }
            .mapNotNull { runCatching { it.innholdTilObjekt<VirkningstidspunktGrunnlag>() }.getOrNull() }
            .minOfOrNull { YearMonth.from(it.virkningstidspunkt) }
            ?: YearMonth.from(vedtak.vedtakstidspunkt ?: vedtak.opprettetTidspunkt)

        return ÅrMånedsperiode(fom = virkningstidspunkt, til = virkningstidspunkt.plusMonths(1))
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

data class ValiderVedtakResultat(
    val avvik: List<ValiderBeregningAvvikData> = emptyList(),
)
