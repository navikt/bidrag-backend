package no.nav.bidrag.beregn.barnebidrag.bo

import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.domene.util.avrundetMedNullDesimaler
import no.nav.bidrag.domene.util.avrundetMedTiDesimaler
import no.nav.bidrag.domene.util.avrundetMedToDesimaler
import no.nav.bidrag.transport.behandling.felles.grunnlag.BostatusPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningAndelAvBidragsevne
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragJustertForBPBarnetillegg
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragTilFordeling
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragTilFordelingLøpendeBidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragTilFordelingPrivatAvtale
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragsevne
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragspliktigesAndel
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragspliktigesAndelDeltBosted
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningEvne25ProsentAvInntekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningIndeksreguleringPrivatAvtale
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningNettoBarnetillegg
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningSamværsfradrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningSumBidragTilFordeling
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.Grunnlagsreferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.ValutaPar
import no.nav.bidrag.transport.behandling.felles.grunnlag.VarsletHjemmelGrunnlag
import java.math.BigDecimal
import java.util.Collections.emptyList

data class EndeligBidragPeriodeGrunnlag(
    val beregningsperiode: ÅrMånedsperiode,
    val bidragsevneDelberegningPeriodeGrunnlagListe: List<BidragsevneDelberegningPeriodeGrunnlag>,
    val underholdskostnadDelberegningPeriodeGrunnlagListe: List<UnderholdskostnadDelberegningPeriodeGrunnlag>,
    val bpAndelUnderholdskostnadDelberegningPeriodeGrunnlagListe: List<BpAndelUnderholdskostnadDelberegningPeriodeGrunnlag>,
    val samværsfradragDelberegningPeriodeGrunnlagListe: List<SamværsfradragDelberegningPeriodeGrunnlag>,
    val samværsklassePeriodeGrunnlagListe: List<SamværsklassePeriodeGrunnlag>,
    val bostatusPeriodeGrunnlagListe: List<BostatusPeriodeGrunnlag>,
    val nettoBarnetilleggBPDelberegningPeriodeGrunnlagListe: List<NettoBarnetilleggDelberegningPeriodeGrunnlag>,
    val nettoBarnetilleggBMDelberegningPeriodeGrunnlagListe: List<NettoBarnetilleggDelberegningPeriodeGrunnlag>,
    val beløpshistorikkForskuddPeriodeGrunnlag: BeløpshistorikkPeriodeGrunnlag?,
    val beløpshistorikkBidragPeriodeGrunnlag: BeløpshistorikkPeriodeGrunnlag?,
    val begrensetRevurderingPeriodeGrunnlag: BegrensetRevurderingPeriodeGrunnlag?,
)

data class BidragsevneDelberegningPeriodeGrunnlag(val referanse: String, val bidragsevnePeriode: DelberegningBidragsevne)

data class BpAndelUnderholdskostnadDelberegningPeriodeGrunnlag(
    val referanse: String,
    val bpAndelUnderholdskostnadPeriode: DelberegningBidragspliktigesAndel,
)

data class SamværsfradragDelberegningPeriodeGrunnlag(
    val referanse: String,
    val barnReferanse: Grunnlagsreferanse? = null,
    val samværsfradragPeriode: DelberegningSamværsfradrag,
)

data class BostatusPeriodeGrunnlag(val referanse: String, val bostatusPeriode: BostatusPeriode)

data class NettoBarnetilleggDelberegningPeriodeGrunnlag(val referanse: String, val nettoBarnetilleggPeriode: DelberegningNettoBarnetillegg)

data class BegrensetRevurderingPeriodeGrunnlag(val referanse: String, val begrensetRevurdering: Boolean)

data class EndeligBidragPeriodeResultat(val periode: ÅrMånedsperiode, val resultat: EndeligBidragBeregningResultat)

data class EndeligBidragBeregningGrunnlag(
    val bidragsevneBeregningGrunnlag: BidragsevneDelberegningBeregningGrunnlag,
    val underholdskostnadBeregningGrunnlag: UnderholdskostnadDelberegningBeregningGrunnlag,
    val bpAndelUnderholdskostnadBeregningGrunnlag: BpAndelUnderholdskostnadDelberegningBeregningGrunnlag,
    val samværsfradragBeregningGrunnlag: SamværsfradragDelberegningBeregningGrunnlag,
    val deltBostedBeregningGrunnlag: DeltBostedBeregningGrunnlag,
    val søknadsbarnetBorHosBpGrunnlag: SøknadsbarnetBorHosBpGrunnlag,
    val barnetilleggBPBeregningGrunnlag: BarnetilleggDelberegningBeregningGrunnlag?,
    val barnetilleggBMBeregningGrunnlag: BarnetilleggDelberegningBeregningGrunnlag?,
    val løpendeForskuddBeløp: BigDecimal?,
    val løpendeBidragBeløp: BigDecimal?,
    val utførBegrensetRevurdering: Boolean,
    val engangsreferanser: List<String> = emptyList(),
)

data class EndeligBidragBeregningAldersjusteringGrunnlag(
    val underholdskostnad: UnderholdskostnadDelberegningBeregningGrunnlag,
    val bpAndelFaktor: KopiBpAndelUnderholdskostnadDelberegningBeregningGrunnlag,
    val samværsfradrag: SamværsfradragDelberegningBeregningGrunnlag,
    val deltBosted: DeltBostedBeregningGrunnlag,
)

data class BidragsevneDelberegningBeregningGrunnlag(val referanse: String, val beløp: BigDecimal, val sumInntekt25Prosent: BigDecimal)

data class UnderholdskostnadDelberegningBeregningGrunnlag(
    val referanse: String,
    val beløp: BigDecimal,
    val forpleining: BigDecimal? = null,
)

data class BpAndelUnderholdskostnadDelberegningBeregningGrunnlag(
    val referanse: String,
    val andelBeløp: BigDecimal,
    val andelFaktor: BigDecimal,
    val barnetErSelvforsørget: Boolean,
)

data class KopiBpAndelUnderholdskostnadDelberegningBeregningGrunnlag(val referanse: String, val andelFaktor: BigDecimal)

data class SamværsfradragDelberegningBeregningGrunnlag(val referanse: String, val beløp: BigDecimal)

data class DeltBostedBeregningGrunnlag(val referanse: String, val deltBosted: Boolean)

data class SøknadsbarnetBorHosBpGrunnlag(val referanse: String, val søknadsbarnetBorHosBp: Boolean)

data class BarnetilleggDelberegningBeregningGrunnlag(val referanse: String, val beløp: BigDecimal)

data class EndeligBidragBeregningResultat(
    val beregnetBeløp: BigDecimal? = BigDecimal.ZERO.avrundetMedToDesimaler,
    val resultatBeløp: BigDecimal? = BigDecimal.ZERO.avrundetMedNullDesimaler,
    val uMinusNettoBarnetilleggBM: BigDecimal = BigDecimal.ZERO.avrundetMedToDesimaler,
    val bruttoBidragEtterBarnetilleggBM: BigDecimal = BigDecimal.ZERO.avrundetMedToDesimaler,
    val nettoBidragEtterBarnetilleggBM: BigDecimal = BigDecimal.ZERO.avrundetMedToDesimaler,
    val bruttoBidragJustertForEvneOg25Prosent: BigDecimal = BigDecimal.ZERO.avrundetMedToDesimaler,
    val bruttoBidragEtterBegrensetRevurdering: BigDecimal = BigDecimal.ZERO.avrundetMedToDesimaler,
    val bruttoBidragEtterBarnetilleggBP: BigDecimal = BigDecimal.ZERO.avrundetMedToDesimaler,
    val nettoBidragEtterSamværsfradrag: BigDecimal = BigDecimal.ZERO.avrundetMedToDesimaler,
    val bpAndelAvUVedDeltBostedFaktor: BigDecimal = BigDecimal.ZERO.avrundetMedTiDesimaler,
    val bpAndelAvUVedDeltBostedBeløp: BigDecimal = BigDecimal.ZERO.avrundetMedToDesimaler,
    val løpendeForskudd: BigDecimal? = null,
    val løpendeBidrag: BigDecimal? = null,
    val barnetErSelvforsørget: Boolean = false,
    val bidragJustertForDeltBosted: Boolean = false,
    val bidragJustertForNettoBarnetilleggBP: Boolean = false,
    val bidragJustertForNettoBarnetilleggBM: Boolean = false,
    val bidragJustertNedTilEvne: Boolean = false,
    val bidragJustertNedTil25ProsentAvInntekt: Boolean = false,
    val bidragJustertTilForskuddssats: Boolean = false,
    val beregnetBeløpErLavereEnnLøpendeBidrag: Boolean = false,
    val begrensetRevurderingUtført: Boolean = false,
    val ikkeOmsorgForBarnet: Boolean = false,
    val beregnetBidragErLavereEnnLøpendeBidrag: Boolean = false,
    val løpendeForskuddMangler: Boolean = false,
    val grunnlagsreferanseListe: List<String> = emptyList(),
)

data class EndeligBidragBeregningAldersjusteringResultat(
    val beregnetBeløp: BigDecimal = BigDecimal.ZERO.avrundetMedToDesimaler,
    val resultatBeløp: BigDecimal = BigDecimal.ZERO.avrundetMedNullDesimaler,
    val bpAndelBeløp: BigDecimal = BigDecimal.ZERO.avrundetMedToDesimaler,
    val bpAndelFaktorVedDeltBosted: BigDecimal? = null,
    val deltBosted: Boolean = false,
    val grunnlagsreferanseListe: List<String> = emptyList(),
)

data class BeregnEndeligBidragServiceRespons(
    val grunnlagListe: List<GrunnlagDto>,
    val feilmelding: String,
    val perioderMedFeilListe: List<ÅrMånedsperiode>,
    val skalKasteBegrensetRevurderingException: Boolean = false,
)

// Nytt ifbm forholdsmessig fordeling

data class BidragspliktigesAndelDeltBostedPeriodeGrunnlag(
    val beregningsperiode: ÅrMånedsperiode,
    val underholdskostnadDelberegningPeriodeGrunnlagListe: List<UnderholdskostnadDelberegningPeriodeGrunnlag>,
    val bpAndelUnderholdskostnadDelberegningPeriodeGrunnlagListe: List<BpAndelUnderholdskostnadDelberegningPeriodeGrunnlag>,
    val samværsklassePeriodeGrunnlagListe: List<SamværsklassePeriodeGrunnlag>,
)

data class BidragspliktigesAndelDeltBostedPeriodeResultat(
    val periode: ÅrMånedsperiode,
    val resultat: BidragspliktigesAndelDeltBostedBeregningResultat,
)

data class BidragspliktigesAndelDeltBostedBeregningGrunnlag(
    val underholdskostnadBeregningGrunnlag: UnderholdskostnadDelberegningBeregningGrunnlag,
    val bpAndelUnderholdskostnadBeregningGrunnlag: BpAndelUnderholdskostnadDelberegningBeregningGrunnlag,
    val deltBostedBeregningGrunnlag: DeltBostedBeregningGrunnlag?,
)

data class BidragspliktigesAndelDeltBostedBeregningResultat(
    val bpAndelAvUVedDeltBostedFaktor: BigDecimal?,
    val bpAndelAvUVedDeltBostedBeløp: BigDecimal?,
    val grunnlagsreferanseListe: List<String> = emptyList(),
)

data class BidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlag(
    val referanse: String,
    val bidragspliktigesAndelDeltBostedPeriode: DelberegningBidragspliktigesAndelDeltBosted,
)

data class BidragspliktigesAndelDeltBostedDelberegningBeregningGrunnlag(val referanse: String, val bpAndelAvUVedDeltBostedBeløp: BigDecimal)

data class BidragTilFordelingPeriodeGrunnlag(
    val beregningsperiode: ÅrMånedsperiode,
    val underholdskostnadDelberegningPeriodeGrunnlagListe: List<UnderholdskostnadDelberegningPeriodeGrunnlag>,
    val bpAndelUnderholdskostnadDelberegningPeriodeGrunnlagListe: List<BpAndelUnderholdskostnadDelberegningPeriodeGrunnlag>,
    val nettoBarnetilleggBMDelberegningPeriodeGrunnlagListe: List<NettoBarnetilleggDelberegningPeriodeGrunnlag>,
    val samværsfradragDelberegningPeriodeGrunnlagListe: List<SamværsfradragDelberegningPeriodeGrunnlag>,
    val bidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlagListe: List<BidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlag>,
    val bostatusPeriodeGrunnlagListe: List<BostatusPeriodeGrunnlag>,
    val begrensetRevurderingPeriodeGrunnlag: BegrensetRevurderingV2PeriodeGrunnlag? = null,
    val forholdsmessigFordelingHjemmelGrunnlag: ForholdsmessigFordelingHjemmelGrunnlag? = null,
)

data class BidragTilFordelingPeriodeResultat(val periode: ÅrMånedsperiode, val resultat: BidragTilFordelingBeregningResultat)

data class BidragTilFordelingBeregningGrunnlag(
    val underholdskostnadBeregningGrunnlag: UnderholdskostnadDelberegningBeregningGrunnlag,
    val bpAndelUnderholdskostnadBeregningGrunnlag: BpAndelUnderholdskostnadDelberegningBeregningGrunnlag,
    val barnetilleggBMBeregningGrunnlag: BarnetilleggDelberegningBeregningGrunnlag?,
    val samværsfradragBeregningGrunnlag: SamværsfradragDelberegningBeregningGrunnlag,
    val bidragspliktigesAndelDeltBostedBeregningGrunnlag: BidragspliktigesAndelDeltBostedDelberegningBeregningGrunnlag?,
    val søknadsbarnetBorHosBpGrunnlag: SøknadsbarnetBorHosBpGrunnlag,
    /** Satt når forskotteringsloven § 3 er eneste hjemmel til å endre bidraget i perioden */
    val forskuddBeregningGrunnlag: ForskuddBeregningGrunnlag? = null,
    /** Satt når en begrenset revurdering ikke har hjemmel til å endre bidraget i perioden */
    val løpendeBidragUtenHjemmelBeregningGrunnlag: LøpendeBidragUtenHjemmelBeregningGrunnlag? = null,
)

/** @param løpendeBidrag bidraget som løper for barnet fra før, og som løper videre uendret. Null når det ikke løper noe bidrag. */
data class LøpendeBidragUtenHjemmelBeregningGrunnlag(val referanse: String?, val løpendeBidrag: BigDecimal?)

/** @param løpendeBidrag bidraget som løper for barnet fra før. Er det høyere enn forskuddet, løper det videre uendret. */
data class ForskuddBeregningGrunnlag(val referanse: String, val løpendeForskudd: BigDecimal, val løpendeBidrag: BigDecimal? = null)

data class BidragTilFordelingBeregningResultat(
    val uMinusNettoBarnetilleggBM: BigDecimal,
    val bpAndelAvUMinusSamværsfradrag: BigDecimal,
    val bidragTilFordeling: BigDecimal,
    val nettoBidragEtterBarnetilleggBM: BigDecimal,
    val bruttoBidragEtterBarnetilleggBM: BigDecimal,
    val erBidragJustertForNettoBarnetilleggBM: Boolean,
    val erAvslag: Boolean,
    val erBegrensetTilForskudd: Boolean = false,
    val erLøpendeBidragVidereført: Boolean = false,
    /** Beløpet barnet teller med når det vurderes om BP har evne til å dekke bidragene. Null når det er lik bidragTilFordeling. */
    val bidragTilEvnevurdering: BigDecimal? = null,
    val grunnlagsreferanseListe: List<String> = emptyList(),
)

data class BidragTilFordelingDelberegningPeriodeGrunnlag(val referanse: String, val bidragTilFordelingPeriode: DelberegningBidragTilFordeling)

data class BidragTilFordelingDelberegningBeregningGrunnlag(
    val referanse: String,
    val bidragTilFordeling: BigDecimal,
    /** Beløpet barnet teller med når det vurderes om BP har evne til å dekke bidragene. Null når det er lik bidragTilFordeling. */
    val bidragTilEvnevurdering: BigDecimal? = null,
)

data class SumBidragTilFordelingPeriodeGrunnlag(
    val beregningsperiode: ÅrMånedsperiode,
    val bidragTilFordelingDelberegningPeriodeGrunnlagListe: List<BidragTilFordelingDelberegningPeriodeGrunnlag>,
    val bidragTilFordelingLøpendeBidragDelberegningPeriodeGrunnlagListe: List<BidragTilFordelingLøpendeBidragDelberegningPeriodeGrunnlag>,
    val bidragTilFordelingPrivatAvtaleDelberegningPeriodeGrunnlagListe: List<BidragTilFordelingPrivatAvtaleDelberegningPeriodeGrunnlag>,
)

data class SumBidragTilFordelingPeriodeResultat(val periode: ÅrMånedsperiode, val resultat: SumBidragTilFordelingBeregningResultat)

data class SumBidragTilFordelingBeregningGrunnlag(
    val bidragTilFordelingBeregningGrunnlagListe: List<BidragTilFordelingDelberegningBeregningGrunnlag>,
    val bidragTilFordelingLøpendeBidragBeregningGrunnlagListe: List<BidragTilFordelingLøpendeBidragDelberegningBeregningGrunnlag>,
    val bidragTilFordelingPrivatAvtaleBeregningGrunnlagListe: List<BidragTilFordelingPrivatAvtaleDelberegningBeregningGrunnlag>,
)

data class SumBidragTilFordelingBeregningResultat(
    val sumBidragTilFordeling: BigDecimal,
    val sumPrioriterteBidragTilFordeling: BigDecimal,
    val erKompletteGrunnlagForAlleLøpendeBidrag: Boolean,
    val sumBidragTilEvnevurdering: BigDecimal? = null,
    val grunnlagsreferanseListe: List<String> = emptyList(),
)

data class SumBidragTilFordelingDelberegningPeriodeGrunnlag(
    val referanse: String,
    val sumBidragTilFordelingPeriode: DelberegningSumBidragTilFordeling,
)

data class SumBidragTilFordelingDelberegningBeregningGrunnlag(
    val referanse: String,
    val sumBidragTilFordeling: BigDecimal,
    val sumPrioriterteBidragTilFordeling: BigDecimal,
    val sumBidragTilEvnevurdering: BigDecimal? = null,
)

data class LøpendeBidragPeriodeGrunnlag(val referanse: String, val løpendeBidragPeriode: LøpendeBidragPeriode)

data class Evne25ProsentAvInntektPeriodeGrunnlag(
    val beregningsperiode: ÅrMånedsperiode,
    val bidragsevneDelberegningPeriodeGrunnlagListe: List<BidragsevneDelberegningPeriodeGrunnlag>,
)

data class Evne25ProsentAvInntektPeriodeResultat(val periode: ÅrMånedsperiode, val resultat: Evne25ProsentAvInntektBeregningResultat)

data class Evne25ProsentAvInntektBeregningGrunnlag(val bidragsevneBeregningGrunnlag: BidragsevneDelberegningBeregningGrunnlag)

data class Evne25ProsentAvInntektBeregningResultat(
    val evneJustertFor25ProsentAvInntekt: BigDecimal,
    val erEvneJustertNedTil25ProsentAvInntekt: Boolean,
    val grunnlagsreferanseListe: List<String> = emptyList(),
)

data class Evne25ProsentAvInntektDelberegningPeriodeGrunnlag(
    val referanse: String,
    val evne25ProsentAvInntektPeriode: DelberegningEvne25ProsentAvInntekt,
)

data class Evne25ProsentAvInntektDelberegningBeregningGrunnlag(val referanse: String, val evneJustertFor25ProsentAvInntekt: BigDecimal)

data class AndelAvBidragsevnePeriodeGrunnlag(
    val beregningsperiode: ÅrMånedsperiode,
    val evne25ProsentAvInntektDelberegningPeriodeGrunnlagListe: List<Evne25ProsentAvInntektDelberegningPeriodeGrunnlag>,
    val sumBidragTilFordelingDelberegningPeriodeGrunnlagListe: List<SumBidragTilFordelingDelberegningPeriodeGrunnlag>,
    val bidragTilFordelingDelberegningPeriodeGrunnlagListe: List<BidragTilFordelingDelberegningPeriodeGrunnlag>,
)

data class AndelAvBidragsevnePeriodeResultat(val periode: ÅrMånedsperiode, val resultat: AndelAvBidragsevneBeregningResultat)

data class AndelAvBidragsevneBeregningGrunnlag(
    val evne25ProsentAvInntektBeregningGrunnlag: Evne25ProsentAvInntektDelberegningBeregningGrunnlag,
    val sumBidragTilFordelingBeregningGrunnlag: SumBidragTilFordelingDelberegningBeregningGrunnlag,
    val bidragTilFordelingBeregningGrunnlag: BidragTilFordelingDelberegningBeregningGrunnlag?,
)

data class AndelAvBidragsevneBeregningResultat(
    val sumBidragTilFordelingJustertForPrioriterteBidrag: BigDecimal,
    val evneJustertForPrioriterteBidrag: BigDecimal,
    val andelAvSumBidragTilFordelingFaktor: BigDecimal,
    val andelAvEvneBeløp: BigDecimal,
    val bidragEtterFordeling: BigDecimal,
    val bruttoBidragJustertForEvneOg25Prosent: BigDecimal,
    val harBPFullEvne: Boolean,
    val grunnlagsreferanseListe: List<String> = emptyList(),
)

data class AndelAvBidragsevneDelberegningPeriodeGrunnlag(val referanse: String, val andelAvBidragsevnePeriode: DelberegningAndelAvBidragsevne)

data class AndelAvBidragsevneDelberegningBeregningGrunnlag(val referanse: String, val bidragEtterFordeling: BigDecimal)

data class BidragTilFordelingLøpendeBidragPeriodeGrunnlag(
    val beregningsperiode: ÅrMånedsperiode,
    val løpendeBidragPeriodeGrunnlagListe: List<LøpendeBidragPeriodeGrunnlag>,
    val samværsfradragDelberegningPeriodeGrunnlagListe: List<SamværsfradragDelberegningPeriodeGrunnlag>,
    val valutakursGrunnlag: ValutakursGrunnlagTilBeregning?,
)

data class BidragTilFordelingLøpendeBidragPeriodeResultat(
    val periode: ÅrMånedsperiode,
    val resultat: BidragTilFordelingLøpendeBidragBeregningResultat,
)

data class BidragTilFordelingLøpendeBidragBeregningGrunnlag(
    val løpendeBidragBeregningGrunnlag: LøpendeBidragTilFordelingBeregningGrunnlag,
    val samværsfradragBeregningGrunnlag: SamværsfradragDelberegningBeregningGrunnlag?,
    val valutakursBeregningGrunnlag: ValutakursGrunnlagTilBeregning?,
)

data class BidragTilFordelingLøpendeBidragBeregningResultat(
    val valutakode: Valutakode,
    val reduksjonUnderholdskostnad: BigDecimal,
    val samværsfradrag: BigDecimal?,
    val bidragTilFordeling: BigDecimal,
    val bidragTilFordelingNOK: BigDecimal,
    val erNorskBidrag: Boolean,
    val erOppfostringsbidrag: Boolean,
    val grunnlagsreferanseListe: List<String> = emptyList(),
)

data class BidragTilFordelingLøpendeBidragDelberegningPeriodeGrunnlag(
    val referanse: String,
    val bidragTilFordelingLøpendeBidragPeriode: DelberegningBidragTilFordelingLøpendeBidrag,
)

data class BidragTilFordelingLøpendeBidragDelberegningBeregningGrunnlag(
    val referanse: String,
    val bidragTilFordeling: BigDecimal,
    val erNorskBidrag: Boolean,
    val erOppfostringsbidrag: Boolean,
)

data class LøpendeBidragTilFordelingBeregningGrunnlag(val referanse: String, val løpendeBidrag: LøpendeBidragPeriode)

data class BidragTilFordelingPrivatAvtalePeriodeGrunnlag(
    val beregningsperiode: ÅrMånedsperiode,
    val privatAvtaleGrunnlag: PrivatAvtaleGrunnlagTilBeregning,
    val indeksreguleringPrivatAvtalePeriodeGrunnlagListe: List<IndeksreguleringPrivatAvtaleDelberegningPeriodeGrunnlag>,
    val samværsfradragDelberegningPeriodeGrunnlagListe: List<SamværsfradragDelberegningPeriodeGrunnlag>,
    val valutakursGrunnlag: ValutakursGrunnlagTilBeregning?,
)

data class BidragTilFordelingPrivatAvtalePeriodeResultat(val periode: ÅrMånedsperiode, val resultat: BidragTilFordelingPrivatAvtaleBeregningResultat)

data class BidragTilFordelingPrivatAvtaleBeregningGrunnlag(
    val privatAvtaleBeregningGrunnlag: PrivatAvtaleGrunnlagTilBeregning,
    val indeksreguleringPrivatAvtaleBeregningGrunnlag: IndeksreguleringPrivatAvtaleDelberegningBeregningGrunnlag,
    val samværsfradragBeregningGrunnlag: SamværsfradragDelberegningBeregningGrunnlag?,
    val valutakursBeregningGrunnlag: ValutakursGrunnlagTilBeregning?,
)

data class BidragTilFordelingPrivatAvtaleBeregningResultat(
    val valutakode: Valutakode,
    val indeksregulertBeløp: BigDecimal,
    val samværsfradrag: BigDecimal?,
    val bidragTilFordeling: BigDecimal,
    val bidragTilFordelingNOK: BigDecimal,
    val erNorskBidrag: Boolean,
    val grunnlagsreferanseListe: List<String> = emptyList(),
)

data class BidragTilFordelingPrivatAvtaleDelberegningPeriodeGrunnlag(
    val referanse: String,
    val bidragTilFordelingPrivatAvtalePeriode: DelberegningBidragTilFordelingPrivatAvtale,
)

data class BidragTilFordelingPrivatAvtaleDelberegningBeregningGrunnlag(
    val referanse: String,
    val bidragTilFordeling: BigDecimal,
    val erNorskBidrag: Boolean,
)

data class IndeksreguleringPrivatAvtaleDelberegningPeriodeGrunnlag(
    val referanse: String,
    val privatAvtalePeriode: DelberegningIndeksreguleringPrivatAvtale,
)

data class IndeksreguleringPrivatAvtaleDelberegningBeregningGrunnlag(
    val referanse: String,
    val indeksregulertBeløp: BigDecimal,
    val valutakode: Valutakode,
)

data class BidragJustertForBPBarnetilleggPeriodeGrunnlag(
    val beregningsperiode: ÅrMånedsperiode,
    val andelAvBidragsevneDelberegningPeriodeGrunnlagListe: List<AndelAvBidragsevneDelberegningPeriodeGrunnlag>,
    val nettoBarnetilleggBPDelberegningPeriodeGrunnlagListe: List<NettoBarnetilleggDelberegningPeriodeGrunnlag>,
    val bidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlagListe: List<BidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlag>,
)

data class BidragJustertForBPBarnetilleggPeriodeResultat(val periode: ÅrMånedsperiode, val resultat: BidragJustertForBPBarnetilleggBeregningResultat)

data class BidragJustertForBPBarnetilleggBeregningGrunnlag(
    val andelAvBidragsevneBeregningGrunnlag: AndelAvBidragsevneDelberegningBeregningGrunnlag,
    val barnetilleggBPBeregningGrunnlag: BarnetilleggDelberegningBeregningGrunnlag?,
    val bidragspliktigesAndelDeltBostedBeregningGrunnlag: BidragspliktigesAndelDeltBostedDelberegningBeregningGrunnlag?,
)

data class BidragJustertForBPBarnetilleggBeregningResultat(
    val bidragJustertForNettoBarnetilleggBP: BigDecimal,
    val erBidragJustertTilNettoBarnetilleggBP: Boolean,
    val grunnlagsreferanseListe: List<String> = emptyList(),
)

data class BidragJustertForBPBarnetilleggDelberegningPeriodeGrunnlag(
    val referanse: String,
    val bidragJustertForBPBarnetilleggPeriode: DelberegningBidragJustertForBPBarnetillegg,
)

data class BidragJustertForBPBarnetilleggDelberegningBeregningGrunnlag(val referanse: String, val bidragJustertForNettoBarnetilleggBP: BigDecimal)

data class SluttberegningBarnebidragV2PeriodeGrunnlag(
    val beregningsperiode: ÅrMånedsperiode,
    val bidragJustertForBPBarnetilleggDelberegningPeriodeGrunnlagListe: List<BidragJustertForBPBarnetilleggDelberegningPeriodeGrunnlag>,
    val samværsfradragDelberegningPeriodeGrunnlagListe: List<SamværsfradragDelberegningPeriodeGrunnlag>,
    val bpAndelUnderholdskostnadDelberegningPeriodeGrunnlagListe: List<BpAndelUnderholdskostnadDelberegningPeriodeGrunnlag>,
    val bostatusPeriodeGrunnlagListe: List<BostatusPeriodeGrunnlag>,
    val bidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlagListe: List<BidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlag>,
    val underholdskostnadDelberegningPeriodeGrunnlagListe: List<UnderholdskostnadDelberegningPeriodeGrunnlag> = emptyList(),
    val begrensetRevurderingPeriodeGrunnlag: BegrensetRevurderingV2PeriodeGrunnlag? = null,
    val forholdsmessigFordelingHjemmelGrunnlag: ForholdsmessigFordelingHjemmelGrunnlag? = null,
)

/** Grunnlag som avgjør hvilke hjemler en begrenset revurdering har i hver periode. */
data class BegrensetRevurderingV2PeriodeGrunnlag(
    val beløpshistorikkForskuddPeriodeGrunnlag: BeløpshistorikkPeriodeGrunnlag?,
    val beløpshistorikkBidragPeriodeGrunnlag: BeløpshistorikkPeriodeGrunnlag?,
    val nettoBarnetilleggBPDelberegningPeriodeGrunnlagListe: List<NettoBarnetilleggDelberegningPeriodeGrunnlag>,
    val varsletHjemmelPeriodeGrunnlagListe: List<VarsletHjemmelPeriodeGrunnlag>,
)

data class VarsletHjemmelPeriodeGrunnlag(val referanse: String, val varsletHjemmel: VarsletHjemmelGrunnlag)

/**
 * Det som avgjør om barnelova § 75 andre ledd (forholdsmessig fordeling) gir hjemmel til å endre bidraget, når minst ett av barna er tatt opp
 * som begrenset revurdering. § 75 er ikke i seg selv en hjemmel til å ta opp et bidrag.
 */
data class ForholdsmessigFordelingHjemmelGrunnlag(
    /** BP har ikke evne til å dekke bidragene for alle barna på vedtakstidspunktet, når bidrag med forskuddet som eneste hjemmel er redusert til forskuddet */
    val erEvnesprekkPåVedtakstidspunkt: Boolean,
    val betalerBidragForFlereBarnPåVedtakstidspunkt: Boolean,
    /** Ett element per barn som er del av opprinnelig behandling. Null for barn som ikke er tatt opp som begrenset revurdering. */
    val begrensetRevurderingOpprinneligeBarnListe: List<BegrensetRevurderingV2PeriodeGrunnlag?>,
) {
    val erAlleOpprinneligeBarnBegrensetRevurdering get() = begrensetRevurderingOpprinneligeBarnListe.none { it == null }
}

data class BegrensetRevurderingBeregningGrunnlag(
    val løpendeForskudd: BigDecimal?,
    val løpendeBidrag: BigDecimal?,
    /** Partene er varslet om barnelova § 70 sjette ledd for perioden, og BP mottar barnetillegg i perioden */
    val harHjemmelBarnetillegg: Boolean,
    /** Partene er varslet om barnelova § 75 andre ledd for perioden, og vilkårene for forholdsmessig fordeling er oppfylt */
    val harHjemmelForholdsmessigFordeling: Boolean = false,
    val referanseListe: List<String> = emptyList(),
) {
    /** Forskotteringsloven § 3 gir bare hjemmel når det løper forskudd for barnet */
    val harHjemmelForskudd get() = løpendeForskudd != null && løpendeForskudd > BigDecimal.ZERO

    /** Forskotteringsloven § 3 er eneste hjemmel i perioden */
    val erBegrensetTilForskudd get() = harHjemmelForskudd && !harHjemmelBarnetillegg && !harHjemmelForholdsmessigFordeling
}

data class SluttberegningBarnebidragV2PeriodeResultat(val periode: ÅrMånedsperiode, val resultat: SluttberegningBarnebidragV2BeregningResultat)

data class SluttberegningBarnebidragV2BeregningGrunnlag(
    val bidragJustertForBPBarnetilleggBeregningGrunnlag: BidragJustertForBPBarnetilleggDelberegningBeregningGrunnlag,
    val samværsfradragBeregningGrunnlag: SamværsfradragDelberegningBeregningGrunnlag,
    val bpAndelUnderholdskostnadBeregningGrunnlag: BpAndelUnderholdskostnadDelberegningBeregningGrunnlag,
    val søknadsbarnetBorHosBpGrunnlag: SøknadsbarnetBorHosBpGrunnlag,
    val bidragspliktigesAndelDeltBostedBeregningGrunnlag: BidragspliktigesAndelDeltBostedDelberegningBeregningGrunnlag?,
    val underholdskostnadBeregningGrunnlag: UnderholdskostnadDelberegningBeregningGrunnlag? = null,
    /** Null når bidraget ikke er tatt opp som begrenset revurdering */
    val begrensetRevurderingBeregningGrunnlag: BegrensetRevurderingBeregningGrunnlag? = null,
)

data class SluttberegningBarnebidragV2BeregningResultat(
    val beregnetBeløp: BigDecimal?,
    val resultatBeløp: BigDecimal?,
    val barnetErSelvforsørget: Boolean = false,
    val ikkeOmsorgForBarnet: Boolean = false,
    val bidragIkkeBeregnetDeltBosted: Boolean = false,
    val forpleiningDekkerUnderholdskostnaden: Boolean = false,
    val bidragJustertTilForskuddssats: Boolean = false,
    val uendretBidrag: Boolean = false,
    val løpendeForskudd: BigDecimal? = null,
    val grunnlagsreferanseListe: List<String> = emptyList(),
)

data class ValutakursGrunnlagTilBeregning(val referanse: String, val periode: ÅrMånedsperiode, val valutakursListe: List<ValutaPar>)

data class PrivatAvtaleGrunnlagTilBeregning(val referanse: String, val sakskategori: Sakskategori)
