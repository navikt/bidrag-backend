package no.nav.bidrag.behandling.service

import io.kotest.assertions.assertSoftly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.MockKAnnotations
import io.mockk.every
import io.mockk.impl.annotations.MockK
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import no.nav.bidrag.behandling.consumer.BidragBBMConsumer
import no.nav.bidrag.behandling.consumer.BidragBeløpshistorikkConsumer
import no.nav.bidrag.behandling.consumer.BidragSakConsumer
import no.nav.bidrag.behandling.consumer.BidragTilgangskontrollConsumer
import no.nav.bidrag.behandling.consumer.BidragVedtakConsumer
import no.nav.bidrag.behandling.database.datamodell.GebyrRolle
import no.nav.bidrag.behandling.database.datamodell.GebyrRolleSøknad
import no.nav.bidrag.behandling.database.datamodell.Rolle
import no.nav.bidrag.behandling.database.datamodell.extensions.BehandlingMetadataDo
import no.nav.bidrag.behandling.database.datamodell.extensions.BehandlingMetadataDo.Companion.FF_SIST_SYNKRONISERT
import no.nav.bidrag.behandling.database.datamodell.extensions.BehandlingMetadataDo.Companion.NOTATBESTILLINGER
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordeling
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordelingRolle
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordelingSøknadBarn
import no.nav.bidrag.behandling.database.datamodell.leggTilGebyr
import no.nav.bidrag.behandling.database.repository.BehandlingRepository
import no.nav.bidrag.behandling.dto.v2.behandling.Grunnlagsdatatype
import no.nav.bidrag.behandling.dto.v2.validering.GrunnlagFeilDto
import no.nav.bidrag.behandling.service.forholdsmessigfordeling.ForholdsmessigFordelingService
import no.nav.bidrag.behandling.service.forholdsmessigfordeling.ForholdsmessigFordelingSøknadService
import no.nav.bidrag.behandling.service.forholdsmessigfordeling.LøpendeBidragSakPeriode
import no.nav.bidrag.behandling.utils.stubPersonConsumer
import no.nav.bidrag.behandling.utils.testdata.opprettGyldigBehandlingForBeregningOgVedtak
import no.nav.bidrag.commons.util.IdentConsumer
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
import no.nav.bidrag.generer.testdata.person.genererFødselsnummer
import no.nav.bidrag.transport.behandling.belopshistorikk.response.LøpendeBidragPeriodeResponse
import no.nav.bidrag.transport.behandling.beregning.felles.HentBPsÅpneSøknaderResponse
import no.nav.bidrag.transport.behandling.beregning.felles.HentSøknad
import no.nav.bidrag.transport.behandling.beregning.felles.HentSøknadResponse
import no.nav.bidrag.transport.behandling.beregning.felles.HentSøknaderForBehandlingResponse
import no.nav.bidrag.transport.behandling.beregning.felles.PartISøknad
import no.nav.bidrag.transport.behandling.hendelse.BehandlingStatusType
import no.nav.bidrag.transport.person.Identgruppe
import no.nav.bidrag.transport.person.PersonidentDto
import no.nav.bidrag.transport.søknad.FinnSammenknytningerHovedsøknadResponse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

class ForholdsmessigFordelingServiceSynkroniseringTest {
    @MockK
    lateinit var vedtakConsumer: BidragVedtakConsumer

    @MockK
    lateinit var sakConsumer: BidragSakConsumer

    @MockK
    lateinit var behandlingRepository: BehandlingRepository

    @MockK
    lateinit var behandlingService: BehandlingService

    @MockK
    lateinit var beløpshistorikkConsumer: BidragBeløpshistorikkConsumer

    @MockK
    lateinit var grunnlagService: GrunnlagService

    @MockK
    lateinit var bbmConsumer: BidragBBMConsumer

    @MockK
    lateinit var forsendelseService: ForsendelseService

    @MockK
    lateinit var beregningService: BeregningService

    @MockK
    lateinit var virkningstidspunktService: VirkningstidspunktService

    @MockK
    lateinit var underholdService: UnderholdService

    @MockK
    lateinit var tilgangskontrollConsumer: BidragTilgangskontrollConsumer

    private lateinit var service: ForholdsmessigFordelingService

    @BeforeEach
    fun setUp() {
        MockKAnnotations.init(this)
        service =
            ForholdsmessigFordelingService(
                sakConsumer,
                behandlingRepository,
                behandlingService,
                beløpshistorikkConsumer,
                grunnlagService,
                bbmConsumer,
                vedtakConsumer,

                forsendelseService,
                beregningService,
                virkningstidspunktService,
                underholdService,
            )
        service.grenseSynkroniserFF = "60"

        every { behandlingRepository.lagreMetadataObjekt(any(), eq(FF_SIST_SYNKRONISERT), any()) } returns Unit
        every { grunnlagService.lagreBeløpshistorikkGrunnlag(any()) } returns emptyMap<Grunnlagsdatatype, GrunnlagFeilDto>()
        every { grunnlagService.lagreBeløpshistorikkFraOpprinneligVedtakstidspunktGrunnlag(any()) } returns
            emptyMap<Grunnlagsdatatype, GrunnlagFeilDto>()
        every { bbmConsumer.hentÅpneSøknaderForBp(any()) } returns
            mockk<HentBPsÅpneSøknaderResponse> {
                every { åpneSøknader } returns emptyList()
            }
        every { bbmConsumer.hentSøknad(any()) } returns null
        every { bbmConsumer.hentÅpneSøknaderForBehandling(any()) } returns HentSøknaderForBehandlingResponse(emptyList())
        every { bbmConsumer.feilregistrerSøknad(any()) } returns Unit
        every { bbmConsumer.fjernSammenknytning(any()) } returns Unit
        every { bbmConsumer.endreSammenknytningSøknad(any(), any()) } returns null
        every { bbmConsumer.sammeknyttSøknader(any(), any()) } returns null
        every { beløpshistorikkConsumer.hentAlleLøpendeStønaderIPeriode(any()) } returns
            mockk<LøpendeBidragPeriodeResponse> {
                every { bidragListe } returns emptyList()
            }
        every { underholdService.oppretteUnderholdskostnad(any(), any(), any()) } returns mockk(relaxed = true)
        every { virkningstidspunktService.oppdaterVirkningstidspunkt(any(), any(), any(), any(), any(), any()) } returns Unit
    }

    @Test
    fun `skal fjerne gamle sammenknytninger og legge til manglende hovedsoknad for ff behandling`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
        val forrigeSynkronisering = LocalDateTime.parse("2024-01-01T12:00:00")
        val eksisterendeMetadata = mapOf(FF_SIST_SYNKRONISERT to forrigeSynkronisering.toString(), NOTATBESTILLINGER to "[]")
        behandling.metadata = BehandlingMetadataDo.from(eksisterendeMetadata)
        val tidspunkt = slot<String>()

        val annenSøknad = mockk<HentSøknad> { every { søknadsid } returns 999L }
        every { bbmConsumer.finnSammenknytningerHovedsøknad(behandling.soknadsid!!) } returns
            FinnSammenknytningerHovedsøknadResponse(søknader = listOf(annenSøknad))

        service.synkroniserSøknadsbarnOgRevurderingsbarnForFFBehandling(behandling, ignorerSynkTimer = true)

        verify(exactly = 1) { grunnlagService.lagreBeløpshistorikkGrunnlag(behandling) }
        verify(exactly = 1) { grunnlagService.lagreBeløpshistorikkFraOpprinneligVedtakstidspunktGrunnlag(behandling) }
        verify(exactly = 1) { bbmConsumer.fjernSammenknytning(999L) }
        verify(exactly = 1) { bbmConsumer.sammeknyttSøknader(behandling.soknadsid!!, behandling.soknadsid!!) }
        verify(exactly = 0) { bbmConsumer.endreSammenknytningSøknad(any(), any()) }
        verify(exactly = 1) {
            behandlingRepository.lagreMetadataObjekt(checkNotNull(behandling.id), FF_SIST_SYNKRONISERT, capture(tidspunkt))
        }
        LocalDateTime.parse(tidspunkt.captured) shouldBeGreaterThan forrigeSynkronisering
        behandling.metadata?.toMap() shouldBe eksisterendeMetadata
    }

    @Test
    fun `skal ikke synkronisere sammenknytninger nar behandling ikke er ff`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.forholdsmessigFordeling = null

        service.synkroniserSøknadsbarnOgRevurderingsbarnForFFBehandling(behandling)

        verify(exactly = 0) { bbmConsumer.finnSammenknytningerHovedsøknad(any()) }
        verify(exactly = 0) { bbmConsumer.fjernSammenknytning(any()) }
        verify(exactly = 0) { bbmConsumer.endreSammenknytningSøknad(any(), any()) }
        verify(exactly = 0) { behandlingRepository.lagreMetadataObjekt(any(), eq(FF_SIST_SYNKRONISERT), any()) }
    }

    @Test
    fun `skal ikke endre hovedsoknadsknytning nar hovedsoknad finnes`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)

        val hovedSøknad = mockk<HentSøknad> { every { søknadsid } returns behandling.soknadsid!! }
        every { bbmConsumer.finnSammenknytningerHovedsøknad(behandling.soknadsid!!) } returns
            FinnSammenknytningerHovedsøknadResponse(søknader = listOf(hovedSøknad))

        service.synkroniserSøknadsbarnOgRevurderingsbarnForFFBehandling(behandling)

        verify(exactly = 0) { bbmConsumer.endreSammenknytningSøknad(any(), any()) }
        verify(exactly = 0) { bbmConsumer.fjernSammenknytning(any()) }
        behandling.soknadsid shouldBe behandling.soknadsid
    }

    @Test
    fun `skal feilregistrere duplicate apne ff soknader og beholde eldste`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val rolle = behandling.søknadsbarn.first()

        val eldste =
            opprettSøknad(
                søknadsid = 1001L,
                søknadFomDato = LocalDate.parse("2024-01-01"),
                mottattDato = LocalDate.parse("2024-01-10"),
                behandlingstype = behandling.behandlingstypeForFF,
            )
        val duplikat1 =
            opprettSøknad(
                søknadsid = 1002L,
                søknadFomDato = LocalDate.parse("2024-02-01"),
                mottattDato = LocalDate.parse("2024-02-10"),
                behandlingstype = behandling.behandlingstypeForFF,
            )
        val duplikat2 =
            opprettSøknad(
                søknadsid = 1003L,
                søknadFomDato = LocalDate.parse("2024-03-01"),
                mottattDato = LocalDate.parse("2024-03-10"),
                behandlingstype = behandling.behandlingstypeForFF,
            )

        rolle.forholdsmessigFordeling =
            ForholdsmessigFordelingRolle(
                tilhørerSak = behandling.saksnummer,
                behandlerenhet = behandling.behandlerEnhet,
                delAvOpprinneligBehandling = true,
                erRevurdering = true,
                bidragsmottaker = behandling.bidragsmottaker?.ident,
                søknader = mutableSetOf(eldste, duplikat1, duplikat2),
            )

        service.slettDuplikatForholdsmessigFordelingSøknader(behandling)

        verify(exactly = 1) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == 1002L }) }
        verify(exactly = 1) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == 1003L }) }
        verify(exactly = 1) { bbmConsumer.fjernSammenknytning(1002L) }
        verify(exactly = 1) { bbmConsumer.fjernSammenknytning(1003L) }

        eldste.status shouldBe Behandlingstatus.UNDER_BEHANDLING
        duplikat1.status shouldBe Behandlingstatus.FEILREGISTRERT
        duplikat2.status shouldBe Behandlingstatus.FEILREGISTRERT
    }

    @Test
    fun `skal ikke feilregistrere nar det bare finnes en apen ff soknad`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val rolle = behandling.søknadsbarn.first()

        rolle.forholdsmessigFordeling =
            ForholdsmessigFordelingRolle(
                tilhørerSak = behandling.saksnummer,
                behandlerenhet = behandling.behandlerEnhet,
                delAvOpprinneligBehandling = true,
                erRevurdering = true,
                bidragsmottaker = behandling.bidragsmottaker?.ident,
                søknader =
                mutableSetOf(
                    opprettSøknad(
                        søknadsid = 1001L,
                        søknadFomDato = LocalDate.parse("2024-01-01"),
                        mottattDato = LocalDate.parse("2024-01-10"),
                        behandlingstype = behandling.behandlingstypeForFF,
                    ),
                    opprettSøknad(
                        søknadsid = 2001L,
                        søknadFomDato = LocalDate.parse("2024-01-01"),
                        mottattDato = LocalDate.parse("2024-01-10"),
                        behandlingstype = Behandlingstype.ALDERSJUSTERING,
                    ),
                    opprettSøknad(
                        søknadsid = 2002L,
                        søknadFomDato = LocalDate.parse("2024-01-01"),
                        mottattDato = LocalDate.parse("2024-01-10"),
                        behandlingstype = behandling.behandlingstypeForFF,
                        status = Behandlingstatus.FEILREGISTRERT,
                    ),
                ),
            )

        service.slettDuplikatForholdsmessigFordelingSøknader(behandling)

        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(any()) }
        verify(exactly = 0) { bbmConsumer.fjernSammenknytning(any()) }
    }

    @Test
    fun `skal beholde apen status for duplikat nar feilregistrering i bbm feiler`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val rolle = behandling.søknadsbarn.first()

        val eldste =
            opprettSøknad(
                søknadsid = 1001L,
                søknadFomDato = LocalDate.parse("2024-01-01"),
                mottattDato = LocalDate.parse("2024-01-10"),
                behandlingstype = behandling.behandlingstypeForFF,
            )
        val vellykketDuplikat =
            opprettSøknad(
                søknadsid = 1002L,
                søknadFomDato = LocalDate.parse("2024-02-01"),
                mottattDato = LocalDate.parse("2024-02-10"),
                behandlingstype = behandling.behandlingstypeForFF,
            )
        val feiletDuplikat =
            opprettSøknad(
                søknadsid = 1003L,
                søknadFomDato = LocalDate.parse("2024-03-01"),
                mottattDato = LocalDate.parse("2024-03-10"),
                behandlingstype = behandling.behandlingstypeForFF,
            )

        rolle.forholdsmessigFordeling =
            ForholdsmessigFordelingRolle(
                tilhørerSak = behandling.saksnummer,
                behandlerenhet = behandling.behandlerEnhet,
                delAvOpprinneligBehandling = true,
                erRevurdering = true,
                bidragsmottaker = behandling.bidragsmottaker?.ident,
                søknader = mutableSetOf(eldste, vellykketDuplikat, feiletDuplikat),
            )

        every { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == 1003L }) } throws RuntimeException("BBM feil")

        service.slettDuplikatForholdsmessigFordelingSøknader(behandling)

        verify(exactly = 1) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == 1002L }) }
        verify(exactly = 1) { bbmConsumer.feilregistrerSøknad(match { it.søknadsid == 1003L }) }
        verify(exactly = 1) { bbmConsumer.fjernSammenknytning(1002L) }
        verify(exactly = 0) { bbmConsumer.fjernSammenknytning(1003L) }

        eldste.status shouldBe Behandlingstatus.UNDER_BEHANDLING
        vellykketDuplikat.status shouldBe Behandlingstatus.FEILREGISTRERT
        feiletDuplikat.status shouldBe Behandlingstatus.UNDER_BEHANDLING
    }

    @Test
    fun `skal bare feilregistrere barnet fra duplikat ff soknad nar soknaden har andre barn under behandling`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val rolle = behandling.søknadsbarn.first()

        val eldste =
            opprettSøknad(
                søknadsid = 1001L,
                søknadFomDato = LocalDate.parse("2024-01-01"),
                mottattDato = LocalDate.parse("2024-01-10"),
                behandlingstype = behandling.behandlingstypeForFF,
            )
        val duplikatMedSøsken =
            opprettSøknad(
                søknadsid = 1002L,
                søknadFomDato = LocalDate.parse("2024-02-01"),
                mottattDato = LocalDate.parse("2024-02-10"),
                behandlingstype = behandling.behandlingstypeForFF,
            )
        rolle.forholdsmessigFordeling =
            ForholdsmessigFordelingRolle(
                tilhørerSak = behandling.saksnummer,
                behandlerenhet = behandling.behandlerEnhet,
                delAvOpprinneligBehandling = true,
                erRevurdering = true,
                bidragsmottaker = behandling.bidragsmottaker?.ident,
                søknader = mutableSetOf(eldste, duplikatMedSøsken),
            )

        every { bbmConsumer.hentSøknad(1002L) } returns
            HentSøknadResponse(
                søknad =
                mockk<HentSøknad> {
                    every { partISøknadListe } returns
                        listOf(
                            PartISøknad(personident = rolle.ident, rolletype = Rolletype.BARN, behandlingstatus = Behandlingstatus.UNDER_BEHANDLING),
                            PartISøknad(personident = "søsken", rolletype = Rolletype.BARN, behandlingstatus = Behandlingstatus.UNDER_BEHANDLING),
                        )
                },
            )
        every { bbmConsumer.feilregistrerSøknadsbarn(any()) } returns Unit

        service.slettDuplikatForholdsmessigFordelingSøknader(behandling)

        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(any()) }
        verify(exactly = 1) { bbmConsumer.feilregistrerSøknadsbarn(match { it.søknadsid == 1002L && it.personidentBarn == rolle.ident }) }
        eldste.status shouldBe Behandlingstatus.UNDER_BEHANDLING
        duplikatMedSøsken.status shouldBe Behandlingstatus.FEILREGISTRERT
    }

    @Test
    fun `skal bare feilregistrere barnet fra duplikat ff soknad nar oppslag mot bbm feiler`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val rolle = behandling.søknadsbarn.first()

        val eldste =
            opprettSøknad(
                søknadsid = 1001L,
                søknadFomDato = LocalDate.parse("2024-01-01"),
                mottattDato = LocalDate.parse("2024-01-10"),
                behandlingstype = behandling.behandlingstypeForFF,
            )
        val duplikat =
            opprettSøknad(
                søknadsid = 1002L,
                søknadFomDato = LocalDate.parse("2024-02-01"),
                mottattDato = LocalDate.parse("2024-02-10"),
                behandlingstype = behandling.behandlingstypeForFF,
            )
        rolle.forholdsmessigFordeling =
            ForholdsmessigFordelingRolle(
                tilhørerSak = behandling.saksnummer,
                behandlerenhet = behandling.behandlerEnhet,
                delAvOpprinneligBehandling = true,
                erRevurdering = true,
                bidragsmottaker = behandling.bidragsmottaker?.ident,
                søknader = mutableSetOf(eldste, duplikat),
            )

        every { bbmConsumer.hentSøknad(1002L) } throws RuntimeException("BBM nede")
        every { bbmConsumer.feilregistrerSøknadsbarn(any()) } returns Unit

        service.slettDuplikatForholdsmessigFordelingSøknader(behandling)

        verify(exactly = 0) { bbmConsumer.feilregistrerSøknad(any()) }
        verify(exactly = 1) { bbmConsumer.feilregistrerSøknadsbarn(match { it.søknadsid == 1002L }) }
    }

    @Test
    fun `skal legge til manglende revurderingsbarn fra ff soknad med samme sokt fom dato`() {
        stubPersonConsumer()
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
        val antallBarnFør = behandling.søknadsbarn.size
        val ffSøknad = opprettFFSøknad(behandling, behandling.behandlingstypeForFF)
        every { bbmConsumer.hentÅpneSøknaderForBehandling(behandling.id!!) } returns HentSøknaderForBehandlingResponse(listOf(ffSøknad))

        service.leggTilManglendeBarnFraSøknaderIBehandling(behandling, emptyList())

        assertRevurderingsbarnLagtTil(behandling, antallBarnFør, ffSøknad)
    }

    @Test
    fun `skal legge til manglende revurderingsbarn fra ff klagesoknad i klagebehandling`() {
        stubPersonConsumer()
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.vedtakstype = Vedtakstype.KLAGE
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
        val antallBarnFør = behandling.søknadsbarn.size
        val ffSøknad = opprettFFSøknad(behandling, Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE)
        every { bbmConsumer.hentÅpneSøknaderForBehandling(behandling.id!!) } returns HentSøknaderForBehandlingResponse(listOf(ffSøknad))

        service.leggTilManglendeBarnFraSøknaderIBehandling(behandling, emptyList())

        assertRevurderingsbarnLagtTil(behandling, antallBarnFør, ffSøknad)
    }

    @Test
    fun `skal ikke legge til revurderingsbarn fra ff soknad nar barnet allerede finnes i behandlingen`() {
        stubPersonConsumer()
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
        val eksisterendeBarn = behandling.søknadsbarn.first()
        val antallRollerFør = behandling.roller.size
        val ffSøknad =
            opprettFFSøknad(behandling, behandling.behandlingstypeForFF, barnIdent = eksisterendeBarn.ident!!)
        every { bbmConsumer.hentÅpneSøknaderForBehandling(behandling.id!!) } returns HentSøknaderForBehandlingResponse(listOf(ffSøknad))

        service.leggTilManglendeBarnFraSøknaderIBehandling(behandling, emptyList())

        behandling.roller shouldHaveSize antallRollerFør
        verify(exactly = 0) { underholdService.oppretteUnderholdskostnad(any(), any(), any()) }
        verify(exactly = 0) { virkningstidspunktService.oppdaterVirkningstidspunkt(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `skal legge til manglende revurderingsbarn fra ff soknad som nettopp er knyttet til behandlingen`() {
        stubPersonConsumer()
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.vedtakstype = Vedtakstype.KLAGE
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
        val antallBarnFør = behandling.søknadsbarn.size
        val ffSøknad = opprettFFSøknad(behandling, Behandlingstype.FORHOLDSMESSIG_FORDELING_KLAGE).copy(behandlingsid = null)

        service.leggTilManglendeBarnFraSøknaderIBehandling(behandling, emptyList(), listOf(ffSøknad))

        assertRevurderingsbarnLagtTil(behandling, antallBarnFør, ffSøknad)
    }

    @Test
    fun `skal legge til manglende barn fra ikke ff soknad knyttet til behandlingen som soknadsbarn`() {
        stubPersonConsumer()
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.vedtakstype = Vedtakstype.KLAGE
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
        val antallBarnFør = behandling.søknadsbarn.size
        val søknad = opprettFFSøknad(behandling, Behandlingstype.KLAGE).copy(behandlingsid = null)
        every { sakConsumer.hentSakerPerson(any()) } returns emptyList()
        every { behandlingRepository.finnÅpneBidragsbehandlingerForBp(any(), any()) } returns emptyList()
        every { behandlingService.sendOppdatertHendelse(any(), any()) } returns Unit
        every { behandlingService.lagreBehandling(any()) } answers { firstArg() }

        service.leggTilManglendeBarnFraSøknaderIBehandling(behandling, emptyList(), listOf(søknad))

        behandling.søknadsbarn shouldHaveSize antallBarnFør + 1
        val nyttBarn = behandling.søknadsbarn.find { it.ident == NYTT_BARN_IDENT }!!
        nyttBarn.forholdsmessigFordeling!!.erRevurdering shouldBe false
        nyttBarn.forholdsmessigFordeling!!.søknader.any { it.søknadsid == søknad.søknadsid } shouldBe true
    }

    @Test
    fun `skal legge til manglende bidragsmottaker fra ikke ff soknad i annen sak og knytte barnet til bm`() {
        stubPersonConsumer()
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.vedtakstype = Vedtakstype.KLAGE
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
        val antallBmFør = behandling.alleBidragsmottakere.size
        val søknad =
            opprettFFSøknad(behandling, Behandlingstype.KLAGE).copy(
                søknadsid = 6666L,
                saksnummer = ANNEN_SAK,
                behandlingsid = null,
                partISøknadListe =
                listOf(
                    PartISøknad(
                        personident = ANNEN_BM_IDENT,
                        rolletype = Rolletype.BIDRAGSMOTTAKER,
                        behandlingstatus = Behandlingstatus.UNDER_BEHANDLING,
                        gebyr = true,
                        referanseGebyr = "gebyr_bm2",
                    ),
                    PartISøknad(personident = NYTT_BARN_IDENT, rolletype = Rolletype.BARN, behandlingstatus = Behandlingstatus.UNDER_BEHANDLING),
                ),
            )
        every { sakConsumer.hentSakerPerson(any()) } returns emptyList()
        every { behandlingRepository.finnÅpneBidragsbehandlingerForBp(any(), any()) } returns emptyList()
        every { behandlingService.sendOppdatertHendelse(any(), any()) } returns Unit
        every { behandlingService.lagreBehandling(any()) } answers { firstArg() }

        service.leggTilManglendeBarnFraSøknaderIBehandling(behandling, emptyList(), listOf(søknad))

        behandling.alleBidragsmottakere shouldHaveSize antallBmFør + 1
        val nyBm = behandling.alleBidragsmottakere.find { it.ident == ANNEN_BM_IDENT }!!
        assertSoftly(nyBm.forholdsmessigFordeling!!) {
            tilhørerSak shouldBe ANNEN_SAK
            erRevurdering shouldBe false
            søknader.map { it.søknadsid } shouldBe listOf(søknad.søknadsid)
        }
        nyBm.harGebyrsøknad shouldBe true
        nyBm.gebyrSøknader.find { it.søknadsid == søknad.søknadsid }!!.referanse shouldBe "gebyr_bm2"

        val nyttBarn = behandling.søknadsbarn.find { it.ident == NYTT_BARN_IDENT }!!
        nyttBarn.forholdsmessigFordeling!!.bidragsmottaker shouldBe ANNEN_BM_IDENT
        nyttBarn.bidragsmottaker!!.ident shouldBe ANNEN_BM_IDENT
        verify { underholdService.oppretteUnderholdskostnad(behandling, any(), any()) }
    }

    @Test
    fun `skal fjerne gebyrsoknad for bp og bm nar soknad er avbrutt i bbm`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val bp = behandling.bidragspliktig!!
        val bm = behandling.bidragsmottaker!!
        bp.gebyr = GebyrRolle(gebyrSøknader = mutableSetOf(gebyrSøknad(behandling, 5555L), gebyrSøknad(behandling, 6666L)))
        bm.gebyr = GebyrRolle(gebyrSøknader = mutableSetOf(gebyrSøknad(behandling, 5555L)))
        bm.harGebyrsøknad = true
        val slettetSøknad = opprettFFSøknad(behandling, behandling.behandlingstypeForFF).copy(behandlingStatusType = BehandlingStatusType.AVBRUTT)
        val åpenSøknad = opprettFFSøknad(behandling, behandling.behandlingstypeForFF).copy(søknadsid = 6666L)
        every { bbmConsumer.hentSøknad(5555L) } returns HentSøknadResponse(slettetSøknad)
        every { bbmConsumer.hentSøknad(6666L) } returns HentSøknadResponse(åpenSøknad)

        service.fjernGebyrForFeilregistrerteSøknader(behandling)

        bp.gebyrSøknader.map { it.søknadsid } shouldBe listOf(6666L)
        bm.gebyrSøknader shouldHaveSize 0
        bm.harGebyrsøknad shouldBe false
    }

    @Test
    fun `skal fjerne gebyrsoknad nar alle barn i soknaden er feilregistrert`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val bm = behandling.bidragsmottaker!!
        bm.gebyr = GebyrRolle(gebyrSøknader = mutableSetOf(gebyrSøknad(behandling, 5555L)))
        val søknad = opprettFFSøknad(behandling, behandling.behandlingstypeForFF)
        every { bbmConsumer.hentSøknad(5555L) } returns
            HentSøknadResponse(
                søknad.copy(
                    partISøknadListe =
                    søknad.partISøknadListe.map {
                        if (it.rolletype == Rolletype.BARN) it.copy(behandlingstatus = Behandlingstatus.FEILREGISTRERT) else it
                    },
                ),
            )

        service.fjernGebyrForFeilregistrerteSøknader(behandling)

        bm.gebyrSøknader.none { it.søknadsid == 5555L } shouldBe true
    }

    @Test
    fun `skal ikke fjerne gebyrsoknad nar soknad er apen eller ikke kan hentes fra bbm`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val bm = behandling.bidragsmottaker!!
        bm.gebyr = GebyrRolle(gebyrSøknader = mutableSetOf(gebyrSøknad(behandling, 5555L), gebyrSøknad(behandling, 6666L)))
        every { bbmConsumer.hentSøknad(5555L) } returns HentSøknadResponse(opprettFFSøknad(behandling, behandling.behandlingstypeForFF))
        every { bbmConsumer.hentSøknad(6666L) } returns null

        service.fjernGebyrForFeilregistrerteSøknader(behandling)

        bm.gebyrSøknader.map { it.søknadsid }.toSet() shouldBe setOf(5555L, 6666L)
    }

    @Test
    fun `skal ikke legge til barnet pa nytt nar soknaden har barnet pa en tidligere ident`() {
        stubPersonConsumer()
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.vedtakstype = Vedtakstype.KLAGE
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
        val barn = behandling.søknadsbarn.first().also { it.stønadstype = Stønadstype.BIDRAG }
        val tidligereIdent = genererFødselsnummer()
        val antallRollerFør = behandling.roller.size
        val søknad = opprettFFSøknad(behandling, Behandlingstype.KLAGE, barnIdent = tidligereIdent).copy(behandlingsid = null)

        serviceMedIdentbytte(tidligereIdent, barn.ident!!).leggTilManglendeBarnFraSøknaderIBehandling(behandling, emptyList(), listOf(søknad))

        behandling.roller shouldHaveSize antallRollerFør
    }

    @Test
    fun `skal bare legge til det manglende barnet nar soknaden ogsa har et eksisterende barn pa en tidligere ident`() {
        stubPersonConsumer()
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.vedtakstype = Vedtakstype.KLAGE
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
        val barn = behandling.søknadsbarn.first().also { it.stønadstype = Stønadstype.BIDRAG }
        // Rolle.hashCode bruker stønadstypen, så settet bygges på nytt etter endringen, slik som når rollene leses fra databasen.
        behandling.roller.toList().also { behandling.roller.clear() }.let { behandling.roller.addAll(it) }
        val tidligereIdent = genererFødselsnummer()
        val manglendeBarnIdent = genererFødselsnummer()
        val antallRollerFør = behandling.roller.size
        val søknad =
            opprettFFSøknad(behandling, Behandlingstype.KLAGE, barnIdent = tidligereIdent).let {
                it.copy(
                    behandlingsid = null,
                    partISøknadListe =
                    it.partISøknadListe +
                        PartISøknad(personident = manglendeBarnIdent, rolletype = Rolletype.BARN, behandlingstatus = Behandlingstatus.UNDER_BEHANDLING),
                )
            }
        every { sakConsumer.hentSakerPerson(any()) } returns emptyList()
        every { behandlingRepository.finnÅpneBidragsbehandlingerForBp(any(), any()) } returns emptyList()
        every { behandlingService.sendOppdatertHendelse(any(), any()) } returns Unit
        every { behandlingService.lagreBehandling(any()) } answers { firstArg() }

        serviceMedIdentbytte(tidligereIdent, barn.ident!!).leggTilManglendeBarnFraSøknaderIBehandling(behandling, emptyList(), listOf(søknad))

        behandling.roller shouldHaveSize antallRollerFør + 1
        behandling.roller.filter { it.ident == tidligereIdent } shouldHaveSize 0
    }

    @Test
    fun `skal bruke rollen med samme stonadstype nar barnet har roller pa to identer`() {
        stubPersonConsumer()
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.vedtakstype = Vedtakstype.KLAGE
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
        val barn = behandling.søknadsbarn.first().also { it.stønadstype = Stønadstype.BIDRAG18AAR }
        val tidligereIdent = genererFødselsnummer()
        // Barnet har bidrag på gammel ident og 18-årsbidrag på ny ident. Bidragsrollen ligger først.
        val bidragRolle =
            Rolle(behandling = behandling, rolletype = Rolletype.BARN, ident = tidligereIdent, fødselsdato = barn.fødselsdato, id = 999)
                .also { it.stønadstype = Stønadstype.BIDRAG }
        listOf(bidragRolle).plus(behandling.roller).also { behandling.roller.clear() }.let { behandling.roller.addAll(it) }
        val antallRollerFør = behandling.roller.size
        val søknad =
            opprettFFSøknad(behandling, Behandlingstype.KLAGE, barnIdent = barn.ident!!).let {
                it.copy(
                    behandlingsid = null,
                    behandlingstema = Behandlingstema.BIDRAG_18_ÅR,
                    partISøknadListe =
                    it.partISøknadListe +
                        PartISøknad(personident = genererFødselsnummer(), rolletype = Rolletype.BARN, behandlingstatus = Behandlingstatus.UNDER_BEHANDLING),
                )
            }
        every { sakConsumer.hentSakerPerson(any()) } returns emptyList()
        every { behandlingRepository.finnÅpneBidragsbehandlingerForBp(any(), any()) } returns emptyList()
        every { behandlingService.sendOppdatertHendelse(any(), any()) } returns Unit
        every { behandlingService.lagreBehandling(any()) } answers { firstArg() }

        serviceMedIdentbytte(tidligereIdent, barn.ident!!).leggTilManglendeBarnFraSøknaderIBehandling(behandling, emptyList(), listOf(søknad))

        behandling.roller shouldHaveSize antallRollerFør + 1
        behandling.roller.filter { it.stønadstype == Stønadstype.BIDRAG18AAR && it.ident == barn.ident } shouldHaveSize 1
    }

    @Test
    fun `skal ikke legge til revurderingsbarn fra ff soknad nar soknaden har barnet pa en tidligere ident`() {
        stubPersonConsumer()
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
        val barn = behandling.søknadsbarn.first().also { it.stønadstype = Stønadstype.BIDRAG }
        val tidligereIdent = genererFødselsnummer()
        val antallRollerFør = behandling.roller.size
        val ffSøknad = opprettFFSøknad(behandling, behandling.behandlingstypeForFF, barnIdent = tidligereIdent)
        every { bbmConsumer.hentÅpneSøknaderForBehandling(behandling.id!!) } returns HentSøknaderForBehandlingResponse(listOf(ffSøknad))

        serviceMedIdentbytte(tidligereIdent, barn.ident!!).leggTilManglendeBarnFraSøknaderIBehandling(behandling, emptyList())

        behandling.roller shouldHaveSize antallRollerFør
    }

    @Test
    fun `skal finne apen soknad for barnet nar soknaden har barnet pa en tidligere ident`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val barn = behandling.søknadsbarn.first().also { it.stønadstype = Stønadstype.BIDRAG }
        val tidligereIdent = genererFødselsnummer()
        val søknad = opprettFFSøknad(behandling, Behandlingstype.ENDRING, barnIdent = tidligereIdent)
        val søknadService = ForholdsmessigFordelingSøknadService(bbmConsumer, sakConsumer, forsendelseService, mockk(), virkningstidspunktService)

        val søknader = søknadService.finnApneSoknaderForBarn(listOf(søknad), barn) { if (it == tidligereIdent) barn.ident!! else it }

        søknader.map { it.søknadsid } shouldBe listOf(søknad.søknadsid)
    }

    @Test
    fun `skal finne lopende bidrag for barnet nar belopshistorikken har barnet pa en annen ident`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val barn = behandling.søknadsbarn.first().also { it.stønadstype = Stønadstype.BIDRAG }
        val gjeldendeIdent = genererFødselsnummer()
        val løpendeBidrag =
            LøpendeBidragSakPeriode(
                sak = Saksnummer(behandling.saksnummer),
                type = Stønadstype.BIDRAG,
                kravhaver = Personident(gjeldendeIdent),
                valutakoder = listOf(Valutakode.NOK),
                periodeFra = YearMonth.parse("2023-01"),
                periodeTil = null,
            )

        service.finnLøpendeBidragForBarn(barn, listOf(løpendeBidrag)) { if (it == barn.ident) gjeldendeIdent else it } shouldBe løpendeBidrag
        service.finnLøpendeBidragForBarn(barn, listOf(løpendeBidrag)) { it } shouldBe null
    }

    /** Tjeneste der bidrag-person gir [gjeldendeIdent] som gjeldende ident for både [tidligereIdent] og [gjeldendeIdent] */
    private fun serviceMedIdentbytte(
        tidligereIdent: String,
        gjeldendeIdent: String,
    ): ForholdsmessigFordelingService {
        val identConsumer = mockk<IdentConsumer>()
        val identer = { ident: String ->
            if (ident == tidligereIdent || ident == gjeldendeIdent) {
                listOf(
                    PersonidentDto(gjeldendeIdent, false, Identgruppe.FOLKEREGISTERIDENT),
                    PersonidentDto(tidligereIdent, true, Identgruppe.FOLKEREGISTERIDENT),
                )
            } else {
                listOf(PersonidentDto(ident, false, Identgruppe.FOLKEREGISTERIDENT))
            }
        }
        every { identConsumer.hentPersonidenterBulk(any()) } answers { firstArg<Set<String>>().associateWith(identer) }
        every { identConsumer.hentPersonidenter(any()) } answers { identer(firstArg()) }
        return ForholdsmessigFordelingService(
            sakConsumer,
            behandlingRepository,
            behandlingService,
            beløpshistorikkConsumer,
            grunnlagService,
            bbmConsumer,
            vedtakConsumer,
            forsendelseService,
            beregningService,
            virkningstidspunktService,
            underholdService,
            identConsumer = identConsumer,
        ).also { it.grenseSynkroniserFF = "60" }
    }

    private fun gebyrSøknad(
        behandling: no.nav.bidrag.behandling.database.datamodell.Behandling,
        søknadsid: Long,
    ) = GebyrRolleSøknad(saksnummer = behandling.saksnummer, søknadsid = søknadsid)

    private fun assertRevurderingsbarnLagtTil(
        behandling: no.nav.bidrag.behandling.database.datamodell.Behandling,
        antallBarnFør: Int,
        ffSøknad: HentSøknad,
    ) {
        behandling.søknadsbarn shouldHaveSize antallBarnFør + 1
        val nyttBarn = behandling.søknadsbarn.find { it.ident == NYTT_BARN_IDENT }
        nyttBarn shouldNotBe null
        nyttBarn!!.virkningstidspunkt shouldBe ffSøknad.søknadFomDato
        nyttBarn.forholdsmessigFordeling!!.erRevurdering shouldBe true
        nyttBarn.forholdsmessigFordeling!!.delAvOpprinneligBehandling shouldBe false
        nyttBarn.forholdsmessigFordeling!!.tilhørerSak shouldBe ffSøknad.saksnummer
        nyttBarn.forholdsmessigFordeling!!.revurderingsdatoVedOpprettelseAvFF shouldBe ffSøknad.søknadFomDato
        nyttBarn.forholdsmessigFordeling!!.søknader.any { it.søknadsid == ffSøknad.søknadsid } shouldBe true
        behandling.bidragspliktig!!.forholdsmessigFordeling!!.søknader.any { it.søknadsid == ffSøknad.søknadsid } shouldBe true

        behandling.samvær.any { it.rolle.ident == NYTT_BARN_IDENT } shouldBe true
        behandling.husstandsmedlem.any { it.ident == NYTT_BARN_IDENT } shouldBe true
        verify(exactly = 1) {
            underholdService.oppretteUnderholdskostnad(behandling, match { it.personident?.verdi == NYTT_BARN_IDENT }, any())
        }
        verify(exactly = 1) { virkningstidspunktService.oppdaterVirkningstidspunkt(null, null, behandling, true, any(), any()) }
    }

    @Test
    fun `skal bevare gebyr og innbetalt belop fra bbm for gjenopprettede roller fra ff soknad`() {
        stubPersonConsumer()
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
        val ffSøknad = opprettFFSøknadMedGebyr(behandling)
        every { bbmConsumer.hentÅpneSøknaderForBehandling(behandling.id!!) } returns HentSøknaderForBehandlingResponse(listOf(ffSøknad))

        service.leggTilManglendeBarnFraSøknaderIBehandling(behandling, emptyList())

        val nyttBarn = behandling.søknadsbarn.find { it.ident == NYTT_BARN_IDENT }!!
        assertSoftly<Unit> {
            nyttBarn.harGebyrsøknad shouldBe true
            nyttBarn.innbetaltBeløp shouldBe BigDecimal(1000)
            nyttBarn.gebyrSøknader.find { it.søknadsid == ffSøknad.søknadsid }!!.referanse shouldBe "gebyr_barn"
            behandling.bidragsmottaker!!.harGebyrsøknad shouldBe true
            behandling.bidragsmottaker!!.gebyrSøknader.find { it.søknadsid == ffSøknad.søknadsid }!!.referanse shouldBe "gebyr_bm"
            behandling.bidragspliktig!!.harGebyrsøknad shouldBe true
            behandling.bidragspliktig!!.gebyrSøknader.find { it.søknadsid == ffSøknad.søknadsid }!!.referanse shouldBe "gebyr_bp"
        }
    }

    @Test
    fun `skal ikke overskrive eksisterende gebyr for soknad ved gjenoppretting av roller fra ff soknad`() {
        stubPersonConsumer()
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
        val ffSøknad = opprettFFSøknadMedGebyr(behandling)
        behandling.bidragspliktig!!.leggTilGebyr(
            listOf(GebyrRolleSøknad(saksnummer = behandling.saksnummer, søknadsid = ffSøknad.søknadsid, referanse = "eksisterende")),
        )
        every { bbmConsumer.hentÅpneSøknaderForBehandling(behandling.id!!) } returns HentSøknaderForBehandlingResponse(listOf(ffSøknad))

        service.leggTilManglendeBarnFraSøknaderIBehandling(behandling, emptyList())

        val gebyrBp = behandling.bidragspliktig!!.gebyrSøknader.filter { it.søknadsid == ffSøknad.søknadsid }
        gebyrBp shouldHaveSize 1
        gebyrBp.first().referanse shouldBe "eksisterende"
    }

    private fun opprettFFSøknadMedGebyr(behandling: no.nav.bidrag.behandling.database.datamodell.Behandling) = opprettFFSøknad(behandling, behandling.behandlingstypeForFF).copy(
        partISøknadListe =
        listOf(
            PartISøknad(
                personident = behandling.bidragspliktig!!.ident,
                rolletype = Rolletype.BIDRAGSPLIKTIG,
                gebyr = true,
                referanseGebyr = "gebyr_bp",
            ),
            PartISøknad(
                personident = behandling.bidragsmottaker!!.ident,
                rolletype = Rolletype.BIDRAGSMOTTAKER,
                behandlingstatus = Behandlingstatus.UNDER_BEHANDLING,
                gebyr = true,
                referanseGebyr = "gebyr_bm",
            ),
            PartISøknad(
                personident = NYTT_BARN_IDENT,
                rolletype = Rolletype.BARN,
                behandlingstatus = Behandlingstatus.UNDER_BEHANDLING,
                gebyr = true,
                referanseGebyr = "gebyr_barn",
                innbetaltBeløp = BigDecimal(1000),
            ),
        ),
    )

    private fun opprettFFSøknad(
        behandling: no.nav.bidrag.behandling.database.datamodell.Behandling,
        behandlingstype: Behandlingstype,
        barnIdent: String = NYTT_BARN_IDENT,
    ) = HentSøknad(
        søknadsid = 5555L,
        søknadMottattDato = LocalDate.parse("2024-03-10"),
        søknadFomDato = LocalDate.parse("2024-03-01"),
        behandlingstema = Behandlingstema.BIDRAG,
        behandlingstype = behandlingstype,
        behandlerenhet = behandling.behandlerEnhet,
        saksnummer = behandling.saksnummer,
        behandlingsid = behandling.id,
        innkreving = true,
        søktAvType = SøktAvType.NAV_BIDRAG,
        behandlingStatusType = BehandlingStatusType.UNDER_BEHANDLING,
        partISøknadListe =
        listOf(
            PartISøknad(personident = behandling.bidragsmottaker!!.ident, rolletype = Rolletype.BIDRAGSMOTTAKER, behandlingstatus = Behandlingstatus.UNDER_BEHANDLING),
            PartISøknad(personident = barnIdent, rolletype = Rolletype.BARN, behandlingstatus = Behandlingstatus.UNDER_BEHANDLING),
        ),
    )

    private fun opprettSøknad(
        søknadsid: Long,
        søknadFomDato: LocalDate,
        mottattDato: LocalDate,
        behandlingstype: Behandlingstype,
        status: Behandlingstatus = Behandlingstatus.UNDER_BEHANDLING,
    ) = ForholdsmessigFordelingSøknadBarn(
        mottattDato = mottattDato,
        søknadFomDato = søknadFomDato,
        søktAvType = SøktAvType.NAV_BIDRAG,
        søknadsid = søknadsid,
        behandlingstype = behandlingstype,
        behandlingstema = Behandlingstema.BIDRAG,
        innkreving = true,
        status = status,
        saksnummer = "",
    )

    companion object {
        private const val NYTT_BARN_IDENT = "01011512345"
        private const val ANNEN_BM_IDENT = "01018512345"
        private const val ANNEN_SAK = "2400099"
    }
}
