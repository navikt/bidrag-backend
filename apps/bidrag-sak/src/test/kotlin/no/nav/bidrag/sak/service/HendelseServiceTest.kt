package no.nav.bidrag.sak.service

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import no.nav.bidrag.commons.CorrelationId
import no.nav.bidrag.commons.security.utils.TokenUtils
import no.nav.bidrag.commons.web.MdcConstants.MDC_ENHET
import no.nav.bidrag.domene.enums.behandling.HendelseType
import no.nav.bidrag.domene.enums.sak.Konvensjon
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.sak.domain.Bidragssak
import no.nav.bidrag.sak.domain.Hendelse
import no.nav.bidrag.sak.repository.HendelseRepository
import no.nav.bidrag.transport.sak.OppdaterSakRequest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.MDC
import org.springframework.context.ApplicationEventPublisher

internal class HendelseServiceTest {
    private val hendelseRepository: HendelseRepository = mockk(relaxed = true)

    private val applicationEventPublisher: ApplicationEventPublisher = mockk(relaxed = true)

    private val hendelseService = HendelseService(hendelseRepository, applicationEventPublisher)

    private val bidragSak = Bidragssak("220022", "1701")

    @BeforeEach
    fun setUpSporingsdata() {
        mockkStatic(TokenUtils::class)
        MDC.clear()
    }

    @AfterEach
    fun ryddSporingsdata() {
        unmockkStatic(TokenUtils::class)
        MDC.clear()
    }

    @Test
    fun `opprettKafkaHendelse oppretter sporingsdata med saksbehandler og enhet`() {
        val correlationId = "test-correlation-id"
        every { TokenUtils.hentSaksbehandlerIdent() } returns "Z123456"
        CorrelationId.existing(correlationId)
        MDC.put(MDC_ENHET, "1701")

        opprettKafkaHendelse()

        val sporing = publisertSakshendelse().sporing
        sporing?.brukerident shouldBe "Z123456"
        sporing?.enhetsnummer shouldBe "1701"
        sporing?.correlationId shouldBe correlationId
        sporing?.saksbehandlersNavn shouldBe null
    }

    @Test
    fun `opprettKafkaHendelse gir null sporingsdata nar ident mangler`() {
        every { TokenUtils.hentSaksbehandlerIdent() } returns null

        opprettKafkaHendelse()

        publisertSakshendelse().sporing shouldBe null
    }

    @Test
    fun `opprettKafkaHendelse gir null sporingsdata nar ident er ugyldig`() {
        every { TokenUtils.hentSaksbehandlerIdent() } returns "Z12345"

        opprettKafkaHendelse()

        publisertSakshendelse().sporing shouldBe null
    }

    @Test
    fun `opprettKafkaHendelse gir null enhetsnummer nar enhet er ugyldig`() {
        every { TokenUtils.hentSaksbehandlerIdent() } returns "Z123456"
        MDC.put(MDC_ENHET, "17A1")

        opprettKafkaHendelse()

        val sporing = publisertSakshendelse().sporing
        sporing?.brukerident shouldBe "Z123456"
        sporing?.enhetsnummer shouldBe null
    }

    @Test
    fun `opprettKafkaHendelse gir null enhetsnummer nar enhet mangler`() {
        every { TokenUtils.hentSaksbehandlerIdent() } returns "Z123456"

        opprettKafkaHendelse()

        val sporing = publisertSakshendelse().sporing
        sporing?.brukerident shouldBe "Z123456"
        sporing?.enhetsnummer shouldBe null
    }

    @Test
    fun `opprettHendelser med ny sakskategori oppretter Hendelse for dette`() {
        val slot = slot<Hendelse>()
        every { hendelseRepository.save(capture(slot)) }.answers { slot.captured }

        val forventetHendelse =
            Hendelse(
                saksnummer = "220022",
                type = HendelseType.GJELDER_ENDRET,
                resultat = "Gjelder endret fra Nasjonal til Utland",
                enhet = "1701",
                søknad = null,
            )

        hendelseService.opprettHendelser(
            bidragSak,
            OppdaterSakRequest(saksnummer = Saksnummer("220022"), kategorikode = Sakskategori.UTLAND),
        )

        slot.captured.hendelseId shouldBe forventetHendelse.hendelseId
        slot.captured.enhet shouldBe forventetHendelse.enhet
        slot.captured.saksnummer shouldBe forventetHendelse.saksnummer
        slot.captured.resultat shouldBe forventetHendelse.resultat
    }

    @Test
    fun `opprettHendelser med ny konvensjon oppretter Hendelse for dette`() {
        val slot = slot<Hendelse>()
        every { hendelseRepository.save(capture(slot)) }.answers { slot.captured }

        val forventetHendelse =
            Hendelse(
                saksnummer = "220022",
                type = HendelseType.KONVENSJONSKOДЕ_REGISTRERT,
                resultat = "Konvensjonskode registrert - Haag 1973",
                enhet = "1701",
                søknad = null,
            )

        hendelseService.opprettHendelser(bidragSak, OppdaterSakRequest(saksnummer = Saksnummer("220022"), konvensjonskode = Konvensjon.H73))

        slot.captured.hendelseId shouldBe forventetHendelse.hendelseId
        slot.captured.enhet shouldBe forventetHendelse.enhet
        slot.captured.saksnummer shouldBe forventetHendelse.saksnummer
        slot.captured.resultat shouldBe forventetHendelse.resultat
    }

    @Test
    fun `opprettHendelser med ny referanse oppretter Hendelse for dette`() {
        val slot = slot<Hendelse>()
        every { hendelseRepository.save(capture(slot)) }.answers { slot.captured }

        val forventetHendelse =
            Hendelse(
                saksnummer = "220022",
                type = HendelseType.REFERANSENUMMER_REGISTRERT,
                resultat = "Referansenr.registrert - FfuReferanse her",
                enhet = "1701",
                søknad = null,
            )

        hendelseService.opprettHendelser(
            bidragSak,
            OppdaterSakRequest(saksnummer = Saksnummer("220022"), ffuReferansenr = "FfuReferanse her"),
        )

        slot.captured.hendelseId shouldBe forventetHendelse.hendelseId
        slot.captured.enhet shouldBe forventetHendelse.enhet
        slot.captured.saksnummer shouldBe forventetHendelse.saksnummer
        slot.captured.resultat shouldBe forventetHendelse.resultat
    }

    private fun opprettKafkaHendelse() {
        hendelseService.opprettKafkaHendelse(null, bidragSak)
    }

    private fun publisertSakshendelse() = slot<SakHendelsePubliseringEvent>().also { event ->
        verify { applicationEventPublisher.publishEvent(capture(event)) }
    }.captured.sakHendelse
}
