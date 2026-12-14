package no.nav.bidrag.grunnlag.controller

import com.github.tomakehurst.wiremock.client.WireMock
import io.kotest.matchers.shouldBe
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.grunnlag.BidragGrunnlag
import no.nav.bidrag.grunnlag.hendelse.schedule.valuta.HentValutaScheduler
import no.nav.bidrag.grunnlag.service.HentHistoriskeValutakurserService
import no.nav.bidrag.grunnlag.service.ValutakursgrunnlagService
import no.nav.bidrag.transport.grunnlag.ValutakursgrunnlagDto
import no.nav.security.mock.oauth2.MockOAuth2Server
import no.nav.security.token.support.spring.test.EnableMockOAuth2Server
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.springframework.aop.support.AopUtils
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.resttestclient.TestRestTemplate
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.wiremock.spring.ConfigureWireMock
import org.wiremock.spring.EnableWireMock
import java.math.BigDecimal

@SpringBootTest(classes = [BidragGrunnlag::class], webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@EnableMockOAuth2Server
@EnableWireMock(ConfigureWireMock(name = "my-service", port = 0))
class AdministrasjonstilgangIntegrationTest {
    private val client = TestRestTemplate()

    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var oauth: MockOAuth2Server

    @Autowired
    private lateinit var controller: ValutakursgrunnlagController

    @Value("\${wiremock.server.port}")
    private var wiremockPort: Int = 0

    @MockitoBean
    private lateinit var service: ValutakursgrunnlagService

    @MockitoBean
    private lateinit var historikk: HentHistoriskeValutakurserService

    @MockitoBean
    private lateinit var scheduler: HentValutaScheduler

    private val endepunkter = listOf(
        Triple(HttpMethod.POST, "/valutakursgrunnlag/innhentinger", """{"valutakode":"USD","gyldigFra":"2025-07-01"}"""),
        Triple(HttpMethod.POST, "/valutakursgrunnlag/historisk", """{"fra":"2025-01-01","til":"2025-07-01"}"""),
        Triple(HttpMethod.POST, "/valutakursgrunnlag/planlagt-innhenting?aar=2025&maaned=7", null),
        Triple(HttpMethod.PUT, "/valutakursgrunnlag/1/kurs", """{"kurs":11}"""),
    )

    @BeforeEach
    fun oppsett() {
        WireMock("localhost", wiremockPort).resetMappings()
        Mockito.clearInvocations(service, historikk, scheduler)
    }

    @Test
    fun `skal håndheve annotasjonen fra produksjonskonfigurasjonen for alle skriveendepunktene`() {
        AopUtils.isAopProxy(controller) shouldBe true
        svarFraTilgangskontroll(200, administrasjon = true)
        val grunnlag = ValutakursgrunnlagDto(kurs = BigDecimal("11"), multiplikator = 0, basisvaluta = Valutakode.USD)
        Mockito.`when`(service.innhent(any(), any())).thenReturn(grunnlag)
        Mockito.`when`(service.overstyr(any(), any())).thenReturn(grunnlag)
        Mockito.`when`(historikk.hentHistoriskeValutakurser(any(), any())).thenReturn(emptyList())
        val token = brukertoken()

        kallAlle(token) shouldBe listOf(200, 200, 200, 200)

        Mockito.verify(service).innhent(any(), any())
        Mockito.verify(service).overstyr(any(), any())
        Mockito.verify(historikk).hentHistoriskeValutakurser(any(), any())
        Mockito.verify(scheduler).hentValutakurs(any(), any())
        WireMock("localhost", wiremockPort).verifyThat(
            4,
            WireMock.postRequestedFor(WireMock.urlEqualTo("/tilgangskontroll/v2/api/tilgang/brukertilganger"))
                .withHeader(HttpHeaders.AUTHORIZATION, WireMock.matching("Bearer .+")),
        )
    }

    @ParameterizedTest
    @ValueSource(ints = [200, 500])
    fun `skal stoppe alle skriveendepunkter ved manglende admin eller teknisk feil`(status: Int) {
        svarFraTilgangskontroll(status, administrasjon = false)

        kallAlle(brukertoken()) shouldBe List(4) { if (status == 200) 403 else 503 }

        Mockito.verifyNoInteractions(service, historikk, scheduler)
    }

    @Test
    fun `skal avvise maskintoken uten kall til tilgangskontroll`() {
        val token = oauth.issueToken(
            issuerId = "aad",
            subject = "maskin",
            audience = "aud-localhost",
            claims = mapOf("oid" to "maskin", "roles" to listOf("access_as_application")),
        ).serialize()

        kallAlle(token) shouldBe List(4) { 403 }

        Mockito.verifyNoInteractions(service, historikk, scheduler)
        ingenTilgangsoppslag()
    }

    @Test
    fun `skal avvise gyldig token uten saksbehandlerident uten tilgangsoppslag`() {
        val token = oauth.issueToken(
            issuerId = "aad",
            subject = "bruker",
            audience = "aud-localhost",
            claims = mapOf("oid" to "objekt", "preferred_username" to "test@example.invalid"),
        ).serialize()

        kallAlle(token) shouldBe List(4) { 403 }

        Mockito.verifyNoInteractions(service, historikk, scheduler)
        ingenTilgangsoppslag()
    }

    @Test
    fun `skal avvise manglende og ugyldige token før annotert metode`() {
        kallAlle(null) shouldBe List(4) { 401 }
        kallAlle("ugyldig-token") shouldBe List(4) { 401 }
        val feilAudience = oauth.issueToken(issuerId = "aad", audience = "feil-audience").serialize()
        kallAlle(feilAudience) shouldBe List(4) { 401 }

        Mockito.verifyNoInteractions(service, historikk, scheduler)
        ingenTilgangsoppslag()
    }

    private fun brukertoken() = oauth.issueToken(
        issuerId = "aad",
        subject = "bruker",
        audience = "aud-localhost",
        claims = mapOf("oid" to "objekt", "NAVident" to "Z999999", "preferred_username" to "test@example.invalid"),
    ).serialize()

    private fun kallAlle(token: String?): List<Int> = endepunkter.map { (method, path, body) ->
        val headers = HttpHeaders().apply {
            contentType = MediaType.APPLICATION_JSON
            if (token != null) setBearerAuth(token)
        }
        client.exchange("http://localhost:$port$path", method, HttpEntity(body, headers), String::class.java).statusCode.value()
    }

    private fun svarFraTilgangskontroll(status: Int, administrasjon: Boolean) {
        WireMock("localhost", wiremockPort).register(
            WireMock.post(WireMock.urlEqualTo("/tilgangskontroll/v2/api/tilgang/brukertilganger"))
                .willReturn(
                    WireMock.aResponse().withStatus(status).withHeader("Content-Type", "application/json")
                        .withBody(
                            """{"bisysTilgang":false,"utlandTilgang":false,"leseSakTilgang":false,"behandleSakTilgang":false,
                              |"foreldreskapTilgang":false,"administrasjonTilgang":$administrasjon,"behandlingstemaer":[]}
                            """.trimMargin(),
                        ),
                ),
        )
    }

    private fun ingenTilgangsoppslag() {
        WireMock("localhost", wiremockPort).verifyThat(
            0,
            WireMock.postRequestedFor(WireMock.urlEqualTo("/tilgangskontroll/v2/api/tilgang/brukertilganger")),
        )
    }
}
