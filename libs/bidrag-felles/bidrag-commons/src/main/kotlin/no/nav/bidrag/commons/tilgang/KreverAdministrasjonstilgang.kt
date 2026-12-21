package no.nav.bidrag.commons.tilgang

/**
 * Krever innlogget saksbehandler med administrasjonstilgang.
 * Aktiver med [EnableAdministrasjonstilgang] og behold token-supports autentisering.
 * Metoden må kalles gjennom en Spring-proxy, ikke via selvkall.
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
annotation class KreverAdministrasjonstilgang
