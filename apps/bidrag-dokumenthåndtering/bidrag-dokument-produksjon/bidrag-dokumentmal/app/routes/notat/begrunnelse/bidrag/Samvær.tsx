import { useNotatFelles } from "~/components/notat_felles/NotatContext";
import { Seksjon } from "~/components/notat_felles/Seksjon";
import { ForHverSak, ForHvertBarn } from "~/components/notat_felles/ForHver";
import { NotatSamvaersperiodeDto, NotatSamvaerBarnDto } from "~/types/Api";
import {
  DokumentTabell,
  Tabellcelle,
} from "~/components/tabell/DokumentTabell";
import { FeltTabell, Feltrad } from "~/components/tabell/FeltTabell";
import NotatBegrunnelse from "~/components/NotatBegrunnelse";
import { rolleTilVisningsnavnV2 } from "~/utils/visningsnavn";

import { tekst } from "~/utils/tekst";
import { Avstand } from "~/components/layout/Avstand";
import { ForHverPeriode } from "~/components/tabell/ForHverPeriode";
export default function Samvær() {
  const { data, erAvslag, gjelderFlereSaker } = useNotatFelles();
  if (erAvslag) return null;
  const samvær = data.samværV2;
  if (samvær == null || samvær.barn.length === 0) return null;
  return (
    <Seksjon
      tittel={tekst("notat.begrunnelse.bidrag.samvær.tittel", "Samvær")}
      vedlegg="samvær"
      lenketekst={(nummer) =>
        tekst(
          "ord.seVedleggForBeregningsdetaljer",
          "se vedlegg nr. {{nummer}} for beregningsdetaljer",
          { nummer },
        )
      }
    >
      {gjelderFlereSaker ? (
        <SamværPerSak data={samvær.barn} />
      ) : samvær.erSammeForAlle ? (
        <SamværBarnFelles data={samvær.barn} />
      ) : (
        <SamværBarn data={samvær.barn} />
      )}
    </Seksjon>
  );
}
function SamværPerSak({ data }: { data: NotatSamvaerBarnDto[] }) {
  const { data: notatData } = useNotatFelles();
  const erSammeForAlleISaken = (saksnummer: string) =>
    notatData.samværV2?.sammeSamværForAlleSaker?.find(
      (sak) => sak.saksnummer == saksnummer,
    )?.erLikForAlle;
  return (
    <ForHverSak liste={data} sak={(barn) => barn.gjelderBarn.saksnummer}>
      {(barnISaken, saksnummer) =>
        erSammeForAlleISaken(saksnummer) ? (
          <SamværBarnFelles data={barnISaken} />
        ) : (
          <SamværBarn data={barnISaken} />
        )
      }
    </ForHverSak>
  );
}
function SamværBarnFelles({ data }: { data: NotatSamvaerBarnDto[] }) {
  const førsteSamvær = data[0];
  return (
    <Avstand under="stor">
      {data.length === 1 ? (
        <div>
          <FeltTabell>
            <Feltrad
              label={rolleTilVisningsnavnV2(førsteSamvær.gjelderBarn)}
              labelBold
            >
              {førsteSamvær.gjelderBarn.navn}
            </Feltrad>
          </FeltTabell>
        </div>
      ) : (
        <div>
          {tekst(
            "notat.begrunnelse.bidrag.samvær.sammeForAlleSøknadsbarn",
            "Samme for alle søknadsbarn",
          )}
        </div>
      )}
      <SamværTabell data={førsteSamvær.perioder} />
      <NotatBegrunnelse data={førsteSamvær?.begrunnelse} />
    </Avstand>
  );
}
function SamværBarn({ data }: { data: NotatSamvaerBarnDto[] }) {
  return (
    <ForHvertBarn liste={data} barn={(barn) => barn.gjelderBarn}>
      {(barn) => (
        <Avstand under="stor">
          <div>
            <FeltTabell>
              <Feltrad
                label={rolleTilVisningsnavnV2(barn.gjelderBarn)}
                labelBold
              >
                {barn.gjelderBarn.navn}
              </Feltrad>
            </FeltTabell>
          </div>
          <SamværTabell data={barn.perioder} />
          <NotatBegrunnelse data={barn?.begrunnelse} />
        </Avstand>
      )}
    </ForHvertBarn>
  );
}
function SamværTabell({ data }: { data: NotatSamvaersperiodeDto[] }) {
  return (
    <DokumentTabell
      bredde="350px"
      kolonner={[
        {
          tittel: tekst(
            "felles.tabell.felles.fraTilOgMed",
            "Fra og med - Til og med",
          ),
        },
        {
          tittel: tekst("felles.tabell.samvær.samværsklasse", "Samværsklasse"),
        },
      ]}
    >
      <ForHverPeriode perioder={data} periode={(periode) => periode.periode}>
        {(periode) => (
          <>
            <Tabellcelle>{periode.samværsklasseVisningsnavn}</Tabellcelle>
          </>
        )}
      </ForHverPeriode>
    </DokumentTabell>
  );
}
