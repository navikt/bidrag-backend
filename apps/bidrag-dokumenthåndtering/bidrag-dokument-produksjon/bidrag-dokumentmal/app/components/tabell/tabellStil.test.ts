import { describe, expect, it } from "vitest";
import { tabellCelleklasse, tabellStil } from "~/components/tabell/tabellStil";

describe("tabellCelleklasse", () => {
  it("skal gi små tabeller bare strek under cellen", () => {
    expect(tabellCelleklasse(false, 1, {})).toBe("tabellcelle-kant");
  });

  it("skal stripe annenhver rad i store tabeller", () => {
    expect(tabellCelleklasse(true, 0, {})).toBe("tabellcelle tabellcelle-kant");
    expect(tabellCelleklasse(true, 1, {})).toBe(
      "tabellcelle tabellcelle-kant tabellcelle-stripet",
    );
  });

  it("skal overstyre stripingen med zebraStripe", () => {
    expect(tabellCelleklasse(true, 0, { zebraStripe: true })).toContain(
      "tabellcelle-stripet",
    );
    expect(tabellCelleklasse(true, 1, { zebraStripe: false })).not.toContain(
      "tabellcelle-stripet",
    );
  });

  it("skal ikke stripe rader som har egen periodelinje", () => {
    expect(tabellCelleklasse(true, 1, { harPeriode: true })).toBe(
      "tabellcelle tabellcelle-kant",
    );
  });

  it("skal ta bort streken under periodelinjen og når den er slått av", () => {
    expect(tabellCelleklasse(true, 1, {}, true)).toBe(
      "tabellcelle tabellcelle-stripet",
    );
    expect(tabellCelleklasse(true, 0, { skipBorderBottom: true })).toBe(
      "tabellcelle",
    );
  });

  it("skal beholde streken uten luft, med mindre den også er slått av", () => {
    expect(tabellCelleklasse(true, 0, { skipPadding: true }, true)).toBe(
      "tabellcelle-kant",
    );
    expect(
      tabellCelleklasse(true, 0, {
        skipPadding: true,
        skipBorderBottom: true,
      }),
    ).toBe("");
  });
});

describe("tabellStil", () => {
  it("skal gi store tabeller fast bredde og små tabeller valgt bredde", () => {
    expect(tabellStil("large", "400px")).toEqual({
      expressive: true,
      style: { width: "650px", tableLayout: "auto" },
    });
    expect(tabellStil("small", "200px")).toEqual({
      expressive: false,
      style: { width: "200px", maxWidth: "600px", tableLayout: "auto" },
    });
  });
});
