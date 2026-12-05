package no.nav.bidrag.commons.tilgang

import org.aopalliance.intercept.MethodInterceptor
import org.springframework.aop.config.AopConfigUtils
import org.springframework.aop.support.DefaultPointcutAdvisor
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.beans.factory.config.BeanDefinition
import org.springframework.beans.factory.support.BeanDefinitionRegistry
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar
import org.springframework.context.annotation.Role
import org.springframework.core.type.AnnotationMetadata
import org.springframework.web.client.RestTemplate
import java.net.URI

class AdministrasjonstilgangConfiguration {
    @Bean
    fun administrasjonstilgangskontroll(
        @Qualifier("azure") restTemplate: RestTemplate,
        @Value("\${bidrag.tilgangskontroll.url}") url: URI,
        @Value("\${bidrag.tilgangskontroll.issuer:aad}") issuer: String,
    ) = Administrasjonstilgangskontroll(restTemplate, url, issuer)

    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    fun administrasjonstilgangAdvisor(kontroll: Administrasjonstilgangskontroll) = DefaultPointcutAdvisor(
        AnnotationMatchingPointcut.forMethodAnnotation(KreverAdministrasjonstilgang::class.java),
        MethodInterceptor { invocation ->
            kontroll.krevAdministrasjonstilgang()
            invocation.proceed()
        },
    )
}

class AdministrasjonstilgangRegistrar : ImportBeanDefinitionRegistrar {
    override fun registerBeanDefinitions(importingClassMetadata: AnnotationMetadata, registry: BeanDefinitionRegistry) {
        AopConfigUtils.registerAutoProxyCreatorIfNecessary(registry)
        AopConfigUtils.forceAutoProxyCreatorToUseClassProxying(registry)
    }
}
