package com.folenzo.app.engine.voice

import com.folenzo.app.engine.Block
import com.folenzo.app.engine.BlockKind
import com.folenzo.app.engine.DocumentRevision
import com.folenzo.app.engine.structure.PageKinds

/**
 * What Listen reads, in order, built from a document's own blocks (folenzo's read-aloud, after the
 * listen-while-you-read idea in ElevenReader and other reader apps; own code, on-device voices only).
 *
 * One [Part] per heading or passage, and one per table row (said as "Column: value"), so a table is
 * heard as sentences instead of loose cells. Page furniture and garbled OCR are left out, and a map or
 * plan page is one short note. [Part.spoken] is what the voice says, [Part.shown] what the screen shows;
 * [wordAt] maps the voice's position back to a word on screen for the moving highlight.
 */
object ListenScript {
    enum class Kind { HEADING, TEXT, ROW, NOTE }

    data class Part(
        val index: Int,
        /** First block of the part, for jumping between the reader and the player. */
        val ordinal: Int,
        /** Every block the part covers (a table row covers its cells). */
        val ordinals: Set<Int>,
        val page: Int?,
        val kind: Kind,
        val shown: String,
        val spoken: String,
    ) {
        val words: Int get() = WORD.findAll(spoken).count()
    }

    /** Builds the script. [say] is the person's pronunciation list ("GST" → "G S T"), applied as whole words. */
    fun build(doc: DocumentRevision, say: Map<String, String> = emptyMap()): List<Part> {
        val out = mutableListOf<Part>()
        val pictures = PageKinds.pictures(doc)
        val blocks = doc.blocks
        var i = 0
        fun add(ordinal: Int, ordinals: Set<Int>, page: Int?, kind: Kind, shown: String, spoken: String) {
            if (spoken.isBlank()) return
            out += Part(out.size, ordinal, ordinals, page, kind, shown, spoken)
        }
        while (i < blocks.size) {
            val b = blocks[i]
            val page = b.locator.page
            if (b.kind == BlockKind.FURNITURE || b.text.isBlank()) { i++; continue }
            val picture = page?.let { pictures[it] }
            if (picture != null) {
                val onPage = mutableSetOf<Int>()
                while (i < blocks.size && blocks[i].locator.page == page) { onPage += blocks[i].ordinal; i++ }
                val note = picture.word.replaceFirstChar { it.uppercase() } + " page. Its labels are skipped."
                add(b.ordinal, onPage, page, Kind.NOTE, note, note)
                continue
            }
            if (b.kind == BlockKind.CELL && b.locator.table != null) {
                val table = b.locator.table
                val cells = mutableListOf<Block>()
                while (i < blocks.size && blocks[i].kind == BlockKind.CELL && blocks[i].locator.table == table) { cells += blocks[i]; i++ }
                tableParts(cells).forEach { (cs, shown, spoken) ->
                    add(cs.first().ordinal, cs.map { it.ordinal }.toSet(), cs.first().locator.page, Kind.ROW, shown, voice(spoken, say))
                }
                continue
            }
            if (PageKinds.garbled(b.text)) { i++; continue }
            val text = b.text.replace(Regex("\\s+"), " ").trim()
            if (b.kind == BlockKind.HEADING) {
                // A heading ends with a stop so the voice pauses before the passage under it.
                add(b.ordinal, setOf(b.ordinal), page, Kind.HEADING, text, voice(text.trimEnd(':') + if (text.last() in ".!?") "" else ".", say))
            } else add(b.ordinal, setOf(b.ordinal), page, Kind.TEXT, text, voice(text, say))
            i++
        }
        return out
    }

    /** Table cells → rows. The first row is the header when it looks like one; each data row is "Header: value; …". */
    private fun tableParts(cells: List<Block>): List<Triple<List<Block>, String, String>> {
        val rows = cells.groupBy { it.locator.row ?: 0 }.toSortedMap().values.map { r -> r.sortedBy { it.locator.column ?: 0 } }
            .map { r -> r.filter { it.text.isNotBlank() && !PageKinds.garbled(it.text) } }.filter { it.isNotEmpty() }
        if (rows.isEmpty()) return emptyList()
        val first = rows.first()
        val headerRow = first.any { it.role == "HEADER" } || (rows.size > 1 && first.none { c -> c.text.any { it.isDigit() } })
        val headers: Map<Int, String> = if (headerRow) first.associate { (it.locator.column ?: 0) to it.text.trim() } else emptyMap()
        val body = if (headerRow) rows.drop(1) else rows
        val out = mutableListOf<Triple<List<Block>, String, String>>()
        if (headerRow) {
            val names = first.joinToString(", ") { it.text.trim() }
            out += Triple(first, first.joinToString(" · ") { it.text.trim() }, "A table with columns $names.")
        }
        for (r in body) {
            val shown = r.joinToString(" · ") { it.text.trim() }
            val spoken = r.joinToString("; ") { c ->
                val h = (c.header ?: headers[c.locator.column ?: 0])?.trim()?.trimEnd(':')
                if (h.isNullOrBlank() || h.equals(c.text.trim(), ignoreCase = true)) c.text.trim() else "$h: ${c.text.trim()}"
            } + "."
            out += Triple(r, shown, spoken)
        }
        return out
    }

    /**
     * The words the voice says for [text]: units and short forms in full, rupee amounts as rupees,
     * links and bullet marks left out, then the person's own pronunciations.
     */
    fun voice(text: String, say: Map<String, String> = emptyMap()): String {
        var t = text
        t = RUPEE_BEFORE.replace(t) { m -> m.groupValues[1] + " rupees" }
        t = URL.replace(t, "link")
        t = EMAIL.replace(t) { it.value.replace("@", " at ").replace(".", " dot ") }
        t = BULLET.replace(t, "")
        t = t.replace(" & ", " and ").replace("e.g.", "for example").replace("i.e.", "that is")
        t = SpokenUnits.expand(t)
        return pronounce(t, say).replace(Regex("\\s{2,}"), " ").trim()
    }

    /** The person's "Say it like this" list on any spoken text (answers read aloud too): whole words, any case. */
    fun pronounce(text: String, say: Map<String, String>): String {
        var t = text
        for ((from, to) in say) {
            if (from.isBlank()) continue
            t = Regex("(?i)(?<![\\p{L}\\d])" + Regex.escape(from.trim()) + "(?![\\p{L}\\d])").replace(t, Regex.escapeReplacement(to.trim()))
        }
        return t
    }

    /** Splits long text for the phone's voice (which refuses very long input), on sentence ends where it can. */
    fun chunks(text: String, max: Int = 1200): List<String> {
        if (text.length <= max) return listOf(text)
        val out = mutableListOf<String>()
        var rest = text
        while (rest.length > max) {
            val window = rest.substring(0, max)
            val cut = listOf(window.lastIndexOf(". "), window.lastIndexOf("? "), window.lastIndexOf("! "), window.lastIndexOf("; "))
                .maxOrNull()?.takeIf { it > max / 3 }?.plus(1) ?: window.lastIndexOf(' ').takeIf { it > max / 3 } ?: max
            out += rest.substring(0, cut).trim()
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotBlank()) out += rest
        return out
    }

    /**
     * The word on screen for the voice's position [spokenStart] in [part]. Exact when the spoken text
     * equals the shown text; otherwise the same word count into the passage, which stays within a word
     * or two when a unit or amount was said in full.
     */
    fun wordAt(part: Part, spokenStart: Int): IntRange? {
        val shownWords = WORD.findAll(part.shown).map { it.range }.toList()
        if (shownWords.isEmpty()) return null
        if (part.spoken == part.shown) return shownWords.firstOrNull { spokenStart <= it.last } ?: shownWords.last()
        val n = WORD.findAll(part.spoken.substring(0, spokenStart.coerceIn(0, part.spoken.length))).count()
        val total = WORD.findAll(part.spoken).count().coerceAtLeast(1)
        val k = (n.toLong() * shownWords.size / total).toInt().coerceIn(0, shownWords.size - 1)
        return shownWords[k]
    }

    /** Minutes to finish from part [from], at 160 words a minute times [rate] (the phone voice's usual pace). */
    fun minutesLeft(parts: List<Part>, from: Int, rate: Float): Int {
        val words = parts.drop(from.coerceAtLeast(0)).sumOf { it.words }
        return kotlin.math.ceil(words / (WPM * rate.coerceAtLeast(0.25f))).toInt()
    }

    /** "1 h 05 min", "12 min", "under a minute". */
    fun durationLabel(minutes: Int): String = when {
        minutes <= 0 -> "under a minute"
        minutes < 60 -> "$minutes min"
        else -> "${minutes / 60} h ${"%02d".format(minutes % 60)} min"
    }

    private const val WPM = 160.0
    private val WORD = Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}'’.,:/%-]*")
    private val RUPEE_BEFORE = Regex("(?:₹|\\bRs\\.?|\\bINR)\\s?([0-9][0-9,]*(?:\\.[0-9]+)?(?:\\s?(?:lakh|crore|k)\\b)?)")
    private val URL = Regex("(?i)\\b(?:https?://|www\\.)\\S+")
    private val EMAIL = Regex("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+")
    private val BULLET = Regex("(?m)^\\s*[•·▪◦●○\\-–*]\\s+")
}
