package no.nav.bidrag.automatiskjobb.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import no.nav.bidrag.automatiskjobb.domene.Endringsmelding
import no.nav.bidrag.automatiskjobb.persistence.entity.Barn
import no.nav.bidrag.automatiskjobb.persistence.repository.BarnRepository
import no.nav.bidrag.commons.util.IdentConsumer
import no.nav.bidrag.generer.testdata.person.genererFødselsnummer
import no.nav.bidrag.transport.person.Identgruppe
import no.nav.bidrag.transport.person.PersonidentDto
import org.junit.jupiter.api.Test
import java.time.LocalDate

class PersonHendelseServiceTest {
    private val tidligereIdent = genererFødselsnummer()
    private val gjeldendeIdent = genererFødselsnummer()
    private val barnRepository = mockk<BarnRepository>(relaxed = true)
    private val identConsumer = mockk<IdentConsumer>()
    private val service = PersonHendelseService(barnRepository, identConsumer)

    @Test
    fun `skal oppdatere kravhaver til gjeldende ident fra oppslag uten cache`() {
        // Den cachede oppslaget gir den tidligere identen som gjeldende. Hendelsen skal ikke bruke det.
        every { identConsumer.hentPersonidenter(any()) } returns
            listOf(PersonidentDto(tidligereIdent, false, Identgruppe.FOLKEREGISTERIDENT))
        every { identConsumer.sjekkIdent(any()) } returns tidligereIdent
        every { identConsumer.hentPersonidenterBulk(any()) } returns
            mapOf(
                tidligereIdent to
                    listOf(
                        PersonidentDto(gjeldendeIdent, false, Identgruppe.FOLKEREGISTERIDENT),
                        PersonidentDto(tidligereIdent, true, Identgruppe.FOLKEREGISTERIDENT),
                    ),
            )
        val barn = Barn(saksnummer = "2600001", kravhaver = tidligereIdent, skyldner = null, fødselsdato = LocalDate.of(2015, 3, 1))
        every { barnRepository.findAllByKravhaver(tidligereIdent) } returns listOf(barn)
        every { barnRepository.findAllBySkyldner(any()) } returns emptyList()
        val lagret = slot<Barn>()
        every { barnRepository.save(capture(lagret)) } answers { lagret.captured }

        service.behandlePersonHendelse(Endringsmelding(aktørid = "1234567890123", personidenter = setOf(tidligereIdent)))

        verify(exactly = 1) { barnRepository.save(any()) }
        lagret.captured.kravhaver shouldBe gjeldendeIdent
    }

    @Test
    fun `skal ikke slå opp identer når ingen barn har identen`() {
        every { barnRepository.findAllByKravhaver(any()) } returns emptyList()
        every { barnRepository.findAllBySkyldner(any()) } returns emptyList()

        service.behandlePersonHendelse(Endringsmelding(aktørid = "1234567890123", personidenter = setOf(tidligereIdent)))

        verify(exactly = 0) { identConsumer.hentPersonidenterBulk(any()) }
        verify(exactly = 0) { barnRepository.save(any()) }
    }

    @Test
    fun `skal kaste feilen videre og ikke lagre når bidrag-person feiler`() {
        every { identConsumer.hentPersonidenterBulk(any()) } throws RuntimeException("bidrag-person feiler")
        val barn = Barn(saksnummer = "2600001", kravhaver = tidligereIdent, skyldner = null, fødselsdato = LocalDate.of(2015, 3, 1))
        every { barnRepository.findAllByKravhaver(tidligereIdent) } returns listOf(barn)
        every { barnRepository.findAllBySkyldner(any()) } returns emptyList()

        shouldThrow<RuntimeException> {
            service.behandlePersonHendelse(Endringsmelding(aktørid = "1234567890123", personidenter = setOf(tidligereIdent)))
        }

        verify(exactly = 0) { barnRepository.save(any()) }
    }

    @Test
    fun `skal beholde identen når PDL ikke kjenner den`() {
        every { identConsumer.hentPersonidenterBulk(any()) } returns emptyMap()
        val barn = Barn(saksnummer = "2600001", kravhaver = tidligereIdent, skyldner = null, fødselsdato = LocalDate.of(2015, 3, 1))
        every { barnRepository.findAllByKravhaver(tidligereIdent) } returns listOf(barn)
        every { barnRepository.findAllBySkyldner(any()) } returns emptyList()
        val lagret = slot<Barn>()
        every { barnRepository.save(capture(lagret)) } answers { lagret.captured }

        service.behandlePersonHendelse(Endringsmelding(aktørid = "1234567890123", personidenter = setOf(tidligereIdent)))

        lagret.captured.kravhaver shouldBe tidligereIdent
    }
}
