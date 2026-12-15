package no.nav.bidrag.vedtak.config

import no.nav.bidrag.commons.cache.IDENT_CACHER
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.cache.caffeine.CaffeineCache
import java.time.Duration

class VedtakIdentCacheTest {
    @Test
    fun `skal gi cachene med identer utløp etter en time`() {
        val cacheManager = CacheConfig().cacheManager()

        IDENT_CACHER.forEach { navn ->
            val cache = cacheManager.getCache(navn) as CaffeineCache
            val utløp = cache.nativeCache.policy().expireAfterWrite()

            assertThat(utløp).describedAs(navn).isPresent
            assertThat(utløp.get().expiresAfter).describedAs(navn).isEqualTo(Duration.ofHours(1))
        }
    }
}
