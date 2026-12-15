package no.nav.bidrag.arbeidsflyt

import io.github.oshai.kotlinlogging.KotlinLogging
import net.javacrumbs.shedlock.core.LockProvider
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock
import no.nav.bidrag.arbeidsflyt.model.EndreOppgaveFeiletFunksjoneltException
import no.nav.bidrag.arbeidsflyt.model.HentPersonFeiletFunksjoneltException
import no.nav.bidrag.arbeidsflyt.model.OpprettOppgaveFeiletFunksjoneltException
import no.nav.bidrag.arbeidsflyt.service.PersistenceService
import no.nav.bidrag.commons.security.api.EnableSecurityConfiguration
import no.nav.bidrag.commons.service.AppContext
import no.nav.bidrag.commons.service.organisasjon.EnableSaksbehandlernavnProvider
import no.nav.bidrag.commons.unleash.EnableUnleashFeatures
import no.nav.bidrag.commons.util.IdentConsumer
import no.nav.bidrag.commons.util.IdentIkkeKjentIPdlException
import no.nav.bidrag.commons.util.secureLogger
import no.nav.bidrag.commons.web.config.RestOperationsAzure
import no.nav.bidrag.kafka.KafkaRetryListener
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Profile
import org.springframework.http.client.observation.DefaultClientRequestObservationConvention
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory
import org.springframework.kafka.core.ConsumerFactory
import org.springframework.kafka.listener.ContainerProperties
import org.springframework.kafka.listener.DefaultErrorHandler
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries
import org.springframework.retry.annotation.EnableRetry
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.util.backoff.FixedBackOff
import java.time.Duration
import javax.sql.DataSource

@Configuration
@EnableScheduling
@EnableRetry
@Import(RestOperationsAzure::class, AppContext::class, IdentConsumer::class)
@EnableSchedulerLock(defaultLockAtMostFor = "10m")
@EnableSaksbehandlernavnProvider
class HendelseConfiguration {
    companion object {
        @JvmStatic
        private val LOGGER = KotlinLogging.logger {}
    }

    @Bean
    fun lockProvider(dataSource: DataSource): LockProvider? = JdbcTemplateLockProvider(
        JdbcTemplateLockProvider.Configuration
            .builder()
            .withJdbcTemplate(JdbcTemplate(dataSource))
            .usingDbTime()
            .build(),
    )

    @Bean
    fun defaultErrorHandler(
        @Value($$"${KAFKA_MAX_RETRY:10}") maxRetries: Int,
        persistenceService: PersistenceService,
    ): DefaultErrorHandler? {
        LOGGER.info { "Init kafka errorhandler with exponential backoff and maxRetries=$maxRetries" }
        val backoffStrategy =
            if (maxRetries == 0) {
                FixedBackOff(0, 0)
            } else {
                run {
                    val strategy = ExponentialBackOffWithMaxRetries(maxRetries)
                    strategy.multiplier = 1.2
                    strategy.maxInterval = 60_000L // 1 min
                    strategy
                }
            }

        val errorHandler =
            DefaultErrorHandler({ rec: ConsumerRecord<*, *>, e: Exception? ->
                val key = rec.key()
                val value = rec.value()
                val offset = rec.offset()
                val topic = rec.topic()
                val partition = rec.partition()
                val errorMessage = "Håndtering av Kafka melding feilet. Nøkkel $key, partition $partition, topic $topic og offset $offset. Melding som feilet: $value"
                secureLogger.error(e) { errorMessage }
                // IdentIkkeKjentIPdlException håndteres eksplisitt: PDL gir samme svar ved et nytt forsøk, så meldingen skal ikke prøves på nytt.
                val ikkeRetryable =
                    e?.cause is OpprettOppgaveFeiletFunksjoneltException ||
                        e?.cause is EndreOppgaveFeiletFunksjoneltException ||
                        e?.cause is IdentIkkeKjentIPdlException
                val retryableException = !ikkeRetryable
                persistenceService.lagreDLQKafka(topic, key?.toString()?.replace("\u0000", ""), value?.toString() ?: "{}", retryableException)
            }, backoffStrategy)
        errorHandler.setRetryListeners(KafkaRetryListener())
        errorHandler.addNotRetryableExceptions(
            HentPersonFeiletFunksjoneltException::class.java,
            OpprettOppgaveFeiletFunksjoneltException::class.java,
            EndreOppgaveFeiletFunksjoneltException::class.java,
            IdentIkkeKjentIPdlException::class.java,
        )
        return errorHandler
    }

    @Bean
    fun oppgaveKafkaListenerContainerFactory(
        oppgaveConsumerFactory: ConsumerFactory<Long, String>,
        defaultErrorHandler: DefaultErrorHandler,
    ): ConcurrentKafkaListenerContainerFactory<Long, String> {
        val factory = ConcurrentKafkaListenerContainerFactory<Long, String>()
        factory.setConsumerFactory(oppgaveConsumerFactory)
        factory.containerProperties.ackMode = ContainerProperties.AckMode.RECORD
        // Retry consumer/listener even if authorization fails
        factory.setContainerCustomizer { container ->
            container.containerProperties.setAuthExceptionRetryInterval(Duration.ofSeconds(10L))
        }

        factory.setCommonErrorHandler(defaultErrorHandler)
        return factory
    }
}

@Configuration
@EnableSecurityConfiguration
class ArbeidsflytConfiguration {
    @Bean
    fun clientRequestObservationConvention() = DefaultClientRequestObservationConvention()
}

@EnableUnleashFeatures
@Profile("nais")
@Configuration
class UnleashConfiguration
