package no.nav.bidrag.dokument.forsendelse.hendelse

import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.matchers.shouldBe
import no.nav.bidrag.dokument.forsendelse.persistence.database.datamodell.Ettersendingsoppgave
import no.nav.bidrag.dokument.forsendelse.persistence.database.datamodell.EttersendingsoppgaveVedlegg
import no.nav.bidrag.dokument.forsendelse.persistence.database.model.DokumentArkivSystem
import no.nav.bidrag.dokument.forsendelse.persistence.database.model.DokumentStatus
import no.nav.bidrag.dokument.forsendelse.service.dao.ForsendelseTjeneste
import no.nav.bidrag.dokument.forsendelse.utils.jsonToString
import no.nav.bidrag.dokument.forsendelse.utils.nyttDokument
import no.nav.bidrag.dokument.forsendelse.utils.opprettForsendelse2
import no.nav.bidrag.dokument.forsendelse.utils.opprettHendelse
import no.nav.bidrag.transport.dokument.DokumentStatusDto
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.TestPropertySource

/**
 * Hendelsen behandles utenfor en transaksjon, slik at ettersendingsoppgaven på forsendelsen ikke er lastet når
 * det sjekkes om forsendelsen kan distribueres. Testoppsettet laster ellers data utenfor transaksjon, slik prod ikke gjør.
 */
@TestPropertySource(properties = ["spring.jpa.properties.hibernate.enable_lazy_load_no_trans=false"])
class DokumentHendelseEttersendingsoppgaveTest : KafkaHendelseTestRunner() {
    @Autowired
    private lateinit var dokumentHendelseLytter: DokumentHendelseLytter

    @Autowired
    private lateinit var forsendelseTjeneste: ForsendelseTjeneste

    @Test
    fun `skal behandle ferdigstilt hendelse for forsendelse med ettersendingsoppgave uten å feile`() {
        val forsendelse =
            opprettForsendelse2(
                dokumenter =
                listOf(
                    nyttDokument(
                        dokumentStatus = DokumentStatus.UNDER_REDIGERING,
                        arkivsystem = DokumentArkivSystem.UKJENT,
                    ),
                ),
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
            mutableSetOf(
                EttersendingsoppgaveVedlegg(
                    tittel = "Vedlegg tittel",
                    skjemaId = "N6_BL",
                    ettersendingsoppgave = ettersendingsoppgave,
                ),
            )
        forsendelse.ettersendingsoppgave = ettersendingsoppgave
        val forsendelseId = testDataManager.lagreForsendelse(forsendelse).forsendelseId!!
        val dokumentreferanse = forsendelseTjeneste.hentForsendelseInitaliserDokumenter(forsendelseId)!!.dokumenter[0].dokumentreferanse
        val hendelse = opprettHendelse(dokumentreferanse, status = DokumentStatusDto.FERDIGSTILT)

        shouldNotThrowAny {
            dokumentHendelseLytter.prossesserDokumentHendelse(ConsumerRecord("bidrag.dokument", 0, 0L, "nokkel", jsonToString(hendelse)))
        }

        forsendelseTjeneste.hentForsendelseInitaliserDokumenter(forsendelseId)!!.dokumenter[0].dokumentStatus shouldBe DokumentStatus.FERDIGSTILT
    }
}
