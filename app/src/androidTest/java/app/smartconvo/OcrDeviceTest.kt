package app.smartconvo

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.smartconvo.data.PdfBoxTextSource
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
 * OCR on a real Android runtime: an image-only PDF (a made-up scanned receipt) is rendered by PdfRenderer,
 * read by ML Kit's bundled recogniser with no network, and answered like a typed document.
 */
@RunWith(AndroidJUnit4::class)
class OcrDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets

    @Test fun scannedReceiptIsReadAndAnswered() {
        val bytes = assets.open("scanned/Scanned-Receipt.pdf").use { it.readBytes() }
        val ocr = PageOcr(ctx)
        val t0 = System.currentTimeMillis()
        val source = PdfTextSource { b -> PdfBoxTextSource().read(b).let { ocr.fill(b, it) } }
        val doc = Importer.extract("Scanned-Receipt.pdf", bytes, source)
        val ms = System.currentTimeMillis() - t0
        Log.i(TAG, "OCR import took $ms ms; warnings=${doc.notes.warnings}; skipped=${doc.notes.skippedPages}")
        doc.blocks.forEach { Log.i(TAG, "BLOCK ${it.kind} | ${it.text.replace('\n', '/')}") }
        assertTrue("page should be read from the scan: ${doc.notes}", doc.notes.warnings.any { "scan" in it } && doc.notes.skippedPages.isEmpty())
        val e = AnswerEngine(Library("personal", InMemoryStore()).also { it.add(doc) }, { LocalDate.of(2026, 12, 12) })
        val checks = listOf(
            "what is the receipt number" to "CH-88213",
            "who is the customer" to "Anil Kapoor",
            "what is the total" to "5,550",
            "how much was the cordless drill" to "4,250",
            "how many days to exchange" to "7 days",
        )
        var pass = 0
        val fails = mutableListOf<String>()
        for ((q, want) in checks) {
            val a = e.ask(q).display
            val ok = want in a
            if (ok) pass++ else fails += "$q -> $a"
            Log.i(TAG, "OCRQ ${if (ok) "PASS" else "FAIL"} | $q | $a")
        }
        Log.i(TAG, "OCR SUMMARY $pass/${checks.size} in $ms ms")
        // OCR can misread a character; most answers must still come through.
        assertTrue("too many OCR answers failed:\n" + fails.joinToString("\n"), pass >= 4)
    }

    private companion object { const val TAG = "OcrDeviceTest" }
}
