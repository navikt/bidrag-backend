import { grupperPerBarn } from "~/utils/notatUtvalg";
import { DokumentmalResultatBidragsberegningBarnDto } from "~/types/Api";
import { Tabellcelle, Tabellrad } from "~/components/tabell/DokumentTabell";
import { FeltTabell, Feltrad, Feltrader } from "~/components/tabell/FeltTabell";
import GjelderPerson from "~/components/GjelderPerson";
import { tekst } from "~/utils/tekst";
import { Avstand } from "~/components/layout/Avstand";

export type Resultat = DokumentmalResultatBidragsberegningBarnDto;

/** Ett resultat per barn. Vis dem med `ForHvertBarn`, som sorterer etter alder. */
export function resultatPerBarn(data: Resultat[]): Resultat[] {
  return grupperPerBarn(data, (resultat) => resultat.barn).map(
    (gruppe) => gruppe.rader[0],
  );
}

export function BarnOgIndeksår({
  resultat,
  visIndeksår,
}: {
  resultat: Resultat;
  visIndeksår: boolean;
}) {
  const gjelderBarn = resultat.barn;
  return (
    <>
      <GjelderPerson rolle={gjelderBarn} visFødselsdato visSak={false} />
      {resultat.indeksår && (
        <Avstand over="liten" under="ekstraLiten">
          <FeltTabell>
            <Feltrader
              rows={[
                visIndeksår
                  ? {
                      label: tekst(
                        "notat.begrunnelse.bidrag.vedtak.nesteIndeksår",
                        "Neste indeksår",
                      ),
                      value: resultat.indeksår,
                    }
                  : {},
              ]}
            />
          </FeltTabell>
        </Avstand>
      )}
      {gjelderBarn.innbetaltBeløp && (
        <Avstand over="liten" under="liten">
          <FeltTabell>
            <Feltrad
              label={tekst(
                "notat.begrunnelse.bidrag.vedtak.innbetaltBeløp",
                "Innbetalt beløp",
              )}
              labelBold
            >
              {gjelderBarn.innbetaltBeløp}
            </Feltrad>
          </FeltTabell>
        </Avstand>
      )}
    </>
  );
}

export function ForklaringRad({ index }: { index: number }) {
  return (
    <Tabellrad index={index} skipBorderBottom zebraStripe={false} skipPadding>
      <Tabellcelle fullSpan polstringOver="liten">
        {tekst(
          "notat.begrunnelse.bidrag.vedtak.tabellBeregning.forklaringForkortelser",
          "U = Underholdskostnad, BP = Bidragspliktig, BM = Bidragsmottaker",
        )}
      </Tabellcelle>
    </Tabellrad>
  );
}
