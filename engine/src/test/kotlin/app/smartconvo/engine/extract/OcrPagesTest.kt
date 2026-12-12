package app.smartconvo.engine.extract

import app.smartconvo.engine.layout.PageGlyphs
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A scanned page: no text layer; recognised words (as the phone's OCR returns them) fill it in. */
class OcrPagesTest {
    private var y = 60f
    private fun line(vararg parts: Pair<Float, String>): List<OcrWord> {
        val out = mutableListOf<OcrWord>()
        for ((x0, text) in parts) {
            var x = x0
            for (w in text.split(' ')) { out += OcrWord(w, x, y, x + w.length * 6.2f, y + 12f); x += w.length * 6.2f + 4.5f }
        }
        y += 20f
        return out
    }

    private fun scannedReceipt(): List<OcrWord> = buildList {
        addAll(line(50f to "CITY HARDWARE STORE"))
        addAll(line(50f to "Receipt No:", 200f to "CH-88213"))
        addAll(line(50f to "Date:", 200f to "04 Dec 2026"))
        addAll(line(50f to "Customer:", 200f to "Anil Kapoor"))
        y += 10f
        addAll(line(50f to "Item", 260f to "Qty", 340f to "Amount"))
        addAll(line(50f to "Cordless drill", 260f to "1", 340f to "Rs 4,250.00"))
        addAll(line(50f to "Drill bits set", 260f to "2", 340f to "Rs 980.00"))
        addAll(line(50f to "Safety goggles", 260f to "1", 340f to "Rs 320.00"))
        addAll(line(50f to "Total", 340f to "Rs 5,550.00"))
        y += 10f
        addAll(line(50f to "Goods once sold can be exchanged within 7 days with this receipt."))
    }

    private val scanSource = PdfTextSource { PdfText(listOf(""), glyphs = listOf(PageGlyphs(595f, 842f, emptyList()))) }

    @Test fun `a page without text needs OCR`() {
        assertTrue(OcrPages.needsOcr(PageGlyphs(595f, 842f, emptyList())))
    }

    @Test fun `answers come from a scanned page once OCR fills it`() {
        val words = scannedReceipt()
        val source = PdfTextSource { bytes -> OcrPages.merge(scanSource.read(bytes), mapOf(0 to words)) }
        val doc = Importer.extract("Receipt-scan.pdf", "%PDF-1.4 scan".toByteArray(), source)
        assertTrue(doc.notes.warnings.any { "scan" in it }, doc.notes.toString())
        if (System.getProperty("smartconvo.probeQ") == "ocr") doc.blocks.forEach { println("OCRBLOCK ${it.kind} | ${it.text.replace('\n', '/')}") }
        val l = Library("personal", InMemoryStore()).also { it.add(doc) }
        val e = AnswerEngine(l, { LocalDate.of(2026, 12, 12) })
        val checks = listOf(
            "what is the receipt number" to "CH-88213",
            "who is the customer" to "Anil Kapoor",
            "what is the total" to "5,550",
            "how much was the cordless drill" to "4,250",
            "how many days to exchange" to "7 days",
        )
        val fails = checks.mapNotNull { (q, want) -> e.ask(q).display.let { if (want in it) null else "$q -> $it [${e.lastRoute}]" } }
        assertTrue(fails.isEmpty(), fails.joinToString("\n"))
    }

    @Test fun `plain text of a scanned page keeps lines`() {
        val t = OcrPages.merge(scanSource.read(ByteArray(0)), mapOf(0 to scannedReceipt()))
        assertEquals("CITY HARDWARE STORE", t.pages[0].lines().first())
        assertEquals(listOf(1), t.ocrPages)
    }
}
