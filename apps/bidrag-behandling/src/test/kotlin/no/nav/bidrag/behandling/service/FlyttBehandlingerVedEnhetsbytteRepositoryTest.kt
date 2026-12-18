package no.nav.bidrag.behandling.service

import io.kotest.matchers.shouldBe
import no.nav.bidrag.behandling.TestContainerRunner
import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.database.datamodell.Rolle
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordelingRolle
import no.nav.bidrag.behandling.database.datamodell.json.VedtakDetaljer
import no.nav.bidrag.behandling.database.repository.BehandlingRepository
import no.nav.bidrag.behandling.utils.testdata.oppretteBehandling
import no.nav.bidrag.domene.enums.rolle.Rolletype
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@Transactional
class FlyttBehandlingerVedEnhetsbytteRepositoryTest : TestContainerRunner() {
    @Autowired
    private lateinit var repository: BehandlingRepository

    @Test
    fun `finner åpen behandling på saken uavhengig av enhet`() {
        val behandling = oppretteBehandling().apply {
            saksnummer = "1234567"
            behandlerEnhet = "9999"
        }
        repository.save(behandling)

        val resultat = repository.finnÅpneBehandlingerForEnhetsbytte("1234567")

        resultat.contains(behandling.id) shouldBe true
    }

    @Test
    fun `finner ikke behandling på annen sak`() {
        val behandling = oppretteBehandling().apply {
            saksnummer = "7654321"
        }
        repository.save(behandling)

        val resultat = repository.finnÅpneBehandlingerForEnhetsbytte("1234567")

        resultat.contains(behandling.id) shouldBe false
    }

    @Test
    fun `finner ikke behandling med vedtak`() {
        val behandling = oppretteBehandling().apply {
            saksnummer = "1234567"
            behandlerEnhet = "4833"
            vedtakDetaljer = VedtakDetaljer(vedtaksid = 123)
        }
        repository.save(behandling)

        val resultat = repository.finnÅpneBehandlingerForEnhetsbytte("1234567")

        resultat.contains(behandling.id) shouldBe false
    }

    @Test
    fun `finner åpen behandling med FF-rolle på saken`() {
        val behandling = behandlingMedRolle().apply {
            roller.single().forholdsmessigFordeling =
                roller.single().forholdsmessigFordeling!!.copy(behandlerenhet = "9999")
        }
        repository.save(behandling)

        val resultat = repository.finnÅpneBehandlingerForEnhetsbytte("1234567")

        resultat.contains(behandling.id) shouldBe true
    }

    @Test
    fun `finner ikke behandling med vedtak selv om FF-rollen tilhører saken`() {
        val behandling = behandlingMedRolle()
        behandling.vedtakDetaljer = VedtakDetaljer(vedtaksid = 123)
        repository.save(behandling)

        val resultat = repository.finnÅpneBehandlingerForEnhetsbytte("1234567")

        resultat.contains(behandling.id) shouldBe false
    }

    @Test
    fun `finner ikke behandling gjennom slettet FF-rolle`() {
        val behandling = behandlingMedRolle()
        behandling.roller.single().deleted = true
        repository.save(behandling)

        val resultat = repository.finnÅpneBehandlingerForEnhetsbytte("1234567")

        resultat.contains(behandling.id) shouldBe false
    }

    @Test
    fun `finner ikke slettet behandling på saken`() {
        val behandling = oppretteBehandling().apply {
            saksnummer = "1234567"
            deleted = true
        }
        repository.save(behandling)

        val resultat = repository.finnÅpneBehandlingerForEnhetsbytte("1234567")

        resultat.contains(behandling.id) shouldBe false
    }

    private fun behandlingMedRolle(
        saksnummer: String = "7654321",
        behandlerEnhet: String = "4833",
    ): Behandling {
        val behandling = oppretteBehandling().apply {
            this.saksnummer = saksnummer
            this.behandlerEnhet = behandlerEnhet
        }
        val rolle = Rolle(
            behandling = behandling,
            rolletype = Rolletype.BARN,
            ident = null,
            fødselsdato = LocalDate.parse("2010-01-01"),
            forholdsmessigFordeling = ForholdsmessigFordelingRolle(
                tilhørerSak = "1234567",
                behandlerenhet = "4833",
                delAvOpprinneligBehandling = true,
                erRevurdering = false,
                bidragsmottaker = null,
            ),
        )
        behandling.roller.add(rolle)
        return behandling
    }
}
