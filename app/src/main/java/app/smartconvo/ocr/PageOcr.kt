package app.smartconvo.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import app.smartconvo.engine.extract.OcrPages
import app.smartconvo.engine.extract.OcrWord
import app.smartconvo.engine.extract.PdfText
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Reads scanned PDF pages on the phone. Pages with no text layer are drawn to an image with Android's own
 * PdfRenderer and read by ML Kit's bundled text recogniser (model inside the app, works offline, nothing
 * leaves the phone). The recognised words, with their boxes, go to the engine as glyphs, so a scan is read
 * by the same layout reader as a typed PDF. Handwriting is not read reliably.
 */
class PageOcr(private val context: Context) {
    /** Longest side of the page image; enough for 9 pt print, small enough for budget phones. */
    private val maxSide = 2200

    fun fill(bytes: ByteArray, text: PdfText, maxPages: Int = 30): PdfText {
        val glyphs = text.glyphs ?: return text
        val todo = glyphs.indices.filter { OcrPages.needsOcr(glyphs[it]) }.take(maxPages)
        if (todo.isEmpty()) return text
        // PdfRenderer needs a file: a private temporary copy in the app's cache, deleted right after.
        val tmp = File.createTempFile("ocr", ".pdf", context.cacheDir)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            tmp.writeBytes(bytes)
            val out = HashMap<Int, List<OcrWord>>()
            ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { renderer ->
                    for (i in todo) {
                        if (i >= renderer.pageCount) continue
                        renderer.openPage(i).use { page ->
                            val scale = maxSide.toFloat() / maxOf(page.width, page.height)
                            val bmp = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            try {
                                val result = Tasks.await(recognizer.process(InputImage.fromBitmap(bmp, 0)), 60, TimeUnit.SECONDS)
                                // Boxes come in image pixels; the engine works in page points.
                                val k = glyphs[i].width / bmp.width
                                val words = result.textBlocks.flatMap { b -> b.lines }.flatMap { l -> l.elements }.mapNotNull { e ->
                                    val r = e.boundingBox ?: return@mapNotNull null
                                    OcrWord(e.text, r.left * k, r.top * k, r.right * k, r.bottom * k)
                                }
                                if (words.isNotEmpty()) out[i] = words
                            } finally {
                                bmp.recycle()
                            }
                        }
                    }
                }
            }
            return OcrPages.merge(text, out)
        } catch (e: Exception) {
            // OCR is best effort: the document still imports, with the unread pages flagged.
            return text
        } finally {
            recognizer.close()
            tmp.delete()
        }
    }
}
