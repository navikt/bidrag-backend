package no.nav.bidrag.behandling.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkClass
import io.mockk.spyk
import io.mockk.verify
import no.nav.bidrag.behandling.async.BestillAsyncJobService
import no.nav.bidrag.behandling.async.dto.BehandlingHendelseBestilling
import no.nav.bidrag.behandling.consumer.BidragSakConsumer
import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.database.datamodell.Rolle
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordeling
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordelingRolle
import no.nav.bidrag.behandling.database.repository.BehandlingRepository
import no.nav.bidrag.behandling.utils.testdata.oppretteBehandling
import no.nav.bidrag.domene.enums.rolle.Rolletype
import no.nav.bidrag.domene.enums.sak.Bidragssakstatus
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.organisasjon.Enhetsnummer
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.transport.behandling.hendelse.BehandlingHendelseType
import no.nav.bidrag.transport.sak.BidragssakDto
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDate

class FlyttBehandlingerVedEnhetsbytteServiceTest {
    private val sakConsumer = mockkClass(BidragSakConsumer::class)
    private val repository = mockk<BehandlingRepository>()
    private val bestillAsyncJobService = mockk<BestillAsyncJobService>()
    private val behandlingService =
        spyk(
            BehandlingService(
                repository,
                mockk(),
                mockk(),
                mockk(),
                mockk(),
                mockk(),
                mockk(),
                mockk(),
                mockk(),
                bestillAsyncJobService = bestillAsyncJobService,
            ),
        )
    private val metrics = SimpleMeterRegistry()
    private val flytting = FlyttBehandlingerTransaksjon(repository, behandlingService, metrics)
    private val service = FlyttBehandlingerVedEnhetsbytteService(sakConsumer, flytting)
    private val request = FlyttBehandlingerVedEnhetsbytteRequest("1234567", setOf("4833"), "4806")

    @BeforeEach
    fun oppsett() {
        every { sakConsumer.hentSakUtenCache(request.saksnummer) } returns sak("4806")
        every { repository.finnÅpneBehandlingerForEnhetsbytte(request.saksnummer, request.fraEnheter) } returns emptyList()
        every { repository.finnÅpneBehandlingerMedFFRolleForSak(request.saksnummer) } returns emptyList()
        every { repository.findAllById(any()) } returns emptyList()
        every { repository.save(any()) } answers { firstArg() }
        every { bestillAsyncJobService.bestillHendelse(any()) } returns Unit
    }

    @Test
    fun `flytter åpen behandling på fra-enhet`() {
        val behandling = behandling()
        every { repository.finnÅpneBehandlingerForEnhetsbytte(request.saksnummer, request.fraEnheter) } returns listOf(behandling)

        service.flytt(request)

        behandling.behandlerEnhet shouldBe "4806"
        verify(exactly = 1) { behandlingService.lagreBehandling(behandling, forceSave = true) }
        verify(exactly = 1) {
            bestillAsyncJobService.bestillHendelse(
                BehandlingHendelseBestilling(behandling.id!!, BehandlingHendelseType.ENDRET),
            )
        }
    }

    @Test
    fun `bestiller ikke hendelse for uendret behandling`() {
        val behandling = behandling(enhet = "4806")
        every { repository.finnÅpneBehandlingerForEnhetsbytte(request.saksnummer, request.fraEnheter) } returns listOf(behandling)

        service.flytt(request)

        verify(exactly = 0) { bestillAsyncJobService.bestillHendelse(any()) }
    }

    @Test
    fun `flytter begge enheter for FF-hovedbehandling på saken`() {
        val behandling = behandling()
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true, overførtTilEnhet = "4833")
        every { repository.finnÅpneBehandlingerForEnhetsbytte(request.saksnummer, request.fraEnheter) } returns listOf(behandling)
        every { repository.finnÅpneBehandlingerMedFFRolleForSak(request.saksnummer) } returns listOf(1L)
        every { repository.findAllById(listOf(1L)) } returns listOf(behandling)

        service.flytt(request)

        behandling.behandlerEnhet shouldBe "4806"
        behandling.forholdsmessigFordeling?.overførtTilEnhet shouldBe "4806"
        verify(exactly = 1) { behandlingService.lagreBehandling(behandling, forceSave = true) }
    }

    @Test
    fun `flytter bare rollen på saken når FF-behandlingen hører til en annen sak`() {
        val behandling = behandling(saksnummer = "7654321")
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(overførtTilEnhet = "4833")
        val rolle = rolle(behandling, "1234567", 1)
        val annenRolle = rolle(behandling, "7654321", 2)
        behandling.roller.addAll(listOf(rolle, annenRolle))
        every { repository.finnÅpneBehandlingerMedFFRolleForSak(request.saksnummer) } returns listOf(1L)
        every { repository.findAllById(listOf(1L)) } returns listOf(behandling)

        service.flytt(request)

        behandling.behandlerEnhet shouldBe "4833"
        behandling.forholdsmessigFordeling?.overførtTilEnhet shouldBe "4833"
        rolle.forholdsmessigFordeling?.behandlerenhet shouldBe "4806"
        annenRolle.forholdsmessigFordeling?.behandlerenhet shouldBe "4833"
        verify(exactly = 1) { behandlingService.lagreBehandling(behandling, forceSave = true) }
        metrics.counter("bidrag.behandling.enhetsbytte", "resultat", "ff_rolle_flyttet").count() shouldBe 1.0
    }

    @Test
    fun `avviser når målenheten ikke er eierfogd`() {
        every { sakConsumer.hentSakUtenCache(request.saksnummer) } returns sak("4100")

        val exception = shouldThrow<ResponseStatusException> { service.flytt(request) }

        exception.statusCode shouldBe HttpStatus.CONFLICT
        verify(exactly = 0) { repository.finnÅpneBehandlingerForEnhetsbytte(any(), any()) }
        verify(exactly = 0) { behandlingService.lagreBehandling(any(), forceSave = true) }
    }

    private fun behandling(saksnummer: String = "1234567", enhet: String = "4833") = oppretteBehandling(id = 1).apply {
        this.saksnummer = saksnummer
        behandlerEnhet = enhet
    }

    private fun rolle(behandling: Behandling, saksnummer: String, id: Long) = Rolle(
        behandling = behandling,
        rolletype = Rolletype.BARN,
        ident = null,
        fødselsdato = LocalDate.parse("2010-01-01"),
        id = id,
        forholdsmessigFordeling = ForholdsmessigFordelingRolle(
            tilhørerSak = saksnummer,
            behandlerenhet = "4833",
            delAvOpprinneligBehandling = true,
            erRevurdering = false,
            bidragsmottaker = null,
        ),
    )

    private fun sak(eierfogd: String) = BidragssakDto(
        eierfogd = Enhetsnummer(eierfogd),
        saksnummer = Saksnummer("1234567"),
        saksstatus = Bidragssakstatus.IN,
        kategori = Sakskategori.NASJONAL,
        opprettetDato = LocalDate.parse("2026-01-01"),
        levdeAdskilt = false,
        ukjentPart = false,
    )
}
