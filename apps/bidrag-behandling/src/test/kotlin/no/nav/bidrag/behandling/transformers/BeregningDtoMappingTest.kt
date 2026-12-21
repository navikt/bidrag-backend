package no.nav.bidrag.behandling.transformers

import com.fasterxml.jackson.databind.node.POJONode
import io.kotest.assertions.assertSoftly
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.unmockkObject
import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.dto.v1.beregning.ResultatBarnebidragsberegningPeriodeDto
import no.nav.bidrag.behandling.dto.v1.beregning.ResultatBidragsberegning
import no.nav.bidrag.behandling.dto.v1.beregning.ResultatBidragsberegningBarn
import no.nav.bidrag.behandling.dto.v1.beregning.ResultatForskuddsberegningBarn
import no.nav.bidrag.behandling.dto.v1.beregning.ResultatRolle
import no.nav.bidrag.behandling.dto.v2.behandling.Grunnlagsdatatype
import no.nav.bidrag.behandling.transformers.grunnlag.tilGrunnlagsreferanse
import no.nav.bidrag.behandling.transformers.utgift.tilBeregningDto
import no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak.finnSkalInnkrevesPeriode
import no.nav.bidrag.behandling.utils.stubPersonConsumer
import no.nav.bidrag.behandling.utils.testdata.TestDataPerson
import no.nav.bidrag.behandling.utils.testdata.leggTilGrunnlagBeløpshistorikk
import no.nav.bidrag.behandling.utils.testdata.opprettGyldigBehandlingForBeregningOgVedtak
import no.nav.bidrag.behandling.utils.testdata.opprettInntekt
import no.nav.bidrag.behandling.utils.testdata.opprettStønadPeriodeDto
import no.nav.bidrag.behandling.utils.testdata.oppretteTestbehandling
import no.nav.bidrag.behandling.utils.testdata.oppretteUtgift
import no.nav.bidrag.behandling.utils.testdata.testdataBarn1
import no.nav.bidrag.behandling.utils.testdata.testdataBarn2
import no.nav.bidrag.beregn.barnebidrag.service.orkestrering.BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX
import no.nav.bidrag.commons.service.AppContext
import no.nav.bidrag.domene.enums.behandling.TypeBehandling
import no.nav.bidrag.domene.enums.beregning.Resultatkode
import no.nav.bidrag.domene.enums.beregning.Resultatkode.Companion.erAvvisning
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.diverse.Kilde
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.inntekt.Inntektsrapportering
import no.nav.bidrag.domene.enums.inntekt.Inntektstype
import no.nav.bidrag.domene.enums.person.Sivilstandskode
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.enums.særbidrag.Utgiftstype
import no.nav.bidrag.domene.enums.vedtak.Innkrevingstype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BeregnetBarnebidragResultat
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BidragsberegningOrkestratorRequestV2
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.BidragsberegningResultatBarnV2
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.ResultatVedtakV2
import no.nav.bidrag.transport.behandling.beregning.forskudd.BeregnetForskuddResultat
import no.nav.bidrag.transport.behandling.beregning.forskudd.ResultatBeregning
import no.nav.bidrag.transport.behandling.beregning.forskudd.ResultatPeriode
import no.nav.bidrag.transport.behandling.beregning.særbidrag.BeregnetSærbidragResultat
import no.nav.bidrag.transport.behandling.felles.grunnlag.BeregnetBidragPerBarn
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningAndelAvBidragsevne
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBarnIHusstand
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragTilFordeling
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragsevne
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragspliktigesBeregnedeTotalbidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBoforhold
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningSumBidragTilFordeling
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningSumInntekt
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningVoksneIHusstand
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.InnholdMedReferanse
import no.nav.bidrag.transport.behandling.felles.grunnlag.Person
import no.nav.bidrag.transport.behandling.felles.grunnlag.SivilstandPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.SluttberegningBarnebidragV2
import no.nav.bidrag.transport.behandling.felles.grunnlag.ValutaPar
import no.nav.bidrag.transport.behandling.felles.grunnlag.ValutakursGrunnlag
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.ResultatBeregning as ResultatBeregningBB
import no.nav.bidrag.transport.behandling.beregning.barnebidrag.ResultatPeriode as ResultatPeriodeBB

class BeregningDtoMappingTest {
    @BeforeEach
    fun oppsett() {
        stubPersonConsumer()
    }

    @AfterEach
    fun rydd() {
        unmockkObject(AppContext)
    }

    @Test
    fun `skal mappe beregning resultat til DTO`() {
        val beregningBarn =
            listOf(
                opprettGyldigBeregning(testdataBarn1),
                opprettGyldigBeregning(
                    testdataBarn2,
                ),
            )
        val resultatDto = beregningBarn.tilDto()

        assertSoftly {
            resultatDto.size shouldBe 2
            assertSoftly(resultatDto.find { it.barn.ident!!.verdi == testdataBarn1.ident }!!) {
                barn.navn shouldBe testdataBarn1.navn
                barn.fødselsdato shouldBe testdataBarn1.fødselsdato
                barn.ident!!.verdi shouldBe testdataBarn1.ident
                perioder shouldHaveSize 2
                assertSoftly(perioder[0]) {
                    beløp shouldBe BigDecimal(1000)
                    inntekt shouldBe BigDecimal(2000)
                    antallBarnIHusstanden shouldBe 3
                    regel shouldBe "Regel beregning"
                    sivilstand shouldBe Sivilstandskode.BOR_ALENE_MED_BARN
                }
                assertSoftly(perioder[1]) {
                    beløp shouldBe BigDecimal(2000)
                    inntekt shouldBe BigDecimal(3400)
                    antallBarnIHusstanden shouldBe 3
                    regel shouldBe "Regel beregning"
                    sivilstand shouldBe Sivilstandskode.BOR_ALENE_MED_BARN
                }
            }
        }
    }

    @Test
    fun `skal mappe beregning resultat til DTO for avslag`() {
        val beregningBarn =
            listOf(
                ResultatForskuddsberegningBarn(
                    ResultatRolle(
                        Personident(testdataBarn1.ident),
                        testdataBarn1.navn,
                        testdataBarn1.fødselsdato,
                        stønadstype = Stønadstype.FORSKUDD,
                        referanse = testdataBarn1.tilRolle().tilGrunnlagsreferanse(),
                        erRevurderingsbarn = false,
                    ),
                    løperForskudd = false,
                    BeregnetForskuddResultat(
                        beregnetForskuddPeriodeListe =
                        listOf(
                            ResultatPeriode(
                                periode = ÅrMånedsperiode(LocalDate.parse("2022-01-01"), null),
                                grunnlagsreferanseListe = emptyList(),
                                resultat =
                                ResultatBeregning(
                                    belop = BigDecimal.ZERO,
                                    kode = Resultatkode.BARNETS_INNTEKT,
                                    regel = "",
                                ),
                            ),
                        ),
                    ),
                ),
            )
        val resultatDto = beregningBarn.tilDto()

        assertSoftly {
            resultatDto.size shouldBe 1
            assertSoftly(resultatDto.find { it.barn.ident!!.verdi == testdataBarn1.ident }!!) {
                barn.navn shouldBe testdataBarn1.navn
                barn.fødselsdato shouldBe testdataBarn1.fødselsdato
                barn.ident!!.verdi shouldBe testdataBarn1.ident
                perioder shouldHaveSize 1
                assertSoftly(perioder[0]) {
                    beløp shouldBe BigDecimal(0)
                    inntekt shouldBe BigDecimal(0)
                    antallBarnIHusstanden shouldBe 0
                    regel shouldBe ""
                    resultatKode shouldBe Resultatkode.BARNETS_INNTEKT
                }
            }
        }
    }

    @Test
    fun `skal markere siste periode etter sortering`() {
        val perioder =
            listOf(
                ResultatBarnebidragsberegningPeriodeDto(
                    periode = ÅrMånedsperiode(YearMonth.of(2024, 5), null),
                    vedtakstype = Vedtakstype.ENDRING,
                    resultatKode = Resultatkode.REDUSERT_FORSKUDD_50_PROSENT,
                ),
                ResultatBarnebidragsberegningPeriodeDto(
                    periode = ÅrMånedsperiode(YearMonth.of(2024, 1), null),
                    vedtakstype = Vedtakstype.ENDRING,
                    resultatKode = Resultatkode.REDUSERT_FORSKUDD_50_PROSENT,
                ),
            )

        val markertePerioder = perioder.sortedBy { it.periode.fom }.markerSistePeriode()

        assertSoftly(markertePerioder) {
            shouldHaveSize(2)
            this[0].periode.fom shouldBe YearMonth.of(2024, 1)
            this[0].erSistePeriode shouldBe false
            this[1].periode.fom shouldBe YearMonth.of(2024, 5)
            this[1].erSistePeriode shouldBe true
        }
    }

    @Test
    fun `skal mappe beregning resultat til Dto hvor delberegning inntekt og husstand mangler`() {
        val resultat1 =
            listOf(
                ResultatForskuddsberegningBarn(
                    barn =
                    ResultatRolle(
                        Personident(testdataBarn1.ident),
                        testdataBarn1.navn,
                        testdataBarn1.fødselsdato,
                        referanse = testdataBarn1.tilRolle().tilGrunnlagsreferanse(),
                        erRevurderingsbarn = false,
                    ),
                    resultat =
                    BeregnetForskuddResultat(
                        beregnetForskuddPeriodeListe =
                        listOf(
                            ResultatPeriode(
                                periode = ÅrMånedsperiode("2021-01", "2021-12"),
                                grunnlagsreferanseListe = listOf("sluttberegning1"),
                                resultat =
                                ResultatBeregning(
                                    belop = BigDecimal(1000),
                                    kode = Resultatkode.REDUSERT_FORSKUDD_50_PROSENT,
                                    regel = "regel",
                                ),
                            ),
                        ),
                        grunnlagListe =
                        listOf(
                            GrunnlagDto(
                                type = Grunnlagstype.SLUTTBEREGNING_FORSKUDD,
                                referanse = "sluttberegning1",
                                innhold = POJONode(""),
                                grunnlagsreferanseListe = listOf("sivilstandPeriode1"),
                            ),
                            GrunnlagDto(
                                type = Grunnlagstype.SIVILSTAND_PERIODE,
                                referanse = "sivilstandPeriode1",
                                innhold =
                                POJONode(
                                    SivilstandPeriode(
                                        periode = ÅrMånedsperiode("2021-01", "2021-12"),
                                        sivilstand = Sivilstandskode.BOR_ALENE_MED_BARN,
                                        manueltRegistrert = false,
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            )
        val resultatDto = resultat1.tilDto()

        assertSoftly(resultatDto[0]) {
            barn.navn shouldBe testdataBarn1.navn
            barn.fødselsdato shouldBe testdataBarn1.fødselsdato
            barn.ident!!.verdi shouldBe testdataBarn1.ident
            assertSoftly(perioder[0]) {
                beløp shouldBe BigDecimal(1000)
                inntekt shouldBe BigDecimal(0)
                antallBarnIHusstanden shouldBe 0
                sivilstand shouldBe Sivilstandskode.BOR_ALENE_MED_BARN
            }
        }
    }

    @Test
    fun `skal mappe ResultatBidragsberegning til DTO uten barn`() {
        val resultat =
            ResultatBidragsberegning(
                vedtakstype = Vedtakstype.ENDRING,
                bpHarFullEvneIAllePerioder = true,
                inneholderBeregningForRevurderingsbarn = false,
                resultatBarn = emptyList(),
            )

        val dto = resultat.tilDto(kanFatteVedtakBegrunnelse = null)

        assertSoftly(dto) {
            kanFatteVedtak shouldBe true
            kanFatteVedtakBegrunnelse.shouldBeNull()
            resultatBarn shouldHaveSize 0
            skalFatteVedtakForRevurderingsbarn shouldBe false
            kanFatteVedtakForRevurderingsbarn shouldBe false
        }
    }

    @Test
    fun `skal sette kanFatteVedtak til false nar begrunnelse er satt`() {
        val resultat =
            ResultatBidragsberegning(
                vedtakstype = Vedtakstype.ENDRING,
                resultatBarn = emptyList(),
            )

        val dto = resultat.tilDto(kanFatteVedtakBegrunnelse = "Mangler grunnlag")

        assertSoftly(dto) {
            kanFatteVedtak shouldBe false
            kanFatteVedtakBegrunnelse shouldBe "Mangler grunnlag"
        }
    }

    @Test
    fun `skal mappe ResultatBidragsberegning med barn og sortere resultatBarn etter fodselsdato`() {
        val søknadsbarn =
            opprettResultatBidragsberegningBarn(
                testDataPerson = testdataBarn2,
                referanse = "barn2",
                erRevurderingsbarn = false,
            )
        val yngreBarn =
            opprettResultatBidragsberegningBarn(
                testDataPerson = testdataBarn1,
                referanse = "barn1",
                erRevurderingsbarn = false,
            )

        val resultat =
            ResultatBidragsberegning(
                vedtakstype = Vedtakstype.INNKREVING,
                resultatBarn = listOf(søknadsbarn, yngreBarn),
            )

        val dto = resultat.tilDto(kanFatteVedtakBegrunnelse = null)

        assertSoftly(dto) {
            resultatBarn shouldHaveSize 2
            // Yngste barnet (senere fødselsdato) skal komme sist
            resultatBarn.last().barn.fødselsdatoSortering shouldBe
                resultatBarn.maxOf { it.barn.fødselsdatoSortering }
            resultatBarn.forEach {
                it.perioder shouldHaveSize 0
                it.resultatUtenBeregning shouldBe true
                it.medInnkreving shouldBe true
                it.erAvvisning shouldBe false
            }
        }
    }

    @Test
    fun `skal markere erAvvisning nar avslagskode er en avvisningskode`() {
        val avvisningskode = Resultatkode.entries.first { it.erAvvisning() }
        val barn =
            opprettResultatBidragsberegningBarn(
                testDataPerson = testdataBarn1,
                referanse = "barn1",
                erRevurderingsbarn = false,
                avslagskode = avvisningskode,
            )

        val resultat =
            ResultatBidragsberegning(
                vedtakstype = Vedtakstype.ENDRING,
                resultatBarn = listOf(barn),
            )

        val dto = resultat.tilDto(kanFatteVedtakBegrunnelse = null)

        assertSoftly(dto.resultatBarn.single()) {
            erAvvisning shouldBe true
        }
    }

    @Test
    fun `skal mappe BeregnetSaerbidragResultat til DTO`() {
        val behandling = oppretteTestbehandling(behandlingstype = TypeBehandling.SÆRBIDRAG, inkludereBoforhold = false, inkludereSivilstand = false)
        behandling.utgift = oppretteUtgift(behandling, Utgiftstype.KLÆR.name, medId = true)

        val beregnetResultat =
            BeregnetSærbidragResultat(
                beregnetSærbidragPeriodeListe =
                listOf(
                    no.nav.bidrag.transport.behandling.beregning.særbidrag.ResultatPeriode(
                        periode = ÅrMånedsperiode(behandling.virkningstidspunkt!!, null),
                        resultat =
                        no.nav.bidrag.transport.behandling.beregning.særbidrag.ResultatBeregning(
                            beløp = BigDecimal(2500),
                            resultatkode = Resultatkode.SÆRBIDRAG_INNVILGET,
                        ),
                        grunnlagsreferanseListe = emptyList(),
                    ),
                ),
                grunnlagListe = emptyList(),
            )

        val dto = beregnetResultat.tilDto(behandling)

        assertSoftly(dto) {
            resultat shouldBe BigDecimal(2500)
            resultatKode shouldBe Resultatkode.SÆRBIDRAG_INNVILGET
            periode.fom shouldBe YearMonth.from(behandling.virkningstidspunkt!!)
            utgiftsposter shouldHaveSize 1
            beregning shouldBe behandling.utgift?.tilBeregningDto()
        }
    }

    @Test
    fun `skal ikke sette innkrevesFraPerioder når endelig resultat ikke har perioder`() {
        val behandling = opprettBehandlingUtenInnkrevingMedBeløpshistorikk()
        val søknadsbarn = behandling.søknadsbarn.first()
        behandling.finnSkalInnkrevesPeriode(søknadsbarn).shouldNotBeEmpty()

        val resultat = mapTilBeregningresultatBarn(behandling, endeligResultat = opprettEndeligResultat(emptyList()))

        resultat.innkrevesFraPerioder.shouldBeEmpty()
    }

    @Test
    fun `skal ikke sette innkrevesFraPerioder når endelig resultat mangler`() {
        val behandling = opprettBehandlingUtenInnkrevingMedBeløpshistorikk()

        val resultat = mapTilBeregningresultatBarn(behandling, endeligResultat = null)

        resultat.innkrevesFraPerioder.shouldBeEmpty()
    }

    @Test
    fun `skal sette innkrevesFraPerioder når endelig resultat har perioder`() {
        val behandling = opprettBehandlingUtenInnkrevingMedBeløpshistorikk()
        val søknadsbarn = behandling.søknadsbarn.first()
        val endeligResultat =
            opprettEndeligResultat(
                listOf(
                    ResultatPeriodeBB(
                        periode = ÅrMånedsperiode(behandling.virkningstidspunkt!!, null),
                        resultat = ResultatBeregningBB(BigDecimal(1000)),
                        grunnlagsreferanseListe = emptyList(),
                    ),
                ),
            )

        val resultat = mapTilBeregningresultatBarn(behandling, endeligResultat = endeligResultat)

        resultat.innkrevesFraPerioder shouldBe behandling.finnSkalInnkrevesPeriode(søknadsbarn)
        resultat.innkrevesFraPerioder.shouldNotBeEmpty()
    }

    private fun opprettBehandlingUtenInnkrevingMedBeløpshistorikk(): Behandling {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(true, typeBehandling = TypeBehandling.BIDRAG)
        behandling.innkrevingstype = Innkrevingstype.UTEN_INNKREVING
        behandling.leggTilGrunnlagBeløpshistorikk(
            Grunnlagsdatatype.BELØPSHISTORIKK_BIDRAG,
            behandling.søknadsbarn.first(),
            listOf(
                opprettStønadPeriodeDto(
                    ÅrMånedsperiode(behandling.virkningstidspunkt!!.plusMonths(2), null),
                    beløp = BigDecimal("2000"),
                ),
            ),
        )
        return behandling
    }

    private fun opprettEndeligResultat(perioder: List<ResultatPeriodeBB>) = ResultatVedtakV2(
        periodeListe = perioder,
        vedtakstype = Vedtakstype.FASTSETTELSE,
        beregnet = true,
    )

    private fun mapTilBeregningresultatBarn(
        behandling: Behandling,
        endeligResultat: ResultatVedtakV2?,
    ) = mapTilBeregningresultatBarn(
        søknadsbarn = behandling.søknadsbarn.first(),
        erAvvistRevurdering = false,
        resultatBarn =
        BidragsberegningResultatBarnV2(
            søknadsbarnreferanse = behandling.søknadsbarn.first().tilGrunnlagsreferanse(),
            resultatVedtakListe = listOfNotNull(endeligResultat),
        ),
        grunnlagBarn = emptyList(),
        grunnlagBeregning =
        BidragsberegningOrkestratorRequestV2(
            beregningsperiode = ÅrMånedsperiode(behandling.virkningstidspunkt!!, null),
            beregningBarn = emptyList(),
            grunnlagsliste = emptyList(),
        ),
        behandling = behandling,
        endeligResultat = endeligResultat,
    )

    private fun opprettResultatBidragsberegningBarn(
        testDataPerson: TestDataPerson,
        referanse: String,
        erRevurderingsbarn: Boolean,
        avslagskode: Resultatkode? = null,
    ) = ResultatBidragsberegningBarn(
        barn =
        ResultatRolle(
            ident = Personident(testDataPerson.ident),
            navn = testDataPerson.navn,
            fødselsdato = testDataPerson.fødselsdato,
            referanse = referanse,
            stønadstype = Stønadstype.BIDRAG,
            erRevurderingsbarn = erRevurderingsbarn,
        ),
        resultat =
        BeregnetBarnebidragResultat(
            beregnetBarnebidragPeriodeListe = emptyList(),
            grunnlagListe = emptyList(),
        ),
        avslagskode = avslagskode,
        opphørsdato = null,
        løperBidrag = true,
    )

    private fun opprettGyldigBeregning(testDataPerson: TestDataPerson) = ResultatForskuddsberegningBarn(
        barn =
        ResultatRolle(
            Personident(testDataPerson.ident),
            testDataPerson.navn,
            testDataPerson.fødselsdato,
            referanse = testdataBarn1.tilRolle().tilGrunnlagsreferanse(),
            erRevurderingsbarn = false,
        ),
        resultat =
        BeregnetForskuddResultat(
            beregnetForskuddPeriodeListe =
            listOf(
                ResultatPeriode(
                    periode = ÅrMånedsperiode("2021-01", "2021-12"),
                    grunnlagsreferanseListe = listOf("sluttberegning1"),
                    resultat =
                    ResultatBeregning(
                        belop = BigDecimal(1000),
                        kode = Resultatkode.REDUSERT_FORSKUDD_50_PROSENT,
                        regel = "Regel beregning",
                    ),
                ),
                ResultatPeriode(
                    periode = ÅrMånedsperiode("2022-01", "2022-12"),
                    grunnlagsreferanseListe = listOf("sluttberegning2"),
                    resultat =
                    ResultatBeregning(
                        belop = BigDecimal(2000),
                        kode = Resultatkode.FORHØYET_FORSKUDD_100_PROSENT,
                        regel = "Regel beregning",
                    ),
                ),
            ),
            grunnlagListe =
            listOf(
                GrunnlagDto(
                    type = Grunnlagstype.SLUTTBEREGNING_FORSKUDD,
                    referanse = "sluttberegning1",
                    innhold = POJONode(""),
                    grunnlagsreferanseListe =
                    listOf(
                        "delberegningInntekt1",
                        "delberegningBarnIHusstand1",
                        "sivilstandPeriode1",
                    ),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.SLUTTBEREGNING_FORSKUDD,
                    referanse = "sluttberegning2",
                    innhold = POJONode(""),
                    grunnlagsreferanseListe =
                    listOf(
                        "delberegningInntekt2",
                        "delberegningBarnIHusstand1",
                        "sivilstandPeriode1",
                    ),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.DELBEREGNING_SUM_INNTEKT,
                    referanse = "delberegningInntekt1",
                    innhold =
                    POJONode(
                        DelberegningSumInntekt(
                            periode = ÅrMånedsperiode("2021-01", "2021-12"),
                            totalinntekt = BigDecimal(2000),
                        ),
                    ),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.DELBEREGNING_SUM_INNTEKT,
                    referanse = "delberegningInntekt2",
                    innhold =
                    POJONode(
                        DelberegningSumInntekt(
                            periode = ÅrMånedsperiode("2022-01", "2022-12"),
                            totalinntekt = BigDecimal(3400),
                        ),
                    ),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.DELBEREGNING_BARN_I_HUSSTAND,
                    referanse = "delberegningBarnIHusstand1",
                    innhold =
                    POJONode(
                        DelberegningBarnIHusstand(
                            periode = ÅrMånedsperiode("2021-01", "2021-12"),
                            antallBarn = 3.0,
                        ),
                    ),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.SIVILSTAND_PERIODE,
                    referanse = "sivilstandPeriode1",
                    innhold =
                    POJONode(
                        SivilstandPeriode(
                            periode = ÅrMånedsperiode("2021-01", "2021-12"),
                            sivilstand = Sivilstandskode.BOR_ALENE_MED_BARN,
                            manueltRegistrert = false,
                        ),
                    ),
                ),
            ),
        ),
    )

    @Test
    fun `skal ikke ta med skattefrie barnetillegg i beregnet inntekt`() {
        val behandling = opprettGyldigBehandlingForBeregningOgVedtak(true, typeBehandling = TypeBehandling.BIDRAG)
        val bidragspliktig = behandling.bidragspliktig!!
        behandling.inntekter.removeIf { it.type == Inntektsrapportering.BARNETILLEGG }
        behandling.inntekter.add(
            opprettInntekt(
                datoFom = YearMonth.parse("2023-02"),
                type = Inntektsrapportering.BARNETILLEGG,
                kilde = Kilde.MANUELL,
                beløp = BigDecimal(50400),
                inntektstyper = listOf(
                    Inntektstype.BARNETILLEGG_PENSJON to BigDecimal(20400),
                    Inntektstype.BARNETILLEGG_FORSVARET to BigDecimal(30000),
                ),
                behandling = behandling,
                gjelderRolle = bidragspliktig,
            ),
        )
        behandling.inntekter.add(
            opprettInntekt(
                datoFom = YearMonth.parse("2023-02"),
                type = Inntektsrapportering.BARNETILLEGG,
                kilde = Kilde.MANUELL,
                beløp = BigDecimal(12000),
                inntektstyper = listOf(Inntektstype.BARNETILLEGG_FORSVARET to BigDecimal(12000)),
                behandling = behandling,
                gjelderRolle = bidragspliktig,
            ),
        )

        val barnetillegg = behandling.tilInntektberegningDto(bidragspliktig).grunnlagListe
            .filter { it.inntektsrapportering == Inntektsrapportering.BARNETILLEGG }

        barnetillegg shouldHaveSize 1
        barnetillegg.first().beløp.compareTo(BigDecimal(20400)) shouldBe 0
    }

    @Test
    fun `skal hente barnets inntekt for søknadsbarnet i perioden når det er flere søknadsbarn`() {
        fun sumInntekt(
            referanse: String,
            gjelderReferanse: String,
            totalinntekt: Int,
        ) = GrunnlagDto(
            type = Grunnlagstype.DELBEREGNING_SUM_INNTEKT,
            referanse = referanse,
            gjelderReferanse = gjelderReferanse,
            innhold = POJONode(DelberegningSumInntekt(periode = ÅrMånedsperiode(YearMonth.parse("2026-01"), null), totalinntekt = BigDecimal(totalinntekt))),
        )
        val grunnlagListe =
            listOf(
                GrunnlagDto(type = Grunnlagstype.PERSON_SØKNADSBARN, referanse = "person_barn1", innhold = POJONode(emptyMap<String, Any>())),
                GrunnlagDto(type = Grunnlagstype.PERSON_SØKNADSBARN, referanse = "person_barn2", innhold = POJONode(emptyMap<String, Any>())),
                sumInntekt("sum_inntekt_barn1", "person_barn1", 100000),
                sumInntekt("sum_inntekt_barn2", "person_barn2", 0),
                // Grunnlaget til barn 2 refererer også til inntekten til barn 1, slik BPs totale underholdskostnad gjør
                GrunnlagDto(
                    type = Grunnlagstype.DELBEREGNING_UNDERHOLDSKOSTNAD,
                    referanse = "underholdskostnad_barn1",
                    innhold = POJONode(emptyMap<String, Any>()),
                    grunnlagsreferanseListe = listOf("sum_inntekt_barn1"),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG,
                    referanse = "sluttberegning_barn2",
                    innhold = POJONode(emptyMap<String, Any>()),
                    grunnlagsreferanseListe = listOf("sum_inntekt_barn2", "underholdskostnad_barn1"),
                ),
            )

        val inntekter = grunnlagListe.byggResultatInntekter(listOf("sluttberegning_barn2"), søknadsbarnReferanse = "person_barn2")

        inntekter.inntektBarn!!.compareTo(BigDecimal.ZERO) shouldBe 0
    }

    @Test
    fun `skal hente valutakurs per barn fra barnets valutakursGrunnlagsreferanse og gi null for NOK`() {
        val periode = ÅrMånedsperiode(YearMonth.of(2026, 1), YearMonth.of(2026, 2))
        val barnEurIdent = "11111111111"
        val barnSekIdent = "22222222222"
        val barnNokIdent = "33333333333"

        fun beregnetBidrag(
            gjelderBarn: String,
            valutakode: Valutakode,
            valutakursGrunnlagsreferanse: String?,
        ) = BeregnetBidragPerBarn(
            gjelderBarn = gjelderBarn,
            saksnummer = Saksnummer("1234567"),
            løpendeBeløp = BigDecimal(100),
            valutakode = valutakode,
            samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0,
            samværsfradrag = BigDecimal.ZERO,
            beregnetBeløp = BigDecimal(100),
            faktiskBeløp = BigDecimal(100),
            reduksjonUnderholdskostnad = BigDecimal.ZERO,
            beregnetBidrag = BigDecimal(100),
            valutakursGrunnlagsreferanse = valutakursGrunnlagsreferanse,
        )

        val grunnlagListe =
            listOf(
                GrunnlagDto(
                    type = Grunnlagstype.PERSON_SØKNADSBARN,
                    referanse = "person_eur",
                    innhold = POJONode(Person(ident = Personident(barnEurIdent), fødselsdato = LocalDate.of(2015, 1, 1))),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.PERSON_SØKNADSBARN,
                    referanse = "person_sek",
                    innhold = POJONode(Person(ident = Personident(barnSekIdent), fødselsdato = LocalDate.of(2016, 1, 1))),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.PERSON_SØKNADSBARN,
                    referanse = "person_nok",
                    innhold = POJONode(Person(ident = Personident(barnNokIdent), fødselsdato = LocalDate.of(2017, 1, 1))),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.VALUTAKURS_GRUNNLAG,
                    referanse = "valutakurs_eur",
                    innhold =
                    POJONode(
                        ValutakursGrunnlag(
                            periode = periode,
                            valutakursListe =
                            listOf(
                                ValutaPar(Valutakode.NOK, Valutakode.EUR, BigDecimal("0.087")),
                                ValutaPar(Valutakode.EUR, Valutakode.NOK, BigDecimal("11.45")),
                            ),
                        ),
                    ),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.VALUTAKURS_GRUNNLAG,
                    referanse = "valutakurs_sek",
                    innhold =
                    POJONode(
                        ValutakursGrunnlag(
                            periode = periode,
                            valutakursListe =
                            listOf(
                                ValutaPar(Valutakode.NOK, Valutakode.SEK, BigDecimal("0.96")),
                                ValutaPar(Valutakode.SEK, Valutakode.NOK, BigDecimal("1.04")),
                            ),
                        ),
                    ),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG,
                    referanse = "delberegning_totalbidrag",
                    innhold =
                    POJONode(
                        DelberegningBidragspliktigesBeregnedeTotalbidrag(
                            periode = periode,
                            bidragspliktigesBeregnedeTotalbidrag = BigDecimal(2000),
                            beregnetBidragPerBarnListe =
                            listOf(
                                beregnetBidrag("person_eur", Valutakode.EUR, "valutakurs_eur"),
                                beregnetBidrag("person_sek", Valutakode.SEK, "valutakurs_sek"),
                                beregnetBidrag("person_nok", Valutakode.NOK, null),
                            ),
                        ),
                    ),
                    grunnlagsreferanseListe = listOf("valutakurs_eur", "valutakurs_sek"),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.SLUTTBEREGNING_SÆRBIDRAG,
                    referanse = "sluttberegning",
                    innhold = POJONode(emptyMap<String, Any>()),
                    grunnlagsreferanseListe = listOf("delberegning_totalbidrag"),
                ),
            )

        val resultat = grunnlagListe.finnDelberegningBPsBeregnedeTotalbidrag(listOf("sluttberegning"))!!

        assertSoftly(resultat.beregnetBidragPerBarnListe) {
            shouldHaveSize(3)
            find { it.personidentBarn == barnEurIdent }!!.valutakurs shouldBe BigDecimal("11.45")
            find { it.personidentBarn == barnSekIdent }!!.valutakurs shouldBe BigDecimal("1.04")
            find { it.personidentBarn == barnNokIdent }!!.valutakurs.shouldBeNull()
        }
    }

    @Test
    fun `skal bruke hvert barns spesifikke valutakursgrunnlag når flere grunnlag har samme valuta`() {
        val periode = ÅrMånedsperiode(YearMonth.of(2026, 1), YearMonth.of(2026, 2))
        val barn1Ident = "11111111111"
        val barn2Ident = "22222222222"

        fun beregnetBidrag(
            gjelderBarn: String,
            valutakursGrunnlagsreferanse: String,
        ) = BeregnetBidragPerBarn(
            gjelderBarn = gjelderBarn,
            saksnummer = Saksnummer("1234567"),
            løpendeBeløp = BigDecimal(100),
            valutakode = Valutakode.EUR,
            samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0,
            samværsfradrag = BigDecimal.ZERO,
            beregnetBeløp = BigDecimal(100),
            faktiskBeløp = BigDecimal(100),
            reduksjonUnderholdskostnad = BigDecimal.ZERO,
            beregnetBidrag = BigDecimal(100),
            valutakursGrunnlagsreferanse = valutakursGrunnlagsreferanse,
        )

        val grunnlagListe =
            listOf(
                GrunnlagDto(
                    type = Grunnlagstype.PERSON_SØKNADSBARN,
                    referanse = "person_1",
                    innhold = POJONode(Person(ident = Personident(barn1Ident), fødselsdato = LocalDate.of(2015, 1, 1))),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.PERSON_SØKNADSBARN,
                    referanse = "person_2",
                    innhold = POJONode(Person(ident = Personident(barn2Ident), fødselsdato = LocalDate.of(2016, 1, 1))),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.VALUTAKURS_GRUNNLAG,
                    referanse = "valutakurs_eur_1",
                    innhold =
                    POJONode(
                        ValutakursGrunnlag(
                            periode = periode,
                            valutakursListe = listOf(ValutaPar(Valutakode.EUR, Valutakode.NOK, BigDecimal("11.45"))),
                        ),
                    ),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.VALUTAKURS_GRUNNLAG,
                    referanse = "valutakurs_eur_2",
                    innhold =
                    POJONode(
                        ValutakursGrunnlag(
                            periode = periode,
                            valutakursListe = listOf(ValutaPar(Valutakode.EUR, Valutakode.NOK, BigDecimal("11.80"))),
                        ),
                    ),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG,
                    referanse = "delberegning_totalbidrag",
                    innhold =
                    POJONode(
                        DelberegningBidragspliktigesBeregnedeTotalbidrag(
                            periode = periode,
                            bidragspliktigesBeregnedeTotalbidrag = BigDecimal(2000),
                            beregnetBidragPerBarnListe =
                            listOf(
                                beregnetBidrag("person_1", "valutakurs_eur_1"),
                                beregnetBidrag("person_2", "valutakurs_eur_2"),
                            ),
                        ),
                    ),
                    grunnlagsreferanseListe = listOf("valutakurs_eur_1", "valutakurs_eur_2"),
                ),
                GrunnlagDto(
                    type = Grunnlagstype.SLUTTBEREGNING_SÆRBIDRAG,
                    referanse = "sluttberegning",
                    innhold = POJONode(emptyMap<String, Any>()),
                    grunnlagsreferanseListe = listOf("delberegning_totalbidrag"),
                ),
            )

        val resultat = grunnlagListe.finnDelberegningBPsBeregnedeTotalbidrag(listOf("sluttberegning"))!!

        assertSoftly(resultat.beregnetBidragPerBarnListe) {
            shouldHaveSize(2)
            find { it.personidentBarn == barn1Ident }!!.valutakurs shouldBe BigDecimal("11.45")
            find { it.personidentBarn == barn2Ident }!!.valutakurs shouldBe BigDecimal("11.80")
        }
    }

    @Test
    fun `skal velge sum bidrag til fordeling som overlapper fra slutten er eksklusiv`() {
        val periodeSeptember = ÅrMånedsperiode("2026-09", "2026-10")
        val periodeOktober = ÅrMånedsperiode("2026-10", "2026-11")
        val september =
            sumBidragTilFordeling(
                referanse = "sum_bidrag_september",
                periode = periodeSeptember,
                sumBidragTilFordeling = 1000,
            )
        val oktober =
            sumBidragTilFordeling(
                referanse = "sum_bidrag_oktober",
                periode = periodeOktober,
                sumBidragTilFordeling = 2000,
            )

        val resultat = listOf(oktober, september).finnFørsteSomOverlapper(periodeSeptember)

        resultat shouldBe september
    }

    @Test
    fun `skal velge periode som overlapper og er løpende selv om forrige slutter på samme periode som sammenlignes starter på samme dato `() {
        val periode1Btf =
            sumBidragTilFordeling(
                referanse = "sum_bidrag_1",
                periode = ÅrMånedsperiode(YearMonth.of(2026, 9), YearMonth.of(2026, 10)),
                sumBidragTilFordeling = 1000,
            )
        val periode2Btf =
            sumBidragTilFordeling(
                referanse = "sum_bidrag_2",
                periode = ÅrMånedsperiode(YearMonth.of(2026, 10), null),
                sumBidragTilFordeling = 2000,
            )

        val resultat = listOf(periode1Btf, periode2Btf).finnFørsteSomOverlapper(ÅrMånedsperiode(YearMonth.of(2026, 10), null))

        resultat shouldBe periode2Btf
    }

    @Test
    fun `skal bruke sum bidrag til fordeling fra 2A som er referert fra sluttberegning for hver splittet periode`() {
        val periode1 = ÅrMånedsperiode(YearMonth.of(2026, 7), YearMonth.of(2026, 10))
        val periode2 = ÅrMånedsperiode(YearMonth.of(2026, 10), YearMonth.of(2027, 7))
        val helPeriode = ÅrMånedsperiode(YearMonth.of(2026, 7), YearMonth.of(2027, 7))

        val sum2APeriode1 =
            sumBidragTilFordeling(
                referanse = "delberegning_sum_bidrag_til_fordeling_202607$BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX",
                periode = periode1,
                sumBidragTilFordeling = 2510,
            )
        val sum2APeriode2 =
            sumBidragTilFordeling(
                referanse = "delberegning_sum_bidrag_til_fordeling_202610$BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX",
                periode = periode2,
                sumBidragTilFordeling = 4000,
            )
        val sum2B =
            sumBidragTilFordeling(
                referanse = "delberegning_sum_bidrag_til_fordeling_202607",
                periode = helPeriode,
                sumBidragTilFordeling = 3500,
            )
        val bidragTilFordeling =
            GrunnlagDto(
                type = Grunnlagstype.DELBEREGNING_BIDRAG_TIL_FORDELING,
                referanse = "delberegning_bidrag_til_fordeling_202607",
                innhold =
                POJONode(
                    DelberegningBidragTilFordeling(
                        periode = helPeriode,
                        bidragTilFordeling = BigDecimal(1500),
                        uMinusNettoBarnetilleggBM = BigDecimal(5000),
                        bpAndelAvUMinusSamværsfradrag = BigDecimal(1500),
                    ),
                ),
            )
        val andelAvBidragsevne =
            GrunnlagDto(
                type = Grunnlagstype.DELBEREGNING_ANDEL_AV_BIDRAGSEVNE,
                referanse = "delberegning_andel_av_bidragsevne_202607",
                innhold =
                POJONode(
                    DelberegningAndelAvBidragsevne(
                        periode = helPeriode,
                        andelAvEvneBeløp = BigDecimal(1000),
                        andelAvSumBidragTilFordelingFaktor = BigDecimal("0.5"),
                        sumBidragTilFordelingJustertForPrioriterteBidrag = BigDecimal(3500),
                        bidragEtterFordeling = BigDecimal(1000),
                        evneJustertForPrioriterteBidrag = BigDecimal(2000),
                        harBPFullEvne = false,
                    ),
                ),
                grunnlagsreferanseListe = listOf(sum2B.referanse, bidragTilFordeling.referanse),
            )
        val voksneIHusstand =
            GrunnlagDto(
                type = Grunnlagstype.DELBEREGNING_VOKSNE_I_HUSSTAND,
                referanse = "delberegning_voksne_i_husstand_202607",
                innhold = POJONode(DelberegningVoksneIHusstand(periode = helPeriode, borMedAndreVoksne = false)),
            )
        val barnIHusstand =
            GrunnlagDto(
                type = Grunnlagstype.DELBEREGNING_BARN_I_HUSSTAND,
                referanse = "delberegning_barn_i_husstand_202607",
                innhold = POJONode(DelberegningBarnIHusstand(periode = helPeriode, antallBarn = 0.0)),
            )
        val boforhold =
            GrunnlagDto(
                type = Grunnlagstype.DELBEREGNING_BOFORHOLD,
                referanse = "delberegning_boforhold_202607",
                innhold =
                POJONode(
                    DelberegningBoforhold(
                        periode = helPeriode,
                        antallBarn = 0.0,
                        borMedAndreVoksne = false,
                    ),
                ),
                grunnlagsreferanseListe = listOf(voksneIHusstand.referanse, barnIHusstand.referanse),
            )
        val bidragsevne =
            GrunnlagDto(
                type = Grunnlagstype.DELBEREGNING_BIDRAGSEVNE,
                referanse = "delberegning_bidragsevne_202607",
                innhold =
                POJONode(
                    DelberegningBidragsevne(
                        periode = helPeriode,
                        beløp = BigDecimal(2000),
                        skatt =
                        DelberegningBidragsevne.Skatt(
                            minstefradrag = BigDecimal.ZERO,
                            skattAlminneligInntekt = BigDecimal.ZERO,
                            trinnskatt = BigDecimal.ZERO,
                            trygdeavgift = BigDecimal.ZERO,
                            sumSkatt = BigDecimal.ZERO,
                        ),
                        underholdBarnEgenHusstand = BigDecimal.ZERO,
                    ),
                ),
                grunnlagsreferanseListe = listOf(boforhold.referanse),
            )
        val sluttberegningPeriode1 =
            GrunnlagDto(
                type = Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG,
                referanse = "sluttberegning_202607",
                innhold = POJONode(SluttberegningBarnebidragV2(periode = periode1, beregnetBeløp = BigDecimal(1000), resultatBeløp = BigDecimal(1000))),
                grunnlagsreferanseListe = listOf(andelAvBidragsevne.referanse, bidragsevne.referanse, sum2APeriode1.referanse),
            )
        val sluttberegningPeriode2 =
            GrunnlagDto(
                type = Grunnlagstype.SLUTTBEREGNING_BARNEBIDRAG,
                referanse = "sluttberegning_202610",
                innhold = POJONode(SluttberegningBarnebidragV2(periode = periode2, beregnetBeløp = BigDecimal(1000), resultatBeløp = BigDecimal(1000))),
                grunnlagsreferanseListe = listOf(andelAvBidragsevne.referanse, bidragsevne.referanse, sum2APeriode2.referanse),
            )

        val grunnlagsliste: List<GrunnlagDto> =
            listOf(
                sum2APeriode1.grunnlag as GrunnlagDto,
                sum2APeriode2.grunnlag as GrunnlagDto,
                sum2B.grunnlag as GrunnlagDto,
                bidragTilFordeling,
                andelAvBidragsevne,
                voksneIHusstand,
                barnIHusstand,
                boforhold,
                bidragsevne,
                sluttberegningPeriode1,
                sluttberegningPeriode2,
            )

        val detaljerPeriode1 = grunnlagsliste.byggGrunnlagForholdsmessigFordeling(listOf(sluttberegningPeriode1.referanse), periode1)
        val detaljerPeriode2 = grunnlagsliste.byggGrunnlagForholdsmessigFordeling(listOf(sluttberegningPeriode2.referanse), periode2)

        assertSoftly {
            detaljerPeriode1?.beregningFordelingAvBidragSjekkEvnesprekk?.sumBidragTilFordeling shouldBe BigDecimal(2510)
            detaljerPeriode2?.beregningFordelingAvBidragSjekkEvnesprekk?.sumBidragTilFordeling shouldBe BigDecimal(4000)
        }
    }

    @Test
    fun `skal ikke summere løpende bidrag fra både 2A og 2B i evnesjekken`() {
        val periode = ÅrMånedsperiode(YearMonth.of(2026, 7), YearMonth.of(2027, 7))
        val løpendeBidrag = BigDecimal(3000)
        val sum2A =
            sumBidragTilFordeling(
                referanse = "delberegning_sum_bidrag_til_fordeling_202607$BARNEBIDRAG_BEREGNING_GRUNNLAGSREFERANSE_SJEKK_EVNESPREKK_ETTER_FF_POSTFIX",
                periode = periode,
                sumBidragTilFordeling = løpendeBidrag.intValueExact(),
            )
        val sum2B =
            sumBidragTilFordeling(
                referanse = "delberegning_sum_bidrag_til_fordeling_202607",
                periode = periode,
                sumBidragTilFordeling = løpendeBidrag.intValueExact(),
            )

        val evnesjekkSummer = listOf(sum2A, sum2B).filtrerUtEvnesjekk2A()

        evnesjekkSummer shouldHaveSize 1
        evnesjekkSummer.single().referanse shouldBe sum2B.referanse
        evnesjekkSummer.single().innhold.sumBidragTilFordeling shouldBe løpendeBidrag
    }

    private fun sumBidragTilFordeling(
        referanse: String,
        periode: ÅrMånedsperiode,
        sumBidragTilFordeling: Int,
    ): InnholdMedReferanse<DelberegningSumBidragTilFordeling> {
        val innhold =
            DelberegningSumBidragTilFordeling(
                periode = periode,
                sumBidragTilFordeling = BigDecimal(sumBidragTilFordeling),
            )
        return InnholdMedReferanse(
            referanse = referanse,
            innhold = innhold,
            grunnlag =
            GrunnlagDto(
                type = Grunnlagstype.DELBEREGNING_SUM_BIDRAG_TIL_FORDELING,
                referanse = referanse,
                innhold = POJONode(innhold),
            ),
        )
    }
}
