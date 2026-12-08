package no.nav.bidrag.automatiskjobb.batch.lopendebidrag

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.LøpendeBidragSjekkStatus
import no.nav.bidrag.automatiskjobb.persistence.repository.LøpendeBidragSjekkAvvikRepository
import no.nav.bidrag.automatiskjobb.persistence.repository.LøpendeBidragSjekkRepository
import no.nav.bidrag.commons.service.slack.SlackService
import org.springframework.batch.core.job.JobExecution
import org.springframework.batch.core.listener.JobExecutionListener
import org.springframework.stereotype.Component

private val log = KotlinLogging.logger {}

@Component
class SjekkLøpendeBidragBatchListener(
    private val sjekkRepository: LøpendeBidragSjekkRepository,
    private val avvikRepository: LøpendeBidragSjekkAvvikRepository,
    private val slackService: SlackService,
) : JobExecutionListener {
    override fun afterJob(jobExecution: JobExecution) {
        val antallOk = sjekkRepository.countByStatus(LøpendeBidragSjekkStatus.OK)
        val antallMedAvvik = sjekkRepository.countByStatus(LøpendeBidragSjekkStatus.AVVIK)
        val antallFeilet = sjekkRepository.countByStatus(LøpendeBidragSjekkStatus.FEILET)
        val antallAvvikPerioder = avvikRepository.count()
        val høyesteVedtaksid = sjekkRepository.finnHøyesteVedtaksid()
        val totaltSjekket = antallOk + antallMedAvvik + antallFeilet

        val oppsummering =
            "Sjekk løpende bidrag (${jobExecution.status}): " +
                "totalt sjekket=$totaltSjekket (OK=$antallOk, AVVIK=$antallMedAvvik, FEILET=$antallFeilet), " +
                "antall avviksperioder=$antallAvvikPerioder, høyeste vedtaksid=$høyesteVedtaksid"

        log.info { oppsummering }
        slackService.sendMelding(oppsummering)
    }
}
