package no.nav.bidrag.oppgave

import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.RSAKey
import com.nimbusds.jose.jwk.source.ImmutableJWKSet
import no.nav.bidrag.oppgave.config.OppgaveTilgang
import no.nav.bidrag.oppgave.controller.FlyttOppgaverRequest
import no.nav.bidrag.oppgave.service.FlyttOppgaverService
import no.nav.bidrag.oppgave.service.SøknadsoppgaveService
import no.nav.bidrag.tilgang.TilgangskontrollService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.OAuth2ResourceServerProperties
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.JwtAudienceValidator
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import org.springframework.security.oauth2.jwt.JwtValidators
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.assertj.MockMvcTester
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.time.Instant

@ActiveProfiles("junit")
@SpringBootTest
@AutoConfigureMockMvc
@Import(OppgaveTilgangTest.TestConfig::class)
class OppgaveTilgangTest {
    @Autowired
    private lateinit var mockMvc: MockMvcTester

    @MockitoBean
    private lateinit var flyttOppgaverService: FlyttOppgaverService

    @MockitoBean
    private lateinit var søknadsoppgaveService: SøknadsoppgaveService

    @MockitoBean
    private lateinit var tilgangskontrollService: TilgangskontrollService

    @Test
    fun `maskintoken med behandle-oppgaver rolle kan flytte`() {
        assertThat(kall(token())).hasStatus(HttpStatus.NO_CONTENT)
        verify(flyttOppgaverService).flytt(FlyttOppgaverRequest("1234567", setOf("4806"), "4812"))
    }

    @Test
    fun `maskintoken med behandle-oppgaver rolle kan opprette søknadsoppgave`() {
        val resultat = mockMvc.post()
            .uri("/api/oppgaver/soknadsoppgave")
            .header("Authorization", "Bearer ${token()}")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""{"saksnummer":"1234567","brukerident":"Z123456","enhetsnummer":"4811"}""")
            .exchange()

        assertThat(resultat).hasStatus(HttpStatus.NO_CONTENT)
        verify(søknadsoppgaveService).opprettSøknadsoppgave("1234567", "Z123456", "4811")
    }

    @Test
    fun `maskintoken uten rolle kan ikke opprette søknadsoppgave`() {
        val resultat = mockMvc.post()
            .uri("/api/oppgaver/soknadsoppgave")
            .header("Authorization", "Bearer ${token(roller = null)}")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""{"saksnummer":"1234567"}""")
            .exchange()

        assertThat(resultat).hasStatus(HttpStatus.FORBIDDEN)
        verifyNoInteractions(søknadsoppgaveService)
    }

    @Test
    fun `avviser ugyldig saksnummer ved opprettelse av søknadsoppgave`() {
        val resultat = mockMvc.post()
            .uri("/api/oppgaver/soknadsoppgave")
            .header("Authorization", "Bearer ${token()}")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""{"saksnummer":"123"}""")
            .exchange()

        assertThat(resultat).hasStatus(HttpStatus.BAD_REQUEST)
        verifyNoInteractions(søknadsoppgaveService)
    }

    @Test
    fun `kontrakten for enhetsbytte gir riktig request`() {
        val body = requireNotNull(javaClass.getResource("/kontrakt/flytt-oppgaver-ved-enhetsbytte.json")).readText()

        assertThat(kall(token(), body)).hasStatus(HttpStatus.NO_CONTENT)
        verify(flyttOppgaverService).flytt(FlyttOppgaverRequest("1234567", setOf("4833"), "4806"))
    }

    @Test
    fun `manglende token gir 401 uten tjenestekall`() {
        assertThat(kall(null)).hasStatus(HttpStatus.UNAUTHORIZED)
        verifyNoInteractions(flyttOppgaverService)
    }

    @Test
    fun `maskintoken uten roller gir 403`() {
        assertThat(kall(token(roller = null))).hasStatus(HttpStatus.FORBIDDEN)
        verifyNoInteractions(flyttOppgaverService)
    }

    @Test
    fun `maskintoken med behandle-oppgaver rolle far ikke tilgang til brukerendepunkt`() {
        val resultat = mockMvc.post().uri("/api/oppgaver")
            .header("Authorization", "Bearer ${token()}")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""{"saksnummer":"1234567"}""")
            .exchange()
        assertThat(resultat).hasStatus(HttpStatus.FORBIDDEN)
        verifyNoInteractions(tilgangskontrollService, flyttOppgaverService)
    }

    @Test
    fun `maskintoken med annen rolle gir 403`() {
        assertThat(kall(token(roller = listOf("sak-pip")))).hasStatus(HttpStatus.FORBIDDEN)
        verifyNoInteractions(flyttOppgaverService)
    }

    @Test
    fun `gammel flytterolle gir ikke lenger tilgang`() {
        assertThat(kall(token(roller = listOf("flytt-oppgaver")))).hasStatus(HttpStatus.FORBIDDEN)
        verifyNoInteractions(flyttOppgaverService)
    }

    @Test
    fun `brukertoken med flytterolle gir 403`() {
        assertThat(kall(token(subject = "bruker", ekstraClaims = mapOf("idtyp" to null, "NAVident" to "Z000001", "scp" to "user_impersonation"))))
            .hasStatus(HttpStatus.FORBIDDEN)
        verifyNoInteractions(flyttOppgaverService)
    }

    @Test
    fun `maskintoken med flytterolle trenger ikke oid claim`() {
        assertThat(kall(token(ekstraClaims = mapOf("oid" to null)))).hasStatus(HttpStatus.NO_CONTENT)
        verify(flyttOppgaverService).flytt(FlyttOppgaverRequest("1234567", setOf("4806"), "4812"))
    }

    @Test
    fun `token uten idtyp gir 403`() {
        assertThat(kall(token(ekstraClaims = mapOf("idtyp" to null)))).hasStatus(HttpStatus.FORBIDDEN)
        verifyNoInteractions(flyttOppgaverService)
    }

    @Test
    fun `feil audience gir 401 med ekte tokenvalidering`() {
        assertThat(kall(token(audience = "annen-mottaker"))).hasStatus(HttpStatus.UNAUTHORIZED)
        verifyNoInteractions(flyttOppgaverService)
    }

    @Test
    fun `feil issuer gir 401 med ekte tokenvalidering`() {
        assertThat(kall(token(issuer = "http://annen-issuer"))).hasStatus(HttpStatus.UNAUTHORIZED)
        verifyNoInteractions(flyttOppgaverService)
    }

    @Test
    fun `utlopt token gir 401`() {
        assertThat(kall(token(utløpt = true))).hasStatus(HttpStatus.UNAUTHORIZED)
        verifyNoInteractions(flyttOppgaverService)
    }

    @Test
    fun `feil signatur gir 401`() {
        assertThat(kall(token(signeringsnøkkel = nøkkel()))).hasStatus(HttpStatus.UNAUTHORIZED)
        verifyNoInteractions(flyttOppgaverService)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "{\"saksnummer\":\"ugyldig\",\"fraEnheter\":[\"4806\"],\"tilEnhet\":\"4812\"}",
            "{\"saksnummer\":\"1234567\",\"fraEnheter\":[],\"tilEnhet\":\"4812\"}",
            "{\"saksnummer\":\"1234567\",\"fraEnheter\":[\"feil\"],\"tilEnhet\":\"4812\"}",
            "{\"saksnummer\":\"1234567\",\"fraEnheter\":[null],\"tilEnhet\":\"4812\"}",
            "{\"saksnummer\":\"1234567\",\"fraEnheter\":[\"4806\"],\"tilEnhet\":\"feil\"}",
        ],
    )
    fun `ugyldig request gir 400 uten tjenestekall`(body: String) {
        assertThat(kall(token(), body)).hasStatus(HttpStatus.BAD_REQUEST)
        verifyNoInteractions(flyttOppgaverService)
    }

    private fun kall(token: String?, body: String = """{"saksnummer":"1234567","fraEnheter":["4806"],"tilEnhet":"4812"}""") = mockMvc.post()
        .uri("/api/oppgaver/enhetsbytte")
        .contentType(MediaType.APPLICATION_JSON)
        .apply { token?.let { header("Authorization", "Bearer $it") } }
        .content(body)
        .exchange()

    @TestConfiguration
    class TestConfig {
        @Bean
        fun jwtDecoder(properties: OAuth2ResourceServerProperties): JwtDecoder = NimbusJwtDecoder.withPublicKey(rsa.toRSAPublicKey()).build().apply {
            setJwtValidator(
                DelegatingOAuth2TokenValidator(
                    JwtValidators.createDefaultWithIssuer(requireNotNull(properties.jwt.issuerUri)),
                    JwtAudienceValidator(properties.jwt.audiences.single()),
                ),
            )
        }
    }

    companion object {
        private fun nøkkel(): RSAKey = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().let {
            RSAKey.Builder(it.public as RSAPublicKey).privateKey(it.private as RSAPrivateKey).build()
        }

        private val rsa = nøkkel()

        private fun token(
            roller: List<String>? = listOf(OppgaveTilgang.ROLLE),
            subject: String = "maskin",
            audience: String = "mocked",
            issuer: String = "http://junit-azure-mocked",
            utløpt: Boolean = false,
            ekstraClaims: Map<String, Any?> = emptyMap(),
            signeringsnøkkel: RSAKey = rsa,
        ): String {
            val now = Instant.now()
            val claims = JwtClaimsSet.builder().issuer(issuer).subject(subject).audience(listOf(audience))
                .issuedAt(now.minusSeconds(600)).expiresAt(if (utløpt) now.minusSeconds(300) else now.plusSeconds(300))
                .claim("oid", "maskin")
                .claim("idtyp", "app")
                .apply { roller?.let { claim("roles", it) } }
                .claims { claims -> ekstraClaims.forEach { (key, value) -> if (value == null) claims.remove(key) else claims[key] = value } }
                .build()
            return NimbusJwtEncoder(ImmutableJWKSet(JWKSet(signeringsnøkkel)))
                .encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims)).tokenValue
        }
    }
}
