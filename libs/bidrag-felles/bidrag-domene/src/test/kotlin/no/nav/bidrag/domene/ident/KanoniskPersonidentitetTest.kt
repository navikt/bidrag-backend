package no.nav.bidrag.domene.ident

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

internal class KanoniskPersonidentitetTest {
    private val fnr = Personident("15507600333")
    private val dnr = Personident("55507608360")
    private val npid = Personident("01234567890")
    private val annenPerson = Personident("29422059278")

    private val identitet =
        KanoniskPersonidentitet(
            gjeldende = fnr,
            folkeregisteridenter = listOf(fnr, dnr),
            npid = listOf(npid),
        )

    @Test
    fun `skal dele identene i fnr, dnr og npid`() {
        identitet.fnr shouldBe setOf(fnr)
        identitet.dnr shouldBe setOf(dnr)
        identitet.npid shouldBe setOf(npid)
        identitet.alle shouldBe setOf(fnr, dnr, npid)
    }

    @Test
    fun `skal kjenne igjen alle identene til personen`() {
        (fnr in identitet) shouldBe true
        (dnr.verdi in identitet) shouldBe true
        (npid in identitet.npid) shouldBe true
        (dnr in identitet.npid) shouldBe false
        (annenPerson in identitet) shouldBe false
    }

    @Test
    fun `skal ta med gjeldende ident selv om den mangler i listene`() {
        val kunGjeldende = KanoniskPersonidentitet(gjeldende = dnr)

        kunGjeldende.alle shouldBe setOf(dnr)
        kunGjeldende.dnr shouldBe setOf(dnr)
        KanoniskPersonidentitet.kunGittIdent(fnr).alle shouldBe setOf(fnr)
    }

    @Test
    fun `skal være like når identene er like, uansett gjeldende ident`() {
        val medDnrSomGjeldende = KanoniskPersonidentitet(gjeldende = dnr, folkeregisteridenter = listOf(fnr), npid = listOf(npid))

        medDnrSomGjeldende shouldBe identitet
        medDnrSomGjeldende.hashCode() shouldBe identitet.hashCode()
    }

    @Test
    fun `skal maskere identene i toString`() {
        identitet.toString().contains(fnr.verdi) shouldBe false
    }

    @Test
    fun `skal kunne lages med en ident som ikke er et identnummer`() {
        val samhandler = Personident("Z994535")

        (samhandler in KanoniskPersonidentitet.kunGittIdent(samhandler)) shouldBe true
    }
}
