package com.folenzo.app.engine.extract

import com.folenzo.app.engine.Block
import com.folenzo.app.engine.Box
import com.folenzo.app.engine.ExtractionNotes
import com.folenzo.app.engine.SourceLocator
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/** The words found in one image file, in pixels of the image as shown (after turning it), [width] by [height]. */
data class ImageWords(val width: Int, val height: Int, val words: List<OcrWord>)

/** Reads the words in an image file (PNG, JPEG, ...); on the phone this is ML Kit. */
fun interface ImageTextSource {
    /** [quarterTurns] is how often the image is turned clockwise by 90° before it is shown. Null when it can't be opened. */
    fun read(image: ByteArray, quarterTurns: Int): ImageWords?
    fun progress(done: Int, total: Int) {}
}

/**
 * Words inside pictures in Word and PowerPoint files. The readers note where each picture stands; its image file is
 * read on its own and the words go in at that place, marked as read from an image. Only what the reader of the file
 * would see counts: a part cut off by cropping is left out.
 */
internal object OfficePictures {
    /** One picture: relationship id, then file [part]; [at] is the index of the block it stands before. Sizes in points. */
    data class Place(
        val rel: String, val at: Int, val locator: SourceLocator, val section: String? = null, val part: String? = null,
        val crop: Box = WHOLE, val turns: Int = 0, val width: Float? = null, val height: Float? = null,
    )

    val WHOLE = Box(0f, 0f, 1f, 1f)

    /** Follows a drawing through the XML and gives each picture once its size, crop and turn are known. */
    class Scanner {
        private var rel: String? = null
        private var crop = WHOLE
        private var turns = 0
        private var w: Float? = null
        private var h: Float? = null
        private var groups = 0

        fun tag(name: String, attrs: String, closing: Boolean, selfClosing: Boolean): Place? {
            when (name) {
                // Sizes inside a group are in the group's own units, so they say nothing about points.
                "p:grpSp", "wpg:wgp", "wpg:grpSp" -> if (closing) groups-- else if (!selfClosing) groups++
                "p:pic", "p:sp", "pic:pic", "wps:wsp" -> if (!closing) clear() else return done()
                // The slide's background picture stands outside any shape.
                "p:bg" -> if (!closing) clear() else return done()
                "a:blip" -> if (!closing && rel == null) rel = OfficeReaders.attr(attrs, "r:embed")
                "a:srcRect" -> if (!closing) {
                    fun part(n: String) = ((OfficeReaders.attr(attrs, n)?.toFloatOrNull() ?: 0f) / 100_000f).coerceIn(0f, 1f)
                    crop = Box(part("l"), part("t"), 1 - part("r"), 1 - part("b"))
                }
                "a:xfrm" -> if (!closing) turns = Math.floorMod(Math.round((OfficeReaders.attr(attrs, "rot")?.toFloatOrNull() ?: 0f) / QUARTER), 4)
                "a:ext" -> if (!closing && groups == 0) { points(attrs, "cx")?.let { w = it }; points(attrs, "cy")?.let { h = it } }
                // The older way Word writes a picture.
                "v:shape" -> if (!closing) { clear(); val s = OfficeReaders.attr(attrs, "style").orEmpty(); w = styled(s, "width"); h = styled(s, "height") }
                "v:imagedata" -> if (!closing) { rel = OfficeReaders.attr(attrs, "r:id"); return done() }
            }
            return null
        }

        private fun points(attrs: String, n: String) = OfficeReaders.attr(attrs, n)?.toFloatOrNull()?.div(EMU)
        private fun styled(s: String, n: String) = Regex("(?:^|;)\\s*$n:([\\d.]+)pt").find(s)?.groupValues?.get(1)?.toFloatOrNull()
        private fun clear() { rel = null; crop = WHOLE; turns = 0; w = null; h = null }
        private fun done(): Place? = rel?.let { Place(it, 0, SourceLocator(), crop = crop, turns = turns, width = w, height = h) }.also { clear() }
    }

    /** Puts the words of the pictures at [places] into [blocks], or notes that there are pictures still to read. */
    fun add(bytes: ByteArray, blocks: List<Block>, places: List<Place>, images: ImageTextSource?): Pair<List<Block>, ExtractionNotes> {
        // A logo on every slide, or the copy Word keeps for older versions, is one picture.
        val shown = places.filter { p -> p.part != null && !icon(p) && p.crop.x1 > p.crop.x0 && p.crop.y1 > p.crop.y0 }.distinctBy { Triple(it.part, it.crop, it.turns) }
        if (shown.isEmpty()) return blocks to ExtractionNotes()
        if (images == null) return blocks to ExtractionNotes(picturePages = shown.map { it.locator.page ?: 1 }.distinct())
        val wanted = shown.groupBy({ it.part!! }, { it.turns }).entries.take(MAX_PICTURES).associate { it.key to it.value.toSet() }
        val read = readParts(bytes, wanted, images)
        val out = blocks.toMutableList()
        val unclear = ArrayList<String>()
        var tables = (blocks.mapNotNull { it.locator.table }.maxOrNull() ?: -1) + 1
        val placed = shown.map { p -> p to read[p.part to p.turns]?.let { wordsOf(it, p, unclear, tables) }.orEmpty().also { bs -> tables += (bs.mapNotNull { it.locator.table }.maxOrNull()?.minus(tables)?.plus(1)) ?: 0 } }
        // From the end, so the places before stay right; pictures at the same place keep their order.
        for ((p, words) in placed.sortedBy { it.first.at }.asReversed()) out.addAll(p.at.coerceAtMost(out.size), words)
        val left = shown.count { read[it.part to it.turns] == null }
        return out.mapIndexed { i, b -> b.copy(ordinal = i) } to ExtractionNotes(warnings = listOfNotNull(
            if (left > 0) "Words in $left picture${if (left == 1) "" else "s"} weren't read." else null,
            PictureText.unclearNote(unclear),
        ))
    }

    private fun icon(p: Place): Boolean = p.width != null && p.height != null && (minOf(p.width, p.height) < PictureText.MIN_SHORT || maxOf(p.width, p.height) < PictureText.MIN_LONG)

    /** One pass over the file, holding one picture at a time. A picture that fails is left out of the result. */
    private fun readParts(bytes: ByteArray, wanted: Map<String, Set<Int>>, images: ImageTextSource): Map<Pair<String, Int>, ImageWords> {
        val out = HashMap<Pair<String, Int>, ImageWords>()
        var done = 0
        images.progress(0, wanted.size)
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
                while (done < wanted.size) {
                    val e = z.nextEntry ?: break
                    val turns = wanted[e.name] ?: continue
                    val image = bounded(z)
                    if (image != null) for (t in turns) runCatching { images.read(image, t) }.getOrNull()?.let { out[e.name to t] = it }
                    images.progress(++done, wanted.size)
                }
            }
        } catch (e: java.io.IOException) {
            // The typed text has been read already; pictures after the damage are reported as not read.
        }
        return out
    }

    private fun bounded(z: ZipInputStream): ByteArray? {
        val buf = ByteArrayOutputStream(); val chunk = ByteArray(16 * 1024)
        while (true) {
            val n = z.read(chunk); if (n < 0) return buf.toByteArray()
            if (buf.size() + n > MAX_IMAGE_BYTES) return null
            buf.write(chunk, 0, n)
        }
    }

    private fun wordsOf(image: ImageWords, p: Place, unclear: MutableList<String>, firstTable: Int): List<Block> {
        var c = p.crop
        repeat(p.turns) { c = Box(1 - c.y1, c.x0, 1 - c.y0, c.x1) }
        val left = c.x0 * image.width; val top = c.y0 * image.height
        val w = (c.x1 - c.x0) * image.width; val h = (c.y1 - c.y0) * image.height
        // The layout reader works in points: use the size the picture is shown at.
        val k = ((if (p.turns % 2 == 0) p.width else p.height) ?: 540f).coerceIn(200f, 800f) / w
        val words = OcrRepair.repair(image.words.filter { o ->
            val x = (o.left + o.right) / 2 - left; val y = (o.top + o.bottom) / 2 - top
            x in 0f..w && y in 0f..h && PictureText.readable(o)
        }.map { it.copy(left = (it.left - left) * k, right = (it.right - left) * k, top = (it.top - top) * k, bottom = (it.bottom - top) * k) })
        if (!PictureText.worthKeeping(words)) return emptyList()
        unclear += PictureText.doubtful(words)
        return PictureText.blocksOf(words, w * k, h * k, p.locator.page).map { b ->
            // The box is in the picture, not on a page of this file.
            b.copy(box = null, section = p.section, locator = b.locator.copy(heading = p.locator.heading, paragraph = p.locator.paragraph.takeIf { b.locator.table == null }, table = b.locator.table?.plus(firstTable)))
        }
    }

    private const val EMU = 12_700f
    private const val QUARTER = 5_400_000f
    private const val MAX_PICTURES = 40
    private const val MAX_IMAGE_BYTES = 30 * 1024 * 1024
}
