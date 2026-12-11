# Konvensjoner

Felles kodestil, feilhåndtering og byggdisiplin for `bidrag-backend`. For Spring Boot-lagmønstre (controller, service, repository), les `.github/instructions/kotlin-spring.instructions.md`.

## Endringsomfang og stil

- Hold endringer små og avgrensede. Ikke endre navn på, omstrukturer eller reformater fungerende kode utenfor oppgaven.
- Følg eksisterende mønstre i appen du endrer.
- Behold norske domeneord i koden (`stønad`, `vedtak`, `engangsbeløp`, `periode`, `grunnlag`).
- Bruk guard clauses og `require`/`check`. Foretrekk `val`, data classes og null-sikkerhet fremfor `!!`.
- Bruk konstanter eller enums i stedet for magiske tall eller strenger.
- Gjenbruk hjelpefunksjoner fra `bidrag-commons` og `bidrag-domene` i stedet for å kopiere dem.
- Ikke commit utkommentert kode eller TODO-er uten et Favro-kort.

## Feilhåndtering

Ikke svelg feil. Kast et spesifikt unntak, bruk appens eksisterende feilhjelpere (for eksempel `ugyldigForespørsel(...)` i `bidrag-behandling`) eller `bidrag-backend-feilhandtering`. Kafka-lyttere må la feil propagere slik at retry fungerer.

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

## Maven og Flyway

- Legg avhengighetsversjoner som properties i appens egen `pom.xml`, ikke i rot-POM-en.
- Endre aldri en Flyway-migrasjon som allerede har kjørt. Følg appens eksisterende versjonsformat (se `.github/instructions/database.instructions.md`).
