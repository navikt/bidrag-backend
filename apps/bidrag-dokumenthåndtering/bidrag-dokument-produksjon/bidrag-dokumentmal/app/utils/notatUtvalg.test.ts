import { describe, expect, it } from "vitest";
import {
  DokumentmalPersonDto,
  InntekterPerRolle,
  NotatBegrunnelseDto,
  NotatInntekterDto,
  NotatUnderholdBarnDto,
  Rolletype,
} from "~/types/Api";
import {
  delUnderholdskostnader,
  finnInntekterFor,
  grupperPerBarn,
  grupperPerSak,
  sorterEtterPeriode,
  sorterEtterAlder,
  velgRoller,
} from "~/utils/notatUtvalg";

function person(
  rolle: Rolletype | null,
  ident: string,
  fødselsdato?: string,
): DokumentmalPersonDto {
  return { rolle, ident, fødselsdato, erBeskyttet: false, revurdering: false };
}

const bm = person(Rolletype.BM, "bm");
const bm2 = person(Rolletype.BM, "bm2");
const bp = person(Rolletype.BP, "bp");
const yngsteBarn = person(Rolletype.BA, "yngst", "2020-01-01");
const eldsteBarn = person(Rolletype.BA, "eldst", "2010-01-01");

const identer = (personer: DokumentmalPersonDto[]) =>
  personer.map((p) => p.ident);

describe("velgRoller", () => {
  const roller = [yngsteBarn, bp, bm, eldsteBarn, bm2];

  it("skal returnere rollene i samme rekkefølge som typene", () => {
    expect(
      identer(velgRoller(roller, [Rolletype.BM, Rolletype.BP, Rolletype.BA])),
    ).toEqual(["bm", "bm2", "bp", "eldst", "yngst"]);
  });

  it("skal bare returnere rollene av de gitte typene", () => {
    expect(identer(velgRoller(roller, [Rolletype.BM]))).toEqual(["bm", "bm2"]);
  });

  it("skal sortere barn fra eldst til yngst uten å endre listen som sendes inn", () => {
    const før = [...roller];
    expect(identer(velgRoller(roller, [Rolletype.BA]))).toEqual([
      "eldst",
      "yngst",
    ]);
    expect(roller).toEqual(før);
  });

  it("skal godta rolletyper med fullt navn fra backend", () => {
    const fraBackend = person("BIDRAGSPLIKTIG" as Rolletype, "bp");
    expect(identer(velgRoller([fraBackend], [Rolletype.BP]))).toEqual(["bp"]);
  });

  it("skal returnere tom liste når ingen roller har typen", () => {
    expect(velgRoller([bm], [Rolletype.BP])).toEqual([]);
  });
});

describe("finnInntekterFor", () => {
  const inntekterFor = (gjelder: DokumentmalPersonDto) =>
    ({ gjelder }) as InntekterPerRolle;
  const begrunnelseFor = (gjelder: DokumentmalPersonDto, innhold: string) =>
    ({ gjelder, innhold }) as NotatBegrunnelseDto;

  const data = {
    inntekterPerRolle: [inntekterFor(bm), inntekterFor(bp)],
    notatPerRolle: [begrunnelseFor(bm, "om bm"), begrunnelseFor(bp, "om bp")],
  } as NotatInntekterDto;

  it("skal finne inntektene og begrunnelsen til rollen", () => {
    const resultat = finnInntekterFor(data, bp);
    expect(resultat.inntekter?.gjelder.ident).toBe("bp");
    expect(resultat.begrunnelse?.innhold).toBe("om bp");
  });

  it("skal ikke finne inntekter når identen er lik men rollen er en annen", () => {
    const samePersonSomBarn = person(Rolletype.BA, "bm");
    expect(finnInntekterFor(data, samePersonSomBarn).inntekter).toBeUndefined();
  });

  it("skal returnere undefined når rollen mangler i dataene", () => {
    const resultat = finnInntekterFor(data, eldsteBarn);
    expect(resultat.inntekter).toBeUndefined();
    expect(resultat.begrunnelse).toBeUndefined();
  });
});

describe("delUnderholdskostnader", () => {
  const underhold = (gjelderBarn: DokumentmalPersonDto) =>
    ({ gjelderBarn }) as NotatUnderholdBarnDto;
  const annetBarn = person(null, "annet");

  it("skal dele i søknadsbarn sortert etter alder og andre barn uten rolle", () => {
    const { søknadsbarn, andreBarn } = delUnderholdskostnader([
      underhold(yngsteBarn),
      underhold(annetBarn),
      underhold(eldsteBarn),
    ]);
    expect(søknadsbarn.map((b) => b.gjelderBarn.ident)).toEqual([
      "eldst",
      "yngst",
    ]);
    expect(andreBarn.map((b) => b.gjelderBarn.ident)).toEqual(["annet"]);
  });

  it("skal gi tomme lister når det ikke finnes underholdskostnader", () => {
    expect(delUnderholdskostnader([])).toEqual({
      søknadsbarn: [],
      andreBarn: [],
    });
  });
});

describe("sorterEtterAlder", () => {
  it("skal sortere eldst først uten å endre lista som sendes inn", () => {
    const liste = [{ barn: yngsteBarn }, { barn: eldsteBarn }];

    const sortert = sorterEtterAlder(liste, (rad) => rad.barn);

    expect(sortert.map((rad) => rad.barn.ident)).toEqual(["eldst", "yngst"]);
    expect(liste.map((rad) => rad.barn.ident)).toEqual(["yngst", "eldst"]);
  });
});

describe("grupperPerBarn", () => {
  it("skal samle radene per barn med barna sortert eldst først", () => {
    const rader = [
      { barn: yngsteBarn, beløp: 1 },
      { barn: eldsteBarn, beløp: 2 },
      { barn: yngsteBarn, beløp: 3 },
    ];

    const grupper = grupperPerBarn(rader, (rad) => rad.barn);

    expect(
      grupper.map((g) => [g.barn.ident, g.rader.map((r) => r.beløp)]),
    ).toEqual([
      ["eldst", [2]],
      ["yngst", [1, 3]],
    ]);
  });

  it("skal bruke fødselsdatoen når barnet mangler ident", () => {
    const utenIdent = { ...yngsteBarn, ident: undefined };
    const grupper = grupperPerBarn(
      [{ barn: utenIdent }, { barn: utenIdent }],
      (rad) => rad.barn,
    );

    expect(grupper).toHaveLength(1);
    expect(grupper[0].rader).toHaveLength(2);
  });

  it("skal gi tom liste når det ikke finnes rader", () => {
    expect(
      grupperPerBarn([], (rad: { barn: DokumentmalPersonDto }) => rad.barn),
    ).toEqual([]);
  });
});

describe("grupperPerSak", () => {
  it("skal samle radene per sak i den rekkefølgen sakene først står", () => {
    const rader = [
      { sak: "2", navn: "a" },
      { sak: "1", navn: "b" },
      { sak: "2", navn: "c" },
    ];

    expect(grupperPerSak(rader, (rad) => rad.sak)).toEqual([
      { saksnummer: "2", rader: [rader[0], rader[2]] },
      { saksnummer: "1", rader: [rader[1]] },
    ]);
  });
});

describe("sorterEtterPeriode", () => {
  it("skal sortere tidligst først og legge perioder uten start sist", () => {
    const liste = [
      { navn: "mangler", fom: undefined },
      { navn: "mars", fom: "2024-03" },
      { navn: "januar", fom: "2024-01" },
    ];
    expect(
      sorterEtterPeriode(liste, (rad) => rad.fom).map((rad) => rad.navn),
    ).toEqual(["januar", "mars", "mangler"]);
    expect(liste[0].navn).toBe("mangler");
  });
});
