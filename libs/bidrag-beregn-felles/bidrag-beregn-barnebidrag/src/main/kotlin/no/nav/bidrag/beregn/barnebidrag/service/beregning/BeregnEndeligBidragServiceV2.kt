package no.nav.bidrag.beregn.barnebidrag.service.beregning

import com.fasterxml.jackson.databind.node.POJONode
import no.nav.bidrag.beregn.barnebidrag.beregning.EndeligBidragBeregningV2
import no.nav.bidrag.beregn.barnebidrag.bo.AndelAvBidragsevneBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.AndelAvBidragsevneDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.AndelAvBidragsevnePeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.AndelAvBidragsevnePeriodeResultat
import no.nav.bidrag.beregn.barnebidrag.bo.BarnetilleggDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BegrensetRevurderingBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BegrensetRevurderingV2PeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BeløpshistorikkPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragJustertForBPBarnetilleggBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragJustertForBPBarnetilleggDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragJustertForBPBarnetilleggPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragJustertForBPBarnetilleggPeriodeResultat
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingLøpendeBidragBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingLøpendeBidragDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingLøpendeBidragPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingLøpendeBidragPeriodeResultat
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingPeriodeResultat
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingPrivatAvtaleBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingPrivatAvtaleDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingPrivatAvtalePeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingPrivatAvtalePeriodeResultat
import no.nav.bidrag.beregn.barnebidrag.bo.BidragsevneDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragspliktigesAndelDeltBostedBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragspliktigesAndelDeltBostedDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragspliktigesAndelDeltBostedPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragspliktigesAndelDeltBostedPeriodeResultat
import no.nav.bidrag.beregn.barnebidrag.bo.BpAndelUnderholdskostnadDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.DeltBostedBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.Evne25ProsentAvInntektBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.Evne25ProsentAvInntektDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.Evne25ProsentAvInntektPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.Evne25ProsentAvInntektPeriodeResultat
import no.nav.bidrag.beregn.barnebidrag.bo.ForholdsmessigFordelingHjemmelGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.ForskuddBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.IndeksreguleringPrivatAvtaleDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.LøpendeBidragTilFordelingBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.LøpendeBidragUtenHjemmelBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SamværsfradragDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SluttberegningBarnebidragV2BeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SluttberegningBarnebidragV2PeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SluttberegningBarnebidragV2PeriodeResultat
import no.nav.bidrag.beregn.barnebidrag.bo.SumBidragTilFordelingBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SumBidragTilFordelingDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SumBidragTilFordelingPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SumBidragTilFordelingPeriodeResultat
import no.nav.bidrag.beregn.barnebidrag.bo.SøknadsbarnetBorHosBpGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.UnderholdskostnadDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.mapper.EndeligBidragMapperV2
import no.nav.bidrag.beregn.core.service.BeregnService
import no.nav.bidrag.domene.enums.behandling.HjemmelEgetTiltak
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.person.Bostatuskode
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.beregning.felles.BeregnGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningAndelAvBidragsevne
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragJustertForBPBarnetillegg
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragTilFordeling
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragTilFordelingLøpendeBidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragTilFordelingPrivatAvtale
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragspliktigesAndelDeltBosted
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningEvne25ProsentAvInntekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningSamværsfradrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningSumBidragTilFordeling
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.SluttberegningBarnebidragV2
import no.nav.bidrag.transport.behandling.felles.grunnlag.ValutakursGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.bidragspliktig
import no.nav.bidrag.transport.behandling.felles.grunnlag.filtrerOgKonverterBasertPåEgenReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.hentPersonMedReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.opprettDelberegningreferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.opprettSluttberegningreferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.personObjekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.tilInnholdMedReferanse
import java.math.BigDecimal
import java.time.YearMonth

internal object BeregnEndeligBidragServiceV2 : BeregnService() {

    fun delberegningEndeligBidrag(
        beregningsperiode: ÅrMånedsperiode,
        grunnlagSøknadsbarnListe: List<BeregnGrunnlagJustert>,
        grunnlagLøpendeBidragListe: List<BeregnGrunnlagJustert>,
        grunnlagPrivatAvtaleListe: List<BeregnGrunnlagJustert>,
        grunnlagValutakursListe: List<GrunnlagDto> = emptyList(),
        vedtaksmåned: YearMonth? = null,
        grunnlagOpprinneligBeregningListe: List<GrunnlagDto> = emptyList(),
    ): List<BeregnGrunnlagJustert> {
        // Søknadsbarn: Kaller delberegning Bidragspliktiges andel delt bosted
        val grunnlagMedDeltBostedListe = grunnlagSøknadsbarnListe.map { beregnGrunnlag ->
            val delberegningBidragspliktigesAndelDeltBosted = delberegningBidragspliktigesAndelDeltBosted(
                mottattGrunnlag = beregnGrunnlag.beregnGrunnlag,
                åpenSluttperiode = beregnGrunnlag.åpenSluttperiode,
                virkningFraPeriode = beregnGrunnlag.virkningFraPeriode,
            )
            beregnGrunnlag.utvidMedNyeGrunnlag(delberegningBidragspliktigesAndelDeltBosted)
        }

        // Uten begrenset revurdering er det ingen begrensning til forskuddet, og delberegningene gjøres én gang. Med begrenset revurdering
        // avgjør den første beregningen hvilke hjemler som gjelder. Deretter vurderes evnen på nytt, der bidrag med forskuddet som eneste
        // hjemmel teller med forskuddet. Har BP ikke evne, fordeles evnen etter de beregnede bidragene.
        val grunnlagUtenBegrensningListe = delberegningerFørSluttberegning(
            beregningsperiode = beregningsperiode,
            grunnlagSøknadsbarnListe = grunnlagMedDeltBostedListe,
            grunnlagLøpendeBidragListe = grunnlagLøpendeBidragListe,
            grunnlagPrivatAvtaleListe = grunnlagPrivatAvtaleListe,
            grunnlagValutakursListe = grunnlagValutakursListe,
        )
        val forholdsmessigFordelingHjemmel = finnForholdsmessigFordelingHjemmel(beregningsperiode, grunnlagUtenBegrensningListe, vedtaksmåned)
        var utvidetGrunnlagSøknadsbarnListe = if (forholdsmessigFordelingHjemmel == null) {
            grunnlagUtenBegrensningListe
        } else {
            delberegningerFørSluttberegning(
                beregningsperiode = beregningsperiode,
                grunnlagSøknadsbarnListe = grunnlagMedDeltBostedListe,
                grunnlagLøpendeBidragListe = grunnlagLøpendeBidragListe,
                grunnlagPrivatAvtaleListe = grunnlagPrivatAvtaleListe,
                grunnlagValutakursListe = grunnlagValutakursListe,
                forholdsmessigFordelingHjemmel = forholdsmessigFordelingHjemmel,
            )
        }

        // Søknadsbarn: Kaller sluttberegning barnebidrag
        utvidetGrunnlagSøknadsbarnListe = utvidetGrunnlagSøknadsbarnListe.map { beregnGrunnlag ->
            val sluttberegningBarnebidrag = sluttberegningBarnebidrag(
                mottattGrunnlag = beregnGrunnlag.beregnGrunnlag,
                åpenSluttperiode = beregnGrunnlag.åpenSluttperiode,
                virkningFraPeriode = beregnGrunnlag.virkningFraPeriode,
                forholdsmessigFordelingHjemmel = forholdsmessigFordelingHjemmel,
                erRevurderingsbarn = !beregnGrunnlag.erDelAvOpprinneligBehandling,
                grunnlagOpprinneligBeregningListe = grunnlagOpprinneligBeregningListe,
            )
            beregnGrunnlag.utvidMedNyeGrunnlag(sluttberegningBarnebidrag)
        }

        return utvidetGrunnlagSøknadsbarnListe
    }

    // Delberegningene fra bidrag til fordeling til og med bidrag justert for BP barnetillegg. forholdsmessigFordelingHjemmel er bare satt når
    // bidrag med forskuddet som eneste hjemmel skal telle med forskuddet når evnen vurderes.
    private fun delberegningerFørSluttberegning(
        beregningsperiode: ÅrMånedsperiode,
        grunnlagSøknadsbarnListe: List<BeregnGrunnlagJustert>,
        grunnlagLøpendeBidragListe: List<BeregnGrunnlagJustert>,
        grunnlagPrivatAvtaleListe: List<BeregnGrunnlagJustert>,
        grunnlagValutakursListe: List<GrunnlagDto>,
        forholdsmessigFordelingHjemmel: ForholdsmessigFordelingHjemmelGrunnlag? = null,
    ): List<BeregnGrunnlagJustert> {
        // Søknadsbarn: Kaller delberegning Bidrag til fordeling
        var utvidetGrunnlagSøknadsbarnListe = grunnlagSøknadsbarnListe.map { beregnGrunnlag ->
            val delberegningBidragTilFordeling = delberegningBidragTilFordeling(
                mottattGrunnlag = beregnGrunnlag.beregnGrunnlag,
                åpenSluttperiode = beregnGrunnlag.åpenSluttperiode,
                virkningFraPeriode = beregnGrunnlag.virkningFraPeriode,
                forholdsmessigFordelingHjemmel = forholdsmessigFordelingHjemmel,
                skalBegrensesTilForskudd = forholdsmessigFordelingHjemmel != null && beregnGrunnlag.erDelAvOpprinneligBehandling,
                erRevurderingsbarnUtenEgenHjemmel = !beregnGrunnlag.erDelAvOpprinneligBehandling &&
                    forholdsmessigFordelingHjemmel?.erAlleOpprinneligeBarnBegrensetRevurdering == true,
            )
            beregnGrunnlag.utvidMedNyeGrunnlag(delberegningBidragTilFordeling)
        }

        // Løpende bidrag: Kaller delberegning Bidrag til fordeling løpende bidrag
        val utvidetGrunnlagLøpendeBidragListe = grunnlagLøpendeBidragListe.map { beregnGrunnlag ->
            val delberegningBidragTilFordelingLøpendeBidrag = delberegningBidragTilFordelingLøpendeBidrag(
                mottattGrunnlag = beregnGrunnlag.beregnGrunnlag,
                valutakursGrunnlagListe = grunnlagValutakursListe,
                åpenSluttperiode = false, // Må alltid være false for å unngå at evt. nytt bidrag overstyres av løpende bidrag
            )
            beregnGrunnlag.utvidMedNyeGrunnlag(delberegningBidragTilFordelingLøpendeBidrag)
        }

        // Privat avtale: Kaller delberegning Bidrag til fordeling privat avtale
        val utvidetGrunnlagPrivatAvtaleListe = grunnlagPrivatAvtaleListe.map { beregnGrunnlag ->
            val delberegningBidragTilFordelingPrivatAvtale = delberegningBidragTilFordelingPrivatAvtale(
                mottattGrunnlag = beregnGrunnlag.beregnGrunnlag,
                valutakursGrunnlagListe = grunnlagValutakursListe,
                åpenSluttperiode = false, // Må alltid være false for å unngå at evt. nytt bidrag overstyres av privat avtale
            )
            beregnGrunnlag.utvidMedNyeGrunnlag(delberegningBidragTilFordelingPrivatAvtale)
        }

        // Søknadsbarn, løpende bidrag og privat avtale: Kaller delberegning Sum bidrag til fordeling
        val sumBidragTilFordelingGrunnlagListe = delberegningSumBidragTilFordeling(
            beregningsperiode = beregningsperiode,
            mottattGrunnlagListe =
            utvidetGrunnlagSøknadsbarnListe.map { it.beregnGrunnlag } + utvidetGrunnlagLøpendeBidragListe.map { it.beregnGrunnlag } +
                utvidetGrunnlagPrivatAvtaleListe.map { it.beregnGrunnlag },
            åpenSluttperiode = true, // Settes til true fordi den potensielt involverer flere barn
        )
        utvidetGrunnlagSøknadsbarnListe = utvidetGrunnlagSøknadsbarnListe.map { beregnGrunnlag ->
            beregnGrunnlag.utvidMedNyeGrunnlag(
                sumBidragTilFordelingGrunnlagListe +
                    utvidetGrunnlagLøpendeBidragListe.flatMap { it.beregnGrunnlag.grunnlagListe } +
                    utvidetGrunnlagPrivatAvtaleListe.flatMap { it.beregnGrunnlag.grunnlagListe },
            )
        }

        // Søknadsbarn: Kaller delberegning Evne 25 prosent av inntekt
        utvidetGrunnlagSøknadsbarnListe = utvidetGrunnlagSøknadsbarnListe.map { beregnGrunnlag ->
            val delberegningEvne25ProsentAvInntekt = delberegningEvne25ProsentAvInntekt(
                mottattGrunnlag = beregnGrunnlag.beregnGrunnlag,
                åpenSluttperiode = beregnGrunnlag.åpenSluttperiode,
                virkningFraPeriode = beregnGrunnlag.virkningFraPeriode,
            )
            beregnGrunnlag.utvidMedNyeGrunnlag(delberegningEvne25ProsentAvInntekt)
        }

        // Søknadsbarn: Kaller delberegning Andel av bidragsevne
        utvidetGrunnlagSøknadsbarnListe = utvidetGrunnlagSøknadsbarnListe.map { beregnGrunnlag ->
            val delberegningAndelAvBidragsevne = delberegningAndelAvBidragsevne(
                mottattGrunnlag = beregnGrunnlag.beregnGrunnlag,
                åpenSluttperiode = beregnGrunnlag.åpenSluttperiode,
                virkningFraPeriode = beregnGrunnlag.virkningFraPeriode,
            )
            beregnGrunnlag.utvidMedNyeGrunnlag(delberegningAndelAvBidragsevne)
        }

        // Søknadsbarn: Kaller delberegning Bidrag justert for BP barnetillegg
        utvidetGrunnlagSøknadsbarnListe = utvidetGrunnlagSøknadsbarnListe.map { beregnGrunnlag ->
            val delberegningBidragJustertForBPBarnetillegg = delberegningBidragJustertForBPBarnetillegg(
                mottattGrunnlag = beregnGrunnlag.beregnGrunnlag,
                åpenSluttperiode = beregnGrunnlag.åpenSluttperiode,
                virkningFraPeriode = beregnGrunnlag.virkningFraPeriode,
            )
            beregnGrunnlag.utvidMedNyeGrunnlag(delberegningBidragJustertForBPBarnetillegg)
        }

        return utvidetGrunnlagSøknadsbarnListe
    }

    // Gir null når ingen av barna i opprinnelig behandling er tatt opp som begrenset revurdering. Da er det søknadene som gir hjemmel til å
    // endre bidragene, og forholdsmessig fordeling trenger ingen egen vurdering av hjemmel.
    private fun finnForholdsmessigFordelingHjemmel(
        beregningsperiode: ÅrMånedsperiode,
        grunnlagSøknadsbarnListe: List<BeregnGrunnlagJustert>,
        månedVedtaketFattes: YearMonth? = null,
    ): ForholdsmessigFordelingHjemmelGrunnlag? {
        val begrensetRevurderingPerOpprinneligBarn = grunnlagSøknadsbarnListe
            .filter { it.erDelAvOpprinneligBehandling }
            .map { it.beregnGrunnlag.søknadsbarnReferanse to EndeligBidragMapperV2.mapBegrensetRevurdering(it.beregnGrunnlag) }
        if (begrensetRevurderingPerOpprinneligBarn.none { it.second != null }) return null

        // Evnen vurderes i måneden vedtaket fattes. Er måneden ikke oppgitt, eller starter beregningsperioden senere, brukes siste måned
        // av beregningsperioden. Slutter beregningsperioden før måneden vedtaket fattes, løper det ikke bidrag for søknadsbarna på
        // vedtakstidspunktet, og da er det heller ingen evnesprekk.
        // En åpen beregningsperiode har ingen slutt, og kan derfor ikke være opphørt.
        val beregningsperiodeTil = beregningsperiode.til
        val erOpphørtFørVedtakstidspunkt =
            månedVedtaketFattes != null && beregningsperiodeTil != null && !månedVedtaketFattes.isBefore(beregningsperiodeTil)
        val månedForEvnevurdering = månedVedtaketFattes
            ?.takeIf { !it.isBefore(beregningsperiode.fom) && (beregningsperiodeTil == null || it.isBefore(beregningsperiodeTil)) }
            ?: (beregningsperiodeTil ?: YearMonth.now()).minusMonths(1)
        val vedtaksmåned = ÅrMånedsperiode(månedForEvnevurdering, månedForEvnevurdering.plusMonths(1))
        val grunnlagAlleBarn = grunnlagSøknadsbarnListe.flatMap { it.beregnGrunnlag.grunnlagListe }.distinctBy { it.referanse }

        val bidragTilFordelingListe = grunnlagAlleBarn
            .filtrerOgKonverterBasertPåEgenReferanse<DelberegningBidragTilFordeling>(Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING)
            .filter { it.innhold.periode.inneholder(vedtaksmåned) }
        // Bare bidrag over 0 er bidrag BP betaler. Samværsfradraget gjør ikke et bidrag på 0 til et bidrag BP betaler.
        val antallLøpendeBidrag = grunnlagAlleBarn
            .filtrerOgKonverterBasertPåEgenReferanse<DelberegningBidragTilFordelingLøpendeBidrag>(
                Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG,
            )
            .count {
                it.innhold.periode.inneholder(vedtaksmåned) &&
                    it.innhold.bidragTilFordeling - (it.innhold.samværsfradrag ?: BigDecimal.ZERO) > BigDecimal.ZERO
            }
        val antallPrivatAvtale = grunnlagAlleBarn
            .filtrerOgKonverterBasertPåEgenReferanse<DelberegningBidragTilFordelingPrivatAvtale>(
                Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_PRIVAT_AVTALE,
            )
            .count { it.innhold.periode.inneholder(vedtaksmåned) && it.innhold.indeksregulertBeløp > BigDecimal.ZERO }

        // Bidrag som har forskuddet som eneste hjemmel kan ikke settes høyere enn forskuddet, og teller derfor ikke med mer enn forskuddet
        // (pluss samværsfradraget, som trekkes fra til slutt) når evnen vurderes. Er det løpende bidraget høyere enn forskuddet, løper det
        // videre uendret, og da teller det løpende bidraget. Det samme gjelder et bidrag uten egen hjemmel når partene ikke er varslet om
        // barnelova § 75: det kan ikke endres, og teller med det løpende bidraget. Når alle barna i opprinnelig behandling er tatt opp som
        // begrenset revurdering, gjelder det også revurderingsbarna.
        val begrensetRevurderingPerRevurderingsbarn =
            if (begrensetRevurderingPerOpprinneligBarn.all { it.second != null }) {
                grunnlagSøknadsbarnListe
                    .filter { !it.erDelAvOpprinneligBehandling }
                    .map { it.beregnGrunnlag.søknadsbarnReferanse to EndeligBidragMapperV2.mapBegrensetRevurderingRevurderingsbarn(it.beregnGrunnlag) }
            } else {
                emptyList()
            }
        val begrensetRevurderingPerBarn = begrensetRevurderingPerOpprinneligBarn + begrensetRevurderingPerRevurderingsbarn

        // Samværsfradraget trekkes fra til slutt, og regnes derfor med i beløpet evnen skal dekke. Ved delt bosted er det ikke samværsfradrag.
        fun samværsfradragIVedtaksmåneden(søknadsbarnReferanse: String): BigDecimal {
            val erDeltBosted = grunnlagAlleBarn
                .filtrerOgKonverterBasertPåEgenReferanse<DelberegningBidragspliktigesAndelDeltBosted>(
                    Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_ANDEL_DELT_BOSTED,
                )
                .any { it.gjelderBarnReferanse == søknadsbarnReferanse && it.innhold.periode.inneholder(vedtaksmåned) }
            if (erDeltBosted) return BigDecimal.ZERO
            return grunnlagAlleBarn
                .filtrerOgKonverterBasertPåEgenReferanse<DelberegningSamværsfradrag>(Grunnlagstype.DELBEREGNING_SAMVÆRSFRADRAG)
                .firstOrNull { it.gjelderBarnReferanse == søknadsbarnReferanse && it.innhold.periode.inneholder(vedtaksmåned) }
                ?.innhold?.beløp ?: BigDecimal.ZERO
        }

        // Løpende bidrag som løper videre uendret for barn der perioden ellers gir avslag, og som derfor mangler bidrag til fordeling
        val videreførteBidragUtenFordeling = begrensetRevurderingPerBarn.mapNotNull { (søknadsbarnReferanse, begrensetRevurdering) ->
            val hjemmel = begrensetRevurdering?.tilBeregningGrunnlag(vedtaksmåned)
            val løpendeBidrag = hjemmel?.løpendeBidrag
            val manglerBidragTilFordeling = bidragTilFordelingListe.none { it.gjelderBarnReferanse == søknadsbarnReferanse }
            val løperVidereUendret = hjemmel != null && løpendeBidrag != null && løpendeBidrag > BigDecimal.ZERO && !hjemmel.harHjemmelBarnetillegg &&
                if (hjemmel.harHjemmelForskudd) {
                    løpendeBidrag > hjemmel.løpendeForskudd!!
                } else {
                    !begrensetRevurdering.erVarsletOmForholdsmessigFordeling(vedtaksmåned)
                }
            if (manglerBidragTilFordeling && løperVidereUendret) {
                søknadsbarnReferanse to løpendeBidrag!! + samværsfradragIVedtaksmåneden(søknadsbarnReferanse)
            } else {
                null
            }
        }.toMap()
        val reduksjonTilForskudd = begrensetRevurderingPerBarn.sumOf { (søknadsbarnReferanse, begrensetRevurdering) ->
            val hjemmel = begrensetRevurdering?.tilBeregningGrunnlag(vedtaksmåned)
            val løpendeForskudd = hjemmel?.løpendeForskudd
            val bidragTilFordeling = bidragTilFordelingListe.firstOrNull { it.gjelderBarnReferanse == søknadsbarnReferanse }?.innhold?.bidragTilFordeling
            val erUtenHjemmelOgVarsel = hjemmel != null && !hjemmel.harHjemmelForskudd && !hjemmel.harHjemmelBarnetillegg &&
                !begrensetRevurdering.erVarsletOmForholdsmessigFordeling(vedtaksmåned)
            if (hjemmel == null || hjemmel.harHjemmelBarnetillegg) {
                BigDecimal.ZERO
            } else if (bidragTilFordeling == null) {
                // Perioden gir avslag, men et løpende bidrag som løper videre uendret betales fortsatt av BP
                -(videreførteBidragUtenFordeling[søknadsbarnReferanse] ?: BigDecimal.ZERO)
            } else if (!erUtenHjemmelOgVarsel && (løpendeForskudd == null || !hjemmel.harHjemmelForskudd)) {
                BigDecimal.ZERO
            } else {
                val samværsfradrag = samværsfradragIVedtaksmåneden(søknadsbarnReferanse)
                val videreførtLøpendeBidrag = hjemmel.løpendeBidrag?.takeIf { erUtenHjemmelOgVarsel || it > løpendeForskudd }
                if (videreførtLøpendeBidrag != null) {
                    bidragTilFordeling - (videreførtLøpendeBidrag + samværsfradrag)
                } else if (erUtenHjemmelOgVarsel) {
                    // Det løper ikke noe bidrag for barnet, og BP betaler da ikke noe for barnet
                    bidragTilFordeling
                } else {
                    maxOf(bidragTilFordeling - (løpendeForskudd!! + samværsfradrag), BigDecimal.ZERO)
                }
            }
        }

        // Barn uten egen hjemmel, uten varsel om barnelova § 75 og uten løpende bidrag: BP betaler ikke bidrag for disse barna
        val barnUtenBidrag = begrensetRevurderingPerBarn.filter { (_, begrensetRevurdering) ->
            val hjemmel = begrensetRevurdering?.tilBeregningGrunnlag(vedtaksmåned)
            hjemmel != null && hjemmel.løpendeBidrag == null && !hjemmel.harHjemmelForskudd && !hjemmel.harHjemmelBarnetillegg &&
                !begrensetRevurdering.erVarsletOmForholdsmessigFordeling(vedtaksmåned)
        }.map { it.first }.toSet()
        // Løpende bidrag som løper videre uendret for barn som har bidrag til fordeling
        val videreførteBidragMedFordeling = begrensetRevurderingPerBarn.mapNotNull { (søknadsbarnReferanse, begrensetRevurdering) ->
            val hjemmel = begrensetRevurdering?.tilBeregningGrunnlag(vedtaksmåned)
            val løpendeBidrag = hjemmel?.løpendeBidrag
            val løperVidereUendret = hjemmel != null && løpendeBidrag != null && !hjemmel.harHjemmelBarnetillegg &&
                if (hjemmel.harHjemmelForskudd) {
                    løpendeBidrag > hjemmel.løpendeForskudd!!
                } else {
                    !begrensetRevurdering.erVarsletOmForholdsmessigFordeling(vedtaksmåned)
                }
            if (løperVidereUendret && søknadsbarnReferanse !in videreførteBidragUtenFordeling) søknadsbarnReferanse to løpendeBidrag!! else null
        }.toMap()
        // Et bidrag på 0 etter samværsfradraget, for eksempel ved delt bosted med BPs andel av U på nøyaktig 50 %, er heller ikke et
        // bidrag BP betaler. For et bidrag som løper videre uendret er det det løpende bidraget som teller.
        val antallBarnMedBidrag = bidragTilFordelingListe.count {
            val videreførtBidrag = videreførteBidragMedFordeling[it.gjelderBarnReferanse]
            if (videreførtBidrag != null) {
                videreførtBidrag > BigDecimal.ZERO
            } else {
                it.innhold.nettoBidragEtterBarnetilleggBM > BigDecimal.ZERO && it.gjelderBarnReferanse !in barnUtenBidrag
            }
        }

        // Summen og evnen er de samme for alle barna
        val andelAvBidragsevne = grunnlagAlleBarn
            .filtrerOgKonverterBasertPåEgenReferanse<DelberegningAndelAvBidragsevne>(Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE)
            .firstOrNull { it.innhold.periode.inneholder(vedtaksmåned) }
            ?.innhold

        return ForholdsmessigFordelingHjemmelGrunnlag(
            erEvnesprekkPåVedtakstidspunkt = !erOpphørtFørVedtakstidspunkt && andelAvBidragsevne != null &&
                andelAvBidragsevne.evneJustertForPrioriterteBidrag <
                andelAvBidragsevne.sumBidragTilFordelingJustertForPrioriterteBidrag - reduksjonTilForskudd,
            betalerBidragForFlereBarnPåVedtakstidspunkt =
            antallBarnMedBidrag + videreførteBidragUtenFordeling.size + antallLøpendeBidrag + antallPrivatAvtale > 1,
            begrensetRevurderingOpprinneligeBarnListe = begrensetRevurderingPerOpprinneligBarn.map { it.second },
        )
    }

    fun delberegningBidragspliktigesAndelDeltBosted(
        mottattGrunnlag: BeregnGrunnlag,
        åpenSluttperiode: Boolean = true,
        virkningFraPeriode: YearMonth? = null,
    ): List<GrunnlagDto> {
        // Mapper ut grunnlag som skal brukes for å beregne bidragspliktiges andel delt bosted
        val bidragspliktigesAndelDeltBostedPeriodeGrunnlag = EndeligBidragMapperV2.mapBidragspliktigesAndelDeltBostedGrunnlag(
            mottattGrunnlag = mottattGrunnlag,
        )

        // Lager liste over bruddperioder
        val bruddPeriodeListe = lagBruddPeriodeListeBidragspliktigesAndelDeltBosted(
            grunnlagListe = bidragspliktigesAndelDeltBostedPeriodeGrunnlag,
            beregningsperiode = mottattGrunnlag.periode,
            virkningFraPeriode = virkningFraPeriode,
        )

        val bidragspliktigesAndelDeltBostedBeregningResultatListe = mutableListOf<BidragspliktigesAndelDeltBostedPeriodeResultat>()

        // Løper gjennom hver bruddperiode og beregner bidragspliktiges andel delt bosted
        bruddPeriodeListe.forEach { bruddPeriode ->
            val bidragspliktigesAndelDeltBostedBeregningGrunnlag =
                lagBidragspliktigesAndelDeltBostedBeregningGrunnlag(
                    bidragspliktigesAndelDeltBostedPeriodeGrunnlag = bidragspliktigesAndelDeltBostedPeriodeGrunnlag,
                    bruddPeriode = bruddPeriode,
                )
            val resultat = EndeligBidragBeregningV2.beregnBidragspliktigesAndelDeltBosted(bidragspliktigesAndelDeltBostedBeregningGrunnlag)
            if (resultat.bpAndelAvUVedDeltBostedFaktor != null) {
                bidragspliktigesAndelDeltBostedBeregningResultatListe.add(
                    BidragspliktigesAndelDeltBostedPeriodeResultat(
                        periode = bruddPeriode,
                        resultat = resultat,
                    ),
                )
            }
        }

        // Setter til-periode i siste element til null hvis det ikke allerede er det og åpenSluttperiode er true
        if (bidragspliktigesAndelDeltBostedBeregningResultatListe.isNotEmpty()) {
            val sisteElement = bidragspliktigesAndelDeltBostedBeregningResultatListe.last()
            if (sisteElement.periode.til?.equals(mottattGrunnlag.periode.til) == true && åpenSluttperiode) {
                val oppdatertSisteElement = sisteElement.copy(periode = sisteElement.periode.copy(til = null))
                bidragspliktigesAndelDeltBostedBeregningResultatListe[bidragspliktigesAndelDeltBostedBeregningResultatListe.size - 1] =
                    oppdatertSisteElement
            }
        }

        // Mapper ut grunnlag som er brukt i beregningen (mottatte grunnlag og sjabloner)
        val resultatGrunnlagListe = mapDelberegningResultatGrunnlag(
            grunnlagReferanseListe = bidragspliktigesAndelDeltBostedBeregningResultatListe
                .flatMap { it.resultat.grunnlagsreferanseListe }
                .distinct(),
            mottattGrunnlag = mottattGrunnlag,
            sjablonGrunnlag = emptyList(),
        )

        // Mapper ut grunnlag for delberegning bidragspliktiges andel delt bosted
        resultatGrunnlagListe.addAll(
            mapDelberegningBidragspliktigesAndelDeltBosted(
                bidragspliktigesAndelDeltBostedPeriodeResultatListe = bidragspliktigesAndelDeltBostedBeregningResultatListe,
                mottattGrunnlag = mottattGrunnlag,
            ),
        )

        // Mapper ut grunnlag for Person-objekter som er brukt
        resultatGrunnlagListe.addAll(
            mapPersonobjektGrunnlag(
                resultatGrunnlagListe = resultatGrunnlagListe,
                personobjektGrunnlagListe = mottattGrunnlag.grunnlagListe,
            ),
        )

        return slåSammenLikeObjekter(
            grunnlagsliste = resultatGrunnlagListe.distinctBy { it.referanse }.sortedBy { it.referanse },
            grunnlagstype = Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_ANDEL_DELT_BOSTED,
            utvidPeriodeTil = ::utvidBidragspliktigesAndelDeltBostedPeriodeTil,
        )
    }

    // Spesifikk implementasjon for å utvide periode for DelberegningBidragspliktigesAndelDeltBosted. Slår sammen fra-periode fra forrige objekt og
    // til-periode fra nåværende objekt og beholder resten av innholdet fra forrige objekt.
    private fun utvidBidragspliktigesAndelDeltBostedPeriodeTil(forrigeGrunnlag: GrunnlagDto, nåværendeGrunnlag: GrunnlagDto): GrunnlagDto {
        val forrigeBidragspliktigesAndelDeltBosted = forrigeGrunnlag.tilInnholdMedReferanse<DelberegningBidragspliktigesAndelDeltBosted>()
        val nåværendeBidragspliktigesAndelDeltBosted = nåværendeGrunnlag.tilInnholdMedReferanse<DelberegningBidragspliktigesAndelDeltBosted>()

        val utvidetPeriode = forrigeBidragspliktigesAndelDeltBosted.innhold.periode.copy(
            til = nåværendeBidragspliktigesAndelDeltBosted.innhold.periode.til,
        )
        val utvidetInnhold = forrigeBidragspliktigesAndelDeltBosted.innhold.copy(periode = utvidetPeriode)

        return forrigeGrunnlag.copy(innhold = POJONode(utvidetInnhold))
    }

    fun delberegningBidragTilFordeling(
        mottattGrunnlag: BeregnGrunnlag,
        åpenSluttperiode: Boolean = true,
        virkningFraPeriode: YearMonth? = null,
        forholdsmessigFordelingHjemmel: ForholdsmessigFordelingHjemmelGrunnlag? = null,
        skalBegrensesTilForskudd: Boolean = false,
        erRevurderingsbarnUtenEgenHjemmel: Boolean = false,
    ): List<GrunnlagDto> {
        // Mapper ut grunnlag som skal brukes for å beregne bidrag til fordeling
        val bidragTilFordelingPeriodeGrunnlag = EndeligBidragMapperV2.mapBidragTilFordelingGrunnlag(
            mottattGrunnlag = mottattGrunnlag,
        ).copy(
            begrensetRevurderingPeriodeGrunnlag =
            when {
                erRevurderingsbarnUtenEgenHjemmel -> EndeligBidragMapperV2.mapBegrensetRevurderingRevurderingsbarn(mottattGrunnlag)
                skalBegrensesTilForskudd -> EndeligBidragMapperV2.mapBegrensetRevurdering(mottattGrunnlag)
                else -> null
            },
            forholdsmessigFordelingHjemmelGrunnlag = forholdsmessigFordelingHjemmel,
        )

        // Lager liste over bruddperioder
        val bruddPeriodeListe = lagBruddPeriodeListeBidragTilFordeling(
            grunnlagListe = bidragTilFordelingPeriodeGrunnlag,
            beregningsperiode = mottattGrunnlag.periode,
            virkningFraPeriode = virkningFraPeriode,
        )

        val bidragTilFordelingBeregningResultatListe = mutableListOf<BidragTilFordelingPeriodeResultat>()

        // Løper gjennom hver bruddperiode og beregner bidrag til fordeling
        bruddPeriodeListe.forEach { bruddPeriode ->
            val bidragTilFordelingBeregningGrunnlag =
                lagBidragTilFordelingBeregningGrunnlag(
                    bidragTilFordelingPeriodeGrunnlag = bidragTilFordelingPeriodeGrunnlag,
                    bruddPeriode = bruddPeriode,
                )
            bidragTilFordelingBeregningResultatListe.add(
                BidragTilFordelingPeriodeResultat(
                    periode = bruddPeriode,
                    resultat = EndeligBidragBeregningV2.beregnBidragTilFordeling(bidragTilFordelingBeregningGrunnlag),
                ),
            )
        }

        // Setter til-periode i siste element til null hvis det ikke allerede er det og åpenSluttperiode er true
        if (bidragTilFordelingBeregningResultatListe.isNotEmpty()) {
            val sisteElement = bidragTilFordelingBeregningResultatListe.last()
            if (sisteElement.periode.til?.equals(mottattGrunnlag.periode.til) == true && åpenSluttperiode) {
                val oppdatertSisteElement = sisteElement.copy(periode = sisteElement.periode.copy(til = null))
                bidragTilFordelingBeregningResultatListe[bidragTilFordelingBeregningResultatListe.size - 1] = oppdatertSisteElement
            }
        }

        // Mapper ut grunnlag for delberegning bidrag til fordeling
        // Filtrerer bort resultater med avslag for å unngå og dra med referanser til delberegninger som ikke skal brukes
        // Selve avslagshåndteringen skjer i sluttberegningen
        val resultatGrunnlagListe = mapDelberegningBidragTilFordeling(
            bidragTilFordelingPeriodeResultatListe = bidragTilFordelingBeregningResultatListe,
            mottattGrunnlag = mottattGrunnlag,
        )

        // Mapper ut grunnlag som er brukt i beregningen (mottatte grunnlag og sjabloner)
        // Skal bare mappe ut grunnlag som er referert av delberegningen (derfor gjøres mapping av delberegning først)
        resultatGrunnlagListe.addAll(
            mapDelberegningResultatGrunnlag(
                grunnlagReferanseListe = resultatGrunnlagListe
                    .flatMap { it.grunnlagsreferanseListe }
                    .distinct(),
                mottattGrunnlag = mottattGrunnlag,
                sjablonGrunnlag = emptyList(),
            ),
        )

        // Mapper ut grunnlag for Person-objekter som er brukt
        resultatGrunnlagListe.addAll(
            mapPersonobjektGrunnlag(
                resultatGrunnlagListe = resultatGrunnlagListe,
                personobjektGrunnlagListe = mottattGrunnlag.grunnlagListe,
            ),
        )

        // Returnerer resultatGrunnlagListe uten å gjøre sammenslåing av perioder med samme grunnlagsreferanse fordi det kan føre til at perioder
        // med opphør "midt inni" vil forsvinne (dvs. perioder slås sammen selv om det er opphold mellom dem)
        return resultatGrunnlagListe
    }

    fun delberegningSumBidragTilFordeling(
        beregningsperiode: ÅrMånedsperiode,
        mottattGrunnlagListe: List<BeregnGrunnlag>,
        åpenSluttperiode: Boolean = true,
    ): List<GrunnlagDto> {
        // Mapper ut grunnlag som skal brukes for å beregne sum bidrag til fordeling
        val sumBidragTilFordelingPeriodeGrunnlag = EndeligBidragMapperV2.mapSumBidragTilFordelingGrunnlag(
            beregningsperiode = beregningsperiode,
            mottattGrunnlagListe = mottattGrunnlagListe,
        )

        // Lager liste over bruddperioder
        val bruddPeriodeListe = lagBruddPeriodeListeSumBidragTilFordeling(
            beregningsperiode = beregningsperiode,
            grunnlagListe = sumBidragTilFordelingPeriodeGrunnlag,
        )

        val sumBidragTilFordelingBeregningResultatListe = mutableListOf<SumBidragTilFordelingPeriodeResultat>()

        // Løper gjennom hver bruddperiode og beregner sum bidrag til fordeling
        bruddPeriodeListe.forEach { bruddPeriode ->
            val sumBidragTilFordelingBeregningGrunnlag =
                lagSumBidragTilFordelingBeregningGrunnlag(
                    sumBidragTilFordelingPeriodeGrunnlag = sumBidragTilFordelingPeriodeGrunnlag,
                    bruddPeriode = bruddPeriode,
                    grunnlagListe = mottattGrunnlagListe.flatMap { it.grunnlagListe },
                )
            sumBidragTilFordelingBeregningResultatListe.add(
                SumBidragTilFordelingPeriodeResultat(
                    periode = bruddPeriode,
                    resultat = EndeligBidragBeregningV2.beregnSumBidragTilFordeling(sumBidragTilFordelingBeregningGrunnlag),
                ),
            )
        }

        // Setter til-periode i siste element til null hvis det ikke allerede er det og åpenSluttperiode er true
        if (sumBidragTilFordelingBeregningResultatListe.isNotEmpty()) {
            val sisteElement = sumBidragTilFordelingBeregningResultatListe.last()
            if (sisteElement.periode.til?.equals(beregningsperiode.til) == true && åpenSluttperiode) {
                val oppdatertSisteElement = sisteElement.copy(periode = sisteElement.periode.copy(til = null))
                sumBidragTilFordelingBeregningResultatListe[sumBidragTilFordelingBeregningResultatListe.size - 1] = oppdatertSisteElement
            }
        }

        // Mapper ut grunnlag som er brukt i beregningen (mottatte grunnlag og sjabloner)
        val resultatGrunnlagListe = mapDelberegningResultatGrunnlag(
            grunnlagReferanseListe = sumBidragTilFordelingBeregningResultatListe
                .flatMap { it.resultat.grunnlagsreferanseListe }
                .distinct(),
            mottattGrunnlag = mottattGrunnlagListe.flatMap { it.grunnlagListe },
            sjablonGrunnlag = emptyList(),
        )

        // Mapper ut grunnlag for delberegning sum bidrag til fordeling
        resultatGrunnlagListe.addAll(
            mapDelberegningSumBidragTilFordeling(
                sumBidragTilFordelingPeriodeResultatListe = sumBidragTilFordelingBeregningResultatListe,
                bidragspliktigReferanse = mottattGrunnlagListe[0].grunnlagListe.bidragspliktig?.referanse,
            ),
        )

        // Mapper ut grunnlag for Person-objekter som er brukt
        resultatGrunnlagListe.addAll(
            mapPersonobjektGrunnlag(
                resultatGrunnlagListe = resultatGrunnlagListe,
                personobjektGrunnlagListe = mottattGrunnlagListe.flatMap { it.grunnlagListe },
            ),
        )

        return slåSammenLikeObjekter(
            grunnlagsliste = resultatGrunnlagListe.distinctBy { it.referanse }.sortedBy { it.referanse },
            grunnlagstype = Grunnlagstype.DELBEREGNING_SUM_BIDRAG_TIL_FORDELING,
            utvidPeriodeTil = ::utvidSumBidragTilFordelingPeriodeTil,
        )
    }

    // Spesifikk implementasjon for å utvide periode for DelberegningSumBidragTilFordeling. Slår sammen fra-periode fra forrige objekt og til-periode
    // fra nåværende objekt og beholder resten av innholdet fra forrige objekt.
    private fun utvidSumBidragTilFordelingPeriodeTil(forrigeGrunnlag: GrunnlagDto, nåværendeGrunnlag: GrunnlagDto): GrunnlagDto {
        val forrigeSumBidragTilFordeling = forrigeGrunnlag.tilInnholdMedReferanse<DelberegningSumBidragTilFordeling>()
        val nåværendeSumBidragTilFordeling = nåværendeGrunnlag.tilInnholdMedReferanse<DelberegningSumBidragTilFordeling>()

        val utvidetPeriode = forrigeSumBidragTilFordeling.innhold.periode.copy(
            til = nåværendeSumBidragTilFordeling.innhold.periode.til,
        )
        val utvidetInnhold = forrigeSumBidragTilFordeling.innhold.copy(periode = utvidetPeriode)

        return forrigeGrunnlag.copy(innhold = POJONode(utvidetInnhold))
    }

    fun delberegningEvne25ProsentAvInntekt(
        mottattGrunnlag: BeregnGrunnlag,
        åpenSluttperiode: Boolean = true,
        virkningFraPeriode: YearMonth? = null,
    ): List<GrunnlagDto> {
        // Mapper ut grunnlag som skal brukes for å beregne bidragsevne justert for 25% av inntekt
        val evne25ProsentAvInntektPeriodeGrunnlag = EndeligBidragMapperV2.mapEvne25ProsentAvInntektGrunnlag(
            mottattGrunnlag = mottattGrunnlag,
        )

        // Lager liste over bruddperioder
        val bruddPeriodeListe = lagBruddPeriodeListeEvne25ProsentAvInntekt(
            grunnlagListe = evne25ProsentAvInntektPeriodeGrunnlag,
            beregningsperiode = mottattGrunnlag.periode,
            virkningFraPeriode = virkningFraPeriode,
        )

        val evne25ProsentAvInntektBeregningResultatListe = mutableListOf<Evne25ProsentAvInntektPeriodeResultat>()

        // Løper gjennom hver bruddperiode og beregner bidragsevne justert for 25% av inntekt
        bruddPeriodeListe.forEach { bruddPeriode ->
            val evne25ProsentAvInntektBeregningGrunnlag =
                lagEvne25ProsentAvInntektBeregningGrunnlag(
                    evne25ProsentAvInntektPeriodeGrunnlag = evne25ProsentAvInntektPeriodeGrunnlag,
                    bruddPeriode = bruddPeriode,
                )
            evne25ProsentAvInntektBeregningResultatListe.add(
                Evne25ProsentAvInntektPeriodeResultat(
                    periode = bruddPeriode,
                    resultat = EndeligBidragBeregningV2.beregnEvne25ProsentAvInntekt(evne25ProsentAvInntektBeregningGrunnlag),
                ),
            )
        }

        // Setter til-periode i siste element til null hvis det ikke allerede er det og åpenSluttperiode er true
        if (evne25ProsentAvInntektBeregningResultatListe.isNotEmpty()) {
            val sisteElement = evne25ProsentAvInntektBeregningResultatListe.last()
            if (sisteElement.periode.til?.equals(mottattGrunnlag.periode.til) == true && åpenSluttperiode) {
                val oppdatertSisteElement = sisteElement.copy(periode = sisteElement.periode.copy(til = null))
                evne25ProsentAvInntektBeregningResultatListe[evne25ProsentAvInntektBeregningResultatListe.size - 1] = oppdatertSisteElement
            }
        }

        // Mapper ut grunnlag som er brukt i beregningen (mottatte grunnlag og sjabloner)
        val resultatGrunnlagListe = mapDelberegningResultatGrunnlag(
            grunnlagReferanseListe = evne25ProsentAvInntektBeregningResultatListe
                .flatMap { it.resultat.grunnlagsreferanseListe }
                .distinct(),
            mottattGrunnlag = mottattGrunnlag,
            sjablonGrunnlag = emptyList(),
        )

        // Mapper ut grunnlag for delberegning evne 25 prosent av inntekt
        resultatGrunnlagListe.addAll(
            mapDelberegningEvne25ProsentAvInntekt(
                evne25ProsentAvInntektPeriodeResultatListe = evne25ProsentAvInntektBeregningResultatListe,
                mottattGrunnlag = mottattGrunnlag,
            ),
        )

        // Mapper ut grunnlag for Person-objekter som er brukt
        resultatGrunnlagListe.addAll(
            mapPersonobjektGrunnlag(
                resultatGrunnlagListe = resultatGrunnlagListe,
                personobjektGrunnlagListe = mottattGrunnlag.grunnlagListe,
            ),
        )

        return slåSammenLikeObjekter(
            grunnlagsliste = resultatGrunnlagListe.distinctBy { it.referanse }.sortedBy { it.referanse },
            grunnlagstype = Grunnlagstype.DELBEREGNING_EVNE_25PROSENTAVINNTEKT,
            utvidPeriodeTil = ::utvidEvne25ProsentAvInntektPeriodeTil,
        )
    }

    // Spesifikk implementasjon for å utvide periode for DelberegningEvne25ProsentAvInntekt. Slår sammen fra-periode fra forrige objekt og til-periode
    // fra nåværende objekt og beholder resten av innholdet fra forrige objekt.
    private fun utvidEvne25ProsentAvInntektPeriodeTil(forrigeGrunnlag: GrunnlagDto, nåværendeGrunnlag: GrunnlagDto): GrunnlagDto {
        val forrigeEvne25ProsentAvInntekt = forrigeGrunnlag.tilInnholdMedReferanse<DelberegningEvne25ProsentAvInntekt>()
        val nåværendeEvne25ProsentAvInntekt = nåværendeGrunnlag.tilInnholdMedReferanse<DelberegningEvne25ProsentAvInntekt>()

        val utvidetPeriode = forrigeEvne25ProsentAvInntekt.innhold.periode.copy(
            til = nåværendeEvne25ProsentAvInntekt.innhold.periode.til,
        )
        val utvidetInnhold = forrigeEvne25ProsentAvInntekt.innhold.copy(periode = utvidetPeriode)

        return forrigeGrunnlag.copy(innhold = POJONode(utvidetInnhold))
    }

    fun delberegningAndelAvBidragsevne(
        mottattGrunnlag: BeregnGrunnlag,
        åpenSluttperiode: Boolean = true,
        virkningFraPeriode: YearMonth? = null,
    ): List<GrunnlagDto> {
        // Mapper ut grunnlag som skal brukes for å beregne andel av bidragsevne
        val andelAvBidragsevnePeriodeGrunnlag = EndeligBidragMapperV2.mapAndelAvBidragsevneGrunnlag(
            mottattGrunnlag = mottattGrunnlag,
        )

        // Lager liste over bruddperioder
        val bruddPeriodeListe = lagBruddPeriodeListeAndelAvBidragsevne(
            grunnlagListe = andelAvBidragsevnePeriodeGrunnlag,
            beregningsperiode = mottattGrunnlag.periode,
            virkningFraPeriode = virkningFraPeriode,
        )

        val andelAvBidragsevneBeregningResultatListe = mutableListOf<AndelAvBidragsevnePeriodeResultat>()

        // Løper gjennom hver bruddperiode og beregner andel av bidragsevne
        bruddPeriodeListe.forEach { bruddPeriode ->
            val andelAvBidragsevneBeregningGrunnlag =
                lagAndelAvBidragsevneBeregningGrunnlag(
                    andelAvBidragsevnePeriodeGrunnlag = andelAvBidragsevnePeriodeGrunnlag,
                    bruddPeriode = bruddPeriode,
                )
            andelAvBidragsevneBeregningResultatListe.add(
                AndelAvBidragsevnePeriodeResultat(
                    periode = bruddPeriode,
                    resultat = EndeligBidragBeregningV2.beregnAndelAvBidragsevne(andelAvBidragsevneBeregningGrunnlag),
                ),
            )
        }

        // Setter til-periode i siste element til null hvis det ikke allerede er det og åpenSluttperiode er true
        if (andelAvBidragsevneBeregningResultatListe.isNotEmpty()) {
            val sisteElement = andelAvBidragsevneBeregningResultatListe.last()
            if (sisteElement.periode.til?.equals(mottattGrunnlag.periode.til) == true && åpenSluttperiode) {
                val oppdatertSisteElement = sisteElement.copy(periode = sisteElement.periode.copy(til = null))
                andelAvBidragsevneBeregningResultatListe[andelAvBidragsevneBeregningResultatListe.size - 1] = oppdatertSisteElement
            }
        }

        // Mapper ut grunnlag som er brukt i beregningen (mottatte grunnlag og sjabloner)
        val resultatGrunnlagListe = mapDelberegningResultatGrunnlag(
            grunnlagReferanseListe = andelAvBidragsevneBeregningResultatListe
                .flatMap { it.resultat.grunnlagsreferanseListe }
                .distinct(),
            mottattGrunnlag = mottattGrunnlag,
            sjablonGrunnlag = emptyList(),
        )

        // Mapper ut grunnlag for delberegning andel av bidragsevne
        resultatGrunnlagListe.addAll(
            mapDelberegningAndelAvBidragsevne(
                andelAvBidragsevnePeriodeResultatListe = andelAvBidragsevneBeregningResultatListe,
                mottattGrunnlag = mottattGrunnlag,
            ),
        )

        // Mapper ut grunnlag for Person-objekter som er brukt
        resultatGrunnlagListe.addAll(
            mapPersonobjektGrunnlag(
                resultatGrunnlagListe = resultatGrunnlagListe,
                personobjektGrunnlagListe = mottattGrunnlag.grunnlagListe,
            ),
        )

        return slåSammenLikeObjekter(
            grunnlagsliste = resultatGrunnlagListe.distinctBy { it.referanse }.sortedBy { it.referanse },
            grunnlagstype = Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE,
            utvidPeriodeTil = ::utvidAndelAvBidragsevnePeriodeTil,
        )
    }

    // Spesifikk implementasjon for å utvide periode for DelberegningAndelAvBidragsevne. Slår sammen fra-periode fra forrige objekt og til-periode fra
    // nåværende objekt og beholder resten av innholdet fra forrige objekt.
    private fun utvidAndelAvBidragsevnePeriodeTil(forrigeGrunnlag: GrunnlagDto, nåværendeGrunnlag: GrunnlagDto): GrunnlagDto {
        val forrigeAndelAvBidragsevne = forrigeGrunnlag.tilInnholdMedReferanse<DelberegningAndelAvBidragsevne>()
        val nåværendeAndelAvBidragsevne = nåværendeGrunnlag.tilInnholdMedReferanse<DelberegningAndelAvBidragsevne>()

        val utvidetPeriode = forrigeAndelAvBidragsevne.innhold.periode.copy(
            til = nåværendeAndelAvBidragsevne.innhold.periode.til,
        )
        val utvidetInnhold = forrigeAndelAvBidragsevne.innhold.copy(periode = utvidetPeriode)

        return forrigeGrunnlag.copy(innhold = POJONode(utvidetInnhold))
    }

    fun delberegningBidragTilFordelingLøpendeBidrag(
        mottattGrunnlag: BeregnGrunnlag,
        valutakursGrunnlagListe: List<GrunnlagDto> = emptyList(),
        åpenSluttperiode: Boolean = true,
    ): List<GrunnlagDto> {
        val bidragTilFordelingLøpendeBidragPeriodeGrunnlag = EndeligBidragMapperV2.mapBidragTilFordelingLøpendeBidragGrunnlag(
            mottattGrunnlag = mottattGrunnlag,
            valutakursGrunnlag = null,
        )

        // Lager liste over bruddperioder
        val bruddPeriodeListe = lagBruddPeriodeListeBidragTilFordelingLøpendeBidrag(
            grunnlagListe = bidragTilFordelingLøpendeBidragPeriodeGrunnlag,
            beregningsperiode = mottattGrunnlag.periode,
            valutakursGrunnlagListe = valutakursGrunnlagListe,
        )

        val bidragTilFordelingLøpendeBidragBeregningResultatListe = mutableListOf<BidragTilFordelingLøpendeBidragPeriodeResultat>()

        // Løper gjennom hver bruddperiode og beregner bidrag til fordeling løpende bidrag
        bruddPeriodeListe.forEach { bruddPeriode ->
            val bidragTilFordelingLøpendeBidragBeregningGrunnlag =
                lagBidragTilFordelingLøpendeBidragBeregningGrunnlag(
                    bidragTilFordelingLøpendeBidragPeriodeGrunnlag = bidragTilFordelingLøpendeBidragPeriodeGrunnlag,
                    bruddPeriode = bruddPeriode,
                    valutakursGrunnlagListe = valutakursGrunnlagListe,
                )
            bidragTilFordelingLøpendeBidragBeregningResultatListe.add(
                BidragTilFordelingLøpendeBidragPeriodeResultat(
                    periode = bruddPeriode,
                    resultat = EndeligBidragBeregningV2.beregnBidragTilFordelingLøpendeBidrag(bidragTilFordelingLøpendeBidragBeregningGrunnlag),
                ),
            )
        }

        // Setter til-periode i siste element til null hvis det ikke allerede er det og åpenSluttperiode er true
        if (bidragTilFordelingLøpendeBidragBeregningResultatListe.isNotEmpty()) {
            val sisteElement = bidragTilFordelingLøpendeBidragBeregningResultatListe.last()
            if (sisteElement.periode.til?.equals(mottattGrunnlag.periode.til) == true && åpenSluttperiode) {
                val oppdatertSisteElement = sisteElement.copy(periode = sisteElement.periode.copy(til = null))
                bidragTilFordelingLøpendeBidragBeregningResultatListe[bidragTilFordelingLøpendeBidragBeregningResultatListe.size - 1] =
                    oppdatertSisteElement
            }
        }

        // Mapper ut grunnlag som er brukt i beregningen (mottatte grunnlag og sjabloner)
        val resultatGrunnlagListe = mapDelberegningResultatGrunnlag(
            grunnlagReferanseListe = bidragTilFordelingLøpendeBidragBeregningResultatListe
                .flatMap { it.resultat.grunnlagsreferanseListe }
                .distinct(),
            mottattGrunnlag = mottattGrunnlag.grunnlagListe + valutakursGrunnlagListe,
            sjablonGrunnlag = emptyList(),
        )

        // Mapper ut grunnlag for delberegning bidrag til fordeling løpende bidrag
        resultatGrunnlagListe.addAll(
            mapDelberegningBidragTilFordelingLøpendeBidrag(
                bidragTilFordelingLøpendeBidragPeriodeResultatListe = bidragTilFordelingLøpendeBidragBeregningResultatListe,
                mottattGrunnlag = mottattGrunnlag,
            ),
        )

        // Mapper ut grunnlag for Person-objekter som er brukt
        resultatGrunnlagListe.addAll(
            mapPersonobjektGrunnlag(
                resultatGrunnlagListe = resultatGrunnlagListe,
                personobjektGrunnlagListe = mottattGrunnlag.grunnlagListe,
            ),
        )

        // Returnerer resultatGrunnlagListe uten å gjøre sammenslåing av perioder med samme grunnlagsreferanse fordi det kan føre til at perioder
        // med opphør "midt inni" vil forsvinne (dvs. perioder slås sammen selv om det er opphold mellom dem)
        return resultatGrunnlagListe
    }

    fun delberegningBidragTilFordelingPrivatAvtale(
        mottattGrunnlag: BeregnGrunnlag,
        valutakursGrunnlagListe: List<GrunnlagDto> = emptyList(),
        åpenSluttperiode: Boolean = true,
    ): List<GrunnlagDto> {
        val bidragTilFordelingPrivatAvtalePeriodeGrunnlag = EndeligBidragMapperV2.mapBidragTilFordelingPrivatAvtaleGrunnlag(
            mottattGrunnlag = mottattGrunnlag,
            valutakursGrunnlag = null,
        )

        // Lager liste over bruddperioder
        val bruddPeriodeListe = lagBruddPeriodeListeBidragTilFordelingPrivatAvtale(
            grunnlagListe = bidragTilFordelingPrivatAvtalePeriodeGrunnlag,
            beregningsperiode = mottattGrunnlag.periode,
            valutakursGrunnlagListe = valutakursGrunnlagListe,
        )

        val bidragTilFordelingPrivatAvtaleBeregningResultatListe = mutableListOf<BidragTilFordelingPrivatAvtalePeriodeResultat>()

        // Løper gjennom hver bruddperiode og beregner bidrag til fordeling privat avtale
        bruddPeriodeListe.forEach { bruddPeriode ->
            val bidragTilFordelingPrivatAvtaleBeregningGrunnlag =
                lagBidragTilFordelingPrivatAvtaleBeregningGrunnlag(
                    bidragTilFordelingPrivatAvtalePeriodeGrunnlag = bidragTilFordelingPrivatAvtalePeriodeGrunnlag,
                    bruddPeriode = bruddPeriode,
                    valutakursGrunnlagListe = valutakursGrunnlagListe,
                )
            // Grunnlag kan være null hvis indeksregulering mangler for perioden - i så fall gjøres det ingen beregning
            if (bidragTilFordelingPrivatAvtaleBeregningGrunnlag != null) {
                bidragTilFordelingPrivatAvtaleBeregningResultatListe.add(
                    BidragTilFordelingPrivatAvtalePeriodeResultat(
                        periode = bruddPeriode,
                        resultat = EndeligBidragBeregningV2.beregnBidragTilFordelingPrivatAvtale(bidragTilFordelingPrivatAvtaleBeregningGrunnlag),
                    ),
                )
            }
        }

        // Setter til-periode i siste element til null hvis det ikke allerede er det og åpenSluttperiode er true
        if (bidragTilFordelingPrivatAvtaleBeregningResultatListe.isNotEmpty()) {
            val sisteElement = bidragTilFordelingPrivatAvtaleBeregningResultatListe.last()
            if (sisteElement.periode.til?.equals(mottattGrunnlag.periode.til) == true && åpenSluttperiode) {
                val oppdatertSisteElement = sisteElement.copy(periode = sisteElement.periode.copy(til = null))
                bidragTilFordelingPrivatAvtaleBeregningResultatListe[bidragTilFordelingPrivatAvtaleBeregningResultatListe.size - 1] =
                    oppdatertSisteElement
            }
        }

        // Mapper ut grunnlag som er brukt i beregningen (mottatte grunnlag og sjabloner)
        val resultatGrunnlagListe = mapDelberegningResultatGrunnlag(
            grunnlagReferanseListe = bidragTilFordelingPrivatAvtaleBeregningResultatListe
                .flatMap { it.resultat.grunnlagsreferanseListe }
                .distinct(),
            mottattGrunnlag = mottattGrunnlag.grunnlagListe + valutakursGrunnlagListe,
            sjablonGrunnlag = emptyList(),
        )

        // Mapper ut grunnlag for delberegning bidrag til fordeling privat avtale
        resultatGrunnlagListe.addAll(
            mapDelberegningBidragTilFordelingPrivatAvtale(
                bidragTilFordelingPrivatAvtalePeriodeResultatListe = bidragTilFordelingPrivatAvtaleBeregningResultatListe,
                mottattGrunnlag = mottattGrunnlag,
            ),
        )

        // Mapper ut grunnlag for Person-objekter som er brukt
        resultatGrunnlagListe.addAll(
            mapPersonobjektGrunnlag(
                resultatGrunnlagListe = resultatGrunnlagListe,
                personobjektGrunnlagListe = mottattGrunnlag.grunnlagListe,
            ),
        )

        // Returnerer resultatGrunnlagListe uten å gjøre sammenslåing av perioder med samme grunnlagsreferanse fordi det kan føre til at perioder
        // med opphør "midt inni" vil forsvinne (dvs. perioder slås sammen selv om det er opphold mellom dem)
        return resultatGrunnlagListe
    }

    fun delberegningBidragJustertForBPBarnetillegg(
        mottattGrunnlag: BeregnGrunnlag,
        åpenSluttperiode: Boolean = true,
        virkningFraPeriode: YearMonth? = null,
    ): List<GrunnlagDto> {
        // Mapper ut grunnlag som skal brukes for å beregne bidrag justert for BP barnetillegg
        val bidragJustertForBPBarnetilleggPeriodeGrunnlag = EndeligBidragMapperV2.mapBidragJustertForBPBarnetilleggGrunnlag(
            mottattGrunnlag = mottattGrunnlag,
        )

        // Lager liste over bruddperioder
        val bruddPeriodeListe = lagBruddPeriodeListeBidragJustertForBPBarnetillegg(
            grunnlagListe = bidragJustertForBPBarnetilleggPeriodeGrunnlag,
            beregningsperiode = mottattGrunnlag.periode,
            virkningFraPeriode = virkningFraPeriode,
        )

        val bidragJustertForBPBarnetilleggBeregningResultatListe = mutableListOf<BidragJustertForBPBarnetilleggPeriodeResultat>()

        // Løper gjennom hver bruddperiode og beregner bidrag justert for BP barnetillegg
        bruddPeriodeListe.forEach { bruddPeriode ->
            val bidragJustertForBPBarnetilleggBeregningGrunnlag =
                lagBidragJustertForBPBarnetilleggBeregningGrunnlag(
                    bidragJustertForBPBarnetilleggPeriodeGrunnlag = bidragJustertForBPBarnetilleggPeriodeGrunnlag,
                    bruddPeriode = bruddPeriode,
                )
            bidragJustertForBPBarnetilleggBeregningResultatListe.add(
                BidragJustertForBPBarnetilleggPeriodeResultat(
                    periode = bruddPeriode,
                    resultat = EndeligBidragBeregningV2.beregnBidragJustertForBPBarnetillegg(bidragJustertForBPBarnetilleggBeregningGrunnlag),
                ),
            )
        }

        // Setter til-periode i siste element til null hvis det ikke allerede er det og åpenSluttperiode er true
        if (bidragJustertForBPBarnetilleggBeregningResultatListe.isNotEmpty()) {
            val sisteElement = bidragJustertForBPBarnetilleggBeregningResultatListe.last()
            if (sisteElement.periode.til?.equals(mottattGrunnlag.periode.til) == true && åpenSluttperiode) {
                val oppdatertSisteElement = sisteElement.copy(periode = sisteElement.periode.copy(til = null))
                bidragJustertForBPBarnetilleggBeregningResultatListe[bidragJustertForBPBarnetilleggBeregningResultatListe.size - 1] =
                    oppdatertSisteElement
            }
        }

        // Mapper ut grunnlag som er brukt i beregningen (mottatte grunnlag og sjabloner)
        val resultatGrunnlagListe = mapDelberegningResultatGrunnlag(
            grunnlagReferanseListe = bidragJustertForBPBarnetilleggBeregningResultatListe
                .flatMap { it.resultat.grunnlagsreferanseListe }
                .distinct(),
            mottattGrunnlag = mottattGrunnlag,
            sjablonGrunnlag = emptyList(),
        )

        // Mapper ut grunnlag for delberegning bidrag justert for BP barnetillegg
        resultatGrunnlagListe.addAll(
            mapDelberegningBidragJustertForBPBarnetillegg(
                bidragJustertForBPBarnetilleggPeriodeResultatListe = bidragJustertForBPBarnetilleggBeregningResultatListe,
                mottattGrunnlag = mottattGrunnlag,
            ),
        )

        // Mapper ut grunnlag for Person-objekter som er brukt
        resultatGrunnlagListe.addAll(
            mapPersonobjektGrunnlag(
                resultatGrunnlagListe = resultatGrunnlagListe,
                personobjektGrunnlagListe = mottattGrunnlag.grunnlagListe,
            ),
        )

        return slåSammenLikeObjekter(
            grunnlagsliste = resultatGrunnlagListe.distinctBy { it.referanse }.sortedBy { it.referanse },
            grunnlagstype = Grunnlagstype.DELBEREGNING_BIDRAG_JUSTERT_FOR_BP_BARNETILLEGG,
            utvidPeriodeTil = ::utvidBidragJustertForBPBarnetilleggPeriodeTil,
        )
    }

    // Spesifikk implementasjon for å utvide periode for DelberegningBidragJustertForBPBarnetillegg. Slår sammen fra-periode fra forrige objekt og
    // til-periode fra nåværende objekt og beholder resten av innholdet fra forrige objekt.
    private fun utvidBidragJustertForBPBarnetilleggPeriodeTil(forrigeGrunnlag: GrunnlagDto, nåværendeGrunnlag: GrunnlagDto): GrunnlagDto {
        val forrigeBidragJustertForBPBarnetillegg = forrigeGrunnlag.tilInnholdMedReferanse<DelberegningBidragJustertForBPBarnetillegg>()
        val nåværendeBidragJustertForBPBarnetillegg = nåværendeGrunnlag.tilInnholdMedReferanse<DelberegningBidragJustertForBPBarnetillegg>()

        val utvidetPeriode = forrigeBidragJustertForBPBarnetillegg.innhold.periode.copy(
            til = nåværendeBidragJustertForBPBarnetillegg.innhold.periode.til,
        )
        val utvidetInnhold = forrigeBidragJustertForBPBarnetillegg.innhold.copy(periode = utvidetPeriode)

        return forrigeGrunnlag.copy(innhold = POJONode(utvidetInnhold))
    }

    fun sluttberegningBarnebidrag(
        mottattGrunnlag: BeregnGrunnlag,
        åpenSluttperiode: Boolean = true,
        virkningFraPeriode: YearMonth? = null,
        forholdsmessigFordelingHjemmel: ForholdsmessigFordelingHjemmelGrunnlag? = null,
        erRevurderingsbarn: Boolean = false,
        grunnlagOpprinneligBeregningListe: List<GrunnlagDto> = emptyList(),
    ): List<GrunnlagDto> {
        // Mapper ut grunnlag som skal brukes for sluttberegning barnebidrag
        val sluttberegningBarnebidragPeriodeGrunnlag = EndeligBidragMapperV2.mapSluttberegningBarnebidragGrunnlag(
            mottattGrunnlag = mottattGrunnlag,
            erRevurderingsbarnUtenEgenHjemmel =
            erRevurderingsbarn && forholdsmessigFordelingHjemmel?.erAlleOpprinneligeBarnBegrensetRevurdering == true,
        ).copy(forholdsmessigFordelingHjemmelGrunnlag = forholdsmessigFordelingHjemmel)

        val sumBidragTilFordelingOpprinneligBeregningListe = grunnlagOpprinneligBeregningListe
            .filtrerOgKonverterBasertPåEgenReferanse<DelberegningSumBidragTilFordeling>(
                Grunnlagstype.DELBEREGNING_SUM_BIDRAG_TIL_FORDELING,
            )

        // Lager liste over bruddperioder
        val bruddPeriodeListe = lagBruddPeriodeListeSluttberegningBarnebidrag(
            grunnlagListe = sluttberegningBarnebidragPeriodeGrunnlag,
            beregningsperiode = mottattGrunnlag.periode,
            virkningFraPeriode = virkningFraPeriode,
            opprinneligBeregningPeriodeListe = sumBidragTilFordelingOpprinneligBeregningListe.map { it.innhold.periode },
        )

        val sluttberegningBarnebidragBeregningResultatListe = mutableListOf<SluttberegningBarnebidragV2PeriodeResultat>()

        // Løper gjennom hver bruddperiode og beregner sluttberegning barnebidrag
        bruddPeriodeListe.forEach { bruddPeriode ->
            val sluttberegningBarnebidragBeregningGrunnlag =
                lagSluttberegningBarnebidragBeregningGrunnlag(
                    sluttberegningBarnebidragBeregnetPeriodeGrunnlag = sluttberegningBarnebidragPeriodeGrunnlag,
                    bruddPeriode = bruddPeriode,
                )
            val resultat = EndeligBidragBeregningV2.beregnSluttberegningBarnebidrag(sluttberegningBarnebidragBeregningGrunnlag)
            val sumBidragTilFordelingOpprinneligReferanse = sumBidragTilFordelingOpprinneligBeregningListe
                .firstOrNull { it.innhold.periode.inneholder(bruddPeriode) }
                ?.referanse
            val resultatMedOpprinneligReferanse = if (sumBidragTilFordelingOpprinneligReferanse != null) {
                resultat.copy(grunnlagsreferanseListe = resultat.grunnlagsreferanseListe + sumBidragTilFordelingOpprinneligReferanse)
            } else {
                resultat
            }
            sluttberegningBarnebidragBeregningResultatListe.add(
                SluttberegningBarnebidragV2PeriodeResultat(
                    periode = bruddPeriode,
                    resultat = resultatMedOpprinneligReferanse,
                ),
            )
        }

        // Sjekker når barnet fyller 18 år
        val periodeSøknadsbarnetFyller18År = mottattGrunnlag.grunnlagListe
            .hentPersonMedReferanse(mottattGrunnlag.søknadsbarnReferanse)
            .let { YearMonth.from(it!!.personObjekt.fødselsdato.plusYears(18)) }

        // Setter til-periode i siste element til null hvis det ikke allerede er det og åpenSluttperiode er true
        if (sluttberegningBarnebidragBeregningResultatListe.isNotEmpty()) {
            val sisteElement = sluttberegningBarnebidragBeregningResultatListe.last()
            var justertÅpenSluttperiode = åpenSluttperiode
            // Skal ignorere evt. opphørsdato (som normalt ikke vil gi åpen sluttperiode) og ha åpen sluttperiode hvis siste periode er "avslag"
            // (resultatBeløp == null). Må i tillegg ta hensyn til 18-års-logikk.
            if ((sisteElement.resultat.resultatBeløp == null) && (mottattGrunnlag.stønadstype != Stønadstype.BIDRAG18AAR)) {
                if (sisteElement.periode.til?.isBefore(periodeSøknadsbarnetFyller18År) == true) {
                    justertÅpenSluttperiode = true
                }
            }
            if (sisteElement.periode.til?.equals(mottattGrunnlag.periode.til) == true && justertÅpenSluttperiode) {
                val oppdatertSisteElement = sisteElement.copy(periode = sisteElement.periode.copy(til = null))
                sluttberegningBarnebidragBeregningResultatListe[sluttberegningBarnebidragBeregningResultatListe.size - 1] = oppdatertSisteElement
            }
        }

        // Mapper ut grunnlag som er brukt i beregningen (mottatte grunnlag og sjabloner)
        val resultatGrunnlagListe = mapDelberegningResultatGrunnlag(
            grunnlagReferanseListe = sluttberegningBarnebidragBeregningResultatListe
                .flatMap { it.resultat.grunnlagsreferanseListe }
                .distinct(),
            mottattGrunnlag = mottattGrunnlag,
            sjablonGrunnlag = emptyList(),
        )

        // Mapper ut grunnlag for sluttberegning barnebidrag
        resultatGrunnlagListe.addAll(
            mapSluttberegningBarnebidrag(
                sluttberegningBarnebidragPeriodeResultatListe = sluttberegningBarnebidragBeregningResultatListe,
                mottattGrunnlag = mottattGrunnlag,
            ),
        )

        // Mapper ut grunnlag for Person-objekter som er brukt
        resultatGrunnlagListe.addAll(
            mapPersonobjektGrunnlag(
                resultatGrunnlagListe = resultatGrunnlagListe,
                personobjektGrunnlagListe = mottattGrunnlag.grunnlagListe,
            ),
        )

        // Sluttberegninger slås bare sammen når resultatet også er likt. Et løpende bidrag som løper videre uendret har de samme referansene
        // i alle perioder, også når beløpet endres underveis.
        val (sluttberegninger, andreGrunnlag) =
            resultatGrunnlagListe.distinctBy { it.referanse }.sortedBy { it.referanse }.partition { it.type == Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG }
        val sammenslåtteSluttberegninger = sluttberegninger.fold(emptyList<GrunnlagDto>()) { akkumulert, nåværende ->
            val forrige = akkumulert.lastOrNull()
            if (forrige != null && forrige.grunnlagsreferanseListe == nåværende.grunnlagsreferanseListe && harLiktResultat(forrige, nåværende)) {
                akkumulert.dropLast(1) + utvidSluttberegningBarnebidragPeriodeTil(forrige, nåværende)
            } else {
                akkumulert + nåværende
            }
        }
        return andreGrunnlag + sammenslåtteSluttberegninger
    }

    private fun harLiktResultat(forrigeGrunnlag: GrunnlagDto, nåværendeGrunnlag: GrunnlagDto): Boolean {
        val forrige = forrigeGrunnlag.tilInnholdMedReferanse<SluttberegningBarnebidragV2>().innhold
        val nåværende = nåværendeGrunnlag.tilInnholdMedReferanse<SluttberegningBarnebidragV2>().innhold
        return forrige == nåværende.copy(periode = forrige.periode)
    }

    // Spesifikk implementasjon for å utvide periode for SluttberegningBarnebidrag. Slår sammen fra-periode fra forrige objekt og til-periode fra
    // nåværende objekt og beholder resten av innholdet fra forrige objekt.
    private fun utvidSluttberegningBarnebidragPeriodeTil(forrigeGrunnlag: GrunnlagDto, nåværendeGrunnlag: GrunnlagDto): GrunnlagDto {
        val forrigeSluttberegningBarnebidrag = forrigeGrunnlag.tilInnholdMedReferanse<SluttberegningBarnebidragV2>()
        val nåværendeSluttberegningBarnebidrag = nåværendeGrunnlag.tilInnholdMedReferanse<SluttberegningBarnebidragV2>()

        val utvidetPeriode = forrigeSluttberegningBarnebidrag.innhold.periode.copy(
            til = nåværendeSluttberegningBarnebidrag.innhold.periode.til,
        )
        val utvidetInnhold = forrigeSluttberegningBarnebidrag.innhold.copy(periode = utvidetPeriode)

        return forrigeGrunnlag.copy(innhold = POJONode(utvidetInnhold))
    }

// DELBEREGNING_BIDRAGSPLIKTIGES_ANDEL_DELT_BOSTED

    // Lager en liste over alle bruddperioder basert på grunnlag som skal brukes i beregningen
    private fun lagBruddPeriodeListeBidragspliktigesAndelDeltBosted(
        grunnlagListe: BidragspliktigesAndelDeltBostedPeriodeGrunnlag,
        beregningsperiode: ÅrMånedsperiode,
        virkningFraPeriode: YearMonth? = null,
    ): List<ÅrMånedsperiode> {
        val periodeListe = sequenceOf(grunnlagListe.beregningsperiode)
            .plus(grunnlagListe.underholdskostnadDelberegningPeriodeGrunnlagListe.asSequence().map { it.underholdskostnadPeriode.periode })
            .plus(
                grunnlagListe.bpAndelUnderholdskostnadDelberegningPeriodeGrunnlagListe.asSequence()
                    .map { it.bpAndelUnderholdskostnadPeriode.periode },
            )
            .plus(grunnlagListe.samværsklassePeriodeGrunnlagListe.asSequence().map { it.samværsklassePeriode.periode })
            .plus(virkningFraPeriode?.let { sequenceOf(ÅrMånedsperiode(it, null)) } ?: emptySequence())

        return lagBruddPeriodeListe(periodeListe, beregningsperiode)
    }

    // Lager grunnlag for bidragspliktiges andel delt bosted som ligger innenfor bruddPeriode
    private fun lagBidragspliktigesAndelDeltBostedBeregningGrunnlag(
        bidragspliktigesAndelDeltBostedPeriodeGrunnlag: BidragspliktigesAndelDeltBostedPeriodeGrunnlag,
        bruddPeriode: ÅrMånedsperiode,
    ): BidragspliktigesAndelDeltBostedBeregningGrunnlag {
        val underholdskostnadBeregningGrunnlag = bidragspliktigesAndelDeltBostedPeriodeGrunnlag.underholdskostnadDelberegningPeriodeGrunnlagListe
            .firstOrNull { it.underholdskostnadPeriode.periode.inneholder(bruddPeriode) }
            ?.let {
                UnderholdskostnadDelberegningBeregningGrunnlag(
                    referanse = it.referanse,
                    beløp = it.underholdskostnadPeriode.underholdskostnad,
                    forpleining = it.underholdskostnadPeriode.forpleining,
                )
            }
            ?: throw IllegalArgumentException("Underholdskostnad grunnlag mangler for periode $bruddPeriode")
        val bpAndelUnderholdskostnadBeregningGrunnlag =
            bidragspliktigesAndelDeltBostedPeriodeGrunnlag.bpAndelUnderholdskostnadDelberegningPeriodeGrunnlagListe
                .firstOrNull { it.bpAndelUnderholdskostnadPeriode.periode.inneholder(bruddPeriode) }
                ?.let {
                    BpAndelUnderholdskostnadDelberegningBeregningGrunnlag(
                        referanse = it.referanse,
                        andelBeløp = it.bpAndelUnderholdskostnadPeriode.andelBeløp,
                        andelFaktor = it.bpAndelUnderholdskostnadPeriode.endeligAndelFaktor,
                        barnetErSelvforsørget = it.bpAndelUnderholdskostnadPeriode.barnetErSelvforsørget,
                    )
                }
                ?: throw IllegalArgumentException("BP andel underholdskostnad grunnlag mangler for periode $bruddPeriode")
        val deltBostedBeregningGrunnlag = bidragspliktigesAndelDeltBostedPeriodeGrunnlag.samværsklassePeriodeGrunnlagListe
            .firstOrNull { it.samværsklassePeriode.periode.inneholder(bruddPeriode) }
            ?.let {
                DeltBostedBeregningGrunnlag(
                    referanse = it.referanse,
                    deltBosted = it.samværsklassePeriode.samværsklasse == Samværsklasse.DELT_BOSTED,
                )
            }

        return BidragspliktigesAndelDeltBostedBeregningGrunnlag(
            underholdskostnadBeregningGrunnlag = underholdskostnadBeregningGrunnlag,
            bpAndelUnderholdskostnadBeregningGrunnlag = bpAndelUnderholdskostnadBeregningGrunnlag,
            deltBostedBeregningGrunnlag = deltBostedBeregningGrunnlag,
        )
    }

    // Mapper ut DelberegningBidragspliktigesAndelDeltBosted
    private fun mapDelberegningBidragspliktigesAndelDeltBosted(
        bidragspliktigesAndelDeltBostedPeriodeResultatListe: List<BidragspliktigesAndelDeltBostedPeriodeResultat>,
        mottattGrunnlag: BeregnGrunnlag,
    ): List<GrunnlagDto> = bidragspliktigesAndelDeltBostedPeriodeResultatListe
        .map {
            GrunnlagDto(
                referanse = opprettDelberegningreferanse(
                    type = Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_ANDEL_DELT_BOSTED,
                    periode = ÅrMånedsperiode(fom = it.periode.fom, til = null),
                    søknadsbarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
                    gjelderReferanse = mottattGrunnlag.grunnlagListe.bidragspliktig?.referanse ?: "bidragspliktig",
                ),
                type = Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_ANDEL_DELT_BOSTED,
                innhold = POJONode(
                    DelberegningBidragspliktigesAndelDeltBosted(
                        periode = it.periode,
                        bpAndelAvUVedDeltBostedFaktor = it.resultat.bpAndelAvUVedDeltBostedFaktor!!,
                        bpAndelAvUVedDeltBostedBeløp = it.resultat.bpAndelAvUVedDeltBostedBeløp!!,
                    ),
                ),
                grunnlagsreferanseListe = it.resultat.grunnlagsreferanseListe.sorted(),
                gjelderReferanse = mottattGrunnlag.grunnlagListe.bidragspliktig?.referanse,
                gjelderBarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
            )
        }

// DELBEREGNING_BIDRAG_TIL_FORDELING

    // Lager en liste over alle bruddperioder basert på grunnlag som skal brukes i beregningen
    private fun lagBruddPeriodeListeBidragTilFordeling(
        grunnlagListe: BidragTilFordelingPeriodeGrunnlag,
        beregningsperiode: ÅrMånedsperiode,
        virkningFraPeriode: YearMonth? = null,
    ): List<ÅrMånedsperiode> {
        val periodeListe = sequenceOf(grunnlagListe.beregningsperiode)
            .plus(grunnlagListe.underholdskostnadDelberegningPeriodeGrunnlagListe.asSequence().map { it.underholdskostnadPeriode.periode })
            .plus(
                grunnlagListe.bpAndelUnderholdskostnadDelberegningPeriodeGrunnlagListe.asSequence()
                    .map { it.bpAndelUnderholdskostnadPeriode.periode },
            )
            .plus(grunnlagListe.nettoBarnetilleggBMDelberegningPeriodeGrunnlagListe.asSequence().map { it.nettoBarnetilleggPeriode.periode })
            .plus(grunnlagListe.samværsfradragDelberegningPeriodeGrunnlagListe.asSequence().map { it.samværsfradragPeriode.periode })
            .plus(
                grunnlagListe.bidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlagListe.asSequence()
                    .map { it.bidragspliktigesAndelDeltBostedPeriode.periode },
            )
            .plus(grunnlagListe.bostatusPeriodeGrunnlagListe.asSequence().map { it.bostatusPeriode.periode })
            .plus(grunnlagListe.begrensetRevurderingPeriodeGrunnlag.bruddperioder())
            // Hjemmelen etter barnelova § 75 avhenger av hjemlene til de andre barna
            .plus(
                if (grunnlagListe.begrensetRevurderingPeriodeGrunnlag == null) {
                    emptySequence()
                } else {
                    grunnlagListe.forholdsmessigFordelingHjemmelGrunnlag?.begrensetRevurderingOpprinneligeBarnListe.orEmpty().asSequence()
                        .flatMap { it.bruddperioder() }
                },
            )
            .plus(virkningFraPeriode?.let { sequenceOf(ÅrMånedsperiode(it, null)) } ?: emptySequence())

        return lagBruddPeriodeListe(periodeListe, beregningsperiode)
    }

    // Lager grunnlag for bidrag til fordeling som ligger innenfor bruddPeriode
    private fun lagBidragTilFordelingBeregningGrunnlag(
        bidragTilFordelingPeriodeGrunnlag: BidragTilFordelingPeriodeGrunnlag,
        bruddPeriode: ÅrMånedsperiode,
    ): BidragTilFordelingBeregningGrunnlag {
        val underholdskostnadBeregningGrunnlag = bidragTilFordelingPeriodeGrunnlag.underholdskostnadDelberegningPeriodeGrunnlagListe
            .firstOrNull { it.underholdskostnadPeriode.periode.inneholder(bruddPeriode) }
            ?.let {
                UnderholdskostnadDelberegningBeregningGrunnlag(
                    referanse = it.referanse,
                    beløp = it.underholdskostnadPeriode.underholdskostnad,
                    forpleining = it.underholdskostnadPeriode.forpleining,
                )
            }
            ?: throw IllegalArgumentException("Underholdskostnad grunnlag mangler for periode $bruddPeriode")
        val bpAndelUnderholdskostnadBeregningGrunnlag = bidragTilFordelingPeriodeGrunnlag.bpAndelUnderholdskostnadDelberegningPeriodeGrunnlagListe
            .firstOrNull { it.bpAndelUnderholdskostnadPeriode.periode.inneholder(bruddPeriode) }
            ?.let {
                BpAndelUnderholdskostnadDelberegningBeregningGrunnlag(
                    referanse = it.referanse,
                    andelBeløp = it.bpAndelUnderholdskostnadPeriode.andelBeløp,
                    andelFaktor = it.bpAndelUnderholdskostnadPeriode.endeligAndelFaktor,
                    barnetErSelvforsørget = it.bpAndelUnderholdskostnadPeriode.barnetErSelvforsørget,
                )
            }
            ?: throw IllegalArgumentException("BP andel underholdskostnad grunnlag mangler for periode $bruddPeriode")
        val barnetilleggBMBeregningGrunnlag = bidragTilFordelingPeriodeGrunnlag.nettoBarnetilleggBMDelberegningPeriodeGrunnlagListe
            .firstOrNull { it.nettoBarnetilleggPeriode.periode.inneholder(bruddPeriode) }
            ?.let {
                BarnetilleggDelberegningBeregningGrunnlag(
                    referanse = it.referanse,
                    beløp = it.nettoBarnetilleggPeriode.summertNettoBarnetillegg,
                )
            }
        val samværsfradragBeregningGrunnlag = bidragTilFordelingPeriodeGrunnlag.samværsfradragDelberegningPeriodeGrunnlagListe
            .firstOrNull { it.samværsfradragPeriode.periode.inneholder(bruddPeriode) }
            ?.let { SamværsfradragDelberegningBeregningGrunnlag(referanse = it.referanse, beløp = it.samværsfradragPeriode.beløp) }
            ?: throw IllegalArgumentException("Samværsfradrag grunnlag mangler for periode $bruddPeriode")
        val bidragspliktigesAndelDeltBostedBeregningGrunnlag =
            bidragTilFordelingPeriodeGrunnlag.bidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlagListe
                .firstOrNull { it.bidragspliktigesAndelDeltBostedPeriode.periode.inneholder(bruddPeriode) }
                ?.let {
                    BidragspliktigesAndelDeltBostedDelberegningBeregningGrunnlag(
                        referanse = it.referanse,
                        bpAndelAvUVedDeltBostedBeløp = it.bidragspliktigesAndelDeltBostedPeriode.bpAndelAvUVedDeltBostedBeløp,
                    )
                }
        val søknadsbarnetBorHosBpGrunnlag = bidragTilFordelingPeriodeGrunnlag.bostatusPeriodeGrunnlagListe
            .firstOrNull { it.bostatusPeriode.periode.inneholder(bruddPeriode) }
            ?.let {
                SøknadsbarnetBorHosBpGrunnlag(
                    referanse = it.referanse,
                    søknadsbarnetBorHosBp = it.bostatusPeriode.bostatus == Bostatuskode.MED_FORELDER,
                )
            }
            ?: throw IllegalArgumentException("Bostatus grunnlag mangler for periode $bruddPeriode")
        val begrensetRevurderingPeriodeGrunnlag = bidragTilFordelingPeriodeGrunnlag.begrensetRevurderingPeriodeGrunnlag
        val begrensetRevurdering = begrensetRevurderingPeriodeGrunnlag
            ?.tilBeregningGrunnlag(bruddPeriode, bidragTilFordelingPeriodeGrunnlag.forholdsmessigFordelingHjemmelGrunnlag)
        val forskuddReferanse = begrensetRevurderingPeriodeGrunnlag?.beløpshistorikkForskuddPeriodeGrunnlag?.referanse
        val forskuddBeregningGrunnlag =
            if (begrensetRevurdering?.erBegrensetTilForskudd == true && begrensetRevurdering.løpendeForskudd != null && forskuddReferanse != null) {
                ForskuddBeregningGrunnlag(
                    referanse = forskuddReferanse,
                    løpendeForskudd = begrensetRevurdering.løpendeForskudd,
                    løpendeBidrag = begrensetRevurdering.løpendeBidrag,
                )
            } else {
                null
            }
        val løpendeBidragReferanse = begrensetRevurderingPeriodeGrunnlag?.beløpshistorikkBidragPeriodeGrunnlag?.referanse
        val erUtenHjemmel = begrensetRevurdering != null && !begrensetRevurdering.harHjemmelForskudd &&
            !begrensetRevurdering.harHjemmelBarnetillegg && !begrensetRevurdering.harHjemmelForholdsmessigFordeling
        val løpendeBidragUtenHjemmelBeregningGrunnlag =
            if (erUtenHjemmel) {
                LøpendeBidragUtenHjemmelBeregningGrunnlag(
                    referanse = løpendeBidragReferanse.takeIf { begrensetRevurdering.løpendeBidrag != null },
                    løpendeBidrag = begrensetRevurdering.løpendeBidrag,
                )
            } else {
                null
            }

        return BidragTilFordelingBeregningGrunnlag(
            underholdskostnadBeregningGrunnlag = underholdskostnadBeregningGrunnlag,
            bpAndelUnderholdskostnadBeregningGrunnlag = bpAndelUnderholdskostnadBeregningGrunnlag,
            barnetilleggBMBeregningGrunnlag = barnetilleggBMBeregningGrunnlag,
            samværsfradragBeregningGrunnlag = samværsfradragBeregningGrunnlag,
            bidragspliktigesAndelDeltBostedBeregningGrunnlag = bidragspliktigesAndelDeltBostedBeregningGrunnlag,
            søknadsbarnetBorHosBpGrunnlag = søknadsbarnetBorHosBpGrunnlag,
            forskuddBeregningGrunnlag = forskuddBeregningGrunnlag,
            løpendeBidragUtenHjemmelBeregningGrunnlag = løpendeBidragUtenHjemmelBeregningGrunnlag,
        )
    }

    // Mapper ut DelberegningBidragTilFordeling
    private fun mapDelberegningBidragTilFordeling(
        bidragTilFordelingPeriodeResultatListe: List<BidragTilFordelingPeriodeResultat>,
        mottattGrunnlag: BeregnGrunnlag,
    ): MutableList<GrunnlagDto> = bidragTilFordelingPeriodeResultatListe
        .mapNotNull {
            if (!it.resultat.erAvslag) {
                GrunnlagDto(
                    referanse = opprettDelberegningreferanse(
                        type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING,
                        periode = ÅrMånedsperiode(fom = it.periode.fom, til = null),
                        søknadsbarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
                        gjelderReferanse = mottattGrunnlag.grunnlagListe.bidragspliktig?.referanse ?: "bidragspliktig",
                    ),
                    type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING,
                    innhold = POJONode(
                        DelberegningBidragTilFordeling(
                            periode = it.periode,
                            bidragTilFordeling = it.resultat.bidragTilFordeling,
                            uMinusNettoBarnetilleggBM = it.resultat.uMinusNettoBarnetilleggBM,
                            bpAndelAvUMinusSamværsfradrag = it.resultat.bpAndelAvUMinusSamværsfradrag,
                            nettoBidragEtterBarnetilleggBM = it.resultat.nettoBidragEtterBarnetilleggBM,
                            bruttoBidragEtterBarnetilleggBM = it.resultat.bruttoBidragEtterBarnetilleggBM,
                            erBidragJustertForNettoBarnetilleggBM = it.resultat.erBidragJustertForNettoBarnetilleggBM,
                            erBegrensetTilForskudd = it.resultat.erBegrensetTilForskudd,
                            erLøpendeBidragVidereført = it.resultat.erLøpendeBidragVidereført,
                            bidragTilEvnevurdering = it.resultat.bidragTilEvnevurdering,
                        ),
                    ),
                    grunnlagsreferanseListe = it.resultat.grunnlagsreferanseListe.sorted(),
                    gjelderReferanse = mottattGrunnlag.grunnlagListe.bidragspliktig?.referanse,
                    gjelderBarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
                )
            } else {
                null
            }
        }.toMutableList()

// DELBEREGNING_SUM_BIDRAG_TIL_FORDELING

    // Lager en liste over alle bruddperioder basert på grunnlag som skal brukes i beregningen
    private fun lagBruddPeriodeListeSumBidragTilFordeling(
        beregningsperiode: ÅrMånedsperiode,
        grunnlagListe: SumBidragTilFordelingPeriodeGrunnlag,
    ): List<ÅrMånedsperiode> {
        val periodeListe = sequenceOf(grunnlagListe.beregningsperiode)
            .plus(grunnlagListe.bidragTilFordelingDelberegningPeriodeGrunnlagListe.asSequence().map { it.bidragTilFordelingPeriode.periode })
            .plus(
                grunnlagListe.bidragTilFordelingLøpendeBidragDelberegningPeriodeGrunnlagListe.asSequence()
                    .map { it.bidragTilFordelingLøpendeBidragPeriode.periode },
            )
            .plus(
                grunnlagListe.bidragTilFordelingPrivatAvtaleDelberegningPeriodeGrunnlagListe.asSequence()
                    .map { it.bidragTilFordelingPrivatAvtalePeriode.periode },
            )

        return lagBruddPeriodeListe(periodeListe, beregningsperiode)
    }

    // Lager grunnlag for sum bidrag til fordeling som ligger innenfor bruddPeriode
    private fun lagSumBidragTilFordelingBeregningGrunnlag(
        sumBidragTilFordelingPeriodeGrunnlag: SumBidragTilFordelingPeriodeGrunnlag,
        bruddPeriode: ÅrMånedsperiode,
        grunnlagListe: List<GrunnlagDto>,
    ): SumBidragTilFordelingBeregningGrunnlag {
        val bidragTilFordelingBeregningGrunnlagListe = sumBidragTilFordelingPeriodeGrunnlag.bidragTilFordelingDelberegningPeriodeGrunnlagListe
            .filter { it.bidragTilFordelingPeriode.periode.inneholder(bruddPeriode) }
            .map {
                BidragTilFordelingDelberegningBeregningGrunnlag(
                    referanse = it.referanse,
                    bidragTilFordeling = it.bidragTilFordelingPeriode.bidragTilFordeling,
                    bidragTilEvnevurdering = it.bidragTilFordelingPeriode.bidragTilEvnevurdering,
                )
            }

        // Henter ut grunnlagsobjekter som det henvises til i bidragTilFordelingBeregningGrunnlagListe
        val referanseBidragTilFordelingListe = bidragTilFordelingBeregningGrunnlagListe.map { it.referanse }.toSet()
        val barnBidragTilFordelingListe = grunnlagListe.filter { it.referanse in referanseBidragTilFordelingListe }

        val bidragTilFordelingLøpendeBidragBeregningGrunnlagListe =
            sumBidragTilFordelingPeriodeGrunnlag.bidragTilFordelingLøpendeBidragDelberegningPeriodeGrunnlagListe
                .filter { it.bidragTilFordelingLøpendeBidragPeriode.periode.inneholder(bruddPeriode) }
                .map {
                    BidragTilFordelingLøpendeBidragDelberegningBeregningGrunnlag(
                        referanse = it.referanse,
                        bidragTilFordeling = it.bidragTilFordelingLøpendeBidragPeriode.bidragTilFordelingNOK,
                        erNorskBidrag = it.bidragTilFordelingLøpendeBidragPeriode.erNorskBidrag,
                        erOppfostringsbidrag = it.bidragTilFordelingLøpendeBidragPeriode.erOppfostringsbidrag,
                    )
                }

        // Henter ut grunnlagsobjekter som det henvises til i bidragTilFordelingLøpendeBidragBeregningGrunnlagListe
        val referanseLøpendeBidragListe = bidragTilFordelingLøpendeBidragBeregningGrunnlagListe.map { it.referanse }.toSet()
        val barnLøpendeBidragListe = grunnlagListe.filter { it.referanse in referanseLøpendeBidragListe }

        val bidragTilFordelingPrivatAvtaleBeregningGrunnlagListe =
            sumBidragTilFordelingPeriodeGrunnlag.bidragTilFordelingPrivatAvtaleDelberegningPeriodeGrunnlagListe
                .filter { it.bidragTilFordelingPrivatAvtalePeriode.periode.inneholder(bruddPeriode) }
                .map {
                    BidragTilFordelingPrivatAvtaleDelberegningBeregningGrunnlag(
                        referanse = it.referanse,
                        bidragTilFordeling = it.bidragTilFordelingPrivatAvtalePeriode.bidragTilFordelingNOK,
                        erNorskBidrag = it.bidragTilFordelingPrivatAvtalePeriode.erNorskBidrag,
                    )
                }

        // Henter ut grunnlagsobjekter som det henvises til i privatAvtaleBeregningGrunnlagListe
        val referansePrivatAvtaleListe = bidragTilFordelingPrivatAvtaleBeregningGrunnlagListe.map { it.referanse }.toSet()
        val barnPrivatAvtaleListe = grunnlagListe.filter { it.referanse in referansePrivatAvtaleListe }

        // Henter ut grunnlagsobjekter fra barnPrivatAvtaleListe hvor gjelderBarnReferanse ikke finnes hverken i barnBidragTilFordelingListe eller
        // barnLøpendeBidragListe
        val barnSomBareFinnesIPrivatAvtaleListe = barnPrivatAvtaleListe
            .filterNot {
                it.gjelderBarnReferanse in barnBidragTilFordelingListe.map { barnBidragTilFordeling -> barnBidragTilFordeling.gjelderBarnReferanse }
            }
            .filterNot {
                it.gjelderBarnReferanse in barnLøpendeBidragListe.map { barnLøpendeBidrag -> barnLøpendeBidrag.gjelderBarnReferanse }
            }

        // For privat avtale skal bare grunnlag som ikke samtidig finnes i bidrag til fordeling eller løpende bidrag inkluderes.
        // Prioriteringsrekkefølgen ved overlapp er:
        // 1. Bidrag til fordeling (= ny beregning - av nye eller løpende bidrag)
        // 2. Bidrag til fordeling løpende bidrag (de som overlapper med bidrag til fordeling er allerede filtrert bort i orkestratoren)
        // 3. Privat avtale
        return SumBidragTilFordelingBeregningGrunnlag(
            bidragTilFordelingBeregningGrunnlagListe = bidragTilFordelingBeregningGrunnlagListe,
            bidragTilFordelingLøpendeBidragBeregningGrunnlagListe = bidragTilFordelingLøpendeBidragBeregningGrunnlagListe,
            bidragTilFordelingPrivatAvtaleBeregningGrunnlagListe = bidragTilFordelingPrivatAvtaleBeregningGrunnlagListe.filter {
                it.referanse in barnSomBareFinnesIPrivatAvtaleListe.map { privatAvtale -> privatAvtale.referanse }
            },
        )
    }

    // Mapper ut DelberegningSumBidragTilFordeling
    private fun mapDelberegningSumBidragTilFordeling(
        sumBidragTilFordelingPeriodeResultatListe: List<SumBidragTilFordelingPeriodeResultat>,
        bidragspliktigReferanse: String?,
    ): List<GrunnlagDto> = sumBidragTilFordelingPeriodeResultatListe
        .map {
            GrunnlagDto(
                referanse = opprettDelberegningreferanse(
                    type = Grunnlagstype.DELBEREGNING_SUM_BIDRAG_TIL_FORDELING,
                    periode = ÅrMånedsperiode(fom = it.periode.fom, til = null),
                    gjelderReferanse = bidragspliktigReferanse ?: "bidragspliktig",
                ),
                type = Grunnlagstype.DELBEREGNING_SUM_BIDRAG_TIL_FORDELING,
                innhold = POJONode(
                    DelberegningSumBidragTilFordeling(
                        periode = it.periode,
                        sumBidragTilFordeling = it.resultat.sumBidragTilFordeling,
                        sumPrioriterteBidragTilFordeling = it.resultat.sumPrioriterteBidragTilFordeling,
                        erKompletteGrunnlagForAlleLøpendeBidrag = it.resultat.erKompletteGrunnlagForAlleLøpendeBidrag,
                        sumBidragTilEvnevurdering = it.resultat.sumBidragTilEvnevurdering,
                    ),
                ),
                grunnlagsreferanseListe = it.resultat.grunnlagsreferanseListe.sorted(),
                gjelderReferanse = bidragspliktigReferanse,
            )
        }

// DELBEREGNING_EVNE_25PROSENTAVINNTEKT

    // Lager en liste over alle bruddperioder basert på grunnlag som skal brukes i beregningen
    private fun lagBruddPeriodeListeEvne25ProsentAvInntekt(
        grunnlagListe: Evne25ProsentAvInntektPeriodeGrunnlag,
        beregningsperiode: ÅrMånedsperiode,
        virkningFraPeriode: YearMonth? = null,
    ): List<ÅrMånedsperiode> {
        val periodeListe = sequenceOf(grunnlagListe.beregningsperiode)
            .plus(grunnlagListe.bidragsevneDelberegningPeriodeGrunnlagListe.asSequence().map { it.bidragsevnePeriode.periode })
            .plus(virkningFraPeriode?.let { sequenceOf(ÅrMånedsperiode(it, null)) } ?: emptySequence())

        return lagBruddPeriodeListe(periodeListe, beregningsperiode)
    }

    // Lager grunnlag for evne 25 prosent av inntekt som ligger innenfor bruddPeriode
    private fun lagEvne25ProsentAvInntektBeregningGrunnlag(
        evne25ProsentAvInntektPeriodeGrunnlag: Evne25ProsentAvInntektPeriodeGrunnlag,
        bruddPeriode: ÅrMånedsperiode,
    ): Evne25ProsentAvInntektBeregningGrunnlag {
        val bidragsevneBeregningGrunnlag = evne25ProsentAvInntektPeriodeGrunnlag.bidragsevneDelberegningPeriodeGrunnlagListe
            .firstOrNull { it.bidragsevnePeriode.periode.inneholder(bruddPeriode) }
            ?.let {
                BidragsevneDelberegningBeregningGrunnlag(
                    referanse = it.referanse,
                    beløp = it.bidragsevnePeriode.beløp,
                    sumInntekt25Prosent = it.bidragsevnePeriode.sumInntekt25Prosent,
                )
            }
            ?: throw IllegalArgumentException("Bidragsevne grunnlag mangler for periode $bruddPeriode")

        return Evne25ProsentAvInntektBeregningGrunnlag(
            bidragsevneBeregningGrunnlag = bidragsevneBeregningGrunnlag,
        )
    }

    // Mapper ut DelberegningEvne25ProsentAvInntekt
    private fun mapDelberegningEvne25ProsentAvInntekt(
        evne25ProsentAvInntektPeriodeResultatListe: List<Evne25ProsentAvInntektPeriodeResultat>,
        mottattGrunnlag: BeregnGrunnlag,
    ): List<GrunnlagDto> = evne25ProsentAvInntektPeriodeResultatListe
        .map {
            GrunnlagDto(
                referanse = opprettDelberegningreferanse(
                    type = Grunnlagstype.DELBEREGNING_EVNE_25PROSENTAVINNTEKT,
                    periode = ÅrMånedsperiode(fom = it.periode.fom, til = null),
                    søknadsbarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
                    gjelderReferanse = mottattGrunnlag.grunnlagListe.bidragspliktig?.referanse ?: "bidragspliktig",
                ),
                type = Grunnlagstype.DELBEREGNING_EVNE_25PROSENTAVINNTEKT,
                innhold = POJONode(
                    DelberegningEvne25ProsentAvInntekt(
                        periode = it.periode,
                        evneJustertFor25ProsentAvInntekt = it.resultat.evneJustertFor25ProsentAvInntekt,
                        erEvneJustertNedTil25ProsentAvInntekt = it.resultat.erEvneJustertNedTil25ProsentAvInntekt,
                    ),
                ),
                grunnlagsreferanseListe = it.resultat.grunnlagsreferanseListe.sorted(),
                gjelderReferanse = mottattGrunnlag.grunnlagListe.bidragspliktig?.referanse,
                gjelderBarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
            )
        }

// DELBEREGNING_ANDEL_AV_BIDRAGSEVNE

    // Lager en liste over alle bruddperioder basert på grunnlag som skal brukes i beregningen
    private fun lagBruddPeriodeListeAndelAvBidragsevne(
        grunnlagListe: AndelAvBidragsevnePeriodeGrunnlag,
        beregningsperiode: ÅrMånedsperiode,
        virkningFraPeriode: YearMonth? = null,
    ): List<ÅrMånedsperiode> {
        val periodeListe = sequenceOf(grunnlagListe.beregningsperiode)
            .plus(
                grunnlagListe.evne25ProsentAvInntektDelberegningPeriodeGrunnlagListe.asSequence()
                    .map { it.evne25ProsentAvInntektPeriode.periode },
            )
            .plus(grunnlagListe.sumBidragTilFordelingDelberegningPeriodeGrunnlagListe.asSequence().map { it.sumBidragTilFordelingPeriode.periode })
            .plus(grunnlagListe.bidragTilFordelingDelberegningPeriodeGrunnlagListe.asSequence().map { it.bidragTilFordelingPeriode.periode })
            .plus(virkningFraPeriode?.let { sequenceOf(ÅrMånedsperiode(it, null)) } ?: emptySequence())

        return lagBruddPeriodeListe(periodeListe, beregningsperiode)
    }

    // Lager grunnlag for andel av bidragsevne som ligger innenfor bruddPeriode
    private fun lagAndelAvBidragsevneBeregningGrunnlag(
        andelAvBidragsevnePeriodeGrunnlag: AndelAvBidragsevnePeriodeGrunnlag,
        bruddPeriode: ÅrMånedsperiode,
    ): AndelAvBidragsevneBeregningGrunnlag {
        val evne25ProsentAvInntektBeregningGrunnlag = andelAvBidragsevnePeriodeGrunnlag.evne25ProsentAvInntektDelberegningPeriodeGrunnlagListe
            .firstOrNull { it.evne25ProsentAvInntektPeriode.periode.inneholder(bruddPeriode) }
            ?.let {
                Evne25ProsentAvInntektDelberegningBeregningGrunnlag(
                    referanse = it.referanse,
                    evneJustertFor25ProsentAvInntekt = it.evne25ProsentAvInntektPeriode.evneJustertFor25ProsentAvInntekt,
                )
            }
            ?: throw IllegalArgumentException("Evne 25 prosent av inntekt grunnlag mangler for periode $bruddPeriode")
        val sumBidragTilFordelingBeregningGrunnlag = andelAvBidragsevnePeriodeGrunnlag.sumBidragTilFordelingDelberegningPeriodeGrunnlagListe
            .firstOrNull { it.sumBidragTilFordelingPeriode.periode.inneholder(bruddPeriode) }
            ?.let {
                SumBidragTilFordelingDelberegningBeregningGrunnlag(
                    referanse = it.referanse,
                    sumBidragTilFordeling = it.sumBidragTilFordelingPeriode.sumBidragTilFordeling,
                    sumPrioriterteBidragTilFordeling = it.sumBidragTilFordelingPeriode.sumPrioriterteBidragTilFordeling,
                    sumBidragTilEvnevurdering = it.sumBidragTilFordelingPeriode.sumBidragTilEvnevurdering,
                )
            }
            ?: throw IllegalArgumentException("Sum bidrag til fordeling grunnlag mangler for periode $bruddPeriode")
        val bidragTilFordelingBeregningGrunnlag = andelAvBidragsevnePeriodeGrunnlag.bidragTilFordelingDelberegningPeriodeGrunnlagListe
            .firstOrNull { it.bidragTilFordelingPeriode.periode.inneholder(bruddPeriode) }
            ?.let {
                BidragTilFordelingDelberegningBeregningGrunnlag(
                    referanse = it.referanse,
                    bidragTilFordeling = it.bidragTilFordelingPeriode.bidragTilFordeling,
                )
            }

        return AndelAvBidragsevneBeregningGrunnlag(
            evne25ProsentAvInntektBeregningGrunnlag = evne25ProsentAvInntektBeregningGrunnlag,
            sumBidragTilFordelingBeregningGrunnlag = sumBidragTilFordelingBeregningGrunnlag,
            bidragTilFordelingBeregningGrunnlag = bidragTilFordelingBeregningGrunnlag,
        )
    }

    // Mapper ut DelberegningAndelAvBidragsevne
    private fun mapDelberegningAndelAvBidragsevne(
        andelAvBidragsevnePeriodeResultatListe: List<AndelAvBidragsevnePeriodeResultat>,
        mottattGrunnlag: BeregnGrunnlag,
    ): List<GrunnlagDto> = andelAvBidragsevnePeriodeResultatListe
        .map {
            GrunnlagDto(
                referanse = opprettDelberegningreferanse(
                    type = Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE,
                    periode = ÅrMånedsperiode(fom = it.periode.fom, til = null),
                    søknadsbarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
                    gjelderReferanse = mottattGrunnlag.grunnlagListe.bidragspliktig?.referanse ?: "bidragspliktig",
                ),
                type = Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE,
                innhold = POJONode(
                    DelberegningAndelAvBidragsevne(
                        periode = it.periode,
                        sumBidragTilFordelingJustertForPrioriterteBidrag = it.resultat.sumBidragTilFordelingJustertForPrioriterteBidrag,
                        evneJustertForPrioriterteBidrag = it.resultat.evneJustertForPrioriterteBidrag,
                        andelAvSumBidragTilFordelingFaktor = it.resultat.andelAvSumBidragTilFordelingFaktor,
                        andelAvEvneBeløp = it.resultat.andelAvEvneBeløp,
                        bidragEtterFordeling = it.resultat.bidragEtterFordeling,
                        bruttoBidragJustertForEvneOg25Prosent = it.resultat.bruttoBidragJustertForEvneOg25Prosent,
                        harBPFullEvne = it.resultat.harBPFullEvne,
                    ),
                ),
                grunnlagsreferanseListe = it.resultat.grunnlagsreferanseListe.sorted(),
                gjelderReferanse = mottattGrunnlag.grunnlagListe.bidragspliktig?.referanse,
                gjelderBarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
            )
        }

    // DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG

    private fun hentValutakursperioder(
        valutakursGrunnlagListe: List<GrunnlagDto>,
        bidragsperioder: List<Pair<ÅrMånedsperiode, Valutakode>>,
    ): Sequence<ÅrMånedsperiode> {
        val utenlandskeBidrag = bidragsperioder.filter { (_, valutakode) -> valutakode != Valutakode.NOK }
        if (utenlandskeBidrag.isEmpty()) return emptySequence()

        return valutakursGrunnlagListe
            .filtrerOgKonverterBasertPåEgenReferanse<ValutakursGrunnlag>(Grunnlagstype.VALUTAKURS_GRUNNLAG)
            .asSequence()
            .mapNotNull { kurs ->
                val kursperiode = requireNotNull(kurs.innhold.periode) {
                    "Valutakursgrunnlaget må ha en periode ved beregning"
                }
                kursperiode.takeIf {
                    utenlandskeBidrag.any { (bidragperiode, valutakode) ->
                        // TODO: Skal endre til overlapper når overlapper er fikset i https://github.com/navikt/bidrag-backend/pull/583
                        kurs.innhold.inneholderValutakursTilNok(valutakode) && kursperiode.overlapperEksklusivTil(bidragperiode)
                    }
                }
            }
    }

    // Lager en liste over alle bruddperioder basert på grunnlag som skal brukes i beregningen
    private fun lagBruddPeriodeListeBidragTilFordelingLøpendeBidrag(
        grunnlagListe: BidragTilFordelingLøpendeBidragPeriodeGrunnlag,
        beregningsperiode: ÅrMånedsperiode,
        valutakursGrunnlagListe: List<GrunnlagDto>,
    ): List<ÅrMånedsperiode> {
        val periodeListe = sequenceOf(grunnlagListe.beregningsperiode)
            .plus(grunnlagListe.løpendeBidragPeriodeGrunnlagListe.asSequence().map { it.løpendeBidragPeriode.periode })
            .plus(grunnlagListe.samværsfradragDelberegningPeriodeGrunnlagListe.asSequence().map { it.samværsfradragPeriode.periode })
            .plus(
                hentValutakursperioder(
                    valutakursGrunnlagListe,
                    grunnlagListe.løpendeBidragPeriodeGrunnlagListe
                        .map { it.løpendeBidragPeriode.periode to it.løpendeBidragPeriode.valutakode },
                ),
            )

        val løpendeBidragPerioder = grunnlagListe.løpendeBidragPeriodeGrunnlagListe
            .asSequence()
            .map { it.løpendeBidragPeriode.periode }
            .toList()

        val bruddperiodeListe = lagBruddPeriodeListe(periodeListe, beregningsperiode)

        // Filtrerer bort evt. bruddperioder hvor det ikke finnes løpende bidrag pga. f.eks. midlertidig opphør
        return bruddperiodeListe.filter { periode ->
            løpendeBidragPerioder.any { løpendeBidragPeriode -> periode.omsluttesAv(løpendeBidragPeriode) }
        }
    }

    // Lager grunnlag for bidrag til fordeling løpende bidrag som ligger innenfor bruddPeriode
    private fun lagBidragTilFordelingLøpendeBidragBeregningGrunnlag(
        bidragTilFordelingLøpendeBidragPeriodeGrunnlag: BidragTilFordelingLøpendeBidragPeriodeGrunnlag,
        bruddPeriode: ÅrMånedsperiode,
        valutakursGrunnlagListe: List<GrunnlagDto>,
    ): BidragTilFordelingLøpendeBidragBeregningGrunnlag {
        val løpendeBidragBeregningGrunnlag = bidragTilFordelingLøpendeBidragPeriodeGrunnlag.løpendeBidragPeriodeGrunnlagListe
            .firstOrNull { it.løpendeBidragPeriode.periode.inneholder(bruddPeriode) }
            ?.let { LøpendeBidragTilFordelingBeregningGrunnlag(referanse = it.referanse, løpendeBidrag = it.løpendeBidragPeriode) }
            ?: throw IllegalArgumentException("Løpende bidrag grunnlag mangler for periode $bruddPeriode")
        val samværsfradragBeregningGrunnlag = bidragTilFordelingLøpendeBidragPeriodeGrunnlag.samværsfradragDelberegningPeriodeGrunnlagListe
            .firstOrNull { it.samværsfradragPeriode.periode.inneholder(bruddPeriode) }
            ?.let { SamværsfradragDelberegningBeregningGrunnlag(referanse = it.referanse, beløp = it.samværsfradragPeriode.beløp) }

        val valutakursBeregningGrunnlag = EndeligBidragMapperV2.mapValutakurs(
            hentValutakursGrunnlag(
                grunnlagListe = valutakursGrunnlagListe,
                periode = bruddPeriode,
                valutakode = løpendeBidragBeregningGrunnlag.løpendeBidrag.valutakode,
            ),
        )

        return BidragTilFordelingLøpendeBidragBeregningGrunnlag(
            løpendeBidragBeregningGrunnlag = løpendeBidragBeregningGrunnlag,
            samværsfradragBeregningGrunnlag = samværsfradragBeregningGrunnlag,
            valutakursBeregningGrunnlag = valutakursBeregningGrunnlag,
        )
    }

    // Mapper ut DelberegningBidragTilFordelingLøpendeBidrag
    private fun mapDelberegningBidragTilFordelingLøpendeBidrag(
        bidragTilFordelingLøpendeBidragPeriodeResultatListe: List<BidragTilFordelingLøpendeBidragPeriodeResultat>,
        mottattGrunnlag: BeregnGrunnlag,
    ): List<GrunnlagDto> = bidragTilFordelingLøpendeBidragPeriodeResultatListe
        .map {
            GrunnlagDto(
                referanse = opprettDelberegningreferanse(
                    type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG,
                    periode = ÅrMånedsperiode(fom = it.periode.fom, til = null),
                    søknadsbarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
                    gjelderReferanse = mottattGrunnlag.grunnlagListe.bidragspliktig?.referanse ?: "bidragspliktig",
                ),
                type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG,
                innhold = POJONode(
                    DelberegningBidragTilFordelingLøpendeBidrag(
                        periode = it.periode,
                        valutakode = it.resultat.valutakode,
                        reduksjonUnderholdskostnad = it.resultat.reduksjonUnderholdskostnad,
                        samværsfradrag = it.resultat.samværsfradrag,
                        bidragTilFordeling = it.resultat.bidragTilFordeling,
                        bidragTilFordelingNOK = it.resultat.bidragTilFordelingNOK,
                        erNorskBidrag = it.resultat.erNorskBidrag,
                        erOppfostringsbidrag = it.resultat.erOppfostringsbidrag,
                    ),
                ),
                grunnlagsreferanseListe = it.resultat.grunnlagsreferanseListe.sorted(),
                gjelderReferanse = mottattGrunnlag.grunnlagListe.bidragspliktig?.referanse,
                gjelderBarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
            )
        }

// DELBEREGNING_BIDRAG_TIL_FORDELING_PRIVAT_AVTALE

    // Lager en liste over alle bruddperioder basert på grunnlag som skal brukes i beregningen
    private fun lagBruddPeriodeListeBidragTilFordelingPrivatAvtale(
        grunnlagListe: BidragTilFordelingPrivatAvtalePeriodeGrunnlag,
        beregningsperiode: ÅrMånedsperiode,
        valutakursGrunnlagListe: List<GrunnlagDto>,
    ): List<ÅrMånedsperiode> {
        val periodeListe = sequenceOf(grunnlagListe.beregningsperiode)
            .plus(grunnlagListe.indeksreguleringPrivatAvtalePeriodeGrunnlagListe.asSequence().map { it.privatAvtalePeriode.periode })
            .plus(grunnlagListe.samværsfradragDelberegningPeriodeGrunnlagListe.asSequence().map { it.samværsfradragPeriode.periode })
            .plus(
                hentValutakursperioder(
                    valutakursGrunnlagListe,
                    grunnlagListe.indeksreguleringPrivatAvtalePeriodeGrunnlagListe
                        .map { it.privatAvtalePeriode.periode to it.privatAvtalePeriode.valutakode },
                ),
            )

        return lagBruddPeriodeListe(periodeListe, beregningsperiode)
    }

    // Lager grunnlag for bidrag til fordeling privat avtale som ligger innenfor bruddPeriode
    private fun lagBidragTilFordelingPrivatAvtaleBeregningGrunnlag(
        bidragTilFordelingPrivatAvtalePeriodeGrunnlag: BidragTilFordelingPrivatAvtalePeriodeGrunnlag,
        bruddPeriode: ÅrMånedsperiode,
        valutakursGrunnlagListe: List<GrunnlagDto>,
    ): BidragTilFordelingPrivatAvtaleBeregningGrunnlag? {
        val indeksreguleringPrivatAvtaleBeregningGrunnlag =
            bidragTilFordelingPrivatAvtalePeriodeGrunnlag.indeksreguleringPrivatAvtalePeriodeGrunnlagListe
                .firstOrNull { it.privatAvtalePeriode.periode.inneholder(bruddPeriode) }
                ?.let {
                    IndeksreguleringPrivatAvtaleDelberegningBeregningGrunnlag(
                        referanse = it.referanse,
                        indeksregulertBeløp = it.privatAvtalePeriode.indeksregulertBeløp,
                        valutakode = it.privatAvtalePeriode.valutakode,
                    )
                }
        val samværsfradragBeregningGrunnlag = bidragTilFordelingPrivatAvtalePeriodeGrunnlag.samværsfradragDelberegningPeriodeGrunnlagListe
            .firstOrNull { it.samværsfradragPeriode.periode.inneholder(bruddPeriode) }
            ?.let { SamværsfradragDelberegningBeregningGrunnlag(referanse = it.referanse, beløp = it.samværsfradragPeriode.beløp) }

        // Det kan mangle indeksregulering for den aktuelle perioden - da skal det heller ikke gjøres beregning
        return if (indeksreguleringPrivatAvtaleBeregningGrunnlag == null) {
            null
        } else {
            BidragTilFordelingPrivatAvtaleBeregningGrunnlag(
                privatAvtaleBeregningGrunnlag = bidragTilFordelingPrivatAvtalePeriodeGrunnlag.privatAvtaleGrunnlag,
                indeksreguleringPrivatAvtaleBeregningGrunnlag = indeksreguleringPrivatAvtaleBeregningGrunnlag,
                samværsfradragBeregningGrunnlag = samværsfradragBeregningGrunnlag,
                valutakursBeregningGrunnlag = EndeligBidragMapperV2.mapValutakurs(
                    hentValutakursGrunnlag(
                        grunnlagListe = valutakursGrunnlagListe,
                        periode = bruddPeriode,
                        valutakode = indeksreguleringPrivatAvtaleBeregningGrunnlag.valutakode,
                    ),
                ),
            )
        }
    }

    // Mapper ut DelberegningBidragTilFordelingPrivatAvtale
    private fun mapDelberegningBidragTilFordelingPrivatAvtale(
        bidragTilFordelingPrivatAvtalePeriodeResultatListe: List<BidragTilFordelingPrivatAvtalePeriodeResultat>,
        mottattGrunnlag: BeregnGrunnlag,
    ): List<GrunnlagDto> = bidragTilFordelingPrivatAvtalePeriodeResultatListe
        .map {
            GrunnlagDto(
                referanse = opprettDelberegningreferanse(
                    type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_PRIVAT_AVTALE,
                    periode = ÅrMånedsperiode(fom = it.periode.fom, til = null),
                    søknadsbarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
                    gjelderReferanse = mottattGrunnlag.grunnlagListe.bidragspliktig?.referanse ?: "bidragspliktig",
                ),
                type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_PRIVAT_AVTALE,
                innhold = POJONode(
                    DelberegningBidragTilFordelingPrivatAvtale(
                        periode = it.periode,
                        valutakode = it.resultat.valutakode,
                        indeksregulertBeløp = it.resultat.indeksregulertBeløp,
                        samværsfradrag = it.resultat.samværsfradrag,
                        bidragTilFordeling = it.resultat.bidragTilFordeling,
                        bidragTilFordelingNOK = it.resultat.bidragTilFordelingNOK,
                        erNorskBidrag = it.resultat.erNorskBidrag,
                    ),
                ),
                grunnlagsreferanseListe = it.resultat.grunnlagsreferanseListe.sorted(),
                gjelderReferanse = mottattGrunnlag.grunnlagListe.bidragspliktig?.referanse,
                gjelderBarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
            )
        }

// DELBEREGNING_BIDRAG_JUSTERT_FOR_BP_BARNETILLEGG

    // Lager en liste over alle bruddperioder basert på grunnlag som skal brukes i beregningen
    private fun lagBruddPeriodeListeBidragJustertForBPBarnetillegg(
        grunnlagListe: BidragJustertForBPBarnetilleggPeriodeGrunnlag,
        beregningsperiode: ÅrMånedsperiode,
        virkningFraPeriode: YearMonth? = null,
    ): List<ÅrMånedsperiode> {
        val periodeListe = sequenceOf(grunnlagListe.beregningsperiode)
            .plus(grunnlagListe.andelAvBidragsevneDelberegningPeriodeGrunnlagListe.asSequence().map { it.andelAvBidragsevnePeriode.periode })
            .plus(grunnlagListe.nettoBarnetilleggBPDelberegningPeriodeGrunnlagListe.asSequence().map { it.nettoBarnetilleggPeriode.periode })
            .plus(
                grunnlagListe.bidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlagListe.asSequence()
                    .map { it.bidragspliktigesAndelDeltBostedPeriode.periode },
            )
            .plus(virkningFraPeriode?.let { sequenceOf(ÅrMånedsperiode(it, null)) } ?: emptySequence())

        return lagBruddPeriodeListe(periodeListe, beregningsperiode)
    }

    // Lager grunnlag for bidrag justert for BP barnetillegg som ligger innenfor bruddPeriode
    private fun lagBidragJustertForBPBarnetilleggBeregningGrunnlag(
        bidragJustertForBPBarnetilleggPeriodeGrunnlag: BidragJustertForBPBarnetilleggPeriodeGrunnlag,
        bruddPeriode: ÅrMånedsperiode,
    ): BidragJustertForBPBarnetilleggBeregningGrunnlag {
        val andelAvBidragsevneBeregningGrunnlag = bidragJustertForBPBarnetilleggPeriodeGrunnlag.andelAvBidragsevneDelberegningPeriodeGrunnlagListe
            .firstOrNull { it.andelAvBidragsevnePeriode.periode.inneholder(bruddPeriode) }
            ?.let {
                AndelAvBidragsevneDelberegningBeregningGrunnlag(
                    referanse = it.referanse,
                    bidragEtterFordeling = it.andelAvBidragsevnePeriode.bidragEtterFordeling,
                )
            }
            ?: throw IllegalArgumentException("Andel av bidragsevne grunnlag mangler for periode $bruddPeriode")
        val barnetilleggBPBeregningGrunnlag = bidragJustertForBPBarnetilleggPeriodeGrunnlag.nettoBarnetilleggBPDelberegningPeriodeGrunnlagListe
            .firstOrNull { it.nettoBarnetilleggPeriode.periode.inneholder(bruddPeriode) }
            ?.let {
                BarnetilleggDelberegningBeregningGrunnlag(
                    referanse = it.referanse,
                    beløp = it.nettoBarnetilleggPeriode.summertNettoBarnetillegg,
                )
            }
        val bidragspliktigesAndelDeltBostedBeregningGrunnlag =
            bidragJustertForBPBarnetilleggPeriodeGrunnlag.bidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlagListe
                .firstOrNull { it.bidragspliktigesAndelDeltBostedPeriode.periode.inneholder(bruddPeriode) }
                ?.let {
                    BidragspliktigesAndelDeltBostedDelberegningBeregningGrunnlag(
                        referanse = it.referanse,
                        bpAndelAvUVedDeltBostedBeløp = it.bidragspliktigesAndelDeltBostedPeriode.bpAndelAvUVedDeltBostedBeløp,
                    )
                }

        return BidragJustertForBPBarnetilleggBeregningGrunnlag(
            andelAvBidragsevneBeregningGrunnlag = andelAvBidragsevneBeregningGrunnlag,
            barnetilleggBPBeregningGrunnlag = barnetilleggBPBeregningGrunnlag,
            bidragspliktigesAndelDeltBostedBeregningGrunnlag = bidragspliktigesAndelDeltBostedBeregningGrunnlag,
        )
    }

    // Mapper ut DelberegningBidragJustertForBPBarnetillegg
    private fun mapDelberegningBidragJustertForBPBarnetillegg(
        bidragJustertForBPBarnetilleggPeriodeResultatListe: List<BidragJustertForBPBarnetilleggPeriodeResultat>,
        mottattGrunnlag: BeregnGrunnlag,
    ): List<GrunnlagDto> = bidragJustertForBPBarnetilleggPeriodeResultatListe
        .map {
            GrunnlagDto(
                referanse = opprettDelberegningreferanse(
                    type = Grunnlagstype.DELBEREGNING_BIDRAG_JUSTERT_FOR_BP_BARNETILLEGG,
                    periode = ÅrMånedsperiode(fom = it.periode.fom, til = null),
                    søknadsbarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
                    gjelderReferanse = mottattGrunnlag.grunnlagListe.bidragspliktig?.referanse ?: "bidragspliktig",
                ),
                type = Grunnlagstype.DELBEREGNING_BIDRAG_JUSTERT_FOR_BP_BARNETILLEGG,
                innhold = POJONode(
                    DelberegningBidragJustertForBPBarnetillegg(
                        periode = it.periode,
                        bidragJustertForNettoBarnetilleggBP = it.resultat.bidragJustertForNettoBarnetilleggBP,
                        erBidragJustertTilNettoBarnetilleggBP = it.resultat.erBidragJustertTilNettoBarnetilleggBP,
                    ),
                ),
                grunnlagsreferanseListe = it.resultat.grunnlagsreferanseListe.sorted(),
                gjelderReferanse = mottattGrunnlag.grunnlagListe.bidragspliktig?.referanse,
                gjelderBarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
            )
        }

// SLUTTBEREGNING_BARNEBIDRAG

    // Lager en liste over alle bruddperioder basert på grunnlag som skal brukes i beregningen
    private fun lagBruddPeriodeListeSluttberegningBarnebidrag(
        grunnlagListe: SluttberegningBarnebidragV2PeriodeGrunnlag,
        beregningsperiode: ÅrMånedsperiode,
        virkningFraPeriode: YearMonth? = null,
        opprinneligBeregningPeriodeListe: List<ÅrMånedsperiode> = emptyList(),
    ): List<ÅrMånedsperiode> {
        val periodeListe = sequenceOf(grunnlagListe.beregningsperiode)
            .plus(
                grunnlagListe.bidragJustertForBPBarnetilleggDelberegningPeriodeGrunnlagListe.asSequence().map {
                    it.bidragJustertForBPBarnetilleggPeriode.periode
                },
            )
            .plus(grunnlagListe.samværsfradragDelberegningPeriodeGrunnlagListe.asSequence().map { it.samværsfradragPeriode.periode })
            .plus(
                grunnlagListe.bpAndelUnderholdskostnadDelberegningPeriodeGrunnlagListe.asSequence()
                    .map { it.bpAndelUnderholdskostnadPeriode.periode },
            )
            .plus(grunnlagListe.bostatusPeriodeGrunnlagListe.asSequence().map { it.bostatusPeriode.periode })
            .plus(
                grunnlagListe.bidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlagListe.asSequence()
                    .map { it.bidragspliktigesAndelDeltBostedPeriode.periode },
            )
            .plus(grunnlagListe.underholdskostnadDelberegningPeriodeGrunnlagListe.asSequence().map { it.underholdskostnadPeriode.periode })
            .plus(grunnlagListe.begrensetRevurderingPeriodeGrunnlag.bruddperioder())
            // Hjemmelen etter barnelova § 75 avhenger av hjemlene til de andre barna
            .plus(
                grunnlagListe.forholdsmessigFordelingHjemmelGrunnlag?.begrensetRevurderingOpprinneligeBarnListe.orEmpty().asSequence()
                    .flatMap { it.bruddperioder() },
            )
            .plus(virkningFraPeriode?.let { sequenceOf(ÅrMånedsperiode(it, null)) } ?: emptySequence())
            .plus(opprinneligBeregningPeriodeListe.asSequence())

        return lagBruddPeriodeListe(periodeListe, beregningsperiode)
    }

    // Hjemlene i en begrenset revurdering kan endre seg når forskuddet, det løpende bidraget eller BPs barnetillegg endrer seg, og fra
    // måneden en varslet hjemmel gjelder fra
    private fun BegrensetRevurderingV2PeriodeGrunnlag?.bruddperioder(): Sequence<ÅrMånedsperiode> = if (this == null) {
        emptySequence()
    } else {
        beløpshistorikkForskuddPeriodeGrunnlag?.beløpshistorikkPeriode?.beløpshistorikk.orEmpty().asSequence().map { it.periode }
            .plus(beløpshistorikkBidragPeriodeGrunnlag?.beløpshistorikkPeriode?.beløpshistorikk.orEmpty().asSequence().map { it.periode })
            .plus(nettoBarnetilleggBPDelberegningPeriodeGrunnlagListe.asSequence().map { it.nettoBarnetilleggPeriode.periode })
            .plus(varsletHjemmelPeriodeGrunnlagListe.asSequence().map { ÅrMånedsperiode(it.varsletHjemmel.gjelderFra, null) })
    }

    // Finner løpende forskudd, løpende bidrag og hjemlene etter barnelova § 70 sjette ledd og § 75 andre ledd for bruddPeriode.
    // § 75 gir bare hjemmel når partene er varslet, BP ikke har evne til å dekke bidragene for flere barn på vedtakstidspunktet, og minst ett
    // av barna i opprinnelig behandling har en egen hjemmel i perioden.
    private fun BegrensetRevurderingV2PeriodeGrunnlag.tilBeregningGrunnlag(
        bruddPeriode: ÅrMånedsperiode,
        forholdsmessigFordelingHjemmel: ForholdsmessigFordelingHjemmelGrunnlag? = null,
    ): BegrensetRevurderingBeregningGrunnlag {
        val varsletForholdsmessigFordeling = varsletHjemmelPeriodeGrunnlagListe.filter {
            it.varsletHjemmel.hjemmel == HjemmelEgetTiltak.BARNELOVA_PARAGRAF_75_ANDRE_LEDD && !it.varsletHjemmel.gjelderFra.isAfter(bruddPeriode.fom)
        }
        val harHjemmelForholdsmessigFordeling = forholdsmessigFordelingHjemmel != null &&
            varsletForholdsmessigFordeling.isNotEmpty() &&
            forholdsmessigFordelingHjemmel.erEvnesprekkPåVedtakstidspunkt &&
            forholdsmessigFordelingHjemmel.betalerBidragForFlereBarnPåVedtakstidspunkt &&
            forholdsmessigFordelingHjemmel.begrensetRevurderingOpprinneligeBarnListe.any { it == null || it.harEgenHjemmel(bruddPeriode) }

        val løpendeForskudd = beløpshistorikkForskuddPeriodeGrunnlag?.beløpIPeriode(bruddPeriode)
        val løpendeBidrag = beløpshistorikkBidragPeriodeGrunnlag?.beløpIPeriode(bruddPeriode)
        // § 70 sjette ledd gir hjemmel når BP mottar barnetillegg, uavhengig av størrelsen. Derfor brukes brutto og ikke netto barnetillegg.
        val barnetilleggBP = nettoBarnetilleggBPDelberegningPeriodeGrunnlagListe.firstOrNull {
            it.nettoBarnetilleggPeriode.periode.inneholder(bruddPeriode) && it.nettoBarnetilleggPeriode.summertBruttoBarnetillegg > BigDecimal.ZERO
        }
        val varsletBarnetillegg = varsletHjemmelPeriodeGrunnlagListe.filter {
            it.varsletHjemmel.hjemmel == HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD && !it.varsletHjemmel.gjelderFra.isAfter(bruddPeriode.fom)
        }
        val harHjemmelBarnetillegg = barnetilleggBP != null && varsletBarnetillegg.isNotEmpty()

        return BegrensetRevurderingBeregningGrunnlag(
            løpendeForskudd = løpendeForskudd,
            løpendeBidrag = løpendeBidrag,
            harHjemmelBarnetillegg = harHjemmelBarnetillegg,
            harHjemmelForholdsmessigFordeling = harHjemmelForholdsmessigFordeling,
            referanseListe = listOfNotNull(
                beløpshistorikkForskuddPeriodeGrunnlag?.referanse.takeIf { løpendeForskudd != null },
                beløpshistorikkBidragPeriodeGrunnlag?.referanse.takeIf { løpendeBidrag != null },
                barnetilleggBP?.referanse.takeIf { harHjemmelBarnetillegg },
            ) + (if (harHjemmelBarnetillegg) varsletBarnetillegg.map { it.referanse } else emptyList()) +
                (if (harHjemmelForholdsmessigFordeling) varsletForholdsmessigFordeling.map { it.referanse } else emptyList()),
        )
    }

    private fun BegrensetRevurderingV2PeriodeGrunnlag.erVarsletOmForholdsmessigFordeling(bruddPeriode: ÅrMånedsperiode) = varsletHjemmelPeriodeGrunnlagListe.any {
        it.varsletHjemmel.hjemmel == HjemmelEgetTiltak.BARNELOVA_PARAGRAF_75_ANDRE_LEDD && !it.varsletHjemmel.gjelderFra.isAfter(bruddPeriode.fom)
    }

    // Forskotteringsloven § 3 eller barnelova § 70 sjette ledd gir hjemmel til å ta opp bidraget i perioden
    private fun BegrensetRevurderingV2PeriodeGrunnlag.harEgenHjemmel(bruddPeriode: ÅrMånedsperiode) = tilBeregningGrunnlag(bruddPeriode)
        .let { it.harHjemmelForskudd || it.harHjemmelBarnetillegg }

    private fun BeløpshistorikkPeriodeGrunnlag.beløpIPeriode(bruddPeriode: ÅrMånedsperiode): BigDecimal? = beløpshistorikkPeriode.beløpshistorikk
        .firstOrNull { it.periode.inneholder(bruddPeriode) }
        ?.beløp

    // Lager grunnlag for sluttberegning barnebidrag som ligger innenfor bruddPeriode
    private fun lagSluttberegningBarnebidragBeregningGrunnlag(
        sluttberegningBarnebidragBeregnetPeriodeGrunnlag: SluttberegningBarnebidragV2PeriodeGrunnlag,
        bruddPeriode: ÅrMånedsperiode,
    ): SluttberegningBarnebidragV2BeregningGrunnlag {
        val bidragJustertForBPBarnetilleggBeregningGrunnlag =
            sluttberegningBarnebidragBeregnetPeriodeGrunnlag.bidragJustertForBPBarnetilleggDelberegningPeriodeGrunnlagListe
                .firstOrNull { it.bidragJustertForBPBarnetilleggPeriode.periode.inneholder(bruddPeriode) }
                ?.let {
                    BidragJustertForBPBarnetilleggDelberegningBeregningGrunnlag(
                        referanse = it.referanse,
                        bidragJustertForNettoBarnetilleggBP = it.bidragJustertForBPBarnetilleggPeriode.bidragJustertForNettoBarnetilleggBP,
                    )
                }
                ?: throw IllegalArgumentException("Bidrag justert for netto barnetillegg BP grunnlag mangler for periode $bruddPeriode")
        val samværsfradragBeregningGrunnlag = sluttberegningBarnebidragBeregnetPeriodeGrunnlag.samværsfradragDelberegningPeriodeGrunnlagListe
            .firstOrNull { it.samværsfradragPeriode.periode.inneholder(bruddPeriode) }
            ?.let { SamværsfradragDelberegningBeregningGrunnlag(referanse = it.referanse, beløp = it.samværsfradragPeriode.beløp) }
            ?: throw IllegalArgumentException("Samværsfradrag grunnlag mangler for periode $bruddPeriode")
        val bpAndelUnderholdskostnadBeregningGrunnlag =
            sluttberegningBarnebidragBeregnetPeriodeGrunnlag.bpAndelUnderholdskostnadDelberegningPeriodeGrunnlagListe
                .firstOrNull { it.bpAndelUnderholdskostnadPeriode.periode.inneholder(bruddPeriode) }
                ?.let {
                    BpAndelUnderholdskostnadDelberegningBeregningGrunnlag(
                        referanse = it.referanse,
                        andelBeløp = it.bpAndelUnderholdskostnadPeriode.andelBeløp,
                        andelFaktor = it.bpAndelUnderholdskostnadPeriode.endeligAndelFaktor,
                        barnetErSelvforsørget = it.bpAndelUnderholdskostnadPeriode.barnetErSelvforsørget,
                    )
                }
                ?: throw IllegalArgumentException("BP andel underholdskostnad grunnlag mangler for periode $bruddPeriode")
        val søknadsbarnetBorHosBpGrunnlag = sluttberegningBarnebidragBeregnetPeriodeGrunnlag.bostatusPeriodeGrunnlagListe
            .firstOrNull { it.bostatusPeriode.periode.inneholder(bruddPeriode) }
            ?.let {
                SøknadsbarnetBorHosBpGrunnlag(
                    referanse = it.referanse,
                    søknadsbarnetBorHosBp = it.bostatusPeriode.bostatus == Bostatuskode.MED_FORELDER,
                )
            }
            ?: throw IllegalArgumentException("Bostatus grunnlag mangler for periode $bruddPeriode")
        val bidragspliktigesAndelDeltBostedBeregningGrunnlag =
            sluttberegningBarnebidragBeregnetPeriodeGrunnlag.bidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlagListe
                .firstOrNull { it.bidragspliktigesAndelDeltBostedPeriode.periode.inneholder(bruddPeriode) }
                ?.let {
                    BidragspliktigesAndelDeltBostedDelberegningBeregningGrunnlag(
                        referanse = it.referanse,
                        bpAndelAvUVedDeltBostedBeløp = it.bidragspliktigesAndelDeltBostedPeriode.bpAndelAvUVedDeltBostedBeløp,
                    )
                }

        val underholdskostnadBeregningGrunnlag =
            sluttberegningBarnebidragBeregnetPeriodeGrunnlag.underholdskostnadDelberegningPeriodeGrunnlagListe
                .firstOrNull { it.underholdskostnadPeriode.periode.inneholder(bruddPeriode) }
                ?.let {
                    UnderholdskostnadDelberegningBeregningGrunnlag(
                        referanse = it.referanse,
                        beløp = it.underholdskostnadPeriode.underholdskostnad,
                        forpleining = it.underholdskostnadPeriode.forpleining,
                    )
                }

        return SluttberegningBarnebidragV2BeregningGrunnlag(
            bidragJustertForBPBarnetilleggBeregningGrunnlag = bidragJustertForBPBarnetilleggBeregningGrunnlag,
            samværsfradragBeregningGrunnlag = samværsfradragBeregningGrunnlag,
            bpAndelUnderholdskostnadBeregningGrunnlag = bpAndelUnderholdskostnadBeregningGrunnlag,
            søknadsbarnetBorHosBpGrunnlag = søknadsbarnetBorHosBpGrunnlag,
            bidragspliktigesAndelDeltBostedBeregningGrunnlag = bidragspliktigesAndelDeltBostedBeregningGrunnlag,
            underholdskostnadBeregningGrunnlag = underholdskostnadBeregningGrunnlag,
            begrensetRevurderingBeregningGrunnlag =
            sluttberegningBarnebidragBeregnetPeriodeGrunnlag.begrensetRevurderingPeriodeGrunnlag?.tilBeregningGrunnlag(
                bruddPeriode = bruddPeriode,
                forholdsmessigFordelingHjemmel = sluttberegningBarnebidragBeregnetPeriodeGrunnlag.forholdsmessigFordelingHjemmelGrunnlag,
            ),
        )
    }

    // Mapper ut SluttberegningBarnebidragV2
    private fun mapSluttberegningBarnebidrag(
        sluttberegningBarnebidragPeriodeResultatListe: List<SluttberegningBarnebidragV2PeriodeResultat>,
        mottattGrunnlag: BeregnGrunnlag,
    ): List<GrunnlagDto> = sluttberegningBarnebidragPeriodeResultatListe
        .map {
            GrunnlagDto(
                referanse = opprettSluttberegningreferanse(
                    barnreferanse = mottattGrunnlag.søknadsbarnReferanse,
                    type = Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG,
                    periode = ÅrMånedsperiode(fom = it.periode.fom, til = null),
                ),
                type = Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG,
                innhold = POJONode(
                    SluttberegningBarnebidragV2(
                        periode = it.periode,
                        beregnetBeløp = it.resultat.beregnetBeløp,
                        resultatBeløp = it.resultat.resultatBeløp,
                        barnetErSelvforsørget = it.resultat.barnetErSelvforsørget,
                        ikkeOmsorgForBarnet = it.resultat.ikkeOmsorgForBarnet,
                        bidragIkkeBeregnetDeltBosted = it.resultat.bidragIkkeBeregnetDeltBosted,
                        forpleiningDekkerUnderholdskostnaden = it.resultat.forpleiningDekkerUnderholdskostnaden,
                        bidragJustertTilForskuddssats = it.resultat.bidragJustertTilForskuddssats,
                        uendretBidrag = it.resultat.uendretBidrag,
                        løpendeForskudd = it.resultat.løpendeForskudd,
                    ),
                ),
                grunnlagsreferanseListe = it.resultat.grunnlagsreferanseListe.sorted(),
                gjelderReferanse = mottattGrunnlag.grunnlagListe.bidragspliktig?.referanse,
                gjelderBarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
            )
        }
}
