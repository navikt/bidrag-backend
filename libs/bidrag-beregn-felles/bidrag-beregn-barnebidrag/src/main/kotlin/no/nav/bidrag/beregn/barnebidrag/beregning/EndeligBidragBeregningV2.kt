package no.nav.bidrag.beregn.barnebidrag.beregning

import no.nav.bidrag.beregn.barnebidrag.bo.AndelAvBidragsevneBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.AndelAvBidragsevneBeregningResultat
import no.nav.bidrag.beregn.barnebidrag.bo.BegrensetRevurderingBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragJustertForBPBarnetilleggBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragJustertForBPBarnetilleggBeregningResultat
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingBeregningResultat
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingLøpendeBidragBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingLøpendeBidragBeregningResultat
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingPrivatAvtaleBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingPrivatAvtaleBeregningResultat
import no.nav.bidrag.beregn.barnebidrag.bo.BidragspliktigesAndelDeltBostedBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragspliktigesAndelDeltBostedBeregningResultat
import no.nav.bidrag.beregn.barnebidrag.bo.BidragspliktigesAndelDeltBostedDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BpAndelUnderholdskostnadDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.Evne25ProsentAvInntektBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.Evne25ProsentAvInntektBeregningResultat
import no.nav.bidrag.beregn.barnebidrag.bo.SluttberegningBarnebidragV2BeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SluttberegningBarnebidragV2BeregningResultat
import no.nav.bidrag.beregn.barnebidrag.bo.SumBidragTilFordelingBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SumBidragTilFordelingBeregningResultat
import no.nav.bidrag.beregn.barnebidrag.bo.UnderholdskostnadDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.ValutakursGrunnlagTilBeregning
import no.nav.bidrag.beregn.barnebidrag.unleash.BarnebidragUnleashFeatures
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.util.avrundetMedNullDesimaler
import no.nav.bidrag.domene.util.avrundetMedTiDesimaler
import no.nav.bidrag.domene.util.avrundetMedToDesimaler
import no.nav.bidrag.domene.util.avrundetTilNærmesteTier
import java.math.BigDecimal
import java.math.RoundingMode

internal object EndeligBidragBeregningV2 {

    fun beregnBidragspliktigesAndelDeltBosted(
        grunnlag: BidragspliktigesAndelDeltBostedBeregningGrunnlag,
    ): BidragspliktigesAndelDeltBostedBeregningResultat {
        var bpAndelAvUVedDeltBostedFaktor: BigDecimal? = null
        var bpAndelAvUVedDeltBostedBeløp: BigDecimal? = null
        if (grunnlag.deltBostedBeregningGrunnlag?.deltBosted == true) {
            bpAndelAvUVedDeltBostedFaktor =
                (grunnlag.bpAndelUnderholdskostnadBeregningGrunnlag.andelFaktor - BigDecimal.valueOf(0.5)).coerceAtLeast(BigDecimal.ZERO)
            bpAndelAvUVedDeltBostedBeløp = grunnlag.underholdskostnadBeregningGrunnlag.beløp.multiply(bpAndelAvUVedDeltBostedFaktor)
        }

        return BidragspliktigesAndelDeltBostedBeregningResultat(
            bpAndelAvUVedDeltBostedFaktor = bpAndelAvUVedDeltBostedFaktor?.avrundetMedTiDesimaler,
            bpAndelAvUVedDeltBostedBeløp = bpAndelAvUVedDeltBostedBeløp?.avrundetMedToDesimaler,
            grunnlagsreferanseListe = listOfNotNull(
                grunnlag.underholdskostnadBeregningGrunnlag.referanse,
                grunnlag.bpAndelUnderholdskostnadBeregningGrunnlag.referanse,
                grunnlag.deltBostedBeregningGrunnlag?.referanse,
            ),
        )
    }

    fun beregnBidragTilFordeling(grunnlag: BidragTilFordelingBeregningGrunnlag): BidragTilFordelingBeregningResultat {
        val erDeltBosted = grunnlag.bidragspliktigesAndelDeltBostedBeregningGrunnlag != null
        val samværsfradrag = if (erDeltBosted) BigDecimal.ZERO else grunnlag.samværsfradragBeregningGrunnlag.beløp
        val underholdskostnad = grunnlag.underholdskostnadBeregningGrunnlag.beløp
        val bpAndelBeløp =
            if (erDeltBosted) {
                grunnlag.bidragspliktigesAndelDeltBostedBeregningGrunnlag.bpAndelAvUVedDeltBostedBeløp
            } else {
                grunnlag.bpAndelUnderholdskostnadBeregningGrunnlag.andelBeløp
            }
        val nettoBarnetilleggBM = if (erDeltBosted) BigDecimal.ZERO else grunnlag.barnetilleggBMBeregningGrunnlag?.beløp ?: BigDecimal.ZERO

        val uMinusNettoBarnetilleggBM = underholdskostnad - nettoBarnetilleggBM
        val bpAndelAvUMinusSamværsfradrag = bpAndelBeløp - samværsfradrag
        val bidragTilFordelingFørForskudd = minOf(uMinusNettoBarnetilleggBM, bpAndelAvUMinusSamværsfradrag) + samværsfradrag
        // Sjekker om perioden vil gi avslag. Dette vil resultere i at det ikke mappes ut noe grunnlagsobjekt for denne perioden.
        val barnetErSelvforsørget = grunnlag.bpAndelUnderholdskostnadBeregningGrunnlag.barnetErSelvforsørget
        val søknadsbarnetBorHosBP = grunnlag.søknadsbarnetBorHosBpGrunnlag.søknadsbarnetBorHosBp
        val bidragIkkeBeregnetDeltBosted =
            erBpsAndelUnder50ProsentVedDeltBosted(grunnlag.bidragspliktigesAndelDeltBostedBeregningGrunnlag, grunnlag.bpAndelUnderholdskostnadBeregningGrunnlag)
        val forpleiningDekkerUnderholdskostnaden = grunnlag.underholdskostnadBeregningGrunnlag.erDekketAvForpleining()
        val girAvslag = barnetErSelvforsørget || søknadsbarnetBorHosBP || bidragIkkeBeregnetDeltBosted || forpleiningDekkerUnderholdskostnaden

        // Begrenset revurdering: når det vurderes om BP har evne til å dekke bidragene, teller et bidrag med det beløpet BP kan komme til
        // å betale. Når forskotteringsloven § 3 er eneste hjemmel kan bidraget ikke settes høyere enn forskuddet, og da teller forskuddet
        // (pluss samværsfradraget, som trekkes fra til slutt).
        val forskuddMedSamværsfradrag = grunnlag.forskuddBeregningGrunnlag?.let { it.løpendeForskudd + samværsfradrag }
        // Et løpende bidrag løper videre uendret når det er høyere enn forskuddet, eller når perioden ikke har hjemmel til å endre bidraget.
        // Da er det det løpende bidraget BP betaler, og det er det beløpet som teller når evnen vurderes.
        val videreførtLøpendeBidrag = grunnlag.løpendeBidragUtenHjemmelBeregningGrunnlag?.løpendeBidrag
            ?: grunnlag.forskuddBeregningGrunnlag?.let { forskudd -> forskudd.løpendeBidrag?.takeIf { it > forskudd.løpendeForskudd } }
        val erBegrensetTilForskudd =
            videreførtLøpendeBidrag == null && forskuddMedSamværsfradrag != null && bidragTilFordelingFørForskudd > forskuddMedSamværsfradrag
        val bidragTilEvnevurdering = when {
            videreførtLøpendeBidrag != null -> videreførtLøpendeBidrag + samværsfradrag
            erBegrensetTilForskudd -> forskuddMedSamværsfradrag
            else -> null
        }
        // Har BP ikke evne, fordeles evnen etter det beregnede bidraget for alle barna, også for barn der bidraget ikke kan endres til det
        // beregnede beløpet. Et barn der perioden ellers ville gitt avslag har ikke noe beregnet bidrag.
        val bidragTilFordeling = if (videreførtLøpendeBidrag != null && girAvslag) BigDecimal.ZERO else bidragTilFordelingFørForskudd
        val nettoBidragEtterBarnetilleggBM = maxOf(bidragTilFordeling - samværsfradrag, BigDecimal.ZERO)
        // Uten sjekken på barnetillegg blir flagget satt når U er 0 (f.eks. ved forpleining), selv om BM ikke har barnetillegg
        val erBidragJustertForNettoBarnetilleggBM =
            nettoBarnetilleggBM > BigDecimal.ZERO && uMinusNettoBarnetilleggBM == bidragTilFordeling - samværsfradrag

        return BidragTilFordelingBeregningResultat(
            uMinusNettoBarnetilleggBM = uMinusNettoBarnetilleggBM.avrundetMedToDesimaler,
            bpAndelAvUMinusSamværsfradrag = bpAndelAvUMinusSamværsfradrag.avrundetMedToDesimaler,
            bidragTilFordeling = bidragTilFordeling.avrundetMedToDesimaler,
            bidragTilEvnevurdering = bidragTilEvnevurdering?.avrundetMedToDesimaler,
            nettoBidragEtterBarnetilleggBM = nettoBidragEtterBarnetilleggBM.avrundetMedToDesimaler,
            bruttoBidragEtterBarnetilleggBM = bidragTilFordeling.avrundetMedToDesimaler,
            erBidragJustertForNettoBarnetilleggBM = erBidragJustertForNettoBarnetilleggBM,
            // Et løpende bidrag som løper videre uendret teller når evnen vurderes, også når perioden ellers ville gitt avslag. Uten hjemmel
            // til å endre bidraget og uten løpende bidrag betaler BP ikke noe for barnet, og barnet deltar ikke i fordelingen.
            erAvslag = videreførtLøpendeBidrag == null && (grunnlag.løpendeBidragUtenHjemmelBeregningGrunnlag != null || girAvslag),
            erBegrensetTilForskudd = erBegrensetTilForskudd,
            erLøpendeBidragVidereført = videreførtLøpendeBidrag != null,
            grunnlagsreferanseListe = listOfNotNull(
                grunnlag.underholdskostnadBeregningGrunnlag.referanse,
                grunnlag.bpAndelUnderholdskostnadBeregningGrunnlag.referanse,
                grunnlag.barnetilleggBMBeregningGrunnlag?.referanse,
                grunnlag.samværsfradragBeregningGrunnlag.referanse,
                grunnlag.bidragspliktigesAndelDeltBostedBeregningGrunnlag?.referanse,
                grunnlag.forskuddBeregningGrunnlag?.referanse.takeIf { erBegrensetTilForskudd || videreførtLøpendeBidrag != null },
                grunnlag.løpendeBidragUtenHjemmelBeregningGrunnlag?.referanse,
            ),
        )
    }

    fun beregnSumBidragTilFordeling(grunnlag: SumBidragTilFordelingBeregningGrunnlag) = SumBidragTilFordelingBeregningResultat(
        sumBidragTilFordeling = (
            grunnlag.bidragTilFordelingBeregningGrunnlagListe.sumOf { it.bidragTilFordeling } +
                grunnlag.bidragTilFordelingLøpendeBidragBeregningGrunnlagListe.sumOf { it.bidragTilFordeling } +
                grunnlag.bidragTilFordelingPrivatAvtaleBeregningGrunnlagListe.sumOf { it.bidragTilFordeling }
            ).avrundetMedToDesimaler,
        // Bare satt når minst ett av barna teller med et annet beløp når evnen vurderes enn når evnen fordeles
        sumBidragTilEvnevurdering = if (grunnlag.bidragTilFordelingBeregningGrunnlagListe.any { it.bidragTilEvnevurdering != null }) {
            (
                grunnlag.bidragTilFordelingBeregningGrunnlagListe.sumOf { it.bidragTilEvnevurdering ?: it.bidragTilFordeling } +
                    grunnlag.bidragTilFordelingLøpendeBidragBeregningGrunnlagListe.sumOf { it.bidragTilFordeling } +
                    grunnlag.bidragTilFordelingPrivatAvtaleBeregningGrunnlagListe.sumOf { it.bidragTilFordeling }
                ).avrundetMedToDesimaler
        } else {
            null
        },
        sumPrioriterteBidragTilFordeling = (
            grunnlag.bidragTilFordelingLøpendeBidragBeregningGrunnlagListe.filter { !it.erNorskBidrag || it.erOppfostringsbidrag }
                .sumOf { it.bidragTilFordeling } +
                grunnlag.bidragTilFordelingPrivatAvtaleBeregningGrunnlagListe.filterNot { it.erNorskBidrag }.sumOf { it.bidragTilFordeling }
            ).avrundetMedToDesimaler,
        erKompletteGrunnlagForAlleLøpendeBidrag = grunnlag.bidragTilFordelingLøpendeBidragBeregningGrunnlagListe.isEmpty(),
        grunnlagsreferanseListe =
        grunnlag.bidragTilFordelingBeregningGrunnlagListe.map { it.referanse } +
            grunnlag.bidragTilFordelingLøpendeBidragBeregningGrunnlagListe.map { it.referanse } +
            grunnlag.bidragTilFordelingPrivatAvtaleBeregningGrunnlagListe.map { it.referanse },
    )

    fun beregnEvne25ProsentAvInntekt(grunnlag: Evne25ProsentAvInntektBeregningGrunnlag) = Evne25ProsentAvInntektBeregningResultat(
        evneJustertFor25ProsentAvInntekt = minOf(
            grunnlag.bidragsevneBeregningGrunnlag.beløp,
            grunnlag.bidragsevneBeregningGrunnlag.sumInntekt25Prosent,
        ).avrundetMedToDesimaler,
        erEvneJustertNedTil25ProsentAvInntekt =
        grunnlag.bidragsevneBeregningGrunnlag.sumInntekt25Prosent < grunnlag.bidragsevneBeregningGrunnlag.beløp,
        grunnlagsreferanseListe = listOfNotNull(grunnlag.bidragsevneBeregningGrunnlag.referanse),
    )

    fun beregnAndelAvBidragsevne(grunnlag: AndelAvBidragsevneBeregningGrunnlag): AndelAvBidragsevneBeregningResultat {
        val bidragTilFordeling = grunnlag.bidragTilFordelingBeregningGrunnlag?.bidragTilFordeling ?: BigDecimal.ZERO
        val sumBidragTilFordeling = grunnlag.sumBidragTilFordelingBeregningGrunnlag.sumBidragTilFordeling
        val sumPrioriterteBidragTilFordeling = grunnlag.sumBidragTilFordelingBeregningGrunnlag.sumPrioriterteBidragTilFordeling
        val sumBidragTilFordelingJustertForPrioriterteBidrag = sumBidragTilFordeling - sumPrioriterteBidragTilFordeling
        val andelAvSumBidragTilFordeling =
            if (sumBidragTilFordelingJustertForPrioriterteBidrag.compareTo(BigDecimal.ZERO) == 0) {
                BigDecimal.ZERO
            } else {
                bidragTilFordeling.divide(sumBidragTilFordelingJustertForPrioriterteBidrag, 10, RoundingMode.HALF_UP)
            }

        val bidragsevne = grunnlag.evne25ProsentAvInntektBeregningGrunnlag.evneJustertFor25ProsentAvInntekt
        val evneJustertForPrioriterteBidrag = maxOf(bidragsevne - sumPrioriterteBidragTilFordeling, BigDecimal.ZERO)
        val andelAvEvneBeløp = evneJustertForPrioriterteBidrag * andelAvSumBidragTilFordeling
        // Mangler bidrag til fordeling, gir perioden avslag for barnet (se beregnBidragTilFordeling). Barnet deltar da ikke i
        // fordelingen, og skal ikke utløse forholdsmessig fordeling for de andre barna.
        val erAvslag = grunnlag.bidragTilFordelingBeregningGrunnlag == null
        // BP har full evne når evnen dekker summen av bidragene for alle barna. Et barn med 0 i bidrag til fordeling
        // (f.eks. delt bosted med BPs andel av U på nøyaktig 50 %) sier ingenting om evnen, og vurderes derfor mot summen.
        // I en begrenset revurdering vurderes evnen mot beløpene BP kan komme til å betale, mens fordelingen bruker de beregnede bidragene.
        val sumBidragTilEvnevurderingJustertForPrioriterteBidrag =
            grunnlag.sumBidragTilFordelingBeregningGrunnlag.sumBidragTilEvnevurdering?.let { it - sumPrioriterteBidragTilFordeling }
                ?: sumBidragTilFordelingJustertForPrioriterteBidrag
        val dekkerEvnenAlleBidragene = evneJustertForPrioriterteBidrag >= sumBidragTilEvnevurderingJustertForPrioriterteBidrag
        val harBPFullEvne = erAvslag || dekkerEvnenAlleBidragene
        val bidragEtterFordeling = if (dekkerEvnenAlleBidragene) bidragTilFordeling else minOf(bidragTilFordeling, andelAvEvneBeløp)

        val bruttoBidragJustertForEvneOg25Prosent = minOf(bidragTilFordeling, evneJustertForPrioriterteBidrag)

        return AndelAvBidragsevneBeregningResultat(
            sumBidragTilFordelingJustertForPrioriterteBidrag = sumBidragTilFordelingJustertForPrioriterteBidrag.avrundetMedToDesimaler,
            evneJustertForPrioriterteBidrag = evneJustertForPrioriterteBidrag.avrundetMedToDesimaler,
            andelAvSumBidragTilFordelingFaktor = andelAvSumBidragTilFordeling.avrundetMedTiDesimaler,
            andelAvEvneBeløp = andelAvEvneBeløp.avrundetMedToDesimaler,
            bidragEtterFordeling = bidragEtterFordeling.avrundetMedToDesimaler,
            bruttoBidragJustertForEvneOg25Prosent = bruttoBidragJustertForEvneOg25Prosent.avrundetMedToDesimaler,
            harBPFullEvne = harBPFullEvne,
            grunnlagsreferanseListe = listOfNotNull(
                grunnlag.evne25ProsentAvInntektBeregningGrunnlag.referanse,
                grunnlag.sumBidragTilFordelingBeregningGrunnlag.referanse,
                grunnlag.bidragTilFordelingBeregningGrunnlag?.referanse,
            ),
        )
    }

    fun beregnBidragTilFordelingLøpendeBidrag(
        grunnlag: BidragTilFordelingLøpendeBidragBeregningGrunnlag,
    ): BidragTilFordelingLøpendeBidragBeregningResultat {
        val valutakode = grunnlag.løpendeBidragBeregningGrunnlag.løpendeBidrag.valutakode
        val valutakursFraNOK = finnValutakurs(
            valutakursBeregningGrunnlag = grunnlag.valutakursBeregningGrunnlag,
            valutakodeFra = Valutakode.NOK,
            valutakodeTil = valutakode,
        )
        val valutakursTilNOK = finnValutakurs(
            valutakursBeregningGrunnlag = grunnlag.valutakursBeregningGrunnlag,
            valutakodeFra = valutakode,
            valutakodeTil = Valutakode.NOK,
        )

        val beregnetBeløpValuta = grunnlag.løpendeBidragBeregningGrunnlag.løpendeBidrag.beregnetBeløp
        val faktiskBeløpValuta = grunnlag.løpendeBidragBeregningGrunnlag.løpendeBidrag.faktiskBeløp
        val løpendeBeløpValuta = grunnlag.løpendeBidragBeregningGrunnlag.løpendeBidrag.løpendeBeløp
        val erVedtakKildeBBM = grunnlag.løpendeBidragBeregningGrunnlag.løpendeBidrag.erVedtakKildeBBM
        val bruttoBidragEtterBarnetilleggBM = grunnlag.løpendeBidragBeregningGrunnlag.løpendeBidrag.bruttoBidragEtterBarnetilleggBM ?: BigDecimal.ZERO
        val bruttoBidragEtterBarnetilleggBP =
            grunnlag.løpendeBidragBeregningGrunnlag.løpendeBidrag.bruttoBidragEtterBarnetilleggBP ?: BigDecimal.ZERO

        val samværsfradragNOK = grunnlag.samværsfradragBeregningGrunnlag?.beløp
        val samværsfradragValuta = samværsfradragNOK?.times(valutakursFraNOK)

        val reduksjonUnderholdskostnad = if (erVedtakKildeBBM) {
            (beregnetBeløpValuta - faktiskBeløpValuta).coerceAtLeast(BigDecimal.ZERO)
        } else {
            (bruttoBidragEtterBarnetilleggBM - bruttoBidragEtterBarnetilleggBP).coerceAtLeast(BigDecimal.ZERO)
        }

        var bidragTilFordelingValuta = løpendeBeløpValuta + (samværsfradragValuta ?: BigDecimal.ZERO)
        if (BarnebidragUnleashFeatures.BIDRAG_REDUKSJON_UNDERHOLDSKOSTNAD.isEnabled) {
            bidragTilFordelingValuta = bidragTilFordelingValuta.add(reduksjonUnderholdskostnad)
        }
        val bidragTilFordelingNOK = bidragTilFordelingValuta * valutakursTilNOK

        val erNorskBidrag =
            valutakode == Valutakode.NOK && grunnlag.løpendeBidragBeregningGrunnlag.løpendeBidrag.sakskategori == Sakskategori.NASJONAL
        val erOppfostringsbidrag = grunnlag.løpendeBidragBeregningGrunnlag.løpendeBidrag.stønadstype == Stønadstype.OPPFOSTRINGSBIDRAG

        return BidragTilFordelingLøpendeBidragBeregningResultat(
            valutakode = valutakode,
            reduksjonUnderholdskostnad = reduksjonUnderholdskostnad.avrundetMedToDesimaler,
            samværsfradrag = samværsfradragValuta?.avrundetMedToDesimaler,
            bidragTilFordeling = bidragTilFordelingValuta.avrundetMedToDesimaler,
            bidragTilFordelingNOK = bidragTilFordelingNOK.avrundetMedToDesimaler,
            erNorskBidrag = erNorskBidrag,
            erOppfostringsbidrag = erOppfostringsbidrag,
            grunnlagsreferanseListe = listOfNotNull(
                grunnlag.løpendeBidragBeregningGrunnlag.referanse,
                grunnlag.samværsfradragBeregningGrunnlag?.referanse,
                grunnlag.valutakursBeregningGrunnlag?.referanse,
            ),
        )
    }

    fun beregnBidragTilFordelingPrivatAvtale(
        grunnlag: BidragTilFordelingPrivatAvtaleBeregningGrunnlag,
    ): BidragTilFordelingPrivatAvtaleBeregningResultat {
        val valutakode = grunnlag.indeksreguleringPrivatAvtaleBeregningGrunnlag.valutakode
        val valutakursFraNOK = finnValutakurs(
            valutakursBeregningGrunnlag = grunnlag.valutakursBeregningGrunnlag,
            valutakodeFra = Valutakode.NOK,
            valutakodeTil = valutakode,
        )
        val valutakursTilNOK = finnValutakurs(
            valutakursBeregningGrunnlag = grunnlag.valutakursBeregningGrunnlag,
            valutakodeFra = valutakode,
            valutakodeTil = Valutakode.NOK,
        )

        val indeksregulertBeløpValuta = grunnlag.indeksreguleringPrivatAvtaleBeregningGrunnlag.indeksregulertBeløp

        val samværsfradragNOK = grunnlag.samværsfradragBeregningGrunnlag?.beløp
        val samværsfradragValuta = samværsfradragNOK?.times(valutakursFraNOK)

        val bidragTilFordelingValuta = indeksregulertBeløpValuta + (samværsfradragValuta ?: BigDecimal.ZERO)
        val bidragTilFordelingNOK = bidragTilFordelingValuta * valutakursTilNOK

        val erNorskBidrag = valutakode == Valutakode.NOK && grunnlag.privatAvtaleBeregningGrunnlag.sakskategori == Sakskategori.NASJONAL

        return BidragTilFordelingPrivatAvtaleBeregningResultat(
            valutakode = valutakode,
            indeksregulertBeløp = indeksregulertBeløpValuta.avrundetMedToDesimaler,
            samværsfradrag = samværsfradragValuta?.avrundetMedToDesimaler,
            bidragTilFordeling = bidragTilFordelingValuta.avrundetMedToDesimaler,
            bidragTilFordelingNOK = bidragTilFordelingNOK.avrundetMedToDesimaler,
            erNorskBidrag = erNorskBidrag,
            grunnlagsreferanseListe = listOfNotNull(
                grunnlag.privatAvtaleBeregningGrunnlag.referanse,
                grunnlag.indeksreguleringPrivatAvtaleBeregningGrunnlag.referanse,
                grunnlag.samværsfradragBeregningGrunnlag?.referanse,
                grunnlag.valutakursBeregningGrunnlag?.referanse,
            ),
        )
    }

    fun beregnBidragJustertForBPBarnetillegg(
        grunnlag: BidragJustertForBPBarnetilleggBeregningGrunnlag,
    ): BidragJustertForBPBarnetilleggBeregningResultat {
        val erDeltBosted = grunnlag.bidragspliktigesAndelDeltBostedBeregningGrunnlag != null
        val nettoBarnetilleggBP = grunnlag.barnetilleggBPBeregningGrunnlag?.beløp ?: BigDecimal.ZERO
        val bidragEtterFordelingAvBidragsevne = grunnlag.andelAvBidragsevneBeregningGrunnlag.bidragEtterFordeling
        val bidragJustertForNettoBarnetilleggBP: BigDecimal

        if (erDeltBosted) {
            bidragJustertForNettoBarnetilleggBP = bidragEtterFordelingAvBidragsevne
        } else if (nettoBarnetilleggBP > bidragEtterFordelingAvBidragsevne) {
            bidragJustertForNettoBarnetilleggBP = nettoBarnetilleggBP
        } else {
            bidragJustertForNettoBarnetilleggBP = bidragEtterFordelingAvBidragsevne
        }

        // BPs barnetillegg brukes ikke ved delt bosted, og et barnetillegg på 0 kan ikke justere bidraget
        val erBidragJustertTilNettoBarnetilleggBP =
            !erDeltBosted && nettoBarnetilleggBP > BigDecimal.ZERO && bidragJustertForNettoBarnetilleggBP == nettoBarnetilleggBP

        return BidragJustertForBPBarnetilleggBeregningResultat(
            bidragJustertForNettoBarnetilleggBP = bidragJustertForNettoBarnetilleggBP.avrundetMedToDesimaler,
            erBidragJustertTilNettoBarnetilleggBP = erBidragJustertTilNettoBarnetilleggBP,
            grunnlagsreferanseListe = listOfNotNull(
                grunnlag.andelAvBidragsevneBeregningGrunnlag.referanse,
                grunnlag.barnetilleggBPBeregningGrunnlag?.referanse,
                grunnlag.bidragspliktigesAndelDeltBostedBeregningGrunnlag?.referanse,
            ),
        )
    }

    fun beregnSluttberegningBarnebidrag(grunnlag: SluttberegningBarnebidragV2BeregningGrunnlag): SluttberegningBarnebidragV2BeregningResultat {
        val begrensetRevurdering = grunnlag.begrensetRevurderingBeregningGrunnlag

        // Begrenset revurdering: uten hjemmel i perioden skal bidraget løpe som før. Det gjelder også når forskotteringsloven § 3 er eneste
        // hjemmel og det løpende bidraget allerede er høyere enn forskuddet. Avslagsgrunnene under vurderes da ikke.
        if (begrensetRevurdering != null && begrensetRevurdering.skalVidereføreLøpendeBidrag()) {
            return SluttberegningBarnebidragV2BeregningResultat(
                uendretBidrag = true,
                beregnetBeløp = begrensetRevurdering.løpendeBidrag?.avrundetMedToDesimaler,
                resultatBeløp = begrensetRevurdering.løpendeBidrag?.avrundetMedNullDesimaler,
                løpendeForskudd = begrensetRevurdering.løpendeForskudd?.avrundetMedNullDesimaler,
                grunnlagsreferanseListe = begrensetRevurdering.referanseListe,
            )
        }

        // Hvis søknadsbarnet bor hos BP skal det resultere i avslag og bidragsbeløp settes til null
        if (grunnlag.søknadsbarnetBorHosBpGrunnlag.søknadsbarnetBorHosBp) {
            return SluttberegningBarnebidragV2BeregningResultat(
                ikkeOmsorgForBarnet = true,
                beregnetBeløp = null,
                resultatBeløp = null,
                grunnlagsreferanseListe = listOf(grunnlag.søknadsbarnetBorHosBpGrunnlag.referanse),
            )
        }

        // Hvis søknadsbarnet er selvforsørget skal det resultere i avslag og bidragsbeløp settes til null
        if (grunnlag.bpAndelUnderholdskostnadBeregningGrunnlag.barnetErSelvforsørget) {
            return SluttberegningBarnebidragV2BeregningResultat(
                barnetErSelvforsørget = true,
                beregnetBeløp = null,
                resultatBeløp = null,
                grunnlagsreferanseListe = listOf(grunnlag.bpAndelUnderholdskostnadBeregningGrunnlag.referanse),
            )
        }

        // Hvis forpleiningen er lik eller høyere enn U skal det resultere i avslag og bidragsbeløp settes til null
        if (grunnlag.underholdskostnadBeregningGrunnlag.erDekketAvForpleining()) {
            return SluttberegningBarnebidragV2BeregningResultat(
                forpleiningDekkerUnderholdskostnaden = true,
                beregnetBeløp = null,
                resultatBeløp = null,
                grunnlagsreferanseListe = listOf(
                    grunnlag.underholdskostnadBeregningGrunnlag!!.referanse,
                    grunnlag.bpAndelUnderholdskostnadBeregningGrunnlag.referanse,
                ),
            )
        }

        // Hvis BPs andel av U ved delt bosted er under 50 % skal det resultere i avslag og bidragsbeløp settes til null
        if (erBpsAndelUnder50ProsentVedDeltBosted(
                grunnlag.bidragspliktigesAndelDeltBostedBeregningGrunnlag,
                grunnlag.bpAndelUnderholdskostnadBeregningGrunnlag,
            )
        ) {
            return SluttberegningBarnebidragV2BeregningResultat(
                bidragIkkeBeregnetDeltBosted = true,
                beregnetBeløp = null,
                resultatBeløp = null,
                grunnlagsreferanseListe = listOf(grunnlag.bidragspliktigesAndelDeltBostedBeregningGrunnlag!!.referanse),
            )
        }

        val erDeltBosted = grunnlag.bidragspliktigesAndelDeltBostedBeregningGrunnlag != null
        val bidragJustertForNettoBarnetilleggBP =
            grunnlag.bidragJustertForBPBarnetilleggBeregningGrunnlag.bidragJustertForNettoBarnetilleggBP
        val samværsfradrag = if (erDeltBosted) BigDecimal.ZERO else grunnlag.samværsfradragBeregningGrunnlag.beløp
        val beregnetBeløp = maxOf((bidragJustertForNettoBarnetilleggBP - samværsfradrag), BigDecimal.ZERO)
        val grunnlagsreferanseListe = listOfNotNull(
            grunnlag.bidragJustertForBPBarnetilleggBeregningGrunnlag.referanse,
            grunnlag.samværsfradragBeregningGrunnlag.referanse,
            grunnlag.bidragspliktigesAndelDeltBostedBeregningGrunnlag?.referanse,
        ) + begrensetRevurdering?.referanseListe.orEmpty()

        // Begrenset revurdering: når forskotteringsloven § 3 er eneste hjemmel kan bidraget ikke settes høyere enn forskuddet.
        // Sammenligningen gjøres etter avrunding til nærmeste tier.
        val løpendeForskudd = begrensetRevurdering?.løpendeForskudd?.avrundetMedNullDesimaler
        if (begrensetRevurdering != null && løpendeForskudd != null && begrensetRevurdering.erBegrensetTilForskudd &&
            beregnetBeløp.avrundetTilNærmesteTier > løpendeForskudd
        ) {
            return SluttberegningBarnebidragV2BeregningResultat(
                bidragJustertTilForskuddssats = true,
                beregnetBeløp = løpendeForskudd.avrundetMedToDesimaler,
                resultatBeløp = løpendeForskudd,
                løpendeForskudd = løpendeForskudd,
                grunnlagsreferanseListe = grunnlagsreferanseListe,
            )
        }

        return SluttberegningBarnebidragV2BeregningResultat(
            beregnetBeløp = beregnetBeløp.avrundetMedToDesimaler,
            resultatBeløp = beregnetBeløp.avrundetTilNærmesteTier,
            løpendeForskudd = løpendeForskudd,
            grunnlagsreferanseListe = grunnlagsreferanseListe,
        )
    }

    fun finnValutakurs(
        valutakursBeregningGrunnlag: ValutakursGrunnlagTilBeregning?,
        valutakodeFra: Valutakode,
        valutakodeTil: Valutakode,
    ): BigDecimal {
        if (valutakodeFra == valutakodeTil) {
            return BigDecimal.ONE
        }
        if (valutakursBeregningGrunnlag == null) {
            throw IllegalArgumentException("Ikke mulig å finne valutakurs for omregning mellom $valutakodeFra og $valutakodeTil")
        }
        return valutakursBeregningGrunnlag.valutakursListe
            .firstOrNull { it.valutakode1 == valutakodeFra && it.valutakode2 == valutakodeTil }
            ?.valutakurs ?: throw IllegalArgumentException("Ikke mulig å finne valutakurs for omregning mellom $valutakodeFra og $valutakodeTil")
    }
}

private fun BegrensetRevurderingBeregningGrunnlag.skalVidereføreLøpendeBidrag() = (!harHjemmelForskudd && !harHjemmelBarnetillegg && !harHjemmelForholdsmessigFordeling) ||
    (erBegrensetTilForskudd && løpendeBidrag != null && løpendeForskudd != null && løpendeBidrag > løpendeForskudd)

// Ved delt bosted betaler BP bare for den delen av andelen som er over 50 %. Er BPs andel under 50 %, gir perioden avslag.
// Ved nøyaktig 50 % blir bidraget 0, men perioden gir ikke avslag.
private fun erBpsAndelUnder50ProsentVedDeltBosted(
    andelDeltBosted: BidragspliktigesAndelDeltBostedDelberegningBeregningGrunnlag?,
    bpAndelUnderholdskostnad: BpAndelUnderholdskostnadDelberegningBeregningGrunnlag,
) = andelDeltBosted != null && bpAndelUnderholdskostnad.andelFaktor < BigDecimal("0.5")

// U er 0 etter at forpleiningen er trukket fra (se UnderholdskostnadBeregning), altså er forpleiningen lik eller høyere enn U.
private fun UnderholdskostnadDelberegningBeregningGrunnlag?.erDekketAvForpleining() = this != null && (forpleining ?: BigDecimal.ZERO) > BigDecimal.ZERO && beløp.signum() <= 0
