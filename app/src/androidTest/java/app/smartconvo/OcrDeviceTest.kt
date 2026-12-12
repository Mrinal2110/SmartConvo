package app.smartconvo

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.smartconvo.data.PdfBoxTextSource
import app.smartconvo.engine.ExtractedDocument
import app.smartconvo.engine.extract.ImportException
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.extract.PdfTextSource
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.ocr.PageOcr
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * OCR on a real Android runtime: image-only PDFs (made-up scanned receipts: clean, tilted with a shadow,
 * and a phone photo on a desk) are rendered by PdfRenderer, read by ML Kit's bundled recogniser with no
 * network, and answered like typed documents. Each scan is read with and without the clean-up step so the
 * log shows what the clean-up is worth. A Tamil page must be reported as unreadable, not imported empty.
 */
@RunWith(AndroidJUnit4::class)
class OcrDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets

    private val truth = ("CITY HARDWARE STORE Receipt No: CH-88213 Date: 04 Dec 2026 Customer: Anil Kapoor Item Qty Amount " +
        "Cordless drill 1 Rs 4,250.00 Drill bits set 2 Rs 980.00 Safety goggles 1 Rs 320.00 Total Rs 5,550.00 " +
        "Goods once sold can be exchanged within 7 days with this receipt.").split(' ')

    private val checks = listOf(
        "what is the receipt number" to "CH-88213",
        "who is the customer" to "Anil Kapoor",
        "what is the total" to "5,550",
        "how much was the cordless drill" to "4,250",
        "how many days to exchange" to "7 days",
    )

    private fun import(file: String, cleanup: Boolean): ExtractedDocument {
        val bytes = assets.open("scanned/$file").use { it.readBytes() }
        val ocr = PageOcr(ctx, cleanup)
        return Importer.extract(file, bytes, PdfTextSource { b -> PdfBoxTextSource().read(b).let { ocr.fill(b, it) } })
    }

    /** Share of the receipt's words found in the read text (each word counted once). */
    private fun recall(doc: ExtractedDocument): Double {
        val got = doc.blocks.joinToString(" ") { it.text }.split(Regex("\\s+")).map { it.lowercase() }.toMutableList()
        var hit = 0
        for (w in truth) if (got.remove(w.lowercase())) hit++
        return hit.toDouble() / truth.size
    }

    private fun answers(doc: ExtractedDocument): Int {
        val e = AnswerEngine(Library("personal", InMemoryStore()).also { it.add(doc) }, { LocalDate.of(2026, 12, 12) })
        return checks.count { (q, want) -> e.ask(q).display.let { a -> Log.i(TAG, "OCRQ ${if (want in a) "PASS" else "FAIL"} | ${doc.name} | $q | ${a.replace('\n', ' ')}"); want in a } }
    }

    @Test fun scannedReceiptsAreReadAndAnswered() {
        val table = StringBuilder("OCR TABLE | file | clean-up | words read | answers | ms\n")
        var cleanTotal = 0
        for (file in listOf("Scanned-Receipt.pdf", "Scanned-Receipt-Tilted.pdf", "Scanned-Receipt-Photo.pdf")) {
            for (cleanup in listOf(false, true)) {
                val t0 = System.currentTimeMillis()
                val doc = runCatching { import(file, cleanup) }.getOrElse { Log.i(TAG, "OCR import failed $file cleanup=$cleanup: ${it.message}"); null }
                val ms = System.currentTimeMillis() - t0
                val r = doc?.let(::recall) ?: 0.0
                val a = doc?.let(::answers) ?: 0
                if (cleanup) cleanTotal += a
                if (doc != null && cleanup) doc.blocks.forEach { Log.i(TAG, "BLOCK $file ${it.kind} | ${it.text.replace('\n', '/')}") }
                Log.i(TAG, "OCR NOTES $file cleanup=$cleanup ${doc?.notes?.warnings}")
                table.append("OCR TABLE | $file | ${if (cleanup) "on" else "off"} | ${"%.0f".format(r * 100)}% | $a/${checks.size} | $ms\n")
            }
        }
        table.lines().forEach { if (it.isNotBlank()) Log.i(TAG, it) }
        // The clean scan must be fully answered; across the three scans most answers must come through.
        assertTrue("too few OCR answers with clean-up: $cleanTotal\n$table", cleanTotal >= 11)
    }

    @Test fun unsupportedScriptIsReportedHonestly() {
        val result = runCatching { import("Scanned-Tamil-Note.pdf", true) }
        val msg = result.exceptionOrNull()?.let { (it as? ImportException)?.reason ?: it.toString() }
            ?: result.getOrNull()?.notes?.warnings.toString()
        Log.i(TAG, "OCR TAMIL | $msg | blocks=${result.getOrNull()?.blocks?.joinToString(" / ") { it.text.take(40) }}")
        assertTrue("a Tamil scan should be reported as unreadable: $msg", msg == Importer.UNREAD_SCAN || "Couldn't read the scan" in msg)
    }

    private companion object { const val TAG = "OcrDeviceTest" }
}
