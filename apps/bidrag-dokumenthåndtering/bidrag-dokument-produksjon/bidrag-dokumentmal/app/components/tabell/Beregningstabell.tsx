import type { RowContent } from "~/components/tabell/DokumentTabell";
import {
  DokumentTabell,
  Tabellcelle,
  Tabellrad,
} from "~/components/tabell/DokumentTabell";
import { tekst } from "~/utils/tekst";

/** En linje i en beregning: hva som beregnes, regnestykket og resultatet. */
export type Beregningsrad = {
  label: RowContent;
  labelBold?: boolean;
  calculation?: RowContent;
  result: RowContent;
};

type BeregningstabellProps = {
  rader: Beregningsrad[];
  tittel?: string;
  /** Sumlinje til slutt, med fet skrift. */
  sum?: Pick<Beregningsrad, "label" | "result">;
  bredde?: string;
  /** Liten tabell uten luft og bakgrunnsfarge, f.eks. inne i en annen tabell. */
  liten?: boolean;
  høyrejusterResultat?: boolean;
  resultatbredde?: string;
  /** Hold tittel og tabell på samme side i PDF-en. Slå av når tabellen står inne i en annen tabell. */
  holdSamlet?: boolean;
};

/**
 * Tabell med beskrivelse, regnestykke og beløp, f.eks. hvordan tilsynsutgiftene er beregnet.
 * Kolonnen for regnestykket vises bare når minst én rad har et regnestykke.
 */
export function Beregningstabell({
  rader,
  tittel,
  sum,
  bredde,
  liten = false,
  høyrejusterResultat = false,
  resultatbredde = "50px",
  holdSamlet = true,
}: BeregningstabellProps) {
  const harRegnestykke = rader.some(({ calculation }) => calculation);
  const resultatjustering = høyrejusterResultat ? "right" : undefined;
  const innhold = (
    <>
      {tittel && <h4>{tittel}</h4>}
      <DokumentTabell
        storrelse={liten ? "small" : "large"}
        bredde={bredde}
        kolonner={[
          { tittel: tekst("ord.beskrivelse", "Beskrivelse"), bredde: "250px" },
          ...(harRegnestykke
            ? [
                {
                  tittel: tekst("felles.tabell.felles.beregning", "Beregning"),
                  bredde: "250px",
                },
              ]
            : []),
          {
            tittel: tekst("ord.beløp", "Beløp"),
            bredde: resultatbredde,
            tekstjustering: resultatjustering,
          },
        ]}
      >
        {rader.map((rad, index) => (
          <Tabellrad key={index} index={index}>
            <Tabellcelle labelBold={rad.labelBold}>{rad.label}</Tabellcelle>
            {harRegnestykke && <Tabellcelle>{rad.calculation}</Tabellcelle>}
            <Tabellcelle textAlign={resultatjustering}>
              {rad.result}
            </Tabellcelle>
          </Tabellrad>
        ))}
        {sum && (
          <Tabellrad index={rader.length}>
            <Tabellcelle colSpan={harRegnestykke ? 2 : 1} labelBold>
              {sum.label}
            </Tabellcelle>
            <Tabellcelle textAlign={resultatjustering}>
              {sum.result}
            </Tabellcelle>
          </Tabellrad>
        )}
      </DokumentTabell>
    </>
  );
  // Utskriftsstilen holder innerste div samlet på én side, se style/side.css.
  return holdSamlet ? <div>{innhold}</div> : innhold;
}

export function MathDivision({
  negativeValue,
  top,
  bottom,
}: {
  negativeValue?: boolean;
  top: string;
  bottom: number | string;
}) {
  return (
    <span>
      {negativeValue && <span>-</span>}
      <span>{top}</span>
      <span> &#247;</span> <span>{bottom}</span>
    </span>
  );
}

export function MathValue({
  value,
  negativeValue,
}: {
  value: string | number;
  negativeValue?: boolean;
}) {
  return (
    <span>
      {negativeValue && <span>-</span>}
      <span>{value}</span>
    </span>
  );
}

export function MathMultiplication({
  negativeValue,
  left,
  right,
}: {
  negativeValue?: boolean;
  left: string;
  right: string | number;
}) {
  return (
    <span>
      {negativeValue && <span>-</span>}
      <span>{left}</span>
      <span> &#xD7;</span> <span>{right}</span>
    </span>
  );
}
