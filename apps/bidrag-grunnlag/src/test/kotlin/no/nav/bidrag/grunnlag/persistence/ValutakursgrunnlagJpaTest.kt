package no.nav.bidrag.grunnlag.persistence

import io.kotest.matchers.shouldBe
import jakarta.persistence.EntityManager
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.grunnlag.BidragGrunnlag
import no.nav.bidrag.grunnlag.consumer.valutakurser.dto.HentValutakurs
import no.nav.bidrag.grunnlag.consumer.valutakurser.dto.HentValutakursRequest
import no.nav.bidrag.grunnlag.consumer.valutakurser.dto.HentValutakursResponse
import no.nav.bidrag.grunnlag.consumer.valutakurser.dto.HentetValutakursResultat
import no.nav.bidrag.grunnlag.persistence.entity.Valutakursgrunnlag
import no.nav.bidrag.grunnlag.persistence.entity.toValutakursgrunnlagBo
import no.nav.bidrag.grunnlag.persistence.repository.ValutakursgrunnlagRepository
import no.nav.bidrag.grunnlag.service.HentValutakursService
import no.nav.bidrag.grunnlag.service.PersistenceService
import no.nav.bidrag.grunnlag.service.ValutakursgrunnlagService
import no.nav.bidrag.transport.grunnlag.ValutakursgrunnlagDto
import no.nav.bidrag.transport.grunnlag.ValutakursgrunnlagKilde
import no.nav.bidrag.transport.grunnlag.ValutakursgrunnlagStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.TestPropertySource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime

@DataJpaTest
@Import(PersistenceService::class)
@ContextConfiguration(classes = [BidragGrunnlag::class])
@TestPropertySource(properties = ["spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop"])
class ValutakursgrunnlagJpaTest(
    @Autowired private val repository: ValutakursgrunnlagRepository,
    @Autowired private val entityManager: EntityManager,
    @Autowired private val persistenceService: PersistenceService,
) {
    @ParameterizedTest
    @CsvSource(
        "2025-02-01T00:00:00, 2025-08-01T00:00:00",
        "2025-01-02T00:00:00, 2025-07-02T00:00:00",
        "2025-01-01T00:00:01, 2025-07-01T00:00:01",
        "2025-01-01T00:00:00.000000001, 2025-07-01T00:00:00.000000001",
        "2025-01-01T00:00:00, 2025-06-01T00:00:00",
        "2025-07-01T00:00:00, 2025-01-01T00:00:00",
    )
    fun `skal avvise ugyldige halvår før innsetting`(fra: LocalDateTime, til: LocalDateTime) {
        val grunnlag = Valutakursgrunnlag(brukFra = fra, brukTil = til, basisvaluta = Valutakode.USD)

        assertThrows<IllegalArgumentException> { entityManager.persist(grunnlag) }.message shouldBe
            "Valutakursgrunnlag må avgrenses av kalenderhalvår"
    }

    @Test
    fun `skal avvise ugyldig halvår ved oppdatering`() {
        val fra = LocalDate.of(2025, 1, 1).atStartOfDay()
        val lagret = repository.saveAndFlush(Valutakursgrunnlag(brukFra = fra, basisvaluta = Valutakode.USD))
        entityManager.clear()
        entityManager.merge(lagret.copy(brukTil = fra.plusMonths(5)))

        assertThrows<IllegalArgumentException> { entityManager.flush() }.message shouldBe
            "Valutakursgrunnlag må avgrenses av kalenderhalvår"
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `nyeste grunnlag er åpent frem til neste periode lagres for samme valuta`(feiletHenting: Boolean) {
        // Given
        val januar = LocalDate.of(2024, 1, 1)
        val nesteJanuar = januar.plusYears(1)
        val usd = ValutakursgrunnlagDto(
            brukFra = januar.atStartOfDay(),
            kurs = if (feiletHenting) null else BigDecimal.TEN,
            multiplikator = if (feiletHenting) null else 0,
            basisvaluta = Valutakode.USD,
            feiletHenting = feiletHenting,
        )
        val første = persistenceService.opprettValutakursgrunnlag(usd)
        persistenceService.overstyrValutakursgrunnlag(første.valutakursgrunnlagId, BigDecimal("11"))
        val eur = persistenceService.opprettValutakursgrunnlag(usd.copy(basisvaluta = Valutakode.EUR))
        entityManager.clear()

        // When
        val åpent = repository.findById(første.valutakursgrunnlagId).orElseThrow()
        åpent.brukTil shouldBe null
        repository.hentValutakursgrunnlag(Valutakode.USD, nesteJanuar.plusYears(1).atStartOfDay())?.valutakursgrunnlagId shouldBe første.valutakursgrunnlagId
        val neste = persistenceService.opprettValutakursgrunnlag(usd.copy(brukFra = nesteJanuar.atStartOfDay()))
        entityManager.clear()

        // Then
        val avsluttet = repository.findById(første.valutakursgrunnlagId).orElseThrow()
        avsluttet.brukTil shouldBe nesteJanuar.atStartOfDay()
        avsluttet.status shouldBe ValutakursgrunnlagStatus.OVERSTYRT
        avsluttet.kurs?.compareTo(BigDecimal("11")) shouldBe 0
        repository.findById(neste.valutakursgrunnlagId).orElseThrow().brukTil shouldBe null
        repository.findById(eur.valutakursgrunnlagId).orElseThrow().brukTil shouldBe null
        repository.hentValutakursgrunnlag(Valutakode.USD, januar.minusDays(1).atStartOfDay()) shouldBe null
        repository.hentValutakursgrunnlag(Valutakode.USD, nesteJanuar.minusDays(1).atStartOfDay())?.valutakursgrunnlagId shouldBe første.valutakursgrunnlagId
        repository.hentValutakursgrunnlag(Valutakode.USD, nesteJanuar.atStartOfDay())?.valutakursgrunnlagId shouldBe neste.valutakursgrunnlagId
        repository.hentValutakursgrunnlagForDato(nesteJanuar.plusYears(1).atStartOfDay()).map { it.valutakursgrunnlagId }.toSet() shouldBe
            setOf(neste.valutakursgrunnlagId, eur.valutakursgrunnlagId)
    }

    @Test
    fun `historiske perioder og gjeninnhenting bevarer én sammenhengende tidslinje`() {
        // Given
        val januar = LocalDate.of(2024, 1, 1).atStartOfDay()
        val juli = januar.plusMonths(6)
        val nesteJanuar = januar.plusYears(1)
        val grunnlag = ValutakursgrunnlagDto(brukFra = nesteJanuar, kurs = BigDecimal.TEN, multiplikator = 0, basisvaluta = Valutakode.USD)
        val nyeste = persistenceService.opprettValutakursgrunnlag(grunnlag)
        val eldste = persistenceService.opprettValutakursgrunnlag(grunnlag.copy(brukFra = januar))

        // When
        val mellomste = persistenceService.opprettValutakursgrunnlag(grunnlag.copy(brukFra = juli))
        persistenceService.opprettValutakursgrunnlag(grunnlag.copy(brukFra = januar, kurs = BigDecimal("11")))
        persistenceService.opprettValutakursgrunnlag(grunnlag)
        entityManager.clear()

        // Then
        repository.count() shouldBe 3L
        repository.findById(eldste.valutakursgrunnlagId).orElseThrow().brukTil shouldBe juli
        repository.findById(mellomste.valutakursgrunnlagId).orElseThrow().brukTil shouldBe nesteJanuar
        repository.findById(nyeste.valutakursgrunnlagId).orElseThrow().brukTil shouldBe null
        repository.hentValutakursgrunnlag(Valutakode.USD, juli)?.valutakursgrunnlagId shouldBe mellomste.valutakursgrunnlagId
    }

    @Test
    fun `skal oppdatere endringstidspunkt uten å endre hentet tidspunkt`() {
        val fra = LocalDate.of(2025, 1, 1).atStartOfDay()
        val opprinnelig = LocalDate.of(2000, 1, 1).atStartOfDay()
        val lagret = repository.saveAndFlush(
            Valutakursgrunnlag(brukFra = fra, hentetTidspunkt = opprinnelig, basisvaluta = Valutakode.USD).apply {
                oppdatertTidspunkt = opprinnelig
            },
        )
        entityManager.clear()
        val grunnlag = repository.findById(lagret.valutakursgrunnlagId).orElseThrow()
        grunnlag.status = ValutakursgrunnlagStatus.OVERSTYRT

        repository.flush()
        entityManager.clear()

        val oppdatert = repository.findById(lagret.valutakursgrunnlagId).orElseThrow()
        oppdatert.oppdatertTidspunkt.isAfter(opprinnelig) shouldBe true
        oppdatert.hentetTidspunkt shouldBe opprinnelig
        oppdatert.status shouldBe ValutakursgrunnlagStatus.OVERSTYRT
    }

    @Test
    fun `batchoppslag returnerer kun grunnlag aktivt på datoen`() {
        val januar = LocalDate.of(2024, 1, 1)
        val juli = LocalDate.of(2024, 7, 1)
        val januarNeste = LocalDate.of(2025, 1, 1)
        repository.saveAllAndFlush(
            listOf(
                Valutakursgrunnlag(
                    brukFra = januar.atStartOfDay(),
                    brukTil = juli.atStartOfDay(),
                    basisvaluta = Valutakode.USD,
                    kurs = BigDecimal.TEN,
                    multiplikator = 0,
                ),
                Valutakursgrunnlag(
                    brukFra = juli.atStartOfDay(),
                    brukTil = januarNeste.atStartOfDay(),
                    basisvaluta = Valutakode.USD,
                    kurs = BigDecimal.TEN,
                    multiplikator = 0,
                ),
                Valutakursgrunnlag(
                    brukFra = juli.atStartOfDay(),
                    brukTil = januarNeste.atStartOfDay(),
                    basisvaluta = Valutakode.DKK,
                    kurs = null,
                    multiplikator = null,
                    feiletHenting = true,
                ),
            ),
        )
        entityManager.clear()

        val grunnlagJanuar = repository.hentValutakursgrunnlagForDato(januar.atStartOfDay())
        val grunnlagJuli = repository.hentValutakursgrunnlagForDato(juli.atStartOfDay())

        grunnlagJanuar.map { it.basisvaluta }.toSet() shouldBe setOf(Valutakode.USD)
        grunnlagJanuar.single().brukFra shouldBe januar.atStartOfDay()
        grunnlagJuli.map { it.basisvaluta }.toSet() shouldBe setOf(Valutakode.USD, Valutakode.DKK)
        grunnlagJuli.all { it.brukFra == juli.atStartOfDay() } shouldBe true
        grunnlagJuli.single { it.basisvaluta == Valutakode.DKK }.feiletHenting shouldBe true
    }

    @Test
    fun `mislykket gjeninnhenting bevarer HENTET-kurs og tillater fortsatt omregning`() {
        val dato = LocalDate.of(2025, 7, 1)
        val lagret = persistenceService.opprettValutakursgrunnlag(
            ValutakursgrunnlagDto(
                brukFra = dato.atStartOfDay(),
                brukTil = dato.plusMonths(6).atStartOfDay(),
                kurs = BigDecimal("10.125"),
                multiplikator = 0,
                basisvaluta = Valutakode.USD,
                kilde = ValutakursgrunnlagKilde.ECB,
                observasjonsdato = dato.minusMonths(1),
            ),
        ).toValutakursgrunnlagBo()
        val hent = Mockito.mock(HentValutakursService::class.java)
        Mockito.`when`(hent.hentValutakurs(HentValutakursRequest(listOf(HentValutakurs(dato, Valutakode.USD)))))
            .thenReturn(
                HentValutakursResponse(
                    listOf(HentetValutakursResultat.FeiledValutakurs(ÅrMånedsperiode("2025-06", "2025-07"), Valutakode.USD, Valutakode.NOK)),
                ),
            )
        val service = ValutakursgrunnlagService(persistenceService, hent)
        entityManager.clear()

        assertEquals(lagret, service.innhent(Valutakode.USD, dato))
        entityManager.clear()

        assertEquals(lagret, service.hentValutakursgrunnlag(Valutakode.USD, dato))
        assertEquals(1L, repository.count())
        val beregning = service.beregn(BigDecimal("100"), Valutakode.USD, Valutakode.NOK, dato)
        assertEquals(BigDecimal("1012.5000"), beregning.beløp)
        assertEquals(lagret, beregning.kursgrunnlag)
    }

    @Test
    fun `aktiv beregnes for lagret grunnlag uten egen databasekolonne`() {
        val lagret = repository.saveAndFlush(
            Valutakursgrunnlag(
                brukFra = LocalDate.of(2020, 1, 1).atStartOfDay(),
                brukTil = LocalDate.of(2020, 7, 1).atStartOfDay(),
                basisvaluta = Valutakode.USD,
                kurs = BigDecimal("10.125"),
                multiplikator = 0,
            ),
        )
        entityManager.clear()

        val lest = repository.findById(lagret.valutakursgrunnlagId).orElseThrow()
        val antallAktivKolonner = entityManager.createNativeQuery(
            "SELECT COUNT(*) FROM information_schema.columns WHERE LOWER(table_name) = 'valutakursgrunnlag' AND LOWER(column_name) = 'aktiv'",
        ).singleResult as Number

        assertEquals(0L, antallAktivKolonner.toLong())
        assertEquals(lagret.brukFra, lest.brukFra)
        assertEquals(lagret.brukTil, lest.brukTil)
        assertEquals(lagret.basisvaluta, lest.basisvaluta)
        assertEquals(0, lagret.kurs!!.compareTo(lest.kurs))
        assertEquals(lagret.multiplikator, lest.multiplikator)
        assertEquals(false, lest.aktiv)
        assertEquals(false, lest.toValutakursgrunnlagBo().aktiv)
    }

    @Test
    fun `gjenforsøk og overstyring bruker samme rad og bevarer manuell kurs`() {
        val dato = LocalDate.of(2024, 1, 1)
        val grunnlag = ValutakursgrunnlagDto(
            brukFra = dato.atStartOfDay(),
            brukTil = dato.plusMonths(6).atStartOfDay(),
            kurs = null,
            multiplikator = null,
            basisvaluta = Valutakode.USD,
            feiletHenting = true,
        )
        val lagret = persistenceService.opprettValutakursgrunnlag(grunnlag)
        val hentet = persistenceService.opprettValutakursgrunnlag(
            grunnlag.copy(
                kurs = BigDecimal("10.125"),
                multiplikator = 0,
                feiletHenting = false,
                status = ValutakursgrunnlagStatus.HENTET,
                kilde = ValutakursgrunnlagKilde.ECB,
                observasjonsdato = LocalDate.of(2023, 12, 1),
            ),
        )
        assertEquals(lagret.valutakursgrunnlagId, hentet.valutakursgrunnlagId)
        assertEquals(ValutakursgrunnlagStatus.HENTET, hentet.status)
        assertEquals(ValutakursgrunnlagKilde.ECB, hentet.kilde)
        assertEquals(LocalDate.of(2023, 12, 1), hentet.observasjonsdato)

        val overstyrt = persistenceService.overstyrValutakursgrunnlag(lagret.valutakursgrunnlagId, BigDecimal("11"))
        val etterGjenforsøk = persistenceService.opprettValutakursgrunnlag(grunnlag)

        assertEquals(ValutakursgrunnlagStatus.OVERSTYRT, overstyrt.status)
        assertEquals(overstyrt.valutakursgrunnlagId, etterGjenforsøk.valutakursgrunnlagId)
        assertEquals(0, BigDecimal("11").compareTo(etterGjenforsøk.kurs))
        assertEquals(ValutakursgrunnlagKilde.MANUELL, etterGjenforsøk.kilde)
        assertEquals(null, etterGjenforsøk.observasjonsdato)
        assertNotNull(overstyrt.oppdatertTidspunkt)
    }

    @Test
    fun `ECB-krysskurs beholder presisjonen i kursgrunnlaget`() {
        val dato = LocalDate.of(2025, 7, 1)
        val lagret = persistenceService.opprettValutakursgrunnlag(
            ValutakursgrunnlagDto(
                brukFra = dato.atStartOfDay(),
                brukTil = dato.plusMonths(6).atStartOfDay(),
                kurs = BigDecimal("10.0574173757"),
                multiplikator = 0,
                basisvaluta = Valutakode.USD,
                kilde = ValutakursgrunnlagKilde.ECB,
                observasjonsdato = dato.minusMonths(1),
            ),
        )
        entityManager.clear()

        assertEquals(BigDecimal("10.0574173757000000"), repository.findById(lagret.valutakursgrunnlagId).orElseThrow().kurs)
    }

    @Test
    fun `feilet kurs kan lagres og overstyres for samme halvår`() {
        val dato = LocalDate.of(2025, 7, 1)
        val opprinnelig = repository.saveAndFlush(
            Valutakursgrunnlag(
                brukFra = dato.atStartOfDay(),
                brukTil = dato.plusMonths(6).atStartOfDay(),
                basisvaluta = Valutakode.DKK,
                feiletHenting = true,
            ),
        )
        entityManager.clear()
        val feilet = repository.hentValutakursgrunnlag(Valutakode.DKK, dato.atStartOfDay())
        assertNotNull(feilet)
        assertEquals(ValutakursgrunnlagStatus.FEILET, feilet?.status)

        repository.saveAndFlush(
            feilet!!.copy(kurs = BigDecimal("1.5534"), multiplikator = 0, feiletHenting = false).apply {
                status = ValutakursgrunnlagStatus.OVERSTYRT
            },
        )
        entityManager.clear()

        val overstyrt = repository.hentValutakursgrunnlag(Valutakode.DKK, dato.atStartOfDay())
        assertEquals(opprinnelig.valutakursgrunnlagId, overstyrt?.valutakursgrunnlagId)
        assertEquals(ValutakursgrunnlagStatus.OVERSTYRT, overstyrt?.status)
        assertEquals(BigDecimal("1.5534000000000000"), overstyrt?.kurs)
        assertNotNull(overstyrt?.oppdatertTidspunkt)
        assertEquals(null, repository.hentValutakursgrunnlag(Valutakode.DKK, dato.plusMonths(6).atStartOfDay()))
    }
}
