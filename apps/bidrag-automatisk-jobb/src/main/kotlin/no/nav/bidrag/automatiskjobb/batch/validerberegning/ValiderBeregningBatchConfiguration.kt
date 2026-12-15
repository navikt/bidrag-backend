package no.nav.bidrag.automatiskjobb.batch.validerberegning

import no.nav.bidrag.automatiskjobb.batch.utils.BatchConfiguration.Companion.CHUNK_SIZE
import no.nav.bidrag.automatiskjobb.batch.utils.varsling.BatchListener
import no.nav.bidrag.automatiskjobb.consumer.BidragVedtakConsumer
import org.springframework.batch.core.job.Job
import org.springframework.batch.core.job.builder.JobBuilder
import org.springframework.batch.core.repository.JobRepository
import org.springframework.batch.core.step.Step
import org.springframework.batch.core.step.builder.StepBuilder
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.transaction.PlatformTransactionManager

@Configuration
class ValiderBeregningBatchConfiguration {
    @Bean
    fun validerBeregningBatchReader(
        bidragVedtakConsumer: BidragVedtakConsumer,
    ): ValiderBeregningBatchReader = ValiderBeregningBatchReader(bidragVedtakConsumer)

    @Bean
    fun validerBeregningJob(
        jobRepository: JobRepository,
        validerBeregningStep: Step,
        listener: BatchListener,
        validerBeregningBatchListener: ValiderBeregningBatchListener,
    ): Job = JobBuilder("validerBeregningJob", jobRepository)
        .listener(listener)
        .listener(validerBeregningBatchListener)
        .start(validerBeregningStep)
        .build()

    @Bean
    fun validerBeregningStep(
        jobRepository: JobRepository,
        transactionManager: PlatformTransactionManager,
        validerBeregningBatchReader: ValiderBeregningBatchReader,
        validerBeregningBatchProcessor: ValiderBeregningBatchProcessor,
    ): Step = StepBuilder("validerBeregningStep", jobRepository)
        .chunk<Int, Unit>(CHUNK_SIZE)
        .transactionManager(transactionManager)
        .reader(validerBeregningBatchReader)
        .processor(validerBeregningBatchProcessor)
        .writer { }
        .build()
}
