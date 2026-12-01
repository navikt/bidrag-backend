package no.nav.bidrag.beregn.særbidrag.api

import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.databind.node.POJONode
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkObject
import io.mockk.verify
import no.nav.bidrag.beregn.core.consumer.ValutakursConsumer
import no.nav.bidrag.beregn.core.consumer.ValutakursgrunnlagResponse
import no.nav.bidrag.beregn.core.exception.UgyldigInputException
import no.nav.bidrag.beregn.core.service.ValutakursService
import no.nav.bidrag.beregn.særbidrag.BeregnSærbidragApi
import no.nav.bidrag.beregn.særbidrag.testdata.SjablonApiStub
import no.nav.bidrag.commons.service.sjablon.Samværsfradrag
import no.nav.bidrag.commons.service.sjablon.SjablonProvider
import no.nav.bidrag.domene.enums.beregning.Resultatkode
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.samhandler.Valutakode
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.domene.sak.Saksnummer
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.beregning.felles.BeregnGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragsevne
import no.nav.bidrag.transport.behandling.felles.grunnlag.DelberegningBidragspliktigesBeregnedeTotalbidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.GrunnlagDto
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidrag
import no.nav.bidrag.transport.behandling.felles.grunnlag.LøpendeBidragGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.SjablonSamværsfradragPeriode
import no.nav.bidrag.transport.behandling.felles.grunnlag.SærbidragRimeligÅInnvilgeGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.ValutaPar
import no.nav.bidrag.transport.behandling.felles.grunnlag.ValutakursGrunnlag
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
import no.nav.bidrag.transport.felles.commonObjectmapper
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.SoftAssertions.assertSoftly
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.core.env.MapPropertySource
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestTemplate
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import java.time.YearMonth

internal class ValutaIEvnevurderingTest {
    private val api = BeregnSærbidragApi()

    @ParameterizedTest
    @CsvSource("2021-01", "2021-07")
    fun `skal hente tilgrensende halvår uten tomme eller dupliserte kursgrunnlag`(halvårsstart: YearMonth) {
        // Given
        val consumer = mockk<ValutakursConsumer>()
        val førsteHalvårsstart = halvårsstart.minusMonths(6)
        val oppgitt = kursgrunnlag(ÅrMånedsperiode(halvårsstart, halvårsstart.plusMonths(1)), "6")
        every { consumer.hentValutakurs(Valutakode.EUR, any()) } answers {
            val dato = secondArg<java.time.LocalDate>()
            ValutakursgrunnlagResponse(
                brukFra = dato.atStartOfDay(),
                brukTil = dato.plusMonths(6).atStartOfDay(),
                kurs = BigDecimal("8"),
                multiplikator = 0,
                basisvaluta = Valutakode.EUR,
                kvoteringsvaluta = Valutakode.NOK,
                feiletHenting = false,
            )
        }

        // When
        val resultat = BeregnSærbidragApi(ValutakursService(consumer)).beregn(
            grunnlagForPeriode(ÅrMånedsperiode(halvårsstart.minusMonths(1), halvårsstart.plusMonths(2)), oppgitt),
            Vedtakstype.FASTSETTELSE,
        )

        // Then
        val kurser = resultat.grunnlagListe.filter { it.type == Grunnlagstype.VALUTAKURS_GRUNNLAG }
        val kursinnhold = kurser.filter { it.referanse != oppgitt.referanse }
            .map { it.innholdTilObjekt<ValutakursGrunnlag>() }.sortedBy { it.periode!!.fom }
        assertThat(kurser).hasSize(3)
        assertThat(kurser).contains(oppgitt)
        assertThat(kurser.map { it.referanse }).doesNotHaveDuplicates()
        assertThat(kursinnhold.map { it.periode }).containsExactly(
            ÅrMånedsperiode(halvårsstart.minusMonths(1), halvårsstart),
            ÅrMånedsperiode(halvårsstart.plusMonths(1), halvårsstart.plusMonths(2)),
        )
        kursinnhold.forEach {
            assertThat(it.periode!!.fom).isBefore(it.periode!!.til)
            assertThat(it.valutakursListe).containsExactly(
                ValutaPar(Valutakode.EUR, Valutakode.NOK, BigDecimal("8")),
                ValutaPar(Valutakode.NOK, Valutakode.EUR, BigDecimal("0.125")),
            )
        }
        verify(exactly = 1) { consumer.hentValutakurs(Valutakode.EUR, førsteHalvårsstart.atDay(1)) }
        verify(exactly = 1) { consumer.hentValutakurs(Valutakode.EUR, halvårsstart.atDay(1)) }
    }

    @Test
    fun `skal koble valutakurstjenesten gjennom import av API og hente kurs uten oppgitt grunnlag`() {
        // Given
        val restTemplate = RestTemplate()
        val server = MockRestServiceServer.bindTo(restTemplate).build()
        server.expect(requestTo("http://localhost/grunnlag/valutakursgrunnlag?valutakode=EUR&dato=2020-07-01"))
            .andRespond(
                withSuccess(
                    """{"brukFra":"2020-07-01T00:00:00","brukTil":"2021-01-01T00:00:00","kurs":6,"multiplikator":0,"basisvaluta":"EUR","kvoteringsvaluta":"NOK","feiletHenting":false}""",
                    MediaType.APPLICATION_JSON,
                ),
            )
        AnnotationConfigApplicationContext().use { context ->
            context.environment.propertySources.addFirst(
                MapPropertySource(
                    "test",
                    mapOf("BIDRAG_GRUNNLAG_URL" to "http://localhost/grunnlag", "BIDRAG_SJABLON_URL" to "http://localhost/sjablon"),
                ),
            )
            context.beanFactory.registerSingleton("azure", restTemplate)
            context.register(BeregnSærbidragApi::class.java)
            context.refresh()

            // When
            val resultat = context.getBean(BeregnSærbidragApi::class.java).beregn(
                grunnlagForPeriode(ÅrMånedsperiode("2020-08", "2020-09")),
                Vedtakstype.FASTSETTELSE,
            )

            // Then
            val total = resultat.grunnlagListe.single { it.type == Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG }
                .innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>()
            assertThat(total.bidragspliktigesBeregnedeTotalbidrag).isEqualByComparingTo("6000")
            assertThat(resultat.grunnlagListe.filter { it.type == Grunnlagstype.VALUTAKURS_GRUNNLAG }).hasSize(1)
            server.verify()
        }
    }

    @Test
    fun `skal hente manglende kurser i biblioteket og bevare oppgitt kurs i samme halvår`() {
        // Given
        val periode = ÅrMånedsperiode("2020-07", "2020-10")
        val oppgitt = kursgrunnlag(ÅrMånedsperiode("2020-08", "2020-09"), "6")
        val grunnlag = grunnlagForPeriode(periode, oppgitt)
        val consumer = mockk<ValutakursConsumer>()
        every { consumer.hentValutakurs(Valutakode.EUR, YearMonth.of(2020, 7).atDay(1)) } returns ValutakursgrunnlagResponse(
            brukFra = YearMonth.of(2020, 7).atDay(1).atStartOfDay(),
            brukTil = YearMonth.of(2021, 1).atDay(1).atStartOfDay(),
            kurs = BigDecimal("12"),
            multiplikator = 0,
            basisvaluta = Valutakode.EUR,
            kvoteringsvaluta = Valutakode.NOK,
            feiletHenting = false,
        )

        // When
        val resultat = BeregnSærbidragApi(ValutakursService(consumer)).beregn(grunnlag, Vedtakstype.FASTSETTELSE)

        // Then
        val totaler = resultat.grunnlagListe
            .filter { it.type == Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG }
            .map { it.innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>() }
            .sortedBy { it.periode.fom }
        assertThat(totaler.map { it.bidragspliktigesBeregnedeTotalbidrag }).containsExactly(BigDecimal("12000.00"), BigDecimal("6000.00"), BigDecimal("12000.00"))
        assertThat(totaler[1].beregnetBidragPerBarnListe.single().valutakursGrunnlagsreferanse).isEqualTo(oppgitt.referanse)
        assertThat(resultat.grunnlagListe.single { it.referanse == oppgitt.referanse }).isEqualTo(oppgitt)
        assertThat(resultat.grunnlagListe.filter { it.type == Grunnlagstype.VALUTAKURS_GRUNNLAG }).hasSize(3)
        assertThat(grunnlag.grunnlagListe.filter { it.type == Grunnlagstype.VALUTAKURS_GRUNNLAG }).containsExactly(oppgitt)
        verify(exactly = 1) { consumer.hentValutakurs(any(), any()) }
    }

    @Test
    fun `skal hente bare det manglende halvåret når en kurs er oppgitt`() {
        // Given
        val periode = ÅrMånedsperiode("2020-06", "2020-08")
        val oppgitt = kursgrunnlag(ÅrMånedsperiode("2020-01", "2020-07"), "6")
        val consumer = mockk<ValutakursConsumer>()
        every { consumer.hentValutakurs(Valutakode.EUR, YearMonth.of(2020, 7).atDay(1)) } returns ValutakursgrunnlagResponse(
            brukFra = YearMonth.of(2020, 7).atDay(1).atStartOfDay(),
            brukTil = YearMonth.of(2021, 1).atDay(1).atStartOfDay(),
            kurs = BigDecimal("12"),
            multiplikator = 0,
            basisvaluta = Valutakode.EUR,
            kvoteringsvaluta = Valutakode.NOK,
            feiletHenting = false,
        )

        // When
        val resultat = BeregnSærbidragApi(ValutakursService(consumer)).beregn(grunnlagForPeriode(periode, oppgitt, rimeligeÅInnvilgeGrunnlag()), Vedtakstype.FASTSETTELSE)

        // Then
        val totaler = resultat.grunnlagListe
            .filter { it.type == Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG }
            .map { it.innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>() }.sortedBy { it.periode.fom }
        assertThat(totaler.map { it.bidragspliktigesBeregnedeTotalbidrag }).containsExactly(BigDecimal("6000.00"), BigDecimal("12000.00"))
        verify(exactly = 1) { consumer.hentValutakurs(any(), any()) }
    }

    @ParameterizedTest
    @CsvSource("NOK", "EUR")
    fun `skal ikke hente kurser når grunnlaget er komplett`(valuta: Valutakode) {
        // Given
        val consumer = mockk<ValutakursConsumer>()
        val grunnlag = grunnlag(valuta, if (valuta == Valutakode.EUR) BigDecimal("6") else null)

        // When
        val resultat = BeregnSærbidragApi(ValutakursService(consumer)).beregn(grunnlag, Vedtakstype.FASTSETTELSE)

        // Then
        val oppgitteKurser = grunnlag.grunnlagListe.filter { it.type == Grunnlagstype.VALUTAKURS_GRUNNLAG }
        assertThat(resultat.grunnlagListe.filter { it.type == Grunnlagstype.VALUTAKURS_GRUNNLAG }).isEqualTo(oppgitteKurser)
        verify(exactly = 0) { consumer.hentValutakurs(any(), any()) }
    }

    @BeforeEach
    fun settOppSjabloner() {
        SjablonApiStub().settOppSjablonStub()
    }

    @AfterEach
    fun fjernSjablonStub() {
        unmockkObject(SjablonProvider.Companion)
    }

    @Test
    fun `skal avvise valutakursgrunnlag uten periode ved beregning av særbidrag`() {
        val original = grunnlag(Valutakode.EUR, BigDecimal("6"))
        val grunnlag = original.copy(
            grunnlagListe = original.grunnlagListe.map {
                if (it.type == Grunnlagstype.VALUTAKURS_GRUNNLAG) {
                    it.copy(innhold = POJONode(it.innholdTilObjekt<ValutakursGrunnlag>().copy(periode = null)))
                } else {
                    it
                }
            },
        )

        val feil = assertThrows<IllegalArgumentException> {
            api.beregn(grunnlag, Vedtakstype.FASTSETTELSE)
        }
        assertThat(feil).hasMessage("Valutakursgrunnlaget må ha en periode ved beregning")
    }

    @Test
    fun `skal vurdere løpende NOK-bidrag uten kursgrunnlag`() {
        val grunnlag = grunnlag(Valutakode.NOK)

        val resultat = api.beregn(grunnlag, Vedtakstype.FASTSETTELSE)

        val total = resultat.grunnlagListe.single { it.type == Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG }
            .innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>()
        assertThat(total.bidragspliktigesBeregnedeTotalbidrag).isEqualTo(BigDecimal("1000.00"))
        assertThat(resultat.beregnetSærbidragPeriodeListe.single().resultat.resultatkode).isEqualTo(Resultatkode.SÆRBIDRAG_INNVILGET)
    }

    @ParameterizedTest
    @CsvSource("6, 6000.00, SÆRBIDRAG_INNVILGET", "12, 12000.00, SÆRBIDRAG_IKKE_FULL_BIDRAGSEVNE")
    fun `skal bruke eurobidrag i NOK uten å endre selve bidragsevnen`(kurs: String, totalbidrag: String, resultatkode: Resultatkode) {
        val grunnlag = grunnlag(Valutakode.EUR, BigDecimal(kurs))

        val resultat = api.beregn(grunnlag, Vedtakstype.FASTSETTELSE)
        val total = resultat.grunnlagListe.single { it.type == Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG }
            .innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>()
        val evne = resultat.grunnlagListe.single { it.type == Grunnlagstype.DELBEREGNING_BIDRAGSEVNE }
            .innholdTilObjekt<DelberegningBidragsevne>()
        val original = grunnlag.grunnlagListe.single { it.type == Grunnlagstype.LØPENDE_BIDRAG }
            .innholdTilObjekt<LøpendeBidragGrunnlag>().løpendeBidragListe.single()

        assertSoftly {
            it.assertThat(total.bidragspliktigesBeregnedeTotalbidrag).isEqualTo(BigDecimal(totalbidrag))
            it.assertThat(evne.beløp).isEqualTo(BigDecimal("11069.14"))
            it.assertThat(resultat.beregnetSærbidragPeriodeListe.single().resultat.resultatkode).isEqualTo(resultatkode)
            it.assertThat(original.løpendeBeløp).isEqualTo(BigDecimal("1000"))
            it.assertThat(original.valutakode).isEqualTo(Valutakode.EUR)
        }
    }

    @Test
    fun `skal legge samværsfradrag i NOK til eurobidraget uten å omregne fradraget`() {
        val grunnlag = grunnlag(
            valuta = Valutakode.EUR,
            kurs = BigDecimal("6"),
            samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
        )

        val resultat = api.beregn(grunnlag, Vedtakstype.FASTSETTELSE)
        val total = resultat.grunnlagListe.single { it.type == Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG }
            .innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>()
        val bidragPerBarn = total.beregnetBidragPerBarnListe.single()

        assertSoftly {
            it.assertThat(bidragPerBarn.samværsfradrag).isEqualByComparingTo("623")
            it.assertThat(bidragPerBarn.beregnetBidragNOK).isEqualByComparingTo("6623")
            it.assertThat(total.bidragspliktigesBeregnedeTotalbidrag).isEqualByComparingTo("6623")
            it.assertThat(bidragPerBarn.løpendeBeløp).isEqualByComparingTo("1000")
            it.assertThat(bidragPerBarn.valutakode).isEqualTo(Valutakode.EUR)
        }
    }

    @Test
    fun `skal avvise eurobidrag uten kurs fremfor å vurdere eurobeløpet som NOK`() {
        val grunnlag = grunnlag(Valutakode.EUR)

        val feil = assertThrows<UgyldigInputException> {
            api.beregn(grunnlag, Vedtakstype.FASTSETTELSE)
        }
        assertThat(feil).hasMessageContaining("Kurs kreves for å regne ut bidrag i NOK")
            .hasMessageContaining("Oppgi ValutakursService eller komplette valutakursgrunnlag")
    }

    @Test
    fun `skal bruke kurs fra EUR til NOK selv om den inverse kursen står først`() {
        val grunnlag = grunnlag(
            valuta = Valutakode.EUR,
            valutakursListe = listOf(
                ValutaPar(Valutakode.NOK, Valutakode.EUR, BigDecimal("0.1666666667")),
                ValutaPar(Valutakode.EUR, Valutakode.NOK, BigDecimal("6")),
            ),
        )

        val resultat = api.beregn(grunnlag, Vedtakstype.FASTSETTELSE)
        val total = resultat.grunnlagListe.single { it.type == Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG }
            .innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>()

        assertSoftly {
            it.assertThat(total.beregnetBidragPerBarnListe.single().beregnetBidragNOK).isEqualByComparingTo("6000")
            it.assertThat(total.bidragspliktigesBeregnedeTotalbidrag).isEqualByComparingTo("6000")
        }
    }

    @Test
    fun `skal avvise eurobidrag når bare kurs fra NOK til EUR finnes`() {
        val grunnlag = grunnlag(
            valuta = Valutakode.EUR,
            valutakursListe = listOf(
                ValutaPar(Valutakode.NOK, Valutakode.EUR, BigDecimal("0.1666666667")),
            ),
        )

        val feil = assertThrows<UgyldigInputException> {
            api.beregn(grunnlag, Vedtakstype.FASTSETTELSE)
        }
        assertThat(feil).hasMessageContaining("Kurs kreves for å regne ut bidrag i NOK")
    }

    @ParameterizedTest
    @CsvSource("2020-07", "2021-01")
    fun `skal velge kurs for beregningsperioden uavhengig av rekkefølge og dagens dato`(halvårsstart: YearMonth) {
        val beregningsperiode = ÅrMånedsperiode(halvårsstart, halvårsstart.plusMonths(1))
        val riktigKurs = kursgrunnlag(ÅrMånedsperiode(halvårsstart, halvårsstart.plusMonths(6)), "6")
        val grunnlag = grunnlagForPeriode(
            beregningsperiode,
            kursgrunnlag(ÅrMånedsperiode(halvårsstart.plusMonths(6), halvårsstart.plusMonths(12)), "18"),
            kursgrunnlag(ÅrMånedsperiode(halvårsstart.minusMonths(6), halvårsstart), "12"),
            riktigKurs,
        )

        val resultat = api.beregn(grunnlag, Vedtakstype.FASTSETTELSE)
        val total = resultat.grunnlagListe.single { it.type == Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG }
            .innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>()

        assertSoftly {
            it.assertThat(total.periode).isEqualTo(beregningsperiode)
            it.assertThat(total.bidragspliktigesBeregnedeTotalbidrag).isEqualByComparingTo("6000")
            it.assertThat(total.beregnetBidragPerBarnListe.single().valutakursGrunnlagsreferanse).isEqualTo(riktigKurs.referanse)
        }
    }

    @ParameterizedTest
    @CsvSource("2021-07", "2021-01")
    fun `skal dele beregningsperioden ved halvårsgrensen og bruke kursen for hver delperiode`(halvårsstart: YearMonth) {
        val førstePeriode = ÅrMånedsperiode(halvårsstart.minusMonths(1), halvårsstart)
        val andrePeriode = ÅrMånedsperiode(halvårsstart, halvårsstart.plusMonths(1))
        val førsteKurs = kursgrunnlag(ÅrMånedsperiode(halvårsstart.minusMonths(6), halvårsstart), "6")
        val andreKurs = kursgrunnlag(ÅrMånedsperiode(halvårsstart, halvårsstart.plusMonths(6)), "12")
        val grunnlag = grunnlagForPeriode(
            ÅrMånedsperiode(førstePeriode.fom, andrePeriode.til),
            andreKurs,
            førsteKurs,
        )

        val resultat = api.beregn(grunnlag, Vedtakstype.FASTSETTELSE)
        val totaler = resultat.grunnlagListe
            .filter { it.type == Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG }
            .map { it.innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>() }
            .sortedBy { it.periode.fom }

        assertThat(totaler.map { it.periode }).containsExactly(førstePeriode, andrePeriode)
        assertSoftly {
            it.assertThat(totaler[0].bidragspliktigesBeregnedeTotalbidrag).isEqualByComparingTo("6000")
            it.assertThat(totaler[1].bidragspliktigesBeregnedeTotalbidrag).isEqualByComparingTo("12000")
            it.assertThat(totaler[0].beregnetBidragPerBarnListe.single().valutakursGrunnlagsreferanse).isEqualTo(førsteKurs.referanse)
            it.assertThat(totaler[1].beregnetBidragPerBarnListe.single().valutakursGrunnlagsreferanse).isEqualTo(andreKurs.referanse)
        }
        val totalgrunnlag = resultat.grunnlagListe
            .filter { it.type == Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG }
            .sortedBy { it.innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>().periode.fom }
        assertSoftly {
            it.assertThat(totalgrunnlag.map { total -> total.referanse }).doesNotHaveDuplicates()
            it.assertThat(totalgrunnlag[0].grunnlagsreferanseListe).contains(førsteKurs.referanse).doesNotContain(andreKurs.referanse)
            it.assertThat(totalgrunnlag[1].grunnlagsreferanseListe).contains(andreKurs.referanse).doesNotContain(førsteKurs.referanse)
            it.assertThat(resultat.beregnetSærbidragPeriodeListe.map { periode -> periode.periode }).containsExactly(førstePeriode, andrePeriode)
            it.assertThat(resultat.beregnetSærbidragPeriodeListe.map { periode -> periode.resultat.resultatkode }).containsExactly(
                Resultatkode.SÆRBIDRAG_INNVILGET,
                Resultatkode.SÆRBIDRAG_IKKE_FULL_BIDRAGSEVNE,
            )
        }
    }

    @ParameterizedTest
    @CsvSource("2020-07", "2021-01")
    fun `skal avvise beregningen når kurs mangler etter halvårsgrensen`(halvårsstart: YearMonth) {
        val grunnlag = grunnlagForPeriode(
            ÅrMånedsperiode(halvårsstart.minusMonths(1), halvårsstart.plusMonths(1)),
            kursgrunnlag(ÅrMånedsperiode(halvårsstart.minusMonths(6), halvårsstart), "6"),
        )

        val feil = assertThrows<UgyldigInputException> {
            api.beregn(grunnlag, Vedtakstype.FASTSETTELSE)
        }

        assertThat(feil).hasMessageContaining("Kurs kreves for å regne ut bidrag i NOK")
    }

    @Test
    fun `skal referere til riktig samværsfradrag når valutakurs og fradrag endres første juli`() {
        // Given
        val førstePeriode = ÅrMånedsperiode("2021-06", "2021-07")
        val andrePeriode = ÅrMånedsperiode("2021-07", "2021-08")
        every { SjablonProvider.hentSjablonSamværsfradrag() } returns listOf(
            Samværsfradrag(
                samvaersklasse = Samværsklasse.SAMVÆRSKLASSE_1.bisysKode,
                alderTom = 99,
                datoFom = LocalDate.of(2020, 7, 1),
                datoTom = LocalDate.of(2021, 6, 30),
                belopFradrag = BigDecimal("500"),
            ),
            Samværsfradrag(
                samvaersklasse = Samværsklasse.SAMVÆRSKLASSE_1.bisysKode,
                alderTom = 99,
                datoFom = LocalDate.of(2021, 7, 1),
                datoTom = LocalDate.of(9999, 12, 31),
                belopFradrag = BigDecimal("700"),
            ),
        )
        val grunnlag = grunnlagForPeriode(
            ÅrMånedsperiode(førstePeriode.fom, andrePeriode.til),
            kursgrunnlag(førstePeriode, "6"),
            kursgrunnlag(andrePeriode, "12"),
            samværsklasse = Samværsklasse.SAMVÆRSKLASSE_1,
        )

        // When
        val resultat = api.beregn(grunnlag, Vedtakstype.FASTSETTELSE)

        // Then
        val totalgrunnlag = resultat.grunnlagListe
            .filter { it.type == Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG }
            .sortedBy { it.innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>().periode.fom }
        val totaler = totalgrunnlag.map { it.innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>() }
        val sjablongrunnlag = resultat.grunnlagListe
            .filter { it.type == Grunnlagstype.SJABLON_SAMVARSFRADRAG }
            .sortedBy { it.innholdTilObjekt<SjablonSamværsfradragPeriode>().periode.fom }
        val sjabloner = sjablongrunnlag.map { it.innholdTilObjekt<SjablonSamværsfradragPeriode>() }

        assertThat(totaler.map { it.periode }).containsExactly(førstePeriode, andrePeriode)
        assertThat(totaler.map { it.bidragspliktigesBeregnedeTotalbidrag }).containsExactly(BigDecimal("6500.00"), BigDecimal("12700.00"))
        assertThat(totaler.map { it.beregnetBidragPerBarnListe.single().samværsfradrag })
            .containsExactly(BigDecimal("500"), BigDecimal("700"))
        assertThat(sjabloner.map { it.periode }).containsExactly(
            ÅrMånedsperiode("2020-07", "2021-07"),
            ÅrMånedsperiode(YearMonth.of(2021, 7), null),
        )
        assertThat(sjabloner.map { it.beløpFradrag }).containsExactly(BigDecimal("500"), BigDecimal("700"))
        assertThat(sjablongrunnlag.map { it.referanse }).doesNotHaveDuplicates()
        assertThat(totalgrunnlag[0].grunnlagsreferanseListe)
            .contains(sjablongrunnlag[0].referanse).doesNotContain(sjablongrunnlag[1].referanse)
        assertThat(totalgrunnlag[1].grunnlagsreferanseListe)
            .contains(sjablongrunnlag[1].referanse).doesNotContain(sjablongrunnlag[0].referanse)
    }

    @Test
    fun `skal summere NOK og eurobidrag en gang per delperiode`() {
        val førstePeriode = ÅrMånedsperiode("2020-06", "2020-07")
        val andrePeriode = ÅrMånedsperiode("2020-07", "2020-08")
        val original = grunnlagForPeriode(
            ÅrMånedsperiode(førstePeriode.fom, andrePeriode.til),
            kursgrunnlag(førstePeriode, "6"),
            kursgrunnlag(andrePeriode, "12"),
        )
        val grunnlag = original.copy(
            grunnlagListe = original.grunnlagListe.map {
                if (it.type == Grunnlagstype.LØPENDE_BIDRAG) {
                    val løpende = it.innholdTilObjekt<LøpendeBidragGrunnlag>()
                    it.copy(
                        innhold = POJONode(
                            løpende.copy(
                                løpendeBidragListe = løpende.løpendeBidragListe + løpende.løpendeBidragListe.single().copy(
                                    saksnummer = Saksnummer("2"),
                                    valutakode = Valutakode.NOK,
                                ),
                            ),
                        ),
                    )
                } else {
                    it
                }
            },
        )

        val resultat = api.beregn(
            grunnlag.copy(
                grunnlagListe = grunnlag.grunnlagListe + rimeligeÅInnvilgeGrunnlag(),
            ),
            Vedtakstype.FASTSETTELSE,
        )
        val totaler = resultat.grunnlagListe
            .filter { it.type == Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG }
            .map { it.innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>() }
            .sortedBy { it.periode.fom }

        assertThat(totaler.map { it.bidragspliktigesBeregnedeTotalbidrag }).containsExactly(BigDecimal("7000.00"), BigDecimal("13000.00"))
        totaler.forEach {
            assertThat(it.beregnetBidragPerBarnListe).hasSize(2)
            val nokbidrag = it.beregnetBidragPerBarnListe.single { barn -> barn.valutakode == Valutakode.NOK }
            assertThat(nokbidrag.beregnetBidragNOK).isEqualByComparingTo("1000")
            assertThat(nokbidrag.valutakursGrunnlagsreferanse).isNull()
        }
    }

    @Test
    fun `skal ikke dele NOK-bidrag på grunn av ubrukte valutakurser`() {
        val periode = ÅrMånedsperiode("2020-06", "2020-08")
        val grunnlag = grunnlagForPeriode(
            periode,
            kursgrunnlag(ÅrMånedsperiode("2020-01", "2020-07"), "6"),
            kursgrunnlag(ÅrMånedsperiode("2020-07", "2021-01"), "12"),
            valuta = Valutakode.NOK,
        )

        val resultat = api.beregn(
            grunnlag.copy(
                grunnlagListe = grunnlag.grunnlagListe + rimeligeÅInnvilgeGrunnlag(),
            ),
            Vedtakstype.FASTSETTELSE,
        )
        val totalgrunnlag = resultat.grunnlagListe.single {
            it.type == Grunnlagstype.DELBEREGNING_BIDRAGSPLIKTIGES_BEREGNEDE_TOTALBIDRAG
        }
        val total = totalgrunnlag.innholdTilObjekt<DelberegningBidragspliktigesBeregnedeTotalbidrag>()

        assertSoftly {
            it.assertThat(total.periode).isEqualTo(periode)
            it.assertThat(total.bidragspliktigesBeregnedeTotalbidrag).isEqualByComparingTo("1000")
            it.assertThat(total.beregnetBidragPerBarnListe.single().valutakursGrunnlagsreferanse).isNull()
            it.assertThat(resultat.grunnlagListe).noneMatch { grunnlag -> grunnlag.type == Grunnlagstype.VALUTAKURS_GRUNNLAG }
        }
    }

    @Test
    fun `skal avvise overlappende kurser for samme valuta`() {
        val grunnlag = grunnlagForPeriode(
            ÅrMånedsperiode("2020-06", "2020-08"),
            kursgrunnlag(ÅrMånedsperiode("2020-01", "2021-01"), "6"),
            kursgrunnlag(ÅrMånedsperiode("2020-07", "2021-01"), "12"),
        )

        val feil = assertThrows<UgyldigInputException> {
            api.beregn(grunnlag, Vedtakstype.FASTSETTELSE)
        }

        assertThat(feil).hasMessageContaining("Flere valutakurser dekker samme valuta og beregningsperiode")
    }

    @ParameterizedTest
    @CsvSource("0", "-1")
    fun `skal avvise kurs som ikke er positiv`(kurs: String) {
        val periode = ÅrMånedsperiode("2020-08", "2020-09")
        val grunnlag = grunnlagForPeriode(periode, kursgrunnlag(periode, kurs))

        val feil = assertThrows<UgyldigInputException> {
            api.beregn(grunnlag, Vedtakstype.FASTSETTELSE)
        }

        assertThat(feil).hasMessageContaining("Valutakurs til NOK må være større enn null")
    }

    private fun grunnlagForPeriode(
        periode: ÅrMånedsperiode,
        vararg valutakurser: GrunnlagDto,
        valuta: Valutakode = Valutakode.EUR,
        samværsklasse: Samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0,
    ): BeregnGrunnlag {
        val original = grunnlag(valuta, samværsklasse = samværsklasse)
        return original.copy(
            periode = periode,
            grunnlagListe = original.grunnlagListe.map {
                if (it.innhold.has("periode")) {
                    it.copy(
                        innhold = it.innhold.deepCopy<ObjectNode>()
                            .set<ObjectNode>("periode", commonObjectmapper.valueToTree(periode)),
                    )
                } else {
                    it
                }
            } + valutakurser,
        )
    }

    private fun rimeligeÅInnvilgeGrunnlag(): GrunnlagDto = GrunnlagDto(
        referanse = "særbidrag_rimelig_å_innvilge",
        type = Grunnlagstype.SÆRBIDRAG_RIMELIG_Å_INNVILGE,
        innhold =
        POJONode(
            SærbidragRimeligÅInnvilgeGrunnlag(rimeligÅInnvilge = true, begrunnelse = "<p>Særlige forhold</p>"),
        ),
    )
    private fun kursgrunnlag(periode: ÅrMånedsperiode, kurs: String) = GrunnlagDto(
        referanse = "kurs_${periode.fom}",
        type = Grunnlagstype.VALUTAKURS_GRUNNLAG,
        innhold = commonObjectmapper.valueToTree<ObjectNode>(
            mapOf(
                "periode" to periode,
                "valutakursListe" to listOf(
                    ValutaPar(Valutakode.EUR, Valutakode.NOK, BigDecimal(kurs)),
                ),
            ),
        ),
    )

    private fun grunnlag(
        valuta: Valutakode,
        kurs: BigDecimal? = null,
        samværsklasse: Samværsklasse = Samværsklasse.SAMVÆRSKLASSE_0,
        valutakursListe: List<ValutaPar> = kurs?.let {
            listOf(
                ValutaPar(valuta, Valutakode.NOK, it),
                ValutaPar(Valutakode.NOK, valuta, BigDecimal.ONE.divide(it, 10, RoundingMode.HALF_UP)),
            )
        } ?: emptyList(),
    ): BeregnGrunnlag {
        val original = commonObjectmapper.readValue(
            Files.readString(Path.of("src/test/resources/testfiler/særbidrag_eksempel1.json")),
            BeregnGrunnlag::class.java,
        )
        val løpende = LøpendeBidrag(
            saksnummer = Saksnummer("1"),
            type = Stønadstype.BIDRAG,
            løpendeBeløp = BigDecimal("1000"),
            valutakode = valuta,
            samværsklasse = samværsklasse,
            beregnetBeløp = BigDecimal("1000"),
            faktiskBeløp = BigDecimal("1000"),
            gjelderBarn = original.søknadsbarnReferanse,
        )
        return original.copy(
            grunnlagListe = original.grunnlagListe.map {
                if (it.type == Grunnlagstype.LØPENDE_BIDRAG) {
                    it.copy(innhold = POJONode(LøpendeBidragGrunnlag(listOf(løpende))))
                } else {
                    it
                }
            } + listOfNotNull(
                valutakursListe.takeIf { it.isNotEmpty() }?.let {
                    GrunnlagDto(
                        referanse = "kurs",
                        type = Grunnlagstype.VALUTAKURS_GRUNNLAG,
                        innhold = POJONode(
                            ValutakursGrunnlag(
                                periode = original.periode,
                                valutakursListe = it,
                            ),
                        ),
                    )
                },
            ),
        )
    }
}
