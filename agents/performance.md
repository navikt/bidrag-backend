# Ytelse

Regler for databaseoppslag, transaksjoner, caching og trådbruk i `bidrag-backend`.

## Database og transaksjoner

- Unngå N+1-spørringer: ikke kall et repository eller `RestTemplate` inne i `map`/`forEach`. Bruk fetch joins, `@EntityGraph` eller batch-oppslag.
- Ikke legg `FetchType.EAGER` på samlinger.
- Ikke gjør eksterne kall eller send Kafka-meldinger inne i en lang `@Transactional`-metode.
- Bruk paginering eller en grense på spørringer mot store tabeller.

```kotlin
// ❌ Én spørring per barn
barn.map { grunnlagRepository.findByRolleId(it.id) }

// ✅ Én spørring for alle barna
grunnlagRepository.findAllByRolleIdIn(barn.map { it.id })
```

## Spring-proxies, caching og ressurser

- `@Transactional`, `@Cacheable` og `@Retryable` har ingen effekt når en metode kaller en annen metode i samme klasse.
- Sjekk nøkkel og TTL på `@Cacheable`. En cache må aldri dele én brukers data med en annen bruker.
- Lukk strømmer og responser.
- Ikke bruk `runBlocking` på request-tråder.
