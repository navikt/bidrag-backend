package no.nav.bidrag.commons.tilgang

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.aop.support.AopUtils
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.MapPropertySource
import org.springframework.http.HttpStatus
import org.springframework.web.client.RestTemplate
import org.springframework.web.server.ResponseStatusException

class AdministrasjonstilgangConfigurationTest {
    @Test
    fun `skal håndheve annotasjonen gjennom Spring-proxy uten AspectJ`() {
        val kontroll = mockk<Administrasjonstilgangskontroll>()
        AnnotationConfigApplicationContext().use { context ->
            context.environment.propertySources.addFirst(MapPropertySource("test", mapOf("bidrag.tilgangskontroll.url" to "https://tilgang.example")))
            context.register(AnnotertKonfigurasjon::class.java)
            context.addBeanFactoryPostProcessor { beanFactory ->
                beanFactory.registerSingleton("administrasjonstilgangskontroll", kontroll)
                beanFactory.registerSingleton("azure", RestTemplate())
            }
            context.refresh()
            val tjeneste = context.getBean(Testtjeneste::class.java)
            AopUtils.isAopProxy(tjeneste) shouldBe true
            every { kontroll.krevAdministrasjonstilgang() } throws ResponseStatusException(HttpStatus.FORBIDDEN)

            assertThrows<ResponseStatusException> { tjeneste.skriv() }.statusCode shouldBe HttpStatus.FORBIDDEN
            tjeneste.antallKall() shouldBe 0

            every { kontroll.krevAdministrasjonstilgang() } returns Unit
            tjeneste.skriv()
            tjeneste.antallKall() shouldBe 1
            verify(exactly = 2) { kontroll.krevAdministrasjonstilgang() }
        }
    }

    @Test
    fun `skal ikke opprette tilgangsklient uten eksplisitt aktivering`() {
        AnnotationConfigApplicationContext(UtenAktivering::class.java).use { context ->
            context.getBeansOfType(Administrasjonstilgangskontroll::class.java).isEmpty() shouldBe true
            AopUtils.isAopProxy(context.getBean(Testtjeneste::class.java)) shouldBe false
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAdministrasjonstilgang
    class AnnotertKonfigurasjon {
        @Bean
        fun testtjeneste() = Testtjeneste()
    }

    @Configuration(proxyBeanMethods = false)
    class UtenAktivering {
        @Bean
        fun testtjeneste() = Testtjeneste()
    }

    open class Testtjeneste {
        private var kall = 0

        @KreverAdministrasjonstilgang
        open fun skriv() {
            kall++
        }

        open fun antallKall() = kall
    }
}
