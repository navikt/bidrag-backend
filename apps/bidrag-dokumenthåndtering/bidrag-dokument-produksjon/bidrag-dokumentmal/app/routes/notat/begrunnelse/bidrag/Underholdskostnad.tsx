import { useNotatFelles } from "~/components/notat_felles/NotatContext";
import { Seksjon, Underseksjon } from "~/components/notat_felles/Seksjon";
import { delUnderholdskostnader } from "~/utils/notatUtvalg";
import NotatBegrunnelse from "~/components/NotatBegrunnelse";
import { NotatUnderholdBarnDto } from "~/types/Api";
import { FeltTabell, Feltrad } from "~/components/tabell/FeltTabell";
import {
  DokumentTabell,
  Tabellcelle,
} from "~/components/tabell/DokumentTabell";
import { dateToDDMMYYYY } from "~/utils/date-utils";
import {
  formatterBeløpForBeregning,
  rolleTilVisningsnavnV2,
  beløpstypeVisningsnavn,
} from "~/utils/visningsnavn";
import KildeIcon from "~/components/KildeIcon";
import { tekst } from "~/utils/tekst";
import { Avstand } from "~/components/layout/Avstand";
import { ForHverPeriode } from "~/components/tabell/ForHverPeriode";
import { ForHvertBarn } from "~/components/notat_felles/ForHver";
export default function Underholdskostnad() {
  const { data, erAvslag } = useNotatFelles();
  if (erAvslag || data.underholdskostnader == null) return null;
  const { søknadsbarn, andreBarn } = delUnderholdskostnader(
    data.underholdskostnader.underholdskostnaderBarn,
  );
  return (
    <Seksjon
      tittel={tekst(
        "notat.begrunnelse.bidrag.underholdskostnad.tittel",
        "Underholdskostnad",
      )}
      vedlegg={"underholdskostnader"}
      lenketekst={(nummer) =>
        tekst(
          "notat.begrunnelse.bidrag.underholdskostnad.lenkeTilVedlegg",
          "se vedlegg nr. {{nummer}} for underholdskostnad",
          { nummer },
        )
      }
    >
      <ForHvertBarn liste={søknadsbarn} barn={(barn) => barn.gjelderBarn}>
        {(barn) => <UnderholdskostnaderSøknadsbarn data={barn} />}
      </ForHvertBarn>
      <UnderholdskostnaderAndreBarn data={andreBarn} />
    </Seksjon>
  );
}
function UnderholdskostnaderAndreBarn({
  data,
}: {
  data: NotatUnderholdBarnDto[];
}) {
  if (data.length == 0) return null;
  return (
    <Avstand under="stor">
      <ForHvertBarn liste={data} barn={(barn) => barn.gjelderBarn}>
        {(barn) => (
          <>
            <Avstand over="liten" under="liten" polstringOver="liten">
              <FeltTabell>
                <Feltrad
                  label={tekst(
                    "notat.begrunnelse.bidrag.underholdskostnad.andreBarnTilBidragsmottaker",
                    "Andre barn til bidragsmottaker",
                  )}
                  labelBold
                >{`${barn.gjelderBarn.navn} / ${dateToDDMMYYYY(barn.gjelderBarn.fødselsdato)}`}</Feltrad>
              </FeltTabell>
            </Avstand>
            <FaktiskeTilsynsutgifterTabell data={barn} />
          </>
        )}
      </ForHvertBarn>
      <NotatBegrunnelse data={data[0].begrunnelse} />
    </Avstand>
  );
}
function UnderholdskostnaderSøknadsbarn({
  data,
}: {
  data: NotatUnderholdBarnDto;
}) {
  return (
    <>
      <Avstand over="liten" under="liten">
        <FeltTabell>
          <Feltrad label={rolleTilVisningsnavnV2(data.gjelderBarn)} labelBold>
            {data.gjelderBarn.navn}
          </Feltrad>
        </FeltTabell>
      </Avstand>
      <div>
        <FeltTabell>
          <Feltrad
            label={tekst(
              "notat.begrunnelse.bidrag.underholdskostnad.harTilsynsutgift",
              "Barn har tilsynsutgift/forpleining",
            )}
          >
            {data.harTilsynsordning
              ? tekst("ord.ja", "Ja")
              : tekst("ord.nei", "Nei")}
          </Feltrad>
        </FeltTabell>
      </div>
      {data.harTilsynsordning && (
        <>
          <StønadTilBarnetilsynTabell data={data} />
          <FaktiskeTilsynsutgifterTabell data={data} />
          <TilleggstønadTabell data={data} />
          <ForpleiningTabell data={data} />
        </>
      )}
      <UnderholdskostnaderTabell data={data} />
      <NotatBegrunnelse data={data?.begrunnelse} />
    </>
  );
}
function TilleggstønadTabell({ data }: { data: NotatUnderholdBarnDto }) {
  if (data.tilleggsstønad.length == 0) return null;
  return (
    <Underseksjon
      tittel={tekst(
        "notat.begrunnelse.bidrag.underholdskostnad.tilleggsstønad",
        "Tilleggsstønad",
      )}
    >
      <DokumentTabell
        bredde="320px"
        kolonner={[
          {
            tittel: tekst(
              "felles.tabell.felles.fraTilOgMed",
              "Fra og med - Til og med",
            ),
          },
          { tittel: tekst("ord.beløp", "Beløp") },
          {
            tittel: tekst(
              "felles.tabell.underholdskostnader.tilleggsstønad.beløpstype",
              "Beløpstype",
            ),
          },
          {
            tittel: tekst(
              "felles.tabell.underholdskostnader.faktiskeTilsynsutgifter.totalt",
              "Totalt (12 mnd)",
            ),
          },
        ]}
      >
        <ForHverPeriode
          perioder={data.tilleggsstønad}
          periode={(tilleggsstønad) => tilleggsstønad.periode}
        >
          {(tilleggsstønad) => (
            <>
              <Tabellcelle>
                {formatterBeløpForBeregning(tilleggsstønad.beløp)}
              </Tabellcelle>
              <Tabellcelle>
                {beløpstypeVisningsnavn(tilleggsstønad.beløpstype)}
              </Tabellcelle>
              <Tabellcelle>
                {formatterBeløpForBeregning(tilleggsstønad.total)}
              </Tabellcelle>
            </>
          )}
        </ForHverPeriode>
      </DokumentTabell>
    </Underseksjon>
  );
}
function ForpleiningTabell({ data }: { data: NotatUnderholdBarnDto }) {
  if (!data.forpleining?.length) return null;
  return (
    <Underseksjon
      tittel={tekst(
        "notat.begrunnelse.bidrag.underholdskostnad.forpleining",
        "Forpleining",
      )}
    >
      <DokumentTabell
        bredde="320px"
        kolonner={[
          {
            tittel: tekst(
              "felles.tabell.felles.fraTilOgMed",
              "Fra og med - Til og med",
            ),
          },
          { tittel: tekst("ord.beløp", "Beløp") },
        ]}
      >
        <ForHverPeriode
          perioder={data.forpleining}
          periode={(forpleining) => forpleining.periode}
        >
          {(forpleining) => (
            <>
              <Tabellcelle>
                {formatterBeløpForBeregning(forpleining.beløp)}
              </Tabellcelle>
            </>
          )}
        </ForHverPeriode>
      </DokumentTabell>
    </Underseksjon>
  );
}
function FaktiskeTilsynsutgifterTabell({
  data,
}: {
  data: NotatUnderholdBarnDto;
}) {
  if (data.faktiskTilsynsutgift.length == 0) return null;
  return (
    <Underseksjon
      tittel={tekst(
        "notat.begrunnelse.bidrag.underholdskostnad.faktiskeTilsynsutgifter",
        "Faktiske tilsynsutgifter",
      )}
      avstandOver={false}
    >
      <DokumentTabell
        kolonner={[
          {
            tittel: tekst(
              "felles.tabell.underholdskostnader.faktiskeTilsynsutgifter.totalTilsynsutgift",
              "Total tilsynsutgift",
            ),
            bredde: "100px",
          },
          {
            tittel: tekst(
              "felles.tabell.underholdskostnader.faktiskeTilsynsutgifter.fratrekk",
              "Fratrekk",
            ),
          },
          {
            tittel: tekst(
              "felles.tabell.underholdskostnader.faktiskeTilsynsutgifter.totalt",
              "Totalt (12 mnd)",
            ),
          },
          {
            tittel: tekst(
              "felles.tabell.underholdskostnader.faktiskeTilsynsutgifter.kommentar",
              "Kommentar",
            ),
            bredde: "300px",
          },
        ]}
      >
        <ForHverPeriode
          perioder={data.faktiskTilsynsutgift}
          periode={(utgift) => utgift.periode}
          visPeriode="linje"
        >
          {(utgift) => (
            <>
              <Tabellcelle>
                {formatterBeløpForBeregning(utgift.utgift)}
              </Tabellcelle>
              <Tabellcelle>
                {formatterBeløpForBeregning(utgift.kostpenger)}
              </Tabellcelle>
              <Tabellcelle>
                {formatterBeløpForBeregning(utgift.total)}
              </Tabellcelle>
              <Tabellcelle>{utgift.kommentar}</Tabellcelle>
            </>
          )}
        </ForHverPeriode>
      </DokumentTabell>
    </Underseksjon>
  );
}
function StønadTilBarnetilsynTabell({ data }: { data: NotatUnderholdBarnDto }) {
  if (data.stønadTilBarnetilsyn.length == 0) return null;
  return (
    <Underseksjon
      tittel={tekst(
        "notat.begrunnelse.bidrag.underholdskostnad.stønadTilBarnetilsyn",
        "Stønad til barnetilsyn",
      )}
    >
      <DokumentTabell
        bredde="400px"
        kolonner={[
          {
            tittel: tekst(
              "felles.tabell.felles.fraTilOgMed",
              "Fra og med - Til og med",
            ),
          },
          {
            tittel: tekst(
              "felles.tabell.underholdskostnader.stønadTilBarnetilsyn.stønadTilBarnetilsyn",
              "Stønad til barnetilsyn",
            ),
          },
          {
            tittel: tekst(
              "felles.tabell.underholdskostnader.stønadTilBarnetilsyn.omfang",
              "Omfang",
            ),
          },
          { tittel: tekst("felles.tabell.felles.kilde", "Kilde") },
        ]}
      >
        <ForHverPeriode
          perioder={data.stønadTilBarnetilsyn}
          periode={(stønad) => stønad.periode}
        >
          {(stønad) => (
            <>
              <Tabellcelle>{stønad.skoleaderVisningsnavn}</Tabellcelle>
              <Tabellcelle>{stønad.tilsynstypeVisningsnavn}</Tabellcelle>
              <Tabellcelle>
                <KildeIcon kilde={stønad.kilde} />
              </Tabellcelle>
            </>
          )}
        </ForHverPeriode>
      </DokumentTabell>
    </Underseksjon>
  );
}
function UnderholdskostnaderTabell({ data }: { data: NotatUnderholdBarnDto }) {
  if (data.underholdskostnad.length == 0) return null;
  return (
    <Underseksjon
      tittel={tekst(
        "notat.begrunnelse.bidrag.underholdskostnad.underholdskostnader",
        "Underholdskostnader",
      )}
    >
      <DokumentTabell
        kolonner={[
          {
            tittel: tekst(
              "felles.tabell.underholdskostnader.beregning.forbruk",
              "Forbruk",
            ),
            bredde: "80px",
          },
          {
            tittel: tekst(
              "felles.tabell.underholdskostnader.beregning.boutgifter",
              "Boutgifter",
            ),
            bredde: "80px",
          },
          {
            tittel: tekst(
              "felles.tabell.underholdskostnader.beregning.stønadTilBarnetilsyn",
              "Stønad til barnetilsyn",
            ),
            bredde: "100px",
          },
          {
            tittel: tekst(
              "felles.tabell.underholdskostnader.beregning.beregnetTilsyn",
              "Beregnet tilsynsutgift",
            ),
            bredde: "100px",
          },
          {
            tittel: tekst(
              "felles.tabell.underholdskostnader.beregning.barnetrygd",
              "Barnetrygd",
            ),
            bredde: "80px",
          },
          {
            tittel: tekst(
              "felles.tabell.underholdskostnader.beregning.forpleining",
              "Forpleining",
            ),
            bredde: "80px",
          },
          {
            tittel: tekst(
              "felles.tabell.underholdskostnader.beregning.underholdskostnad",
              "Underholdskostnad",
            ),
          },
        ]}
      >
        <ForHverPeriode
          perioder={data.underholdskostnad}
          periode={(kostnad) => kostnad.periode}
          visPeriode="linje"
        >
          {(kostnad) => (
            <>
              <Tabellcelle>
                {formatterBeløpForBeregning(kostnad.forbruk)}
              </Tabellcelle>
              <Tabellcelle>
                {formatterBeløpForBeregning(kostnad.boutgifter)}
              </Tabellcelle>
              <Tabellcelle>
                {formatterBeløpForBeregning(kostnad.stønadTilBarnetilsyn)}
              </Tabellcelle>
              <Tabellcelle>
                {formatterBeløpForBeregning(kostnad.tilsynsutgifter)}
              </Tabellcelle>
              <Tabellcelle>
                {formatterBeløpForBeregning(kostnad.barnetrygd)}
              </Tabellcelle>
              <Tabellcelle>
                {formatterBeløpForBeregning(kostnad.forpleining ?? 0)}
              </Tabellcelle>
              <Tabellcelle>
                {formatterBeløpForBeregning(kostnad.total)}
              </Tabellcelle>
            </>
          )}
        </ForHverPeriode>
      </DokumentTabell>
    </Underseksjon>
  );
}
