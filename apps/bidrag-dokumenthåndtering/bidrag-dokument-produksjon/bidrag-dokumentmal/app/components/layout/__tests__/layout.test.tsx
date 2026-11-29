import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { Avstand } from "~/components/layout/Avstand";
import { avstand, mellomrom } from "~/components/layout/mellomrom";
import { Rad, Stabel } from "~/components/layout/Rad";

describe("avstand", () => {
  it("skal gi marger og polstring med pikslene fra mellomrom", () => {
    expect(
      avstand({
        over: "ekstraLiten",
        under: "liten",
        polstringOver: "medium",
        polstringUnder: "stor",
      }),
    ).toEqual({
      marginTop: "4px",
      marginBottom: "8px",
      paddingTop: "12px",
      paddingBottom: "16px",
    });
  });

  it("skal ikke sette stil for avstander som mangler", () => {
    expect(avstand({ over: undefined })).toEqual({});
  });

  it("skal ha stigende avstander", () => {
    const piksler = Object.values(mellomrom).map((verdi) => parseInt(verdi));
    expect(piksler).toEqual([...piksler].sort((a, b) => a - b));
  });
});

describe("Avstand", () => {
  it("skal legge luft rundt innholdet", () => {
    expect(
      renderToStaticMarkup(
        <Avstand over="liten" under="stor">
          <p>Tekst</p>
        </Avstand>,
      ),
    ).toBe('<div style="margin-top:8px;margin-bottom:16px"><p>Tekst</p></div>');
  });
});

describe("Rad og Stabel", () => {
  it("skal legge elementene ved siden av hverandre med luft og bredde", () => {
    expect(
      renderToStaticMarkup(
        <Rad justering="mellomrom" mellomrom="ekstraStor" bredde="500px">
          <span>Venstre</span>
          <span>Høyre</span>
        </Rad>,
      ),
    ).toBe(
      '<div class="rad" style="justify-content:space-between;gap:20px;width:500px">' +
        "<span>Venstre</span><span>Høyre</span></div>",
    );
  });

  it("skal legge elementene under hverandre og ta med avstand rundt", () => {
    expect(
      renderToStaticMarkup(
        <Stabel mellomrom="liten" under="stor">
          <span>Først</span>
          <span>Sist</span>
        </Stabel>,
      ),
    ).toBe(
      '<div class="stabel" style="gap:8px;margin-bottom:16px">' +
        "<span>Først</span><span>Sist</span></div>",
    );
  });

  it("skal ikke sette stil når ingen valg er gitt", () => {
    expect(renderToStaticMarkup(<Rad>x</Rad>)).toBe('<div class="rad">x</div>');
  });
});
