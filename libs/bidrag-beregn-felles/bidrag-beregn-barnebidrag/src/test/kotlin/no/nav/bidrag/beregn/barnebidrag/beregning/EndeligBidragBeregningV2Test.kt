package no.nav.bidrag.beregn.barnebidrag.beregning

import io.kotest.assertions.assertSoftly
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import no.nav.bidrag.beregn.barnebidrag.bo.AndelAvBidragsevneBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.AndelAvBidragsevneDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BarnetilleggDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BegrensetRevurderingBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragJustertForBPBarnetilleggBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragJustertForBPBarnetilleggDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragTilFordelingLøpendeBidragBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BidragspliktigesAndelDeltBostedDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.BpAndelUnderholdskostnadDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.Evne25ProsentAvInntektDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.LøpendeBidragTilFordelingBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SamværsfradragDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SluttberegningBarnebidragV2BeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SumBidragTilFordelingDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.SøknadsbarnetBorHosBpGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.UnderholdskostnadDelberegningBeregningGrunnlag
import no.nav.bidrag.beregn.barnebidrag.bo.ValutakursGrunnlagTilBeregning
import no.nav.bidrag.domene.enums.sak.Sakskategori
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.ValutaPar
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.time.YearMonth

class EndeligBidragBeregningV2Test {

    @Nested
    inner class ValutaIEvnevurderingen {

        @Test
        fun `skal bevare eurobeløpet og legge samværsfradraget til i riktig valuta`() {
            val grunnlag = valutagrunnlag().copy(
                samværsfradragBeregningGrunnlag = SamværsfradragDelberegningBeregningGrunnlag("samvær", BigDecimal("600")),
            )

            val resultat = EndeligBidragBeregningV2.beregnBidragTilFordelingLøpendeBidrag(grunnlag)

            assertSoftly {
                resultat.valutakode shouldBe Valutakode.EUR
                resultat.bidragTilFordeling shouldBe BigDecimal("1100.00")
                resultat.bidragTilFordelingNOK shouldBe BigDecimal("6600.00")
                resultat.samværsfradrag shouldBe BigDecimal("100.00")
                resultat.grunnlagsreferanseListe shouldBe listOf("løpende", "samvær", "kurs")
                grunnlag.løpendeBidragBeregningGrunnlag.løpendeBidrag.løpendeBeløp shouldBe BigDecimal("1000")
            }
        }

        @ParameterizedTest
        @ValueSource(strings = ["6", "12"])
        fun `skal vurdere evnen mot eurobidraget i NOK`(kurs: String) {
            val løpendeBidrag = EndeligBidragBeregningV2.beregnBidragTilFordelingLøpendeBidrag(valutagrunnlag(kurs))
            val grunnlag = AndelAvBidragsevneBeregningGrunnlag(
                evne25ProsentAvInntektBeregningGrunnlag = Evne25ProsentAvInntektDelberegningBeregningGrunnlag(
                    "evne",
                    BigDecimal("10000"),
                ),
                sumBidragTilFordelingBeregningGrunnlag = SumBidragTilFordelingDelberegningBeregningGrunnlag(
                    referanse = "sum",
                    sumBidragTilFordeling = BigDecimal("4000") + løpendeBidrag.bidragTilFordelingNOK,
                    sumPrioriterteBidragTilFordeling = løpendeBidrag.bidragTilFordelingNOK,
                ),
                bidragTilFordelingBeregningGrunnlag = BidragTilFordelingDelberegningBeregningGrunnlag("søknadsbarn", BigDecimal("4000")),
            )

            val resultat = EndeligBidragBeregningV2.beregnAndelAvBidragsevne(grunnlag)

            assertSoftly {
                resultat.harBPFullEvne shouldBe (kurs == "6")
                resultat.bidragEtterFordeling shouldBe if (kurs == "6") BigDecimal("4000.00") else BigDecimal("0.00")
                løpendeBidrag.bidragTilFordeling shouldBe BigDecimal("1000.00")
            }
        }

        @Test
        fun `skal bruke NOK uten kurs også for utlandssak`() {
            val eurogrunnlag = valutagrunnlag()
            val grunnlag = eurogrunnlag.copy(
                løpendeBidragBeregningGrunnlag = eurogrunnlag.løpendeBidragBeregningGrunnlag.copy(
                    løpendeBidrag = eurogrunnlag.løpendeBidragBeregningGrunnlag.løpendeBidrag.copy(valutakode = Valutakode.NOK),
                ),
                valutakursBeregningGrunnlag = null,
            )

            val resultat = EndeligBidragBeregningV2.beregnBidragTilFordelingLøpendeBidrag(grunnlag)

            resultat.bidragTilFordelingNOK shouldBe BigDecimal("1000.00")
            resultat.grunnlagsreferanseListe shouldBe listOf("løpende")
        }

        @Test
        fun `skal avvise eurobidrag uten kursgrunnlag`() {
            val grunnlag = valutagrunnlag().copy(valutakursBeregningGrunnlag = null)

            shouldThrow<IllegalArgumentException> {
                EndeligBidragBeregningV2.beregnBidragTilFordelingLøpendeBidrag(grunnlag)
            }
        }

        private fun valutagrunnlag(kurs: String = "6") = BidragTilFordelingLøpendeBidragBeregningGrunnlag(
            løpendeBidragBeregningGrunnlag = LøpendeBidragTilFordelingBeregningGrunnlag(
                referanse = "løpende",
                løpendeBidrag = LøpendeBidragPeriode(
                    periode = ÅrMånedsperiode(YearMonth.of(2020, 8), YearMonth.of(2020, 9)),
                    saksnummer = Saksnummer("1"),
                    stønadstype = Stønadstype.BIDRAG,
                    løpendeBeløp = BigDecimal("1000"),
                    valutakode = Valutakode.EUR,
                    beregnetBeløp = BigDecimal("1000"),
                    faktiskBeløp = BigDecimal("1000"),
                    sakskategori = Sakskategori.UTLAND,
                ),
            ),
            samværsfradragBeregningGrunnlag = null,
            valutakursBeregningGrunnlag = ValutakursGrunnlagTilBeregning(
                referanse = "kurs",
                periode = ÅrMånedsperiode("2020-07", "2021-01"),
                valutakursListe = listOf(
                    ValutaPar(Valutakode.EUR, Valutakode.NOK, BigDecimal(kurs)),
                    ValutaPar(Valutakode.NOK, Valutakode.EUR, BigDecimal.ONE.divide(BigDecimal(kurs), 10, java.math.RoundingMode.HALF_UP)),
                ),
            ),
        )
    }

    @Nested
    inner class AndelAvBidragsevne {

        @Test
        fun `barn med avslag skal ikke gi evnesprekk selv om andre barn har bidrag`() {
            val resultat = EndeligBidragBeregningV2.beregnAndelAvBidragsevne(
                andelAvBidragsevneGrunnlag(bidragTilFordeling = null, sumBidragTilFordeling = BigDecimal(5000), evne = BigDecimal(3000)),
            )

            resultat.harBPFullEvne shouldBe true
            resultat.bidragEtterFordeling.signum() shouldBe 0
        }

        @Test
        fun `barn med bidrag til fordeling lik 0 skal gi evnesprekk når evnen ikke dekker summen for alle barna`() {
            val resultat = EndeligBidragBeregningV2.beregnAndelAvBidragsevne(
                andelAvBidragsevneGrunnlag(bidragTilFordeling = BigDecimal.ZERO, sumBidragTilFordeling = BigDecimal(5000), evne = BigDecimal.ZERO),
            )

            resultat.harBPFullEvne shouldBe false
        }

        @Test
        fun `barn med bidrag til fordeling lik 0 skal ikke gi evnesprekk når evnen dekker summen for alle barna`() {
            val resultat = EndeligBidragBeregningV2.beregnAndelAvBidragsevne(
                andelAvBidragsevneGrunnlag(bidragTilFordeling = BigDecimal.ZERO, sumBidragTilFordeling = BigDecimal(5000), evne = BigDecimal(9000)),
            )

            resultat.harBPFullEvne shouldBe true
            resultat.bidragEtterFordeling.signum() shouldBe 0
        }

        @Test
        fun `barn med bidrag til fordeling høyere enn andel av evne skal gi evnesprekk`() {
            val resultat = EndeligBidragBeregningV2.beregnAndelAvBidragsevne(
                andelAvBidragsevneGrunnlag(bidragTilFordeling = BigDecimal(4000), sumBidragTilFordeling = BigDecimal(8000), evne = BigDecimal(6000)),
            )

            resultat.harBPFullEvne shouldBe false
        }

        @Test
        fun `barn med bidrag til fordeling innenfor andel av evne skal ikke gi evnesprekk`() {
            val resultat = EndeligBidragBeregningV2.beregnAndelAvBidragsevne(
                andelAvBidragsevneGrunnlag(bidragTilFordeling = BigDecimal(4000), sumBidragTilFordeling = BigDecimal(8000), evne = BigDecimal(9000)),
            )

            resultat.harBPFullEvne shouldBe true
        }
    }

    @Nested
    inner class BidragJustertForNettoBarnetilleggBM {

        @ParameterizedTest(name = "nettoBarnetilleggBM = {0}")
        @NullSource
        @ValueSource(strings = ["0"])
        fun `skal ikke være justert for barnetillegg BM når BM ikke har barnetillegg og U er 0`(nettoBarnetilleggBM: String?) {
            val resultat = EndeligBidragBeregningV2.beregnBidragTilFordeling(
                bidragTilFordelingGrunnlag(
                    underholdskostnad = BigDecimal.ZERO,
                    bpAndel = BigDecimal.ZERO,
                    nettoBarnetilleggBM = nettoBarnetilleggBM?.let { BigDecimal(it) },
                ),
            )

            resultat.erBidragJustertForNettoBarnetilleggBM shouldBe false
        }

        @Test
        fun `skal være justert for barnetillegg BM når U minus barnetillegg er lavere enn BPs andel`() {
            val resultat = EndeligBidragBeregningV2.beregnBidragTilFordeling(
                bidragTilFordelingGrunnlag(underholdskostnad = BigDecimal(8000), bpAndel = BigDecimal(6000), nettoBarnetilleggBM = BigDecimal(3000)),
            )

            resultat.erBidragJustertForNettoBarnetilleggBM shouldBe true
        }
    }

    @Nested
    inner class BidragJustertForNettoBarnetilleggBP {

        @Test
        fun `skal ikke være justert til barnetillegg BP når barnetillegget er 0 eller ved delt bosted`() {
            listOf(
                bidragJustertForBPBarnetilleggGrunnlag(bidragEtterFordeling = BigDecimal.ZERO, nettoBarnetilleggBP = BigDecimal.ZERO),
                bidragJustertForBPBarnetilleggGrunnlag(
                    bidragEtterFordeling = BigDecimal(2000),
                    nettoBarnetilleggBP = BigDecimal(2000),
                    erDeltBosted = true,
                ),
            ).forEach { grunnlag ->
                EndeligBidragBeregningV2.beregnBidragJustertForBPBarnetillegg(grunnlag).erBidragJustertTilNettoBarnetilleggBP shouldBe false
            }
        }

        @Test
        fun `skal være justert til barnetillegg BP når barnetillegget er høyere enn bidraget`() {
            val resultat = EndeligBidragBeregningV2.beregnBidragJustertForBPBarnetillegg(
                bidragJustertForBPBarnetilleggGrunnlag(bidragEtterFordeling = BigDecimal(1000), nettoBarnetilleggBP = BigDecimal(2000)),
            )

            resultat.erBidragJustertTilNettoBarnetilleggBP shouldBe true
            resultat.bidragJustertForNettoBarnetilleggBP.compareTo(BigDecimal(2000)) shouldBe 0
        }
    }

    @Test
    fun `delt bosted skal gi avslag bare når BPs andel av U er under 50 prosent`() {
        fun beregn(bpAndel: Int, andelDeltBosted: Int, bpAndelFaktor: String) = EndeligBidragBeregningV2.beregnBidragTilFordeling(
            bidragTilFordelingGrunnlag(
                underholdskostnad = BigDecimal(8000),
                bpAndel = BigDecimal(bpAndel),
                nettoBarnetilleggBM = null,
                andelDeltBosted = andelDeltBosted(beløp = BigDecimal(andelDeltBosted)),
                bpAndelFaktor = BigDecimal(bpAndelFaktor),
            ),
        )

        val under50Prosent = beregn(bpAndel = 3200, andelDeltBosted = 0, bpAndelFaktor = "0.4")
        val over50Prosent = beregn(bpAndel = 4800, andelDeltBosted = 800, bpAndelFaktor = "0.6")

        assertSoftly {
            under50Prosent.erAvslag shouldBe true
            over50Prosent.erAvslag shouldBe false
            over50Prosent.bidragTilFordeling.compareTo(BigDecimal(800)) shouldBe 0
        }
    }

    @Test
    fun `forpleining skal gi avslag bare når den er lik eller høyere enn U`() {
        fun erAvslag(underholdskostnad: Int, bpAndel: Int, forpleining: Int?) = EndeligBidragBeregningV2.beregnBidragTilFordeling(
            bidragTilFordelingGrunnlag(
                underholdskostnad = BigDecimal(underholdskostnad),
                bpAndel = BigDecimal(bpAndel),
                nettoBarnetilleggBM = null,
                forpleining = forpleining?.let { BigDecimal(it) },
            ),
        ).erAvslag

        assertSoftly {
            // U er 0 etter at forpleiningen er trukket fra
            erAvslag(underholdskostnad = 0, bpAndel = 0, forpleining = 9000) shouldBe true
            erAvslag(underholdskostnad = 1000, bpAndel = 600, forpleining = 8000) shouldBe false
            erAvslag(underholdskostnad = 0, bpAndel = 0, forpleining = null) shouldBe false
        }
    }

    @Nested
    inner class BegrensetRevurdering {

        @Test
        fun `bidrag som ikke er tatt opp som begrenset revurdering skal ikke begrenses`() {
            val resultat = EndeligBidragBeregningV2.beregnSluttberegningBarnebidrag(sluttberegningGrunnlag(bidrag = 3500, begrensetRevurdering = null))

            assertSoftly(resultat) {
                resultatBeløp shouldBe BigDecimal(3500)
                bidragJustertTilForskuddssats shouldBe false
                uendretBidrag shouldBe false
            }
        }

        @Test
        fun `bidrag lik forskuddet etter avrunding skal ikke regnes som redusert til forskuddssats`() {
            val resultat = beregn(bidrag = 2004, løpendeForskudd = 2000)

            assertSoftly(resultat) {
                resultatBeløp shouldBe BigDecimal(2000)
                bidragJustertTilForskuddssats shouldBe false
                uendretBidrag shouldBe false
            }
        }

        @Test
        fun `bidrag over forskuddet etter avrunding skal reduseres til forskuddet når forskudd er eneste hjemmel`() {
            val resultat = beregn(bidrag = 2005, løpendeForskudd = 2000)

            assertSoftly(resultat) {
                resultatBeløp shouldBe BigDecimal(2000)
                bidragJustertTilForskuddssats shouldBe true
                uendretBidrag shouldBe false
            }
        }

        @Test
        fun `bidrag under forskuddet skal fastsettes til beregnet beløp, også når det er lavere enn løpende bidrag`() {
            val resultat = beregn(bidrag = 1500, løpendeForskudd = 2000, løpendeBidrag = 2000)

            assertSoftly(resultat) {
                resultatBeløp shouldBe BigDecimal(1500)
                bidragJustertTilForskuddssats shouldBe false
                uendretBidrag shouldBe false
            }
        }

        @Test
        fun `periode uten forskudd skal videreføre løpende bidrag`() {
            val resultat = beregn(bidrag = 3000, løpendeForskudd = null, løpendeBidrag = 1000)

            assertSoftly(resultat) {
                resultatBeløp shouldBe BigDecimal(1000)
                uendretBidrag shouldBe true
                bidragJustertTilForskuddssats shouldBe false
            }
        }

        @Test
        fun `periode uten forskudd og uten løpende bidrag skal ikke gi noe bidrag`() {
            val resultat = beregn(bidrag = 3000, løpendeForskudd = null, løpendeBidrag = null)

            assertSoftly(resultat) {
                resultatBeløp shouldBe null
                uendretBidrag shouldBe true
            }
        }

        @Test
        fun `løpende bidrag høyere enn forskuddet skal videreføres når forskudd er eneste hjemmel`() {
            val resultat = beregn(bidrag = 1500, løpendeForskudd = 2000, løpendeBidrag = 2100)

            assertSoftly(resultat) {
                resultatBeløp shouldBe BigDecimal(2100)
                uendretBidrag shouldBe true
            }
        }

        @Test
        fun `hjemmel for barnetillegg skal gi bidrag over forskuddet og i perioder uten forskudd`() {
            val medForskudd = beregn(bidrag = 3000, løpendeForskudd = 2000, løpendeBidrag = 2100, harHjemmelBarnetillegg = true)
            val utenForskudd = beregn(bidrag = 3500, løpendeForskudd = null, løpendeBidrag = 1000, harHjemmelBarnetillegg = true)

            assertSoftly {
                medForskudd.resultatBeløp shouldBe BigDecimal(3000)
                medForskudd.bidragJustertTilForskuddssats shouldBe false
                medForskudd.uendretBidrag shouldBe false
                utenForskudd.resultatBeløp shouldBe BigDecimal(3500)
                utenForskudd.uendretBidrag shouldBe false
            }
        }

        @Test
        fun `avslagsgrunn skal bare vurderes i perioder med hjemmel`() {
            val utenHjemmel = beregn(bidrag = 3000, løpendeForskudd = null, løpendeBidrag = 1000, søknadsbarnetBorHosBp = true)
            val medHjemmel = beregn(bidrag = 3000, løpendeForskudd = 2000, løpendeBidrag = 1000, søknadsbarnetBorHosBp = true)

            assertSoftly {
                utenHjemmel.uendretBidrag shouldBe true
                utenHjemmel.ikkeOmsorgForBarnet shouldBe false
                utenHjemmel.resultatBeløp shouldBe BigDecimal(1000)
                medHjemmel.uendretBidrag shouldBe false
                medHjemmel.ikkeOmsorgForBarnet shouldBe true
                medHjemmel.resultatBeløp shouldBe null
            }
        }

        private fun beregn(
            bidrag: Int,
            løpendeForskudd: Int?,
            løpendeBidrag: Int? = null,
            harHjemmelBarnetillegg: Boolean = false,
            søknadsbarnetBorHosBp: Boolean = false,
        ) = EndeligBidragBeregningV2.beregnSluttberegningBarnebidrag(
            sluttberegningGrunnlag(
                bidrag = bidrag,
                søknadsbarnetBorHosBp = søknadsbarnetBorHosBp,
                begrensetRevurdering = BegrensetRevurderingBeregningGrunnlag(
                    løpendeForskudd = løpendeForskudd?.let { BigDecimal(it) },
                    løpendeBidrag = løpendeBidrag?.let { BigDecimal(it) },
                    harHjemmelBarnetillegg = harHjemmelBarnetillegg,
                ),
            ),
        )
    }
}

private fun sluttberegningGrunnlag(
    bidrag: Int,
    begrensetRevurdering: BegrensetRevurderingBeregningGrunnlag?,
    søknadsbarnetBorHosBp: Boolean = false,
) = SluttberegningBarnebidragV2BeregningGrunnlag(
    bidragJustertForBPBarnetilleggBeregningGrunnlag = BidragJustertForBPBarnetilleggDelberegningBeregningGrunnlag(
        referanse = "bidragJustertForBPBarnetillegg",
        bidragJustertForNettoBarnetilleggBP = BigDecimal(bidrag),
    ),
    samværsfradragBeregningGrunnlag = SamværsfradragDelberegningBeregningGrunnlag(referanse = "samværsfradrag", beløp = BigDecimal.ZERO),
    bpAndelUnderholdskostnadBeregningGrunnlag = BpAndelUnderholdskostnadDelberegningBeregningGrunnlag(
        referanse = "bpAndelUnderholdskostnad",
        andelBeløp = BigDecimal(bidrag),
        andelFaktor = BigDecimal("0.5"),
        barnetErSelvforsørget = false,
    ),
    søknadsbarnetBorHosBpGrunnlag = SøknadsbarnetBorHosBpGrunnlag(referanse = "søknadsbarnetBorHosBp", søknadsbarnetBorHosBp = søknadsbarnetBorHosBp),
    bidragspliktigesAndelDeltBostedBeregningGrunnlag = null,
    begrensetRevurderingBeregningGrunnlag = begrensetRevurdering,
)

private fun andelDeltBosted(beløp: BigDecimal) = BidragspliktigesAndelDeltBostedDelberegningBeregningGrunnlag(
    referanse = "andelDeltBosted",
    bpAndelAvUVedDeltBostedBeløp = beløp,
)

private fun andelAvBidragsevneGrunnlag(
    bidragTilFordeling: BigDecimal?,
    sumBidragTilFordeling: BigDecimal,
    evne: BigDecimal,
) = AndelAvBidragsevneBeregningGrunnlag(
    evne25ProsentAvInntektBeregningGrunnlag = Evne25ProsentAvInntektDelberegningBeregningGrunnlag(
        referanse = "evne25ProsentAvInntekt",
        evneJustertFor25ProsentAvInntekt = evne,
    ),
    sumBidragTilFordelingBeregningGrunnlag = SumBidragTilFordelingDelberegningBeregningGrunnlag(
        referanse = "sumBidragTilFordeling",
        sumBidragTilFordeling = sumBidragTilFordeling,
        sumPrioriterteBidragTilFordeling = BigDecimal.ZERO,
    ),
    bidragTilFordelingBeregningGrunnlag = bidragTilFordeling?.let {
        BidragTilFordelingDelberegningBeregningGrunnlag(referanse = "bidragTilFordeling", bidragTilFordeling = it)
    },
)

private fun bidragTilFordelingGrunnlag(
    underholdskostnad: BigDecimal,
    bpAndel: BigDecimal,
    nettoBarnetilleggBM: BigDecimal?,
    andelDeltBosted: BidragspliktigesAndelDeltBostedDelberegningBeregningGrunnlag? = null,
    forpleining: BigDecimal? = null,
    bpAndelFaktor: BigDecimal = BigDecimal("0.5"),
) = BidragTilFordelingBeregningGrunnlag(
    underholdskostnadBeregningGrunnlag = UnderholdskostnadDelberegningBeregningGrunnlag(
        referanse = "underholdskostnad",
        beløp = underholdskostnad,
        forpleining = forpleining,
    ),
    bpAndelUnderholdskostnadBeregningGrunnlag = BpAndelUnderholdskostnadDelberegningBeregningGrunnlag(
        referanse = "bpAndelUnderholdskostnad",
        andelBeløp = bpAndel,
        andelFaktor = bpAndelFaktor,
        barnetErSelvforsørget = false,
    ),
    barnetilleggBMBeregningGrunnlag = nettoBarnetilleggBM?.let { BarnetilleggDelberegningBeregningGrunnlag(referanse = "barnetilleggBM", beløp = it) },
    samværsfradragBeregningGrunnlag = SamværsfradragDelberegningBeregningGrunnlag(referanse = "samværsfradrag", beløp = BigDecimal.ZERO),
    bidragspliktigesAndelDeltBostedBeregningGrunnlag = andelDeltBosted,
    søknadsbarnetBorHosBpGrunnlag = SøknadsbarnetBorHosBpGrunnlag(referanse = "søknadsbarnetBorHosBp", søknadsbarnetBorHosBp = false),
)

private fun bidragJustertForBPBarnetilleggGrunnlag(
    bidragEtterFordeling: BigDecimal,
    nettoBarnetilleggBP: BigDecimal?,
    erDeltBosted: Boolean = false,
) = BidragJustertForBPBarnetilleggBeregningGrunnlag(
    andelAvBidragsevneBeregningGrunnlag = AndelAvBidragsevneDelberegningBeregningGrunnlag(
        referanse = "andelAvBidragsevne",
        bidragEtterFordeling = bidragEtterFordeling,
    ),
    barnetilleggBPBeregningGrunnlag = nettoBarnetilleggBP?.let { BarnetilleggDelberegningBeregningGrunnlag(referanse = "barnetilleggBP", beløp = it) },
    bidragspliktigesAndelDeltBostedBeregningGrunnlag = if (erDeltBosted) {
        andelDeltBosted(beløp = bidragEtterFordeling)
    } else {
        null
    },
)
