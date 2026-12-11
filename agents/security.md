# Sikkerhet

Sikkerhetsregler for kode, autentisering, logging og CI i `bidrag-backend`. Se også `.github/instructions/security-owasp.instructions.md` for generelle OWASP-prinsipper.

## Secrets og personopplysninger

- Ikke legg secrets, tokens eller passord i kode, `application*.yaml`, tester eller `.nais/*.yaml`. Secrets kommer fra Nais/Azure.
- Personopplysninger (fnr, aktørId, navn, adresser) skal bare til `secureLogger` (team-logs). De må aldri havne i vanlige logger, unntaksmeldinger eller feilresponser.
- Ikke logg tokens, headere eller hele request-/response-bodies.

## Autentisering og tilgangskontroll

- Alle kontrollere skal ha `@Protected` eller `@ProtectedWithClaims`. Hvis du bruker `@Unprotected`, begrunn det i en kommentar.
- Tilgang til person- og saksdata skal gå gjennom tilgangskontroll (for eksempel `tilgangskontrollService.sjekkTilgangBehandling(...)`).

## Inndata, SQL og CodeQL

- Valider inndata på DTO-er og Kafka-payloads med `@Valid` og Jakarta-constraints. Valideringsmeldinger må ikke gjenta inndataene (`${validatedValue}`).
- Bruk bind-parametere i SQL, aldri strengkonkatenasjon.
- CodeQL-fikser: en boolsk `require()` eller en nekteliste sanerer ikke inndata. Utled en ny verdi, for eksempel `Regex(...).matchEntire(value)?.value`.

```kotlin
// ❌ fnr i vanlig logg, og SQL bygget fra inndata
log.info { "Henter stønad for $fnr" }
jdbcTemplate.query("SELECT * FROM stonad WHERE skyldner = '$fnr'", mapper)

// ✅
log.info { "Henter stønad for saksnummer=$saksnummer" }
secureLogger.info { "Henter stønad for $fnr" }
jdbcTemplate.query("SELECT * FROM stonad WHERE skyldner = ?", mapper, fnr)
```

## GitHub Actions

- Pinn GitHub Actions til en commit-SHA.
- Ikke bruk `pull_request_target`.
