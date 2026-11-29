import { readFileSync } from "node:fs";
import { join } from "node:path";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import {
  NotatDel,
  NotatProvider,
  RenderMode,
  Vedlegg,
} from "~/components/notat_felles/NotatContext";
import {
  Seksjon,
  Underseksjon,
  VedleggSeksjon,
} from "~/components/notat_felles/Seksjon";
import {
  ForHverRolle,
  ForHverSak,
  ForHvertBarn,
  useRolle,
} from "~/components/notat_felles/ForHver";
import { DokumentmalPersonDto, Rolletype, VedtakNotatDto } from "~/types/Api";

const bidragNotat: VedtakNotatDto = JSON.parse(
  readFileSync(join(__dirname, "../../../../data/notat/bidrag.json"), "utf8"),
);

function render(
  innhold: React.ReactNode,
  vedlegg: Vedlegg[] = [],
  del?: NotatDel,
) {
  return renderToStaticMarkup(
    <NotatProvider
      data={bidragNotat}
      renderMode={RenderMode.PDF}
      vedlegg={vedlegg}
      del={del}
    >
      {innhold}
    </NotatProvider>,
  );
}

function VisRolle() {
  const rolle = useRolle();
  return <span>{rolle.rolle}</span>;
}

describe("Seksjon", () => {
  it("skal vise tittel og lenke til vedlegget med riktig nummer", () => {
    const html = render(
      <Seksjon
        tittel={"Inntekter"}
        vedlegg={"inntekter"}
        lenketekst={(nummer) => `se vedlegg nr. ${nummer}`}
      >
        <p>innhold</p>
      </Seksjon>,
      ["boforhold", "inntekter"],
    );
    expect(html).toBe(
      '<div class="elements_inline section-title"><h2>Inntekter</h2>' +
        '<a href="#vedlegg_inntekter">se vedlegg nr. 2</a></div><p>innhold</p>',
    );
  });

  it.each(["begrunnelse", "opplysninger"] as const)(
    "skal vise tittel uten lenke til vedlegget når bare %s rendres",
    (del) => {
      const html = render(
        <Seksjon
          tittel={"Inntekter"}
          vedlegg={"inntekter"}
          lenketekst={(nummer) => `se vedlegg nr. ${nummer}`}
        >
          <p>innhold</p>
        </Seksjon>,
        ["boforhold", "inntekter"],
        del,
      );
      expect(html).toBe(
        '<div class="elements_inline section-title"><h2>Inntekter</h2></div><p>innhold</p>',
      );
    },
  );
});

describe("Seksjon uten vedlegg", () => {
  it("skal vise bare tittelen når seksjonen ikke har vedlegg", () => {
    const html = render(
      <Seksjon
        tittel={"Gebyr"}
        lenketekst={(nummer) => `se vedlegg nr. ${nummer}`}
      >
        <p>innhold</p>
      </Seksjon>,
      ["inntekter"],
    );
    expect(html).toBe(
      '<div class="elements_inline section-title"><h2>Gebyr</h2></div><p>innhold</p>',
    );
  });

  it("skal starte på ny side når nySide er satt", () => {
    const html = render(
      <Seksjon tittel={"Vedtak"} nySide>
        <p>innhold</p>
      </Seksjon>,
    );
    expect(html).toBe(
      '<div class="elements_inline section-title ny-side"><h2>Vedtak</h2></div><p>innhold</p>',
    );
  });
});

describe("VedleggSeksjon", () => {
  const tittel = (nummer: number) => `Vedlegg nr. ${nummer}: Samvær`;

  it("skal starte det første vedlegget på ny side, med anker og nummer i tittelen", () => {
    const html = render(
      <VedleggSeksjon vedlegg={"samvær"} tittel={tittel}>
        <p>innhold</p>
      </VedleggSeksjon>,
      ["samvær", "beregningsdetaljer"],
    );
    expect(html).toBe(
      '<div class="ny-side"><h2 id="vedlegg_samvær">Vedlegg nr. 1: Samvær</h2><p>innhold</p></div>',
    );
  });

  it("skal ikke gi sideskift før vedlegg som ikke er først", () => {
    const html = render(
      <VedleggSeksjon vedlegg={"samvær"} tittel={tittel}>
        <p>innhold</p>
      </VedleggSeksjon>,
      ["boforhold", "samvær"],
    );
    expect(html).toBe(
      '<div><h2 id="vedlegg_samvær">Vedlegg nr. 2: Samvær</h2><p>innhold</p></div>',
    );
  });
});

describe("Underseksjon", () => {
  it("skal ha avstand over som standard", () => {
    expect(render(<Underseksjon tittel={"Tabell"}>x</Underseksjon>)).toBe(
      '<div style="margin-top:16px;margin-bottom:16px"><h4>Tabell</h4>x</div>',
    );
  });

  it("skal ligge tett inntil det over når avstandOver er false", () => {
    expect(
      render(
        <Underseksjon tittel={"Tabell"} avstandOver={false}>
          x
        </Underseksjon>,
      ),
    ).toBe('<div style="margin-bottom:16px"><h4>Tabell</h4>x</div>');
  });
});

describe("ForHverRolle", () => {
  it("skal vise innholdet én gang per rolle i rekkefølgen typene er gitt", () => {
    const html = render(
      <ForHverRolle typer={[Rolletype.BA, Rolletype.BM]}>
        <VisRolle />
      </ForHverRolle>,
    );
    expect(html).toBe(
      '<div style="margin-top:16px"><span>BA</span></div>' +
        '<div style="margin-top:16px"><span>BM</span></div>',
    );
  });

  it("skal ikke vise noe når ingen roller har typen", () => {
    const html = render(
      <ForHverRolle typer={[Rolletype.RM]}>
        <VisRolle />
      </ForHverRolle>,
    );
    expect(html).toBe("");
  });
});

describe("ForHvertBarn", () => {
  const barn = (ident: string, fødselsdato: string) =>
    ({ ident, fødselsdato, rolle: Rolletype.BA }) as DokumentmalPersonDto;
  const liste = [
    { barn: barn("yngst", "2020-01-01") },
    { barn: barn("midt", "2015-01-01") },
    { barn: barn("eldst", "2010-01-01") },
  ];

  it("skal vise innholdet for hvert barn, eldst først, med plassering i lista", () => {
    const html = render(
      <ForHvertBarn liste={liste} barn={(rad) => rad.barn}>
        {(_rad, barn, { erFørste, erSiste }) => (
          <span>{`${barn.ident}${erFørste ? "-første" : ""}${erSiste ? "-siste" : ""}`}</span>
        )}
      </ForHvertBarn>,
    );
    expect(html).toBe(
      "<span>eldst-første</span><span>midt</span><span>yngst-siste</span>",
    );
  });

  it("skal legge barna i en DokumentStabel når mellomrom er satt", () => {
    const html = render(
      <ForHvertBarn liste={liste} barn={(rad) => rad.barn} mellomrom="liten">
        {(_rad, barn) => <span>{barn.ident}</span>}
      </ForHvertBarn>,
    );
    expect(html).toContain('class="dokument-stabel"');
    expect(html.match(/class="dokument-stabel-del"/g)).toHaveLength(3);
  });
});

describe("ForHverSak", () => {
  it("skal vise saksnummeret og innholdet én gang per sak", () => {
    const html = render(
      <ForHverSak
        liste={[
          { sak: "111", navn: "a" },
          { sak: "222", navn: "b" },
          { sak: "111", navn: "c" },
        ]}
        sak={(rad) => rad.sak}
      >
        {(rader) => <p>{rader.map((rad) => rad.navn).join(",")}</p>}
      </ForHverSak>,
    );
    expect(html.match(/Saksnummer: /g)).toHaveLength(2);
    expect(html.indexOf("111")).toBeLessThan(html.indexOf("222"));
    expect(html).toContain("<p>a,c</p>");
    expect(html).toContain("<p>b</p>");
  });
});

describe("useRolle", () => {
  it("skal feile med tydelig melding når den brukes utenfor ForHverRolle", () => {
    expect(() => render(<VisRolle />)).toThrow(
      "useRolle kan bare brukes inne i ForHverRolle",
    );
  });
});
