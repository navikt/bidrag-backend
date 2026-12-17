package no.nav.bidrag.automatiskjobb.batch.validerberegning

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import no.nav.bidrag.automatiskjobb.batch.validerberegning.ValiderBeregningBatchReader.Companion.PARAM_FRA_VEDTAKSID
import no.nav.bidrag.automatiskjobb.batch.validerberegning.ValiderBeregningBatchReader.Companion.PARAM_FRA_VEDTAKSTIDSPUNKT
import no.nav.bidrag.automatiskjobb.batch.validerberegning.ValiderBeregningBatchReader.Companion.PARAM_MAKS_ANTALL
import no.nav.bidrag.automatiskjobb.batch.validerberegning.ValiderBeregningBatchReader.Companion.PARAM_VEDTAKSIDER
import no.nav.bidrag.automatiskjobb.consumer.BidragVedtakConsumer
import no.nav.bidrag.automatiskjobb.consumer.VedtaksiderForValideringAvLøpendeBidragResponse
import org.junit.jupiter.api.Test
import org.springframework.batch.core.job.JobExecution
import org.springframework.batch.core.job.JobInstance
import org.springframework.batch.core.job.parameters.JobParametersBuilder
import org.springframework.batch.core.step.StepExecution
import java.time.LocalDate

class ValiderBeregningBatchReaderTest {
    private val bidragVedtakConsumer: BidragVedtakConsumer = mockk()

    @Test
    fun `skal paginere gjennom vedtaksider fra bidrag-vedtak til tom side`() {
        // Given
        every {
            bidragVedtakConsumer.hentVedtaksiderForValideringAvLøpendeBidrag(0, 2)
        } returns VedtaksiderForValideringAvLøpendeBidragResponse(
            vedtaksider = listOf(10, 20),
            sistSkannetVedtaksid = 20,
        )
        every {
            bidragVedtakConsumer.hentVedtaksiderForValideringAvLøpendeBidrag(20, 2)
        } returns VedtaksiderForValideringAvLøpendeBidragResponse(
            vedtaksider = listOf(30),
            sistSkannetVedtaksid = 30,
            ferdig = true,
        )

        val reader = ValiderBeregningBatchReader(bidragVedtakConsumer, pageSize = 2)
        val params = JobParametersBuilder().addString(PARAM_FRA_VEDTAKSID, "0").toJobParameters()
        reader.beforeStep(StepExecution("validerStep", JobExecution(1L, JobInstance(1L, "validerJob"), params)))

        // When
        val lest = generateSequence { reader.read() }.toList()

        // Then
        lest shouldBe listOf(10, 20, 30)
    }

    @Test
    fun `skal stoppe etter maksAntall vedtaksider`() {
        // Given
        every {
            bidragVedtakConsumer.hentVedtaksiderForValideringAvLøpendeBidrag(0, 5)
        } returns VedtaksiderForValideringAvLøpendeBidragResponse(
            vedtaksider = listOf(1, 2, 3, 4, 5),
            sistSkannetVedtaksid = 5,
        )

        val reader = ValiderBeregningBatchReader(bidragVedtakConsumer, pageSize = 5)
        val params = JobParametersBuilder()
            .addString(PARAM_FRA_VEDTAKSID, "0")
            .addString(PARAM_MAKS_ANTALL, "2")
            .toJobParameters()
        reader.beforeStep(StepExecution("validerStep", JobExecution(1L, JobInstance(1L, "validerJob"), params)))

        // When
        val lest = generateSequence { reader.read() }.toList()

        // Then
        lest shouldBe listOf(1, 2)
    }

    @Test
    fun `skal fortsette når et scan-vindu ikke har kandidater`() {
        // Given
        every {
            bidragVedtakConsumer.hentVedtaksiderForValideringAvLøpendeBidrag(0, 10)
        } returns VedtaksiderForValideringAvLøpendeBidragResponse(
            sistSkannetVedtaksid = 10,
        )
        every {
            bidragVedtakConsumer.hentVedtaksiderForValideringAvLøpendeBidrag(10, 10)
        } returns VedtaksiderForValideringAvLøpendeBidragResponse(
            vedtaksider = listOf(15),
            sistSkannetVedtaksid = 20,
            ferdig = true,
        )

        val reader = ValiderBeregningBatchReader(bidragVedtakConsumer, pageSize = 10)
        reader.beforeStep(StepExecution("validerStep", JobExecution(1L, JobInstance(1L, "validerJob"), JobParametersBuilder().toJobParameters())))

        // When
        val lest = generateSequence { reader.read() }.toList()

        // Then
        lest shouldBe listOf(15)
    }

    @Test
    fun `skal videresende fraVedtakstidspunkt til bidrag-vedtak`() {
        // Given
        val fraVedtakstidspunkt = LocalDate.of(2026, 5, 1)
        every {
            bidragVedtakConsumer.hentVedtaksiderForValideringAvLøpendeBidrag(
                fraVedtaksid = 0,
                scanSize = 10,
                fraVedtakstidspunkt = fraVedtakstidspunkt,
            )
        } returns VedtaksiderForValideringAvLøpendeBidragResponse(ferdig = true)

        val reader = ValiderBeregningBatchReader(bidragVedtakConsumer, pageSize = 10)
        val params = JobParametersBuilder()
            .addString(PARAM_FRA_VEDTAKSTIDSPUNKT, fraVedtakstidspunkt.toString())
            .toJobParameters()
        reader.beforeStep(StepExecution("validerStep", JobExecution(1L, JobInstance(1L, "validerJob"), params)))

        // When
        val lest = generateSequence { reader.read() }.toList()

        // Then
        lest shouldBe emptyList()
    }

    @Test
    fun `skal lese eksplisitte vedtaksider uten å kalle bidrag-vedtak`() {
        // Given
        val reader = ValiderBeregningBatchReader(bidragVedtakConsumer, pageSize = 5)
        val params = JobParametersBuilder()
            .addString(PARAM_VEDTAKSIDER, "100, 200, 100")
            .toJobParameters()
        reader.beforeStep(StepExecution("validerStep", JobExecution(1L, JobInstance(1L, "validerJob"), params)))

        // When
        val lest = generateSequence { reader.read() }.toList()

        // Then
        lest shouldBe listOf(100, 200)
    }
}
