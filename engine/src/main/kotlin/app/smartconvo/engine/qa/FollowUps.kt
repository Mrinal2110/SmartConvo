package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.ListMarkers
import app.smartconvo.engine.index.Text

/**
 * Follow-ups on the last answer, with no model: "tell me more", "explain it simply", "give an example",
 * "what does that mean". Everything comes from the same document, around the passage the last answer cited.
 *
 * - More: the rest of that passage, then the next passages in the same section (each "more" goes further).
 * - Simpler: the cited sentences split into short points at because / except / unless / which / ";"
 *   (the DisSim idea of splitting complex sentences, own rules), with formal words made plain. Every number,
 *   "not" and exception is kept.
 * - Example: a sentence near the passage that gives one ("for example", "e.g.", "such as"), or a plain
 *   "the document doesn't give an example".
 */
class FollowUps {
    enum class Mode { MORE, SIMPLER, EXAMPLE, SHORTER }

    fun mode(q: String): Mode? {
        val s = q.lowercase().replace('’', '\'').trim().trimEnd('?', '.', '!', ' ')
        return when {
            SHORTER.matches(s) -> Mode.SHORTER
            EXAMPLE.matches(s) -> Mode.EXAMPLE
            SIMPLER.matches(s) -> Mode.SIMPLER
            MORE.matches(s) -> Mode.MORE
            else -> null
        }
    }

    fun answer(q: String, last: AnswerRecord?, docs: Map<String, DocumentRevision>): AnswerRecord? {
        val mode = mode(q) ?: return null
        if (last == null) return null
        if (mode != Mode.EXAMPLE && last.calculation.isNotEmpty() && last.citations.size != 1) {
            val text = "Here is how I worked it out:\n" + last.calculation.joinToString("\n") { "• $it" }
            return AnswerRecord(Outcome.CALCULATED, text, text, calculation = last.calculation, citations = last.citations)
        }
        if (mode == Mode.SHORTER) return shorter(last)
        val c = last.citations.firstOrNull() ?: return AnswerRecord(Outcome.CLARIFICATION, ASK_WHICH, ASK_WHICH)
        val doc = docs[c.docId] ?: return null
        val block = doc.blocks.getOrNull(c.blockOrdinal) ?: return null
        // Several parts of one section were used: "more" gives that whole section (auto-merging idea from LlamaIndex).
        if (mode == Mode.MORE && last.citations.size >= 2) wholeSection(doc, last)?.let { return it }
        return when (mode) {
            Mode.MORE -> more(doc, block, c, last)
            Mode.SIMPLER -> simpler(doc, block, c)
            Mode.EXAMPLE -> example(doc, block)
            Mode.SHORTER -> shorter(last)
        }
    }

    // ------------------------------------------------------------------ shorter

    /**
     * "Make it shorter": the first sentence of the last answer, cut at a clause break once it has said
     * enough. Numbers, "not" and exceptions are never cut away; if cutting would lose one, the sentence stays whole.
     */
    private fun shorter(last: AnswerRecord): AnswerRecord {
        val text = last.display.lines().firstOrNull { it.isNotBlank() && !it.trim().startsWith("•") }?.trim() ?: last.display.trim()
        val first = Regex("(?<=[.!?])\\s+(?=[A-Z])").split(text).first().trim()
        val words = first.split(Regex("\\s+"))
        var out = first
        if (words.size > 20) {
            val cut = Regex(",|;| which | who | because ").findAll(first).map { it.range.first }.firstOrNull { i -> first.substring(0, i).split(' ').size >= 8 }
            if (cut != null) {
                val head = first.substring(0, cut).trim()
                val tail = first.substring(cut)
                val keepsAll = !Regex("\\d").containsMatchIn(tail) && !Regex("(?i)\\b(not|no|never|except|unless|only)\\b").containsMatchIn(tail)
                if (keepsAll) out = head.trimEnd(',', ';') + "."
            }
        }
        if (out == last.display.trim()) out = "That is already the short version: $out"
        return last.copy(display = out, speech = out)
    }

    // ------------------------------------------------------------------ more

    private fun more(doc: DocumentRevision, block: Block, c: Citation, last: AnswerRecord): AnswerRecord {
        // First the rest of the cited passage, if the answer showed only part of it.
        // (sentence by sentence, so a shortened reply "… keeps moving …" still counts the tail as unseen).
        // A window of up to three sentences next to the cited ones, after them first (sentence-window idea from
        // LlamaIndex, own code); each "more" moves the window on, since the cited range moves with it.
        val shown = Text.normalize(last.display)
        val ranges = Text.sentences(block.text)
        val cited = ranges.indices.filter { i -> ranges[i].last >= c.start && ranges[i].first < c.end }
        fun fresh(i: Int) = block.text.substring(ranges[i].first, ranges[i].last + 1).trim().let { it.length > 20 && Text.normalize(it) !in shown }
        val after = if (cited.isEmpty()) emptyList() else ((cited.last() + 1) until ranges.size).filter { fresh(it) }.take(WINDOW)
        val before = if (cited.isEmpty()) ranges.indices.filter { fresh(it) }.take(WINDOW) else (0 until cited.first()).filter { fresh(it) }.takeLast(WINDOW)
        // A shortened reply ("… keeps moving …") cites the whole passage: then the first sentences not shown.
        val pick = after.ifEmpty { before }.ifEmpty { ranges.indices.filter { fresh(it) }.take(WINDOW) }
        if (pick.isNotEmpty()) {
            val from = ranges[pick.first()].first; val to = ranges[pick.last()].last + 1
            val text = tidy(pick.joinToString(" ") { block.text.substring(ranges[it].first, ranges[it].last + 1).trim() })
            return said(text, listOf(c.copy(start = from, end = to)))
        }
        // Then the next passages under the same heading.
        val next = sameSection(doc, block).filter { it.ordinal > block.ordinal }.take(MORE_BLOCKS)
        if (next.isEmpty()) {
            val t = "That's all the document says about it."
            return AnswerRecord(Outcome.ANSWERED, t, t, citations = listOf(c))
        }
        val parts = next.map { b -> if (ListMarkers.of(b.text) != null) "• " + tidy(ListMarkers.clean(b.text)) else tidy(b.text) }
        return said(parts.joinToString("\n"), next.map { cite(doc, it) })
    }

    private fun wholeSection(doc: DocumentRevision, last: AnswerRecord): AnswerRecord? {
        val cs = last.citations
        if (cs.any { it.docId != doc.docId }) return null
        val heading = cs.map { it.locator.heading }.distinct().singleOrNull() ?: return null
        val shown = Text.normalize(last.display)
        val blocks = doc.blocks.filter { it.locator.heading == heading && it.kind != BlockKind.HEADING && it.kind != BlockKind.FURNITURE && it.kind != BlockKind.CELL }
        val rest = blocks.filter { Text.normalize(it.text.trim()) !in shown }.take(MERGE_BLOCKS)
        if (rest.isEmpty()) return null
        val parts = rest.map { b -> if (ListMarkers.of(b.text) != null) "• " + tidy(ListMarkers.clean(b.text)) else tidy(b.text) }
        return said(parts.joinToString("\n"), rest.map { cite(doc, it) })
    }

    /** Blocks after [b] up to the next heading, skipping page furniture and table cells. */
    private fun sameSection(doc: DocumentRevision, b: Block): List<Block> {
        val out = mutableListOf<Block>()
        for (x in doc.blocks.drop(b.ordinal + 1)) {
            if (x.kind == BlockKind.HEADING) break
            if (x.kind == BlockKind.FURNITURE || x.kind == BlockKind.CELL) continue
            out += x
            if (out.size >= MORE_BLOCKS) break
        }
        return out
    }

    // ------------------------------------------------------------------ simpler

    private fun simpler(doc: DocumentRevision, block: Block, c: Citation): AnswerRecord {
        // The sentences the answer came from (the whole passage if it is short).
        val ranges = Text.sentences(block.text).filter { r -> r.last >= c.start && r.first <= c.end }.ifEmpty { Text.sentences(block.text).take(2) }
        val source = ranges.joinToString(" ") { block.text.substring(it.first, it.last + 1) }.ifBlank { block.text }
        val points = split(plain(tidy(source)))
        val text = if (points.size == 1) points[0] else "In short:\n" + points.joinToString("\n") { "• $it" }
        val from = ranges.firstOrNull()?.first ?: 0
        val to = ranges.lastOrNull()?.let { it.last + 1 } ?: block.text.length
        return said(text, listOf(cite(doc, block).copy(start = from, end = to)))
    }

    /**
     * Splits one long sentence into short points at the joints where its parts can stand alone, keeping
     * the joint word with the part it opens ("Except for accidental injuries."). Short sentences stay whole.
     */
    fun split(sentence: String): List<String> {
        val out = mutableListOf<String>()
        for (s0 in Text.sentences(sentence).map { sentence.substring(it.first, it.last + 1).trim() }.ifEmpty { listOf(sentence) }) {
            var parts = s0.split(Regex("\\s*;\\s*")).filter { it.isNotBlank() }
            if (s0.split(' ').size > SHORT_WORDS) {
                parts = parts.flatMap { p -> JOINTS.split(p).let { pieces ->
                    val joints = JOINTS.findAll(p).map { it.groupValues[1] }.toList()
                    listOf(pieces[0]) + pieces.drop(1).mapIndexed { i, rest -> joints[i].trim().replaceFirstChar { it.uppercase() } + " " + rest }
                } }
            }
            out += parts.map { it.trim().trimEnd(',', ';', '.').let { p -> p.replaceFirstChar { ch -> ch.uppercase() } + "." } }.filter { it.length > 3 }
        }
        return out
    }

    /** Formal words made plain ("shall" → "must", "prior to" → "before"); numbers and names untouched. */
    fun plain(s: String): String {
        var t = s
        for ((re, to) in PLAIN) t = re.replace(t) { m -> if (m.value.first().isUpperCase()) to.replaceFirstChar { it.uppercase() } else to }
        return t.replace(Regex("\\s+"), " ").trim()
    }

    // ------------------------------------------------------------------ example

    private fun example(doc: DocumentRevision, block: Block): AnswerRecord {
        val near = listOf(block) + sameSection(doc, block) + doc.blocks.take(block.ordinal).reversed().takeWhile { it.kind != BlockKind.HEADING }
        for (b in near) {
            if (b.kind == BlockKind.FURNITURE) continue
            for (r in Text.sentences(b.text)) {
                val s = b.text.substring(r.first, r.last + 1)
                if (EXAMPLE_IN_TEXT.containsMatchIn(s)) return said(tidy(s), listOf(cite(doc, b).copy(start = r.first, end = r.last + 1)))
            }
        }
        val t = "There's no example of this in the document."
        return AnswerRecord(Outcome.ANSWERED, t, t)
    }

    // ------------------------------------------------------------------ shared

    private fun tidy(s: String) = s.replace(Regex("\\s+"), " ").trim()
    private fun cite(d: DocumentRevision, b: Block) = Citation(d.docId, d.revision, d.name, b.ordinal, b.locator, 0, b.text.length, b.text)
    private fun said(text: String, cites: List<Citation>) = AnswerRecord(Outcome.ANSWERED, text, text.replace("\n• ", ". ").replace("•", ""), citations = cites)

    companion object {
        private const val WINDOW = 3
        private const val MERGE_BLOCKS = 8
        private const val MORE_BLOCKS = 3
        private const val SHORT_WORDS = 18
        private const val ASK_WHICH = "Which part should I explain? Ask about a word or a section of the document."
        private const val THAT = "(?:that|this|it|the (?:answer|last (?:one|answer)|above))"
        private val MORE = Regex("^(?:(?:ok(?:ay)?|and|so|hmm)[, ]+)?(?:(?:can|could|would) you |please )?(?:tell me more|more(?: details?| info(?:rmation)?| on (?:that|this|it))?|elaborate(?: on $THAT)?(?: more)?|expand(?: on $THAT)?|go on|continue|keep going|what else(?: does it say)?|anything else|and then|details?|explain (?:$THAT )?(?:in (?:more )?detail|more|further|fully)|tell me (?:all|everything) about $THAT)(?: please)?$")
        private val SIMPLER = Regex("^(?:(?:ok(?:ay)?|sorry|hmm|so)[, ]+)?(?:(?:can|could|would) you |please )?(?:explain(?: me| it| that| this)?(?: to me)? (?:better|simply|again|in (?:simple|plain|easy|layman'?s?) (?:words|terms|english|language)|like i'?m (?:five|5|a kid))|simplify(?: $THAT)?|say (?:$THAT )?(?:simply|in simple words|again)|(?:in )?simple(?:r)? (?:words|terms|please)|i (?:don'?t|didn'?t|do not|did not) (?:understand|get (?:it|that))|what (?:does|do|did) $THAT mean|what do you mean|meaning|in short|summari[sz]e (?:$THAT|it))(?: please)?$")
        private val SHORTER = Regex("^(?:(?:ok(?:ay)?|and|so)[, ]+)?(?:(?:can|could|would) you |please )?(?:make (?:$THAT )?(?:shorter|short|brief|briefer)|shorter|(?:keep it |be )?(?:short|brief)(?:er)?|(?:give me )?(?:the )?(?:short|shorter|brief) (?:version|answer)|briefly|in brief|in one line|one line|tl;?dr|(?:just )?the gist)(?: please)?$")
        private val EXAMPLE = Regex("^(?:(?:ok(?:ay)?|and|so)[, ]+)?(?:(?:can|could|would) you |please )?(?:give (?:me )?(?:an |one |some )?examples?|(?:an? |any )?examples?|for (?:example|instance)|show (?:me )?an example|like what|such as)(?: (?:of|for) $THAT)?(?: please)?$")
        private val EXAMPLE_IN_TEXT = Regex("(?i)\\b(for example|for instance|e\\.g\\.|such as|example:|illustration)")
        private val JOINTS = Regex("(?i),?\\s+(?=(because|except(?: for| when| if)?|unless|which|provided that|so that|whereas|however|but|although|while|if)\\b)\\1?")
        private val PLAIN = listOf(
            Regex("\\bshall not\\b", RegexOption.IGNORE_CASE) to "must not",
            Regex("\\bshall\\b", RegexOption.IGNORE_CASE) to "must",
            Regex("\\bprior to\\b", RegexOption.IGNORE_CASE) to "before",
            Regex("\\bin the event (?:that|of)\\b", RegexOption.IGNORE_CASE) to "if",
            Regex("\\bpursuant to\\b", RegexOption.IGNORE_CASE) to "under",
            Regex("\\bin accordance with\\b", RegexOption.IGNORE_CASE) to "following",
            Regex("\\bnotwithstanding\\b", RegexOption.IGNORE_CASE) to "despite",
            Regex("\\bcommence(?:s|d)?\\b", RegexOption.IGNORE_CASE) to "start",
            Regex("\\bterminate\\b", RegexOption.IGNORE_CASE) to "end",
            Regex("\\bremuneration\\b", RegexOption.IGNORE_CASE) to "pay",
            Regex("\\bhereinafter\\b", RegexOption.IGNORE_CASE) to "from now on",
            Regex("\\bwith respect to\\b", RegexOption.IGNORE_CASE) to "about",
            Regex("\\bin lieu of\\b", RegexOption.IGNORE_CASE) to "instead of",
            Regex("\\bsubsequent to\\b", RegexOption.IGNORE_CASE) to "after",
            Regex("\\bforthwith\\b", RegexOption.IGNORE_CASE) to "at once",
            Regex("\\bendeavou?r\\b", RegexOption.IGNORE_CASE) to "try",
        )
    }
}
