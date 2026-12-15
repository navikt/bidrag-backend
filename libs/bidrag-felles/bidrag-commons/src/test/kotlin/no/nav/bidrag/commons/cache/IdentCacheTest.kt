package no.nav.bidrag.commons.cache

import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Duration

class IdentCacheTest {
    @Test
    fun `cachen for identer har utløp etter en time og grense`() {
        val policy = identCache().policy()

        policy.expireAfterWrite().get().expiresAfter shouldBe Duration.ofHours(1)
        policy.eviction().isPresent shouldBe true
    }

    @Test
    fun `alle cachene med identer skal registreres`() {
        IDENT_CACHER shouldContainExactlyInAnyOrder
            listOf(HENT_PERSONIDENTER_CACHE, HENT_ALLE_IDENTER_CACHE, SJEKK_IDENT_CACHE, HENT_GJELDENDE_IDENT_CACHE)
    }
}
