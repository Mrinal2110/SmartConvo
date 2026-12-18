package app.smartconvo.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import app.smartconvo.engine.extract.OcrPages
import app.smartconvo.engine.extract.OcrWord
import app.smartconvo.engine.extract.PdfText
import app.smartconvo.engine.extract.GrayImage
import app.smartconvo.engine.extract.ScanCleanup
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Reads scanned PDF pages on the phone. Pages with no text layer are drawn to an image with Android's own
 * PdfRenderer and read by ML Kit's bundled text recogniser (model inside the app, works offline, nothing
 * leaves the phone). The recognised words, with their boxes, go to the engine as glyphs, so a scan is read
 * by the same layout reader as a typed PDF. Before reading, a light clean-up (no model) evens out shadows,
 * boosts faint print, straightens a tilted page and crops to the text. Only pages without a usable text
 * layer are read, so mixed PDFs stay fast. A page the Latin reader can't read well is read again for Hindi
 * (Devanagari, whose model Google Play services downloads at install). Handwriting and other scripts are not
 * read; such pages are reported honestly instead of returning nothing.
 */
class PageOcr(private val context: Context, private val cleanup: Boolean = true) {
    /** Longest side of the page image; enough for 9 pt print, small enough for budget phones. */
    private val maxSide = 2200

    /** True after a [fill] that met a page needing the Hindi reader while Play services hadn't downloaded it yet. */
    @Volatile var hindiNotReady = false; private set

    fun fill(bytes: ByteArray, text: PdfText, maxPages: Int = 30, onPage: (done: Int, total: Int) -> Unit = { _, _ -> }): PdfText {
        val glyphs = text.glyphs ?: return text
        val todo = glyphs.indices.filter { OcrPages.needsOcr(glyphs[it]) }.take(maxPages)
        if (todo.isEmpty()) return text
        onPage(0, todo.size)
        // PdfRenderer needs a file: a private temporary copy in the app's cache, deleted right after.
        val tmp = File.createTempFile("ocr", ".pdf", context.cacheDir)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        // Made only when a page needs it; it reads Hindi and English, so it can take over a whole page.
        var hindi: com.google.mlkit.vision.text.TextRecognizer? = null
        var hindiFailed = false
        hindiNotReady = false
        try {
            tmp.writeBytes(bytes)
            val out = HashMap<Int, List<OcrWord>>()
            val unread = ArrayList<Int>()
            ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { renderer ->
                    for ((n, i) in todo.withIndex()) {
                        if (n > 0) onPage(n, todo.size)
                        if (i >= renderer.pageCount) continue
                        renderer.openPage(i).use { page ->
                            val scale = maxSide.toFloat() / maxOf(page.width, page.height)
                            val bmp = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            var input = bmp
                            try {
                                val gray = toGray(bmp)
                                // Words come back in the cleaned image; (x + dx, y + dy) is the straightened full page.
                                var dx = 0; var dy = 0
                                var cleaned: GrayImage? = null
                                if (cleanup) {
                                    val c = ScanCleanup.clean(gray)
                                    cleaned = c.image
                                    input = toBitmap(c.image); dx = c.left; dy = c.top
                                }
                                // Boxes come in image pixels; the engine works in page points.
                                val k = glyphs[i].width / bmp.width
                                fun read(image: Bitmap, r: com.google.mlkit.vision.text.TextRecognizer = recognizer): List<OcrWord> {
                                    val result = Tasks.await(r.process(InputImage.fromBitmap(image, 0)), 60, TimeUnit.SECONDS)
                                    return result.textBlocks.flatMap { b -> b.lines }.flatMap { l -> l.elements }.mapNotNull { e ->
                                        val r = e.boundingBox ?: return@mapNotNull null
                                        OcrWord(e.text, (r.left + dx) * k, (r.top + dy) * k, (r.right + dx) * k, (r.bottom + dy) * k, e.confidence)
                                    }
                                }
                                var words = read(input)
                                // Unsure read (faint print, uneven light): try once more in black and white by local contrast.
                                if (cleaned != null && unsure(words)) {
                                    val bw = toBitmap(ScanCleanup.adaptiveThreshold(cleaned))
                                    try {
                                        val again = read(bw)
                                        if (again.size >= words.size * 0.8 && meanConfidence(again) > meanConfidence(words) + 0.05) words = again
                                    } finally { bw.recycle() }
                                }
                                // Still unsure or nearly empty: try the Hindi reader and keep whichever read better.
                                if (!hindiFailed && (unsure(words) || OcrPages.looksUnread(words, gray.inkShare()))) {
                                    try {
                                        val h = hindi ?: TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build()).also { hindi = it }
                                        val dev = read(input, h)
                                        if (dev.size >= words.size * 0.6 && meanConfidence(dev) > meanConfidence(words)) words = dev
                                    } catch (e: Exception) {
                                        // Usually: Play services hasn't finished downloading the Hindi model yet.
                                        hindiFailed = true; hindiNotReady = true
                                    }
                                }
                                if (OcrPages.looksUnread(words, gray.inkShare())) unread += i
                                else if (words.isNotEmpty()) out[i] = words
                            } finally {
                                if (input !== bmp) input.recycle()
                                bmp.recycle()
                            }
                        }
                    }
                }
            }
            return OcrPages.merge(text, out, unread)
        } catch (e: Exception) {
            // OCR is best effort: the document still imports, with the unread pages flagged.
            return text
        } finally {
            recognizer.close()
            hindi?.close()
            tmp.delete()
        }
    }

    private fun unsure(words: List<OcrWord>) = words.isEmpty() || words.count { it.confidence < 0.5f } > words.size * 0.3

    private fun meanConfidence(words: List<OcrWord>) = if (words.isEmpty()) 0.0 else words.sumOf { it.confidence.toDouble() } / words.size

    private fun toGray(b: Bitmap): GrayImage {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        for (j in px.indices) { val c = px[j]; px[j] = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000 }
        return GrayImage(b.width, b.height, px)
    }

    private fun toBitmap(g: GrayImage): Bitmap {
        val px = IntArray(g.px.size) { val v = g.px[it]; Color.rgb(v, v, v) }
        return Bitmap.createBitmap(px, g.width, g.height, Bitmap.Config.ARGB_8888)
    }
}
