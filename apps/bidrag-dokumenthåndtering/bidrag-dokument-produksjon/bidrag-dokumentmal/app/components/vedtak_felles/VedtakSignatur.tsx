import { dateToDDMMYYYY } from "~/utils/date-utils";
import { FeltTabell, Feltrad } from "~/components/tabell/FeltTabell";
import { Saksbehandler, EnhetKontaktInfo } from "~/types/Api";
import { Avstand } from "~/components/layout/Avstand";

export function VedtakSignatur({
  saksbehandler,
  enhet,
}: {
  saksbehandler: Saksbehandler;
  enhet: EnhetKontaktInfo;
}) {
  return (
    <Avstand over="stor">
      <div>
        <FeltTabell labelColWidth={"400px"}>
          <Feltrad label={""}>{enhet.navn}</Feltrad>
          <Feltrad label={""}>{saksbehandler.fornavnEtternavn}</Feltrad>
          <Feltrad label={""}>{dateToDDMMYYYY(new Date())}</Feltrad>
        </FeltTabell>
      </div>
    </Avstand>
  );
}
