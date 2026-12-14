package no.nav.bidrag.person

import com.github.benmanes.caffeine.cache.Cache
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.springframework.cache.caffeine.CaffeineCache
import java.time.Duration

class CacheConfigTest {
    private val cacheManager = CacheConfig().cacheManagerPdl(Duration.ofHours(1))

    private fun nativeCache(navn: String): Cache<Any, Any> = (cacheManager.getCache(navn) as CaffeineCache).nativeCache

    @Test
    fun `personidenter utløper en time etter at de er lagret`() {
        val policy = nativeCache(CacheConfig.PERSONIDENTER_CACHE).policy()

        policy.expireAfterWrite().map { it.expiresAfter }.orElse(null) shouldBe Duration.ofHours(1)
    }

    @Test
    fun `andre PDL-svar beholder utløp ved starten av neste arbeidsdag`() {
        val policy = nativeCache("adresse").policy()

        policy.expireAfterWrite().isPresent shouldBe false
        policy.expireVariably().isPresent shouldBe true
    }
}
