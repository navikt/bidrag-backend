package no.nav.bidrag.oppgave.config

import no.nav.bidrag.mdc.MdcFilter
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.core.env.Environment
import org.springframework.security.authentication.AnonymousAuthenticationToken
import org.springframework.security.authorization.AuthorizationDecision
import org.springframework.security.authorization.AuthorizationManager
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.invoke
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.access.intercept.RequestAuthorizationContext

@Configuration
@Import(OppgaveTilgang::class)
class SecurityConfig(environment: Environment, private val oppgaveTilgang: OppgaveTilgang) {

    private val mdcFilter = MdcFilter(
        appName = environment.getRequiredProperty("spring.application.name"),
        userNameSupplier = { brukernavnFraJwt() },
    )

    @Bean
    fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {
        http {
            authorizeHttpRequests {
                authorize("/internal/**", permitAll)
                // Swagger-ui (base path /) og OpenAPI-dokumentasjon skal være tilgjengelig uten autentisering
                authorize("/", permitAll)
                authorize("/swagger-ui/**", permitAll)
                authorize("/swagger-ui.html", permitAll)
                authorize("/v3/api-docs/**", permitAll)
                authorize("/v3/api-docs.yaml", permitAll)
                authorize(
                    "/api/oppgaver/enhetsbytte",
                    AuthorizationManager<RequestAuthorizationContext> { authentication, _ ->
                        AuthorizationDecision(oppgaveTilgang.harTilgang(authentication.get()))
                    },
                )
                authorize(
                    "/api/oppgaver/soknadsoppgave",
                    AuthorizationManager<RequestAuthorizationContext> { authentication, _ ->
                        AuthorizationDecision(oppgaveTilgang.harTilgang(authentication.get()))
                    },
                )
                authorize(
                    anyRequest,
                    AuthorizationManager<RequestAuthorizationContext> { authentication, _ ->
                        val caller = authentication.get()
                        AuthorizationDecision(
                            caller.isAuthenticated && caller !is AnonymousAuthenticationToken &&
                                !oppgaveTilgang.erOppgaveklient(caller),
                        )
                    },
                )
            }
            oauth2ResourceServer {
                jwt { }
            }
            sessionManagement {
                sessionCreationPolicy = SessionCreationPolicy.STATELESS
            }
            csrf { disable() }
            addFilterAfter<BearerTokenAuthenticationFilter>(mdcFilter)
        }
        return http.build()
    }
}
