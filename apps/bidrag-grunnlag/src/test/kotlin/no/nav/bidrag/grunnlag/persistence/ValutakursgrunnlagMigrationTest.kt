package no.nav.bidrag.grunnlag.persistence

import io.kotest.matchers.shouldBe
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.math.BigDecimal
import java.time.LocalDateTime

@Testcontainers
class ValutakursgrunnlagMigrationTest {
    companion object {
        @Container
        @JvmStatic
        val postgres = PostgreSQLContainer("postgres:15-alpine")
            .withDatabaseName("grunnlag")
            .withUsername("cloudsqliamuser")
            .withPassword("migration-test")

        private lateinit var jdbc: JdbcTemplate

        @BeforeAll
        @JvmStatic
        fun migrer() {
            val dataSource = DriverManagerDataSource(postgres.jdbcUrl, postgres.username, postgres.password)
            val flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .load()

            flyway.migrate()
            assertTrue(flyway.info().applied().any { it.version?.version == "1.0.38" })
            assertEquals(0, flyway.migrate().migrationsExecuted)
            jdbc = JdbcTemplate(dataSource)
        }
    }

    @BeforeEach
    fun tømValutakursgrunnlag() {
        jdbc.execute("TRUNCATE TABLE valutakursgrunnlag RESTART IDENTITY")
    }

    @ParameterizedTest
    @CsvSource(
        "2025-01-01T00:00:00, 2025-07-01T00:00:00",
        "2025-07-01T00:00:00, 2026-01-01T00:00:00",
    )
    fun `hele halvår kan lagres med generert id og eksplisitte tidsstempler`(fra: LocalDateTime, til: LocalDateTime) {
        lagre(fra, til)

        assertEquals(1, jdbc.queryForObject("SELECT valutakursgrunnlag_id FROM valutakursgrunnlag", Int::class.java))
        assertEquals(
            1,
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM valutakursgrunnlag WHERE hentet_tidspunkt = ? AND oppdatert_tidspunkt = ?",
                Int::class.java,
                LocalDateTime.of(2025, 1, 1, 12, 0),
                LocalDateTime.of(2025, 1, 1, 12, 0),
            ),
        )
    }

    @Test
    fun `migrering åpner nyeste grunnlag per valuta og avslutter eldre ved neste startdato`() {
        // Given
        val dataSource = DriverManagerDataSource(postgres.jdbcUrl, postgres.username, postgres.password)
        val migrering = Flyway.configure()
            .dataSource(dataSource)
            .locations("classpath:db/migration")
            .schemas("valutakurs_periodetest")
            .target("1.0.39")
        migrering.load().migrate()
        val database = JdbcTemplate(dataSource)
        database.update(
            """
            INSERT INTO valutakurs_periodetest.valutakursgrunnlag (bruk_fra, bruk_til, basisvaluta, kvoteringsvaluta, status)
            VALUES ('2024-01-01', '2024-07-01', 'USD', 'NOK', 'OVERSTYRT'),
                   ('2025-01-01', '2025-07-01', 'USD', 'NOK', 'FEILET'),
                   ('2024-07-01', '2025-01-01', 'EUR', 'NOK', 'HENTET')
            """.trimIndent(),
        )

        // When
        migrering.target("1.0.40").load().migrate()

        // Then
        database.queryForObject(
            "SELECT bruk_til FROM valutakurs_periodetest.valutakursgrunnlag WHERE basisvaluta = 'USD' AND bruk_fra = '2024-01-01'",
            LocalDateTime::class.java,
        ) shouldBe LocalDateTime.of(2025, 1, 1, 0, 0)
        database.queryForObject(
            "SELECT COUNT(*) FROM valutakurs_periodetest.valutakursgrunnlag WHERE bruk_til IS NULL",
            Int::class.java,
        ) shouldBe 2
        database.queryForObject(
            "SELECT status FROM valutakurs_periodetest.valutakursgrunnlag WHERE basisvaluta = 'USD' AND bruk_fra = '2024-01-01'",
            String::class.java,
        ) shouldBe "OVERSTYRT"
        migrering.load().migrate().migrationsExecuted shouldBe 0
    }

    @Test
    fun `databasen tillater bare ett åpent grunnlag per valuta`() {
        // Given
        val januar = LocalDateTime.of(2025, 1, 1, 0, 0)
        lagre(fra = januar, til = null)

        // When / Then
        assertThrows<DataIntegrityViolationException> { lagre(fra = januar.plusMonths(6), til = null) }
        lagre(fra = januar.plusMonths(6), til = null, valuta = "EUR")
        jdbc.queryForObject("SELECT COUNT(*) FROM valutakursgrunnlag WHERE bruk_til IS NULL", Int::class.java) shouldBe 2
    }

    @Test
    fun `skal bruke false når feilet henting utelates ved innsetting`() {
        val fra = LocalDateTime.of(2025, 1, 1, 0, 0)

        val feiletHenting = jdbc.queryForObject(
            """
            INSERT INTO valutakursgrunnlag (bruk_fra, bruk_til, basisvaluta, kvoteringsvaluta, status)
            VALUES (?, ?, 'USD', 'NOK', 'HENTET')
            RETURNING feilet_henting
            """.trimIndent(),
            Boolean::class.java,
            fra,
            fra.plusMonths(6),
        )

        feiletHenting shouldBe false
    }

    @Test
    fun `skal bruke databasens tidspunkt når tidsstempler utelates ved innsetting`() {
        val fra = LocalDateTime.of(2025, 1, 1, 0, 0)

        val brukerStandardtidspunkt = jdbc.queryForObject(
            """
            INSERT INTO valutakursgrunnlag (bruk_fra, bruk_til, basisvaluta, kvoteringsvaluta, feilet_henting, status)
            VALUES (?, ?, 'USD', 'NOK', true, 'FEILET')
            RETURNING hentet_tidspunkt = LOCALTIMESTAMP AND oppdatert_tidspunkt = LOCALTIMESTAMP AND feilet_henting
            """.trimIndent(),
            Boolean::class.java,
            fra,
            fra.plusMonths(6),
        )

        brukerStandardtidspunkt shouldBe true
    }

    @Test
    fun `databasen endrer ikke tidsstempler ved oppdatering`() {
        lagre()
        val opprinnelig = LocalDateTime.of(2000, 1, 1, 0, 0)
        jdbc.update("UPDATE valutakursgrunnlag SET hentet_tidspunkt = ?, oppdatert_tidspunkt = ?, kurs = ?", opprinnelig, opprinnelig, BigDecimal("11"))

        val oppdatert = jdbc.queryForObject("SELECT oppdatert_tidspunkt FROM valutakursgrunnlag", java.sql.Timestamp::class.java)!!.toLocalDateTime()
        val hentet = jdbc.queryForObject("SELECT hentet_tidspunkt FROM valutakursgrunnlag", java.sql.Timestamp::class.java)!!.toLocalDateTime()
        assertEquals(opprinnelig, oppdatert)
        assertEquals(opprinnelig, hentet)
        assertEquals(BigDecimal("11.0000000000000000"), jdbc.queryForObject("SELECT kurs FROM valutakursgrunnlag", BigDecimal::class.java))
    }

    @ParameterizedTest
    @CsvSource(
        "2025-02-01T00:00:00, 2025-08-01T00:00:00",
        "2025-01-02T00:00:00, 2025-07-02T00:00:00",
        "2025-01-01T00:00:01, 2025-07-01T00:00:01",
        "2025-01-01T00:00:00, 2025-06-01T00:00:00",
        "2025-07-01T00:00:00, 2025-01-01T00:00:00",
    )
    fun `databasen overlater halvårsvalidering til applikasjonen`(fra: LocalDateTime, til: LocalDateTime) {
        lagre(fra, til)
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM valutakursgrunnlag", Int::class.java))
    }

    @Test
    fun `samme valuta og halvår kan ikke lagres to ganger`() {
        lagre()

        assertThrows<DataIntegrityViolationException> { lagre() }
        lagre(valuta = "EUR")
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM valutakursgrunnlag", Int::class.java))
    }

    @ParameterizedTest
    @CsvSource(
        "HENTET, ECB",
        "HENTET, NORGES_BANK",
        "OVERSTYRT, MANUELL",
        "FEILET,",
    )
    fun `gyldige statuser og kilder kan lagres`(status: String, kilde: String?) {
        lagre(status = status, kilde = kilde, kurs = if (status == "FEILET") null else BigDecimal("10.125"))
        assertEquals(status, jdbc.queryForObject("SELECT status FROM valutakursgrunnlag", String::class.java))
        assertEquals(kilde, jdbc.queryForObject("SELECT kilde FROM valutakursgrunnlag", String::class.java))
    }

    @ParameterizedTest
    @CsvSource("UKJENT, ECB", "HENTET, UKJENT")
    fun `databasen overlater status og kilde til applikasjonens enumtyper`(status: String, kilde: String) {
        lagre(status = status, kilde = kilde)
        assertEquals(status, jdbc.queryForObject("SELECT status FROM valutakursgrunnlag", String::class.java))
        assertEquals(kilde, jdbc.queryForObject("SELECT kilde FROM valutakursgrunnlag", String::class.java))
    }

    @Test
    fun `numeric kolonnen lagrer maksimal presisjon og avviser overløp`() {
        val maksimalKurs = BigDecimal("9999999999999999999999.9999999999999999")
        lagre(kurs = maksimalKurs)

        assertEquals(maksimalKurs, jdbc.queryForObject("SELECT kurs FROM valutakursgrunnlag", BigDecimal::class.java))
        assertThrows<DataIntegrityViolationException> { lagre(valuta = "EUR", kurs = BigDecimal("10000000000000000000000")) }
    }

    private fun lagre(
        fra: LocalDateTime = LocalDateTime.of(2025, 1, 1, 0, 0),
        til: LocalDateTime? = fra.plusMonths(6),
        valuta: String = "USD",
        status: String = "HENTET",
        kilde: String? = "ECB",
        kurs: BigDecimal? = BigDecimal("10.125"),
    ) {
        jdbc.update(
            """
            INSERT INTO valutakursgrunnlag (bruk_fra, bruk_til, basisvaluta, kvoteringsvaluta, status, kilde, kurs, multiplikator, feilet_henting, hentet_tidspunkt, oppdatert_tidspunkt)
            VALUES (?, ?, ?, 'NOK', ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            fra,
            til,
            valuta,
            status,
            kilde,
            kurs,
            if (kurs == null) null else 0,
            status == "FEILET",
            LocalDateTime.of(2025, 1, 1, 12, 0),
            LocalDateTime.of(2025, 1, 1, 12, 0),
        )
    }
}
