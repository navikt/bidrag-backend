package no.nav.bidrag.behandling.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import org.junit.jupiter.api.Test
import java.time.LocalDate

class ValutakodeServiceTest {
    private val service = ValutakodeService()

    @Test
    fun `skal inkludere valutakode fra gyldig fra dato`() {
        // Given
        val gyldigFra = Valutakode.BYN.gyldigFra!!

        // When
        val koderFør = service.hentGyldigeValutakoder(gyldigFra.minusDays(1), gyldigFra.minusDays(1))
        val koderPå = service.hentGyldigeValutakoder(gyldigFra, gyldigFra)

        // Then
        koderFør.map { it.kode } shouldNotContain Valutakode.BYN.name
        koderPå.map { it.kode } shouldContain Valutakode.BYN.name
    }

    @Test
    fun `skal ekskludere valutakode fra utgått dato`() {
        // Given
        val utgåttDato = Valutakode.ANG.utgåttDato!!

        // When
        val koderFør = service.hentGyldigeValutakoder(utgåttDato.minusDays(1), utgåttDato.minusDays(1))
        val koderPå = service.hentGyldigeValutakoder(utgåttDato, utgåttDato)

        // Then
        koderFør.map { it.kode } shouldContain Valutakode.ANG.name
        koderPå.map { it.kode } shouldNotContain Valutakode.ANG.name
    }

    @Test
    fun `skal kreve at valutakode er gyldig gjennom hele perioden`() {
        // Given
        val utgåttDato = Valutakode.BGN.utgåttDato!!
        val fom = utgåttDato.minusMonths(1)
        val tom = utgåttDato.plusMonths(1)

        // When
        val resultat = service.hentGyldigeValutakoder(fom, tom)

        // Then
        resultat.map { it.kode } shouldNotContain Valutakode.BGN.name
    }

    @Test
    fun `skal filtrere på fom når tom mangler`() {
        // Given
        val fom = LocalDate.of(2016, 7, 1)

        // When
        val resultat = service.hentGyldigeValutakoder(fom, null)

        // Then
        resultat.map { it.kode } shouldBe Valutakode.entries.filter { it.aktiv(fom) }.map { it.name }
    }

    @Test
    fun `skal returnere kode og visningsnavn`() {
        // When
        val resultat = service.hentGyldigeValutakoder(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 1, 1))

        // Then
        resultat.find { it.kode == Valutakode.USD.name }?.visningsnavn shouldBe Valutakode.USD.visningsnavn
    }

    @Test
    fun `skal feile når tom er før fom`() {
        // Given
        val fom = LocalDate.of(2025, 2, 1)
        val tom = LocalDate.of(2025, 1, 31)

        // When/Then
        shouldThrow<IllegalArgumentException> {
            service.hentGyldigeValutakoder(fom, tom)
        }
    }
}
