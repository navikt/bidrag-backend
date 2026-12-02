package no.nav.bidrag.grunnlag.consumer

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import no.nav.bidrag.commons.security.utils.TokenUtils
import no.nav.bidrag.commons.tilgang.Administrasjonstilgangskontroll
import no.nav.bidrag.commons.util.CustomJacksonHttpMessageConverter
import no.nav.bidrag.grunnlag.aop.DefaultExceptionHandler
import no.nav.bidrag.transport.felles.commonObjectmapper
import no.nav.security.token.support.client.core.OAuth2ClientException
import no.nav.security.token.support.core.context.TokenValidationContext
import no.nav.security.token.support.core.jwt.JwtTokenClaims
import no.nav.security.token.support.spring.SpringTokenValidationContextHolder
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.slf4j.LoggerFactory
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestTemplate
import org.springframework.web.server.ResponseStatusException
import java.net.SocketTimeoutException
import java.net.URI

class AdministrasjonstilgangskontrollTest {
    private val restTemplate = RestTemplate(listOf(CustomJacksonHttpMessageConverter(commonObjectmapper)))
    private val server = MockRestServiceServer.bindTo(restTemplate).build()
    private val consumer = Administrasjonstilgangskontroll(restTemplate, URI("https://tilgangskontroll.example"))
    private val kontekst = mockk<TokenValidationContext>()
    private val claims = mockk<JwtTokenClaims>()
    private val endepunkt = "https://tilgangskontroll.example/v2/api/tilgang/brukertilganger"
    private val logger = LoggerFactory.getLogger(Administrasjonstilgangskontroll::class.java) as Logger
    private val opprinneligLoggnivaa = logger.level
    private val logg = ListAppender<ILoggingEvent>()

    @BeforeEach
    fun oppsett() {
        logger.level = Level.WARN
        logg.start()
        logger.addAppender(logg)
        mockkConstructor(SpringTokenValidationContextHolder::class)
        mockkStatic(TokenUtils::class)
        every { anyConstructed<SpringTokenValidationContextHolder>().getTokenValidationContext() } returns kontekst
        every { kontekst.hasValidToken() } returns true
        every { kontekst.hasTokenFor("aad") } returns true
        every { kontekst.getClaims("aad") } returns claims
        every { TokenUtils.erApplikasjonsbruker() } returns false
        every { claims.getStringClaim("NAVident") } returns "Z999999"
        every { claims.getStringClaim("preferred_username") } returns "test@example.invalid"
        every { claims.getStringClaim("sub") } returns "bruker-subjekt"
        every { claims.getStringClaim("oid") } returns "bruker-objekt"
    }

    @AfterEach
    fun ryddOpp() {
        logger.detachAppender(logg)
        logger.level = opprinneligLoggnivaa
        logg.stop()
        unmockkAll()
        server.verify()
    }

    @Test
    fun `skal tillate administrator fra tilgangskontroll`() {
        server.expect(requestTo(endepunkt)).andExpect(method(HttpMethod.POST))
            .andRespond(withSuccess(brukertilganger(true), MediaType.APPLICATION_JSON))

        consumer.krevAdministrasjonstilgang()
    }

    @Test
    fun `skal avvise bruker uten administrasjonstilgang`() {
        server.expect(requestTo(endepunkt))
            .andRespond(withSuccess(brukertilganger(false), MediaType.APPLICATION_JSON))

        assertThrows<ResponseStatusException> { consumer.krevAdministrasjonstilgang() }
            .statusCode shouldBe HttpStatus.FORBIDDEN
    }

    @Test
    fun `skal avvise applikasjonsbruker uten kall til tilgangskontroll`() {
        every { TokenUtils.erApplikasjonsbruker() } returns true

        assertThrows<ResponseStatusException> { consumer.krevAdministrasjonstilgang() }
            .statusCode shouldBe HttpStatus.FORBIDDEN
    }

    @Test
    fun `skal avvise token med identisk sub og oid uten kall til tilgangskontroll`() {
        every { claims.getStringClaim("sub") } returns "bruker-objekt"

        assertThrows<ResponseStatusException> { consumer.krevAdministrasjonstilgang() }
            .statusCode shouldBe HttpStatus.FORBIDDEN
    }

    @ParameterizedTest
    @ValueSource(strings = ["NAVident", "preferred_username", "sub", "oid"])
    fun `skal kreve brukerclaims uten kall til tilgangskontroll`(claim: String) {
        every { claims.getStringClaim(claim) } returns " "

        assertThrows<ResponseStatusException> { consumer.krevAdministrasjonstilgang() }
            .statusCode shouldBe HttpStatus.FORBIDDEN
    }

    @Test
    fun `skal avvise annen utsteder uten kall til tilgangskontroll`() {
        every { kontekst.hasTokenFor("aad") } returns false

        assertThrows<ResponseStatusException> { consumer.krevAdministrasjonstilgang() }
            .statusCode shouldBe HttpStatus.FORBIDDEN
    }

    @Test
    fun `skal avvise manglende validert token uten kall til tilgangskontroll`() {
        every { kontekst.hasValidToken() } returns false

        assertThrows<ResponseStatusException> { consumer.krevAdministrasjonstilgang() }
            .statusCode shouldBe HttpStatus.FORBIDDEN
    }

    @Test
    fun `skal avvise feil ved tokenklassifisering uten å eksponere detaljer`() {
        every { TokenUtils.erApplikasjonsbruker() } throws IllegalStateException("sensitive tokendetaljer")

        val feil = assertThrows<ResponseStatusException> { consumer.krevAdministrasjonstilgang() }

        feil.statusCode shouldBe HttpStatus.FORBIDDEN
        feil.reason shouldBe "Krever administrasjonstilgang for innlogget bruker"
        feil.cause shouldBe null
    }

    @Test
    fun `skal sanitere feil ved klientregistrering og tokenuthenting`() {
        restTemplate.interceptors.add { _, _, _ ->
            throw IllegalStateException("sensitive konfigurasjonsdetaljer")
        }

        val feil = assertThrows<ResponseStatusException> { consumer.krevAdministrasjonstilgang() }

        feil.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
        feil.reason shouldBe "Kunne ikke hente brukertilganger"
        feil.cause shouldBe null
        val melding = logg.list.single().formattedMessage
        melding shouldContain "kategori=KLIENTKONFIGURASJON"
        melding shouldContain "exceptionTyper=IllegalStateException"
        melding shouldNotContain "sensitive konfigurasjonsdetaljer"
        logg.list.single().throwableProxy shouldBe null
    }

    @ParameterizedTest
    @ValueSource(strings = ["Received 400 BAD_REQUEST from https://entra.example", "Error response from token endpoint: 400"])
    fun `skal logge status og bare avgrensede Entra-koder fra tokenfeil`(tokenmelding: String) {
        restTemplate.interceptors.add { _, _, _ ->
            throw OAuth2ClientException(
                tokenmelding,
                IllegalStateException("AADSTS65001: sensitive detaljer\nBearer sensitiv-token AADSTS123456789012"),
            )
        }

        val feil = assertThrows<ResponseStatusException> { consumer.krevAdministrasjonstilgang() }

        feil.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
        feil.reason shouldBe "Kunne ikke hente brukertilganger"
        feil.cause shouldBe null
        val hendelse = logg.list.single()
        hendelse.formattedMessage shouldContain "kategori=TOKENUTHENTING"
        hendelse.formattedMessage shouldContain "exceptionTyper=OAuth2ClientException,IllegalStateException"
        hendelse.formattedMessage shouldContain "httpStatus=400"
        hendelse.formattedMessage shouldContain "entraFeilkoder=AADSTS65001"
        hendelse.formattedMessage shouldNotContain "sensitive detaljer"
        hendelse.formattedMessage shouldNotContain "sensitiv-token"
        hendelse.formattedMessage shouldNotContain "AADSTS123456789012"
        hendelse.formattedMessage shouldNotContain "\n"
        hendelse.throwableProxy shouldBe null
    }

    @Test
    fun `skal sanitere feil fra OBO-tokenendepunktet`() {
        restTemplate.interceptors.add { _, _, _ ->
            throw OAuth2ClientException("sensitive detaljer fra tokenendepunkt")
        }

        val feil = assertThrows<ResponseStatusException> { consumer.krevAdministrasjonstilgang() }

        feil.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
        feil.reason shouldBe "Kunne ikke hente brukertilganger"
        feil.cause shouldBe null
        logg.list.single().formattedMessage shouldContain "httpStatus=ukjent, entraFeilkoder=ukjent"
        logg.list.single().formattedMessage shouldNotContain "sensitive detaljer fra tokenendepunkt"
    }

    @ParameterizedTest
    @ValueSource(ints = [401, 403, 500])
    fun `skal skille tekniske feil fra tilgangsavslag uten å eksponere svarinnhold`(status: Int) {
        server.expect(requestTo(endepunkt))
            .andRespond(withStatus(HttpStatus.valueOf(status)).body("sensitivt-downstream-innhold"))

        val feil = assertThrows<ResponseStatusException> { consumer.krevAdministrasjonstilgang() }

        feil.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
        feil.reason shouldBe "Kunne ikke hente brukertilganger"
        feil.cause shouldBe null
        val respons = DefaultExceptionHandler().handleResponseStatusExceptions(feil)
        respons.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
        respons.toString().contains("sensitivt-downstream-innhold") shouldBe false
        val hendelse = logg.list.single()
        hendelse.formattedMessage shouldContain "kategori=HTTP_KALL"
        hendelse.formattedMessage shouldContain "httpStatus=$status"
        hendelse.formattedMessage shouldNotContain "sensitivt-downstream-innhold"
        hendelse.throwableProxy shouldBe null
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "ugyldig-json", "{}"])
    fun `skal avvise tom eller ugyldig respons`(body: String) {
        server.expect(requestTo(endepunkt)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON))

        assertThrows<ResponseStatusException> { consumer.krevAdministrasjonstilgang() }
            .statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
        if (body.isEmpty()) {
            logg.list.single().formattedMessage shouldContain "kategori=TOM_RESPONS"
        }
    }

    @Test
    fun `skal stoppe ved timeout uten å eksponere feildetaljer`() {
        server.expect(requestTo(endepunkt)).andRespond(withException(SocketTimeoutException("sensitive detaljer")))

        val feil = assertThrows<ResponseStatusException> { consumer.krevAdministrasjonstilgang() }

        feil.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
        feil.reason shouldBe "Kunne ikke hente brukertilganger"
        feil.cause shouldBe null
        logg.list.single().formattedMessage shouldContain "ResourceAccessException,SocketTimeoutException"
        logg.list.single().formattedMessage shouldNotContain "sensitive detaljer"
    }

    private fun brukertilganger(administrasjon: Boolean) = """
        {
          "bisysTilgang": false,
          "utlandTilgang": false,
          "leseSakTilgang": false,
          "behandleSakTilgang": false,
          "foreldreskapTilgang": false,
          "administrasjonTilgang": $administrasjon,
          "behandlingstemaer": []
        }
    """.trimIndent()
}
