import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import {
  Beregningstabell,
  MathDivision,
  MathMultiplication,
  MathValue,
} from "~/components/tabell/Beregningstabell";

describe("Beregningstabell", () => {
  it("viser tittel, kolonne for regnestykket og høyrejustert resultat", () => {
    const html = renderToStaticMarkup(
      <Beregningstabell
        tittel="Beregning"
        rader={[
          {
            label: "Inntekt",
            calculation: "100 ÷ 2",
            result: "50",
          },
        ]}
        sum={{ label: "Resultat", result: "50" }}
        høyrejusterResultat
        resultatbredde="100px"
      />,
    );

    expect(html).toContain("<div><h4>Beregning</h4><table");
    expect(html).toContain("Beregning</th>");
    expect(html).toContain('colSpan="2"');
    expect(html).toContain("text-align:right");
    expect(html).toContain('style="width:100px"');
  });

  it("skjuler kolonnen for regnestykket når ingen rader har regnestykke", () => {
    const html = renderToStaticMarkup(
      <Beregningstabell
        rader={[{ label: "Skatt", labelBold: true, result: "10" }]}
      />,
    );

    expect(html).not.toContain("Beregning</th>");
    expect(html).toContain("font-weight:bold");
    expect(html).not.toContain("<td colSpan=");
  });
});

describe("Beregningstabell uten samleboks", () => {
  it("skal ikke pakke tittel og tabell inn i en div når holdSamlet er av", () => {
    const html = renderToStaticMarkup(
      <Beregningstabell
        tittel="Beregning"
        holdSamlet={false}
        liten
        rader={[{ label: "Skatt", result: "10" }]}
      />,
    );

    expect(html.startsWith("<h4>Beregning</h4><table")).toBe(true);
    expect(html).toContain('class="tabellcelle-liten tabellcelle-kant"');
  });
});

describe("calculation expressions", () => {
  it("renders values, division, and multiplication with signs", () => {
    const html = renderToStaticMarkup(
      <>
        <MathValue negativeValue value="100" />
        <MathDivision top="120" bottom={12} />
        <MathMultiplication negativeValue left="3" right="10" />
      </>,
    );

    expect(html).toContain("<span>-</span><span>100</span>");
    expect(html).toContain("<span>120</span><span> ÷</span> <span>12</span>");
    expect(html).toContain("<span>-</span><span>3</span><span> ×</span> ");
  });
});
