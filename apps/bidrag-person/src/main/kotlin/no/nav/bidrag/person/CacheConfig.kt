package no.nav.bidrag.person

import com.github.benmanes.caffeine.cache.Caffeine
import no.nav.bidrag.commons.cache.BrukerCacheKonfig
import no.nav.bidrag.commons.cache.InvaliderCacheFørStartenAvArbeidsdag
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.cache.annotation.EnableCaching
import org.springframework.cache.caffeine.CaffeineCacheManager
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import java.time.Duration

@Configuration
@EnableCaching
@Import(BrukerCacheKonfig::class)
class CacheConfig {
    @Bean
    @Primary
    fun cacheManager() = CaffeineCacheManager().apply {
        registerCustomCache(KOMMUNER_CACHE, Caffeine.newBuilder().build())
        registerCustomCache(POSTNUMMERE_CACHE, Caffeine.newBuilder().build())
    }

    /**
     * PDL-svar caches til starten av neste arbeidsdag. Identene til en person caches kortere, fordi et identbytte kan komme
     * når som helst på dagen, og et oppslag på en tidligere ident ellers ikke ser den nye identen før neste arbeidsdag.
     */
    @Bean
    @Qualifier("pdl")
    fun cacheManagerPdl(
        @Value("\${PERSONIDENTER_CACHE_LEVETID:PT1H}") personidenterLevetid: Duration,
    ) = CaffeineCacheManager().apply {
        setCaffeine(Caffeine.newBuilder().expireAfter(InvaliderCacheFørStartenAvArbeidsdag()))
        registerCustomCache(PERSONIDENTER_CACHE, Caffeine.newBuilder().expireAfterWrite(personidenterLevetid).build())
    }

    @Bean
    @Qualifier("krr")
    fun cacheManagerKrr() = CaffeineCacheManager().apply {
        setCaffeine(Caffeine.newBuilder().expireAfter(InvaliderCacheFørStartenAvArbeidsdag()))
    }

    @Bean
    @Qualifier("kontoregister")
    fun cacheManagerKontoregister() = CaffeineCacheManager().apply {
        setCaffeine(Caffeine.newBuilder().expireAfter(InvaliderCacheFørStartenAvArbeidsdag()))
    }

    companion object {
        const val KOMMUNER_CACHE = "KOMMUNER_CACHE"
        const val POSTNUMMERE_CACHE = "POSTNUMMERE_CACHE"
        const val PERSONIDENTER_CACHE = "personidenter"
    }
}
