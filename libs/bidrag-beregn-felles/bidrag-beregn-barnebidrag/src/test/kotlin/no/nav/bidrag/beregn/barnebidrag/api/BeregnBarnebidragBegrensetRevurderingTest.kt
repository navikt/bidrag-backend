package no.nav.bidrag.beregn.barnebidrag.api

import io.kotest.assertions.assertSoftly
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.mockk.mockkObject
import no.nav.bidrag.beregn.barnebidrag.felles.FellesTest
import no.nav.bidrag.beregn.barnebidrag.service.beregning.BeregnBarnebidragService
import no.nav.bidrag.beregn.barnebidrag.unleash.BarnebidragUnleashFeatures
import no.nav.bidrag.beregn.barnebidrag.unleash.disableUnleashFeature
import no.nav.bidrag.beregn.barnebidrag.unleash.enableUnleashFeature
import no.nav.bidrag.commons.unleash.UnleashFeaturesProvider
import no.nav.bidrag.commons.web.mock.stubSjablonProvider
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.rolle.SøktAvType
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BeregnetBarnebidragResultatV2
import no.nav.bidrag.transport.behandling.beregning.felles.BeregnGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.BeløpshistorikkGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.BeløpshistorikkPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningEndringSjekkGrense
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagInnhold
import no.nav.bidrag.transport.behandling.felles.grunnlag.SluttberegningBarnebidragV2
import no.nav.bidrag.transport.behandling.felles.grunnlag.SøknadGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.filtrerOgKonverterBasertPåEgenReferanse
import no.nav.bidrag.transport.felles.commonObjectmapper
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/**
 * Komplett beregning av en begrenset revurdering, med reduksjon til forskuddet før sjekken mot minimumsgrensen for endring ("12%-regelen").
 * Testfilene gir et løpende bidrag på 2000 og et beregnet bidrag godt over det, eller et løpende bidrag på 5000 og et beregnet bidrag like under.
 */
internal class BeregnBarnebidragBegrensetRevurderingTest : FellesTest() {

    private val beregningsperiode = ÅrMånedsperiode(fom = YearMonth.parse("2024-08"), til = YearMonth.parse("2025-03"))
    private val beregnetOverLøpendeBidrag2000 = "barnebidragV2_endringSjekkGrense_overGrense.json"
    private val beregnetLikeUnderLøpendeBidrag5000 = "barnebidragV2_endringSjekkGrense_underGrense.json"

    private val api = BeregnBarnebidragService()

    @BeforeEach
    fun initMock() {
        stubSjablonProvider()
        mockkObject(UnleashFeaturesProvider)
        disableUnleashFeature(BarnebidragUnleashFeatures.BIDRAG_BEREGNING_FRA_FØRSTE_PERIODE_OVER_TOLV_PROSENT)
    }

    @Test
    fun `skal redusere bidraget til forskuddet når endringen fra løpende bidrag er over grensen`() {
        val resultat = beregn(beregnetOverLøpendeBidrag2000, løpendeForskudd = 3000)

        assertSoftly {
            resultat.sluttberegning().first().bidragJustertTilForskuddssats shouldBe true
            resultat.endringErOverGrense() shouldBe true
            resultat.endeligBeløp() shouldBe BigDecimal(3000)
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `skal videreføre løpende bidrag når bidraget redusert til forskuddet er under grensen for endring`(periodisertGrensevurdering: Boolean) {
        if (periodisertGrensevurdering) {
            enableUnleashFeature(BarnebidragUnleashFeatures.BIDRAG_BEREGNING_FRA_FØRSTE_PERIODE_OVER_TOLV_PROSENT)
        }

        // Forskuddet på 2100 er 5 % høyere enn løpende bidrag på 2000
        val resultat = beregn(beregnetOverLøpendeBidrag2000, løpendeForskudd = 2100)

        assertSoftly {
            resultat.sluttberegning().first().bidragJustertTilForskuddssats shouldBe true
            resultat.sluttberegning().first().resultatBeløp shouldBe BigDecimal(2100)
            resultat.endringErOverGrense() shouldBe false
            resultat.endeligBeløp() shouldBe BigDecimal(2000)
        }
    }

    @Test
    fun `skal sjekke beregnet bidrag under forskuddet mot grensen for endring`() {
        val resultat = beregn(beregnetLikeUnderLøpendeBidrag5000, løpendeForskudd = 6000)

        assertSoftly {
            resultat.sluttberegning().first().bidragJustertTilForskuddssats shouldBe false
            resultat.sluttberegning().first().uendretBidrag shouldBe false
            resultat.endringErOverGrense() shouldBe false
            resultat.endeligBeløp() shouldBe BigDecimal(5000)
        }
    }

    @Test
    fun `skal videreføre løpende bidrag når det ikke løper forskudd`() {
        val resultat = beregn(beregnetOverLøpendeBidrag2000, løpendeForskudd = null)

        assertSoftly {
            resultat.sluttberegning().forEach { it.uendretBidrag shouldBe true }
            resultat.endeligBeløp() shouldBe BigDecimal(2000)
        }
    }

    @Test
    fun `eget tiltak som ikke er begrenset revurdering skal fortsatt ikke sjekkes mot grensen for endring`() {
        val resultat = beregn(beregnetOverLøpendeBidrag2000, løpendeForskudd = 2100, begrensetRevurdering = false)

        assertSoftly {
            resultat.grunnlag<DelberegningEndringSjekkGrense>(Grunnlagstype.DELBEREGNING_ENDRING_SJEKK_GRENSE).shouldBeEmpty()
            resultat.sluttberegning().first().bidragJustertTilForskuddssats shouldBe false
            resultat.endeligBeløp()!! shouldBeGreaterThan BigDecimal(2100)
        }
    }

    private fun beregn(filnavn: String, løpendeForskudd: Int?, begrensetRevurdering: Boolean = true): BeregnetBarnebidragResultatV2 {
        val request: List<BeregnGrunnlag> = lesFilOgByggRequestGenerisk("src/test/resources/testfiler/barnebidrag/$filnavn")
        val ekstraGrunnlag = listOfNotNull(søknad(begrensetRevurdering), løpendeForskudd?.let { beløpshistorikkForskudd(it) })

        return api.beregnBarnebidragV2(
            beregningsperiode = beregningsperiode,
            grunnlagSøknadsbarnListe = request.map { barn ->
                barn.copy(grunnlagListe = barn.grunnlagListe.filterNot { it.type == Grunnlagstype.SØKNAD } + ekstraGrunnlag)
            },
        ).single()
    }

    private fun BeregnetBarnebidragResultatV2.endeligBeløp() = beregnetBarnebidragResultat.beregnetBarnebidragPeriodeListe.first().resultat.beløp

    private fun BeregnetBarnebidragResultatV2.sluttberegning() = grunnlag<SluttberegningBarnebidragV2>(Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG)

    // Med periodisert grensevurdering finnes det ett resultat per periode
    private fun BeregnetBarnebidragResultatV2.endringErOverGrense() = grunnlag<DelberegningEndringSjekkGrense>(Grunnlagstype.DELBEREGNING_ENDRING_SJEKK_GRENSE)
        .also { it.isNotEmpty() shouldBe true }
        .any { it.endringErOverGrense }

    private inline fun <reified T : GrunnlagInnhold> BeregnetBarnebidragResultatV2.grunnlag(type: Grunnlagstype): List<T> = beregnetBarnebidragResultat.grunnlagListe
        .filtrerOgKonverterBasertPåEgenReferanse<T>(type)
        .map { it.innhold }

    private fun søknad(begrensetRevurdering: Boolean) = grunnlag(
        referanse = "søknad_eget_tiltak",
        type = Grunnlagstype.SØKNAD,
        innhold = SøknadGrunnlag(
            mottattDato = LocalDate.of(2024, 9, 1),
            søktFraDato = LocalDate.of(2024, 8, 1),
            søktAv = SøktAvType.NAV_BIDRAG,
            begrensetRevurdering = begrensetRevurdering,
            egetTiltak = true,
        ),
    )

    private fun beløpshistorikkForskudd(beløp: Int) = grunnlag(
        referanse = "beløpshistorikk_forskudd",
        type = Grunnlagstype.BELØPSHISTORIKK_FORSKUDD,
        innhold = BeløpshistorikkGrunnlag(
            beløpshistorikk = listOf(
                BeløpshistorikkPeriode(periode = ÅrMånedsperiode(YearMonth.of(2024, 1), null), beløp = BigDecimal(beløp), valutakode = "NOK"),
            ),
        ),
    )

    private fun grunnlag(referanse: String, type: Grunnlagstype, innhold: Any) = GrunnlagDto(
        referanse = referanse,
        type = type,
        innhold = commonObjectmapper.valueToTree(innhold),
        gjelderBarnReferanse = "Person_Søknadsbarn",
    )
}
