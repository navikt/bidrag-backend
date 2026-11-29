import {
  DokumentmalPersonDto,
  NotatInntekterDto,
  NotatUnderholdBarnDto,
  Rolletype,
} from "~/types/Api";
import { erRolle } from "~/utils/converter-utils";
import { sortByAge } from "~/utils/date-utils";
import { sammenlignRoller } from "~/utils/visningsnavn";

/** Sorterer etter alderen til barnet, eldst først. Lista som sendes inn, endres ikke. */
export function sorterEtterAlder<T>(
  liste: T[],
  hentBarn: (element: T) => DokumentmalPersonDto,
): T[] {
  return [...liste].sort((a, b) => sortByAge(hentBarn(a), hentBarn(b)));
}

/** Sorterer etter når perioden starter, tidligst først. Perioder uten start kommer sist. */
export function sorterEtterPeriode<T>(
  liste: T[],
  hentFom: (element: T) => string | null | undefined,
): T[] {
  return [...liste].sort((a, b) => {
    const fomA = hentFom(a);
    const fomB = hentFom(b);
    if (!fomA || !fomB) return fomA ? -1 : fomB ? 1 : 0;
    return fomA.localeCompare(fomB);
  });
}

export type BarnMedRader<T> = { barn: DokumentmalPersonDto; rader: T[] };

/**
 * Samler radene per barn (ident), med barna sortert eldst først.
 * Brukes når et barn har flere rader, f.eks. flere barnetillegg.
 */
export function grupperPerBarn<T>(
  liste: T[],
  hentBarn: (element: T) => DokumentmalPersonDto,
): BarnMedRader<T>[] {
  const perBarn = new Map<string, BarnMedRader<T>>();
  liste.forEach((element) => {
    const barn = hentBarn(element);
    const nøkkel = barn.ident ?? barn.fødselsdato ?? "";
    const gruppe = perBarn.get(nøkkel) ?? { barn, rader: [] };
    gruppe.rader.push(element);
    perBarn.set(nøkkel, gruppe);
  });
  return sorterEtterAlder([...perBarn.values()], (gruppe) => gruppe.barn);
}

export type SakMedRader<T> = { saksnummer: string; rader: T[] };

/** Samler radene per sak, i den rekkefølgen sakene først står i lista. */
export function grupperPerSak<T>(
  liste: T[],
  hentSaksnummer: (element: T) => string | undefined | null,
): SakMedRader<T>[] {
  const perSak = new Map<string, T[]>();
  liste.forEach((element) => {
    const saksnummer = hentSaksnummer(element) ?? "";
    perSak.set(saksnummer, [...(perSak.get(saksnummer) ?? []), element]);
  });
  return [...perSak].map(([saksnummer, rader]) => ({ saksnummer, rader }));
}

/** Henter rollene av de gitte typene, i samme rekkefølge som `typer`. Barn sorteres fra eldst til yngst. */
export function velgRoller(
  roller: DokumentmalPersonDto[],
  typer: Rolletype[],
): DokumentmalPersonDto[] {
  return typer.flatMap((type) => {
    const rollerAvType = roller.filter(erRolle(type));
    return type === Rolletype.BA
      ? sorterEtterAlder(rollerAvType, (barn) => barn)
      : rollerAvType;
  });
}

/** Henter inntektene og begrunnelsen som gjelder én rolle. */
export function finnInntekterFor(
  inntekter: NotatInntekterDto,
  rolle: DokumentmalPersonDto,
) {
  return {
    inntekter: inntekter.inntekterPerRolle.find(
      (d) =>
        sammenlignRoller(
          d.gjelder.rolle ?? undefined,
          rolle.rolle ?? undefined,
        ) && d.gjelder.ident == rolle.ident,
    ),
    begrunnelse: inntekter.notatPerRolle.find(
      (d) => d.gjelder?.ident == rolle.ident,
    ),
  };
}

/**
 * Deler underholdskostnadene i søknadsbarn (sortert fra eldst til yngst)
 * og andre barn av bidragsmottaker (barn uten rolle i saken).
 */
export function delUnderholdskostnader(barn: NotatUnderholdBarnDto[]) {
  return {
    søknadsbarn: sorterEtterAlder(
      barn.filter((b) => b.gjelderBarn.rolle != null),
      (b) => b.gjelderBarn,
    ),
    andreBarn: barn.filter((b) => b.gjelderBarn.rolle == null),
  };
}
