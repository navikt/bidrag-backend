import {
  useNotatFelles,
  useVedleggNummer,
} from "~/components/notat_felles/NotatContext";
import {
  DatoperiodeDto,
  NotatOffentligeOpplysningerUnderholdBarn,
  DokumentmalPersonDto,
  NotatUnderholdskostnadPeriodeBeregningsdetaljer,
  Rolletype,
} from "~/types/Api";
import { FeltTabell, Feltrad } from "~/components/tabell/FeltTabell";
import GjelderPerson from "~/components/GjelderPerson";
import DokumentStabel from "~/components/layout/DokumentStabel";
import { DokumentTabell } from "~/components/tabell/DokumentTabell";
import { formatPeriode } from "~/utils/date-utils";
import {
  formatterBeløpForBeregning,
  formatterProsent,
} from "~/utils/visningsnavn";
import { Beregningstabell } from "~/components/tabell/Beregningstabell";
import { erRolle } from "~/utils/converter-utils";
import { tekst } from "~/utils/tekst";
import {
  harTilleggsstønad,
  lagBeregnetTilsynsutgiftRader,
  lagFaktiskTilsynsutgiftRader,
  lagSkattefradragRader,
  lagTilleggsstønadRader,
  lagTilsynsutgiftRader,
} from "~/routes/notat/opplysninger/bidrag/underholdskostnaderViewModel";
import { Avstand } from "~/components/layout/Avstand";
import { avstand } from "~/components/layout/mellomrom";
import { VedleggSeksjon } from "~/components/notat_felles/Seksjon";
import { ForHverPeriode } from "~/components/tabell/ForHverPeriode";
import { ForHvertBarn } from "~/components/notat_felles/ForHver";
export default function VedleggUnderholdskostnader() {
  const { data, erAvslag } = useNotatFelles();
  const vedleggNummer = useVedleggNummer("underholdskostnader");
  if (erAvslag) return null;
  return (
    <VedleggSeksjon
      vedlegg="underholdskostnader"
      tittel={(nummer) =>
        tekst(
          "notat.opplysninger.bidrag.underholdskostnader.tittel",
          "Vedlegg nr. {{nummer}}: Underholdskostnader",
          { nummer },
        )
      }
    >
      <ForHvertBarn
        liste={
          data.underholdskostnader?.offentligeOpplysningerV2
            .offentligeOpplysningerBarn ?? []
        }
        barn={(opplysninger) =>
          opplysninger.gjelderBarn ?? opplysninger.gjelder
        }
      >
        {(opplysninger) => (
          <InnhentetBarnetilsynTable opplysninger={opplysninger} />
        )}
      </ForHvertBarn>
      <InnhentetTilleggsstønad
        bidragsmottakerHarInnvilgetTilleggsstønad={
          data.underholdskostnader?.offentligeOpplysningerV2
            ?.bidragsmottakerHarInnvilgetTilleggsstønad ?? false
        }
      />
      <InnhentetAndreBarnTilBidragsmottaker
        opplysninger={
          data.underholdskostnader?.offentligeOpplysningerV2
            ?.andreBarnTilBidragsmottaker ?? []
        }
      />

      <>
        <h4 style={avstand({ over: "liten" })}>
          {tekst(
            "notat.opplysninger.bidrag.underholdskostnader.beregningsdetaljer.tittel",
            "{{nummer}}.4 Beregningsdetaljer tilsynsutgifter",
            { nummer: vedleggNummer },
          )}
        </h4>
        {data.underholdskostnader?.underholdskostnaderBarn?.flatMap((uBarn) =>
          uBarn.underholdskostnad.map((underholdskostnader, index) => (
            <div
              key={index}
              style={avstand({ over: index > 0 ? "stor" : undefined })}
            >
              <UnderholdskostnaderBeregningsdetaljerTabell
                detaljer={underholdskostnader.beregningsdetaljer}
                periode={underholdskostnader.periode}
              />
            </div>
          )),
        )}
      </>
    </VedleggSeksjon>
  );
}
function InnhentetAndreBarnTilBidragsmottaker({
  opplysninger,
}: {
  opplysninger: DokumentmalPersonDto[];
}) {
  const vedleggNummer = useVedleggNummer("underholdskostnader");
  return (
    <>
      <h4 style={avstand({ over: "medium" })}>
        {tekst(
          "notat.opplysninger.bidrag.underholdskostnader.andreBarnTilBidragsmottaker.tittel",
          "{{nummer}}.2 Andre barn til bidragsmottaker - hentet fra offentlige registre",
          { nummer: vedleggNummer },
        )}
      </h4>
      {opplysninger.length == 0 ? (
        <p>
          {tekst(
            "notat.opplysninger.bidrag.underholdskostnader.andreBarnTilBidragsmottaker.ingenAndreBarn",
            "Bidragsmottaker har ingen andre barn",
          )}
        </p>
      ) : (
        <ForHvertBarn liste={opplysninger} barn={(barn) => barn}>
          {(barn) => <GjelderPerson rolle={barn} visFødselsdato />}
        </ForHvertBarn>
      )}
    </>
  );
}
function InnhentetBarnetilsynTable({
  opplysninger,
}: {
  opplysninger: NotatOffentligeOpplysningerUnderholdBarn;
}) {
  const vedleggNummer = useVedleggNummer("underholdskostnader");
  return (
    <>
      <h4>
        {tekst(
          "notat.opplysninger.bidrag.underholdskostnader.barnetilsyn.tittel",
          "{{nummer}}.1 Barnetilsyn",
          { nummer: vedleggNummer },
        )}
      </h4>
      <GjelderPerson rolle={opplysninger.gjelderBarn!} />
      {opplysninger.barnetilsyn.length == 0 ? (
        <p>
          {tekst(
            "notat.opplysninger.bidrag.underholdskostnader.barnetilsyn.ingenOffentligBarnetilsyn",
            "Ingen offentlig barnetilsyn",
          )}
        </p>
      ) : (
        <DokumentTabell
          kolonner={[
            {
              tittel: tekst(
                "felles.tabell.felles.fraTilOgMed",
                "Fra og med - Til og med",
              ),
              bredde: "150px",
            },
          ]}
        >
          <ForHverPeriode
            perioder={opplysninger.barnetilsyn}
            periode={(periode) => periode.periode}
          />
        </DokumentTabell>
      )}
    </>
  );
}
function InnhentetTilleggsstønad({
  bidragsmottakerHarInnvilgetTilleggsstønad,
}: {
  bidragsmottakerHarInnvilgetTilleggsstønad: boolean;
}) {
  const vedleggNummer = useVedleggNummer("underholdskostnader");
  const { data } = useNotatFelles();
  const bm = data.roller.find((r) => erRolle(Rolletype.BM)(r));
  return (
    <>
      <h4 style={avstand({ over: "medium" })}>
        {tekst(
          "notat.opplysninger.bidrag.underholdskostnader.tilleggsstønad.tittel",
          "{{nummer}}.2 Tilleggsstønad",
          { nummer: vedleggNummer },
        )}
      </h4>
      <GjelderPerson rolle={bm!} />
      <Avstand polstringOver="liten">
        <FeltTabell>
          <Feltrad
            label={tekst(
              "notat.opplysninger.bidrag.underholdskostnader.tilleggsstønad.harFåttInnvilget",
              "Har fått innvilget tilleggsstønad for ett eller flere barn",
            )}
          >
            {bidragsmottakerHarInnvilgetTilleggsstønad
              ? tekst("ord.ja", "Ja")
              : tekst("ord.nei", "Nei")}
          </Feltrad>
        </FeltTabell>
      </Avstand>
    </>
  );
}
function UnderholdskostnaderBeregningsdetaljerTabell({
  detaljer,
  periode,
}: {
  detaljer?: NotatUnderholdskostnadPeriodeBeregningsdetaljer;
  periode: DatoperiodeDto;
}) {
  return (
    <>
      <Avstand under="liten">
        <FeltTabell>
          <Feltrad label={tekst("ord.periode", "Periode")}>
            {formatPeriode(periode.fom, periode.tom)}
          </Feltrad>
        </FeltTabell>
      </Avstand>
      <UnderholdskostnadBeregningsdetaljer detaljer={detaljer} />
    </>
  );
}
function UnderholdskostnadBeregningsdetaljer({
  detaljer,
}: {
  detaljer?: NotatUnderholdskostnadPeriodeBeregningsdetaljer;
}) {
  if (!detaljer)
    return (
      <div>
        {tekst(
          "notat.opplysninger.bidrag.underholdskostnader.beregningsdetaljer.ingenBeregningsdetaljer",
          "Ingen beregningsdetaljer",
        )}
      </div>
    );
  const harInnvilgetTilleggsstønad = harTilleggsstønad(detaljer);
  return (
    <DokumentStabel mellomrom="medium">
      <div>
        <FeltTabell>
          <Feltrad
            label={tekst(
              "notat.opplysninger.bidrag.underholdskostnader.beregningsdetaljer.antallBarnUnderTolvÅr",
              "Antall barn under 12 år",
            )}
          >
            {formatterBeløpForBeregning(detaljer.antallBarnBMUnderTolvÅr)}
          </Feltrad>
          {detaljer.antallBarnBMBeregnet !==
            detaljer.antallBarnMedTilsynsutgifter && (
            <Feltrad
              label={tekst(
                "notat.opplysninger.bidrag.underholdskostnader.beregningsdetaljer.antallBarnMedTilsynsutgifter",
                "Antall barn med tilsynsutgifter",
              )}
            >
              {formatterBeløpForBeregning(
                detaljer.antallBarnMedTilsynsutgifter,
              )}
            </Feltrad>
          )}
          {detaljer.antallBarnBMBeregnet !==
            detaljer.antallBarnBMUnderTolvÅr && (
            <>
              <Feltrad
                label={tekst(
                  "notat.opplysninger.bidrag.underholdskostnader.beregningsdetaljer.antallBarnOverTolvÅrMedTilsynsutgifter",
                  "Antall barn over 12 år med tilsynsutgifter",
                )}
              >
                {formatterBeløpForBeregning(
                  detaljer.antallBarnBMBeregnet -
                    detaljer.antallBarnBMUnderTolvÅr,
                )}
              </Feltrad>
              <Feltrad
                label={tekst(
                  "notat.opplysninger.bidrag.underholdskostnader.beregningsdetaljer.antallBarnIBeregningen",
                  "Antall barn i beregningen",
                )}
              >
                {formatterBeløpForBeregning(detaljer.antallBarnBMBeregnet)}
              </Feltrad>
            </>
          )}
        </FeltTabell>
      </div>

      {harInnvilgetTilleggsstønad && (
        <Beregningstabell
          tittel={tekst(
            "notat.opplysninger.bidrag.underholdskostnader.faktiskTilsynsutgifter.tittel",
            "Faktisk Tilsynsutgifter",
          )}
          rader={lagFaktiskTilsynsutgiftRader(detaljer)}
        />
      )}
      {harInnvilgetTilleggsstønad && (
        <Beregningstabell
          tittel={tekst(
            "notat.opplysninger.bidrag.underholdskostnader.tilleggsstønadBeregning.tittel",
            "Tilleggsstønad",
          )}
          rader={lagTilleggsstønadRader(detaljer)}
        />
      )}
      <Beregningstabell
        tittel={tekst(
          "notat.opplysninger.bidrag.underholdskostnader.tilsynsutgifter.tittel",
          "Tilsynsutgifter",
        )}
        rader={lagTilsynsutgiftRader(detaljer)}
      />

      {detaljer.erBegrensetAvMaksTilsyn && (
        <div>
          <FeltTabell>
            <Feltrad
              label={tekst(
                "notat.opplysninger.bidrag.underholdskostnader.begrensetAvMaksTilsyn.totalbeløp",
                "Totalbeløp begrenset av maks tilsynsutgift",
              )}
            >{`${formatterBeløpForBeregning(detaljer.totalTilsynsutgift)}`}</Feltrad>
            <Feltrad
              label={tekst(
                "notat.opplysninger.bidrag.underholdskostnader.begrensetAvMaksTilsyn.andelSøknadsbarn",
                "Andel søknadsbarn",
              )}
            >
              {tekst(
                "notat.opplysninger.bidrag.underholdskostnader.begrensetAvMaksTilsyn.andelSøknadsbarnBeregning",
                "{{bruttoTilsynsutgift}} / {{sumTilsynsutgifter}} = {{fordelingFaktor}}",
                {
                  bruttoTilsynsutgift: formatterBeløpForBeregning(
                    detaljer.bruttoTilsynsutgift,
                  ),
                  sumTilsynsutgifter: formatterBeløpForBeregning(
                    detaljer.sumTilsynsutgifter,
                  ),
                  fordelingFaktor: formatterProsent(detaljer.fordelingFaktor),
                },
              )}
            </Feltrad>
          </FeltTabell>
        </div>
      )}
      <Beregningstabell
        tittel={tekst(
          "notat.opplysninger.bidrag.underholdskostnader.skattefradrag.tittel",
          "Skattefradrag",
        )}
        rader={lagSkattefradragRader(detaljer)}
      />
      <Beregningstabell
        tittel={tekst(
          "notat.opplysninger.bidrag.underholdskostnader.beregnetTilsynsutgifter.tittel",
          "Beregnet tilsynsutgifter",
        )}
        rader={lagBeregnetTilsynsutgiftRader(detaljer)}
      />
    </DokumentStabel>
  );
}
