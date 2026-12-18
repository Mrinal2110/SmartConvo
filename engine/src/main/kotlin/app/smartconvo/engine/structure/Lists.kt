package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.index.ListMarkers
import app.smartconvo.engine.index.Synonyms
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.structure.StructureQuestions.Companion.answered
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite

/**
 * A list under a label: "• Job Duties and Responsibilities:" followed by bullet items, possibly running
 * onto the next page. Answers "what are my duties", "how many duties", "the 3rd duty", "is X one of them".
 */
object Lists {
    data class Found(val doc: DocumentRevision, val label: Block, val items: List<Block>)

    private val LIST_Q = Regex("(?i)^\\s*(?:what|which) (?:are|were)\\b|^\\s*which (?:\\w+ ){1,3}(?:are|can|may)\\b|^\\s*(?:list|name|show)\\b|^\\s*tell me (?:all|the)\\b|^\\s*how many\\b|\\bthe (?:\\d+(?:st|nd|rd|th)|first|second|third|fourth|fifth|last) (?:\\w+ )?(?:one|item|point|duty|thing|step|rule|benefit)\\b|\\b(?:is|are)\\b.+\\b(?:one of|among|included|part of)\\b|^\\s*does (?:it|this|the \\w+) include\\b")
    private val HOW_MANY = Regex("(?i)^\\s*how many\\b")
    private val ORDINAL = Regex("(?i)\\bthe (\\d+)(?:st|nd|rd|th)\\b|\\bthe (first|second|third|fourth|fifth|last)\\b")
    private val INCLUDES = Regex("(?i)\\b(?:does it include|is there|are there|includes?|one of|among|part of)\\b")
    private val ORDINAL_WORDS = mapOf("first" to 1, "second" to 2, "third" to 3, "fourth" to 4, "fifth" to 5)
    private val LIST_NOUN_STOP = setOf("list", "item", "point", "thing", "one", "all", "kind", "type", "which", "include", "included", "part", "among")

    fun find(docs: List<DocumentRevision>, nouns: List<String>): Found? {
        for (d in docs) {
            val blocks = d.blocks.filter { it.kind != BlockKind.FURNITURE }
            for ((i, b) in blocks.withIndex()) {
                val label = ListMarkers.strip(b.text.trim()).first
                val isLabel = (label.endsWith(":") && label.length <= 80) || (b.kind == BlockKind.HEADING && label.length <= 60)
                if (!isLabel) continue
                val lt = Text.tokens(label)
                if (nouns.none { n -> listWords(n).any { it in lt } }) continue
                val labelMarker = ListMarkers.of(b.text)
                val items = mutableListOf<Block>()
                for (n in blocks.drop(i + 1)) {
                    val m = ListMarkers.of(n.text)
                    // The next item at the label's own level ("• Number of hours: …") ends the list.
                    if (m == null || (labelMarker != null && m.token == labelMarker.token) || n.kind == BlockKind.HEADING) break
                    items += n
                }
                if (items.size >= 2) return Found(d, b, items)
            }
        }
        return null
    }

    /** Only close list words count as the same list ("duties" = "responsibilities"); a tenant is not a resident service. */
    private val LIST_SYNONYMS = listOf(setOf("duty", "responsibility", "task"), setOf("amenity", "facility", "feature"), setOf("activity", "activitie"), setOf("benefit", "perk"), setOf("requirement", "eligibility", "criteria"), setOf("item", "product"))
    private fun listWords(n: String): Set<String> = (LIST_SYNONYMS.firstOrNull { n in it } ?: emptySet()) + n

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        if (!LIST_Q.containsMatchIn(q)) return null
        val nouns = Text.contentTokens(q).filter { it !in LIST_NOUN_STOP && it.length > 2 }
        if (nouns.isEmpty()) return null
        // Try the nouns alone first ("duties"), then each word in turn: "does it include penetration testing?"
        val f = find(docs, nouns.takeLast(1)) ?: find(docs, nouns) ?: (if (INCLUDES.containsMatchIn(q)) anyListWith(docs, nouns) else null)
            ?: return if (!INCLUDES.containsMatchIn(q) && !HOW_MANY.containsMatchIn(q)) inline(q, docs, nouns) else null
        val texts = f.items.map { StructureQuestions.short(ListMarkers.clean(it.text).trim(), 120).trimEnd('.') }
        val label = ListMarkers.strip(f.label.text.trim()).first.trimEnd(':').trim()
        if (INCLUDES.containsMatchIn(q) && !HOW_MANY.containsMatchIn(q)) {
            val asked = nouns.filter { n -> Text.tokens(label).none { it == n } }
            val hit = f.items.firstOrNull { b -> val tt = Text.tokens(b.text); asked.isNotEmpty() && asked.all { it in tt } }
            return if (hit != null) answered("Yes: ${StructureQuestions.short(ListMarkers.clean(hit.text).trim(), 140)}", listOf(cite(f.doc, hit)), speech = "Yes. ${ListMarkers.clean(hit.text).trim()}")
            else answered("No, it isn't listed under $label.", listOf(cite(f.doc, f.label)))
        }
        if (HOW_MANY.containsMatchIn(q)) {
            // A number the document states ("1,001 practice problems") beats counting a short list under a heading.
            // The thing counted is what follows "how many" ("how many practice problems are in the book").
            val noun = Regex("(?i)how many ((?:[\\p{L}-]+ ){0,2}?[\\p{L}-]+)(?= (?:are|is|were|was|do|does|did|in|on|for|can|will|have|has)\\b|\\??$)").find(q)
                ?.groupValues?.get(1)?.split(' ')?.last()?.lowercase() ?: nouns.last()
            val stated = Regex("(?i)\\b(\\d{1,3}(?:,\\d{3})+|\\d+)\\s+(?:[\\p{L}-]+\\s+){0,2}" + Regex.escape(noun.trimEnd('s')) + "s?\\b")
            for (b in f.doc.blocks) {
                val m = stated.find(b.text) ?: continue
                if (m.groupValues[1].replace(",", "").toIntOrNull() != texts.size)
                    return answered("${m.value.trim()}.", listOf(cite(f.doc, b)), speech = "${m.value.trim()}.")
            }
            return answered("${texts.size}, listed under $label.", listOf(cite(f.doc, f.label)), speech = "${texts.size} items are listed under $label.")
        }
        ORDINAL.find(q)?.let { m ->
            val n = m.groupValues[1].toIntOrNull() ?: ORDINAL_WORDS[m.groupValues[2].lowercase()] ?: texts.size
            val item = f.items.getOrNull(n - 1) ?: return answered("There are only ${texts.size} items.", listOf(cite(f.doc, f.label)))
            return answered("${texts[n - 1]}.", listOf(cite(f.doc, item)))
        }
        val shown = texts.take(StructureQuestions.MAX_LIST)
        val more = texts.size - shown.size
        val text = "${texts.size} listed:\n" + shown.joinToString("\n") { "• $it" } + if (more > 0) "\n+ $more more" else ""
        return answered(text, f.items.take(shown.size).map { cite(f.doc, it) }, speech = "${texts.size} are listed, including ${shown.take(3).joinToString(", ")}.")
    }

    /**
     * A list written inside a sentence: "the recreational facilities and amenities located in the Community,
     * including, without limitation, the community center, clubhouse, ... and fitness centers". Only for a
     * plural question ("what are the amenities") and only when the asked word comes right before the list.
     */
    private fun inline(q: String, docs: List<DocumentRevision>, nouns: List<String>): AnswerRecord? {
        val plural = Regex("(?i)\\b[a-z]{3,}(?:ies|s)\\b").findAll(q).map { it.value.lowercase() }.toList()
        val asked = nouns.filter { n -> plural.any { Text.contentTokens(it).contains(n) } }.ifEmpty { return null }
        val words = asked.flatMap { listWords(it) }.toSet()
        var best: Triple<DocumentRevision, Block, List<String>>? = null
        for (d in docs) for (b in d.blocks) {
            if (b.kind == BlockKind.FURNITURE || b.kind == BlockKind.CELL) continue
            // A cheap look for the joining word first: the list pattern tried at every letter of a long book took ~40 s.
            if (!INLINE_WORD.containsMatchIn(b.text)) continue
            for (m in INLINE_LIST.findAll(b.text.replace(Regex("\\s+"), " "))) {
                val lead = Text.contentTokens(m.groupValues[1])
                if (lead.none { it in words }) continue
                val items = m.groupValues[2].replace(Regex("(?i)^the\\s+"), "").split(Regex("\\s*,\\s*(?:and\\s+|or\\s+)?|\\s+(?:and|or|and/or)\\s+"))
                    .map { it.trim().removePrefix("the ").trim() }.filter { it.isNotEmpty() && !Regex("(?i)^(?:if any|etc|and so on)$").matches(it) }
                if (items.size < 3 || items.any { it.split(' ').size > 5 || it.any(Char::isDigit) }) continue
                if (best == null || items.size > best.third.size) best = Triple(d, b, items)
            }
        }
        val (d, b, items) = best ?: return null
        val label = asked.last().let { a -> plural.firstOrNull { Text.contentTokens(it).contains(a) } ?: a }
        val hedge = if (Regex("(?i)\\bif any\\b").containsMatchIn(b.text)) " The document adds \"if any\", so not every one may exist here." else ""
        val shown = items.take(INLINE_MAX)
        val more = if (items.size > shown.size) "\n+ ${items.size - shown.size} more" else ""
        return answered("The $label listed are:\n" + shown.joinToString("\n") { "• ${it.replaceFirstChar(Char::uppercase)}" } + more + (if (hedge.isNotEmpty()) "\n" + hedge.trim() else ""),
            listOf(cite(d, b)), speech = "The $label listed are ${shown.dropLast(1).joinToString(", ")} and ${shown.last()}.$hedge")
    }

    private const val INLINE_MAX = 12

    private val INLINE_WORD = Regex("(?i)\\b(?:including|such\\s+as|namely)\\b")

    // "<lead words>, including[, without limitation,] A, B, C and D" up to a bracket, semicolon or full stop.
    private val INLINE_LIST = Regex("(?i)([^,;.()]{3,120}?),?\\s+(?:including|such as|namely)(?:,? (?:but not limited to|without limitation),?)?:?\\s+([^;.()]{10,400})")

    /** "Does it include penetration testing?": the list whose items have the asked words. */
    private fun anyListWith(docs: List<DocumentRevision>, nouns: List<String>): Found? {
        for (d in docs) {
            val blocks = d.blocks.filter { it.kind != BlockKind.FURNITURE }
            val hit = blocks.indexOfFirst { b -> ListMarkers.of(b.text) != null && Text.tokens(b.text).let { tt -> nouns.count { it in tt } >= minOf(2, nouns.size) } }
            if (hit < 0) continue
            val labelIdx = (hit downTo 0).firstOrNull { k -> ListMarkers.strip(blocks[k].text.trim()).first.endsWith(":") } ?: continue
            val items = blocks.subList(labelIdx + 1, blocks.size).takeWhile { ListMarkers.of(it.text) != null && ListMarkers.of(it.text)?.token != ListMarkers.of(blocks[labelIdx].text)?.token }
            if (items.isNotEmpty()) return Found(d, blocks[labelIdx], items)
        }
        return null
    }
}
