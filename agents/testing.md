# Testing

Testkrav og mønstre for `bidrag-backend`. For oppsett av Testcontainers, Spring Kafka-testing og `MockOAuth2Server`, les `.github/instructions/testing-kotlin.instructions.md`.

## Krav

- Ny logikk og bugfikser skal ha tester. Dekk `null`, tomme lister, overlappende og åpne perioder (`til = null`) og grensedatoer som første og siste dag i en måned.
- Gi tester norske navn med backticks og strukturer dem som Given/When/Then.
- Bruk Kotest-matchere (`shouldBe`, `shouldHaveSize`), ikke `assertTrue(x != null)`.
- Mock eksterne tjenester (WireMock, MockK). Ikke mock domenelogikk.
- Tester må være uavhengige og deterministiske. Ikke bruk `LocalDate.now()` uten en fast klokke eller en fast dato som inndata.
- Verktøy: JUnit 5, Kotest, MockK/mockito-kotlin, WireMock, H2/Testcontainers.

## Eksempel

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
