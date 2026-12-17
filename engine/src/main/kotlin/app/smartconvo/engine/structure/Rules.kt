package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.index.Synonyms
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.structure.StructureQuestions.Companion.answered
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite
import app.smartconvo.engine.structure.StructureQuestions.Companion.short

/**
 * Rules with their conditions and exceptions: eligibility, formulas, penalties, what happens if…, who it
 * applies to, what to do when something goes wrong. The best rule sentence is chosen by the kind of
 * question (cue words) and its topic (including the title of the section it sits in); a "Provided that…"
 * right after it is the exception and is shown with it.
 */
object Rules {
    private enum class Kind(val ask: Regex, val cues: List<String>) {
        FORMULA(Regex("(?i)\\b(?:formula|how (?:is|are|do you|to) .*\\b(?:calculated|computed|worked out)|calculat|rate of|how much .* (?:per|for every|for each)|(?:how many|how much)\\b.*\\b(?:wages|days)\\b.*\\b(?:per|for every|for each|each)\\b)"),
            listOf("calculated", "computed", "at the rate", "rate of", "dividing", "multiplying", "days wages", "per cent", "for every")),
        ELIGIBLE(Regex("(?i)\\b(?:eligib|who (?:gets|can get|will get|receives?|is entitled)|entitled|qualif|can i get|will i get|do i get|payable to)"),
            listOf("shall be payable", "payable to", "entitled", "eligible", "shall be paid", "not less than")),
        DEATH(Regex("(?i)\\b(?:dies|die|death|died|passes away|deceased)\\b"),
            listOf("death", "nominee", "heirs", "dies", "deceased")),
        PENALTY(Regex("(?i)\\b(?:penalt|punish|fine[ds]?\\b|jail|imprison|offence)"),
            listOf("punishable", "imprisonment", "fine", "offence")),
        LATE(Regex("(?i)\\b(?:late|delay|not paid|doesn't pay|does not pay|fails? to pay|failing to pay|overdue)\\b"),
            listOf("interest", "late", "delay", "within", "fails", "not paid", "default")),
        APPLY(Regex("(?i)\\b(?:appl(?:y|ies) to|who does (?:it|this|the \\w+) apply|covered|how many (?:employees|persons|people|workers) .*(?:apply|appl|covered|needed))"),
            listOf("shall apply", "applies", "apply to", "extends to", "employed", "persons")),
        ORG_TYPE(Regex("(?i)\\b(?:what|which) (?:kind|type|sort) of (?:organi[sz]ation|company|entity|business|firm|institution|employer)"),
            listOf("nonprofit", "non-profit", "501(c)", "not-for-profit", "private limited", "pvt", "llc", "public limited", "trust", "society", "ngo", "proprietorship", "partnership firm", "government")),
        REMEDY(Regex("(?i)\\b(?:what can i do|what should i do|where (?:can|do|should) i complain|how (?:do|can) i complain|not paying|refus\\w+ to pay|who do i (?:contact|complain))"),
            listOf("application", "apply", "complaint", "controlling authority", "recover", "may apply", "claim")),
    }

    private val TOPIC_STOP = setOf("what", "happen", "happens", "can", "get", "who", "if", "formula", "calculated", "calculate", "rate", "eligible", "penalty", "late", "much", "many", "need", "needed", "apply", "covered", "company", "paying", "do", "should", "complain")

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val kinds = Kind.values().filter { it.ask.containsMatchIn(q) }
        if (kinds.isEmpty()) return null
        val topic = Text.contentTokens(q).filter { it !in TOPIC_STOP && it.length > 2 }
        // Words after "if" are the situation: "can I get gratuity if I resign" → resign.
        val condition = IF_PART.find(q)?.groupValues?.get(1)?.let { Text.contentTokens(it) } ?: emptyList()
        var best: Triple<DocumentRevision, Block, IntRange>? = null
        var bestScore = 0.0
        for (d in docs) {
            val outline = Outline.of(d)
            val titleOf = HashMap<Int, Set<String>>()
            for (p in outline.parts) for (i in p.body) titleOf[i] = Outline.titleTokens(p)
            for (b in d.blocks) {
                if (b.kind == BlockKind.FURNITURE || b.kind == BlockKind.CELL || b.kind == BlockKind.HEADING) continue
                val partTitle = titleOf[b.ordinal] ?: emptySet()
                for (r in Text.sentences(b.text)) {
                    val s = b.text.substring(r.first, r.last + 1)
                    if (s.length < 25) continue
                    val low = s.lowercase()
                    val tt = Text.tokens(s).toSet()
                    val topicHits = topic.count { t -> (Synonyms.expand(t) + t).any { it in tt } }
                    val titleHits = topic.count { t -> (Synonyms.expand(t) + t).any { it in partTitle } }
                    val cueHits = kinds.sumOf { k -> k.cues.count { low.contains(it) } }
                    val orgOnly = kinds.singleOrNull() == Kind.ORG_TYPE
                    if (cueHits == 0 || (topicHits + titleHits == 0 && !orgOnly)) continue
                    val numberBonus = if (COUNT_ASKED.containsMatchIn(q) && NUMBER.containsMatchIn(s)) 2.5 else 0.0
                    val condBonus = condition.count { c -> (Synonyms.expand(c) + c).any { it in tt } } * 2.0
                    val score = topicHits * 2.0 + titleHits * 1.5 + cueHits * 3.0 + numberBonus + condBonus - s.length / 600.0 + (if (orgOnly) 3.0 else 0.0)
                    if (score > bestScore) { bestScore = score; best = Triple(d, b, r) }
                }
            }
        }
        val (d, b, r) = best ?: return null
        if (bestScore < 6.0) return null
        var sentence = b.text.substring(r.first, r.last + 1).trim()
        val cites = mutableListOf(cite(d, b, r.first, r.last + 1))
        // A long legal sentence: start at the part that answers ("…shall be punishable with imprisonment…").
        if (sentence.length > 260) {
            val low = sentence.lowercase()
            val at = kinds.flatMap { it.cues }.mapNotNull { c -> low.indexOf(c).takeIf { it > 0 } }.minOrNull()
            if (at != null && at > 60) sentence = "…" + sentence.substring(sentence.lastIndexOf(' ', at).coerceAtLeast(0)).trim()
        }
        // A rule that introduces a list ("… five years, -") continues with the item that matches the situation.
        if (sentence.trimEnd().let { it.endsWith("-") || it.endsWith(":") || it.endsWith("—") }) {
            val want = (condition + topic).toSet()
            d.blocks.drop(b.ordinal + 1).take(6).firstOrNull { n -> Text.tokens(n.text).any { t -> want.any { w -> t in Synonyms.expand(w) + w } } }?.let { n ->
                sentence = sentence.trimEnd('-', ':', '—', ' ', ',') + " " + n.text.trim().trimEnd(',', ';')
                cites += cite(d, n)
            }
        }
        // The exception follows as "Provided that …", in this block or the next one.
        val exception = exceptionAfter(d, b, r)
        val text = buildString {
            append(short(sentence, 260))
            if (exception != null) {
                append(" Except: ").append(short(exception.second.removePrefix("Provided that").removePrefix("Provided further that").trim().replaceFirstChar { it.uppercase() }, 200))
                cites += exception.first
            }
        }
        return answered(text, cites)
    }

    private fun exceptionAfter(d: DocumentRevision, b: Block, r: IntRange): Pair<app.smartconvo.engine.Citation, String>? {
        val rest = b.text.substring(minOf(r.last + 1, b.text.length)).trim()
        if (PROVISO.containsMatchIn(rest.take(30))) return cite(d, b, b.text.indexOf(rest), b.text.length) to rest
        val next = d.blocks.getOrNull(b.ordinal + 1)?.takeIf { it.kind != BlockKind.FURNITURE } ?: return null
        return if (PROVISO.containsMatchIn(next.text.take(30))) cite(d, next) to next.text.trim() else null
    }

    private val IF_PART = Regex("(?i)\\b(?:if|when|in case)\\s+(.+)$")
    private val COUNT_ASKED = Regex("(?i)\\bhow (?:many|much|long)\\b")
    private val NUMBER = Regex("(?i)\\d|\\b(?:one|two|three|four|five|six|seven|eight|nine|ten|twelve|fifteen|twenty|thirty|hundred|thousand|lakh)\\b")
    private val PROVISO = Regex("(?i)^\\s*(?:provided(?: further)? that|except(?: that| where| when)?|however|unless)\\b")
}
