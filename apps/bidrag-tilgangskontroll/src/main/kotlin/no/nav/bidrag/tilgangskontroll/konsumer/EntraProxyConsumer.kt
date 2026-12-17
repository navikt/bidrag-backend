package no.nav.bidrag.tilgangskontroll.konsumer

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micrometer.core.instrument.Metrics
import no.nav.bidrag.cache.annotasjoner.LangCache
import no.nav.bidrag.commons.security.utils.TokenUtils
import no.nav.bidrag.domene.organisasjon.Enhetsnummer
import no.nav.bidrag.tilgangskontroll.konfigurasjon.Cache
import no.nav.bidrag.tilgangskontroll.model.graph.BrukerEnheterRespons
import no.nav.bidrag.tilgangskontroll.model.graph.BrukerGrupperResponse
import no.nav.bidrag.tilgangskontroll.model.graph.Brukerinformasjon
import no.nav.bidrag.tilgangskontroll.model.graph.BrukerinformasjonResponse
import no.nav.bidrag.tilgangskontroll.model.graph.Gruppe
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.ParameterizedTypeReference
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.HttpServerErrorException
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestClientResponseException
import org.springframework.web.util.UriComponentsBuilder
import java.net.URI
import java.util.concurrent.TimeUnit

private val LOGGER = KotlinLogging.logger { }
private const val TEMA_BID = "0000-GA-TEMA_BID"
private const val ENHETSPREFIKS = "0000-GA-ENHET_"
private val NAV_IDENT = Regex("[A-Za-z][0-9]{6}")

@Component
class EntraProxyConsumer(
    @param:Value($$"${ENTRA_PROXY_URL}") private val entraProxyUrl: URI,
    @param:Qualifier("azureRestClient") private val restClient: RestClient,
) {
    private val baseUri get() = UriComponentsBuilder.fromUri(entraProxyUrl).pathSegment("api", "v1")

    // Metrikker
    private val responstid = Metrics.timer("tema-tilgang.tid")
    private val responsSuccess = Metrics.counter("tema-tilgang.response", "status", "success")
    private val responsFailure = Metrics.counter("tema-tilgang.response", "status", "failure")

    @LangCache(Cache.BRUKERINFO, perBruker = true)
    fun hentBrukerinformasjon(navident: String): BrukerinformasjonResponse {
        val uri = baseUri.pathSegment("ansatt", "{ident}").encode().buildAndExpand(validerIdent(navident)).toUri()
        return BrukerinformasjonResponse(value = listOfNotNull(hentSvar<Brukerinformasjon>(uri, tillatTomtSvar = true)))
    }

    @LangCache(Cache.BRUKERGRUPPER, perBruker = true)
    fun hentGrupperForBruker(navident: String?): BrukerGrupperResponse? {
        val ident = if (TokenUtils.erApplikasjonsbruker()) {
            if (navident.isNullOrBlank()) {
                LOGGER.warn { "Mangler navident for gruppeoppslag med applikasjonstoken" }
                return null
            }
            navident
        } else {
            checkNotNull(TokenUtils.hentSaksbehandlerIdent()?.takeIf { it.isNotBlank() }) {
                "Mangler saksbehandlerident i token for gruppeoppslag"
            }
        }
        val uri = baseUri.pathSegment("ansatt", "tilganger", "{ident}").encode().buildAndExpand(validerIdent(ident)).toUri()
        return BrukerGrupperResponse(value = hent<List<Gruppe>>(uri))
    }

    @LangCache(Cache.BRUKERE_FOR_ENHET, perBruker = true)
    fun hentBrukereForEnhet(enhet: String): BrukerinformasjonResponse {
        if (!Enhetsnummer(enhet).gyldig()) throw HttpClientErrorException(HttpStatus.BAD_REQUEST, "Ugyldig enhetsnummer")

        val enhetUri = baseUri.pathSegment("enhet", "{enhet}").encode().buildAndExpand(enhet).toUri()
        val brukereForEnhet = hent<List<Brukerinformasjon>>(enhetUri)

        if (brukereForEnhet.isEmpty()) return BrukerinformasjonResponse(value = emptyList())

        val temaUri = baseUri.pathSegment("gruppe", "medlemmer").queryParam("gruppeNavn", TEMA_BID).build().toUri()
        val temaIdenter = hent<List<Brukerinformasjon>>(temaUri).mapTo(mutableSetOf()) { it.onPremisesSamAccountName.uppercase() }
        val brukere = brukereForEnhet.filter { it.onPremisesSamAccountName.uppercase() in temaIdenter }
        return BrukerinformasjonResponse(value = brukere)
    }

    @LangCache(Cache.BRUKERENHETER, perBruker = true)
    fun hentEnheterForBruker(navident: String): BrukerEnheterRespons {
        val enheter = hentGrupperForBruker(navident)?.value.orEmpty().mapNotNull { gruppe ->
            gruppe.navn.takeIf { it.startsWith(ENHETSPREFIKS) }?.removePrefix(ENHETSPREFIKS)
        }
        return BrukerEnheterRespons(enheter)
    }

    private fun validerIdent(ident: String): String = NAV_IDENT.matchEntire(ident)?.value
        ?: throw HttpClientErrorException(HttpStatus.BAD_REQUEST, "Ugyldig navident")

    private inline fun <reified T : Any> hent(uri: URI): T = checkNotNull(hentSvar<T>(uri, tillatTomtSvar = false))

    private inline fun <reified T : Any> hentSvar(
        uri: URI,
        tillatTomtSvar: Boolean,
    ): T? {
        val start = System.nanoTime()

        val svar = try {
            restClient.get().uri(uri).retrieve().toEntity(object : ParameterizedTypeReference<T>() {})
        } catch (e: RestClientException) {
            responsFailure.increment()
            val status = (e as? RestClientResponseException)?.statusCode?.value()
            LOGGER.error { "Oppslag mot Entra-proxy feilet (${status ?: e.javaClass.simpleName})" }
            throw HttpServerErrorException(HttpStatus.BAD_GATEWAY, "Oppslag mot Entra-proxy feilet")
        }

        responstid.record(System.nanoTime() - start, TimeUnit.NANOSECONDS)
        val body = svar.body
        if (!svar.statusCode.is2xxSuccessful || (body == null && !tillatTomtSvar)) {
            responsFailure.increment()
            throw HttpServerErrorException(HttpStatus.BAD_GATEWAY, "Mangler gyldig svar fra Entra-proxy")
        }
        responsSuccess.increment()
        return body
    }
}
