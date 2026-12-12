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

    private val LIST_Q = Regex("(?i)^\\s*(?:what|which) (?:are|were)\\b|^\\s*(?:list|name|show)\\b|^\\s*tell me (?:all|the)\\b|^\\s*how many\\b|\\bthe (?:\\d+(?:st|nd|rd|th)|first|second|third|fourth|fifth|last) (?:\\w+ )?(?:one|item|point|duty|thing|step|rule|benefit)\\b|\\b(?:is|are)\\b.+\\b(?:one of|among|included|part of)\\b|^\\s*does (?:it|this|the \\w+) include\\b")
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
        val f = find(docs, nouns.takeLast(1)) ?: find(docs, nouns) ?: (if (INCLUDES.containsMatchIn(q)) anyListWith(docs, nouns) else null) ?: return null
        val texts = f.items.map { StructureQuestions.short(ListMarkers.clean(it.text).trim(), 120).trimEnd('.') }
        val label = ListMarkers.strip(f.label.text.trim()).first.trimEnd(':').trim()
        if (INCLUDES.containsMatchIn(q) && !HOW_MANY.containsMatchIn(q)) {
            val asked = nouns.filter { n -> Text.tokens(label).none { it == n } }
            val hit = f.items.firstOrNull { b -> val tt = Text.tokens(b.text); asked.isNotEmpty() && asked.all { it in tt } }
            return if (hit != null) answered("Yes: ${StructureQuestions.short(ListMarkers.clean(hit.text).trim(), 140)}", listOf(cite(f.doc, hit)), speech = "Yes. ${ListMarkers.clean(hit.text).trim()}")
            else answered("No, it isn't listed under $label.", listOf(cite(f.doc, f.label)))
        }
        if (HOW_MANY.containsMatchIn(q)) return answered("${texts.size}.", listOf(cite(f.doc, f.label)), speech = "${texts.size} items are listed under $label.")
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
