import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import {
  DokumentTabell,
  Tabellcelle,
} from "~/components/tabell/DokumentTabell";
import {
  ForHverPeriode,
  formaterPeriode,
} from "~/components/tabell/ForHverPeriode";

const perioder = [
  { periode: { fom: "2024-01-01", til: "2024-03-01" }, beløp: "100" },
  { periode: { fom: "2024-03-01", tom: null }, beløp: "200" },
];

function render(innhold: React.ReactNode) {
  return renderToStaticMarkup(
    <DokumentTabell kolonner={[{ tittel: "Periode" }, { tittel: "Beløp" }]}>
      {innhold}
    </DokumentTabell>,
  );
}

describe("formaterPeriode", () => {
  it("skal vise fra og til, og bare fra for løpende perioder", () => {
    expect(formaterPeriode({ fom: "2024-01-01", til: "2024-03-01" })).toBe(
      "01.01.2024 - 31.03.2024",
    );
    expect(formaterPeriode({ fom: "2024-01-01", tom: "2024-03-01" })).toBe(
      "01.01.2024 - 31.03.2024",
    );
    expect(formaterPeriode({ fom: "2024-03-01" })).toBe("01.03.2024");
  });

  it("skal vise dagen før når slutten er første dag etter perioden", () => {
    expect(
      formaterPeriode({ fom: "2024-01-01", til: "2024-03-01" }, true),
    ).toBe("01.01.2024 - 29.02.2024");
  });

  it("skal gi tom tekst når perioden mangler", () => {
    expect(formaterPeriode(null)).toBe("");
  });
});

describe("ForHverPeriode", () => {
  it("skal vise perioden i første kolonne og cellene etter, med striper", () => {
    const html = render(
      <ForHverPeriode perioder={perioder} periode={(rad) => rad.periode}>
        {(rad) => <Tabellcelle>{rad.beløp}</Tabellcelle>}
      </ForHverPeriode>,
    );
    const rader = html.split("<tr>").slice(2);
    expect(rader).toHaveLength(2);
    expect(rader[0]).toContain("01.01.2024 - 31.03.2024</td>");
    expect(rader[0]).toContain(">100</td>");
    expect(rader[0]).not.toContain("tabellcelle-stripet");
    expect(rader[1]).toContain(">01.03.2024</td>");
    expect(rader[1]).toContain("tabellcelle-stripet");
  });

  it("skal vise perioden på en egen linje over raden", () => {
    const html = render(
      <ForHverPeriode
        perioder={perioder.slice(0, 1)}
        periode={(rad) => rad.periode}
        visPeriode="linje"
      >
        {(rad) => <Tabellcelle>{rad.beløp}</Tabellcelle>}
      </ForHverPeriode>,
    );
    expect(html).toContain(
      'class="tabellcelle tabellcelle-stripet" colSpan="2"',
    );
    expect(html.indexOf("01.01.2024 - 31.03.2024")).toBeLessThan(
      html.indexOf(">100<"),
    );
  });

  it("skal vise detaljer under raden bare når det finnes detaljer", () => {
    const html = render(
      <ForHverPeriode
        perioder={perioder}
        periode={(rad) => rad.periode}
        detaljer={(rad) => rad.beløp === "200" && <em>Detaljer</em>}
      >
        {(rad) => <Tabellcelle>{rad.beløp}</Tabellcelle>}
      </ForHverPeriode>,
    );
    expect(html.match(/table_row_details/g)).toHaveLength(1);
    expect(html.indexOf(">200<")).toBeLessThan(html.indexOf("Detaljer"));
  });

  it("skal bare vise perioden når cellene utelates", () => {
    const html = render(
      <ForHverPeriode perioder={perioder} periode={(rad) => rad.periode} />,
    );
    expect(html.match(/<td /g)).toHaveLength(2);
  });
});
