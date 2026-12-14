package no.nav.bidrag.beregn.barnebidrag.api

import com.fasterxml.jackson.databind.node.ObjectNode
import io.kotest.assertions.assertSoftly
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.mockk.mockkObject
import no.nav.bidrag.beregn.barnebidrag.felles.FellesTest
import no.nav.bidrag.beregn.barnebidrag.service.beregning.BeregnBarnebidragService
import no.nav.bidrag.beregn.barnebidrag.unleash.BarnebidragUnleashFeatures
import no.nav.bidrag.beregn.barnebidrag.unleash.disableUnleashFeature
import no.nav.bidrag.commons.unleash.UnleashFeaturesProvider
import no.nav.bidrag.commons.web.mock.stubSjablonProvider
import no.nav.bidrag.domene.enums.behandling.HjemmelEgetTiltak
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.rolle.SøktAvType
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BeregnetBarnebidragResultatV2
import no.nav.bidrag.transport.behandling.beregning.felles.BeregnGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.BeløpshistorikkGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.BeløpshistorikkPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.SluttberegningBarnebidragV2
import no.nav.bidrag.transport.behandling.felles.grunnlag.SøknadGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.VarsletHjemmelGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.filtrerOgKonverterBasertPåEgenReferanse
import no.nav.bidrag.transport.felles.commonObjectmapper
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/**
 * Begrenset revurdering for to søknadsbarn med samme BP. Fra juli 2024 er bidraget til fordeling 6051 for hvert barn, samværsfradraget
 * er under 500, og BP har en evne på 8297. Evnen dekker dermed ikke begge bidragene, og forholdsmessig fordeling gir 3710 til hvert barn.
 * Et bidrag med forskuddet som eneste hjemmel teller ikke med mer enn forskuddet når det vurderes om BP har evne til å dekke bidragene.
 * Har BP ikke evne, fordeles evnen etter de beregnede bidragene for alle barna.
 * Vedtaket fattes i desember 2024, og løpende bidrag er 1000 for begge barna.
 */
internal class BeregnBarnebidragBegrensetRevurderingFlereBarnTest : FellesTest() {
    private val api = BeregnBarnebidragService()
    private val beregningsperiode = ÅrMånedsperiode(YearMonth.parse("2024-05"), YearMonth.parse("2025-01"))
    private val barnA = "Person_Søknadsbarn_01"
    private val barnB = "Person_Søknadsbarn_02"
    private val varsletFraStart = YearMonth.of(2024, 5)
    private val forholdsmessigFordelt = BigDecimal(3710)
    private val løpendeBidrag = BigDecimal(1000)

    @BeforeEach
    fun initMock() {
        stubSjablonProvider()
        mockkObject(UnleashFeaturesProvider)
        disableUnleashFeature(BarnebidragUnleashFeatures.BIDRAG_BEREGNING_FRA_FØRSTE_PERIODE_OVER_TOLV_PROSENT)
    }

    @Test
    fun `skal ikke begrense bidraget til forskuddet når BP mangler evne og partene er varslet om forholdsmessig fordeling`() {
        // Redusert til forskuddet teller barn A med under 2500, og summen med barn B (6051) er fortsatt over evnen
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = 2000, varsletForholdsmessigFordelingFra = varsletFraStart),
            barnB to Barn(løpendeForskudd = 7000, varsletForholdsmessigFordelingFra = varsletFraStart),
        )

        assertSoftly {
            resultat.sluttberegning(barnA, 2024, 12).bidragJustertTilForskuddssats shouldBe false
            resultat.beløp(barnA, 2024, 12) shouldBe forholdsmessigFordelt
            resultat.beløp(barnB, 2024, 12) shouldBe forholdsmessigFordelt
        }
    }

    @Test
    fun `skal fordele evnen etter beregnet bidrag for begge barna når evnen ikke dekker bidragene etter reduksjon til forskuddet`() {
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = 2000),
            barnB to Barn(løpendeForskudd = 7000, varsletForholdsmessigFordelingFra = varsletFraStart),
        )

        // Evnen dekker ikke forskuddet til barn A og hele bidraget til barn B. Evnen fordeles da etter det beregnede bidraget for begge
        // barna, og andelen til barn A reduseres til forskuddet fordi partene ikke er varslet for barn A.
        assertSoftly {
            resultat.sluttberegning(barnA, 2024, 12).bidragJustertTilForskuddssats shouldBe true
            resultat.beløp(barnA, 2024, 12) shouldBe BigDecimal(2000)
            resultat.beløp(barnB, 2024, 12) shouldBe forholdsmessigFordelt
        }
    }

    @Test
    fun `skal begrense bidraget til forskuddet når evnen dekker bidragene etter reduksjon til forskuddet`() {
        // Redusert til forskuddet teller barn A med under 2000, og summen med barn B (6051) er under evnen på 8297
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = 1500, varsletForholdsmessigFordelingFra = varsletFraStart),
            barnB to Barn(løpendeForskudd = 7000, varsletForholdsmessigFordelingFra = varsletFraStart),
        )

        assertSoftly {
            resultat.sluttberegning(barnA, 2024, 12).bidragJustertTilForskuddssats shouldBe true
            resultat.beløp(barnA, 2024, 12) shouldBe BigDecimal(1500)
            // Evnen dekker forskuddet til barn A og hele bidraget til barn B, så bidraget til barn B fordeles ikke
            resultat.beløp(barnB, 2024, 12) shouldBe BigDecimal(5610)
        }
    }

    @Test
    fun `løpende bidrag over forskuddet som løper videre uendret skal telle når evnen vurderes, og evnen fordeles etter beregnet bidrag`() {
        // Barn A beholder løpende bidrag på 4000, som er høyere enn forskuddet. Evnen på 8297 dekker ikke det løpende bidraget til barn A og
        // bidraget til barn B. Evnen fordeles da etter det beregnede bidraget for begge barna, og barn B får sin andel.
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = 2000, løpendeBidrag = BigDecimal(4000)),
            barnB to Barn(løpendeForskudd = 7000),
        )

        assertSoftly {
            resultat.sluttberegning(barnA, 2024, 12).uendretBidrag shouldBe true
            resultat.beløp(barnA, 2024, 12) shouldBe BigDecimal(4000)
            resultat.beløp(barnB, 2024, 12) shouldBe forholdsmessigFordelt
        }
    }

    @Test
    fun `barn som bor hos BP har ikke noe beregnet bidrag og tar ikke del i fordelingen, selv om løpende bidrag løper videre uendret`() {
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = 2000, løpendeBidrag = BigDecimal(4000), borHosBP = true),
            barnB to Barn(løpendeForskudd = 7000),
        )

        assertSoftly {
            resultat.sluttberegning(barnA, 2024, 12).uendretBidrag shouldBe true
            resultat.beløp(barnA, 2024, 12) shouldBe BigDecimal(4000)
            // Barn B er eneste barn med beregnet bidrag, og får hele bidraget
            resultat.beløp(barnB, 2024, 12) shouldBe BigDecimal(5610)
        }
    }

    @Test
    fun `løpende bidrag for barn uten forskudd skal telle når evnen vurderes, og evnen fordeles etter beregnet bidrag`() {
        // Barn A har ikke forskudd og beholder løpende bidrag på 4000. Evnen på 8297 dekker ikke det løpende bidraget til barn A og
        // bidraget til barn B. Evnen fordeles da etter det beregnede bidraget for begge barna, som når barn A har forskudd under løpende bidrag.
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = null, løpendeBidrag = BigDecimal(4000)),
            barnB to Barn(løpendeForskudd = 7000),
        )

        assertSoftly {
            resultat.sluttberegning(barnA, 2024, 12).uendretBidrag shouldBe true
            resultat.beløp(barnA, 2024, 12) shouldBe BigDecimal(4000)
            resultat.beløp(barnB, 2024, 12) shouldBe forholdsmessigFordelt
        }
    }

    @Test
    fun `barn uten forskudd og uten varsel skal telle med løpende bidrag når evnen vurderes`() {
        // Barn A kan ikke endres og løper videre med 1000. Sammen med forskuddet til barn B er det under evnen på 8297, så barnelova § 75
        // gir ikke hjemmel til å sette bidraget til barn B høyere enn forskuddet.
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = null),
            barnB to Barn(løpendeForskudd = 2000, varsletForholdsmessigFordelingFra = varsletFraStart),
        )

        assertSoftly {
            resultat.sluttberegning(barnA, 2024, 12).uendretBidrag shouldBe true
            resultat.beløp(barnA, 2024, 12) shouldBe løpendeBidrag
            resultat.sluttberegning(barnB, 2024, 12).bidragJustertTilForskuddssats shouldBe true
            resultat.beløp(barnB, 2024, 12) shouldBe BigDecimal(2000)
        }
    }

    @Test
    fun `forholdsmessig fordeling skal ikke gi hjemmel når beregningsperioden slutter før måneden vedtaket fattes`() {
        // Bidragene har opphørt før vedtaket fattes. Da er det ingen evnesprekk på vedtakstidspunktet, og bidraget til barn A kan ikke
        // settes høyere enn forskuddet i de tidligere periodene. Evnen i perioden dekker ikke bidragene, og fordeles etter beregnet bidrag.
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = 2000, varsletForholdsmessigFordelingFra = varsletFraStart),
            barnB to Barn(løpendeForskudd = 7000, varsletForholdsmessigFordelingFra = varsletFraStart),
            vedtaksmåned = YearMonth.of(2025, 6),
        )

        assertSoftly {
            resultat.sluttberegningReferanser(barnA, 2024, 12) shouldNotContain varsletReferanse(barnA)
            resultat.beløp(barnA, 2024, 12) shouldBe BigDecimal(2000)
            resultat.beløp(barnB, 2024, 12) shouldBe forholdsmessigFordelt
        }
    }

    @Test
    fun `evnen skal vurderes i måneden vedtaket fattes når beregningsperioden slutter senere`() {
        // Det løpende bidraget til barn A øker fra 1000 til 6000 i oktober. I september dekker evnen bidraget til barn A og forskuddet til
        // barn B, i siste måned av beregningsperioden gjør den ikke det.
        val barn = arrayOf(
            barnA to Barn(løpendeForskudd = null, løpendeBidragEndresTil = YearMonth.of(2024, 10) to BigDecimal(6000)),
            barnB to Barn(løpendeForskudd = 2000, varsletForholdsmessigFordelingFra = varsletFraStart),
        )

        assertSoftly {
            beregn(*barn).sluttberegningReferanser(barnB, 2024, 12) shouldContain varsletReferanse(barnB)
            beregn(*barn, vedtaksmåned = YearMonth.of(2024, 9)).sluttberegningReferanser(barnB, 2024, 12) shouldNotContain varsletReferanse(barnB)
        }
    }

    @Test
    fun `barn uten hjemmel og uten løpende bidrag skal ikke telle som et barn BP betaler bidrag for`() {
        // Evnen dekker ikke forskuddet til barn A. BP betaler ikke noe for barn B, så BP betaler bare bidrag for ett barn, og barnelova
        // § 75 gir ikke hjemmel for barn A.
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = 2000, varsletForholdsmessigFordelingFra = varsletFraStart),
            barnB to Barn(løpendeForskudd = null, løpendeBidrag = null),
            inntektBP = 250000,
        )

        assertSoftly {
            resultat.beløp(barnA, 2024, 12)!! shouldBeLessThan BigDecimal(2000)
            resultat.sluttberegningReferanser(barnA, 2024, 12) shouldNotContain varsletReferanse(barnA)
        }
    }

    @Test
    fun `barn med beregnet bidrag på 0 skal ikke telle som et barn BP betaler bidrag for`() {
        // Evnen dekker ikke forskuddet til barn A. Barn B har delt bosted og BPs andel av underholdskostnaden er 50 %, så bidraget er 0.
        // BP betaler da bare bidrag for ett barn, og barnelova § 75 gir ikke hjemmel for barn A.
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = 2000, varsletForholdsmessigFordelingFra = varsletFraStart),
            barnB to Barn(løpendeForskudd = null, løpendeBidrag = null, begrensetRevurdering = false, deltBostedMedLikInntekt = true),
            inntektBP = 250000,
        )

        assertSoftly {
            resultat.beløp(barnB, 2024, 12) shouldBe BigDecimal.ZERO
            resultat.sluttberegningReferanser(barnA, 2024, 12) shouldNotContain varsletReferanse(barnA)
        }
    }

    @Test
    fun `løpende bidrag som løper videre skal telle som et bidrag BP betaler når beregnet bidrag er 0`() {
        // Barn B har delt bosted og et beregnet bidrag på 0, men kan ikke endres og løper videre med 1000. BP betaler da bidrag for to
        // barn, og barnelova § 75 gir hjemmel for barn A.
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = 2000, varsletForholdsmessigFordelingFra = varsletFraStart),
            barnB to Barn(løpendeForskudd = null, deltBostedMedLikInntekt = true),
            inntektBP = 250000,
        )

        assertSoftly {
            resultat.beløp(barnB, 2024, 12) shouldBe løpendeBidrag
            resultat.sluttberegningReferanser(barnA, 2024, 12) shouldContain varsletReferanse(barnA)
        }
    }

    @Test
    fun `løpende bidrag på 0 som løper videre skal ikke telle som et bidrag BP betaler`() {
        // Barn B bor hos BP og har et løpende bidrag på 0
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = 2000, varsletForholdsmessigFordelingFra = varsletFraStart),
            barnB to Barn(løpendeForskudd = null, løpendeBidrag = BigDecimal.ZERO, borHosBP = true),
            inntektBP = 250000,
        )

        resultat.sluttberegningReferanser(barnA, 2024, 12) shouldNotContain varsletReferanse(barnA)
    }

    @Test
    fun `løpende bidrag for barn utenfor behandlingen skal bare telle som et bidrag BP betaler når det er over 0`() {
        // BP betaler ikke bidrag for barn B. Barnelova § 75 gir da hjemmel for barn A bare når BP betaler bidrag for barnet utenfor
        // behandlingen.
        val barn = arrayOf(
            barnA to Barn(løpendeForskudd = 2000, varsletForholdsmessigFordelingFra = varsletFraStart),
            barnB to Barn(løpendeForskudd = null, løpendeBidrag = null),
        )

        assertSoftly {
            beregn(*barn, inntektBP = 250000, løpendeBidragAnnetBarn = BigDecimal(1000))
                .sluttberegningReferanser(barnA, 2024, 12) shouldContain varsletReferanse(barnA)
            beregn(*barn, inntektBP = 250000, løpendeBidragAnnetBarn = BigDecimal.ZERO)
                .sluttberegningReferanser(barnA, 2024, 12) shouldNotContain varsletReferanse(barnA)
        }
    }

    @Test
    fun `privat avtale for barn utenfor behandlingen skal bare telle som et bidrag BP betaler når beløpet er over 0`() {
        val barn = arrayOf(
            barnA to Barn(løpendeForskudd = 2000, varsletForholdsmessigFordelingFra = varsletFraStart),
            barnB to Barn(løpendeForskudd = null, løpendeBidrag = null),
        )

        assertSoftly {
            beregn(*barn, inntektBP = 250000, privatAvtaleAnnetBarn = BigDecimal(1000))
                .sluttberegningReferanser(barnA, 2024, 12) shouldContain varsletReferanse(barnA)
            beregn(*barn, inntektBP = 250000, privatAvtaleAnnetBarn = BigDecimal.ZERO)
                .sluttberegningReferanser(barnA, 2024, 12) shouldNotContain varsletReferanse(barnA)
        }
    }

    @Test
    fun `løpende bidrag som løper videre for barn som bor hos BP skal telle med når evnen vurderes`() {
        // Barn A bor hos BP og beholder løpende bidrag på 6000. Sammen med forskuddet til barn B er det over evnen på 8297, så barnelova
        // § 75 gir hjemmel for barn B.
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = null, løpendeBidrag = BigDecimal(6000), borHosBP = true),
            barnB to Barn(løpendeForskudd = 2000, varsletForholdsmessigFordelingFra = varsletFraStart),
        )

        assertSoftly {
            resultat.sluttberegning(barnA, 2024, 12).uendretBidrag shouldBe true
            resultat.sluttberegningReferanser(barnB, 2024, 12) shouldContain varsletReferanse(barnB)
        }
    }

    @Test
    fun `løpende bidrag som løper videre for barn som bor hos BP skal telle med samværsfradraget når evnen vurderes`() {
        // Evnen er lavere når barn A bor hos BP. Det løpende bidraget til barn A på 1200 og forskuddet til barn B er til sammen under
        // evnen. Med samværsfradraget til barn A er summen over evnen, og barnelova § 75 gir hjemmel for barn B.
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = null, løpendeBidrag = BigDecimal(1200), borHosBP = true),
            barnB to Barn(løpendeForskudd = 2000, varsletForholdsmessigFordelingFra = varsletFraStart),
        )

        resultat.sluttberegningReferanser(barnB, 2024, 12) shouldContain varsletReferanse(barnB)
    }

    @Test
    fun `forholdsmessig fordeling skal gi hjemmel når beregningsperioden er åpen og vedtaket fattes i inneværende måned`() {
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = 2000, varsletForholdsmessigFordelingFra = varsletFraStart),
            barnB to Barn(løpendeForskudd = 7000, varsletForholdsmessigFordelingFra = varsletFraStart),
            vedtaksmåned = YearMonth.now(),
            periode = ÅrMånedsperiode(beregningsperiode.fom, null),
        )

        resultat.sluttberegningReferanser(barnA, 2024, 12) shouldContain varsletReferanse(barnA)
    }

    @Test
    fun `revurderingsbarn uten varsel skal telle med løpende bidrag når evnen vurderes`() {
        // Barn B er revurderingsbarn, kan ikke endres og løper videre med 1000. Sammen med forskuddet til barn A er det under evnen på 8297,
        // så barnelova § 75 gir ikke hjemmel til å sette bidraget til barn A høyere enn forskuddet.
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = 2000, varsletForholdsmessigFordelingFra = varsletFraStart),
            barnB to Barn(løpendeForskudd = null, begrensetRevurdering = false, revurderingsbarn = true),
        )

        assertSoftly {
            resultat.sluttberegning(barnB, 2024, 12).uendretBidrag shouldBe true
            resultat.beløp(barnB, 2024, 12) shouldBe løpendeBidrag
            resultat.sluttberegning(barnA, 2024, 12).bidragJustertTilForskuddssats shouldBe true
            resultat.beløp(barnA, 2024, 12) shouldBe BigDecimal(2000)
        }
    }

    @Test
    fun `løpende bidrag for revurderingsbarn uten varsel skal telle når evnen vurderes, og evnen fordeles etter beregnet bidrag`() {
        // Barn B er revurderingsbarn og beholder løpende bidrag på 4000. Evnen fordeles etter det beregnede bidraget for begge barna.
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = 7000),
            barnB to Barn(løpendeForskudd = null, løpendeBidrag = BigDecimal(4000), begrensetRevurdering = false, revurderingsbarn = true),
        )

        assertSoftly {
            resultat.sluttberegning(barnB, 2024, 12).uendretBidrag shouldBe true
            resultat.beløp(barnB, 2024, 12) shouldBe BigDecimal(4000)
            resultat.beløp(barnA, 2024, 12) shouldBe forholdsmessigFordelt
        }
    }

    @Test
    fun `barn uten hjemmel og uten løpende bidrag skal ikke ta del i fordelingen av evnen`() {
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = null, løpendeBidrag = null),
            barnB to Barn(løpendeForskudd = 7000),
        )

        assertSoftly {
            resultat.sluttberegning(barnA, 2024, 12).uendretBidrag shouldBe true
            resultat.beløp(barnA, 2024, 12) shouldBe null
            // Evnen dekker hele bidraget til barn B
            resultat.beløp(barnB, 2024, 12) shouldBe BigDecimal(5610)
        }
    }

    @Test
    fun `varsel om forholdsmessig fordeling skal gjelde fra måneden det er varslet fra`() {
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = 2000, varsletForholdsmessigFordelingFra = YearMonth.of(2024, 10)),
            barnB to Barn(løpendeForskudd = 7000, varsletForholdsmessigFordelingFra = varsletFraStart),
        )

        assertSoftly {
            resultat.beløp(barnA, 2024, 9) shouldBe BigDecimal(2000)
            resultat.beløp(barnA, 2024, 10) shouldBe forholdsmessigFordelt
            resultat.beløp(barnA, 2024, 12) shouldBe forholdsmessigFordelt
        }
    }

    @Test
    fun `forholdsmessig fordeling skal gi hjemmel for barn uten forskudd når et annet barn har forskudd`() {
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = null, varsletForholdsmessigFordelingFra = varsletFraStart),
            barnB to Barn(løpendeForskudd = 7000, varsletForholdsmessigFordelingFra = varsletFraStart),
        )

        assertSoftly {
            resultat.sluttberegning(barnA, 2024, 12).uendretBidrag shouldBe false
            resultat.beløp(barnA, 2024, 12) shouldBe forholdsmessigFordelt
            resultat.beløp(barnB, 2024, 12) shouldBe forholdsmessigFordelt
        }
    }

    @Test
    fun `løpende bidrag som endres i perioden skal videreføres med beløpet som gjelder for hver måned`() {
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = null, løpendeBidragEndresTil = YearMonth.of(2024, 10) to BigDecimal(2100)),
            barnB to Barn(løpendeForskudd = null),
        )

        assertSoftly {
            resultat.sluttberegning(barnA, 2024, 9).uendretBidrag shouldBe true
            resultat.beløp(barnA, 2024, 9) shouldBe løpendeBidrag
            resultat.beløp(barnA, 2024, 10) shouldBe BigDecimal(2100)
            resultat.beløp(barnA, 2024, 12) shouldBe BigDecimal(2100)
        }
    }

    @Test
    fun `endring under tolv prosent skal ikke gjennomføres for begrenset revurdering når et annet barn har eget tiltak`() {
        // Forskuddet til barn B er 10 % høyere enn det løpende bidraget på 1000
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = null, begrensetRevurdering = false, egetTiltak = true),
            barnB to Barn(løpendeForskudd = 1100),
            medSøknaderForAlleBarn = true,
        )

        resultat.beløp(barnB, 2024, 12) shouldBe løpendeBidrag
    }

    @Test
    fun `forholdsmessig fordeling skal ikke gi hjemmel når ingen av barna har forskudd`() {
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = null, varsletForholdsmessigFordelingFra = varsletFraStart),
            barnB to Barn(løpendeForskudd = null, varsletForholdsmessigFordelingFra = varsletFraStart),
        )

        assertSoftly {
            listOf(barnA, barnB).forEach { barn ->
                resultat.sluttberegning(barn, 2024, 12).uendretBidrag shouldBe true
                resultat.beløp(barn, 2024, 12) shouldBe løpendeBidrag
            }
        }
    }

    @Test
    fun `barn med ordinær søknad skal ikke begrenses og gir hjemmel for forholdsmessig fordeling`() {
        val resultat = beregn(
            barnA to Barn(løpendeForskudd = null, varsletForholdsmessigFordelingFra = varsletFraStart),
            barnB to Barn(løpendeForskudd = null, begrensetRevurdering = false),
        )

        assertSoftly {
            resultat.sluttberegning(barnA, 2024, 12).uendretBidrag shouldBe false
            resultat.beløp(barnA, 2024, 12) shouldBe forholdsmessigFordelt
            resultat.beløp(barnB, 2024, 12) shouldBe forholdsmessigFordelt
        }
    }

    private data class Barn(
        val løpendeForskudd: Int?,
        val varsletForholdsmessigFordelingFra: YearMonth? = null,
        val begrensetRevurdering: Boolean = true,
        val løpendeBidrag: BigDecimal? = BigDecimal(1000),
        val borHosBP: Boolean = false,
        val revurderingsbarn: Boolean = false,
        val løpendeBidragEndresTil: Pair<YearMonth, BigDecimal>? = null,
        val egetTiltak: Boolean = begrensetRevurdering,
        val deltBostedMedLikInntekt: Boolean = false,
    )

    // medSøknaderForAlleBarn: grunnlaget til hvert barn inneholder søknadene til alle barna, slik det gjør i en forholdsmessig fordeling
    private fun beregn(
        vararg barn: Pair<String, Barn>,
        medSøknaderForAlleBarn: Boolean = false,
        vedtaksmåned: YearMonth? = null,
        inntektBP: Int = 500000,
        periode: ÅrMånedsperiode = beregningsperiode,
        løpendeBidragAnnetBarn: BigDecimal? = null,
        privatAvtaleAnnetBarn: BigDecimal? = null,
    ): List<BeregnetBarnebidragResultatV2> {
        val request: List<BeregnGrunnlag> =
            lesFilOgByggRequestGenerisk("src/test/resources/testfiler/barnebidrag/barnebidragV2_avslag_flere_barn_kontroll.json")
        val barnPerReferanse = barn.toMap()

        return api.beregnBarnebidragV2(
            beregningsperiode = periode,
            vedtaksmåned = vedtaksmåned,
            grunnlagLøpendeBidragListe = løpendeBidragAnnetBarn?.let { løpendeBidragAnnetBarn(it) } ?: emptyList(),
            grunnlagPrivatAvtaleListe = privatAvtaleAnnetBarn?.let { privatAvtaleAnnetBarn(it) } ?: emptyList(),
            grunnlagSøknadsbarnListe = request.map { beregnGrunnlag ->
                val referanse = beregnGrunnlag.søknadsbarnReferanse
                val oppsett = barnPerReferanse.getValue(referanse)
                val søknaderAndreBarn =
                    barn.filter { medSøknaderForAlleBarn && it.first != referanse }.map { søknad(it.first, it.second.begrensetRevurdering, it.second.egetTiltak) }
                beregnGrunnlag.copy(
                    grunnlagListe = beregnGrunnlag.grunnlagListe.map { it.medInntektBP(inntektBP).medDeltBosted(referanse, oppsett.deltBostedMedLikInntekt, inntektBP).medBostatus(referanse, oppsett.borHosBP).somRevurderingsbarn(referanse, oppsett.revurderingsbarn) } + søknaderAndreBarn + listOfNotNull(
                        søknad(referanse, oppsett.begrensetRevurdering, oppsett.egetTiltak),
                        beløpshistorikk(referanse, Grunnlagstype.BELØPSHISTORIKK_BIDRAG, oppsett.løpendeBidrag, oppsett.løpendeBidragEndresTil),
                        oppsett.løpendeForskudd?.let { beløpshistorikk(referanse, Grunnlagstype.BELØPSHISTORIKK_FORSKUDD, BigDecimal(it)) },
                        oppsett.varsletForholdsmessigFordelingFra?.let { varsletForholdsmessigFordeling(referanse, it) },
                    ),
                )
            },
        )
    }

    private fun GrunnlagDto.medInntektBP(beløp: Int) = if (type == Grunnlagstype.INNTEKT_RAPPORTERING_PERIODE && gjelderReferanse == "Person_Bidragspliktig") {
        copy(innhold = innhold.deepCopy<ObjectNode>().put("beløp", beløp))
    } else {
        this
    }

    private fun GrunnlagDto.somRevurderingsbarn(barn: String, revurderingsbarn: Boolean) = if (revurderingsbarn && referanse == barn) {
        copy(innhold = innhold.deepCopy<ObjectNode>().put("delAvOpprinneligBehandling", false))
    } else {
        this
    }

    // Delt bosted, og BM med samme inntekt som BP, gir BP en andel av underholdskostnaden på 50 % og et bidrag på 0
    private fun GrunnlagDto.medDeltBosted(barn: String, deltBosted: Boolean, inntektBP: Int) = when {
        !deltBosted -> this

        type == Grunnlagstype.SAMVÆRSPERIODE && gjelderBarnReferanse == barn ->
            copy(innhold = innhold.deepCopy<ObjectNode>().put("samværsklasse", Samværsklasse.DELT_BOSTED.name))

        type == Grunnlagstype.INNTEKT_RAPPORTERING_PERIODE && gjelderReferanse?.startsWith("Person_Bidragsmottaker") == true ->
            copy(innhold = innhold.deepCopy<ObjectNode>().put("beløp", inntektBP))

        else -> this
    }

    private fun GrunnlagDto.medBostatus(barn: String, borHosBP: Boolean) = if (borHosBP && type == Grunnlagstype.BOSTATUS_PERIODE && gjelderBarnReferanse == barn) {
        copy(innhold = innhold.deepCopy<ObjectNode>().put("bostatus", "MED_FORELDER"))
    } else {
        this
    }

    private fun List<BeregnetBarnebidragResultatV2>.beløp(barn: String, år: Int, måned: Int): BigDecimal? = single { it.søknadsbarnreferanse == barn }
        .beregnetBarnebidragResultat.beregnetBarnebidragPeriodeListe
        .single { it.periode.inneholderMåned(YearMonth.of(år, måned)) }
        .resultat.beløp
        ?.setScale(0)

    private fun List<BeregnetBarnebidragResultatV2>.sluttberegning(barn: String, år: Int, måned: Int): SluttberegningBarnebidragV2 = single { it.søknadsbarnreferanse == barn }
        .beregnetBarnebidragResultat.grunnlagListe
        .filtrerOgKonverterBasertPåEgenReferanse<SluttberegningBarnebidragV2>(Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG)
        .filter { it.gjelderBarnReferanse == barn }
        .map { it.innhold }
        .single { it.periode.inneholderMåned(YearMonth.of(år, måned)) }

    private fun List<BeregnetBarnebidragResultatV2>.sluttberegningReferanser(barn: String, år: Int, måned: Int): List<String> = single { it.søknadsbarnreferanse == barn }
        .beregnetBarnebidragResultat.grunnlagListe
        .filtrerOgKonverterBasertPåEgenReferanse<SluttberegningBarnebidragV2>(Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG)
        .single { it.gjelderBarnReferanse == barn && it.innhold.periode.inneholderMåned(YearMonth.of(år, måned)) }
        .grunnlag.grunnlagsreferanseListe

    private fun varsletReferanse(barn: String) = "${Grunnlagstype.VARSLET_HJEMMEL.name}_$barn"

    private fun ÅrMånedsperiode.inneholderMåned(årMåned: YearMonth) = !fom.isAfter(årMåned) && (til == null || til!!.isAfter(årMåned))

    private fun søknad(barn: String, begrensetRevurdering: Boolean, egetTiltak: Boolean = begrensetRevurdering) = grunnlag(
        barn = barn,
        type = Grunnlagstype.SØKNAD,
        innhold = SøknadGrunnlag(
            mottattDato = LocalDate.of(2024, 5, 1),
            søktFraDato = LocalDate.of(2024, 5, 1),
            søktAv = if (begrensetRevurdering) SøktAvType.NAV_BIDRAG else SøktAvType.BIDRAGSMOTTAKER,
            begrensetRevurdering = begrensetRevurdering,
            egetTiltak = egetTiltak,
        ),
    )

    private fun beløpshistorikk(barn: String, type: Grunnlagstype, beløp: BigDecimal?, endresTil: Pair<YearMonth, BigDecimal>? = null) = grunnlag(
        barn = barn,
        type = type,
        innhold = BeløpshistorikkGrunnlag(
            beløpshistorikk = listOfNotNull(
                beløp?.let { BeløpshistorikkPeriode(periode = ÅrMånedsperiode(YearMonth.of(2024, 1), endresTil?.first), beløp = it, valutakode = "NOK") },
                endresTil?.let { BeløpshistorikkPeriode(periode = ÅrMånedsperiode(it.first, null), beløp = it.second, valutakode = "NOK") },
            ),
        ),
    )

    private fun varsletForholdsmessigFordeling(barn: String, gjelderFra: YearMonth) = grunnlag(
        barn = barn,
        type = Grunnlagstype.VARSLET_HJEMMEL,
        innhold = VarsletHjemmelGrunnlag(hjemmel = HjemmelEgetTiltak.BARNELOVA_PARAGRAF_75_ANDRE_LEDD, gjelderFra = gjelderFra),
    )

    // Løpende bidrag for et barn utenfor behandlingen, i hele beregningsperioden. Bidraget er i en utenlandssak, fordi beregningen stopper
    // når BP mangler evne og det finnes norske løpende bidrag utenfor behandlingen.
    private fun løpendeBidragAnnetBarn(beløp: BigDecimal): List<BeregnGrunnlag> = lesFilOgByggRequestGenerisk<List<BeregnGrunnlag>>("src/test/resources/testfiler/barnebidrag/barnebidragV2_eksempel10A_løpende_bidrag.json").map { beregnGrunnlag ->
        beregnGrunnlag.copy(
            periode = beregningsperiode,
            grunnlagListe = beregnGrunnlag.grunnlagListe.map {
                if (it.type == Grunnlagstype.LØPENDE_BIDRAG_PERIODE) {
                    val innhold = it.innhold.deepCopy<ObjectNode>().put("løpendeBeløp", beløp).put("beregnetBeløp", beløp).put("faktiskBeløp", beløp).put("sakskategori", "U")
                    val periode = innhold.get("periode") as ObjectNode
                    if (periode.get("fom").asText() != beregningsperiode.fom.toString()) periode.putNull("til")
                    it.copy(innhold = innhold)
                } else {
                    it
                }
            },
        )
    }

    // Privat avtale for et barn utenfor behandlingen, i en utenlandssak av samme grunn som for løpende bidrag
    private fun privatAvtaleAnnetBarn(beløp: BigDecimal): List<BeregnGrunnlag> = lesFilOgByggRequestGenerisk<List<BeregnGrunnlag>>("src/test/resources/testfiler/barnebidrag/barnebidragV2_eksempel12A_privat_avtale.json").map { beregnGrunnlag ->
        beregnGrunnlag.copy(
            periode = beregningsperiode,
            grunnlagListe = beregnGrunnlag.grunnlagListe.map {
                when (it.type) {
                    Grunnlagstype.PRIVAT_AVTALE_GRUNNLAG -> it.copy(innhold = it.innhold.deepCopy<ObjectNode>().put("sakskategori", "U"))
                    Grunnlagstype.PRIVAT_AVTALE_PERIODE_GRUNNLAG -> it.copy(innhold = it.innhold.deepCopy<ObjectNode>().put("beløp", beløp))
                    else -> it
                }
            },
        )
    }

    private fun grunnlag(barn: String, type: Grunnlagstype, innhold: Any) = GrunnlagDto(
        referanse = "${type.name}_$barn",
        type = type,
        innhold = commonObjectmapper.valueToTree(innhold),
        gjelderBarnReferanse = barn,
    )
}
