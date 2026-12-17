package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.index.ListMarkers
import app.smartconvo.engine.index.Synonyms
import app.smartconvo.engine.index.Text
import java.util.Collections
import java.util.LinkedHashMap

/**
 * Lab (slice 2): the document structure map at line level. A text file, a Word document or a PDF page
 * often keeps a heading and its content in one block ("4.2 What plants need⏎- Sunlight⏎- Water"), so the
 * block-level [Outline] and [Lists] never see them. Here every line is placed under the heading it belongs
 * to, so a question that matches a heading gets the content under it, not the heading itself.
 */
object Sections {
    /** One line of a block: [start, end) into the block's text. */
    data class Line(val block: Block, val start: Int, val end: Int) {
        val text: String get() = block.text.substring(start, end)
    }

    /**
     * A heading and the lines under it. [level] 1 is a chapter or part, 2 a section, 3+ a sub-section;
     * [LEAD_IN] is a sentence ending in ":" that introduces a list or steps ("To make a cashless claim:").
     */
    data class Section(val doc: DocumentRevision, val heading: Line, val number: String?, val title: String, val level: Int, val content: List<Line>)

    const val LEAD_IN = 9

    private val cache: MutableMap<String, List<Section>> = Collections.synchronizedMap(object : LinkedHashMap<String, List<Section>>(16, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, List<Section>>) = size > 32
    })

    fun of(doc: DocumentRevision): List<Section> = cache.getOrPut(doc.key) { build(doc) }

    private const val KINDS = "chapter|part|unit|lesson|section|article|clause|schedule|annexure|appendix"
    /** "Section 5: How to make a claim", "Chapter 4 - How Plants Make Food", "PART III Leave". */
    private val KIND_TITLE = Regex("(?i)^($KINDS)\\s+(\\d{1,3}[A-Z]?|[IVXLC]{1,6})\\b\\s*[:.\\-–]?\\s*(.*)$")
    /** "4.6 Functions of chlorophyll", "3.2 How to apply for leave". */
    private val DOTTED_TITLE = Regex("^(\\d{1,2}(?:\\.\\d{1,2}){1,3})\\.?\\s+(\\p{L}.{1,80})$")
    /** "12. PETS", "4 Introduction". */
    private val SINGLE_TITLE = Regex("^(\\d{1,2})[.)]?\\s+(\\p{L}.{1,80})$")

    private fun lines(b: Block): List<Line> {
        val out = mutableListOf<Line>()
        var s = 0
        val t = b.text
        while (s <= t.length) {
            val e = t.indexOf('\n', s).let { if (it < 0) t.length else it }
            var a = s; var z = e
            while (a < z && t[a].isWhitespace()) a++
            while (z > a && t[z - 1].isWhitespace()) z--
            if (z > a) out += Line(b, a, z)
            s = e + 1
        }
        return out
    }

    private fun words(s: String) = s.trim().split(Regex("\\s+")).size

    /** The heading level of a line, or null when it is body text. */
    private fun headingOf(line: Line, alone: Boolean): Triple<String?, String, Int>? {
        val t = line.text.trim()
        if (t.length > 90 || words(t) > 12) return null
        val endsSentence = t.endsWith(".") || t.endsWith(",") || t.endsWith(";")
        KIND_TITLE.find(t)?.let { m ->
            if (endsSentence && m.groupValues[3].isNotEmpty()) return null
            val kind = m.groupValues[1].lowercase()
            val level = if (kind in setOf("chapter", "part", "unit", "lesson")) 1 else 2
            return Triple(m.groupValues[2], m.groupValues[3].trim().trimEnd(':', '.'), level)
        }
        DOTTED_TITLE.find(t)?.let { m ->
            if (endsSentence) return null
            return Triple(m.groupValues[1], m.groupValues[2].trim().trimEnd(':'), 1 + m.groupValues[1].count { it == '.' })
        }
        // "1. Absorbs sunlight" is a step; only a heading block of its own or an all-caps title is a heading.
        SINGLE_TITLE.find(t)?.let { m ->
            if (endsSentence) return null
            val caps = Text.isSectionTitle(m.groupValues[2])
            return if (caps || (alone && line.block.kind == BlockKind.HEADING)) Triple(m.groupValues[1], m.groupValues[2].trim().trimEnd(':'), 2) else null
        }
        if (ListMarkers.of(t) != null) return null
        if (Text.isSectionTitle(t)) return Triple(null, t.trimEnd(':'), 2)
        if (alone && line.block.kind == BlockKind.HEADING && !endsSentence) return Triple(null, t.trimEnd(':'), line.block.level?.plus(1) ?: 2)
        // A lead-in sentence that opens a list or steps.
        if (t.endsWith(":") && words(t) <= 14) return Triple(null, t.trimEnd(':'), LEAD_IN)
        return null
    }

    private fun build(doc: DocumentRevision): List<Section> {
        val all = mutableListOf<Pair<Line, Triple<String?, String, Int>?>>()
        for (b in doc.blocks) {
            if (b.kind == BlockKind.FURNITURE || b.kind == BlockKind.CELL) continue
            val ls = lines(b)
            for (l in ls) all += l to headingOf(l, ls.size == 1)
        }
        val out = mutableListOf<Section>()
        for ((i, p) in all.withIndex()) {
            val (line, h) = p
            if (h == null) continue
            val (number, title, level) = h
            val content = mutableListOf<Line>()
            for (k in i + 1 until all.size) {
                val nh = all[k].second
                // The next heading at this level or above ends the section; a lead-in ends only at any heading.
                if (nh != null && (nh.third <= level || (level == LEAD_IN && nh.third != LEAD_IN) || (level == LEAD_IN && nh.third == LEAD_IN))) break
                content += all[k].first
                if (content.size >= 24) break
            }
            if (title.isNotBlank()) out += Section(doc, line, number, title, level, content)
        }
        return out
    }

    // ------------------------------------------------------------------ answering

    /** List and procedure questions: what a heading's content answers as a whole. */
    private val LIST_ASK = Regex(
        "(?i)^\\s*(?:what|which)\\s+(?:are|were)\\b" +
            "|^\\s*what\\s+(?:do|does|did|should|must)\\b.*\\b(?:need|needs|require|requires|include|includes|submit|bring|do)\\b" +
            "|^\\s*what\\s+(?:\\w+\\s+){0,3}(?:documents|steps|requirements|functions|types|kinds|features|benefits|conditions|exclusions|rules|items|stages|parts|uses|advantages|disadvantages|duties|responsibilities)\\b" +
            "|^\\s*what\\s+(?:is|are)\\s+(?:not\\s+)?(?:covered|excluded|included)\\b" +
            "|^\\s*(?:list|name)\\s+(?:all\\s+)?(?:the\\s+)?\\w+",
    )
    private val HOW_ASK = Regex("(?i)^\\s*how\\s+(?:do|does|did|can|should|to|is|are|will)\\b(?!\\s+(?:many|much|long|old|often|far))|\\b(?:steps?|procedure|process)\\b")
    private val NEG_Q = Regex("(?i)\\b(?:not|isn't|aren't|excluded|exclusions?|never)\\b")
    private val NEG_HEAD = Regex("(?i)\\b(?:exclusions?|excluded|not|exceptions?|never)\\b")
    private val COVER_WORDS = setOf("cover", "include", "pay", "allow", "payable")
    /** Words every heading of the document shares (its subject) and question filler that names no topic. */
    private val FILLER = setOf("happen", "work", "get", "need", "make", "list", "name", "type", "kind", "thing", "document")

    private val EXTRA_FILLER = setOf("under", "within", "regarding", "according", "following", "set", "up", "do", "i")
    /** Close words a heading may use for the question's word ("needed" = "required"). */
    private val SAME = listOf(setOf("need", "require", "required", "needed", "necessary"), setOf("document", "paper", "papers"), setOf("step", "procedure", "process", "how"))
    private val TWO_PARTS = Regex("(?i)\\b(?:and|vs\\.?|versus)\\b")
    private val COMPARE_ASK = Regex("(?i)^\\s*compare\\b|\\bdifference between\\b|\\b(?:advantages|pros|benefits) and (?:disadvantages|cons|drawbacks|limitations)\\b")

    private fun lemma(t: String): String = when {
        t.length > 5 && t.endsWith("ing") -> t.dropLast(3)
        t.length > 4 && t.endsWith("ed") -> t.dropLast(2)
        else -> t
    }

    private fun forms(t: String): Set<String> = (Synonyms.expand(t) + lemma(t) + (SAME.firstOrNull { t in it || lemma(t) in it } ?: emptySet())).toSet()

    private fun titleWords(s: String): Set<String> = Text.tokens(s).flatMap { listOf(it, lemma(it)) }.toSet()

    /** The titles of the sections a section sits in (a lead-in's section heading, a section's chapter). */
    private fun parents(all: List<Section>, s: Section): Set<String> {
        val i = all.indexOf(s)
        val out = mutableSetOf<String>()
        var level = s.level
        for (k in i - 1 downTo 0) {
            val p = all[k]
            if (p.level < level && p.content.any { it.block.ordinal == s.heading.block.ordinal && it.start == s.heading.start }) { out += titleWords(p.title); level = p.level }
        }
        return out
    }

    private data class Hit(val s: Section, val covered: Int, val bonus: Int)

    private fun best(q: String, docs: List<DocumentRevision>): Pair<Hit?, Boolean> {
        val asked = Text.contentTokens(q).distinct()
        if (asked.isEmpty()) return null to false
        val negated = NEG_Q.containsMatchIn(q)
        var best: Hit? = null
        var tie = false
        for (d in docs) {
            val nameTokens = Text.contentTokens(d.name.replace(Regex("[-_.]"), " ")).toSet()
            val all = of(d)
            for (s in all) {
                if (s.content.isEmpty()) continue
                val tt = titleWords(s.title)
                val headNeg = NEG_HEAD.containsMatchIn(s.title)
                if (negated != headNeg) continue
                fun has(t: String, words: Set<String>) = forms(t).any { it in words } || (negated && headNeg && t in COVER_WORDS)
                val specific = asked.filter { it !in nameTokens && it !in FILLER && it !in EXTRA_FILLER }
                val covered = specific.count { has(it, tt) }
                val context = tt + parents(all, s)
                val bonus = asked.filter { it in nameTokens || it in FILLER || it in EXTRA_FILLER }.count { has(it, context) } +
                    specific.count { !has(it, tt) && has(it, context) }
                if (specific.isEmpty()) { if (bonus == 0) continue }
                else if (covered == 0 || covered * 3 < specific.size * 2) continue
                val h = Hit(s, covered, bonus)
                val b = best
                val better = b == null || covered > b.covered || (covered == b.covered && bonus > b.bonus) ||
                    (covered == b.covered && bonus == b.bonus && s.level > b.s.level && s.content.size <= b.s.content.size)
                val same = b != null && covered == b.covered && bonus == b.bonus && s.level == b.s.level
                if (better) { best = h; tie = false } else if (same && b!!.s !== s) tie = true
            }
        }
        return best to tie
    }

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val compare = COMPARE_ASK.containsMatchIn(q)
        if (!LIST_ASK.containsMatchIn(q) && !HOW_ASK.containsMatchIn(q) && !compare) return null
        // Completeness: "advantages and disadvantages", "covered and excluded" ask for two sections; both are shown or neither.
        val parts = TWO_PARTS.split(q).map { it.trim() }.filter { Text.contentTokens(it).isNotEmpty() }
        if (parts.size == 2) {
            val tail = Text.contentTokens(parts[1]).drop(1).joinToString(" ")
            val a = best(parts[0] + " " + tail, docs).let { (h, tie) -> if (tie) null else h }
            val b = best(parts[1], docs).let { (h, tie) -> if (tie) null else h }
            if (a != null && b != null && a.s !== b.s) return render(listOf(a.s, b.s))
            if (compare) return null
        }
        if (compare) return null
        val (hit, tie) = best(q, docs)
        if (hit == null || tie) return null
        return render(listOf(hit.s))
    }

    /** DC-015: the prose reader chose a heading line; answer with what is under it. */
    fun underHeading(q: String, doc: DocumentRevision, blockOrdinal: Int, start: Int, end: Int): AnswerRecord? {
        val s = of(doc).firstOrNull { it.heading.block.ordinal == blockOrdinal && it.heading.start <= start && end <= it.heading.end + 1 } ?: return null
        if (s.content.isEmpty()) return null
        // A heading that says more than the question ("Open in about 28 weeks") is itself the answer.
        val qt = Text.contentTokens(q).flatMap { Synonyms.expand(it) }.toSet()
        if (Text.contentTokens(s.title).any { it !in qt && it !in KIND_WORDS }) return null
        return render(listOf(s))
    }

    private fun render(secs: List<Section>): AnswerRecord {
        val texts = mutableListOf<String>()
        val cites = mutableListOf<Citation>()
        for (s in secs) {
            val shown = s.content.take(MAX_LINES)
            val body = shown.joinToString("\n") { l ->
                val m = ListMarkers.of(l.text)
                val clean = ListMarkers.clean(l.text).trim()
                if (m != null && m.kind == ListMarkers.Kind.BULLET) "• $clean" else clean
            }
            val more = if (s.content.size > shown.size) "\n+ ${s.content.size - shown.size} more" else ""
            texts += "${s.title}:\n$body$more"
            cites += shown.map { l -> Citation(s.doc.docId, s.doc.revision, s.doc.name, l.block.ordinal, l.block.locator, l.start, l.end, l.block.text) }
        }
        return StructureQuestions.answered(texts.joinToString("\n\n"), cites)
    }

    private const val MAX_LINES = 12
    private val KIND_WORDS = KINDS.split('|').toSet()
}
