package no.nav.bidrag.behandling.service

import io.kotest.assertions.assertSoftly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.comparables.shouldBeLessThanOrEqualTo
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.slot
import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.database.datamodell.Grunnlag
import no.nav.bidrag.behandling.database.datamodell.Rolle
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordeling
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordelingRolle
import no.nav.bidrag.behandling.database.datamodell.json.ForholdsmessigFordelingSøknadBarn
import no.nav.bidrag.behandling.database.datamodell.json.Omgjøringsdetaljer
import no.nav.bidrag.behandling.database.datamodell.json.VarsletHjemmel
import no.nav.bidrag.behandling.dto.v2.behandling.Grunnlagsdatatype
import no.nav.bidrag.behandling.dto.v2.vedtak.FatteVedtakRequestDto
import no.nav.bidrag.behandling.transformers.byggSluttberegningV2
import no.nav.bidrag.behandling.transformers.erTattOppEtterForskotteringsloven
import no.nav.bidrag.behandling.transformers.erTattOppEtterForskotteringslovenMedLøpendeBidrag
import no.nav.bidrag.behandling.transformers.harBarnTattOppEtterForskotteringsloven
import no.nav.bidrag.behandling.transformers.vedtak.tilVedtakDto
import no.nav.bidrag.behandling.utils.stubPersonConsumer
import no.nav.bidrag.behandling.utils.testdata.TestDataPerson
import no.nav.bidrag.behandling.utils.testdata.erstattVariablerITestFil
import no.nav.bidrag.behandling.utils.testdata.leggTilBarnetillegg
import no.nav.bidrag.behandling.utils.testdata.leggTilGrunnlagBeløpshistorikk
import no.nav.bidrag.behandling.utils.testdata.leggTilNotat
import no.nav.bidrag.behandling.utils.testdata.leggTilSamvær
import no.nav.bidrag.behandling.utils.testdata.opprettAlleAktiveGrunnlagFraFil
import no.nav.bidrag.behandling.utils.testdata.opprettGyldigBehandlingForBeregningOgVedtak
import no.nav.bidrag.behandling.utils.testdata.opprettInntekt
import no.nav.bidrag.behandling.utils.testdata.opprettRolleIForholdsmessigFordeling
import no.nav.bidrag.behandling.utils.testdata.opprettSakForBehandling
import no.nav.bidrag.behandling.utils.testdata.opprettStønadDto
import no.nav.bidrag.behandling.utils.testdata.opprettStønadPeriodeDto
import no.nav.bidrag.behandling.utils.testdata.testdataBarn1
import no.nav.bidrag.behandling.utils.testdata.testdataBarn2
import no.nav.bidrag.domene.enums.behandling.Behandlingstype
import no.nav.bidrag.domene.enums.behandling.HjemmelEgetTiltak
import no.nav.bidrag.domene.enums.behandling.TypeBehandling
import no.nav.bidrag.domene.enums.beregning.Resultatkode
import no.nav.bidrag.domene.enums.diverse.Kilde
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.inntekt.Inntektsrapportering
import no.nav.bidrag.domene.enums.vedtak.BeregnTil
import no.nav.bidrag.domene.enums.vedtak.Beslutningstype
import no.nav.bidrag.domene.enums.vedtak.Engangsbeløptype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BeregnetBarnebidragResultat
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.ResultatVedtak
import no.nav.bidrag.transport.behandling.felles.grunnlag.NotatGrunnlag.NotatType
import no.nav.bidrag.transport.behandling.felles.grunnlag.SluttberegningBarnebidragV2
import no.nav.bidrag.transport.behandling.felles.grunnlag.finnGrunnlagSomErReferertFraGrunnlagsreferanseListe
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
import no.nav.bidrag.transport.behandling.vedtak.request.OpprettPeriodeRequestDto
import no.nav.bidrag.transport.behandling.vedtak.request.OpprettVedtakRequestDto
import no.nav.bidrag.transport.behandling.vedtak.response.OpprettVedtakResponseDto
import no.nav.bidrag.transport.felles.commonObjectmapper
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.test.context.junit.jupiter.SpringExtension
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * Begrenset revurdering fra behandling til vedtak, med konstruert beløpshistorikk for bidrag og forskudd.
 * BP har så høy inntekt at det beregnede bidraget alltid er høyere enn forskuddet.
 */
@ExtendWith(SpringExtension::class)
class VedtakserviceBegrensetRevurderingTest : CommonVedtakTilBehandlingTest() {
    private val forskudd = BigDecimal("2000")
    private val lavtForskudd = BigDecimal("1000")

    @Test
    fun `skal begrense bidraget til forskuddet og videreføre løpende bidrag i perioder uten forskudd`() {
        val behandling = opprettBegrensetRevurdering()
        val virkning = YearMonth.from(behandling.virkningstidspunkt)
        behandling.leggTilForskudd(
            ÅrMånedsperiode(virkning.minusYears(1), virkning.plusMonths(3)),
            ÅrMånedsperiode(virkning.plusMonths(6), null),
        )
        behandling.leggTilLøpendeBidrag(BigDecimal("1000"), virkning.minusYears(1))

        val vedtak = behandling.fattVedtak()

        assertSoftly(vedtak) {
            // Forskudd løper: bidraget settes til forskuddet
            periodeFor(virkning).skalVæreJustertTilForskuddet(vedtak)
            periodeFor(virkning.plusMonths(2)).skalVæreJustertTilForskuddet(vedtak)
            // Ikke forskudd: det løpende bidraget videreføres
            periodeFor(virkning.plusMonths(3)).skalVæreUendretBidrag(BigDecimal("1000"))
            periodeFor(virkning.plusMonths(5)).skalVæreUendretBidrag(BigDecimal("1000"))
            // Forskudd løper igjen
            periodeFor(virkning.plusMonths(6)).skalVæreJustertTilForskuddet(vedtak)
            periodeFor(virkning.plusYears(2)).skalVæreJustertTilForskuddet(vedtak)
            // Bidraget endres i noen av periodene
            stønadsendringListe.single().beslutning shouldBe Beslutningstype.ENDRING
        }
    }

    @Test
    fun `skal gi opphør i perioder uten forskudd når det ikke løper bidrag fra før`() {
        val behandling = opprettBegrensetRevurdering()
        val virkning = YearMonth.from(behandling.virkningstidspunkt)
        behandling.leggTilForskudd(ÅrMånedsperiode(virkning.minusYears(1), virkning.plusMonths(3)))

        val vedtak = behandling.fattVedtak()

        assertSoftly(vedtak) {
            periodeFor(virkning).skalVæreJustertTilForskuddet(vedtak)
            periodeFor(virkning.plusMonths(3)).skalVæreUendretBidrag(null)
            periodeFor(virkning.plusYears(2)).skalVæreUendretBidrag(null)
        }
    }

    @Test
    fun `skal videreføre løpende bidrag som er høyere enn forskuddet`() {
        val behandling = opprettBegrensetRevurdering()
        val virkning = YearMonth.from(behandling.virkningstidspunkt)
        behandling.leggTilForskudd(ÅrMånedsperiode(virkning.minusYears(1), null))
        behandling.leggTilLøpendeBidrag(BigDecimal("2500"), virkning.minusYears(1))

        val vedtak = behandling.fattVedtak()

        assertSoftly(vedtak) {
            periodeFor(virkning).skalVæreUendretBidrag(BigDecimal("2500"))
            periodeFor(virkning.plusYears(2)).skalVæreUendretBidrag(BigDecimal("2500"))
        }
    }

    @Test
    fun `skal avvise stønadsendringen og fortsatt vise periodene når alle periodene har uendret bidrag`() {
        val behandling = opprettBegrensetRevurdering()
        val virkning = YearMonth.from(behandling.virkningstidspunkt)
        behandling.leggTilForskudd(ÅrMånedsperiode(virkning.minusYears(1), null))
        behandling.leggTilLøpendeBidrag(BigDecimal("2500"), virkning.minusYears(1))

        val vedtak = behandling.fattVedtak()
        every { vedtakConsumer.hentVedtak(any()) } returns vedtak.tilVedtakDto()

        vedtak.stønadsendringListe.single().beslutning shouldBe Beslutningstype.AVVIST
        vedtak.stønadsendringListe.single().periodeListe.shouldNotBeEmpty()
        // Vedtaket vises med periodene sine, ikke som en avvisning
        vedtakService.konverterVedtakTilBehandlingForLesemodus(1)!!.lesemodusVedtak!!.erAvvist shouldBe false
    }

    @Test
    fun `skal videreføre løpende bidrag når endringen til forskuddet er under 12 prosent`() {
        val behandling = opprettBegrensetRevurdering()
        val virkning = YearMonth.from(behandling.virkningstidspunkt)
        behandling.leggTilForskudd(ÅrMånedsperiode(virkning.minusYears(1), null))
        behandling.leggTilLøpendeBidrag(BigDecimal("1900"), virkning.minusYears(1))

        val vedtak = behandling.fattVedtak()

        assertSoftly(vedtak.periodeFor(virkning)) {
            resultatkode shouldBe Resultatkode.INGEN_ENDRING_UNDER_GRENSE.name
            beløp?.setScale(0) shouldBe BigDecimal("1900")
        }
    }

    @Test
    fun `skal ikke begrense bidraget til forskuddet fra måneden barnetillegg til BP er varslet`() {
        val behandling = opprettBegrensetRevurdering()
        val virkning = YearMonth.from(behandling.virkningstidspunkt)
        val varsletFra = virkning.plusMonths(6)
        behandling.leggTilForskudd(ÅrMånedsperiode(virkning.minusYears(1), null))
        behandling.leggTilLøpendeBidrag(BigDecimal("1000"), virkning.minusYears(1))
        // BP mottar barnetillegg fra måneden etter virkningstidspunktet
        behandling.leggTilBarnetillegg(testdataBarn1, behandling.bidragspliktig!!, medId = true)
        behandling.søknadsbarn.first().varsletHjemmelListe =
            listOf(VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD, varsletFra))

        val vedtak = behandling.fattVedtak()

        assertSoftly(vedtak) {
            // BP mottar barnetillegg, men hjemmelen er ikke varslet ennå
            periodeFor(virkning.plusMonths(2)).skalVæreJustertTilForskuddet(vedtak)
            periodeFor(varsletFra.minusMonths(1)).skalVæreJustertTilForskuddet(vedtak)
            periodeFor(varsletFra).skalVæreHøyereEnnForskuddet(vedtak)
            periodeFor(virkning.plusYears(2)).skalVæreHøyereEnnForskuddet(vedtak)
        }
    }

    @Test
    fun `skal hente varslet hjemmel fra vedtaket når vedtaket konverteres til behandling`() {
        val behandling = opprettBegrensetRevurdering()
        val virkning = YearMonth.from(behandling.virkningstidspunkt)
        val varsletHjemmel = listOf(VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD, virkning.plusMonths(6)))
        behandling.leggTilForskudd(ÅrMånedsperiode(virkning.minusYears(1), null))
        behandling.leggTilBarnetillegg(testdataBarn1, behandling.bidragspliktig!!, medId = true)
        behandling.søknadsbarn.first().varsletHjemmelListe = varsletHjemmel
        val vedtak = behandling.fattVedtak()
        every { vedtakConsumer.hentVedtak(any()) } returns vedtak.tilVedtakDto()

        val behandlingFraVedtak = vedtakService.konverterVedtakTilBehandlingForLesemodus(1)!!

        behandlingFraVedtak.søknadsbarn.first().varsletHjemmelListe shouldBe varsletHjemmel
        behandlingFraVedtak.søknadstype shouldBe behandling.søknadstype
    }

    @Test
    fun `skal hente varslet hjemmel fra vedtaket når varselet ikke endrer bidraget`() {
        val behandling = opprettBegrensetRevurdering()
        val virkning = YearMonth.from(behandling.virkningstidspunkt)
        // Uten barnetillegg og uten evnesprekk har ingen av de varslede hjemlene betydning for bidraget
        val varsletHjemmel =
            listOf(
                VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD, virkning),
                VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_75_ANDRE_LEDD, virkning),
            )
        behandling.leggTilForskudd(ÅrMånedsperiode(virkning.minusYears(1), null))
        behandling.søknadsbarn.first().varsletHjemmelListe = varsletHjemmel
        val vedtak = behandling.fattVedtak()
        every { vedtakConsumer.hentVedtak(any()) } returns vedtak.tilVedtakDto()

        val behandlingFraVedtak = vedtakService.konverterVedtakTilBehandlingForLesemodus(1)!!

        behandlingFraVedtak.søknadsbarn.first().varsletHjemmelListe shouldContainExactlyInAnyOrder varsletHjemmel
    }

    @Test
    fun `skal vurdere forskotteringsloven for hvert barn når søknadene i en forholdsmessig fordeling har ulik type`() {
        val behandling = opprettBegrensetRevurdering(andreBarn = listOf(testdataBarn2))
        val virkning = YearMonth.from(behandling.virkningstidspunkt)
        val (barnBegrensetRevurdering, barnOrdinærSøknad) = behandling.søknadsbarn
        behandling.søknadstype = Behandlingstype.SØKNAD
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
        barnBegrensetRevurdering.forholdsmessigFordeling = behandling.opprettRolleIForholdsmessigFordeling(100, Behandlingstype.BEGRENSET_REVURDERING)
        barnOrdinærSøknad.forholdsmessigFordeling = behandling.opprettRolleIForholdsmessigFordeling(200, Behandlingstype.SØKNAD)
        listOf(barnBegrensetRevurdering, barnOrdinærSøknad).forEach {
            behandling.leggTilGrunnlagBeløpshistorikk(
                Grunnlagsdatatype.BELØPSHISTORIKK_BIDRAG,
                it,
                listOf(opprettStønadPeriodeDto(ÅrMånedsperiode(virkning.minusYears(1), null), beløp = BigDecimal(1000))),
            )
        }

        assertSoftly {
            behandling.erTattOppEtterForskotteringsloven(barnBegrensetRevurdering) shouldBe true
            behandling.erTattOppEtterForskotteringsloven(barnOrdinærSøknad) shouldBe false
            behandling.harBarnTattOppEtterForskotteringsloven() shouldBe true
            // Gebyret vurderes for hver søknad: bare søknaden som er tatt opp etter forskotteringsloven kan gi fritak
            behandling.erTattOppEtterForskotteringslovenMedLøpendeBidrag(søknadsid = 100) shouldBe true
            behandling.erTattOppEtterForskotteringslovenMedLøpendeBidrag(søknadsid = 200) shouldBe false
        }
    }

    @Test
    fun `skal vurdere løpende bidrag mot søkt fra-dato for søknaden når gebyret vurderes i en forholdsmessig fordeling`() {
        val behandling = opprettBegrensetRevurdering(andreBarn = listOf(testdataBarn2))
        val (barnBegrensetRevurdering, barnOrdinærSøknad) = behandling.søknadsbarn
        behandling.søknadstype = Behandlingstype.SØKNAD
        behandling.forholdsmessigFordeling = ForholdsmessigFordeling(erHovedbehandling = true)
        barnBegrensetRevurdering.forholdsmessigFordeling = behandling.opprettRolleIForholdsmessigFordeling(100, Behandlingstype.BEGRENSET_REVURDERING)
        barnOrdinærSøknad.forholdsmessigFordeling = behandling.opprettRolleIForholdsmessigFordeling(200, Behandlingstype.SØKNAD)
        // Den ordinære søknaden gjelder fra to år før den begrensede revurderingen
        val søktFra = YearMonth.from(behandling.søktFomDato)
        barnOrdinærSøknad.forholdsmessigFordeling!!.søknader.first().søknadFomDato = behandling.søktFomDato.minusYears(2)
        // Bidraget for barnet med begrenset revurdering sluttet ett år før den begrensede revurderingen gjelder fra
        behandling.leggTilGrunnlagBeløpshistorikk(
            Grunnlagsdatatype.BELØPSHISTORIKK_BIDRAG,
            barnBegrensetRevurdering,
            listOf(opprettStønadPeriodeDto(ÅrMånedsperiode(søktFra.minusYears(3), søktFra.minusYears(1)), beløp = BigDecimal(1000))),
        )

        behandling.erTattOppEtterForskotteringslovenMedLøpendeBidrag(søknadsid = 100) shouldBe false
    }

    @Test
    fun `skal begrense bidraget til forskuddet for begge barna når forholdsmessig fordeling ikke er varslet`() {
        val behandling = opprettBegrensetRevurdering(inntektBp = BigDecimal(500000), andreBarn = listOf(testdataBarn2))
        val virkning = YearMonth.from(behandling.virkningstidspunkt)
        behandling.søknadsbarn.forEach { behandling.leggTilForskudd(it, ÅrMånedsperiode(virkning.minusYears(1), null)) }

        val vedtak = behandling.fattVedtak()

        assertSoftly(vedtak) {
            periodeFor(virkning.plusYears(2), testdataBarn1).skalVæreJustertTilForskuddet(vedtak)
            periodeFor(virkning.plusYears(2), testdataBarn2).skalVæreJustertTilForskuddet(vedtak)
        }
    }

    @Test
    fun `skal begrense bidraget til forskuddet selv om forholdsmessig fordeling er varslet når BP har evne til forskuddene`() {
        // BP har ikke evne til de beregnede bidragene, men har evne når hvert bidrag er begrenset til forskuddet.
        // Da er det ikke evnesprekk på vedtakstidspunktet, og barnelova § 75 gir ikke hjemmel til å gå over forskuddet.
        val behandling = opprettBegrensetRevurdering(inntektBp = BigDecimal(500000), andreBarn = listOf(testdataBarn2))
        val virkning = YearMonth.from(behandling.virkningstidspunkt)
        behandling.søknadsbarn.forEach {
            behandling.leggTilForskudd(it, ÅrMånedsperiode(virkning.minusYears(1), null))
            it.varsletHjemmelListe = listOf(VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_75_ANDRE_LEDD, virkning))
        }

        val vedtak = behandling.fattVedtak()

        assertSoftly(vedtak) {
            periodeFor(virkning.plusYears(2), testdataBarn1).skalVæreJustertTilForskuddet(vedtak)
            periodeFor(virkning.plusYears(2), testdataBarn2).skalVæreJustertTilForskuddet(vedtak)
        }
    }

    // BP har evne til ca. 8 050 kr. Barna har ulikt forskudd: 1 000 kr og 5 000 kr. Med samværsfradraget er summen av de begrensede
    // bidragene høyere enn evnen, så det er evnesprekk på vedtakstidspunktet.
    private fun opprettBegrensetRevurderingMedEvnesprekk(): Behandling {
        val behandling = opprettBegrensetRevurdering(inntektBp = BigDecimal(500000), andreBarn = listOf(testdataBarn2))
        val virkning = YearMonth.from(behandling.virkningstidspunkt)
        val (barn1, barn2) = behandling.søknadsbarn.sortedBy { it.ident != testdataBarn1.ident }
        behandling.leggTilForskudd(barn1, ÅrMånedsperiode(virkning.minusYears(1), null), beløp = lavtForskudd)
        behandling.leggTilForskudd(barn2, ÅrMånedsperiode(virkning.minusYears(1), null), beløp = BigDecimal("5000"))
        return behandling
    }

    @Test
    fun `skal sette bidraget over forskuddet når BP mangler evne til forskuddene og forholdsmessig fordeling er varslet`() {
        val behandling = opprettBegrensetRevurderingMedEvnesprekk()
        val virkning = YearMonth.from(behandling.virkningstidspunkt)
        behandling.søknadsbarn.forEach {
            it.varsletHjemmelListe = listOf(VarsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_75_ANDRE_LEDD, virkning))
        }

        val vedtak = behandling.fattVedtak()

        // Evnen fordeles etter de beregnede bidragene, og barnet med lavt forskudd får mer enn forskuddet
        assertSoftly(vedtak.periodeFor(YearMonth.now(), testdataBarn1)) {
            resultatkode shouldBe Resultatkode.BEREGNET_BIDRAG.name
            beløp!! shouldBeGreaterThan lavtForskudd
            sluttberegning(vedtak).bidragJustertTilForskuddssats shouldBe false
        }
    }

    @Test
    fun `skal ikke sette bidraget over forskuddet når BP mangler evne til forskuddene og forholdsmessig fordeling ikke er varslet`() {
        val behandling = opprettBegrensetRevurderingMedEvnesprekk()

        val vedtak = behandling.fattVedtak()

        vedtak.periodeFor(YearMonth.now(), testdataBarn1).beløp!! shouldBeLessThanOrEqualTo lavtForskudd
    }

    @Test
    fun `skal ilegge gebyr når det ikke løper bidrag fra før`() {
        val behandling = opprettBegrensetRevurdering()
        val virkning = YearMonth.from(behandling.virkningstidspunkt)
        behandling.bidragspliktig!!.harGebyrsøknad = true
        behandling.leggTilForskudd(ÅrMånedsperiode(virkning.minusYears(1), null))

        val vedtak = behandling.fattVedtak()

        vedtak.gebyrSkyldner().resultatkode shouldBe Resultatkode.GEBYR_ILAGT.name
    }

    @Test
    fun `skal ikke ilegge gebyr når det løper bidrag fra før`() {
        val behandling = opprettBegrensetRevurdering()
        val virkning = YearMonth.from(behandling.virkningstidspunkt)
        behandling.bidragspliktig!!.harGebyrsøknad = true
        behandling.leggTilForskudd(ÅrMånedsperiode(virkning.minusYears(1), null))
        behandling.leggTilLøpendeBidrag(BigDecimal("1000"), virkning.minusYears(1))

        val vedtak = behandling.fattVedtak()

        assertSoftly(vedtak.gebyrSkyldner()) {
            resultatkode shouldBe Resultatkode.GEBYR_FRITATT.name
            beløp shouldBe null
        }
    }

    @Test
    fun `skal i klage bruke bidraget som løp før vedtaket som omgjøres og forskuddet som løper nå`() {
        val behandling = opprettBegrensetRevurdering()
        val virkning = YearMonth.from(behandling.virkningstidspunkt)
        behandling.leggTilForskudd(ÅrMånedsperiode(virkning.minusYears(1), null))
        behandling.leggTilLøpendeBidrag(BigDecimal("1000"), virkning.minusYears(1))
        val vedtakSomOmgjøres = behandling.fattVedtak()
        vedtakSomOmgjøres.periodeFor(virkning).skalVæreJustertTilForskuddet(vedtakSomOmgjøres)

        // Klage på vedtaket: bidraget som løper nå er forskuddet fra vedtaket som omgjøres. Før det vedtaket løp bidraget med 1000.
        // Forskuddet har i mellomtiden stoppet tre måneder etter virkningstidspunktet.
        val søknadsbarn = behandling.søknadsbarn.first()
        behandling.søknadstype = Behandlingstype.KLAGE_BEGRENSET_SATS
        behandling.vedtakstype = Vedtakstype.KLAGE
        søknadsbarn.beregnTil = BeregnTil.OPPRINNELIG_VEDTAKSTIDSPUNKT
        søknadsbarn.opprinneligVirkningstidspunkt = behandling.virkningstidspunkt
        behandling.omgjøringsdetaljer =
            Omgjøringsdetaljer(
                klageMottattdato = LocalDate.now(),
                omgjørVedtakId = 1,
                opprinneligVedtakId = 1,
                opprinneligVirkningstidspunkt = behandling.virkningstidspunkt,
                omgjortVedtakstidspunktListe = mutableSetOf(LocalDateTime.now().minusDays(1)),
            )
        behandling.grunnlag.removeIf { it.type == Grunnlagsdatatype.BELØPSHISTORIKK_BIDRAG || it.type == Grunnlagsdatatype.BELØPSHISTORIKK_FORSKUDD }
        behandling.leggTilForskudd(ÅrMånedsperiode(virkning.minusYears(1), virkning.plusMonths(3)))
        mapOf(true to BigDecimal("1000"), false to forskudd).forEach { (fraVedtakSomSkalOmgjøres, beløp) ->
            behandling.grunnlag.add(
                Grunnlag(
                    type = Grunnlagsdatatype.BELØPSHISTORIKK_BIDRAG,
                    rolle = behandling.bidragspliktig!!,
                    behandling = behandling,
                    innhentet = LocalDateTime.now(),
                    aktiv = LocalDateTime.now(),
                    gjelder = søknadsbarn.ident,
                    grunnlagFraVedtakSomSkalOmgjøres = fraVedtakSomSkalOmgjøres,
                    data = commonObjectmapper.writeValueAsString(
                        opprettStønadDto(
                            stønadstype = Stønadstype.BIDRAG,
                            periodeListe = listOf(opprettStønadPeriodeDto(ÅrMånedsperiode(virkning.minusYears(1), null), beløp = beløp)),
                        ),
                    ),
                ),
            )
        }
        every { vedtakConsumer.hentVedtak(any()) } returns vedtakSomOmgjøres.tilVedtakDto()
        // Sammenstillingen med etterfølgende vedtak er ikke del av testen. Klageberegningen går uendret videre som omgjøringsvedtak og endelig vedtak.
        every { klageOrkestratorV2.utførOmgjøringEndelig(any(), any(), any(), any()) } answers {
            val klageberegning = firstArg<BeregnetBarnebidragResultat>()
            listOf(
                ResultatVedtak(klageberegning, delvedtak = true, omgjøringsvedtak = true, beregnet = true, vedtakstype = Vedtakstype.KLAGE),
                ResultatVedtak(klageberegning, beregnet = true, vedtakstype = Vedtakstype.KLAGE),
            )
        }
        val klagevedtak = mutableListOf<OpprettVedtakRequestDto>()
        every { vedtakConsumer.fatteVedtak(capture(klagevedtak)) } returns OpprettVedtakResponseDto(2, emptyList())

        vedtakService.fatteVedtak(behandling.id!!, FatteVedtakRequestDto(innkrevingUtsattAntallDager = 3))

        assertSoftly(klagevedtak.single()) {
            periodeFor(virkning).skalVæreJustertTilForskuddet(this)
            // Uten forskudd løper bidraget som før vedtaket som omgjøres, ikke bidraget som løper nå
            periodeFor(virkning.plusMonths(4)).skalVæreUendretBidrag(BigDecimal("1000"))
        }
    }

    private fun opprettBegrensetRevurdering(
        inntektBp: BigDecimal = BigDecimal(10000000),
        andreBarn: List<TestDataPerson> = emptyList(),
    ): Behandling {
        stubPersonConsumer()
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(true, typeBehandling = TypeBehandling.BIDRAG, andreBarn = andreBarn)
        behandling.søknadstype = Behandlingstype.BEGRENSET_REVURDERING
        behandling.inntekter =
            mutableSetOf(
                opprettInntekt(
                    datoFom = YearMonth.from(behandling.virkningstidspunkt),
                    datoTom = null,
                    beløp = inntektBp,
                    kilde = Kilde.MANUELL,
                    type = Inntektsrapportering.LØNN_MANUELT_BEREGNET,
                    gjelderRolle = behandling.bidragspliktig!!,
                    behandling = behandling,
                ),
                opprettInntekt(
                    datoFom = YearMonth.from(behandling.virkningstidspunkt),
                    datoTom = null,
                    beløp = BigDecimal(10000),
                    kilde = Kilde.MANUELL,
                    type = Inntektsrapportering.LØNN_MANUELT_BEREGNET,
                    gjelderRolle = behandling.bidragsmottaker!!,
                    behandling = behandling,
                ),
            )
        behandling.leggTilSamvær(ÅrMånedsperiode(behandling.virkningstidspunkt!!, null), medId = true)
        andreBarn.forEach { behandling.leggTilSamvær(ÅrMånedsperiode(behandling.virkningstidspunkt!!, null), barn = it, medId = true) }
        behandling.søknadsbarn.drop(1).forEach {
            it.stønadstype = behandling.stonadstype
            behandling.leggTilNotat("Samvær", NotatType.SAMVÆR, it)
            behandling.leggTilNotat("Underhold barn", NotatType.UNDERHOLDSKOSTNAD, it)
        }
        behandling.leggTilNotat("Inntekt", NotatType.INNTEKT, behandling.bidragsmottaker)
        behandling.leggTilNotat("Virkningstidspunkt", NotatType.VIRKNINGSTIDSPUNKT)
        behandling.leggTilNotat("Boforhold", NotatType.BOFORHOLD)
        behandling.leggTilNotat("Samvær", NotatType.SAMVÆR, behandling.søknadsbarn.first())
        behandling.leggTilNotat("Underhold barn", NotatType.UNDERHOLDSKOSTNAD, behandling.søknadsbarn.first())
        behandling.leggTilNotat("Underhold andre barn", NotatType.UNDERHOLDSKOSTNAD, behandling.bidragsmottaker)
        behandling.grunnlag =
            opprettAlleAktiveGrunnlagFraFil(
                behandling,
                erstattVariablerITestFil("grunnlagresponse_bp_bm"),
            )
        every { behandlingService.hentBehandlingById(any()) } returns behandling
        every { sakConsumer.hentSak(any()) } returns opprettSakForBehandling(behandling)
        return behandling
    }

    private fun Behandling.leggTilForskudd(vararg perioder: ÅrMånedsperiode) = leggTilForskudd(søknadsbarn.first(), *perioder)

    private fun Behandling.leggTilForskudd(barn: Rolle, vararg perioder: ÅrMånedsperiode, beløp: BigDecimal = forskudd) = leggTilGrunnlagBeløpshistorikk(
        Grunnlagsdatatype.BELØPSHISTORIKK_FORSKUDD,
        barn,
        perioder.map { opprettStønadPeriodeDto(it, beløp = beløp) },
    )

    private fun Behandling.leggTilLøpendeBidrag(beløp: BigDecimal, fra: YearMonth) = leggTilGrunnlagBeløpshistorikk(
        Grunnlagsdatatype.BELØPSHISTORIKK_BIDRAG,
        søknadsbarn.first(),
        listOf(opprettStønadPeriodeDto(ÅrMånedsperiode(fra, null), beløp = beløp)),
    )

    private fun Behandling.fattVedtak(): OpprettVedtakRequestDto {
        val opprettVedtakSlot = slot<OpprettVedtakRequestDto>()
        every { vedtakConsumer.fatteVedtak(capture(opprettVedtakSlot)) } returns OpprettVedtakResponseDto(1, emptyList())

        vedtakService.fatteVedtak(id!!, FatteVedtakRequestDto(innkrevingUtsattAntallDager = 3))

        val vedtak = opprettVedtakSlot.captured
        vedtak.stønadsendringListe shouldHaveSize søknadsbarn.size
        return vedtak
    }

    private fun OpprettVedtakRequestDto.periodeFor(måned: YearMonth, barn: TestDataPerson = testdataBarn1): OpprettPeriodeRequestDto = stønadsendringListe
        .first { it.kravhaver.verdi == barn.ident }
        .periodeListe
        .first { !måned.isBefore(it.periode.fom) && (it.periode.til == null || måned.isBefore(it.periode.til)) }

    private fun OpprettVedtakRequestDto.gebyrSkyldner() = engangsbeløpListe.first { it.type == Engangsbeløptype.GEBYR_SKYLDNER }

    private fun OpprettPeriodeRequestDto.skalVæreUendretBidrag(løpendeBidrag: BigDecimal?) {
        resultatkode shouldBe Resultatkode.UENDRET_BIDRAG.name
        beløp?.setScale(0) shouldBe løpendeBidrag
    }

    private fun OpprettPeriodeRequestDto.skalVæreJustertTilForskuddet(vedtak: OpprettVedtakRequestDto) {
        beløp?.setScale(0) shouldBe forskudd
        sluttberegning(vedtak).bidragJustertTilForskuddssats shouldBe true
        // Detaljene som vises i skjermbildet og i notatet
        val detaljer = vedtak.tilVedtakDto().grunnlagListe.byggSluttberegningV2(grunnlagReferanseListe)!!
        detaljer.bidragJustertTilForskuddssats shouldBe true
        detaljer.løpendeForskudd?.setScale(0) shouldBe forskudd
        detaljer.bruttoBidragEtterBegrensetRevurdering shouldBeGreaterThanOrEqualTo forskudd
    }

    private fun OpprettPeriodeRequestDto.skalVæreHøyereEnnForskuddet(vedtak: OpprettVedtakRequestDto) {
        resultatkode shouldBe Resultatkode.BEREGNET_BIDRAG.name
        beløp!! shouldBeGreaterThan forskudd
        sluttberegning(vedtak).bidragJustertTilForskuddssats shouldBe false
    }

    private fun OpprettPeriodeRequestDto.sluttberegning(vedtak: OpprettVedtakRequestDto) = vedtak.grunnlagListe
        .finnGrunnlagSomErReferertFraGrunnlagsreferanseListe(Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG, grunnlagReferanseListe)
        .first()
        .innholdTilObjekt<SluttberegningBarnebidragV2>()
}
