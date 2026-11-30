# Copilot code review instructions for bidrag-backend

Copilot code review also reads `AGENTS.md`. It contains the shared rules for conventions, periods and amounts, security, performance and testing. This file only adds what is specific to review.

## How to write comments

- Write in clear, concise Norwegian bokmål. Keep code, identifiers, annotations and error messages unchanged.
- State **what** is wrong, **why** it matters (give a concrete failure scenario or input example), and **how** to fix it.
- Include a short code suggestion or `suggestion` block whenever the fix is concrete.
- Reference exact `path:line` when pointing to related code outside the commented line (e.g. callers, contracts, or other occurrences of the same issue).
- Avoid vague comments ("bør forbedres", "vurder å refaktorere") without a concrete reason and alternative.

Example:

> `vedtaksperiode.til` er eksklusiv, så `til.atEndOfMonth()` gir én måned for mye (f.eks. gir `til = 2025-04` sluttdato `2025-04-30` i stedet for `2025-03-31`).
> Bruk `vedtaksperiode.til?.minusMonths(1)?.atEndOfMonth()`. Samme mønster finnes i `AnnenMapper.kt:84`.

## What to look for, in priority order

The bugs that matter most here change what people pay or receive, or expose personal data. Comment on these first.

### 1. Critical

- **Personal data leaks:** PII (fnr, aktørId, names, addresses) outside `secureLogger`, including exception messages, error responses, or `${validatedValue}` in validation messages.
- **Missing access control:** missing `@Protected`/`@ProtectedWithClaims`, unjustified `@Unprotected`, or missing tilgangskontroll check on person/case data.
- **Wrong periods or amounts:** inclusive/exclusive `til`/`tom` mix-up, unhandled `til = null`, `BigDecimal` compared with `==`, or missing `RoundingMode`.
- **Secrets:** hardcoded credentials or committed `.env` files.
- **Data loss:** edited Flyway migration that has already run, destructive migration, or unguarded bulk `UPDATE`/`DELETE`.
- **Breaking contracts:** backward-incompatible REST or Kafka DTO changes in `bidrag-transport`/`bidrag-domene`.
- **Kafka:** swallowed errors or non-idempotent consumers.

### 2. Important

- **Performance:** N+1 queries, unbounded queries on large tables, remote calls inside `@Transactional`, or self-invocation of `@Transactional`/`@Cacheable`/`@Retryable`.
- **Tests:** new logic or bug fix without tests, deleted assertions, or `@Disabled`/`skipTests` without a reason.
- **Error handling:** swallowed exceptions or background jobs that drop failures.
- **Integrations:** new external clients, Kafka topic/serialization changes, or retry/circuit-breaker changes.
- **Architecture:** business logic in controllers/repositories, or divergence from the app's existing patterns.
- **Scope:** unrelated renames, refactoring, or reformatting outside the PR's goal.

### 3. Suggestion

- Only suggest readability or naming changes when they make the code clearly easier to understand or test. Show the rewritten code.

## Security fixes (CodeQL)

- Flag fixes that only add a boolean `require()`/`check()` or denylist without deriving a sanitized value (see `AGENTS.md`), or that silence an alert without addressing the untrusted input.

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
