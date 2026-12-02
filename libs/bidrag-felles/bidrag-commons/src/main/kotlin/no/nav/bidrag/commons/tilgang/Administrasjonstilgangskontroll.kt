package no.nav.bidrag.commons.tilgang

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.commons.security.utils.TokenUtils
import no.nav.bidrag.transport.tilgang.Brukertilganger
import no.nav.security.token.support.client.core.OAuth2ClientException
import org.springframework.http.HttpStatus
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestClientResponseException
import org.springframework.web.client.RestTemplate
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.util.UriComponentsBuilder
import java.net.URI

private val logger = KotlinLogging.logger {}
private val entraFeilkode = Regex("\\bAADSTS[0-9]{5,8}\\b")
private val tokenHttpStatus = Regex("^(?:Received |Error response from token endpoint: )([45][0-9]{2})\\b")

class Administrasjonstilgangskontroll(
    private val restTemplate: RestTemplate,
    url: URI,
    private val issuer: String = "aad",
) {
    private val brukertilgangerUri = UriComponentsBuilder.fromUri(url)
        .pathSegment("v2", "api", "tilgang", "brukertilganger")
        .build().toUri()

    fun krevAdministrasjonstilgang() {
        if (!TokenUtils.harBrukerkontekst(issuer)) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Krever administrasjonstilgang for innlogget bruker")
        }

        val tilganger = try {
            restTemplate.postForObject(brukertilgangerUri, null, Brukertilganger::class.java)
        } catch (e: RestClientException) {
            tekniskFeil("HTTP_KALL", e)
        } catch (e: OAuth2ClientException) {
            tekniskFeil("TOKENUTHENTING", e)
        } catch (e: IllegalStateException) {
            tekniskFeil("KLIENTKONFIGURASJON", e)
        } ?: tekniskFeil("TOM_RESPONS")

        if (!tilganger.administrasjonTilgang) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Krever administrasjonstilgang")
        }
    }

    private fun tekniskFeil(kategori: String, feil: Exception? = null): Nothing {
        val aarsaker = generateSequence<Throwable>(feil) { it.cause }.take(8).toList()
        val tokenfeil = aarsaker.filterIsInstance<OAuth2ClientException>()
        val httpStatus = aarsaker.filterIsInstance<RestClientResponseException>().firstOrNull()?.statusCode?.value()?.toString()
            // Token-support eksponerer bare HTTP-status i meldingen, ikke som eget felt.
            ?: tokenfeil.firstNotNullOfOrNull { tokenHttpStatus.find(it.message.orEmpty())?.groupValues?.get(1) }
        val entraKoder = if (tokenfeil.isNotEmpty()) {
            aarsaker.flatMap { entraFeilkode.findAll(it.message.orEmpty()).map { treff -> treff.value }.take(5).toList() }
                .distinct().take(5).joinToString(",").ifEmpty { "ukjent" }
        } else {
            "ukjent"
        }
        logger.warn {
            "Kunne ikke hente brukertilganger: kategori=$kategori, " +
                "exceptionTyper=${aarsaker.joinToString(",") { it.javaClass.simpleName }.ifEmpty { "ingen" }}, " +
                "httpStatus=${httpStatus ?: "ukjent"}, entraFeilkoder=$entraKoder"
        }
        throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Kunne ikke hente brukertilganger")
    }
}
