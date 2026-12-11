# Perioder og beløp

Feil i perioder og beløp endrer hva folk betaler eller mottar. Vær streng her.

## Perioder

- Sjekk om `til`/`tom` er inklusiv eller eksklusiv der verdien kommer fra. Kildene varierer: en vedtaksperiodes `til` er eksklusiv (første måned etter perioden), mens en manuelt registrert `tom` er inklusiv (siste dag i perioden). Konverter før sammenligning eller sammenslåing.
- Behandle `til = null` som en åpen periode. Håndter det eksplisitt ved sammenligning, overlapp og sortering.

## Beløp

- Sammenlign `BigDecimal`-verdier med `compareTo`, ikke `==`. `BigDecimal("1.0") == BigDecimal("1.00")` gir `false`.
- Angi alltid `RoundingMode` eksplisitt når du deler eller runder av.

## Eksempler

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
