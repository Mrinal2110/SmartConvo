package app.smartconvo.data

import app.smartconvo.engine.extract.ImportException
import app.smartconvo.engine.extract.PdfText
import app.smartconvo.engine.extract.PdfTextSource
import app.smartconvo.engine.index.Text
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper

/**
 * Text-only PDF extraction with PDFBox-Android. Keeps text per page and flags pages where
 * stream order and positional order disagree, which usually means columns or floating boxes.
 */
class PdfBoxTextSource(private val maxPages: Int = 2000) : PdfTextSource {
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

    private fun orderDiffers(a: String, b: String): Boolean {
        val ta = Text.tokens(a); val tb = Text.tokens(b)
        if (ta.size < 20) return false
        val ba = ta.zipWithNext().toSet(); val bb = tb.zipWithNext().toSet()
        val inter = ba.intersect(bb).size.toDouble()
        return inter / maxOf(ba.size, 1) < 0.8
    }
}
