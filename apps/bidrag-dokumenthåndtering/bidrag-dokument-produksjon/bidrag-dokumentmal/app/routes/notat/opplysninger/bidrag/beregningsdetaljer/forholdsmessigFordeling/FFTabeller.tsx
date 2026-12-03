import {
  DokumentTabell,
  Tabellcelle,
  Tabellrad,
} from "~/components/tabell/DokumentTabell";
import Person from "~/components/Person";
import { Avstand } from "~/components/layout/Avstand";
import { avstand } from "~/components/layout/mellomrom";
import { DokumentmalForholdsmessigFordelingBidragTilFordelingBarn } from "~/types/Api";
import {
  formatterBeløp,
  formatterBeløpForBeregning,
  formatterProsent,
} from "~/utils/visningsnavn";
import { tekst } from "~/utils/tekst";
import type { Fordeling } from "./ffRegler";

type BidragTilFordelingBarn =
  DokumentmalForholdsmessigFordelingBidragTilFordelingBarn;

const NORSKE_KRONER = "NOK";

/** Barnet i første kolonne, ett beløp per barn og en sumlinje til slutt. */
function BarnMedSumTabell({
  kolonnetittel,
  barn,
  sum,
}: {
  kolonnetittel: string;
  barn: BidragTilFordelingBarn[];
  sum: number;
}) {
  return (
    <DokumentTabell
      kolonner={[
        { tittel: tekst("ord.barn", "Barn"), bredde: "500px" },
        { tittel: kolonnetittel, bredde: "50px" },
      ]}
    >
      {barn.map((b, index) => (
        <Tabellrad key={b.barn.ident} index={index}>
          <Tabellcelle colSpan={1}>
            <Person
              fødselsdato={b.barn.fødselsdato!}
              navn={b.barn.navn!}
              erBeskyttet={b.barn.erBeskyttet}
            />
          </Tabellcelle>
          <Tabellcelle>
            {formatterBeløpForBeregning(b.bidragTilFordeling)}
          </Tabellcelle>
        </Tabellrad>
      ))}
      <Tabellrad index={barn.length}>
        <Tabellcelle labelBold>{tekst("ord.sum", "Sum")}</Tabellcelle>
        <Tabellcelle>{formatterBeløpForBeregning(sum)}</Tabellcelle>
      </Tabellrad>
    </DokumentTabell>
  );
}

/** BPs underholdskostnad for hvert søknadsbarn (andel av U) og summen. */
export function SøknadsbarnTabell({
  fordeling,
  finnesAndreBarnMedLøpendeBidrag,
}: {
  fordeling: Fordeling;
  finnesAndreBarnMedLøpendeBidrag: boolean;
}) {
  if (fordeling.bidragTilFordelingAlle.length === 0) return null;
  return (
    <div
      style={avstand({
        over: finnesAndreBarnMedLøpendeBidrag ? "liten" : undefined,
      })}
    >
      <h4>
        {finnesAndreBarnMedLøpendeBidrag
          ? tekst(
              "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.søknadsbarn.tittelNårAndreBarnHarLøpendeBidrag",
              "BPs totale underholdskostnad for søknadsbarn",
            )
          : tekst(
              "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.søknadsbarn.tittel",
              "BPs totale underholdskostnad",
            )}
      </h4>
      <BarnMedSumTabell
        kolonnetittel={tekst(
          "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.søknadsbarn.kolonner.andelU",
          "Andel U",
        )}
        barn={fordeling.bidragTilFordelingAlle.filter((b) => b.erSøknadsbarn)}
        sum={fordeling.sumBidragTilFordelingSøknadsbarn}
      />
    </div>
  );
}

/**
 * BPs bidrag til andre barn enn søknadsbarna: bidrag som ikke kan fordeles, beregnede bidrag og private avtaler.
 * Revurderingsbarn tas bare med i vurderingen mot beløpshistorikken (`medRevurderingsbarn`).
 */
export function AndreBarnTabeller({
  fordeling,
  medRevurderingsbarn = false,
}: {
  fordeling: Fordeling;
  medRevurderingsbarn?: boolean;
}) {
  if (fordeling.bidragTilFordelingAlle.length === 0) return null;
  const andreBarn = fordeling.bidragTilFordelingAlle.filter(
    (b) => !b.erSøknadsbarn && (medRevurderingsbarn || !b.barn.revurdering),
  );
  return (
    <div>
      <BidragSomIkkeKanFordelesTabell
        barn={andreBarn.filter((b) => b.erBidragSomIkkeKanFordeles)}
        sum={fordeling.sumBidragSomIkkeKanFordeles}
      />
      <BeregnedeBidragTabell
        andreBarn={andreBarn}
        sum={fordeling.sumBidragTilFordelingIkkeSøknadsbarn}
      />
      <PrivateAvtalerTabell
        barn={andreBarn.filter((b) => b.privatAvtale)}
        sum={fordeling.sumBidragTilFordelingPrivatAvtale}
      />
    </div>
  );
}

function BeregnedeBidragTabell({
  andreBarn,
  sum,
}: {
  andreBarn: BidragTilFordelingBarn[];
  sum: number;
}) {
  if (andreBarn.every((b) => b.erSøknadsbarn || b.privatAvtale)) return null;
  return (
    <Avstand under="liten">
      <h4>
        {tekst(
          "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.beregnedeTotalbidrag.tittelAndreBarn",
          "BP's beregnede totalbidrag for andre barn",
        )}
      </h4>
      <BarnMedSumTabell
        kolonnetittel={tekst(
          "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.beregnedeTotalbidrag.kolonner.beregnetBidrag",
          "Beregnet bidrag",
        )}
        barn={andreBarn.filter((b) => !b.privatAvtale)}
        sum={sum}
      />
    </Avstand>
  );
}

function PrivateAvtalerTabell({
  barn,
  sum,
}: {
  barn: BidragTilFordelingBarn[];
  sum: number;
}) {
  if (barn.length === 0) return null;
  return (
    <Avstand under="liten">
      <h4>
        {tekst(
          "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.privatAvtaler.tittel",
          "BP's private avtaler",
        )}
      </h4>
      <BarnMedSumTabell
        kolonnetittel={tekst("ord.beløp", "Beløp")}
        barn={barn}
        sum={sum}
      />
    </Avstand>
  );
}

/**
 * Bidrag som går foran og ikke kan fordeles, f.eks. utenlandske bidrag.
 * Kolonnene for indeks og utenlandsk beløp vises bare når minst ett av bidragene har dem.
 */
function BidragSomIkkeKanFordelesTabell({
  barn,
  sum,
}: {
  barn: BidragTilFordelingBarn[];
  sum: number;
}) {
  if (barn.length === 0) return null;
  const visIndeks = barn.some(
    (b) => (b.beregnetBidrag?.indeksreguleringFaktor ?? 0) > 0,
  );
  const visUtenlandsk = barn.some((b) => b.utenlandskbidrag);
  const visValutakurs = barn.some(
    (b) => b.beregnetBidrag?.valutakode !== NORSKE_KRONER,
  );
  const kolonne = (tittel: string) => ({ tittel, bredde: "50px" });
  return (
    <Avstand under="liten">
      <div>
        <h4 style={{ display: "inline-block", verticalAlign: "middle" }}>
          {tekst(
            "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.bidragSomIkkeKanFordeles.tittel",
            "BP's bidrag som ikke kan fordeles",
          )}
        </h4>
        <DokumentTabell
          kolonner={[
            { tittel: tekst("ord.barn", "Barn"), bredde: "500px" },
            ...(visIndeks
              ? [
                  kolonne(
                    tekst(
                      "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.bidragSomIkkeKanFordeles.kolonner.indeks",
                      "Indeks",
                    ),
                  ),
                ]
              : []),
            ...(visUtenlandsk
              ? [
                  kolonne(
                    tekst(
                      "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.bidragSomIkkeKanFordeles.kolonner.avtalebeløp",
                      "Avtalebeløp",
                    ),
                  ),
                  kolonne(
                    tekst(
                      "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.bidragSomIkkeKanFordeles.kolonner.valutakurs",
                      "Valutakurs",
                    ),
                  ),
                  kolonne(
                    tekst(
                      "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.bidragSomIkkeKanFordeles.kolonner.avtalebeløpNok",
                      "Avtalebeløp (NOK)",
                    ),
                  ),
                  kolonne(
                    tekst(
                      "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.bidragSomIkkeKanFordeles.kolonner.samvær",
                      "Samvær",
                    ),
                  ),
                ]
              : []),
            { tittel: tekst("ord.beløp", "Beløp"), bredde: "50px" },
          ]}
        >
          {barn.map(({ beregnetBidrag: bidrag, barn: person }, index) => (
            <Tabellrad key={person.ident} index={index}>
              <Tabellcelle colSpan={1}>
                <Person
                  fødselsdato={person.fødselsdato!}
                  navn={person.navn!}
                  erBeskyttet={person.erBeskyttet}
                />
              </Tabellcelle>
              {visIndeks && (
                <Tabellcelle>
                  {formatterProsent(
                    bidrag?.indeksreguleringFaktor ?? undefined,
                  )}
                </Tabellcelle>
              )}
              {visUtenlandsk && (
                <Tabellcelle>
                  {bidrag?.valutakode === NORSKE_KRONER
                    ? formatterBeløpForBeregning(bidrag?.løpendeBeløp)
                    : `${formatterBeløpForBeregning(bidrag?.løpendeBeløp)} (${bidrag?.valutakode})`}
                </Tabellcelle>
              )}
              {visValutakurs && (
                <Tabellcelle>
                  {formatterBeløp(bidrag?.valutakurs ?? undefined)}
                </Tabellcelle>
              )}
              {visUtenlandsk && (
                <Tabellcelle>
                  {formatterBeløpForBeregning(bidrag?.beregnetBeløp)}
                </Tabellcelle>
              )}
              {visUtenlandsk && (
                <Tabellcelle>
                  {formatterBeløpForBeregning(bidrag?.samværsfradrag)}
                </Tabellcelle>
              )}
              <Tabellcelle>
                {formatterBeløpForBeregning(bidrag?.beregnetBidrag)}
              </Tabellcelle>
            </Tabellrad>
          ))}
          <Tabellrad index={barn.length}>
            <Tabellcelle labelBold colSpanNegative={1}>
              {tekst("ord.sum", "Sum")}
            </Tabellcelle>
            <Tabellcelle>{formatterBeløpForBeregning(sum)}</Tabellcelle>
          </Tabellrad>
        </DokumentTabell>
      </div>
    </Avstand>
  );
}
