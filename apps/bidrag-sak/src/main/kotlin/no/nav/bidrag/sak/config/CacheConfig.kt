package no.nav.bidrag.sak.config

import com.github.benmanes.caffeine.cache.Caffeine
import no.nav.bidrag.commons.cache.EnableUserCache
import no.nav.bidrag.commons.cache.IDENT_CACHER
import no.nav.bidrag.commons.cache.InvaliderCacheFørStartenAvArbeidsdag
import no.nav.bidrag.commons.cache.identCache
import org.springframework.cache.Cache
import org.springframework.cache.CacheManager
import org.springframework.cache.annotation.EnableCaching
import org.springframework.cache.concurrent.ConcurrentMapCache
import org.springframework.cache.concurrent.ConcurrentMapCacheManager
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.util.concurrent.Callable
import java.util.concurrent.TimeUnit
import com.github.benmanes.caffeine.cache.Cache as CaffeineCache

const val CACHE_SAMMENKNYTNINGER_HOVEDSØKNAD = "sammenknytninger_hovedsoknad"

@Configuration
@EnableCaching
@EnableUserCache
class CacheConfig {
    @Bean
    fun cacheManager(): CacheManager = object : ConcurrentMapCacheManager() {
        override fun createConcurrentMapCache(name: String): Cache = ConcurrentMapCache(name, caffeineCache(name).asMap(), true)
    }

    /**
     * Identene til en person caches i én time ([identCache]), fordi et identbytte kan komme når som helst på dagen.
     * De andre cachene varer til starten av neste arbeidsdag.
     */
    fun caffeineCache(name: String): CaffeineCache<Any, Any> = when (name) {
        in IDENT_CACHER -> identCache()
        CACHE_SAMMENKNYTNINGER_HOVEDSØKNAD -> Caffeine.newBuilder().expireAfterWrite(10, TimeUnit.MINUTES).recordStats().build()
        else -> Caffeine.newBuilder().expireAfter(InvaliderCacheFørStartenAvArbeidsdag()).recordStats().build()
    }
}

fun <T : Any> CacheManager.getNullable(
    cache: String,
    key: String,
    valueLoader: Callable<T>,
): T? = (getCacheOrThrow(cache)).get(key, valueLoader)

fun <T : Any> CacheManager.getValue(
    cache: String,
    key: String,
    valueLoader: Callable<T>,
): T = this.getNullable(cache, key, valueLoader) ?: error("Finner ikke cache for cache=$cache key=$key")

fun CacheManager.getCacheOrThrow(cache: String) = this.getCache(cache) ?: error("Finner ikke cache=$cache")
