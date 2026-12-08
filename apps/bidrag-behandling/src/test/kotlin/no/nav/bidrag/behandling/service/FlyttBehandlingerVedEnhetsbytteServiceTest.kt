package no.nav.bidrag.behandling.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkClass
import io.mockk.spyk
import io.mockk.verify
import io.mockk.verifyOrder
import no.nav.bidrag.behandling.async.BestillAsyncJobService
import no.nav.bidrag.behandling.async.dto.BehandlingHendelseBestilling
import no.nav.bidrag.behandling.consumer.BidragSakConsumer
import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.database.datamodell.Rolle
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordeling
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordelingRolle
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordelingSøknadBarn
import no.nav.bidrag.behandling.database.repository.BehandlingRepository
import no.nav.bidrag.behandling.utils.testdata.oppretteBehandling
import no.nav.bidrag.domene.enums.behandling.Behandlingstatus
import no.nav.bidrag.domene.enums.rolle.Rolletype
import no.nav.bidrag.domene.enums.rolle.SøktAvType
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
        every { repository.finnÅpneBehandlingerForEnhetsbytte(request.saksnummer) } returns emptyList()
        every { repository.låsBehandlingForOppdatering(any()) } returns emptyList()
        every { repository.tømPersistenceContext() } returns Unit
        every { repository.findAllById(any()) } returns emptyList()
        every { repository.save(any()) } answers { firstArg() }
        every { bestillAsyncJobService.bestillHendelse(any()) } returns Unit
    }

    @Test
    fun `flytter åpen behandling på fra-enhet`() {
        val behandling = behandling()
        returnKandidat(behandling)

        service.flytt(request)

        behandling.behandlerEnhet shouldBe "4806"
        verify(exactly = 1) { behandlingService.lagreBehandling(behandling, forceSave = true) }
        verifyOrder {
            repository.låsBehandlingForOppdatering(behandling.id!!)
            repository.tømPersistenceContext()
            repository.findAllById(listOf(behandling.id!!))
        }
        verify(exactly = 1) {
            bestillAsyncJobService.bestillHendelse(
                BehandlingHendelseBestilling(behandling.id!!, BehandlingHendelseType.ENDRET),
            )
        }
    }

    @Test
    fun `bestiller ikke hendelse for uendret behandling`() {
        val behandling = behandling(enhet = "4806")
        returnKandidat(behandling)

        service.flytt(request)

        verify(exactly = 0) { bestillAsyncJobService.bestillHendelse(any()) }
    }

    @Test
    fun `flytter ikke kandidat på annen enhet`() {
        val behandling = behandling(enhet = "9999")
        val rolle = rolle(behandling, request.saksnummer, 1).apply {
            forholdsmessigFordeling = forholdsmessigFordeling!!.copy(
                behandlerenhet = "9999",
                søknader = mutableSetOf(søknad(request.saksnummer, "9999")),
            )
        }
        behandling.roller.add(rolle)
        returnKandidat(behandling)

        service.flytt(request)

        behandling.behandlerEnhet shouldBe "9999"
        rolle.forholdsmessigFordeling?.behandlerenhet shouldBe "9999"
        rolle.forholdsmessigFordeling?.søknader?.single()?.enhet shouldBe "9999"
        verify(exactly = 0) { behandlingService.lagreBehandling(any(), forceSave = true) }
        verify(exactly = 0) { bestillAsyncJobService.bestillHendelse(any()) }
    }

    @Test
    fun `flytter begge enheter for FF-hovedbehandling på saken`() {
        val behandling = behandling()
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true, overførtTilEnhet = "4833")
        returnKandidat(behandling)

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
        returnKandidat(behandling)

        service.flytt(request)

        behandling.behandlerEnhet shouldBe "4833"
        behandling.forholdsmessigFordeling?.overførtTilEnhet shouldBe "4833"
        rolle.forholdsmessigFordeling?.behandlerenhet shouldBe "4806"
        annenRolle.forholdsmessigFordeling?.behandlerenhet shouldBe "4833"
        verify(exactly = 1) { behandlingService.lagreBehandling(behandling, forceSave = true) }
        metrics.counter("bidrag.behandling.enhetsbytte", "resultat", "ff_rolle_flyttet").count() shouldBe 1.0
    }

    @Test
    fun `oppdaterer åpne FF-søknader for saken og lar avsluttede og andre saker være uendret`() {
        val behandling = behandling(saksnummer = "7654321")
        val åpenSøknad = søknad("1234567", "4833")
        val avsluttetSøknad = søknad("1234567", "4833", Behandlingstatus.VEDTAK_FATTET)
        val søknadPåAnnenSak = søknad("7654321", "4833")
        val rolle = rolle(behandling, "1234567", 1).apply {
            forholdsmessigFordeling =
                forholdsmessigFordeling!!.copy(
                    søknader = mutableSetOf(åpenSøknad, avsluttetSøknad, søknadPåAnnenSak),
                )
        }
        behandling.roller.add(rolle)
        returnKandidat(behandling)

        service.flytt(request)

        val søknader = rolle.forholdsmessigFordeling!!.søknader.associateBy { it.saksnummer to it.status }
        søknader["1234567" to null]?.enhet shouldBe "4806"
        søknader["1234567" to Behandlingstatus.VEDTAK_FATTET]?.enhet shouldBe "4833"
        søknader["7654321" to null]?.enhet shouldBe "4833"
        verify(exactly = 1) { behandlingService.lagreBehandling(behandling, forceSave = true) }
    }

    @Test
    fun `oppdaterer ikke behandling som ikke lenger er åpen kandidat etter låsing`() {
        val behandling = behandling(enhet = "4806").apply {
            vedtakDetaljer = no.nav.bidrag.behandling.database.datamodell.json.VedtakDetaljer(vedtaksid = 123)
        }
        returnKandidat(behandling)

        service.flytt(request)

        verify(exactly = 1) { repository.låsBehandlingForOppdatering(behandling.id!!) }
        verify(exactly = 1) { repository.findAllById(listOf(behandling.id!!)) }
        verify(exactly = 0) { behandlingService.lagreBehandling(any(), forceSave = true) }
    }

    @Test
    fun `avviser når målenheten ikke er eierfogd`() {
        every { sakConsumer.hentSakUtenCache(request.saksnummer) } returns sak("4100")

        val exception = shouldThrow<ResponseStatusException> { service.flytt(request) }

        exception.statusCode shouldBe HttpStatus.CONFLICT
        verify(exactly = 0) { repository.finnÅpneBehandlingerForEnhetsbytte(any()) }
        verify(exactly = 0) { behandlingService.lagreBehandling(any(), forceSave = true) }
    }

    private fun returnKandidat(behandling: Behandling) {
        every { repository.finnÅpneBehandlingerForEnhetsbytte(request.saksnummer) } returns listOf(behandling.id!!)
        every { repository.findAllById(listOf(behandling.id!!)) } returns listOf(behandling)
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

    private fun søknad(saksnummer: String, enhet: String, status: Behandlingstatus? = null) = ForholdsmessigFordelingSøknadBarn(
        mottattDato = LocalDate.parse("2026-01-01"),
        søktAvType = SøktAvType.AUTOMATISK,
        behandlingstype = null,
        behandlingstema = null,
        enhet = enhet,
        saksnummer = saksnummer,
        status = status,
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
