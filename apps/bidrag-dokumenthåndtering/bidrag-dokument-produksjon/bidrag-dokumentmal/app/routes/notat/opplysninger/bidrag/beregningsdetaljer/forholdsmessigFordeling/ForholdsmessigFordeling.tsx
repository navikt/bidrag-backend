import DokumentStabel from "~/components/layout/DokumentStabel";
import { Avstand } from "~/components/layout/Avstand";
import { tekst } from "~/utils/tekst";
import { useBeregningDetaljer } from "~/routes/notat/opplysninger/bidrag/beregningsdetaljer/BeregningsdetaljerKontekst";
import { velgForholdsmessigFordelingVisning } from "./ffBeregning";
import {
  BeregningForSøknadsbarn,
  VurderingAvRevurderingsbarn,
} from "./FFBeregning";

/**
 * Forholdsmessig fordeling (FF) for én periode. Hvilke deler som vises, bestemmes av
 * `velgForholdsmessigFordelingVisning`:
 *
 * 1. Revurdering med søknadsbarn: vurdering av revurderingsbarna mot beløpshistorikken,
 *    og så beregningen for søknadsbarna og revurderingsbarna.
 * 2. Revurdering: bare vurderingen av revurderingsbarna.
 * 3. Søknadsbarn: bare beregningen for søknadsbarna.
 */
export function ForholdsmessigFordeling() {
  const { forholdsmessigFordelingBeregningsdetaljer: ff } =
    useBeregningDetaljer();
  if (!ff) return null;

  switch (velgForholdsmessigFordelingVisning(ff)) {
    case "revurdering-med-søknadsbarn":
      return (
        <DokumentStabel mellomrom="medium" over="liten">
          <Avstand>
            <VurderingAvRevurderingsbarn
              overskrift={
                ff.beregningFordelingAvBidrag
                  .finnesBarnMedLøpendeBidragSomIkkeErSøknadsbarn
                  ? tekst(
                      "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.overskrifter.vurderingRevurderingsbarnOgAndreBarn",
                      "Vurdering av revurderingsbarn og andre barn mot beløpshistorikk",
                    )
                  : tekst(
                      "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.overskrifter.vurderingRevurderingsbarn",
                      "Vurdering av revurderingsbarn mot beløpshistorikk",
                    )
              }
            />
          </Avstand>
          <Avstand>
            <BeregningForSøknadsbarn
              overskrift={tekst(
                "notat.opplysninger.bidrag.beregningsdetaljer.forholdsmessigFordeling.overskrifter.beregningSøknadsbarnOgRevurderingsbarn",
                "Beregning for søknadsbarn og revurderingsbarn",
              )}
            />
          </Avstand>
        </DokumentStabel>
      );
    case "revurdering":
      return <VurderingAvRevurderingsbarn />;
    case "søknadsbarn":
      return <BeregningForSøknadsbarn />;
  }
}
