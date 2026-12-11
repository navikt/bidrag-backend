package no.nav.bidrag.behandling.service.forholdsmessigfordeling

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.every
import io.mockk.mockk
import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.database.datamodell.Rolle
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.generer.testdata.person.genererFødselsnummer
import org.junit.jupiter.api.Test

class BarnNøkkelTest {
    private val tidligereIdent = genererFødselsnummer()
    private val gjeldendeIdent = genererFødselsnummer()
    private val nøkkel = ForholdsmessigFordelingService.BarnNøkkel { if (it == tidligereIdent) gjeldendeIdent else it }

    private fun søknadsbarn(
        ident: String,
        stønadstype: Stønadstype?,
    ): Rolle {
        val behandling = mockk<Behandling> { every { stonadstype } returns Stønadstype.BIDRAG }
        return mockk {
            every { this@mockk.ident } returns ident
            every { this@mockk.stønadstype } returns stønadstype
            every { this@mockk.behandling } returns behandling
        }
    }

    @Test
    fun `søknadsbarn og kravhaver med ulike identer for samme barn skal gi samme nøkkel`() {
        val kravhaver = SakKravhaver(saksnummer = "2600001", kravhaver = gjeldendeIdent, stønadstype = Stønadstype.BIDRAG)

        nøkkel.søknadsbarn(søknadsbarn(tidligereIdent, Stønadstype.BIDRAG)) shouldBe nøkkel.kravhaver(kravhaver)
    }

    @Test
    fun `søknadsbarn uten stønadstype skal bruke stønadstypen til behandlingen`() {
        val kravhaver = SakKravhaver(saksnummer = "2600001", kravhaver = tidligereIdent, stønadstype = Stønadstype.BIDRAG)

        nøkkel.søknadsbarn(søknadsbarn(gjeldendeIdent, null)) shouldBe nøkkel.kravhaver(kravhaver)
    }

    @Test
    fun `samme barn med ulike stønadstyper skal gi ulike nøkler`() {
        val kravhaver = SakKravhaver(saksnummer = "2600001", kravhaver = gjeldendeIdent, stønadstype = Stønadstype.BIDRAG18AAR)

        nøkkel.søknadsbarn(søknadsbarn(tidligereIdent, Stønadstype.BIDRAG)) shouldNotBe nøkkel.kravhaver(kravhaver)
    }

    @Test
    fun `skal finne kravhaveren for barnet når kravhaveren har en tidligere ident`() {
        val kravhaver = SakKravhaver(saksnummer = "2600001", kravhaver = tidligereIdent, stønadstype = Stønadstype.BIDRAG)
        val annenKravhaver = SakKravhaver(saksnummer = "2600001", kravhaver = genererFødselsnummer(), stønadstype = Stønadstype.BIDRAG)

        nøkkel.finnKravhaver(listOf(annenKravhaver, kravhaver), søknadsbarn(gjeldendeIdent, Stønadstype.BIDRAG)) shouldBe kravhaver
    }

    @Test
    fun `skal ikke finne kravhaveren for barnet med en annen stønadstype`() {
        val kravhaver = SakKravhaver(saksnummer = "2600001", kravhaver = tidligereIdent, stønadstype = Stønadstype.BIDRAG18AAR)

        nøkkel.finnKravhaver(listOf(kravhaver), søknadsbarn(gjeldendeIdent, Stønadstype.BIDRAG)) shouldBe null
    }
}
