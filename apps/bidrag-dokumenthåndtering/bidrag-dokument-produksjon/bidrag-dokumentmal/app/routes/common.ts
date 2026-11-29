import { VedtakNotatDto, DokumentBestilling } from "~/types/Api";
import { ActionFunctionArgs } from "react-router";

export type NotatRequest = {
  renderForPdf: boolean;
  data: VedtakNotatDto;
};

export type VedtakRequest = {
  renderForPdf: boolean;
  data: DokumentBestilling;
};

export async function parseRequestAction({ request }: ActionFunctionArgs) {
  const body = await request.json();
  return {
    data: body,
    renderForPdf:
      request.headers.get("renderforpdf") == "true" ||
      request.headers.get("renderforpdf") == null,
  };
}
