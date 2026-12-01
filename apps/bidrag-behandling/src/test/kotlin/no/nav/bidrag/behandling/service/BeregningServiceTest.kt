package no.nav.bidrag.behandling.service

import com.ninjasquad.springmockk.MockkBean
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.mockk.CapturingSlot
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkClass
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.spyk
import io.mockk.unmockkConstructor
import io.mockk.unmockkObject
import io.mockk.verify
import no.nav.bidrag.behandling.config.UnleashFeatures
import no.nav.bidrag.behandling.consumer.BidragBeløpshistorikkConsumer
import no.nav.bidrag.behandling.consumer.BidragPersonConsumer
import no.nav.bidrag.behandling.consumer.BidragSakConsumer
import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.database.datamodell.Inntekt
import no.nav.bidrag.behandling.database.datamodell.Utgiftspost
import no.nav.bidrag.behandling.database.datamodell.json.Omgjøringsdetaljer
import no.nav.bidrag.behandling.dto.v2.behandling.Grunnlagsdatatype
import no.nav.bidrag.behandling.dto.v2.validering.GrunnlagFeilDto
import no.nav.bidrag.behandling.transformers.beregning.FEILMELDING_SELVFORSØRGET_BARN_SÆRBIDRAG
import no.nav.bidrag.behandling.transformers.beregning.ValiderBeregning
import no.nav.bidrag.behandling.transformers.grunnlag.tilGrunnlagsreferanse
import no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak.BehandlingTilGrunnlagMappingV2
import no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak.VedtakGrunnlagMapper
import no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak.finnBeregnFra
import no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak.finnBeregnTilDatoBehandling
import no.nav.bidrag.behandling.utils.createPersonServiceMock
import no.nav.bidrag.behandling.utils.disableUnleashFeature
import no.nav.bidrag.behandling.utils.enableUnleashFeature
import no.nav.bidrag.behandling.utils.stubPersonConsumer
import no.nav.bidrag.behandling.utils.testdata.leggTilGrunnlagBeløpshistorikk
import no.nav.bidrag.behandling.utils.testdata.leggTilNotat
import no.nav.bidrag.behandling.utils.testdata.leggTilSamvær
import no.nav.bidrag.behandling.utils.testdata.opprettAlleAktiveGrunnlagFraFil
import no.nav.bidrag.behandling.utils.testdata.opprettEvnevurderingResultat
import no.nav.bidrag.behandling.utils.testdata.opprettGyldigBehandlingForBeregningOgVedtak
import no.nav.bidrag.behandling.utils.testdata.opprettStønadPeriodeDto
import no.nav.bidrag.behandling.utils.testdata.oppretteUtgift
import no.nav.bidrag.behandling.utils.testdata.synkSøknadsbarnVirkningstidspunkt
import no.nav.bidrag.behandling.utils.testdata.testdataBarn1
import no.nav.bidrag.behandling.utils.testdata.testdataBarn2
import no.nav.bidrag.behandling.utils.testdata.testdataHusstandsmedlem1
import no.nav.bidrag.beregn.barnebidrag.BeregnBarnebidragApi
import no.nav.bidrag.beregn.barnebidrag.BeregnGebyrApi
import no.nav.bidrag.beregn.barnebidrag.BeregnSamværsklasseApi
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.AldersjusteringOrchestrator
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.BidragsberegningOrkestrator
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.HentLøpendeBidragService
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.OmgjøringOrkestrator
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.OmgjøringOrkestratorV2
import no.nav.bidrag.beregn.core.consumer.ValutakursConsumer
import no.nav.bidrag.beregn.core.consumer.ValutakursgrunnlagResponse
import no.nav.bidrag.beregn.core.service.ValutakursService
import no.nav.bidrag.beregn.forskudd.BeregnForskuddApi
import no.nav.bidrag.beregn.særbidrag.BeregnSærbidragApi
import no.nav.bidrag.commons.service.sjablon.SjablonProvider
import no.nav.bidrag.commons.unleash.UnleashFeaturesProvider
import no.nav.bidrag.commons.web.mock.stubKodeverkProvider
import no.nav.bidrag.commons.web.mock.stubSjablonProvider
import no.nav.bidrag.commons.web.mock.stubSjablonService
import no.nav.bidrag.domene.enums.behandling.Behandlingstype
import no.nav.bidrag.domene.enums.behandling.TypeBehandling
import no.nav.bidrag.domene.enums.beregning.Resultatkode
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.diverse.Kilde
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.grunnlag.HentGrunnlagFeiltype
import no.nav.bidrag.domene.enums.inntekt.Inntektsrapportering
import no.nav.bidrag.domene.enums.person.Bostatuskode
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.enums.særbidrag.Utgiftstype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BidragsberegningOrkestratorResponseV2
import no.nav.bidrag.transport.behandling.beregning.felles.BeregnGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.BostatusPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningUtgift
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.NotatGrunnlag.NotatType
import no.nav.bidrag.transport.behandling.felles.grunnlag.SærbidragRimeligÅInnvilgeGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.ValutakursGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.bidragsmottaker
import no.nav.bidrag.transport.behandling.felles.grunnlag.bidragspliktig
import no.nav.bidrag.transport.behandling.felles.grunnlag.filtrerBasertPåEgenReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.hentAllePersoner
import no.nav.bidrag.transport.behandling.felles.grunnlag.hentPerson
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.søknadsbarn
import no.nav.bidrag.transport.felles.commonObjectmapper
import no.nav.bidrag.transport.felles.toYearMonth
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.http.HttpStatus
import org.springframework.test.context.junit.jupiter.SpringExtension
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.HttpServerErrorException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

@ExtendWith(SpringExtension::class)
class BeregningServiceTest {
    private val valutakursConsumer = mockk<ValutakursConsumer>()
    private val valutakursService = ValutakursService(valutakursConsumer)
    private val validering = spyk(ValiderBeregning())

    @MockkBean
    lateinit var behandlingService: BehandlingService

    @MockkBean
    lateinit var sakConsumer: BidragSakConsumer

    @MockkBean
    lateinit var hentLøpendeBidragService: HentLøpendeBidragService

    @MockkBean
    lateinit var personConsumer: BidragPersonConsumer

    @MockkBean
    lateinit var aldersjusteringOrchestrator: AldersjusteringOrchestrator

    @MockkBean
    lateinit var klageOrkestrator: OmgjøringOrkestrator

    @MockkBean
    lateinit var klageOrkestratorV2: OmgjøringOrkestratorV2

    @MockkBean
    lateinit var evnevurderingService: BeregningEvnevurderingService

    lateinit var barnebidragGrunnlagInnhenting: BarnebidragGrunnlagInnhenting

    lateinit var vedtakGrunnlagMapper: VedtakGrunnlagMapper

    @MockkBean
    lateinit var bidragStønadConsumer: BidragBeløpshistorikkConsumer
    lateinit var bidragsberegningOrkestrator: BidragsberegningOrkestrator
    lateinit var beregnSærbidragApi: BeregnSærbidragApi

    val beregnCapture = mutableListOf<BeregnGrunnlag>()

    @BeforeEach
    fun initMocks() {
        stubSjablonProvider()
        stubKodeverkProvider()
        stubPersonConsumer()
        mockkConstructor(BeregnBarnebidragApi::class)
        every { BeregnBarnebidragApi().beregn(capture(beregnCapture)) } answers { callOriginal() }
        bidragsberegningOrkestrator = mockkClass(BidragsberegningOrkestrator::class) // BidragsberegningOrkestrator(BeregnBarnebidragApi(), klageOrkestrator, klageOrkestratorV2, hentLøpendeBidragService, personConsumer, sakConsumer)
        beregnSærbidragApi = BeregnSærbidragApi(valutakursService)
        every { bidragsberegningOrkestrator.utførBidragsberegningV3(any()) } returns BidragsberegningOrkestratorResponseV2()
        barnebidragGrunnlagInnhenting = BarnebidragGrunnlagInnhenting(bidragStønadConsumer)
        every { bidragStønadConsumer.hentHistoriskeStønader(any()) } returns null
        every { evnevurderingService.hentLøpendeBidragForBehandling(any()) } returns
            opprettEvnevurderingResultat(
                listOf(
                    testdataBarn1 to Stønadstype.BIDRAG,
                    testdataHusstandsmedlem1 to Stønadstype.BIDRAG,
                ),
            )

        val personService = createPersonServiceMock()
        val sjablonService = stubSjablonService()

        vedtakGrunnlagMapper =
            VedtakGrunnlagMapper(
                BehandlingTilGrunnlagMappingV2(personService, BeregnSamværsklasseApi(sjablonService)),
                validering,
                evnevurderingService,
                barnebidragGrunnlagInnhenting,
                personService,
                BeregnGebyrApi(stubSjablonService()),
            )
    }

    @Test
    fun `skal bygge grunnlag for forskudd beregning`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(true)
        behandling.grunnlag =
            opprettAlleAktiveGrunnlagFraFil(
                behandling,
                "grunnlagresponse.json",
            ).toMutableSet()

        every { behandlingService.hentBehandlingById(any()) } returns behandling

        val beregnCapture = mutableListOf<BeregnGrunnlag>()
        mockkConstructor(BeregnForskuddApi::class)
        every { BeregnForskuddApi().beregn(capture(beregnCapture)) } answers { callOriginal() }
        val resultat = BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, BeregnSærbidragApi(valutakursService)).beregneForskudd(1)
        val beregnGrunnlagList: List<BeregnGrunnlag> = beregnCapture

        verify(exactly = 2) {
            BeregnForskuddApi().beregn(any())
        }
        resultat shouldHaveSize 2
        resultat[0].resultat.grunnlagListe shouldHaveSize 47
        beregnGrunnlagList shouldHaveSize 2
        assertSoftly(beregnGrunnlagList[0]) {
            it.periode.fom shouldBe YearMonth.from(behandling.virkningstidspunkt)
            it.periode.til shouldBe YearMonth.now().plusMonths(1)
//            it.grunnlagListe shouldHaveSize 17

            val personer =
                it.grunnlagListe.hentAllePersoner() as Collection<GrunnlagDto>
            personer shouldHaveSize 4
            personer.hentPerson(testdataBarn1.ident) shouldNotBe null

            val bostatuser =
                it.grunnlagListe.filtrerBasertPåEgenReferanse(Grunnlagstype.BOSTATUS_PERIODE)
            bostatuser shouldHaveSize 6

            val sivilstand =
                it.grunnlagListe.filtrerBasertPåEgenReferanse(Grunnlagstype.SIVILSTAND_PERIODE)
            sivilstand shouldHaveSize 1

            val inntekter =
                it.grunnlagListe.filtrerBasertPåEgenReferanse(Grunnlagstype.INNTEKT_RAPPORTERING_PERIODE)
            inntekter shouldHaveSize 5
        }
        assertSoftly(beregnGrunnlagList[1]) {
            it.periode.fom shouldBe YearMonth.from(behandling.virkningstidspunkt)
            it.periode.til shouldBe YearMonth.now().plusMonths(1)

            val personer =
                it.grunnlagListe.hentAllePersoner() as Collection<GrunnlagDto>
            personer shouldHaveSize 4
            personer.hentPerson(testdataBarn2.ident) shouldNotBe null

            val bostatuser =
                it.grunnlagListe.filtrerBasertPåEgenReferanse(Grunnlagstype.BOSTATUS_PERIODE)
            bostatuser shouldHaveSize 6

            val sivilstand =
                it.grunnlagListe.filtrerBasertPåEgenReferanse(Grunnlagstype.SIVILSTAND_PERIODE)
            sivilstand shouldHaveSize 1

            val inntekter =
                it.grunnlagListe.filtrerBasertPåEgenReferanse(Grunnlagstype.INNTEKT_RAPPORTERING_PERIODE)
            inntekter shouldHaveSize 4
        }
    }

    @Test
    fun `skal bygge grunnlag for bidrag beregning`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.vedtakstype = Vedtakstype.FASTSETTELSE
        behandling.leggTilSamvær(ÅrMånedsperiode(behandling.virkningstidspunkt!!, behandling.virkningstidspunkt!!.plusMonths(1)), samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1, medId = true)
        behandling.leggTilSamvær(ÅrMånedsperiode(behandling.virkningstidspunkt!!.plusMonths(1), null), medId = true)
        behandling.leggTilNotat(
            "Samvær",
            NotatType.SAMVÆR,
            behandling.søknadsbarn.first(),
        )
        behandling.virkningstidspunkt = LocalDate.now().minusMonths(1)
        behandling.synkSøknadsbarnVirkningstidspunkt()
        behandling.grunnlag =
            opprettAlleAktiveGrunnlagFraFil(
                behandling,
                "grunnlagresponse.json",
            ).toMutableSet()

        every { behandlingService.hentBehandlingById(any()) } returns behandling
        val resultat = BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, BeregnSærbidragApi(valutakursService)).beregneBidrag(1).resultatBarn

        verify(exactly = 1) {
            bidragsberegningOrkestrator.utførBidragsberegningV3(any())
        }
    }

    @Test
    fun `skal ikke sette beregnTil før beregnFra for barn med avslag som fyller 18 år før virkningstidspunkt`() {
        val behandling =
            opprettGyldigBehandlingForBeregningOgVedtak(true, typeBehandling = TypeBehandling.BIDRAG, andreBarn = listOf(testdataBarn2))
        behandling.vedtakstype = Vedtakstype.FASTSETTELSE
        behandling.virkningstidspunkt = LocalDate.now().minusMonths(12).withDayOfMonth(1)
        behandling.synkSøknadsbarnVirkningstidspunkt()
        behandling.leggTilSamvær(ÅrMånedsperiode(behandling.virkningstidspunkt!!, null), medId = true)
        behandling.grunnlag =
            opprettAlleAktiveGrunnlagFraFil(
                behandling,
                "grunnlagresponse.json",
            ).toMutableSet()

        val barnMedAvslag = behandling.søknadsbarn.find { it.ident == testdataBarn2.ident }!!
        barnMedAvslag.stønadstype = Stønadstype.BIDRAG
        barnMedAvslag.avslag = Resultatkode.IKKE_OMSORG_FOR_BARNET
        barnMedAvslag.virkningstidspunkt = LocalDate.now().minusMonths(1).withDayOfMonth(1)
        barnMedAvslag.fødselsdato = LocalDate.now().minusYears(18).minusMonths(6)

        val beregnFra = barnMedAvslag.finnBeregnFra()
        behandling.finnBeregnTilDatoBehandling(barnMedAvslag).toYearMonth() shouldBeLessThan beregnFra

        val request =
            BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, BeregnSærbidragApi(valutakursService))
                .opprettGrunnlagBeregningBidragV2(behandling)

        val beregningBarnMedAvslag = request.beregningBarn.find { it.søknadsbarnreferanse == barnMedAvslag.tilGrunnlagsreferanse() }!!
        beregningBarnMedAvslag.beregningsperiode shouldBe ÅrMånedsperiode(beregnFra, beregnFra)
    }

    @Test
    fun `skal feile beregning av bidrag begrenset revurdering hvis innhenting av beløpshistorikk feiler`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.vedtakstype = Vedtakstype.FASTSETTELSE
        behandling.søknadstype = Behandlingstype.BEGRENSET_REVURDERING
        behandling.leggTilSamvær(ÅrMånedsperiode(behandling.virkningstidspunkt!!, behandling.virkningstidspunkt!!.plusMonths(1)), samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1, medId = true)
        behandling.leggTilSamvær(ÅrMånedsperiode(behandling.virkningstidspunkt!!.plusMonths(1), null), medId = true)
        behandling.leggTilNotat(
            "Samvær",
            NotatType.SAMVÆR,
            behandling.søknadsbarn.first(),
        )
        behandling.virkningstidspunkt = LocalDate.now().minusMonths(4)
        behandling.synkSøknadsbarnVirkningstidspunkt()
        behandling.grunnlag =
            opprettAlleAktiveGrunnlagFraFil(
                behandling,
                "grunnlagresponse.json",
            ).toMutableSet()
        behandling.leggTilGrunnlagBeløpshistorikk(
            Grunnlagsdatatype.BELØPSHISTORIKK_BIDRAG,
            behandling.søknadsbarn.first(),
            listOf(
                opprettStønadPeriodeDto(
                    ÅrMånedsperiode(LocalDate.now().minusMonths(4), null),
                    beløp = BigDecimal("50"),
                ),
            ),
        )
        behandling.leggTilGrunnlagBeløpshistorikk(
            Grunnlagsdatatype.BELØPSHISTORIKK_FORSKUDD,
            behandling.søknadsbarn.first(),
            listOf(
                opprettStønadPeriodeDto(
                    ÅrMånedsperiode(LocalDate.now().minusMonths(4), null),
                    beløp = BigDecimal("2600"),
                ),
            ),
        )
        behandling.grunnlagsinnhentingFeilet = commonObjectmapper.writeValueAsString(mapOf(Grunnlagsdatatype.BELØPSHISTORIKK_BIDRAG to GrunnlagFeilDto(grunnlagstype = null, feilmelding = "", personId = "", feiltype = HentGrunnlagFeiltype.TEKNISK_FEIL)))
        every { behandlingService.hentBehandlingById(any()) } returns behandling
        val resultat = BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, BeregnSærbidragApi(valutakursService)).beregneBidrag(1).resultatBarn

        verify(exactly = 1) {
            bidragsberegningOrkestrator.utførBidragsberegningV3(any())
        }
//        resultat shouldHaveSize 1
//        assertSoftly(resultat[0]) {
//            it.ugyldigBeregning shouldNotBe null
//            it.ugyldigBeregning!!.tittel shouldBe "Innhenting av beløpshistorikk feilet"
//            it.ugyldigBeregning!!.begrunnelse shouldContain "Det skjedde en feil ved innhenting av beløpshistorikk for forskudd og bidrag. "
//            it.ugyldigBeregning!!.perioder shouldHaveSize 0
//        }
    }

    @Test
    fun `skal feile beregning av bidrag begrenset revurdering hvis lavere enn løpende bidrag`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.vedtakstype = Vedtakstype.FASTSETTELSE
        behandling.søknadstype = Behandlingstype.BEGRENSET_REVURDERING
        behandling.leggTilSamvær(ÅrMånedsperiode(behandling.virkningstidspunkt!!, behandling.virkningstidspunkt!!.plusMonths(1)), samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1, medId = true)
        behandling.leggTilSamvær(ÅrMånedsperiode(behandling.virkningstidspunkt!!.plusMonths(1), null), medId = true)
        behandling.leggTilNotat(
            "Samvær",
            NotatType.SAMVÆR,
            behandling.søknadsbarn.first(),
        )
        behandling.virkningstidspunkt = LocalDate.now().minusMonths(4)
        behandling.synkSøknadsbarnVirkningstidspunkt()
        behandling.grunnlag =
            opprettAlleAktiveGrunnlagFraFil(
                behandling,
                "grunnlagresponse.json",
            ).toMutableSet()
        behandling.leggTilGrunnlagBeløpshistorikk(
            Grunnlagsdatatype.BELØPSHISTORIKK_BIDRAG,
            behandling.søknadsbarn.first(),
            listOf(
                opprettStønadPeriodeDto(
                    ÅrMånedsperiode(LocalDate.now().minusMonths(4), null),
                    beløp = BigDecimal("5600"),
                ),
            ),
        )
        behandling.leggTilGrunnlagBeløpshistorikk(
            Grunnlagsdatatype.BELØPSHISTORIKK_FORSKUDD,
            behandling.søknadsbarn.first(),
            listOf(
                opprettStønadPeriodeDto(
                    ÅrMånedsperiode(LocalDate.now().minusMonths(4), null),
                    beløp = BigDecimal("2600"),
                ),
            ),
        )
        every { behandlingService.hentBehandlingById(any()) } returns behandling
        val resultat = BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, BeregnSærbidragApi(valutakursService)).beregneBidrag(1).resultatBarn

        verify(exactly = 1) {
            bidragsberegningOrkestrator.utførBidragsberegningV3(any())
        }
//        resultat shouldHaveSize 1
//        assertSoftly(resultat[0]) {
//            it.ugyldigBeregning shouldNotBe null
//            it.ugyldigBeregning!!.begrunnelse shouldContain "er lik eller lavere enn løpende bidrag"
//            it.ugyldigBeregning!!.perioder shouldHaveSize 1
//            it.ugyldigBeregning!!.resultatPeriode[0].type shouldBe UgyldigBeregningType.BEGRENSET_REVURDERING_LIK_ELLER_LAVERE_ENN_LØPENDE_BIDRAG
//            it.resultat.grunnlagListe
//                .filter { it.type == Grunnlagstype.BELØPSHISTORIKK_FORSKUDD }
//                .size shouldBe 1
//            it.resultat.grunnlagListe
//                .filter { it.type == Grunnlagstype.BELØPSHISTORIKK_BIDRAG }
//                .size shouldBe 1
//
//            it.barn.ident!!.verdi shouldBe behandling.søknadsbarn.first().ident
//            it.resultat.beregnetBarnebidragPeriodeListe shouldHaveSize 1
//            it.resultat.beregnetBarnebidragPeriodeListe[0]
//                .resultat.beløp shouldBe BigDecimal(2600)
//        }
    }

    @Test
    fun `skal feile beregning av bidrag begrenset revurdering hvis ingen forskudd`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.vedtakstype = Vedtakstype.FASTSETTELSE
        behandling.søknadstype = Behandlingstype.BEGRENSET_REVURDERING

        behandling.leggTilSamvær(ÅrMånedsperiode(behandling.virkningstidspunkt!!, behandling.virkningstidspunkt!!.plusMonths(1)), samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1, medId = true)
        behandling.leggTilSamvær(ÅrMånedsperiode(behandling.virkningstidspunkt!!.plusMonths(1), null), medId = true)
        behandling.leggTilNotat(
            "Samvær",
            NotatType.SAMVÆR,
            behandling.søknadsbarn.first(),
        )
        behandling.virkningstidspunkt = LocalDate.now().minusMonths(4)
        behandling.synkSøknadsbarnVirkningstidspunkt()
        behandling.grunnlag =
            opprettAlleAktiveGrunnlagFraFil(
                behandling,
                "grunnlagresponse.json",
            ).toMutableSet()
        behandling.leggTilGrunnlagBeløpshistorikk(
            Grunnlagsdatatype.BELØPSHISTORIKK_FORSKUDD,
            behandling.søknadsbarn.first(),
            listOf(
                opprettStønadPeriodeDto(
                    ÅrMånedsperiode(LocalDate.now().minusMonths(2), null),
                    beløp = BigDecimal("2600"),
                ),
            ),
        )
        every { behandlingService.hentBehandlingById(any()) } returns behandling

        val resultat = BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, BeregnSærbidragApi(valutakursService)).beregneBidrag(1).resultatBarn

        verify(exactly = 1) {
            bidragsberegningOrkestrator.utførBidragsberegningV3(any())
        }
//        resultat shouldHaveSize 1
//        assertSoftly(resultat[0]) {
//            it.ugyldigBeregning shouldNotBe null
//            it.ugyldigBeregning!!.begrunnelse shouldContain "har ingen løpende forskudd"
//            it.ugyldigBeregning!!.perioder shouldHaveSize 1
//            it.ugyldigBeregning!!.resultatPeriode[0].type shouldBe UgyldigBeregningType.BEGRENSET_REVURDERING_UTEN_LØPENDE_FORSKUDD
//            it.resultat.grunnlagListe
//                .filter { it.type == Grunnlagstype.BELØPSHISTORIKK_FORSKUDD }
//                .size shouldBe 1
//            it.resultat.grunnlagListe
//                .filter { it.type == Grunnlagstype.BELØPSHISTORIKK_BIDRAG }
//                .size shouldBe 1
//
//            it.barn.ident!!.verdi shouldBe behandling.søknadsbarn.first().ident
//            it.resultat.beregnetBarnebidragPeriodeListe shouldHaveSize 2
//            it.resultat.beregnetBarnebidragPeriodeListe[0]
//                .resultat.beløp shouldBe BigDecimal(0)
//        }
    }

    @ParameterizedTest
    @EnumSource(value = Valutakode::class, names = ["NOK", "EUR"])
    fun `skal bygge grunnlag for særbidrag beregning`(valuta: Valutakode) {
        val virkningstidspunkt = LocalDate.of(2024, 7, 1)
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(
            true,
            typeBehandling = TypeBehandling.SÆRBIDRAG,
            virkningstidspunkt = virkningstidspunkt,
        )
        // Historisk testperiode: regelen om inneværende måned testes i valideringstestene.
        every { with(validering) { behandling.validerTekniskForBeregningAvSærbidrag() } } returns Unit
        behandling.utgift = oppretteUtgift(behandling, Utgiftstype.KLÆR.name)
        behandling.utgift!!.utgiftsposter.forEach { it.dato = virkningstidspunkt.minusDays(3) }
        behandling.utgift!!.maksGodkjentBeløp = null
        behandling.utgift!!.maksGodkjentBeløpBegrunnelse = "Maks godkjent beløp"
        behandling.utgift!!.maksGodkjentBeløpTaMed = false
        behandling.utgift!!.utgiftsposter.add(
            Utgiftspost(
                dato = virkningstidspunkt.minusDays(3),
                type = Utgiftstype.KONFIRMASJONSLEIR.name,
                kravbeløp = BigDecimal(3000),
                godkjentBeløp = BigDecimal(2500),
                kommentar = "Trekker fra alkohol",
                utgift = behandling.utgift!!,
            ),
        )
        behandling.vedtakstype = Vedtakstype.FASTSETTELSE
        behandling.virkningstidspunkt = virkningstidspunkt
        behandling.grunnlag =
            opprettAlleAktiveGrunnlagFraFil(
                behandling,
                "grunnlagresponse.json",
            ).toMutableSet()

        every { behandlingService.hentBehandlingById(any()) } returns behandling
        val evnevurdering = opprettEvnevurderingResultat(
            listOf(testdataBarn1 to Stønadstype.BIDRAG, testdataHusstandsmedlem1 to Stønadstype.BIDRAG),
        )
        every { evnevurderingService.hentLøpendeBidragForBehandling(any()) } returns evnevurdering.copy(
            løpendeBidragsaker = evnevurdering.løpendeBidragsaker.map { it.copy(valutakode = valuta) },
        )
        every { valutakursConsumer.hentValutakurs(Valutakode.EUR, virkningstidspunkt) } returns ValutakursgrunnlagResponse(
            brukFra = virkningstidspunkt.atStartOfDay(),
            brukTil = virkningstidspunkt.plusMonths(6).atStartOfDay(),
            kurs = BigDecimal("11.45"),
            multiplikator = 0,
            basisvaluta = Valutakode.EUR,
            kvoteringsvaluta = Valutakode.NOK,
            feiletHenting = false,
        )
        val beregnCapture = mutableListOf<BeregnGrunnlag>()
        val vedtaksTypeCapture = CapturingSlot<Vedtakstype>()
        mockkConstructor(BeregnSærbidragApi::class)
        every { BeregnSærbidragApi().beregn(capture(beregnCapture), capture(vedtaksTypeCapture)) } answers { callOriginal() }
        val resultat = BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, BeregnSærbidragApi(valutakursService)).beregneSærbidrag(1)
        val beregnGrunnlagList: List<BeregnGrunnlag> = beregnCapture

        verify(exactly = 1) {
            BeregnSærbidragApi().beregn(any(), any())
        }
        resultat shouldNotBe null
        vedtaksTypeCapture.captured shouldBe Vedtakstype.FASTSETTELSE
        beregnGrunnlagList shouldHaveSize 1
        assertSoftly(beregnGrunnlagList[0]) {
            it.periode.fom shouldBe YearMonth.from(behandling.virkningstidspunkt)
            it.periode.til shouldBe YearMonth.of(2024, 8)
            it.grunnlagListe.filter { grunnlag -> grunnlag.type == Grunnlagstype.VALUTAKURS_GRUNNLAG } shouldHaveSize 0

            val personer =
                it.grunnlagListe.hentAllePersoner() as Collection<GrunnlagDto>
            personer shouldHaveSize 4
            personer.hentPerson(testdataBarn1.ident) shouldNotBe null
            personer.map { it.type } shouldContainAll
                listOf(
                    Grunnlagstype.PERSON_SØKNADSBARN,
                    Grunnlagstype.PERSON_BIDRAGSPLIKTIG,
                    Grunnlagstype.PERSON_BIDRAGSMOTTAKER,
                    Grunnlagstype.PERSON_HUSSTANDSMEDLEM,
                )

            val bostatuser =
                it.grunnlagListe.filtrerBasertPåEgenReferanse(Grunnlagstype.BOSTATUS_PERIODE)
            bostatuser shouldHaveSize 3
            val barnStatus = bostatuser.find { it.gjelderBarnReferanse == grunnlagListe.søknadsbarn.first().referanse }
            barnStatus!!.innholdTilObjekt<BostatusPeriode>().bostatus shouldBe Bostatuskode.MED_FORELDER

            val andreVoksneIHusstanden = bostatuser.find { it.gjelderReferanse == grunnlagListe.bidragspliktig!!.referanse && it.gjelderBarnReferanse == null }
            andreVoksneIHusstanden!!.innholdTilObjekt<BostatusPeriode>().bostatus shouldBe Bostatuskode.BOR_MED_ANDRE_VOKSNE

            val sivilstand =
                it.grunnlagListe.filtrerBasertPåEgenReferanse(Grunnlagstype.SIVILSTAND_PERIODE)
            sivilstand shouldHaveSize 0

            val inntekter =
                it.grunnlagListe.filtrerBasertPåEgenReferanse(Grunnlagstype.INNTEKT_RAPPORTERING_PERIODE)
            inntekter shouldHaveSize 2
            inntekter.find { it.gjelderReferanse == grunnlagListe.bidragspliktig!!.referanse } shouldNotBe null
            inntekter.find { it.gjelderReferanse == grunnlagListe.bidragsmottaker!!.referanse } shouldNotBe null

            val delberegningUtgift = it.grunnlagListe.filtrerBasertPåEgenReferanse(Grunnlagstype.DELBEREGNING_UTGIFT).first()
            delberegningUtgift.innholdTilObjekt<DelberegningUtgift>().sumGodkjent shouldBe BigDecimal(5000)
        }
        val kurser = resultat.grunnlagListe.filter { it.type == Grunnlagstype.VALUTAKURS_GRUNNLAG }
        if (valuta == Valutakode.EUR) {
            val kursgrunnlag = kurser.single()
            kursgrunnlag.innholdTilObjekt<ValutakursGrunnlag>().periode shouldBe ÅrMånedsperiode("2024-07", "2024-08")
            resultat.grunnlagListe.any { kursgrunnlag.referanse in it.grunnlagsreferanseListe } shouldBe true
            verify(exactly = 1) { valutakursConsumer.hentValutakurs(Valutakode.EUR, virkningstidspunkt) }
        } else {
            kurser shouldHaveSize 0
            verify(exactly = 0) { valutakursConsumer.hentValutakurs(any(), any()) }
        }
    }

    @Test
    fun `skal bygge grunnlag for særbidrag beregning med maks godkjent beløp tatt med`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(true, typeBehandling = TypeBehandling.SÆRBIDRAG)
        behandling.utgift = oppretteUtgift(behandling, Utgiftstype.KLÆR.name)
        behandling.utgift!!.utgiftsposter.add(
            Utgiftspost(
                dato = LocalDate.now().minusDays(3),
                type = Utgiftstype.KONFIRMASJONSLEIR.name,
                kravbeløp = BigDecimal(3000),
                godkjentBeløp = BigDecimal(2500),
                kommentar = "Trekker fra alkohol",
                utgift = behandling.utgift!!,
            ),
        )
        behandling.utgift!!.maksGodkjentBeløp = BigDecimal(3000)
        behandling.utgift!!.maksGodkjentBeløpBegrunnelse = "Maks godkjent beløp"
        behandling.utgift!!.maksGodkjentBeløpTaMed = true
        behandling.vedtakstype = Vedtakstype.FASTSETTELSE
        behandling.virkningstidspunkt = LocalDate.now().withDayOfMonth(1)
        behandling.grunnlag =
            opprettAlleAktiveGrunnlagFraFil(
                behandling,
                "grunnlagresponse.json",
            ).toMutableSet()

        every { behandlingService.hentBehandlingById(any()) } returns behandling
        val beregnCapture = mutableListOf<BeregnGrunnlag>()
        val vedtaksTypeCapture = CapturingSlot<Vedtakstype>()
        mockkConstructor(BeregnSærbidragApi::class)
        every { BeregnSærbidragApi().beregn(capture(beregnCapture), capture(vedtaksTypeCapture)) } answers { callOriginal() }
        val resultat = BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, BeregnSærbidragApi(valutakursService)).beregneSærbidrag(1)
        val beregnGrunnlagList: List<BeregnGrunnlag> = beregnCapture

        verify(exactly = 1) {
            BeregnSærbidragApi().beregn(any(), any())
        }
        resultat shouldNotBe null
        vedtaksTypeCapture.captured shouldBe Vedtakstype.FASTSETTELSE
        resultat.grunnlagListe shouldHaveSize 32 // TODO:VERIFY THIS
        beregnGrunnlagList shouldHaveSize 1
        assertSoftly(beregnGrunnlagList[0]) {
            val delberegningUtgift = it.grunnlagListe.filtrerBasertPåEgenReferanse(Grunnlagstype.DELBEREGNING_UTGIFT).first()
            delberegningUtgift.innholdTilObjekt<DelberegningUtgift>().sumGodkjent shouldBe BigDecimal(3000)
        }
    }

    @Test
    fun `skal bygge grunnlag for særbidrag beregning med opprinnelig vedtakstype`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(true, typeBehandling = TypeBehandling.SÆRBIDRAG)
        behandling.utgift = oppretteUtgift(behandling, Utgiftstype.KLÆR.name)
        behandling.omgjøringsdetaljer =
            Omgjøringsdetaljer(
                opprinneligVedtakstype = Vedtakstype.ENDRING,
            )
        behandling.vedtakstype = Vedtakstype.KLAGE
        behandling.virkningstidspunkt = LocalDate.now().withDayOfMonth(1)
        behandling.grunnlag =
            opprettAlleAktiveGrunnlagFraFil(
                behandling,
                "grunnlagresponse.json",
            ).toMutableSet()

        every { behandlingService.hentBehandlingById(any()) } returns behandling
        val beregnCapture = mutableListOf<BeregnGrunnlag>()
        val vedtaksTypeCapture = CapturingSlot<Vedtakstype>()
        mockkConstructor(BeregnSærbidragApi::class)
        every { BeregnSærbidragApi().beregn(capture(beregnCapture), capture(vedtaksTypeCapture)) } answers { callOriginal() }
        val resultat = BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, BeregnSærbidragApi(valutakursService)).beregneSærbidrag(1)

        verify(exactly = 1) {
            BeregnSærbidragApi().beregn(any(), any())
        }
        resultat shouldNotBe null
        vedtaksTypeCapture.captured shouldBe Vedtakstype.ENDRING
    }

    @Test
    fun `skal feile hvis ugyldig behandling for særbidrag`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(true, typeBehandling = TypeBehandling.SÆRBIDRAG)
        behandling.utgift = oppretteUtgift(behandling, Utgiftstype.KLÆR.name)
        behandling.virkningstidspunkt = LocalDate.now().minusMonths(2).withDayOfMonth(1)
        behandling.grunnlag =
            opprettAlleAktiveGrunnlagFraFil(
                behandling,
                "grunnlagresponse.json",
            ).toMutableSet()

        every { behandlingService.hentBehandlingById(any()) } returns behandling

        val beregnCapture = mutableListOf<BeregnGrunnlag>()
        mockkConstructor(BeregnSærbidragApi::class)
        val vedtaksTypeCapture = CapturingSlot<Vedtakstype>()

        every { BeregnSærbidragApi().beregn(capture(beregnCapture), capture(vedtaksTypeCapture)) } answers { callOriginal() }

        val exception =
            assertThrows<HttpClientErrorException> { BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, BeregnSærbidragApi(valutakursService)).beregneSærbidrag(1) }
        verify(exactly = 0) {
            BeregnSærbidragApi().beregn(any(), any())
        }
        exception.message shouldContain "Feil ved validering av behandling for beregning av særbidrag"
    }

    @Test
    fun `skal feile beregning av særbidrag når barnet er selvforsørget`() {
        mockkObject(UnleashFeaturesProvider)
        try {
            enableUnleashFeature(UnleashFeatures.SPERR_SELVFORSØRGET_BARN_SÆRBIDRAG)
            val behandling = opprettSærbidragBehandlingMedInntektBarn(BigDecimal(1000000))
            every { behandlingService.hentBehandlingById(any()) } returns behandling

            val exception =
                assertThrows<HttpClientErrorException> {
                    BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, BeregnSærbidragApi(valutakursService))
                        .beregneSærbidrag(1)
                }
            exception.statusCode shouldBe HttpStatus.BAD_REQUEST
            exception.message shouldContain FEILMELDING_SELVFORSØRGET_BARN_SÆRBIDRAG
        } finally {
            unmockkObject(UnleashFeaturesProvider)
        }
    }

    @Test
    fun `skal feile beregning av særbidrag når barnet er selvforsørget og BP ikke har full evne`() {
        mockkObject(UnleashFeaturesProvider)
        try {
            enableUnleashFeature(UnleashFeatures.SPERR_SELVFORSØRGET_BARN_SÆRBIDRAG)
            val behandling = opprettSærbidragBehandlingMedInntektBarn(BigDecimal(1000000), bpHarLøpendeBidrag = true)
            every { behandlingService.hentBehandlingById(any()) } returns behandling

            val exception =
                assertThrows<HttpClientErrorException> {
                    BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, BeregnSærbidragApi(valutakursService))
                        .beregneSærbidrag(1)
                }
            exception.message shouldContain FEILMELDING_SELVFORSØRGET_BARN_SÆRBIDRAG

            disableUnleashFeature(UnleashFeatures.SPERR_SELVFORSØRGET_BARN_SÆRBIDRAG)
            behandling.utgift!!.rimeligÅInnvilgeBegrunnelse = "Ikke rimelig å innvilge"
            val resultat =
                BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, BeregnSærbidragApi(valutakursService))
                    .beregneSærbidrag(1)
            resultat.beregnetSærbidragPeriodeListe.first().resultat.resultatkode shouldBe Resultatkode.SÆRBIDRAG_IKKE_FULL_BIDRAGSEVNE
        } finally {
            unmockkObject(UnleashFeaturesProvider)
        }
    }

    @Test
    fun `skal sperre særbidrag når barnet er selvforsørget når toggle ikke finnes i Unleash`() {
        UnleashFeatures.SPERR_SELVFORSØRGET_BARN_SÆRBIDRAG.isEnabled shouldBe true
    }

    @Test
    fun `skal beregne særbidrag når barnet er selvforsørget og toggle er av`() {
        mockkObject(UnleashFeaturesProvider)
        try {
            disableUnleashFeature(UnleashFeatures.SPERR_SELVFORSØRGET_BARN_SÆRBIDRAG)
            val behandling = opprettSærbidragBehandlingMedInntektBarn(BigDecimal(1000000))
            behandling.utgift!!.rimeligÅInnvilgeBegrunnelse = "Ikke rimelig å innvilge"
            every { behandlingService.hentBehandlingById(any()) } returns behandling

            val resultat =
                BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, BeregnSærbidragApi(valutakursService))
                    .beregneSærbidrag(1)

            resultat.beregnetSærbidragPeriodeListe.first().resultat.resultatkode shouldBe Resultatkode.BARNET_ER_SELVFORSØRGET
            resultat.grunnlagListe.filter { it.type == Grunnlagstype.SÆRBIDRAG_RIMELIG_Å_INNVILGE } shouldHaveSize 0
        } finally {
            unmockkObject(UnleashFeaturesProvider)
        }
    }

    @Test
    fun `skal beregne særbidrag som før når barnet ikke er selvforsørget`() {
        mockkObject(UnleashFeaturesProvider)
        try {
            enableUnleashFeature(UnleashFeatures.SPERR_SELVFORSØRGET_BARN_SÆRBIDRAG)
            val behandling = opprettSærbidragBehandlingMedInntektBarn(BigDecimal(10000))
            every { behandlingService.hentBehandlingById(any()) } returns behandling

            val resultat =
                BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, BeregnSærbidragApi(valutakursService))
                    .beregneSærbidrag(1)

            resultat.beregnetSærbidragPeriodeListe.first().resultat.resultatkode shouldBe Resultatkode.SÆRBIDRAG_INNVILGET
        } finally {
            unmockkObject(UnleashFeaturesProvider)
        }
    }

    @Test
    fun `skal feile beregning av særbidrag når barnet er selvforsørget og begrunnelse for rimelig å innvilge mangler`() {
        mockkObject(UnleashFeaturesProvider)
        try {
            disableUnleashFeature(UnleashFeatures.SPERR_SELVFORSØRGET_BARN_SÆRBIDRAG)
            val behandling = opprettSærbidragBehandlingMedInntektBarn(BigDecimal(1000000))
            every { behandlingService.hentBehandlingById(any()) } returns behandling

            val exception =
                assertThrows<HttpClientErrorException> {
                    BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, beregnSærbidragApi)
                        .beregneSærbidrag(1)
                }
            exception.statusCode shouldBe HttpStatus.BAD_REQUEST
            exception.responseBodyAsString shouldContain "\"særbidragRimeligÅInnvilge\":{\"manglerBegrunnelse\":true}"
        } finally {
            unmockkObject(UnleashFeaturesProvider)
        }
    }

    @Test
    fun `skal feile beregning av særbidrag når begrunnelse for rimelig å innvilge bare har tomme linjer`() {
        mockkObject(UnleashFeaturesProvider)
        try {
            disableUnleashFeature(UnleashFeatures.SPERR_SELVFORSØRGET_BARN_SÆRBIDRAG)
            val behandling = opprettSærbidragBehandlingMedInntektBarn(BigDecimal(1000000))
            behandling.utgift!!.rimeligÅInnvilge = true
            behandling.utgift!!.rimeligÅInnvilgeBegrunnelse = "<p><br/></p><p>&nbsp;</p>"
            every { behandlingService.hentBehandlingById(any()) } returns behandling

            val exception =
                assertThrows<HttpClientErrorException> {
                    BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, beregnSærbidragApi)
                        .beregneSærbidrag(1)
                }
            exception.statusCode shouldBe HttpStatus.BAD_REQUEST
            exception.responseBodyAsString shouldContain "\"særbidragRimeligÅInnvilge\":{\"manglerBegrunnelse\":true}"
        } finally {
            unmockkObject(UnleashFeaturesProvider)
        }
    }

    @Test
    fun `skal beregne BPs andel når barnet er selvforsørget og saksbehandler har vurdert at det er rimelig å innvilge`() {
        mockkObject(UnleashFeaturesProvider)
        try {
            enableUnleashFeature(UnleashFeatures.SPERR_SELVFORSØRGET_BARN_SÆRBIDRAG)
            val behandling = opprettSærbidragBehandlingMedInntektBarn(BigDecimal(1000000))
            behandling.utgift!!.rimeligÅInnvilge = true
            behandling.utgift!!.rimeligÅInnvilgeBegrunnelse = "Særlige forhold gjør det rimelig å innvilge"
            every { behandlingService.hentBehandlingById(any()) } returns behandling

            val resultat =
                BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, beregnSærbidragApi)
                    .beregneSærbidrag(1)

            resultat.beregnetSærbidragPeriodeListe.first().resultat.resultatkode shouldBe Resultatkode.SÆRBIDRAG_INNVILGET
            val grunnlagRimeligÅInnvilge = resultat.grunnlagListe.filter { it.type == Grunnlagstype.SÆRBIDRAG_RIMELIG_Å_INNVILGE }
            grunnlagRimeligÅInnvilge shouldHaveSize 1
            grunnlagRimeligÅInnvilge.first().innholdTilObjekt<SærbidragRimeligÅInnvilgeGrunnlag>().begrunnelse shouldBe
                "Særlige forhold gjør det rimelig å innvilge"
        } finally {
            unmockkObject(UnleashFeaturesProvider)
        }
    }

    @Test
    fun `skal finne ut om barnets inntekt er over grensen for selvforsørget uten å hente løpende bidrag`() {
        val beregningService =
            BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, beregnSærbidragApi)

        val behandlingOverGrensen = opprettSærbidragBehandlingMedInntektBarn(BigDecimal(1000000))
        behandlingOverGrensen.utgift!!.rimeligÅInnvilge = true
        behandlingOverGrensen.utgift!!.rimeligÅInnvilgeBegrunnelse = "Rimelig"
        beregningService.barnetsInntektErOverGrensenForSelvforsørget(behandlingOverGrensen) shouldBe true

        beregningService.barnetsInntektErOverGrensenForSelvforsørget(opprettSærbidragBehandlingMedInntektBarn(BigDecimal(10000))) shouldBe false

        verify(exactly = 0) { evnevurderingService.hentLøpendeBidragForBehandling(any()) }
    }

    @Test
    fun `skal gi at barnets inntekt ikke er over grensen for selvforsørget når grunnlaget ikke er komplett`() {
        val beregningService =
            BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, beregnSærbidragApi)
        val behandling = opprettSærbidragBehandlingMedInntektBarn(BigDecimal(1000000))
        behandling.inntekter.clear()

        beregningService.barnetsInntektErOverGrensenForSelvforsørget(behandling) shouldBe false
    }

    @Test
    fun `skal gi teknisk feil når sjablontallene ikke kan hentes for å beregne om barnets inntekt er over grensen`() {
        val beregningService =
            BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, beregnSærbidragApi)
        val behandling = opprettSærbidragBehandlingMedInntektBarn(BigDecimal(1000000))
        every { SjablonProvider.hentSjablontall() } returns emptyList()

        shouldThrow<HttpServerErrorException> {
            beregningService.barnetsInntektErOverGrensenForSelvforsørget(behandling)
        }
    }

    @Test
    fun `skal kaste teknisk feil videre når det ikke kan beregnes om barnets inntekt er over grensen for selvforsørget`() {
        mockkConstructor(BeregnSærbidragApi::class)
        every { BeregnSærbidragApi().barnetsInntektErOverGrensenForSelvforsørget(any(), any()) } throws
            HttpServerErrorException(HttpStatus.SERVICE_UNAVAILABLE)
        val beregningService =
            BeregningService(behandlingService, vedtakGrunnlagMapper, aldersjusteringOrchestrator, bidragsberegningOrkestrator, BeregnSærbidragApi())
        val behandling = opprettSærbidragBehandlingMedInntektBarn(BigDecimal(1000000))
        try {
            shouldThrow<HttpServerErrorException> {
                beregningService.barnetsInntektErOverGrensenForSelvforsørget(behandling)
            }
        } finally {
            unmockkConstructor(BeregnSærbidragApi::class)
        }
    }

    private fun opprettSærbidragBehandlingMedInntektBarn(
        inntektBarn: BigDecimal,
        bpHarLøpendeBidrag: Boolean = false,
    ): Behandling {
        if (!bpHarLøpendeBidrag) {
            every { evnevurderingService.hentLøpendeBidragForBehandling(any()) } returns opprettEvnevurderingResultat(emptyList())
        }
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(true, typeBehandling = TypeBehandling.SÆRBIDRAG)
        behandling.utgift = oppretteUtgift(behandling, Utgiftstype.KLÆR.name)
        behandling.vedtakstype = Vedtakstype.FASTSETTELSE
        behandling.virkningstidspunkt = LocalDate.now().withDayOfMonth(1)
        behandling.grunnlag =
            opprettAlleAktiveGrunnlagFraFil(
                behandling,
                "grunnlagresponse.json",
            ).toMutableSet()
        behandling.inntekter.add(
            Inntekt(
                belop = inntektBarn,
                datoFom = behandling.virkningstidspunkt,
                datoTom = null,
                rolle = behandling.søknadsbarn.first(),
                taMed = true,
                kilde = Kilde.MANUELL,
                behandling = behandling,
                type = Inntektsrapportering.PERSONINNTEKT_EGNE_OPPLYSNINGER,
                id = 3,
            ),
        )
        return behandling
    }
}
