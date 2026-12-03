package no.nav.bidrag.commons.tilgang

import org.springframework.context.annotation.Import

@Target(AnnotationTarget.CLASS, AnnotationTarget.ANNOTATION_CLASS)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
@Import(AdministrasjonstilgangConfiguration::class, AdministrasjonstilgangRegistrar::class)
annotation class EnableAdministrasjonstilgang
