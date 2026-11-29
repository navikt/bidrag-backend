import { createContext, use, type ReactNode } from "react";
import type { Celleverdi } from "~/components/tabell/KolonneTabell";
import { verdiForFelt } from "~/utils/felt";
import type { Visningsformat } from "~/utils/visning";

type FeltradProps = {
  label?: string;
  labelBold?: boolean;
  children?: ReactNode;
};

export type Feltverdi = Omit<FeltradProps, "children"> & {
  value?: ReactNode;
  result?: ReactNode;
};

type Rader = { rows: readonly (Feltverdi | null | undefined)[] };

const LabelColWidth = createContext<string | undefined>(undefined);

/** Tabell for ledetekster og verdier. Tittel og plassering settes utenfor tabellen. */
export function FeltTabell({
  labelColWidth,
  children,
}: {
  labelColWidth?: string;
  children: ReactNode;
}) {
  return (
    <LabelColWidth.Provider value={labelColWidth}>
      <table style={{ borderSpacing: 0 }}>
        <tbody>{children}</tbody>
      </table>
    </LabelColWidth.Provider>
  );
}

/** Felles rad med valgfri ledetekst og resultatkolonne. */
function Rad({
  label,
  labelBold,
  children,
  colSpan,
  venstrejustert,
  resultCell,
}: FeltradProps & {
  colSpan?: number;
  /** Verdien står inntil venstre kant også når cellen spenner over flere kolonner. */
  venstrejustert?: boolean;
  resultCell?: ReactNode;
}) {
  const labelColWidth = use(LabelColWidth);
  return (
    <tr>
      {label && (
        <td
          style={{
            verticalAlign: "text-top",
            width: labelColWidth,
            paddingRight: "5px",
            fontWeight: labelBold ? "bold" : "normal",
          }}
        >
          {label}:{" "}
        </td>
      )}
      <td
        colSpan={colSpan}
        style={venstrejustert ? { textAlign: "left" } : undefined}
      >
        {children}
      </td>
      {resultCell}
    </tr>
  );
}

/** Rad der verdien står i én celle, også uten ledetekst. */
export function Feltrad(props: FeltradProps) {
  return <Rad {...props} />;
}

/** Rad der verdicellen fyller plassen når ledeteksten mangler. */
export function JustertFeltrad(props: FeltradProps) {
  return <Rad {...props} colSpan={props.label ? 1 : 3} venstrejustert />;
}

/** Rader fra beregnede felter. Resultatcellen vises bare på rader med resultat. */
export function Feltrader({ rows }: Rader) {
  const harResultat = rows.some((row) => Boolean(row?.result));
  return rows.map((row, index) =>
    row ? (
      <Rad
        key={index}
        label={row.label}
        labelBold={row.labelBold}
        resultCell={harResultat && row.result && <td>= {row.result}</td>}
      >
        {row.value}
      </Rad>
    ) : null,
  );
}

/** Rader med justerte celler og en felles resultatkolonne når minst én rad har resultat. */
export function JusterteFeltrader({ rows }: Rader) {
  const harResultat = rows.some((row) => Boolean(row?.result));
  return rows.map((row, index) =>
    row ? (
      <Rad
        key={index}
        label={row.label}
        labelBold={row.labelBold}
        colSpan={row.label ? 1 : row.result ? 2 : 3}
        venstrejustert
        resultCell={harResultat && <td> = {row.result}</td>}
      >
        {row.value}
      </Rad>
    ) : null,
  );
}

/**
 * Ledetekst og verdi, f.eks.
 * `{ felt: "inntekter.inntektBM", tittel: tekst("notat.begrunnelse.særbidrag.vedtak.inntekter.inntektBidragsmottaker", "Inntekt Bidragsmottaker"), format: "beløp" }`.
 */
export type Felt = {
  felt: string;
  tittel: string;
  format?: Visningsformat;
};

export type Feltlisteoppsett = {
  tittel?: string;
  ledetekstBredde?: string;
  felter: Felt[];
};

type FeltlisteProps<T> = {
  oppsett: Feltlisteoppsett;
  kilde: T;
  /** Overstyr verdien for et felt når den ikke kan leses rett fra input. */
  verdier?: Record<string, Celleverdi<T>>;
  /** Felter som ikke skal vises. */
  skjul?: string[];
};

export function Feltliste<T extends object>({
  oppsett,
  kilde,
  verdier = {},
  skjul = [],
}: FeltlisteProps<T>) {
  return (
    <>
      {oppsett.tittel && <h4>{oppsett.tittel}</h4>}
      <FeltTabell labelColWidth={oppsett.ledetekstBredde}>
        {oppsett.felter
          .filter(({ felt }) => !skjul.includes(felt))
          .map(({ felt, tittel, format }) => {
            const formatert = verdiForFelt(kilde, felt, format);
            return (
              <JustertFeltrad key={felt} label={tittel}>
                {felt in verdier ? verdier[felt](kilde, formatert) : formatert}
              </JustertFeltrad>
            );
          })}
      </FeltTabell>
    </>
  );
}
