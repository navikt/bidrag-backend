package no.nav.bidrag.behandling.kafka

import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrowExactly
import io.mockk.every
import io.mockk.mockk
import no.nav.bidrag.behandling.utils.testdata.SAKSNUMMER
import no.nav.bidrag.behandling.utils.testdata.opprettVedtakhendelse
import no.nav.bidrag.behandling.utils.testdata.testdataBM
import no.nav.bidrag.behandling.utils.testdata.testdataBP
import no.nav.bidrag.behandling.utils.testdata.testdataBarn1
import no.nav.bidrag.commons.util.IdentConsumer
import no.nav.bidrag.commons.util.KanoniskPersonidentitetException
import no.nav.bidrag.domene.enums.vedtak.Beslutningstype
import no.nav.bidrag.domene.enums.vedtak.Innkrevingstype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.transport.behandling.vedtak.Stønadsendring
import no.nav.bidrag.transport.felles.commonObjectmapper
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.junit.jupiter.api.Test

class VedtakHendelseListenerTest {
    private val identConsumer = mockk<IdentConsumer>()

    @Test
    fun `skal kaste videre når bidrag-person feiler, slik at Kafka prøver meldingen på nytt`() {
        every { identConsumer.hentPersonidenter(any()) } throws RuntimeException("bidrag-person svarer ikke")

        shouldThrowExactly<KanoniskPersonidentitetException> { listener().prossesserVedtakHendelse(meldingMedInnkrevingForBP()) }
    }

    @Test
    fun `skal ikke kaste videre når PDL ikke kjenner identen til BP`() {
        every { identConsumer.hentPersonidenter(any()) } returns null

        shouldNotThrowAny { listener().prossesserVedtakHendelse(meldingMedInnkrevingForBP()) }
    }

    private fun listener() = VedtakHendelseListener(
        forsendelseService = mockk(relaxed = true),
        behandlingService = mockk(relaxed = true),
        notatOpplysningerService = mockk(relaxed = true),
        grunnlagService = mockk(relaxed = true),
        behandlingRepository = mockk(relaxed = true),
        forholdsmessigFordelingService = mockk(relaxed = true),
        vedtakConsumer = mockk(relaxed = true),
        identConsumer = identConsumer,
    )

    private fun meldingMedInnkrevingForBP(): ConsumerRecord<String, String> {
        val vedtakHendelse =
            opprettVedtakhendelse(1, 1, stonadType = Stønadstype.BIDRAG).copy(
                behandlingsreferanseListe = emptyList(),
                stønadsendringListe =
                listOf(
                    Stønadsendring(
                        type = Stønadstype.BIDRAG,
                        eksternReferanse = "",
                        beslutning = Beslutningstype.ENDRING,
                        førsteIndeksreguleringsår = 2024,
                        innkreving = Innkrevingstype.MED_INNKREVING,
                        kravhaver = Personident(testdataBarn1.ident),
                        mottaker = Personident(testdataBM.ident),
                        omgjørVedtakId = 1,
                        periodeListe = emptyList(),
                        sak = Saksnummer(SAKSNUMMER),
                        skyldner = Personident(testdataBP.ident),
                    ),
                ),
            )
        return ConsumerRecord("", 1, 1, "", commonObjectmapper.writeValueAsString(vedtakHendelse))
    }
}
