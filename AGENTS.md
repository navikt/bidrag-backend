# AGENTS.md — bidrag-backend

Backend monorepo for Team Bidrag (Nav), which handles child-support cases.

- `apps/` contains the Spring Boot apps.
- `libs/bidrag-felles` and `libs/bidrag-beregn-felles` contain shared libraries.
- `.nais/<app>/` contains the Nais manifests.

These rules apply to every agent, including Copilot code review. An app can add its own `AGENTS.md` with extra rules. The nearest file takes precedence.

## Tech stack

- Kotlin (some Java), Java 25, Spring Boot 4, Maven
- JPA/Hibernate, Flyway, PostgreSQL, Kafka, Caffeine, `RestTemplate`
- Auth: Azure AD and TokenX through token-support (`@EnableJwtTokenValidation`, `@Protected`, `@ProtectedWithClaims`) and Texas
- Code style: ktlint `intellij_idea` (see `.editorconfig`). `mvn verify` fails on ktlint errors.
- Domain terms are Norwegian. Keep them in code: `stønad`, `vedtak`, `engangsbeløp`, `periode`, `grunnlag`.

## Build, lint and test

Run these from the repo root. `-pl` takes a module path from the root `pom.xml`.

```bash
mvn test -pl apps/<app> -am                     # Tests for one app and the modules it depends on
mvn verify -pl apps/<app> -am                   # Build, ktlint and tests
mvn antrun:run@ktlint-format -pl apps/<app>     # Fix ktlint errors automatically
mvn antrun:run@ktlint -pl apps/<app>            # Run ktlint only
```

Run `ktlint-format` before `verify` if you changed Kotlin files.

## Structure

```text
apps/<app>/                # Spring Boot apps
libs/bidrag-felles/        # Shared modules (bidrag-domene, bidrag-transport, bidrag-commons, feilhåndtering, ...)
libs/bidrag-beregn-felles/ # Shared calculation logic
.nais/<app>/               # Nais manifests and environment config (q1, q2, prod)
.github/workflows/         # One workflow per app: detect_changes → bygg_og_test → deploy_q1/q2/prod
```

## Conventions

- Keep changes small and focused. Don't rename, restructure or reformat working code that is outside the task.
- Follow the existing patterns in the app you are changing.
- Use guard clauses and `require`/`check`. Prefer `val`, data classes and null-safety to `!!`.
- Use constants or enums, not magic numbers or strings.
- Reuse helpers from `bidrag-commons` and `bidrag-domene` instead of copying them.
- Don't swallow errors. Throw a specific exception, use the app's existing error helpers (for example `ugyldigForespørsel(...)` in bidrag-behandling) or `bidrag-backend-feilhandtering`. Kafka listeners must let errors propagate so retries work.
- Don't commit commented-out code or a TODO without a Favro card.
- Put dependency versions as properties in the app's own `pom.xml`, not in the root POM.
- Flyway: never change a migration that has already run. Follow the app's existing version format.

```kotlin
// ❌ Swallows the error, and the caller can't tell that something failed
try {
    vedtakConsumer.hentVedtak(vedtaksid)
} catch (e: Exception) {
    log.error(e) { "Feil" }
    null
}

// ✅ Handles the expected case and lets other errors propagate
try {
    vedtakConsumer.hentVedtak(vedtaksid)
} catch (e: HttpClientErrorException.NotFound) {
    null
}
```

## Periods and amounts

Errors in periods and amounts change what people pay or receive. Be strict here.

- Check whether `til`/`tom` is inclusive or exclusive where the value comes from. Sources differ: a decision period's `til` is exclusive (the first month after the period), while a `tom` entered manually is inclusive (the last day of the period). Don't compare or mix them without converting.
- Treat `til = null` as an open period. Handle it explicitly in comparisons, overlaps and sorting.
- Compare `BigDecimal` values with `compareTo`, not `==`. `BigDecimal("1.0") == BigDecimal("1.00")` is `false`.
- Always set `RoundingMode` explicitly when you divide or round.

```kotlin
// vedtaksperiode.til is exclusive: til = 2025-04 means the period ends 2025-03-31

// ❌ Gives 2025-04-30: the period gets one month too many
val tom = vedtaksperiode.til?.atEndOfMonth()

// ✅ Gives 2025-03-31
val tom = vedtaksperiode.til?.minusMonths(1)?.atEndOfMonth()

// ❌ Depends on scale
if (beløp == BigDecimal.ZERO) return

// ✅
if (beløp.compareTo(BigDecimal.ZERO) == 0) return
```

## Security

- Don't put secrets, tokens or passwords in code, `application*.yaml`, tests or `.nais/*.yaml`. Secrets come from Nais/Azure.
- Personal data (fnr, aktørId, names, addresses) may only go to `secureLogger` (team-logs). It must never appear in regular logs, exception messages or error responses.
- Don't log tokens, headers or whole request/response bodies.
- Every controller needs `@Protected` or `@ProtectedWithClaims`. If you use `@Unprotected`, explain why in a comment. Access to person and case data must go through the tilgangskontroll check (for example `tilgangskontrollService.sjekkTilgangBehandling(...)`).
- Validate input on DTOs and Kafka payloads with `@Valid` and Jakarta constraints. Validation messages must not echo the input (`${validatedValue}`).
- SQL uses bind parameters, never string concatenation.
- CodeQL fixes: a boolean `require()` or a denylist is not a sanitizer. Derive a new value, for example `Regex(...).matchEntire(value)?.value`.
- Pin GitHub Actions to a commit SHA. Don't use `pull_request_target`.

```kotlin
// ❌ fnr in the regular log, and SQL built from input
log.info { "Henter stønad for $fnr" }
jdbcTemplate.query("SELECT * FROM stonad WHERE skyldner = '$fnr'", mapper)

// ✅
log.info { "Henter stønad for saksnummer=$saksnummer" }
secureLogger.info { "Henter stønad for $fnr" }
jdbcTemplate.query("SELECT * FROM stonad WHERE skyldner = ?", mapper, fnr)
```

## Performance

- Avoid N+1 queries: don't call a repository or `RestTemplate` inside `map`/`forEach`. Use fetch joins, `@EntityGraph` or batch lookups. Don't add `FetchType.EAGER` to collections.
- Don't make remote calls or send Kafka messages inside a long `@Transactional` method.
- `@Transactional`, `@Cacheable` and `@Retryable` have no effect when a method calls another method in the same class.
- Use paging or a limit on queries against large tables.
- Check the key and TTL on `@Cacheable`. A cache must never share one user's data with another user.
- Close streams and responses. Don't use `runBlocking` on request threads.

```kotlin
// ❌ One query per child
barn.map { grunnlagRepository.findByRolleId(it.id) }

// ✅ One query for all the children
grunnlagRepository.findAllByRolleIdIn(barn.map { it.id })
```

## Testing

- New logic and bug fixes need tests. Cover null, empty lists, overlapping and open periods (`til = null`) and boundary dates such as the first and last day of a month.
- Name tests in Norwegian with backticks and structure them as Given/When/Then.
- Use Kotest matchers (`shouldBe`, `shouldHaveSize`), not `assertTrue(x != null)`.
- Mock external services (WireMock, MockK). Don't mock domain logic.
- Tests must be independent and deterministic. Don't use `LocalDate.now()` without a fixed clock or a fixed date as input.
- Tools: JUnit 5, Kotest, MockK/mockito-kotlin, WireMock, H2/Testcontainers.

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

- Fill in every section of `.github/pull_request_template.md`. Link the Favro card and tick each checklist item, or explain why it doesn't apply.
- Write the PR title and description in Norwegian bokmål. Describe what the change solves for the user, not only which files changed.
- One PR per task. Put unrelated fixes in a separate PR.

## Boundaries

### ✅ Always

- Run the tests and ktlint for the modules you changed
- Validate all external input

### ⚠️ Ask first

- Changing authentication or authorization
- Adding a new dependency
- Changing the database schema
- Changing a REST or Kafka contract (DTOs in `bidrag-transport`/`bidrag-domene`)

### 🚫 Never

- Commit secrets or credentials
- Skip input validation at external boundaries
- Change a Flyway migration that has already run
