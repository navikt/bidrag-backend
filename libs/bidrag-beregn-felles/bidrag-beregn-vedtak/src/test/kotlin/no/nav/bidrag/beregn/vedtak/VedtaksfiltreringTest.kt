package no.nav.bidrag.beregn.vedtak

import io.kotest.assertions.assertSoftly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import no.nav.bidrag.beregn.vedtak.Beløp.B1000
import no.nav.bidrag.beregn.vedtak.Beløp.B1070
import no.nav.bidrag.beregn.vedtak.Beløp.B1200
import no.nav.bidrag.beregn.vedtak.Beløp.B1300
import no.nav.bidrag.beregn.vedtak.Beløp.B800
import no.nav.bidrag.beregn.vedtak.Årstall.R10
import no.nav.bidrag.beregn.vedtak.Årstall.R12
import no.nav.bidrag.beregn.vedtak.Årstall.Y2K14
import no.nav.bidrag.beregn.vedtak.Årstall.Y2K16
import no.nav.bidrag.beregn.vedtak.Årstall.Y2K18
import no.nav.bidrag.beregn.vedtak.Årstall.Y2K19
import no.nav.bidrag.beregn.vedtak.Årstall.Y2K20
import no.nav.bidrag.beregn.vedtak.Årstall.Y2K22
import no.nav.bidrag.beregn.vedtak.Årstall.Y2K23
import no.nav.bidrag.beregn.vedtak.Årstall.Y2K24
import no.nav.bidrag.domene.enums.vedtak.Beslutningstype
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.domene.enums.vedtak.Vedtakskilde
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.domene.tid.ÅrMånedsperiode
import no.nav.bidrag.transport.behandling.vedtak.response.VedtakPeriodeDto
import org.junit.jupiter.api.Disabled
import java.math.BigDecimal
import java.time.Year
import java.time.YearMonth
import kotlin.test.Test

class VedtaksfiltreringTest {

    val vedtaksfiltrering: Vedtaksfiltrering = Vedtaksfiltrering()

    @Test
    fun `skal returnere null hvis ingen manuelle vedtak`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K20, Y2K22, B1000, Beslutningsårsak.INDEKSREGULERING),
                OppretteVedtakRequest(Y2K22, null, B1200, Beslutningsårsak.INDEKSREGULERING),
                OppretteVedtakRequest(Y2K23, Y2K24, B1200, Beslutningsårsak.INDEKSREGULERING),
                OppretteVedtakRequest(Y2K24, null, B1200, Beslutningsårsak.INDEKSREGULERING),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneVedtakForEvnevurderingNy(vedtakssett, ba1.personident)

        // så
        vedtak.shouldBeNull()
    }

    @Test
    fun `skal hente ut oppfostringsbidrag`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K20, Y2K22, B1000, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K22, null, B1200, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG, Stønadstype.OPPFOSTRINGSBIDRAG),
                OppretteVedtakRequest(Y2K23, Y2K24, B1200, Beslutningsårsak.INDEKSREGULERING),
                OppretteVedtakRequest(Y2K24, null, B1200, Beslutningsårsak.INDEKSREGULERING),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneVedtakForEvnevurderingNy(vedtakssett, ba1.personident)

        // så
        assertSoftly {
            vedtak.shouldNotBeNull()
            vedtak.stønadsendring.shouldNotBeNull()
            vedtak.stønadsendring.periodeListe.first().delytelseId shouldBe "10001"
            vedtak.vedtakstidspunkt shouldBe Y2K22.år.atDay(1).atStartOfDay()
            vedtak.stønadsendring.periodeListe.first().beløp shouldBe B1200.verdi
            vedtak.stønadsendring.type shouldBe Stønadstype.OPPFOSTRINGSBIDRAG
        }
    }

    @Test
    @Disabled
    fun `skal hente ut vedtak om aldersjustering`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K22, null, B1200, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG, vedtakstype = Vedtakstype.ALDERSJUSTERING),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneVedtakForEvnevurderingNy(vedtakssett, ba1.personident)

        // så
        assertSoftly {
            vedtak.shouldNotBeNull()
            vedtak.stønadsendring.shouldNotBeNull()
            vedtak.stønadsendring.periodeListe.first().delytelseId shouldBe "10000"
            vedtak.vedtakstidspunkt shouldBe Y2K22.år.atDay(1).atStartOfDay()
            vedtak.stønadsendring.periodeListe.first().beløp shouldBe B1200.verdi
            vedtak.stønadsendring.type shouldBe Stønadstype.BIDRAG
        }
    }

    @Test
    fun `skal hente ut vedtak om aldersopphør`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K22, null, B1200, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG, vedtakstype = Vedtakstype.ALDERSOPPHØR),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneVedtakForEvnevurderingNy(vedtakssett, ba1.personident)

        // så
        assertSoftly {
            vedtak.shouldNotBeNull()
            vedtak.stønadsendring.shouldNotBeNull()
            vedtak.stønadsendring.periodeListe.first().delytelseId shouldBe "10000"
            vedtak.vedtakstidspunkt shouldBe Y2K22.år.atDay(1).atStartOfDay()
            vedtak.stønadsendring.periodeListe.first().beløp shouldBe B1200.verdi
            vedtak.stønadsendring.type shouldBe Stønadstype.BIDRAG
        }
    }

    @Test
    fun `skal hente ut vedtak om opphør`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K22, null, B1200, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG, vedtakstype = Vedtakstype.OPPHØR),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneVedtakForEvnevurderingNy(vedtakssett, ba1.personident)

        // så
        assertSoftly {
            vedtak.shouldNotBeNull()
            vedtak.stønadsendring.shouldNotBeNull()
            vedtak.stønadsendring.periodeListe.first().delytelseId shouldBe "10000"
            vedtak.vedtakstidspunkt shouldBe Y2K22.år.atDay(1).atStartOfDay()
            vedtak.stønadsendring.periodeListe.first().beløp shouldBe B1200.verdi
            vedtak.stønadsendring.type shouldBe Stønadstype.BIDRAG
        }
    }

    @Test
    fun `skal returnere null hvis siste manuelle vedtak gjelder stadfestelse`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K20, Y2K22, B1000, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K22, null, B1200, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG, Stønadstype.OPPFOSTRINGSBIDRAG),
                OppretteVedtakRequest(Y2K23, Y2K24, B1200, Beslutningsårsak.INDEKSREGULERING),
                OppretteVedtakRequest(Y2K24, null, B1200, Beslutningsårsak.INDEKSREGULERING),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneVedtakForEvnevurderingNy(vedtakssett, ba1.personident)

        // så
        assertSoftly {
            vedtak.shouldNotBeNull()
            vedtak.stønadsendring.shouldNotBeNull()
            vedtak.stønadsendring.periodeListe.first().delytelseId shouldBe "10001"
            vedtak.vedtakstidspunkt shouldBe Y2K22.år.atDay(1).atStartOfDay()
            vedtak.stønadsendring.periodeListe.first().beløp shouldBe B1200.verdi
            vedtak.stønadsendring.type shouldBe Stønadstype.OPPFOSTRINGSBIDRAG
        }
    }

    @Test
    fun `skal hente ut 18-årsbidrag`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K20, Y2K22, B1000, beslutningsårsak = Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(
                    Y2K22,
                    null,
                    B1200,
                    beslutningsårsak = Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG,
                    stønadstype = Stønadstype.BIDRAG18AAR,
                ),
                OppretteVedtakRequest(Y2K23, Y2K24, B1200, Beslutningsårsak.INDEKSREGULERING),
                OppretteVedtakRequest(Y2K24, null, B1200, Beslutningsårsak.INDEKSREGULERING),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneVedtakForEvnevurderingNy(vedtakssett, ba1.personident)

        // så
        assertSoftly {
            vedtak.shouldNotBeNull()
            vedtak.stønadsendring.shouldNotBeNull()
            vedtak.stønadsendring.periodeListe.first().delytelseId shouldBe "10001"
            vedtak.vedtakstidspunkt shouldBe Y2K22.år.atDay(1).atStartOfDay()
            vedtak.stønadsendring.periodeListe.first().beløp shouldBe B1200.verdi
            vedtak.stønadsendring.type shouldBe Stønadstype.BIDRAG18AAR
        }
    }

    @Test
    fun `skal hoppe over indeksregulering`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K20, Y2K22, B1000, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K22, null, B1200, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K23, Y2K24, B1200, Beslutningsårsak.INDEKSREGULERING),
                OppretteVedtakRequest(Y2K24, null, B1200, Beslutningsårsak.INDEKSREGULERING),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneVedtakForEvnevurderingNy(vedtakssett, ba1.personident)

        // så
        assertSoftly {
            vedtak.shouldNotBeNull()
            vedtak.stønadsendring.shouldNotBeNull()
            vedtak.stønadsendring.periodeListe.first().delytelseId shouldBe "10001"
            vedtak.vedtakstidspunkt shouldBe Y2K22.år.atDay(1).atStartOfDay()
            vedtak.stønadsendring.periodeListe.first().beløp shouldBe B1200.verdi
            vedtak.stønadsendring.type shouldBe Stønadstype.BIDRAG
        }
    }

    @Test
    fun `skal ikke hoppe over ved 12 prosen ingen endring`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K20, Y2K22, B1000, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K22, null, B1200, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K23, Y2K24, B1200, Beslutningsårsak.INGEN_ENDRING_12_PROSENT),
                OppretteVedtakRequest(Y2K24, null, B1200, Beslutningsårsak.INGEN_ENDRING_12_PROSENT),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneVedtakForEvnevurderingNy(vedtakssett, ba1.personident)

        // så
        assertSoftly {
            vedtak.shouldNotBeNull()
            vedtak.stønadsendring.shouldNotBeNull()
            vedtak.stønadsendring.periodeListe.first().delytelseId shouldBe "10003"
            vedtak.vedtakstidspunkt shouldBe Y2K24.år.atDay(1).atStartOfDay()
            vedtak.stønadsendring.periodeListe.first().beløp shouldBe B1200.verdi
        }
    }

    @Test
    fun `skal hoppe over vedtak med uendret bidrag i siste periode ved evnevurdering`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K20, Y2K22, B1000, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K22, null, B1200, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K24, null, B1200, Beslutningsårsak.UENDRET_BIDRAG),
            ),
        )

        // hvis
        val vedtakForEvnevurdering = vedtaksfiltrering.finneVedtakForEvnevurderingNy(vedtakssett, ba1.personident)
        val sisteManuelleVedtak = vedtaksfiltrering.finneSisteManuelleVedtak(vedtakssett)

        // så
        assertSoftly {
            vedtakForEvnevurdering.shouldNotBeNull()
            vedtakForEvnevurdering.vedtaksid shouldBe 2
            sisteManuelleVedtak.shouldNotBeNull()
            sisteManuelleVedtak.vedtaksid shouldBe 3
        }
    }

    @Test
    fun `skal hoppe over det omgjorte vedtaket når omgjøringen har uendret bidrag ved evnevurdering`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K20, Y2K22, B1000, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K22, null, B1200, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K24, null, B1000, Beslutningsårsak.UENDRET_BIDRAG, omgjørVedtak = 2),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneVedtakForEvnevurderingNy(vedtakssett, ba1.personident)

        // så
        assertSoftly {
            vedtak.shouldNotBeNull()
            vedtak.vedtaksid shouldBe 1
        }
    }

    @Test
    fun `skal ikke bruke resultat fra annet vedtak i et omgjort vedtak når omgjøringen har uendret bidrag ved evnevurdering`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K18, Y2K20, B1200, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K20, Y2K22, B1000, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K22, null, B1200, Beslutningsårsak.RESULTAT_FRA_ANNET_VEDTAK),
                OppretteVedtakRequest(Y2K24, null, B1000, Beslutningsårsak.UENDRET_BIDRAG, omgjørVedtak = 3),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneVedtakForEvnevurderingNy(vedtakssett, ba1.personident)

        // så
        assertSoftly {
            vedtak.shouldNotBeNull()
            // Vedtak 3 er omgjort og skal ikke flytte søket til vedtak 1, som har samme beløp
            vedtak.vedtaksid shouldBe 2
        }
    }

    @Test
    fun `skal ikke bruke resultat fra annet vedtak i et omgjort vedtak når omgjøringen har uendret bidrag ved henting av alle manuelle vedtak`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K18, Y2K20, B1200, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K20, Y2K22, B1000, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K22, null, B1200, Beslutningsårsak.RESULTAT_FRA_ANNET_VEDTAK),
                OppretteVedtakRequest(Y2K24, null, B1000, Beslutningsårsak.UENDRET_BIDRAG, omgjørVedtak = 3),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneAlleManuelleVedtak(vedtakssett)

        // så
        // Vedtak 3 er omgjort og skal ikke flytte søket forbi vedtak 2
        vedtak.map { it.vedtaksid } shouldBe listOf(4, 2, 1)
    }

    @Test
    fun `omgjøring med uendret bidrag for ett barn skal ikke påvirke resultat fra annet vedtak for et annet barn`() {
        // gitt
        // Vedtak 4 gjelder barn 1 og omgjør vedtak 3. Vedtak 1 til 3 gjelder barn 2.
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K18, Y2K20, B1200, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K20, Y2K22, B1000, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K22, null, B1200, Beslutningsårsak.RESULTAT_FRA_ANNET_VEDTAK),
                OppretteVedtakRequest(Y2K24, null, B1000, Beslutningsårsak.UENDRET_BIDRAG, omgjørVedtak = 3),
            ),
        ).map { if (it.vedtaksid == 4) it else it.copy(stønadsendring = it.stønadsendring.copy(kravhaver = ba2.personident)) }

        // hvis
        val vedtak = vedtaksfiltrering.finneAlleManuelleVedtak(vedtakssett)

        // så
        // Vedtak 3 for barn 2 er ikke omgjort, og flytter søket til vedtak 1, som har samme beløp
        vedtak.map { it.vedtaksid } shouldBe listOf(4, 1)
    }

    @Test
    fun `skal bevare omgjøringskjeden når et omgjort vedtak med resultat fra annet vedtak utelates`() {
        // gitt
        // Vedtak 4 omgjør vedtak 3, som har resultat fra annet vedtak og selv omgjør vedtak 2
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K18, Y2K20, B1200, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K20, Y2K22, B1000, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K22, null, B1200, Beslutningsårsak.RESULTAT_FRA_ANNET_VEDTAK, omgjørVedtak = 2),
                OppretteVedtakRequest(Y2K24, null, B1000, Beslutningsårsak.UENDRET_BIDRAG, omgjørVedtak = 3),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneAlleManuelleVedtak(vedtakssett)

        // så
        assertSoftly {
            vedtak.map { it.vedtaksid } shouldBe listOf(4, 2, 1)
            // Vedtak 3 er utelatt, og vedtak 4 peker derfor videre til vedtak 2
            vedtak.first().stønadsendring.omgjørVedtakId shouldBe 2
        }
    }

    @Test
    @Disabled("")
    fun `skal hoppe over klage`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K14, Y2K16, B800, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K16, Y2K18, B1000, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG),
                OppretteVedtakRequest(Y2K18, Y2K19, B1070, Beslutningsårsak.INDEKSREGULERING),
                OppretteVedtakRequest(Y2K19, Y2K20, B800, Beslutningsårsak.INGEN_ENDRING_12_PROSENT, omgjørVedtak = 2),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneVedtakForEvnevurderingNy(vedtakssett, ba1.personident)

        // så
        assertSoftly {
            vedtak.shouldNotBeNull()
            vedtak.stønadsendring.shouldNotBeNull()
            vedtak.stønadsendring.periodeListe.first().delytelseId shouldBe "10001"
            vedtak.vedtakstidspunkt shouldBe Y2K16.år.atDay(1).atStartOfDay()
        }
    }

    @Test
    fun `skal returnere null hvis referert vedtak ikke finnes`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K16, Y2K18, B1000, Beslutningsårsak.STADFESTELSE, beslutningstype = Beslutningstype.STADFESTELSE),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneVedtakForEvnevurderingNy(vedtakssett, ba1.personident)

        // så
        vedtak.shouldBeNull()
    }

    @Test
    fun `skal hoppe til opprinnelig vedtak hvis resultat fra annet vedtak`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(Y2K14, Y2K16, B800),
                OppretteVedtakRequest(Y2K16, Y2K18, B1200),
                OppretteVedtakRequest(Y2K18, Y2K19, B1300),
                OppretteVedtakRequest(Y2K19, Y2K20, B1200, Beslutningsårsak.RESULTAT_FRA_ANNET_VEDTAK),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneVedtakForEvnevurderingNy(vedtakssett, ba1.personident)

        // så
        assertSoftly {
            vedtak.shouldNotBeNull()
            vedtak.stønadsendring.shouldNotBeNull()
            vedtak.stønadsendring.periodeListe.first().delytelseId shouldBe "10001"
            vedtak.vedtakstidspunkt shouldBe Year.of(2016).atDay(1).atStartOfDay()
        }
    }

    @Test
    fun `skal hente første relevante vedtak i vedtaksrekke`() {
        // gitt
        val vedtakssett = oppretteVedtakssett(
            setOf(
                OppretteVedtakRequest(R12, R10, B1000, beslutningsårsak = Beslutningsårsak.INNVILGETT_VEDTAK),
                OppretteVedtakRequest(R10, null, B1200, Beslutningsårsak.INDEKSREGULERING, kilde = Vedtakskilde.AUTOMATISK),
            ),
        )

        // hvis
        val vedtak = vedtaksfiltrering.finneVedtakForEvnevurderingNy(vedtakssett, ba1.personident)

        // så
        assertSoftly {
            vedtak != null
            vedtak!!.kilde shouldBe Vedtakskilde.MANUELT
            vedtak.stønadsendring.shouldNotBeNull()
            vedtak.stønadsendring.periodeListe.first().delytelseId shouldBe "10000"
        }
    }

    @Test
    fun `skal deduplisere manuelle vedtak med flere perioder i finneAlleManuelleVedtak`() {
        // gitt
        val baseVedtak = oppretteVedtakssett(
            setOf(OppretteVedtakRequest(Y2K22, Y2K23, B1000, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG)),
        ).first()
        val flerperiodeVedtak = baseVedtak.copy(
            stønadsendring = baseVedtak.stønadsendring.copy(
                periodeListe = listOf(
                    VedtakPeriodeDto(
                        periode = ÅrMånedsperiode(YearMonth.of(2022, 1), YearMonth.of(2023, 1)),
                        beløp = BigDecimal(1000),
                        valutakode = "NOK",
                        resultatkode = Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG.kode,
                        delytelseId = "10000",
                        grunnlagReferanseListe = emptyList(),
                    ),
                    VedtakPeriodeDto(
                        periode = ÅrMånedsperiode(YearMonth.of(2023, 1), null),
                        beløp = BigDecimal(1200),
                        valutakode = "NOK",
                        resultatkode = Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG.kode,
                        delytelseId = "10001",
                        grunnlagReferanseListe = emptyList(),
                    ),
                ),
            ),
        )

        // hvis
        val resultat = vedtaksfiltrering.finneAlleManuelleVedtak(listOf(flerperiodeVedtak))

        // så
        resultat shouldHaveSize 1
        resultat.first().vedtaksid shouldBe flerperiodeVedtak.vedtaksid
    }

    @Test
    fun `skal ikke la resultat fra annet vedtak for ett barn fjerne manuelle vedtak for et annet barn`() {
        // gitt
        val vedtakBarn1Rav = oppretteVedtakssett(
            setOf(OppretteVedtakRequest(Y2K22, Y2K23, B1300, Beslutningsårsak.RESULTAT_FRA_ANNET_VEDTAK)),
        ).first().copy(vedtaksid = 100)
        val vedtakBarn2 = oppretteVedtakssett(
            setOf(OppretteVedtakRequest(Y2K20, null, B1000, Beslutningsårsak.KOSTNADSBEREGNET_BIDRAG)),
        ).first().let {
            it.copy(
                vedtaksid = 200,
                stønadsendring = it.stønadsendring.copy(kravhaver = ba2.personident),
            )
        }

        // hvis
        val resultat = vedtaksfiltrering.finneAlleManuelleVedtak(listOf(vedtakBarn1Rav, vedtakBarn2))

        // så
        resultat shouldHaveSize 1
        resultat.first().vedtaksid shouldBe 200
        resultat.first().stønadsendring.kravhaver shouldBe ba2.personident
    }
}
