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
agents/                    # Fagspesifikke regler og eksempler for agenter
```

## Ufravikelige regler

- **Personopplysninger:** fnr, aktørId, navn og adresser skal kun til `secureLogger`, aldri til vanlige logger, unntak eller feilresponser.
- **Tilgangskontroll:** alle kontrollere skal ha `@Protected` eller `@ProtectedWithClaims` (begrunn `@Unprotected` i kommentar), og person-/saksdata skal sjekkes via tilgangskontroll.
- **Perioder og beløp:** skill mellom inklusiv `tom` og eksklusiv `til`, håndter `til = null` eksplisitt, sammenlign `BigDecimal` med `compareTo` og angi alltid `RoundingMode`.
- **SQL og inndata:** bruk bind-parametere i SQL og `@Valid` på DTO-er/Kafka-payloads uten `${validatedValue}` i feilmeldinger.
- **Feil og Flyway:** ikke svelg unntak (spesielt i Kafka-lyttere), og endre aldri en Flyway-migrasjon som allerede har kjørt.

## Dokumentasjon i `agents/`

Les relevante filer før du endrer kode eller gjennomgår en PR:

| Fil | Les når du ... |
|---|---|
| [agents/conventions.md](agents/conventions.md) | skriver eller endrer Kotlin-kode, feilhåndtering, `pom.xml` eller Flyway-migrasjoner |
| [agents/periods-and-amounts.md](agents/periods-and-amounts.md) | jobber med datoer, perioder (`til`/`tom`, `til = null`), `BigDecimal` eller avrunding |
| [agents/calculation.md](agents/calculation.md) | jobber med beregning, `sluttberegning`, stønadsperioder, periodisering eller grunnlagstrær |
| [agents/security.md](agents/security.md) | endrer logging, autentisering, tilgangskontroll, validering, SQL, CodeQL-funn eller GitHub Actions |
| [agents/performance.md](agents/performance.md) | skriver JPA-spørringer, `@Transactional`, `@Cacheable`, `@Retryable` eller kall i løkker |
| [agents/testing.md](agents/testing.md) | skriver eller oppdaterer tester |
| [agents/pull-requests.md](agents/pull-requests.md) | oppretter eller oppdaterer en pull request |

For filspesifikke mønstre, se også `.github/instructions/` (`kotlin-spring`, `testing-kotlin`, `database`, `docker`, `security-owasp`).

## Grenser

### Alltid

- Kjør tester og ktlint for modulene du har endret
- Valider all ekstern inndata

### Spør først

- Endre autentisering eller autorisasjon
- Legge til en ny avhengighet
- Endre databaseskjemaet
- Endre en REST- eller Kafka-kontrakt (DTO-er i `bidrag-transport`/`bidrag-domene`)

### Aldri

- Committe secrets eller påloggingsopplysninger
- Hoppe over inndatavalidering ved eksterne grenser
- Endre en Flyway-migrasjon som allerede har kjørt
