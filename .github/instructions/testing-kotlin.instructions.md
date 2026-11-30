---
name: Kotlin Testing
description: "Kotlin-spesifikke testmønstre for bidrag-backend: Kotest-matchers, Spring Kafka-testing, Testcontainers og MockOAuth2Server."
applyTo: "**/src/test/**/*.kt"
---

# Kotlin-testing (Kotest & JUnit 5)

Kotlin-spesifikke testmønstre for `bidrag-backend`: Kotest-matchers, MockK, Spring Kafka-testing, Testcontainers og MockOAuth2Server.

## Teststruktur

```kotlin
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class ServiceTest {
    companion object {
        @BeforeAll
        @JvmStatic
        fun setup() {
            // Oppsettskode
        }
    }

    @Test
    fun `skal behandle hendelse korrekt`() {
        // Given
        val input = createTestInput()

        // When
        val result = service.process(input)

        // Then
        result shouldBe expectedResult
        result.status shouldBe "completed"
    }
}
```

## Kotest-matchers

```kotlin
// Likhet
result shouldBe expected
result shouldNotBe unexpected

// Null-sjekker
result shouldNotBe null
nullableValue shouldBe null

// Collections
list.size shouldBe 3
list shouldContain item
list shouldContainAll listOf(item1, item2)

// Exceptions
shouldThrow<IllegalArgumentException> {
    service.processInvalid()
}

// Numeriske sammenligninger
value shouldBeGreaterThan 0
value shouldBeLessThanOrEqual 100
```

## MockK

```kotlin
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify

val repository = mockk<ResourceRepository>()

every { repository.findById(any()) } returns testEntity
val result = service.findById(id)

verify(exactly = 1) { repository.findById(id) }
```

## Testing av Kafka (Spring Kafka)

```kotlin
import org.springframework.kafka.test.context.EmbeddedKafka
import org.springframework.kafka.test.utils.KafkaTestUtils

@SpringBootTest
@EmbeddedKafka(partitions = 1, topics = ["mitt-topic"])
class EventHandlerTest {
    @Autowired
    private lateinit var kafkaTemplate: KafkaTemplate<String, String>

    @Test
    fun `skal publisere hendelse etter behandling`() {
        // Given
        kafkaTemplate.send("mitt-topic", "key", testMessage)

        val consumerProps = KafkaTestUtils.consumerProps("test-group", "true", embeddedKafka)
        val consumer = DefaultKafkaConsumerFactory<String, String>(consumerProps).createConsumer()
        embeddedKafka.consumeFromAnEmbeddedTopic(consumer, "mitt-topic")

        // When
        val record = KafkaTestUtils.getSingleRecord(consumer, "mitt-topic")

        // Then
        record.value() shouldBe expectedPayload
    }
}
```

## Testing med Testcontainers

```kotlin
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer

@Testcontainers
class RepositoryTest {
    companion object {
        @Container
        val postgres = PostgreSQLContainer("postgres:15").apply {
            withDatabaseName("testdb")
        }
    }

    private lateinit var dataSource: HikariDataSource
    private lateinit var repository: Repository

    @BeforeEach
    fun setup() {
        dataSource = HikariDataSource().apply {
            jdbcUrl = postgres.jdbcUrl
            username = postgres.username
            password = postgres.password
        }

        // Kjør migrasjoner
        Flyway.configure()
            .dataSource(dataSource)
            .load()
            .migrate()

        repository = RepositoryPostgres(dataSource)
    }

    @Test
    fun `skal lagre og hente entitet`() {
        // Given
        val entity = Entity(name = "test")

        // When
        val id = repository.save(entity)
        val retrieved = repository.findById(id)

        // Then
        retrieved shouldNotBe null
        retrieved?.name shouldBe "test"
    }
}
```

> Merk: Enkelte apper i dette repoet (f.eks. de som kobler mot Bisys/DB2) låser `testcontainers.version` til 1.x lokalt i sin `pom.xml` fordi root-BOM-en sin 2.x-versjon mangler DB2-modulen. På 1.x er pakken `org.testcontainers.containers.PostgreSQLContainer`. Sjekk appens egen `pom.xml` før du antar hvilken Testcontainers-API du kan bruke.

## Testing av autentisering (MockOAuth2Server)

```kotlin
import no.nav.security.mock.oauth2.MockOAuth2Server
import no.nav.security.token.support.spring.test.EnableMockOAuth2Server
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnableMockOAuth2Server
class AuthenticationTest {
    @Autowired
    private lateinit var mockOAuth2Server: MockOAuth2Server

    @Autowired
    private lateinit var restTemplate: TestRestTemplate

    @Test
    fun `skal autentisere med gyldig token`() {
        // Given
        val token = mockOAuth2Server.issueToken(
            issuerId = "azuread",
            subject = "test-user",
            claims = mapOf("preferred_username" to "test@nav.no"),
        )
        val headers = HttpHeaders().apply { setBearerAuth(token.serialize()) }

        // When
        val response = restTemplate.exchange(
            "/api/protected",
            HttpMethod.GET,
            HttpEntity<Void>(headers),
            String::class.java,
        )

        // Then
        response.statusCode shouldBe HttpStatus.OK
    }
}
```

## Kjøre tester

```bash
mvn test                       # Kjør tester for hele reactoren
mvn -pl apps/<app> -am test    # Kjør tester kun for én app (+ moduler den er avhengig av)
mvn verify                     # Inkluderer ktlint-sjekk
```
