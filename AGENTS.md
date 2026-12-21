# AGENTS.md – bidrag-backend

Backend-monorepo for Team Bidrag (Nav), som håndterer barnebidragssaker.

- `apps/` inneholder Spring Boot-appene.
- `libs/bidrag-felles` og `libs/bidrag-beregn-felles` inneholder delte biblioteker.
- `.nais/<app>/` inneholder Nais-manifestene.

Disse reglene gjelder for alle agenter, inkludert Copilot code review. En app kan legge til sin egen `AGENTS.md` med ekstra regler. Den nærmeste filen har forrang.

## Teknologistack

- Kotlin (noe Java), Java 25, Spring Boot 4, Maven
- JPA/Hibernate, Flyway, PostgreSQL, Kafka, Caffeine, `RestTemplate`
- Autentisering: Azure AD og TokenX via token-support (`@EnableJwtTokenValidation`, `@Protected`, `@ProtectedWithClaims`) og Texas
- Kodestil: ktlint `intellij_idea` (se `.editorconfig`). `mvn verify` feiler ved ktlint-feil.
- Domeneord er på norsk. Behold dem i koden: `stønad`, `vedtak`, `engangsbeløp`, `periode`, `grunnlag`.

## Bygg, lint og test

Kjør disse fra roten av repoet. `-pl` tar en modulsti fra rot-`pom.xml`.

```bash
mvn test -pl apps/<app> -am                     # Tester for én app og modulene den avhenger av
mvn verify -pl apps/<app> -am                   # Bygg, ktlint og tester
mvn antrun:run@ktlint-format -pl apps/<app>     # Fiks ktlint-feil automatisk
mvn antrun:run@ktlint -pl apps/<app>            # Kjør kun ktlint
```

Kjør `ktlint-format` før `verify` hvis du har endret Kotlin-filer.

## Struktur

```text
apps/<app>/                # Spring Boot-apper
libs/bidrag-felles/        # Delte moduler (bidrag-domene, bidrag-transport, bidrag-commons, feilhåndtering, ...)
libs/bidrag-beregn-felles/ # Delt beregningslogikk
.nais/<app>/               # Nais-manifester og miljøkonfigurasjon (q1, q2, prod)
.github/workflows/         # Én workflow per app: detect_changes → bygg_og_test → deploy_q1/q2/prod
```

## Konvensjoner

- Hold endringer små og avgrensede. Ikke endre navn på, omstrukturer eller reformater fungerende kode utenfor oppgaven.
- Følg eksisterende mønstre i appen du endrer.
- Bruk guard clauses og `require`/`check`. Foretrekk `val`, data classes og null-sikkerhet fremfor `!!`.
- Bruk konstanter eller enums, ikke magiske tall eller strenger.
- Gjenbruk hjelpefunksjoner fra `bidrag-commons` og `bidrag-domene` i stedet for å kopiere dem.
- Ikke svelg feil. Kast et spesifikt unntak, bruk appens eksisterende feilhjelpere (for eksempel `ugyldigForespørsel(...)` i bidrag-behandling) eller `bidrag-backend-feilhandtering`. Kafka-lyttere må la feil propagere slik at retry fungerer.
- Ikke commit utkommentert kode eller TODO-er uten et Favro-kort.
- Legg avhengighetsversjoner som properties i appens egen `pom.xml`, ikke i rot-POM-en.
- Flyway: endre aldri en migrasjon som allerede har kjørt. Følg appens eksisterende versjonsformat.

```kotlin
// ❌ Svelger feilen, og kalleren ser ikke at noe gikk galt
try {
    vedtakConsumer.hentVedtak(vedtaksid)
} catch (e: Exception) {
    log.error(e) { "Feil" }
    null
}

// ✅ Håndterer det forventede tilfellet og lar andre feil propagere
try {
    vedtakConsumer.hentVedtak(vedtaksid)
} catch (e: HttpClientErrorException.NotFound) {
    null
}
```

## Perioder og beløp

Feil i perioder og beløp endrer hva folk betaler eller mottar. Vær streng her.

- Sjekk om `til`/`tom` er inklusiv eller eksklusiv der verdien kommer fra. Kildene varierer: en vedtaksperiodes `til` er eksklusiv (første måned etter perioden), mens en manuelt registrert `tom` er inklusiv (siste dag i perioden). Ikke sammenlign eller bland dem uten å konvertere.
- Behandle `til = null` som en åpen periode. Håndter det eksplisitt ved sammenligning, overlapp og sortering.
- Sammenlign `BigDecimal`-verdier med `compareTo`, ikke `==`. `BigDecimal("1.0") == BigDecimal("1.00")` gir `false`.
- Angi alltid `RoundingMode` eksplisitt når du deler eller runder av.

```kotlin
// vedtaksperiode.til er eksklusiv: til = 2025-04 betyr at perioden slutter 2025-03-31

// ❌ Gir 2025-04-30: perioden får én måned for mye
val tom = vedtaksperiode.til?.atEndOfMonth()

// ✅ Gir 2025-03-31
val tom = vedtaksperiode.til?.minusMonths(1)?.atEndOfMonth()

// ❌ Avhenger av skala
if (beløp == BigDecimal.ZERO) return

// ✅
if (beløp.compareTo(BigDecimal.ZERO) == 0) return
```

## Sikkerhet

- Ikke legg secrets, tokens eller passord i kode, `application*.yaml`, tester eller `.nais/*.yaml`. Secrets kommer fra Nais/Azure.
- Personopplysninger (fnr, aktørId, navn, adresser) skal kun til `secureLogger` (team-logs). De må aldri havne i vanlige logger, unntaksmeldinger eller feilresponser.
- Ikke logg tokens, headere eller hele request-/response-bodies.
- Alle kontrollere skal ha `@Protected` eller `@ProtectedWithClaims`. Hvis du bruker `@Unprotected`, forklar hvorfor i en kommentar. Tilgang til person- og saksdata må gå gjennom tilgangskontroll (for eksempel `tilgangskontrollService.sjekkTilgangBehandling(...)`).
- Valider inndata på DTO-er og Kafka-payloads med `@Valid` og Jakarta-constraints. Valideringsmeldinger må ikke gjenta inndataene (`${validatedValue}`).
- SQL skal bruke bind-parametere, aldri strengkonkatenasjon.
- CodeQL-fikser: en boolsk `require()` eller en nekteliste sanerer ikke inndata. Utled en ny verdi, for eksempel `Regex(...).matchEntire(value)?.value`.
- Pinn GitHub Actions til en commit-SHA. Ikke bruk `pull_request_target`.

```kotlin
// ❌ fnr i vanlig logg, og SQL bygget fra inndata
log.info { "Henter stønad for $fnr" }
jdbcTemplate.query("SELECT * FROM stonad WHERE skyldner = '$fnr'", mapper)

// ✅
log.info { "Henter stønad for saksnummer=$saksnummer" }
secureLogger.info { "Henter stønad for $fnr" }
jdbcTemplate.query("SELECT * FROM stonad WHERE skyldner = ?", mapper, fnr)
```

## Ytelse

- Unngå N+1-spørringer: ikke kall et repository eller `RestTemplate` inne i `map`/`forEach`. Bruk fetch joins, `@EntityGraph` eller batch-oppslag. Ikke legg `FetchType.EAGER` på samlinger.
- Ikke gjør eksterne kall eller send Kafka-meldinger inne i en lang `@Transactional`-metode.
- `@Transactional`, `@Cacheable` og `@Retryable` har ingen effekt når en metode kaller en annen metode i samme klasse.
- Bruk paginering eller en grense på spørringer mot store tabeller.
- Sjekk nøkkel og TTL på `@Cacheable`. En cache må aldri dele én brukers data med en annen bruker.
- Lukk strømmer og responser. Ikke bruk `runBlocking` på request-tråder.

```kotlin
// ❌ Én spørring per barn
barn.map { grunnlagRepository.findByRolleId(it.id) }

// ✅ Én spørring for alle barna
grunnlagRepository.findAllByRolleIdIn(barn.map { it.id })
```

## Testing

- Ny logikk og bugfikser skal ha tester. Dekk `null`, tomme lister, overlappende og åpne perioder (`til = null`) og grensedatoer som første og siste dag i en måned.
- Gi tester norske navn med backticks og strukturer dem som Given/When/Then.
- Bruk Kotest-matchere (`shouldBe`, `shouldHaveSize`), ikke `assertTrue(x != null)`.
- Mock eksterne tjenester (WireMock, MockK). Ikke mock domenelogikk.
- Tester må være uavhengige og deterministiske. Ikke bruk `LocalDate.now()` uten en fast klokke eller en fast dato som inndata.
- Verktøy: JUnit 5, Kotest, MockK/mockito-kotlin, WireMock, H2/Testcontainers.

```kotlin
@Test
fun `skal returnere tom liste når stønad mangler`() {
    // Given
    every { stønadRepository.finnStønad(any()) } returns null

    // When
    val perioder = stønadService.hentPerioder(saksnummer)

    // Then
    perioder.shouldBeEmpty()
}
```

## Pull requests

- Fyll ut alle seksjoner i `.github/pull_request_template.md`. Lenk til Favro-kortet og kryss av hvert punkt i sjekklisten, eller forklar hvorfor det ikke gjelder.
- Skriv PR-tittel og beskrivelse på norsk bokmål. Beskriv hva endringen løser for brukeren, ikke bare hvilke filer som er endret.
- Én PR per oppgave. Legg urelaterte fikser i en egen PR.

## Grenser

### ✅ Alltid

- Kjør tester og ktlint for modulene du har endret
- Valider all ekstern inndata

### ⚠️ Spør først

- Endre autentisering eller autorisasjon
- Legge til en ny avhengighet
- Endre databaseskjemaet
- Endre en REST- eller Kafka-kontrakt (DTO-er i `bidrag-transport`/`bidrag-domene`)

### 🚫 Aldri

- Committe secrets eller påloggingsopplysninger
- Hoppe over inndatavalidering ved eksterne grenser
- Endre en Flyway-migrasjon som allerede har kjørt
