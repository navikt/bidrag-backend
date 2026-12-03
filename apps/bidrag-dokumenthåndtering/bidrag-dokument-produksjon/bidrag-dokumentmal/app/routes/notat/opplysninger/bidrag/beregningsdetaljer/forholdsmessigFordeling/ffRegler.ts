import {
  DokumentmalDelberegningBidragsevneDto,
  DokumentmalForholdsmessigFordelingBeregningsdetaljer,
  DokumentmalForholdsmessigFordelingBidragTilFordeling,
} from "~/types/Api";

export type ForholdsmessigFordeling =
  DokumentmalForholdsmessigFordelingBeregningsdetaljer;
export type Fordeling = DokumentmalForholdsmessigFordelingBidragTilFordeling;

/**
 * Hvilke deler av den forholdsmessige fordelingen som vises:
 * - `revurdering-med-søknadsbarn`: et søknadsbarn er også revurderingsbarn og BP har ikke full evne.
 *   Da vises først vurderingen av revurderingsbarna mot beløpshistorikken, og så beregningen for alle barna.
 * - `revurdering`: det finnes revurderingsbarn og en egen beregning mot beløpshistorikken (evnesprekk).
 *   Da vises bare vurderingen av revurderingsbarna.
 * - `søknadsbarn`: ellers vises beregningen for søknadsbarna.
 */
export type FFVisning =
  "revurdering-med-søknadsbarn" | "revurdering" | "søknadsbarn";

export function velgForholdsmessigFordelingVisning(
  ff: ForholdsmessigFordeling,
): FFVisning {
  const fordelinger = ff.beregningFordelingAvBidrag.bidragTilFordelingAlle;
  const inneholderRevurderingsbarn = fordelinger.some(
    ({ barn }) => barn.revurdering,
  );
  const harSøknadsbarnMedRevurdering = fordelinger.some(
    ({ barn, erSøknadsbarn }) => erSøknadsbarn && barn.revurdering,
  );
  if (harSøknadsbarnMedRevurdering && !ff.harBPFullEvne) {
    return "revurdering-med-søknadsbarn";
  }
  if (
    inneholderRevurderingsbarn &&
    ff.beregningFordelingAvBidragSjekkEvnesprekk
  ) {
    return "revurdering";
  }
  return "søknadsbarn";
}

/** Tallene som brukes i beregningen og teksten, for én fordeling. */
export type FFTall = {
  /** BPs evne: den laveste av bidragsevnen og 25 % av inntekten. */
  evne: number;
  /** Evnen dekker hele summen som skal fordeles. */
  erNokEvne: boolean;
  /** Summen for andre barn enn søknadsbarna, inkludert private avtaler. */
  sumAndreBarn: number;
  /** Det finnes bidrag som ikke kan fordeles, og som går foran. */
  finnesPrioriterteBidrag: boolean;
  /** Summen som fordeles, uten bidragene som ikke kan fordeles. */
  sumSomKanFordeles: number;
};

export function beregnFFTall(
  fordeling: Fordeling,
  bidragsevne: Pick<
    DokumentmalDelberegningBidragsevneDto,
    "bidragsevne" | "sumInntekt25Prosent"
  >,
): FFTall {
  const evne = Math.min(
    bidragsevne.bidragsevne,
    bidragsevne.sumInntekt25Prosent,
  );
  return {
    evne,
    erNokEvne: evne >= fordeling.sumBidragTilFordeling,
    sumAndreBarn:
      fordeling.sumBidragTilFordelingIkkeSøknadsbarn +
      fordeling.sumBidragTilFordelingPrivatAvtale,
    finnesPrioriterteBidrag: fordeling.sumBidragSomIkkeKanFordeles > 0,
    sumSomKanFordeles:
      fordeling.sumBidragTilFordeling - fordeling.sumBidragSomIkkeKanFordeles,
  };
}
