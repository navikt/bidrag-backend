package no.nav.bidrag.behandling.service

import io.getunleash.FakeUnleash
import io.mockk.every
import io.mockk.impl.annotations.MockK
import io.mockk.junit5.MockKExtension
import io.mockk.mockk
import no.nav.bidrag.behandling.async.BestillAsyncJobService
import no.nav.bidrag.behandling.config.UnleashFeatures
import no.nav.bidrag.behandling.consumer.BidragBeløpshistorikkConsumer
import no.nav.bidrag.behandling.consumer.BidragSakConsumer
import no.nav.bidrag.behandling.transformers.Dtomapper
import no.nav.bidrag.behandling.transformers.beregning.ValiderBeregning
import no.nav.bidrag.behandling.transformers.vedtak.mapping.fravedtak.VedtakTilBehandlingMapping
import no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak.BehandlingTilGrunnlagMappingV2
import no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak.BehandlingTilVedtakMapping
import no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak.VedtakGrunnlagMapper
import no.nav.bidrag.behandling.transformers.vedtak.personIdentNav
import no.nav.bidrag.behandling.utils.enableUnleashFeature
import no.nav.bidrag.behandling.utils.stubBehandlingrepository
import no.nav.bidrag.behandling.utils.stubIdentConsumer
import no.nav.bidrag.behandling.utils.stubPersonConsumer
import no.nav.bidrag.behandling.utils.stubPersonRepository
import no.nav.bidrag.behandling.utils.stubSaksbehandlernavnProvider
import no.nav.bidrag.behandling.utils.stubTokenUtils
import no.nav.bidrag.behandling.utils.stubUnderholdskostnadRepository
import no.nav.bidrag.behandling.utils.stubVedtakConsumer
import no.nav.bidrag.behandling.utils.testdata.opprettEngangsbeløp
import no.nav.bidrag.behandling.utils.testdata.opprettVedtakDto
import no.nav.bidrag.behandling.utils.testdata.testdataBM
import no.nav.bidrag.behandling.utils.testdata.testdataBP
import no.nav.bidrag.behandling.utils.testdata.testdataBarn1
import no.nav.bidrag.beregn.barnebidrag.BeregnBarnebidragApi
import no.nav.bidrag.beregn.barnebidrag.BeregnGebyrApi
import no.nav.bidrag.beregn.barnebidrag.BeregnSamværsklasseApi
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.AldersjusteringOrchestrator
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.BidragsberegningOrkestrator
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.HentLøpendeBidragService
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.OmgjøringOrkestrator
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.OmgjøringOrkestratorV2
import no.nav.bidrag.beregn.core.consumer.ValutakursConsumer
import no.nav.bidrag.beregn.core.service.ValutakursService
import no.nav.bidrag.beregn.særbidrag.BeregnSærbidragApi
import no.nav.bidrag.beregn.vedtak.Vedtaksfiltrering
import no.nav.bidrag.commons.util.IdentUtils
import no.nav.bidrag.commons.web.mock.stubKodeverkProvider
import no.nav.bidrag.commons.web.mock.stubSjablonProvider
import no.nav.bidrag.commons.web.mock.stubSjablonService
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.enums.vedtak.Engangsbeløptype
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.transport.behandling.belopshistorikk.response.LøpendeBidragPeriodeResponse
import no.nav.bidrag.transport.behandling.vedtak.response.OpprettVedtakResponseDto
import no.nav.bidrag.transport.grunnlag.ValutakursgrunnlagDto
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.extension.ExtendWith
import java.math.BigDecimal
import java.time.LocalDate

@ExtendWith(MockKExtension::class)
abstract class CommonVedtakTilBehandlingTest : CommonMockServiceTest() {
    @MockK
    lateinit var bidragStønadConsumer: BidragBeløpshistorikkConsumer

    @MockK
    lateinit var notatOpplysningerService: NotatOpplysningerService

    @MockK
    lateinit var forsendelseService: ForsendelseService

    @MockK
    lateinit var sakConsumer: BidragSakConsumer

    @MockK
    lateinit var vedtakServiceBeregning: no.nav.bidrag.beregn.barnebidrag.service.external.VedtakService

    lateinit var beregningService: BeregningService
    lateinit var hentLøpendeBidragService: HentLøpendeBidragService
    lateinit var vedtakTilBehandlingMapping: VedtakTilBehandlingMapping
    lateinit var behandlingTilVedtakMapping: BehandlingTilVedtakMapping
    lateinit var validerBeregning: ValiderBeregning
    lateinit var vedtakGrunnlagMapper: VedtakGrunnlagMapper
    lateinit var aldersjusteringOrchestrator: AldersjusteringOrchestrator
    lateinit var behandlingTilGrunnlagMappingV2: BehandlingTilGrunnlagMappingV2
    val unleash = FakeUnleash()

    @MockK
    lateinit var klageOrkestrator: OmgjøringOrkestrator

    @MockK
    lateinit var klageOrkestratorV2: OmgjøringOrkestratorV2

    @MockK
    lateinit var bestillAsyncJobService: BestillAsyncJobService

    open lateinit var bidragsberegningOrkestrator: BidragsberegningOrkestrator

    @BeforeEach
    fun initMocks() {
        every { bestillAsyncJobService.bestillHendelse(any()) } returns Unit
        stubVedtakConsumer(vedtakConsumer)
        stubUnderholdskostnadRepository(underholdskostnadRepository)
        stubBehandlingrepository(behandlingRepository)
        hentLøpendeBidragService = HentLøpendeBidragService(vedtakServiceBeregning, bbmConsumer)
        val valutakursService = lagValutakursService()
        val valutakursService = lagValutakursService()
        bidragsberegningOrkestrator = BidragsberegningOrkestrator(BeregnBarnebidragApi(), klageOrkestrator, klageOrkestratorV2, hentLøpendeBidragService, personConsumer, sakConsumer, valutakursService)

        every { forholdsmessigFordelingService.fjernSammeknytningHovedsøknad(any()) } returns Unit
        validerBeregning = ValiderBeregning()
        personRepository = stubPersonRepository()
        personConsumer = stubPersonConsumer()
        barnebidragGrunnlagInnhenting = BarnebidragGrunnlagInnhenting(bidragStønadConsumer)
        every { bidragStønadConsumer.hentHistoriskeStønader(any()) } returns null
        val personService = PersonService(personConsumer)
        behandlingTilGrunnlagMappingV2 = BehandlingTilGrunnlagMappingV2(personService, BeregnSamværsklasseApi(stubSjablonService()))
        vedtakGrunnlagMapper =
            VedtakGrunnlagMapper(
                behandlingTilGrunnlagMappingV2,
                validerBeregning,
                evnevurderingService,
                barnebidragGrunnlagInnhenting,
                personService,
                BeregnGebyrApi(stubSjablonService()),
            )
        dtomapper =
            Dtomapper(
                tilgangskontrollService,
                validerBeregning,
                validerBehandlingService,
                vedtakGrunnlagMapper,
                BeregnBarnebidragApi(),
            )
        underholdService =
            UnderholdService(
                underholdskostnadRepository,
                personRepository,
                notatService,
                personService,
            )
        vedtakTilBehandlingMapping = VedtakTilBehandlingMapping(validerBeregning, underholdService = underholdService, behandlingRepository, personRepository)
        val identConsumer = stubIdentConsumer()
        val identUtils = IdentUtils(identConsumer)
        aldersjusteringOrchestrator =
            AldersjusteringOrchestrator(
                no.nav.bidrag.beregn.barnebidrag.service.external
                    .VedtakService(vedtakConsumer, bidragStønadConsumer, Vedtaksfiltrering(), identUtils),
                sakConsumer,
                BeregnBarnebidragApi(),
                personConsumer,
                identUtils,
            )
        beregningService =
            BeregningService(
                behandlingService,
                vedtakGrunnlagMapper,
                aldersjusteringOrchestrator,
                bidragsberegningOrkestrator,
                BeregnSærbidragApi(valutakursService),
            )
        behandlingTilVedtakMapping =
            BehandlingTilVedtakMapping(
                sakConsumer,
                vedtakGrunnlagMapper,
                beregningService,
                vedtakConsumer,
                vedtakServiceBeregning,
            )

        vedtakService =
            VedtakService(
                behandlingService,
                grunnlagService,
                notatOpplysningerService,
                tilgangskontrollService,
                vedtakConsumer,
//                null,
                validerBeregning,
                vedtakTilBehandlingMapping,
                behandlingTilVedtakMapping,
                validerBehandlingService,
                forsendelseService,
                virkningstidspunktService,
                behandlingRepository = behandlingRepository,
                bestillAsyncJobService = bestillAsyncJobService,
            )

        unleash.enableAll()
        enableUnleashFeature(UnleashFeatures.FATTE_VEDTAK_BARNEBIDRAG_FLERE_BARN_LØPENDE_BIDRAG)
        enableUnleashFeature(UnleashFeatures.OPPRETT_NOTAT_ASYNC)
        enableUnleashFeature(UnleashFeatures.BEHANDLE_BARNEBIDRAG_FLERE_BARN_LØPENDE_BIDRAG)
        every { vedtakServiceBeregning.hentAlleStønaderForBidragspliktig(any()) } returns LøpendeBidragPeriodeResponse()

//        every { grunnlagService.oppdatereGrunnlagForBehandling(any()) } returns Unit
        every { tilgangskontrollService.sjekkTilgangPersonISak(any(), any()) } returns Unit
        every { tilgangskontrollService.sjekkTilgangBehandling(any()) } returns Unit
        every { tilgangskontrollService.sjekkTilgangVedtak(any()) } returns Unit
        every { notatOpplysningerService.opprettNotat(any(), saksnummer = any()) } returns "213"
        every { bestillAsyncJobService.bestillOpprettelseAvNotat(any()) } returns Unit
        every { behandlingService.oppdaterVedtakFattetStatus(any(), any(), any(), any(), any()) } returns Unit
        every { behandlingService.oppdaterDelvedtakFattetStatus(any(), any(), any()) } returns Unit
        every { forsendelseService.opprettForsendelseForAldersjustering(any()) } returns Unit
        every { validerBehandlingService.validerKanBehandlesINyLøsning(any()) } returns Unit
        every { vedtakConsumer.fatteVedtak(any()) } returns OpprettVedtakResponseDto(1, emptyList())
        every { vedtakConsumer.hentVedtak(any()) } returns
            opprettVedtakDto().copy(
                engangsbeløpListe =
                listOf(
                    opprettEngangsbeløp(Engangsbeløptype.GEBYR_MOTTAKER).copy(
                        kravhaver = personIdentNav,
                        skyldner = Personident(testdataBM.ident),
                    ),
                    opprettEngangsbeløp(Engangsbeløptype.GEBYR_SKYLDNER).copy(
                        kravhaver = personIdentNav,
                        skyldner = Personident(testdataBP.ident),
                    ),
                    opprettEngangsbeløp(Engangsbeløptype.DIREKTE_OPPGJØR).copy(
                        kravhaver = Personident(testdataBarn1.ident),
                        skyldner = Personident(testdataBP.ident),
                    ),
                ),
            )
        stubSjablonProvider()
        stubPersonConsumer()
        stubTokenUtils()
        stubSaksbehandlernavnProvider()
        stubKodeverkProvider()
    }
}

private fun lagValutakursService(): ValutakursService {
    val consumer = mockk<ValutakursConsumer>()
    every { consumer.hentValutakurs(any(), any()) } answers {
        val valutakode = firstArg<Valutakode>()
        val dato = secondArg<LocalDate>()
        val brukFra = dato.atStartOfDay()
        val brukTil = brukFra.plusMonths(6)
        val kurs = when (valutakode.name) {
            "EUR" -> BigDecimal("11.45")
            "SEK" -> BigDecimal("1.09")
            "DKK" -> BigDecimal("1.53")
            "GBP" -> BigDecimal("13.21")
            "USD" -> BigDecimal("9.60")
            else -> error("Valuta er ikke stubbet")
        }
        ValutakursgrunnlagDto(
            brukFra = brukFra,
            brukTil = brukTil,
            kurs = kurs,
            multiplikator = 0,
            basisvaluta = valutakode,
            kvoteringsvaluta = Valutakode.NOK,
            feiletHenting = false,
        )
    }
    return ValutakursService(consumer)
}
