import type { ReactNode } from "react";
import DokumentStabel from "~/components/layout/DokumentStabel";
import { Avstand } from "~/components/layout/Avstand";
import { avstand } from "~/components/layout/mellomrom";
import {
  FeltTabell,
  Feltrader,
  type Feltverdi,
} from "~/components/tabell/FeltTabell";
import {
  formatterBeløpForBeregning as beløp,
  formatterProsent as prosent,
} from "~/utils/visningsnavn";
import { tekst } from "~/utils/tekst";
import { useBeregningDetaljer } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/BeregningsdetaljerKontekst";
import {
  beregnFFTall,
  type FFTall,
  type Fordeling,
  type ForholdsmessigFordeling,
} from "./ffBeregning";
import { AndreBarnTabeller, SøknadsbarnTabell } from "./FFTabeller";

// Tom rad i regnestykket. Beholdes inntil videre for å gi samme HTML som før.
const TOM_RAD: Feltverdi = {};

/** Overskriften til en del, med delene under hverandre. Uten overskrift vises bare innholdet. */
function MedOverskrift({
  overskrift,
  children,
}: {
  overskrift?: string;
  children?: ReactNode;
}) {
  if (!overskrift) return <>{children}</>;
  return (
    <DokumentStabel mellomrom="ekstraLiten">
      <h3>{overskrift}</h3>
      {children}
    </DokumentStabel>
  );
}

/** Overskriften «Forholdsmessig fordeling» og regnestykket under. */
function Regnestykke({ rader }: { rader: Feltverdi[] }) {
  return (
    <>
      <h4>
        {tekst("notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.forholdsmessigFordeling.tittel", "Forholdsmessig fordeling")}
      </h4>
      <FeltTabell>
        <Feltrader rows={rader} />
      </FeltTabell>
    </>
  );
}

function radTotalUnderholdskostnad(tall: FFTall, fordeling: Fordeling): Feltverdi {
  return {
    label: tekst(
      "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.forholdsmessigFordeling.bpsTotaleUnderholdskostnad",
      "BPs totale underholdskostnad",
    ),
    labelBold: false,
    value: `${beløp(tall.sumAndreBarn)} + ${beløp(fordeling.sumBidragTilFordelingSøknadsbarn)}`,
    result: beløp(fordeling.sumBidragTilFordeling),
  };
}

function radEvneSomKanFordeles(
  bidragsevne: number,
  fordeling: Fordeling,
  ff: ForholdsmessigFordeling,
): Feltverdi {
  return {
    label: tekst(
      "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.forholdsmessigFordeling.bpsEvneSomKanFordeles",
      "BPs evne som kan fordeles",
    ),
    labelBold: false,
    value: `${beløp(bidragsevne)} - ${beløp(fordeling.sumPrioriterteBidragTilFordeling)}`,
    result: beløp(ff.evneJustertForPrioriterteBidrag),
  };
}

/**
 * Vurderingen av revurderingsbarna mot beløpshistorikken: dekker BPs evne
 * underholdskostnaden for alle barna, eller må det fattes vedtak for revurderingsbarna?
 */
export function VurderingAvRevurderingsbarn({ overskrift }: { overskrift?: string }) {
  const {
    periode: { erSistePeriode },
    delberegningBidragsevne,
    kanFatteVedtakForRevurderingsbarn,
    forholdsmessigFordelingBeregningsdetaljer: ff,
  } = useBeregningDetaljer();
  const fordeling = ff.beregningFordelingAvBidragSjekkEvnesprekk;
  if (!fordeling) {
    return overskrift ? <MedOverskrift overskrift={overskrift} /> : null;
  }
  const tall = beregnFFTall(fordeling, delberegningBidragsevne);
  const finnesAndreBarn =
    ff.beregningFordelingAvBidrag.finnesBarnMedLøpendeBidragSomIkkeErSøknadsbarn;
  const tekstverdier = {
    evne: beløp(tall.evne),
    totalAndel: beløp(fordeling.sumBidragTilFordeling),
  };
  return (
    <MedOverskrift overskrift={overskrift}>
      <AndreBarnTabeller fordeling={fordeling} medRevurderingsbarn />
      <SøknadsbarnTabell
        fordeling={fordeling}
        finnesAndreBarnMedLøpendeBidrag={finnesAndreBarn}
      />
      {kanFatteVedtakForRevurderingsbarn ? (
        <div>
          <div>
            <Regnestykke
              rader={[TOM_RAD, radTotalUnderholdskostnad(tall, fordeling)]}
            />
          </div>
          <p style={avstand({ over: "liten" })}>
            {evnevurderingForRevurderingsbarn(tall, tekstverdier, erSistePeriode)}
          </p>
        </div>
      ) : (
        <>
          {finnesAndreBarn && (
            <Avstand polstringUnder="liten">
              <Regnestykke
                rader={[
                  radTotalUnderholdskostnad(tall, fordeling),
                  tall.finnesPrioriterteBidrag
                    ? radEvneSomKanFordeles(
                        delberegningBidragsevne.bidragsevne,
                        fordeling,
                        ff,
                      )
                    : TOM_RAD,
                ]}
              />
            </Avstand>
          )}
          <p style={avstand({ over: "liten" })}>
            {tekst(
              "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.evnevurdering.tilstrekkeligIngenVedtakForRevurderingsbarn",
              "Evnen på {{evne}} er tilstrekkelig for å dekke total andel av U på {{totalAndel}}. Det vil derfor ikke fattes vedtak for revurderingsbarn.",
              tekstverdier,
            )}
          </p>
        </>
      )}
    </MedOverskrift>
  );
}

function evnevurderingForRevurderingsbarn(
  tall: FFTall,
  tekstverdier: { evne: string; totalAndel: string },
  erSistePeriode: boolean,
): string {
  const vurdering = tall.erNokEvne
    ? tekst(
        "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.evnevurdering.tilstrekkelig",
        "Evnen på {{evne}} er tilstrekkelig for å dekke total andel av U på {{totalAndel}}.",
        tekstverdier,
      )
    : tekst(
        "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.evnevurdering.ikkeTilstrekkelig",
        "Evnen på {{evne}} er ikke tilstrekkelig for å dekke total andel av U på {{totalAndel}}.",
        tekstverdier,
      );
  if (!erSistePeriode) return vurdering;
  const anbefaling = tall.erNokEvne
    ? tekst(
        "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.evnevurdering.anbefalingIkkeFatteVedtak",
        " Det anbefales derfor å ikke fatte vedtak for revurderingsbarn.",
      )
    : tekst(
        "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.evnevurdering.anbefalingFatteVedtak",
        " Det anbefales derfor å fatte vedtak for revurderingsbarn.",
      );
  return vurdering + anbefaling;
}

/**
 * Beregningen for søknadsbarna: BPs totale underholdskostnad, og hvordan evnen fordeles
 * på barnet når BP ikke har evne til å dekke alt.
 */
export function BeregningForSøknadsbarn({ overskrift }: { overskrift?: string }) {
  const {
    sluttberegning,
    bpsAndel,
    delberegningBidragsevne,
    forholdsmessigFordelingBeregningsdetaljer: ff,
  } = useBeregningDetaljer();
  const fordeling = ff.beregningFordelingAvBidrag;
  const tall = beregnFFTall(fordeling, delberegningBidragsevne);
  const finnesAndreBarn = fordeling.finnesBarnMedLøpendeBidragSomIkkeErSøknadsbarn;
  const erRedusertEvne =
    sluttberegning.bidragJustertNedTilEvne ||
    sluttberegning.bidragJustertNedTil25ProsentAvInntekt;
  return (
    <MedOverskrift overskrift={overskrift}>
      <AndreBarnTabeller fordeling={fordeling} />
      <SøknadsbarnTabell
        fordeling={fordeling}
        finnesAndreBarnMedLøpendeBidrag={finnesAndreBarn}
      />
      {erRedusertEvne ? (
        <div>
          <Regnestykke
            rader={[
              TOM_RAD,
              finnesAndreBarn ? radTotalUnderholdskostnad(tall, fordeling) : TOM_RAD,
              ...fordelingPåBarnet(
                tall,
                fordeling,
                ff,
                delberegningBidragsevne.bidragsevne,
                sluttberegning,
                bpsAndel.andelBeløp,
              ),
            ]}
          />
        </div>
      ) : (
        <>
          {finnesAndreBarn && (
            <div>
              <Regnestykke
                rader={[
                  radTotalUnderholdskostnad(tall, fordeling),
                  tall.finnesPrioriterteBidrag
                    ? radEvneSomKanFordeles(
                        delberegningBidragsevne.bidragsevne,
                        fordeling,
                        ff,
                      )
                    : TOM_RAD,
                ]}
              />
            </div>
          )}
          <p style={avstand({ over: "liten" })}>
            {tekst(
              "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.evnevurdering.tilstrekkeligSøknadsbarn",
              "Evnen på {{evne}} er tilstrekkelig for å dekke total andel av U på {{totalAndel}}",
              {
                evne: beløp(tall.evne),
                totalAndel: beløp(fordeling.sumBidragTilFordeling),
              },
            )}
          </p>
        </>
      )}
    </MedOverskrift>
  );
}

type Sluttberegning = ReturnType<typeof useBeregningDetaljer>["sluttberegning"];

/** Radene som viser hvordan BPs evne fordeles på barnet, fram til foreløpig bidrag. */
function fordelingPåBarnet(
  tall: FFTall,
  fordeling: Fordeling,
  ff: ForholdsmessigFordeling,
  bidragsevne: number,
  sluttberegning: Sluttberegning,
  bpsAndelBeløp: number | undefined,
): Feltverdi[] {
  const barnetsAndelFaktor =
    sluttberegning.bpAndelAvUVedForholdsmessigFordelingFaktor ??
    ff.andelAvSumBidragTilFordelingFaktor;
  const evneForBarnet =
    ff.andelAvEvneBeløp ?? sluttberegning.bpEvneVedForholdsmessigFordeling;
  const andelFordeltTilBarnet =
    ff.bidragTilFordelingForBarnet ?? bpsAndelBeløp ?? 0;
  const foreløpigBidrag =
    ff.bidragEtterFordeling ??
    sluttberegning.bruttoBidragJustertForEvneOg25Prosent ??
    0;
  const redusertTil = sluttberegning.bidragJustertNedTil25ProsentAvInntekt
    ? tekst(
        "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.forholdsmessigFordeling.redusertNedTil25ProsentAvInntekt",
        " (redusert ned til 25% av inntekt)",
      )
    : sluttberegning.bidragJustertNedTilEvne
      ? tekst(
          "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.forholdsmessigFordeling.redusertNedTilEvne",
          " (redusert ned til evne)",
        )
      : "";
  return [
    {
      label: tekst(
        "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.forholdsmessigFordeling.barnetsAndelAvUnderholdskostnad",
        "Barnets andel av underholdskostnad",
      ),
      labelBold: false,
      value: `${beløp(andelFordeltTilBarnet)} / ${beløp(tall.sumSomKanFordeles)}`,
      result: prosent(barnetsAndelFaktor),
    },
    tall.finnesPrioriterteBidrag
      ? radEvneSomKanFordeles(bidragsevne, fordeling, ff)
      : TOM_RAD,
    {
      label: tekst(
        "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.forholdsmessigFordeling.barnetsAndelEtterForholdsmessigFordeling",
        "Barnets andel etter forholdsmessig fordeling",
      ),
      labelBold: false,
      value: `${prosent(barnetsAndelFaktor)} x ${beløp(ff.evneJustertForPrioriterteBidrag)}`,
      result: beløp(evneForBarnet),
    },
    {
      label: tekst(
        "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.forholdsmessigFordeling.foreløpigBidrag",
        "Foreløpig bidrag",
      ),
      labelBold: false,
      value: ` ${beløp(foreløpigBidrag)}${redusertTil}`,
    },
  ];
}
