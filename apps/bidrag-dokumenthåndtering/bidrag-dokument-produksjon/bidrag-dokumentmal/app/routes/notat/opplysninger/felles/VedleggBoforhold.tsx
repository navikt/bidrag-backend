import { dateOrNull, DateToDDMMYYYYString } from "~/utils/date-utils";
import {
  Bostatuskode,
  NotatMalType,
  OpplysningerFraFolkeregisteretMedDetaljerBostatuskodeUnit,
  OpplysningerFraFolkeregisteretMedDetaljerSivilstandskodePDLUnit,
  NotatAndreVoksneIHusstandenDetaljerDto,
  OpplysningerFraFolkeregisteretMedDetaljerBostatuskodeNotatAndreVoksneIHusstandenDetaljerDto,
  BoforholdBarn,
} from "~/types/Api";
import DataDescription from "~/components/DataDescription";
import Person from "~/components/Person";
import {
  DokumentTabell,
  Tabellcelle,
} from "~/components/tabell/DokumentTabell";
import { useNotatFelles } from "~/components/notat_felles/NotatContext";
import { tekst } from "~/utils/tekst";
import { avstand } from "~/components/layout/mellomrom";
import { VedleggSeksjon } from "~/components/notat_felles/Seksjon";
import { ForHverPeriode } from "~/components/tabell/ForHverPeriode";
import { ForHvertBarn } from "~/components/notat_felles/ForHver";
import { grupperPerBarn } from "~/utils/notatUtvalg";
export default function VedleggBoforhold() {
  const { erAvslag, type } = useNotatFelles();
  if (erAvslag) return null;
  return (
    <VedleggSeksjon
      vedlegg="boforhold"
      tittel={(nummer) =>
        tekst(
          "notat.opplysninger.felles.boforhold.tittel",
          "Vedlegg nr. {{nummer}}: Boforhold - {{kilde}}",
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
      <BarnFraFolkeregisteret />
      {type === NotatMalType.FORSKUDD ? (
        <SivilstandFraFolkeregisteret />
      ) : (
        <>
          <AndreVoksneFraFolkeregisteret />
          <BidragsmottakersBoforhold />
        </>
      )}
    </VedleggSeksjon>
  );
}
/** Søknadsbarna først og så egne barn i husstanden, eldst først i hver gruppe. */
function BarnFraFolkeregisteret() {
  const { data } = useNotatFelles();
  const barnMedOpplysninger = grupperPerBarn(
    data.boforhold.barn.filter(
      (barn) => barn.opplysningerFraFolkeregisteret.length > 0,
    ),
    (barn) => barn.gjelder,
  ).map((gruppe) => gruppe.rader[0]);
  return (
    <>
      <ForHvertBarn
        liste={barnMedOpplysninger.filter((barn) => barn.medIBehandling)}
        barn={(barn) => barn.gjelder}
      >
        {(barn) => <BarnMedOpplysninger opplysninger={barn} />}
      </ForHvertBarn>
      <ForHvertBarn
        liste={barnMedOpplysninger.filter((barn) => !barn.medIBehandling)}
        barn={(barn) => barn.gjelder}
      >
        {(barn) => <BarnMedOpplysninger opplysninger={barn} />}
      </ForHvertBarn>
    </>
  );
}
function BarnMedOpplysninger({
  opplysninger,
}: {
  opplysninger: BoforholdBarn;
}) {
  const person = opplysninger.gjelder;
  return (
    <div className="table_container" style={avstand({ under: "stor" })}>
      <DataDescription
        style={{ marginBottom: "0px" }}
        label={
          opplysninger.medIBehandling
            ? tekst(
                "notat.opplysninger.felles.boforhold.søknadsbarn",
                "Søknadsbarn",
              )
            : tekst(
                "notat.opplysninger.felles.boforhold.egetBarnIHusstanden",
                "Eget barn i husstanden",
              )
        }
        value={
          <Person
            fødselsdato={person.fødselsdato!}
            navn={person.navn!}
            erBeskyttet={person.erBeskyttet}
          />
        }
      />
      <BoforholdTable data={opplysninger.opplysningerFraFolkeregisteret} />
    </div>
  );
}
function AndreVoksneFraFolkeregisteret() {
  const { data } = useNotatFelles();
  const opplysninger =
    data.boforhold.andreVoksneIHusstanden?.opplysningerFraFolkeregisteret;
  if (!opplysninger) return null;
  return (
    <div>
      <h3>
        {tekst(
          "notat.opplysninger.felles.boforhold.andreVoksneIHusstanden",
          "Andre voksne i husstanden",
        )}
      </h3>
      <div className="table_container">
        <BoforholdTable data={opplysninger} />
      </div>
    </div>
  );
}
function BidragsmottakersBoforhold() {
  const { data } = useNotatFelles();
  const boforhold = data.boforhold.boforholdBMSøknadsbarn;
  if (!boforhold?.length) return null;
  return (
    <div>
      <h3>
        {tekst(
          "notat.opplysninger.felles.boforhold.boforholdBidragsmottaker",
          "Boforhold bidragsmottaker",
        )}
      </h3>
      <ForHvertBarn
        liste={grupperPerBarn(boforhold, (barn) => barn.gjelderBarn)}
        barn={(gruppe) => gruppe.barn}
      >
        {({ rader }, gjelderBarn) => (
          <div className="table_container" style={avstand({ under: "stor" })}>
            <DataDescription
              style={{ marginBottom: "0px" }}
              label={tekst(
                "notat.opplysninger.felles.boforhold.søknadsbarn",
                "Søknadsbarn",
              )}
              value={
                <Person
                  fødselsdato={gjelderBarn.fødselsdato!}
                  navn={gjelderBarn.navn!}
                  erBeskyttet={gjelderBarn.erBeskyttet}
                />
              }
            />
            <BoforholdTable data={rader[0].perioder} />
          </div>
        )}
      </ForHvertBarn>
    </div>
  );
}
function SivilstandFraFolkeregisteret() {
  const { data } = useNotatFelles();
  return (
    <div>
      <h3>
        {tekst("notat.opplysninger.felles.boforhold.sivilstand", "Sivilstand")}
      </h3>
      <div className="table_container">
        <BoforholdTable
          data={data.boforhold.sivilstand.opplysningerFraFolkeregisteret}
        />
      </div>
    </div>
  );
}
type OpplysningFraFolkeregisteret =
  | OpplysningerFraFolkeregisteretMedDetaljerBostatuskodeUnit
  | OpplysningerFraFolkeregisteretMedDetaljerBostatuskodeNotatAndreVoksneIHusstandenDetaljerDto
  | OpplysningerFraFolkeregisteretMedDetaljerSivilstandskodePDLUnit;

function borMedAndreVoksne(
  opplysning: OpplysningFraFolkeregisteret,
): opplysning is OpplysningerFraFolkeregisteretMedDetaljerBostatuskodeNotatAndreVoksneIHusstandenDetaljerDto {
  return (
    isAndreVoksneIHusstanden(opplysning) &&
    opplysning.status === Bostatuskode.BOR_MED_ANDRE_VOKSNE
  );
}

export function BoforholdTable({
  data,
}: {
  data: OpplysningFraFolkeregisteret[];
}) {
  if (data.length === 0) return null;
  const periodeoverskrift =
    data[0].periode !== undefined
      ? tekst("felles.tabell.felles.fraDato", "Fra dato")
      : tekst("ord.periode", "Periode");
  return (
    <DokumentTabell
      bredde="400px"
      kolonner={[
        {
          tittel: periodeoverskrift,
          bredde: "140px",
        },
        { tittel: tekst("felles.tabell.felles.status", "Status") },
      ]}
    >
      <ForHverPeriode
        perioder={data}
        periode={(opplysning) => opplysning.periode}
        detaljer={(opplysning) =>
          borMedAndreVoksne(opplysning) && (
            <AndreVoksneiHusstandenDetaljer
              andreVoksneIHusstandenDetaljer={opplysning.detaljer!}
            />
          )
        }
      >
        {(opplysning) => (
          <Tabellcelle>
            {borMedAndreVoksne(opplysning)
              ? `${opplysning.statusVisningsnavn} (${opplysning.detaljer?.totalAntallHusstandsmedlemmer})`
              : opplysning.statusVisningsnavn}
          </Tabellcelle>
        )}
      </ForHverPeriode>
    </DokumentTabell>
  );
}
function AndreVoksneiHusstandenDetaljer({
  andreVoksneIHusstandenDetaljer,
}: {
  andreVoksneIHusstandenDetaljer: NotatAndreVoksneIHusstandenDetaljerDto;
}) {
  return (
    <>
      <h4 style={{ width: "200px" }}>
        {tekst(
          "notat.opplysninger.felles.boforhold.hvemBorPåAdresse",
          "Hvem bor på adresse?",
        )}
      </h4>
      <ul
        style={{
          listStyleType: "decimal",
          width: "300px",
          marginTop: "-2px",
          marginLeft: "-10px",
        }}
      >
        {andreVoksneIHusstandenDetaljer.husstandsmedlemmer.map(
          (husstandsmedlem, index) => {
            return (
              <li key={husstandsmedlem.navn + "-" + index}>
                {husstandsmedlem.erBeskyttet
                  ? husstandsmedlem.navn
                  : DateToDDMMYYYYString(
                      dateOrNull(husstandsmedlem.fødselsdato)!,
                    )}
                {husstandsmedlem.harRelasjonTilBp &&
                  tekst(
                    "notat.opplysninger.felles.boforhold.relasjonTilBidragspliktig",
                    " (Relasjon til Bidragspliktig)",
                  )}
              </li>
            );
          },
        )}
      </ul>
    </>
  );
}
function isAndreVoksneIHusstanden(
  data: OpplysningFraFolkeregisteret,
): data is OpplysningerFraFolkeregisteretMedDetaljerBostatuskodeNotatAndreVoksneIHusstandenDetaljerDto {
  return (
    data.status === Bostatuskode.BOR_IKKE_MED_ANDRE_VOKSNE ||
    data.status === Bostatuskode.BOR_MED_ANDRE_VOKSNE
  );
}
