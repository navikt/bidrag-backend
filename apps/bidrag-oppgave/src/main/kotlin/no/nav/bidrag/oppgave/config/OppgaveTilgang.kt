package no.nav.bidrag.oppgave.config

import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken

class OppgaveTilgang {
    fun harTilgang(authentication: Authentication): Boolean {
        if (authentication !is JwtAuthenticationToken || !authentication.isAuthenticated) return false
        return erOppgaveklient(authentication)
    }

    fun erOppgaveklient(authentication: Authentication): Boolean = authentication is JwtAuthenticationToken &&
        authentication.token.getClaimAsString("idtyp") == "app" &&
        authentication.token.getClaimAsStringList("roles")?.contains(ROLLE) == true

    companion object {
        const val ROLLE = "behandle-oppgaver"
    }
}
