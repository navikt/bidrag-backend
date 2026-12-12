package no.nav.bidrag.behandling.service

import io.kotest.assertions.assertSoftly
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import no.nav.bidrag.behandling.database.datamodell.Barnetilsyn
import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.database.datamodell.Bostatusperiode
import no.nav.bidrag.behandling.database.datamodell.FaktiskTilsynsutgift
import no.nav.bidrag.behandling.database.datamodell.Husstandsmedlem
import no.nav.bidrag.behandling.database.datamodell.Person
import no.nav.bidrag.behandling.database.datamodell.Rolle
import no.nav.bidrag.behandling.database.datamodell.Samvær
import no.nav.bidrag.behandling.database.datamodell.Samværsperiode
import no.nav.bidrag.behandling.database.datamodell.Tilleggsstønad
import no.nav.bidrag.behandling.database.datamodell.Underholdskostnad
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordeling
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordelingRolle
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordelingSøknadBarn
import no.nav.bidrag.behandling.database.datamodell.json.VarsletHjemmel
import no.nav.bidrag.behandling.dto.v1.behandling.OppdaterBeregnTilDatoRequestDto
import no.nav.bidrag.behandling.dto.v1.behandling.OppdaterOpphørsdatoRequestDto
import no.nav.bidrag.behandling.dto.v1.behandling.OppdaterVarsletHjemmelRequestDto
import no.nav.bidrag.behandling.dto.v1.behandling.OppdatereVirkningstidspunkt
import no.nav.bidrag.behandling.dto.v1.behandling.OppdatereVirkningstidspunktBegrunnelseDto
import no.nav.bidrag.behandling.dto.v2.behandling.OppdatereBegrunnelse
import no.nav.bidrag.behandling.service.forholdsmessigfordeling.kopierRolle
import no.nav.bidrag.behandling.transformers.behandling.tilDto
import no.nav.bidrag.behandling.transformers.grunnlag.tilGrunnlagPerson
import no.nav.bidrag.behandling.transformers.opphørSisteTilDato
import no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak.byggGrunnlagVarsletHjemmel
import no.nav.bidrag.behandling.utils.testdata.opprettGyldigBehandlingForBeregningOgVedtak
import no.nav.bidrag.behandling.utils.testdata.opprettInntekt
import no.nav.bidrag.behandling.utils.testdata.opprettInntektsposter
import no.nav.bidrag.behandling.utils.testdata.testdataBarn1
import no.nav.bidrag.behandling.utils.testdata.testdataBarn2
import no.nav.bidrag.behandling.utils.testdata.testdataHusstandsmedlem1
import no.nav.bidrag.domene.enums.barnetilsyn.Tilsynstype
import no.nav.bidrag.domene.enums.behandling.Behandlingstype
import no.nav.bidrag.domene.enums.behandling.HjemmelEgetTiltak
import no.nav.bidrag.domene.enums.behandling.TypeBehandling
import no.nav.bidrag.domene.enums.beregning.Resultatkode
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.diverse.Kilde
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.inntekt.Inntektsrapportering
import no.nav.bidrag.domene.enums.person.Bostatuskode
import no.nav.bidrag.domene.enums.rolle.Rolletype
import no.nav.bidrag.domene.enums.rolle.SøktAvType
import no.nav.bidrag.domene.enums.vedtak.BeregnTil
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.domene.enums.vedtak.VirkningstidspunktÅrsakstype
import no.nav.bidrag.transport.behandling.felles.grunnlag.NotatGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.VarsletHjemmelGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.http.HttpStatus
import org.springframework.web.client.HttpClientErrorException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.util.Optional

class VirkningstidspunktServiceTest : CommonMockServiceTest() {
    @Test
    fun `skal oppdatere avslag`() {
        Optional.ofNullable<List<String>>(null).flatMap { it.stream().findFirst() }
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val barn1 = behandling.søknadsbarn.first()
        val barn2 =
            Rolle(
                ident = testdataBarn2.ident,
                rolletype = Rolletype.BARN,
                behandling = behandling,
                fødselsdato = testdataBarn2.fødselsdato,
                id = 55,
            )

        behandling.roller.add(barn2)
        barn1.virkningstidspunkt = LocalDate.parse("2025-01-01")
        barn2.virkningstidspunkt = LocalDate.parse("2025-02-01")
        behandling.virkningstidspunkt = LocalDate.parse("2025-03-01")
        barn1.avslag = null
        barn2.avslag = null
        behandling.avslag = null
        every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
        virkningstidspunktService.oppdatereVirkningstidspunkt(behandling.id!!, OppdatereVirkningstidspunkt(rolleId = barn2.id, avslag = Resultatkode.AVSLAG))
        behandling.avslag shouldBe null
        barn1.avslag shouldBe null
        barn2.avslag shouldBe Resultatkode.AVSLAG

        barn1.avslag = null
        barn2.avslag = null
        behandling.avslag = null

        virkningstidspunktService.oppdatereVirkningstidspunkt(behandling.id!!, OppdatereVirkningstidspunkt(rolleId = null, avslag = Resultatkode.AVSLAG))
        behandling.avslag shouldBe Resultatkode.AVSLAG
        barn1.avslag shouldBe Resultatkode.AVSLAG
        barn2.avslag shouldBe Resultatkode.AVSLAG
    }

    @Test
    fun `skal oppdatere avslag når alle barn har avslag`() {
        Optional.ofNullable<List<String>>(null).flatMap { it.stream().findFirst() }
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val barn1 = behandling.søknadsbarn.first()
        val barn2 =
            Rolle(
                ident = testdataBarn2.ident,
                rolletype = Rolletype.BARN,
                behandling = behandling,
                fødselsdato = testdataBarn2.fødselsdato,
                id = 55,
            )

        behandling.roller.add(barn2)
        barn1.virkningstidspunkt = LocalDate.parse("2025-01-01")
        barn2.virkningstidspunkt = LocalDate.parse("2025-02-01")
        behandling.virkningstidspunkt = LocalDate.parse("2025-03-01")
        barn1.avslag = null
        barn2.avslag = null
        behandling.avslag = null
        every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
        virkningstidspunktService.oppdatereVirkningstidspunkt(behandling.id!!, OppdatereVirkningstidspunkt(rolleId = barn2.id, avslag = Resultatkode.AVSLAG))
        behandling.avslag shouldBe null
        barn1.avslag shouldBe null
        barn2.avslag shouldBe Resultatkode.AVSLAG

        virkningstidspunktService.oppdatereVirkningstidspunkt(behandling.id!!, OppdatereVirkningstidspunkt(rolleId = barn1.id, avslag = Resultatkode.AVSLAG))
        behandling.avslag shouldBe Resultatkode.AVSLAG
        barn1.avslag shouldBe Resultatkode.AVSLAG
        barn2.avslag shouldBe Resultatkode.AVSLAG
    }

    @Test
    fun `skal oppdatere virkningstidspunkt hvis barn virkningstidspunkt er null`() {
        Optional.ofNullable<List<String>>(null).flatMap { it.stream().findFirst() }
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val barn1 = behandling.søknadsbarn.first()
        val barn2 =
            Rolle(
                ident = testdataBarn2.ident,
                rolletype = Rolletype.BARN,
                behandling = behandling,
                fødselsdato = testdataBarn2.fødselsdato,
                id = 55,
            )

        behandling.roller.add(barn2)
        barn1.virkningstidspunkt = null
        barn2.virkningstidspunkt = null
        behandling.virkningstidspunkt = LocalDate.parse("2025-01-01")
        every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)

        virkningstidspunktService.oppdatereVirkningstidspunkt(behandling.id!!, OppdatereVirkningstidspunkt(rolleId = null, virkningstidspunkt = LocalDate.parse("2025-10-01")))
        behandling.virkningstidspunkt shouldBe LocalDate.parse("2025-10-01")
        barn1.virkningstidspunkt shouldBe LocalDate.parse("2025-10-01")
        barn2.virkningstidspunkt shouldBe LocalDate.parse("2025-10-01")
    }

    @Test
    fun `skal oppdatere virkningstidspunkt`() {
        Optional.ofNullable<List<String>>(null).flatMap { it.stream().findFirst() }
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val barn1 = behandling.søknadsbarn.first()
        val barn2 =
            Rolle(
                ident = testdataBarn2.ident,
                rolletype = Rolletype.BARN,
                behandling = behandling,
                fødselsdato = testdataBarn2.fødselsdato,
                id = 55,
            )

        behandling.roller.add(barn2)
        barn1.virkningstidspunkt = LocalDate.parse("2025-01-01")
        barn2.virkningstidspunkt = LocalDate.parse("2025-02-01")
        behandling.virkningstidspunkt = LocalDate.parse("2025-01-01")

        every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
        virkningstidspunktService.oppdatereVirkningstidspunkt(behandling.id!!, OppdatereVirkningstidspunkt(rolleId = barn2.id, virkningstidspunkt = LocalDate.parse("2025-02-01")))
        behandling.virkningstidspunkt shouldBe LocalDate.parse("2025-01-01")
        barn1.virkningstidspunkt shouldBe LocalDate.parse("2025-01-01")
        barn2.virkningstidspunkt shouldBe LocalDate.parse("2025-02-01")

        virkningstidspunktService.oppdatereVirkningstidspunkt(behandling.id!!, OppdatereVirkningstidspunkt(rolleId = barn2.id, virkningstidspunkt = LocalDate.parse("2025-05-01")))
        behandling.virkningstidspunkt shouldBe LocalDate.parse("2025-01-01")
        barn1.virkningstidspunkt shouldBe LocalDate.parse("2025-01-01")
        barn2.virkningstidspunkt shouldBe LocalDate.parse("2025-05-01")

        virkningstidspunktService.oppdatereVirkningstidspunkt(behandling.id!!, OppdatereVirkningstidspunkt(rolleId = barn1.id, virkningstidspunkt = LocalDate.parse("2025-03-01")))
        behandling.virkningstidspunkt shouldBe LocalDate.parse("2025-03-01")
        barn1.virkningstidspunkt shouldBe LocalDate.parse("2025-03-01")
        barn2.virkningstidspunkt shouldBe LocalDate.parse("2025-05-01")

        virkningstidspunktService.oppdatereVirkningstidspunkt(behandling.id!!, OppdatereVirkningstidspunkt(rolleId = null, virkningstidspunkt = LocalDate.parse("2025-10-01")))
        behandling.virkningstidspunkt shouldBe LocalDate.parse("2025-10-01")
        barn1.virkningstidspunkt shouldBe LocalDate.parse("2025-10-01")
        barn2.virkningstidspunkt shouldBe LocalDate.parse("2025-10-01")
    }

    @Test
    fun `skal sette yngre barn til fødselsmåned ved felles virkningstidspunkt før fødsel`() {
        val behandling =
            opprettGyldigBehandlingForBeregningOgVedtak(
                generateId = true,
                typeBehandling = TypeBehandling.BIDRAG,
                andreBarn = listOf(testdataBarn2),
            )
        val (barn1, barn2) = behandling.søknadsbarn
        barn1.fødselsdato = LocalDate.parse("2025-05-15")
        barn2.fødselsdato = LocalDate.parse("2025-06-15")
        behandling.virkningstidspunkt = LocalDate.parse("2025-07-01")
        barn1.virkningstidspunkt = LocalDate.parse("2025-07-01")
        barn2.virkningstidspunkt = LocalDate.parse("2025-07-01")
        every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)

        virkningstidspunktService.oppdatereVirkningstidspunkt(
            behandling.id!!,
            OppdatereVirkningstidspunkt(virkningstidspunkt = LocalDate.parse("2025-05-01")),
        )

        barn1.virkningstidspunkt shouldBe LocalDate.parse("2025-05-01")
        barn2.virkningstidspunkt shouldBe LocalDate.parse("2025-06-01")
    }

    @Test
    fun `skal avvise virkningstidspunkt før fødselsmåned for angitt barn`() {
        val behandling =
            opprettGyldigBehandlingForBeregningOgVedtak(
                generateId = true,
                typeBehandling = TypeBehandling.BIDRAG,
                andreBarn = listOf(testdataBarn2),
            )
        val (_, barn2) = behandling.søknadsbarn
        barn2.fødselsdato = LocalDate.parse("2025-06-15")
        barn2.virkningstidspunkt = LocalDate.parse("2025-07-01")
        every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)

        val exception =
            shouldThrow<HttpClientErrorException> {
                virkningstidspunktService.oppdatereVirkningstidspunkt(
                    behandling.id!!,
                    OppdatereVirkningstidspunkt(rolleId = barn2.id, virkningstidspunkt = LocalDate.parse("2025-05-01")),
                )
            }

        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
        exception.statusText shouldContain "Virkningstidspunkt kan ikke være før barnets fødselsmåned"
    }

    @Test
    fun `skal tillate virkningstidspunkt første dag i barnets fødselsmåned når barnet er født den femtende`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val barn = behandling.søknadsbarn.single()
        barn.fødselsdato = LocalDate.parse("2025-05-15")
        behandling.virkningstidspunkt = LocalDate.parse("2025-06-01")
        barn.virkningstidspunkt = LocalDate.parse("2025-06-01")
        every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)

        virkningstidspunktService.oppdatereVirkningstidspunkt(
            behandling.id!!,
            OppdatereVirkningstidspunkt(virkningstidspunkt = LocalDate.parse("2025-05-01")),
        )

        behandling.virkningstidspunkt shouldBe LocalDate.parse("2025-05-01")
        barn.virkningstidspunkt shouldBe LocalDate.parse("2025-05-01")
    }

    @Test
    fun `skal oppdatere virkningstidspunkt og årsak for ett barn`() {
        Optional.ofNullable<List<String>>(null).flatMap { it.stream().findFirst() }
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val barn1 = behandling.søknadsbarn.first()
        val barn2 =
            Rolle(
                ident = testdataBarn2.ident,
                rolletype = Rolletype.BARN,
                behandling = behandling,
                fødselsdato = testdataBarn2.fødselsdato,
                id = 55,
            )

        behandling.roller.add(barn2)
        barn1.virkningstidspunkt = null
        barn1.årsak = null
        every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
        behandling.søktFomDato = LocalDate.parse("2024-02-01")
        behandling.virkningstidspunkt = LocalDate.parse("2024-02-01")
        behandling.søknadsbarn.first().opphørsdato = null
        virkningstidspunktService.oppdatereVirkningstidspunkt(behandling.id!!, OppdatereVirkningstidspunkt(rolleId = 55, virkningstidspunkt = LocalDate.parse("2025-01-01"), årsak = VirkningstidspunktÅrsakstype.ENDRING_3_MÅNEDER_TILBAKE))
        behandling.virkningstidspunkt shouldBe LocalDate.parse("2025-01-01")
        behandling.årsak shouldBe VirkningstidspunktÅrsakstype.ENDRING_3_MÅNEDER_TILBAKE
        barn1.årsak shouldBe null
        barn1.virkningstidspunkt shouldBe null
        barn2.årsak shouldBe VirkningstidspunktÅrsakstype.ENDRING_3_MÅNEDER_TILBAKE
        barn2.virkningstidspunkt shouldBe LocalDate.parse("2025-01-01")
    }

    @Test
    fun `skal oppdatere virkningstidspunkt og årsak for alle barn`() {
        Optional.ofNullable<List<String>>(null).flatMap { it.stream().findFirst() }
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        val barn1 = behandling.søknadsbarn.first()
        val barn2 =
            Rolle(
                ident = testdataBarn2.ident,
                rolletype = Rolletype.BARN,
                behandling = behandling,
                fødselsdato = testdataBarn2.fødselsdato,
                id = 55,
            )

        behandling.roller.add(barn2)
        every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
        behandling.søktFomDato = LocalDate.parse("2024-02-01")
        behandling.virkningstidspunkt = LocalDate.parse("2024-02-01")
        behandling.søknadsbarn.first().opphørsdato = null
        virkningstidspunktService.oppdatereVirkningstidspunkt(behandling.id!!, OppdatereVirkningstidspunkt(rolleId = null, virkningstidspunkt = LocalDate.parse("2025-01-01"), årsak = VirkningstidspunktÅrsakstype.ENDRING_3_MÅNEDER_TILBAKE))
        behandling.virkningstidspunkt shouldBe LocalDate.parse("2025-01-01")
        behandling.årsak shouldBe VirkningstidspunktÅrsakstype.ENDRING_3_MÅNEDER_TILBAKE
        barn1.årsak shouldBe VirkningstidspunktÅrsakstype.ENDRING_3_MÅNEDER_TILBAKE
        barn1.virkningstidspunkt shouldBe LocalDate.parse("2025-01-01")
        barn2.årsak shouldBe VirkningstidspunktÅrsakstype.ENDRING_3_MÅNEDER_TILBAKE
        barn2.virkningstidspunkt shouldBe LocalDate.parse("2025-01-01")
    }

    @Test
    fun `skal oppdatere virkningstidspunkt og oppdatere opphørsdato hvis det blir satt til avslag`() {
        Optional.ofNullable<List<String>>(null).flatMap { it.stream().findFirst() }
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG_18_ÅR)
        every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
        behandling.søktFomDato = LocalDate.parse("2024-02-01")
        behandling.virkningstidspunkt = LocalDate.parse("2024-02-01")
        behandling.søknadsbarn.first().opphørsdato = null
        virkningstidspunktService.oppdaterAvslagÅrsak(behandling, OppdatereVirkningstidspunkt(avslag = Resultatkode.IKKE_DOKUMENTERT_SKOLEGANG))
        behandling.søknadsbarn.first().opphørsdato shouldBe null
        behandling.søknadsbarn.first().avslag shouldBe Resultatkode.IKKE_DOKUMENTERT_SKOLEGANG

        // Skal ikke oppdatere opphørsdato hvis det allerede er satt
        behandling.søknadsbarn.first().opphørsdato = LocalDate.parse("2024-12-01")
        virkningstidspunktService.oppdaterAvslagÅrsak(behandling, OppdatereVirkningstidspunkt(avslag = Resultatkode.BIDRAGSPLIKTIG_ER_DØD))
        behandling.søknadsbarn.first().opphørsdato shouldBe null
        behandling.søknadsbarn.first().avslag shouldBe Resultatkode.BIDRAGSPLIKTIG_ER_DØD
    }

    @Test
    fun `skal ikke oppdatere virkningstidspunkt og oppdatere opphørsdato hvis det blir satt til avslag hvis det er bidrag`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
        every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
        behandling.søktFomDato = LocalDate.parse("2024-02-01")
        behandling.virkningstidspunkt = LocalDate.parse("2024-02-01")
        behandling.søknadsbarn.first().opphørsdato = null
        virkningstidspunktService.oppdaterAvslagÅrsak(behandling, OppdatereVirkningstidspunkt(avslag = Resultatkode.IKKE_DOKUMENTERT_SKOLEGANG))
        behandling.søknadsbarn.first().opphørsdato shouldBe null

        // Skal ikke oppdatere opphørsdato hvis det allerede er satt
        behandling.søknadsbarn.first().opphørsdato = LocalDate.parse("2024-12-01")
        virkningstidspunktService.oppdaterAvslagÅrsak(behandling, OppdatereVirkningstidspunkt(avslag = Resultatkode.BIDRAGSPLIKTIG_ER_DØD))
        behandling.søknadsbarn.first().opphørsdato shouldBe null
    }

    @Nested
    inner class SaksnummerTest {
        private val sak2 = "2222222"
        private val ukjentRolleId = 9999L

        private fun opprettBehandlingMedBarnIToSaker(): Triple<Behandling, Rolle, Rolle> {
            val behandling = opprettGyldigBehandlingForBeregningOgVedtak(generateId = true, typeBehandling = TypeBehandling.BIDRAG)
            val barn1 = behandling.søknadsbarn.first()
            barn1.forholdsmessigFordeling = opprettFFRolle(behandling.saksnummer)
            val barn2 =
                Rolle(
                    ident = testdataBarn2.ident,
                    rolletype = Rolletype.BARN,
                    behandling = behandling,
                    fødselsdato = testdataBarn2.fødselsdato,
                    id = 55,
                    forholdsmessigFordeling = opprettFFRolle(sak2),
                )
            behandling.roller.add(barn2)
            behandling.søktFomDato = LocalDate.parse("2024-02-01")
            barn1.virkningstidspunkt = LocalDate.parse("2025-01-01")
            barn2.virkningstidspunkt = LocalDate.parse("2025-03-01")
            behandling.virkningstidspunkt = LocalDate.parse("2025-01-01")
            behandling.søknadsbarn.forEach {
                it.opphørsdato = null
                it.avslag = null
                it.årsak = VirkningstidspunktÅrsakstype.FRA_SØKNADSTIDSPUNKT
            }
            behandling.avslag = null
            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
            return Triple(behandling, barn1, barn2)
        }

        private fun opprettFFRolle(saksnummer: String) = ForholdsmessigFordelingRolle(
            tilhørerSak = saksnummer,
            behandlerenhet = "4806",
            delAvOpprinneligBehandling = true,
            erRevurdering = false,
            bidragsmottaker = null,
        )

        @Test
        fun `skal oppdatere virkningstidspunkt kun for barn i angitt sak`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()

            virkningstidspunktService.oppdatereVirkningstidspunkt(
                behandling.id!!,
                OppdatereVirkningstidspunkt(saksnummer = sak2, virkningstidspunkt = LocalDate.parse("2025-05-01")),
            )

            barn1.virkningstidspunkt shouldBe LocalDate.parse("2025-01-01")
            barn2.virkningstidspunkt shouldBe LocalDate.parse("2025-05-01")
            behandling.virkningstidspunkt shouldBe LocalDate.parse("2025-01-01")
        }

        @Test
        fun `skal validere virkningstidspunkt bare mot fødselsmåned for barn i angitt rolle`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            barn1.fødselsdato = LocalDate.parse("2025-05-15")
            barn2.fødselsdato = LocalDate.parse("2025-06-15")
            behandling.virkningstidspunkt = LocalDate.parse("2025-06-01")
            barn1.virkningstidspunkt = LocalDate.parse("2025-06-01")
            barn2.virkningstidspunkt = LocalDate.parse("2025-07-01")

            virkningstidspunktService.oppdatereVirkningstidspunkt(
                behandling.id!!,
                OppdatereVirkningstidspunkt(rolleId = barn1.id, virkningstidspunkt = LocalDate.parse("2025-05-01")),
            )

            barn1.virkningstidspunkt shouldBe LocalDate.parse("2025-05-01")
            barn2.virkningstidspunkt shouldBe LocalDate.parse("2025-07-01")
        }

        @Test
        fun `skal sette barnet til egen søknadsdato når den er senere enn felles virkningstidspunkt`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            barn2.fødselsdato = LocalDate.parse("2025-05-15")
            barn2.forholdsmessigFordeling!!.søknader.add(
                ForholdsmessigFordelingSøknadBarn(
                    mottattDato = LocalDate.parse("2025-06-01"),
                    søknadFomDato = LocalDate.parse("2025-06-01"),
                    søktAvType = SøktAvType.BIDRAGSMOTTAKER,
                    behandlingstype = null,
                    behandlingstema = null,
                    saksnummer = sak2,
                ),
            )

            virkningstidspunktService.oppdatereVirkningstidspunkt(
                behandling.id!!,
                OppdatereVirkningstidspunkt(virkningstidspunkt = LocalDate.parse("2024-11-01")),
            )

            barn1.virkningstidspunkt shouldBe LocalDate.parse("2024-11-01")
            barn2.virkningstidspunkt shouldBe LocalDate.parse("2025-06-01")
        }

        @Test
        fun `skal avvise rolleId som ikke er søknadsbarn`() {
            val (behandling) = opprettBehandlingMedBarnIToSaker()

            val exception =
                shouldThrow<HttpClientErrorException> {
                    virkningstidspunktService.oppdatereVirkningstidspunkt(
                        behandling.id!!,
                        OppdatereVirkningstidspunkt(
                            rolleId = behandling.bidragspliktig!!.id,
                            virkningstidspunkt = LocalDate.parse("2025-05-01"),
                        ),
                    )
                }

            exception.statusCode shouldBe HttpStatus.BAD_REQUEST
            exception.statusText shouldContain "Barnet finnes ikke i behandlingen"
        }

        @Test
        fun `skal avvise ukjent saksnummer`() {
            val (behandling) = opprettBehandlingMedBarnIToSaker()

            val exception =
                shouldThrow<HttpClientErrorException> {
                    virkningstidspunktService.oppdatereVirkningstidspunkt(
                        behandling.id!!,
                        OppdatereVirkningstidspunkt(
                            saksnummer = "99999999",
                            virkningstidspunkt = LocalDate.parse("2025-05-01"),
                        ),
                    )
                }

            exception.statusCode shouldBe HttpStatus.BAD_REQUEST
            exception.statusText shouldContain "Oppdateringen gjelder ingen søknadsbarn"
        }

        @Test
        fun `skal avvise ukjent saksnummer ved avslag uten virkningstidspunkt`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()

            val exception =
                shouldThrow<HttpClientErrorException> {
                    virkningstidspunktService.oppdatereVirkningstidspunkt(
                        behandling.id!!,
                        OppdatereVirkningstidspunkt(saksnummer = "99999999", avslag = Resultatkode.BIDRAGSPLIKTIG_ER_DØD),
                    )
                }

            exception.statusCode shouldBe HttpStatus.BAD_REQUEST
            exception.statusText shouldContain "Oppdateringen gjelder ingen søknadsbarn"
            barn1.avslag shouldBe null
            barn2.avslag shouldBe null
        }

        @Test
        fun `skal ikke flytte samvær og inntekter for barn i annen sak som starter på forrige virkningstidspunkt i saken`() {
            val (behandling, barn1, _) = opprettBehandlingMedBarnIToSaker()
            val mars = LocalDate.parse("2025-03-01")
            val samværBarn1 = Samvær(behandling = behandling, id = 1, rolle = barn1)
            samværBarn1.perioder.add(
                Samværsperiode(id = 1, samvær = samværBarn1, fom = mars, tom = null, samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0),
            )
            behandling.samvær = mutableSetOf(samværBarn1)
            val inntektBarn1 =
                opprettInntekt(
                    datoFom = YearMonth.from(mars),
                    type = Inntektsrapportering.BARNETILLEGG,
                    gjelderBarn = barn1.ident,
                    gjelderRolle = behandling.bidragsmottaker!!,
                    behandling = behandling,
                )
            val inntektBM =
                opprettInntekt(
                    datoFom = YearMonth.from(mars),
                    gjelderRolle = behandling.bidragsmottaker!!,
                    behandling = behandling,
                )
            behandling.inntekter = mutableSetOf(inntektBarn1, inntektBM)

            virkningstidspunktService.oppdatereVirkningstidspunkt(
                behandling.id!!,
                OppdatereVirkningstidspunkt(saksnummer = sak2, virkningstidspunkt = LocalDate.parse("2025-05-01")),
            )

            samværBarn1.perioder.single().fom shouldBe mars
            inntektBarn1.datoFom shouldBe mars
            inntektBM.datoFom shouldBe mars
        }

        @Test
        fun `skal kun flytte første samværsperiode som starter på forrige virkningstidspunkt`() {
            val (behandling, barn1, _) = opprettBehandlingMedBarnIToSaker()
            val januar = LocalDate.parse("2025-01-01")
            val mars = LocalDate.parse("2025-03-01")
            val samværBarn1 = Samvær(behandling = behandling, id = 1, rolle = barn1)
            samværBarn1.perioder.add(
                Samværsperiode(id = 1, samvær = samværBarn1, fom = januar, tom = mars.minusDays(1), samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0),
            )
            samværBarn1.perioder.add(
                Samværsperiode(id = 2, samvær = samværBarn1, fom = mars, tom = null, samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1),
            )
            behandling.samvær = mutableSetOf(samværBarn1)

            virkningstidspunktService.oppdaterVirkningstidspunkt(
                barn1.id,
                LocalDate.parse("2024-12-01"),
                behandling,
                forrigeVirkningstidspunkt = mars,
            )

            samværBarn1.perioder.find { it.id == 2L }!!.fom shouldBe mars
        }

        @Test
        fun `skal oppdatere virkningstidspunkt for sak når ny dato er lik eldste virkningstidspunkt i behandlingen`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()

            virkningstidspunktService.oppdatereVirkningstidspunkt(
                behandling.id!!,
                OppdatereVirkningstidspunkt(saksnummer = sak2, virkningstidspunkt = LocalDate.parse("2025-01-01")),
            )

            barn1.virkningstidspunkt shouldBe LocalDate.parse("2025-01-01")
            barn2.virkningstidspunkt shouldBe LocalDate.parse("2025-01-01")
        }

        @Test
        fun `skal oppdatere avslag kun for barn i angitt sak`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()

            virkningstidspunktService.oppdaterAvslagÅrsak(
                behandling,
                OppdatereVirkningstidspunkt(saksnummer = behandling.saksnummer, avslag = Resultatkode.IKKE_OMSORG_FOR_BARNET),
            )

            barn1.avslag shouldBe Resultatkode.IKKE_OMSORG_FOR_BARNET
            barn1.årsak shouldBe null
            barn2.avslag shouldBe null
            barn2.årsak shouldBe VirkningstidspunktÅrsakstype.FRA_SØKNADSTIDSPUNKT
            behandling.avslag shouldBe null
        }

        @Test
        fun `skal fjerne opphørsdato for barn i sak ved avslag når saksnummer er angitt`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            barn1.opphørsdato = LocalDate.parse("2025-12-01")
            barn2.opphørsdato = LocalDate.parse("2025-12-01")

            virkningstidspunktService.oppdaterAvslagÅrsak(
                behandling,
                OppdatereVirkningstidspunkt(saksnummer = behandling.saksnummer, avslag = Resultatkode.IKKE_OMSORG_FOR_BARNET),
            )

            barn1.opphørsdato shouldBe null
            barn2.opphørsdato shouldBe LocalDate.parse("2025-12-01")
        }

        @Test
        fun `skal sette avslag bidragspliktig er død for alle barn selv om saksnummer er angitt`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()

            virkningstidspunktService.oppdaterAvslagÅrsak(
                behandling,
                OppdatereVirkningstidspunkt(saksnummer = behandling.saksnummer, avslag = Resultatkode.BIDRAGSPLIKTIG_ER_DØD),
            )

            barn1.avslag shouldBe Resultatkode.BIDRAGSPLIKTIG_ER_DØD
            barn2.avslag shouldBe Resultatkode.BIDRAGSPLIKTIG_ER_DØD
            behandling.avslag shouldBe Resultatkode.BIDRAGSPLIKTIG_ER_DØD
        }

        @Test
        fun `skal fjerne avslag bidragspliktig er død for alle barn selv om saksnummer er angitt`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            virkningstidspunktService.oppdaterAvslagÅrsak(
                behandling,
                OppdatereVirkningstidspunkt(rolleId = barn1.id, avslag = Resultatkode.BIDRAGSPLIKTIG_ER_DØD),
            )
            barn2.avslag shouldBe Resultatkode.BIDRAGSPLIKTIG_ER_DØD

            virkningstidspunktService.oppdaterAvslagÅrsak(
                behandling,
                OppdatereVirkningstidspunkt(
                    rolleId = barn1.id,
                    saksnummer = behandling.saksnummer,
                    årsak = VirkningstidspunktÅrsakstype.FRA_SØKNADSTIDSPUNKT,
                ),
            )

            barn1.avslag shouldBe null
            barn2.avslag shouldBe null
            behandling.avslag shouldBe null
        }

        @Test
        fun `skal oppdatere beregnTil kun for barn i angitt sak`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()

            virkningstidspunktService.oppdaterBeregnTilDato(
                OppdaterBeregnTilDatoRequestDto(idRolle = null, beregnTil = BeregnTil.INNEVÆRENDE_MÅNED, saksnummer = sak2),
                behandling,
                rekalkulerOpplysningerVedEndring = false,
            )

            barn1.beregnTil shouldBe null
            barn2.beregnTil shouldBe BeregnTil.INNEVÆRENDE_MÅNED
        }

        @Test
        fun `skal lagre varslet hjemmel kun for angitt barn og bygge grunnlag for hjemmelen`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            behandling.søknadstype = Behandlingstype.BEGRENSET_REVURDERING
            val varsletBarnetillegg = VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD, YearMonth.parse("2025-02"))

            virkningstidspunktService.oppdaterVarsletHjemmel(
                behandling.id!!,
                OppdaterVarsletHjemmelRequestDto(idRolle = barn2.id!!, varsletHjemmel = listOf(varsletBarnetillegg)),
            )

            barn1.varsletHjemmelListe shouldHaveSize 0
            barn2.varsletHjemmelListe shouldBe listOf(varsletBarnetillegg)

            val grunnlag = behandling.byggGrunnlagVarsletHjemmel()
            grunnlag shouldHaveSize 1
            assertSoftly(grunnlag.single()) {
                type shouldBe Grunnlagstype.VARSLET_HJEMMEL
                gjelderBarnReferanse shouldBe barn2.tilGrunnlagPerson().referanse
                innholdTilObjekt<VarsletHjemmelGrunnlag>() shouldBe
                    VarsletHjemmelGrunnlag(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD, YearMonth.parse("2025-02"))
            }
        }

        @Test
        fun `skal lagre varslet hjemmel for alle søknadsbarn når barn ikke er angitt`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            behandling.søknadstype = Behandlingstype.BEGRENSET_REVURDERING
            val varsletBarnetillegg = VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD, YearMonth.parse("2025-02"))

            virkningstidspunktService.oppdaterVarsletHjemmel(
                behandling.id!!,
                OppdaterVarsletHjemmelRequestDto(varsletHjemmel = listOf(varsletBarnetillegg)),
            )

            barn1.varsletHjemmelListe shouldBe listOf(varsletBarnetillegg)
            barn2.varsletHjemmelListe shouldBe listOf(varsletBarnetillegg)
        }

        @Test
        fun `skal avvise varslet hjemmel når vedtaket er fattet`() {
            val (behandling, barn1, _) = opprettBehandlingMedBarnIToSaker()
            behandling.søknadstype = Behandlingstype.BEGRENSET_REVURDERING
            behandling.vedtaksid = 1
            val varsletBarnetillegg = VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD, YearMonth.parse("2025-02"))

            shouldThrow<HttpClientErrorException> {
                virkningstidspunktService.oppdaterVarsletHjemmel(
                    behandling.id!!,
                    OppdaterVarsletHjemmelRequestDto(idRolle = barn1.id!!, varsletHjemmel = listOf(varsletBarnetillegg)),
                )
            }

            barn1.varsletHjemmelListe shouldHaveSize 0
        }

        @Test
        fun `skal bruke samme varslet hjemmel for alle barna når samme virkningstidspunkt brukes for alle barna`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            behandling.søknadstype = Behandlingstype.BEGRENSET_REVURDERING
            barn1.varsletHjemmelListe = listOf(VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD, YearMonth.parse("2025-02")))

            virkningstidspunktService.brukSammeVirkningstidspunktForAlleBarn(behandling.id!!)

            barn1.varsletHjemmelListe shouldBe barn2.varsletHjemmelListe
        }

        @Test
        fun `skal ta med varslet hjemmel når barnet kopieres til en annen behandling`() {
            val (behandling, barn1, _) = opprettBehandlingMedBarnIToSaker()
            val varsletHjemmel = listOf(VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_75_ANDRE_LEDD, YearMonth.parse("2025-02")))
            barn1.varsletHjemmelListe = varsletHjemmel

            barn1.kopierRolle(behandling, bmFnr = null).varsletHjemmelListe shouldBe varsletHjemmel
        }

        private fun Behandling.medRevurderingsbarn(
            barnTattOppEtterForskotteringsloven: Rolle,
            revurderingsbarn: Rolle,
            sakRevurderingsbarn: String = saksnummer,
        ) {
            fun søknader(søknadsid: Long, behandlingstype: Behandlingstype) = mutableSetOf(
                ForholdsmessigFordelingSøknadBarn(
                    mottattDato = mottattdato,
                    søknadFomDato = søktFomDato,
                    søktAvType = soknadFra,
                    søknadsid = søknadsid,
                    behandlingstype = behandlingstype,
                    behandlingstema = null,
                    saksnummer = saksnummer,
                ),
            )
            forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
            barnTattOppEtterForskotteringsloven.forholdsmessigFordeling =
                ForholdsmessigFordelingRolle(
                    tilhørerSak = saksnummer,
                    behandlerenhet = behandlerEnhet,
                    delAvOpprinneligBehandling = true,
                    erRevurdering = false,
                    bidragsmottaker = bidragsmottaker?.ident,
                    søknader = søknader(100, Behandlingstype.BEGRENSET_REVURDERING),
                )
            revurderingsbarn.forholdsmessigFordeling =
                ForholdsmessigFordelingRolle(
                    tilhørerSak = sakRevurderingsbarn,
                    behandlerenhet = behandlerEnhet,
                    delAvOpprinneligBehandling = false,
                    erRevurdering = true,
                    bidragsmottaker = bidragsmottaker?.ident,
                    søknader = søknader(200, Behandlingstype.FORHOLDSMESSIG_FORDELING),
                )
        }

        @Test
        fun `skal lagre varsel om forholdsmessig fordeling for et revurderingsbarn`() {
            val (behandling, barn1, revurderingsbarn) = opprettBehandlingMedBarnIToSaker()
            behandling.medRevurderingsbarn(barn1, revurderingsbarn)
            val varsletFordeling = VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_75_ANDRE_LEDD, YearMonth.parse("2025-03"))

            virkningstidspunktService.oppdaterVarsletHjemmel(
                behandling.id!!,
                OppdaterVarsletHjemmelRequestDto(idRolle = revurderingsbarn.id!!, varsletHjemmel = listOf(varsletFordeling)),
            )

            revurderingsbarn.varsletHjemmelListe shouldBe listOf(varsletFordeling)
            barn1.varsletHjemmelListe shouldHaveSize 0
        }

        @Test
        fun `skal avvise varsel om barnetillegg for et revurderingsbarn`() {
            val (behandling, barn1, revurderingsbarn) = opprettBehandlingMedBarnIToSaker()
            behandling.medRevurderingsbarn(barn1, revurderingsbarn)
            val varsletBarnetillegg = VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD, YearMonth.parse("2025-02"))

            shouldThrow<HttpClientErrorException> {
                virkningstidspunktService.oppdaterVarsletHjemmel(
                    behandling.id!!,
                    OppdaterVarsletHjemmelRequestDto(idRolle = revurderingsbarn.id!!, varsletHjemmel = listOf(varsletBarnetillegg)),
                )
            }
        }

        @Test
        fun `skal bare lagre varsel om forholdsmessig fordeling for revurderingsbarn når barn ikke er angitt`() {
            val (behandling, barn1, revurderingsbarn) = opprettBehandlingMedBarnIToSaker()
            behandling.medRevurderingsbarn(barn1, revurderingsbarn)
            val varsletBarnetillegg = VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD, YearMonth.parse("2025-02"))
            val varsletFordeling = VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_75_ANDRE_LEDD, YearMonth.parse("2025-03"))

            virkningstidspunktService.oppdaterVarsletHjemmel(
                behandling.id!!,
                OppdaterVarsletHjemmelRequestDto(varsletHjemmel = listOf(varsletBarnetillegg, varsletFordeling)),
            )

            barn1.varsletHjemmelListe shouldBe listOf(varsletBarnetillegg, varsletFordeling)
            revurderingsbarn.varsletHjemmelListe shouldBe listOf(varsletFordeling)
        }

        @Test
        fun `skal bare lagre varslet hjemmel for barna i saken når saksnummer er angitt`() {
            val (behandling, barn1, revurderingsbarn) = opprettBehandlingMedBarnIToSaker()
            behandling.medRevurderingsbarn(barn1, revurderingsbarn, sakRevurderingsbarn = "9999999")
            val varsletFordeling = VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_75_ANDRE_LEDD, YearMonth.parse("2025-03"))

            virkningstidspunktService.oppdaterVarsletHjemmel(
                behandling.id!!,
                OppdaterVarsletHjemmelRequestDto(saksnummer = revurderingsbarn.saksnummer, varsletHjemmel = listOf(varsletFordeling)),
            )

            revurderingsbarn.saksnummer shouldBe "9999999"
            revurderingsbarn.varsletHjemmelListe shouldBe listOf(varsletFordeling)
            barn1.varsletHjemmelListe shouldHaveSize 0
        }

        @Test
        fun `skal fjerne varslet hjemmel når listen er tom`() {
            val (behandling, barn1, _) = opprettBehandlingMedBarnIToSaker()
            behandling.søknadstype = Behandlingstype.BEGRENSET_REVURDERING
            barn1.varsletHjemmelListe = listOf(VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD, YearMonth.parse("2025-02")))

            virkningstidspunktService.oppdaterVarsletHjemmel(behandling.id!!, OppdaterVarsletHjemmelRequestDto(idRolle = barn1.id!!))

            barn1.varsletHjemmelListe shouldHaveSize 0
        }

        @Test
        fun `skal avvise varslet hjemmel når bidraget ikke er tatt opp etter forskotteringsloven`() {
            val (behandling, barn1, _) = opprettBehandlingMedBarnIToSaker()
            behandling.søknadstype = Behandlingstype.REVURDERING

            val feil = shouldThrow<HttpClientErrorException> {
                virkningstidspunktService.oppdaterVarsletHjemmel(
                    behandling.id!!,
                    OppdaterVarsletHjemmelRequestDto(
                        idRolle = barn1.id!!,
                        varsletHjemmel = listOf(VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD, YearMonth.parse("2025-02"))),
                    ),
                )
            }

            feil.message shouldContain "forskotteringsloven § 3"
            barn1.varsletHjemmelListe shouldHaveSize 0
        }

        @Test
        fun `skal avvise forskotteringsloven som varslet hjemmel og samme hjemmel to ganger`() {
            val (behandling, barn1, _) = opprettBehandlingMedBarnIToSaker()
            behandling.søknadstype = Behandlingstype.BEGRENSET_REVURDERING
            val barnetillegg = VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD, YearMonth.parse("2025-02"))

            shouldThrow<HttpClientErrorException> {
                virkningstidspunktService.oppdaterVarsletHjemmel(
                    behandling.id!!,
                    OppdaterVarsletHjemmelRequestDto(
                        idRolle = barn1.id!!,
                        varsletHjemmel = listOf(VarsletHjemmel(HjemmelEgetTiltak.FORSKOTTERINGSLOVEN_PARAGRAF_3, YearMonth.parse("2025-02"))),
                    ),
                )
            }
            shouldThrow<HttpClientErrorException> {
                virkningstidspunktService.oppdaterVarsletHjemmel(
                    behandling.id!!,
                    OppdaterVarsletHjemmelRequestDto(idRolle = barn1.id!!, varsletHjemmel = listOf(barnetillegg, barnetillegg.copy(gjelderFra = YearMonth.parse("2025-05")))),
                )
            }

            barn1.varsletHjemmelListe shouldHaveSize 0
        }

        @Test
        fun `skal oppdatere opphørsdato kun for barn i angitt sak`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()

            virkningstidspunktService.oppdaterOpphørsdato(
                OppdaterOpphørsdatoRequestDto(idRolle = null, opphørsdato = LocalDate.parse("2025-10-01"), saksnummer = sak2),
                behandling,
                rekalkulerOpplysningerVedEndring = false,
            )

            barn1.opphørsdato shouldBe null
            barn2.opphørsdato shouldBe LocalDate.parse("2025-10-01")
        }

        @Test
        fun `skal fjerne opphørsdato for barn i angitt sak selv om global opphørsdato er null`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            barn1.opphørsdato = LocalDate.parse("2025-10-01")

            virkningstidspunktService.oppdaterOpphørsdato(
                OppdaterOpphørsdatoRequestDto(idRolle = null, opphørsdato = null, saksnummer = behandling.saksnummer),
                behandling,
                rekalkulerOpplysningerVedEndring = false,
            )

            barn1.opphørsdato shouldBe null
            barn2.opphørsdato shouldBe null
        }

        @Test
        fun `skal tilbakestille revurderingsbarn i andre saker når ikke alle søknadsbarn har avslag lenger`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            val revurderingsbarn =
                Rolle(
                    ident = testdataHusstandsmedlem1.ident,
                    rolletype = Rolletype.BARN,
                    behandling = behandling,
                    fødselsdato = testdataHusstandsmedlem1.fødselsdato,
                    id = 57,
                    virkningstidspunkt = LocalDate.parse("2025-03-01"),
                    forholdsmessigFordeling = opprettFFRolle(sak2).copy(delAvOpprinneligBehandling = false, erRevurdering = true),
                )
            behandling.roller.add(revurderingsbarn)

            virkningstidspunktService.oppdaterAvslagÅrsak(behandling, OppdatereVirkningstidspunkt(avslag = Resultatkode.IKKE_OMSORG_FOR_BARNET))
            revurderingsbarn.avslag shouldBe Resultatkode.AVSLAG

            virkningstidspunktService.oppdaterAvslagÅrsak(
                behandling,
                OppdatereVirkningstidspunkt(saksnummer = behandling.saksnummer, årsak = VirkningstidspunktÅrsakstype.FRA_SØKNADSTIDSPUNKT),
            )

            barn1.årsak shouldBe VirkningstidspunktÅrsakstype.FRA_SØKNADSTIDSPUNKT
            barn2.avslag shouldBe Resultatkode.IKKE_OMSORG_FOR_BARNET
            revurderingsbarn.avslag shouldBe null
            revurderingsbarn.årsak shouldBe VirkningstidspunktÅrsakstype.REVURDERING_MÅNEDEN_ETTER
        }

        @Test
        fun `skal oppdatere årsak for sak selv om barnet er endret per rolle etter forrige endring for saken`() {
            val (behandling, barn1, _) = opprettBehandlingMedBarnIToSaker()
            val sak1 = behandling.saksnummer
            val årsak = VirkningstidspunktÅrsakstype.FRA_KRAVFREMSETTELSE

            virkningstidspunktService.oppdaterAvslagÅrsak(behandling, OppdatereVirkningstidspunkt(saksnummer = sak1, årsak = årsak))
            virkningstidspunktService.oppdaterAvslagÅrsak(
                behandling,
                OppdatereVirkningstidspunkt(rolleId = barn1.id, avslag = Resultatkode.IKKE_OMSORG_FOR_BARNET),
            )
            barn1.avslag shouldBe Resultatkode.IKKE_OMSORG_FOR_BARNET

            virkningstidspunktService.oppdaterAvslagÅrsak(behandling, OppdatereVirkningstidspunkt(saksnummer = sak1, årsak = årsak))

            barn1.årsak shouldBe årsak
            barn1.avslag shouldBe null
        }

        @Test
        fun `skal ikke lagre årsak eller avslag på bidragsmottaker når saksnummer er angitt`() {
            val (behandling, barn1, _) = opprettBehandlingMedBarnIToSaker()
            val bidragsmottaker = behandling.bidragsmottakerForSak(behandling.saksnummer)

            virkningstidspunktService.oppdaterAvslagÅrsak(
                behandling,
                OppdatereVirkningstidspunkt(saksnummer = behandling.saksnummer, avslag = Resultatkode.IKKE_OMSORG_FOR_BARNET),
            )

            barn1.avslag shouldBe Resultatkode.IKKE_OMSORG_FOR_BARNET
            bidragsmottaker.årsak shouldBe null
            bidragsmottaker.avslag shouldBe null
        }

        @Test
        fun `skal oppdatere alle barn i sak når barna har ulik årsak og avslag`() {
            val (behandling, barn1, _) = opprettBehandlingMedBarnIToSaker()
            val barn3 =
                Rolle(
                    ident = testdataHusstandsmedlem1.ident,
                    rolletype = Rolletype.BARN,
                    behandling = behandling,
                    fødselsdato = testdataHusstandsmedlem1.fødselsdato,
                    id = 58,
                    virkningstidspunkt = LocalDate.parse("2025-01-01"),
                    årsak = VirkningstidspunktÅrsakstype.FRA_SØKNADSTIDSPUNKT,
                    forholdsmessigFordeling = opprettFFRolle(behandling.saksnummer),
                )
            behandling.roller.add(barn3)
            barn1.årsak = null
            barn1.avslag = Resultatkode.IKKE_OMSORG_FOR_BARNET

            virkningstidspunktService.oppdaterAvslagÅrsak(
                behandling,
                OppdatereVirkningstidspunkt(saksnummer = behandling.saksnummer, årsak = VirkningstidspunktÅrsakstype.FRA_SØKNADSTIDSPUNKT),
            )

            barn1.årsak shouldBe VirkningstidspunktÅrsakstype.FRA_SØKNADSTIDSPUNKT
            barn1.avslag shouldBe null
            barn3.årsak shouldBe VirkningstidspunktÅrsakstype.FRA_SØKNADSTIDSPUNKT
            barn3.avslag shouldBe null
        }

        @Test
        fun `skal validere opphørsdato mot virkningstidspunkt for barn i angitt sak`() {
            val (behandling, _, _) = opprettBehandlingMedBarnIToSaker()

            val exception =
                shouldThrow<HttpClientErrorException> {
                    virkningstidspunktService.oppdaterOpphørsdato(
                        behandling.id!!,
                        OppdaterOpphørsdatoRequestDto(idRolle = null, opphørsdato = LocalDate.parse("2025-02-01"), saksnummer = sak2),
                    )
                }
            exception.message shouldContain "Opphørsdato kan ikke settes til før virkningstidspunkt"
        }

        @Test
        fun `skal ikke avvise virkningstidspunkt før fødselsmåned for barn i annen sak`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            barn1.fødselsdato = LocalDate.parse("2025-06-15")
            barn2.fødselsdato = LocalDate.parse("2025-05-15")
            behandling.virkningstidspunkt = LocalDate.parse("2025-06-01")
            barn1.virkningstidspunkt = LocalDate.parse("2025-07-01")
            barn2.virkningstidspunkt = LocalDate.parse("2025-06-01")

            virkningstidspunktService.oppdatereVirkningstidspunkt(
                behandling.id!!,
                OppdatereVirkningstidspunkt(saksnummer = sak2, virkningstidspunkt = LocalDate.parse("2025-05-01")),
            )

            barn1.virkningstidspunkt shouldBe LocalDate.parse("2025-07-01")
            barn2.virkningstidspunkt shouldBe LocalDate.parse("2025-05-01")
        }

        @Test
        fun `skal ikke validere 18 år for barn i andre saker ved oppdatering av opphørsdato for sak`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            barn1.stønadstype = Stønadstype.BIDRAG
            barn1.fødselsdato = LocalDate.parse("2007-01-15")

            virkningstidspunktService.oppdaterOpphørsdato(
                behandling.id!!,
                OppdaterOpphørsdatoRequestDto(idRolle = null, opphørsdato = LocalDate.parse("2025-10-01"), saksnummer = sak2),
            )

            barn1.opphørsdato shouldBe null
            barn2.opphørsdato shouldBe LocalDate.parse("2025-10-01")
        }

        private fun leggTilBidragsmottakerForSak2(behandling: Behandling): Rolle {
            val bm2 =
                Rolle(
                    ident = "12345678910",
                    rolletype = Rolletype.BIDRAGSMOTTAKER,
                    behandling = behandling,
                    fødselsdato = LocalDate.parse("1985-01-01"),
                    id = 66,
                    forholdsmessigFordeling = opprettFFRolle(sak2),
                )
            behandling.roller.add(bm2)
            return bm2
        }

        private fun virkningstidspunktNotat(
            behandling: Behandling,
            rolle: Rolle,
        ) = NotatService.henteNotatinnholdRolleId(behandling, NotatGrunnlag.NotatType.VIRKNINGSTIDSPUNKT, rolle.id!!)

        @Test
        fun `skal feile når rolleId ikke finnes i oppdatering av virkningstidspunkt`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()

            val virkningstidspunktFør = listOf(barn1.virkningstidspunkt, barn2.virkningstidspunkt)
            shouldThrow<HttpClientErrorException> {
                virkningstidspunktService.oppdatereVirkningstidspunkt(
                    behandling.id!!,
                    OppdatereVirkningstidspunkt(rolleId = ukjentRolleId, virkningstidspunkt = LocalDate.parse("2025-05-01")),
                )
            }

            listOf(barn1.virkningstidspunkt, barn2.virkningstidspunkt) shouldBe virkningstidspunktFør
        }

        @Test
        fun `skal feile når rolleId ikke finnes ved avslag i oppdatering av virkningstidspunkt`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()

            shouldThrow<HttpClientErrorException> {
                virkningstidspunktService.oppdatereVirkningstidspunkt(
                    behandling.id!!,
                    OppdatereVirkningstidspunkt(rolleId = ukjentRolleId, avslag = Resultatkode.IKKE_OMSORG_FOR_BARNET),
                )
            }

            barn1.avslag shouldBe null
            barn2.avslag shouldBe null
        }

        @Test
        fun `skal lagre vurdering av skolegang på 18-årsbarn i angitt sak når behandlingen gjelder bidrag`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            barn2.stønadstype = Stønadstype.BIDRAG18AAR

            virkningstidspunktService.oppdatereVirkningstidspunkt(
                behandling.id!!,
                OppdatereVirkningstidspunkt(saksnummer = sak2, oppdaterBegrunnelseVurderingAvSkolegang = OppdatereBegrunnelse("Sak 2")),
            )

            NotatService.henteNotatinnholdRolleId(behandling, NotatGrunnlag.NotatType.VIRKNINGSTIDSPUNKT_VURDERING_AV_SKOLEGANG, barn1.id!!) shouldBe ""
            NotatService.henteNotatinnholdRolleId(behandling, NotatGrunnlag.NotatType.VIRKNINGSTIDSPUNKT_VURDERING_AV_SKOLEGANG, barn2.id!!) shouldBe "Sak 2"
        }

        @Test
        fun `skal lagre begrunnelse for sak på bidragsmottaker i saken`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            val bm1 = behandling.bidragsmottaker!!
            val bm2 = leggTilBidragsmottakerForSak2(behandling)

            virkningstidspunktService.oppdatereVirkningstidspunktBegrunnelse(
                behandling.id!!,
                OppdatereVirkningstidspunktBegrunnelseDto(saksnummer = behandling.saksnummer, oppdatereBegrunnelse = OppdatereBegrunnelse("Sak 1")),
            )
            virkningstidspunktService.oppdatereVirkningstidspunktBegrunnelse(
                behandling.id!!,
                OppdatereVirkningstidspunktBegrunnelseDto(saksnummer = sak2, oppdatereBegrunnelse = OppdatereBegrunnelse("Sak 2")),
            )

            virkningstidspunktNotat(behandling, bm1) shouldBe "Sak 1"
            virkningstidspunktNotat(behandling, barn1) shouldBe "Sak 1"
            virkningstidspunktNotat(behandling, bm2) shouldBe "Sak 2"
            virkningstidspunktNotat(behandling, barn2) shouldBe "Sak 2"
        }

        @Test
        fun `skal kun nullstille begrunnelse for bidragsmottaker i barnets sak ved begrunnelse for barn`() {
            val (behandling, _, barn2) = opprettBehandlingMedBarnIToSaker()
            val bm1 = behandling.bidragsmottaker!!
            val bm2 = leggTilBidragsmottakerForSak2(behandling)
            listOf(behandling.saksnummer to "Sak 1", sak2 to "Sak 2").forEach { (sak, tekst) ->
                virkningstidspunktService.oppdatereVirkningstidspunktBegrunnelse(
                    behandling.id!!,
                    OppdatereVirkningstidspunktBegrunnelseDto(saksnummer = sak, oppdatereBegrunnelse = OppdatereBegrunnelse(tekst)),
                )
            }

            virkningstidspunktService.oppdatereVirkningstidspunktBegrunnelse(
                behandling.id!!,
                OppdatereVirkningstidspunktBegrunnelseDto(rolleId = barn2.id, oppdatereBegrunnelse = OppdatereBegrunnelse("Barn 2")),
            )

            virkningstidspunktNotat(behandling, barn2) shouldBe "Barn 2"
            virkningstidspunktNotat(behandling, bm2) shouldBe ""
            virkningstidspunktNotat(behandling, bm1) shouldBe "Sak 1"
        }

        @Test
        fun `skal feile når rolleId ikke finnes i begrunnelse for virkningstidspunkt`() {
            val (behandling, _, _) = opprettBehandlingMedBarnIToSaker()

            shouldThrow<HttpClientErrorException> {
                virkningstidspunktService.oppdatereVirkningstidspunktBegrunnelse(
                    behandling.id!!,
                    OppdatereVirkningstidspunktBegrunnelseDto(rolleId = ukjentRolleId, oppdatereBegrunnelse = OppdatereBegrunnelse("Sak 2")),
                )
            }
        }

        @Test
        fun `skal bruke samme virkningstidspunkt kun for barn i angitt sak`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            val barn3 =
                Rolle(
                    ident = testdataHusstandsmedlem1.ident,
                    rolletype = Rolletype.BARN,
                    behandling = behandling,
                    fødselsdato = testdataHusstandsmedlem1.fødselsdato,
                    id = 56,
                    virkningstidspunkt = LocalDate.parse("2025-06-01"),
                    årsak = VirkningstidspunktÅrsakstype.FRA_SØKNADSTIDSPUNKT,
                    forholdsmessigFordeling = opprettFFRolle(sak2),
                )
            behandling.roller.add(barn3)

            virkningstidspunktService.brukSammeVirkningstidspunktForAlleBarn(behandling.id!!, sak2)

            barn1.virkningstidspunkt shouldBe LocalDate.parse("2025-01-01")
            barn2.virkningstidspunkt shouldBe LocalDate.parse("2025-03-01")
            barn3.virkningstidspunkt shouldBe LocalDate.parse("2025-03-01")
        }

        @Test
        fun `skal ikke sette virkningstidspunkt før barnets fødselsmåned ved sammenslåing`() {
            val (behandling, _, barn2) = opprettBehandlingMedBarnIToSaker()
            val barn3 = leggTilBarn3ISak2(behandling)
            barn3.fødselsdato = LocalDate.parse("2025-05-15")

            virkningstidspunktService.brukSammeVirkningstidspunktForAlleBarn(behandling.id!!, sak2)

            barn2.virkningstidspunkt shouldBe LocalDate.parse("2025-03-01")
            barn3.virkningstidspunkt shouldBe LocalDate.parse("2025-05-01")
        }

        private fun leggTilBarn3ISak2(behandling: Behandling) = Rolle(
            ident = testdataHusstandsmedlem1.ident,
            rolletype = Rolletype.BARN,
            behandling = behandling,
            fødselsdato = testdataHusstandsmedlem1.fødselsdato,
            id = 56,
            virkningstidspunkt = LocalDate.parse("2025-06-01"),
            forholdsmessigFordeling = opprettFFRolle(sak2),
        ).also { behandling.roller.add(it) }

        @Test
        fun `skal slå sammen opphørsdato, årsak og beregnTil kun for barn i angitt sak`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            val barn3 = leggTilBarn3ISak2(behandling)
            barn3.avslag = Resultatkode.IKKE_OMSORG_FOR_BARNET
            barn2.opphørsdato = LocalDate.parse("2025-12-01")
            barn3.opphørsdato = LocalDate.parse("2026-02-01")
            barn2.beregnTil = BeregnTil.INNEVÆRENDE_MÅNED

            virkningstidspunktService.brukSammeVirkningstidspunktForAlleBarn(behandling.id!!, sak2)

            assertSoftly {
                // Opphørsdato i saken skal brukes, ikke global opphørsdato (som er null fordi barn1 ikke har opphør)
                barn2.opphørsdato shouldBe LocalDate.parse("2026-02-01")
                barn3.opphørsdato shouldBe LocalDate.parse("2026-02-01")
                barn3.årsak shouldBe VirkningstidspunktÅrsakstype.FRA_SØKNADSTIDSPUNKT
                barn3.avslag shouldBe null
                barn3.beregnTil shouldBe BeregnTil.INNEVÆRENDE_MÅNED
                barn1.opphørsdato shouldBe null
                barn1.beregnTil shouldBe null
                barn1.årsak shouldBe VirkningstidspunktÅrsakstype.FRA_SØKNADSTIDSPUNKT
            }
        }

        @Test
        fun `skal bruke virkningstidspunkt og årsak fra behandling ved sammenslåing når barnet mangler verdier`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            val barn3 = leggTilBarn3ISak2(behandling)
            barn3.avslag = Resultatkode.IKKE_OMSORG_FOR_BARNET
            barn2.virkningstidspunkt = null
            barn2.årsak = null
            behandling.årsak = VirkningstidspunktÅrsakstype.FRA_KRAVFREMSETTELSE

            virkningstidspunktService.brukSammeVirkningstidspunktForAlleBarn(behandling.id!!, sak2)

            assertSoftly {
                barn2.virkningstidspunkt shouldBe LocalDate.parse("2025-01-01")
                barn3.virkningstidspunkt shouldBe LocalDate.parse("2025-01-01")
                barn2.årsak shouldBe VirkningstidspunktÅrsakstype.FRA_KRAVFREMSETTELSE
                barn3.årsak shouldBe VirkningstidspunktÅrsakstype.FRA_KRAVFREMSETTELSE
                barn3.avslag shouldBe null
                barn1.årsak shouldBe VirkningstidspunktÅrsakstype.FRA_SØKNADSTIDSPUNKT
            }
        }

        @Test
        fun `skal ikke endre årsak for sak når barnet mangler verdi og behandling har samme årsak`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            barn2.årsak = null
            behandling.årsak = VirkningstidspunktÅrsakstype.FRA_KRAVFREMSETTELSE

            virkningstidspunktService.oppdaterAvslagÅrsak(
                behandling,
                OppdatereVirkningstidspunkt(saksnummer = sak2, årsak = VirkningstidspunktÅrsakstype.FRA_KRAVFREMSETTELSE),
            )

            barn2.årsak shouldBe null
            barn1.årsak shouldBe VirkningstidspunktÅrsakstype.FRA_SØKNADSTIDSPUNKT
        }

        @Test
        fun `skal slette opphørsdato kun for barn i angitt sak`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            barn1.opphørsdato = LocalDate.parse("2025-10-01")
            barn2.opphørsdato = LocalDate.parse("2025-12-01")

            virkningstidspunktService.oppdaterOpphørsdato(
                OppdaterOpphørsdatoRequestDto(null, null, saksnummer = sak2),
                behandling,
            )

            barn1.opphørsdato shouldBe LocalDate.parse("2025-10-01")
            barn2.opphørsdato shouldBe null
        }

        @Test
        fun `skal nullstille beregnTil for barn i angitt sak`() {
            val (behandling, barn1, barn2) = opprettBehandlingMedBarnIToSaker()
            barn1.beregnTil = BeregnTil.INNEVÆRENDE_MÅNED
            barn2.beregnTil = BeregnTil.INNEVÆRENDE_MÅNED

            virkningstidspunktService.oppdaterBeregnTilDato(
                OppdaterBeregnTilDatoRequestDto(null, null, saksnummer = sak2),
                behandling,
            )

            barn1.beregnTil shouldBe BeregnTil.INNEVÆRENDE_MÅNED
            barn2.beregnTil shouldBe null
        }

        @Test
        fun `skal ikke falle tilbake til hoved-BM når sak ikke har egen bidragsmottaker`() {
            val (behandling) = opprettBehandlingMedBarnIToSaker()

            behandling.finnBidragsmottakerForSak(sak2) shouldBe null
            behandling.bidragsmottakerForSak(sak2) shouldBe behandling.bidragsmottaker
            behandling.finnBidragsmottakerForSak(behandling.saksnummer) shouldBe behandling.bidragsmottaker
        }
    }

    @Nested
    inner class BoforholdTest {
        @Test
        fun `skal oppdatere opphør`() {
            val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.BIDRAG, generateId = true)
            val søknadsbarn2 =
                Rolle(
                    ident = testdataBarn2.ident,
                    rolletype = Rolletype.BARN,
                    behandling = behandling,
                    fødselsdato = testdataBarn2.fødselsdato,
                    id = 5,
                )
            behandling.roller.add(søknadsbarn2)
            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
            val søknadsbarn = behandling.søknadsbarn.first()
            behandling.virkningstidspunkt = LocalDate.parse("2023-01-01")
            behandling.søknadsbarn.first().opphørsdato = null
            virkningstidspunktService.oppdaterOpphørsdato(1, OppdaterOpphørsdatoRequestDto(søknadsbarn.id!!, opphørsdato = LocalDate.parse("2024-01-01")))
            assertSoftly {
                søknadsbarn.opphørsdato shouldBe LocalDate.parse("2024-01-01")
                søknadsbarn.opphørTilDato shouldBe LocalDate.parse("2023-12-31")
                søknadsbarn.opphørSistePeriode shouldBe true

                søknadsbarn2.opphørsdato shouldBe null
                søknadsbarn2.opphørTilDato shouldBe null
                søknadsbarn2.opphørSistePeriode shouldBe false

                behandling.globalOpphørsdato shouldBe null
                behandling.opphørTilDato shouldBe null
                behandling.opphørSistePeriode shouldBe false
            }
        }

        @Test
        fun `skal oppdatere opphør for to barn`() {
            val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.BIDRAG, generateId = true)
            val søknadsbarn2 =
                Rolle(
                    ident = testdataBarn2.ident,
                    rolletype = Rolletype.BARN,
                    behandling = behandling,
                    fødselsdato = testdataBarn2.fødselsdato,
                    id = 5,
                )
            behandling.roller.add(søknadsbarn2)
            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
            val søknadsbarn = behandling.søknadsbarn.first()
            behandling.virkningstidspunkt = LocalDate.parse("2023-01-01")
            behandling.søknadsbarn.first().opphørsdato = null
            virkningstidspunktService.oppdaterOpphørsdato(1, OppdaterOpphørsdatoRequestDto(søknadsbarn.id!!, opphørsdato = LocalDate.parse("2024-01-01")))
            virkningstidspunktService.oppdaterOpphørsdato(1, OppdaterOpphørsdatoRequestDto(søknadsbarn2.id!!, opphørsdato = LocalDate.parse("2025-01-01")))

            assertSoftly {
                søknadsbarn.opphørsdato shouldBe LocalDate.parse("2024-01-01")
                søknadsbarn.opphørTilDato shouldBe LocalDate.parse("2023-12-31")
                søknadsbarn.opphørSistePeriode shouldBe true

                søknadsbarn2.opphørsdato shouldBe LocalDate.parse("2025-01-01")
                søknadsbarn2.opphørTilDato shouldBe LocalDate.parse("2024-12-31")
                søknadsbarn2.opphørSistePeriode shouldBe true

                behandling.globalOpphørsdato shouldBe LocalDate.parse("2025-01-01")
                behandling.opphørTilDato shouldBe LocalDate.parse("2024-12-31")
                behandling.opphørSistePeriode shouldBe true
            }
        }

        @Test
        fun `skal oppdatere opphørsdato boforhold bakover i tid`() {
            val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.BIDRAG, generateId = true)
            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
            behandling.virkningstidspunkt = LocalDate.parse("2023-01-01")
            val opphørsdato = LocalDate.parse("2024-07-01")

            val husstandsmedlem =
                Husstandsmedlem(
                    behandling = behandling,
                    kilde = Kilde.OFFENTLIG,
                    ident = testdataBarn1.ident,
                    navn = testdataBarn1.navn,
                    fødselsdato = testdataBarn1.fødselsdato,
                    id = 1,
                    rolle = testdataBarn1.tilRolle(behandling),
                )
            husstandsmedlem.perioder =
                mutableSetOf(
                    Bostatusperiode(
                        husstandsmedlem = husstandsmedlem,
                        datoFom = behandling.virkningstidspunkt,
                        datoTom = LocalDate.parse("2024-10-31"),
                        bostatus = Bostatuskode.MED_FORELDER,
                        kilde = Kilde.OFFENTLIG,
                        id = 1,
                    ),
                    Bostatusperiode(
                        husstandsmedlem = husstandsmedlem,
                        datoFom = LocalDate.parse("2024-11-01"),
                        datoTom = null,
                        bostatus = Bostatuskode.IKKE_MED_FORELDER,
                        kilde = Kilde.OFFENTLIG,
                        id = 2,
                    ),
                )
            behandling.husstandsmedlem = mutableSetOf(husstandsmedlem)
            virkningstidspunktService.oppdaterOpphørsdato(1, OppdaterOpphørsdatoRequestDto(behandling.søknadsbarn.first().id!!, opphørsdato = opphørsdato))

            assertSoftly(
                behandling.husstandsmedlem.first(),
            ) {
                perioder shouldHaveSize 1
                perioder.first().datoTom shouldBe null
//                perioder.first().datoTom shouldBe opphørsdato.opphørSisteTilDato()
            }
        }

        @Test
        fun `skal oppdatere opphørsdato boforhold inneværende måned`() {
            val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.BIDRAG, generateId = true)
            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
            behandling.virkningstidspunkt = LocalDate.parse("2023-01-01")
            val opphørsdato = LocalDate.now().withDayOfMonth(1)

            val husstandsmedlem =
                Husstandsmedlem(
                    behandling = behandling,
                    kilde = Kilde.OFFENTLIG,
                    ident = testdataBarn1.ident,
                    navn = testdataBarn1.navn,
                    fødselsdato = LocalDate.parse("2025-01-01").minusYears(18),
                    id = 1,
                    rolle = testdataBarn1.tilRolle(behandling),
                )
            husstandsmedlem.perioder =
                mutableSetOf(
                    Bostatusperiode(
                        husstandsmedlem = husstandsmedlem,
                        datoFom = behandling.virkningstidspunkt,
                        datoTom = LocalDate.parse("2024-10-31"),
                        bostatus = Bostatuskode.MED_FORELDER,
                        kilde = Kilde.OFFENTLIG,
                        id = 1,
                    ),
                    Bostatusperiode(
                        husstandsmedlem = husstandsmedlem,
                        datoFom = LocalDate.parse("2024-11-01"),
                        datoTom = null,
                        bostatus = Bostatuskode.IKKE_MED_FORELDER,
                        kilde = Kilde.OFFENTLIG,
                        id = 2,
                    ),
                )
            behandling.husstandsmedlem = mutableSetOf(husstandsmedlem)
            virkningstidspunktService.oppdaterOpphørsdato(1, OppdaterOpphørsdatoRequestDto(behandling.søknadsbarn.first().id!!, opphørsdato = opphørsdato))

            assertSoftly(
                behandling.husstandsmedlem.first(),
            ) {
                perioder shouldHaveSize 2
                perioder.first().datoTom shouldBe LocalDate.parse("2024-10-31")
//                perioder.last().datoTom shouldBe opphørsdato.opphørSisteTilDato()
                perioder.last().datoTom shouldBe null
            }
        }

        @Test
        fun `skal oppdatere opphørsdato boforhold framover i tid`() {
            val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.BIDRAG, generateId = true)
            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
            behandling.virkningstidspunkt = LocalDate.parse("2023-01-01")
            val opphørsdato = LocalDate.now().plusMonths(3).withDayOfMonth(1)

            val husstandsmedlem =
                Husstandsmedlem(
                    behandling = behandling,
                    kilde = Kilde.OFFENTLIG,
                    ident = testdataBarn1.ident,
                    navn = testdataBarn1.navn,
                    fødselsdato = LocalDate.parse("2025-01-01").minusYears(18),
                    id = 1,
                    rolle = testdataBarn1.tilRolle(behandling),
                )
            husstandsmedlem.perioder =
                mutableSetOf(
                    Bostatusperiode(
                        husstandsmedlem = husstandsmedlem,
                        datoFom = behandling.virkningstidspunkt,
                        datoTom = LocalDate.parse("2024-10-31"),
                        bostatus = Bostatuskode.MED_FORELDER,
                        kilde = Kilde.OFFENTLIG,
                        id = 1,
                    ),
                    Bostatusperiode(
                        husstandsmedlem = husstandsmedlem,
                        datoFom = LocalDate.parse("2024-11-01"),
                        datoTom = null,
                        bostatus = Bostatuskode.IKKE_MED_FORELDER,
                        kilde = Kilde.OFFENTLIG,
                        id = 2,
                    ),
                )
            behandling.husstandsmedlem = mutableSetOf(husstandsmedlem)
            virkningstidspunktService.oppdaterOpphørsdato(1, OppdaterOpphørsdatoRequestDto(behandling.søknadsbarn.first().id!!, opphørsdato = opphørsdato))

            assertSoftly(
                behandling.husstandsmedlem.first(),
            ) {
                perioder shouldHaveSize 2
                perioder.first().datoTom shouldBe LocalDate.parse("2024-10-31")
                perioder.last().datoTom shouldBe null
            }
        }
    }

    @Nested
    inner class InntektTest {
        @Test
        fun `skal oppdatere opphørsdato inntekt bakover i tid`() {
            val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.BIDRAG, generateId = true)
            val søknadsbarn2 =
                Rolle(
                    ident = testdataBarn2.ident,
                    rolletype = Rolletype.BARN,
                    behandling = behandling,
                    fødselsdato = testdataBarn2.fødselsdato,
                    id = 5,
                    opphørsdato = LocalDate.parse("2024-01-01"),
                )
            val søknadsbarn = behandling.søknadsbarn.first()
            behandling.roller.add(søknadsbarn2)
            behandling.virkningstidspunkt = LocalDate.parse("2023-01-01")
            val opphørsdato = LocalDate.parse("2024-07-01")

            val inntektBM =

                opprettInntekt(
                    datoFom = YearMonth.from(behandling.virkningstidspunkt),
                    datoTom = null,
                    opprinneligFom = YearMonth.parse("2023-02"),
                    opprinneligTom = YearMonth.parse("2024-01"),
                    gjelderRolle = behandling.bidragsmottaker!!,
                    taMed = true,
                    kilde = Kilde.OFFENTLIG,
                    behandling = behandling,
                    type = Inntektsrapportering.AINNTEKT_BEREGNET_12MND,
                    medId = true,
                )
            inntektBM.inntektsposter.addAll(opprettInntektsposter(inntektBM))
            val inntektBP1 =
                opprettInntekt(
                    datoFom = YearMonth.from(behandling.virkningstidspunkt),
                    datoTom = YearMonth.parse("2024-09"),
                    gjelderRolle = behandling.bidragspliktig!!,
                    taMed = true,
                    kilde = Kilde.MANUELL,
                    behandling = behandling,
                    type = Inntektsrapportering.LØNN_MANUELT_BEREGNET,
                    medId = true,
                )
            val inntektBP2 =
                opprettInntekt(
                    datoFom = YearMonth.parse("2024-10"),
                    datoTom = YearMonth.parse("2024-12"),
                    gjelderRolle = behandling.bidragspliktig!!,
                    taMed = true,
                    kilde = Kilde.MANUELL,
                    behandling = behandling,
                    type = Inntektsrapportering.LØNN_MANUELT_BEREGNET,
                    medId = true,
                )
            val inntektBarnetillegg =
                opprettInntekt(
                    datoFom = YearMonth.parse("2024-05"),
                    datoTom = YearMonth.parse("2024-12"),
                    opprinneligFom = YearMonth.parse("2024-05"),
                    opprinneligTom = YearMonth.parse("2024-12"),
                    taMed = true,
                    gjelderRolle = behandling.bidragsmottaker!!,
                    kilde = Kilde.OFFENTLIG,
                    gjelderBarn = søknadsbarn.ident,
                    behandling = behandling,
                    type = Inntektsrapportering.BARNETILLEGG,
                    medId = true,
                )
            val inntektBarnetillegg2 =
                opprettInntekt(
                    datoFom = YearMonth.parse("2024-01"),
                    datoTom = YearMonth.parse("2024-06"),
                    opprinneligFom = YearMonth.parse("2024-01"),
                    opprinneligTom = YearMonth.parse("2024-06"),
                    taMed = true,
                    gjelderRolle = behandling.bidragsmottaker!!,
                    kilde = Kilde.OFFENTLIG,
                    gjelderBarn = søknadsbarn.ident,
                    behandling = behandling,
                    type = Inntektsrapportering.BARNETILLEGG,
                    medId = true,
                )
            val inntektBarnetilleggBarn2 =
                opprettInntekt(
                    datoFom = YearMonth.parse("2023-05"),
                    datoTom = YearMonth.parse("2024-02"),
                    opprinneligFom = YearMonth.parse("2023-05"),
                    opprinneligTom = YearMonth.parse("2024-02"),
                    taMed = true,
                    gjelderRolle = behandling.bidragsmottaker!!,
                    kilde = Kilde.OFFENTLIG,
                    gjelderBarn = søknadsbarn2.ident,
                    behandling = behandling,
                    type = Inntektsrapportering.BARNETILLEGG,
                    medId = true,
                )
            val inntektBarnetillegg2Barn2 =
                opprettInntekt(
                    datoFom = YearMonth.parse("2024-02"),
                    datoTom = YearMonth.parse("2024-06"),
                    opprinneligFom = YearMonth.parse("2024-02"),
                    opprinneligTom = YearMonth.parse("2024-06"),
                    taMed = true,
                    gjelderRolle = behandling.bidragsmottaker!!,
                    kilde = Kilde.OFFENTLIG,
                    gjelderBarn = søknadsbarn2.ident,
                    behandling = behandling,
                    type = Inntektsrapportering.BARNETILLEGG,
                    medId = true,
                )
            behandling.inntekter = mutableSetOf(inntektBM, inntektBarnetillegg, inntektBP1, inntektBP2, inntektBarnetillegg2, inntektBarnetilleggBarn2, inntektBarnetillegg2Barn2)
            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
            virkningstidspunktService.oppdaterOpphørsdato(1, OppdaterOpphørsdatoRequestDto(søknadsbarn.id!!, opphørsdato = opphørsdato))
            assertSoftly(inntektBP1) {
                taMed shouldBe true
                datoTom shouldBe opphørsdato.opphørSisteTilDato()
                datoFom shouldBe behandling.virkningstidspunkt
            }
            assertSoftly(inntektBP2) {
                taMed shouldBe false
                datoTom shouldBe null
                datoFom shouldBe null
            }
            assertSoftly(inntektBM) {
                taMed shouldBe true
                datoFom shouldBe behandling.virkningstidspunkt
                datoTom shouldBe opphørsdato.opphørSisteTilDato()
            }
            assertSoftly(inntektBarnetillegg) {
                taMed shouldBe true
                datoFom shouldBe LocalDate.parse("2024-05-01")
                datoTom shouldBe LocalDate.parse("2024-06-30")
            }
            assertSoftly(inntektBarnetillegg2) {
                taMed shouldBe true
                datoFom shouldBe LocalDate.parse("2024-01-01")
                datoTom shouldBe LocalDate.parse("2024-06-30")
            }

            assertSoftly(inntektBarnetillegg2Barn2) {
                taMed shouldBe false
                datoFom shouldBe null
                datoTom shouldBe null
            }
            assertSoftly(inntektBarnetilleggBarn2) {
                taMed shouldBe true
                datoFom shouldBe YearMonth.parse("2023-05").atDay(1)
                datoTom shouldBe LocalDate.parse("2023-12-31")
            }
        }

        @Test
        fun `skal oppdatere opphørsdato inntekt framover i tid`() {
            val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.BIDRAG, generateId = true)
            val søknadsbarn2 =
                Rolle(
                    ident = testdataBarn2.ident,
                    rolletype = Rolletype.BARN,
                    behandling = behandling,
                    fødselsdato = testdataBarn2.fødselsdato,
                    id = 5,
                    opphørsdato = LocalDate.parse("2024-01-01"),
                )
            val søknadsbarn = behandling.søknadsbarn.first()
            behandling.roller.add(søknadsbarn2)
            behandling.virkningstidspunkt = LocalDate.parse("2023-01-01")
            val opphørsdato = LocalDate.now().plusMonths(5).withDayOfMonth(1)

            val inntektBM =
                opprettInntekt(
                    datoFom = YearMonth.from(behandling.virkningstidspunkt),
                    datoTom = null,
                    opprinneligFom = YearMonth.parse("2023-02"),
                    opprinneligTom = YearMonth.parse("2024-01"),
                    gjelderRolle = behandling.bidragsmottaker!!,
                    taMed = true,
                    kilde = Kilde.OFFENTLIG,
                    behandling = behandling,
                    type = Inntektsrapportering.AINNTEKT_BEREGNET_12MND,
                    medId = true,
                )
            val inntektBP1 =
                opprettInntekt(
                    datoFom = YearMonth.from(behandling.virkningstidspunkt),
                    datoTom = YearMonth.parse("2024-09"),
                    gjelderRolle = behandling.bidragspliktig!!,
                    taMed = true,
                    kilde = Kilde.MANUELL,
                    behandling = behandling,
                    type = Inntektsrapportering.LØNN_MANUELT_BEREGNET,
                    medId = true,
                )
            val inntektBP2 =
                opprettInntekt(
                    datoFom = YearMonth.parse("2024-10"),
                    datoTom = null,
                    gjelderRolle = behandling.bidragspliktig!!,
                    taMed = true,
                    kilde = Kilde.MANUELL,
                    behandling = behandling,
                    type = Inntektsrapportering.LØNN_MANUELT_BEREGNET,
                    medId = true,
                )
            val inntektBarnetillegg =
                opprettInntekt(
                    datoFom = YearMonth.parse("2024-05"),
                    datoTom = YearMonth.parse("2024-12"),
                    opprinneligFom = YearMonth.parse("2024-05"),
                    opprinneligTom = YearMonth.parse("2024-12"),
                    taMed = true,
                    gjelderRolle = behandling.bidragsmottaker!!,
                    kilde = Kilde.OFFENTLIG,
                    gjelderBarn = søknadsbarn.ident,
                    behandling = behandling,
                    type = Inntektsrapportering.BARNETILLEGG,
                    medId = true,
                )
            val inntektBarnetillegg2 =
                opprettInntekt(
                    datoFom = YearMonth.parse("2024-01"),
                    datoTom = YearMonth.parse("2024-06"),
                    opprinneligFom = YearMonth.parse("2024-01"),
                    opprinneligTom = YearMonth.parse("2024-06"),
                    taMed = true,
                    gjelderRolle = behandling.bidragsmottaker!!,
                    kilde = Kilde.OFFENTLIG,
                    gjelderBarn = søknadsbarn.ident,
                    behandling = behandling,
                    type = Inntektsrapportering.BARNETILLEGG,
                    medId = true,
                )

            behandling.inntekter = mutableSetOf(inntektBM, inntektBarnetillegg, inntektBP1, inntektBP2, inntektBarnetillegg2)
            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
            virkningstidspunktService.oppdaterOpphørsdato(1, OppdaterOpphørsdatoRequestDto(søknadsbarn.id!!, opphørsdato = opphørsdato))
            assertSoftly(inntektBP1) {
                taMed shouldBe true
                datoTom shouldBe YearMonth.parse("2024-09").atEndOfMonth()
                datoFom shouldBe behandling.virkningstidspunkt
            }
            assertSoftly(inntektBP2) {
                taMed shouldBe true
                datoTom shouldBe null
                datoFom shouldBe YearMonth.parse("2024-10").atDay(1)
            }
            assertSoftly(inntektBM) {
                taMed shouldBe true
                datoFom shouldBe behandling.virkningstidspunkt
                datoTom shouldBe null
            }
            assertSoftly(inntektBarnetillegg) {
                taMed shouldBe true
                datoFom shouldBe LocalDate.parse("2024-05-01")
                datoTom shouldBe LocalDate.parse("2024-12-31")
            }
            assertSoftly(inntektBarnetillegg2) {
                taMed shouldBe true
                datoFom shouldBe LocalDate.parse("2024-01-01")
                datoTom shouldBe LocalDate.parse("2024-06-30")
            }
        }

        @Test
        fun `skal oppdatere opphørsdato inntekt framover i tid hvis opphør fra før`() {
            val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.BIDRAG, generateId = true)
            val søknadsbarn2 =
                Rolle(
                    ident = testdataBarn2.ident,
                    rolletype = Rolletype.BARN,
                    behandling = behandling,
                    fødselsdato = testdataBarn2.fødselsdato,
                    id = 5,
                    opphørsdato = LocalDate.parse("2024-01-01"),
                )
            val søknadsbarn = behandling.søknadsbarn.first()
            behandling.roller.add(søknadsbarn2)
            behandling.virkningstidspunkt = LocalDate.parse("2023-01-01")
            søknadsbarn.opphørsdato = LocalDate.parse("2024-05-01")
            val opphørsdato = LocalDate.now().plusMonths(5).withDayOfMonth(1)

            val inntektBM =
                opprettInntekt(
                    datoFom = YearMonth.from(behandling.virkningstidspunkt),
                    datoTom = YearMonth.parse("2024-01"),
                    opprinneligFom = YearMonth.parse("2023-02"),
                    opprinneligTom = YearMonth.parse("2024-01"),
                    gjelderRolle = behandling.bidragsmottaker!!,
                    taMed = true,
                    kilde = Kilde.MANUELL,
                    behandling = behandling,
                    type = Inntektsrapportering.LØNN_MANUELT_BEREGNET,
                    medId = true,
                )
            val inntektBM2 =
                opprettInntekt(
                    datoFom = YearMonth.parse("2024-02"),
                    datoTom = YearMonth.parse("2024-04"),
                    gjelderRolle = behandling.bidragsmottaker!!,
                    taMed = true,
                    kilde = Kilde.MANUELL,
                    behandling = behandling,
                    type = Inntektsrapportering.LØNN_MANUELT_BEREGNET,
                    medId = true,
                )
            val inntektBP1 =
                opprettInntekt(
                    datoFom = YearMonth.from(behandling.virkningstidspunkt),
                    datoTom = YearMonth.parse("2024-09"),
                    gjelderRolle = behandling.bidragspliktig!!,
                    taMed = true,
                    kilde = Kilde.MANUELL,
                    behandling = behandling,
                    type = Inntektsrapportering.LØNN_MANUELT_BEREGNET,
                    medId = true,
                )
            val inntektBP2 =
                opprettInntekt(
                    datoFom = YearMonth.parse("2024-10"),
                    datoTom = null,
                    gjelderRolle = behandling.bidragspliktig!!,
                    taMed = true,
                    kilde = Kilde.MANUELL,
                    behandling = behandling,
                    type = Inntektsrapportering.LØNN_MANUELT_BEREGNET,
                    medId = true,
                )

            behandling.inntekter = mutableSetOf(inntektBM, inntektBP1, inntektBP2, inntektBM2)
            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
            virkningstidspunktService.oppdaterOpphørsdato(1, OppdaterOpphørsdatoRequestDto(søknadsbarn.id!!, opphørsdato = opphørsdato))
            assertSoftly(inntektBP1) {
                taMed shouldBe true
                datoFom shouldBe behandling.virkningstidspunkt
                datoTom shouldBe YearMonth.parse("2024-09").atEndOfMonth()
            }
            assertSoftly(inntektBP2) {
                taMed shouldBe true
                datoFom shouldBe YearMonth.parse("2024-10").atDay(1)
                datoTom shouldBe null
            }
            assertSoftly(inntektBM) {
                taMed shouldBe true
                datoFom shouldBe behandling.virkningstidspunkt
                datoTom shouldBe YearMonth.parse("2024-01").atEndOfMonth()
            }
            assertSoftly(inntektBM2) {
                taMed shouldBe true
                datoFom shouldBe YearMonth.parse("2024-02").atDay(1)
                datoTom shouldBe null
            }
        }

        @Test
        fun `skal oppdatere opphørsdato og virkningstidspunkt når begge er fram i tid`() {
            val virkningstidspunkt = LocalDate.now().plusMonths(6).withDayOfMonth(1)
            val behandling =
                opprettGyldigBehandlingForBeregningOgVedtak(
                    typeBehandling = TypeBehandling.BIDRAG,
                    generateId = true,
                    virkningstidspunkt = virkningstidspunkt,
                )
            val søknadsbarn2 =
                Rolle(
                    ident = testdataBarn2.ident,
                    rolletype = Rolletype.BARN,
                    behandling = behandling,
                    fødselsdato = testdataBarn2.fødselsdato,
                    id = 5,
                    virkningstidspunkt = virkningstidspunkt,
                    opphørsdato = LocalDate.now().plusMonths(10).withDayOfMonth(1),
                )
            val søknadsbarn = behandling.søknadsbarn.first()
            behandling.roller.add(søknadsbarn2)

            søknadsbarn.opphørsdato = LocalDate.now().plusMonths(9).withDayOfMonth(1)
            val opphørsdato = LocalDate.now().plusMonths(8).withDayOfMonth(1)

            val inntektBM =
                opprettInntekt(
                    datoFom = YearMonth.from(behandling.virkningstidspunkt),
                    datoTom = null,
                    gjelderRolle = behandling.bidragsmottaker!!,
                    taMed = true,
                    kilde = Kilde.MANUELL,
                    behandling = behandling,
                    type = Inntektsrapportering.LØNN_MANUELT_BEREGNET,
                    medId = true,
                )
            val inntektBP1 =
                opprettInntekt(
                    datoFom = YearMonth.from(behandling.virkningstidspunkt),
                    datoTom = null,
                    gjelderRolle = behandling.bidragspliktig!!,
                    taMed = true,
                    kilde = Kilde.MANUELL,
                    behandling = behandling,
                    type = Inntektsrapportering.LØNN_MANUELT_BEREGNET,
                    medId = true,
                )
            behandling.inntekter = mutableSetOf(inntektBM, inntektBP1)
            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
            virkningstidspunktService.oppdaterOpphørsdato(1, OppdaterOpphørsdatoRequestDto(søknadsbarn.id!!, opphørsdato = opphørsdato))
            assertSoftly(inntektBP1) {
                taMed shouldBe true
                datoFom shouldBe behandling.virkningstidspunkt
                datoTom shouldBe null
            }

            assertSoftly(inntektBM) {
                taMed shouldBe true
                datoFom shouldBe behandling.virkningstidspunkt
                datoTom shouldBe null
            }
            val nyVirkningstidspunkt = LocalDate.now().plusMonths(2).withDayOfMonth(1)

            virkningstidspunktService.oppdatereVirkningstidspunkt(1, OppdatereVirkningstidspunkt(virkningstidspunkt = nyVirkningstidspunkt))
            assertSoftly(inntektBP1) {
                taMed shouldBe true
                datoFom shouldBe nyVirkningstidspunkt
                datoTom shouldBe null
            }

            assertSoftly(inntektBM) {
                taMed shouldBe true
                datoFom shouldBe nyVirkningstidspunkt
                datoTom shouldBe null
            }
        }

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource(
            "2025-11-01, 2024-11-01",
            "2024-11-01, 2025-11-01",
            "2025-06-01, 2025-02-01",
            "2025-02-01, 2025-06-01",
        )
        fun `skal flytte BP-inntekt når virkningstidspunkt på klage endres og BP har virkningstidspunkt fra påklaget vedtak`(
            feilVirkningstidspunkt: LocalDate,
            rettetVirkningstidspunkt: LocalDate,
        ) {
            val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.BIDRAG, generateId = true)
            behandling.vedtakstype = Vedtakstype.KLAGE
            behandling.søktFomDato = minOf(feilVirkningstidspunkt, rettetVirkningstidspunkt)
            behandling.virkningstidspunkt = feilVirkningstidspunkt
            behandling.søknadsbarn.forEach { it.virkningstidspunkt = feilVirkningstidspunkt }

            val bp = behandling.bidragspliktig!!
            bp.virkningstidspunkt = feilVirkningstidspunkt

            val inntektBM =
                opprettInntekt(
                    datoFom = YearMonth.from(feilVirkningstidspunkt),
                    datoTom = null,
                    gjelderRolle = behandling.bidragsmottaker!!,
                    taMed = true,
                    kilde = Kilde.MANUELL,
                    behandling = behandling,
                    type = Inntektsrapportering.LØNN_MANUELT_BEREGNET,
                    medId = true,
                )
            val inntektBP =
                opprettInntekt(
                    datoFom = YearMonth.from(feilVirkningstidspunkt),
                    datoTom = null,
                    gjelderRolle = bp,
                    taMed = true,
                    kilde = Kilde.MANUELL,
                    behandling = behandling,
                    type = Inntektsrapportering.LØNN_MANUELT_BEREGNET,
                    medId = true,
                )
            behandling.inntekter = mutableSetOf(inntektBM, inntektBP)
            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)

            virkningstidspunktService.oppdatereVirkningstidspunkt(1, OppdatereVirkningstidspunkt(virkningstidspunkt = rettetVirkningstidspunkt))

            behandling.virkningstidspunkt shouldBe rettetVirkningstidspunkt
            behandling.søknadsbarn.forEach { it.virkningstidspunkt shouldBe rettetVirkningstidspunkt }
            bp.tilDto().beregnFraDato shouldBe YearMonth.from(rettetVirkningstidspunkt)
            assertSoftly(inntektBM) {
                taMed shouldBe true
                datoFom shouldBe rettetVirkningstidspunkt
            }
            assertSoftly(inntektBP) {
                taMed shouldBe true
                datoFom shouldBe rettetVirkningstidspunkt
            }
        }
    }

    @Nested
    inner class SamværTest {
        @Test
        fun `skal oppdatere virkningstidspunkt og opphørsdato når begge er fram i tid`() {
            val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.BIDRAG, generateId = true)
            behandling.virkningstidspunkt = LocalDate.now().plusMonths(4).withDayOfMonth(1)
            val søknadsbarn2 =
                Rolle(
                    ident = testdataBarn2.ident,
                    rolletype = Rolletype.BARN,
                    behandling = behandling,
                    fødselsdato = testdataBarn2.fødselsdato,
                    virkningstidspunkt = behandling.virkningstidspunkt,
                    id = 5,
                )
            val søknadsbarn = behandling.søknadsbarn.first()
            søknadsbarn.virkningstidspunkt = behandling.virkningstidspunkt
            behandling.roller.add(søknadsbarn2)

            val samværBarn1 =
                Samvær(
                    behandling = behandling,
                    id = 1,
                    rolle = søknadsbarn,
                )
            samværBarn1.perioder.add(
                Samværsperiode(
                    id = 1,
                    samvær = samværBarn1,
                    fom = behandling.virkningstidspunkt!!,
                    tom = null,
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0,
                ),
            )

            val samværBarn2 =
                Samvær(
                    behandling = behandling,
                    id = 1,
                    rolle = søknadsbarn2,
                )
            samværBarn2.perioder.add(
                Samværsperiode(
                    id = 1,
                    samvær = samværBarn1,
                    fom = behandling.virkningstidspunkt!!,
                    tom = null,
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0,
                ),
            )

            val opphørsdato = LocalDate.now().plusMonths(5)
            behandling.samvær = mutableSetOf(samværBarn1, samværBarn2)

            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
            virkningstidspunktService.oppdaterOpphørsdato(1, OppdaterOpphørsdatoRequestDto(søknadsbarn.id!!, opphørsdato = opphørsdato))
            assertSoftly {
                val sistePeriode = samværBarn2.perioder.maxBy { it.fom }
                sistePeriode.tom shouldBe null
            }
            assertSoftly {
                val sistePeriode = samværBarn1.perioder.maxBy { it.fom }
                samværBarn1.perioder.shouldHaveSize(1)
                sistePeriode.tom shouldBe null
            }
            val nyVirkningstidspunkt = LocalDate.now().plusMonths(2)
            virkningstidspunktService.oppdatereVirkningstidspunkt(1, OppdatereVirkningstidspunkt(virkningstidspunkt = nyVirkningstidspunkt))
            assertSoftly {
                val førstePeriode = samværBarn2.perioder.minBy { it.fom }
                førstePeriode.fom shouldBe LocalDate.now().plusMonths(2).withDayOfMonth(1)
            }
            assertSoftly {
                val førstePeriode = samværBarn1.perioder.minBy { it.fom }
                førstePeriode.fom shouldBe LocalDate.now().plusMonths(2).withDayOfMonth(1)
            }
        }

        @Test
        fun `skal oppdatere opphør og virkningstidspunkt samvær bakover i tid`() {
            val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.BIDRAG, generateId = true)
            val søknadsbarn2 =
                Rolle(
                    ident = testdataBarn2.ident,
                    rolletype = Rolletype.BARN,
                    behandling = behandling,
                    fødselsdato = testdataBarn2.fødselsdato,
                    id = 5,
                )
            val søknadsbarn = behandling.søknadsbarn.first()
            behandling.roller.add(søknadsbarn2)
            behandling.virkningstidspunkt = LocalDate.now().minusMonths(7).withDayOfMonth(1)

            val samværBarn1 =
                Samvær(
                    behandling = behandling,
                    id = 1,
                    rolle = søknadsbarn,
                )
            samværBarn1.perioder.add(
                Samværsperiode(
                    id = 1,
                    samvær = samværBarn1,
                    fom = behandling.virkningstidspunkt!!,
                    tom = YearMonth.now().minusMonths(5).atEndOfMonth(),
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0,
                ),
            )
            samværBarn1.perioder.add(
                Samværsperiode(
                    id = 1,
                    samvær = samværBarn1,
                    fom = YearMonth.now().minusMonths(4).atEndOfMonth(),
                    tom = YearMonth.now().minusMonths(3).atEndOfMonth(),
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0,
                ),
            )
            samværBarn1.perioder.add(
                Samværsperiode(
                    id = 1,
                    samvær = samværBarn1,
                    fom = YearMonth.now().minusMonths(2).atEndOfMonth(),
                    tom = null,
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0,
                ),
            )

            val samværBarn2 =
                Samvær(
                    behandling = behandling,
                    id = 1,
                    rolle = søknadsbarn2,
                )
            samværBarn2.perioder.add(
                Samværsperiode(
                    id = 1,
                    samvær = samværBarn2,
                    fom = behandling.virkningstidspunkt!!,
                    tom = YearMonth.now().minusMonths(3).atEndOfMonth(),
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0,
                ),
            )
            samværBarn2.perioder.add(
                Samværsperiode(
                    id = 1,
                    samvær = samværBarn2,
                    fom = YearMonth.now().minusMonths(2).atEndOfMonth(),
                    tom = null,
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0,
                ),
            )
            val opphørsdato = LocalDate.now().minusMonths(3).withDayOfMonth(1)
            behandling.samvær = mutableSetOf(samværBarn1, samværBarn2)

            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
            virkningstidspunktService.oppdaterOpphørsdato(1, OppdaterOpphørsdatoRequestDto(søknadsbarn2.id!!, opphørsdato = opphørsdato))
            assertSoftly {
                samværBarn2.perioder shouldHaveSize 1
                val sistePeriode = samværBarn2.perioder.maxBy { it.fom }
                sistePeriode.tom shouldBe opphørsdato.opphørSisteTilDato()
            }
            assertSoftly {
                val sistePeriode = samværBarn1.perioder.maxBy { it.fom }
                sistePeriode.tom shouldBe null
            }
        }

        @Test
        fun `skal oppdatere opphørsdato samvær bakover i tid`() {
            val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.BIDRAG, generateId = true)
            val søknadsbarn2 =
                Rolle(
                    ident = testdataBarn2.ident,
                    rolletype = Rolletype.BARN,
                    behandling = behandling,
                    fødselsdato = testdataBarn2.fødselsdato,
                    id = 5,
                )
            val søknadsbarn = behandling.søknadsbarn.first()
            behandling.roller.add(søknadsbarn2)
            behandling.virkningstidspunkt = LocalDate.parse("2023-01-01")

            val samværBarn1 =
                Samvær(
                    behandling = behandling,
                    id = 1,
                    rolle = søknadsbarn,
                )
            samværBarn1.perioder.add(
                Samværsperiode(
                    id = 1,
                    samvær = samværBarn1,
                    fom = behandling.virkningstidspunkt!!,
                    tom = YearMonth.parse("2024-04").atEndOfMonth(),
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0,
                ),
            )
            samværBarn1.perioder.add(
                Samværsperiode(
                    id = 1,
                    samvær = samværBarn1,
                    fom = YearMonth.parse("2024-05").atDay(1),
                    tom = null,
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0,
                ),
            )

            val samværBarn2 =
                Samvær(
                    behandling = behandling,
                    id = 1,
                    rolle = søknadsbarn2,
                )
            samværBarn2.perioder.add(
                Samværsperiode(
                    id = 1,
                    samvær = samværBarn1,
                    fom = behandling.virkningstidspunkt!!,
                    tom = YearMonth.parse("2024-10").atEndOfMonth(),
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0,
                ),
            )
            samværBarn2.perioder.add(
                Samværsperiode(
                    id = 1,
                    samvær = samværBarn1,
                    fom = YearMonth.parse("2024-11").atDay(1),
                    tom = null,
                    samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0,
                ),
            )
            val opphørsdato = LocalDate.parse("2024-07-01")
            behandling.samvær = mutableSetOf(samværBarn1, samværBarn2)

            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
            virkningstidspunktService.oppdaterOpphørsdato(1, OppdaterOpphørsdatoRequestDto(søknadsbarn.id!!, opphørsdato = opphørsdato))
            assertSoftly {
                val sistePeriode = samværBarn2.perioder.maxBy { it.fom }
                sistePeriode.tom shouldBe null
            }
            assertSoftly {
                val sistePeriode = samværBarn1.perioder.maxBy { it.fom }
                sistePeriode.tom shouldBe opphørsdato.opphørSisteTilDato()
            }
        }
    }

    @Nested
    inner class UnderholdskostnadTest {
        @Test
        fun `skal oppdatere opphørsdato underholdskostnad bakover i tid`() {
            val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.BIDRAG, generateId = true)
            val søknadsbarn2 =
                Rolle(
                    ident = testdataBarn2.ident,
                    rolletype = Rolletype.BARN,
                    behandling = behandling,
                    fødselsdato = testdataBarn2.fødselsdato,
                    id = 5,
                    opphørsdato = LocalDate.now().minusMonths(10),
                )
            val søknadsbarn = behandling.søknadsbarn.first()
            behandling.roller.add(søknadsbarn2)
            behandling.virkningstidspunkt = YearMonth.now().minusMonths(8).atDay(1)

            val underholdskostnadBarn1 =
                Underholdskostnad(
                    behandling = behandling,
                    id = 1,
                    person =
                    Person(
                        id = 1,
                        rolle = mutableSetOf(søknadsbarn),
                        ident = testdataBarn1.ident,
                        navn = testdataBarn1.navn,
                        fødselsdato = testdataBarn1.fødselsdato,
                    ),
                )
            underholdskostnadBarn1.faktiskeTilsynsutgifter =
                mutableSetOf(
                    FaktiskTilsynsutgift(
                        id = 1,
                        underholdskostnad = underholdskostnadBarn1,
                        fom = behandling.virkningstidspunkt!!,
                        tom = YearMonth.now().minusMonths(7).atEndOfMonth(),
                        tilsynsutgift = BigDecimal(1000),
                    ),
                    FaktiskTilsynsutgift(
                        id = 2,
                        underholdskostnad = underholdskostnadBarn1,
                        fom = YearMonth.now().minusMonths(6).atDay(1),
                        tom = YearMonth.now().minusMonths(2).atEndOfMonth(),
                        tilsynsutgift = BigDecimal(1000),
                    ),
                )
            underholdskostnadBarn1.barnetilsyn =
                mutableSetOf(
                    Barnetilsyn(
                        id = 1,
                        underholdskostnad = underholdskostnadBarn1,
                        fom = behandling.virkningstidspunkt!!,
                        tom = YearMonth.now().minusMonths(7).atEndOfMonth(),
                        under_skolealder = true,
                        omfang = Tilsynstype.DELTID,
                        kilde = Kilde.MANUELL,
                    ),
                    Barnetilsyn(
                        id = 2,
                        underholdskostnad = underholdskostnadBarn1,
                        fom = YearMonth.now().minusMonths(6).atDay(1),
                        tom = YearMonth.now().minusMonths(2).atEndOfMonth(),
                        under_skolealder = true,
                        omfang = Tilsynstype.DELTID,
                        kilde = Kilde.MANUELL,
                    ),
                )
            underholdskostnadBarn1.tilleggsstønad =
                mutableSetOf(
                    Tilleggsstønad(
                        id = 1,
                        underholdskostnad = underholdskostnadBarn1,
                        fom = behandling.virkningstidspunkt!!,
                        tom = YearMonth.now().minusMonths(7).atEndOfMonth(),
                        beløp = BigDecimal(1000),
                    ),
                    Tilleggsstønad(
                        id = 2,
                        underholdskostnad = underholdskostnadBarn1,
                        fom = YearMonth.now().minusMonths(6).atDay(1),
                        tom = YearMonth.now().minusMonths(2).atEndOfMonth(),
                        beløp = BigDecimal(1000),
                    ),
                )
            val opphørsdato = LocalDate.now().minusMonths(3)

            behandling.underholdskostnader = mutableSetOf(underholdskostnadBarn1)
            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
            virkningstidspunktService.oppdaterOpphørsdato(1, OppdaterOpphørsdatoRequestDto(søknadsbarn.id!!, opphørsdato = opphørsdato))

            assertSoftly(underholdskostnadBarn1.tilleggsstønad) {
                shouldHaveSize(2)
                val sistePeriode = maxByOrNull { it.fom }
                sistePeriode!!.tom shouldBe opphørsdato.opphørSisteTilDato()
            }
            assertSoftly(underholdskostnadBarn1.faktiskeTilsynsutgifter) {
                shouldHaveSize(2)
                val sistePeriode = maxByOrNull { it.fom }
                sistePeriode!!.tom shouldBe opphørsdato.opphørSisteTilDato()
            }
            assertSoftly(underholdskostnadBarn1.barnetilsyn) {
                shouldHaveSize(2)
                val sistePeriode = maxByOrNull { it.fom }
                sistePeriode!!.tom shouldBe opphørsdato.opphørSisteTilDato()
            }
        }

        @Test
        fun `skal oppdatere opphørsdato underholdskostnad framover i tid`() {
            val behandling = opprettGyldigBehandlingForBeregningOgVedtak(typeBehandling = TypeBehandling.BIDRAG, generateId = true)
            val søknadsbarn2 =
                Rolle(
                    ident = testdataBarn2.ident,
                    rolletype = Rolletype.BARN,
                    behandling = behandling,
                    fødselsdato = testdataBarn2.fødselsdato,
                    id = 5,
                    opphørsdato = LocalDate.now().minusMonths(10),
                )
            val søknadsbarn = behandling.søknadsbarn.first()
            behandling.roller.add(søknadsbarn2)
            behandling.virkningstidspunkt = YearMonth.now().minusMonths(8).atDay(1)

            val underholdskostnadBarn1 =
                Underholdskostnad(
                    behandling = behandling,
                    id = 1,
                    person =
                    Person(
                        id = 1,
                        rolle = mutableSetOf(søknadsbarn),
                        ident = testdataBarn1.ident,
                        navn = testdataBarn1.navn,
                        fødselsdato = testdataBarn1.fødselsdato,
                    ),
                )
            underholdskostnadBarn1.faktiskeTilsynsutgifter =
                mutableSetOf(
                    FaktiskTilsynsutgift(
                        id = 1,
                        underholdskostnad = underholdskostnadBarn1,
                        fom = behandling.virkningstidspunkt!!,
                        tom = YearMonth.now().minusMonths(7).atEndOfMonth(),
                        tilsynsutgift = BigDecimal(1000),
                    ),
                    FaktiskTilsynsutgift(
                        id = 2,
                        underholdskostnad = underholdskostnadBarn1,
                        fom = YearMonth.now().minusMonths(6).atDay(1),
                        tom = YearMonth.now().minusMonths(2).atEndOfMonth(),
                        tilsynsutgift = BigDecimal(1000),
                    ),
                )
            underholdskostnadBarn1.barnetilsyn =
                mutableSetOf(
                    Barnetilsyn(
                        id = 1,
                        underholdskostnad = underholdskostnadBarn1,
                        fom = behandling.virkningstidspunkt!!,
                        tom = YearMonth.now().minusMonths(7).atEndOfMonth(),
                        under_skolealder = true,
                        omfang = Tilsynstype.DELTID,
                        kilde = Kilde.MANUELL,
                    ),
                    Barnetilsyn(
                        id = 2,
                        underholdskostnad = underholdskostnadBarn1,
                        fom = YearMonth.now().minusMonths(6).atDay(1),
                        tom = YearMonth.now().minusMonths(2).atEndOfMonth(),
                        under_skolealder = true,
                        omfang = Tilsynstype.DELTID,
                        kilde = Kilde.MANUELL,
                    ),
                )
            underholdskostnadBarn1.tilleggsstønad =
                mutableSetOf(
                    Tilleggsstønad(
                        id = 1,
                        underholdskostnad = underholdskostnadBarn1,
                        fom = behandling.virkningstidspunkt!!,
                        tom = YearMonth.now().minusMonths(7).atEndOfMonth(),
                        beløp = BigDecimal(1000),
                    ),
                    Tilleggsstønad(
                        id = 2,
                        underholdskostnad = underholdskostnadBarn1,
                        fom = YearMonth.now().minusMonths(6).atDay(1),
                        tom = YearMonth.now().minusMonths(2).atEndOfMonth(),
                        beløp = BigDecimal(1000),
                    ),
                )
            val opphørsdato = LocalDate.now().plusMonths(3)

            behandling.underholdskostnader = mutableSetOf(underholdskostnadBarn1)
            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
            virkningstidspunktService.oppdaterOpphørsdato(1, OppdaterOpphørsdatoRequestDto(søknadsbarn.id!!, opphørsdato = opphørsdato))

            assertSoftly(underholdskostnadBarn1.tilleggsstønad) {
                shouldHaveSize(2)
                val sistePeriode = maxByOrNull { it.fom }
                sistePeriode!!.tom shouldBe YearMonth.now().minusMonths(2).atEndOfMonth()
            }
            assertSoftly(underholdskostnadBarn1.faktiskeTilsynsutgifter) {
                shouldHaveSize(2)
                val sistePeriode = maxByOrNull { it.fom }
                sistePeriode!!.tom shouldBe YearMonth.now().minusMonths(2).atEndOfMonth()
            }
            assertSoftly(underholdskostnadBarn1.barnetilsyn) {
                shouldHaveSize(2)
                val sistePeriode = maxByOrNull { it.fom }
                sistePeriode!!.tom shouldBe YearMonth.now().minusMonths(2).atEndOfMonth()
            }
        }

        @Test
        fun `skal oppdatere opphørsdato og virkningstidspunkt underholdskostnad framover i tid`() {
            val virkningstidspunkt = YearMonth.now().plusMonths(8).atDay(1)
            val behandling =
                opprettGyldigBehandlingForBeregningOgVedtak(
                    typeBehandling = TypeBehandling.BIDRAG,
                    generateId = true,
                    virkningstidspunkt = virkningstidspunkt,
                )
            val søknadsbarn2 =
                Rolle(
                    ident = testdataBarn2.ident,
                    rolletype = Rolletype.BARN,
                    behandling = behandling,
                    fødselsdato = testdataBarn2.fødselsdato,
                    id = 5,
                    virkningstidspunkt = virkningstidspunkt,
                    opphørsdato = LocalDate.now().plusMonths(10).withDayOfMonth(1),
                )
            val søknadsbarn = behandling.søknadsbarn.first()
            behandling.roller.add(søknadsbarn2)

            val underholdskostnadBarn1 =
                Underholdskostnad(
                    behandling = behandling,
                    id = 1,
                    person =
                    Person(
                        id = 1,
                        rolle = mutableSetOf(søknadsbarn),
                        ident = testdataBarn1.ident,
                        navn = testdataBarn1.navn,
                        fødselsdato = testdataBarn1.fødselsdato,
                    ),
                )
            underholdskostnadBarn1.faktiskeTilsynsutgifter =
                mutableSetOf(
                    FaktiskTilsynsutgift(
                        id = 1,
                        underholdskostnad = underholdskostnadBarn1,
                        fom = behandling.virkningstidspunkt!!,
                        tom = null,
                        tilsynsutgift = BigDecimal(1000),
                    ),
                )
            underholdskostnadBarn1.barnetilsyn =
                mutableSetOf(
                    Barnetilsyn(
                        id = 1,
                        underholdskostnad = underholdskostnadBarn1,
                        fom = behandling.virkningstidspunkt!!,
                        tom = null,
                        under_skolealder = true,
                        omfang = Tilsynstype.DELTID,
                        kilde = Kilde.MANUELL,
                    ),
                )
            underholdskostnadBarn1.tilleggsstønad =
                mutableSetOf(
                    Tilleggsstønad(
                        id = 1,
                        underholdskostnad = underholdskostnadBarn1,
                        fom = behandling.virkningstidspunkt!!,
                        tom = null,
                        beløp = BigDecimal(1000),
                    ),
                )
            val opphørsdato = LocalDate.now().plusMonths(10)

            behandling.underholdskostnader = mutableSetOf(underholdskostnadBarn1)
            every { behandlingRepository.findBehandlingById(any()) } returns Optional.of(behandling)
            virkningstidspunktService.oppdaterOpphørsdato(1, OppdaterOpphørsdatoRequestDto(søknadsbarn.id!!, opphørsdato = opphørsdato))

            assertSoftly(underholdskostnadBarn1.tilleggsstønad) {
                shouldHaveSize(1)
                val sistePeriode = maxByOrNull { it.fom }
                sistePeriode!!.tom shouldBe null
            }
            assertSoftly(underholdskostnadBarn1.faktiskeTilsynsutgifter) {
                shouldHaveSize(1)
                val sistePeriode = maxByOrNull { it.fom }
                sistePeriode!!.tom shouldBe null
            }
            assertSoftly(underholdskostnadBarn1.barnetilsyn) {
                shouldHaveSize(1)
                val sistePeriode = maxByOrNull { it.fom }
                sistePeriode!!.tom shouldBe null
            }
            val nyVirkningstidspunkt = LocalDate.now().plusMonths(2).withDayOfMonth(1)

            virkningstidspunktService.oppdatereVirkningstidspunkt(1, OppdatereVirkningstidspunkt(virkningstidspunkt = nyVirkningstidspunkt))
            assertSoftly(underholdskostnadBarn1.tilleggsstønad) {
                shouldHaveSize(1)
                val periode = maxByOrNull { it.fom }
                periode!!.fom shouldBe nyVirkningstidspunkt
            }
            assertSoftly(underholdskostnadBarn1.faktiskeTilsynsutgifter) {
                shouldHaveSize(1)
                val periode = maxByOrNull { it.fom }
                periode!!.fom shouldBe nyVirkningstidspunkt
            }
            assertSoftly(underholdskostnadBarn1.barnetilsyn) {
                shouldHaveSize(1)
                val periode = maxByOrNull { it.fom }
                periode!!.fom shouldBe nyVirkningstidspunkt
            }
        }
    }
}
