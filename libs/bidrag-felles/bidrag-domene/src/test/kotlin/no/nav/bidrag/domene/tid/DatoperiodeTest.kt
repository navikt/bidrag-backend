package no.nav.bidrag.domene.tid

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.LocalDate

internal class DatoperiodeTest {
    @Test
    fun `sortedBy sorterer rikitg`() {
        val nummer1 = Datoperiode("2021-01-01" to "2021-02-01")
        val nummer2 = Datoperiode("2021-01-01" to "2021-03-01")
        val nummer3 = Datoperiode("2021-01-01" to "2021-03-01")
        val nummer4 = Datoperiode("2021-02-01" to "2021-03-01")

        val sorted = listOf(nummer4, nummer3, nummer1, nummer2).sorted()

        sorted.first() shouldBe nummer1
        sorted[1] shouldBe nummer2
        sorted[2] shouldBe nummer3
        sorted[3] shouldBe nummer4
    }

    @Test
    fun `inneholder returnere true hvis dato er i perioden`() {
        val periode = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 5, 1))

        val inneholder = periode inneholder LocalDate.of(2019, 1, 1)

        inneholder shouldBe true
    }

    @Test
    fun `inneholder returnerer false for eksklusiv til-dato`() {
        val periode = Datoperiode(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 2, 1))

        val inneholder = periode.inneholder(LocalDate.of(2024, 2, 1))

        inneholder shouldBe false
    }

    @Test
    fun `inneholder returnere true hvis dato ikke er i perioden`() {
        val periode = Datoperiode(LocalDate.of(2019, 1, 2), LocalDate.of(2019, 5, 1))

        val inneholder = periode inneholder LocalDate.of(2019, 1, 1)

        inneholder shouldBe false
    }

    @Test
    fun `snitt returnerer lik periode for like perioder`() {
        val periode1 = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 5, 1))
        val periode2 = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 5, 1))

        val snitt = periode1 snitt periode2

        snitt shouldBe periode1
    }

    @Test
    fun `snitt returnerer null for periode uten overlapp`() {
        val periode1 = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 5, 1))
        val periode2 = Datoperiode(LocalDate.of(2018, 1, 1), LocalDate.of(2018, 12, 1))

        val snitt = periode1 snitt periode2

        snitt shouldBe null
    }

    @Test
    fun `overlapper returnerer false når til er lik fom i neste periode`() {
        val periode1 = Datoperiode(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 2, 1))
        val periode2 = Datoperiode(LocalDate.of(2024, 2, 1), LocalDate.of(2024, 3, 1))

        val overlapper = periode1.overlapper(periode2)
        val overlapperOmvendt = periode2.overlapper(periode1)

        overlapper shouldBe false
        overlapperOmvendt shouldBe false
    }

    @Test
    fun `overlapper returnerer true når neste periode starter før til`() {
        val periode1 = Datoperiode(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 2, 1))
        val periode2 = Datoperiode(LocalDate.of(2024, 1, 31), LocalDate.of(2024, 3, 1))

        val overlapper = periode1.overlapper(periode2)

        overlapper shouldBe true
    }

    @Test
    fun `snitt returnerer lik periode uansett hvilken periode som ligger til grunn`() {
        val periode1 = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 5, 1))
        val periode2 = Datoperiode(LocalDate.of(2019, 3, 1), LocalDate.of(2019, 12, 1))

        val snitt1til2 = periode1 snitt periode2
        val snitt2til1 = periode2 snitt periode1

        snitt1til2 shouldBe snitt2til1
        snitt1til2 shouldBe Datoperiode(LocalDate.of(2019, 3, 1), LocalDate.of(2019, 5, 1))
    }

    @Test
    fun `snitt returnerer åpen periode med tom = null hvis begge periodene har tom = null`() {
        val periode1 = Datoperiode(LocalDate.of(2019, 1, 1), null)
        val periode2 = Datoperiode(LocalDate.of(2019, 3, 1), null)

        val snitt = periode1 snitt periode2

        snitt shouldBe Datoperiode(LocalDate.of(2019, 3, 1), null)
    }

    @Test
    fun `snitt returnerer periode med tom lik verdien fra perioden som har verdi for tom hvis den ene er null`() {
        val periode1 = Datoperiode(LocalDate.of(2019, 1, 1), null)
        val periode2 = Datoperiode(LocalDate.of(2019, 3, 1), LocalDate.of(2019, 12, 1))

        val snitt = periode1 snitt periode2

        snitt shouldBe Datoperiode(LocalDate.of(2019, 3, 1), LocalDate.of(2019, 12, 1))
    }

    @Test
    fun `union returnerer lik periode for like perioder`() {
        val periode1 = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 5, 1))
        val periode2 = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 5, 1))

        val union = periode1 union periode2

        union shouldBe periode1
    }

    @Test
    fun `union returnerer riktig periode for påfølgende perioder`() {
        val periode1 = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 5, 31))
        val periode2 = Datoperiode(LocalDate.of(2018, 1, 1), LocalDate.of(2019, 1, 1))

        val union = periode1 union periode2

        union shouldBe Datoperiode(LocalDate.of(2018, 1, 1), LocalDate.of(2019, 5, 31))
    }

    @Test
    fun `union hvor en periode slutter med null retunere en åpen periode med tom = null`() {
        val periode1 = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 5, 31))
        val periode2 = Datoperiode(LocalDate.of(2018, 1, 1), null)

        val union = periode1 union periode2
        val union2 = periode2 union periode1

        union shouldBe union2
        union2 shouldBe Datoperiode(LocalDate.of(2018, 1, 1), null)
    }

    @Test
    fun `union kaster exception for perioder som ikke følger hverandre eller overlapper`() {
        val periode1 = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 5, 1))
        val periode2 = Datoperiode(LocalDate.of(2018, 1, 1), LocalDate.of(2018, 11, 1))

        val exception = assertThrows(IllegalStateException::class.java) {
            periode1 union periode2
        }
        exception.message shouldBe
            "Kan ikke lage union av perioder som $periode1 og $periode2 som ikke overlapper eller direkte følger hverandre."
    }

    @Test
    fun `union returnerer lik periode uansett hvilken periode som ligger til grunn`() {
        val periode1 = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 5, 1))
        val periode2 = Datoperiode(LocalDate.of(2019, 3, 1), LocalDate.of(2019, 12, 1))

        val union1til2 = periode1 union periode2
        val union2til1 = periode2 union periode1

        union1til2 shouldBe union2til1
        union1til2 shouldBe Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 12, 1))
    }

    @Test
    fun `inneholder returnerer true for periode som helt inneholder innsendt periode`() {
        val periode1 = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 3, 1))
        val periode2 = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 1, 1))

        val inneholder = periode1 inneholder periode2

        inneholder shouldBe true
    }

    @Test
    fun `inneholder returnerer false for periode som stikker utenfor innsendt periode`() {
        val periode1 = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 3, 1))
        val periode2 = Datoperiode(LocalDate.of(2019, 2, 1), LocalDate.of(2019, 4, 1))

        val inneholder = periode1 inneholder periode2

        inneholder shouldBe false
    }

    @Test
    fun `omsluttesAv returnerer true for periode som helt omsluttes av innsendt periode`() {
        val periode1 = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 1, 1))
        val periode2 = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 3, 1))

        val inneholder = periode1 omsluttesAv periode2

        inneholder shouldBe true
    }

    @Test
    fun `omsluttesAv returnerer false for periode som nesten omsluttes av innsendt periode`() {
        val periode1 = Datoperiode(LocalDate.of(2019, 2, 1), LocalDate.of(2019, 4, 1))
        val periode2 = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 3, 1))

        val inneholder = periode1 omsluttesAv periode2

        inneholder shouldBe false
    }

    @Test
    fun `overlapperIStartenAv returnerer true hvis denne perioden overlapper i starten av perioden som sendes inn`() {
        val periodeSomOverlapperStarten = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 2, 1))
        val periode = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 3, 1))

        val overlapperIStartenAv = periodeSomOverlapperStarten overlapperKunIStartenAv periode

        overlapperIStartenAv shouldBe true
    }

    @Test
    fun `overlapperIStartenAv returnerer false hvis denne perioden er lik den som sendes inn`() {
        val periodeSomErLik = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 3, 1))
        val periode = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 3, 1))

        val overlapperIStartenAv = periodeSomErLik overlapperKunIStartenAv periode

        overlapperIStartenAv shouldBe false
    }

    @Test
    fun `overlapperIStartenAv returnerer false hvis denne perioden er før den som sendes inn`() {
        val periodeSomErFør = Datoperiode(LocalDate.of(2018, 9, 1), LocalDate.of(2018, 12, 1))
        val periode = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 3, 1))

        val overlapperIStartenAv = periodeSomErFør overlapperKunIStartenAv periode

        overlapperIStartenAv shouldBe false
    }

    @Test
    fun `overlapperIStartenAv returnerer false hvis denne perioden starter etter den som sendes inn`() {
        val periodeSomErInneI = Datoperiode(LocalDate.of(2018, 9, 2), LocalDate.of(2018, 9, 25))
        val periode = Datoperiode(LocalDate.of(2018, 9, 1), LocalDate.of(2018, 9, 1))

        val overlapperIStartenAv = periodeSomErInneI overlapperKunIStartenAv periode

        overlapperIStartenAv shouldBe false
    }

    @Test
    fun `overlapperISluttenAv returnerer true hvis denne perioden overlapper i slutten av perioden som sendes inn`() {
        val periodeSomOverlapperSlutten = Datoperiode(LocalDate.of(2019, 2, 1), LocalDate.of(2019, 4, 1))
        val periode = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 3, 1))

        val overlapperISluttenAv = periodeSomOverlapperSlutten overlapperKunISluttenAv periode

        overlapperISluttenAv shouldBe true
    }

    @Test
    fun `overlapperISluttenAv returnerer false hvis denne perioden er lik den som sendes inn`() {
        val periodeSomErLik = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 3, 1))
        val periode = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 3, 1))

        val overlapperISluttenAv = periodeSomErLik overlapperKunISluttenAv periode

        overlapperISluttenAv shouldBe false
    }

    @Test
    fun `overlapperISluttenAv returnerer false hvis denne perioden er etter den som sendes inn`() {
        val periodeSomErEtter = Datoperiode(LocalDate.of(2019, 4, 1), LocalDate.of(2019, 4, 1))
        val periode = Datoperiode(LocalDate.of(2019, 1, 1), LocalDate.of(2019, 3, 1))

        val overlapperISluttenAv = periodeSomErEtter overlapperKunISluttenAv periode

        overlapperISluttenAv shouldBe false
    }

    @Test
    fun `overlapperISluttenAv returnerer false hvis denne perioden slutter før den som sendes inn`() {
        val periodeSomErInneI = Datoperiode(LocalDate.of(2018, 9, 2), LocalDate.of(2018, 9, 29))
        val periode = Datoperiode(LocalDate.of(2018, 9, 1), LocalDate.of(2018, 9, 1))

        val overlapperISluttenAv = periodeSomErInneI overlapperKunISluttenAv periode

        overlapperISluttenAv shouldBe false
    }

    @Test
    fun `lengdeIHeleMåneder feiler for perioder som ikke er hele måneder`() {
        val periode = Datoperiode(LocalDate.of(2018, 9, 2), LocalDate.of(2020, 5, 31))

        val exception = assertThrows(IllegalArgumentException::class.java) {
            periode.lengdeIHeleMåneder()
        }
        exception.message shouldBe
            "Forsøk på å beregne lengde i hele måneder for en periode som ikke er hele måneder: 2018-09-02 - 2020-05-31"
    }

    @Test
    fun `lengdeIHeleMåneder returnerer korrekt antall måneder for lange perioder`() {
        val periode = Datoperiode(LocalDate.of(2015, 9, 1), LocalDate.of(2028, 4, 1))

        val lengdeIHeleMåneder = periode.lengdeIHeleMåneder()

        lengdeIHeleMåneder shouldBe 151
    }

    @Test
    fun `lengdeIHeleMåneder returnerer korrekt antall måneder for korte perioder`() {
        val periode = Datoperiode(LocalDate.of(2015, 9, 1), LocalDate.of(2016, 1, 1))

        val lengdeIHeleMåneder = periode.lengdeIHeleMåneder()

        lengdeIHeleMåneder shouldBe 4
    }

    @Test
    fun `tom2til er null når input er null`() {
        (null as LocalDate?).tom2til() shouldBe null
    }

    @Test
    fun `tom2til er null når input er 9999-12-31`() {
        LocalDate.parse("9999-12-31").tom2til() shouldBe null
    }

    @Test
    fun `tom2til er null når input er 31-12-9999`() {
        LocalDate.parse("2026-11-30").tom2til() shouldBe LocalDate.parse("2026-12-01")
    }

    @Test
    fun `rangeTo omformer inklusiv til eksklusiv til`() {
        val periode = LocalDate.parse("2026-01-01")..LocalDate.parse("2026-11-30")
        periode shouldBe Datoperiode("2026-01-01", "2026-12-01")
    }

    @Test
    fun `rangeTo med tom=null opprettet åpen periode`() {
        val periode = LocalDate.parse("2026-01-01")..null
        periode shouldBe Datoperiode("2026-01-01", null)
    }

    @Test
    fun `rangeUntil oppretter periode`() {
        val periode = LocalDate.parse("2026-01-01")..<LocalDate.parse("2026-12-01")
        periode shouldBe Datoperiode("2026-01-01", "2026-12-01")
    }

    @Test
    fun `rangeUntil med til=null oppretter åpen periode`() {
        val periode = LocalDate.parse("2026-01-01")..<null
        periode shouldBe Datoperiode("2026-01-01", null)
    }

    @Test
    fun `periodiserte objekter returnerer perioder`() {
        val periodisert = TestPeriodeFraPeriodeTilDatoperiodisert(LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-01"))
        periodisert.periode shouldBe Datoperiode("2026-01-01", "2026-12-01")
        periodisert.årmånedsperiode shouldBe ÅrMånedsperiode("2026-01", "2026-12")
    }

    data class TestPeriodeFraPeriodeTilDatoperiodisert (override val periodeFra: LocalDate, override val periodeTil: LocalDate) : PeriodeFraPeriodeTilDatoperiodisert
}
