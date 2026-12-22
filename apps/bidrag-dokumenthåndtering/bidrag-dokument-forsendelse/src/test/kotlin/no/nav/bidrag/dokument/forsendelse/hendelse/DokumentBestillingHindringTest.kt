package no.nav.bidrag.dokument.forsendelse.hendelse

import io.kotest.matchers.shouldBe
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import no.nav.bidrag.commons.unleash.UnleashFeaturesProvider
import no.nav.bidrag.dokument.forsendelse.config.UnleashFeatures
import no.nav.bidrag.dokument.forsendelse.consumer.BidragDokumentBestillingConsumer
import no.nav.bidrag.dokument.forsendelse.consumer.BidragDokumentConsumer
import no.nav.bidrag.dokument.forsendelse.consumer.BidragDokumentJournalpostConsumer
import no.nav.bidrag.dokument.forsendelse.consumer.BidragVedtakConsumer
import no.nav.bidrag.dokument.forsendelse.consumer.dto.DokumentBestillingResponse
import no.nav.bidrag.dokument.forsendelse.consumer.dto.DokumentMalDetaljer
import no.nav.bidrag.dokument.forsendelse.consumer.dto.DokumentMalType
import no.nav.bidrag.dokument.forsendelse.mapper.tilForsendelseRespons
import no.nav.bidrag.dokument.forsendelse.model.DokumentBestilling
import no.nav.bidrag.dokument.forsendelse.persistence.database.datamodell.BehandlingInfo
import no.nav.bidrag.dokument.forsendelse.persistence.database.datamodell.Dokument
import no.nav.bidrag.dokument.forsendelse.persistence.database.datamodell.DokumentMetadataDo
import no.nav.bidrag.dokument.forsendelse.persistence.database.model.DokumentStatus
import no.nav.bidrag.dokument.forsendelse.persistence.database.repository.DokumentRepository
import no.nav.bidrag.dokument.forsendelse.persistence.database.repository.ForsendelseRepository
import no.nav.bidrag.dokument.forsendelse.service.DistribusjonService
import no.nav.bidrag.dokument.forsendelse.service.DokumentBestillingService
import no.nav.bidrag.dokument.forsendelse.service.FerdigstillForsendelseService
import no.nav.bidrag.dokument.forsendelse.service.SaksbehandlerInfoManager
import no.nav.bidrag.dokument.forsendelse.service.dao.DokumentTjeneste
import no.nav.bidrag.dokument.forsendelse.service.dao.ForsendelseTjeneste
import no.nav.bidrag.dokument.forsendelse.utils.nyttDokument
import no.nav.bidrag.dokument.forsendelse.utils.opprettForsendelse2
import no.nav.bidrag.dokument.forsendelse.utils.opprettHendelse
import no.nav.bidrag.transport.dokument.DokumentStatusDto
import no.nav.bidrag.transport.dokument.forsendelse.DokumentBestillingHindring
import no.nav.bidrag.transport.dokument.forsendelse.DokumentBestillingsløsning
import no.nav.bidrag.transport.felles.commonObjectmapper
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class DokumentBestillingHindringTest {
    private val dokumentBestillingConsumer = mockk<BidragDokumentBestillingConsumer>()
    private val vedtakConsumer = mockk<BidragVedtakConsumer>()
    private val repository = mockk<ForsendelseRepository>()
    private val dokumentTjeneste = mockk<DokumentTjeneste>()
    private val kafka = mockk<DokumentKafkaHendelseProdusent>(relaxed = true)
    private val saksbehandlerInfoManager = mockk<SaksbehandlerInfoManager>(relaxed = true)
    private val lytter =
        DokumentBestillingLytter(
            dokumentBestillingConsumer,
            vedtakConsumer,
            repository,
            dokumentTjeneste,
            kafka,
            saksbehandlerInfoManager,
            SimpleMeterRegistry(),
        )

    @BeforeEach
    fun setup() {
        mockkObject(UnleashFeaturesProvider)
        every {
            UnleashFeaturesProvider.isEnabled(feature = UnleashFeatures.SKRU_AV_BESTILLING_AV_BREV_VIA_BBM.featureName, defaultValue = any())
        } returns true
        every { dokumentBestillingConsumer.dokumentmalDetaljer() } returns emptyMap()
        every { dokumentTjeneste.lagreDokument(any()) } answers { firstArg() }
    }

    @AfterEach
    fun cleanup() {
        unmockkObject(UnleashFeaturesProvider)
    }

    @Test
    fun `blokkert bestilling sender ikke melding og bruker ikke et forsøk`() {
        val metadata = DokumentMetadataDo()
        val dokument = nyttDokument(dokumentStatus = DokumentStatus.IKKE_BESTILT, metadata = metadata).copy(dokumentId = 1)
        val forsendelse = opprettForsendelse2(medId = true, dokumenter = listOf(dokument))
        every { repository.medForsendelseId(1) } returns forsendelse
        val lagret = slot<Dokument>()

        lytter.bestill(DokumentBestilling(1, dokument.dokumentreferanse, waitForCommit = false))

        verify(exactly = 1) { dokumentTjeneste.lagreDokument(capture(lagret)) }
        verify(exactly = 0) { kafka.publiser(any()) }
        lagret.captured.dokumentStatus shouldBe DokumentStatus.IKKE_BESTILT
        lagret.captured.metadata.hentBestillingHindretAv() shouldBe DokumentBestillingHindring.BBM_BESTILLING_DEAKTIVERT
        lagret.captured.metadata.hentDokumentBestiltAntallGanger() shouldBe 0
        lagret.captured.metadata.hentBestiltTidspunkt() shouldBe null
        lagret.captured.metadata.hentBestillingsløsning() shouldBe DokumentBestillingsløsning.BBM
        metadata.hentBestillingHindretAv() shouldBe null
    }

    @Test
    fun `blokkerer ikke dokumentproduksjon når bbm er skrudd av`() {
        val mal = "statisk"
        val detaljer = DokumentMalDetaljer(mal, "Skjema", DokumentMalType.UTGÅENDE, redigerbar = true, statiskInnhold = true)
        every { dokumentBestillingConsumer.dokumentmalDetaljer() } returns mapOf(mal to detaljer)
        val dokument = nyttDokument(dokumentStatus = DokumentStatus.IKKE_BESTILT, dokumentMalId = mal).copy(dokumentId = 1)
        every { repository.medForsendelseId(1) } returns opprettForsendelse2(medId = true, dokumenter = listOf(dokument))
        val lagret = slot<Dokument>()

        lytter.bestill(DokumentBestilling(1, dokument.dokumentreferanse, waitForCommit = false))

        verify { dokumentTjeneste.lagreDokument(capture(lagret)) }
        lagret.captured.dokumentStatus shouldBe DokumentStatus.MÅ_KONTROLLERES
        lagret.captured.metadata.hentBestillingHindretAv() shouldBe null
        verify(exactly = 0) { kafka.publiser(any()) }
    }

    @Test
    fun `tidligere bestilling under produksjon beholder status når gjenbestilling er blokkert`() {
        val metadata = DokumentMetadataDo()
        val forrigeBestilling = LocalDateTime.parse("2026-01-02T03:04:05")
        metadata.lagreBestiltTidspunkt(forrigeBestilling)
        metadata.inkrementerBestiltAntallGanger()
        val dokument = nyttDokument(dokumentStatus = DokumentStatus.UNDER_PRODUKSJON, metadata = metadata).copy(dokumentId = 1)
        every { repository.medForsendelseId(1) } returns opprettForsendelse2(medId = true, dokumenter = listOf(dokument))
        val lagret = slot<Dokument>()

        lytter.bestill(DokumentBestilling(1, dokument.dokumentreferanse, waitForCommit = false))

        verify { dokumentTjeneste.lagreDokument(capture(lagret)) }
        lagret.captured.dokumentStatus shouldBe DokumentStatus.UNDER_PRODUKSJON
        lagret.captured.metadata.hentBestiltTidspunkt() shouldBe forrigeBestilling
        lagret.captured.metadata.hentDokumentBestiltAntallGanger() shouldBe 1
        lagret.captured.metadata.hentBestillingsløsning() shouldBe DokumentBestillingsløsning.BBM
    }

    @Test
    fun `registrerer ny løsning når dokumentet bestilles gjennom dokumenttjenesten`() {
        val mal = "NY_LOSNING_MAL"
        every { dokumentBestillingConsumer.dokumentmalDetaljer() } returns
            mapOf(
                mal to
                    DokumentMalDetaljer(
                        mal,
                        "Ny løsning",
                        DokumentMalType.UTGÅENDE,
                        kanBestilles = true,
                    ),
            )
        every { dokumentBestillingConsumer.bestill(any(), mal) } returns
            DokumentBestillingResponse("dok-1", "jp-1")
        val dokument =
            nyttDokument(
                dokumentStatus = DokumentStatus.IKKE_BESTILT,
                dokumentMalId = mal,
            ).copy(dokumentId = 1)
        every { repository.medForsendelseId(1) } returns
            opprettForsendelse2(
                medId = true,
                behandlingInfo = BehandlingInfo(behandlingId = "behandling-1", vedtakId = "vedtak-1"),
                dokumenter = listOf(dokument),
            )
        val lagret = slot<Dokument>()

        lytter.bestill(DokumentBestilling(1, dokument.dokumentreferanse, waitForCommit = false))

        verify { dokumentTjeneste.lagreDokument(capture(lagret)) }
        lagret.captured.metadata.hentBestillingsløsning() shouldBe DokumentBestillingsløsning.NY_LOSNING_BREVSERVER
        lagret.captured.metadata.hentDokumentBestiltAntallGanger() shouldBe 1
        verify(exactly = 0) { kafka.publiser(any()) }
    }

    @Test
    fun `mal som ikke krever vedtak bruker ny løsning uten å avhenge av vedtakgrunnlag`() {
        every {
            UnleashFeaturesProvider.isEnabled(feature = UnleashFeatures.SKRU_AV_BESTILLING_AV_BREV_VIA_BBM.featureName, defaultValue = any())
        } returns false
        val mal = "UTEN_VEDTAKSGRUNNLAG"
        every { dokumentBestillingConsumer.dokumentmalDetaljer() } returns
            mapOf(
                mal to
                    DokumentMalDetaljer(
                        mal,
                        "Uten vedtaksdata",
                        DokumentMalType.UTGÅENDE,
                        kanBestilles = true,
                        kreverVedtak = false,
                    ),
            )
        every { vedtakConsumer.hentVedtak("vedtak-1") } returns null
        every { dokumentBestillingConsumer.bestill(any(), mal) } returns
            DokumentBestillingResponse("dok-1", "jp-1")
        val dokument =
            nyttDokument(
                dokumentStatus = DokumentStatus.IKKE_BESTILT,
                dokumentMalId = mal,
            ).copy(dokumentId = 1)
        every { repository.medForsendelseId(1) } returns
            opprettForsendelse2(
                medId = true,
                behandlingInfo =
                BehandlingInfo(
                    behandlingId = "behandling-1",
                    vedtakId = "vedtak-1",
                    erFattetBeregnet = true,
                ),
                dokumenter = listOf(dokument),
            )
        val lagret = slot<Dokument>()

        lytter.bestill(DokumentBestilling(1, dokument.dokumentreferanse, waitForCommit = false))

        verify(exactly = 1) { dokumentBestillingConsumer.bestill(any(), mal) }
        verify(exactly = 0) { kafka.publiser(any()) }
        verify { dokumentTjeneste.lagreDokument(capture(lagret)) }
        lagret.captured.metadata.hentBestillingsløsning() shouldBe DokumentBestillingsløsning.NY_LOSNING_BREVSERVER
    }

    @Test
    fun `mal som krever vedtak bruker bbm når vedtakgrunnlag mangler`() {
        every {
            UnleashFeaturesProvider.isEnabled(feature = UnleashFeatures.SKRU_AV_BESTILLING_AV_BREV_VIA_BBM.featureName, defaultValue = any())
        } returns false
        val mal = "MED_VEDTAKSGRUNNLAG"
        every { dokumentBestillingConsumer.dokumentmalDetaljer() } returns
            mapOf(
                mal to
                    DokumentMalDetaljer(
                        mal,
                        "Med vedtaksdata",
                        DokumentMalType.UTGÅENDE,
                        kanBestilles = false,
                        kreverVedtak = true,
                    ),
            )
        every { vedtakConsumer.hentVedtak("vedtak-1") } returns null
        val dokument =
            nyttDokument(
                dokumentStatus = DokumentStatus.IKKE_BESTILT,
                dokumentMalId = mal,
            ).copy(dokumentId = 1)
        every { repository.medForsendelseId(1) } returns
            opprettForsendelse2(
                medId = true,
                behandlingInfo = BehandlingInfo(vedtakId = "vedtak-1"),
                dokumenter = listOf(dokument),
            )

        lytter.bestill(DokumentBestilling(1, dokument.dokumentreferanse, waitForCommit = false))

        verify(exactly = 1) { kafka.publiser(any()) }
        verify(exactly = 0) { dokumentBestillingConsumer.bestill(any(), mal) }
    }

    @Test
    fun `sender blokkert bestilling når bbm åpnes og registrerer gjenbestillingen`() {
        every {
            UnleashFeaturesProvider.isEnabled(feature = UnleashFeatures.SKRU_AV_BESTILLING_AV_BREV_VIA_BBM.featureName, defaultValue = any())
        } returns false
        val metadata = DokumentMetadataDo()
        metadata.inkrementerBestiltAntallGanger()
        metadata.lagreBestillingHindretAv(DokumentBestillingHindring.BBM_BESTILLING_DEAKTIVERT)
        val dokument = nyttDokument(dokumentStatus = DokumentStatus.BESTILLING_FEILET, metadata = metadata).copy(dokumentId = 1)
        every { repository.medForsendelseId(1) } returns opprettForsendelse2(medId = true, dokumenter = listOf(dokument))
        val lagret = slot<Dokument>()

        lytter.bestill(DokumentBestilling(1, dokument.dokumentreferanse, waitForCommit = false))

        verify(exactly = 1) { kafka.publiser(any()) }
        verify { dokumentTjeneste.lagreDokument(capture(lagret)) }
        lagret.captured.dokumentStatus shouldBe DokumentStatus.UNDER_PRODUKSJON
        lagret.captured.metadata.hentBestillingHindretAv() shouldBe null
        lagret.captured.metadata.hentDokumentBestiltAntallGanger() shouldBe 2
        lagret.captured.metadata.hentBestillingsløsning() shouldBe DokumentBestillingsløsning.BBM
    }

    @Test
    fun `annen bestillingsfeil lagres uten bbm-hindring`() {
        every {
            UnleashFeaturesProvider.isEnabled(feature = UnleashFeatures.SKRU_AV_BESTILLING_AV_BREV_VIA_BBM.featureName, defaultValue = any())
        } returns false
        every { kafka.publiser(any()) } throws IllegalStateException("Feil ved publisering")
        val dokument = nyttDokument(dokumentStatus = DokumentStatus.IKKE_BESTILT).copy(dokumentId = 1)
        every { repository.medForsendelseId(1) } returns opprettForsendelse2(medId = true, dokumenter = listOf(dokument))
        val lagret = slot<Dokument>()

        lytter.bestill(DokumentBestilling(1, dokument.dokumentreferanse, waitForCommit = false))

        verify { dokumentTjeneste.lagreDokument(capture(lagret)) }
        lagret.captured.dokumentStatus shouldBe DokumentStatus.BESTILLING_FEILET
        lagret.captured.metadata.hentBestillingHindretAv() shouldBe null
        lagret.captured.metadata.hentDokumentBestiltAntallGanger() shouldBe 1
    }

    @Test
    fun `scheduler gjenopptar blokkert bestilling også etter tidligere forsøksgrense`() {
        val feiletMetadata = DokumentMetadataDo()
        repeat(MAKS_FEILEDE_BESTILLINGSFORSØK) { feiletMetadata.inkrementerBestiltAntallGanger() }
        feiletMetadata.lagreBestillingHindretAv(DokumentBestillingHindring.BBM_BESTILLING_DEAKTIVERT)
        val feilet = nyttDokument(dokumentStatus = DokumentStatus.BESTILLING_FEILET, metadata = feiletMetadata).copy(dokumentId = 1)
        opprettForsendelse2(medId = true, dokumenter = listOf(feilet))
        val produksjonMetadata = DokumentMetadataDo()
        repeat(MAKS_BESTILLINGSFORSØK_UNDER_PRODUKSJON) { produksjonMetadata.inkrementerBestiltAntallGanger() }
        produksjonMetadata.lagreBestillingHindretAv(DokumentBestillingHindring.BBM_BESTILLING_DEAKTIVERT)
        produksjonMetadata.lagreBestillingHindretTidspunkt(LocalDateTime.parse("2020-01-02T03:04:05"))
        val produksjon = nyttDokument(dokumentStatus = DokumentStatus.UNDER_PRODUKSJON, metadata = produksjonMetadata).copy(dokumentId = 2)
        opprettForsendelse2(medId = true, dokumenter = listOf(produksjon))
        val bestillingLytter = mockk<DokumentBestillingLytter>(relaxed = true)
        val skedulering = DokumentSkedulering(dokumentTjeneste, bestillingLytter, mockk<BidragDokumentJournalpostConsumer>())
        every { dokumentTjeneste.hentDokumenterSomHarStatusBestillingFeilet() } returns listOf(feilet)
        every { dokumentTjeneste.hentDokumenterSomHarStatusUnderProduksjon() } returns listOf(produksjon)

        skedulering.bestillFeiledeDokumenterPåNytt()
        skedulering.bestillDokumenterUnderProduksjonPåNytt()
        verify(exactly = 0) { bestillingLytter.bestill(any()) }

        every {
            UnleashFeaturesProvider.isEnabled(feature = UnleashFeatures.SKRU_AV_BESTILLING_AV_BREV_VIA_BBM.featureName, defaultValue = any())
        } returns false
        skedulering.bestillFeiledeDokumenterPåNytt()
        skedulering.bestillDokumenterUnderProduksjonPåNytt()
        verify(exactly = 1) { bestillingLytter.bestill(match { it.dokumentreferanse == feilet.dokumentreferanse }) }
        verify(exactly = 1) { bestillingLytter.bestill(match { it.dokumentreferanse == produksjon.dokumentreferanse }) }
    }

    @Test
    fun `scheduler venter ti minutter fra blokkering når bestillingstidspunkt mangler`() {
        val nå = LocalDateTime.parse("2026-01-02T03:14:05")
        val metadata = DokumentMetadataDo()
        metadata.lagreBestillingHindretAv(DokumentBestillingHindring.BBM_BESTILLING_DEAKTIVERT)
        metadata.lagreBestillingHindretTidspunkt(nå.minusMinutes(10).plusSeconds(1))
        val dokument = nyttDokument(dokumentStatus = DokumentStatus.UNDER_PRODUKSJON, metadata = metadata).copy(dokumentId = 1)
        opprettForsendelse2(medId = true, dokumenter = listOf(dokument))
        val bestillingLytter = mockk<DokumentBestillingLytter>(relaxed = true)
        val skedulering = DokumentSkedulering(dokumentTjeneste, bestillingLytter, mockk<BidragDokumentJournalpostConsumer>())
        every { dokumentTjeneste.hentDokumenterSomHarStatusUnderProduksjon() } returns listOf(dokument)
        every {
            UnleashFeaturesProvider.isEnabled(feature = UnleashFeatures.SKRU_AV_BESTILLING_AV_BREV_VIA_BBM.featureName, defaultValue = any())
        } returns false
        mockkStatic(LocalDateTime::class)
        try {
            every { LocalDateTime.now() } returns nå
            skedulering.bestillDokumenterUnderProduksjonPåNytt()
            verify(exactly = 0) { bestillingLytter.bestill(any()) }

            every { LocalDateTime.now() } returns nå.plusSeconds(1)
            skedulering.bestillDokumenterUnderProduksjonPåNytt()
            verify(exactly = 1) { bestillingLytter.bestill(match { it.dokumentreferanse == dokument.dokumentreferanse }) }
        } finally {
            unmockkStatic(LocalDateTime::class)
        }
    }

    @Test
    fun `kvittering for tidligere bestilling fjerner blokkeringen`() {
        val metadata = DokumentMetadataDo()
        metadata.lagreBestillingHindretAv(DokumentBestillingHindring.BBM_BESTILLING_DEAKTIVERT)
        val dokument = nyttDokument(dokumentStatus = DokumentStatus.UNDER_PRODUKSJON, metadata = metadata).copy(dokumentId = 1)
        opprettForsendelse2(medId = true, dokumenter = listOf(dokument))
        val forsendelseTjeneste = mockk<ForsendelseTjeneste>()
        every { forsendelseTjeneste.hentForsendelseInitaliserDokumenter(any()) } returns null
        every { dokumentTjeneste.hentDokumenterMedReferanse(dokument.dokumentreferanse) } returns listOf(dokument)
        val hendelseLytter =
            DokumentHendelseLytter(
                mockk<BidragDokumentConsumer>(),
                dokumentTjeneste,
                forsendelseTjeneste,
                mockk<JournalpostKafkaHendelseProdusent>(),
                mockk<FerdigstillForsendelseService>(),
                mockk<DistribusjonService>(),
                false,
            )
        val hendelse = opprettHendelse(dokument.dokumentreferanse, DokumentStatusDto.UNDER_REDIGERING)
        val melding = ConsumerRecord("dokument", 0, 0L, "nøkkel", commonObjectmapper.writeValueAsString(hendelse))
        val lagret = slot<Dokument>()

        hendelseLytter.prossesserDokumentHendelse(melding)

        verify { dokumentTjeneste.lagreDokument(capture(lagret)) }
        lagret.captured.dokumentStatus shouldBe DokumentStatus.UNDER_REDIGERING
        lagret.captured.metadata.hentBestillingHindretAv() shouldBe null
    }

    @Test
    fun `lagring av blokkert dokument utløser ikke en ny bestillingshendelse`() {
        val dokumentRepository = mockk<DokumentRepository>()
        val bestillingService = mockk<DokumentBestillingService>(relaxed = true)
        val tjeneste = DokumentTjeneste(dokumentRepository, bestillingService, mockk<ForsendelseTjeneste>())
        val metadata = DokumentMetadataDo().apply { lagreBestillingHindretAv(DokumentBestillingHindring.BBM_BESTILLING_DEAKTIVERT) }
        val dokument = nyttDokument(dokumentStatus = DokumentStatus.IKKE_BESTILT, metadata = metadata)
        every { dokumentRepository.save(any<Dokument>()) } returns dokument

        tjeneste.lagreDokument(dokument)

        verify(exactly = 0) { bestillingService.bestill(any(), any()) }
    }

    @Test
    fun `mapper nye gjenbestillinger og stoppet automatikk uten å bruke historikken som ny telling`() {
        val metadata = DokumentMetadataDo()
        repeat(MAKS_FEILEDE_BESTILLINGSFORSØK - 1) { metadata.inkrementerBestiltAntallGanger() }
        val sisteForsøk = LocalDateTime.parse("2026-01-02T03:04:05")
        metadata.registrerBestillingsforsøk(sisteForsøk)
        metadata.lagreBestillingsløsning(DokumentBestillingsløsning.NY_LOSNING_BREVSERVER)
        val dokument = nyttDokument(dokumentStatus = DokumentStatus.BESTILLING_FEILET, metadata = metadata).copy(dokumentId = 1)
        val forsendelse = opprettForsendelse2(medId = true, dokumenter = listOf(dokument))

        val respons = forsendelse.tilForsendelseRespons().dokumenter.single()

        respons.antallNyeBestillingsforsøk shouldBe 20
        respons.sisteNyeBestillingsforsøk shouldBe sisteForsøk
        respons.bestillingsløsning shouldBe DokumentBestillingsløsning.NY_LOSNING_BREVSERVER
        respons.automatiskeBestillingsforsøkAvsluttet shouldBe true
        metadata.lagreBestillingHindretAv(DokumentBestillingHindring.BBM_BESTILLING_DEAKTIVERT)
        forsendelse.tilForsendelseRespons().dokumenter.single().automatiskeBestillingsforsøkAvsluttet shouldBe false
    }
}
