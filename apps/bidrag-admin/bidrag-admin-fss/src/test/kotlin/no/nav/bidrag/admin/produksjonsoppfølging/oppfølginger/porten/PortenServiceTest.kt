package no.nav.bidrag.admin.produksjonsoppfølging.oppfølginger.porten

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.bidrag.admin.produksjonsoppfølging.jira.JiraService
import no.nav.bidrag.admin.produksjonsoppfølging.jira.dto.JiraSak
import no.nav.bidrag.commons.service.slack.SlackService
import org.junit.jupiter.api.Test

class PortenServiceTest {
    private val slackService = mockk<SlackService>(relaxed = true)
    private val jiraService = mockk<JiraService>(relaxUnitFun = true)
    private val portenService = PortenService(slackService, jiraService)

    @Test
    fun `skal maskere alle fødselsnumre i tittelen før varsling til Slack`() {
        every { jiraService.finnÅpnePortenSakerUtenSlackLabel() } returns
            mutableListOf(JiraSak("FAGSYSTEM-123", "Feil i sak 1234567 for 00000012345 og 000000 23456"))

        portenService.folgOpp()

        verify(exactly = 1) {
            slackService.sendMelding(
                melding = ":left_speech_bubble: *<https://jira.adeo.no/browse/FAGSYSTEM-123|FAGSYSTEM-123> mottatt*",
                markdownTekst = "Feil i sak 1234567 for [MASKERT] og [MASKERT]",
            )
        }
    }

    @Test
    fun `skal varsle i Slack også når saken mangler tittel`() {
        every { jiraService.finnÅpnePortenSakerUtenSlackLabel() } returns
            mutableListOf(JiraSak("FAGSYSTEM-123", null))

        portenService.folgOpp()

        verify(exactly = 1) {
            slackService.sendMelding(melding = ":left_speech_bubble: *<https://jira.adeo.no/browse/FAGSYSTEM-123|FAGSYSTEM-123> mottatt*")
        }
    }
}
