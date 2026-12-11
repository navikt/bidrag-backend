package no.nav.bidrag.automatiskjobb.service

import io.kotest.matchers.maps.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.impl.annotations.InjectMockKs
import io.mockk.impl.annotations.RelaxedMockK
import io.mockk.junit5.MockKExtension
import io.mockk.verify
import no.nav.bidrag.automatiskjobb.consumer.BidragPersonConsumer
import no.nav.bidrag.automatiskjobb.consumer.BidragSakConsumer
import no.nav.bidrag.automatiskjobb.consumer.BidragVedtakConsumer
import no.nav.bidrag.automatiskjobb.mapper.VedtakMapper
import no.nav.bidrag.automatiskjobb.persistence.entity.Aldersjustering
import no.nav.bidrag.automatiskjobb.persistence.entity.Barn
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.Behandlingstype
import no.nav.bidrag.automatiskjobb.persistence.entity.enums.Status
import no.nav.bidrag.automatiskjobb.persistence.repository.AldersjusteringRepository
import no.nav.bidrag.automatiskjobb.persistence.repository.BarnRepository
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.AldersjusteringOrchestrator
import no.nav.bidrag.commons.util.IdentConsumer
import no.nav.bidrag.domene.enums.rolle.Rolletype
import no.nav.bidrag.domene.enums.sak.Bidragssakstatus
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.organisasjon.Enhetsnummer
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.transport.automatiskjobb.HentAldersjusteringStatusRequest
import no.nav.bidrag.transport.person.Identgruppe
import no.nav.bidrag.transport.person.PersonidentDto
import no.nav.bidrag.transport.sak.BidragssakDto
import no.nav.bidrag.transport.sak.RolleDto
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageImpl
import java.time.LocalDate

@ExtendWith(MockKExtension::class)
class AldersjusteringServiceTest {
    @RelaxedMockK
    lateinit var barnRepository: BarnRepository

    @RelaxedMockK
    lateinit var aldersjusteringRepository: AldersjusteringRepository

    @RelaxedMockK
    lateinit var personConsumer: BidragPersonConsumer

    @RelaxedMockK
    lateinit var vedtakConsumer: BidragVedtakConsumer

    @RelaxedMockK
    lateinit var sakConsumer: BidragSakConsumer

    @RelaxedMockK
    lateinit var aldersjusteringOrchestrator: AldersjusteringOrchestrator

    @RelaxedMockK
    lateinit var vedtakMapper: VedtakMapper

    @RelaxedMockK
    lateinit var oppgaveService: OppgaveService

    @RelaxedMockK
    lateinit var forsendelseBestillingService: ForsendelseBestillingService

    @RelaxedMockK
    lateinit var identConsumer: IdentConsumer

    @InjectMockKs
    lateinit var aldersjusteringService: AldersjusteringService

    @Test
    fun skalHenteAlleBarnSomSkalAldersjusteresFor2024() {
        every { barnRepository.finnBarnSomSkalAldersjusteresForÅr(2024) } returns
            PageImpl(
                listOf(
                    Barn(fødselsdato = LocalDate.of(2018, 1, 1)),
                    Barn(fødselsdato = LocalDate.of(2013, 12, 31)),
                    Barn(fødselsdato = LocalDate.of(2009, 6, 15)),
                ),
            )
        val barnSomSkalAldersjusteres = aldersjusteringService.hentAlleBarnSomSkalAldersjusteresForÅr(2024)

        barnSomSkalAldersjusteres.forEach { (alder, barn) ->
            when (alder) {
                6 -> barn.size shouldBe 1
                11 -> barn.size shouldBe 1
                15 -> barn.size shouldBe 1
            }
        }
    }

    @Test
    fun skalReturnereTomListeOmIngenBarnSkalAldersjusteres() {
        every { barnRepository.finnBarnSomSkalAldersjusteresForÅr(2024) } returns Page.empty()

        val barnSomSkalAldersjusteres = aldersjusteringService.hentAlleBarnSomSkalAldersjusteresForÅr(2024)
        barnSomSkalAldersjusteres shouldHaveSize 0
    }

    @Test
    fun `skal opprette aldersjustering for barn`() {
        val barn = Barn(id = 1, fødselsdato = LocalDate.now().minusYears(6))
        every { aldersjusteringRepository.existsAldersjusteringsByBarnAndAldersgruppe(1, 6) } returns false
        every { aldersjusteringRepository.save(any()) } returns
            Aldersjustering(
                id = 1,
                barn = Barn(),
                aldersgruppe = 6,
                status = Status.UBEHANDLET,
                batchId = "batch-1",
                stønadstype = Stønadstype.BIDRAG,
            )

        aldersjusteringService.opprettAldersjusteringForBarn(barn, LocalDate.now().year, "batch-1", Stønadstype.BIDRAG)

        verify { aldersjusteringRepository.save(any()) }
    }

    @Test
    fun `skal ikke opprette aldersjustering hvis den allerede finnes`() {
        val barn = Barn(id = 1, fødselsdato = LocalDate.now().minusYears(6))
        every { aldersjusteringRepository.existsAldersjusteringsByBarnAndAldersgruppe(1, 6) } returns true

        aldersjusteringService.opprettAldersjusteringForBarn(barn, LocalDate.now().year, "batch-2", Stønadstype.BIDRAG)

        verify(exactly = 0) { aldersjusteringRepository.save(any()) }
    }

    @Test
    fun `skal hente aldersjustering ved id`() {
        val aldersjustering =
            Aldersjustering(
                id = 1,
                barn = Barn(),
                aldersgruppe = 6,
                status = Status.UBEHANDLET,
                batchId = "batch-1",
                stønadstype = Stønadstype.BIDRAG,
            )
        every { aldersjusteringRepository.findById(1) } returns java.util.Optional.of(aldersjustering)

        val result = aldersjusteringService.hentAldersjustering(1)

        result shouldBe aldersjustering
    }

    @Test
    fun `skal returnere null hvis aldersjustering ikke finnes`() {
        every { aldersjusteringRepository.findById(1) } returns java.util.Optional.empty()

        val result = aldersjusteringService.hentAldersjustering(1)

        result shouldBe null
    }

    @Test
    fun `skal lagre aldersjustering`() {
        val aldersjustering =
            Aldersjustering(
                id = null,
                barn = Barn(),
                aldersgruppe = 6,
                status = Status.UBEHANDLET,
                batchId = "batch-1",
                stønadstype = Stønadstype.BIDRAG,
            )
        every { aldersjusteringRepository.save(aldersjustering) } returns aldersjustering.copy(id = 1)

        val result = aldersjusteringService.lagreAldersjustering(aldersjustering)

        result shouldBe 1
    }

    private val nyIdent = "01017512345"
    private val gammelIdent = "41017512345"

    private fun gittIdentbytte() {
        every { identConsumer.hentPersonidenter(nyIdent) } returns
            listOf(
                PersonidentDto(nyIdent, false, Identgruppe.FOLKEREGISTERIDENT),
                PersonidentDto(gammelIdent, true, Identgruppe.FOLKEREGISTERIDENT),
            )
    }

    @Test
    fun `skal finne status for barn som er lagret på gammel ident når det spørres med ny ident`() {
        gittIdentbytte()
        val år = 2026
        val barn = Barn(id = 1, kravhaver = gammelIdent, skyldner = "12345678901", saksnummer = "2600307", fødselsdato = LocalDate.of(2015, 3, 1))
        every { barnRepository.finnBarnForKravhaverIdenterOgSaksnummer(match { it.toSet() == setOf(nyIdent, gammelIdent) }, "2600307") } returns barn
        every { aldersjusteringRepository.finnBarnAldersjustert(1) } returns
            Aldersjustering(
                id = 1,
                barn = barn,
                aldersgruppe = 11,
                status = Status.BEHANDLET,
                batchId = "batch-1",
                stønadstype = Stønadstype.BIDRAG,
                behandlingstype = Behandlingstype.MANUELL,
            )

        val respons =
            aldersjusteringService.hentAldersjusteringstatusForBarnOgSak(
                HentAldersjusteringStatusRequest(Saksnummer("2600307"), listOf(Personident(nyIdent)), år),
            )

        respons.resultatListe.size shouldBe 1
        verify { barnRepository.finnBarnForKravhaverIdenterOgSaksnummer(match { it.toSet() == setOf(nyIdent, gammelIdent) }, "2600307") }
    }

    @Test
    fun `skal finne barn lagret på gammel ident når saken har barnet på ny ident`() {
        gittIdentbytte()
        every { sakConsumer.hentSak("2600307") } returns
            BidragssakDto(
                eierfogd = Enhetsnummer("4806"),
                saksnummer = Saksnummer("2600307"),
                saksstatus = Bidragssakstatus.NY,
                kategori = Sakskategori.NASJONAL,
                opprettetDato = LocalDate.now(),
                levdeAdskilt = false,
                ukjentPart = false,
                roller = listOf(RolleDto(fødselsnummer = Personident(nyIdent), type = Rolletype.BARN)),
            )

        aldersjusteringService.kjørAldersjusteringForSak(Saksnummer("2600307"), 2026, true, Stønadstype.BIDRAG)

        verify { barnRepository.findAllByKravhaverIn(match { it.toSet() == setOf(nyIdent, gammelIdent) }) }
    }
}
