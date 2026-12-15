package no.nav.bidrag.behandling.service.forholdsmessigfordeling

import io.kotest.assertions.assertSoftly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.mockk.MockKAnnotations
import io.mockk.every
import io.mockk.impl.annotations.MockK
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import no.nav.bidrag.behandling.consumer.BidragBBMConsumer
import no.nav.bidrag.behandling.consumer.BidragVedtakConsumer
import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.database.datamodell.Rolle
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordeling
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordelingRolle
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordelingSøknadBarn
import no.nav.bidrag.behandling.database.datamodell.json.Omgjøringsdetaljer
import no.nav.bidrag.behandling.service.BehandlingService
import no.nav.bidrag.behandling.utils.testdata.opprettGyldigBehandlingForBeregningOgVedtak
import no.nav.bidrag.behandling.utils.testdata.testdataBarn1
import no.nav.bidrag.behandling.utils.testdata.testdataBarn2
import no.nav.bidrag.domene.enums.behandling.Behandlingstatus
import no.nav.bidrag.domene.enums.behandling.Behandlingstema
import no.nav.bidrag.domene.enums.behandling.Behandlingstype
import no.nav.bidrag.domene.enums.behandling.TypeBehandling
import no.nav.bidrag.domene.enums.rolle.Rolletype
import no.nav.bidrag.domene.enums.rolle.SøktAvType
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.transport.behandling.beregning.felles.HentBPsÅpneSøknaderResponse
import no.nav.bidrag.transport.behandling.beregning.felles.HentSøknad
import no.nav.bidrag.transport.behandling.beregning.felles.HentSøknadResponse
import no.nav.bidrag.transport.behandling.beregning.felles.HentSøknaderForBehandlingResponse
import no.nav.bidrag.transport.behandling.beregning.felles.OppdaterBehandlingsidRequest
import no.nav.bidrag.transport.behandling.beregning.felles.OpprettSøknadRequest
import no.nav.bidrag.transport.behandling.beregning.felles.OpprettSøknadResponse
import no.nav.bidrag.transport.behandling.beregning.felles.PartISøknad
import no.nav.bidrag.transport.behandling.hendelse.BehandlingStatusType
import no.nav.bidrag.transport.søknad.FinnSammenknytningerHovedsøknadResponse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth

class ForholdsmessigFordelingKlageServiceTest {
    @MockK(relaxed = true)
    lateinit var bbmConsumer: BidragBBMConsumer

    @MockK(relaxed = true)
    lateinit var vedtakConsumer: BidragVedtakConsumer

    @MockK(relaxed = true)
    lateinit var behandlingService: BehandlingService

    @MockK
    lateinit var kravhaverService: ForholdsmessigFordelingKravhaverService

    private lateinit var service: ForholdsmessigFordelingKlageService

    private lateinit var behandling: Behandling

    companion object {
        private const val HOVEDSØKNADSID = 1000L
        private const val OPPRETTET_SØKNADSID = 2000L
        private const val FF_KLAGESØKNADSID = 3000L
        private const val PÅKLAGET_FF_SØKNADSID = 4000L
        private const val GJENOPPRETTET_FF_KLAGESØKNADSID = 5000L
        private const val SYSTEM_KLAGESØKNADSID = 6000L
        private const val PÅKLAGET_SØKNAD_2_SØKNADSID = 8000L
        private const val OMGJØR_VEDTAKSID = 123
    }

    @BeforeEach
    fun setUp() {
        MockKAnnotations.init(this)
        every { bbmConsumer.hentÅpneSøknaderForBehandling(any()) } returns HentSøknaderForBehandlingResponse(emptyList())
        every { behandlingService.behandlingFinnes(any()) } returns true
        every { kravhaverService.hentAlleRelevanteKravhavere(any()) } returns emptySet()
        every { kravhaverService.finnEnhetForBarnIBehandling(any(), any()) } returns "4806"
        every { bbmConsumer.finnSammenknytningerHovedsøknad(PÅKLAGET_FF_SØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(søknader = emptyList())
        val søknadService = ForholdsmessigFordelingSøknadService(bbmConsumer, mockk(), mockk(), kravhaverService, mockk())
        service =
            ForholdsmessigFordelingKlageService(
                vedtakConsumer = vedtakConsumer,
                bbmConsumer = bbmConsumer,
                behandlingService = behandlingService,
                grunnlagService = mockk(),
                underholdService = mockk(),
                virkningstidspunktService = mockk(),
                kravhaverService = kravhaverService,
                søknadService = søknadService,
                overføringService = mockk(),
            )
        behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG, andreBarn = listOf(testdataBarn2))
        behandling.soknadsid = HOVEDSØKNADSID
        behandling.omgjøringsdetaljer = Omgjøringsdetaljer(soknadRefId = PÅKLAGET_FF_SØKNADSID, omgjørVedtakId = OMGJØR_VEDTAKSID)
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
        behandling.roller.forEach {
            if (it.rolletype == Rolletype.BARN) it.stønadstype = Stønadstype.BIDRAG
            it.forholdsmessigFordeling =
                ForholdsmessigFordelingRolle(
                    tilhørerSak = behandling.saksnummer,
                    behandlerenhet = behandling.behandlerEnhet,
                    delAvOpprinneligBehandling = true,
                    erRevurdering = false,
                    bidragsmottaker = behandling.bidragsmottaker?.ident,
                )
        }
    }

    private val barn1 get() = behandling.søknadsbarn.find { it.ident == testdataBarn1.ident }!!
    private val barn2 get() = behandling.søknadsbarn.find { it.ident == testdataBarn2.ident }!!

    private fun søknad(
        søknadsid: Long,
        behandlingstype: Behandlingstype = Behandlingstype.KLAGE,
        omgjørSøknadsid: Long? = null,
        opprettetAvSaksbehandler: Boolean = false,
        opprettetAvSystem: Boolean = false,
    ) = ForholdsmessigFordelingSøknadBarn(
        søknadsid = søknadsid,
        mottattDato = LocalDate.parse("2024-01-10"),
        søknadFomDato = LocalDate.parse("2024-01-01"),
        søktAvType = if (opprettetAvSystem) SøktAvType.AUTOMATISK else SøktAvType.NAV_BIDRAG,
        behandlingstype = behandlingstype,
        behandlingstema = Behandlingstema.BIDRAG,
        omgjørSøknadsid = omgjørSøknadsid,
        omgjørVedtaksid = OMGJØR_VEDTAKSID,
        innkreving = true,
        status = Behandlingstatus.UNDER_BEHANDLING,
        saksnummer = behandling.saksnummer,
        enhet = "4806",
        opprettetAvSaksbehandler = opprettetAvSaksbehandler,
    )

    private fun Rolle.settSomRevurderingsbarn() {
        forholdsmessigFordeling!!.erRevurdering = true
    }

    private fun Rolle.leggTilSøknad(søknad: ForholdsmessigFordelingSøknadBarn) {
        forholdsmessigFordeling!!.søknader.add(søknad)
    }

    private fun leggTilSøknadForRoller(
        søknad: ForholdsmessigFordelingSøknadBarn,
        vararg barn: Rolle,
    ) {
        barn.forEach { it.leggTilSøknad(søknad.copy()) }
        behandling.bidragsmottaker!!.leggTilSøknad(søknad.copy())
        behandling.bidragspliktig!!.leggTilSøknad(søknad.copy())
    }

    private fun leggTilFFKlagesøknad(vararg barn: Rolle) = leggTilSøknadForRoller(
        søknad(FF_KLAGESØKNADSID, Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE, omgjørSøknadsid = PÅKLAGET_FF_SØKNADSID),
        *barn,
    )

    private fun hentSøknad(
        søknadsid: Long,
        barn: List<String>,
        behandlingstype: Behandlingstype = Behandlingstype.KLAGE,
        refSøknadsid: Long? = null,
        status: BehandlingStatusType = BehandlingStatusType.UNDER_BEHANDLING,
        behandlingstema: Behandlingstema = Behandlingstema.BIDRAG,
    ) = HentSøknad(
        søknadsid = søknadsid,
        søknadMottattDato = LocalDate.parse("2024-01-10"),
        søknadFomDato = LocalDate.parse("2024-01-01"),
        behandlingstema = behandlingstema,
        behandlingstype = behandlingstype,
        saksnummer = behandling.saksnummer,
        innkreving = true,
        søktAvType = SøktAvType.BIDRAGSMOTTAKER,
        refSøknadsid = refSøknadsid,
        behandlingStatusType = status,
        partISøknadListe =
        barn.map { PartISøknad(personident = it, rolletype = Rolletype.BARN, behandlingstatus = Behandlingstatus.UNDER_BEHANDLING) },
    )

    private fun mockTilknyttedeSøknader(vararg søknader: HentSøknad) {
        every { bbmConsumer.finnSammenknytningerHovedsøknad(HOVEDSØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(søknader = søknader.toList())
        every { bbmConsumer.hentÅpneSøknaderForBehandling(behandling.id!!) } returns HentSøknaderForBehandlingResponse(søknader.toList())
    }

    private fun Rolle.søknadStatus(søknadsid: Long) = forholdsmessigFordeling!!.søknader.find { it.søknadsid == søknadsid }?.status

    @Test
    fun `skal feilregistrere FF-klagesøknad når det opprettes ny søknad for barnet av saksbehandler`() {
        leggTilFFKlagesøknad(barn1)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))

        mockTilknyttedeSøknader(
            hentSøknad(FF_KLAGESØKNADSID, listOf(barn1.ident!!), behandlingstype = Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE),
            hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!)),
        )
        service.feilregistrerSøknaderErstattetAvAnnenSøknad(behandling)

        verify(exactly = 1) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == FF_KLAGESØKNADSID }) }
        verify(exactly = 1) { bbmConsumer.fjernSammenknytning(FF_KLAGESØKNADSID) }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknadsbarn(any()) }
        barn1.søknadStatus(FF_KLAGESØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
        behandling.bidragsmottaker!!.søknadStatus(FF_KLAGESØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
        behandling.bidragspliktig!!.søknadStatus(FF_KLAGESØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
    }

    @Test
    fun `skal kun feilregistrere barnet fra FF-klagesøknad når andre barn fortsatt er i FF-klagesøknaden`() {
        leggTilFFKlagesøknad(barn1, barn2)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))

        mockTilknyttedeSøknader(
            hentSøknad(FF_KLAGESØKNADSID, listOf(barn1.ident!!, barn2.ident!!), behandlingstype = Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE),
            hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!)),
        )
        service.feilregistrerSøknaderErstattetAvAnnenSøknad(behandling)

        verify(exactly = 1) {
            bbmConsumer.feilregistrerSøknadsbarn(match { it.søknadsid == FF_KLAGESØKNADSID && it.personidentBarn == barn1.ident })
        }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(any()) }
        barn1.søknadStatus(FF_KLAGESØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
        barn2.søknadStatus(FF_KLAGESØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
        behandling.bidragsmottaker!!.søknadStatus(FF_KLAGESØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
    }

    @Test
    fun `skal ikke feilregistrere FF-klagesøknad når opprettet søknad er hovedsøknad`() {
        leggTilFFKlagesøknad(barn1)
        barn1.leggTilSøknad(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true))

        mockTilknyttedeSøknader(
            hentSøknad(FF_KLAGESØKNADSID, listOf(barn1.ident!!), behandlingstype = Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE),
            hentSøknad(HOVEDSØKNADSID, listOf(barn1.ident!!)),
        )
        service.feilregistrerSøknaderErstattetAvAnnenSøknad(behandling)

        verify(exactly = 1) { bbmConsumer.feilregistrerSøknad(any()) }
        barn1.søknadStatus(FF_KLAGESØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
    }

    @Test
    fun `skal ikke feilregistrere FF-klagesøknad når tilknyttet søknad selv er FF-søknad`() {
        leggTilFFKlagesøknad(barn1)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))

        mockTilknyttedeSøknader(
            hentSøknad(FF_KLAGESØKNADSID, listOf(barn1.ident!!), behandlingstype = Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE),
            hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), behandlingstype = Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE),
        )
        service.feilregistrerSøknaderErstattetAvAnnenSøknad(behandling)

        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(any()) }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknadsbarn(any()) }
    }

    @Test
    fun `skal ikke feilregistrere FF-klagesøknad for barn som ikke er del av opprettet søknad`() {
        leggTilFFKlagesøknad(barn2)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))

        mockTilknyttedeSøknader(
            hentSøknad(FF_KLAGESØKNADSID, listOf(barn2.ident!!), behandlingstype = Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE),
            hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!)),
        )
        service.feilregistrerSøknaderErstattetAvAnnenSøknad(behandling)

        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(any()) }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknadsbarn(any()) }
        barn2.søknadStatus(FF_KLAGESØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
    }

    @Test
    fun `skal opprette revurderingssøknad for gjenværende relevante kravhavere når søknad som erstattet FF-søknad uten påklaget søknad slettes`() {
        val søknadServiceMock = mockk<ForholdsmessigFordelingSøknadService>(relaxed = true)
        val service =
            ForholdsmessigFordelingKlageService(
                vedtakConsumer = vedtakConsumer,
                bbmConsumer = bbmConsumer,
                behandlingService = behandlingService,
                grunnlagService = mockk(),
                underholdService = mockk(),
                virkningstidspunktService = mockk(),
                kravhaverService = kravhaverService,
                søknadService = søknadServiceMock,
                overføringService = mockk(),
            )
        behandling.omgjøringsdetaljer = Omgjøringsdetaljer(soknadRefId = PÅKLAGET_FF_SØKNADSID, omgjørVedtakId = OMGJØR_VEDTAKSID)
        barn1.settSomRevurderingsbarn()
        listOf(barn1, barn2).forEach { barn ->
            leggTilSøknadForRoller(
                søknad(FF_KLAGESØKNADSID, Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE).copy(status = Behandlingstatus.FEILREGISTRERT),
                barn,
            )
            barn.leggTilSøknad(
                søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true),
            )
        }
        every { kravhaverService.hentAlleRelevanteKravhavere(behandling) } returns
            setOf(SakKravhaver(behandling.saksnummer, barn1.ident!!, stønadstype = Stønadstype.BIDRAG))
        every { bbmConsumer.finnSammenknytningerHovedsøknad(PÅKLAGET_FF_SØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(søknader = emptyList())

        service.slettEllerGjennopprettKlageSøknader(behandling, OPPRETTET_SØKNADSID)

        verify(exactly = 0) { bbmConsumer.opprettSøknader(any()) }
        verify(exactly = 1) {
            søknadServiceMock.opprettRollerOgRevurderingssøknadForSak(
                behandling,
                behandling.saksnummer,
                match { kravhavere -> kravhavere.map { it.kravhaver } == listOf(barn1.ident) },
                behandling.behandlerEnhet,
                Stønadstype.BIDRAG,
                any(),
                true,
                any(),
            )
        }
    }

    private fun serviceMedMocketSøknadService(): Pair<ForholdsmessigFordelingKlageService, ForholdsmessigFordelingSøknadService> {
        val søknadServiceMock = mockk<ForholdsmessigFordelingSøknadService>(relaxed = true)
        return ForholdsmessigFordelingKlageService(
            vedtakConsumer = vedtakConsumer,
            bbmConsumer = bbmConsumer,
            behandlingService = behandlingService,
            grunnlagService = mockk(),
            underholdService = mockk(),
            virkningstidspunktService = mockk(),
            kravhaverService = kravhaverService,
            søknadService = søknadServiceMock,
            overføringService = mockk(),
        ) to søknadServiceMock
    }

    private fun relevanteKravhavere(vararg barn: Rolle) {
        every { kravhaverService.hentAlleRelevanteKravhavere(behandling) } returns
            barn.map { SakKravhaver(behandling.saksnummer, it.ident!!, stønadstype = Stønadstype.BIDRAG) }.toSet()
    }

    private fun ForholdsmessigFordelingSøknadService.verifiserRevurderingssøknadOpprettetFor(vararg barn: Rolle) {
        verify(exactly = 1) {
            opprettRollerOgRevurderingssøknadForSak(
                behandling,
                behandling.saksnummer,
                match { kravhavere -> kravhavere.map { it.kravhaver } == barn.map { it.ident } },
                any(),
                Stønadstype.BIDRAG,
                any(),
                true,
                any(),
            )
        }
    }

    private fun ForholdsmessigFordelingSøknadService.verifiserIngenRevurderingssøknadOpprettet() {
        verify(exactly = 0) { opprettRollerOgRevurderingssøknadForSak(any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `skal opprette revurderingssøknad for barn som ikke lenger har åpen søknad når søknad som erstattet FF-klagesøknad slettes`() {
        val (service, søknadServiceMock) = serviceMedMocketSøknadService()
        barn1.settSomRevurderingsbarn()
        leggTilFFKlagesøknad(barn1)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns
            mockk { every { søknad } returns hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = HOVEDSØKNADSID) }
        relevanteKravhavere(barn1)
        mockTilknyttedeSøknader(hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!)))

        service.slettEllerGjennopprettKlageSøknader(behandling, OPPRETTET_SØKNADSID)

        verify(exactly = 0) { bbmConsumer.opprettSøknader(any()) }
        søknadServiceMock.verifiserRevurderingssøknadOpprettetFor(barn1)
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
    }

    @Test
    fun `skal ikke opprette revurderingssøknad når barnet fortsatt har en annen åpen søknad`() {
        val (service, søknadServiceMock) = serviceMedMocketSøknadService()
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        barn1.leggTilSøknad(søknad(GJENOPPRETTET_FF_KLAGESØKNADSID))
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns
            mockk { every { søknad } returns hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = HOVEDSØKNADSID) }
        relevanteKravhavere(barn1)
        mockTilknyttedeSøknader(hentSøknad(GJENOPPRETTET_FF_KLAGESØKNADSID, listOf(barn1.ident!!)))

        service.slettEllerGjennopprettKlageSøknader(behandling, OPPRETTET_SØKNADSID)

        verify(exactly = 0) { bbmConsumer.opprettSøknader(any()) }
        søknadServiceMock.verifiserIngenRevurderingssøknadOpprettet()
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
    }

    @Test
    fun `skal opprette revurderingssøknad for barn i slettet hovedsøknad når søknad opprettet av saksbehandler blir ny hovedsøknad`() {
        val (service, søknadServiceMock) = serviceMedMocketSøknadService()
        barn1.settSomRevurderingsbarn()
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn1)
        barn2.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.finnSammenknytningerHovedsøknad(HOVEDSØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(
                søknader = listOf(hentSøknad(HOVEDSØKNADSID, listOf(barn1.ident!!)), hentSøknad(OPPRETTET_SØKNADSID, listOf(barn2.ident!!), refSøknadsid = 9999L)),
            )
        every { bbmConsumer.finnSammenknytningerHovedsøknad(OPPRETTET_SØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(søknader = listOf(hentSøknad(OPPRETTET_SØKNADSID, listOf(barn2.ident!!))))
        relevanteKravhavere(barn1, barn2)

        service.slettEllerGjennopprettKlageSøknader(behandling, HOVEDSØKNADSID)

        behandling.soknadsid shouldBe OPPRETTET_SØKNADSID
        verify(exactly = 0) { bbmConsumer.opprettSøknader(any()) }
        søknadServiceMock.verifiserRevurderingssøknadOpprettetFor(barn1)
        barn1.søknadStatus(HOVEDSØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
    }

    @Test
    fun `synkronisering skal opprette revurderingssøknad for relevant kravhaver uten åpen søknad`() {
        val (service, søknadServiceMock) = serviceMedMocketSøknadService()
        barn1.settSomRevurderingsbarn()
        barn1.leggTilSøknad(
            søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true)
                .copy(status = Behandlingstatus.FEILREGISTRERT),
        )
        relevanteKravhavere(barn1)
        mockTilknyttedeSøknader()

        service.korrigerKlagesøknader(behandling)

        søknadServiceMock.verifiserRevurderingssøknadOpprettetFor(barn1)
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(any()) }
    }

    @Test
    fun `skal ikke gjenopprette FF-klagesøknad når slettet søknad ikke erstattet en FF-klagesøknad`() {
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns
            mockk { every { søknad } returns hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = HOVEDSØKNADSID) }

        service.slettEllerGjennopprettKlageSøknader(behandling, OPPRETTET_SØKNADSID)

        verify(exactly = 0) { bbmConsumer.opprettSøknader(any()) }
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
    }

    @Test
    fun `skal gjøre sammenknyttet søknad opprettet av saksbehandler til ny hovedsøknad når hovedsøknad slettes`() {
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn2)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.finnSammenknytningerHovedsøknad(HOVEDSØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(
                søknader =
                listOf(
                    hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!)),
                    hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = 9999L),
                ),
            )

        service.slettEllerGjennopprettKlageSøknader(behandling, HOVEDSØKNADSID)

        behandling.soknadsid shouldBe OPPRETTET_SØKNADSID
        verify(exactly = 1) { bbmConsumer.fjernSammeknytningHovedsøknad(HOVEDSØKNADSID, OPPRETTET_SØKNADSID) }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(any()) }
        verify(exactly = 0) { behandlingService.logiskSlettBehandling(any()) }
        barn2.søknadStatus(HOVEDSØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
    }

    @Test
    fun `skal ikke gjøre søknad til hovedsøknad hvis den ikke er opprettet av saksbehandler`() {
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn2)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID))
        every { bbmConsumer.finnSammenknytningerHovedsøknad(HOVEDSØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(
                søknader =
                listOf(
                    hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!)),
                    hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = 9999L),
                ),
            )

        service.slettEllerGjennopprettKlageSøknader(behandling, HOVEDSØKNADSID)

        behandling.soknadsid shouldBe HOVEDSØKNADSID
        verify(exactly = 1) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == OPPRETTET_SØKNADSID }) }
        verify(exactly = 1) { bbmConsumer.fjernSammeknytningHovedsøknad(HOVEDSØKNADSID, null) }
        verify(exactly = 1) { behandlingService.logiskSlettBehandling(behandling) }
    }

    @Test
    fun `synkronisering skal feilregistrere FF-klagesøknad for barn med åpen søknad opprettet av saksbehandler`() {
        leggTilFFKlagesøknad(barn1)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        mockTilknyttedeSøknader(
            hentSøknad(FF_KLAGESØKNADSID, listOf(barn1.ident!!), behandlingstype = Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE),
            hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!)),
        )

        service.korrigerKlagesøknader(behandling)

        verify(exactly = 1) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == FF_KLAGESØKNADSID }) }
        barn1.søknadStatus(FF_KLAGESØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
    }

    @Test
    fun `synkronisering skal ikke gjøre noe når barn ikke har FF-klagesøknad eller søknad ikke er opprettet av saksbehandler`() {
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        leggTilFFKlagesøknad(barn2)
        barn2.leggTilSøknad(søknad(OPPRETTET_SØKNADSID + 1))

        service.korrigerKlagesøknader(behandling)

        verify(exactly = 0) { bbmConsumer.hentSøknad(any()) }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(any()) }
        verify(exactly = 0) { bbmConsumer.opprettSøknader(any()) }
    }

    @Test
    fun `skal gjøre søknad opprettet av saksbehandler til hovedsøknad når hovedsøknad er avbrutt`() {
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn2)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns
            HentSøknadResponse(hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = 9999L))

        val nyHovedsøknadsid =
            service.håndterSlettetHovedsøknad(
                hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!), status = BehandlingStatusType.AVBRUTT),
                behandling,
                emptyList(),
                HOVEDSØKNADSID,
                HOVEDSØKNADSID,
            )

        nyHovedsøknadsid shouldBe OPPRETTET_SØKNADSID
        behandling.soknadsid shouldBe OPPRETTET_SØKNADSID
        verify(exactly = 1) { bbmConsumer.fjernSammeknytningHovedsøknad(HOVEDSØKNADSID, OPPRETTET_SØKNADSID) }
        verify(exactly = 0) { bbmConsumer.opprettSøknader(any()) }
    }

    @Test
    fun `håndterSlettetHovedsøknad skal returnere gjeldende hovedsøknad når opprettet søknad ikke er avbrutt`() {
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))

        val hovedsøknadsid =
            service.håndterSlettetHovedsøknad(
                hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!), status = BehandlingStatusType.UNDER_BEHANDLING),
                behandling,
                emptyList(),
                HOVEDSØKNADSID,
                HOVEDSØKNADSID,
            )

        hovedsøknadsid shouldBe HOVEDSØKNADSID
        behandling.soknadsid shouldBe HOVEDSØKNADSID
        verify(exactly = 0) { bbmConsumer.hentSøknad(any()) }
        verify(exactly = 0) { bbmConsumer.fjernSammeknytningHovedsøknad(any(), any()) }
        verify(exactly = 0) { bbmConsumer.opprettSøknader(any()) }
    }

    @Test
    fun `håndterSlettetHovedsøknad skal returnere gjeldende hovedsøknad når hovedsøknaden fortsatt er åpen`() {
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.hentSøknad(HOVEDSØKNADSID) } returns
            HentSøknadResponse(hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!), status = BehandlingStatusType.UNDER_BEHANDLING))

        val hovedsøknadsid =
            service.håndterSlettetHovedsøknad(
                hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), status = BehandlingStatusType.AVBRUTT),
                behandling,
                emptyList(),
                HOVEDSØKNADSID,
                OPPRETTET_SØKNADSID,
            )

        hovedsøknadsid shouldBe HOVEDSØKNADSID
        behandling.soknadsid shouldBe HOVEDSØKNADSID
        verify(exactly = 0) { bbmConsumer.fjernSammeknytningHovedsøknad(any(), any()) }
        verify(exactly = 0) { bbmConsumer.opprettSøknader(any()) }
    }

    @Test
    fun `skal gjenopprette klagesøknad med mottatt dato fra slettet søknad når søknad fra påklaget vedtak slettes`() {
        behandling.søknadstype = Behandlingstype.KLAGE
        val mottattDatoSlettetSøknad = LocalDate.parse("2023-05-05")
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID))
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns
            HentSøknadResponse(
                hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = PÅKLAGET_FF_SØKNADSID)
                    .copy(søknadMottattDato = mottattDatoSlettetSøknad),
            )
        every { bbmConsumer.hentSøknad(HOVEDSØKNADSID) } returns null
        every { kravhaverService.hentSisteLøpendeStønader(any(), any()) } returns emptyList()
        val request = slot<OpprettSøknadRequest>()
        every { bbmConsumer.opprettSøknader(capture(request)) } returns OpprettSøknadResponse(GJENOPPRETTET_FF_KLAGESØKNADSID)
        mockTilknyttedeSøknader()

        service.slettEllerGjennopprettKlageSøknader(behandling, OPPRETTET_SØKNADSID)

        verify(exactly = 1) { bbmConsumer.opprettSøknader(any()) }
        verify(exactly = 1) { bbmConsumer.fjernSammenknytning(OPPRETTET_SØKNADSID) }
        request.captured.søknadMottattDato shouldBe mottattDatoSlettetSøknad
        request.captured.søktAv shouldBe SøktAvType.AUTOMATISK
        request.captured.refSøknadsid shouldBe OPPRETTET_SØKNADSID
        request.captured.hovedsøknadsid shouldBe HOVEDSØKNADSID
        request.captured.barnListe.map { it.personident } shouldBe listOf(barn1.ident)
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
        barn1.søknadStatus(GJENOPPRETTET_FF_KLAGESØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
        verify(exactly = 0) { behandlingService.logiskSlettBehandling(any()) }
    }

    @Test
    fun `skal ikke gjenopprette klagesøknad når slettet søknad er opprettet av saksbehandler`() {
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns
            HentSøknadResponse(hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = PÅKLAGET_FF_SØKNADSID))
        mockTilknyttedeSøknader()

        service.slettEllerGjennopprettKlageSøknader(behandling, OPPRETTET_SØKNADSID)

        verify(exactly = 0) { bbmConsumer.opprettSøknader(any()) }
        verify(exactly = 0) { bbmConsumer.fjernSammenknytning(any()) }
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
    }

    @Test
    fun `skal gjenopprette klagesøknad for slettet hovedsøknad når den var hovedsøknad i påklaget søknad og ny hovedsøknad finnes`() {
        behandling.søknadstype = Behandlingstype.KLAGE
        val mottattDatoSlettetSøknad = LocalDate.parse("2023-05-05")
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn2)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.finnSammenknytningerHovedsøknad(HOVEDSØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(
                søknader =
                listOf(
                    hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!)),
                    hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = 9999L),
                ),
            )
        every { bbmConsumer.finnSammenknytningerHovedsøknad(OPPRETTET_SØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(søknader = emptyList())
        every { bbmConsumer.hentSøknad(HOVEDSØKNADSID) } returns
            HentSøknadResponse(
                hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!), refSøknadsid = PÅKLAGET_FF_SØKNADSID)
                    .copy(søknadMottattDato = mottattDatoSlettetSøknad),
            )
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns null
        every { bbmConsumer.finnSammenknytningerHovedsøknad(PÅKLAGET_FF_SØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(hovedsøknadsid = PÅKLAGET_FF_SØKNADSID, søknader = emptyList())
        every { kravhaverService.hentSisteLøpendeStønader(any(), any()) } returns emptyList()
        val request = slot<OpprettSøknadRequest>()
        every { bbmConsumer.opprettSøknader(capture(request)) } returns OpprettSøknadResponse(GJENOPPRETTET_FF_KLAGESØKNADSID)

        service.slettEllerGjennopprettKlageSøknader(behandling, HOVEDSØKNADSID)

        behandling.soknadsid shouldBe OPPRETTET_SØKNADSID
        verify(exactly = 1) { bbmConsumer.fjernSammeknytningHovedsøknad(HOVEDSØKNADSID, OPPRETTET_SØKNADSID) }
        verify(exactly = 1) { bbmConsumer.opprettSøknader(any()) }
        request.captured.refSøknadsid shouldBe HOVEDSØKNADSID
        request.captured.hovedsøknadsid shouldBe OPPRETTET_SØKNADSID
        request.captured.søknadMottattDato shouldBe mottattDatoSlettetSøknad
        request.captured.søktAv shouldBe SøktAvType.AUTOMATISK
        request.captured.barnListe.map { it.personident } shouldBe listOf(barn2.ident)
        barn2.søknadStatus(HOVEDSØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
        barn2.søknadStatus(GJENOPPRETTET_FF_KLAGESØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
        verify(exactly = 0) { behandlingService.logiskSlettBehandling(any()) }
    }

    @Test
    fun `skal ikke gjenopprette klagesøknad for slettet hovedsøknad når den ikke var hovedsøknad i påklaget søknad`() {
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn2)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.finnSammenknytningerHovedsøknad(HOVEDSØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(
                søknader =
                listOf(
                    hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!)),
                    hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = 9999L),
                ),
            )
        every { bbmConsumer.finnSammenknytningerHovedsøknad(OPPRETTET_SØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(søknader = emptyList())
        every { bbmConsumer.hentSøknad(HOVEDSØKNADSID) } returns
            HentSøknadResponse(hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!), refSøknadsid = 8888L))
        every { bbmConsumer.finnSammenknytningerHovedsøknad(PÅKLAGET_FF_SØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(hovedsøknadsid = PÅKLAGET_FF_SØKNADSID, søknader = emptyList())

        service.slettEllerGjennopprettKlageSøknader(behandling, HOVEDSØKNADSID)

        behandling.soknadsid shouldBe OPPRETTET_SØKNADSID
        verify(exactly = 0) { bbmConsumer.opprettSøknader(any()) }
        barn2.søknadStatus(HOVEDSØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
    }

    @Test
    fun `skal feilregistrere alle åpne søknader knyttet til behandlingen og ikke gjenopprette søknader når behandlingen slettes`() {
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID), barn1)
        every { bbmConsumer.finnSammenknytningerHovedsøknad(HOVEDSØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(søknader = listOf(hentSøknad(HOVEDSØKNADSID, listOf(barn1.ident!!))))
        every { bbmConsumer.hentÅpneSøknaderForBehandling(behandling.id!!) } returns
            HentSøknaderForBehandlingResponse(
                listOf(
                    hentSøknad(FF_KLAGESØKNADSID, listOf(barn1.ident!!), status = BehandlingStatusType.UNDER_BEHANDLING, behandlingstype = Behandlingstype.FORHOLDSMESSIG_FORDELING),
                    hentSøknad(OPPRETTET_SØKNADSID, listOf(barn2.ident!!), status = BehandlingStatusType.ÅPEN),
                    hentSøknad(GJENOPPRETTET_FF_KLAGESØKNADSID, listOf(barn2.ident!!), status = BehandlingStatusType.VEDTAK_FATTET, behandlingstype = Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE),
                ),
            )

        service.slettEllerGjennopprettKlageSøknader(behandling, HOVEDSØKNADSID)

        verify(exactly = 1) { behandlingService.logiskSlettBehandling(behandling) }
        verify(exactly = 1) { bbmConsumer.fjernSammeknytningHovedsøknad(HOVEDSØKNADSID, null) }
        verify(exactly = 1) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == HOVEDSØKNADSID }) }
        verify(exactly = 1) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == FF_KLAGESØKNADSID }) }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == OPPRETTET_SØKNADSID }) }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == GJENOPPRETTET_FF_KLAGESØKNADSID }) }
        verify(exactly = 0) { kravhaverService.hentAlleRelevanteKravhavere(any()) }
        verify(exactly = 0) { bbmConsumer.opprettSøknader(any()) }
    }

    @Test
    fun `kanEndreSøknadStatus skal returnere true når søknaden ikke tilhører noen behandling`() {
        every { behandlingService.hentEksisterendeBehandling(OPPRETTET_SØKNADSID) } returns null
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns null

        service.kanEndreSøknadStatus(OPPRETTET_SØKNADSID) shouldBe true
    }

    @Test
    fun `kanEndreSøknadStatus skal returnere true når behandlingen ikke er klage eller omgjøring`() {
        behandling.omgjøringsdetaljer = null
        behandling.vedtakstype = Vedtakstype.ENDRING
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID))
        every { behandlingService.hentEksisterendeBehandling(OPPRETTET_SØKNADSID) } returns behandling

        service.kanEndreSøknadStatus(OPPRETTET_SØKNADSID) shouldBe true
    }

    @Test
    fun `kanEndreSøknadStatus skal returnere false for klagesøknad som ikke er opprettet av saksbehandler`() {
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID))
        every { behandlingService.hentEksisterendeBehandling(OPPRETTET_SØKNADSID) } returns behandling

        service.kanEndreSøknadStatus(OPPRETTET_SØKNADSID) shouldBe false
    }

    @Test
    fun `kanEndreSøknadStatus skal returnere true for klagesøknad opprettet av saksbehandler`() {
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { behandlingService.hentEksisterendeBehandling(OPPRETTET_SØKNADSID) } returns behandling

        service.kanEndreSøknadStatus(OPPRETTET_SØKNADSID) shouldBe true
    }

    @Test
    fun `kanEndreSøknadStatus skal finne behandling via behandlingsid på søknaden når søknaden ikke er hovedsøknad`() {
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID))
        every { behandlingService.hentEksisterendeBehandling(OPPRETTET_SØKNADSID) } returns null
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns
            HentSøknadResponse(hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!)).copy(behandlingsid = behandling.id))
        every { behandlingService.hentBehandlingById(behandling.id!!) } returns behandling

        service.kanEndreSøknadStatus(OPPRETTET_SØKNADSID) shouldBe false
    }

    @Test
    fun `skal ikke feilregistrere søknad opprettet av saksbehandler selv om den er lagret som FF-søknad`() {
        leggTilFFKlagesøknad(barn1)
        barn1.leggTilSøknad(
            søknad(OPPRETTET_SØKNADSID, Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE, opprettetAvSaksbehandler = true),
        )
        mockTilknyttedeSøknader(
            hentSøknad(FF_KLAGESØKNADSID, listOf(barn1.ident!!), behandlingstype = Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE),
            hentSøknad(GJENOPPRETTET_FF_KLAGESØKNADSID, listOf(barn1.ident!!)),
        )

        service.feilregistrerSøknaderErstattetAvAnnenSøknad(behandling)

        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == OPPRETTET_SØKNADSID }) }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknadsbarn(match { it.søknadsid == OPPRETTET_SØKNADSID }) }
        verify(exactly = 1) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == FF_KLAGESØKNADSID }) }
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
        barn1.søknadStatus(FF_KLAGESØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
    }

    @Test
    fun `skal feilregistrere FF-klagesøknad og ikke opprettet søknad når opprettet søknad ikke er knyttet til behandlingen i BBM`() {
        leggTilFFKlagesøknad(barn1)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE, opprettetAvSaksbehandler = true))
        mockTilknyttedeSøknader(
            hentSøknad(FF_KLAGESØKNADSID, listOf(barn1.ident!!), behandlingstype = Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE),
        )

        service.feilregistrerSøknaderErstattetAvAnnenSøknad(behandling, hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!)))

        verify(exactly = 1) { bbmConsumer.feilregistrerSøknad(any()) }
        verify(exactly = 1) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == FF_KLAGESØKNADSID }) }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknadsbarn(any()) }
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
        barn1.søknadStatus(FF_KLAGESØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
    }

    @Test
    fun `slettDuplikatForholdsmessigFordelingSøknader skal ikke feilregistrere søknad opprettet av saksbehandler`() {
        val søknadService = ForholdsmessigFordelingSøknadService(bbmConsumer, mockk(), mockk(), kravhaverService, mockk())
        leggTilFFKlagesøknad(barn1)
        barn1.leggTilSøknad(
            søknad(OPPRETTET_SØKNADSID, Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE, opprettetAvSaksbehandler = true)
                .copy(søknadFomDato = LocalDate.parse("2024-06-01")),
        )

        søknadService.slettDuplikatForholdsmessigFordelingSøknader(behandling)

        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(any()) }
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
        barn1.søknadStatus(FF_KLAGESØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
    }

    @Test
    fun `skal gjøre søknad opprettet av saksbehandler til ny hovedsøknad når hovedsøknad slettes`() {
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn2)
        barn1.leggTilSøknad(søknad(GJENOPPRETTET_FF_KLAGESØKNADSID))
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.finnSammenknytningerHovedsøknad(HOVEDSØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(
                søknader =
                listOf(
                    hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!)),
                    hentSøknad(GJENOPPRETTET_FF_KLAGESØKNADSID, listOf(barn1.ident!!), refSøknadsid = PÅKLAGET_FF_SØKNADSID),
                    hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = 9999L),
                ),
            )

        service.slettEllerGjennopprettKlageSøknader(behandling, HOVEDSØKNADSID)

        behandling.soknadsid shouldBe OPPRETTET_SØKNADSID
        verify(exactly = 1) { bbmConsumer.fjernSammeknytningHovedsøknad(HOVEDSØKNADSID, OPPRETTET_SØKNADSID) }
        verify(exactly = 0) { behandlingService.logiskSlettBehandling(any()) }
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
    }

    @Test
    fun `skal velge søknad opprettet av saksbehandler med lavest søknadsid som ny hovedsøknad når hovedsøknad slettes`() {
        val systemSøknadsid = OPPRETTET_SØKNADSID - 500
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn2)
        barn1.leggTilSøknad(søknad(systemSøknadsid))
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID + 1, opprettetAvSaksbehandler = true))
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.finnSammenknytningerHovedsøknad(HOVEDSØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(
                søknader =
                listOf(
                    hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!)),
                    hentSøknad(systemSøknadsid, listOf(barn1.ident!!), refSøknadsid = 9999L),
                    hentSøknad(OPPRETTET_SØKNADSID + 1, listOf(barn1.ident!!), refSøknadsid = 9999L),
                    hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = 9999L),
                ),
            )

        service.slettEllerGjennopprettKlageSøknader(behandling, HOVEDSØKNADSID)

        behandling.soknadsid shouldBe OPPRETTET_SØKNADSID
        verify(exactly = 1) { bbmConsumer.fjernSammeknytningHovedsøknad(HOVEDSØKNADSID, OPPRETTET_SØKNADSID) }
    }

    @Test
    fun `skal gjøre søknad opprettet av saksbehandler til ny hovedsøknad når hovedsøknad slettes selv om søknaden ikke er sammenknyttet i BBM`() {
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn2)
        leggTilSøknadForRoller(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true), barn1)
        every { bbmConsumer.finnSammenknytningerHovedsøknad(HOVEDSØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(søknader = listOf(hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!))))
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns
            HentSøknadResponse(hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = 9999L))
        every { bbmConsumer.hentSøknad(HOVEDSØKNADSID) } returns
            HentSøknadResponse(hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!), refSøknadsid = 9998L, status = BehandlingStatusType.AVBRUTT))

        service.slettEllerGjennopprettKlageSøknader(behandling, HOVEDSØKNADSID)

        behandling.soknadsid shouldBe OPPRETTET_SØKNADSID
        verify(exactly = 1) { bbmConsumer.fjernSammeknytningHovedsøknad(HOVEDSØKNADSID, OPPRETTET_SØKNADSID) }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(any()) }
        verify(exactly = 0) { behandlingService.logiskSlettBehandling(any()) }
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
        barn2.søknadStatus(HOVEDSØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
    }

    @Test
    fun `skal ikke gjøre søknad opprettet av saksbehandler til ny hovedsøknad når den ikke lenger er åpen i BBM`() {
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn2)
        leggTilSøknadForRoller(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true), barn1)
        every { bbmConsumer.finnSammenknytningerHovedsøknad(HOVEDSØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(søknader = listOf(hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!))))
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns
            HentSøknadResponse(hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), status = BehandlingStatusType.AVBRUTT))

        service.slettEllerGjennopprettKlageSøknader(behandling, HOVEDSØKNADSID)

        behandling.soknadsid shouldBe HOVEDSØKNADSID
        verify(exactly = 1) { bbmConsumer.fjernSammeknytningHovedsøknad(HOVEDSØKNADSID, null) }
        verify(exactly = 1) { behandlingService.logiskSlettBehandling(behandling) }
    }

    @Test
    fun `håndterSlettetHovedsøknad skal ikke gjøre søknad som ikke lenger er åpen i BBM til ny hovedsøknad`() {
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn2)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID + 1, opprettetAvSaksbehandler = true))
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns
            HentSøknadResponse(hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), status = BehandlingStatusType.AVBRUTT))
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID + 1) } returns
            HentSøknadResponse(hentSøknad(OPPRETTET_SØKNADSID + 1, listOf(barn1.ident!!)))

        val nyHovedsøknadsid =
            service.håndterSlettetHovedsøknad(
                hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!), status = BehandlingStatusType.AVBRUTT),
                behandling,
                emptyList(),
                HOVEDSØKNADSID,
                HOVEDSØKNADSID,
            )

        nyHovedsøknadsid shouldBe OPPRETTET_SØKNADSID + 1
        behandling.soknadsid shouldBe OPPRETTET_SØKNADSID + 1
        verify(exactly = 1) { bbmConsumer.fjernSammeknytningHovedsøknad(HOVEDSØKNADSID, OPPRETTET_SØKNADSID + 1) }
    }

    @Test
    fun `korrigerHovedsøknad skal gjøre åpen søknad opprettet av saksbehandler til hovedsøknad når hovedsøknad er avbrutt`() {
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn2)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.hentSøknad(HOVEDSØKNADSID) } returns
            HentSøknadResponse(hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!), status = BehandlingStatusType.AVBRUTT))
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns
            HentSøknadResponse(hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!)))

        service.korrigerHovedsøknad(behandling)

        behandling.soknadsid shouldBe OPPRETTET_SØKNADSID
        verify(exactly = 1) { bbmConsumer.fjernSammeknytningHovedsøknad(HOVEDSØKNADSID, OPPRETTET_SØKNADSID) }
        verify(exactly = 0) { bbmConsumer.opprettSøknader(any()) }
    }

    @Test
    fun `korrigerHovedsøknad skal ikke endre hovedsøknad når hovedsøknaden er åpen`() {
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn2)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.hentSøknad(HOVEDSØKNADSID) } returns HentSøknadResponse(hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!)))

        service.korrigerHovedsøknad(behandling)

        behandling.soknadsid shouldBe HOVEDSØKNADSID
        verify(exactly = 0) { bbmConsumer.fjernSammeknytningHovedsøknad(any(), any()) }
        verify(exactly = 0) { bbmConsumer.opprettSøknader(any()) }
    }

    @Test
    fun `synkronisering skal ikke opprette FF-klagesøknad for barn med åpen søknad opprettet av saksbehandler som ikke er sammenknyttet ennå`() {
        val (service, søknadServiceMock) = serviceMedMocketSøknadService()
        barn1.settSomRevurderingsbarn()
        behandling.bidragspliktig!!.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        relevanteKravhavere(barn1)
        mockTilknyttedeSøknader(hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!)))
        every { bbmConsumer.hentÅpneSøknaderForBp(any()) } returns
            HentBPsÅpneSøknaderResponse(
                listOf(hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!)).copy(refVedtaksid = OMGJØR_VEDTAKSID)),
            )

        service.korrigerKlagesøknader(behandling)

        søknadServiceMock.verifiserIngenRevurderingssøknadOpprettet()
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(any()) }
    }

    @Test
    fun `knyttSammenManglendeSøknadsknytninger skal beholde sammenknytning for søknad opprettet av saksbehandler som kun er lagret på BP`() {
        val søknadService = ForholdsmessigFordelingSøknadService(bbmConsumer, mockk(), mockk(), kravhaverService, mockk())
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn2)
        behandling.bidragspliktig!!.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.finnSammenknytningerHovedsøknad(HOVEDSØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(
                søknader = listOf(hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!)), hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!))),
            )

        søknadService.knyttSammenManglendeSøknadsknytningerIBehandling(behandling)

        verify(exactly = 0) { bbmConsumer.fjernSammenknytning(any()) }
        verify(exactly = 0) { bbmConsumer.sammeknyttSøknader(any(), any()) }
        verify(exactly = 0) { bbmConsumer.endreSammenknytningSøknad(any(), any()) }
    }

    @Test
    fun `knyttSammenManglendeSøknadsknytninger skal legge til hovedsøknad i sammenknytningen og knytte manglende søknader til den`() {
        val søknadService = ForholdsmessigFordelingSøknadService(bbmConsumer, mockk(), mockk(), kravhaverService, mockk())
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn2)
        behandling.bidragspliktig!!.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.finnSammenknytningerHovedsøknad(HOVEDSØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(søknader = emptyList())

        søknadService.knyttSammenManglendeSøknadsknytningerIBehandling(behandling)

        verify(exactly = 1) { bbmConsumer.sammeknyttSøknader(HOVEDSØKNADSID, HOVEDSØKNADSID) }
        verify(exactly = 1) { bbmConsumer.sammeknyttSøknader(HOVEDSØKNADSID, OPPRETTET_SØKNADSID) }
        verify(exactly = 0) { bbmConsumer.endreSammenknytningSøknad(any(), any()) }
    }

    @Test
    fun `knyttSammenManglendeSøknadsknytninger skal opprette knytning for hovedsøknad til seg selv etter sammenslåing av behandlinger`() {
        val søknadService = ForholdsmessigFordelingSøknadService(bbmConsumer, mockk(), mockk(), kravhaverService, mockk())
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID), barn1)
        leggTilSøknadForRoller(søknad(OPPRETTET_SØKNADSID), barn2)
        every { bbmConsumer.finnSammenknytningerHovedsøknad(HOVEDSØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(
                hovedsøknadsid = HOVEDSØKNADSID,
                søknader = listOf(hentSøknad(OPPRETTET_SØKNADSID, listOf(barn2.ident!!))),
            )

        søknadService.knyttSammenManglendeSøknadsknytningerIBehandling(behandling)

        verify(exactly = 1) { bbmConsumer.sammeknyttSøknader(HOVEDSØKNADSID, HOVEDSØKNADSID) }
        verify(exactly = 0) { bbmConsumer.sammeknyttSøknader(HOVEDSØKNADSID, OPPRETTET_SØKNADSID) }
        verify(exactly = 0) { bbmConsumer.fjernSammenknytning(any()) }
        verify(exactly = 0) { bbmConsumer.endreSammenknytningSøknad(any(), any()) }
    }

    @Test
    fun `feilregistrerFFSøknad skal ikke feilregistrere søknad opprettet av saksbehandler for revurderingsbarn`() {
        val barnService = ForholdsmessigFordelingBarnService(bbmConsumer, behandlingService, mockk(), mockk(), kravhaverService, mockk())
        barn1.settSomRevurderingsbarn()
        leggTilFFKlagesøknad(barn1)
        leggTilSøknadForRoller(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true), barn1)

        barnService.feilregistrerFFSøknad(barn1)

        verify(exactly = 1) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == FF_KLAGESØKNADSID }) }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == OPPRETTET_SØKNADSID }) }
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
    }

    @Test
    fun `skal knytte søknad i behandlingen som mangler behandlingsid i BBM til behandlingen`() {
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn2)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.hentÅpneSøknaderForBp(any()) } returns
            HentBPsÅpneSøknaderResponse(
                listOf(
                    hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!)).copy(refVedtaksid = OMGJØR_VEDTAKSID, behandlingsid = behandling.id),
                    hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!)).copy(refVedtaksid = OMGJØR_VEDTAKSID, behandlingsid = null),
                    // Søknad som ikke er del av behandlingen skal ikke knyttes til behandlingen
                    hentSøknad(SYSTEM_KLAGESØKNADSID, listOf(barn1.ident!!)).copy(refVedtaksid = OMGJØR_VEDTAKSID, behandlingsid = null),
                ),
            )

        service.knyttSøknaderUtenBehandlingsidTilBehandling(behandling)

        verify(exactly = 1) { bbmConsumer.lagreBehandlingsid(OppdaterBehandlingsidRequest(OPPRETTET_SØKNADSID, null, behandling.id!!)) }
        verify(exactly = 1) { bbmConsumer.lagreBehandlingsid(any()) }
    }

    @Test
    fun `håndterSlettetHovedsøknad skal prioritere søknad opprettet av saksbehandler som ny hovedsøknad`() {
        val systemSøknadsid = OPPRETTET_SØKNADSID - 500
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID, opprettetAvSaksbehandler = true), barn2)
        barn1.leggTilSøknad(søknad(systemSøknadsid))
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns
            HentSøknadResponse(hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = 9999L))

        val nyHovedsøknadsid =
            service.håndterSlettetHovedsøknad(
                hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!), status = BehandlingStatusType.AVBRUTT),
                behandling,
                emptyList(),
                HOVEDSØKNADSID,
                HOVEDSØKNADSID,
            )

        nyHovedsøknadsid shouldBe OPPRETTET_SØKNADSID
        behandling.soknadsid shouldBe OPPRETTET_SØKNADSID
    }

    @Test
    fun `skal ikke opprette revurderingssøknad for barn som ikke er revurderingsbarn når søknad som erstattet FF-klagesøknad slettes`() {
        val (service, søknadServiceMock) = serviceMedMocketSøknadService()
        leggTilFFKlagesøknad(barn1)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns
            mockk { every { søknad } returns hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = HOVEDSØKNADSID) }
        relevanteKravhavere(barn1)
        mockTilknyttedeSøknader(hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!)))

        service.slettEllerGjennopprettKlageSøknader(behandling, OPPRETTET_SØKNADSID)

        søknadServiceMock.verifiserIngenRevurderingssøknadOpprettet()
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
    }

    @Test
    fun `opprettKlageSøknad skal alltid bruke søkt av Nav for søknad opprettet av systemet`() {
        behandling.søknadstype = Behandlingstype.KLAGE
        every { bbmConsumer.hentSøknad(HOVEDSØKNADSID) } returns
            HentSøknadResponse(hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!), refSøknadsid = PÅKLAGET_FF_SØKNADSID))
        every { kravhaverService.hentSisteLøpendeStønader(any(), any()) } returns emptyList()
        val request = slot<OpprettSøknadRequest>()
        every { bbmConsumer.opprettSøknader(capture(request)) } returns OpprettSøknadResponse(GJENOPPRETTET_FF_KLAGESØKNADSID)

        service.opprettKlageSøknad(
            hentSøknad(PÅKLAGET_FF_SØKNADSID, listOf(barn1.ident!!)),
            behandling,
            emptyList(),
            HOVEDSØKNADSID,
        )

        request.captured.søktAv shouldBe SøktAvType.AUTOMATISK
        barn1.finnSøknad(GJENOPPRETTET_FF_KLAGESØKNADSID)!!.søktAvType shouldBe SøktAvType.AUTOMATISK
        barn1.finnSøknad(GJENOPPRETTET_FF_KLAGESØKNADSID)!!.opprettetAvSaksbehandler shouldBe false
        barn1.finnSøknad(GJENOPPRETTET_FF_KLAGESØKNADSID)!!.opprettetAvSystem shouldBe true
    }

    @Test
    fun `opprettKlageSøknad skal opprette én søknad per barn for 18 år FF-søknad med flere barn og knytte alle til hovedsøknaden`() {
        behandling.søknadstype = Behandlingstype.KLAGE
        barn1.stønadstype = Stønadstype.BIDRAG18AAR
        barn2.stønadstype = Stønadstype.BIDRAG18AAR
        every { kravhaverService.hentSisteLøpendeStønader(any(), any()) } returns emptyList()
        val requests = mutableListOf<OpprettSøknadRequest>()
        every { bbmConsumer.opprettSøknader(capture(requests)) } returnsMany
            listOf(OpprettSøknadResponse(GJENOPPRETTET_FF_KLAGESØKNADSID), OpprettSøknadResponse(GJENOPPRETTET_FF_KLAGESØKNADSID + 1))

        val søknadsider =
            service.opprettKlageSøknad(
                hentSøknad(
                    PÅKLAGET_FF_SØKNADSID,
                    listOf(barn1.ident!!, barn2.ident!!),
                    behandlingstype = Behandlingstype.FORHOLDSMESSIG_FORDELING,
                    behandlingstema = Behandlingstema.BIDRAG_18_ÅR,
                ),
                behandling,
                emptyList(),
                HOVEDSØKNADSID,
            )

        søknadsider shouldBe listOf(GJENOPPRETTET_FF_KLAGESØKNADSID, GJENOPPRETTET_FF_KLAGESØKNADSID + 1)
        requests shouldHaveSize 2
        requests.map { it.barnListe.single().personident } shouldBe listOf(barn1.ident, barn2.ident)
        requests.forEach {
            it.behandlingstype shouldBe Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE
            it.behandlingstema shouldBe Behandlingstema.BIDRAG_18_ÅR
            it.hovedsøknadsid shouldBe HOVEDSØKNADSID
            it.refSøknadsid shouldBe PÅKLAGET_FF_SØKNADSID
        }
        barn1.finnSøknad(GJENOPPRETTET_FF_KLAGESØKNADSID) shouldNotBe null
        barn2.finnSøknad(GJENOPPRETTET_FF_KLAGESØKNADSID + 1) shouldNotBe null
    }

    @Test
    fun `opprettKlageSøknad skal opprette én søknad med alle barn når FF-søknad med flere barn ikke gjelder 18 år`() {
        behandling.søknadstype = Behandlingstype.KLAGE
        every { kravhaverService.hentSisteLøpendeStønader(any(), any()) } returns emptyList()
        val request = slot<OpprettSøknadRequest>()
        every { bbmConsumer.opprettSøknader(capture(request)) } returns OpprettSøknadResponse(GJENOPPRETTET_FF_KLAGESØKNADSID)

        val søknadsider =
            service.opprettKlageSøknad(
                hentSøknad(
                    PÅKLAGET_FF_SØKNADSID,
                    listOf(barn1.ident!!, barn2.ident!!),
                    behandlingstype = Behandlingstype.FORHOLDSMESSIG_FORDELING,
                ),
                behandling,
                emptyList(),
                HOVEDSØKNADSID,
            )

        søknadsider shouldBe listOf(GJENOPPRETTET_FF_KLAGESØKNADSID)
        verify(exactly = 1) { bbmConsumer.opprettSøknader(any()) }
        request.captured.barnListe.map { it.personident } shouldBe listOf(barn1.ident, barn2.ident)
    }

    @Test
    fun `opprettKlageSøknad skal opprette én søknad når originalen kun har ett barn`() {
        behandling.søknadstype = Behandlingstype.KLAGE
        every { kravhaverService.hentSisteLøpendeStønader(any(), any()) } returns emptyList()
        val request = slot<OpprettSøknadRequest>()
        every { bbmConsumer.opprettSøknader(capture(request)) } returns OpprettSøknadResponse(GJENOPPRETTET_FF_KLAGESØKNADSID)

        val søknadsider =
            service.opprettKlageSøknad(
                hentSøknad(PÅKLAGET_FF_SØKNADSID, listOf(barn1.ident!!)),
                behandling,
                emptyList(),
                HOVEDSØKNADSID,
            )

        søknadsider shouldBe listOf(GJENOPPRETTET_FF_KLAGESØKNADSID)
        request.captured.barnListe shouldHaveSize 1
        verify(exactly = 1) { bbmConsumer.opprettSøknader(any()) }
    }

    @Test
    fun `opprettKlageSøknad skal gjenbruke søknad opprettet av saksbehandler uten å lagre den som FF-søknad`() {
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { kravhaverService.hentSisteLøpendeStønader(any(), any()) } returns emptyList()
        val brukerSøknad = hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = PÅKLAGET_FF_SØKNADSID)

        val søknadsid =
            service.opprettKlageSøknad(
                hentSøknad(
                    PÅKLAGET_FF_SØKNADSID,
                    listOf(barn1.ident!!, barn2.ident!!),
                    behandlingstype = Behandlingstype.FORHOLDSMESSIG_FORDELING,
                ),
                behandling,
                listOf(brukerSøknad),
                HOVEDSØKNADSID,
            )

        søknadsid shouldBe listOf(OPPRETTET_SØKNADSID)
        verify(exactly = 0) { bbmConsumer.opprettSøknader(any()) }
        assertSoftly(behandling.bidragspliktig!!.finnSøknad(OPPRETTET_SØKNADSID)!!) {
            behandlingstype shouldBe Behandlingstype.KLAGE
            søktAvType shouldBe SøktAvType.BIDRAGSMOTTAKER
            opprettetAvSaksbehandler shouldBe true
            opprettetAvSystem shouldBe false
        }
        barn1.forholdsmessigFordeling!!.søknader.filter { it.søknadsid == OPPRETTET_SØKNADSID } shouldHaveSize 1
        barn2.forholdsmessigFordeling!!.søknader.none { it.søknadsid == OPPRETTET_SØKNADSID } shouldBe true
    }

    private fun leggTilSystemKlagesøknad(vararg barn: Rolle) = leggTilSøknadForRoller(
        søknad(SYSTEM_KLAGESØKNADSID, omgjørSøknadsid = PÅKLAGET_SØKNAD_2_SØKNADSID, opprettetAvSystem = true),
        *barn,
    )

    @Test
    fun `skal legge til FF-detaljer med hovedsøknad for roller i hovedsøknaden som mangler FF-detaljer`() {
        behandling.søknadstype = Behandlingstype.KLAGE
        behandling.forholdsmessigFordeling = null
        behandling.roller.forEach { it.forholdsmessigFordeling = null }
        every { kravhaverService.hentSisteLøpendeStønader(any(), any()) } returns
            listOf(
                LøpendeBidragSakPeriode(
                    sak = Saksnummer(behandling.saksnummer),
                    type = Stønadstype.BIDRAG,
                    kravhaver = Personident(barn1.ident!!),
                    valutakoder = listOf(Valutakode.NOK),
                    periodeFra = YearMonth.parse("2023-01"),
                    periodeTil = null,
                ),
            )

        service.oppdaterFFDetaljerPåRollerIKlage(behandling)

        assertSoftly(barn1.forholdsmessigFordeling!!) {
            delAvOpprinneligBehandling shouldBe true
            erRevurdering shouldBe false
            tilhørerSak shouldBe behandling.saksnummer
            bidragsmottaker shouldBe behandling.bidragsmottaker!!.ident
            løperBidragFra shouldBe YearMonth.parse("2023-01")
            løperBidragTil shouldBe null
            harLøpendeBidrag shouldBe true
            søknader.single().søknadsid shouldBe HOVEDSØKNADSID
            søknader.single().omgjørSøknadsid shouldBe PÅKLAGET_FF_SØKNADSID
        }
        assertSoftly(barn2.forholdsmessigFordeling!!) {
            harLøpendeBidrag shouldBe false
            løperBidragFra shouldBe null
            søknader.single().søknadsid shouldBe HOVEDSØKNADSID
        }
        behandling.bidragsmottaker!!.forholdsmessigFordeling!!.søknader.single().søknadsid shouldBe HOVEDSØKNADSID
        behandling.bidragspliktig!!.forholdsmessigFordeling shouldNotBe null
    }

    @Test
    fun `skal ikke overskrive eksisterende FF-detaljer på roller`() {
        barn1.forholdsmessigFordeling = null
        val eksisterendeFFDetaljerBarn2 = barn2.forholdsmessigFordeling
        val eksisterendeFFDetaljerBM = behandling.bidragsmottaker!!.forholdsmessigFordeling
        every { kravhaverService.hentSisteLøpendeStønader(any(), any()) } returns emptyList()

        service.oppdaterFFDetaljerPåRollerIKlage(behandling)

        barn1.forholdsmessigFordeling shouldNotBe null
        barn2.forholdsmessigFordeling shouldBeSameInstanceAs eksisterendeFFDetaljerBarn2
        behandling.bidragsmottaker!!.forholdsmessigFordeling shouldBeSameInstanceAs eksisterendeFFDetaljerBM
    }

    @Test
    fun `skal ikke hente løpende bidrag når alle søknadsbarn har FF-detaljer`() {
        service.oppdaterFFDetaljerPåRollerIKlage(behandling)

        verify(exactly = 0) { kravhaverService.hentSisteLøpendeStønader(any(), any()) }
    }

    @Test
    fun `skal feilregistrere klagesøknad opprettet av systemet når saksbehandler oppretter søknad for samme barn`() {
        leggTilSystemKlagesøknad(barn1)
        leggTilSøknadForRoller(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true), barn1)
        val opprettetSøknad = hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = PÅKLAGET_SØKNAD_2_SØKNADSID)
        mockTilknyttedeSøknader(hentSøknad(SYSTEM_KLAGESØKNADSID, listOf(barn1.ident!!)))

        service.feilregistrerSøknaderErstattetAvAnnenSøknad(behandling, opprettetSøknad)

        verify(exactly = 1) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == SYSTEM_KLAGESØKNADSID }) }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == OPPRETTET_SØKNADSID }) }
        barn1.søknadStatus(SYSTEM_KLAGESØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
        behandling.bidragsmottaker!!.søknadStatus(SYSTEM_KLAGESØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
    }

    @Test
    fun `skal kun feilregistrere barnet fra klagesøknad opprettet av systemet når andre barn fortsatt er i søknaden`() {
        leggTilSystemKlagesøknad(barn1, barn2)
        leggTilSøknadForRoller(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true), barn1)
        mockTilknyttedeSøknader(
            hentSøknad(SYSTEM_KLAGESØKNADSID, listOf(barn1.ident!!, barn2.ident!!)),
            hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!)),
        )

        service.feilregistrerSøknaderErstattetAvAnnenSøknad(behandling)

        verify(exactly = 1) {
            bbmConsumer.feilregistrerSøknadsbarn(match { it.søknadsid == SYSTEM_KLAGESØKNADSID && it.personidentBarn == barn1.ident })
        }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(any()) }
        barn1.søknadStatus(SYSTEM_KLAGESØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
        barn2.søknadStatus(SYSTEM_KLAGESØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
    }

    @Test
    fun `skal ikke feilregistrere klagesøknad opprettet av systemet når den andre søknaden for barnet ikke er opprettet av saksbehandler`() {
        leggTilSystemKlagesøknad(barn1)
        barn1.leggTilSøknad(søknad(GJENOPPRETTET_FF_KLAGESØKNADSID, omgjørSøknadsid = PÅKLAGET_FF_SØKNADSID))
        mockTilknyttedeSøknader(
            hentSøknad(SYSTEM_KLAGESØKNADSID, listOf(barn1.ident!!)),
            hentSøknad(GJENOPPRETTET_FF_KLAGESØKNADSID, listOf(barn1.ident!!)),
        )

        service.feilregistrerSøknaderErstattetAvAnnenSøknad(behandling)

        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(any()) }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknadsbarn(any()) }
    }

    @Test
    fun `skal ikke feilregistrere noen av søknadene når to søknader for samme barn er opprettet av saksbehandler`() {
        barn1.leggTilSøknad(søknad(SYSTEM_KLAGESØKNADSID))
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        mockTilknyttedeSøknader(
            hentSøknad(SYSTEM_KLAGESØKNADSID, listOf(barn1.ident!!)),
            hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!)),
        )

        service.feilregistrerSøknaderErstattetAvAnnenSøknad(behandling)

        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(any()) }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknadsbarn(any()) }
    }

    private fun mockPåklagetSøknad2MedBarn1() {
        every { bbmConsumer.finnSammenknytningerHovedsøknad(PÅKLAGET_FF_SØKNADSID, any()) } returns
            FinnSammenknytningerHovedsøknadResponse(
                hovedsøknadsid = PÅKLAGET_FF_SØKNADSID,
                søknader =
                listOf(
                    hentSøknad(PÅKLAGET_SØKNAD_2_SØKNADSID, emptyList(), status = BehandlingStatusType.VEDTAK_FATTET).copy(
                        partISøknadListe =
                        listOf(PartISøknad(personident = barn1.ident!!, rolletype = Rolletype.BARN, behandlingstatus = Behandlingstatus.VEDTAK_FATTET)),
                    ),
                ),
            )
        every { bbmConsumer.hentSøknad(HOVEDSØKNADSID) } returns HentSøknadResponse(hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!)))
        every { bbmConsumer.hentÅpneSøknaderForBp(any()) } returns HentBPsÅpneSøknaderResponse(åpneSøknader = emptyList())
        every { kravhaverService.hentSisteLøpendeStønader(any(), any()) } returns emptyList()
    }

    @Test
    fun `skal gjenopprette klagesøknad med søkt av Nav når saksbehandler sletter søknaden som erstattet klagesøknad opprettet av systemet`() {
        behandling.søknadstype = Behandlingstype.KLAGE
        leggTilSøknadForRoller(søknad(SYSTEM_KLAGESØKNADSID, omgjørSøknadsid = PÅKLAGET_SØKNAD_2_SØKNADSID, opprettetAvSystem = true).copy(status = Behandlingstatus.FEILREGISTRERT), barn1)
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns
            HentSøknadResponse(hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = PÅKLAGET_SØKNAD_2_SØKNADSID))
        mockPåklagetSøknad2MedBarn1()
        mockTilknyttedeSøknader(hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!)))
        val request = slot<OpprettSøknadRequest>()
        every { bbmConsumer.opprettSøknader(capture(request)) } returns OpprettSøknadResponse(GJENOPPRETTET_FF_KLAGESØKNADSID)

        service.slettEllerGjennopprettKlageSøknader(behandling, OPPRETTET_SØKNADSID)

        verify(exactly = 1) { bbmConsumer.opprettSøknader(any()) }
        assertSoftly(request.captured) {
            refSøknadsid shouldBe PÅKLAGET_SØKNAD_2_SØKNADSID
            hovedsøknadsid shouldBe HOVEDSØKNADSID
            søktAv shouldBe SøktAvType.AUTOMATISK
            barnListe.map { it.personident } shouldBe listOf(barn1.ident)
        }
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.FEILREGISTRERT
        assertSoftly(barn1.finnSøknad(GJENOPPRETTET_FF_KLAGESØKNADSID)!!) {
            status shouldBe Behandlingstatus.UNDER_BEHANDLING
            søktAvType shouldBe SøktAvType.AUTOMATISK
            opprettetAvSaksbehandler shouldBe false
            opprettetAvSystem shouldBe true
        }
    }

    @Test
    fun `skal ikke gjenopprette klagesøknad når barnet fortsatt har en åpen søknad opprettet av saksbehandler`() {
        behandling.søknadstype = Behandlingstype.KLAGE
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        barn1.leggTilSøknad(søknad(GJENOPPRETTET_FF_KLAGESØKNADSID, opprettetAvSaksbehandler = true))
        every { bbmConsumer.hentSøknad(OPPRETTET_SØKNADSID) } returns
            HentSøknadResponse(hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!), refSøknadsid = PÅKLAGET_SØKNAD_2_SØKNADSID))
        mockPåklagetSøknad2MedBarn1()
        mockTilknyttedeSøknader(
            hentSøknad(HOVEDSØKNADSID, listOf(barn2.ident!!)),
            hentSøknad(GJENOPPRETTET_FF_KLAGESØKNADSID, listOf(barn1.ident!!), refSøknadsid = HOVEDSØKNADSID),
        )

        service.slettEllerGjennopprettKlageSøknader(behandling, OPPRETTET_SØKNADSID)

        verify(exactly = 0) { bbmConsumer.opprettSøknader(any()) }
        barn1.søknadStatus(GJENOPPRETTET_FF_KLAGESØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
    }

    @Test
    fun `skal ikke feilregistrere søknad som ikke er markert som opprettet av systemet selv om hovedsøknaden har samme barn`() {
        leggTilSøknadForRoller(søknad(HOVEDSØKNADSID), barn1)
        // Søknad lagt til fra BBM ved synkronisering har ingen markering av hvem som opprettet den
        barn1.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, omgjørSøknadsid = PÅKLAGET_SØKNAD_2_SØKNADSID))
        mockTilknyttedeSøknader(
            hentSøknad(HOVEDSØKNADSID, listOf(barn1.ident!!)),
            hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!)),
        )

        service.feilregistrerSøknaderErstattetAvAnnenSøknad(behandling)

        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(any()) }
        verify(exactly = 0) { bbmConsumer.feilregistrerSøknadsbarn(any()) }
        barn1.søknadStatus(OPPRETTET_SØKNADSID) shouldBe Behandlingstatus.UNDER_BEHANDLING
    }

    @Test
    fun `synkronisering av søknadsstatuser skal beholde markering av søknad opprettet av saksbehandler for barn som får søknaden lagt til fra BBM`() {
        behandling.bidragspliktig!!.leggTilSøknad(søknad(OPPRETTET_SØKNADSID, opprettetAvSaksbehandler = true))
        val søknadFraBbm =
            hentSøknad(OPPRETTET_SØKNADSID, listOf(barn1.ident!!)).let {
                it.copy(
                    partISøknadListe =
                    it.partISøknadListe +
                        PartISøknad(
                            personident = behandling.bidragspliktig!!.ident,
                            rolletype = Rolletype.BIDRAGSPLIKTIG,
                            behandlingstatus = Behandlingstatus.UNDER_BEHANDLING,
                        ),
                )
            }
        every { kravhaverService.hentÅpneSøknader(any(), any(), any()) } returns listOf(søknadFraBbm)
        val søknadService = ForholdsmessigFordelingSøknadService(bbmConsumer, mockk(), mockk(), kravhaverService, mockk())

        søknadService.oppdaterSøknadStatuserForAlleRoller(behandling)

        assertSoftly(barn1.finnSøknad(OPPRETTET_SØKNADSID)!!) {
            opprettetAvSaksbehandler shouldBe true
            opprettetAvSystem shouldBe false
        }
        behandling.erSøknadOpprettetAvSaksbehandler(OPPRETTET_SØKNADSID) shouldBe true
    }
}
