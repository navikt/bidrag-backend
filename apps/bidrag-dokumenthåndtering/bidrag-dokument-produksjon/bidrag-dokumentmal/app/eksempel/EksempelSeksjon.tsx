/**
 * EKSEMPEL: kopier denne filen når du skal lage en ny del av et notat.
 *
 * Filen er ikke med i noe notat, men den typesjekkes og testes (eksempel.test.tsx),
 * slik at eksemplet alltid virker. Les «Legg til en ny del» i README.md først.
 *
 * Delen under viser samværet for hvert barn. Den har:
 * 1. et oppsett for tabellen øverst, slik at kolonnene er lette å finne og endre,
 * 2. én komponent for seksjonen (det som står i notatet), og
 * 3. små komponenter for det som gjentas.
 */
import { Seksjon } from "~/components/notat_felles/Seksjon";
import { useNotatFelles } from "~/components/notat_felles/NotatContext";
import { ForHvertBarn } from "~/components/notat_felles/ForHver";
import GjelderPerson from "~/components/GjelderPerson";
import NotatBegrunnelse from "~/components/NotatBegrunnelse";
import { Avstand } from "~/components/layout/Avstand";
import {
  KolonneTabell,
  type Tabelloppsett,
} from "~/components/tabell/KolonneTabell";
import { NotatSamvaerBarnDto, NotatSamvaersperiodeDto } from "~/types/Api";
import { formatPeriode } from "~/utils/date-utils";
import { tekst } from "~/utils/tekst";

// 1. Tabelloppsett: én linje per kolonne. `felt` er navnet i input-JSON, `tittel` er overskriften.
const tabellSamvær: Tabelloppsett = {
  bredde: "350px",
  kolonner: [
    {
      felt: "periode",
      tittel: tekst(
        "felles.tabell.felles.fraTilOgMed",
        "Fra og med - Til og med",
      ),
    },
    {
      felt: "samværsklasseVisningsnavn",
      tittel: tekst("felles.tabell.samvær.samværsklasse", "Samværsklasse"),
    },
  ],
};

// 2. Seksjonen slik den står i notatet. Returner `null` når det ikke er noe å vise.
export default function EksempelSeksjon() {
  const { data, erAvslag } = useNotatFelles();
  const samværPerBarn = data.samværV2?.barn ?? [];
  if (erAvslag || samværPerBarn.length === 0) return null;
  return (
    <Seksjon
      tittel={tekst("eksempel.samvær.tittel", "Samvær")}
      vedlegg="samvær"
      lenketekst={(nummer) =>
        tekst(
          "eksempel.samvær.lenke",
          "se vedlegg nr. {{nummer}} for beregningsdetaljer",
          { nummer },
        )
      }
    >
      <ForHvertBarn liste={samværPerBarn} barn={(samvær) => samvær.gjelderBarn}>
        {(samvær) => <SamværForBarn samvær={samvær} />}
      </ForHvertBarn>
    </Seksjon>
  );
}

// 3. Det som gjentas for hvert barn.
function SamværForBarn({ samvær }: { samvær: NotatSamvaerBarnDto }) {
  return (
    <Avstand under="stor">
      <GjelderPerson rolle={samvær.gjelderBarn} visFødselsdato />
      <KolonneTabell
        oppsett={tabellSamvær}
        rader={samvær.perioder}
        celler={{
          // Bruk `celler` når verdien ikke kan vises rett fra input.
          periode: (rad: NotatSamvaersperiodeDto) =>
            formatPeriode(rad.periode.fom, rad.periode.tom),
        }}
      />
      <NotatBegrunnelse data={samvær.begrunnelse ?? undefined} />
    </Avstand>
  );
}
