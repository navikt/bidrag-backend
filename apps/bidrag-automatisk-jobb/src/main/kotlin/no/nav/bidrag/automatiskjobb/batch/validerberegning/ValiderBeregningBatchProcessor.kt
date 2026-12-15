package no.nav.bidrag.automatiskjobb.batch.validerberegning

import no.nav.bidrag.automatiskjobb.batch.validerberegning.ValiderBeregningBatchReader.Companion.PARAM_SJEKK_PAA_NYTT
import no.nav.bidrag.automatiskjobb.service.ValiderBeregningService
import org.springframework.batch.core.listener.StepExecutionListener
import org.springframework.batch.core.step.StepExecution
import org.springframework.batch.infrastructure.item.ItemProcessor
import org.springframework.stereotype.Component

@Component
class ValiderBeregningBatchProcessor(
    private val validerBeregningService: ValiderBeregningService,
) : ItemProcessor<Int, Unit>,
    StepExecutionListener {
    private var sjekkPåNytt: Boolean = false

    override fun beforeStep(stepExecution: StepExecution) {
        sjekkPåNytt = stepExecution.jobParameters.getString(PARAM_SJEKK_PAA_NYTT)?.toBoolean() ?: false
    }

    override fun process(vedtaksid: Int) {
        validerBeregningService.validerVedtak(vedtaksid = vedtaksid, sjekkPåNytt = sjekkPåNytt)
    }
}
