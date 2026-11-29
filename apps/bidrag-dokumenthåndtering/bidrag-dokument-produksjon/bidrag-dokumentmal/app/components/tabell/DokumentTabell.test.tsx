import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import {
  DokumentTabell,
  Tabellcelle,
  Tabelldetaljer,
  Tabellrad,
} from "~/components/tabell/DokumentTabell";

const kolonner = [{ tittel: "Periode", bredde: "140px" }, { tittel: "Status" }];
const rader = [
  { periode: "2020", status: "Første", detaljer: null },
  { periode: "2021", status: "Andre", detaljer: "Detaljer" },
];

describe("DokumentTabell", () => {
  it("krever at celler og detaljer ligger i en tabell og at celler ligger i en rad", () => {
    expect(() => renderToStaticMarkup(<Tabellrad index={0} />)).toThrow(
      "Tabellrader og celler må brukes i DokumentTabell",
    );
    expect(() => renderToStaticMarkup(<Tabelldetaljer index={0} />)).toThrow(
      "Tabellrader og celler må brukes i DokumentTabell",
    );
    expect(() =>
      renderToStaticMarkup(
        <DokumentTabell kolonner={kolonner}>
          <Tabellcelle>Verdi</Tabellcelle>
        </DokumentTabell>,
      ),
    ).toThrow("Tabellcelle må brukes i Tabellrad");
  });

  it("skal bevare HTML med detaljer på en stripet rad", () => {
    const html = renderToStaticMarkup(
      <DokumentTabell kolonner={kolonner} bredde="400px">
        {rader.map((rad, index) => (
          <TabellradMedDetaljer key={rad.periode} rad={rad} index={index} />
        ))}
      </DokumentTabell>,
    );
    expect(html).toMatchSnapshot();
  });

  it("skal støtte periode, span, justering og radvarianter", () => {
    const html = renderToStaticMarkup(
      <DokumentTabell
        kolonner={[
          { tittel: "Beskrivelse" },
          { tittel: "Verdi", tekstjustering: "right" },
        ]}
        bredde="500px"
      >
        <Tabellrad index={1} periode>
          <Tabellcelle fullSpan>Mai 2025</Tabellcelle>
        </Tabellrad>
        <Tabellrad index={0} skipBorderBottom harPeriode borderBottom>
          <Tabellcelle colSpanNegative={1} labelBold textAlign="center">
            Midlertidig
          </Tabellcelle>
          <Tabellcelle textAlign="right">100</Tabellcelle>
        </Tabellrad>
        <Tabellrad index={1} skipPadding skipBorderBottom zebraStripe={false}>
          <Tabellcelle colSpan={2}>Forklaring</Tabellcelle>
        </Tabellrad>
      </DokumentTabell>,
    );

    expect(html).toMatchSnapshot();
  });
});

function TabellradMedDetaljer({
  rad,
  index,
}: {
  rad: (typeof rader)[number];
  index: number;
}) {
  return (
    <>
      <Tabellrad index={index}>
        <Tabellcelle>{rad.periode}</Tabellcelle>
        <Tabellcelle>{rad.status}</Tabellcelle>
      </Tabellrad>
      {rad.detaljer && (
        <Tabelldetaljer index={index}>
          <strong>{rad.detaljer}</strong>
        </Tabelldetaljer>
      )}
    </>
  );
}
