import { PropsWithChildren } from "react";
import {
  useNotatFelles,
  useVedleggNummer,
  Vedlegg,
} from "~/components/notat_felles/NotatContext";
import elementIds from "~/utils/elementIds";
import { Avstand } from "~/components/layout/Avstand";

const ankerForVedlegg: Record<Vedlegg, string> = {
  underholdskostnader: elementIds.vedleggUnderholdskostnader,
  boforhold: elementIds.vedleggBoforhold,
  inntekter: elementIds.vedleggInntekter,
  samvær: elementIds.vedleggSamvær,
  beregningsdetaljer: elementIds.vedleggBeregningsdetaljer,
};

type LenkeTilVedleggProps = {
  vedlegg: Vedlegg;
  /** Teksten i lenken, laget med vedleggsnummeret, f.eks. `(nummer) => tekst(nøkkel, "se vedlegg nr. {{nummer}}", { nummer })`. */
  lenketekst: (nummer: number) => string;
};

/** Lenke til et vedlegg. Vises bare i det komplette notatet, der vedlegget står i samme dokument. */
export function LenkeTilVedlegg({ vedlegg, lenketekst }: LenkeTilVedleggProps) {
  const { visLenkerTilVedlegg } = useNotatFelles();
  const vedleggNummer = useVedleggNummer(vedlegg);
  if (!visLenkerTilVedlegg) return null;
  return (
    <a href={`#${ankerForVedlegg[vedlegg]}`}>{lenketekst(vedleggNummer)}</a>
  );
}

type SeksjonProps = PropsWithChildren<{
  tittel: string;
  /** Vedlegget det lenkes til fra overskriften. Uten vedlegg vises ingen lenke. */
  vedlegg?: Vedlegg;
  /** Teksten i lenken til vedlegget, laget med vedleggsnummeret. */
  lenketekst?: (nummer: number) => string;
  /** Start seksjonen på en ny side. */
  nySide?: boolean;
}>;

/** En hoveddel av notatet, med overskrift og eventuelt lenke til vedlegget som hører til. */
export function Seksjon({
  tittel,
  vedlegg,
  lenketekst,
  nySide = false,
  children,
}: SeksjonProps) {
  return (
    <>
      <div
        className={`elements_inline section-title${nySide ? " ny-side" : ""}`}
      >
        <h2>{tittel}</h2>
        {vedlegg && lenketekst && (
          <LenkeTilVedlegg vedlegg={vedlegg} lenketekst={lenketekst} />
        )}
      </div>
      {children}
    </>
  );
}

type VedleggSeksjonProps = PropsWithChildren<{
  vedlegg: Vedlegg;
  /** Overskriften, laget med vedleggsnummeret, f.eks. `(nummer) => tekst(nøkkel, "Vedlegg nr. {{nummer}}: Samvær", { nummer })`. */
  tittel: (nummer: number) => string;
}>;

/**
 * Et vedlegg med opplysninger. Det første vedlegget starter på en ny side.
 * Overskriften er målet for lenkene fra begrunnelsen.
 */
export function VedleggSeksjon({
  vedlegg,
  tittel,
  children,
}: VedleggSeksjonProps) {
  const vedleggNummer = useVedleggNummer(vedlegg);
  return (
    <div className={vedleggNummer === 1 ? "ny-side" : undefined}>
      <h2 id={ankerForVedlegg[vedlegg]}>{tittel(vedleggNummer)}</h2>
      {children}
    </div>
  );
}

type UnderseksjonProps = PropsWithChildren<{
  tittel: string;
  /** Sett til `false` når underseksjonen skal ligge tett inntil det som står over. */
  avstandOver?: boolean;
}>;

/** En mindre del av en seksjon, for eksempel én tabell med egen overskrift. */
export function Underseksjon({
  tittel,
  avstandOver = true,
  children,
}: UnderseksjonProps) {
  return (
    <Avstand over={avstandOver ? "stor" : undefined} under="stor">
      <h4>{tittel}</h4>
      {children}
    </Avstand>
  );
}
