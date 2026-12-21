package no.nav.bidrag.grunnlag.persistence.entity

import io.kotest.matchers.shouldBe
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.transport.grunnlag.ValutakursgrunnlagDto
import no.nav.bidrag.transport.grunnlag.ValutakursgrunnlagStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import java.math.BigDecimal
import java.time.LocalDateTime

class ValutakursgrunnlagMappingTest {
    private val brukFra = LocalDateTime.of(2026, 1, 1, 0, 0)
    private val brukTil = LocalDateTime.of(2026, 7, 1, 0, 0)

    @Test
    fun `åpen periode kan mappes frem og tilbake uten sluttdato`() {
        val bo = ValutakursgrunnlagDto(brukFra = brukFra, kurs = null, multiplikator = null, basisvaluta = Valutakode.EUR)
        val entity = Valutakursgrunnlag(brukFra = brukFra, basisvaluta = Valutakode.EUR)

        bo.toValutakursgrunnlagEntity().brukTil shouldBe null
        entity.toValutakursgrunnlagBo().brukTil shouldBe null

        listOf(brukFra.minusNanos(1) to false, brukFra to true, brukFra.plusYears(2) to true).forEach { (nå, forventet) ->
            Mockito.mockStatic(LocalDateTime::class.java, Mockito.CALLS_REAL_METHODS).use { tid ->
                tid.`when`<LocalDateTime> { LocalDateTime.now() }.thenReturn(nå)

                entity.aktiv shouldBe forventet
                entity.toValutakursgrunnlagBo().aktiv shouldBe forventet
            }
        }
    }

    @Test
    fun `feilet kurs kan mappes frem og tilbake uten kurs`() {
        val bo = ValutakursgrunnlagDto(
            brukFra = brukFra,
            brukTil = brukTil,
            kurs = null,
            multiplikator = null,
            basisvaluta = Valutakode.EUR,
            feiletHenting = true,
        )

        val entity = bo.toValutakursgrunnlagEntity()

        assertEquals(ValutakursgrunnlagStatus.FEILET, entity.status)
        assertNull(entity.kurs)
        Mockito.mockStatic(LocalDateTime::class.java, Mockito.CALLS_REAL_METHODS).use { tid ->
            tid.`when`<LocalDateTime> { LocalDateTime.now() }.thenReturn(brukTil)

            assertEquals(bo.copy(aktiv = false, oppdatertTidspunkt = entity.oppdatertTidspunkt), entity.toValutakursgrunnlagBo())
        }
    }

    @Test
    fun `hentet og overstyrt kurs kan leses tilbake til bo`() {
        val bo = ValutakursgrunnlagDto(
            brukFra = brukFra,
            brukTil = brukTil,
            kurs = BigDecimal("12.1234567890123456"),
            multiplikator = 0,
            basisvaluta = Valutakode.EUR,
        )
        val entity = bo.toValutakursgrunnlagEntity()

        assertEquals(ValutakursgrunnlagStatus.HENTET, entity.status)
        entity.status = ValutakursgrunnlagStatus.OVERSTYRT
        entity.oppdatertTidspunkt = LocalDateTime.of(2026, 2, 1, 12, 0)

        Mockito.mockStatic(LocalDateTime::class.java, Mockito.CALLS_REAL_METHODS).use { tid ->
            tid.`when`<LocalDateTime> { LocalDateTime.now() }.thenReturn(brukTil)

            assertEquals(
                bo.copy(aktiv = false, status = ValutakursgrunnlagStatus.OVERSTYRT, oppdatertTidspunkt = entity.oppdatertTidspunkt),
                entity.toValutakursgrunnlagBo(),
            )
        }
        assertEquals(ValutakursgrunnlagStatus.OVERSTYRT, entity.status)
    }
}
