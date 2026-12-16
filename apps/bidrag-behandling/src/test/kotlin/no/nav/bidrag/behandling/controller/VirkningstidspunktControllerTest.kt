package no.nav.bidrag.behandling.controller

import io.kotest.assertions.throwables.shouldThrow
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.bidrag.behandling.controller.v2.VirkningstidspunktController
import no.nav.bidrag.behandling.dto.v1.behandling.OppdaterVarsletHjemmelRequestDto
import no.nav.bidrag.behandling.service.BehandlingService
import no.nav.bidrag.behandling.service.VirkningstidspunktService
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.web.client.HttpClientErrorException

class VirkningstidspunktControllerTest {
    private val virkningstidspunktService: VirkningstidspunktService = mockk(relaxed = true)
    private val behandlingService: BehandlingService = mockk()
    private val controller = VirkningstidspunktController(virkningstidspunktService, mockk(relaxed = true), behandlingService)

    @Test
    fun `skal ikke lagre varslet hjemmel når saksbehandler ikke har tilgang til behandlingen`() {
        every { behandlingService.hentBehandlingById(1) } throws HttpClientErrorException(HttpStatus.FORBIDDEN)

        shouldThrow<HttpClientErrorException> {
            controller.oppdatereVarsletHjemmel(1, OppdaterVarsletHjemmelRequestDto(idRolle = 2))
        }

        verify(exactly = 0) { virkningstidspunktService.oppdaterVarsletHjemmel(any(), any()) }
    }
}
