import { readFileSync } from "node:fs";
import { join } from "node:path";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import {
  NotatProvider,
  RenderMode,
} from "~/components/notat_felles/NotatContext";
import VedleggBoforhold, {
  BoforholdTable,
} from "~/routes/notat/opplysninger/felles/VedleggBoforhold";
import { Bostatuskode, SivilstandskodePDL, VedtakNotatDto } from "~/types/Api";

describe("BoforholdTable", () => {
  it("viser ikke tabellen når det ikke finnes opplysninger", () => {
    expect(renderToStaticMarkup(<BoforholdTable data={[]} />)).toBe("");
  });

  describe("VedleggBoforhold", () => {
    it("viser barn, andre voksne og bidragsmottakers boforhold i dokumentrekkefølge", () => {
      const data: VedtakNotatDto = JSON.parse(
        readFileSync(
          join(__dirname, "../../../../../../data/notat/bidrag.json"),
          "utf8",
        ),
      );
      const barn = data.boforhold.barn[0];
      const periode = { fom: "2020-01", til: null };
      barn.opplysningerFraFolkeregisteret = [
        {
          periode,
          status: Bostatuskode.MED_FORELDER,
          statusVisningsnavn: "Barnets status",
        },
      ];
      data.boforhold.andreVoksneIHusstanden = {
        opplysningerBruktTilBeregning: [],
        opplysningerFraFolkeregisteret: [
          {
            periode,
            status: Bostatuskode.BOR_IKKE_MED_ANDRE_VOKSNE,
            statusVisningsnavn: "Voksenstatus",
          },
        ],
      };
      data.boforhold.boforholdBMSøknadsbarn = [
        {
          gjelderBarn: barn.gjelder,
          perioder: [
            {
              periode,
              status: Bostatuskode.MED_FORELDER,
              statusVisningsnavn: "Mottakerstatus",
            },
          ],
        },
      ];

      const html = renderToStaticMarkup(
        <NotatProvider
          data={data}
          renderMode={RenderMode.PDF}
          vedlegg={["boforhold"]}
        >
          <VedleggBoforhold />
        </NotatProvider>,
      );

      expect(html).toContain("Barnets status");
      expect(html).toContain("Voksenstatus");
      expect(html).toContain("Mottakerstatus");
      expect(html.indexOf("Barnets status")).toBeLessThan(
        html.indexOf("Voksenstatus"),
      );
      expect(html.indexOf("Voksenstatus")).toBeLessThan(
        html.indexOf("Mottakerstatus"),
      );
    });
  });

  it("viser perioder, status og detaljer om andre voksne i riktig rekkefølge", () => {
    const html = renderToStaticMarkup(
      <BoforholdTable
        data={[
          {
            periode: { fom: "2020-01", til: "2020-03" },
            status: Bostatuskode.BOR_IKKE_MED_ANDRE_VOKSNE,
            statusVisningsnavn: "Bor alene",
          },
          {
            periode: { fom: "2020-03", til: null },
            status: Bostatuskode.BOR_MED_ANDRE_VOKSNE,
            statusVisningsnavn: "Bor med andre voksne",
            detaljer: {
              totalAntallHusstandsmedlemmer: 2,
              husstandsmedlemmer: [
                {
                  navn: "Beskyttet",
                  fødselsdato: "1980-01-02",
                  erBeskyttet: true,
                  harRelasjonTilBp: false,
                },
                {
                  navn: "Ubeskyttet",
                  fødselsdato: "1990-04-03",
                  erBeskyttet: false,
                  harRelasjonTilBp: false,
                },
              ],
            },
          },
        ]}
      />,
    );

    expect(html).toContain("Bor med andre voksne (2)");
    expect(html.indexOf("Bor alene")).toBeLessThan(
      html.indexOf("Bor med andre voksne"),
    );
    expect(html).toContain("Beskyttet");
    expect(html).toContain("03.04.1990");
    expect(html).not.toContain("Ubeskyttet");
    expect(html).toContain('colSpan="2"');
  });

  it("viser sivilstand uten detaljrad", () => {
    const html = renderToStaticMarkup(
      <BoforholdTable
        data={[
          {
            periode: { fom: "2021-01", til: null },
            status: SivilstandskodePDL.GIFT,
            statusVisningsnavn: "Gift",
          },
        ]}
      />,
    );

    expect(html).toContain("Gift");
    expect(html).not.toContain("table_row_details");
  });

  it("skal vise søknadsbarna før egne barn, eldst først i hver gruppe", () => {
    const data: VedtakNotatDto = JSON.parse(
      readFileSync(
        join(__dirname, "../../../../../../data/notat/bidrag.json"),
        "utf8",
      ),
    );
    const mal = data.boforhold.barn[0];
    const barn = (
      navn: string,
      fødselsdato: string,
      medIBehandling: boolean,
    ) => ({
      ...mal,
      medIBehandling,
      gjelder: { ...mal.gjelder, ident: navn, navn, fødselsdato },
      opplysningerFraFolkeregisteret: [
        {
          periode: { fom: "2020-01", til: null },
          status: Bostatuskode.MED_FORELDER,
          statusVisningsnavn: "Bor med forelder",
        },
      ],
    });
    data.boforhold.barn = [
      barn("EgetYngst", "2021-01-01", false),
      barn("SøknadYngst", "2019-01-01", true),
      barn("EgetEldst", "2012-01-01", false),
      barn("SøknadEldst", "2015-01-01", true),
    ];

    const html = renderToStaticMarkup(
      <NotatProvider
        data={data}
        renderMode={RenderMode.PDF}
        vedlegg={["boforhold"]}
      >
        <VedleggBoforhold />
      </NotatProvider>,
    );

    const plasser = [
      "SøknadEldst",
      "SøknadYngst",
      "EgetEldst",
      "EgetYngst",
    ].map((navn) => html.indexOf(`${navn} /`));
    expect(plasser.every((plass) => plass > -1)).toBe(true);
    expect([...plasser].sort((a, b) => a - b)).toEqual(plasser);
  });
});
