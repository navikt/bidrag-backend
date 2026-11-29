import { readFileSync } from "node:fs";
import { join } from "node:path";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import {
  NotatProvider,
  RenderMode,
} from "~/components/notat_felles/NotatContext";
import VedleggInntekter from "~/routes/notat/opplysninger/felles/VedleggInntekter";
import { Kilde, NotatInntektDto, Rolletype, VedtakNotatDto } from "~/types/Api";

function lesBidragsnotat(): VedtakNotatDto {
  return JSON.parse(
    readFileSync(
      join(__dirname, "../../../../../../data/notat/bidrag.json"),
      "utf8",
    ),
  );
}

describe("VedleggInntekter barnetillegg per barn", () => {
  it("skal bare vise barnets egne barnetillegg i tabellen for barnet", () => {
    const data = lesBidragsnotat();
    const bmInntekter = data.inntekter.inntekterPerRolle.find(
      (r) => r.gjelder.rolle === Rolletype.BM,
    )!;
    const mal = bmInntekter.barnetillegg[0];
    const barnetillegg = (
      ident: string,
      navn: string,
      fødselsdato: string,
      beløp: number,
    ): NotatInntektDto => ({
      ...mal,
      kilde: Kilde.OFFENTLIG,
      beløp,
      gjelderBarn: { ...mal.gjelderBarn!, ident, navn, fødselsdato },
    });
    data.inntekter.offentligeInntekterPerRolle.find(
      (r) => r.gjelder.rolle === Rolletype.BM,
    )!.barnetillegg = [
      barnetillegg("yngst", "Yngste Barn", "2020-01-01", 701),
      barnetillegg("eldst", "Eldste Barn", "2010-01-01", 902),
    ];

    const html = renderToStaticMarkup(
      <NotatProvider
        data={data}
        renderMode={RenderMode.PDF}
        vedlegg={["inntekter"]}
      >
        <VedleggInntekter />
      </NotatProvider>,
    );

    const eldste = html.indexOf("Eldste Barn");
    const yngste = html.indexOf("Yngste Barn");
    expect(eldste).toBeGreaterThan(-1);
    expect(eldste).toBeLessThan(yngste);
    const tabellEldste = html.slice(eldste, yngste);
    const tabellYngste = html.slice(yngste);
    expect(tabellEldste).toContain(">902<");
    expect(tabellEldste).not.toContain(">701<");
    expect(tabellYngste).toContain(">701<");
    expect(tabellYngste).not.toContain(">902<");
  });

  it("skal vise kilde og beløpstype i samme kolonner som overskriftene", () => {
    const data = lesBidragsnotat();
    const mal = data.inntekter.inntekterPerRolle.find(
      (r) => r.gjelder.rolle === Rolletype.BM,
    )!.barnetillegg[0];
    data.inntekter.offentligeInntekterPerRolle.find(
      (r) => r.gjelder.rolle === Rolletype.BM,
    )!.barnetillegg = [{ ...mal, kilde: Kilde.OFFENTLIG, beløp: 903 }];

    const html = renderToStaticMarkup(
      <NotatProvider
        data={data}
        renderMode={RenderMode.PDF}
        vedlegg={["inntekter"]}
      >
        <VedleggInntekter />
      </NotatProvider>,
    );

    const radSlutt = html.indexOf(">903<");
    const tabell = html.slice(html.lastIndexOf("<table", radSlutt), radSlutt);
    const overskrifter = [...tabell.matchAll(/<th[^>]*>([^<]*)<\/th>/g)].map(
      (m) => m[1],
    );
    expect(overskrifter).toEqual([
      "Kilde",
      "Type",
      "Beløp",
      "Beløpstype",
      "Beløp (12mnd)",
    ]);
    const dataRad = tabell.slice(tabell.lastIndexOf("<tr"));
    const celler = [...dataRad.matchAll(/<td[^>]*>(.*?)<\/td>/g)];
    expect(celler.map((m) => m[1].replace(/<[^>]+>/g, ""))).toEqual([
      "Offentlig",
      mal.inntektsposter[0].visningsnavn,
      "250",
      mal.beløpstypeVisningsnavn,
    ]);
  });
});
