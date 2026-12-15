package no.nav.bidrag.automatiskjobb.batch.lopendebidrag

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.automatiskjobb.batch.lopendebidrag.SjekkLøpendeBidragBatchReader.Companion.PARAM_FRA_VEDTAKSID
import no.nav.bidrag.automatiskjobb.batch.lopendebidrag.SjekkLøpendeBidragBatchReader.Companion.PARAM_MAKS_ANTALL
import no.nav.bidrag.automatiskjobb.batch.lopendebidrag.SjekkLøpendeBidragBatchReader.Companion.PARAM_SJEKK_PAA_NYTT
import no.nav.bidrag.automatiskjobb.batch.lopendebidrag.SjekkLøpendeBidragBatchReader.Companion.PARAM_VEDTAKSIDER
import no.nav.bidrag.automatiskjobb.persistence.repository.LøpendeBidragSjekkRepository
import org.springframework.batch.core.job.Job
import org.springframework.batch.core.job.parameters.JobParametersBuilder
import org.springframework.batch.core.launch.JobExecutionAlreadyRunningException
import org.springframework.batch.core.launch.JobOperator
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Component
import java.util.UUID

private val log = KotlinLogging.logger {}

@Component
class SjekkLøpendeBidragBatch(
    @param:Qualifier("asyncJobLauncher") private val jobOperator: JobOperator,
    private val sjekkLøpendeBidragJob: Job,
    private val sjekkRepository: LøpendeBidragSjekkRepository,
) {
    fun start(
        fraVedtaksid: Int? = null,
        fortsettFraSiste: Boolean = false,
        sjekkPåNytt: Boolean = false,
        maksAntall: Int? = null,
        vedtaksider: String? = null,
    ) {
        val effektivFraVedtaksid = fraVedtaksid ?: if (fortsettFraSiste) sjekkRepository.finnHøyesteVedtaksid() else 0
        try {
            val builder = JobParametersBuilder()
                .addString(PARAM_FRA_VEDTAKSID, effektivFraVedtaksid.toString())
                .addString(PARAM_SJEKK_PAA_NYTT, sjekkPåNytt.toString())
                .addString("runId", UUID.randomUUID().toString())
            if (maksAntall != null) {
                builder.addString(PARAM_MAKS_ANTALL, maksAntall.toString())
            }
            if (!vedtaksider.isNullOrBlank()) {
                builder.addString(PARAM_VEDTAKSIDER, vedtaksider)
            }
            jobOperator.start(sjekkLøpendeBidragJob, builder.toJobParameters())
        } catch (_: JobExecutionAlreadyRunningException) {
            log.warn { "Batch sjekkLøpendeBidragJob kjører allerede. Ignorerer ny forespørsel." }
        }
    }
}
