package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.index.Synonyms
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.structure.StructureQuestions.Companion.answered
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite

/**
 * Upper and lower limits: "maximum gratuity" finds "shall not exceed …", "minimum service" finds
 * "not less than five years". The direction asked is the direction answered, never the opposite.
 */
object Limits {
    enum class Direction { MAX, MIN }

    private val ASK_MAX = Regex("(?i)\\b(?:max(?:imum)?|highest|upper limit|ceiling|cap(?:ped)?|at most|most i can|limit)\\b")
    private val ASK_MIN = Regex("(?i)\\b(?:min(?:imum)?|least|lowest|at least|lower limit|how (?:many|long) .*\\b(?:needed|required|need|necessary)|how (?:many|long)\\b.*\\b(?:after|to get|before i get|until i get|before (?:i|you|one) (?:can|could) get)|kitne saal)\\b")
    private val UNIT_WORDS = listOf("year", "month", "day", "week", "hour")
    private val SAYS_MAX = Regex("(?i)\\b(?:shall not exceed|not exceeding|not to exceed|does not exceed|up to|upto|at most|no more than|maximum(?: of)?|capped at|ceiling of|limited to)\\b")
    private val SAYS_MIN = Regex("(?i)\\b(?:not less than|no less than|at least|minimum(?: of)?|no fewer than|not fewer than|or more\\b)")
    private val LIMIT_WORDS = setOf("max", "maximum", "minimum", "min", "highest", "lowest", "least", "upper", "lower", "limit", "ceiling", "cap", "most", "amount", "need", "needed", "required", "necessary", "much", "long", "many")

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val dir = when {
            ASK_MAX.containsMatchIn(q) -> Direction.MAX
            ASK_MIN.containsMatchIn(q) -> Direction.MIN
            else -> return null
        }
        val topic = Text.contentTokens(q).filter { it !in LIMIT_WORDS && it.length > 2 }
        if (topic.isEmpty()) return null
        val says = if (dir == Direction.MAX) SAYS_MAX else SAYS_MIN
        var best: Triple<DocumentRevision, app.smartconvo.engine.Block, IntRange>? = null
        var bestScore = 0
        for (d in docs) {
          val titleOf = HashMap<Int, Set<String>>()
          for (p in Outline.of(d).parts) for (i in p.body) titleOf[i] = Outline.titleTokens(p)
          for (b in d.blocks) {
            if (b.kind == BlockKind.FURNITURE || b.kind == BlockKind.CELL) continue
            for (r in Text.sentences(b.text)) {
                val s = b.text.substring(r.first, r.last + 1)
                if (!says.containsMatchIn(s) || !s.any(Char::isLetterOrDigit)) continue
                val tt = Text.tokens(s)
                // The topic may sit in the section title rather than the sentence ("Payment of gratuity").
                val ctx = tt + (titleOf[b.ordinal] ?: emptySet())
                val hits = topic.count { t -> (Synonyms.expand(t) + t).any { it in ctx } }
                val unitHit = UNIT_WORDS.count { u -> u in topic && s.contains(Regex("(?i)\\b(?:\\d+|one|two|three|four|five|six|seven|eight|nine|ten)\\s+$u")) } * 3
                val score = hits * 2 + unitHit + (if (Regex("\\d|one|two|three|four|five|six|seven|eight|nine|ten|lakh|thousand|hundred", RegexOption.IGNORE_CASE).containsMatchIn(s)) 1 else 0)
                if (hits > 0 && score > bestScore) { bestScore = score; best = Triple(d, b, r) }
            }
          }
        }
        val (d, b, r) = best ?: return null
        if (bestScore < 2 * minOf(topic.size, 2)) return null
        // A heading line glued on top of its sentence ("Room rent\nRoom rent is covered up to ...") is dropped.
        val raw = b.text.substring(r.first, r.last + 1)
        val firstLine = raw.substringBefore('\n')
        val sentence = if ('\n' in raw && firstLine.split(' ').size <= 5 && !firstLine.trimEnd().endsWith('.') && says.find(firstLine) == null) raw.substringAfter('\n') else raw
        val m = says.find(sentence)!!
        val phrase = sentence.substring(m.range.first).let { StructureQuestions.short(it, 140) }.trimEnd('.', ',', ';', ':')
        val lead = if (dir == Direction.MAX) "Up to" else "At least"
        val value = phrase.replace(says, "").trim().trimStart(',', ' ').removePrefix("of ").trim()
        val clean = value.replace(Regex("\\]\\s*"), " ").replace(Regex("\\s+"), " ").trim().trimEnd(',', '-', ' ')
        val whole = StructureQuestions.short(sentence.trim(), 200)
        // When the sentence already says the limit in full, saying it twice adds nothing.
        val text = if (clean.length in 1..90 && !whole.contains(clean)) "$lead $clean. $whole" else if (clean.length in 1..90 && whole.length > 200) "$lead $clean." else StructureQuestions.short(sentence.trim(), 220)
        return answered(text, listOf(cite(d, b, r.first, r.last + 1)), speech = "$lead $clean.")
    }
}
