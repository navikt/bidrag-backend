package no.nav.bidrag.automatiskjobb.batch.validerberegning

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.automatiskjobb.batch.validerberegning.ValiderBeregningBatchReader.Companion.PARAM_FRA_VEDTAKSID
import no.nav.bidrag.automatiskjobb.batch.validerberegning.ValiderBeregningBatchReader.Companion.PARAM_FRA_VEDTAKSTIDSPUNKT
import no.nav.bidrag.automatiskjobb.batch.validerberegning.ValiderBeregningBatchReader.Companion.PARAM_MAKS_ANTALL
import no.nav.bidrag.automatiskjobb.batch.validerberegning.ValiderBeregningBatchReader.Companion.PARAM_SJEKK_PAA_NYTT
import no.nav.bidrag.automatiskjobb.batch.validerberegning.ValiderBeregningBatchReader.Companion.PARAM_VEDTAKSIDER
import no.nav.bidrag.automatiskjobb.persistence.repository.ValiderBeregningRepository
import org.springframework.batch.core.job.Job
import org.springframework.batch.core.job.parameters.JobParametersBuilder
import org.springframework.batch.core.launch.JobExecutionAlreadyRunningException
import org.springframework.batch.core.launch.JobOperator
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.util.UUID

private val log = KotlinLogging.logger {}

@Component
class ValiderBeregningBatch(
    @param:Qualifier("asyncJobLauncher") private val jobOperator: JobOperator,
    private val validerBeregningJob: Job,
    private val validerBeregningRepository: ValiderBeregningRepository,
) {
    fun start(
        fraVedtaksid: Int? = null,
        fraVedtakstidspunkt: LocalDate? = null,
        fortsettFraSiste: Boolean = false,
        sjekkPåNytt: Boolean = false,
        maksAntall: Int? = null,
        vedtaksider: String? = null,
    ) {
        val effektivFraVedtaksid =
            fraVedtaksid ?: if (fortsettFraSiste) validerBeregningRepository.finnHøyesteVedtaksid() else 0
        try {
            val builder = JobParametersBuilder()
                .addString(PARAM_FRA_VEDTAKSID, effektivFraVedtaksid.toString())
                .addString(PARAM_SJEKK_PAA_NYTT, sjekkPåNytt.toString())
                .addString("runId", UUID.randomUUID().toString())
            if (fraVedtakstidspunkt != null) {
                builder.addString(PARAM_FRA_VEDTAKSTIDSPUNKT, fraVedtakstidspunkt.toString())
            }
            if (maksAntall != null) {
                builder.addString(PARAM_MAKS_ANTALL, maksAntall.toString())
            }
            if (!vedtaksider.isNullOrBlank()) {
                builder.addString(PARAM_VEDTAKSIDER, vedtaksider)
            }
            jobOperator.start(validerBeregningJob, builder.toJobParameters())
        } catch (_: JobExecutionAlreadyRunningException) {
            log.warn { "Batch validerBeregningJob kjører allerede. Ignorerer ny forespørsel." }
        }
    }
}
