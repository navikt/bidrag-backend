package no.nav.bidrag.dokument.forsendelse.utvidelser

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import no.nav.bidrag.commons.util.IdentConsumer
import no.nav.bidrag.commons.util.KanoniskPersonidentitetException
import no.nav.bidrag.dokument.forsendelse.persistence.database.datamodell.Ettersendingsoppgave
import no.nav.bidrag.dokument.forsendelse.persistence.database.datamodell.EttersendingsoppgaveVedlegg
import no.nav.bidrag.dokument.forsendelse.persistence.database.datamodell.Forsendelse
import no.nav.bidrag.dokument.forsendelse.persistence.database.datamodell.Mottaker
import no.nav.bidrag.dokument.forsendelse.persistence.database.model.ForsendelseStatus
import no.nav.bidrag.dokument.forsendelse.utils.GJELDER_IDENT
import no.nav.bidrag.dokument.forsendelse.utils.opprettForsendelse2
import no.nav.bidrag.generer.testdata.person.genererFødselsnummer
import no.nav.bidrag.transport.person.Identgruppe
import no.nav.bidrag.transport.person.PersonidentDto
import org.junit.jupiter.api.Test

class MottakerErGjelderTest {
    private val annenIdent = genererFødselsnummer()
    private val identConsumer = mockk<IdentConsumer>()

    private fun forsendelseMedEttersendingsoppgave(mottakerIdent: String): Forsendelse {
        val forsendelse = opprettForsendelse2(status = ForsendelseStatus.FERDIGSTILT, mottaker = Mottaker(ident = mottakerIdent), medId = true)
        val ettersendingsoppgave =
            Ettersendingsoppgave(
                tittel = "Ettersendingsoppgave tittel",
                innsendingsfristDager = 18,
                ettersendelseForJournalpostId = "123",
                skjemaId = "NAV_SKJEMA",
                innsendingsId = null,
                forsendelse = forsendelse,
            )
        ettersendingsoppgave.vedleggsliste =
            mutableSetOf(EttersendingsoppgaveVedlegg(tittel = "Vedlegg tittel", skjemaId = "N6_BL", ettersendingsoppgave = ettersendingsoppgave))
        forsendelse.ettersendingsoppgave = ettersendingsoppgave
        return forsendelse
    }

    @Test
    fun `skal kunne distribueres når mottaker er gjelder med en annen ident`() {
        every { identConsumer.hentPersonidenter(GJELDER_IDENT) } returns
            listOf(
                PersonidentDto(GJELDER_IDENT, false, Identgruppe.FOLKEREGISTERIDENT),
                PersonidentDto(annenIdent, true, Identgruppe.FOLKEREGISTERIDENT),
            )

        forsendelseMedEttersendingsoppgave(annenIdent).kanDistribueres(identConsumer) shouldBe true
    }

    @Test
    fun `skal ikke kunne distribueres når mottaker er en annen person`() {
        every { identConsumer.hentPersonidenter(GJELDER_IDENT) } returns
            listOf(PersonidentDto(GJELDER_IDENT, false, Identgruppe.FOLKEREGISTERIDENT))

        forsendelseMedEttersendingsoppgave(annenIdent).kanDistribueres(identConsumer) shouldBe false
    }

    @Test
    fun `skal kaste feilen videre når oppslaget i bidrag-person feiler`() {
        every { identConsumer.hentPersonidenter(any()) } throws RuntimeException("bidrag-person feiler")

        shouldThrow<KanoniskPersonidentitetException> {
            forsendelseMedEttersendingsoppgave(annenIdent).mottakerErGjelder(identConsumer)
        }
    }

    @Test
    fun `skal kaste feilen videre fra kanDistribueres når oppslaget i bidrag-person feiler`() {
        every { identConsumer.hentPersonidenter(any()) } throws RuntimeException("bidrag-person feiler")

        shouldThrow<KanoniskPersonidentitetException> {
            forsendelseMedEttersendingsoppgave(annenIdent).kanDistribueres(identConsumer)
        }
    }

    @Test
    fun `skal gi usann når PDL ikke kjenner identen`() {
        every { identConsumer.hentPersonidenter(any()) } returns null

        forsendelseMedEttersendingsoppgave(annenIdent).mottakerErGjelder(identConsumer) shouldBe false
    }
}
