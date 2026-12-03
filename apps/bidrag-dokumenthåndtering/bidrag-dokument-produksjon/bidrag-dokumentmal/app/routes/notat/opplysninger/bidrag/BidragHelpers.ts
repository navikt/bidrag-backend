import {
  BidragPeriodeBeregningsdetaljer,
  DokumentmalResultatBidragsberegningBarnDto,
  DokumentmalSluttberegningBarnebidragDetaljer,
  ResultatBarnebidragsberegningPeriodeDto,
  Resultatkode,
} from "~/types/Api";

// Beregningen gir avslag/opphør uten beløp for disse resultatene, på samme måte som når barnet er selvforsørget
const beregnetAvslagUtenBeløp = [
  Resultatkode.BIDRAG_IKKE_BEREGNET_DELT_BOSTED,
  Resultatkode.FULLT_UNDERHOLDT_AV_OFFENTLIG,
];

export function erBeregnetAvslagUtenBeløp(
  sluttberegning?: DokumentmalSluttberegningBarnebidragDetaljer | null,
): boolean {
  return (
    sluttberegning?.barnetErSelvforsørget == true ||
    (!!sluttberegning?.resultat &&
      beregnetAvslagUtenBeløp.includes(sluttberegning.resultat))
  );
}

export function erResutlatMedBeregning(
  data: DokumentmalResultatBidragsberegningBarnDto,
): boolean {
  return data?.perioder.length === 1 && data.perioder[0].erDirekteAvslag;
}

export function erResultatMedIPeriode(
  data: ResultatBarnebidragsberegningPeriodeDto,
): boolean {
  return (
    data.erDirekteAvslag ||
    erBeregnetAvslagUtenBeløp(data.beregningsdetaljer?.sluttberegning)
  );
}

/** Hvilke steg i beregningen som vises for en periode, i tillegg til stegene som alltid vises. */
export type Beregningssteg = {
  samværsfradrag: boolean;
  barnetilleggBM: boolean;
  barnetilleggBP: boolean;
};

export function visSteg(
  detaljer: Pick<
    BidragPeriodeBeregningsdetaljer,
    "deltBosted" | "barnetilleggBM" | "barnetilleggBP"
  >,
): Beregningssteg {
  const harBarnetillegg = (
    barnetillegg: BidragPeriodeBeregningsdetaljer["barnetilleggBM"],
  ) => (barnetillegg?.barnetillegg.length ?? 0) > 0;
  return {
    samværsfradrag: !detaljer.deltBosted,
    barnetilleggBM:
      !detaljer.deltBosted && harBarnetillegg(detaljer.barnetilleggBM),
    barnetilleggBP:
      !detaljer.deltBosted && harBarnetillegg(detaljer.barnetilleggBP),
  };
}

/** Om og hvorfor bidraget er forholdsmessig fordelt i minst én periode for minst ett barn. */
export type ForholdsmessigFordelingVarsel = {
  pga25ProsentAvInntekt: boolean;
  pgaRedusertEvne: boolean;
};

export function forholdsmessigFordelingVarsel(
  resultater: DokumentmalResultatBidragsberegningBarnDto[],
): ForholdsmessigFordelingVarsel | null {
  const perioderMedFF = resultater
    .filter((resultat) => resultat.minstEnPeriodeHarSlåttUtTilFF)
    .flatMap((resultat) => resultat.perioderSlåttUtTilFF);
  if (!resultater.some((resultat) => resultat.minstEnPeriodeHarSlåttUtTilFF))
    return null;
  return {
    pga25ProsentAvInntekt: perioderMedFF.some(
      (periode) => periode.erEvneJustertNedTil25ProsentAvInntekt,
    ),
    pgaRedusertEvne: perioderMedFF.some(
      (periode) => !periode.erEvneJustertNedTil25ProsentAvInntekt,
    ),
  };
}
