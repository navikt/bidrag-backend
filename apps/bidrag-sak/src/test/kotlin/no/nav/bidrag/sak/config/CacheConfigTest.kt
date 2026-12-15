package no.nav.bidrag.sak.config

import io.kotest.matchers.shouldBe
import no.nav.bidrag.commons.cache.HENT_PERSONIDENTER_CACHE
import no.nav.bidrag.commons.cache.IDENT_CACHER
import org.junit.jupiter.api.Test
import java.time.Duration

class CacheConfigTest {
    private val cacheConfig = CacheConfig()

    @Test
    fun `identene caches i en time`() {
        IDENT_CACHER.forEach { navn ->
            cacheConfig.caffeineCache(navn).policy().expireAfterWrite().map { it.expiresAfter }.orElse(null) shouldBe Duration.ofHours(1)
        }
    }

    @Test
    fun `andre cacher varer til starten av neste arbeidsdag`() {
        val policy = cacheConfig.caffeineCache("roller").policy()

        policy.expireAfterWrite().isPresent shouldBe false
        policy.expireVariably().isPresent shouldBe true
    }

    @Test
    fun `cache manager bruker identcachen for identene`() {
        val cache = cacheConfig.cacheManager().getCache(HENT_PERSONIDENTER_CACHE)!!

        cache.put("ident", "verdi")
        cache.get("ident")?.get() shouldBe "verdi"
    }
}
