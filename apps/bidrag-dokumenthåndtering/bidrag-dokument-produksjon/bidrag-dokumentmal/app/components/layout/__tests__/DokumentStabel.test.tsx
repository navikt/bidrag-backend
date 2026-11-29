import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import DokumentStabel from "~/components/layout/DokumentStabel";

function TomDel() {
  return null;
}

describe("DokumentStabel", () => {
  it.each([
    ["ekstraLiten", "4px"],
    ["liten", "8px"],
    ["medium", "12px"],
    ["stor", "16px"],
  ] as const)(
    "skal bruke mellomrom %s i skjerm- og utskriftsvisning",
    (luft, piksler) => {
      const html = renderToStaticMarkup(
        <DokumentStabel mellomrom={luft} over="liten">
          <p>Innhold</p>
        </DokumentStabel>,
      );
      expect(html).toContain('class="dokument-stabel"');
      expect(html).toContain(
        `style="--dokument-stabel-gap:${piksler};gap:${piksler};margin-top:8px"`,
      );
    },
  );

  it("skal pakke ut lister og nestede fragmenter uten tomme mellomrom", () => {
    const html = renderToStaticMarkup(
      <DokumentStabel mellomrom="liten">
        {null}
        {false}
        <>
          <p>Første</p>
          <>{[<p key="andre">Andre</p>, <p key="tredje">Tredje</p>]}</>
        </>
        {undefined}
        {0}
      </DokumentStabel>,
    );
    expect(html.match(/class="dokument-stabel-del"/g)).toHaveLength(4);
    expect(html).toContain(
      '<div class="dokument-stabel-del"><p>Første</p></div>' +
        '<div class="dokument-stabel-del"><p>Andre</p></div>' +
        '<div class="dokument-stabel-del"><p>Tredje</p></div>' +
        '<div class="dokument-stabel-del">0</div>',
    );
  });

  it("skal gi et fast HTML-eksempel til PDF-testene", async () => {
    const html = renderToStaticMarkup(
      <DokumentStabel mellomrom="medium">
        <h3>Overskrift</h3>
        <TomDel />
        <p>Avsnitt med egne marger</p>
        <DokumentStabel mellomrom="ekstraLiten">
          <p>Nestet avsnitt</p>
          <div className="rad" id="vannrett">
            <span>Venstre</span>
            <span>Høyre</span>
          </div>
          <table className="table" id="tabell">
            <tbody>
              <tr>
                <td>Periode</td>
                <td>Beløp</td>
              </tr>
              <tr>
                <td>Januar</td>
                <td>1234</td>
              </tr>
            </tbody>
          </table>
        </DokumentStabel>
        <p>Siste avsnitt</p>
      </DokumentStabel>,
    );
    await expect(html).toMatchFileSnapshot("__snapshots__/DokumentStabel.html");
  });
});
