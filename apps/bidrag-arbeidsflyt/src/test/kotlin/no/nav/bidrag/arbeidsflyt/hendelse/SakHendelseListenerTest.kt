package no.nav.bidrag.arbeidsflyt.hendelse

import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.stubFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.verify
import io.kotest.matchers.nulls.shouldNotBeNull
import no.nav.bidrag.arbeidsflyt.UnleashFeatures
import no.nav.bidrag.arbeidsflyt.utils.enableUnleashFeature
import no.nav.bidrag.domene.enums.sak.Bidragssakstatus
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.organisasjon.Enhetsnummer
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.transport.sak.BidragssakDto
import no.nav.bidrag.transport.sak.SakHendelse
import no.nav.bidrag.transport.sak.SakKafkaHendelsestype
import org.apache.kafka.clients.producer.ProducerRecord
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.Test
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDate

@Transactional(propagation = Propagation.NOT_SUPPORTED)
internal class SakHendelseListenerTest : AbstractKafkaHendelseTest() {
    companion object {
        @JvmStatic
        @DynamicPropertySource
        fun postgresProperties(registry: DynamicPropertyRegistry) = BehandlingRepositoryPostgresTest.postgresProperties(registry)

        private const val FLYTT_URL = "/bidrag-oppgave/api/oppgaver/enhetsbytte"
        private const val FLYTT_BBM_URL = "/bbm/api/beregning/enhetsbytte"
        private const val FLYTT_BEHANDLINGER_URL = "/behandling/api/v2/behandling/enhetsbytte"
    }

    @Test
    fun `skal behandle sakshendelse fra Kafka og flytte oppgaver`() {
        val sak = BidragssakDto(
            eierfogd = Enhetsnummer("4806"),
            saksnummer = Saksnummer("1234567"),
            saksstatus = Bidragssakstatus.IN,
            kategori = Sakskategori.NASJONAL,
            opprettetDato = LocalDate.parse("2026-01-01"),
            levdeAdskilt = false,
            ukjentPart = false,
        )
        stubHentSak(sak)
        testDataGenerator.opprettSak("1234567", "4833")
        enableUnleashFeature(UnleashFeatures.FLYTT_OPPGAVER_VED_ENHETSBYTTE)
        stubFor(post(FLYTT_BBM_URL).willReturn(aResponse().withStatus(204)))
        stubFor(post(FLYTT_BEHANDLINGER_URL).willReturn(aResponse().withStatus(204)))
        stubFor(post(FLYTT_URL).willReturn(aResponse().withStatus(204)))
        val hendelse = SakHendelse(sak.saksnummer, SakKafkaHendelsestype.ENDRING)

        configureProducer().shouldNotBeNull().use { producer ->
            producer.send(ProducerRecord("topic_sak", "1234567", objectMapper.writeValueAsString(hendelse))).get()
        }

        await().atMost(Duration.ofSeconds(15)).untilAsserted {
            verify(1, postRequestedFor(urlEqualTo(FLYTT_URL)))
        }
    }
}
