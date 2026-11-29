import {
  createContext,
  Fragment,
  type PropsWithChildren,
  type ReactNode,
  useContext,
} from "react";
import { DokumentmalPersonDto, Rolletype } from "~/types/Api";
import { useNotatFelles } from "~/components/notat_felles/NotatContext";
import {
  TypeInnhold,
  useDokumentFelles,
} from "~/components/vedtak_felles/FellesContext";
import {
  grupperPerSak,
  sorterEtterAlder,
  velgRoller,
} from "~/utils/notatUtvalg";
import { Avstand } from "~/components/layout/Avstand";
import DokumentStabel from "~/components/layout/DokumentStabel";
import type { Mellomrom } from "~/components/layout/mellomrom";
import { FeltTabell, Feltrad } from "~/components/tabell/FeltTabell";
import { tekst } from "~/utils/tekst";

/**
 * Gjenta en del av notatet for hver rolle, hvert barn eller hver sak.
 *
 * Bruk disse når en hel del gjentas, slik at malen leses som «for hvert barn: …».
 * For rader i en tabell holder det med `.map`, gjerne sammen med `sorterEtterAlder` eller `grupperPerBarn`.
 */

/** Hvor i lista elementet står. Brukes f.eks. for å droppe luft etter det siste. */
export type Plassering = {
  index: number;
  erFørste: boolean;
  erSiste: boolean;
};

function plassering(index: number, antall: number): Plassering {
  return { index, erFørste: index === 0, erSiste: index === antall - 1 };
}

const RolleContext = createContext<DokumentmalPersonDto | null>(null);

/** Gir rollen som vises nå. Kan bare brukes inne i `ForHverRolle`. */
export function useRolle(): DokumentmalPersonDto {
  const rolle = useContext(RolleContext);
  if (rolle == null)
    throw new Error("useRolle kan bare brukes inne i ForHverRolle");
  return rolle;
}

/**
 * Viser innholdet én gang for hver rolle av de gitte typene, i samme rekkefølge som `typer`.
 * Innholdet henter rollen med `useRolle()`.
 *
 * @example
 * <ForHverRolle typer={[Rolletype.BM, Rolletype.BP]}>
 *   <InntekterForRolle />
 * </ForHverRolle>
 */
export function ForHverRolle({
  typer,
  children,
}: PropsWithChildren<{ typer: Rolletype[] }>) {
  const { data } = useNotatFelles();
  return velgRoller(data.roller, typer).map((rolle) => (
    <Avstand key={`${rolle.rolle}-${rolle.ident}`} over="stor">
      <RolleContext.Provider value={rolle}>{children}</RolleContext.Provider>
    </Avstand>
  ));
}

type ForHvertBarnProps<T> = {
  /** Det som skal vises, ett element per barn. Bruk `grupperPerBarn` når et barn har flere rader. */
  liste: T[];
  /** Hvilket barn elementet gjelder. */
  barn: (element: T) => DokumentmalPersonDto;
  /** Luft mellom barna. Uten verdi legges barna rett etter hverandre. */
  mellomrom?: Mellomrom;
  children: (
    element: T,
    barn: DokumentmalPersonDto,
    plassering: Plassering,
  ) => ReactNode;
};

/**
 * Viser innholdet én gang for hvert barn, eldst først.
 *
 * @example
 * <ForHvertBarn liste={samvær.barn} barn={(samvær) => samvær.gjelderBarn}>
 *   {(samvær) => <SamværTabell data={samvær.perioder} />}
 * </ForHvertBarn>
 */
export function ForHvertBarn<T>({
  liste,
  barn,
  mellomrom,
  children,
}: ForHvertBarnProps<T>) {
  const sortert = sorterEtterAlder(liste, barn);
  const deler = sortert.map((element, index) => (
    <Fragment key={`${barn(element).ident ?? ""}-${index}`}>
      {children(element, barn(element), plassering(index, sortert.length))}
    </Fragment>
  ));
  return mellomrom ? (
    <DokumentStabel mellomrom={mellomrom}>{deler}</DokumentStabel>
  ) : (
    deler
  );
}

/** Saksnummeret som overskrift over det som gjelder én sak. */
export function Saksnummer({
  saksnummer,
  ledetekstBredde,
}: {
  saksnummer: string;
  ledetekstBredde?: string;
}) {
  const { typeInnhold } = useDokumentFelles();
  return (
    <div>
      <FeltTabell labelColWidth={ledetekstBredde}>
        <Feltrad label={tekst("ord.saksnummer", "Saksnummer")} labelBold>
          {typeInnhold === TypeInnhold.NOTAT
            ? saksnummer
            : tekst(
                "ord.saksnummerMedHenvisning",
                "{{saksnummer}} (Oppgi saksnummeret ved henvendelse til oss.)",
                { saksnummer },
              )}
        </Feltrad>
      </FeltTabell>
    </div>
  );
}

type ForHverSakProps<T> = {
  /** Det som skal vises. Elementene samles per sak. */
  liste: T[];
  /** Hvilken sak elementet hører til. */
  sak: (element: T) => string | undefined | null;
  /** Bredden på ledeteksten «Saksnummer». */
  ledetekstBredde?: string;
  children: (rader: T[], saksnummer: string) => ReactNode;
};

/**
 * Viser saksnummeret og innholdet én gang for hver sak, i den rekkefølgen sakene står i lista.
 *
 * @example
 * <ForHverSak liste={samvær.barn} sak={(samvær) => samvær.gjelderBarn.saksnummer}>
 *   {(barnISaken) => <SamværBarn data={barnISaken} />}
 * </ForHverSak>
 */
export function ForHverSak<T>({
  liste,
  sak,
  ledetekstBredde,
  children,
}: ForHverSakProps<T>) {
  return (
    <DokumentStabel mellomrom="stor">
      {grupperPerSak(liste, sak).map(({ saksnummer, rader }) => (
        <div key={saksnummer}>
          <Saksnummer
            saksnummer={saksnummer}
            ledetekstBredde={ledetekstBredde}
          />
          {children(rader, saksnummer)}
        </div>
      ))}
    </DokumentStabel>
  );
}
