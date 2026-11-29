import { DokumentmalPersonDto } from "~/types/Api";
import { FeltTabell, Feltrad } from "~/components/tabell/FeltTabell";
import { PersonV2 } from "~/components/Person";
import { rolleTilVisningsnavnV2 } from "~/utils/visningsnavn";
import { Avstand } from "~/components/layout/Avstand";

/** Rollen og navnet til personen en tabell eller del gjelder, f.eks. «Søknadsbarn: Ola Nordmann / 01.01.2015». */
export default function GjelderPerson({
  rolle,
  visFødselsdato = false,
  visSak = true,
}: {
  rolle: DokumentmalPersonDto;
  visFødselsdato?: boolean;
  /** Vis saksnummeret når notatet gjelder flere saker. */
  visSak?: boolean;
}) {
  return (
    <Avstand over="liten" under="liten">
      <FeltTabell>
        <Feltrad label={rolleTilVisningsnavnV2(rolle)} labelBold>
          <PersonV2
            {...rolle}
            visFødselsdato={visFødselsdato}
            visSak={visSak}
          />
        </Feltrad>
      </FeltTabell>
    </Avstand>
  );
}
