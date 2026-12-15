package no.nav.bidrag.automatiskjobb.persistence.repository

import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import jakarta.persistence.EntityManager
import no.nav.bidrag.automatiskjobb.BidragAutomatiskJobb
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningAvvikData
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningResultatData
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.ValiderBeregningStatus
import no.nav.bidrag.automatiskjobb.service.ValiderBeregningPersistenceService
import no.nav.bidrag.commons.unleash.UnleashFeaturesProvider
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.security.token.support.spring.test.EnableMockOAuth2Server
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.transaction.annotation.Transactional
import org.testcontainers.postgresql.PostgreSQLContainer
import java.math.BigDecimal
import java.time.YearMonth

@Transactional
@DirtiesContext
@ActiveProfiles("test")
@EnableMockOAuth2Server
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(classes = [BidragAutomatiskJobb::class])
class ValiderBeregningRepositoryTest {
    companion object {
        private var postgreSqlDb =
            PostgreSQLContainer("postgres:latest").apply {
                withDatabaseName("bidrag-regnskap")
                withUsername("cloudsqliamuser")
                withPassword("admin")
                start()
            }

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url", postgreSqlDb::getJdbcUrl)
            registry.add("spring.datasource.username", postgreSqlDb::getUsername)
            registry.add("spring.datasource.password", postgreSqlDb::getPassword)
        }
    }

    @MockitoBean
    lateinit var unleashFeaturesProvider: UnleashFeaturesProvider

    @Autowired
    private lateinit var persistenceService: ValiderBeregningPersistenceService

    @Autowired
    private lateinit var validerBeregningRepository: ValiderBeregningRepository

    @Autowired
    private lateinit var entityManager: EntityManager

    @Test
    fun `skal lagre og lese avvik som jsonb med resultatVedtak og resultatNyBeregning`() {
        // Given
        val avvik = listOf(
            ValiderBeregningAvvikData(
                periode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 6)),
                saksnummer = "2300009",
                barnIdent = "22222222222",
                stønadstype = Stønadstype.BIDRAG,
                vedtaksidLøpendeBidrag = 55,
                løpendeBidrag = BigDecimal("3000.00"),
                resultatVedtak = ValiderBeregningResultatData(
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2,
                    beregnetTotalbidrag = BigDecimal("4200.00"),
                    evnesprekk = false,
                    beregnetBeløp = BigDecimal("4000.00"),
                ),
                resultatNyBeregning = ValiderBeregningResultatData(
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
                    beregnetTotalbidrag = BigDecimal("3500.00"),
                    evnesprekk = true,
                    beregnetBeløp = BigDecimal("3500.00"),
                ),
                beregnetTotalbidragDiff = BigDecimal("-700.00"),
                beregnetBeløpDiff = BigDecimal("-500.00"),
            ),
        )

        // When
        persistenceService.lagreResultat(
            vedtaksid = 100,
            saksnummer = "2400001",
            stønadstype = Stønadstype.BIDRAG,
            avvikListe = avvik,
        )
        entityManager.flush()
        entityManager.clear()

        // Then
        val lagret = validerBeregningRepository.findByVedtaksid(100)
        lagret.shouldNotBeNull()
        lagret.status shouldBe ValiderBeregningStatus.AVVIK
        lagret.stønadstype shouldBe Stønadstype.BIDRAG
        lagret.avvik.shouldHaveSize(1)
        lagret.avvik.first() shouldBe avvik.first()
        validerBeregningRepository.finnHøyesteVedtaksid() shouldBe 100
    }

    @Test
    fun `skal deserialisere avvik med null-felter og minimal jsonb`() {
        // Given
        val avvikMedNull = listOf(
            ValiderBeregningAvvikData(
                periode = ÅrMånedsperiode(YearMonth.of(2025, 1), null),
                saksnummer = "2300010",
                stønadstype = Stønadstype.BIDRAG,
                vedtaksidLøpendeBidrag = null,
                løpendeBidrag = BigDecimal("2500.00"),
                resultatVedtak = ValiderBeregningResultatData(samværsklasse = Samværsklasse.SAMVÆRSKLASSE_2),
                resultatNyBeregning = ValiderBeregningResultatData(),
            ),
        )
        persistenceService.lagreResultat(
            vedtaksid = 101,
            saksnummer = "2400002",
            stønadstype = Stønadstype.BIDRAG,
            avvikListe = avvikMedNull,
        )
        entityManager.createNativeQuery(
            """
            INSERT INTO valider_beregning (vedtaksid, saksnummer, status, avvik)
            VALUES (
                102,
                '2400003',
                'AVVIK',
                '[{"periode":{"fom":"2025-01","til":"2025-06"},"saksnummer":"2300011","resultatVedtak":{"samværsklasse":"SAMVÆRSKLASSE_2"}}]'::jsonb
            )
            """.trimIndent(),
        ).executeUpdate()
        entityManager.flush()
        entityManager.clear()

        // When
        val medNull = validerBeregningRepository.findByVedtaksid(101)
        val minimalRad = validerBeregningRepository.findByVedtaksid(102)

        // Then
        medNull.shouldNotBeNull()
        medNull.avvik shouldBe avvikMedNull
        minimalRad.shouldNotBeNull()
        minimalRad.avvik.shouldHaveSize(1)
        minimalRad.avvik.first().saksnummer shouldBe "2300011"
        minimalRad.avvik.first().stønadstype shouldBe null
        minimalRad.avvik.first().løpendeBidrag shouldBe null
        minimalRad.avvik.first().resultatVedtak.samværsklasse shouldBe Samværsklasse.SAMVÆRSKLASSE_2
    }
}
