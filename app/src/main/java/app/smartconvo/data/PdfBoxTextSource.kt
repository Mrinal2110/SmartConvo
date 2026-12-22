package app.smartconvo.data

import app.smartconvo.engine.extract.ImportException
import app.smartconvo.engine.extract.PdfText
import app.smartconvo.engine.extract.PdfTextSource
import app.smartconvo.engine.index.Text
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.text.SetTextRenderingMode
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import app.smartconvo.engine.layout.Glyph
import app.smartconvo.engine.layout.PageGlyphs
import app.smartconvo.engine.layout.Picture
import app.smartconvo.engine.layout.Words

/**
 * PDF extraction with PDFBox-Android. Reads every character with its position, font and size, so the
 * engine's layout reader can rebuild columns, tables, forms, headers and footers (same as the JVM tests).
 * Very long PDFs (over [maxLayoutPages]) fall back to plain page text to stay within phone memory,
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
            val pictures = ArrayList<Picture>()
            var hidden = 0
            val crop = d.getPage(p - 1).cropBox
            val turn = d.getPage(p - 1).rotation
            val s = object : PDFTextStripper() {
                init { addOperator(SetTextRenderingMode()) }

                // Text laid invisibly over a scan: its words are read already.
                override fun processTextPosition(tp: TextPosition) {
                    if (graphicsState.textState.renderingMode == RenderingMode.NEITHER) hidden++
                    super.processTextPosition(tp)
                }

                // Where each picture is drawn; its words are read later, on the phone. The picture itself is not loaded here.
                override fun processOperator(operator: Operator, operands: MutableList<COSBase>) {
                    val name = operands.firstOrNull() as? COSName
                    val inline = operator.name == "BI"
                    if (inline || operator.name == "Do" && name != null && resources?.isImageXObject(name) == true) {
                        val key = if (inline) "inline-$p-${pictures.size}"
                        else ((resources.cosObject.getDictionaryObject(COSName.XOBJECT) as? COSDictionary)?.getItem(name) as? COSObject)?.let { "${it.objectNumber} ${it.generationNumber}" } ?: "$p-${name!!.name}"
                        val m = graphicsState.currentTransformationMatrix
                        pictures += Picture(Picture.placed(floatArrayOf(m.scaleX, m.shearY, m.shearX, m.scaleY, m.translateX, m.translateY), crop.lowerLeftX, crop.lowerLeftY, crop.width, crop.height, turn), key)
                    }
                    super.processOperator(operator, operands)
                }

                override fun writeString(t: String?, positions: MutableList<TextPosition>) {
                    for (tp in positions) glyphs += Glyph(
                        tp.unicode?.takeIf { it.isNotEmpty() && it != "\u0000" } ?: Words.UNKNOWN,
                        tp.xDirAdj, tp.yDirAdj, tp.widthDirAdj, tp.fontSizeInPt, tp.font?.name ?: "",
                    )
                }
            }
            s.sortByPosition = false; s.startPage = p; s.endPage = p
            text += s.getText(d)
            pages += PageGlyphs(crop.width, crop.height, glyphs, pictures, hidden)
        }
        return PdfText(text, glyphs = pages)
    }

    companion object {
        /**
         * The glyphs of one page ([page] from 1), for lighting a quoted sentence in Spotlight. Same positions as at
         * import, so they line up with the blocks' boxes. Null when the PDF can't be read.
         */
        fun pageGlyphs(bytes: ByteArray, page: Int): List<Glyph>? = runCatching {
            PDDocument.load(bytes).use { d ->
                if (page !in 1..d.numberOfPages) return@use null
                val glyphs = ArrayList<Glyph>(2048)
                val s = object : PDFTextStripper() {
                    override fun writeString(t: String?, positions: MutableList<TextPosition>) {
                        for (tp in positions) glyphs += Glyph(
                            tp.unicode?.takeIf { it.isNotEmpty() && it != "\u0000" } ?: Words.UNKNOWN,
                            tp.xDirAdj, tp.yDirAdj, tp.widthDirAdj, tp.fontSizeInPt, tp.font?.name ?: "",
                        )
                    }
                }
                s.sortByPosition = false; s.startPage = page; s.endPage = page
                s.getText(d)
                glyphs
            }
        }.getOrNull()
    }

    private fun orderDiffers(a: String, b: String): Boolean {
        val ta = Text.tokens(a); val tb = Text.tokens(b)
        if (ta.size < 20) return false
        val ba = ta.zipWithNext().toSet(); val bb = tb.zipWithNext().toSet()
        val inter = ba.intersect(bb).size.toDouble()
        return inter / maxOf(ba.size, 1) < 0.8
    }
}
