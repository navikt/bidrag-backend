import { readFileSync } from "node:fs";
import { join } from "node:path";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import {
  NotatDel,
  NotatProvider,
  RenderMode,
} from "~/components/notat_felles/NotatContext";
import EksempelSeksjon from "~/eksempel/EksempelSeksjon";
import { VedtakNotatDto } from "~/types/Api";

const bidragsnotat: VedtakNotatDto = JSON.parse(
  readFileSync(join(__dirname, "../../../data/notat/bidrag.json"), "utf8"),
);

function render(data: VedtakNotatDto, del: NotatDel = "komplett") {
  return renderToStaticMarkup(
    <NotatProvider
      data={data}
      renderMode={RenderMode.PDF}
      vedlegg={["samvær"]}
      del={del}
    >
      <EksempelSeksjon />
    </NotatProvider>,
  );
}

describe("EksempelSeksjon", () => {
  it("skal vise tittel, lenke til vedlegget og en tabell per barn", () => {
    const html = render(bidragsnotat);
    const barn = bidragsnotat.samværV2!.barn[0];

    expect(html).toContain("<h2>Samvær</h2>");
    expect(html).toContain(
      '<a href="#vedlegg_samvær">se vedlegg nr. 1 for beregningsdetaljer</a>',
    );
    expect(html).toContain(barn.gjelderBarn.navn!);
    expect(html).toContain(barn.perioder[0].samværsklasseVisningsnavn);
    expect(html.match(/<table class="table"/g)).toHaveLength(
      bidragsnotat.samværV2!.barn.length,
    );
  });

  it("skal ikke vise lenken når bare begrunnelsen rendres", () => {
    expect(render(bidragsnotat, "begrunnelse")).not.toContain("<a href");
  });

  it("skal ikke vise noe når notatet mangler samvær", () => {
    expect(render({ ...bidragsnotat, samværV2: null })).toBe("");
  });
});
