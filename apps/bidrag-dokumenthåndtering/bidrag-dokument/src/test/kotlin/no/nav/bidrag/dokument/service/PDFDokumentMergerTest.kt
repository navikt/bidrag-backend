package no.nav.bidrag.dokument.service

import no.nav.bidrag.dokument.dto.DocumentProperties
import org.apache.pdfbox.Loader
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.text.PDFTextStripper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class PDFDokumentMergerTest {
    private val documentProperties = DocumentProperties(resizeToA4 = false, optimizeForPrint = true)

    @Test
    fun `prosessering fjerner referanser til objekter som ikke finnes`() {
        val prosessert = PDFDokumentProcessor().process(pdfMedBokmerkeTilManglendeObjekter("A", 4), documentProperties)

        Loader.loadPDF(prosessert).use { dokument ->
            val bokmerke = dokument.documentCatalog.documentOutline.firstChild
            assertThat(bokmerke.title).isEqualTo("Bokmerke")
            assertThat(bokmerke.cosObject.containsKey(COSName.getPDFName("SE"))).isFalse()
            assertThat(bokmerke.cosObject.getCOSArray(COSName.getPDFName("Test")).size()).isEqualTo(2)
        }
    }

    @Test
    fun `sammenslått dokument inneholder ikke objektstrømmer fra dokumentene det er laget av`() {
        val dokumenter =
            listOf("A" to 4, "B" to 2).mapIndexed { index, (navn, antallSider) ->
                PDFDokumentProcessor().process(
                    pdfMedBokmerkeTilManglendeObjekter(navn, antallSider),
                    DocumentProperties(documentProperties.apply { numberOfDocuments = 2 }, index),
                )
            }

        val sammenslatt = PDFDokumentMerger.merge(dokumenter, documentProperties)

        // Dokumentet har sin egen xref-strøm når det er lagret med kompresjon, og ingen når det er lagret uten. Flere kommer fra kildedokumentene.
        assertThat(Regex("/Type\\s*/XRef").findAll(sammenslatt.toString(Charsets.ISO_8859_1)).count()).isLessThanOrEqualTo(1)
        assertThat(tekstPerSide(sammenslatt)).containsExactly("A1", "A2", "A3", "A4", "B1", "B2")
    }

    private fun tekstPerSide(pdf: ByteArray): List<String> = Loader.loadPDF(pdf).use { dokument ->
        (1..dokument.numberOfPages).map { side ->
            PDFTextStripper()
                .apply {
                    startPage = side
                    endPage = side
                }.getText(dokument)
                .trim()
        }
    }

    /** Bokmerket peker på de to første ledige objektnumrene, som PDFBox ellers gir til objekt- og xref-strømmen ved lagring med kompresjon. */
    private fun pdfMedBokmerkeTilManglendeObjekter(
        navn: String,
        antallSider: Int,
    ): ByteArray {
        val forsteSideobjekt = 6
        val sideobjekter = (0 until antallSider).map { forsteSideobjekt + it * 2 }
        val forsteLedigeObjekt = forsteSideobjekt + antallSider * 2
        val objekter =
            listOf(
                "<< /Type /Catalog /Pages 2 0 R /Outlines 3 0 R >>",
                "<< /Type /Pages /Count $antallSider /Kids [${sideobjekter.joinToString(" ") { "$it 0 R" }}] >>",
                "<< /Type /Outlines /First 4 0 R /Last 4 0 R /Count 1 >>",
                "<< /Title (Bokmerke) /Parent 3 0 R /SE $forsteLedigeObjekt 0 R /Test [1 ${forsteLedigeObjekt + 1} 0 R] >>",
                "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
            ) +
                sideobjekter.flatMapIndexed { index, objektnummer ->
                    val innhold = "BT /F1 24 Tf 50 700 Td ($navn${index + 1}) Tj ET"
                    listOf(
                        "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents ${objektnummer + 1} 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
                        "<< /Length ${innhold.length} >>\nstream\n$innhold\nendstream",
                    )
                }

        val pdf = StringBuilder("%PDF-1.7\n")
        val posisjoner =
            objekter.mapIndexed { index, objekt ->
                pdf.length.also { pdf.append("${index + 1} 0 obj\n$objekt\nendobj\n") }
            }
        val xrefPosisjon = pdf.length
        pdf.append("xref\n0 ${objekter.size + 1}\n0000000000 65535 f \n")
        posisjoner.forEach { pdf.append("${it.toString().padStart(10, '0')} 00000 n \n") }
        pdf.append("trailer\n<< /Size ${objekter.size + 1} /Root 1 0 R >>\nstartxref\n$xrefPosisjon\n%%EOF")
        return pdf.toString().toByteArray(Charsets.ISO_8859_1)
    }
}
