package no.nav.bidrag.arbeidsflyt.hendelse

import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.equalToJson
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.stubFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.verify
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import no.nav.bidrag.arbeidsflyt.UnleashFeatures
import no.nav.bidrag.arbeidsflyt.persistence.entity.DLQKafka
import no.nav.bidrag.arbeidsflyt.persistence.entity.Sak
import no.nav.bidrag.arbeidsflyt.service.BehandleSakHendelseService
import no.nav.bidrag.arbeidsflyt.utils.disableUnleashFeature
import no.nav.bidrag.arbeidsflyt.utils.enableUnleashFeature
import no.nav.bidrag.domene.enums.sak.Bidragssakstatus
import no.nav.bidrag.domene.enums.sak.Fogdårsak
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.enums.sak.Tilgangstype
import no.nav.bidrag.domene.organisasjon.Enhetsnummer
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.transport.sak.BidragssakDto
import no.nav.bidrag.transport.sak.FogdhistorikkDto
import no.nav.bidrag.transport.sak.SakHendelse
import no.nav.bidrag.transport.sak.SakKafkaHendelsestype
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.client.HttpServerErrorException
import java.io.File
import java.time.LocalDate

@Transactional(propagation = Propagation.NOT_SUPPORTED)
internal class SakHendelseTest : AbstractBehandleHendelseTest() {
    @Autowired
    lateinit var service: BehandleSakHendelseService

    @Autowired
    lateinit var scheduler: KafkaDLQRetryScheduler

    @Autowired
    lateinit var transactionManager: PlatformTransactionManager

    private val sak = BidragssakDto(
        eierfogd = Enhetsnummer("4806"),
        saksnummer = Saksnummer("1234567"),
        saksstatus = Bidragssakstatus.IN,
        kategori = Sakskategori.NASJONAL,
        opprettetDato = LocalDate.parse("2026-01-01"),
        levdeAdskilt = false,
        ukjentPart = false,
    )
    private val hendelse = SakHendelse(sak.saksnummer, SakKafkaHendelsestype.ENDRING)

    @BeforeEach
    fun settOppSak() {
        stubHentSak(sak)
        stubFor(post(FLYTT_URL).willReturn(aResponse().withStatus(204)))
        testDataGenerator.opprettSak("1234567", "4833")
        enableUnleashFeature(UnleashFeatures.FLYTT_OPPGAVER_VED_ENHETSBYTTE)
    }

    @Nested
    inner class Flytting {
        @Test
        fun `skal be bidrag-oppgave flytte oppgavene fra forrige eierfogd`() {
            service.behandleHendelse(hendelse)

            verify(
                1,
                postRequestedFor(urlEqualTo(FLYTT_URL))
                    .withRequestBody(equalToJson(File(KONTRAKT_BIDRAG_OPPGAVE).readText())),
            )
            lagretSak().eierfogd shouldBe "4806"
            lagretSak().flytterFraEierfogder shouldBe emptySet()
        }

        @Test
        fun `skal bare lagre eierfogd når flagget er av`() {
            disableUnleashFeature(UnleashFeatures.FLYTT_OPPGAVER_VED_ENHETSBYTTE)

            service.behandleHendelse(hendelse)

            verify(0, postRequestedFor(urlEqualTo(FLYTT_URL)))
            lagretSak().eierfogd shouldBe "4806"
        }

        @Test
        fun `skal bruke fogdhistorikk når saken ikke er lagret`() {
            testDataGenerator.sakRepository.deleteAll()
            stubFogdhistorikk(
                listOf(
                    eier(1, "4802", LocalDate.now().minusYears(1)),
                    eier(2, "4833", LocalDate.now()),
                    eier(3, "4806", null),
                ),
            )

            service.behandleHendelse(hendelse)

            verify(1, postRequestedFor(urlEqualTo(FLYTT_URL)).withRequestBody(matchingJsonPath("$.fraEnheter[0]", equalTo("4833"))))
            lagretSak().eierfogd shouldBe "4806"
        }

        @Test
        fun `skal ikke flytte når saken ikke er lagret og eierfogd ikke er endret nylig`() {
            testDataGenerator.sakRepository.deleteAll()
            stubFogdhistorikk(
                listOf(
                    eier(1, "4833", LocalDate.now().minusYears(1)),
                    eier(2, "4806", null),
                ),
            )

            service.behandleHendelse(hendelse)

            verify(0, postRequestedFor(urlEqualTo(FLYTT_URL)))
            lagretSak().eierfogd shouldBe "4806"
        }

        @Test
        fun `skal ikke flytte oppgaver når saken er flyttet tilbake`() {
            stubHentSak(sak.copy(eierfogd = Enhetsnummer("4833")))

            service.behandleHendelse(hendelse)

            verify(0, postRequestedFor(urlEqualTo(FLYTT_URL)))
        }

        @Test
        fun `skal beholde ventende fra-enheter når flyttingen feiler`() {
            stubFor(post(FLYTT_URL).willReturn(aResponse().withStatus(500)))

            shouldThrow<HttpServerErrorException> { service.behandleHendelse(hendelse) }

            lagretSak().eierfogd shouldBe "4806"
            lagretSak().flytterFraEierfogder shouldBe setOf("4833")
        }
    }

    @Nested
    inner class AvbruttFlytting {
        @BeforeEach
        fun lagreAvbruttFlytting() {
            testDataGenerator.sakRepository.deleteAll()
            testDataGenerator.sakRepository.save(Sak(saksnummer = "1234567", eierfogd = "4806", flytterFraEierfogder = setOf("4833")))
        }

        @Test
        fun `skal flytte fra alle ventende enheter når flytting er avbrutt`() {
            stubHentSak(sak.copy(eierfogd = Enhetsnummer("4802")))

            service.behandleHendelse(hendelse)

            verify(
                1,
                postRequestedFor(urlEqualTo(FLYTT_URL))
                    .withRequestBody(equalToJson("""{"saksnummer":"1234567","fraEnheter":["4833","4806"],"tilEnhet":"4802"}""", true, false)),
            )
            lagretSak().eierfogd shouldBe "4802"
            lagretSak().flytterFraEierfogder shouldBe emptySet()
        }

        @Test
        fun `skal flytte oppgaver tilbake når avbrutt flytting går tilbake til forrige eierfogd`() {
            stubHentSak(sak.copy(eierfogd = Enhetsnummer("4833")))

            service.behandleHendelse(hendelse)

            verify(
                1,
                postRequestedFor(urlEqualTo(FLYTT_URL))
                    .withRequestBody(equalToJson("""{"saksnummer":"1234567","fraEnheter":["4806"],"tilEnhet":"4833"}""")),
            )
            lagretSak().eierfogd shouldBe "4833"
            lagretSak().flytterFraEierfogder shouldBe emptySet()
        }
    }

    @Nested
    inner class ReprosesseringFraDLQ {
        @BeforeEach
        fun opprettDLQMelding() {
            testDataGenerator.opprettDLQMelding(
                DLQKafka(
                    messageKey = "1234567",
                    topicName = "topic_sak",
                    payload = objectMapper.writeValueAsString(hendelse),
                    retry = true,
                ),
            )
        }

        @Test
        fun `skal reprosessere sakshendelse fra DLQ`() {
            scheduler.processMessages()

            testDataGenerator.hentDlKafka() shouldBe emptyList()
            verify(1, postRequestedFor(urlEqualTo(FLYTT_URL)))
        }

        @Test
        fun `skal beholde påbegynt flytting når DLQ-batchen rulles tilbake`() {
            stubFor(post(FLYTT_URL).willReturn(aResponse().withStatus(500)))

            TransactionTemplate(transactionManager).executeWithoutResult {
                scheduler.processMessages()
                it.setRollbackOnly()
            }

            lagretSak().eierfogd shouldBe "4806"
            lagretSak().flytterFraEierfogder shouldBe setOf("4833")
        }
    }

    private fun lagretSak() = testDataGenerator.hentSak("1234567")!!

    private fun eier(tilgangId: Int, enhetsnummer: String, tilgangTomDato: LocalDate?) = FogdhistorikkDto(
        tilgangId = tilgangId,
        enhetsnummer = enhetsnummer,
        tilgangFomDato = LocalDate.parse("2020-01-01"),
        tilgangTomDato = tilgangTomDato,
        arsak = Fogdårsak.EIER,
        type = Tilgangstype.EIER,
    )

    private fun stubFogdhistorikk(historikk: List<FogdhistorikkDto>) {
        stubFor(
            get("/sak/sak/1234567/fogdhistorikk").willReturn(
                aResponse()
                    .withHeader("Content-Type", "application/json")
                    .withBody(objectMapper.writeValueAsString(historikk)),
            ),
        )
    }

    private companion object {
        const val FLYTT_URL = "/bidrag-oppgave/api/oppgaver/enhetsbytte"
        const val KONTRAKT_BIDRAG_OPPGAVE = "../bidrag-oppgave/src/test/resources/kontrakt/flytt-oppgaver-ved-enhetsbytte.json"
    }
}
