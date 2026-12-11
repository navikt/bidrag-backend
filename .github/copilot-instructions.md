# Copilot-instruksjoner for kodegjennomgang i bidrag-backend

Copilot code review leser også `AGENTS.md`, som lenker videre til fellesregler for konvensjoner, perioder og beløp, sikkerhet, ytelse og testing i `agents/`. Denne filen legger bare til det som gjelder kodegjennomgang.

## Hvordan skrive kommentarer

- Skriv på klart og konsist bokmål. Behold kode, identifikatorer, annotasjoner og feilmeldinger uendret.
- Si **hva** som er feil, **hvorfor** det har betydning (gi et konkret feilscenario eller inndataeksempel), og **hvordan** det fikses.
- Ta med et kort kodeforslag eller en `suggestion`-blokk når fiksen er konkret.
- Referer til eksakt `path:line` når du peker til relatert kode utenfor den kommenterte linjen (for eksempel kallere, kontrakter eller andre forekomster av samme feil).
- Unngå vage kommentarer («bør forbedres», «vurder å refaktorere») uten en konkret grunn og et alternativ.

Eksempel:

> `vedtaksperiode.til` er eksklusiv, så `til.atEndOfMonth()` gir én måned for mye (f.eks. gir `til = 2025-04` sluttdato `2025-04-30` i stedet for `2025-03-31`).
> Bruk `vedtaksperiode.til?.minusMonths(1)?.atEndOfMonth()`. Samme mønster finnes i `AnnenMapper.kt:84`.

## Hva du skal se etter, i prioritert rekkefølge

Feilene som betyr mest her, endrer hva folk betaler eller mottar, eller eksponerer personopplysninger. Kommenter disse først.

### 1. Kritisk

- **Lekkasje av personopplysninger:** PII (fnr, aktørId, navn, adresser) utenfor `secureLogger`, inkludert i unntaksmeldinger, feilresponser eller `${validatedValue}` i valideringsmeldinger.
- **Manglende tilgangskontroll:** manglende `@Protected`/`@ProtectedWithClaims`, ubegrunnet `@Unprotected`, eller manglende tilgangskontroll på person- eller saksdata.
- **Feil i perioder eller beløp:** sammenblanding av inklusiv og eksklusiv `til`/`tom`, uhåndtert `til = null`, `BigDecimal` sammenlignet med `==`, eller manglende `RoundingMode`.
- **Hemmeligheter:** hardkodede påloggingsopplysninger eller innsjekkede `.env`-filer.
- **Datatap:** endret Flyway-migrasjon som allerede har kjørt, destruktiv migrasjon, eller usikret masse-`UPDATE`/`DELETE`.
- **Brudd på kontrakter:** bakoverinkompatible REST- eller Kafka-DTO-endringer i `bidrag-transport`/`bidrag-domene`.
- **Kafka:** svelgede feil eller ikke-idempotente konsumenter.

### 2. Viktig

- **Ytelse:** N+1-spørringer, ubegrensede spørringer mot store tabeller, eksterne kall inne i `@Transactional`, eller selvkall til `@Transactional`/`@Cacheable`/`@Retryable`.
- **Tester:** ny logikk eller bugfix uten tester, slettede assertions, eller `@Disabled`/`skipTests` uten begrunnelse.
- **Feilhåndtering:** svelgede unntak eller bakgrunnsjobber som mister feil.
- **Integrasjoner:** nye eksterne klienter, endringer i Kafka-topic eller serialisering, eller endringer i retry/circuit-breaker.
- **Arkitektur:** forretningslogikk i kontrollere eller repositories, eller avvik fra eksisterende mønstre i appen.
- **Omfang:** urelaterte navneendringer, refaktorering eller reformatering utenfor målet med PR-en.

### 3. Forslag

- Foreslå bare endringer i lesbarhet eller navngiving når de gjør koden tydelig enklere å forstå eller teste. Vis den omskrevne koden.

## Sikkerhetsfikser (CodeQL)

- Flagg fikser som bare legger til en boolsk `require()`/`check()` eller en nekteliste uten å utlede en sanert verdi (se `agents/security.md`), eller som demper et varsel uten å håndtere de upålitelige inndataene.

## Infrastruktur

Flagg disse endringene slik at en person sjekker dem.

**Nais (`.nais/**/*.yaml`):**

- Innkommende eller utgående regler i `accessPolicy`
- Nye secrets, scopes, `envFrom`-referanser eller miljøvariabler med `SECRET`, `TOKEN`, `CREDENTIAL` eller `PASSWORD` i navnet
- Konfigurasjon av `azure.application`, `tokenx` eller `idporten`
- Lavere CPU- eller minnegrenser, eller færre replikaer

**GitHub Actions (`.github/workflows/`):**

- Actions som ikke er pinnet til en commit-SHA (for eksempel `@v4` eller `@main`)
- `pull_request_target`-triggere
- Nye `permissions`, eller secrets brukt i nye steg
- Endrede deploy-mål eller miljøer, eller fjernede eller svekkede teststeg
- En ny app-workflow som ikke følger `detect_changes` → `bygg_og_test` → `deploy_q1`/`deploy_q2`/`deploy_prod`

**Annet:**

- CORS-endringer, spesielt `allowedOrigins` satt til `*`
- Endringer i token-håndtering (Azure AD, TokenX, ID-porten, Maskinporten)

## Ikke kommenter på

- Formatering eller importrekkefølge. ktlint sjekker dette i `mvn verify`.
- Norske domeneord i kode (`stønad`, `vedtak`, `beløp`). Ikke foreslå å oversette dem.
- Personlige stilpreferanser som ikke påvirker korrekthet, sikkerhet eller lesbarhet.
- Samme feil mer enn én gang. Kommenter første forekomst og nevn at det skjer flere steder.
