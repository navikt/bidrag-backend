package no.nav.bidrag.automatiskjobb.batch.lopendebidrag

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
class SjekkLøpendeBidragBatchConfiguration {
    @Bean
    fun sjekkLøpendeBidragBatchReader(
        bidragVedtakConsumer: BidragVedtakConsumer,
    ): SjekkLøpendeBidragBatchReader = SjekkLøpendeBidragBatchReader(bidragVedtakConsumer)

    @Bean
    fun sjekkLøpendeBidragJob(
        jobRepository: JobRepository,
        sjekkLøpendeBidragStep: Step,
        listener: BatchListener,
        sjekkLøpendeBidragBatchListener: SjekkLøpendeBidragBatchListener,
    ): Job = JobBuilder("sjekkLøpendeBidragJob", jobRepository)
        .listener(listener)
        .listener(sjekkLøpendeBidragBatchListener)
        .start(sjekkLøpendeBidragStep)
        .build()

    @Bean
    fun sjekkLøpendeBidragStep(
        jobRepository: JobRepository,
        transactionManager: PlatformTransactionManager,
        sjekkLøpendeBidragBatchReader: SjekkLøpendeBidragBatchReader,
        sjekkLøpendeBidragBatchProcessor: SjekkLøpendeBidragBatchProcessor,
    ): Step = StepBuilder("sjekkLøpendeBidragStep", jobRepository)
        .chunk<Int, Unit>(CHUNK_SIZE)
        .transactionManager(transactionManager)
        .reader(sjekkLøpendeBidragBatchReader)
        .processor(sjekkLøpendeBidragBatchProcessor)
        .writer { }
        .build()
}
