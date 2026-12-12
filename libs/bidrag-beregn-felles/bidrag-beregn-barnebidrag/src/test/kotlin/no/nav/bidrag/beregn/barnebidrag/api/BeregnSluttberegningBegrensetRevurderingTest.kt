package no.nav.bidrag.beregn.barnebidrag.api

import io.kotest.assertions.assertSoftly
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import no.nav.bidrag.beregn.barnebidrag.felles.FellesTest
import no.nav.bidrag.beregn.barnebidrag.service.beregning.BeregnEndeligBidragServiceV2
import no.nav.bidrag.domene.enums.behandling.HjemmelEgetTiltak
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.rolle.SøktAvType
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.beregning.felles.BeregnGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.BeløpshistorikkGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.BeløpshistorikkPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningNettoBarnetillegg
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.SluttberegningBarnebidragV2
import no.nav.bidrag.transport.behandling.felles.grunnlag.SøknadGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.VarsletHjemmelGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.filtrerOgKonverterBasertPåEgenReferanse
import no.nav.bidrag.transport.felles.commonObjectmapper
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/**
 * Sluttberegning for en begrenset revurdering, der hjemmelen til å endre bidraget avgjøres per periode.
 * Uten begrensning gir grunnlaget et bidrag på 2200 i alle perioder.
 */
internal class BeregnSluttberegningBegrensetRevurderingTest : FellesTest() {

    private val beregningsperiode = ÅrMånedsperiode(YearMonth.of(2024, 8), YearMonth.of(2025, 1))

    @Test
    fun `skal ikke begrense bidraget når søknaden ikke er begrenset revurdering`() {
        val resultat = beregn(søknad(begrensetRevurdering = false), beløpshistorikkForskudd(), beløpshistorikkBidrag())

        resultat shouldHaveSize 1
        assertSoftly(resultat.single()) {
            resultatBeløp shouldBe BigDecimal(2200)
            bidragJustertTilForskuddssats shouldBe false
            uendretBidrag shouldBe false
            løpendeForskudd shouldBe null
        }
    }

    @Test
    fun `skal avgjøre hjemmel per periode når forskudd er eneste hjemmel`() {
        val resultat = beregn(søknad(begrensetRevurdering = true), beløpshistorikkForskudd(), beløpshistorikkBidrag())

        assertSoftly {
            // Forskudd 2000 og løpende bidrag 1000: bidraget reduseres til forskuddet
            resultat.iMåned(2024, 8).resultatBeløp shouldBe BigDecimal(2000)
            resultat.iMåned(2024, 8).bidragJustertTilForskuddssats shouldBe true
            resultat.iMåned(2024, 9).resultatBeløp shouldBe BigDecimal(2000)

            // Ikke forskudd: løpende bidrag videreføres
            resultat.iMåned(2024, 10).resultatBeløp shouldBe BigDecimal(1000)
            resultat.iMåned(2024, 10).uendretBidrag shouldBe true

            // Forskudd 2000 og løpende bidrag 2100: løpende bidrag er høyere enn forskuddet og videreføres
            resultat.iMåned(2024, 11).resultatBeløp shouldBe BigDecimal(2100)
            resultat.iMåned(2024, 11).uendretBidrag shouldBe true

            // Forskudd 2500 og løpende bidrag 2100: beregnet bidrag er under forskuddet
            resultat.iMåned(2024, 12).resultatBeløp shouldBe BigDecimal(2200)
            resultat.iMåned(2024, 12).bidragJustertTilForskuddssats shouldBe false
            resultat.iMåned(2024, 12).uendretBidrag shouldBe false
            resultat.iMåned(2024, 12).løpendeForskudd shouldBe BigDecimal(2500)
        }
    }

    @Test
    fun `skal ikke begrense bidraget fra måneden det er varslet om barnetillegg og BP mottar barnetillegg`() {
        val resultat = beregn(
            søknad(begrensetRevurdering = true),
            beløpshistorikkForskudd(),
            beløpshistorikkBidrag(),
            barnetilleggBP(),
            varsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD, gjelderFra = YearMonth.of(2024, 10)),
        )

        assertSoftly {
            // Før hjemmelen gjelder er forskuddet eneste hjemmel
            resultat.iMåned(2024, 9).resultatBeløp shouldBe BigDecimal(2000)
            resultat.iMåned(2024, 9).bidragJustertTilForskuddssats shouldBe true

            listOf(10, 11, 12).forEach { måned ->
                resultat.iMåned(2024, måned).resultatBeløp shouldBe BigDecimal(2200)
                resultat.iMåned(2024, måned).bidragJustertTilForskuddssats shouldBe false
                resultat.iMåned(2024, måned).uendretBidrag shouldBe false
            }
        }
    }

    @Test
    fun `varslet hjemmel for barnetillegg skal ikke gjelde når BP ikke mottar barnetillegg`() {
        val resultat = beregn(
            søknad(begrensetRevurdering = true),
            beløpshistorikkForskudd(),
            beløpshistorikkBidrag(),
            varsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD, gjelderFra = YearMonth.of(2024, 8)),
        )

        assertSoftly {
            resultat.iMåned(2024, 8).bidragJustertTilForskuddssats shouldBe true
            resultat.iMåned(2024, 10).uendretBidrag shouldBe true
        }
    }

    @Test
    fun `alle refererte grunnlag skal være med i resultatet`() {
        val request = request(
            søknad(begrensetRevurdering = true),
            beløpshistorikkForskudd(),
            beløpshistorikkBidrag(),
            barnetilleggBP(),
            varsletHjemmel(HjemmelEgetTiltak.BARNELOVA_PARAGRAF_70_SJETTE_LEDD, gjelderFra = YearMonth.of(2024, 10)),
        )

        val resultat = BeregnEndeligBidragServiceV2.sluttberegningBarnebidrag(request)

        hentAlleReferanser(resultat) shouldContainAll hentAlleRefererteReferanser(resultat)
    }

    private fun beregn(vararg ekstraGrunnlag: GrunnlagDto): List<SluttberegningBarnebidragV2> = BeregnEndeligBidragServiceV2
        .sluttberegningBarnebidrag(request(*ekstraGrunnlag))
        .filtrerOgKonverterBasertPåEgenReferanse<SluttberegningBarnebidragV2>(Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG)
        .map { it.innhold }

    private fun request(vararg ekstraGrunnlag: GrunnlagDto): BeregnGrunnlag = lesFilOgByggRequest("src/test/resources/testfiler/endeligbidrag/sluttberegningbarnebidrag_eksempel1.json")
        .let { it.copy(periode = beregningsperiode, grunnlagListe = it.grunnlagListe + ekstraGrunnlag) }

    private fun List<SluttberegningBarnebidragV2>.iMåned(år: Int, måned: Int): SluttberegningBarnebidragV2 = YearMonth.of(år, måned).let { årMåned ->
        single { !it.periode.fom.isAfter(årMåned) && (it.periode.til == null || it.periode.til!!.isAfter(årMåned)) }
    }

    private fun søknad(begrensetRevurdering: Boolean) = grunnlag(
        referanse = "søknad",
        type = Grunnlagstype.SØKNAD,
        innhold = SøknadGrunnlag(
            mottattDato = LocalDate.of(2024, 8, 1),
            søktFraDato = LocalDate.of(2024, 8, 1),
            søktAv = SøktAvType.NAV_BIDRAG,
            begrensetRevurdering = begrensetRevurdering,
            egetTiltak = begrensetRevurdering,
        ),
    )

    private fun beløpshistorikkForskudd() = grunnlag(
        referanse = "beløpshistorikk_forskudd",
        type = Grunnlagstype.BELØPSHISTORIKK_FORSKUDD,
        innhold = BeløpshistorikkGrunnlag(
            beløpshistorikk = listOf(
                beløpshistorikkPeriode(fom = YearMonth.of(2024, 1), til = YearMonth.of(2024, 10), beløp = 2000),
                beløpshistorikkPeriode(fom = YearMonth.of(2024, 11), til = YearMonth.of(2024, 12), beløp = 2000),
                beløpshistorikkPeriode(fom = YearMonth.of(2024, 12), til = null, beløp = 2500),
            ),
        ),
    )

    private fun beløpshistorikkBidrag() = grunnlag(
        referanse = "beløpshistorikk_bidrag",
        type = Grunnlagstype.BELØPSHISTORIKK_BIDRAG,
        innhold = BeløpshistorikkGrunnlag(
            beløpshistorikk = listOf(
                beløpshistorikkPeriode(fom = YearMonth.of(2024, 1), til = YearMonth.of(2024, 11), beløp = 1000),
                beløpshistorikkPeriode(fom = YearMonth.of(2024, 11), til = null, beløp = 2100),
            ),
        ),
    )

    private fun beløpshistorikkPeriode(fom: YearMonth, til: YearMonth?, beløp: Int) = BeløpshistorikkPeriode(periode = ÅrMånedsperiode(fom, til), beløp = BigDecimal(beløp), valutakode = "NOK")

    private fun barnetilleggBP() = grunnlag(
        referanse = "delberegning_netto_barnetillegg_bp",
        type = Grunnlagstype.DELBEREGNING_NETTO_BARNETILLEGG,
        innhold = DelberegningNettoBarnetillegg(
            periode = ÅrMånedsperiode(YearMonth.of(2024, 8), null),
            summertBruttoBarnetillegg = BigDecimal(500),
            summertNettoBarnetillegg = BigDecimal(400),
            barnetilleggTypeListe = emptyList(),
        ),
        gjelderReferanse = "Person_Bidragspliktig",
    )

    private fun varsletHjemmel(hjemmel: HjemmelEgetTiltak, gjelderFra: YearMonth) = grunnlag(
        referanse = "varslet_hjemmel_${hjemmel.name}",
        type = Grunnlagstype.VARSLET_HJEMMEL,
        innhold = VarsletHjemmelGrunnlag(hjemmel = hjemmel, gjelderFra = gjelderFra),
    )

    private fun grunnlag(referanse: String, type: Grunnlagstype, innhold: Any, gjelderReferanse: String? = null) = GrunnlagDto(
        referanse = referanse,
        type = type,
        innhold = commonObjectmapper.valueToTree(innhold),
        gjelderReferanse = gjelderReferanse,
        gjelderBarnReferanse = "Person_Søknadsbarn",
    )
}
