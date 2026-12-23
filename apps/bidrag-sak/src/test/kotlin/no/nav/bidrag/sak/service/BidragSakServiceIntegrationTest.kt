package no.nav.bidrag.sak.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.throwables.shouldThrowMessage
import io.kotest.matchers.collections.shouldExist
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import no.nav.bidrag.commons.tilgang.TilgangClient
import no.nav.bidrag.commons.unleash.UnleashFeaturesProvider
import no.nav.bidrag.domene.enums.behandling.HendelseType
import no.nav.bidrag.domene.enums.behandling.SøknadGruppeKombinasjon
import no.nav.bidrag.domene.enums.rolle.Rolletype
import no.nav.bidrag.domene.enums.rolle.TypeEndring
import no.nav.bidrag.domene.enums.sak.Arbeidsfordeling
import no.nav.bidrag.domene.enums.sak.Bidragssakstatus
import no.nav.bidrag.domene.enums.sak.Fogdårsak
import no.nav.bidrag.domene.enums.sak.Konvensjon
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.enums.sak.Tilgangstype
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.ident.ReellMottaker
import no.nav.bidrag.domene.land.Landkode
import no.nav.bidrag.domene.organisasjon.Enhetsnummer
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.generer.testdata.person.genererPersonident
import no.nav.bidrag.sak.SpringH2TestRunner
import no.nav.bidrag.sak.config.BidragOrganisasjonTestConfig
import no.nav.bidrag.sak.config.BidragPersonTestConfig
import no.nav.bidrag.sak.config.UnleashFeatures
import no.nav.bidrag.sak.domain.Hendelse
import no.nav.bidrag.sak.dto.NySakCommandDto
import no.nav.bidrag.sak.integration.person.BidragPersonClient
import no.nav.bidrag.sak.mapper.RollehistorikkMapper.toRollehistorikkDto
import no.nav.bidrag.sak.repository.BidragssakRepository
import no.nav.bidrag.sak.repository.HendelseRepository
import no.nav.bidrag.sak.repository.findByIdOrThrow
import no.nav.bidrag.sak.util.TransactionHelper
import no.nav.bidrag.transport.person.Graderingsinfo
import no.nav.bidrag.transport.person.Identgruppe
import no.nav.bidrag.transport.person.PersonDto
import no.nav.bidrag.transport.person.PersonidentDto
import no.nav.bidrag.transport.sak.OppdaterRollerISakRequest
import no.nav.bidrag.transport.sak.OppdaterSakRequest
import no.nav.bidrag.transport.sak.OppdaterSakResponse
import no.nav.bidrag.transport.sak.OpprettMidlertidligTilgangRequest
import no.nav.bidrag.transport.sak.OpprettSakRequest
import no.nav.bidrag.transport.sak.OpprettSakResponse
import no.nav.bidrag.transport.sak.ReellMottakerDto
import no.nav.bidrag.transport.sak.ReellMottakerType
import no.nav.bidrag.transport.sak.RolleDto
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.slf4j.MDC
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import java.time.LocalDate
import java.time.LocalDateTime

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BidragSakServiceIntegrationTest : SpringH2TestRunner() {
    @Autowired
    private lateinit var bidragssakRepository: BidragssakRepository

    @Autowired
    private lateinit var hendelseRepository: HendelseRepository

    @Autowired
    private lateinit var bidragssakService: BidragSakService

    @Autowired
    private lateinit var tilgangClientMock: Tilgangskontroll

    @Autowired
    private lateinit var tilgangClient: TilgangClient

    @Autowired
    private lateinit var bidragPersonClient: BidragPersonClient

    @Autowired
    private lateinit var th: TransactionHelper

    @BeforeEach
    fun aktiverArbeidsfordeling() {
        mockkObject(UnleashFeaturesProvider)
        settArbeidsfordeling(true)
    }

    @AfterEach
    fun nullstillArbeidsfordeling() {
        unmockkObject(UnleashFeaturesProvider)
    }

    private fun settArbeidsfordeling(på: Boolean) {
        every {
            UnleashFeaturesProvider.isEnabled(feature = UnleashFeatures.ARBEIDSFORDELING.featureName, defaultValue = false)
        } returns på
    }

    @BeforeEach
    @AfterEach
    fun nullstillGradering() {
        every { bidragPersonClient.hentGraderingsinfo(any()) } answers { BidragPersonTestConfig.ingenSkjermet(firstArg()) }
    }

    @Nested
    inner class Saksendepunkter {
        private val forelder = genererPersonident(LocalDate.of(1980, 1, 1))
        private val barn = genererPersonident(LocalDate.of(2016, 1, 1))
        private val mottaker = genererPersonident(LocalDate.of(1985, 1, 1))

        @BeforeEach
        fun personer() {
            stubPerson(forelder, LocalDate.of(1980, 1, 1))
            stubPerson(barn, LocalDate.of(2016, 1, 1))
            stubPerson(mottaker, LocalDate.of(1985, 1, 1))
            every { tilgangClient.harTilgangSaksnummer(any()) } returns true
        }

        private fun forespørsel(
            arbeidsfordeling: Arbeidsfordeling,
            roller: Set<RolleDto> = setOf(RolleDto(fødselsnummer = forelder, type = Rolletype.BIDRAGSMOTTAKER)),
        ) = OpprettSakRequest(
            kategori = Sakskategori.NASJONAL,
            arbeidsfordeling = arbeidsfordeling,
            roller = roller,
        )

        private fun barnMedMottaker(verge: Boolean) = RolleDto(
            fødselsnummer = barn,
            type = Rolletype.BARN,
            reellMottaker = ReellMottakerDto(ReellMottaker(mottaker.verdi), verge = verge, type = ReellMottakerType.PERSON),
        )

        private fun <T : Any> medToken(body: T): HttpEntity<T> = HttpEntity(
            body,
            HttpHeaders().apply { setBearerAuth(lokalTestToken()) },
        )

        private fun url(path: String) = "http://localhost:$port/$path"

        @Test
        fun `oppretter sak med innsendt eierfogd når arbeidsfordeling er av`() {
            settArbeidsfordeling(false)
            val body = mapOf(
                "eierfogd" to "4806",
                "arbeidsfordeling" to "EEN",
                "roller" to listOf(mapOf("fodselsnummer" to forelder.verdi, "type" to "BM")),
            )

            val response = testRestTemplate.postForEntity(url("sak"), medToken(body), OpprettSakResponse::class.java)

            response.statusCode shouldBe HttpStatus.OK
            val svar = requireNotNull(response.body)
            svar.eierfogd shouldBe Enhetsnummer("4806")
            th.transactional {
                val sak = bidragssakRepository.findByIdOrThrow(svar.saksnummer.verdi)
                sak.eierfogd shouldBe "4806"
                sak.tilganger.single().enhetsnummer shouldBe "4806"
            }
        }

        @Test
        fun `avviser opprettelse uten eierfogd når arbeidsfordeling er av`() {
            settArbeidsfordeling(false)
            val body = mapOf(
                "arbeidsfordeling" to "EEN",
                "roller" to listOf(mapOf("fodselsnummer" to forelder.verdi, "type" to "BM")),
            )
            val antallSakerFør = bidragssakRepository.count()

            val response = testRestTemplate.postForEntity(url("sak"), medToken(body), String::class.java)

            response.statusCode shouldBe HttpStatus.BAD_REQUEST
            bidragssakRepository.count() shouldBe antallSakerFør
        }

        @ParameterizedTest
        @ValueSource(booleans = [false, true])
        fun `rolleendring bruker arbeidsfordelingsflagget til å velge eierfogd`(arbeidsfordelingPå: Boolean) {
            settArbeidsfordeling(false)
            val opprettet = bidragssakService.opprettSak(
                OpprettSakRequest(
                    eierfogd = Enhetsnummer("4806"),
                    roller = setOf(RolleDto(fødselsnummer = forelder, type = Rolletype.BIDRAGSMOTTAKER)),
                ),
            )
            settArbeidsfordeling(arbeidsfordelingPå)
            val request = OppdaterRollerISakRequest(opprettet.saksnummer, setOf(barnMedMottaker(verge = false)))

            val response = testRestTemplate.postForEntity(url("sak/oppdater/roller"), medToken(request), OppdaterSakResponse::class.java)

            response.statusCode shouldBe HttpStatus.OK
            val forventetEierfogd = if (arbeidsfordelingPå) BidragOrganisasjonTestConfig.EIERFOGD_UTLAND else "4806"
            th.transactional {
                val sak = bidragssakRepository.findByIdOrThrow(opprettet.saksnummer.verdi)
                sak.eierfogd shouldBe forventetEierfogd
                sak.tilganger.single { it.type == Tilgangstype.EIER && it.tilgangTomDato == null }.enhetsnummer shouldBe forventetEierfogd
            }
        }

        @Test
        fun `oppretter EEN uten barn med enheten fra Norg`() {
            val request = OpprettSakRequest(
                arbeidsfordeling = Arbeidsfordeling.EIERENHET,
                roller = setOf(RolleDto(fødselsnummer = forelder, type = Rolletype.BIDRAGSMOTTAKER)),
            )

            val response = testRestTemplate.postForEntity(url("sak"), medToken(request), OpprettSakResponse::class.java)

            response.statusCode shouldBe HttpStatus.OK
            val svar = requireNotNull(response.body)
            svar.eierfogd shouldBe Enhetsnummer(BidragOrganisasjonTestConfig.EIERFOGD_UTLAND)
            th.transactional {
                val sak = bidragssakRepository.findByIdOrThrow(svar.saksnummer.verdi)
                sak.eierfogd shouldBe svar.eierfogd.verdi
                sak.tilganger.single().enhetsnummer shouldBe svar.eierfogd.verdi
                sak.ansatt shouldBe false
                sak.inhabilitet shouldBe false
            }
        }

        @Test
        fun `oppretter sak uten eierfogd i forespørselen`() {
            val body = mapOf(
                "kategori" to "N",
                "arbeidsfordeling" to "EEN",
                "roller" to listOf(mapOf("fodselsnummer" to forelder.verdi, "type" to "BM")),
            )

            val response = testRestTemplate.postForEntity(url("sak"), medToken(body), OpprettSakResponse::class.java)

            response.statusCode shouldBe HttpStatus.OK
            requireNotNull(response.body).eierfogd shouldBe Enhetsnummer(BidragOrganisasjonTestConfig.EIERFOGD_UTLAND)
        }

        @Test
        fun `oppretter INH med bare felles rolleregler`() {
            val svar = bidragssakService.opprettSak(forespørsel(Arbeidsfordeling.SETTEKONTOR))

            th.transactional {
                val sak = bidragssakRepository.findByIdOrThrow(svar.saksnummer.verdi)
                sak.arbeidsfordeling shouldBe Arbeidsfordeling.SETTEKONTOR
                sak.roller.single { it.rolleType == Rolletype.BIDRAGSMOTTAKER }.fødselsnummer shouldBe forelder.verdi
                sak.inhabilitet shouldBe false
            }
        }

        @Test
        fun `endring lagrer verge på barnet og beholder roller som ikke sendes inn`() {
            val opprettet = bidragssakService.opprettSak(forespørsel(Arbeidsfordeling.EIERENHET))
            val request = OppdaterRollerISakRequest(opprettet.saksnummer, setOf(barnMedMottaker(verge = true)))

            val response = testRestTemplate.postForEntity(url("sak/oppdater/roller"), medToken(request), OppdaterSakResponse::class.java)

            response.statusCode shouldBe HttpStatus.OK
            val svar = requireNotNull(response.body)
            svar.roller.single { it.type == Rolletype.BIDRAGSMOTTAKER }.fødselsnummer shouldBe forelder
            svar.roller.single { it.type == Rolletype.BARN }.reellMottaker?.verge shouldBe true
            svar.roller.single { it.type == Rolletype.BARN }.rollehistorikk.single().reellMottaker?.verge shouldBe true
            th.transactional {
                val sak = bidragssakRepository.findByIdOrThrow(opprettet.saksnummer.verdi)
                sak.roller.single { it.rolleType == Rolletype.BARN }.mottagerErVerge shouldBe true
                sak.roller.single { it.rolleType == Rolletype.REELMOTTAKER }.mottagerErVerge shouldBe true
                sak.roller.single { it.rolleType == Rolletype.REELMOTTAKER }.fødselsdato shouldBe LocalDate.of(1985, 1, 1)
            }
        }

        @Test
        fun `opprett lagrer verge både på barnet og RM-rollen`() {
            val svar = bidragssakService.opprettSak(
                forespørsel(
                    Arbeidsfordeling.EIERENHET,
                    setOf(RolleDto(fødselsnummer = forelder, type = Rolletype.BIDRAGSMOTTAKER), barnMedMottaker(verge = true)),
                ),
            )

            th.transactional {
                val sak = bidragssakRepository.findByIdOrThrow(svar.saksnummer.verdi)
                sak.roller.single { it.rolleType == Rolletype.BARN }.mottagerErVerge shouldBe true
                sak.roller.single { it.rolleType == Rolletype.REELMOTTAKER }.mottagerErVerge shouldBe true
            }
        }

        @Test
        fun `barn med samme mottaker kan opprettes med ulik vergestatus`() {
            val søsken = genererPersonident(LocalDate.of(2017, 1, 1))
            stubPerson(søsken, LocalDate.of(2017, 1, 1))
            val opprettet = bidragssakService.opprettSak(
                forespørsel(
                    Arbeidsfordeling.EIERENHET,
                    setOf(
                        RolleDto(fødselsnummer = forelder, type = Rolletype.BIDRAGSMOTTAKER),
                        barnMedMottaker(verge = true),
                        barnMedMottaker(verge = false).copy(fødselsnummer = søsken),
                    ),
                ),
            )

            th.transactional {
                val roller = bidragssakRepository.findByIdOrThrow(opprettet.saksnummer.verdi).roller
                val rollerPerId = roller.associateBy { it.rolleId }
                rollerPerId[roller.single { it.fødselsnummer == barn.verdi }.rmRolleId]?.mottagerErVerge shouldBe true
                rollerPerId[roller.single { it.fødselsnummer == søsken.verdi }.rmRolleId]?.mottagerErVerge shouldBe false
            }
        }

        @Test
        fun `ny reell mottaker får sin egen fødselsdato ved rolleendring`() {
            val opprettet = bidragssakService.opprettSak(
                forespørsel(
                    Arbeidsfordeling.EIERENHET,
                    setOf(RolleDto(fødselsnummer = forelder, type = Rolletype.BIDRAGSMOTTAKER), barnMedMottaker(verge = false)),
                ),
            )
            val nyMottaker = genererPersonident(LocalDate.of(1990, 1, 1))
            stubPerson(nyMottaker, LocalDate.of(1990, 1, 1))
            val endretBarn = barnMedMottaker(verge = false).copy(
                reellMottaker = ReellMottakerDto(ReellMottaker(nyMottaker.verdi), verge = false, type = ReellMottakerType.PERSON),
            )

            bidragssakService.oppdaterRollerISak(OppdaterRollerISakRequest(opprettet.saksnummer, setOf(endretBarn)))

            th.transactional {
                val roller = bidragssakRepository.findByIdOrThrow(opprettet.saksnummer.verdi).roller
                val rmRolleId = roller.single { it.fødselsnummer == barn.verdi && it.rolleType == Rolletype.BARN }.rmRolleId
                roller.single { it.rolleId == rmRolleId }.fødselsdato shouldBe LocalDate.of(1990, 1, 1)
            }
        }

        @Test
        fun `vergeendring for ett barn endrer ikke søsken med samme mottaker`() {
            val søsken = genererPersonident(LocalDate.of(2017, 1, 1))
            stubPerson(søsken, LocalDate.of(2017, 1, 1))
            val opprettet = bidragssakService.opprettSak(
                forespørsel(
                    Arbeidsfordeling.EIERENHET,
                    setOf(
                        RolleDto(fødselsnummer = forelder, type = Rolletype.BIDRAGSMOTTAKER),
                        barnMedMottaker(verge = false),
                        barnMedMottaker(verge = false).copy(fødselsnummer = søsken),
                    ),
                ),
            )

            val svar = bidragssakService.oppdaterRollerISak(
                OppdaterRollerISakRequest(opprettet.saksnummer, setOf(barnMedMottaker(verge = true))),
            )

            svar.roller.single { it.fødselsnummer == barn }.reellMottaker?.verge shouldBe true
            svar.roller.single { it.fødselsnummer == søsken }.reellMottaker?.verge shouldBe false
            th.transactional {
                val roller = bidragssakRepository.findByIdOrThrow(opprettet.saksnummer.verdi).roller
                val rollerPerId = roller.associateBy { it.rolleId }
                rollerPerId[roller.single { it.fødselsnummer == barn.verdi }.rmRolleId]?.mottagerErVerge shouldBe true
                rollerPerId[roller.single { it.fødselsnummer == søsken.verdi }.rmRolleId]?.mottagerErVerge shouldBe false
                rollerPerId[roller.single { it.fødselsnummer == barn.verdi }.rmRolleId]?.fødselsdato shouldBe LocalDate.of(1985, 1, 1)
                rollerPerId[roller.single { it.fødselsnummer == søsken.verdi }.rmRolleId]?.fødselsdato shouldBe LocalDate.of(1985, 1, 1)
            }
        }

        @Test
        fun `viser verge satt i Bisys på RM-rollen`() {
            val opprettet = bidragssakService.opprettSak(
                forespørsel(
                    Arbeidsfordeling.EIERENHET,
                    setOf(RolleDto(fødselsnummer = forelder, type = Rolletype.BIDRAGSMOTTAKER), barnMedMottaker(verge = false)),
                ),
            )
            th.transactional {
                val sak = bidragssakRepository.findByIdOrThrow(opprettet.saksnummer.verdi)
                sak.roller.single { it.rolleType == Rolletype.REELMOTTAKER }.mottagerErVerge = true
                bidragssakRepository.save(sak)
            }

            th.transactional {
                val sak = bidragssakRepository.findByIdOrThrow(opprettet.saksnummer.verdi)
                sak.roller.single { it.rolleType == Rolletype.BARN }.mottagerErVerge shouldBe false
                sak.tilBidragSakDto(false).roller.single { it.type == Rolletype.BARN }.reellMottaker?.verge shouldBe true
            }
        }

        @Test
        fun `avviser verge når reell mottaker er samhandler`() {
            val body = mapOf(
                "kategori" to "N",
                "arbeidsfordeling" to "EEN",
                "roller" to listOf(
                    mapOf("fodselsnummer" to forelder.verdi, "type" to "BM"),
                    mapOf(
                        "fodselsnummer" to barn.verdi,
                        "type" to "BA",
                        "reellMottaker" to mapOf("ident" to "80000123456", "type" to "SAMHANDLER", "verge" to true),
                    ),
                ),
            )

            val response = testRestTemplate.postForEntity(url("sak"), medToken(body), String::class.java)

            response.statusCode shouldBe HttpStatus.BAD_REQUEST
        }

        @Test
        fun `kan fjerne verge uten å bytte reell mottaker`() {
            val opprettet = bidragssakService.opprettSak(
                forespørsel(
                    Arbeidsfordeling.EIERENHET,
                    setOf(RolleDto(fødselsnummer = forelder, type = Rolletype.BIDRAGSMOTTAKER), barnMedMottaker(verge = true)),
                ),
            )

            val svar = bidragssakService.oppdaterRollerISak(OppdaterRollerISakRequest(opprettet.saksnummer, setOf(barnMedMottaker(verge = false))))

            svar.roller.single { it.type == Rolletype.BARN }.reellMottaker?.verge shouldBe false
        }

        @Test
        fun `opprett lagrer verge på barnet og leser den tilbake`() {
            val svar = bidragssakService.opprettSak(
                forespørsel(
                    Arbeidsfordeling.FARSKAP,
                    setOf(RolleDto(fødselsnummer = forelder, type = Rolletype.BIDRAGSMOTTAKER), barnMedMottaker(verge = true)),
                ),
            )

            th.transactional {
                val sak = bidragssakRepository.findByIdOrThrow(svar.saksnummer.verdi)
                sak.roller.single { it.rolleType == Rolletype.BARN }.mottagerErVerge shouldBe true
                sak.tilBidragSakDto(false).roller.single { it.type == Rolletype.BARN }.reellMottaker?.verge shouldBe true
            }
        }

        @Test
        fun `verge på reell mottaker går foran mottagerErVerge`() {
            val opprettet = bidragssakService.opprettSak(forespørsel(Arbeidsfordeling.EIERENHET))
            val barnMedVergeIReellMottaker = RolleDto(
                fødselsnummer = barn,
                type = Rolletype.BARN,
                reellMottaker = ReellMottakerDto(ReellMottaker(mottaker.verdi), verge = true, type = ReellMottakerType.PERSON),
                mottagerErVerge = false,
            )

            bidragssakService.oppdaterRollerISak(OppdaterRollerISakRequest(opprettet.saksnummer, setOf(barnMedVergeIReellMottaker)))

            th.transactional {
                val sak = bidragssakRepository.findByIdOrThrow(opprettet.saksnummer.verdi)
                sak.roller.single { it.rolleType == Rolletype.BARN }.mottagerErVerge shouldBe true
            }
        }

        @Test
        @Suppress("DEPRECATION")
        fun `mottagerErVerge brukes når reellMottaker mangler`() {
            val opprettet = bidragssakService.opprettSak(forespørsel(Arbeidsfordeling.EIERENHET))
            val barnMedGammeltFelt = RolleDto(
                fødselsnummer = barn,
                type = Rolletype.BARN,
                reellMottager = ReellMottaker(mottaker.verdi),
                mottagerErVerge = true,
            )

            bidragssakService.oppdaterRollerISak(OppdaterRollerISakRequest(opprettet.saksnummer, setOf(barnMedGammeltFelt)))

            th.transactional {
                val sak = bidragssakRepository.findByIdOrThrow(opprettet.saksnummer.verdi)
                sak.roller.single { it.rolleType == Rolletype.BARN }.mottagerErVerge shouldBe true
            }
        }

        @Test
        fun `opprett godtar gamle felt fra frontend, setter ansatt fra skjerming og ignorerer inhabilitet`() {
            every { bidragPersonClient.hentGraderingsinfo(any()) } answers {
                val identer = firstArg<Set<Personident>>()
                Graderingsinfo(identer.associateWith { null }, identer.associateWith { it == forelder })
            }
            val body = mapOf(
                "kategori" to "N",
                "arbeidsfordeling" to "EEN",
                "eierfogd" to "9999",
                "ansatt" to false,
                "inhabilitet" to true,
                "roller" to listOf(mapOf("fodselsnummer" to forelder.verdi, "type" to "BM")),
            )

            val response = testRestTemplate.postForEntity(url("sak"), medToken(body), OpprettSakResponse::class.java)

            response.statusCode shouldBe HttpStatus.OK
            th.transactional {
                val sak = bidragssakRepository.findByIdOrThrow(requireNotNull(response.body).saksnummer.verdi)
                sak.ansatt shouldBe true
                sak.inhabilitet shouldBe false
            }
        }

        @Test
        fun `endring av roller fjerner ansatt når ingen part lenger er skjermet`() {
            every { bidragPersonClient.hentGraderingsinfo(any()) } answers {
                val identer = firstArg<Set<Personident>>()
                Graderingsinfo(identer.associateWith { null }, identer.associateWith { it == forelder })
            }
            val opprettet = bidragssakService.opprettSak(forespørsel(Arbeidsfordeling.EIERENHET))
            every { bidragPersonClient.hentGraderingsinfo(any()) } answers { BidragPersonTestConfig.ingenSkjermet(firstArg()) }

            bidragssakService.oppdaterRollerISak(OppdaterRollerISakRequest(opprettet.saksnummer, setOf(barnMedMottaker(verge = false))))

            th.transactional { bidragssakRepository.findByIdOrThrow(opprettet.saksnummer.verdi).ansatt shouldBe false }
        }

        @Test
        fun `endring av roller avviser manglende sakstilgang uten å endre roller`() {
            val opprettet = bidragssakService.opprettSak(forespørsel(Arbeidsfordeling.EIERENHET))
            every { tilgangClient.harTilgangSaksnummer(opprettet.saksnummer) } returns false
            val request = OppdaterRollerISakRequest(opprettet.saksnummer, setOf(RolleDto(fødselsnummer = barn, type = Rolletype.BARN)))

            val response = testRestTemplate.postForEntity(url("sak/oppdater/roller"), medToken(request), String::class.java)

            response.statusCode shouldBe HttpStatus.FORBIDDEN
            th.transactional {
                bidragssakRepository.findByIdOrThrow(opprettet.saksnummer.verdi).roller.none { it.rolleType == Rolletype.BARN } shouldBe true
            }
        }

        @Test
        fun `oppdatering av sak avviser manglende sakstilgang uten å endre saken`() {
            val opprettet = bidragssakService.opprettSak(forespørsel(Arbeidsfordeling.EIERENHET))
            every { tilgangClient.harTilgangSaksnummer(opprettet.saksnummer) } returns false
            val request = OppdaterSakRequest(opprettet.saksnummer, levdeAdskilt = true)

            val response = testRestTemplate.postForEntity(url("sak/oppdater"), medToken(request), String::class.java)

            response.statusCode shouldBe HttpStatus.FORBIDDEN
            th.transactional {
                bidragssakRepository.findByIdOrThrow(opprettet.saksnummer.verdi).levdeAdskilt shouldBe false
            }
        }

        @Test
        fun `avviser reell mottaker med tom ident`() {
            val body = mapOf(
                "kategori" to "N",
                "arbeidsfordeling" to "EEN",
                "roller" to listOf(
                    mapOf("fodselsnummer" to barn.verdi, "type" to "BA", "reellMottaker" to mapOf("ident" to " ", "type" to "PERSON")),
                ),
            )

            val response = testRestTemplate.postForEntity(url("sak"), medToken(body), String::class.java)

            response.statusCode shouldBe HttpStatus.BAD_REQUEST
        }

        @Test
        fun `INH godtar myndig barn uten reell mottaker`() {
            val request = forespørsel(Arbeidsfordeling.SETTEKONTOR, setOf(RolleDto(fødselsnummer = forelder, type = Rolletype.BARN)))

            val response = testRestTemplate.postForEntity(url("sak"), medToken(request), String::class.java)

            response.statusCode shouldBe HttpStatus.OK
        }

        @Test
        fun `avviser BM som RM ved opprettelse`() {
            val barnMedBmSomRm = barnMedMottaker(verge = false).copy(
                reellMottaker = ReellMottakerDto(ReellMottaker(forelder.verdi), type = ReellMottakerType.PERSON),
            )
            val request = forespørsel(
                Arbeidsfordeling.EIERENHET,
                setOf(RolleDto(fødselsnummer = forelder, type = Rolletype.BIDRAGSMOTTAKER), barnMedBmSomRm),
            )

            val response = testRestTemplate.postForEntity(url("sak"), medToken(request), String::class.java)

            response.statusCode shouldBe HttpStatus.BAD_REQUEST
        }

        @Test
        fun `kan legge til barn selv om et annet barn har BM som RM`() {
            val opprettet = bidragssakService.opprettSak(
                forespørsel(
                    Arbeidsfordeling.EIERENHET,
                    setOf(RolleDto(fødselsnummer = forelder, type = Rolletype.BIDRAGSMOTTAKER), barnMedMottaker(verge = false)),
                ),
            )
            th.transactional {
                val sak = bidragssakRepository.findByIdOrThrow(opprettet.saksnummer.verdi)
                sak.roller.single { it.rolleType == Rolletype.REELMOTTAKER }.fødselsnummer = forelder.verdi
                bidragssakRepository.save(sak)
            }

            val nyttBarn = genererPersonident()
            stubPerson(nyttBarn, LocalDate.now().minusYears(10))
            val svar = bidragssakService.oppdaterRollerISak(
                OppdaterRollerISakRequest(opprettet.saksnummer, setOf(RolleDto(fødselsnummer = nyttBarn, type = Rolletype.BARN))),
            )
            svar.roller.single { it.fødselsnummer == nyttBarn }.type shouldBe Rolletype.BARN
        }

        @Test
        fun `EEN avviser tomt rollesett`() {
            val response = testRestTemplate.postForEntity(
                url("sak"),
                medToken(forespørsel(Arbeidsfordeling.EIERENHET, emptySet())),
                String::class.java,
            )

            response.statusCode shouldBe HttpStatus.BAD_REQUEST
        }

        @Test
        fun `opprett krever autentisering`() {
            val response = testRestTemplate.postForEntity(url("sak"), forespørsel(Arbeidsfordeling.EIERENHET), String::class.java)

            response.statusCode shouldBe HttpStatus.UNAUTHORIZED
        }

        @Test
        fun `opprett avviser ugyldig token`() {
            val response = testRestTemplate.postForEntity(
                url("sak"),
                HttpEntity(forespørsel(Arbeidsfordeling.EIERENHET), HttpHeaders().apply { setBearerAuth("ugyldig") }),
                String::class.java,
            )

            response.statusCode shouldBe HttpStatus.UNAUTHORIZED
        }

        @Test
        fun `endring av roller krever autentisering`() {
            val request = OppdaterRollerISakRequest(Saksnummer("2600000"), setOf(RolleDto(fødselsnummer = barn, type = Rolletype.BARN)))

            val response = testRestTemplate.postForEntity(url("sak/oppdater/roller"), HttpEntity(request), String::class.java)

            response.statusCode shouldBe HttpStatus.UNAUTHORIZED
        }
    }

    @Nested
    inner class OppdaterSak {
        private lateinit var saksnummer: Saksnummer
        private lateinit var saksnummerMedSamhandlere: Saksnummer

        private val fnrBM = genererPersonident()
        private val fnrBM2 = genererPersonident()
        private val fnrBP = genererPersonident()
        private val fnrBA1 = genererPersonident()
        private val fnrBA2 = genererPersonident()
        private val fnrBA3 = genererPersonident()

        @BeforeEach
        fun setUp() {
            clearMocks(identConsumer)
            every { identConsumer.hentPersonInformasjon(any()) } returns null

            MDC.put("callId", "NavCallId")

            // lag personer
            stubPerson(fnrBM, LocalDate.now().minusYears(30))
            stubPerson(fnrBM2, LocalDate.now().minusYears(30))
            stubPerson(fnrBP, LocalDate.now().minusYears(30))

            stubPerson(fnrBA1, LocalDate.now().minusYears(18).minusDays(1))
            stubPerson(fnrBA2, LocalDate.now().minusYears(18).minusDays(1))

            // Umyndig barn
            stubPerson(fnrBA3, LocalDate.now().minusYears(10))

            every { identConsumer.hentAlleIdenter(any()) }.answers { listOf(firstArg()) }
            every { identConsumer.hentPersonidenter(any()) }.answers { listOf(PersonidentDto(firstArg(), false, Identgruppe.FOLKEREGISTERIDENT)) }
            every { identConsumer.hentGjeldendeIdent(any()) }.answers { firstArg() }

            // Sak 1: BA1/BA2 myndige -> har RM. BA3 umyndig -> kan være uten RM.
            saksnummer =
                bidragssakService
                    .opprettSak(
                        OpprettSakRequest(
                            roller =
                            setOf(
                                RolleDto(fnrBM, Rolletype.BIDRAGSMOTTAKER),
                                RolleDto(fnrBP, Rolletype.BIDRAGSPLIKTIG),
                                rolleBarnMedRm(fnrBA1, rm = fnrBA1.verdi),
                                rolleBarnMedRm(fnrBA2, rm = fnrBA2.verdi),
                                rolleBarnUtenRm(fnrBA3),
                            ),
                        ),
                    ).saksnummer

            saksnummerMedSamhandlere =
                bidragssakService
                    .opprettSak(
                        OpprettSakRequest(
                            roller =
                            setOf(
                                RolleDto(fnrBM2, Rolletype.BIDRAGSMOTTAKER),
                                RolleDto(fnrBP, Rolletype.BIDRAGSPLIKTIG),
                                rolleBarnMedRm(fnrBA1, rm = "80060878901"), // samhandler-RM (gyldig RM)
                                rolleBarnMedRm(fnrBA2, rm = "80070978901"), // samhandler-RM (gyldig RM)
                                rolleBarnMedRm(fnrBA3, rm = "80050778901"),
                            ),
                        ),
                    ).saksnummer
        }

        @Test
        fun `skal oppdatere bidragssak med alle felter fra dto`() {
            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummer,
                    status = Bidragssakstatus.AK,
                    levdeAdskilt = true,
                    sanertDato = LocalDate.now(),
                    arbeidsfordeling = Arbeidsfordeling.BARNEBORTFØRING,
                    kategorikode = Sakskategori.UTLAND,
                    landkode = Landkode("SWE"),
                    konvensjonskode = Konvensjon.H73,
                    konvensjonsdato = LocalDate.now(),
                    ffuReferansenr = "Foo",
                ),
            )

            val oppdatertSak = bidragssakRepository.findByIdOrThrow(saksnummer.verdi)
            oppdatertSak.status shouldBe Bidragssakstatus.AK
            oppdatertSak.ansatt shouldBe false // ansatt fra klienten ignoreres, ingen part er skjermet
            oppdatertSak.inhabilitet shouldBe false // ny løsning endrer ikke inhabilitet
            oppdatertSak.levdeAdskilt shouldBe true
            oppdatertSak.sanertDato shouldBe LocalDate.now()
            oppdatertSak.arbeidsfordeling shouldBe Arbeidsfordeling.BARNEBORTFØRING
            oppdatertSak.kategori shouldBe Sakskategori.UTLAND
            oppdatertSak.land shouldBe "SWE"
            oppdatertSak.konvensjon shouldBe Konvensjon.H73
            oppdatertSak.konvensjonsdato shouldBe LocalDate.now()
            oppdatertSak.ffuReferansenr shouldBe "Foo"
            oppdatertSak.roller shouldHaveSize 7
        }

        @Test
        fun `kan ikke bytte kjent BM via noen av oppdateringsendepunktene`() {
            val endringer = setOf(RolleDto(fnrBM2, Rolletype.BIDRAGSMOTTAKER))

            shouldThrow<IllegalArgumentException> {
                bidragssakService.oppdaterSak(OppdaterSakRequest(saksnummer = saksnummer, roller = endringer))
            }
            shouldThrow<IllegalArgumentException> {
                bidragssakService.oppdaterRollerISak(OppdaterRollerISakRequest(saksnummer = saksnummer, roller = endringer))
            }

            th.transactional {
                val sak = bidragssakRepository.findByIdOrThrow(saksnummer.verdi)
                sak.roller.first { it.rolleType == Rolletype.BIDRAGSMOTTAKER }.fødselsnummer shouldBe fnrBM.verdi
            }
        }

        @Test
        fun `eldre sak kan opprettes tom men krever kjent person ved oppdatering`() {
            val tomSak = bidragssakService.nySak(NySakCommandDto(Enhetsnummer("1701"))).saksnummer

            shouldThrow<IllegalArgumentException> {
                bidragssakService.oppdaterSak(OppdaterSakRequest(saksnummer = tomSak))
            }

            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = tomSak,
                    roller = setOf(RolleDto(fnrBM, Rolletype.BIDRAGSMOTTAKER)),
                ),
            )

            th.transactional {
                bidragssakRepository.findByIdOrThrow(tomSak.verdi).roller
                    .single { it.rolleType == Rolletype.BIDRAGSMOTTAKER }
                    .fødselsnummer shouldBe fnrBM.verdi
            }
        }

        @Test
        fun `metadata kan oppdateres når myndig barn uten RM ikke er med i forespørselen`() {
            th.transactional {
                val sak = bidragssakRepository.findByIdOrThrow(saksnummer.verdi)
                sak.roller.first { it.rolleType == Rolletype.BARN && it.fødselsnummer == fnrBA1.verdi }.rmRolleId = null
                bidragssakRepository.save(sak)
            }

            bidragssakService.oppdaterSak(OppdaterSakRequest(saksnummer = saksnummer, status = Bidragssakstatus.AK))

            th.transactional {
                bidragssakRepository.findByIdOrThrow(saksnummer.verdi).status shouldBe Bidragssakstatus.AK
            }
        }

        @Test
        fun `skal lagre nytt barn med reell mottaker`() {
            val nyttBarnFnr = genererPersonident()
            val rmFnr = genererPersonident()
            stubPerson(rmFnr, LocalDate.now().minusYears(40))

            stubPerson(nyttBarnFnr, LocalDate.now().minusYears(18).minusDays(1))

            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummer,
                    roller = setOf(rolleBarnMedRm(nyttBarnFnr, rm = rmFnr.verdi)),
                ),
            )

            th.transactional {
                val oppdatertSak = bidragssakRepository.findByIdOrThrow(saksnummer.verdi)
                oppdatertSak.roller shouldHaveSize 9

                val sortertRollehistorikkBarn1 =
                    oppdatertSak.roller
                        .first {
                            it.fødselsnummer == fnrBA1.verdi && it.rolleType == Rolletype.BARN
                        }.rollehistorikk
                        .sortedBy { it.opprettetTidspunkt }

                val sortertRollehistorikkBarn2 =
                    oppdatertSak.roller
                        .first {
                            it.fødselsnummer == fnrBA2.verdi && it.rolleType == Rolletype.BARN
                        }.rollehistorikk
                        .sortedBy { it.opprettetTidspunkt }

                val sortertRollehistorikkNyttBarn =
                    oppdatertSak.roller
                        .first {
                            it.fødselsnummer == nyttBarnFnr.verdi && it.rolleType == Rolletype.BARN
                        }.rollehistorikk
                        .sortedBy { it.opprettetTidspunkt }

                sortertRollehistorikkBarn1[0].rmRolleId shouldBe
                    oppdatertSak.roller.first { it.fødselsnummer == fnrBA1.verdi && it.rolleType == Rolletype.REELMOTTAKER }.rolleId

                sortertRollehistorikkBarn2[0]
                    .rmRolleId shouldBe
                    oppdatertSak.roller.first { it.fødselsnummer == fnrBA2.verdi && it.rolleType == Rolletype.REELMOTTAKER }.rolleId

                sortertRollehistorikkNyttBarn[0]
                    .rmRolleId shouldBe
                    oppdatertSak.roller.first { it.fødselsnummer == rmFnr.verdi && it.rolleType == Rolletype.REELMOTTAKER }.rolleId

                sortertRollehistorikkNyttBarn[0].rolle?.rolleId shouldBe
                    oppdatertSak.roller.first { it.fødselsnummer == nyttBarnFnr.verdi && it.rolleType == Rolletype.BARN }.rolleId

                sortertRollehistorikkNyttBarn[0].rmRolleId shouldBe
                    oppdatertSak.roller.first { it.fødselsnummer == rmFnr.verdi && it.rolleType == Rolletype.REELMOTTAKER }.rolleId

                sortertRollehistorikkNyttBarn[0].rmRolleFødselsnummer shouldBe
                    oppdatertSak.roller.first { it.fødselsnummer == rmFnr.verdi && it.rolleType == Rolletype.REELMOTTAKER }.fødselsnummer
            }
        }

        @Test
        fun `avviser reell mottaker som ikke finnes`() {
            val nyttBarnFnr = genererPersonident()
            stubPerson(nyttBarnFnr, LocalDate.now().minusYears(10))

            shouldThrowMessage("Rolle forsøk opprettet for person som ikke finnes.") {
                bidragssakService.oppdaterSak(
                    OppdaterSakRequest(
                        saksnummer = saksnummer,
                        roller = setOf(rolleBarnMedRm(nyttBarnFnr, rm = genererPersonident().verdi)),
                    ),
                )
            }
        }

        @Test
        fun `skal lagre ny reell mottager`() {
            val rmFnr = genererPersonident()
            stubPerson(rmFnr, LocalDate.now().minusYears(40))

            // BA3 er under 18 i setup, men nå legger vi til RM på BA3 -> OK
            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummer,
                    roller = setOf(rolleBarnMedRm(fnrBA3, rm = rmFnr.verdi)),
                ),
            )

            th.transactional {
                val oppdatertSak = bidragssakRepository.findByIdOrThrow(saksnummer.verdi)

                oppdatertSak.roller
                    .first { it.fødselsnummer == fnrBA3.verdi && it.rolleType == Rolletype.BARN }
                    .rmRolleId shouldBe
                    oppdatertSak.roller.first { it.fødselsnummer == rmFnr.verdi && it.rolleType == Rolletype.REELMOTTAKER }.rolleId

                oppdatertSak.roller
                    .first { it.fødselsnummer == fnrBA3.verdi && it.rolleType == Rolletype.BARN }
                    .rollehistorikk
                    .first()
                    .typeEndring shouldBe
                    TypeEndring.SATT_NY_RM

                oppdatertSak.roller shouldHaveSize 8

                val rollehistorikkDto =
                    oppdatertSak.roller
                        .first { it.fødselsnummer == fnrBA3.verdi && it.rolleType == Rolletype.BARN }
                        .rollehistorikk
                        .toRollehistorikkDto(
                            oppdatertSak.roller,
                        )
                rollehistorikkDto.first().typeEndring shouldBe
                    TypeEndring.SATT_NY_RM
            }
        }

        @Test
        fun `skal ikke lagre duplikat mottaker`() {
            // Oppdaterer bare BM (og rører ikke BA-rollene) -> skal ikke trigge validator på BA-rollene
            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummer,
                    roller = setOf(RolleDto(fnrBM, Rolletype.BIDRAGSMOTTAKER)),
                ),
            )

            th.transactional {
                val oppdatertSak = bidragssakRepository.findByIdOrThrow(saksnummer.verdi)
                oppdatertSak.roller shouldHaveSize 7
            }
        }

        @Test
        fun `skal lagre endring av reell mottager`() {
            val rmFnr = genererPersonident()
            stubPerson(rmFnr, LocalDate.now().minusYears(40))

            // BA1 er myndig -> fortsatt RM (bytter RM)
            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummer,
                    roller = setOf(rolleBarnMedRm(fnrBA1, rm = rmFnr.verdi)),
                ),
            )

            th.transactional {
                val oppdatertSak = bidragssakRepository.findByIdOrThrow(saksnummer.verdi)

                val sortertRollehistorikk =
                    oppdatertSak.roller
                        .first {
                            it.fødselsnummer == fnrBA1.verdi && it.rolleType == Rolletype.BARN
                        }.rollehistorikk
                        .sortedBy { it.opprettetTidspunkt }

                sortertRollehistorikk[1]
                    .rmRolleId shouldBe
                    oppdatertSak.roller.filter { it.fødselsnummer == rmFnr.verdi && it.rolleType == Rolletype.REELMOTTAKER }[0].rolleId

                sortertRollehistorikk[1].typeEndring shouldBe TypeEndring.SATT_RM

                oppdatertSak.roller shouldHaveSize 8
            }
        }

        @Test
        fun `oppdaterer barn og RM til gjeldende ident og lagrer ENDRE_FNR-historikk`() {
            val gammelRmIdent = genererPersonident()
            stubPerson(gammelRmIdent, LocalDate.now().minusYears(40))
            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummer,
                    roller = setOf(rolleBarnMedRm(fnrBA3, rm = gammelRmIdent.verdi)),
                ),
            )
            val rmRolleIdFør = bidragssakRepository.findByIdOrThrow(saksnummer.verdi).roller
                .single { it.rolleType == Rolletype.REELMOTTAKER && it.fødselsnummer == gammelRmIdent.verdi }
                .rolleId

            val nyBarnIdent = genererPersonident()
            val nyRmIdent = genererPersonident()
            stubPerson(nyRmIdent, LocalDate.now().minusYears(40))
            stubPerson(nyBarnIdent, LocalDate.now().minusYears(10))
            stubPersonidenter(gjeldende = mapOf(fnrBA3 to nyBarnIdent, gammelRmIdent to nyRmIdent))

            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummer,
                    roller = setOf(rolleBarnMedRm(nyBarnIdent, rm = nyRmIdent.verdi)),
                ),
            )

            th.transactional {
                val oppdatertSak = bidragssakRepository.findByIdOrThrow(saksnummer.verdi)
                val barn = oppdatertSak.roller.single { it.rolleType == Rolletype.BARN && it.fødselsnummer == nyBarnIdent.verdi }
                val barnHistorikk = barn.rollehistorikk.single { it.typeEndring == TypeEndring.ENDRE_FNR }
                barnHistorikk.rolleFødselsnummer shouldBe fnrBA3.verdi
                barnHistorikk.rmRolleFødselsnummer shouldBe nyBarnIdent.verdi
                barn.rollehistorikk.none { it.typeEndring == TypeEndring.SATT_RM } shouldBe true

                val rm = oppdatertSak.roller.single { it.rolleType == Rolletype.REELMOTTAKER && it.fødselsnummer == nyRmIdent.verdi }
                rm.rolleId shouldBe rmRolleIdFør
                val rmHistorikk = rm.rollehistorikk.single { it.typeEndring == TypeEndring.ENDRE_FNR }
                rmHistorikk.rolleFødselsnummer shouldBe gammelRmIdent.verdi
                rmHistorikk.rmRolleFødselsnummer shouldBe nyRmIdent.verdi
                rmHistorikk.rmRolleId shouldBe null
                oppdatertSak.roller.count { it.rolleType == Rolletype.REELMOTTAKER } shouldBe 3
            }
        }

        @Test
        fun `avviser nytt barn med ny ident når lagret barn har gammel ident som ikke er oppdatert`() {
            val nyBarnIdent = genererPersonident()
            stubPerson(nyBarnIdent, LocalDate.now().minusYears(10))
            stubPersonidenter(historiske = mapOf(nyBarnIdent to fnrBA3))

            shouldThrowMessage("En person kan bare ha én rolle i saken, unntatt RM og FR.") {
                bidragssakService.oppdaterSak(OppdaterSakRequest(saksnummer = saksnummer, roller = setOf(rolleBarnUtenRm(nyBarnIdent))))
            }

            th.transactional {
                val sak = bidragssakRepository.findByIdOrThrow(saksnummer.verdi)
                sak.roller.none { it.fødselsnummer == nyBarnIdent.verdi } shouldBe true
                sak.roller.single { it.rolleType == Rolletype.BARN && it.fødselsnummer == fnrBA3.verdi }.rollehistorikk
                    .none { it.typeEndring == TypeEndring.ENDRE_FNR } shouldBe true
            }
        }

        @Test
        fun `skal lagre fjerning av reell mottager`() {
            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummer,
                    roller = setOf(rolleBarnMedRm(fnrBA3)),
                ),
            )

            th.transactional {
                bidragssakRepository.findByIdOrThrow(saksnummer.verdi)
            }

            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummer,
                    roller = setOf(rolleBarnUtenRm(fnrBA3)),
                ),
            )

            th.transactional {
                val oppdatertSak = bidragssakRepository.findByIdOrThrow(saksnummer.verdi)
                oppdatertSak.roller.first { it.fødselsnummer == fnrBA3.verdi && it.rolleType == Rolletype.BARN }.rmRolleId shouldBe null

                val sortertRollehistorikk =
                    oppdatertSak.roller
                        .first {
                            it.fødselsnummer == fnrBA3.verdi && it.rolleType == Rolletype.BARN
                        }.rollehistorikk
                        .sortedBy { it.opprettetTidspunkt }

                sortertRollehistorikk[0].rmRolleId shouldNotBe null
                sortertRollehistorikk[1].rmRolleId shouldBe null
                sortertRollehistorikk[0].typeEndring shouldBe TypeEndring.SATT_NY_RM
                sortertRollehistorikk[1].typeEndring shouldBe TypeEndring.SATT_TIL_BM
            }
        }

        @Test
        fun `skal takle internt bytte av reell mottager`() {
            val rm1 = genererPersonident().verdi
            val rm2 = genererPersonident().verdi
            stubPerson(Personident(rm1), LocalDate.now().minusYears(40))
            stubPerson(Personident(rm2), LocalDate.now().minusYears(40))
            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummer,
                    roller =
                    setOf(
                        rolleBarnMedRm(fnrBA1, rm = rm1),
                        rolleBarnMedRm(fnrBA2, rm = rm2),
                    ),
                ),
            )

            th.transactional {
                val oppdatertSak = bidragssakRepository.findByIdOrThrow(saksnummer.verdi)
                oppdatertSak.roller shouldHaveSize 9

                val sortertRollehistorikkBarn1 =
                    oppdatertSak.roller
                        .first {
                            it.fødselsnummer == fnrBA1.verdi && it.rolleType == Rolletype.BARN
                        }.rollehistorikk
                        .sortedBy { it.opprettetTidspunkt }

                val sortertRollehistorikkBarn2 =
                    oppdatertSak.roller
                        .first {
                            it.fødselsnummer == fnrBA2.verdi && it.rolleType == Rolletype.BARN
                        }.rollehistorikk
                        .sortedBy { it.opprettetTidspunkt }

                sortertRollehistorikkBarn1[1]
                    .rmRolleId shouldBe
                    oppdatertSak.roller.filter { it.fødselsnummer.toString() == rm1 && it.rolleType == Rolletype.REELMOTTAKER }[0].rolleId

                sortertRollehistorikkBarn1[1].typeEndring shouldBe TypeEndring.SATT_RM

                sortertRollehistorikkBarn2[1]
                    .rmRolleId shouldBe
                    oppdatertSak.roller.filter { it.fødselsnummer.toString() == rm2 && it.rolleType == Rolletype.REELMOTTAKER }[0].rolleId

                sortertRollehistorikkBarn2[1].typeEndring shouldBe TypeEndring.SATT_RM
            }
        }

        @Test
        fun `skal lagre nytt barn med reell mottager som er samhandler`() {
            val nyttBarnFnr = genererPersonident()
            stubPerson(nyttBarnFnr, LocalDate.now().minusYears(18).minusDays(1))

            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummerMedSamhandlere,
                    roller = setOf(rolleBarnMedRm(nyttBarnFnr, rm = "85000000083")),
                ),
            )

            th.transactional {
                val oppdatertSak = bidragssakRepository.findByIdOrThrow(saksnummerMedSamhandlere.verdi)
                // Opprinnelig i setup: BM, BP, BA1 + RM, BA2 + RM, BA3 + RM = 8 roller, så legger vi til ett barn med RM = 10 roller
                oppdatertSak.roller shouldHaveSize 10
            }
        }

        @Test
        fun `skal lagre endring av reell mottager som er samhandler`() {
            // BA2 er myndig -> fortsatt RM
            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummerMedSamhandlere,
                    roller = setOf(rolleBarnMedRm(fnrBA2, rm = "85000000083")),
                ),
            )

            th.transactional {
                val oppdatertSak = bidragssakRepository.findByIdOrThrow(saksnummerMedSamhandlere.verdi)
                // Opprinnelig i setup: BM, BP, BA1 + RM, BA2 + RM, BA3 + RM = 8 roller, men BA2 sin RM endres så en ny RM-rolle lages, til sammen 9 roller
                oppdatertSak.roller shouldHaveSize 9
            }
        }

        @Test
        fun `skal lagre fjerning av reell mottager som er samhandler`() {
            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummerMedSamhandlere,
                    roller = setOf(rolleBarnUtenRm(fnrBA3)),
                ),
            )

            th.transactional {
                val oppdatertSak = bidragssakRepository.findByIdOrThrow(saksnummerMedSamhandlere.verdi)
                oppdatertSak.roller shouldNotBe null
            }
        }

        @Test
        fun `skal takle internt bytte av reell mottager som er samhandler`() {
            // BA2 myndig -> RM ok, BA3 under 18 -> RM ok (her lar vi begge ha RM)
            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummerMedSamhandlere,
                    roller =
                    setOf(
                        rolleBarnMedRm(fnrBA2, rm = "80000008111"),
                        rolleBarnMedRm(fnrBA3, rm = "85000000083"),
                    ),
                ),
            )

            th.transactional {
                val oppdatertSak = bidragssakRepository.findByIdOrThrow(saksnummerMedSamhandlere.verdi)
                // Opprinnelig i setup: BM, BP, BA1 + RM, BA2 + RM, BA3 + RM = 8 roller, men BA2 og BA3 sine RM endres så to nye RM-roller lages, til sammen 10 roller
                oppdatertSak.roller shouldHaveSize 10
            }
        }

        @Test
        fun `skal sette eierfogd til det som returneres fra hentEnhetForArbeidsfordelingGeografiskTilknytning`() {
            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummer,
                    kategorikode = Sakskategori.UTLAND,
                    landkode = Landkode("SWE"),
                    konvensjonskode = Konvensjon.H73,
                    konvensjonsdato = LocalDate.now(),
                    ffuReferansenr = "Foo",
                ),
            )

            th.transactional {
                val oppdatertSak = bidragssakRepository.findByIdOrThrow(saksnummer.verdi)
                val sisteEierfogd = oppdatertSak.tilganger.filter { it.tilgangTomDato == null }
                sisteEierfogd.size shouldBe 1
                sisteEierfogd.first().enhetsnummer shouldBe BidragOrganisasjonTestConfig.EIERFOGD_UTLAND
                oppdatertSak.eierfogd shouldBe BidragOrganisasjonTestConfig.EIERFOGD_UTLAND
            }
        }

        @Test
        fun `skal ikke lagre ny forekomst rollehistorikk hvis rm er uendret`() {
            // Rollen oppdateres med samme RM som ligger på barnet fra før fra initiell opprettelse av sak
            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummer,
                    roller =
                    setOf(
                        RolleDto(
                            type = Rolletype.BARN,
                            objektnummer = "04",
                            fødselsnummer = fnrBA1,
                            foedselsnummer = fnrBA1,
                            reellMottager = null,
                            reellMottaker = ReellMottakerDto(ident = ReellMottaker("85000000076"), verge = false),
                            rollehistorikk = emptyList(),
                        ),
                        RolleDto(
                            type = Rolletype.BARN,
                            objektnummer = "05",
                            fødselsnummer = fnrBA2,
                            foedselsnummer = fnrBA2,
                            reellMottager = null,
                            reellMottaker = ReellMottakerDto(ident = ReellMottaker(fnrBA2.verdi), verge = false),
                            rollehistorikk = emptyList(),
                        ),
                    ),
                ),
            )

            bidragssakService.oppdaterSak(
                OppdaterSakRequest(
                    saksnummer = saksnummer,
                    roller =
                    setOf(
                        RolleDto(
                            type = Rolletype.BARN,
                            objektnummer = "04",
                            fødselsnummer = fnrBA1,
                            foedselsnummer = fnrBA1,
                            reellMottager = null,
                            reellMottaker = ReellMottakerDto(ident = ReellMottaker("85000000076"), verge = false),
                            rollehistorikk = emptyList(),
                        ),
                        RolleDto(
                            type = Rolletype.BARN,
                            objektnummer = "05",
                            fødselsnummer = fnrBA2,
                            foedselsnummer = fnrBA2,
                            reellMottager = null,
                            reellMottaker = ReellMottakerDto(ident = ReellMottaker(fnrBA2.verdi), verge = false),
                            rollehistorikk = emptyList(),
                        ),
                    ),
                ),
            )

            th.transactional {
                val oppdatertSak = bidragssakRepository.findByIdOrThrow(saksnummer.verdi)

                val sortertRollehistorikk1 =
                    oppdatertSak.roller
                        .first {
                            it.fødselsnummer == fnrBA1.verdi && it.rolleType == Rolletype.BARN
                        }.rollehistorikk
                        .sortedBy { it.opprettetTidspunkt }

                val sortertRollehistorikk2 =
                    oppdatertSak.roller
                        .first {
                            it.fødselsnummer == fnrBA2.verdi && it.rolleType == Rolletype.BARN
                        }.rollehistorikk
                        .sortedBy { it.opprettetTidspunkt }

                oppdatertSak.roller
                    .filter {
                        it.fødselsnummer == fnrBA1.verdi && it.rolleType == Rolletype.BARN
                    } shouldHaveSize 1

                sortertRollehistorikk1 shouldHaveSize 2
                sortertRollehistorikk2 shouldHaveSize 1

                sortertRollehistorikk1[0]
                    .rmRolleId shouldBe
                    oppdatertSak.roller.filter { it.fødselsnummer == fnrBA1.verdi && it.rolleType == Rolletype.REELMOTTAKER }[0].rolleId

                sortertRollehistorikk1[0].typeEndring shouldBe TypeEndring.SATT_NY_RM

                oppdatertSak.roller shouldHaveSize 8
            }
        }
    }

    @Nested
    inner class OpprettSak {
        @BeforeEach
        fun setUp() {
            clearMocks(identConsumer)
            every { identConsumer.hentAlleIdenter(any()) }.answers { listOf(firstArg()) }
            every { identConsumer.hentGjeldendeIdent(any()) }.answers { firstArg() }
        }

        @Test
        fun `oppretter sak basert på OpprettSakRequest med korrekte felter`() {
            val bp = genererPersonident()
            val bm = genererPersonident()
            val ba = genererPersonident()

            stubPerson(bp, LocalDate.now().minusYears(30))
            stubPerson(bm, LocalDate.now().minusYears(30))
            stubPerson(ba, LocalDate.now().minusYears(3))

            val opprettSak =
                bidragssakService.opprettSak(
                    OpprettSakRequest(
                        kategori = Sakskategori.NASJONAL,
                        konvensjon = Konvensjon.NI,
                        roller =
                        setOf(
                            RolleDto(bp, Rolletype.BIDRAGSMOTTAKER),
                            RolleDto(bm, Rolletype.BIDRAGSPLIKTIG),
                            RolleDto(ba, Rolletype.BARN),
                        ),
                    ),
                )

            opprettSak shouldNotBe null
            val nySakFraBase = bidragssakRepository.findByIdOrThrow(opprettSak.saksnummer.verdi)
            nySakFraBase.roller shouldExist { it.fødselsnummer == bp.verdi && it.rolleType == Rolletype.BIDRAGSMOTTAKER }
            nySakFraBase.roller shouldExist { it.fødselsnummer == bm.verdi && it.rolleType == Rolletype.BIDRAGSPLIKTIG }
        }

        @Test
        fun `test på at det ikke opprettes ny sak hvis matchende sak allerede finnes på roller`() {
            val bp = genererPersonident()
            val bm1 = genererPersonident()
            val bm2 = genererPersonident()
            val ba = genererPersonident()

            stubPerson(bp, LocalDate.now().minusYears(30))
            stubPerson(bm1, LocalDate.now().minusYears(30))
            stubPerson(bm2, LocalDate.now().minusYears(30))
            stubPerson(ba, LocalDate.now().minusYears(3))

            val eksisterendeSak =
                bidragssakService.opprettSak(
                    OpprettSakRequest(
                        kategori = Sakskategori.NASJONAL,
                        konvensjon = Konvensjon.NI,
                        roller =
                        setOf(
                            RolleDto(bm1, Rolletype.BIDRAGSMOTTAKER),
                            RolleDto(bp, Rolletype.BIDRAGSPLIKTIG),
                            RolleDto(ba, Rolletype.BARN),
                        ),
                    ),
                )

            bidragssakService.opprettSak(
                OpprettSakRequest(
                    kategori = Sakskategori.NASJONAL,
                    konvensjon = Konvensjon.NI,
                    roller =
                    setOf(
                        RolleDto(bm2, Rolletype.BIDRAGSMOTTAKER),
                        RolleDto(bp, Rolletype.BIDRAGSPLIKTIG),
                        RolleDto(ba, Rolletype.BARN),
                    ),
                ),
            )

            val nyopprettetSak =
                bidragssakService.opprettSak(
                    OpprettSakRequest(
                        kategori = Sakskategori.NASJONAL,
                        konvensjon = Konvensjon.H73,
                        roller =
                        setOf(
                            RolleDto(bm1, Rolletype.BIDRAGSMOTTAKER),
                            RolleDto(bp, Rolletype.BIDRAGSPLIKTIG),
                            RolleDto(ba, Rolletype.BARN),
                        ),
                    ),
                )

            // Det er ikke opprettet en ny sak, saksnummer til eksisterende sak returneres.
            nyopprettetSak.saksnummer shouldBe eksisterendeSak.saksnummer
            val nySakFraBase = bidragssakRepository.findByIdOrThrow(eksisterendeSak.saksnummer.verdi)
            nySakFraBase.roller shouldExist { it.fødselsnummer == bm1.verdi && it.rolleType == Rolletype.BIDRAGSMOTTAKER }
            nySakFraBase.roller shouldExist { it.fødselsnummer == bp.verdi && it.rolleType == Rolletype.BIDRAGSPLIKTIG }

            val bPsSaker = bidragssakRepository.findByRoller(listOf(bp.verdi))

            bPsSaker shouldHaveSize 2
        }

        @Test
        fun `returnerer eksisterende sak når BP og BM er lagret med tidligere ident`() {
            val bpTidligere = genererPersonident()
            val bpNy = genererPersonident()
            val bmTidligere = genererPersonident()
            val bmNy = genererPersonident()
            val ba = genererPersonident()

            listOf(bpTidligere, bpNy, bmTidligere, bmNy).forEach { stubPerson(it, LocalDate.now().minusYears(30)) }
            stubPerson(ba, LocalDate.now().minusYears(3))

            fun forespørsel(
                bm: Personident,
                bp: Personident,
            ) = OpprettSakRequest(
                kategori = Sakskategori.NASJONAL,
                konvensjon = Konvensjon.NI,
                roller = setOf(RolleDto(bm, Rolletype.BIDRAGSMOTTAKER), RolleDto(bp, Rolletype.BIDRAGSPLIKTIG), RolleDto(ba, Rolletype.BARN)),
            )
            val eksisterendeSak = bidragssakService.opprettSak(forespørsel(bmTidligere, bpTidligere))

            stubPersonidenter(historiske = mapOf(bpNy to bpTidligere, bmNy to bmTidligere))

            val nySak = bidragssakService.opprettSak(forespørsel(bmNy, bpNy))

            nySak.saksnummer shouldBe eksisterendeSak.saksnummer
        }

        @Test
        fun `test på at det opprettes ny sak hvis eksisterende sak er uten BM`() {
            val bp = genererPersonident()
            val ba = genererPersonident()

            stubPerson(bp, LocalDate.now().minusYears(30))
            stubPerson(ba, LocalDate.now().minusYears(3))

            val eksisterendeSak =
                bidragssakService.opprettSak(
                    OpprettSakRequest(
                        kategori = Sakskategori.NASJONAL,
                        konvensjon = Konvensjon.NI,
                        roller =
                        setOf(
                            RolleDto(type = Rolletype.BIDRAGSMOTTAKER),
                            RolleDto(bp, Rolletype.BIDRAGSPLIKTIG),
                            RolleDto(ba, Rolletype.BARN),
                        ),
                    ),
                )

            val bm1 = genererPersonident()
            stubPerson(bm1, LocalDate.now().minusYears(30))

            val nyopprettetSak =
                bidragssakService.opprettSak(
                    OpprettSakRequest(
                        kategori = Sakskategori.NASJONAL,
                        konvensjon = Konvensjon.H73,
                        roller =
                        setOf(
                            RolleDto(type = Rolletype.BIDRAGSMOTTAKER),
                            RolleDto(bp, Rolletype.BIDRAGSPLIKTIG),
                            RolleDto(ba, Rolletype.BARN),
                        ),
                    ),
                )

            // Det er ikke opprettet en ny sak, saksnummer til eksisterende sak returneres.
            nyopprettetSak.saksnummer shouldNotBe eksisterendeSak.saksnummer
            val nySakFraBase = bidragssakRepository.findByIdOrThrow(eksisterendeSak.saksnummer.verdi)
            nySakFraBase.roller shouldExist { it.fødselsnummer == bp.verdi && it.rolleType == Rolletype.BIDRAGSPLIKTIG }

            val bPsSaker = bidragssakRepository.findByRoller(listOf(bp.verdi))

            bPsSaker shouldHaveSize 2
        }
    }

    @Nested
    inner class Fogdhistorikk {
        @BeforeEach
        fun setUp() {
            clearMocks(identConsumer)
            every { identConsumer.hentAlleIdenter(any()) }.answers { listOf(firstArg()) }
            every { identConsumer.hentPersonidenter(any()) }.answers { listOf(PersonidentDto(firstArg(), false, Identgruppe.FOLKEREGISTERIDENT)) }
            every { identConsumer.hentGjeldendeIdent(any()) }.answers { firstArg() }
            every { identConsumer.hentPersonInformasjon(any()) } returns null
        }

        @Test
        fun `skal returnere fogdhistorikk for sak med eierfogd-tilgang`() {
            val bp = genererPersonident()
            val bm = genererPersonident()

            stubPerson(bp, LocalDate.now().minusYears(30))
            stubPerson(bm, LocalDate.now().minusYears(30))

            val opprettetSak =
                bidragssakService.opprettSak(
                    OpprettSakRequest(
                        roller =
                        setOf(
                            RolleDto(bp, Rolletype.BIDRAGSMOTTAKER),
                            RolleDto(bm, Rolletype.BIDRAGSPLIKTIG),
                        ),
                    ),
                )

            val fogdhistorikk = bidragssakService.finnFogdhistorikk(opprettetSak.saksnummer)

            fogdhistorikk shouldHaveSize 1
            fogdhistorikk[0].enhetsnummer shouldBe BidragOrganisasjonTestConfig.EIERFOGD_UTLAND
            fogdhistorikk[0].tilgangFomDato shouldBe LocalDate.now()
            fogdhistorikk[0].tilgangTomDato shouldBe null
            fogdhistorikk[0].arsak shouldBe Fogdårsak.EIER
            fogdhistorikk[0].type shouldBe Tilgangstype.EIER
        }

        @Test
        fun `skal returnere tom liste for sak som ikke finnes`() {
            val fogdhistorikk = bidragssakService.finnFogdhistorikk(Saksnummer("9999999"))

            fogdhistorikk shouldHaveSize 0
        }

        @Test
        fun `skal returnere alle tilganger inkludert midlertidlig tilgang`() {
            val bp = genererPersonident()
            val bm = genererPersonident()

            stubPerson(bp, LocalDate.now().minusYears(30))
            stubPerson(bm, LocalDate.now().minusYears(30))

            val opprettetSak =
                bidragssakService.opprettSak(
                    OpprettSakRequest(
                        roller =
                        setOf(
                            RolleDto(bp, Rolletype.BIDRAGSMOTTAKER),
                            RolleDto(bm, Rolletype.BIDRAGSPLIKTIG),
                        ),
                    ),
                )

            bidragssakService.opprettEllerUtvidMidlertidligTilgangSak(
                OpprettMidlertidligTilgangRequest(
                    saksnummer = opprettetSak.saksnummer.verdi,
                    enhet = "4806",
                    tilgangTilOgMedDato = LocalDate.now().plusMonths(3),
                ),
            )

            val fogdhistorikk = bidragssakService.finnFogdhistorikk(opprettetSak.saksnummer)

            fogdhistorikk shouldHaveSize 2
            fogdhistorikk shouldExist { it.enhetsnummer == BidragOrganisasjonTestConfig.EIERFOGD_UTLAND && it.arsak == Fogdårsak.EIER && it.type == Tilgangstype.EIER }
            fogdhistorikk shouldExist {
                it.enhetsnummer == "4806" &&
                    it.arsak == Fogdårsak.MAKO &&
                    it.type == Tilgangstype.MIDL &&
                    it.tilgangTomDato == LocalDate.now().plusMonths(3)
            }
        }

        @Test
        fun `skal returnere tom liste om saksbehanler ikke har tilgang`() {
            val bp = genererPersonident()
            val bm = genererPersonident()

            stubPerson(bp, LocalDate.now().minusYears(30))
            stubPerson(bm, LocalDate.now().minusYears(30))

            val opprettetSak =
                bidragssakService.opprettSak(
                    OpprettSakRequest(
                        roller =
                        setOf(
                            RolleDto(bp, Rolletype.BIDRAGSMOTTAKER),
                            RolleDto(bm, Rolletype.BIDRAGSPLIKTIG),
                        ),
                    ),
                )
            every { tilgangClientMock.harTilgangSaksnummer(opprettetSak.saksnummer) }
                .returns(false)

            val fogdhistorikk = bidragssakService.finnFogdhistorikk(opprettetSak.saksnummer)

            fogdhistorikk shouldHaveSize 0
        }
    }

    @Nested
    inner class FinnHendelserForSak {
        private val saksnummer = Saksnummer("9999-000001")
        private val begrensetSaksnummer = Saksnummer("9999-000099")

        @BeforeEach
        fun setUp() {
            clearMocks(identConsumer)
            every { identConsumer.hentAlleIdenter(any()) }.answers { listOf(firstArg()) }
            every { identConsumer.hentPersonidenter(any()) }.answers { listOf(PersonidentDto(firstArg(), false, Identgruppe.FOLKEREGISTERIDENT)) }
            every { identConsumer.hentGjeldendeIdent(any()) }.answers { firstArg() }
            every { identConsumer.hentPersonInformasjon(any()) } returns null
        }

        @AfterEach
        fun tearDown() {
            hendelseRepository.deleteAll()
        }

        @Test
        fun `skal returnere mappede hendelser for saksnummer`() {
            hendelseRepository.save(
                Hendelse(saksnummer = saksnummer.verdi, type = HendelseType.VEDTAK, enhet = "1701", søknad = null),
            )
            hendelseRepository.save(
                Hendelse(
                    saksnummer = saksnummer.verdi,
                    type = HendelseType.BRUKERSTØTTE,
                    enhet = "4806",
                    grKombKode = SøknadGruppeKombinasjon.FORSKUDD.kode,
                    søknad = null,
                ),
            )

            val result = bidragssakService.finnHendelserForSak(saksnummer)

            result shouldHaveSize 2
            result shouldExist { it.link == "VEDTAK" && it.enhet.verdi == "1701" }
            result shouldExist {
                it.link == SøknadGruppeKombinasjon.FORSKUDD.kode &&
                    it.søknadsgruppe == SøknadGruppeKombinasjon.FORSKUDD &&
                    it.enhet.verdi == "4806"
            }
            result.forEach {
                it.erLukket shouldBe true
                it.erBisysVedtakOgErOverført shouldBe false
            }
            // VEDT-hendelsen har vedtakslenke og vedtaks-hendelsestype → resultatIBisys = true
            result.first { it.link == "VEDTAK" }.resultatIBisys shouldBe true
            // FORSKUDD-hendelsen har verken BBM-resultat eller vedtakslenke → resultatIBisys = false
            result.first { it.link == SøknadGruppeKombinasjon.FORSKUDD.kode }.resultatIBisys shouldBe false
        }

        @Test
        fun `resultatIBisys skal være true når fraBbm er true, resultat er satt og link ikke er null`() {
            // NB: erVedtak=false når fraBbm=true+resultat!=null, så grKombKode brukes for å gi link != null
            hendelseRepository.save(
                Hendelse(
                    saksnummer = saksnummer.verdi,
                    type = HendelseType.BRUKERSTØTTE,
                    enhet = "1701",
                    resultat = "INNVILGET",
                    fraBbm = true,
                    grKombKode = SøknadGruppeKombinasjon.FORSKUDD.kode,
                    søknad = null,
                ),
            )

            val result = bidragssakService.finnHendelserForSak(saksnummer)

            result.first().resultatIBisys shouldBe true
            result.first().link shouldBe SøknadGruppeKombinasjon.FORSKUDD.kode
            result.first().erBisysVedtakOgErOverført shouldBe false
        }

        @Test
        fun `skal returnere tom liste om saksbehandler ikke har tilgang`() {
            hendelseRepository.save(
                Hendelse(saksnummer = begrensetSaksnummer.verdi, type = HendelseType.BRUKERSTØTTE, enhet = "1701", søknad = null),
            )
            every { tilgangClientMock.harTilgangSaksnummer(begrensetSaksnummer) } returns false

            val result = bidragssakService.finnHendelserForSak(begrensetSaksnummer)

            result shouldHaveSize 0
        }

        @Test
        fun `skal returnere tom liste for sak uten hendelser`() {
            val result = bidragssakService.finnHendelserForSak(saksnummer)

            result shouldHaveSize 0
        }

        @Test
        fun `vedtak fra BBM med resultat skal ikke få link VEDTAK`() {
            hendelseRepository.save(
                Hendelse(
                    saksnummer = saksnummer.verdi,
                    type = HendelseType.VEDTAK,
                    enhet = "1701",
                    resultat = "INNVILGET",
                    fraBbm = true,
                    søknad = null,
                ),
            )

            val result = bidragssakService.finnHendelserForSak(saksnummer)

            result.first().link shouldBe null
            // fraBbm=true og resultat satt, men link=null → resultatIBisys=false
            result.first().resultatIBisys shouldBe false
            result.first().erBisysVedtakOgErOverført shouldBe false
        }

        @Test
        fun `skal mappe alle SøknadGruppeKombinasjon-lenker korrekt`() {
            listOf(
                SøknadGruppeKombinasjon.FORSKUDD to SøknadGruppeKombinasjon.FORSKUDD.kode,
                SøknadGruppeKombinasjon.SÆRBIDRAG to SøknadGruppeKombinasjon.SÆRBIDRAG.kode,
                SøknadGruppeKombinasjon.BIDRAG to SøknadGruppeKombinasjon.BIDRAG.kode,
            ).forEach { (kombinasjon, forventetLink) ->
                hendelseRepository.save(
                    Hendelse(
                        saksnummer = saksnummer.verdi,
                        type = HendelseType.BRUKERSTØTTE,
                        enhet = "1701",
                        grKombKode = kombinasjon.kode,
                        søknad = null,
                    ),
                )

                val result = bidragssakService.finnHendelserForSak(saksnummer)

                result shouldExist { it.link == forventetLink && it.søknadsgruppe == kombinasjon }

                hendelseRepository.deleteAll()
            }
        }

        @Test
        fun `skal sette link null for hendelse som ikke matcher noen kategori`() {
            hendelseRepository.save(
                Hendelse(saksnummer = saksnummer.verdi, type = HendelseType.BRUKERSTØTTE, enhet = "1701", søknad = null),
            )

            val result = bidragssakService.finnHendelserForSak(saksnummer)

            result.first().link shouldBe null
            result.first().søknadsgruppe shouldBe null
            result.first().erLukket shouldBe true
            result.first().resultatIBisys shouldBe false
            result.first().erBisysVedtakOgErOverført shouldBe false
        }

        @Test
        fun `skal kun returnere hendelser for riktig saksnummer`() {
            val annetSaksnummer = "9999-000002"
            hendelseRepository.save(
                Hendelse(saksnummer = saksnummer.verdi, type = HendelseType.BRUKERSTØTTE, enhet = "1701", søknad = null),
            )
            hendelseRepository.save(
                Hendelse(saksnummer = annetSaksnummer, type = HendelseType.BRUKERSTØTTE, enhet = "1701", søknad = null),
            )

            val result = bidragssakService.finnHendelserForSak(saksnummer)

            result shouldHaveSize 1
        }

        @Test
        fun `skal mappe opprettetTidspunkt og resultat korrekt`() {
            val tidspunkt = LocalDateTime.of(2026, 3, 15, 12, 30)
            hendelseRepository.save(
                Hendelse(
                    saksnummer = saksnummer.verdi,
                    type = HendelseType.BRUKERSTØTTE,
                    enhet = "4806",
                    opprettetTidspunkt = tidspunkt,
                    resultat = "AVSLÅTT",
                    søknad = null,
                ),
            )

            val result = bidragssakService.finnHendelserForSak(saksnummer)

            result.first().opprettetTidspunkt shouldBe tidspunkt
            result.first().enhet.verdi shouldBe "4806"
            result.first().type shouldBe HendelseType.BRUKERSTØTTE
            result.first().resultat shouldBe "AVSLÅTT"
        }
    }

    private fun stubPersonidenter(
        gjeldende: Map<Personident, Personident> = emptyMap(),
        historiske: Map<Personident, Personident> = emptyMap(),
    ) {
        val gjeldendeFor = gjeldende.entries.associate { it.key.verdi to it.value.verdi }
        val historiskFor = historiske.entries.associate { it.key.verdi to it.value.verdi }
        every { identConsumer.hentGjeldendeIdent(any()) } answers {
            val ident = firstArg<String>()
            gjeldendeFor[ident] ?: ident
        }
        every { identConsumer.hentAlleIdenter(any()) } answers {
            val ident = firstArg<String>()
            val gjeldendeIdent = gjeldendeFor[ident] ?: ident
            listOfNotNull(gjeldendeIdent, ident.takeIf { it != gjeldendeIdent }, historiskFor[ident]).distinct()
        }
        every { identConsumer.hentPersonidenter(any()) } answers {
            val ident = firstArg<String>()
            val gjeldendeIdent = gjeldendeFor[ident] ?: ident
            listOfNotNull(gjeldendeIdent, ident.takeIf { it != gjeldendeIdent }, historiskFor[ident])
                .distinct()
                .map { PersonidentDto(it, it != gjeldendeIdent, Identgruppe.FOLKEREGISTERIDENT) }
        }
    }

    private fun stubPerson(
        fnr: Personident,
        fødselsdato: LocalDate,
    ) {
        every { identConsumer.hentPersonInformasjon(match { it.verdi == fnr.verdi }) } returns
            PersonDto(ident = fnr, fødselsdato = fødselsdato)
    }

    private fun rolleBarnMedRm(
        fnr: Personident = genererPersonident(),
        rm: String = "80060878901",
    ) = RolleDto(
        type = Rolletype.BARN,
        fødselsnummer = fnr,
        // gammel + ny (du har begge i DTO-en og harRM() støtter begge)
        reellMottager = ReellMottaker(rm),
        reellMottaker = ReellMottakerDto(ident = ReellMottaker(rm), verge = false),
    )

    private fun rolleBarnUtenRm(fnr: Personident = genererPersonident()) = RolleDto(type = Rolletype.BARN, fødselsnummer = fnr)
}
