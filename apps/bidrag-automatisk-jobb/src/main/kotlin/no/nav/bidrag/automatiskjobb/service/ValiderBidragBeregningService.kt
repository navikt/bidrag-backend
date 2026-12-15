package no.nav.bidrag.automatiskjobb.service

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningAvvikData
import no.nav.bidrag.beregn.barnebidrag.BeregnBarnebidragApi
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragMedBeregning
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.finnPrivatAvtaleGrunnlag
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.tilBeregnGrunnlag
import no.nav.bidrag.beregn.core.exception.IkkeFullBidragsevneOgOppfostringsbidragBeregningException
import no.nav.bidrag.beregn.core.exception.IkkeFullBidragsevneOgUfullstendigeGrunnlagBeregningException
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BeregnetBarnebidragResultatV2
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BeregningGrunnlagV2
import no.nav.bidrag.transport.behandling.beregning.felles.BeregnGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningAndelAvBidragsevne
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.SluttberegningBarnebidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.SluttberegningBarnebidragV2
import no.nav.bidrag.transport.behandling.felles.grunnlag.VirkningstidspunktGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.bidragsmottaker
import no.nav.bidrag.transport.behandling.felles.grunnlag.erPerson
import no.nav.bidrag.transport.behandling.felles.grunnlag.filtrerOgKonverterBasertPåEgenReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.finnGyldigeGrunnlagForBarn
import no.nav.bidrag.transport.behandling.felles.grunnlag.hentPersonMedReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.personIdent
import no.nav.bidrag.transport.behandling.felles.grunnlag.personObjekt
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakDto
import no.nav.bidrag.transport.person.PersonStønad
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDateTime
import java.time.YearMonth

private val log = KotlinLogging.logger {}

@Service
class ValiderBidragBeregningService(
    private val beregnBarnebidragApi: BeregnBarnebidragApi,
) {
    fun berikAvvikMedBeregning(
        vedtak: VedtakDto,
        nyeLøpendeBidrag: List<LøpendeBidragMedBeregning>,
        avvikListe: List<ValiderBeregningAvvikData>,
    ): List<ValiderBeregningAvvikData> {
        if (avvikListe.isEmpty()) return avvikListe

        return try {
            val vedtakstidspunkt = vedtak.vedtakstidspunkt ?: vedtak.opprettetTidspunkt

            val grunnlagsliste = vedtak.grunnlagListe.filterNot { it.erGrunnlagFraBeregning() }
            val bpGrunnlag = grunnlagsliste.firstOrNull { it.type == Grunnlagstype.PERSON_BIDRAGSPLIKTIG }
                ?: return avvikListe.medFeilmelding("Finner ikke bidragspliktig i vedtakets grunnlagsliste")

            val grunnlagSøknadsbarnListe = byggSøknadsbarnGrunnlag(
                vedtak = vedtak,
                grunnlagsliste = grunnlagsliste,
                bpReferanse = bpGrunnlag.referanse,
                vedtakstidspunkt = vedtakstidspunkt,
            )
            if (grunnlagSøknadsbarnListe.isEmpty()) {
                return avvikListe.medFeilmelding("Finner ingen søknadsbarn i vedtakets grunnlagsliste")
            }

            val beregningsperiode = ÅrMånedsperiode(
                fom = grunnlagSøknadsbarnListe.minOf { it.periode.fom },
                til = grunnlagSøknadsbarnListe.maxOf { it.periode.til!! },
            )

            val grunnlagLøpendeNy = byggLøpendeBidragBeregnGrunnlag(
                nyeLøpendeBidrag = nyeLøpendeBidrag,
                vedtakGrunnlagListe = vedtak.grunnlagListe,
                bpReferanse = bpGrunnlag.referanse,
                søknadsbarnListe = grunnlagSøknadsbarnListe,
                beregningsperiode = beregningsperiode,
            )

            val grunnlagPrivatAvtaleListe = finnPrivatAvtaleGrunnlag(
                grunnlagSøknadsbarnListe = grunnlagSøknadsbarnListe,
                grunnlagsliste = grunnlagsliste,
                totalBeregningsperiode = beregningsperiode,
            )
            val grunnlagValutakursListe = grunnlagsliste.filter { it.type == Grunnlagstype.VALUTAKURS_GRUNNLAG }

            val resultatNy = utførBeregning(
                beregningsperiode = beregningsperiode,
                grunnlagSøknadsbarnListe = grunnlagSøknadsbarnListe,
                grunnlagLøpendeBidragListe = grunnlagLøpendeNy,
                grunnlagPrivatAvtaleListe = grunnlagPrivatAvtaleListe,
                grunnlagValutakursListe = grunnlagValutakursListe,
            )

            val søknadsbarnReferanser = grunnlagSøknadsbarnListe.map { it.søknadsbarnReferanse }
            val sluttberegningPerBarnFør = hentSluttberegningPerBarn(vedtak, søknadsbarnReferanser)
            val sluttberegningPerBarnNy = resultatNy.associate { res ->
                res.søknadsbarnreferanse to res.beregnetBarnebidragResultat.beregnetBarnebidragPeriodeListe.map {
                    PeriodeBeløp(it.periode, it.resultat.beløp)
                }
            }

            val evnesprekkPerioderFør = finnEvnesprekkPerioderFraGrunnlag(vedtak.grunnlagListe, beregningsperiode)
            val evnesprekkPerioderNy = finnEvnesprekkPerioderFraGrunnlag(
                resultatNy.flatMap { it.beregnetBarnebidragResultat.grunnlagListe },
                beregningsperiode,
            )

            berikAvvik(
                avvikListe = avvikListe,
                beregningsperiode = beregningsperiode,
                søknadsbarnReferanser = søknadsbarnReferanser,
                sluttberegningPerBarnFør = sluttberegningPerBarnFør,
                sluttberegningPerBarnNy = sluttberegningPerBarnNy,
                evnesprekkPerioderFør = evnesprekkPerioderFør,
                evnesprekkPerioderNy = evnesprekkPerioderNy,
            )
        } catch (e: Exception) {
            log.warn(e) { "Kunne ikke reberegne vedtak ${vedtak.vedtaksid}: ${e.message}" }
            avvikListe.medFeilmelding((e.message ?: e::class.simpleName ?: "Ukjent beregningsfeil").take(1000))
        }
    }

    private fun List<ValiderBeregningAvvikData>.medFeilmelding(feilmelding: String): List<ValiderBeregningAvvikData> = map { it.copy(beregningFeilmelding = feilmelding) }

    private fun utførBeregning(
        beregningsperiode: ÅrMånedsperiode,
        grunnlagSøknadsbarnListe: List<BeregnGrunnlag>,
        grunnlagLøpendeBidragListe: List<BeregnGrunnlag>,
        grunnlagPrivatAvtaleListe: List<BeregnGrunnlag>,
        grunnlagValutakursListe: List<GrunnlagDto>,
    ): List<BeregnetBarnebidragResultatV2> = try {
        beregnBarnebidragApi.beregnV2(
            beregningsperiode = beregningsperiode,
            grunnlagSøknadsbarnListe = grunnlagSøknadsbarnListe,
            grunnlagLøpendeBidragListe = grunnlagLøpendeBidragListe,
            grunnlagPrivatAvtaleListe = grunnlagPrivatAvtaleListe,
            grunnlagValutakursListe = grunnlagValutakursListe,
        )
    } catch (e: IkkeFullBidragsevneOgUfullstendigeGrunnlagBeregningException) {
        e.data
    } catch (e: IkkeFullBidragsevneOgOppfostringsbidragBeregningException) {
        e.data
    }

    private fun byggSøknadsbarnGrunnlag(
        vedtak: VedtakDto,
        grunnlagsliste: List<GrunnlagDto>,
        bpReferanse: String,
        vedtakstidspunkt: LocalDateTime,
    ): List<BeregnGrunnlag> {
        val søknadsbarnOgRevurderingsbarn = grunnlagsliste.filter { it.type == Grunnlagstype.PERSON_SØKNADSBARN }
        val søknadsbarn = søknadsbarnOgRevurderingsbarn.filter { it.personObjekt.delAvOpprinneligBehandling }

        return søknadsbarn.mapNotNull { barnGrunnlag ->
            val barn = barnGrunnlag.personObjekt
            val bmReferanse = barn.bidragsmottaker ?: grunnlagsliste.bidragsmottaker?.referanse ?: return@mapNotNull null

            val gyldigeGrunnlag = grunnlagsliste.finnGyldigeGrunnlagForBarn(
                bmRef = bmReferanse,
                bpRef = bpReferanse,
                barnRef = barnGrunnlag.referanse,
            )

            val virkningstidspunkt = gyldigeGrunnlag
                .filtrerOgKonverterBasertPåEgenReferanse<VirkningstidspunktGrunnlag>(Grunnlagstype.VIRKNINGSTIDSPUNKT)
                .find { it.gjelderBarnReferanse == barnGrunnlag.referanse }?.innhold

            val stønadsendring = vedtak.stønadsendringListe.firstOrNull { it.kravhaver == barn.ident }
            val stønadstype = stønadsendring?.type ?: Stønadstype.BIDRAG

            val beregnFom = virkningstidspunkt?.virkningstidspunkt?.let { YearMonth.from(it) }
                ?: stønadsendring?.periodeListe?.minOfOrNull { it.periode.fom }
                ?: return@mapNotNull null

            val beregnTilDato = virkningstidspunkt?.beregnTilDato ?: YearMonth.from(vedtakstidspunkt).plusMonths(1)

            val opphørsdato = virkningstidspunkt?.opphørsdato?.let { YearMonth.from(it) }

            BeregnGrunnlag(
                periode = ÅrMånedsperiode(fom = beregnFom, til = beregnTilDato),
                opphørsdato = opphørsdato,
                stønadstype = stønadstype,
                søknadsbarnReferanse = barnGrunnlag.referanse,
                grunnlagListe = gyldigeGrunnlag,
            )
        }
    }

    private fun byggLøpendeBidragBeregnGrunnlag(
        nyeLøpendeBidrag: List<LøpendeBidragMedBeregning>,
        vedtakGrunnlagListe: List<GrunnlagDto>,
        bpReferanse: String,
        søknadsbarnListe: List<BeregnGrunnlag>,
        beregningsperiode: ÅrMånedsperiode,
    ): List<BeregnGrunnlag> {
        val filtrerteLøpendeBidrag = nyeLøpendeBidrag.mapNotNull { bidrag ->
            val perioder = bidrag.periodeListe.mapNotNull { periode ->
                val justert = snittHalvåpent(periode.periode, beregningsperiode) ?: return@mapNotNull null
                periode.copy(periode = justert)
            }
            if (perioder.isEmpty()) null else bidrag.copy(periodeListe = perioder)
        }
        if (filtrerteLøpendeBidrag.isEmpty()) return emptyList()

        val søknadsbarnPersonStønad = søknadsbarnListe.mapNotNull { sb ->
            val ident = vedtakGrunnlagListe.hentPersonMedReferanse(sb.søknadsbarnReferanse)?.personIdent ?: return@mapNotNull null
            PersonStønad(ident = ident, stønadstype = sb.stønadstype)
        }
        val fødselsdatoMap = vedtakGrunnlagListe
            .filter { it.erPerson() }
            .mapNotNull { g ->
                val person = g.personObjekt
                person.ident?.let { it to person.fødselsdato }
            }
            .toMap()
        val utlandssakerListe = vedtakGrunnlagListe
            .asSequence()
            .filter { it.type == Grunnlagstype.LØPENDE_BIDRAG_PERIODE }
            .map { it.innholdTilObjekt<LøpendeBidragPeriode>() }
            .filter { it.sakskategori == Sakskategori.UTLAND }
            .map { it.saksnummer.verdi }
            .distinct()
            .toList()
        val beregningBarn = søknadsbarnListe.map { sb ->
            BeregningGrunnlagV2(
                søknadsbarnreferanse = sb.søknadsbarnReferanse,
                periode = sb.periode,
                beregningsperiode = sb.periode,
                virkningstidspunkt = sb.periode.fom,
                opphørsdato = sb.opphørsdato,
                stønadstype = sb.stønadstype,
            )
        }

        return filtrerteLøpendeBidrag.tilBeregnGrunnlag(
            bpReferanse = bpReferanse,
            søknadsbarnListe = søknadsbarnPersonStønad,
            løpendeBarnFødselsdatoMap = fødselsdatoMap,
            grunnlagsliste = vedtakGrunnlagListe,
            beregningBarn = beregningBarn,
            utlandssakerListe = utlandssakerListe,
            hentFødselsdatoForPerson = { ident -> fødselsdatoMap[ident] },
        )
    }

    internal fun hentSluttberegningPerBarn(
        vedtak: VedtakDto,
        søknadsbarnReferanser: List<String>,
    ): Map<String, List<PeriodeBeløp>> {
        val sluttberegningerByRef = vedtak.grunnlagListe
            .filter { it.type == Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG }
            .associateBy { it.referanse }

        return søknadsbarnReferanser.associateWith { barnRef ->
            val barnObjekt = vedtak.grunnlagListe.hentPersonMedReferanse(barnRef)?.personObjekt
            val stønadsendring = barnObjekt?.let { barn ->
                vedtak.stønadsendringListe.firstOrNull {
                    it.kravhaver.verdi == barn.ident?.verdi && (barn.stønadstype == null || it.type == barn.stønadstype)
                }
            }

            if (stønadsendring != null && stønadsendring.periodeListe.isNotEmpty()) {
                stønadsendring.periodeListe.map { periodeDto ->
                    val sluttberegning = periodeDto.grunnlagReferanseListe.firstNotNullOfOrNull { sluttberegningerByRef[it] }
                    val beløp = sluttberegning?.hentSluttberegningBeløp() ?: periodeDto.beløp
                    PeriodeBeløp(periode = periodeDto.periode, beløp = beløp)
                }
            } else {
                vedtak.grunnlagListe
                    .filter { it.type == Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG && it.gjelderBarnReferanse == barnRef }
                    .mapNotNull { it.tilSluttberegningPeriodeBeløp() }
            }
        }
    }

    internal fun berikAvvik(
        avvikListe: List<ValiderBeregningAvvikData>,
        beregningsperiode: ÅrMånedsperiode,
        søknadsbarnReferanser: List<String>,
        sluttberegningPerBarnFør: Map<String, List<PeriodeBeløp>>,
        sluttberegningPerBarnNy: Map<String, List<PeriodeBeløp>>,
        evnesprekkPerioderFør: List<ÅrMånedsperiode>,
        evnesprekkPerioderNy: List<ÅrMånedsperiode>,
    ): List<ValiderBeregningAvvikData> = avvikListe.map { avvik ->
        val snitt = snittHalvåpent(avvik.periode, beregningsperiode) ?: return@map avvik

        val evnesprekkGammel = evnesprekkPerioderFør.any { snittHalvåpent(it, snitt) != null }
        val evnesprekkNy = evnesprekkPerioderNy.any { snittHalvåpent(it, snitt) != null }

        val grenser = sortedSetOf<YearMonth>()
        grenser.add(snitt.fom)
        snitt.til?.let { grenser.add(it) }

        val allePerioder = (sluttberegningPerBarnFør.values + sluttberegningPerBarnNy.values).flatten().map { it.periode }
        allePerioder.mapNotNull { snittHalvåpent(it, snitt) }.forEach { p ->
            grenser.add(p.fom)
            p.til?.let { grenser.add(it) }
        }

        val punkter = grenser.toList()
        val delperioder = (0 until punkter.size - 1).map { i ->
            val måned = punkter[i]
            var harEndring = false
            val gamleBeregningsbeløp = mutableListOf<BigDecimal>()
            val nyeBeregningsbeløp = mutableListOf<BigDecimal>()

            søknadsbarnReferanser.forEach { barnRef ->
                val gammel = finnBeløpForMåned(sluttberegningPerBarnFør[barnRef].orEmpty(), måned)
                val ny = finnBeløpForMåned(sluttberegningPerBarnNy[barnRef].orEmpty(), måned)
                if (erBeløpUlik(gammel, ny)) {
                    harEndring = true
                }
                gammel?.let { gamleBeregningsbeløp.add(it) }
                ny?.let { nyeBeregningsbeløp.add(it) }
            }

            DelperiodeBeløpSammenligning(
                harEndring = harEndring,
                sumGammel = gamleBeregningsbeløp.takeIf { it.isNotEmpty() }?.fold(BigDecimal.ZERO, BigDecimal::add),
                sumNy = nyeBeregningsbeløp.takeIf { it.isNotEmpty() }?.fold(BigDecimal.ZERO, BigDecimal::add),
            )
        }

        val relevantdelperiode = delperioder.firstOrNull { it.harEndring } ?: delperioder.firstOrNull()
        val beregnetBeløpGammel = relevantdelperiode?.sumGammel?.setScale(2, RoundingMode.HALF_UP)
        val beregnetBeløpNy = relevantdelperiode?.sumNy?.setScale(2, RoundingMode.HALF_UP)
        val beløpDiff = if (beregnetBeløpGammel != null && beregnetBeløpNy != null) {
            (beregnetBeløpNy - beregnetBeløpGammel).setScale(2, RoundingMode.HALF_UP)
        } else {
            null
        }

        avvik.copy(
            resultatVedtak = avvik.resultatVedtak.copy(
                evnesprekk = evnesprekkGammel,
                beregnetBeløp = beregnetBeløpGammel,
            ),
            resultatNyBeregning = avvik.resultatNyBeregning.copy(
                evnesprekk = evnesprekkNy,
                beregnetBeløp = beregnetBeløpNy,
            ),
            beregnetBeløpDiff = beløpDiff,
        )
    }

    internal fun finnEvnesprekkPerioderFraGrunnlag(
        grunnlagListe: List<GrunnlagDto>,
        beregningsperiode: ÅrMånedsperiode,
    ): List<ÅrMånedsperiode> = grunnlagListe
        .asSequence()
        .filter { it.type == Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE }
        .mapNotNull { runCatching { it.innholdTilObjekt<DelberegningAndelAvBidragsevne>() }.getOrNull() }
        .filter { !it.harBPFullEvne }
        .mapNotNull { snittHalvåpent(it.periode, beregningsperiode) }
        .distinct()
        .sortedBy { it.fom }
        .toList()

    private fun GrunnlagDto.hentSluttberegningBeløp(): BigDecimal? = runCatching { innholdTilObjekt<SluttberegningBarnebidragV2>() }.getOrNull()?.let { it.resultatBeløp ?: it.beregnetBeløp }
        ?: runCatching { innholdTilObjekt<SluttberegningBarnebidrag>() }.getOrNull()?.let { it.resultatBeløp ?: it.beregnetBeløp }

    private fun GrunnlagDto.tilSluttberegningPeriodeBeløp(): PeriodeBeløp? = runCatching { innholdTilObjekt<SluttberegningBarnebidragV2>() }.getOrNull()
        ?.let { PeriodeBeløp(it.periode, it.resultatBeløp ?: it.beregnetBeløp) }
        ?: runCatching { innholdTilObjekt<SluttberegningBarnebidrag>() }.getOrNull()
            ?.let { PeriodeBeløp(it.periode, it.resultatBeløp ?: it.beregnetBeløp) }

    private fun finnBeløpForMåned(
        perioder: List<PeriodeBeløp>,
        måned: YearMonth,
    ): BigDecimal? = perioder.firstOrNull { dekkerMåned(it.periode, måned) }?.beløp

    private fun dekkerMåned(
        periode: ÅrMånedsperiode,
        måned: YearMonth,
    ): Boolean = !måned.isBefore(periode.fom) && (periode.til == null || måned.isBefore(periode.til))

    private fun erBeløpUlik(
        a: BigDecimal?,
        b: BigDecimal?,
    ): Boolean = when {
        a == null && b == null -> false
        a == null || b == null -> true
        else -> a.compareTo(b) != 0
    }

    private fun GrunnlagDto.erGrunnlagFraBeregning(): Boolean = type.name.startsWith("DELBEREGNING_") ||
        type.name.startsWith("SLUTTBEREGNING_") ||
        type.name.startsWith("SJABLON_") ||
        type == Grunnlagstype.LØPENDE_BIDRAG_PERIODE ||
        type == Grunnlagstype.RESULTAT_FRA_VEDTAK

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

    data class PeriodeBeløp(
        val periode: ÅrMånedsperiode,
        val beløp: BigDecimal?,
    )

    private data class DelperiodeBeløpSammenligning(
        val harEndring: Boolean,
        val sumGammel: BigDecimal?,
        val sumNy: BigDecimal?,
    )
}
