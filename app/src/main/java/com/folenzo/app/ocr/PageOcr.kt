package com.folenzo.app.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.folenzo.app.engine.extract.ImageTextSource
import com.folenzo.app.engine.extract.ImageWords
import com.folenzo.app.engine.extract.OcrPages
import com.folenzo.app.engine.extract.OcrWord
import com.folenzo.app.engine.extract.PdfText
import com.folenzo.app.engine.extract.PictureArea
import com.folenzo.app.engine.extract.PictureText
import com.folenzo.app.engine.extract.PictureWords
import com.folenzo.app.engine.extract.GrayImage
import com.folenzo.app.engine.extract.ScanCleanup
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
 * layer, and the pictures on the other pages, are read, so mixed PDFs stay fast. A page the Latin reader can't read well is read again for Hindi
 * (Devanagari, whose model Google Play services downloads at install). Handwriting and other scripts are not
 * read; such pages are reported honestly instead of returning nothing.
 */
class PageOcr(private val context: Context, private val cleanup: Boolean = true) {
    /** Longest side of the page image; enough for 9 pt print, small enough for budget phones. */
    private val maxSide = 2200

    /** True after a [fill] that met a page needing the Hindi reader while Play services hadn't downloaded it yet. */
    @Volatile var hindiNotReady = false; private set

    /**
     * Reads what has no typed text: whole pages that are scans (up to [maxPages]), then the pictures on typed pages (up to
     * [maxPictures]), each drawn on its own so a small picture takes little memory. Pictures past the limit are named in
     * the document's notes.
     */
    fun fill(bytes: ByteArray, text: PdfText, maxPages: Int = 30, maxPictures: Int = 40, onPage: (done: Int, total: Int) -> Unit = { _, _ -> }): PdfText {
        val glyphs = text.glyphs ?: return text
        val todo = glyphs.indices.filter { OcrPages.needsOcr(glyphs[it]) }.take(maxPages)
        val areas = PictureText.areas(glyphs).take(maxPictures)
        if (todo.isEmpty() && areas.isEmpty()) return text
        val total = todo.size + areas.size
        onPage(0, total)
        // PdfRenderer needs a file: a private temporary copy in the app's cache, deleted right after.
        val tmp = File.createTempFile("ocr", ".pdf", context.cacheDir)
        val readers = Readers()
        hindiNotReady = false
        val out = HashMap<Int, List<OcrWord>>()
        val unread = ArrayList<Int>()
        val pictures = ArrayList<PictureWords>()
        try {
            tmp.writeBytes(bytes)
            ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { renderer ->
                    for ((n, i) in todo.withIndex()) {
                        if (n > 0) onPage(n, total)
                        if (i >= renderer.pageCount) continue
                        renderer.openPage(i).use { page ->
                            val scale = maxSide.toFloat() / maxOf(page.width, page.height)
                            val bmp = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            // Boxes come in image pixels; the engine works in page points.
                            val read = readers.read(bmp, glyphs[i].width / bmp.width)
                            if (OcrPages.looksUnread(read.words, read.inkShare)) unread += i
                            else if (read.words.isNotEmpty()) out[i] = read.words
                        }
                    }
                }
            }
            if (areas.isNotEmpty()) ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { renderer ->
                    for ((n, a) in areas.withIndex()) {
                        if (todo.size + n > 0) onPage(todo.size + n, total)
                        if (a.page >= renderer.pageCount) continue
                        // One picture that can't be read leaves the others alone.
                        runCatching { renderer.openPage(a.page).use { page -> pictures += PictureWords(a, readPicture(page, a, readers)) } }
                    }
                }
            }
        } catch (e: Exception) {
            // OCR is best effort: the document still imports, with the unread pages flagged.
        } finally {
            readers.close()
            tmp.delete()
        }
        return OcrPages.merge(text, out, unread).copy(pictures = pictures)
    }

    /** Draws only the picture's part of the page, at print sharpness (300 dots an inch) unless that would be a very large image. */
    private fun readPicture(page: PdfRenderer.Page, a: PictureArea, readers: Readers): List<OcrWord> {
        val w = a.box.x1 - a.box.x0; val h = a.box.y1 - a.box.y0
        val scale = minOf(300f / 72f, maxSide / maxOf(w, h))
        val bmp = Bitmap.createBitmap((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        page.render(bmp, null, Matrix().apply { postTranslate(-a.box.x0, -a.box.y0); postScale(scale, scale) }, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        // A screenshot or a poster is sharp and has colours of its own: the clean-up made for paper scans would only cost time.
        return readers.read(bmp, 1 / scale, clean = false).words.map { it.copy(left = it.left + a.box.x0, right = it.right + a.box.x0, top = it.top + a.box.y0, bottom = it.bottom + a.box.y0) }
    }

    /**
     * Runs [block] with a reader for pictures inside Word and PowerPoint files. The text recognisers are made for the first
     * picture and closed afterwards, so a file without pictures costs nothing.
     */
    fun <T> withImages(onPicture: (done: Int, total: Int) -> Unit = { _, _ -> }, block: (ImageTextSource) -> T): T {
        val readers = lazy { Readers() }
        try {
            return block(object : ImageTextSource {
                override fun read(image: ByteArray, quarterTurns: Int): ImageWords? = try {
                    decode(image, quarterTurns)?.let { bmp -> val w = bmp.width; val h = bmp.height; ImageWords(w, h, readers.value.read(bmp, 1f, clean = false).words) }
                } catch (e: OutOfMemoryError) { null }
                override fun progress(done: Int, total: Int) = onPicture(done, total)
            })
        } finally { if (readers.isInitialized()) readers.value.close() }
    }

    /** The image as shown, on a plain background, large enough to read and no larger than a scanned page. */
    private fun decode(image: ByteArray, quarterTurns: Int): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(image, 0, image.size, size)
        val long = maxOf(size.outWidth, size.outHeight)
        if (long <= 0) return null
        var sample = 1
        while (long / (sample * 2) >= maxSide) sample *= 2
        val raw = BitmapFactory.decodeByteArray(image, 0, image.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        try {
            // Small print in a small image is read better enlarged, as a page at print sharpness would be.
            val k = minOf(maxSide.toFloat() / maxOf(raw.width, raw.height), 2f)
            val m = Matrix().apply { postScale(k, k); postRotate(90f * quarterTurns) }
            val box = android.graphics.RectF(0f, 0f, raw.width.toFloat(), raw.height.toFloat()).also { m.mapRect(it) }
            m.postTranslate(-box.left, -box.top)
            val out = Bitmap.createBitmap(box.width().toInt().coerceAtLeast(1), box.height().toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            out.eraseColor(if (raw.hasAlpha() && mostlyLight(raw)) Color.BLACK else Color.WHITE)
            Canvas(out).drawBitmap(raw, m, Paint(Paint.FILTER_BITMAP_FLAG))
            return out
        } finally { raw.recycle() }
    }

    /** White lettering on a see-through background would vanish on white. */
    private fun mostlyLight(b: Bitmap): Boolean {
        var light = 0; var solid = 0; var clear = 0
        for (y in 0 until b.height step maxOf(1, b.height / 200)) for (x in 0 until b.width step maxOf(1, b.width / 200)) {
            val c = b.getPixel(x, y)
            if (Color.alpha(c) < 128) clear++ else { solid++; if (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114 > 200_000) light++ }
        }
        return clear > 0 && light * 2 > solid
    }

    private class Read(val words: List<OcrWord>, val inkShare: Double)

    /** The text recognisers, made once for a document and closed after it. */
    private inner class Readers {
        private val latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        // Made only when a page needs it; it reads Hindi and English, so it can take over a whole page.
        private var hindi: com.google.mlkit.vision.text.TextRecognizer? = null
        private var hindiFailed = false

        /** The words of [bmp] with their boxes times [k]; the bitmap is freed. */
        fun read(bmp: Bitmap, k: Float, clean: Boolean = cleanup): Read {
            var input = bmp
            try {
                val gray = toGray(bmp)
                // Words come back in the cleaned image; (x + dx, y + dy) is the straightened full image.
                var dx = 0; var dy = 0
                var cleaned: GrayImage? = null
                if (clean) {
                    val c = ScanCleanup.clean(gray)
                    cleaned = c.image
                    input = toBitmap(c.image); dx = c.left; dy = c.top
                }
                fun read(image: Bitmap, r: com.google.mlkit.vision.text.TextRecognizer = latin): List<OcrWord> {
                    val result = Tasks.await(r.process(InputImage.fromBitmap(image, 0)), 60, TimeUnit.SECONDS)
                    return result.textBlocks.flatMap { b -> b.lines }.flatMap { l -> l.elements }.mapNotNull { e ->
                        val box = e.boundingBox ?: return@mapNotNull null
                        OcrWord(e.text, (box.left + dx) * k, (box.top + dy) * k, (box.right + dx) * k, (box.bottom + dy) * k, e.confidence)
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
                return Read(words, gray.inkShare())
            } finally {
                if (input !== bmp) input.recycle()
                bmp.recycle()
            }
        }

        fun close() { latin.close(); hindi?.close() }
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
