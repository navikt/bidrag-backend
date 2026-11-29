import { dateToDDMMYYYY } from "~/utils/date-utils";
import {
  Arbeidsforhold,
  Inntektsrapportering,
  Kilde,
  NotatInntektDto,
  NotatMalType,
  DokumentmalPersonDto,
} from "~/types/Api";
import { formatterBeløp, sammenlignRoller } from "~/utils/visningsnavn";
import {
  DokumentTabell,
  type Kolonne,
  Tabellcelle,
} from "~/components/tabell/DokumentTabell";
import { getInntektTableHeaders } from "~/constants/tableHeaders";
import {
  useNotatFelles,
  useVedleggNummer,
} from "~/components/notat_felles/NotatContext";
import Inntektsposter from "~/routes/notat/felles/Inntektsposter";
import { isHarInntekter } from "~/components/inntektTableHelpers";
import InntektTableTitle from "~/components/inntekt/InntektTableTitle";
import GjelderPerson from "~/components/GjelderPerson";
import { tekst } from "~/utils/tekst";
import { Avstand } from "~/components/layout/Avstand";
import { VedleggSeksjon } from "~/components/notat_felles/Seksjon";
import { ForHvertBarn } from "~/components/notat_felles/ForHver";
import { grupperPerBarn } from "~/utils/notatUtvalg";
import { ForHverPeriode } from "~/components/tabell/ForHverPeriode";
import KildeIcon from "~/components/KildeIcon";
export default function VedleggInntekter() {
  const { erAvslag, bidragsmottaker, bidragspliktig, søknadsbarn, type } =
    useNotatFelles();
  if (erAvslag && type != NotatMalType.BIDRAG) return null;
  return (
    <VedleggSeksjon
      vedlegg="inntekter"
      tittel={(nummer) =>
        tekst(
          "notat.opplysninger.felles.inntekter.tittel",
          "Vedlegg nr. {{nummer}}: Inntekt - {{kilde}}",
          {
            nummer,
            kilde: tekst(
              "felles.fraOffentligeRegistre",
              "Hentet fra offentlige registre",
            ),
          },
        )
      }
    >
      <OpplysningerForRolle
        rolle={bidragsmottaker}
        showRole={type !== NotatMalType.FORSKUDD}
      />
      {type !== NotatMalType.FORSKUDD && bidragspliktig && (
        <Avstand over="stor">
          <OpplysningerForRolle rolle={bidragspliktig} />
        </Avstand>
      )}
      {type !== NotatMalType.FORSKUDD && (
        <ForHvertBarn liste={søknadsbarn} barn={(barn) => barn}>
          {(barn) => (
            <Avstand over="stor">
              <OpplysningerForRolle rolle={barn} />
            </Avstand>
          )}
        </ForHvertBarn>
      )}
    </VedleggSeksjon>
  );
}
function OpplysningerForRolle({
  rolle,
  showRole = true,
}: {
  rolle: DokumentmalPersonDto;
  showRole?: boolean;
}) {
  const vedleggNummer = useVedleggNummer("inntekter");
  const { data } = useNotatFelles();
  const inntekter = data.inntekter.offentligeInntekterPerRolle.find(
    (d) =>
      sammenlignRoller(d.gjelder.rolle, rolle.rolle) &&
      d.gjelder.ident == rolle.ident,
  );
  if (!inntekter) return null;
  return (
    <div>
      {showRole && <GjelderPerson rolle={rolle} />}
      {inntekter.arbeidsforhold && inntekter.arbeidsforhold.length > 0 && (
        <div>
          <h4>
            {tekst(
              "notat.opplysninger.felles.inntekter.tabeller.arbeidsforhold",
              "{{nummer}}.1 Arbeidsforhold",
              { nummer: vedleggNummer },
            )}
          </h4>
          <ArbeidsforholdTable data={inntekter.arbeidsforhold} />
        </div>
      )}
      {!isHarInntekter(inntekter) ? (
        <p>
          {tekst(
            "notat.opplysninger.felles.inntekter.ingenOffentligeInntekter",
            "Ingen offentlige inntekter",
          )}
        </p>
      ) : (
        <>
          <OffentligeInntekter
            data={inntekter.årsinntekter}
            tittel={tekst(
              "notat.opplysninger.felles.inntekter.tabeller.skattepliktigeOgPensjonsgivende",
              "{{nummer}}.2 Skattepliktige og pensjonsgivende inntekter",
              { nummer: vedleggNummer },
            )}
            medInntektsposter
          />
          <OffentligeInntekter
            data={inntekter.barnetillegg}
            tittel={tekst(
              "notat.opplysninger.felles.inntekter.tabeller.barnetillegg",
              "{{nummer}}.3 Barnetillegg",
              { nummer: vedleggNummer },
            )}
            medBarn
          />
          <OffentligeInntekter
            data={inntekter.utvidetBarnetrygd}
            tittel={tekst(
              "notat.opplysninger.felles.inntekter.tabeller.utvidetBarnetrygd",
              "{{nummer}}.4 Utvidet barnetrygd",
              { nummer: vedleggNummer },
            )}
          />
          <OffentligeInntekter
            data={inntekter.småbarnstillegg}
            tittel={tekst(
              "notat.opplysninger.felles.inntekter.tabeller.småbarnstillegg",
              "{{nummer}}.5 Småbarnstillegg",
              { nummer: vedleggNummer },
            )}
          />
          <OffentligeInntekter
            data={inntekter.kontantstøtte}
            tittel={tekst(
              "notat.opplysninger.felles.inntekter.tabeller.kontantstøtte",
              "{{nummer}}.6 Kontantstøtte",
              { nummer: vedleggNummer },
            )}
            medBarn
          />
        </>
      )}
    </div>
  );
}
type OffentligeInntekterProps = {
  tittel: string;
  data: NotatInntektDto[];
  medBarn?: boolean;
  medInntektsposter?: boolean;
  subsection?: boolean;
};
function OffentligeInntekter({
  tittel,
  data,
  medBarn,
  medInntektsposter,
  subsection = true,
}: OffentligeInntekterProps) {
  if (data.length == 0) return null;
  return (
    <div className={subsection ? "subsection" : ""}>
      <InntektTableTitle title={tittel} />
      {medBarn ? (
        <InntektPerBarnTable data={data} />
      ) : (
        <InntektTable data={data} medInntektsposter={medInntektsposter} />
      )}
    </div>
  );
}
type InntektTableProps = {
  data: NotatInntektDto[];
  inkluderBeskrivelse?: boolean;
  medInntektsposter?: boolean;
};
function InntektTable({
  data,
  inkluderBeskrivelse = true,
  medInntektsposter,
}: InntektTableProps) {
  return (
    <div className={"table_container"}>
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
              bredde: "175px",
            },
            { tittel: tekst("ord.beløp", "Beløp") },
          ].filter((d) => typeof d != "boolean") as Kolonne[]
        }
      >
        <ForHverPeriode
          perioder={data}
          periode={(d) => d.opprinneligPeriode}
          detaljer={(d) =>
            medInntektsposter &&
            d.inntektsposter.length > 0 && (
              <Inntektsposter data={d} periode={d.opprinneligPeriode} />
            )
          }
        >
          {(d) => (
            <>
              {inkluderBeskrivelse && (
                <Tabellcelle>
                  {`${d.visningsnavn}${d.historisk ? tekst("notat.opplysninger.felles.inntekter.historisk", " (historisk)") : ""}`}
                </Tabellcelle>
              )}
              <Tabellcelle>{formatterBeløp(d.beløp)}</Tabellcelle>
            </>
          )}
        </ForHverPeriode>
      </DokumentTabell>
    </div>
  );
}
function ArbeidsforholdTable({ data }: { data: Arbeidsforhold[] }) {
  if (data.length === 0) return null;
  return (
    <DokumentTabell
      bredde="450px"
      kolonner={[
        { tittel: tekst("ord.periode", "Periode"), bredde: "100px" },
        {
          tittel: tekst(
            "felles.tabell.arbeidsforhold.arbeidsgiver",
            "Arbeidsgiver",
          ),
          bredde: "140px",
        },
        {
          tittel: tekst("felles.tabell.arbeidsforhold.stilling", "Stilling"),
          bredde: "40px",
        },
        {
          tittel: tekst(
            "felles.tabell.arbeidsforhold.lønnsendring",
            "Lønnsendring",
          ),
          bredde: "80px",
        },
      ]}
    >
      <ForHverPeriode perioder={data} periode={(d) => d.periode}>
        {(d) => (
          <>
            <Tabellcelle>{d.arbeidsgiver}</Tabellcelle>
            <Tabellcelle>
              {d.stillingProsent != undefined ? d.stillingProsent + "%" : "0%"}
            </Tabellcelle>
            <Tabellcelle>{dateToDDMMYYYY(d.lønnsendringDato)}</Tabellcelle>
          </>
        )}
      </ForHverPeriode>
    </DokumentTabell>
  );
}
function InntektPerBarnTable({ data }: InntektTableProps) {
  if (data.length == 0) return null;
  return (
    <div>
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
                kolonner={getInntektTableHeaders(erBarnetillegg, false, true)}
              >
                <ForHverPeriode
                  perioder={rader.filter((d) => d.kilde == Kilde.OFFENTLIG)}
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
                            {formatterBeløp(d.månedsbeløp ?? 0)}
                          </Tabellcelle>
                          <Tabellcelle>{d.beløpstypeVisningsnavn}</Tabellcelle>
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
    </div>
  );
}
