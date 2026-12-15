package app.dore.desktop.data

import app.smartconvo.engine.extract.ImportException
import app.smartconvo.engine.extract.PdfText
import app.smartconvo.engine.extract.PdfTextSource
import app.smartconvo.engine.index.Text
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.text.PDFTextStripper
import org.apache.pdfbox.text.TextPosition
import app.smartconvo.engine.layout.Glyph
import app.smartconvo.engine.layout.PageGlyphs
import app.smartconvo.engine.layout.Words

/**
 * PDF extraction with desktop PDFBox (the same 2.0.27 code line as PDFBox-Android on the phone). Reads every character with its position, font and size, so the
 * engine's layout reader can rebuild columns, tables, forms, headers and footers (same as the JVM tests).
 * Very long PDFs (over [maxLayoutPages]) fall back to plain page text to bound memory,
 * flagging pages where stream order and positional order disagree.
 */
class PdfBoxTextSource(private val maxPages: Int = 2000, private val maxLayoutPages: Int = 300) : PdfTextSource {
    override fun read(bytes: ByteArray): PdfText {
        val doc = try {
            PDDocument.load(bytes)
        } catch (e: InvalidPasswordException) {
            throw ImportException("This PDF is password-protected. Remove the password and import it again.")
        } catch (e: Exception) {
            throw ImportException("This PDF is damaged or not a valid PDF file.")
        }
        doc.use { d ->
            if (d.isEncrypted && !d.currentAccessPermission.canExtractContent())
                throw ImportException("This PDF does not allow text extraction.")
            if (d.numberOfPages > maxPages) throw ImportException("This PDF has more than $maxPages pages.")
            if (d.numberOfPages <= maxLayoutPages) return withGlyphs(d)
            val stream = PDFTextStripper()
            val positional = PDFTextStripper().apply { sortByPosition = true }
            val pages = mutableListOf<String>()
            val uncertain = mutableListOf<Int>()
            for (p in 1..d.numberOfPages) {
                stream.startPage = p; stream.endPage = p
                positional.startPage = p; positional.endPage = p
                val a = stream.getText(d)
                val b = positional.getText(d)
                pages += b
                if (orderDiffers(a, b)) uncertain += p
            }
            return PdfText(pages, uncertain)
        }
    }

    private fun withGlyphs(d: PDDocument): PdfText {
        val pages = mutableListOf<PageGlyphs>()
        val text = mutableListOf<String>()
        for (p in 1..d.numberOfPages) {
            val glyphs = ArrayList<Glyph>(2048)
            val s = object : PDFTextStripper() {
                override fun writeString(t: String?, positions: MutableList<TextPosition>) {
                    for (tp in positions) glyphs += Glyph(
                        tp.unicode?.takeIf { it.isNotEmpty() && it != "\u0000" } ?: Words.UNKNOWN,
                        tp.xDirAdj, tp.yDirAdj, tp.widthDirAdj, tp.fontSizeInPt, tp.font?.name ?: "",
                    )
                }
            }
            s.sortByPosition = false; s.startPage = p; s.endPage = p
            text += s.getText(d)
            val box = d.getPage(p - 1).cropBox
            pages += PageGlyphs(box.width, box.height, glyphs)
        }
        return PdfText(text, glyphs = pages)
    }

    private fun orderDiffers(a: String, b: String): Boolean {
        val ta = Text.tokens(a); val tb = Text.tokens(b)
        if (ta.size < 20) return false
        val ba = ta.zipWithNext().toSet(); val bb = tb.zipWithNext().toSet()
        val inter = ba.intersect(bb).size.toDouble()
        return inter / maxOf(ba.size, 1) < 0.8
    }
}
