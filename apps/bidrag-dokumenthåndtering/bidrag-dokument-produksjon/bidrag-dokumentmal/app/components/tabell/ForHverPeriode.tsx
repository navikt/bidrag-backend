import { Fragment, type ReactNode } from "react";
import {
  Tabellcelle,
  Tabelldetaljer,
  Tabellrad,
} from "~/components/tabell/DokumentTabell";
import { deductDays, formatPeriode } from "~/utils/date-utils";

/** En periode fra input. Noen DTO-er kaller slutten `til`, andre `tom`. */
export type Periode = {
  fom: string;
  til?: string | null;
  tom?: string | null;
};

type ForHverPeriodeProps<T> = {
  /** Radene i tabellen, én per periode, i den rekkefølgen de skal vises. */
  perioder: T[];
  /** Hvilken periode raden gjelder. */
  periode: (rad: T) => Periode | null | undefined;
  /**
   * `kolonne`: perioden står i første kolonne (standard).
   * `linje`: perioden står på en egen grå linje over raden, f.eks. når tabellen har mange kolonner.
   */
  visPeriode?: "kolonne" | "linje";
  /** Slutten er første dag etter perioden, f.eks. i beregnede perioder. Da vises dagen før. */
  tilErEksklusiv?: boolean;
  /** Opplysninger som vises under raden, f.eks. inntektsposter. Returner `null` eller `false` for ingen. */
  detaljer?: (rad: T, index: number) => ReactNode;
  /** Cellene etter perioden. Utelates når tabellen bare viser perioden. */
  children?: (rad: T, index: number) => ReactNode;
};

export function formaterPeriode(
  periode: Periode | null | undefined,
  tilErEksklusiv = false,
): string {
  if (!periode) return "";
  const til = periode.til ?? periode.tom;
  return (
    formatPeriode(periode.fom, tilErEksklusiv ? deductDays(til, 1) : til) ?? ""
  );
}

/**
 * Én tabellrad per periode, med perioden først eller på en egen linje. Brukes inne i `DokumentTabell`.
 *
 * @example
 * <ForHverPeriode perioder={samvær.perioder} periode={(rad) => rad.periode}>
 *   {(rad) => <Tabellcelle>{rad.samværsklasseVisningsnavn}</Tabellcelle>}
 * </ForHverPeriode>
 */
export function ForHverPeriode<T>({
  perioder,
  periode,
  visPeriode = "kolonne",
  tilErEksklusiv = false,
  detaljer,
  children,
}: ForHverPeriodeProps<T>) {
  return perioder.map((rad, index) => {
    const periodetekst = formaterPeriode(periode(rad), tilErEksklusiv);
    const detaljerForRad = detaljer?.(rad, index);
    return (
      <Fragment key={index}>
        {visPeriode === "linje" && (
          <Tabellrad index={1} periode>
            <Tabellcelle fullSpan>{periodetekst}</Tabellcelle>
          </Tabellrad>
        )}
        <Tabellrad index={index} harPeriode={visPeriode === "linje"}>
          {visPeriode === "kolonne" && (
            <Tabellcelle>{periodetekst}</Tabellcelle>
          )}
          {children?.(rad, index)}
        </Tabellrad>
        {detaljerForRad && (
          <Tabelldetaljer index={index}>{detaljerForRad}</Tabelldetaljer>
        )}
      </Fragment>
    );
  });
}
