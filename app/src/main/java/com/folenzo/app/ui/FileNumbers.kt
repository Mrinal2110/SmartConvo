package com.folenzo.app.ui

import com.folenzo.app.engine.BlockKind
import com.folenzo.app.engine.DocFormat
import com.folenzo.app.engine.DocumentRevision
import com.folenzo.app.security.Originals
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject

/** What can be counted about a file of any kind, for its details in My Space. [bars]: words on each page or part. */
internal data class FileNumbers(
    val words: Int, val letters: Int, val paragraphs: Int, val rows: Int, val tables: Int, val pictures: Int, val topics: Int,
    val topWord: String?, val topUses: Int, val bars: List<Int>, val pages: Int?,
    /** The page with the most words (null when the file has no pages), and how many pages were read from a scan. */
    val longest: Int?, val scanned: Int,
) {
    val minutes get() = ((words + 199) / 200).coerceAtLeast(1)
}

/** Counts a file on the phone. Reads the whole text (and the original for its pictures), so never on the main thread. */
internal object CountFile {
    private const val PAGES_LOOKED_AT = 400
    private const val BARS = 24
    private const val TOPICS = 5

    private val WORD = Regex("[\\p{L}\\p{N}]+(?:['’.-][\\p{L}\\p{N}]+)*")
    private val STOP = ("about above after again also because been before being below between both could does doing down during each else even every " +
        "from further have having here hers just like made make many more most much must only other ours over please same shall should since some such than that " +
        "their them then there these they this those through under until upon very want were what when where which while whom whose will with within without would your yours page pages").split(' ').toHashSet()

    fun words(text: String): Int = WORD.findAll(text).count()

    fun tables(d: DocumentRevision): Int = d.blocks.mapNotNullTo(HashSet()) { b -> b.locator.table?.let { (b.locator.page ?: 0) to it } }.size

    /** The words a file uses most, at least twice each, with how often. */
    fun topics(texts: Sequence<String>, most: Int = TOPICS): List<Pair<String, Int>> {
        val n = HashMap<String, Int>()
        for (t in texts) for (m in WORD.findAll(t.lowercase())) {
            val w = m.value
            if (w.length >= 4 && w !in STOP && w.none(Char::isDigit)) n[w] = (n[w] ?: 0) + 1
        }
        return n.entries.filter { it.value >= 2 }.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(most).map { it.key to it.value }
    }

    fun of(d: DocumentRevision, originals: Originals): FileNumbers {
        val top = topics(d.blocks.asSequence().map { it.text })
        val counts = d.blocks.map { it to words(it.text) }
        val pages = (d.pageCount ?: 0).coerceAtLeast(d.blocks.maxOfOrNull { it.locator.page ?: 0 } ?: 0)
        // One bar for each page; a long file, or one without pages, is cut into equal parts.
        val bars = if (pages > 1) {
            val n = pages.coerceAtMost(BARS)
            IntArray(n).also { a -> counts.forEach { (b, w) -> b.locator.page?.let { p -> a[((p - 1).coerceIn(0, pages - 1) * n) / pages] += w } } }.toList()
        } else if (counts.size < 4) emptyList() else {
            val n = counts.size.coerceAtMost(BARS)
            IntArray(n).also { a -> counts.forEachIndexed { i, (_, w) -> a[i * n / counts.size] += w } }.toList()
        }
        return FileNumbers(
            words = counts.sumOf { it.second }, letters = d.blocks.sumOf { b -> b.text.count(Char::isLetter) },
            paragraphs = d.blocks.count { it.kind == BlockKind.PARAGRAPH || it.kind == BlockKind.LINE || it.kind == BlockKind.FIELD },
            rows = d.blocks.filter { it.kind == BlockKind.CELL }.mapTo(HashSet()) { Triple(it.locator.page, it.locator.table, it.locator.row) }.size,
            tables = tables(d), pictures = pictures(d, originals), topics = top.size,
            topWord = top.firstOrNull()?.first, topUses = top.firstOrNull()?.second ?: 0, bars = bars, pages = d.pageCount,
            longest = if (pages > 1) counts.groupBy({ it.first.locator.page }, { it.second }).filterKeys { it != null }.maxByOrNull { it.value.sum() }?.key else null,
            scanned = d.blocks.filter { it.origin != com.folenzo.app.engine.Origin.TYPED }.mapNotNullTo(HashSet()) { it.locator.page }.size,
        )
    }

    /** How many pictures the original file has; 0 when it wasn't kept or can't be read. */
    fun pictures(d: DocumentRevision, originals: Originals): Int = if (d.format != DocFormat.PDF && d.format != DocFormat.DOCX) 0 else try {
        val bytes = originals.read(d.docId)
        when {
            bytes == null -> 0
            d.format == DocFormat.PDF -> PDDocument.load(bytes).use { pdf -> pdf.pages.asSequence().take(PAGES_LOOKED_AT).sumOf { images(it.resources, 0) } }
            else -> java.util.zip.ZipInputStream(bytes.inputStream()).use { zip -> generateSequence { zip.nextEntry }.count { it.name.startsWith("word/media/") } }
        }
    } catch (_: Exception) { 0 } catch (_: OutOfMemoryError) { 0 }

    private fun images(r: PDResources?, depth: Int): Int = if (r == null || depth > 3) 0 else r.xObjectNames.sumOf { name ->
        if (r.isImageXObject(name)) 1 else (runCatching { r.getXObject(name) }.getOrNull() as? PDFormXObject)?.let { images(it.resources, depth + 1) } ?: 0
    }
}
