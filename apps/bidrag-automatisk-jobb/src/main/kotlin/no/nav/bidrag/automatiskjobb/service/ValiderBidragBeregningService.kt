package no.nav.bidrag.automatiskjobb.service

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.beregn.barnebidrag.BeregnBarnebidragApi
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragMedBeregning
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.finnPrivatAvtaleGrunnlag
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.tilBeregnGrunnlag
import no.nav.bidrag.beregn.core.exception.IkkeFullBidragsevneOgOppfostringsbidragBeregningException
import no.nav.bidrag.beregn.core.exception.IkkeFullBidragsevneOgUfullstendigeGrunnlagBeregningException
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BeregnetBarnebidragResultatV2
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BeregningGrunnlagV2
import no.nav.bidrag.transport.behandling.beregning.felles.BeregnGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningAndelAvBidragsevne
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragTilFordelingLøpendeBidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningSumBidragTilFordeling
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.InnholdMedReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.SluttberegningBarnebidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.SluttberegningBarnebidragV2
import no.nav.bidrag.transport.behandling.felles.grunnlag.VirkningstidspunktGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.bidragsmottaker
import no.nav.bidrag.transport.behandling.felles.grunnlag.erPerson
import no.nav.bidrag.transport.behandling.felles.grunnlag.filtrerOgKonverterBasertPåEgenReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.finnGyldigeGrunnlagForBarn
import no.nav.bidrag.transport.behandling.felles.grunnlag.finnOgKonverterGrunnlagSomErReferertAv
import no.nav.bidrag.transport.behandling.felles.grunnlag.finnOgKonverterGrunnlagSomErReferertFraGrunnlagsreferanseListe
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
    fun beregnPåNytt(
        vedtak: VedtakDto,
        løpendeBidragNyBeregning: List<LøpendeBidragMedBeregning>,
    ): NyBeregningResultat = try {
        val vedtakstidspunkt = vedtak.vedtakstidspunkt ?: vedtak.opprettetTidspunkt

        val grunnlagsliste = vedtak.grunnlagListe.filterNot { it.erGrunnlagFraBeregning() }
        val bpGrunnlag = grunnlagsliste.firstOrNull { it.type == Grunnlagstype.PERSON_BIDRAGSPLIKTIG }
            ?: return NyBeregningResultat(feilmelding = "Finner ikke bidragspliktig i vedtakets grunnlagsliste")

        val grunnlagSøknadsbarnListe = byggSøknadsbarnGrunnlag(
            vedtak = vedtak,
            grunnlagsliste = grunnlagsliste,
            bpReferanse = bpGrunnlag.referanse,
            vedtakstidspunkt = vedtakstidspunkt,
        )
        if (grunnlagSøknadsbarnListe.isEmpty()) {
            return NyBeregningResultat(feilmelding = "Finner ingen søknadsbarn i vedtakets grunnlagsliste")
        }

        val beregningsperiode = ÅrMånedsperiode(
            fom = grunnlagSøknadsbarnListe.minOf { it.periode.fom },
            til = grunnlagSøknadsbarnListe.maxOf { it.periode.til!! },
        )

        val grunnlagLøpendeNyBeregning = byggLøpendeBidragBeregnGrunnlag(
            løpendeBidragNyBeregning = løpendeBidragNyBeregning,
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

        val resultatNyBeregning = utførBeregning(
            beregningsperiode = beregningsperiode,
            grunnlagSøknadsbarnListe = grunnlagSøknadsbarnListe,
            grunnlagLøpendeBidragListe = grunnlagLøpendeNyBeregning,
            grunnlagPrivatAvtaleListe = grunnlagPrivatAvtaleListe,
            grunnlagValutakursListe = grunnlagValutakursListe,
        )

        val nyGrunnlagListe = resultatNyBeregning
            .flatMap { it.beregnetBarnebidragResultat.grunnlagListe }
            .distinctBy { it.referanse }
        val nySluttberegningerByRef = nyGrunnlagListe
            .filter { it.type == Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG }
            .associateBy { it.referanse }

        val søknadsbarnReferanser = grunnlagSøknadsbarnListe.map { it.søknadsbarnReferanse }
        val søknadsbarnIdentPerReferanse = søknadsbarnReferanser.associateWith { barnRef ->
            vedtak.grunnlagListe.hentPersonMedReferanse(barnRef)?.personIdent
        }
        val sluttberegningPerBarnVedtak = hentSluttberegningPerBarn(vedtak, søknadsbarnReferanser)
        val sluttberegningPerBarnNyBeregning = resultatNyBeregning.associate { res ->
            res.søknadsbarnreferanse to res.beregnetBarnebidragResultat.beregnetBarnebidragPeriodeListe.map { periode ->
                val sluttberegning = periode.grunnlagsreferanseListe
                    .firstNotNullOfOrNull { nySluttberegningerByRef[it] }
                PeriodeBeløp(
                    periode = periode.periode,
                    beløp = periode.resultat.beløp,
                    sluttberegningGrunnlag = sluttberegning,
                )
            }
        }

        NyBeregningResultat(
            beregningsperiode = beregningsperiode,
            søknadsbarnReferanser = søknadsbarnReferanser,
            søknadsbarnIdentPerReferanse = søknadsbarnIdentPerReferanse,
            vedtakGrunnlagListe = vedtak.grunnlagListe,
            nyGrunnlagListe = nyGrunnlagListe,
            sluttberegningPerBarnVedtak = sluttberegningPerBarnVedtak,
            sluttberegningPerBarnNyBeregning = sluttberegningPerBarnNyBeregning,
        )
    } catch (e: Exception) {
        log.warn(e) { "Kunne ikke reberegne vedtak ${vedtak.vedtaksid}: ${e.message}" }
        NyBeregningResultat(feilmelding = (e.message ?: e::class.simpleName ?: "Ukjent beregningsfeil").take(1000))
    }

    fun finnBeregningsavvik(beregningResultat: NyBeregningResultat): List<Beregningsavvik> {
        val beregningsperiode = beregningResultat.beregningsperiode ?: return emptyList()
        if (beregningResultat.feilmelding != null) return emptyList()

        val sumBidragPerioderVedtak = finnSumBidragTilFordelingPerioder(beregningResultat.vedtakGrunnlagListe)
        val sumBidragPerioderNy = finnSumBidragTilFordelingPerioder(beregningResultat.nyGrunnlagListe)
        val personOppslagNy = beregningResultat.nyGrunnlagListe + beregningResultat.vedtakGrunnlagListe

        val allePerioder = buildList {
            beregningResultat.sluttberegningPerBarnVedtak.values.flatten().mapTo(this) { it.periode }
            beregningResultat.sluttberegningPerBarnNyBeregning.values.flatten().mapTo(this) { it.periode }
            addAll(sumBidragPerioderVedtak)
            addAll(sumBidragPerioderNy)
        }.mapNotNull { snittHalvåpent(it, beregningsperiode) }

        val bruddpunkter = buildList<YearMonth?> {
            add(beregningsperiode.fom)
            beregningsperiode.til?.let(::add)
            allePerioder.forEach { periode ->
                add(periode.fom)
                periode.til?.let(::add)
            }
        }
            .distinct()
            .sortedWith(compareBy<YearMonth?> { it == null }.thenBy { it })

        val bruddPerioder = buildList {
            bruddpunkter.zipWithNext().forEach { (fom, til) ->
                add(ÅrMånedsperiode(fom!!, til))
            }
            if (beregningsperiode.til == null && bruddpunkter.lastOrNull() != null) {
                add(ÅrMånedsperiode(bruddpunkter.last()!!, null))
            }
        }

        return bruddPerioder.flatMap { bruddperiode ->
            beregningResultat.søknadsbarnReferanser.flatMap { barnRef ->
                val sluttberegningVedtak = finnSluttberegningForPeriode(
                    beregningResultat.sluttberegningPerBarnVedtak[barnRef].orEmpty(),
                    bruddperiode,
                )
                val sluttberegningNy = finnSluttberegningForPeriode(
                    beregningResultat.sluttberegningPerBarnNyBeregning[barnRef].orEmpty(),
                    bruddperiode,
                )

                val evnesprekkVedtak = finnEvnesprekkForPeriode(
                    grunnlagListe = beregningResultat.vedtakGrunnlagListe,
                    sluttberegning = sluttberegningVedtak?.sluttberegningGrunnlag,
                    søknadsbarnReferanse = barnRef,
                    bruddperiode = bruddperiode,
                )
                val evnesprekkNyBeregning = finnEvnesprekkForPeriode(
                    grunnlagListe = beregningResultat.nyGrunnlagListe,
                    sluttberegning = sluttberegningNy?.sluttberegningGrunnlag,
                    søknadsbarnReferanse = barnRef,
                    bruddperiode = bruddperiode,
                )

                val beløpVedtak = sluttberegningVedtak?.beløp
                val beløpNyBeregning = sluttberegningNy?.beløp
                val harBeregningsavvik = (evnesprekkVedtak != evnesprekkNyBeregning) || erBeløpUlik(beløpVedtak, beløpNyBeregning)

                val beløpVedtakSkalert = beløpVedtak?.setScale(2, RoundingMode.HALF_UP)
                val beløpNyBeregningSkalert = beløpNyBeregning?.setScale(2, RoundingMode.HALF_UP)
                val beløpDiff = if (beløpVedtakSkalert != null && beløpNyBeregningSkalert != null) {
                    (beløpNyBeregningSkalert - beløpVedtakSkalert).setScale(2, RoundingMode.HALF_UP)
                } else {
                    null
                }

                val løpendeVedtak = finnLøpendeBidragForPeriode(
                    grunnlagListe = beregningResultat.vedtakGrunnlagListe,
                    personGrunnlagListe = beregningResultat.vedtakGrunnlagListe,
                    sluttberegning = sluttberegningVedtak?.sluttberegningGrunnlag,
                    bruddperiode = bruddperiode,
                )
                val løpendeNy = finnLøpendeBidragForPeriode(
                    grunnlagListe = beregningResultat.nyGrunnlagListe,
                    personGrunnlagListe = personOppslagNy,
                    sluttberegning = sluttberegningNy?.sluttberegningGrunnlag,
                    bruddperiode = bruddperiode,
                )

                val løpendePar = parLøpendeBidrag(løpendeVedtak, løpendeNy)

                if (løpendePar.isEmpty()) {
                    if (!harBeregningsavvik) {
                        emptyList()
                    } else {
                        listOf(
                            Beregningsavvik(
                                periode = bruddperiode,
                                søknadsbarnReferanse = barnRef,
                                evnesprekkVedtak = evnesprekkVedtak,
                                evnesprekkNyBeregning = evnesprekkNyBeregning,
                                beløpVedtak = beløpVedtakSkalert,
                                beløpNyBeregning = beløpNyBeregningSkalert,
                                beløpDiff = beløpDiff,
                            ),
                        )
                    }
                } else {
                    løpendePar.mapNotNull { (gammel, ny) ->
                        val samværsklasseVedtak = gammel?.samværsklasse
                        val samværsklasseNyBeregning = ny?.samværsklasse
                        val totalbidragVedtak = gammel?.beregnetTotalbidrag
                        val totalbidragNyBeregning = ny?.beregnetTotalbidrag
                        val totalbidragDiff = if (totalbidragVedtak != null && totalbidragNyBeregning != null) {
                            (totalbidragNyBeregning - totalbidragVedtak).setScale(2, RoundingMode.HALF_UP)
                        } else {
                            null
                        }
                        val harLøpendeAvvik = (samværsklasseVedtak != samværsklasseNyBeregning) ||
                            erBeløpUlik(totalbidragVedtak, totalbidragNyBeregning)

                        if (!harBeregningsavvik && !harLøpendeAvvik) return@mapNotNull null

                        Beregningsavvik(
                            periode = bruddperiode,
                            søknadsbarnReferanse = barnRef,
                            evnesprekkVedtak = evnesprekkVedtak,
                            evnesprekkNyBeregning = evnesprekkNyBeregning,
                            beløpVedtak = beløpVedtakSkalert,
                            beløpNyBeregning = beløpNyBeregningSkalert,
                            beløpDiff = beløpDiff,
                            vedtaksidLøpendeBidrag = ny?.vedtaksid ?: gammel?.vedtaksid,
                            løpendeBidrag = ny?.løpendeBeløp ?: gammel?.løpendeBeløp,
                            samværsklasseVedtak = samværsklasseVedtak,
                            samværsklasseNyBeregning = samværsklasseNyBeregning,
                            beregnetTotalbidragVedtak = totalbidragVedtak,
                            beregnetTotalbidragNyBeregning = totalbidragNyBeregning,
                            beregnetTotalbidragDiff = totalbidragDiff,
                        )
                    }
                }
            }
        }
    }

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
        løpendeBidragNyBeregning: List<LøpendeBidragMedBeregning>,
        vedtakGrunnlagListe: List<GrunnlagDto>,
        bpReferanse: String,
        søknadsbarnListe: List<BeregnGrunnlag>,
        beregningsperiode: ÅrMånedsperiode,
    ): List<BeregnGrunnlag> {
        val filtrerteLøpendeBidrag = løpendeBidragNyBeregning.mapNotNull { bidrag ->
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
                    PeriodeBeløp(
                        periode = periodeDto.periode,
                        beløp = beløp,
                        sluttberegningGrunnlag = sluttberegning,
                    )
                }
            } else {
                vedtak.grunnlagListe
                    .filter { it.type == Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG && it.gjelderBarnReferanse == barnRef }
                    .mapNotNull { it.tilSluttberegningPeriodeBeløp() }
            }
        }
    }

    private fun finnEvnesprekkForPeriode(
        grunnlagListe: List<GrunnlagDto>,
        sluttberegning: GrunnlagDto?,
        søknadsbarnReferanse: String,
        bruddperiode: ÅrMånedsperiode,
    ): Boolean {
        val andeler = grunnlagListe
            .filtrerOgKonverterBasertPåEgenReferanse<DelberegningAndelAvBidragsevne>(
                Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE,
            )
            .filter { it.gjelderBarnReferanse == null || it.gjelderBarnReferanse == søknadsbarnReferanse }

        val andeler2A = andeler.filter {
            it.referanse.endsWith(BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX)
        }
        if (andeler2A.isNotEmpty()) {
            return andeler2A
                .firstOrNull { snittHalvåpent(it.innhold.periode, bruddperiode) != null }
                ?.let { !it.innhold.harBPFullEvne }
                ?: false
        }

        val referertAndel = sluttberegning?.let {
            grunnlagListe
                .finnOgKonverterGrunnlagSomErReferertFraGrunnlagsreferanseListe<DelberegningAndelAvBidragsevne>(
                    Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE,
                    it.grunnlagsreferanseListe,
                )
                .firstOrNull { andel -> snittHalvåpent(andel.innhold.periode, bruddperiode) != null }
        }
        if (referertAndel != null) {
            return !referertAndel.innhold.harBPFullEvne
        }

        return andeler
            .filterNot { it.referanse.endsWith(BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX) }
            .firstOrNull { snittHalvåpent(it.innhold.periode, bruddperiode) != null }
            ?.let { !it.innhold.harBPFullEvne }
            ?: false
    }

    private fun finnSumBidragTilFordelingPerioder(grunnlagListe: List<GrunnlagDto>): List<ÅrMånedsperiode> {
        val alle = grunnlagListe
            .filtrerOgKonverterBasertPåEgenReferanse<DelberegningSumBidragTilFordeling>(
                Grunnlagstype.DELBEREGNING_SUM_BIDRAG_TIL_FORDELING,
            )
        val runde2A = alle.filter {
            it.referanse.endsWith(BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX)
        }
        if (runde2A.isNotEmpty()) {
            return runde2A.map { it.innhold.periode }
        }
        return alle
            .filterNot { it.referanse.endsWith(BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX) }
            .map { it.innhold.periode }
    }

    private fun finnSumBidragTilFordelingForPeriode(
        grunnlagListe: List<GrunnlagDto>,
        sluttberegning: GrunnlagDto?,
        bruddperiode: ÅrMånedsperiode,
    ): InnholdMedReferanse<DelberegningSumBidragTilFordeling>? {
        val refererteSumBidrag = sluttberegning?.let {
            grunnlagListe.finnOgKonverterGrunnlagSomErReferertFraGrunnlagsreferanseListe<DelberegningSumBidragTilFordeling>(
                Grunnlagstype.DELBEREGNING_SUM_BIDRAG_TIL_FORDELING,
                it.grunnlagsreferanseListe,
            )
        }.orEmpty()

        val alleSumBidrag = grunnlagListe.filtrerOgKonverterBasertPåEgenReferanse<DelberegningSumBidragTilFordeling>(
            Grunnlagstype.DELBEREGNING_SUM_BIDRAG_TIL_FORDELING,
        )

        refererteSumBidrag
            .filter { it.referanse.endsWith(BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX) }
            .finnFørsteSomOverlapperHalvåpent(bruddperiode)
            ?.let { return it }

        alleSumBidrag
            .filter { it.referanse.endsWith(BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX) }
            .finnFørsteSomOverlapperHalvåpent(bruddperiode)
            ?.let { return it }

        return refererteSumBidrag
            .filterNot { it.referanse.endsWith(BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX) }
            .finnFørsteSomOverlapperHalvåpent(bruddperiode)
            ?: alleSumBidrag
                .filterNot { it.referanse.endsWith(BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX) }
                .finnFørsteSomOverlapperHalvåpent(bruddperiode)
    }

    private fun finnLøpendeBidragForPeriode(
        grunnlagListe: List<GrunnlagDto>,
        personGrunnlagListe: List<GrunnlagDto>,
        sluttberegning: GrunnlagDto?,
        bruddperiode: ÅrMånedsperiode,
    ): List<LøpendeBidragPeriodeResultat> {
        val sumBidrag = finnSumBidragTilFordelingForPeriode(
            grunnlagListe = grunnlagListe,
            sluttberegning = sluttberegning,
            bruddperiode = bruddperiode,
        ) ?: return emptyList()

        val bidragTilFordelingLøpendeBidrag = grunnlagListe
            .finnOgKonverterGrunnlagSomErReferertAv<DelberegningBidragTilFordelingLøpendeBidrag>(
                Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG,
                sumBidrag.grunnlag,
            )

        return bidragTilFordelingLøpendeBidrag.mapNotNull { delberegning ->
            val løpendeBidrag = grunnlagListe
                .finnOgKonverterGrunnlagSomErReferertAv<LøpendeBidragPeriode>(
                    Grunnlagstype.LØPENDE_BIDRAG_PERIODE,
                    delberegning.grunnlag,
                )
                .firstOrNull()?.innhold ?: return@mapNotNull null

            val barnIdent = personGrunnlagListe
                .hentPersonMedReferanse(delberegning.gjelderBarnReferanse)
                ?.personObjekt?.ident?.verdi

            LøpendeBidragPeriodeResultat(
                saksnummer = løpendeBidrag.saksnummer.verdi,
                barnIdent = barnIdent,
                stønadstype = løpendeBidrag.stønadstype,
                vedtaksid = løpendeBidrag.vedtaksid,
                løpendeBeløp = løpendeBidrag.løpendeBeløp,
                samværsklasse = løpendeBidrag.samværsklasse,
                beregnetTotalbidrag = delberegning.innhold.bidragTilFordelingNOK.setScale(2, RoundingMode.HALF_UP),
            )
        }
    }

    private fun parLøpendeBidrag(
        vedtakListe: List<LøpendeBidragPeriodeResultat>,
        nyListe: List<LøpendeBidragPeriodeResultat>,
    ): List<Pair<LøpendeBidragPeriodeResultat?, LøpendeBidragPeriodeResultat?>> {
        val gjenværendeNy = nyListe.toMutableList()
        val par = mutableListOf<Pair<LøpendeBidragPeriodeResultat?, LøpendeBidragPeriodeResultat?>>()

        vedtakListe.forEach { gammel ->
            val matchIdx = gjenværendeNy.indexOfFirst { ny ->
                ny.saksnummer == gammel.saksnummer &&
                    ny.stønadstype == gammel.stønadstype &&
                    (gammel.barnIdent == null || ny.barnIdent == null || ny.barnIdent == gammel.barnIdent)
            }
            val ny = if (matchIdx >= 0) gjenværendeNy.removeAt(matchIdx) else null
            par.add(gammel to ny)
        }
        gjenværendeNy.forEach { ny ->
            par.add(null to ny)
        }
        return par
    }

    private fun List<InnholdMedReferanse<DelberegningSumBidragTilFordeling>>.finnFørsteSomOverlapperHalvåpent(
        periode: ÅrMånedsperiode,
    ): InnholdMedReferanse<DelberegningSumBidragTilFordeling>? = sortedByDescending { it.innhold.periode }
        .firstOrNull { snittHalvåpent(it.innhold.periode, periode) != null }

    private fun GrunnlagDto.hentSluttberegningBeløp(): BigDecimal? = runCatching { innholdTilObjekt<SluttberegningBarnebidragV2>() }.getOrNull()?.let { it.resultatBeløp ?: it.beregnetBeløp }
        ?: runCatching { innholdTilObjekt<SluttberegningBarnebidrag>() }.getOrNull()?.let { it.resultatBeløp ?: it.beregnetBeløp }

    private fun GrunnlagDto.tilSluttberegningPeriodeBeløp(): PeriodeBeløp? = runCatching { innholdTilObjekt<SluttberegningBarnebidragV2>() }.getOrNull()
        ?.let { PeriodeBeløp(it.periode, it.resultatBeløp ?: it.beregnetBeløp, this) }
        ?: runCatching { innholdTilObjekt<SluttberegningBarnebidrag>() }.getOrNull()
            ?.let { PeriodeBeløp(it.periode, it.resultatBeløp ?: it.beregnetBeløp, this) }

    private fun finnSluttberegningForPeriode(
        perioder: List<PeriodeBeløp>,
        delperiode: ÅrMånedsperiode,
    ): PeriodeBeløp? = perioder.firstOrNull { snittHalvåpent(it.periode, delperiode) != null }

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

    data class NyBeregningResultat(
        val beregningsperiode: ÅrMånedsperiode? = null,
        val søknadsbarnReferanser: List<String> = emptyList(),
        val søknadsbarnIdentPerReferanse: Map<String, String?> = emptyMap(),
        val vedtakGrunnlagListe: List<GrunnlagDto> = emptyList(),
        val nyGrunnlagListe: List<GrunnlagDto> = emptyList(),
        val sluttberegningPerBarnVedtak: Map<String, List<PeriodeBeløp>> = emptyMap(),
        val sluttberegningPerBarnNyBeregning: Map<String, List<PeriodeBeløp>> = emptyMap(),
        val feilmelding: String? = null,
    )

    data class Beregningsavvik(
        val periode: ÅrMånedsperiode,
        val søknadsbarnReferanse: String,
        val evnesprekkVedtak: Boolean,
        val evnesprekkNyBeregning: Boolean,
        val beløpVedtak: BigDecimal? = null,
        val beløpNyBeregning: BigDecimal? = null,
        val beløpDiff: BigDecimal? = null,
        val vedtaksidLøpendeBidrag: Int? = null,
        val løpendeBidrag: BigDecimal? = null,
        val samværsklasseVedtak: Samværsklasse? = null,
        val samværsklasseNyBeregning: Samværsklasse? = null,
        val beregnetTotalbidragVedtak: BigDecimal? = null,
        val beregnetTotalbidragNyBeregning: BigDecimal? = null,
        val beregnetTotalbidragDiff: BigDecimal? = null,
    )

    data class PeriodeBeløp(
        val periode: ÅrMånedsperiode,
        val beløp: BigDecimal?,
        val sluttberegningGrunnlag: GrunnlagDto? = null,
    )

    private data class LøpendeBidragPeriodeResultat(
        val saksnummer: String,
        val barnIdent: String?,
        val stønadstype: Stønadstype,
        val vedtaksid: Int?,
        val løpendeBeløp: BigDecimal?,
        val samværsklasse: Samværsklasse?,
        val beregnetTotalbidrag: BigDecimal?,
    )
}
