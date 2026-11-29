# AGENTS.md — bidrag-dokumentmal

Les [README.md](README.md) før du endrer malene. Den beskriver adressene, mappestrukturen, byggeklossene og reglene.

Det viktigste:

- Notatene er delt i `begrunnelse` og `opplysninger` i `app/routes/notat`.
- Faste tekster står inline i malene gjennom `tekst(nøkkel, norskTekst)`, med `{{navn}}` for verdier. Formatering skjer med `app/utils/visning.ts`.
- Bruk `Seksjon`/`VedleggSeksjon`, `ForHverRolle`/`ForHvertBarn`/`ForHverSak`/`ForHverPeriode`, `components/layout` og `components/tabell`.
  Ny del: kopier `app/eksempel/EksempelSeksjon.tsx` og følg «Legg til en ny del» i README.md. Ingen Tailwind; stilen står i `app/style` (rekkefølge i `stilark.json`).
- Bruk `NotatContext` (`useNotatFelles`, `useVedleggNummer`) framfor props.
- Ikke endre adressene `/notat/<notat>`. Backend kaller dem.
- Sjekk endringene med `npm run typecheck`, `npx eslint app` og ved å rendre eksemplene i `../data/notat` før og
  etter endringen. HTML-en skal være lik, bortsett fra endringer du har gjort med vilje. Endrer du CSS eller klasser,
  sammenligner du PDF-sidene i stedet (render med bidrag-pdfgen før og etter). `tsc` har kjente feil fra før,
  så sammenlign antallet feil før og etter (`npx tsc --noEmit --ignoreDeprecations 6.0`).
- Kjør bare prettier på filene du har endret.
