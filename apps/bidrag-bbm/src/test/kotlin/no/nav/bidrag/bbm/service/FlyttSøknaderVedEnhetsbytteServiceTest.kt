package no.nav.bidrag.bbm.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.every
import io.mockk.mockkClass
import no.nav.bidrag.bbm.CommonTestRunner
import no.nav.bidrag.bbm.consumer.BidragSakConsumer
import no.nav.bidrag.bbm.persistence.bisys.repository.SøknadRepository
import no.nav.bidrag.bbm.utils.PERSONIDENT_BARN_1
import no.nav.bidrag.bbm.utils.SAKSNUMMER_1
import no.nav.bidrag.bbm.utils.opprettBlankett
import no.nav.bidrag.bbm.utils.opprettRolle
import no.nav.bidrag.bbm.utils.opprettSøknad
import no.nav.bidrag.bbm.utils.opprettSøknadslinje
import no.nav.bidrag.domene.enums.sak.Bidragssakstatus
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.organisasjon.Enhetsnummer
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.transport.sak.BidragssakDto
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.http.HttpStatus
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDate

class FlyttSøknaderVedEnhetsbytteServiceTest : CommonTestRunner() {
    @Autowired
    private lateinit var søknadRepository: SøknadRepository

    @Autowired
    @Qualifier("bisysTransactionManager")
    private lateinit var bisysTransactionManager: PlatformTransactionManager

    private val sakConsumer = mockkClass(BidragSakConsumer::class)
    private val meterRegistry = SimpleMeterRegistry()
    private val transactionTemplate by lazy { TransactionTemplate(bisysTransactionManager) }
    private val service by lazy {
        FlyttSøknaderVedEnhetsbytteService(
            sakConsumer,
            FlyttSøknaderTransaksjon(søknadRepository, meterRegistry),
        )
    }
    private val request = FlyttSøknaderVedEnhetsbytteRequest(SAKSNUMMER_1, setOf("4833"), "4806")

    @Test
    fun `flytter åpen FF-søknad`() {
        every { sakConsumer.hentSakUtenCache(SAKSNUMMER_1) } returns sak("4806")
        val søknad = lagreSøknad(opprettTestrolle(), søknadstype = søknadstyperFFKoder.first())

        transactionTemplate.executeWithoutResult { service.flytt(request) }

        testdataManager.hentSøknadMedId(søknad).shouldNotBeNull().behandlerenhet shouldBe "4806"
    }

    @Test
    fun `flytter åpen søknad utenfor gruppene BI OB og 18`() {
        every { sakConsumer.hentSakUtenCache(SAKSNUMMER_1) } returns sak("4806")
        val søknad = lagreSøknad(opprettTestrolle(), søknadsgruppekode = "FO")

        transactionTemplate.executeWithoutResult { service.flytt(request) }

        testdataManager.hentSøknadMedId(søknad).shouldNotBeNull().behandlerenhet shouldBe "4806"
    }

    @Test
    fun `flytter søknad når blankettens saksnummer matcher`() {
        every { sakConsumer.hentSakUtenCache(SAKSNUMMER_1) } returns sak("4806")
        val søknad = lagreSøknad(
            opprettTestrolle(),
            blankettSaksnummer = SAKSNUMMER_1,
            søknadSaksnummer = "7654321",
        )

        transactionTemplate.executeWithoutResult { service.flytt(request) }

        testdataManager.hentSøknadMedId(søknad).shouldNotBeNull().behandlerenhet shouldBe "4806"
    }

    @Test
    fun `flytter ikke søknad når bare søknadens saksnummer matcher`() {
        every { sakConsumer.hentSakUtenCache(SAKSNUMMER_1) } returns sak("4806")
        val søknad = lagreSøknad(
            opprettTestrolle(),
            blankettSaksnummer = "7654321",
            søknadSaksnummer = SAKSNUMMER_1,
        )

        transactionTemplate.executeWithoutResult { service.flytt(request) }

        testdataManager.hentSøknadMedId(søknad).shouldNotBeNull().behandlerenhet shouldBe "4833"
    }

    @Test
    fun `flytter ikke lukket søknad`() {
        every { sakConsumer.hentSakUtenCache(SAKSNUMMER_1) } returns sak("4806")
        val søknad = lagreSøknad(opprettTestrolle(), statuskode = "VF")

        transactionTemplate.executeWithoutResult { service.flytt(request) }

        testdataManager.hentSøknadMedId(søknad).shouldNotBeNull().behandlerenhet shouldBe "4833"
    }

    @Test
    fun `flytter ikke søknad på annen enhet`() {
        every { sakConsumer.hentSakUtenCache(SAKSNUMMER_1) } returns sak("4806")
        val søknad = lagreSøknad(opprettTestrolle(), behandlerenhet = "4100")

        transactionTemplate.executeWithoutResult { service.flytt(request) }

        testdataManager.hentSøknadMedId(søknad).shouldNotBeNull().behandlerenhet shouldBe "4100"
    }

    @Test
    fun `avviser soknadsflytting med 409 nar malsenheten ikke er eierfogd uten oppdatering`() {
        every { sakConsumer.hentSakUtenCache(SAKSNUMMER_1) } returns sak("4100")
        val søknad = lagreSøknad(opprettTestrolle())

        val exception = shouldThrow<ResponseStatusException> {
            transactionTemplate.executeWithoutResult { service.flytt(request) }
        }

        exception.statusCode shouldBe HttpStatus.CONFLICT
        testdataManager.hentSøknadMedId(søknad).shouldNotBeNull().behandlerenhet shouldBe "4833"
    }

    private fun opprettTestrolle() = testdataManager
        .lagreRoller(
            listOf(
                opprettRolle(
                    saksnummer = SAKSNUMMER_1,
                    fnr = PERSONIDENT_BARN_1,
                    rolletype = "BA",
                ),
            ),
        ).single().rolleid.shouldNotBeNull()

    private fun lagreSøknad(
        rolleId: Long,
        søknadsgruppekode: String = "BI",
        statuskode: String = "UB",
        behandlerenhet: String = "4833",
        søknadstype: String = "FA",
        blankettSaksnummer: String = SAKSNUMMER_1,
        søknadSaksnummer: String = SAKSNUMMER_1,
    ): Long {
        val blankett = testdataManager.lagreBlankettListe(
            listOf(opprettBlankett(saksnummer = blankettSaksnummer, søknadFraKode = "ET", søknadstype = søknadstype)),
        ).single()
        val søknad = testdataManager.lagreSøknadListe(
            listOf(
                opprettSøknad(
                    blankettid = blankett.blankettid.shouldNotBeNull(),
                    søknadsgruppekode = søknadsgruppekode,
                    saksnummer = søknadSaksnummer,
                    behanderenhet = behandlerenhet,
                ),
            ),
        ).single()
        testdataManager.lagreSøknadslinjeListe(
            listOf(
                opprettSøknadslinje(
                    søknadsid = søknad.søknadsid.shouldNotBeNull(),
                    rolleid = rolleId,
                    innbetaltBeløp = null,
                    søknadsstatuskode = statuskode,
                    gruppeKombinasjonskode = søknadsgruppekode,
                    saksnummer = søknadSaksnummer,
                ),
            ),
        )
        return søknad.søknadsid.shouldNotBeNull()
    }

    private fun sak(eierfogd: String) = BidragssakDto(
        eierfogd = Enhetsnummer(eierfogd),
        saksnummer = Saksnummer(SAKSNUMMER_1),
        saksstatus = Bidragssakstatus.IN,
        kategori = Sakskategori.NASJONAL,
        opprettetDato = LocalDate.parse("2026-01-01"),
        levdeAdskilt = false,
        ukjentPart = false,
    )
}
