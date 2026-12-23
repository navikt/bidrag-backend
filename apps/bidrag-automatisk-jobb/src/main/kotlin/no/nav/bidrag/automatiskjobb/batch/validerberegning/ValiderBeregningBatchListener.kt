package no.nav.bidrag.automatiskjobb.batch.validerberegning

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.ValiderBeregningStatus
import no.nav.bidrag.automatiskjobb.persistence.repository.ValiderBeregningRepository
import no.nav.bidrag.commons.service.slack.SlackService
import org.springframework.batch.core.job.JobExecution
import org.springframework.batch.core.listener.JobExecutionListener
import org.springframework.stereotype.Component

private val log = KotlinLogging.logger {}

@Component
class ValiderBeregningBatchListener(
    private val validerBeregningRepository: ValiderBeregningRepository,
    private val slackService: SlackService,
) : JobExecutionListener {
    override fun afterJob(jobExecution: JobExecution) {
        val antallOk = validerBeregningRepository.countByStatus(ValiderBeregningStatus.OK)
        val antallMedAvvik = validerBeregningRepository.countByStatus(ValiderBeregningStatus.AVVIK)
        val antallFeilet = validerBeregningRepository.countByStatus(ValiderBeregningStatus.FEILET)
        val høyesteVedtaksid = validerBeregningRepository.finnHøyesteVedtaksid()
        val totaltValidert = antallOk + antallMedAvvik + antallFeilet

        val oppsummering =
            """
            Validering av beregning kjørt ferdig:
            • Totalt validert: $totaltValidert
            • OK: $antallOk
            • AVVIK: $antallMedAvvik
            • FEILET: $antallFeilet
            • Siste sjekket vedtaksid: $høyesteVedtaksid
            """.trimIndent()

        log.info { oppsummering }
        slackService.sendMelding(oppsummering)
    }
}
