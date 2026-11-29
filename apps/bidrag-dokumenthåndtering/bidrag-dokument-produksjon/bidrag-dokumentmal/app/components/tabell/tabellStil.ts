/** Klassene for tabellcellene. Stilen står i style/tabell.css. */
export const tabellcelleKlasser = {
  /** Overskrift i store tabeller. */
  overskrift: "tabellcelle tabellcelle-kant",
  /** Overskrift i små tabeller. */
  overskriftLiten: "tabellcelle-liten tabellcelle-kant",
  /** Datacelle i små tabeller. */
  liten: "tabellcelle-kant",
};

export type Radstil = {
  /** Fjern luften i cellene. */
  skipPadding?: boolean;
  /** Fjern streken under cellene. */
  skipBorderBottom?: boolean;
  /** Raden har en egen periodelinje over seg. Da får den ikke striper. */
  harPeriode?: boolean;
  /** `true` gir alltid grå bakgrunn, `false` aldri. Uten verdi får annenhver rad grå bakgrunn. */
  zebraStripe?: boolean;
};

/** Gir dataceller samme ramme og striping i alle tabellene. */
export function tabellCelleklasse(
  expressive: boolean,
  index: number,
  rad: Radstil,
  erPeriodelinje = false,
): string {
  if (!expressive) return tabellcelleKlasser.liten;
  const visKant = rad.skipPadding
    ? !rad.skipBorderBottom
    : !(rad.skipBorderBottom || erPeriodelinje);
  const stripet =
    !rad.harPeriode &&
    (rad.zebraStripe === true ||
      (rad.zebraStripe !== false && index % 2 === 1));
  return [
    !rad.skipPadding && "tabellcelle",
    visKant && "tabellcelle-kant",
    stripet && "tabellcelle-stripet",
  ]
    .filter(Boolean)
    .join(" ");
}

/** Gir tabellen samme bredde og layout uansett hvordan radene bygges. */
export function tabellStil(size: "small" | "large", width?: string) {
  const expressive = size === "large";
  return {
    expressive,
    style: {
      ...(expressive ? { width: "650px" } : { width, maxWidth: "600px" }),
      tableLayout: "auto",
    } as const,
  };
}
