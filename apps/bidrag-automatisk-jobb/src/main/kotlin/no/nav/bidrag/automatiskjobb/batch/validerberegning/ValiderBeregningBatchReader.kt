package no.nav.bidrag.automatiskjobb.batch.validerberegning

import no.nav.bidrag.automatiskjobb.consumer.BidragVedtakConsumer
import org.springframework.batch.core.listener.StepExecutionListener
import org.springframework.batch.core.step.StepExecution
import org.springframework.batch.infrastructure.item.ItemReader
import java.time.LocalDate

class ValiderBeregningBatchReader(
    private val bidragVedtakConsumer: BidragVedtakConsumer,
    private val pageSize: Int = DEFAULT_PAGE_SIZE,
) : ItemReader<Int>,
    StepExecutionListener {
    private var sisteVedtaksid: Int = 0
    private var fraVedtakstidspunkt: LocalDate? = null
    private var maksAntall: Int? = null
    private var antallLest: Int = 0
    private var ferdig: Boolean = false
    private var eksplisitteVedtaksider: Iterator<Int>? = null
    private var side: Iterator<Int> = emptyList<Int>().iterator()

    override fun beforeStep(stepExecution: StepExecution) {
        val params = stepExecution.jobExecution.jobParameters
        sisteVedtaksid = params.getString(PARAM_FRA_VEDTAKSID)?.toIntOrNull() ?: 0
        fraVedtakstidspunkt = params.getString(PARAM_FRA_VEDTAKSTIDSPUNKT)?.let(LocalDate::parse)
        maksAntall = params.getString(PARAM_MAKS_ANTALL)?.toIntOrNull()
        antallLest = 0
        ferdig = false
        side = emptyList<Int>().iterator()

        val vedtaksiderParam = params.getString(PARAM_VEDTAKSIDER)
        eksplisitteVedtaksider = if (!vedtaksiderParam.isNullOrBlank()) {
            vedtaksiderParam
                .split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .distinct()
                .iterator()
        } else {
            null
        }
    }

    @Synchronized
    override fun read(): Int? {
        if (maksAntall != null && antallLest >= maksAntall!!) {
            return null
        }

        val eksplisitte = eksplisitteVedtaksider
        if (eksplisitte != null) {
            return if (eksplisitte.hasNext()) {
                antallLest++
                eksplisitte.next()
            } else {
                null
            }
        }

        if (ferdig) return null

        while (!side.hasNext() && !ferdig) {
            val respons = bidragVedtakConsumer.hentVedtaksiderForValideringAvLøpendeBidrag(
                fraVedtaksid = sisteVedtaksid,
                fraVedtakstidspunkt = fraVedtakstidspunkt,
                scanSize = pageSize,
            )
            if (respons.ferdig) {
                ferdig = true
                if (respons.vedtaksider.isEmpty()) return null
            } else {
                sisteVedtaksid = respons.sistSkannetVedtaksid
                    ?: throw IllegalStateException("Mangler sistSkannetVedtaksid for uferdig vedtaksskanning")
            }
            side = respons.vedtaksider.iterator()
        }

        return if (side.hasNext()) {
            antallLest++
            side.next()
        } else {
            null
        }
    }

    companion object {
        const val DEFAULT_PAGE_SIZE = 100
        const val PARAM_FRA_VEDTAKSID = "fraVedtaksid"
        const val PARAM_FRA_VEDTAKSTIDSPUNKT = "fraVedtakstidspunkt"
        const val PARAM_MAKS_ANTALL = "maksAntall"
        const val PARAM_VEDTAKSIDER = "vedtaksider"
        const val PARAM_SJEKK_PAA_NYTT = "sjekkPaaNytt"
    }
}
