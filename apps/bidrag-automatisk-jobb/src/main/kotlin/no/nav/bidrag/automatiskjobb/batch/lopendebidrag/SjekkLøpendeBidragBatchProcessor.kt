package no.nav.bidrag.automatiskjobb.batch.lopendebidrag

import no.nav.bidrag.automatiskjobb.batch.lopendebidrag.SjekkLøpendeBidragBatchReader.Companion.PARAM_SJEKK_PAA_NYTT
import no.nav.bidrag.automatiskjobb.service.SjekkLøpendeBidragService
import org.springframework.batch.core.listener.StepExecutionListener
import org.springframework.batch.core.step.StepExecution
import org.springframework.batch.infrastructure.item.ItemProcessor
import org.springframework.stereotype.Component

@Component
class SjekkLøpendeBidragBatchProcessor(
    private val sjekkLøpendeBidragService: SjekkLøpendeBidragService,
) : ItemProcessor<Int, Unit>,
    StepExecutionListener {
    private var sjekkPåNytt: Boolean = false

    override fun beforeStep(stepExecution: StepExecution) {
        sjekkPåNytt = stepExecution.jobParameters.getString(PARAM_SJEKK_PAA_NYTT)?.toBoolean() ?: false
    }

    override fun process(vedtaksid: Int) {
        sjekkLøpendeBidragService.sjekkVedtak(vedtaksid = vedtaksid, sjekkPåNytt = sjekkPåNytt)
    }
}
