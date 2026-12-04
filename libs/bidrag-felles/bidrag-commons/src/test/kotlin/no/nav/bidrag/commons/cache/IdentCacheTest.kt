package no.nav.bidrag.commons.cache

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class IdentCacheTest {
    @Test
    fun `cachen for identer har utløp og grense`() {
        val policy = identCache().policy()

        policy.expireVariably().isPresent shouldBe true
        policy.eviction().isPresent shouldBe true
    }
}
