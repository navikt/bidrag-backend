import { readFileSync } from "node:fs";
import { join } from "node:path";
import { renderToStaticMarkup } from "react-dom/server";
import { afterAll, beforeAll, describe, expect, it, vi } from "vitest";
import {
  NotatProvider,
  RenderMode,
} from "~/components/notat_felles/NotatContext";
import VedleggBeregningsDetaljer from "~/routes/notat/opplysninger/bidrag/VedleggBeregningsDetaljer";
import {
  DokumentmalResultatBidragsberegningBarnDto,
  VedtakNotatDto,
} from "~/types/Api";

const EKSEMPELDATA = join(__dirname, "../../../../../../../data/notat");
const FAST_DATO = new Date("2026-01-15T12:00:00Z");
const MAKS_BARN = 3;

type Resultat = DokumentmalResultatBidragsberegningBarnDto;

/** Første og siste periode, slik at både vanlige perioder og siste periode er med. */
function førsteOgSiste<T>(perioder: T[]): T[] {
  return perioder.length > 2
    ? [perioder[0], perioder[perioder.length - 1]]
    : perioder;
}

/** Leser et eksempel og beholder noen få barn og perioder, så snapshotene holder seg små. */
function lesEksempel(fil: string): VedtakNotatDto {
  const data: VedtakNotatDto = JSON.parse(
    readFileSync(join(EKSEMPELDATA, fil), "utf8"),
  );
  const resultat = (data.vedtak.resultat as Resultat[])
    .slice(0, MAKS_BARN)
    .map((barn) => ({
      ...barn,
      perioder: førsteOgSiste(barn.perioder),
    }));
  return { ...data, vedtak: { ...data.vedtak, resultat } };
}

/**
 * Revurdering uten søknadsbarn finnes ikke i eksemplene. Vi lager den ved å gi BP full evne,
 * slik at bare vurderingen av revurderingsbarna mot beløpshistorikken vises.
 */
function medFullEvne(data: VedtakNotatDto): VedtakNotatDto {
  const resultat = (data.vedtak.resultat as Resultat[]).map((barn) => ({
    ...barn,
    perioder: barn.perioder.map((periode) => {
      const ff =
        periode.beregningsdetaljer?.forholdsmessigFordelingBeregningsdetaljer;
      if (!ff) return periode;
      return {
        ...periode,
        beregningsdetaljer: {
          ...periode.beregningsdetaljer!,
          forholdsmessigFordelingBeregningsdetaljer: {
            ...ff,
            harBPFullEvne: true,
          },
        },
      };
    }),
  }));
  return { ...data, vedtak: { ...data.vedtak, resultat } };
}

function render(data: VedtakNotatDto) {
  return renderToStaticMarkup(
    <NotatProvider
      data={data}
      renderMode={RenderMode.PDF}
      vedlegg={["beregningsdetaljer"]}
    >
      <VedleggBeregningsDetaljer />
    </NotatProvider>,
  );
}

const varianter = [
  {
    navn: "søknadsbarn",
    data: () => lesEksempel("bidrag_ff_soknadsbarn.json"),
  },
  {
    navn: "søknadsbarn med revurderingsbarn blant andre barn",
    data: () => lesEksempel("bidrag_ff_revurdering.json"),
  },
  {
    navn: "revurdering med søknadsbarn",
    data: () => lesEksempel("bidrag_ff_revurdering_soknadsbarn.json"),
  },
  {
    navn: "revurdering",
    data: () =>
      medFullEvne(lesEksempel("bidrag_ff_revurdering_soknadsbarn.json")),
  },
  {
    navn: "revurdering uten vedtak for revurderingsbarn",
    data: () => {
      const data = medFullEvne(
        lesEksempel("bidrag_ff_revurdering_soknadsbarn.json"),
      );
      return {
        ...data,
        vedtak: { ...data.vedtak, kanFatteVedtakForRevurderingsbarn: false },
      };
    },
  },
];

describe("beregningsdetaljer med forholdsmessig fordeling", () => {
  beforeAll(() => {
    vi.useFakeTimers({ toFake: ["Date"] });
    vi.setSystemTime(FAST_DATO);
  });
  afterAll(() => vi.useRealTimers());

  it.each(varianter)(
    "skal gi uendret HTML for $navn",
    async ({ navn, data }) => {
      await expect(render(data())).toMatchFileSnapshot(
        `__snapshots__/ff_${navn.replaceAll(" ", "_")}.html`,
      );
    },
  );

  it("skal vise vurderingen mot beløpshistorikk med overskrift bare når søknadsbarn også er revurderingsbarn", () => {
    const medSøknadsbarn = render(
      lesEksempel("bidrag_ff_revurdering_soknadsbarn.json"),
    );
    const utenSøknadsbarn = render(
      medFullEvne(lesEksempel("bidrag_ff_revurdering_soknadsbarn.json")),
    );
    expect(medSøknadsbarn).toContain("mot beløpshistorikk</h3>");
    expect(utenSøknadsbarn).not.toContain("mot beløpshistorikk</h3>");
  });
});
