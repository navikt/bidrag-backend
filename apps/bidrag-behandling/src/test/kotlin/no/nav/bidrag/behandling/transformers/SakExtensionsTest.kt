package no.nav.bidrag.behandling.transformers

import io.kotest.matchers.shouldBe
import no.nav.bidrag.commons.service.forsendelse.bidragspliktig
import no.nav.bidrag.domene.enums.rolle.Rolletype
import no.nav.bidrag.domene.enums.sak.Bidragssakstatus
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.ident.KanoniskPersonidentitet
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.organisasjon.Enhetsnummer
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.transport.sak.BidragssakDto
import no.nav.bidrag.transport.sak.RolleDto
import org.junit.jupiter.api.Test
import java.time.LocalDate

class SakExtensionsTest {
    private val tidligereIdent = Personident("55507608360")
    private val gjeldendeIdent = Personident("15507600333")
    private val annenPerson = Personident("29422059278")

    private fun sakMedBp(bp: Personident) = BidragssakDto(
        eierfogd = Enhetsnummer("4806"),
        saksnummer = Saksnummer("2600001"),
        saksstatus = Bidragssakstatus.IN,
        kategori = Sakskategori.NASJONAL,
        opprettetDato = LocalDate.now(),
        levdeAdskilt = false,
        ukjentPart = false,
        roller = listOf(RolleDto(fødselsnummer = bp, type = Rolletype.BIDRAGSPLIKTIG)),
    )

    @Test
    fun `skal finne saken når BP har en annen ident i saken enn den det spørres med`() {
        val bp = KanoniskPersonidentitet(gjeldende = gjeldendeIdent, folkeregisteridenter = listOf(gjeldendeIdent, tidligereIdent))

        listOf(sakMedBp(gjeldendeIdent), sakMedBp(annenPerson))
            .filtrerSakerHvorPersonErBP(bp)
            .map { it.bidragspliktig?.fødselsnummer } shouldBe listOf(gjeldendeIdent)
    }

    @Test
    fun `skal finne saken når BP er lagret med tidligere ident`() {
        val bp = KanoniskPersonidentitet(gjeldende = gjeldendeIdent, folkeregisteridenter = listOf(gjeldendeIdent, tidligereIdent))

        listOf(sakMedBp(tidligereIdent)).filtrerSakerHvorPersonErBP(bp).size shouldBe 1
    }
}
