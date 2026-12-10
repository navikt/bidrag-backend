package no.nav.bidrag.arbeidsflyt.hendelse

import com.github.tomakehurst.wiremock.client.WireMock
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.patch
import com.github.tomakehurst.wiremock.client.WireMock.patchRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.stubFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.verify
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import no.nav.bidrag.arbeidsflyt.UnleashFeatures
import no.nav.bidrag.arbeidsflyt.dto.METADATA_NØKKEL_BEHANDLING_ID
import no.nav.bidrag.arbeidsflyt.dto.METADATA_NØKKEL_SØKNAD_ID
import no.nav.bidrag.arbeidsflyt.dto.OppgaveData
import no.nav.bidrag.arbeidsflyt.dto.OppgaveStatus
import no.nav.bidrag.arbeidsflyt.hendelse.dto.OppgaveKafkaHendelse
import no.nav.bidrag.arbeidsflyt.persistence.entity.Behandling
import no.nav.bidrag.arbeidsflyt.persistence.entity.BehandlingOppgave
import no.nav.bidrag.arbeidsflyt.persistence.entity.BehandlingOppgaveDetaljer
import no.nav.bidrag.arbeidsflyt.persistence.repository.BehandlingRepository
import no.nav.bidrag.arbeidsflyt.service.BehandleBehandlingHendelseService
import no.nav.bidrag.arbeidsflyt.service.BehandleOppgaveHendelseService
import no.nav.bidrag.arbeidsflyt.utils.createOppgave
import no.nav.bidrag.arbeidsflyt.utils.enableUnleashFeature
import no.nav.bidrag.arbeidsflyt.utils.opprettSakForBehandling
import no.nav.bidrag.arbeidsflyt.utils.toHendelse
import no.nav.bidrag.domene.enums.behandling.Behandlingstatus
import no.nav.bidrag.domene.enums.behandling.Behandlingstema
import no.nav.bidrag.domene.enums.behandling.Behandlingstype
import no.nav.bidrag.domene.enums.behandling.TypeBehandling
import no.nav.bidrag.domene.enums.rolle.Rolletype
import no.nav.bidrag.domene.enums.rolle.SøktAvType
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.organisasjon.dto.SaksbehandlerDto
import no.nav.bidrag.transport.behandling.behandling.BehandlingDetaljerDtoV2
import no.nav.bidrag.transport.behandling.behandling.ForholdmessigFordelingDetaljerDto
import no.nav.bidrag.transport.behandling.behandling.RolleDto
import no.nav.bidrag.transport.behandling.behandling.RolleSøknadDto
import no.nav.bidrag.transport.behandling.hendelse.BehandlingHendelse
import no.nav.bidrag.transport.behandling.hendelse.BehandlingHendelseBarn
import no.nav.bidrag.transport.behandling.hendelse.BehandlingHendelseType
import no.nav.bidrag.transport.behandling.hendelse.BehandlingStatusType
import no.nav.bidrag.transport.felles.Sporingsdata
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.client.HttpServerErrorException
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Tester for [BehandleBehandlingHendelseService] sin overføring av oppgaver til saksbehandleren
 * som opprettet en forholdsmessig fordeling (FF) på en behandling.
 */
internal class BehandlingHendelseFFOverforingTest : AbstractBehandleHendelseTest() {
    @Autowired
    lateinit var behandleHendelseService: BehandleBehandlingHendelseService

    @Autowired
    lateinit var behandleOppgaveHendelseService: BehandleOppgaveHendelseService

    @Autowired
    lateinit var behandlingRepository: BehandlingRepository

    companion object {
        private const val OPPGAVE_ID = 555L
        private const val SAKSNUMMER = "123456"
        private const val SAKSBEHANDLER_SOM_OPPRETTET_FF = "Z000001"
        private const val ENHET_SOM_OPPRETTET_FF = "4812"
        private const val ANNEN_SAKSBEHANDLER = "Z111111"
        private const val ANNEN_ENHET = "4806"
    }

    private fun stubHentBehandlingDetaljer(
        behandlingsid: Long,
        forholdsmessigFordeling: ForholdmessigFordelingDetaljerDto? =
            ForholdmessigFordelingDetaljerDto(
                barn = emptyList(),
                opprettetAvSaksbehandler = SAKSBEHANDLER_SOM_OPPRETTET_FF,
                opprettetAvEnhet = ENHET_SOM_OPPRETTET_FF,
            ),
        roller: Set<RolleDto> = emptySet(),
        erVedtakFattet: Boolean = false,
    ) {
        val respons =
            BehandlingDetaljerDtoV2(
                id = behandlingsid,
                type = TypeBehandling.BIDRAG,
                vedtakstype = Vedtakstype.ENDRING,
                erKlageEllerOmgjøring = false,
                opprettetTidspunkt = LocalDateTime.now(),
                søktFomDato = LocalDate.parse("2020-06-01"),
                mottattdato = LocalDate.parse("2020-06-01"),
                søktAv = SøktAvType.BIDRAGSMOTTAKER,
                søknadsid = 123,
                behandlerenhet = ANNEN_ENHET,
                saksnummer = SAKSNUMMER,
                opprettetAv = SaksbehandlerDto("Z999999", "Testbruker"),
                forholdsmessigFordeling = forholdsmessigFordeling,
                roller = roller,
                erVedtakFattet = erVedtakFattet,
            )
        stubFor(
            get(urlPathEqualTo("/behandling/api/v2/behandling/detaljer/$behandlingsid"))
                .willReturn(
                    aResponse()
                        .withHeader(HttpHeaders.CONNECTION, "close")
                        .withHeader(HttpHeaders.CONTENT_TYPE, "application/json")
                        .withStatus(HttpStatus.OK.value())
                        .withBody(objectMapper.writeValueAsString(respons)),
                ),
        )
    }

    private fun opprettHendelse(behandlingsid: Long): BehandlingHendelse = BehandlingHendelse(
        type = BehandlingHendelseType.OPPRETTET,
        status = BehandlingStatusType.UNDER_BEHANDLING,
        vedtakstype = Vedtakstype.ENDRING,
        behandlingsid = behandlingsid,
        opprettetTidspunkt = LocalDateTime.now(),
        endretTidspunkt = LocalDateTime.now(),
        behandlerEnhet = ANNEN_ENHET,
        søknadsid = 123,
        mottattDato = LocalDate.parse("2020-06-01"),
        sporingsdata = Sporingsdata("test", "test", "test", enhetsnummer = ANNEN_ENHET),
        barn = listOf(opprettBarn()),
    )

    private fun opprettBarn() = BehandlingHendelseBarn(
        saksnummer = SAKSNUMMER,
        behandlingstype = Behandlingstype.ENDRING,
        behandlingstema = Behandlingstema.BIDRAG,
        status = Behandlingstatus.UNDER_BEHANDLING,
        stønadstype = Stønadstype.BIDRAG,
        engangsbeløptype = null,
        søktAv = SøktAvType.BIDRAGSMOTTAKER,
        søktFraDato = LocalDate.parse("2020-06-01"),
        ident = "123213",
        søknadsid = 123,
        behandlerEnhet = ANNEN_ENHET,
    )

    /**
     * Stubber oppgavesøket som både brukes for å avgjøre om det finnes åpne søknadsoppgaver
     * og for å finne oppgaver som eventuelt skal overføres etter at FF er opprettet.
     * Scoper stubben til [SAKSNUMMER] slik at et søk med feil saksnummer ikke ved en
     * feiltakelse matcher og skjuler en logikkfeil.
     */
    private fun stubOppgaveForSaken(
        behandlingsid: Long,
        tilordnetRessurs: String?,
        tildeltEnhetsnr: String?,
        status: OppgaveStatus? = OppgaveStatus.OPPRETTET,
    ) {
        stubHentOppgaveContaining(
            oppgaver =
            listOf(
                søknadsoppgave(
                    id = OPPGAVE_ID,
                    behandlingsid = behandlingsid,
                    tilordnetRessurs = tilordnetRessurs,
                    tildeltEnhetsnr = tildeltEnhetsnr,
                    status = status,
                ),
            ),
            "saksreferanse" to SAKSNUMMER,
        )
    }

    private fun verifyHentBehandlingDetaljerKalt(
        behandlingsid: Long,
        antall: Int,
    ) {
        verify(antall, getRequestedFor(urlPathEqualTo("/behandling/api/v2/behandling/detaljer/$behandlingsid")))
    }

    private fun verifyOppgaveOverfortTilSaksbehandler(
        saksbehandler: String,
        enhet: String?,
    ) {
        val overførtRequest = getOppgaveEndretRequest(oppgaveId = OPPGAVE_ID)
        overførtRequest.shouldNotBeNull()
        overførtRequest.tilordnetRessurs shouldBe saksbehandler
        overførtRequest.tildeltEnhetsnr shouldBe enhet
    }

    private fun hentBehandling(behandlingsid: Long): Behandling {
        val behandling = behandlingRepository.finnForBehandlingId(behandlingsid)
        behandling.shouldNotBeNull()
        return behandling
    }

    @Test
    fun `skal bruke siste data fra behandlingsdetaljer i stedet for innholdet i hendelsen`() {
        val behandlingsid = 555590L
        val hendelse = opprettHendelse(behandlingsid)
        stubHentSak(opprettSakForBehandling(hendelse.barn.first()))
        stubOppgaveForSaken(behandlingsid, tilordnetRessurs = SAKSBEHANDLER_SOM_OPPRETTET_FF, tildeltEnhetsnr = ENHET_SOM_OPPRETTET_FF)
        stubHentBehandlingDetaljer(
            behandlingsid,
            erVedtakFattet = true,
            roller =
            setOf(
                RolleDto(
                    id = 1,
                    rolletype = Rolletype.BARN,
                    delAvOpprinneligBehandling = true,
                    erRevurdering = false,
                    ident = "123213",
                    stønadstype = Stønadstype.BIDRAG,
                    saksnummer = SAKSNUMMER,
                    søknader =
                    listOf(
                        RolleSøknadDto(
                            søknadsId = 999,
                            vedtakstype = Vedtakstype.KLAGE,
                            søknadFra = SøktAvType.BIDRAGSPLIKTIG,
                            enhet = ENHET_SOM_OPPRETTET_FF,
                            behandlingstype = Behandlingstype.KLAGE,
                        ),
                    ),
                ),
            ),
        )

        behandleHendelseService.behandleHendelse(hendelse)

        val lagretHendelse = hentBehandling(behandlingsid).hendelse!!
        lagretHendelse.type shouldBe BehandlingHendelseType.AVSLUTTET
        lagretHendelse.barn.map { it.søknadsid } shouldBe listOf(999L)
        lagretHendelse.barn.first().status shouldBe Behandlingstatus.VEDTAK_FATTET
        lagretHendelse.barn.first().behandlingstype shouldBe Behandlingstype.KLAGE
        lagretHendelse.barn.first().søktAv shouldBe SøktAvType.BIDRAGSPLIKTIG
        lagretHendelse.sporingsdata.correlationId shouldBe hendelse.sporingsdata.correlationId
    }

    @Test
    fun `skal overføre oppgave til saksbehandler som opprettet FF`() {
        val behandlingsid = 555555L
        val hendelse = opprettHendelse(behandlingsid)
        stubHentSak(opprettSakForBehandling(hendelse.barn.first()))
        stubOppgaveForSaken(behandlingsid, tilordnetRessurs = ANNEN_SAKSBEHANDLER, tildeltEnhetsnr = ANNEN_ENHET)
        stubHentBehandlingDetaljer(behandlingsid)

        behandleHendelseService.behandleHendelse(hendelse)

        verifyHentBehandlingDetaljerKalt(behandlingsid, antall = 1)
        verifyOppgaveOverfortTilSaksbehandler(SAKSBEHANDLER_SOM_OPPRETTET_FF, ENHET_SOM_OPPRETTET_FF)
        hentBehandling(behandlingsid).oppgaverOverførtEtterFFOpprettet.shouldNotBeNull()
    }

    @Test
    fun `skal ikke overføre oppgave hvis den allerede er tilordnet saksbehandler som opprettet FF`() {
        val behandlingsid = 555556L
        val hendelse = opprettHendelse(behandlingsid)
        stubHentSak(opprettSakForBehandling(hendelse.barn.first()))
        stubOppgaveForSaken(behandlingsid, tilordnetRessurs = SAKSBEHANDLER_SOM_OPPRETTET_FF, tildeltEnhetsnr = ENHET_SOM_OPPRETTET_FF)
        stubHentBehandlingDetaljer(behandlingsid)

        behandleHendelseService.behandleHendelse(hendelse)

        verifyOppgaveNotEndret()
        hentBehandling(behandlingsid).oppgaverOverførtEtterFFOpprettet.shouldNotBeNull()
    }

    @Test
    fun `skal ikke overføre oppgave hvis behandling ikke har forholdsmessig fordeling`() {
        val behandlingsid = 555557L
        val hendelse = opprettHendelse(behandlingsid)
        stubHentSak(opprettSakForBehandling(hendelse.barn.first()))
        stubOppgaveForSaken(behandlingsid, tilordnetRessurs = ANNEN_SAKSBEHANDLER, tildeltEnhetsnr = ANNEN_ENHET)
        stubHentBehandlingDetaljer(behandlingsid, forholdsmessigFordeling = null)

        behandleHendelseService.behandleHendelse(hendelse)

        verifyOppgaveNotEndret()
        hentBehandling(behandlingsid).oppgaverOverførtEtterFFOpprettet.shouldBeNull()
    }

    @Test
    fun `skal ikke overføre oppgaver på nytt ved påfølgende hendelser for samme behandling (hindre dobbel prosessering)`() {
        val behandlingsid = 555558L
        val hendelse = opprettHendelse(behandlingsid)
        stubHentSak(opprettSakForBehandling(hendelse.barn.first()))
        stubOppgaveForSaken(behandlingsid, tilordnetRessurs = ANNEN_SAKSBEHANDLER, tildeltEnhetsnr = ANNEN_ENHET)
        stubHentBehandlingDetaljer(behandlingsid)

        behandleHendelseService.behandleHendelse(hendelse)
        verify(1, patchRequestedFor(urlEqualTo("/oppgave/api/v1/oppgaver/$OPPGAVE_ID")))
        verifyHentBehandlingDetaljerKalt(behandlingsid, antall = 1)

        val overførtTidspunktEtterFørsteKall = hentBehandling(behandlingsid).oppgaverOverførtEtterFFOpprettet
        overførtTidspunktEtterFørsteKall.shouldNotBeNull()

        // Send samme hendelse på nytt (feks pga replay/duplikat) med nytt endret tidspunkt
        val andreHendelse = hendelse.copy(endretTidspunkt = LocalDateTime.now().plusMinutes(1))
        behandleHendelseService.behandleHendelse(andreHendelse)

        // FF-detaljer hentes på nytt for hver hendelse ...
        verifyHentBehandlingDetaljerKalt(behandlingsid, antall = 2)
        // ... men oppgaven skal fremdeles kun ha blitt overført én gang totalt
        verify(1, patchRequestedFor(urlEqualTo("/oppgave/api/v1/oppgaver/$OPPGAVE_ID")))

        hentBehandling(behandlingsid).oppgaverOverførtEtterFFOpprettet shouldBe overførtTidspunktEtterFørsteKall
    }

    private fun søknadsoppgave(
        id: Long,
        behandlingsid: Long,
        tilordnetRessurs: String?,
        tildeltEnhetsnr: String?,
        status: OppgaveStatus? = OppgaveStatus.OPPRETTET,
    ) = OppgaveData(
        id = id,
        versjon = 1,
        saksreferanse = SAKSNUMMER,
        tema = "BID",
        tildeltEnhetsnr = tildeltEnhetsnr,
        tilordnetRessurs = tilordnetRessurs,
        status = status,
        metadata =
        mapOf(
            METADATA_NØKKEL_SØKNAD_ID to "123",
            METADATA_NØKKEL_BEHANDLING_ID to behandlingsid.toString(),
        ),
    )

    private fun førsteFFOverføring(behandlingsid: Long): BehandlingHendelse {
        val hendelse = opprettHendelse(behandlingsid)
        stubHentSak(opprettSakForBehandling(hendelse.barn.first()))
        stubOppgaveForSaken(behandlingsid, tilordnetRessurs = ANNEN_SAKSBEHANDLER, tildeltEnhetsnr = ANNEN_ENHET)
        stubHentBehandlingDetaljer(behandlingsid)
        behandleHendelseService.behandleHendelse(hendelse)
        hentBehandling(behandlingsid).oppgaverOverførtEtterFFOpprettet.shouldNotBeNull()
        WireMock.resetAllRequests()
        return hendelse.copy(type = BehandlingHendelseType.ENDRET, endretTidspunkt = LocalDateTime.now().plusMinutes(1))
    }

    @Test
    fun `skal overføre nye oppgaver til saksbehandler som har eksisterende oppgave etter FF allerede er overført`() {
        val behandlingsid = 555562L
        val nyOppgaveId = 556L
        val andreHendelse = førsteFFOverføring(behandlingsid)
        stubHentOppgaveContaining(
            listOf(
                søknadsoppgave(OPPGAVE_ID, behandlingsid, tilordnetRessurs = ANNEN_SAKSBEHANDLER, tildeltEnhetsnr = ANNEN_ENHET),
                søknadsoppgave(nyOppgaveId, behandlingsid, tilordnetRessurs = null, tildeltEnhetsnr = ENHET_SOM_OPPRETTET_FF),
            ),
        )

        behandleHendelseService.behandleHendelse(andreHendelse)

        verify(0, patchRequestedFor(urlEqualTo("/oppgave/api/v1/oppgaver/$OPPGAVE_ID")))
        val overførtRequest = getOppgaveEndretRequest(oppgaveId = nyOppgaveId)
        overførtRequest.shouldNotBeNull()
        overførtRequest.tilordnetRessurs shouldBe ANNEN_SAKSBEHANDLER
        overførtRequest.tildeltEnhetsnr shouldBe ANNEN_ENHET
    }

    @Test
    fun `skal ikke overføre nye oppgaver etter FF allerede er overført hvis ingen oppgaver er tilordnet saksbehandler`() {
        val behandlingsid = 555563L
        val andreHendelse = førsteFFOverføring(behandlingsid)
        stubHentOppgaveContaining(
            listOf(søknadsoppgave(OPPGAVE_ID, behandlingsid, tilordnetRessurs = null, tildeltEnhetsnr = ANNEN_ENHET)),
        )

        behandleHendelseService.behandleHendelse(andreHendelse)

        verifyOppgaveNotEndret()
    }

    @Test
    fun `skal ikke overføre nye oppgaver etter FF allerede er overført hvis FF mangler saksbehandler`() {
        val behandlingsid = 555564L
        val andreHendelse = førsteFFOverføring(behandlingsid)
        stubHentBehandlingDetaljer(
            behandlingsid,
            forholdsmessigFordeling = ForholdmessigFordelingDetaljerDto(barn = emptyList(), opprettetAvEnhet = ENHET_SOM_OPPRETTET_FF),
        )
        stubHentOppgaveContaining(
            listOf(
                søknadsoppgave(OPPGAVE_ID, behandlingsid, tilordnetRessurs = ANNEN_SAKSBEHANDLER, tildeltEnhetsnr = ANNEN_ENHET),
                søknadsoppgave(556L, behandlingsid, tilordnetRessurs = null, tildeltEnhetsnr = ANNEN_ENHET),
            ),
        )

        behandleHendelseService.behandleHendelse(andreHendelse)

        verifyOppgaveNotEndret()
    }

    @Test
    fun `skal overføre oppgave til enhet når FF er overført til enhet`() {
        val behandlingsid = 555560L
        val hendelse = opprettHendelse(behandlingsid)
        stubHentSak(opprettSakForBehandling(hendelse.barn.first()))
        stubOppgaveForSaken(behandlingsid, tilordnetRessurs = null, tildeltEnhetsnr = ANNEN_ENHET)
        stubHentBehandlingDetaljer(
            behandlingsid,
            forholdsmessigFordeling = ForholdmessigFordelingDetaljerDto(barn = emptyList(), overførtTilEnhet = ENHET_SOM_OPPRETTET_FF),
        )

        behandleHendelseService.behandleHendelse(hendelse)

        val overførtRequest = getOppgaveEndretRequest(oppgaveId = OPPGAVE_ID)
        overførtRequest.shouldNotBeNull()
        overførtRequest.tildeltEnhetsnr shouldBe ENHET_SOM_OPPRETTET_FF
        hentBehandling(behandlingsid).oppgaverOverførtEtterFFOpprettet.shouldNotBeNull()
    }

    @Test
    fun `skal ikke overføre oppgave når den allerede er på enheten FF ble overført til`() {
        val behandlingsid = 555561L
        val hendelse = opprettHendelse(behandlingsid)
        stubHentSak(opprettSakForBehandling(hendelse.barn.first()))
        stubOppgaveForSaken(behandlingsid, tilordnetRessurs = null, tildeltEnhetsnr = ENHET_SOM_OPPRETTET_FF)
        stubHentBehandlingDetaljer(
            behandlingsid,
            forholdsmessigFordeling = ForholdmessigFordelingDetaljerDto(barn = emptyList(), overførtTilEnhet = ENHET_SOM_OPPRETTET_FF),
        )

        behandleHendelseService.behandleHendelse(hendelse)

        verifyOppgaveNotEndret()
        hentBehandling(behandlingsid).oppgaverOverførtEtterFFOpprettet.shouldNotBeNull()
    }

    @Test
    fun `skal oppdatere hovedbehandlingen og den flyttede oppgaven ved enhetsbytte på hovedsaken`() {
        val behandlingsid = 555569L
        val oppgave = klargjørOppgaveFlyttetVedEnhetsbytte(behandlingsid, SAKSNUMMER, "654321")

        behandleOppgaveHendelseService.behandleOppgaveHendelse(oppgave.toHendelse(OppgaveKafkaHendelse.Hendelse.Hendelsestype.OPPGAVE_ENDRET))

        verifyOppgaveNotEndret()
        val behandling = hentBehandling(behandlingsid)
        behandling.enhet shouldBe ANNEN_ENHET
        behandling.oppgave!!.oppgaver.associate { it.oppgaveId to it.enhet } shouldBe
            mapOf(OPPGAVE_ID to ANNEN_ENHET, OPPGAVE_ID + 1 to ENHET_SOM_OPPRETTET_FF)
    }

    @Test
    fun `skal ikke endre enheten på hovedbehandlingen eller søskenoppgaven når en annen sak flyttes`() {
        val behandlingsid = 555570L
        val oppgave = klargjørOppgaveFlyttetVedEnhetsbytte(behandlingsid, "654321", SAKSNUMMER)

        behandleOppgaveHendelseService.behandleOppgaveHendelse(oppgave.toHendelse(OppgaveKafkaHendelse.Hendelse.Hendelsestype.OPPGAVE_ENDRET))

        verifyOppgaveNotEndret()
        val behandling = hentBehandling(behandlingsid)
        behandling.enhet shouldBe ENHET_SOM_OPPRETTET_FF
        behandling.oppgave!!.oppgaver.associate { it.oppgaveId to it.enhet } shouldBe
            mapOf(OPPGAVE_ID to ANNEN_ENHET, OPPGAVE_ID + 1 to ENHET_SOM_OPPRETTET_FF)
    }

    private fun klargjørOppgaveFlyttetVedEnhetsbytte(behandlingsid: Long, flyttetSak: String, urørtSak: String): OppgaveData {
        behandlingRepository.save(
            Behandling(
                behandlingsid = behandlingsid,
                søknadsid = 123,
                oppgave = BehandlingOppgave(
                    oppgaver = setOf(
                        BehandlingOppgaveDetaljer(flyttetSak, OPPGAVE_ID, ENHET_SOM_OPPRETTET_FF, 123),
                        BehandlingOppgaveDetaljer(urørtSak, OPPGAVE_ID + 1, ENHET_SOM_OPPRETTET_FF, 456),
                    ),
                ),
                status = BehandlingStatusType.UNDER_BEHANDLING,
                mottattDato = LocalDate.parse("2020-06-01"),
                enhet = ENHET_SOM_OPPRETTET_FF,
            ),
        )
        testDataGenerator.opprettOppgave(
            createOppgave(OPPGAVE_ID, journalpostId = "", oppgaveType = "BEH_SAK")
                .copy(søknadsoppgave = true, tildeltEnhetsnr = ENHET_SOM_OPPRETTET_FF),
        )
        stubHentBehandlingDetaljer(behandlingsid)
        val oppgave = søknadsoppgave(OPPGAVE_ID, behandlingsid, tilordnetRessurs = null, tildeltEnhetsnr = ANNEN_ENHET)
            .copy(saksreferanse = flyttetSak, oppgavetype = "BEH_SAK", endretAv = "bidrag-oppgave")
        stubHentOppgave(oppgave.id, oppgave)
        return oppgave
    }

    @Test
    fun `skal beholde eksisterende ufordelt oppgave på flyttet enhet mens nye FF-oppgaver overføres`() {
        val behandlingsid = 555565L
        val andreHendelse = førsteFFOverføring(behandlingsid)
        val eksisterendeFlyttetOppgave =
            søknadsoppgave(
                id = OPPGAVE_ID,
                behandlingsid = behandlingsid,
                tilordnetRessurs = null,
                tildeltEnhetsnr = "4833",
            ).copy(endretAv = "bidrag-arbeidsflyt")
        val oppgaveSomStyrerFFOverføring =
            søknadsoppgave(
                id = 556L,
                behandlingsid = behandlingsid,
                tilordnetRessurs = SAKSBEHANDLER_SOM_OPPRETTET_FF,
                tildeltEnhetsnr = ENHET_SOM_OPPRETTET_FF,
            )
        val nyOppgave = søknadsoppgave(
            id = 557L,
            behandlingsid = behandlingsid,
            tilordnetRessurs = null,
            tildeltEnhetsnr = ANNEN_ENHET,
        ).copy(endretAv = "bidrag-oppgave")
        val oppgaver = listOf(eksisterendeFlyttetOppgave, oppgaveSomStyrerFFOverføring, nyOppgave)
        stubHentOppgaveContaining(oppgaver, "metadataverdi" to behandlingsid.toString())
        stubHentOppgaveContaining(oppgaver, "saksreferanse" to SAKSNUMMER)

        behandleHendelseService.behandleHendelse(andreHendelse)

        verify(0, patchRequestedFor(urlEqualTo("/oppgave/api/v1/oppgaver/$OPPGAVE_ID")))
        val overførtRequest = getOppgaveEndretRequest(oppgaveId = nyOppgave.id)
        overførtRequest.shouldNotBeNull()
        overførtRequest.tilordnetRessurs shouldBe SAKSBEHANDLER_SOM_OPPRETTET_FF
        overførtRequest.tildeltEnhetsnr shouldBe ENHET_SOM_OPPRETTET_FF
    }

    @Test
    fun `skal utføre første FF-tilordning selv om oppgaven sist er endret av bidrag-oppgave`() {
        val behandlingsid = 555566L
        val hendelse = opprettHendelse(behandlingsid)
        stubHentSak(opprettSakForBehandling(hendelse.barn.first()))
        stubHentBehandlingDetaljer(behandlingsid)
        val oppgave = søknadsoppgave(OPPGAVE_ID, behandlingsid, tilordnetRessurs = null, tildeltEnhetsnr = ANNEN_ENHET)
            .copy(endretAv = "bidrag-oppgave")
        stubHentOppgaveContaining(listOf(oppgave), "saksreferanse" to SAKSNUMMER)

        behandleHendelseService.behandleHendelse(hendelse)

        verifyOppgaveOverfortTilSaksbehandler(SAKSBEHANDLER_SOM_OPPRETTET_FF, ENHET_SOM_OPPRETTET_FF)
        hentBehandling(behandlingsid).oppgaverOverførtEtterFFOpprettet.shouldNotBeNull()
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun `skal prøve nye FF-oppgaver på nytt etter delvis feil uten å lagre dem som kjente`() {
        val behandlingsid = 555567L
        val andreHendelse = førsteFFOverføring(behandlingsid)
        val eksisterendeOppgave = søknadsoppgave(
            OPPGAVE_ID,
            behandlingsid,
            tilordnetRessurs = SAKSBEHANDLER_SOM_OPPRETTET_FF,
            tildeltEnhetsnr = ENHET_SOM_OPPRETTET_FF,
        )
        val førsteNyeOppgave = søknadsoppgave(557L, behandlingsid, tilordnetRessurs = null, tildeltEnhetsnr = ANNEN_ENHET)
        val andreNyeOppgave = søknadsoppgave(558L, behandlingsid, tilordnetRessurs = null, tildeltEnhetsnr = ANNEN_ENHET)
        stubHentOppgaveContaining(listOf(eksisterendeOppgave, førsteNyeOppgave, andreNyeOppgave))
        stubFor(patch(urlEqualTo("/oppgave/api/v1/oppgaver/${andreNyeOppgave.id}")).willReturn(aResponse().withStatus(500)))

        shouldThrow<HttpServerErrorException> {
            behandleHendelseService.behandleHendelse(andreHendelse)
        }

        hentBehandling(behandlingsid).oppgave!!.oppgaver.map { it.oppgaveId } shouldBe listOf(OPPGAVE_ID)
        verify(1, patchRequestedFor(urlEqualTo("/oppgave/api/v1/oppgaver/${førsteNyeOppgave.id}")))

        val alleredeTilordnetOppgave = førsteNyeOppgave.copy(
            tilordnetRessurs = SAKSBEHANDLER_SOM_OPPRETTET_FF,
            tildeltEnhetsnr = ENHET_SOM_OPPRETTET_FF,
        )
        stubHentOppgaveContaining(listOf(eksisterendeOppgave, alleredeTilordnetOppgave, andreNyeOppgave))
        stubFor(patch(urlEqualTo("/oppgave/api/v1/oppgaver/${andreNyeOppgave.id}")).willReturn(aResponse().withStatus(200)))

        behandleHendelseService.behandleHendelse(andreHendelse)

        val overførtRequest = getOppgaveEndretRequest(oppgaveId = andreNyeOppgave.id)
        overførtRequest.shouldNotBeNull()
        overførtRequest.tilordnetRessurs shouldBe SAKSBEHANDLER_SOM_OPPRETTET_FF
        overførtRequest.tildeltEnhetsnr shouldBe ENHET_SOM_OPPRETTET_FF
        verify(1, patchRequestedFor(urlEqualTo("/oppgave/api/v1/oppgaver/${førsteNyeOppgave.id}")))
        hentBehandling(behandlingsid).oppgave!!.oppgaver.map { it.oppgaveId }.toSet() shouldBe setOf(OPPGAVE_ID, 557L, 558L)
    }
}
