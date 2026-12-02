package no.nav.bidrag.commons.tilgang

import no.nav.bidrag.commons.security.utils.TokenUtils
import no.nav.bidrag.transport.tilgang.Brukertilganger
import no.nav.security.token.support.client.core.OAuth2ClientException
import no.nav.security.token.support.spring.SpringTokenValidationContextHolder
import org.springframework.http.HttpStatus
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestTemplate
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.util.UriComponentsBuilder
import java.net.URI

class Administrasjonstilgangskontroll(
    private val restTemplate: RestTemplate,
    url: URI,
    private val issuer: String = "aad",
) {
    private val brukertilgangerUri = UriComponentsBuilder.fromUri(url)
        .pathSegment("v2", "api", "tilgang", "brukertilganger")
        .build().toUri()

    fun krevAdministrasjonstilgang() {
        if (!harBrukerkontekst()) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Krever administrasjonstilgang for innlogget bruker")
        }

        val tilganger = try {
            restTemplate.postForObject(brukertilgangerUri, null, Brukertilganger::class.java)
        } catch (_: RestClientException) {
            throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Kunne ikke hente brukertilganger")
        } catch (_: OAuth2ClientException) {
            throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Kunne ikke hente brukertilganger")
        } catch (_: IllegalStateException) {
            throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Kunne ikke hente brukertilganger")
        } ?: throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Kunne ikke hente brukertilganger")

        if (!tilganger.administrasjonTilgang) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Krever administrasjonstilgang")
        }
    }

    private fun harBrukerkontekst(): Boolean = try {
        val kontekst = SpringTokenValidationContextHolder().getTokenValidationContext()
        if (!kontekst.hasValidToken() || !kontekst.hasTokenFor(issuer) || TokenUtils.erApplikasjonsbruker()) {
            false
        } else {
            val claims = kontekst.getClaims(issuer)
            !claims.getStringClaim("NAVident").isNullOrBlank() &&
                !claims.getStringClaim("preferred_username").isNullOrBlank() &&
                !claims.getStringClaim("sub").isNullOrBlank() &&
                !claims.getStringClaim("oid").isNullOrBlank() &&
                claims.getStringClaim("sub") != claims.getStringClaim("oid")
        }
    } catch (_: IllegalStateException) {
        false
    }
}
