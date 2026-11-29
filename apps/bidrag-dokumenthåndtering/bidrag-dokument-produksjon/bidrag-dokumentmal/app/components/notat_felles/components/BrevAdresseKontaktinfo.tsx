import NavLogo from "~/components/NavLogo";
import { useVedtakFelles } from "~/components/vedtak_felles/VedtakContext";
import { Adresse, EnhetKontaktInfo } from "~/types/Api";
import { tekst } from "~/utils/tekst";
import { Rad, Stabel } from "~/components/layout/Rad";
export default function BrevAdresseKontaktinfo() {
  const { data } = useVedtakFelles();
  const mottaker = data.mottaker;
  return (
    <div className={"mottakeradresse"}>
      <div>
        <NavLogo />
        <Rad justering="mellomrom">
          <div>
            <span>{mottaker?.navn}</span>
            {renderAdresse(mottaker?.adresse)}
          </div>
          {renderKontaktinfo(data?.kontaktInfo)}
        </Rad>
      </div>
    </div>
  );
}
function renderKontaktinfo(kontaktInfo?: EnhetKontaktInfo) {
  if (!kontaktInfo) return null;
  return (
    <Stabel>
      {kontaktInfo?.navn && <span>{kontaktInfo?.navn}</span>}
      {renderAdresse(kontaktInfo.postadresse)}
    </Stabel>
  );
}
function renderAdresse(adresse?: Adresse) {
  if (!adresse) return null;
  const adresseFull =
    adresse.adresselinje1 +
    adresse.adresselinje2 +
    adresse.adresselinje3 +
    adresse.adresselinje4;
  const adresseInneholdPoststed =
    adresseFull && adresse?.poststed && adresseFull.includes(adresse?.poststed);
  return (
    <Stabel>
      <span>
        {adresse?.bruksenhetsnummer
          ? tekst(
              "vedtak.forside.adresse.bolignummer",
              "Bolignummer {{verdi}}",
              { verdi: adresse.bruksenhetsnummer },
            )
          : ""}
      </span>
      {adresse?.adresselinje1 && <span>{adresse?.adresselinje1}</span>}
      {adresse?.adresselinje2 && <span>{adresse?.adresselinje2}</span>}
      {adresse?.adresselinje3 && <span>{adresse?.adresselinje3}</span>}
      {adresse?.adresselinje4 && <span>{adresse?.adresselinje4}</span>}
      {adresse?.postnummer && !adresseInneholdPoststed && (
        <span>{adresse?.postnummer + " " + adresse?.poststed}</span>
      )}
    </Stabel>
  );
}
