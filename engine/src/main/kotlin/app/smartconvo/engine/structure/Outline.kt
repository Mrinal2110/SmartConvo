package app.smartconvo.engine.structure

import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.index.ListMarkers
import app.smartconvo.engine.index.Text
import java.util.Collections
import java.util.LinkedHashMap

/**
 * One numbered or titled part of a document: "Section 4, Payment of gratuity", "Article 7", "12. PETS",
 * a slide or a heading. [body] holds the block ordinals from the line after the title to the end of the part.
 */
data class Part(
    val number: String?,
    val title: String,
    val level: Int,
    val titleBlock: Int,
    val body: IntRange,
    val pages: IntRange?,
) {
    /** "Section 4", or the title alone when the part has no number. */
    fun label(kind: String = "Section"): String = if (number != null) "$kind $number" else title
}

/** The outline tree of a document, flattened in reading order (parents before their children). */
class Outline(val doc: DocumentRevision, val parts: List<Part>, val numberWord: String) {

    fun byNumber(n: String): Part? = parts.firstOrNull { it.number.equals(n, ignoreCase = true) }

    /** Blocks of a part's body, furniture left out. */
    fun bodyBlocks(p: Part): List<Block> = p.body.mapNotNull { doc.blocks.getOrNull(it) }.filter { it.kind != BlockKind.FURNITURE }

    /**
     * Inside a part, the clause addressed as (2)(a): the block that starts with "(2)", then the first
     * block after it that starts with "(a)" before the next "(3)".
     */
    fun clause(p: Part, path: List<String>): List<Block>? {
        var blocks = bodyBlocks(p)
        for (key in path) {
            val start = blocks.indexOfFirst { b -> b.text.trimStart().startsWith("($key)", ignoreCase = true) || (BARE_ACT.find(b.text)?.let { m -> b.text.substring(m.range.last + 1).startsWith("($key)") } == true) }
            if (start < 0) return null
            val kind = kindOf(key)
            val end = (start + 1 until blocks.size).firstOrNull { i -> ListMarkers.of(blocks[i].text)?.let { m -> sameKind(m.token, kind) } == true } ?: blocks.size
            blocks = blocks.subList(start, end)
        }
        return blocks
    }

    /**
     * The same as [clause], line by line: a printed act often joins "(1) All citizens shall have the right— / (a) to freedom of
     * speech" into one block, so the clause is found among the lines of the blocks. Returns each line with its block.
     */
    fun clauseLines(p: Part, path: List<String>): List<Pair<Block, String>>? {
        var lines = bodyBlocks(p).flatMap { b -> b.text.split(Regex("\n| / ")).map { b to it.replace(BARE_ACT, "").trim() } }.filter { it.second.isNotEmpty() }
        for (key in path) {
            val start = lines.indexOfFirst { (_, l) -> l.startsWith("($key)", ignoreCase = true) }
            if (start < 0) return null
            val kind = kindOf(key)
            val end = (start + 1 until lines.size).firstOrNull { i -> ListMarkers.of(lines[i].second)?.let { m -> sameKind(m.token, kind) } == true } ?: lines.size
            lines = lines.subList(start, end)
        }
        return lines
    }

    private fun kindOf(key: String) = when {
        key.first().isDigit() -> 0
        key.all { it in "ivxIVX" } && key.length > 1 -> 2
        else -> 1
    }

    private fun sameKind(token: String, kind: Int): Boolean {
        val k = token.trim('(', ')', '.')
        return k.isNotEmpty() && kindOf(k) == kind
    }

    companion object {
        private val cache: MutableMap<String, Outline> = Collections.synchronizedMap(object : LinkedHashMap<String, Outline>(16, 0.75f, true) {
            override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Outline>) = size > 32
        })

        private const val KINDS = "section|sec\\.?|article|clause|chapter|part|schedule|annexure|appendix|addendum|exhibit|rule|regulation"
        /** "Section: 4", "SECTION 2A Definitions", "Article VII – Pets", glued after other text as well. */
        private val NUMBERED_KIND = Regex("(?i)(?:^|\\s|\\d)($KINDS)\\s*[:.\\-]?\\s*(\\d{1,3}[A-Z]?|[IVXLC]{1,6})\\b\\.?\\s*[:.\\-–]?\\s*(.*)$")
        /** "12. PETS", "4.2 Late fees" on a heading line. */
        /** "14. Equality before law.—The State …", "21A. Right to education.— …", "2. Definitions.-In this Act …". */
        val BARE_ACT = Regex("^\\s*(\\d{1,3}[A-Z]{0,2})\\.\\s+(\\p{Lu}[^—–]{2,160}?)\\.?\\s*(?:[—–]|\\.-)\\s*")
        private val NUMBERED_TITLE = Regex("^\\s*(\\d{1,2}(?:\\.\\d{1,2}){0,2})[.)]?\\s+(\\p{Lu}[^.:;]{2,70})[.:]?\\s*$")

        fun of(doc: DocumentRevision): Outline = cache.getOrPut(doc.key) { build(doc) }

        private fun build(doc: DocumentRevision): Outline {
            val blocks = doc.blocks
            data class Start(val i: Int, val number: String?, val title: String, val level: Int, val titleEnd: Int)
            val starts = mutableListOf<Start>()
            val kindWords = HashMap<String, Int>()
            // Bare-act style, the way Indian acts and the Constitution are printed: "14. Equality before law.—The State shall …",
            // number, title and the text on one line, joined by a dash. Counted only when the document has at least three.
            val bare = blocks.indices.filter { k -> blocks[k].kind != BlockKind.CELL && BARE_ACT.containsMatchIn(blocks[k].text) }
            val bareOk = bare.size >= 3
            var i = 0
            while (i < blocks.size) {
                val b = blocks[i]
                if (bareOk && i in bare) {
                    val bm = BARE_ACT.find(b.text)!!
                    // The title block holds the part's first words too, so the body starts at the title block itself.
                    starts += Start(i, bm.groupValues[1].uppercase(), bm.groupValues[2].trim(), 1, i - 1)
                    i++; continue
                }
                if (b.kind == BlockKind.FURNITURE || b.kind == BlockKind.CELL) { i++; continue }
                val text = b.text.trim()
                val m = NUMBERED_KIND.find(text)?.takeIf { m -> m.range.first <= 2 || text.length < 90 && m.groupValues[3].length < 70 }
                if (m != null && text.length <= 120 && !text.endsWith(",")) {
                    val kind = m.groupValues[1].lowercase().trimEnd('.')
                    kindWords.merge(kind, 1, Int::plus)
                    var title = m.groupValues[3].trim().trimEnd('.', ':')
                    var end = i
                    // The title often sits on the next line: "Section: 4" / "Payment of gratuity."
                    if (title.isEmpty()) blocks.getOrNull(i + 1)?.takeIf { n -> n.kind != BlockKind.CELL && n.text.length <= 90 && !n.text.trimStart().startsWith("(") }?.let { n ->
                        title = n.text.trim().trimEnd('.', ':'); end = i + 1
                    }
                    starts += Start(i, m.groupValues[2].uppercase().let { if (it.all { c -> c.isDigit() || c.isUpperCase() }) it else it }, title, 1, end)
                    i = end + 1; continue
                }
                if (b.kind == BlockKind.HEADING) {
                    val nt = NUMBERED_TITLE.find(text)
                    if (nt != null) starts += Start(i, nt.groupValues[1], nt.groupValues[2].trim(), 1 + nt.groupValues[1].count { it == '.' }, i)
                    else if (text.any(Char::isLetter)) starts += Start(i, null, text.trimStart('#', ' ').trimEnd(':'), 1, i)
                }
                i++
            }
            // When a document numbers its parts, plain headings in between are titles of those parts, not new parts.
            val numbered = starts.count { it.number != null }
            val kept = if (numbered >= 3) starts.filter { it.number != null } else starts
            val bareParts = HashSet<Int>()
            val parts = kept.mapIndexed { k, s ->
                val next = kept.getOrNull(k + 1)?.i ?: blocks.size
                val body = (s.titleEnd + 1) until next
                if (s.titleEnd < s.i) bareParts += s.i
                val pages = blocks.subList(s.i, next).mapNotNull { it.locator.page }.let { if (it.isEmpty()) null else it.min()..it.max() }
                Part(s.number, s.title, s.level, s.i, body, pages)
            }
            // A bare act names no kind word on its numbered lines: "Article" when the text speaks of articles more than sections.
            val word = kindWords.maxByOrNull { it.value }?.key?.let { w -> if (w == "sec") "Section" else w.replaceFirstChar { it.uppercase() } } ?: if (bareOk) blocks.joinToString(" ") { it.text }.lowercase().let { t -> if (Regex("\\barticles?\\b").findAll(t).count() > Regex("\\bsections?\\b").findAll(t).count()) "Article" else "Section" } else "Section"
            return Outline(doc, parts, word)
        }

        /** Tokens of a part's title, for matching "which section covers penalties". */
        fun titleTokens(p: Part): Set<String> = Text.contentTokens(p.title).toSet()
    }
}
