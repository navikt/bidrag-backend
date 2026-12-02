package no.nav.bidrag.oppgave.config

import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken

class Flyttetilgang {
    fun harTilgang(authentication: Authentication): Boolean {
        if (authentication !is JwtAuthenticationToken || !authentication.isAuthenticated) return false
        val jwt = authentication.token
        val oid = jwt.getClaimAsString("oid")
        return !oid.isNullOrBlank() && jwt.subject == oid && erFlytteklient(authentication)
    }

    fun erFlytteklient(authentication: Authentication): Boolean = authentication is JwtAuthenticationToken &&
        authentication.token.getClaimAsStringList("roles")?.contains(ROLLE) == true

    companion object {
        const val ROLLE = "flytt-oppgaver"
    }
}
