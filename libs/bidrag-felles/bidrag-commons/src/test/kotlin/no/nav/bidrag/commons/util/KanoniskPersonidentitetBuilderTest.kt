package no.nav.bidrag.commons.util

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.throwables.shouldThrowExactly
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import no.nav.bidrag.domene.ident.KanoniskPersonidentitet
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.transport.person.Identgruppe
import no.nav.bidrag.transport.person.PersonidentDto
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.web.client.HttpServerErrorException

class KanoniskPersonidentitetBuilderTest {
    private val identConsumer: IdentConsumer = mockk()

    private val fnr = Personident("15507600333")
    private val dnr = Personident("55507608360")
    private val npid = Personident("01234567890")
    private val annenPerson = Personident("29422059278")

    private val identerTilPersonen =
        listOf(
            PersonidentDto(fnr.verdi, false, Identgruppe.FOLKEREGISTERIDENT),
            PersonidentDto(dnr.verdi, true, Identgruppe.FOLKEREGISTERIDENT),
            PersonidentDto(npid.verdi, true, Identgruppe.NPID),
        )

    private val bidragPersonNede = HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE, "", HttpHeaders.EMPTY, ByteArray(0), null)

    @Test
    fun `skal lage identitet med alle identene når det spørres med en tidligere ident`() {
        every { identConsumer.hentPersonidenter(dnr.verdi) } returns identerTilPersonen

        val identitet = KanoniskPersonidentitet.builder(identConsumer).ident(dnr).build()

        identitet.gjeldende shouldBe fnr
        identitet.alle shouldBe setOf(fnr, dnr, npid)
        identitet.npid shouldBe setOf(npid)
    }

    @Test
    fun `skal kaste feil når bidrag-person feiler`() {
        every { identConsumer.hentPersonidenter(dnr.verdi) } throws bidragPersonNede

        shouldThrowExactly<KanoniskPersonidentitetException> {
            KanoniskPersonidentitet.builder(identConsumer).ident(dnr).build()
        }
    }

    @Test
    fun `skal kaste feil når PDL ikke kjenner identen`() {
        every { identConsumer.hentPersonidenter(dnr.verdi) } returns null

        shouldThrow<IdentIkkeKjentIPdlException> {
            KanoniskPersonidentitet.builder(identConsumer).ident(dnr).build()
        }
    }

    @Test
    fun `skal bruke den gitte identen når kalleren ber om det og bidrag-person feiler`() {
        every { identConsumer.hentPersonidenter(dnr.verdi) } throws bidragPersonNede

        val identitet = KanoniskPersonidentitet.builder(identConsumer).ident(dnr).brukGittIdentHvisBidragPersonFeiler().build()

        identitet.alle shouldBe setOf(dnr)
    }

    @Test
    fun `skal lage identiteter for flere personer i ett kall`() {
        every { identConsumer.hentPersonidenterBulk(setOf(dnr.verdi, annenPerson.verdi)) } returns
            mapOf(
                dnr.verdi to identerTilPersonen,
                annenPerson.verdi to listOf(PersonidentDto(annenPerson.verdi, false, Identgruppe.FOLKEREGISTERIDENT)),
            )

        val identiteter = KanoniskPersonidentitet.builder(identConsumer).identer(listOf(dnr, annenPerson)).buildBulk()

        identiteter.getValue(dnr).gjeldende shouldBe fnr
        identiteter.getValue(annenPerson).alle shouldBe setOf(annenPerson)
    }

    @Test
    fun `skal kaste feil i bulk når PDL ikke kjenner en av identene`() {
        every { identConsumer.hentPersonidenterBulk(setOf(dnr.verdi, annenPerson.verdi)) } returns mapOf(dnr.verdi to identerTilPersonen)

        shouldThrow<IdentIkkeKjentIPdlException> {
            KanoniskPersonidentitet.builder(identConsumer).identer(listOf(dnr, annenPerson)).buildBulk()
        }
    }

    @Test
    fun `skal bruke de gitte identene i bulk når kalleren ber om det og bidrag-person feiler`() {
        every { identConsumer.hentPersonidenterBulk(any()) } throws bidragPersonNede

        val identiteter =
            KanoniskPersonidentitet
                .builder(identConsumer)
                .identer(listOf(dnr, annenPerson))
                .brukGittIdentHvisBidragPersonFeiler()
                .buildBulk()

        identiteter.getValue(dnr).alle shouldBe setOf(dnr)
        identiteter.getValue(annenPerson).alle shouldBe setOf(annenPerson)
    }

    @Test
    fun `skal kjenne igjen alle identene til personen i sjekken for samme person`() {
        every { identConsumer.hentPersonidenter(dnr.verdi) } returns identerTilPersonen

        val erSammePerson = identConsumer.sammePersonSom(dnr.verdi)

        erSammePerson(fnr.verdi) shouldBe true
        erSammePerson(npid.verdi) shouldBe true
        erSammePerson(annenPerson.verdi) shouldBe false
        erSammePerson(null) shouldBe false
    }

    @Test
    fun `skal sammenligne direkte når identen ikke er en personident`() {
        val erSammeSamhandler = identConsumer.sammePersonSom("80000345435")

        erSammeSamhandler("80000345435") shouldBe true
        erSammeSamhandler(fnr.verdi) shouldBe false
        identConsumer.sammePersonSom(null)(fnr.verdi) shouldBe false
    }

    @Test
    fun `hentGjeldendeIdenter skal gi gjeldende ident og utelate identer som PDL ikke kjenner`() {
        every { identConsumer.hentPersonidenterBulk(setOf(dnr.verdi, annenPerson.verdi)) } returns
            mapOf(dnr.verdi to identerTilPersonen, annenPerson.verdi to emptyList())

        identConsumer.hentGjeldendeIdenter(listOf(dnr.verdi, annenPerson.verdi)) shouldBe mapOf(dnr.verdi to fnr.verdi)
    }

    @Test
    fun `hentGjeldendeIdenter skal kaste feilen videre når bidrag-person feiler`() {
        every { identConsumer.hentPersonidenterBulk(any()) } throws bidragPersonNede

        val feil = shouldThrow<KanoniskPersonidentitetException> { identConsumer.hentGjeldendeIdenter(listOf(dnr.verdi)) }
        feil.cause shouldBe bidragPersonNede
    }
}
