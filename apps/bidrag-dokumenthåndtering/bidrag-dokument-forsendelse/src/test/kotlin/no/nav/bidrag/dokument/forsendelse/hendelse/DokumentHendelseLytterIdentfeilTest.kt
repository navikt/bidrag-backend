package no.nav.bidrag.dokument.forsendelse.hendelse

import io.kotest.assertions.throwables.shouldThrow
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.bidrag.commons.util.IdentConsumer
import no.nav.bidrag.commons.util.KanoniskPersonidentitetException
import no.nav.bidrag.dokument.forsendelse.consumer.BidragDokumentConsumer
import no.nav.bidrag.dokument.forsendelse.persistence.database.datamodell.Ettersendingsoppgave
import no.nav.bidrag.dokument.forsendelse.persistence.database.datamodell.EttersendingsoppgaveVedlegg
import no.nav.bidrag.dokument.forsendelse.persistence.database.datamodell.Mottaker
import no.nav.bidrag.dokument.forsendelse.persistence.database.model.DokumentStatus
import no.nav.bidrag.dokument.forsendelse.persistence.database.model.ForsendelseStatus
import no.nav.bidrag.dokument.forsendelse.service.dao.DokumentTjeneste
import no.nav.bidrag.dokument.forsendelse.service.dao.ForsendelseTjeneste
import no.nav.bidrag.dokument.forsendelse.utils.nyttDokument
import no.nav.bidrag.dokument.forsendelse.utils.opprettForsendelse2
import no.nav.bidrag.generer.testdata.person.genererFødselsnummer
import org.junit.jupiter.api.Test

class DokumentHendelseLytterIdentfeilTest {
    private val bidragDokumentConsumer = mockk<BidragDokumentConsumer>()
    private val dokumentTjeneste = mockk<DokumentTjeneste>()
    private val forsendelseTjeneste = mockk<ForsendelseTjeneste>()
    private val journalpostKafkaHendelseProdusent = mockk<JournalpostKafkaHendelseProdusent>(relaxed = true)
    private val identConsumer = mockk<IdentConsumer>()

    private val lytter =
        DokumentHendelseLytter(
            bidragDokumentConsumer = bidragDokumentConsumer,
            dokumentTjeneste = dokumentTjeneste,
            forsendelseTjeneste = forsendelseTjeneste,
            journalpostKafkaHendelseProdusent = journalpostKafkaHendelseProdusent,
            ferdigstillForsendelseService = mockk(relaxed = true),
            distribusjonService = mockk(relaxed = true),
            synkroniserDokumentStatusEnabled = true,
            identConsumer = identConsumer,
        )

    @Test
    fun `skal kaste feil i identoppslaget videre, slik at synkroniseringen rulles tilbake og prøves på nytt`() {
        val forsendelse =
            opprettForsendelse2(
                status = ForsendelseStatus.FERDIGSTILT,
                mottaker = Mottaker(ident = genererFødselsnummer()),
                medId = true,
                dokumenter = listOf(nyttDokument(dokumentStatus = DokumentStatus.UNDER_REDIGERING)),
            )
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
        val dokument = forsendelse.dokumenter.first()

        every { bidragDokumentConsumer.erFerdigstilt(any()) } returns true
        every { dokumentTjeneste.hentDokumenterMedReferanse(any()) } returns listOf(dokument)
        every { dokumentTjeneste.lagreDokument(any()) } answers { firstArg() }
        every { forsendelseTjeneste.hentForsendelseInitaliserDokumenter(any()) } returns forsendelse
        every { identConsumer.hentPersonidenter(any()) } throws RuntimeException("bidrag-person feiler")

        shouldThrow<KanoniskPersonidentitetException> {
            lytter.sjekkOmDokumentErFerdigstiltOgOppdaterStatus(dokument, oppdaterStatus = true)
        }
        verify(exactly = 0) { journalpostKafkaHendelseProdusent.publiserForsendelse(any()) }
    }
}
