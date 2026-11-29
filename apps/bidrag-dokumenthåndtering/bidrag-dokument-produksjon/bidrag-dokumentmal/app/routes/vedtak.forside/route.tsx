import { useActionData, ActionFunctionArgs } from "react-router";
import HeaderFooter from "~/components/notat_felles/HeaderFooter";
import { parseRequestAction, VedtakRequest } from "~/routes/common";
import BrevAdresseKontaktinfo from "~/components/notat_felles/components/BrevAdresseKontaktinfo";
import { VedtakProvider } from "~/components/vedtak_felles/VedtakContext";
import { RenderMode } from "~/components/notat_felles/NotatContext";
import Soknaddetaljer from "~/components/notat_felles/components/Soknaddetaljer";
import { VedtakEndeligTable } from "~/routes/notat/begrunnelse/bidrag/VedtakEndeligTable";
import { VedtakSignatur } from "~/components/vedtak_felles/VedtakSignatur";
import { tekst } from "~/utils/tekst";
import { Avstand } from "~/components/layout/Avstand";
import { avstand } from "~/components/layout/mellomrom";
export async function action(args: ActionFunctionArgs) {
  return await parseRequestAction(args);
}
export function meta() {
  return [
    { title: tekst("vedtak.forside.tittel", "Bidrag, saksbehandlingsnotat") },
    {
      name: "description",
      content: tekst("vedtak.forside.tittel", "Bidrag, saksbehandlingsnotat"),
    },
    { property: "author", content: "bidrag-dokument-produksjon" },
    {
      property: "subject",
      content: tekst("vedtak.forside.tittel", "Bidrag, saksbehandlingsnotat"),
    },
  ];
}
export default function ForsideOrkestrertBidragsvedtak() {
  const response = useActionData<VedtakRequest>();
  if (response === undefined) {
    return <div>Oops</div>;
  }
  const data = response.data;
  return (
    <div id="bidrag_notat">
      <VedtakProvider data={data}>
        <HeaderFooter
          saksnummer={response.data.saksnummer!}
          renderMode={response.renderForPdf ? RenderMode.PDF : RenderMode.HTML}
        />
        <div className={"container page"}>
          <BrevAdresseKontaktinfo />
          <Soknaddetaljer gjelderFlereSaker={false} />
          <Avstand under="stor">
            <h4>
              {tekst(
                "vedtak.forside.informasjonOmKlage.tittel",
                "Informasjon om klage",
              )}
            </h4>
            <p>
              {tekst(
                "vedtak.forside.informasjonOmKlage.endringer",
                "Behandlingen av klagen har ført til endringer utover klagevedtaket. Endringene skyldes automatiske justeringer, enten indeksregulering eller aldersjustering av bidraget. Eventuelt begge deler.",
              )}
              <p>
                {tekst(
                  "vedtak.forside.informasjonOmKlage.oversikt",
                  "Nedenfor har vi laget en oversikt over nye perioder og bidragsbeløp. Du finner relevante vedtak vedlagt",
                )}
              </p>
            </p>
          </Avstand>
          <VedtakEndeligTable data={data.vedtakDetaljer?.resultat} />
          <Avstand polstringOver="stor">
            <h4>
              {tekst(
                "vedtak.forside.endringerEtterVedtaket.tittel",
                "Endringer etter vedtaket",
              )}
            </h4>
            <p>
              {tekst(
                "vedtak.forside.endringerEtterVedtaket.tekst",
                "Hvis det har skjedd faktiske endringer etter at det påklagede vedtaket ble fattet, for eksempel i inntekt, bosted eller andre forhold som kan ha betydning for bidraget, må du sende en ny søknad om endring av barnebidraget.",
              )}
            </p>
            <h4 style={avstand({ polstringOver: "liten" })}>
              {tekst("vedtak.forside.spørsmål.tittel", "Har du spørsmål?")}
            </h4>
            <p>
              {tekst(
                "vedtak.forside.spørsmål.tekst",
                "Du kan finne nyttig generell informasjon på nav.no/barnebidrag.",
              )}
            </p>
          </Avstand>
          <VedtakSignatur
            saksbehandler={data.saksbehandler!}
            enhet={data.kontaktInfo!}
          />
        </div>
      </VedtakProvider>
    </div>
  );
}
