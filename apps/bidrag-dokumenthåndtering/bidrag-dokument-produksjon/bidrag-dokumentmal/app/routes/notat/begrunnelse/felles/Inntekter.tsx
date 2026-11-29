import {
  DelberegningSumInntekt,
  DokumentmalPersonDto,
  Inntektsrapportering,
  NotatBeregnetInntektDto,
  NotatInntektDto,
  NotatMalType,
  Rolletype,
} from "~/types/Api";
import { deductDays, formatPeriode } from "~/utils/date-utils";
import KildeIcon from "~/components/KildeIcon";
import { hasValue } from "~/utils/array-utils";
import { formatterBeløp, formatterProsent } from "~/utils/visningsnavn";
import NotatBegrunnelse from "~/components/NotatBegrunnelse";
import { Fragment } from "react";
import {
  DokumentTabell,
  type Kolonne,
  Tabellcelle,
  Tabellrad,
} from "~/components/tabell/DokumentTabell";
import { getInntektTableHeaders } from "~/constants/tableHeaders";
import { useNotatFelles } from "~/components/notat_felles/NotatContext";
import { Seksjon } from "~/components/notat_felles/Seksjon";
import {
  ForHverRolle,
  ForHvertBarn,
  useRolle,
} from "~/components/notat_felles/ForHver";
import {
  finnInntekterFor,
  grupperPerBarn,
  sorterEtterPeriode,
} from "~/utils/notatUtvalg";
import Inntektsposter from "~/routes/notat/felles/Inntektsposter";
import {
  BehandlingRolletype,
  beregnetInntekterColumnNames,
  beregnetInntekterColumnWidth,
  inntekterTablesViewRules,
  InntektTableType,
  isHarInntekter,
} from "~/components/inntektTableHelpers";
import InntektTableTitle from "~/components/inntekt/InntektTableTitle";
import GjelderPerson from "~/components/GjelderPerson";
import { tekst } from "~/utils/tekst";
import { Avstand } from "~/components/layout/Avstand";
import { ForHverPeriode } from "~/components/tabell/ForHverPeriode";
/** Hvilke roller som får vist inntektene sine, per notattype. */
const rollerMedInntekter: Record<NotatMalType, Rolletype[]> = {
  [NotatMalType.FORSKUDD]: [Rolletype.BM],
  [NotatMalType.SAeRBIDRAG]: [Rolletype.BM, Rolletype.BP, Rolletype.BA],
  [NotatMalType.BIDRAG]: [Rolletype.BM, Rolletype.BP, Rolletype.BA],
};
export default function Inntekter() {
  const { erAvslag, type } = useNotatFelles();
  if (erAvslag && type != NotatMalType.BIDRAG) return null;
  return (
    <Seksjon
      tittel={tekst("notat.begrunnelse.felles.inntekter.tittel", "Inntekter")}
      vedlegg={"inntekter"}
      lenketekst={(nummer) =>
        tekst(
          "ord.seVedleggForOffentligeRegistre",
          "se vedlegg nr. {{nummer}} for opplysninger fra offentlige registre",
          { nummer },
        )
      }
    >
      <ForHverRolle typer={rollerMedInntekter[type]}>
        <InntekterForRolle />
      </ForHverRolle>
    </Seksjon>
  );
}
function InntekterForRolle() {
  const { data } = useNotatFelles();
  const rolle = useRolle();
  const { inntekter, begrunnelse } = finnInntekterFor(data.inntekter, rolle);
  if (inntekter == null) return null;
  return (
    <>
      <GjelderPerson rolle={rolle} />
      {isHarInntekter(inntekter) ? (
        <>
          <InntektTable
            data={inntekter.årsinntekter}
            title={tekst(
              "notat.begrunnelse.felles.inntekter.tabeller.skattepliktigeOgPensjonsgivende",
              "Skattepliktige og pensjonsgivende inntekt",
            )}
            subsection={false}
          />
          <InntektPerBarnTable
            data={inntekter.barnetillegg}
            title={tekst(
              "notat.begrunnelse.felles.inntekter.tabeller.barnetillegg",
              "Barnetillegg",
            )}
          />
          <InntektTable
            data={inntekter.utvidetBarnetrygd}
            title={tekst(
              "notat.begrunnelse.felles.inntekter.tabeller.utvidetBarnetrygd",
              "Utvidet barnetrygd",
            )}
            inkluderBeskrivelse={false}
          />
          <InntektTable
            data={inntekter.småbarnstillegg}
            title={tekst(
              "notat.begrunnelse.felles.inntekter.tabeller.småbarnstillegg",
              "Småbarnstillegg",
            )}
            inkluderBeskrivelse={false}
          />
          <InntektPerBarnTable
            data={inntekter.kontantstøtte}
            title={tekst(
              "notat.begrunnelse.felles.inntekter.tabeller.kontantstøtte",
              "Kontantstøtte",
            )}
          />
          <BeregnetInntektTable
            data={inntekter.beregnetInntekter}
            rolle={rolle}
          />
        </>
      ) : (
        <p>
          {tekst(
            "notat.begrunnelse.felles.inntekter.ingenInntekter",
            "Ingen inntekter",
          )}
        </p>
      )}
      <NotatBegrunnelse data={begrunnelse} />
    </>
  );
}
type InntektTableProps = {
  data: NotatInntektDto[];
  title?: string;
  subtitle?: string;
  inkluderBeskrivelse?: boolean;
  bareMedIBeregning?: boolean;
  subsection?: boolean;
};
function InntektTable({
  data,
  title,
  subtitle,
  bareMedIBeregning = true,
  inkluderBeskrivelse = true,
  subsection = true,
}: InntektTableProps) {
  const inntekter = data.filter((d) => !bareMedIBeregning || d.medIBeregning);
  if (inntekter.length == 0) return null;
  return (
    <div className={subsection ? "subsection" : ""}>
      <InntektTableTitle title={title} subtitle={subtitle} />
      <DokumentTabell
        kolonner={
          [
            {
              tittel: tekst(
                "felles.tabell.felles.fraTilOgMed",
                "Fra og med - Til og med",
              ),
              bredde: "170px",
            },
            inkluderBeskrivelse && {
              tittel: tekst("ord.beskrivelse", "Beskrivelse"),
              bredde: "230px",
            },
            {
              tittel: tekst("felles.tabell.felles.kilde", "Kilde"),
              bredde: inkluderBeskrivelse ? "80px" : "230px",
            },
            { tittel: tekst("ord.beløp", "Beløp") },
          ].filter((d) => typeof d != "boolean") as Kolonne[]
        }
      >
        <ForHverPeriode
          perioder={sorterEtterPeriode(inntekter, (d) => d.periode?.fom)}
          periode={(d) => d.periode ?? d.opprinneligPeriode}
          detaljer={(d) =>
            d.inntektsposter.length > 0 && (
              <Inntektsposter
                data={d}
                periode={d.periode ?? d.opprinneligPeriode}
              />
            )
          }
        >
          {(d) => (
            <>
              {inkluderBeskrivelse && (
                <Tabellcelle>
                  {`${d.visningsnavn}${d.historisk ? tekst("notat.begrunnelse.felles.inntekter.historisk", " (historisk)") : ""}`}
                </Tabellcelle>
              )}
              <Tabellcelle>
                <KildeIcon kilde={d.kilde} />
              </Tabellcelle>
              <Tabellcelle>{formatterBeløp(d.beløp)}</Tabellcelle>
            </>
          )}
        </ForHverPeriode>
      </DokumentTabell>
    </div>
  );
}
function InntektPerBarnTable({
  data,
  title,
  subtitle,
  bareMedIBeregning = true,
}: InntektTableProps) {
  const inntekter = data.filter((d) => !bareMedIBeregning || d.medIBeregning);
  const { type } = useNotatFelles();
  const erBidrag = type === NotatMalType.BIDRAG;
  if (inntekter.length == 0) return null;
  return (
    <Avstand over="stor">
      <InntektTableTitle title={title} subtitle={subtitle} />
      <ForHvertBarn
        liste={grupperPerBarn(data, (d) => d.gjelderBarn!)}
        barn={(gruppe) => gruppe.barn}
      >
        {({ rader }, gjelderBarn, { erSiste }) => {
          const erBarnetillegg =
            rader[0].type == Inntektsrapportering.BARNETILLEGG;
          return (
            <div
              className="table_container"
              style={{
                marginBottom: erSiste ? "0px" : "16px",
              }}
            >
              <GjelderPerson
                rolle={gjelderBarn}
                visFødselsdato
                visSak={false}
              />
              <DokumentTabell
                bredde="580px"
                kolonner={getInntektTableHeaders(
                  erBarnetillegg,
                  erBidrag,
                  true,
                )}
              >
                <ForHverPeriode
                  perioder={rader.filter(
                    (d) => !bareMedIBeregning || d.medIBeregning,
                  )}
                  periode={(d) => d.periode ?? d.opprinneligPeriode}
                  visPeriode={erBarnetillegg ? "linje" : "kolonne"}
                >
                  {(d) => (
                    <>
                      <Tabellcelle>
                        <KildeIcon kilde={d.kilde} />
                      </Tabellcelle>
                      {erBarnetillegg ? (
                        <>
                          <Tabellcelle>
                            {d.inntektsposter[0]?.visningsnavn ?? ""}
                          </Tabellcelle>
                          <Tabellcelle>
                            {Number(d.beløpMånedDagsats)}
                          </Tabellcelle>
                          <Tabellcelle>{d.beløpstypeVisningsnavn}</Tabellcelle>
                          {erBidrag && (
                            <Tabellcelle>
                              {d.skattefaktor == null
                                ? tekst("ord.ikkeRelevant", "Ikke relevant")
                                : formatterProsent(d.skattefaktor)}
                            </Tabellcelle>
                          )}
                          <Tabellcelle>{formatterBeløp(d.beløp)}</Tabellcelle>
                        </>
                      ) : (
                        <Tabellcelle>{formatterBeløp(d.beløp)}</Tabellcelle>
                      )}
                    </>
                  )}
                </ForHverPeriode>
              </DokumentTabell>
            </div>
          );
        }}
      </ForHvertBarn>
    </Avstand>
  );
}
type BeregnetInntektTableProps = {
  data: NotatBeregnetInntektDto[];
  rolle: DokumentmalPersonDto;
};
function BeregnetInntektTable({ data, rolle }: BeregnetInntektTableProps) {
  const { type, harFlereEnnEttSøknadsbarn } = useNotatFelles();
  const inntektTableRules =
    inntekterTablesViewRules[type][rolle.rolle as BehandlingRolletype];
  const columnNames =
    beregnetInntekterColumnNames[type][rolle.rolle as BehandlingRolletype];
  const columnWidth =
    beregnetInntekterColumnWidth[type][rolle.rolle as BehandlingRolletype];
  function renderTable(
    inntekter: DelberegningSumInntekt[],
    gjelderBarn?: DokumentmalPersonDto,
  ) {
    return (
      <>
        {harFlereEnnEttSøknadsbarn && gjelderBarn && (
          <GjelderPerson rolle={gjelderBarn} visFødselsdato visSak={false} />
        )}
        <DokumentTabell
          bredde="580px"
          kolonner={
            [
              {
                tittel: columnNames.SKATTEPLIKTIG,
                bredde: columnWidth[columnNames.SKATTEPLIKTIG as string],
              },
              hasValue(inntektTableRules, InntektTableType.BARNETILLEGG) && {
                tittel: columnNames.BARNETILLEGG,
                bredde: columnWidth[columnNames.BARNETILLEGG as string],
              },
              hasValue(
                inntektTableRules,
                InntektTableType.UTVIDET_BARNETRYGD,
              ) && {
                tittel: columnNames.UTVIDET_BARNETRYGD,
                bredde: columnWidth[columnNames.UTVIDET_BARNETRYGD as string],
              },
              hasValue(inntektTableRules, InntektTableType.SMÅBARNSTILLEGG) && {
                tittel: columnNames.SMÅBARNSTILLEGG,
                bredde: columnWidth[columnNames.SMÅBARNSTILLEGG as string],
              },
              hasValue(inntektTableRules, InntektTableType.KONTANTSTØTTE) && {
                tittel: columnNames.KONTANTSTØTTE,
                bredde: columnWidth[columnNames.KONTANTSTØTTE as string],
              },
              {
                tittel: columnNames.TOTAL_INNTEKTER,
                bredde: columnWidth[columnNames.TOTAL_INNTEKTER as string],
              },
            ].filter((d) => typeof d != "boolean") as Kolonne[]
          }
        >
          {inntekter.map((d, index) => {
            const periode = formatPeriode(
              d.periode!.fom,
              deductDays(d.periode!.til, 1),
            );
            return (
              <Fragment key={index}>
                <Tabellrad index={1} periode>
                  <Tabellcelle fullSpan>{periode}</Tabellcelle>
                </Tabellrad>
                <Tabellrad index={index} harPeriode>
                  <Tabellcelle>
                    {formatterBeløp(d.skattepliktigInntekt ?? 0)}
                  </Tabellcelle>
                  {hasValue(
                    inntektTableRules,
                    InntektTableType.BARNETILLEGG,
                  ) && (
                    <Tabellcelle>
                      {formatterBeløp(d.barnetillegg ?? 0)}
                    </Tabellcelle>
                  )}
                  {hasValue(
                    inntektTableRules,
                    InntektTableType.UTVIDET_BARNETRYGD,
                  ) && (
                    <Tabellcelle>
                      {formatterBeløp(d.utvidetBarnetrygd ?? 0)}
                    </Tabellcelle>
                  )}
                  {hasValue(
                    inntektTableRules,
                    InntektTableType.SMÅBARNSTILLEGG,
                  ) && (
                    <Tabellcelle>
                      {formatterBeløp(d.småbarnstillegg ?? 0)}
                    </Tabellcelle>
                  )}
                  {hasValue(
                    inntektTableRules,
                    InntektTableType.KONTANTSTØTTE,
                  ) && (
                    <Tabellcelle>
                      {formatterBeløp(d.kontantstøtte ?? 0)}
                    </Tabellcelle>
                  )}
                  <Tabellcelle>
                    {formatterBeløp(d.totalinntekt ?? 0)}
                  </Tabellcelle>
                </Tabellrad>
              </Fragment>
            );
          })}
        </DokumentTabell>
      </>
    );
  }
  function renderForAllChildren() {
    return (
      <ForHvertBarn
        liste={grupperPerBarn(data, (d) => d.gjelderBarn!)}
        barn={(gruppe) => gruppe.barn}
      >
        {({ rader }, gjelderBarn, { erFørste }) => (
          <div
            className="table_container"
            style={{ marginTop: erFørste ? "0px" : "16px" }}
          >
            {renderTable(rader[0].summertInntektListe, gjelderBarn)}
          </div>
        )}
      </ForHvertBarn>
    );
  }
  const harInntekter = data.every((d) => d.summertInntektListe.length > 0);
  if (!harInntekter) return;
  return (
    <>
      <InntektTableTitle
        title={tekst(
          "notat.begrunnelse.felles.inntekter.tabeller.beregnetTotalt",
          "Beregnet totalt",
        )}
        witMarginTop
      />
      {rolle.rolle === Rolletype.BA
        ? renderTable(
            data.find((d) => d.gjelderBarn.ident == rolle.ident)
              ?.summertInntektListe ?? [],
          )
        : renderForAllChildren()}
    </>
  );
}
