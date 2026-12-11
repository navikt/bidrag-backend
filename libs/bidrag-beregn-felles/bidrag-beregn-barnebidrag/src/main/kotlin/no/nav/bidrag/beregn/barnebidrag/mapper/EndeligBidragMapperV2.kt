package no.nav.bidrag.beregn.barnebidrag.mapper

import no.nav.bidrag.beregn.barnebidrag.bo.AndelAvBidragsevneDelberegningPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.AndelAvBidragsevnePeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BegrensetRevurderingV2PeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BeløpshistorikkPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragJustertForBPBarnetilleggDelberegningPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragJustertForBPBarnetilleggPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingDelberegningPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingLøpendeBidragDelberegningPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingLøpendeBidragPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingPrivatAvtaleDelberegningPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingPrivatAvtalePeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragsevneDelberegningPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragspliktigesAndelDeltBostedPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BostatusPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BpAndelUnderholdskostnadDelberegningPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.Evne25ProsentAvInntektDelberegningPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.Evne25ProsentAvInntektPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.IndeksreguleringPrivatAvtaleDelberegningPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.LøpendeBidragPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.NettoBarnetilleggDelberegningPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.PrivatAvtaleGrunnlagTilBeregning
import no.nav.bidrag.beregn.barnebidrag.bo.SamværsfradragDelberegningPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SamværsklassePeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SluttberegningBarnebidragV2PeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SumBidragTilFordelingDelberegningPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SumBidragTilFordelingPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.UnderholdskostnadDelberegningPeriodeGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.ValutakursGrunnlagTilBeregning
import no.nav.bidrag.beregn.barnebidrag.bo.VarsletHjemmelPeriodeGrunnlag
import no.nav.bidrag.beregn.core.service.mapper.CoreMapper
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.beregning.felles.BeregnGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.BeløpshistorikkGrunnlag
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
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningUnderholdskostnad
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.PrivatAvtaleGrunnlagV2
import no.nav.bidrag.transport.behandling.felles.grunnlag.SamværsklassePeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.SøknadGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.ValutakursGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.VarsletHjemmelGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.filtrerOgKonverterBasertPåEgenReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.filtrerOgKonverterBasertPåFremmedReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt

internal object EndeligBidragMapperV2 : CoreMapper() {
    fun mapBidragspliktigesAndelDeltBostedGrunnlag(mottattGrunnlag: BeregnGrunnlag) = BidragspliktigesAndelDeltBostedPeriodeGrunnlag(
        beregningsperiode = mottattGrunnlag.periode,
        underholdskostnadDelberegningPeriodeGrunnlagListe = mapUnderholdskostnad(mottattGrunnlag),
        bpAndelUnderholdskostnadDelberegningPeriodeGrunnlagListe = mapBpAndelUnderholdskostnad(mottattGrunnlag),
        samværsklassePeriodeGrunnlagListe = mapSamværsklasse(mottattGrunnlag),
    )

    fun mapBidragTilFordelingGrunnlag(mottattGrunnlag: BeregnGrunnlag) = BidragTilFordelingPeriodeGrunnlag(
        beregningsperiode = mottattGrunnlag.periode,
        underholdskostnadDelberegningPeriodeGrunnlagListe = mapUnderholdskostnad(mottattGrunnlag),
        bpAndelUnderholdskostnadDelberegningPeriodeGrunnlagListe = mapBpAndelUnderholdskostnad(mottattGrunnlag),
        nettoBarnetilleggBMDelberegningPeriodeGrunnlagListe = mapNettoBarnetillegg(
            beregnGrunnlag = mottattGrunnlag,
            referanseTilRolle = finnReferanseTilRolle(
                grunnlagListe = mottattGrunnlag.grunnlagListe,
                grunnlagstype = Grunnlagstype.PERSON_BIDRAGSMOTTAKER,
            ),
        ),
        samværsfradragDelberegningPeriodeGrunnlagListe = mapSamværsfradrag(
            beregnGrunnlag = mottattGrunnlag.grunnlagListe,
            gjelderBarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
        ),
        bidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlagListe = mapBidragspliktigesAndelDeltBosted(
            beregnGrunnlag = mottattGrunnlag.grunnlagListe,
            gjelderBarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
        ),
        bostatusPeriodeGrunnlagListe = mapBostatus(mottattGrunnlag, søknadsbarnReferanse = mottattGrunnlag.søknadsbarnReferanse),
    )

    fun mapSumBidragTilFordelingGrunnlag(beregningsperiode: ÅrMånedsperiode, mottattGrunnlagListe: List<BeregnGrunnlag>) = SumBidragTilFordelingPeriodeGrunnlag(
        beregningsperiode = beregningsperiode,
        bidragTilFordelingDelberegningPeriodeGrunnlagListe = mapBidragTilFordelingFraBeregnGrunnlagListe(mottattGrunnlagListe),
        bidragTilFordelingLøpendeBidragDelberegningPeriodeGrunnlagListe = mapBidragTilFordelingLøpendeBidrag(
            mottattGrunnlagListe.flatMap
                { it.grunnlagListe },
        ),
        bidragTilFordelingPrivatAvtaleDelberegningPeriodeGrunnlagListe = mapBidragTilFordelingPrivatAvtale(
            mottattGrunnlagListe.flatMap
                { it.grunnlagListe },
        ),
    )

    fun mapEvne25ProsentAvInntektGrunnlag(mottattGrunnlag: BeregnGrunnlag) = Evne25ProsentAvInntektPeriodeGrunnlag(
        beregningsperiode = mottattGrunnlag.periode,
        bidragsevneDelberegningPeriodeGrunnlagListe = mapBidragsevne(mottattGrunnlag),
    )

    fun mapAndelAvBidragsevneGrunnlag(mottattGrunnlag: BeregnGrunnlag) = AndelAvBidragsevnePeriodeGrunnlag(
        beregningsperiode = mottattGrunnlag.periode,
        evne25ProsentAvInntektDelberegningPeriodeGrunnlagListe = mapEvne25ProsentAvInntekt(mottattGrunnlag),
        sumBidragTilFordelingDelberegningPeriodeGrunnlagListe = mapSumBidragTilFordeling(mottattGrunnlag),
        bidragTilFordelingDelberegningPeriodeGrunnlagListe = mapBidragTilFordeling(
            grunnlagListe = mottattGrunnlag.grunnlagListe,
            gjelderBarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
        ),
    )

    fun mapBidragTilFordelingLøpendeBidragGrunnlag(mottattGrunnlag: BeregnGrunnlag, valutakursGrunnlag: GrunnlagDto?) = BidragTilFordelingLøpendeBidragPeriodeGrunnlag(
        beregningsperiode = mottattGrunnlag.periode,
        løpendeBidragPeriodeGrunnlagListe = mapLøpendeBidrag(mottattGrunnlag),
        samværsfradragDelberegningPeriodeGrunnlagListe = mapSamværsfradrag(
            beregnGrunnlag = mottattGrunnlag.grunnlagListe,
            gjelderBarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
        ),
        valutakursGrunnlag = mapValutakurs(valutakursGrunnlag),
    )

    fun mapBidragTilFordelingPrivatAvtaleGrunnlag(mottattGrunnlag: BeregnGrunnlag, valutakursGrunnlag: GrunnlagDto?) = BidragTilFordelingPrivatAvtalePeriodeGrunnlag(
        beregningsperiode = mottattGrunnlag.periode,
        privatAvtaleGrunnlag = mapPrivatAvtaleGrunnlag(mottattGrunnlag),
        indeksreguleringPrivatAvtalePeriodeGrunnlagListe = mapIndeksreguleringPrivatAvtale(mottattGrunnlag),
        samværsfradragDelberegningPeriodeGrunnlagListe = mapSamværsfradrag(
            beregnGrunnlag = mottattGrunnlag.grunnlagListe,
            gjelderBarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
        ),
        valutakursGrunnlag = mapValutakurs(valutakursGrunnlag),
    )

    fun mapBidragJustertForBPBarnetilleggGrunnlag(mottattGrunnlag: BeregnGrunnlag) = BidragJustertForBPBarnetilleggPeriodeGrunnlag(
        beregningsperiode = mottattGrunnlag.periode,
        andelAvBidragsevneDelberegningPeriodeGrunnlagListe = mapAndelAvBidragsevne(mottattGrunnlag),
        nettoBarnetilleggBPDelberegningPeriodeGrunnlagListe = mapNettoBarnetillegg(
            beregnGrunnlag = mottattGrunnlag,
            referanseTilRolle = finnReferanseTilRolle(
                grunnlagListe = mottattGrunnlag.grunnlagListe,
                grunnlagstype = Grunnlagstype.PERSON_BIDRAGSPLIKTIG,
            ),
        ),
        bidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlagListe = mapBidragspliktigesAndelDeltBosted(
            beregnGrunnlag = mottattGrunnlag.grunnlagListe,
            gjelderBarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
        ),
    )

    fun mapSluttberegningBarnebidragGrunnlag(
        mottattGrunnlag: BeregnGrunnlag,
        erRevurderingsbarnUtenEgenHjemmel: Boolean = false,
    ) = SluttberegningBarnebidragV2PeriodeGrunnlag(
        beregningsperiode = mottattGrunnlag.periode,
        bidragJustertForBPBarnetilleggDelberegningPeriodeGrunnlagListe = mapBidragJustertForBPBarnetillegg(mottattGrunnlag),
        samværsfradragDelberegningPeriodeGrunnlagListe = mapSamværsfradrag(
            beregnGrunnlag = mottattGrunnlag.grunnlagListe,
            gjelderBarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
        ),
        bpAndelUnderholdskostnadDelberegningPeriodeGrunnlagListe = mapBpAndelUnderholdskostnad(mottattGrunnlag),
        bostatusPeriodeGrunnlagListe = mapBostatus(beregnGrunnlag = mottattGrunnlag, søknadsbarnReferanse = mottattGrunnlag.søknadsbarnReferanse),
        bidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlagListe = mapBidragspliktigesAndelDeltBosted(
            beregnGrunnlag = mottattGrunnlag.grunnlagListe,
            gjelderBarnReferanse = mottattGrunnlag.søknadsbarnReferanse,
        ),
        underholdskostnadDelberegningPeriodeGrunnlagListe = mapUnderholdskostnad(mottattGrunnlag),
        begrensetRevurderingPeriodeGrunnlag =
        if (erRevurderingsbarnUtenEgenHjemmel) {
            mapBegrensetRevurderingRevurderingsbarn(mottattGrunnlag)
        } else {
            mapBegrensetRevurdering(mottattGrunnlag)
        },
    )

    // Gir null når bidraget for søknadsbarnet ikke er tatt opp som begrenset revurdering. Har barnet også en annen søknad, gir den søknaden
    // hjemmel til å endre bidraget, og reglene for begrenset revurdering gjelder ikke.
    fun mapBegrensetRevurdering(mottattGrunnlag: BeregnGrunnlag): BegrensetRevurderingV2PeriodeGrunnlag? {
        val søknadListe = mottattGrunnlag.grunnlagListe
            .filtrerOgKonverterBasertPåEgenReferanse<SøknadGrunnlag>(Grunnlagstype.SØKNAD)
            .filter { it.gjelderBarnReferanse == null || it.gjelderBarnReferanse == mottattGrunnlag.søknadsbarnReferanse }
        if (søknadListe.isEmpty() || søknadListe.any { !it.innhold.begrensetRevurdering }) return null

        return mapBegrensetRevurderingGrunnlag(mottattGrunnlag, medForskudd = true)
    }

    // Et revurderingsbarn er ikke selv tatt opp etter forskotteringsloven § 3, så forskuddet til barnet gir ingen hjemmel. Når alle barna i
    // opprinnelig behandling er tatt opp som begrenset revurdering, kan bidraget til revurderingsbarnet bare endres etter barnelova § 75.
    private fun mapBegrensetRevurderingRevurderingsbarn(mottattGrunnlag: BeregnGrunnlag) = mapBegrensetRevurderingGrunnlag(mottattGrunnlag, medForskudd = false)

    private fun mapBegrensetRevurderingGrunnlag(mottattGrunnlag: BeregnGrunnlag, medForskudd: Boolean): BegrensetRevurderingV2PeriodeGrunnlag {
        val beløpshistorikkBidragType =
            if (mottattGrunnlag.stønadstype == Stønadstype.BIDRAG18AAR) Grunnlagstype.BELØPSHISTORIKK_BIDRAG_18_ÅR else Grunnlagstype.BELØPSHISTORIKK_BIDRAG
        return BegrensetRevurderingV2PeriodeGrunnlag(
            beløpshistorikkForskuddPeriodeGrunnlag =
            if (medForskudd) mapBeløpshistorikk(mottattGrunnlag, Grunnlagstype.BELØPSHISTORIKK_FORSKUDD) else null,
            beløpshistorikkBidragPeriodeGrunnlag = mapBeløpshistorikk(mottattGrunnlag, beløpshistorikkBidragType),
            nettoBarnetilleggBPDelberegningPeriodeGrunnlagListe = mapNettoBarnetillegg(
                beregnGrunnlag = mottattGrunnlag,
                referanseTilRolle = finnReferanseTilRolle(
                    grunnlagListe = mottattGrunnlag.grunnlagListe,
                    grunnlagstype = Grunnlagstype.PERSON_BIDRAGSPLIKTIG,
                ),
            ),
            varsletHjemmelPeriodeGrunnlagListe = mottattGrunnlag.grunnlagListe
                .filtrerOgKonverterBasertPåEgenReferanse<VarsletHjemmelGrunnlag>(Grunnlagstype.VARSLET_HJEMMEL)
                .filter { it.gjelderBarnReferanse == null || it.gjelderBarnReferanse == mottattGrunnlag.søknadsbarnReferanse }
                .map { VarsletHjemmelPeriodeGrunnlag(referanse = it.referanse, varsletHjemmel = it.innhold) },
            bidragTilFordelingBegrensetTilForskuddPeriodeListe = mottattGrunnlag.grunnlagListe
                .filtrerOgKonverterBasertPåEgenReferanse<DelberegningBidragTilFordeling>(Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING)
                .filter { it.gjelderBarnReferanse == mottattGrunnlag.søknadsbarnReferanse && it.innhold.erBegrensetTilForskudd }
                .map { it.innhold.periode },
        )
    }

    private fun mapBeløpshistorikk(beregnGrunnlag: BeregnGrunnlag, grunnlagstype: Grunnlagstype): BeløpshistorikkPeriodeGrunnlag? = beregnGrunnlag.grunnlagListe
        .filtrerOgKonverterBasertPåEgenReferanse<BeløpshistorikkGrunnlag>(grunnlagType = grunnlagstype)
        .map { BeløpshistorikkPeriodeGrunnlag(referanse = it.referanse, beløpshistorikkPeriode = it.innhold) }
        .firstOrNull()

    private fun mapUnderholdskostnad(beregnGrunnlag: BeregnGrunnlag): List<UnderholdskostnadDelberegningPeriodeGrunnlag> {
        try {
            return beregnGrunnlag.grunnlagListe
                .filtrerOgKonverterBasertPåEgenReferanse<DelberegningUnderholdskostnad>(Grunnlagstype.DELBEREGNING_UNDERHOLDSKOSTNAD)
                .filter { it.gjelderBarnReferanse == null || it.gjelderBarnReferanse == beregnGrunnlag.søknadsbarnReferanse }
                .map {
                    UnderholdskostnadDelberegningPeriodeGrunnlag(
                        referanse = it.referanse,
                        underholdskostnadPeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.DELBEREGNING_UNDERHOLDSKOSTNAD er ikke gyldig: " + e.message,
            )
        }
    }

    private fun mapBpAndelUnderholdskostnad(beregnGrunnlag: BeregnGrunnlag): List<BpAndelUnderholdskostnadDelberegningPeriodeGrunnlag> {
        try {
            return beregnGrunnlag.grunnlagListe
                .filtrerOgKonverterBasertPåFremmedReferanse<DelberegningBidragspliktigesAndel>(
                    grunnlagType = Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_ANDEL,
                    gjelderBarnReferanse = beregnGrunnlag.søknadsbarnReferanse,
                )
                .map {
                    BpAndelUnderholdskostnadDelberegningPeriodeGrunnlag(
                        referanse = it.referanse,
                        bpAndelUnderholdskostnadPeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_ANDEL er ikke gyldig: " +
                    e.message,
            )
        }
    }

    private fun mapSamværsfradrag(beregnGrunnlag: List<GrunnlagDto>, gjelderBarnReferanse: String): List<SamværsfradragDelberegningPeriodeGrunnlag> {
        try {
            return beregnGrunnlag
                .filtrerOgKonverterBasertPåFremmedReferanse<DelberegningSamværsfradrag>(
                    grunnlagType = Grunnlagstype.DELBEREGNING_SAMVÆRSFRADRAG,
                    gjelderBarnReferanse = gjelderBarnReferanse,
                )
                .map {
                    SamværsfradragDelberegningPeriodeGrunnlag(
                        referanse = it.referanse,
                        barnReferanse = it.gjelderBarnReferanse,
                        samværsfradragPeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.DELBEREGNING_SAMVÆRSFRADRAG er ikke gyldig: " + e.message,
            )
        }
    }

    private fun mapNettoBarnetillegg(beregnGrunnlag: BeregnGrunnlag, referanseTilRolle: String): List<NettoBarnetilleggDelberegningPeriodeGrunnlag> {
        try {
            return beregnGrunnlag.grunnlagListe
                .filtrerOgKonverterBasertPåFremmedReferanse<DelberegningNettoBarnetillegg>(
                    grunnlagType = Grunnlagstype.DELBEREGNING_NETTO_BARNETILLEGG,
                    referanse = referanseTilRolle,
                )
                .map {
                    NettoBarnetilleggDelberegningPeriodeGrunnlag(
                        referanse = it.referanse,
                        nettoBarnetilleggPeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.DELBEREGNING_NETTO_BARNETILLEGG er ikke gyldig: " + e.message,
            )
        }
    }

    private fun mapBidragspliktigesAndelDeltBosted(
        beregnGrunnlag: List<GrunnlagDto>,
        gjelderBarnReferanse: String,
    ): List<BidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlag> {
        try {
            return beregnGrunnlag
                .filtrerOgKonverterBasertPåFremmedReferanse<DelberegningBidragspliktigesAndelDeltBosted>(
                    grunnlagType = Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_ANDEL_DELT_BOSTED,
                    gjelderBarnReferanse = gjelderBarnReferanse,
                )
                .map {
                    BidragspliktigesAndelDeltBostedDelberegningPeriodeGrunnlag(
                        referanse = it.referanse,
                        bidragspliktigesAndelDeltBostedPeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_ANDEL_DELT_BOSTED er ikke " +
                    "gyldig: " + e.message,
            )
        }
    }

    private fun mapBidragTilFordelingFraBeregnGrunnlagListe(
        beregnGrunnlagListe: List<BeregnGrunnlag>,
    ): List<BidragTilFordelingDelberegningPeriodeGrunnlag> = mapBidragTilFordeling(grunnlagListe = beregnGrunnlagListe.flatMap { it.grunnlagListe })

    private fun mapBidragTilFordeling(
        grunnlagListe: List<GrunnlagDto>,
        gjelderBarnReferanse: String? = null,
    ): List<BidragTilFordelingDelberegningPeriodeGrunnlag> {
        try {
            return grunnlagListe
                .filtrerOgKonverterBasertPåFremmedReferanse<DelberegningBidragTilFordeling>(
                    grunnlagType = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING,
                    gjelderBarnReferanse = gjelderBarnReferanse,
                )
                .map {
                    BidragTilFordelingDelberegningPeriodeGrunnlag(
                        referanse = it.referanse,
                        bidragTilFordelingPeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING er ikke gyldig: " +
                    e.message,
            )
        }
    }

    private fun mapBidragTilFordelingLøpendeBidrag(
        grunnlagListe: List<GrunnlagDto>,
    ): List<BidragTilFordelingLøpendeBidragDelberegningPeriodeGrunnlag> {
        try {
            return grunnlagListe
                .filtrerOgKonverterBasertPåEgenReferanse<DelberegningBidragTilFordelingLøpendeBidrag>(
                    Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG,
                )
                .map {
                    BidragTilFordelingLøpendeBidragDelberegningPeriodeGrunnlag(
                        referanse = it.referanse,
                        bidragTilFordelingLøpendeBidragPeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_LØPENDE_BIDRAG er ikke " +
                    "gyldig: " + e.message,
            )
        }
    }

    private fun mapLøpendeBidrag(beregnGrunnlag: BeregnGrunnlag): List<LøpendeBidragPeriodeGrunnlag> {
        try {
            return beregnGrunnlag.grunnlagListe
                .filtrerOgKonverterBasertPåEgenReferanse<LøpendeBidragPeriode>(Grunnlagstype.LØPENDE_BIDRAG_PERIODE)
                .map {
                    LøpendeBidragPeriodeGrunnlag(
                        referanse = it.referanse,
                        løpendeBidragPeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.LØPENDE_BIDRAG_PERIODE er ikke gyldig: " + e.message,
            )
        }
    }

    private fun mapIndeksreguleringPrivatAvtale(beregnGrunnlag: BeregnGrunnlag): List<IndeksreguleringPrivatAvtaleDelberegningPeriodeGrunnlag> {
        try {
            return beregnGrunnlag.grunnlagListe
                .filtrerOgKonverterBasertPåEgenReferanse<DelberegningIndeksreguleringPrivatAvtale>(
                    Grunnlagstype.DELBEREGNING_INDEKSREGULERING_PRIVAT_AVTALE,
                )
                .map {
                    IndeksreguleringPrivatAvtaleDelberegningPeriodeGrunnlag(
                        referanse = it.referanse,
                        privatAvtalePeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.DELBEREGNING_INDEKSREGULERING_PRIVAT_AVTALE er ikke gyldig: " +
                    e.message,
            )
        }
    }

    private fun mapBidragTilFordelingPrivatAvtale(
        grunnlagListe: List<GrunnlagDto>,
    ): List<BidragTilFordelingPrivatAvtaleDelberegningPeriodeGrunnlag> {
        try {
            return grunnlagListe
                .filtrerOgKonverterBasertPåEgenReferanse<DelberegningBidragTilFordelingPrivatAvtale>(
                    Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_PRIVAT_AVTALE,
                )
                .map {
                    BidragTilFordelingPrivatAvtaleDelberegningPeriodeGrunnlag(
                        referanse = it.referanse,
                        bidragTilFordelingPrivatAvtalePeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING_PRIVAT_AVTALE er ikke " +
                    "gyldig: " + e.message,
            )
        }
    }

    private fun mapBidragsevne(beregnGrunnlag: BeregnGrunnlag): List<BidragsevneDelberegningPeriodeGrunnlag> {
        try {
            return beregnGrunnlag.grunnlagListe
                .filtrerOgKonverterBasertPåFremmedReferanse<DelberegningBidragsevne>(
                    grunnlagType = Grunnlagstype.DELBEREGNING_BIDRAGSEVNE,
                    gjelderBarnReferanse = beregnGrunnlag.søknadsbarnReferanse,
                )
                .map {
                    BidragsevneDelberegningPeriodeGrunnlag(
                        referanse = it.referanse,
                        bidragsevnePeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.DELBEREGNING_BIDRAGSEVNE er ikke gyldig: " + e.message,
            )
        }
    }

    private fun mapEvne25ProsentAvInntekt(beregnGrunnlag: BeregnGrunnlag): List<Evne25ProsentAvInntektDelberegningPeriodeGrunnlag> {
        try {
            return beregnGrunnlag.grunnlagListe
                .filtrerOgKonverterBasertPåFremmedReferanse<DelberegningEvne25ProsentAvInntekt>(
                    grunnlagType = Grunnlagstype.DELBEREGNING_EVNE_25PROSENTAVINNTEKT,
                    gjelderBarnReferanse = beregnGrunnlag.søknadsbarnReferanse,
                )
                .map {
                    Evne25ProsentAvInntektDelberegningPeriodeGrunnlag(
                        referanse = it.referanse,
                        evne25ProsentAvInntektPeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.DELBEREGNING_EVNE_25PROSENTAVINNTEKT er ikke gyldig: " +
                    e.message,
            )
        }
    }

    private fun mapSumBidragTilFordeling(beregnGrunnlag: BeregnGrunnlag): List<SumBidragTilFordelingDelberegningPeriodeGrunnlag> {
        try {
            return beregnGrunnlag.grunnlagListe
                .filtrerOgKonverterBasertPåEgenReferanse<DelberegningSumBidragTilFordeling>(Grunnlagstype.DELBEREGNING_SUM_BIDRAG_TIL_FORDELING)
                .map {
                    SumBidragTilFordelingDelberegningPeriodeGrunnlag(
                        referanse = it.referanse,
                        sumBidragTilFordelingPeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.DELBEREGNING_SUM_BIDRAG_TIL_FORDELING er ikke gyldig: " +
                    e.message,
            )
        }
    }

    private fun mapAndelAvBidragsevne(beregnGrunnlag: BeregnGrunnlag): List<AndelAvBidragsevneDelberegningPeriodeGrunnlag> {
        try {
            return beregnGrunnlag.grunnlagListe
                .filtrerOgKonverterBasertPåFremmedReferanse<DelberegningAndelAvBidragsevne>(
                    grunnlagType = Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE,
                    gjelderBarnReferanse = beregnGrunnlag.søknadsbarnReferanse,
                )
                .map {
                    AndelAvBidragsevneDelberegningPeriodeGrunnlag(
                        referanse = it.referanse,
                        andelAvBidragsevnePeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE er ikke gyldig: " +
                    e.message,
            )
        }
    }

    private fun mapBidragJustertForBPBarnetillegg(beregnGrunnlag: BeregnGrunnlag): List<BidragJustertForBPBarnetilleggDelberegningPeriodeGrunnlag> {
        try {
            return beregnGrunnlag.grunnlagListe
                .filtrerOgKonverterBasertPåFremmedReferanse<DelberegningBidragJustertForBPBarnetillegg>(
                    grunnlagType = Grunnlagstype.DELBEREGNING_BIDRAG_JUSTERT_FOR_BP_BARNETILLEGG,
                    gjelderBarnReferanse = beregnGrunnlag.søknadsbarnReferanse,
                )
                .map {
                    BidragJustertForBPBarnetilleggDelberegningPeriodeGrunnlag(
                        referanse = it.referanse,
                        bidragJustertForBPBarnetilleggPeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.DELBEREGNING_BIDRAG_JUSTERT_FOR_BP_BARNETILLEGG er ikke " +
                    "gyldig: " + e.message,
            )
        }
    }

    private fun mapBostatus(beregnGrunnlag: BeregnGrunnlag, søknadsbarnReferanse: String): List<BostatusPeriodeGrunnlag> {
        try {
            return beregnGrunnlag.grunnlagListe
                .filtrerOgKonverterBasertPåEgenReferanse<BostatusPeriode>(Grunnlagstype.BOSTATUS_PERIODE)
                .filter { it.gjelderBarnReferanse == søknadsbarnReferanse }
                .map {
                    BostatusPeriodeGrunnlag(
                        referanse = it.referanse,
                        bostatusPeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.BOSTATUS_PERIODE er ikke gyldig: " + e.message,
            )
        }
    }

    private fun mapSamværsklasse(beregnGrunnlag: BeregnGrunnlag): List<SamværsklassePeriodeGrunnlag> {
        try {
            return beregnGrunnlag.grunnlagListe
                .filtrerOgKonverterBasertPåEgenReferanse<SamværsklassePeriode>(Grunnlagstype.SAMVÆRSPERIODE)
                .map {
                    SamværsklassePeriodeGrunnlag(
                        referanse = it.referanse,
                        samværsklassePeriode = it.innhold,
                    )
                }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.SAMVÆRSPERIODE er ikke gyldig: " + e.message,
            )
        }
    }

    fun mapValutakurs(grunnlag: GrunnlagDto?): ValutakursGrunnlagTilBeregning? {
        try {
            val valutakursGrunnlag: ValutakursGrunnlag? = grunnlag?.innholdTilObjekt<ValutakursGrunnlag>()
            return valutakursGrunnlag?.let {
                ValutakursGrunnlagTilBeregning(
                    referanse = grunnlag.referanse,
                    periode = requireNotNull(it.periode) { "Valutakursgrunnlaget må ha en periode ved beregning" },
                    valutakursListe = it.valutakursListe,
                )
            }
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.VALUTAKURS_GRUNNLAG er ikke gyldig: " + e.message,
            )
        }
    }

    private fun mapPrivatAvtaleGrunnlag(beregnGrunnlag: BeregnGrunnlag): PrivatAvtaleGrunnlagTilBeregning {
        try {
            val privatAvtale = beregnGrunnlag.grunnlagListe
                .filtrerOgKonverterBasertPåEgenReferanse<PrivatAvtaleGrunnlagV2>(Grunnlagstype.PRIVAT_AVTALE_GRUNNLAG)
                .firstOrNull()
                ?: throw IllegalArgumentException("Fant ingen privat avtale grunnlag.")

            return PrivatAvtaleGrunnlagTilBeregning(
                referanse = privatAvtale.referanse,
                sakskategori = privatAvtale.innhold.sakskategori,
            )
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "Ugyldig input ved beregning av barnebidrag. Innhold i Grunnlagstype.PRIVAT_AVTALE_GRUNNLAG er ikke gyldig: " +
                    e.message,
            )
        }
    }
}
