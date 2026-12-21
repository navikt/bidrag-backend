package no.nav.bidrag.automatiskjobb.controller

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import no.nav.bidrag.automatiskjobb.batch.validerberegning.ValiderBeregningBatch
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregning
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningAvvikData
import no.nav.bidrag.automatiskjobb.persistence.entity.ValiderBeregningResultatData
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.ValiderBeregningStatus
import no.nav.bidrag.automatiskjobb.persistence.repository.ValiderBeregningRepository
import no.nav.bidrag.automatiskjobb.service.ValiderBeregningService
import no.nav.bidrag.domene.enums.vedtak.Engangsbeløptype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import org.junit.jupiter.api.Test
import java.time.YearMonth

class ValiderBeregningBatchControllerTest {
    private val validerBeregningBatch: ValiderBeregningBatch = mockk()
    private val validerBeregningService: ValiderBeregningService = mockk()
    private val validerBeregningRepository: ValiderBeregningRepository = mockk()
    private val controller = ValiderBeregningBatchController(
        validerBeregningBatch,
        validerBeregningService,
        validerBeregningRepository,
    )

    @Test
    fun `skal returnere én csv-rad per vedtak`() {
        // Given
        val resultat = opprettResultatMedToPerioder()
        every {
            validerBeregningRepository.findAllByStatusOrderByVedtaksidAsc(ValiderBeregningStatus.AVVIK)
        } returns listOf(resultat)

        // When
        val respons = controller.hentRapportCsv()

        // Then
        respons.body shouldBe
            """
            vedtaksid;saksnummer;enhetsnummer;stonadstype;evnesprekkIMinstEnPeriodeOpprinnelig;evnesprekkIMinstEnPeriodeNyBeregning
            100;[2400001];4806;BIDRAG;true;false

            """.trimIndent()
    }

    @Test
    fun `skal returnere enhet og vedtaksnivå for evnesprekk`() {
        // Given
        every { validerBeregningService.validerVedtak(100, true) } returns emptyList()
        every { validerBeregningRepository.findByVedtaksid(100) } returns opprettResultatMedToPerioder()

        // When
        val respons = controller.validerEnkeltVedtak(100, true)

        // Then
        respons.body?.enhetsnummer shouldBe "4806"
        respons.body?.evnesprekkIMinstEnPeriodeOpprinnelig shouldBe true
        respons.body?.evnesprekkIMinstEnPeriodeNyBeregning shouldBe false
        respons.body?.avvik?.size shouldBe 2
    }

    @Test
    fun `skal returnere engangsbeløpstype for særbidrag i csv og vedtaksrespons`() {
        // Given
        val særbidragResultat = ValiderBeregning(
            vedtaksid = 300,
            saksnummer = setOf("2400050"),
            enhetsnummer = "4806",
            stønadstype = null,
            engangsbeløpstype = Engangsbeløptype.SÆRBIDRAG,
            status = ValiderBeregningStatus.AVVIK,
            avvik = listOf(
                ValiderBeregningAvvikData(
                    periode = ÅrMånedsperiode(YearMonth.of(2025, 2), YearMonth.of(2025, 3)),
                    saksnummer = "2400050",
                    engangsbeløpstype = Engangsbeløptype.SÆRBIDRAG,
                ),
            ),
        )
        every {
            validerBeregningRepository.findAllByStatusOrderByVedtaksidAsc(ValiderBeregningStatus.AVVIK)
        } returns listOf(særbidragResultat)
        every { validerBeregningService.validerVedtak(300, true) } returns emptyList()
        every { validerBeregningRepository.findByVedtaksid(300) } returns særbidragResultat

        // When
        val csvRespons = controller.hentRapportCsv()
        val vedtakRespons = controller.validerEnkeltVedtak(300, true)

        // Then
        csvRespons.body shouldBe
            """
            vedtaksid;saksnummer;enhetsnummer;stonadstype;evnesprekkIMinstEnPeriodeOpprinnelig;evnesprekkIMinstEnPeriodeNyBeregning
            300;[2400050];4806;SÆRBIDRAG;;

            """.trimIndent()
        vedtakRespons.body?.engangsbeløpstype shouldBe Engangsbeløptype.SÆRBIDRAG
        vedtakRespons.body?.avvik?.single()?.engangsbeløpstype shouldBe Engangsbeløptype.SÆRBIDRAG
    }

    private fun opprettResultatMedToPerioder() = ValiderBeregning(
        vedtaksid = 100,
        saksnummer = setOf("2400001"),
        enhetsnummer = "4806",
        stønadstype = Stønadstype.BIDRAG,
        status = ValiderBeregningStatus.AVVIK,
        avvik = listOf(
            ValiderBeregningAvvikData(
                periode = ÅrMånedsperiode(YearMonth.of(2025, 1), YearMonth.of(2025, 6)),
                saksnummer = "2400001",
                stønadstype = Stønadstype.BIDRAG,
                gjeldendeVedtak = ValiderBeregningResultatData(evnesprekk = true),
                nyBeregning = ValiderBeregningResultatData(evnesprekk = false),
            ),
            ValiderBeregningAvvikData(
                periode = ÅrMånedsperiode(YearMonth.of(2025, 6), YearMonth.of(2026, 1)),
                saksnummer = "2400001",
                stønadstype = Stønadstype.BIDRAG,
            ),
        ),
    )
}
