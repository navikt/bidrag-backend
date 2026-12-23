package no.nav.bidrag.sak.aop

import io.github.oshai.kotlinlogging.KotlinLogging
import no.nav.bidrag.commons.util.secureLogger
import no.nav.security.token.support.core.exceptions.JwtTokenInvalidClaimException
import no.nav.security.token.support.spring.validation.interceptor.JwtTokenUnauthorizedException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.client.RestClientResponseException
import org.springframework.web.servlet.resource.NoResourceFoundException

@RestControllerAdvice
class RestResponseExceptionResolver {
    private val logger = KotlinLogging.logger {}

    @ResponseBody
    @ExceptionHandler(JwtTokenUnauthorizedException::class)
    protected fun handleUgyldigAutentisering(e: JwtTokenUnauthorizedException): ResponseEntity<String> = if (e.cause is JwtTokenInvalidClaimException) {
        ResponseEntity.status(HttpStatus.FORBIDDEN).body("Mangler påkrevd rolle.")
    } else {
        ResponseEntity
            .status(HttpStatus.UNAUTHORIZED)
            .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
            .body("Gyldig autentisering kreves.")
    }

    @ResponseBody
    @ExceptionHandler(HttpMessageNotReadableException::class, MethodArgumentNotValidException::class)
    protected fun handleUgyldigForespørsel(): ResponseEntity<String> {
        logger.warn { "Avviser forespørsel med ugyldig eller manglende innhold." }
        return ResponseEntity.badRequest().body("Forespørselen har ugyldige eller manglende felt.")
    }

    @ResponseBody
    @ExceptionHandler(NoResourceFoundException::class)
    protected fun handleNoResourceFoundException(e: NoResourceFoundException): ResponseEntity<*> {
        logger.info { "Ukjent ressurs forespurt: ${e.resourcePath}" }
        return ResponseEntity<Any>(HttpStatus.NOT_FOUND)
    }

    @ResponseBody
    @ExceptionHandler(IllegalArgumentException::class)
    protected fun handleIllegalArgumentException(e: IllegalArgumentException): ResponseEntity<*> = loggOgFeilmeld(e, HttpStatus.BAD_REQUEST)

    @ResponseBody
    @ExceptionHandler(IllegalStateException::class)
    protected fun handleIllegalIllegalStateException(e: IllegalStateException): ResponseEntity<*> = loggOgFeilmeld(e, HttpStatus.INTERNAL_SERVER_ERROR)

    @ResponseBody
    @ExceptionHandler(RestClientResponseException::class)
    protected fun handleHttpClientErrorException(e: RestClientResponseException): ResponseEntity<String> {
        logger.error { "Kall til ekstern tjeneste feilet med status ${e.statusCode.value()}." }
        secureLogger.error(e) { "Kall til ekstern tjeneste feilet." }
        val feilmelding = "Kall til ekstern tjeneste feilet."
        return ResponseEntity.status(e.statusCode).header(HttpHeaders.WARNING, feilmelding).body(feilmelding)
    }

    @ResponseBody
    @ExceptionHandler(Exception::class)
    protected fun handleException(e: Exception): ResponseEntity<*> {
        logger.error(e) { "Feil [${e.javaClass.name}] inntraff med detaljer" }
        val feilmelding = e.message ?: "Restkall feilet!"
        val headers = HttpHeaders().apply { add(HttpHeaders.WARNING, feilmelding) }
        return ResponseEntity(feilmelding, headers, HttpStatus.INTERNAL_SERVER_ERROR)
    }

    private fun loggOgFeilmeld(
        e: Exception,
        httpStatus: HttpStatus,
    ): ResponseEntity<String> {
        logger.error(e) { "Feil [${e.javaClass.name}] inntraff med detaljer" }
        val feilmelding = e.message ?: "Restkall feilet!"
        val headers = HttpHeaders().apply { add(HttpHeaders.WARNING, feilmelding) }
        return ResponseEntity(feilmelding, headers, httpStatus)
    }
}
