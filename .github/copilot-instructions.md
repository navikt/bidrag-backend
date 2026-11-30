# Copilot code review instructions for bidrag-backend

Copilot code review also reads `AGENTS.md`. It contains the shared rules for conventions, periods and amounts, security, performance and testing. This file only adds what is specific to review.

## Language

- Write all review comments in Norwegian bokmål.
- Keep code, identifiers, annotations and error messages from the code unchanged.

## What to look for, in priority order

The bugs that matter most here change what people pay or receive, or expose personal data. Comment on these first.

### 1. Critical

- **Personal data leaks:** fnr, aktørId, names or addresses in regular logs, exception messages, error responses or validation messages (`${validatedValue}`). Personal data may only go to `secureLogger`.
- **Missing access control:** a new or changed endpoint without `@Protected`/`@ProtectedWithClaims`, `@Unprotected` without justification, or person or case data returned without a tilgangskontroll check.
- **Wrong periods or amounts:** inclusive and exclusive `til`/`tom` mixed up, `til = null` not handled, `BigDecimal` compared with `==`, or rounding without an explicit `RoundingMode`.
- **Secrets:** hardcoded tokens, passwords or keys, or a committed `.env` file.
- **Data loss:** a change to a Flyway migration that has already run, a destructive migration, or a bulk `UPDATE`/`DELETE` without a guard.
- **Breaking contracts:** changes to REST or Kafka DTOs in `bidrag-transport`/`bidrag-domene` that the consumers aren't ready for.
- **Kafka:** a consumer that swallows errors or isn't idempotent when the same message arrives twice.

### 2. Important

- **Performance:** N+1 queries, queries without a limit on large tables, remote calls inside `@Transactional`, and self-invocation of `@Transactional`/`@Cacheable`/`@Retryable`.
- **Tests:** new logic or a bug fix without a test, deleted assertions, or `@Disabled`/`skipTests` without a reason.
- **Error handling:** a `catch` that swallows the error, or a background job that loses the error.
- **Integrations:** new external clients, changes to a Kafka topic or serialization, or changes to retry and circuit breaker settings.
- **Architecture:** business logic in a controller or repository, or code that departs from the app's existing patterns.
- **Scope:** renames, refactoring or reformatting that has nothing to do with the PR's stated goal.

### 3. Suggestion

- Only suggest readability or naming changes when they make the code clearly easier to understand or test. Show the rewritten code.

```kotlin
// Before
if (periode.fom != null && periode.til != null && periode.fom.isBefore(periode.til) && beløp > BigDecimal.ZERO) {
    lagrePeriode(periode, beløp)
} else {
    throw IllegalArgumentException("Ugyldig periode")
}

// After: the validation gets a name and can be tested on its own
fun Periode.erGyldig(): Boolean = fom != null && til != null && fom.isBefore(til)

require(periode.erGyldig() && beløp > BigDecimal.ZERO) { "Ugyldig periode" }
lagrePeriode(periode, beløp)
```

## Security fixes (CodeQL)

- A boolean `require()`/`check()` with `.matches()`, or a denylist such as `!contains("..")`, is not a sanitizer. CodeQL keeps tracking the original value. Expect a new value derived from the validation.
- Flag fixes that tighten validation just enough to silence the alert without dealing with the untrusted input.

```kotlin
// ❌ CodeQL still treats `filnavn` as tainted
require(filnavn.matches(GYLDIG_FILNAVN))
lesFil(filnavn)

// ✅ The validated value is a new value
val gyldigFilnavn = GYLDIG_FILNAVN.matchEntire(filnavn)?.value ?: ugyldigForespørsel("Ugyldig filnavn")
lesFil(gyldigFilnavn)
```

## Infrastructure

Flag these changes so a person checks them.

**Nais (`.nais/**/*.yaml`):**

- `accessPolicy` inbound or outbound rules
- New secrets, scopes, `envFrom` references or environment variables with `SECRET`, `TOKEN`, `CREDENTIAL` or `PASSWORD` in the name
- `azure.application`, `tokenx` or `idporten` configuration
- Lower CPU or memory limits, or fewer replicas

**GitHub Actions (`.github/workflows/`):**

- Actions not pinned to a commit SHA (for example `@v4` or `@main`)
- `pull_request_target` triggers
- New `permissions`, or secrets used in new steps
- Changed deploy targets or environments, or removed or weakened test steps
- A new app workflow that doesn't follow `detect_changes` → `bygg_og_test` → `deploy_q1`/`deploy_q2`/`deploy_prod`

**Other:**

- CORS changes, especially `allowedOrigins` set to `*`
- Changes to token handling (Azure AD, TokenX, ID-porten, Maskinporten)

## Don't comment on

- Formatting or import order. ktlint checks this in `mvn verify`.
- Norwegian domain terms in code (`stønad`, `vedtak`, `beløp`). Don't suggest translating them.
- Personal style preferences that don't affect correctness, security or readability.
- The same issue more than once. Comment on the first occurrence and mention that it happens elsewhere.
