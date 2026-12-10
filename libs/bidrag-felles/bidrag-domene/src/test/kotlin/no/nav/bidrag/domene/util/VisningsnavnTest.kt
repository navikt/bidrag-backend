package no.nav.bidrag.domene.util

import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import no.nav.bidrag.domene.enums.behandling.Behandlingstype
import no.nav.bidrag.domene.enums.beregning.Resultatkode
import no.nav.bidrag.domene.enums.beregning.Samværsklasse
import no.nav.bidrag.domene.enums.diverse.Språk
import no.nav.bidrag.domene.enums.inntekt.Inntektsrapportering
import no.nav.bidrag.domene.enums.inntekt.Inntektstype
import no.nav.bidrag.domene.enums.person.Bostatuskode
import no.nav.bidrag.domene.enums.person.Sivilstandskode
import no.nav.bidrag.domene.enums.privatavtale.PrivatAvtaleType
import no.nav.bidrag.domene.enums.samværskalkulator.SamværskalkulatorFerietype
import no.nav.bidrag.domene.enums.samværskalkulator.SamværskalkulatorNetterFrekvens
import no.nav.bidrag.domene.enums.særbidrag.Særbidragskategori
import no.nav.bidrag.domene.enums.særbidrag.Utgiftstype
import no.nav.bidrag.domene.enums.vedtak.BeregnTil
import no.nav.bidrag.domene.enums.vedtak.Engangsbeløptype
import no.nav.bidrag.domene.enums.vedtak.Vedtakstype
import no.nav.bidrag.domene.enums.vedtak.VirkningstidspunktÅrsakstype
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class VisningsnavnTest {
    @Test
    fun `Valider at alle kodeverdier for BeregnTil har visningsnavn`() {
        BeregnTil.entries.forEach {
            assertTrue(it.visningsnavn.intern.isNotEmpty(), "${it.name} mangler visningsnavn")
        }
    }

    @Test
    fun `Valider at alle kodeverdier for Behandlingstype har visningsnavn`() {
        Behandlingstype.entries.forEach {
            assertTrue(it.visningsnavn.intern.isNotEmpty(), "${it.name} mangler visningsnavn")
        }
    }

    @Test
    fun `Valider at alle kodeverdier for PrivatAvtaleType har visningsnavn`() {
        PrivatAvtaleType.entries.forEach {
            assertTrue(it.visningsnavn.intern.isNotEmpty(), "${it.name} mangler visningsnavn")
        }
    }

    @Test
    fun `Valider at alle kodeverdier for Vedtakstype har visningsnavn`() {
        Vedtakstype.entries.forEach {
            assertTrue(it.visningsnavn.intern.isNotEmpty(), "${it.name} mangler visningsnavn")
        }
    }

    @Test
    fun `Valider at alle kodeverdier for Samværsklasse har visningsnavn`() {
        Samværsklasse.entries.forEach {
            assertTrue(it.visningsnavn.intern.isNotEmpty(), "${it.name} mangler visningsnavn")
        }

        SamværskalkulatorFerietype.entries.forEach {
            assertTrue(it.visningsnavn.intern.isNotEmpty(), "${it.name} mangler visningsnavn")
        }

        SamværskalkulatorNetterFrekvens.entries.forEach {
            assertTrue(it.visningsnavn.intern.isNotEmpty(), "${it.name} mangler visningsnavn")
        }
    }

    @Test
    fun `Valider at vedtakstype visningsnavn intern viser riktig verdi`() {
        Vedtakstype.FASTSETTELSE.visningsnavnIntern() shouldBe "Fastsettelse"
        Vedtakstype.FASTSETTELSE.visningsnavnIntern(Vedtakstype.ENDRING) shouldBe "Endring (Fastsettelse)"
        Vedtakstype.ENDRING.visningsnavnIntern(Vedtakstype.FASTSETTELSE) shouldBe "Fastsettelse"
        Vedtakstype.KLAGE.visningsnavnIntern(Vedtakstype.ENDRING) shouldBe "Endring (Klage)"
        Vedtakstype.KLAGE.visningsnavnIntern(Vedtakstype.FASTSETTELSE) shouldBe "Fastsettelse (Klage)"
    }

    @Test
    fun `Valider at alle kodeverdier for SærbidragKategori har visningsnavn`() {
        Særbidragskategori.entries.forEach {
            assertTrue(it.visningsnavn.intern.isNotEmpty(), "${it.name} mangler visningsnavn")
        }
    }

    @Test
    fun `Valider at alle kodeverdier for Engangsbeløptype har visningsnavn`() {
        Engangsbeløptype.entries.forEach {
            assertTrue(it.visningsnavn.intern.isNotEmpty(), "${it.name} mangler visningsnavn")
        }
    }

    @Test
    fun `Valider at alle kodeverdier for Utgiftstype har visningsnavn`() {
        Utgiftstype.entries.forEach {
            assertTrue(it.visningsnavn.intern.isNotEmpty(), "${it.name} mangler visningsnavn")
        }
    }

    @Nested
    internal inner class InntektstypeTest {
        @Test
        fun `Valider at alle kodeverdier har visningsnavn`() {
            Inntektstype.entries.forEach {
                assertTrue(it.visningsnavn.intern.isNotEmpty(), "${it.name} mangler visningsnavn")
            }
        }
    }

    @Nested
    internal inner class VirkningstidspunktÅrsakstypeTest {
        @Test
        fun `Valider at alle kodeverdier har visningsnavn`() {
            VirkningstidspunktÅrsakstype.entries.forEach {
                assertTrue(it.visningsnavn.intern.isNotEmpty(), "${it.name} mangler visningsnavn")
            }
        }
    }

    @Nested
    internal inner class InntektsrapporteringTest {
        @Test
        fun `Valider at alle kodeverdier har visningsnavn`() {
            Inntektsrapportering.entries.forEach {
                assertTrue(it.visningsnavn.intern.isNotEmpty(), "${it.name} mangler visningsnavn")
            }
        }

        @Test
        fun `Skal returnere inntekstrapporteringer som krever årstall`() {
            Inntektsrapportering.visningsnavnSomKreverÅrstall shouldContainAll
                listOf(
                    Inntektsrapportering.LIGNINGSINNTEKT,
                    Inntektsrapportering.AINNTEKT,
                    Inntektsrapportering.KAPITALINNTEKT,
                )
        }

        @Test
        fun `Skal hente visningsnavn for inntekt AINNTEKT_BEREGNET_12MND`() {
            val visningsnavn = Inntektsrapportering.AINNTEKT_BEREGNET_12MND.visningsnavn
            val visningsnavnSaksbehandler = Inntektsrapportering.AINNTEKT_BEREGNET_12MND.visningsnavnIntern(2020)

            visningsnavn.intern shouldBe "A-inntekt siste 12 måneder"
            visningsnavnSaksbehandler shouldBe "A-inntekt siste 12 måneder 2020"
            visningsnavn.bruker[Språk.NB] shouldBe "Opplysninger fra arbeidsgiver"
        }

        @Test
        fun `Skal hente visningsnavn for inntekt KAPITALINNTEKT`() {
            val visningsnavn = Inntektsrapportering.KAPITALINNTEKT.visningsnavn
            val visningsnavnSaksbehandler = Inntektsrapportering.KAPITALINNTEKT.visningsnavnIntern(2020)

            visningsnavn.intern shouldBe "Kapitalinntekt"
            visningsnavnSaksbehandler shouldBe "Kapitalinntekt 2020"
            visningsnavn.bruker[Språk.NB] shouldBe "Kapitalinntekt"
        }
    }

    @Nested
    internal inner class SivilstandTest {
        @Test
        fun `Valider at alle kodeverdier har visningsnavn`() {
            Sivilstandskode.entries.forEach {
                assertTrue(it.visningsnavn.intern.isNotEmpty(), "${it.name} mangler visningsnavn")
            }
        }

        @Test
        fun `Skal hente visningsnavn for sivilstand GIFT_SAMBOER`() {
            val visningsnavn = Sivilstandskode.GIFT_SAMBOER.visningsnavn

            visningsnavn.intern shouldBe "Gift/samboer"
            visningsnavn.bruker[Språk.NB] shouldBe "Gift/samboer"
        }
    }

    @Nested
    internal inner class BostatuskodeTest {
        @Test
        fun `Valider at alle kodeverdier har visningsnavn`() {
            Bostatuskode.entries.forEach {
                assertTrue(it.visningsnavn.intern.isNotEmpty(), "${it.name} mangler visningsnavn")
            }
        }

        @Test
        fun `Skal hente visningsnavn for bostatus`() {
            val medForelder = Bostatuskode.MED_FORELDER.visningsnavn
            val dokumentertSkolegang = Bostatuskode.DOKUMENTERT_SKOLEGANG.visningsnavn
            val ikkeMedForelder = Bostatuskode.IKKE_MED_FORELDER.visningsnavn
            val medVerge = Bostatuskode.MED_VERGE.visningsnavn
            val alene = Bostatuskode.ALENE.visningsnavn
            val deltBosted = Bostatuskode.DELT_BOSTED.visningsnavn

            assertAll(
                { assertEquals("Registrert på adresse", medForelder.intern) },
                { assertEquals("Registrert på adresse", medForelder.bruker[Språk.NB]) },
                { assertEquals("Dokumentert skolegang", dokumentertSkolegang.intern) },
                { assertEquals("Dokumentert skolegang", dokumentertSkolegang.bruker[Språk.NB]) },
                { assertEquals("Ikke registrert på adresse", ikkeMedForelder.intern) },
                { assertEquals("Ikke registrert på adresse", ikkeMedForelder.bruker[Språk.NB]) },
                { assertEquals("Bor med verge", medVerge.intern) },
                { assertEquals("Bor med verge", medVerge.bruker[Språk.NB]) },
                { assertEquals("Bor alene", alene.intern) },
                { assertEquals("Bor alene", alene.bruker[Språk.NB]) },
                { assertEquals("Delt bosted", deltBosted.intern) },
                { assertEquals("Delt bosted", deltBosted.bruker[Språk.NB]) },
            )
        }
    }

    @Nested
    internal inner class ResultatkodeTest {
        @Test
        fun `Skal lage visningsnavn for AVSLAG_PRIVAT_AVTALE_BIDRAG`() {
            Resultatkode.AVSLAG_PRIVAT_AVTALE_BIDRAG.visningsnavnIntern(
                Vedtakstype.OPPHØR,
            ) shouldBe "Opphør, på grunn av privat avtale om bidrag"
            Resultatkode.AVSLAG_PRIVAT_AVTALE_BIDRAG.visningsnavnIntern(
                Vedtakstype.ENDRING,
            ) shouldBe "Avslag, på grunn av privat avtale om bidrag"
        }

        @Test
        fun `Skal lage visningsnavn for Avslag`() {
            Resultatkode.GODKJENT_BELØP_ER_LAVERE_ENN_FORSKUDDSSATS.visningsnavnIntern(
                Vedtakstype.FASTSETTELSE,
            ) shouldBe "Avslag, godkjent beløp er lavere enn forskuddssats"
            Resultatkode.GODKJENT_BELØP_ER_LAVERE_ENN_FORSKUDDSSATS.visningsnavnIntern(
                Vedtakstype.OPPHØR,
            ) shouldBe "Opphør, godkjent beløp er lavere enn forskuddssats"

            Resultatkode.AVSLAG_OVER_18_ÅR.visningsnavnIntern(
                Vedtakstype.OPPHØR,
            ) shouldBe "Opphør, over 18 år"
            Resultatkode.AVSLAG_OVER_18_ÅR.visningsnavnIntern(
                Vedtakstype.ENDRING,
            ) shouldBe "Avslag, over 18 år"

            Resultatkode.AVSLAG_HØY_INNTEKT.visningsnavnIntern(
                Vedtakstype.OPPHØR,
            ) shouldBe "Opphør, høy inntekt"
            Resultatkode.AVSLAG_HØY_INNTEKT.visningsnavnIntern(
                Vedtakstype.ENDRING,
            ) shouldBe "Avslag, høy inntekt"

            Resultatkode.IKKE_INNKREVING_AV_BIDRAG.visningsnavnIntern(
                Vedtakstype.OPPHØR,
            ) shouldBe "Opphør, ikke innkreving av bidrag"
            Resultatkode.IKKE_INNKREVING_AV_BIDRAG.visningsnavnIntern(
                Vedtakstype.ENDRING,
            ) shouldBe "Avslag, ikke innkreving av bidrag"
        }

        @Test
        fun `skal finne resultatkode fra visningsnavn`() {
            Resultatkode.fraVisningsnavn("Avslag, høy inntekt") shouldBe Resultatkode.AVSLAG_HØY_INNTEKT
            Resultatkode.fraVisningsnavn("Opphør, høy inntekt", Vedtakstype.OPPHØR) shouldBe Resultatkode.AVSLAG_HØY_INNTEKT

            Resultatkode.fraVisningsnavn("Opphør, godkjent beløp er lavere enn forskuddssats", Vedtakstype.OPPHØR) shouldBe
                Resultatkode.GODKJENT_BELØP_ER_LAVERE_ENN_FORSKUDDSSATS
            Resultatkode.fraVisningsnavn("Avslag, godkjent beløp er lavere enn forskuddssats", Vedtakstype.ENDRING) shouldBe
                Resultatkode.GODKJENT_BELØP_ER_LAVERE_ENN_FORSKUDDSSATS
            Resultatkode.fraVisningsnavn("Godkjent beløp er lavere enn forskuddssats") shouldBe
                Resultatkode.GODKJENT_BELØP_ER_LAVERE_ENN_FORSKUDDSSATS

            Resultatkode.fraVisningsnavn("Avslag, over 18 år") shouldBe
                Resultatkode.AVSLAG_OVER_18_ÅR

            Resultatkode.fraVisningsnavn("Ikke full bidragsevne") shouldBe
                Resultatkode.SÆRBIDRAG_IKKE_FULL_BIDRAGSEVNE

            Resultatkode.fraVisningsnavn("På grunn av privat avtale om bidrag") shouldBe
                Resultatkode.AVSLAG_PRIVAT_AVTALE_BIDRAG

            Resultatkode.fraVisningsnavn("Avslag, på grunn av privat avtale om bidrag") shouldBe
                Resultatkode.AVSLAG_PRIVAT_AVTALE_BIDRAG

            Resultatkode.fraVisningsnavn("Opphør, på grunn av privat avtale om bidrag") shouldBe
                Resultatkode.AVSLAG_PRIVAT_AVTALE_BIDRAG

            Resultatkode.fraVisningsnavn("Avslag på grunn av privat avtale om bidrag") shouldBe
                Resultatkode.AVSLAG_PRIVAT_AVTALE_BIDRAG

            Resultatkode.fraVisningsnavn("Avslag, barnets inntekt") shouldBe
                Resultatkode.BARNETS_INNTEKT
            Resultatkode.fraVisningsnavn("Opphør, Barnets inntekt") shouldBe
                Resultatkode.BARNETS_INNTEKT
            Resultatkode.fraVisningsnavn("Barnets inntekt") shouldBe
                Resultatkode.BARNETS_INNTEKT

            Resultatkode.fraVisningsnavn("Avslag, ikke innkreving av bidrag") shouldBe
                Resultatkode.IKKE_INNKREVING_AV_BIDRAG

            Resultatkode.fraVisningsnavn("Opphør, ikke innkreving av bidrag") shouldBe
                Resultatkode.IKKE_INNKREVING_AV_BIDRAG

            Resultatkode.fraVisningsnavn("Ikke innkreving av bidrag") shouldBe
                Resultatkode.IKKE_INNKREVING_AV_BIDRAG

            Resultatkode.fraVisningsnavn("privat avtale") shouldBe
                Resultatkode.PRIVAT_AVTALE

            Resultatkode.fraVisningsnavn("Privat avtale") shouldBe
                Resultatkode.PRIVAT_AVTALE
        }

        @Test
        fun `Valider at alle kodeverdier har visningsnavn`() {
            Resultatkode.entries.forEach {
                assertTrue(it.visningsnavn.intern.isNotEmpty(), "${it.name} mangler visningsnavn")
            }
        }

        @Test
        fun `Skal hente visningsnavn for forskudd resultatkode FORHØYET_FORSKUDD_100_PROSENT`() {
            val visningsnavn = Resultatkode.FORHØYET_FORSKUDD_100_PROSENT.visningsnavn

            visningsnavn.intern shouldBe "Forhøyet forskudd"
            visningsnavn.bruker[Språk.NB] shouldBe "Forhøyet forskudd"
        }

        @Test
        fun `Skal hente visningsnavn for særbidrag resultatkode BARNET_ER_SELVFORSØRGET`() {
            val visningsnavn = Resultatkode.BARNET_ER_SELVFORSØRGET.visningsnavn

            visningsnavn.intern shouldBe "Barnet er selvforsørget"
            visningsnavn.bruker[Språk.NB] shouldBe "Barnet er selvforsørget"
        }

        @Test
        fun `Skal hente visningsnavn for barnebidrag resultatkode BEREGNET_BIDRAG`() {
            val visningsnavn = Resultatkode.BEREGNET_BIDRAG.visningsnavn

            visningsnavn.intern shouldBe "Beregnet bidrag"
            visningsnavn.bruker[Språk.NB] shouldBe "Beregnet bidrag"
        }
    }
}
