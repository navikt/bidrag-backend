package no.nav.bidrag.automatiskjobb.service

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.beregn.barnebidrag.BeregnBarnebidragApi
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.LøpendeBidragMedBeregning
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.finnPrivatAvtaleGrunnlag
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.tilBeregnGrunnlag
import no.nav.bidrag.beregn.barnebidrag.unleash.BarnebidragUnleashFeatures
import no.nav.bidrag.beregn.core.exception.IkkeFullBidragsevneOgOppfostringsbidragBeregningException
import no.nav.bidrag.beregn.core.exception.IkkeFullBidragsevneOgUfullstendigeGrunnlagBeregningException
import no.nav.bidrag.commons.service.sjablon.Samværsfradrag
import no.nav.bidrag.commons.service.sjablon.SjablonProvider
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.domene.util.avrundetMedToDesimaler
import no.nav.bidrag.domene.util.avrundetTilNærmesteTier
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BeregnetBarnebidragResultatV2
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BeregningGrunnlagV2
import no.nav.bidrag.transport.behandling.beregning.felles.BeregnGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningAndelAvBidragsevne
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragTilFordelingLøpendeBidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragsevne
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragspliktigesBeregnedeTotalbidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningEvne25ProsentAvInntekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningFatteVedtak
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningSamværsfradrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningSumBidragTilFordeling
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.InnholdMedReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.SjablonSamværsfradragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.SluttberegningBarnebidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.SluttberegningBarnebidragV2
import no.nav.bidrag.transport.behandling.felles.grunnlag.ValutakursGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.VirkningstidspunktGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.bidragsmottaker
import no.nav.bidrag.transport.behandling.felles.grunnlag.erPerson
import no.nav.bidrag.transport.behandling.felles.grunnlag.erRevurderingsbarn
import no.nav.bidrag.transport.behandling.felles.grunnlag.filtrerOgKonverterBasertPåEgenReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.finnGyldigeGrunnlagForBarn
import no.nav.bidrag.transport.behandling.felles.grunnlag.finnOgKonverterGrunnlagSomErReferertAv
import no.nav.bidrag.transport.behandling.felles.grunnlag.finnOgKonverterGrunnlagSomErReferertFraGrunnlagsreferanseListe
import no.nav.bidrag.transport.behandling.felles.grunnlag.hentPersonMedReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.personIdent
import no.nav.bidrag.transport.behandling.felles.grunnlag.personObjekt
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakDto
import no.nav.bidrag.transport.felles.toYearMonth
import no.nav.bidrag.transport.person.PersonStønad
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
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
            løpendeBidragNyBeregning = løpendeBidragNyBeregning,
            valutakursGrunnlagListe = grunnlagValutakursListe,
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
        val allePerioder = buildList {
            beregningResultat.sluttberegningPerBarnVedtak.values.flatten().mapTo(this) { it.periode }
            beregningResultat.sluttberegningPerBarnNyBeregning.values.flatten().mapTo(this) { it.periode }
            addAll(sumBidragPerioderVedtak)
            addAll(sumBidragPerioderNy)
            addAll(finnBpEvnePerioder(beregningResultat.vedtakGrunnlagListe))
            addAll(finnBpEvnePerioder(beregningResultat.nyGrunnlagListe))
            beregningResultat.løpendeBidragNyBeregning
                .flatMap { it.periodeListe }
                .mapTo(this) { it.periode }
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
            beregningResultat.søknadsbarnReferanser
                .filter { barnRef ->
                    val virkningstidspunkt = beregningResultat.sluttberegningPerBarnNyBeregning[barnRef]?.minOfOrNull { it.periode.fom } ?: return@filter true
                    virkningstidspunkt <= bruddperiode.fom
                }.map { barnRef ->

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
                    val løpendeNy = finnNyberegnetLøpendeBidragForPeriode(
                        løpendeBidragNyBeregning = beregningResultat.løpendeBidragNyBeregning,
                        valutakursGrunnlagListe = beregningResultat.valutakursGrunnlagListe,
                        grunnlagListe = beregningResultat.vedtakGrunnlagListe,
                        bruddperiode = bruddperiode,
                        erSærbidrag = false,
                    )

                    val løpendePar = parLøpendeBidrag(løpendeVedtak, løpendeNy)
                    val løpendeAvvik = løpendePar.any { (vedtak, ny) ->
                        vedtak == null || ny == null || !vedtak.harSammeResultatSom(ny)
                    }
                    val sumVedtak = summerLøpendeBidrag(løpendeVedtak)
                    val sumNyBeregning = summerLøpendeBidrag(løpendeNy)
                    val sumDiff = beløpsdiff(sumVedtak, sumNyBeregning)
                    val bpEvneVedtak = finnBpEvneForPeriode(
                        grunnlagListe = beregningResultat.vedtakGrunnlagListe,
                        søknadsbarnReferanse = barnRef,
                        bruddperiode = bruddperiode,
                    )
                    val bpEvneNyBeregning = finnBpEvneForPeriode(
                        grunnlagListe = beregningResultat.nyGrunnlagListe,
                        søknadsbarnReferanse = barnRef,
                        bruddperiode = bruddperiode,
                    )

                    Beregningsavvik(
                        periode = bruddperiode,
                        erRevurderingsbarn = beregningResultat.vedtakGrunnlagListe.hentPersonMedReferanse(barnRef)?.erRevurderingsbarn == true,
                        søknadsbarnReferanse = barnRef,
                        evnesprekkVedtak = evnesprekkVedtak,
                        evnesprekkNyBeregning = evnesprekkNyBeregning,
                        bpEvneVedtak = bpEvneVedtak,
                        bpEvneNyBeregning = bpEvneNyBeregning,
                        beløpVedtak = beløpVedtakSkalert,
                        beløpNyBeregning = beløpNyBeregningSkalert,
                        beløpDiff = beløpDiff,
                        løpendeBidragVedtak = løpendeVedtak,
                        løpendeBidragNyBeregning = løpendeNy,
                        sumBeregnetTotalbidragVedtak = sumVedtak,
                        sumBeregnetTotalbidragNyBeregning = sumNyBeregning,
                        sumBeregnetTotalbidragDiff = sumDiff,
                        harAvvik = harBeregningsavvik ||
                            løpendeAvvik ||
                            erBeløpUlik(sumVedtak, sumNyBeregning) ||
                            erBeløpUlik(bpEvneVedtak, bpEvneNyBeregning),
                    )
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

        return søknadsbarnOgRevurderingsbarn.mapNotNull { barnGrunnlag ->
            val barn = barnGrunnlag.personObjekt
            val bmReferanse = barn.bidragsmottaker ?: grunnlagsliste.bidragsmottaker?.referanse ?: return@mapNotNull null

            val gyldigeGrunnlag = grunnlagsliste.finnGyldigeGrunnlagForBarn(
                bmRef = bmReferanse,
                bpRef = bpReferanse,
                barnRef = barnGrunnlag.referanse,
            )

            val delberegningFatteVedtak = vedtak.grunnlagListe
                .filtrerOgKonverterBasertPåEgenReferanse<DelberegningFatteVedtak>(Grunnlagstype.DELBEREGNING_FATTE_VEDTAK)
                .find { it.gjelderBarnReferanse == barnGrunnlag.referanse }?.innhold

            val virkningstidspunkt = gyldigeGrunnlag
                .filtrerOgKonverterBasertPåEgenReferanse<VirkningstidspunktGrunnlag>(Grunnlagstype.VIRKNINGSTIDSPUNKT)
                .find { it.gjelderBarnReferanse == barnGrunnlag.referanse }?.innhold

            val stønadsendring = vedtak.stønadsendringListe.firstOrNull { it.kravhaver == barn.ident }
            val stønadstype = stønadsendring?.type ?: Stønadstype.BIDRAG

            val beregnFom = delberegningFatteVedtak?.periode?.fom ?: virkningstidspunkt?.virkningstidspunkt?.let { YearMonth.from(it) }
                ?: stønadsendring?.periodeListe?.minOfOrNull { it.periode.fom }
                ?: return@mapNotNull null

            val beregnTilDato = delberegningFatteVedtak?.periode?.til ?: virkningstidspunkt?.beregnTilDato ?: YearMonth.from(vedtakstidspunkt).plusMonths(1)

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
                    PeriodeBeløp(
                        periode = periodeDto.periode,
                        beløp = periodeDto.beløp,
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

    private fun finnBpEvneForPeriode(
        grunnlagListe: List<GrunnlagDto>,
        søknadsbarnReferanse: String,
        bruddperiode: ÅrMånedsperiode,
    ): BigDecimal? {
        val evne25Prosent = grunnlagListe
            .filtrerOgKonverterBasertPåEgenReferanse<DelberegningEvne25ProsentAvInntekt>(
                Grunnlagstype.DELBEREGNING_EVNE_25PROSENTAVINNTEKT,
            )
            .filter { it.gjelderBarnReferanse == null || it.gjelderBarnReferanse == søknadsbarnReferanse }

        val runde2AEvne = evne25Prosent
            .filter { it.referanse.endsWith(BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX) }
        val evne = (runde2AEvne.ifEmpty { evne25Prosent })
            .firstOrNull { snittHalvåpent(it.innhold.periode, bruddperiode) != null }
            ?.innhold
            ?.evneJustertFor25ProsentAvInntekt
        if (evne != null) return evne.setScale(2, RoundingMode.HALF_UP)

        return grunnlagListe
            .filtrerOgKonverterBasertPåEgenReferanse<DelberegningBidragsevne>(
                Grunnlagstype.DELBEREGNING_BIDRAGSEVNE,
            )
            .filter { it.gjelderBarnReferanse == null || it.gjelderBarnReferanse == søknadsbarnReferanse }
            .firstOrNull { snittHalvåpent(it.innhold.periode, bruddperiode) != null }
            ?.innhold
            ?.let { bidragsevne ->
                if (bidragsevne.sumInntekt25Prosent.compareTo(BigDecimal.ZERO) > 0) {
                    minOf(bidragsevne.beløp, bidragsevne.sumInntekt25Prosent)
                } else {
                    bidragsevne.beløp
                }
            }
            ?.setScale(2, RoundingMode.HALF_UP)
    }

    private fun finnBpEvnePerioder(grunnlagListe: List<GrunnlagDto>): List<ÅrMånedsperiode> {
        val andeler = grunnlagListe.filtrerOgKonverterBasertPåEgenReferanse<DelberegningAndelAvBidragsevne>(
            Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE,
        )
        val andeler2A = andeler.filter {
            it.referanse.endsWith(BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX)
        }
        val evne25Prosent = grunnlagListe.filtrerOgKonverterBasertPåEgenReferanse<DelberegningEvne25ProsentAvInntekt>(
            Grunnlagstype.DELBEREGNING_EVNE_25PROSENTAVINNTEKT,
        )
        val evne25Prosent2A = evne25Prosent.filter {
            it.referanse.endsWith(BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX)
        }
        val gjeldendeAndeler = andeler2A.ifEmpty { andeler }
        val gjeldendeEvne25Prosent = evne25Prosent2A.ifEmpty { evne25Prosent }

        return buildList {
            gjeldendeAndeler.mapTo(this) { it.innhold.periode }
            gjeldendeEvne25Prosent.mapTo(this) { it.innhold.periode }
            if (gjeldendeEvne25Prosent.isEmpty()) {
                grunnlagListe
                    .filtrerOgKonverterBasertPåEgenReferanse<DelberegningBidragsevne>(
                        Grunnlagstype.DELBEREGNING_BIDRAGSEVNE,
                    )
                    .mapTo(this) { it.innhold.periode }
            }
        }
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

        return bidragTilFordelingLøpendeBidrag.map { delberegning ->
            val løpendeBidrag = grunnlagListe
                .finnOgKonverterGrunnlagSomErReferertAv<LøpendeBidragPeriode>(
                    Grunnlagstype.LØPENDE_BIDRAG_PERIODE,
                    delberegning.grunnlag,
                )
                .firstOrNull()
                ?.innhold
                ?: throw IllegalStateException(
                    "Mangler løpende bidrag grunnlag referert av ${delberegning.referanse}",
                )
            val samværsfradrag = grunnlagListe
                .finnOgKonverterGrunnlagSomErReferertAv<DelberegningSamværsfradrag>(
                    Grunnlagstype.DELBEREGNING_SAMVÆRSFRADRAG,
                    delberegning.grunnlag,
                )
                .firstOrNull()
                ?.innhold
                ?.beløp
                ?: delberegning.innhold.samværsfradrag
            val valutakursTilNok = grunnlagListe.finnValutakursTilNok(
                delberegning.innhold.valutakode,
                delberegning.grunnlag.grunnlagsreferanseListe,
            )

            val barnIdent = personGrunnlagListe
                .hentPersonMedReferanse(delberegning.gjelderBarnReferanse)
                ?.personObjekt?.ident?.verdi

            LøpendeBidragPeriodeResultat(
                saksnummer = løpendeBidrag.saksnummer.verdi,
                barnIdent = barnIdent,
                stønadstype = løpendeBidrag.stønadstype,
                vedtaksid = løpendeBidrag.vedtaksid,
                løpendeBeløp = løpendeBidrag.løpendeBeløp.multiply(valutakursTilNok).setScale(2, RoundingMode.HALF_UP),
                samværsklasse = løpendeBidrag.samværsklasse,
                samværsfradrag = samværsfradrag
                    ?.multiply(valutakursTilNok)
                    ?.setScale(2, RoundingMode.HALF_UP),
                reduksjonUnderholdskostnad = delberegning.innhold.reduksjonUnderholdskostnad
                    .multiply(valutakursTilNok)
                    .setScale(2, RoundingMode.HALF_UP),
                beregnetTotalbidrag = delberegning.innhold.bidragTilFordelingNOK.setScale(2, RoundingMode.HALF_UP),
            )
        }
    }

    private fun finnNyberegnetLøpendeBidragForPeriode(
        løpendeBidragNyBeregning: List<LøpendeBidragMedBeregning>,
        valutakursGrunnlagListe: List<GrunnlagDto>,
        grunnlagListe: List<GrunnlagDto>,
        bruddperiode: ÅrMånedsperiode,
        erSærbidrag: Boolean = false,
    ): List<LøpendeBidragPeriodeResultat> {
        val sjablonSamværsfradragListe = hentSjablonSamværsfradrag(grunnlagListe)
        val fødselsdatoPerIdent = grunnlagListe
            .filter { it.erPerson() }
            .mapNotNull { grunnlag ->
                val person = grunnlag.personObjekt
                val ident = person.ident?.verdi ?: return@mapNotNull null
                val fødselsdato = person.fødselsdato ?: return@mapNotNull null
                ident to fødselsdato
            }
            .toMap()

        return løpendeBidragNyBeregning.flatMap { bidrag ->
            bidrag.periodeListe.mapNotNull { periode ->
                if (snittHalvåpent(periode.periode, bruddperiode) == null) return@mapNotNull null

                val valutakode = Valutakode.valueOf(periode.valutakode)
                val valutakursTilNok = valutakursGrunnlagListe.finnValutakursTilNok(
                    valutakode = valutakode,
                    periode = bruddperiode,
                )
                val beregning = periode.beregning.takeUnless {
                    !erSærbidrag && (
                        bidrag.type == Stønadstype.OPPFOSTRINGSBIDRAG ||
                            grunnlagListe.any { grunnlag ->
                                grunnlag.type == Grunnlagstype.LØPENDE_BIDRAG_PERIODE &&
                                    grunnlag.innholdTilObjekt<LøpendeBidragPeriode>().let {
                                        it.saksnummer == bidrag.sak && it.sakskategori == Sakskategori.UTLAND
                                    }
                            }
                        )
                }
                val reduksjonUnderholdskostnad = beregning?.let {
                    if (it.erVedtakKildeBBM) {
                        (it.beregnetBeløp.avrundetTilNærmesteTier - it.faktiskBeløp).coerceAtLeast(BigDecimal.ZERO)
                    } else {
                        (
                            (it.bruttoBidragEtterBarnetilleggBM ?: BigDecimal.ZERO) -
                                (it.bruttoBidragEtterBarnetilleggBP ?: BigDecimal.ZERO)
                            ).coerceAtLeast(BigDecimal.ZERO)
                    }
                } ?: BigDecimal.ZERO
                val samværsfradrag = finnSamværsfradragFraSjablon(
                    samværsklasse = beregning?.samværsklasse,
                    fødselsdatoBarn = fødselsdatoPerIdent[bidrag.kravhaver.verdi],
                    bruddperiode = bruddperiode,
                    sjablonSamværsfradragListe = sjablonSamværsfradragListe,
                )

                val løpendeBeløpNok = periode.løpendeBeløp.multiply(valutakursTilNok)
                    .avrundetMedToDesimaler
                val samværsfradragNok = samværsfradrag?.avrundetMedToDesimaler
                val reduksjonUnderholdskostnadNok = if (erSærbidrag) {
                    reduksjonUnderholdskostnad.avrundetMedToDesimaler
                } else {
                    reduksjonUnderholdskostnad.multiply(valutakursTilNok).avrundetMedToDesimaler
                }
                val inkluderReduksjonUnderholdskostnad =
                    erSærbidrag || BarnebidragUnleashFeatures.BIDRAG_REDUKSJON_UNDERHOLDSKOSTNAD.isEnabled
                val beregnetTotalbidrag = løpendeBeløpNok
                    .add(samværsfradragNok ?: BigDecimal.ZERO)
                    .let {
                        if (inkluderReduksjonUnderholdskostnad) {
                            it.add(reduksjonUnderholdskostnadNok)
                        } else {
                            it
                        }
                    }
                    .setScale(2, RoundingMode.HALF_UP)

                LøpendeBidragPeriodeResultat(
                    saksnummer = bidrag.sak.verdi,
                    barnIdent = bidrag.kravhaver.verdi,
                    stønadstype = bidrag.type,
                    vedtaksid = beregning?.vedtaksid ?: periode.periodeVedtaksid,
                    løpendeBeløp = løpendeBeløpNok,
                    samværsklasse = beregning?.samværsklasse,
                    samværsfradrag = samværsfradragNok,
                    reduksjonUnderholdskostnad = reduksjonUnderholdskostnadNok,
                    beregnetTotalbidrag = beregnetTotalbidrag,
                )
            }
        }
    }

    private fun hentSjablonSamværsfradrag(grunnlagListe: List<GrunnlagDto>): List<Samværsfradrag> {
        val fraProvider = SjablonProvider.hentSjablonSamværsfradrag()
        if (fraProvider.isNotEmpty()) return fraProvider

        return grunnlagListe
            .filter { it.type == Grunnlagstype.SJABLON_SAMVARSFRADRAG }
            .mapNotNull { grunnlag ->
                runCatching { grunnlag.innholdTilObjekt<SjablonSamværsfradragPeriode>() }.getOrNull()
            }
            .map { sjablon ->
                Samværsfradrag(
                    samvaersklasse = sjablon.samværsklasse,
                    alderTom = sjablon.alderTom,
                    datoFom = sjablon.periode.fom.atDay(1),
                    datoTom = sjablon.periode.til?.minusMonths(1)?.atEndOfMonth(),
                    belopFradrag = sjablon.beløpFradrag,
                )
            }
    }

    private fun finnSamværsfradragFraSjablon(
        samværsklasse: Samværsklasse?,
        fødselsdatoBarn: LocalDate?,
        bruddperiode: ÅrMånedsperiode,
        sjablonSamværsfradragListe: List<Samværsfradrag>,
    ): BigDecimal? {
        if (samværsklasse == null || fødselsdatoBarn == null || sjablonSamværsfradragListe.isEmpty()) return null
        val referanseDato = bruddperiode.fom.atDay(1)
        val justertFødselsdato = fødselsdatoBarn.withMonth(7).withDayOfMonth(1)
        val alderBarn = justertFødselsdato.until(referanseDato).years

        val gjeldendeForKlasse = sjablonSamværsfradragListe.filter { sjablon ->
            sjablon.samvaersklasse == samværsklasse.bisysKode &&
                (sjablon.datoFom == null || !sjablon.datoFom!!.isAfter(referanseDato)) &&
                (sjablon.datoTom == null || !sjablon.datoTom!!.isBefore(referanseDato))
        }
        if (gjeldendeForKlasse.isEmpty()) return BigDecimal.ZERO

        return gjeldendeForKlasse
            .filter { (it.alderTom ?: Int.MAX_VALUE) >= alderBarn }
            .minByOrNull { it.alderTom ?: Int.MAX_VALUE }
            ?.belopFradrag
            ?: BigDecimal.ZERO
    }

    private fun List<GrunnlagDto>.finnValutakursTilNok(
        valutakode: Valutakode,
        grunnlagsreferanseListe: List<String>,
    ): BigDecimal {
        if (valutakode == Valutakode.NOK) return BigDecimal.ONE
        return finnOgKonverterGrunnlagSomErReferertFraGrunnlagsreferanseListe<ValutakursGrunnlag>(
            Grunnlagstype.VALUTAKURS_GRUNNLAG,
            grunnlagsreferanseListe,
        )
            .asSequence()
            .flatMap { it.innhold.valutakursListe.asSequence() }
            .firstOrNull { it.valutakode1 == valutakode && it.valutakode2 == Valutakode.NOK }
            ?.valutakurs
            ?: throw IllegalStateException("Mangler valutakurs fra $valutakode til NOK")
    }

    private fun List<GrunnlagDto>.finnValutakursTilNok(
        valutakode: Valutakode,
        periode: ÅrMånedsperiode,
    ): BigDecimal {
        if (valutakode == Valutakode.NOK) return BigDecimal.ONE
        return filtrerOgKonverterBasertPåEgenReferanse<ValutakursGrunnlag>(Grunnlagstype.VALUTAKURS_GRUNNLAG)
            .asSequence()
            .filter { kurs ->
                val kursperiode = kurs.innhold.periode
                kursperiode == null || snittHalvåpent(kursperiode, periode) != null
            }
            .flatMap { it.innhold.valutakursListe.asSequence() }
            .firstOrNull { it.valutakode1 == valutakode && it.valutakode2 == Valutakode.NOK }
            ?.valutakurs
            ?: throw IllegalStateException("Mangler valutakurs fra $valutakode til NOK for periode ${periode.fom}-${periode.til}")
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
        nullOg0ErSame: Boolean = false,
    ): Boolean = when {
        a == null && b == null -> false
        nullOg0ErSame && a == null && b != null && b.compareTo(BigDecimal.ZERO) == 0 -> false
        nullOg0ErSame && a != null && b == null && a.compareTo(BigDecimal.ZERO) == 0 -> false
        a == null || b == null -> true
        else -> a.compareTo(b) != 0
    }

    private fun summerLøpendeBidrag(løpendeBidrag: List<LøpendeBidragPeriodeResultat>): BigDecimal? {
        val beløp = løpendeBidrag.mapNotNull { it.beregnetTotalbidrag }
        if (beløp.size != løpendeBidrag.size) return null
        return beløp.fold(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP)
    }

    private fun beløpsdiff(
        gammel: BigDecimal?,
        ny: BigDecimal?,
    ): BigDecimal? = if (gammel != null && ny != null) {
        (ny - gammel).setScale(2, RoundingMode.HALF_UP)
    } else {
        null
    }

    private fun LøpendeBidragPeriodeResultat.harSammeResultatSom(annen: LøpendeBidragPeriodeResultat): Boolean = saksnummer == annen.saksnummer &&
        !erBeløpUlik(løpendeBeløp, annen.løpendeBeløp) &&
        !erBeløpUlik(samværsfradrag, annen.samværsfradrag, true) &&
        !erBeløpUlik(beregnetTotalbidrag, annen.beregnetTotalbidrag)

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

    fun finnLøpendeBidragAvvikForSærbidrag(
        vedtak: VedtakDto,
        løpendeBidragNyBeregning: List<LøpendeBidragMedBeregning>,
        beregningsperiode: ÅrMånedsperiode,
    ): SærbidragLøpendeBidragAvvik {
        val valutakursGrunnlagListe = vedtak.grunnlagListe
            .filter { it.type == Grunnlagstype.VALUTAKURS_GRUNNLAG }
        val løpendeBidragGrunnlagListe = vedtak.grunnlagListe
            .filter { it.type == Grunnlagstype.LØPENDE_BIDRAG }
            .flatMap { it.innholdTilObjekt<LøpendeBidragGrunnlag>().løpendeBidragListe }
        val beregnetBidragPerBarnListe = vedtak.grunnlagListe
            .firstOrNull { it.type == Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG }
            ?.let { runCatching { it.innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>() }.getOrNull() }
            ?.beregnetBidragPerBarnListe
            ?: emptyList()

        val løpendeVedtak = løpendeBidragGrunnlagListe.map { løpendeBidrag ->
            val beregnetPerBarn = beregnetBidragPerBarnListe.firstOrNull {
                it.saksnummer == løpendeBidrag.saksnummer && it.gjelderBarn == løpendeBidrag.gjelderBarn
            }
            val valutakursTilNok = when {
                løpendeBidrag.valutakode == Valutakode.NOK -> BigDecimal.ONE

                beregnetPerBarn?.valutakursGrunnlagsreferanse != null -> valutakursGrunnlagListe.finnValutakursTilNok(
                    valutakode = løpendeBidrag.valutakode,
                    grunnlagsreferanseListe = listOf(beregnetPerBarn.valutakursGrunnlagsreferanse!!),
                )

                else -> valutakursGrunnlagListe.finnValutakursTilNok(
                    valutakode = løpendeBidrag.valutakode,
                    periode = beregningsperiode,
                )
            }
            val barnIdent = vedtak.grunnlagListe
                .hentPersonMedReferanse(løpendeBidrag.gjelderBarn)
                ?.personObjekt?.ident?.verdi

            LøpendeBidragPeriodeResultat(
                saksnummer = løpendeBidrag.saksnummer.verdi,
                barnIdent = barnIdent,
                stønadstype = løpendeBidrag.type,
                vedtaksid = løpendeBidrag.vedtaksid ?: beregnetPerBarn?.vedtaksid,
                løpendeBeløp = løpendeBidrag.løpendeBeløp.multiply(valutakursTilNok).setScale(2, RoundingMode.HALF_UP),
                samværsklasse = løpendeBidrag.samværsklasse,
                samværsfradrag = beregnetPerBarn?.samværsfradrag?.setScale(2, RoundingMode.HALF_UP),
                reduksjonUnderholdskostnad = (beregnetPerBarn?.reduksjonUnderholdskostnad ?: BigDecimal.ZERO)
                    .setScale(2, RoundingMode.HALF_UP),
                beregnetTotalbidrag = (beregnetPerBarn?.beregnetBidragNOK ?: beregnetPerBarn?.beregnetBidrag)
                    ?.setScale(2, RoundingMode.HALF_UP),
            )
        }

        val løpendeNy = finnNyberegnetLøpendeBidragForPeriode(
            løpendeBidragNyBeregning = løpendeBidragNyBeregning,
            valutakursGrunnlagListe = valutakursGrunnlagListe,
            grunnlagListe = vedtak.grunnlagListe,
            bruddperiode = beregningsperiode,
            erSærbidrag = true,
        )

        val harAvvik = parLøpendeBidrag(løpendeVedtak, løpendeNy).any { (gammel, ny) ->
            gammel == null || ny == null || !gammel.harSammeResultatSom(ny)
        }
        val sumVedtak = summerLøpendeBidrag(løpendeVedtak)
        val sumNy = summerLøpendeBidrag(løpendeNy)

        return SærbidragLøpendeBidragAvvik(
            periode = beregningsperiode,
            løpendeBidragVedtak = løpendeVedtak,
            løpendeBidragNyBeregning = løpendeNy,
            sumBeregnetTotalbidragVedtak = sumVedtak,
            sumBeregnetTotalbidragNyBeregning = sumNy,
            sumBeregnetTotalbidragDiff = beløpsdiff(sumVedtak, sumNy),
            harAvvik = harAvvik,
        )
    }

    data class SærbidragLøpendeBidragAvvik(
        val periode: ÅrMånedsperiode,
        val løpendeBidragVedtak: List<LøpendeBidragPeriodeResultat>,
        val løpendeBidragNyBeregning: List<LøpendeBidragPeriodeResultat>,
        val sumBeregnetTotalbidragVedtak: BigDecimal? = null,
        val sumBeregnetTotalbidragNyBeregning: BigDecimal? = null,
        val sumBeregnetTotalbidragDiff: BigDecimal? = null,
        val harAvvik: Boolean = false,
    )

    data class NyBeregningResultat(
        val beregningsperiode: ÅrMånedsperiode? = null,
        val søknadsbarnReferanser: List<String> = emptyList(),
        val søknadsbarnIdentPerReferanse: Map<String, String?> = emptyMap(),
        val vedtakGrunnlagListe: List<GrunnlagDto> = emptyList(),
        val nyGrunnlagListe: List<GrunnlagDto> = emptyList(),
        val løpendeBidragNyBeregning: List<LøpendeBidragMedBeregning> = emptyList(),
        val valutakursGrunnlagListe: List<GrunnlagDto> = emptyList(),
        val sluttberegningPerBarnVedtak: Map<String, List<PeriodeBeløp>> = emptyMap(),
        val sluttberegningPerBarnNyBeregning: Map<String, List<PeriodeBeløp>> = emptyMap(),
        val feilmelding: String? = null,
    )

    data class Beregningsavvik(
        val periode: ÅrMånedsperiode,
        val søknadsbarnReferanse: String,
        val erRevurderingsbarn: Boolean,
        val evnesprekkVedtak: Boolean,
        val evnesprekkNyBeregning: Boolean,
        val bpEvneVedtak: BigDecimal? = null,
        val bpEvneNyBeregning: BigDecimal? = null,
        val beløpVedtak: BigDecimal? = null,
        val beløpNyBeregning: BigDecimal? = null,
        val beløpDiff: BigDecimal? = null,
        val løpendeBidragVedtak: List<LøpendeBidragPeriodeResultat> = emptyList(),
        val løpendeBidragNyBeregning: List<LøpendeBidragPeriodeResultat> = emptyList(),
        val sumBeregnetTotalbidragVedtak: BigDecimal? = null,
        val sumBeregnetTotalbidragNyBeregning: BigDecimal? = null,
        val sumBeregnetTotalbidragDiff: BigDecimal? = null,
        val harAvvik: Boolean = false,
    )

    data class PeriodeBeløp(
        val periode: ÅrMånedsperiode,
        val beløp: BigDecimal?,
        val sluttberegningGrunnlag: GrunnlagDto? = null,
    )

    data class LøpendeBidragPeriodeResultat(
        val saksnummer: String,
        val barnIdent: String?,
        val stønadstype: Stønadstype,
        val vedtaksid: Int?,
        val løpendeBeløp: BigDecimal?,
        val samværsklasse: Samværsklasse?,
        val samværsfradrag: BigDecimal?,
        val reduksjonUnderholdskostnad: BigDecimal,
        val beregnetTotalbidrag: BigDecimal?,
    )
}
