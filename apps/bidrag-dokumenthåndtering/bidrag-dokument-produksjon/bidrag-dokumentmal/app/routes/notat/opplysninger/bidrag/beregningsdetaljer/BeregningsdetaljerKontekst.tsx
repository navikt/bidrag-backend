import { createContext, type PropsWithChildren, useContext } from "react";
import {
  BidragPeriodeBeregningsdetaljer,
  ResultatBarnebidragsberegningPeriodeDto,
  Resultatkode,
} from "~/types/Api";

/** Beregningsdetaljene for perioden som vises, med det delene trenger fra perioden og vedtaket. */
export type Beregningsdetaljer = BidragPeriodeBeregningsdetaljer & {
  periode: ResultatBarnebidragsberegningPeriodeDto;
  endeligBeløp: number;
  kanFatteVedtakForRevurderingsbarn: boolean;
  erEndringUnderGrense: boolean;
};

const BeregningsdetaljerContext = createContext<Beregningsdetaljer | null>(
  null,
);

export function lagBeregningsdetaljer(
  periode: ResultatBarnebidragsberegningPeriodeDto,
  kanFatteVedtakForRevurderingsbarn: boolean,
): Beregningsdetaljer {
  return {
    ...periode.beregningsdetaljer!,
    periode,
    endeligBeløp: periode.faktiskBidrag,
    kanFatteVedtakForRevurderingsbarn,
    erEndringUnderGrense:
      periode.resultatKode === Resultatkode.INGEN_ENDRING_UNDER_GRENSE,
  };
}

/** Gjør beregningsdetaljene for én periode tilgjengelige for delene inni med `useBeregningDetaljer()`. */
export function BeregningsdetaljerForPeriode({
  periode,
  kanFatteVedtakForRevurderingsbarn,
  children,
}: PropsWithChildren<{
  periode: ResultatBarnebidragsberegningPeriodeDto;
  kanFatteVedtakForRevurderingsbarn: boolean;
}>) {
  return (
    <BeregningsdetaljerContext.Provider
      value={lagBeregningsdetaljer(periode, kanFatteVedtakForRevurderingsbarn)}
    >
      {children}
    </BeregningsdetaljerContext.Provider>
  );
}

/**
 * Beregningsdetaljene der alle feltene finnes. Delene som bruker dem, vises bare når
 * beregningen har gitt de delberegningene de trenger.
 */
export type PåkrevdeBeregningsdetaljer = {
  [Felt in keyof Beregningsdetaljer]-?: NonNullable<Beregningsdetaljer[Felt]>;
};

/** Beregningsdetaljene for perioden som vises. Kan bare brukes inne i `BeregningsdetaljerForPeriode`. */
export function useBeregningDetaljer(): PåkrevdeBeregningsdetaljer {
  const detaljer = useContext(BeregningsdetaljerContext);
  if (detaljer == null)
    throw new Error(
      "useBeregningDetaljer kan bare brukes inne i BeregningsdetaljerForPeriode",
    );
  return detaljer as PåkrevdeBeregningsdetaljer;
}
