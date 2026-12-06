# Testplan NAV-32003: data finnes uavhengig av ident

## Hva er endret

Når en person bytter ident (for eksempel fra DNR til FNR), står saken ofte fortsatt på den gamle identen i BiSys (`T_ROLLE`) og i de nye appene, til GB010 skriver den om. Noen ganger skjer det aldri. Da fant ikke systemene personen i saken, for eksempel BP som motpart ved journalføring.

Nå søker BiSys og den nye løsningen på alle identene til personen (FNR, DNR, NPID og historiske). Endringen berører mange skjermbilder og flyter, så vi tester to ting:

1. **Identbytte:** personen finnes nå der den ikke fantes før.
2. **Regresjon:** for en vanlig person med én ident er alt som før.

PR-er: navikt/bidrag-backend#569, navikt/bidrag-frontend#222, navikt/bidrag-bisys#385.

## Forutsetninger

- Alle tre PR-ene er deployet til samme miljø (Q2). bidrag-person deployes før bidrag-bbm.
- GB010 må ikke ha kjørt for testpersonene etter identbyttet, ellers står saken allerede på ny ident. Sjekk i BiSys at rollen i saken fortsatt viser gammel ident.

## Testdata

**T1 – BP bytter ident.** BP, BM og ett barn i Dolly. BP har DNR.
1. Opprett sak i BiSys med BP på DNR. Registrer søknad om bidrag, og journalfør et inngående dokument på saken.
2. Gi BP ny ident (FNR) i Dolly (Ny ident).
3. Test med FNR som søkeident.

Hver tester lager sin egen familie i Dolly, med sin egen saksbehandler.

**T2 – barn bytter ident.** Som T1, men barnet har DNR og får FNR. Brukes i beregning, samvær, aldersjustering og 18-årsbidrag.

**T3 – vanlig person.** En sak uten identbytte, for eksempel en egen familie uten DNR.

## Testtilfeller

For hvert tilfelle: kjør med T1 eller T2 (kolonne «Identbytte») og med T3 (kolonne «Vanlig person»). Prioritet 1 er feilen i kortet.

### Journalføring og dokumenter (ny løsning)

| # | Pri | Steg | Identbytte: forventet | Vanlig person: forventet |
|---|---|---|---|---|
| J1 | 1 | Registrer journalpost med gjelder = BP (FNR). Se på Sakstilknytning. | Saken vises, og BP står med rolle BP. | Som før. |
| J2 | 1 | Vis journalpost fra saken (dokumentoversikten). | BP vises med rolle. | Som før. |
| J3 | 2 | Åpne en journalpost med fagområde Foreldreskap som gjelder BP, og se Sakstilknytning. | Saken vises med riktig rolle. | Som før. |
| J4 | 2 | Sak > Dokumenter (dokumenttreet). | Rollen vises for hver journalpost. Treet laster ikke merkbart tregere. | Som før. |
| J5 | 2 | Sak > Sakshistorikk, journalpost. | Gjelder-personen vises med rolle. | Som før. |

### Forsendelse (ny løsning)

| # | Pri | Steg | Identbytte: forventet | Vanlig person: forventet |
|---|---|---|---|---|
| F1 | 1 | Opprett forsendelse, velg BP som mottaker. | Mottaker får rolle BP. Tittelen sier «til bidragspliktig». | Som før. |
| F2 | 2 | Åpne forsendelsen. Se på Gjelder, Mottaker og saksheaderen. | Roller vises. Barn i behandlingen er markert. | Som før. |
| F3 | 2 | Varsel om ettersendelse: se på ettersendingsoppgaven. | Inngående journalposter på gammel ident vises. | Som før. |
| F4 | 2 | Bestill brev til BP fra BiSys eller ny løsning. | Brevet har riktig rolle og navn. | Som før. |

### Saksroller og sak (ny løsning)

| # | Pri | Steg | Identbytte: forventet | Vanlig person: forventet |
|---|---|---|---|---|
| S1 | 1 | Opprett ny sak med samme BP (FNR) og BM. | Eksisterende sak blir funnet. Det blir ikke laget en ny sak. | Som før. |
| S2 | 2 | Saksroller: åpne saken. | BP vises som part i saken. | Som før. |
| S3 | 2 | Saksroller > Legg til barn: prøv å legge til barnet som allerede er i saken (T2). | Barnet stoppes, og vises ikke som søsken. | Som før. |
| S4 | 3 | Saksroller: forslag til barn og varsel om ufullstendig relasjon. | Ingen falske forslag eller varsler. | Som før. |
| S5 | 2 | Bruker > Sum pr sak, søk på BP (FNR). | Riktig tabell (BP/BM/RM), perioder og forskudd. | Som før. |

### Behandling (ny løsning)

| # | Pri | Steg | Identbytte: forventet | Vanlig person: forventet |
|---|---|---|---|---|
| B1 | 1 | Åpne bidragsbehandlingen. Se på BPs saker og løpende bidrag. | Sakene på gammel ident er med. | Som før. |
| B2 | 2 | Privat avtale > Andre barn > legg til sak. | BPs sak blir funnet. | Som før. |
| B3 | 2 | Registrer ny søknad for BP i BiSys når det finnes en åpen behandling. | Varsel om åpen behandling vises. Forholdsmessig fordeling (FF) finner BPs andre saker. | Som før. |
| B4 | 2 | Fatt vedtak som gir opphør eller innkreving, med åpen FF-behandling for BP. | FF-behandlingen blir oppdatert. | Som før. |
| B5 | 2 | Beregning med samvær og tidligere bidrag fra BBM (T2). | Tidligere bidrag og samvær blir hentet. | Som før. |

### BiSys

| # | Pri | Steg | Identbytte: forventet | Vanlig person: forventet |
|---|---|---|---|---|
| X1 | 1 | Brukeroversikt, søk på BP med ny og med gammel ident. | Samme saker og roller for begge identene. | Som før. |
| X2 | 1 | Oppgaveliste: søk på BP (FNR). | Oppgaver på saken med gammel ident vises. | Som før. Søk på sak eller enhet uten person virker. |
| X3 | 2 | Opprett eller endre oppgave for BP (FNR) på saken. | Ingen feil om at personen ikke er i saken. | Som før. |
| X4 | 2 | Søknad: åpne søknadsbildet. | Antall saker for BP og BM teller med saker på gammel ident. | Som før. |
| X5 | 2 | Bidragsberegning: åpne, og trykk Oppfrisk opplysninger. | BPs andre saker er med. | Som før. |
| X6 | 2 | Bidragsberegning: hent samværsklasse for barnet (T2). | Samværsklassen blir funnet. | Som før. |
| X7 | 2 | Bidragsberegning: revurdering (bidragsprekk). | BPs saker er med. | Som før. |
| X8 | 2 | Opprett søknad med innkreving for barnet (T2). | Søknaden blir opprettet uten feil. | Som før. |
| X9 | 2 | Sum per sak (reskontro) fra Brukeroversikt. | Sakene på gammel ident vises. | Som før. |
| X10 | 1 | Bestill brev fra BiSys til BP med BPs nye ident som mottaker (Opprett forsendelse, Søk annen mottaker), og åpne brevet i Brevklient. | Brevet har BP som rolle. | Som før. |

### Flyter uten skjermbilde

Disse kjører i bakgrunnen. Sjekk resultatet i skjermbildet som er nevnt.

| # | Pri | Steg | Identbytte: forventet | Vanlig person: forventet |
|---|---|---|---|---|
| A1 | 2 | Fatt vedtak på saken der BP har byttet ident. Se på oppdraget i regnskap. | Vedtaket havner på det eksisterende oppdraget, nå med ny ident. Det blir ikke laget et nytt oppdrag. | Som før. |
| A2 | 2 | Kjør aldersjustering for saken (T2). | Barnet blir funnet og aldersjustert. | Som før. |
| A3 | 3 | Behandle søknaden i ny løsning. Se på oppgaven i BiSys. | Oppgavestatusen blir oppdatert. | Som før. |
| A4 | 3 | Reisekostnad (borger): BP logger inn med ny ident. | Eksisterende forespørsler vises. | Som før. |

## Feilsituasjoner

Systemene faller ikke lenger stille tilbake til én ident når bidrag-person svarer med feil. De viser feil i stedet for å vise for lite data.

| # | Situasjon | Forventet |
|---|---|---|
| E1 | Person som PDL ikke kjenner (11 siffer). Søk i Brukeroversikt og i mottakervalget i forsendelse. | Feilmelding, ikke en tom liste som ser riktig ut. |
| E2 | Samhandler eller organisasjonsnummer som mottaker. | Som før. Ingen oppslag mot bidrag-person. |

At bidrag-person er nede, testes av utviklerne, ikke i denne testen.

Får du en feilside, kan årsaken være at bidrag-person ikke svarer i Q2. Sjekk da om en annen person også gir feil, før du melder feil på endringen. Gir alle personer feil, er det bidrag-person.

## Steg som kan avvike

Stegene i J3, F3, S4, A3, B5 og X8 kan avvike fra skjermbildet. Si fra hvis et steg ikke finnes.
