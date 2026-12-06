package app.smartconvo.engine.qa

import app.smartconvo.engine.Citation
import app.smartconvo.engine.index.Passage
import app.smartconvo.engine.index.Synonyms
import app.smartconvo.engine.index.Text
import java.math.BigDecimal

enum class Verdict { SUPPORTED, CONTRADICTED, NOT_MENTIONED }

/** The outcome of checking one statement: the verdict and the source sentence it rests on. */
data class Check(val verdict: Verdict, val evidence: Citation?)

/**
 * "Is it true that sick leave is 15 days?" — checks a statement against the documents without
 * rewriting anything: a figure must appear in the most on-topic sentence for "yes", a different
 * figure there means "no", and when no sentence is on topic the answer is "not mentioned".
 */
object Claims {
    private val EXPLICIT = Regex(
        "^(?:(?:so|ok(?:ay)?|and|but)[, ]+)?(?:is it (?:really )?(?:true|correct|right|a fact)(?: that)?|is this (?:true|correct)[:,]?|" +
            "(?:can|could) you (?:please )?(?:verify|confirm|check)(?: that| if| whether)?|(?:please )?(?:verify|confirm|check|fact[- ]check)(?: that| if| whether)?|" +
            "true or false[:,]?)\\s+(.+?)\\s*[?.!]*$",
        RegexOption.IGNORE_CASE,
    )

    /** "Did he work at Amazon in 2020?", "Is the total ₹49,560?": a yes/no question that states a checkable fact. */
    private val YES_NO = Regex("^(?:is|are|was|were|did|does|has|have)\\s+(?!i\\b|we\\b|you\\b|there\\b)(.+?)\\s*[?.!]*$", RegexOption.IGNORE_CASE)
    val WORKED = Regex("\\b(work|worked|working|employed|joined)\\b", RegexOption.IGNORE_CASE)
    private val NUMBER = Regex("(?<![\\p{L}\\d])\\d{1,3}(?:,\\d{2,3})+(?:\\.\\d+)?|(?<![\\p{L}\\d])\\d+(?:\\.\\d+)?")
    private val NEGATION = Regex("\\b(not|no|never|cannot|can't|isn't|aren't|doesn't|don't|won't|without)\\b", RegexOption.IGNORE_CASE)
    private val CLAIM_WORDS = setOf("true", "correct", "right", "fact", "really", "verify", "confirm", "check", "ever")

    /** The statement inside a verification question, or null when the question is not one. */
    fun statement(q: String): String? {
        val t = q.trim()
        EXPLICIT.find(t)?.let { return it.groupValues[1] }
        val body = YES_NO.find(t)?.groupValues?.get(1) ?: return null
        return body.takeIf { NUMBER.containsMatchIn(it) || WORKED.containsMatchIn(it) }
    }

    fun numbers(s: String): Set<BigDecimal> =
        NUMBER.findAll(s).map { BigDecimal(it.value.replace(",", "")).stripTrailingZeros() }.toSet()

    /** Words of the statement that must be found in the evidence: no numbers, subject names or question words. */
    fun topic(statement: String, ignore: Set<String>): List<String> =
        Text.contentTokens(statement).filter { t -> t !in ignore && t !in CLAIM_WORDS && !t.any(Char::isDigit) }

    fun check(statement: String, topic: List<String>, passages: List<Passage>): Check {
        val claimed = numbers(statement)
        // Each sentence (or table row) of the candidate passages, scored by how much of the topic it covers;
        // the section heading counts too ("Pricing" makes a row about the day pass a price).
        data class Candidate(val cite: Citation, val cover: Int, val nums: Set<BigDecimal>, val words: Int)
        val candidates = passages.flatMap { p ->
            val heading = Text.tokens(p.heading ?: "").toSet()
            Text.sentences(p.block.text).map { r ->
                val s = p.block.text.substring(r.first, r.last + 1)
                val toks = Text.tokens(s).toSet() + heading
                val cover = topic.count { t -> Synonyms.expand(t).any { it in toks } }
                Candidate(Citation(p.doc.docId, p.doc.revision, p.doc.name, p.block.ordinal, p.block.locator, r.first, r.last + 1, p.block.text), cover, numbers(s), Text.tokens(s).size)
            }
        }.filter { it.cover > 0 }
        val need = if (claimed.isEmpty()) 0.8 else 0.5
        val top = candidates.maxOfOrNull { it.cover } ?: return Check(Verdict.NOT_MENTIONED, null)
        if (top < need * topic.size) return Check(Verdict.NOT_MENTIONED, null)
        val best = candidates.filter { it.cover == top }
        if (claimed.isEmpty()) {
            val c = best.minBy { it.words }
            val negated = NEGATION.containsMatchIn(statement) != NEGATION.containsMatchIn(c.cite.spanText)
            return Check(if (negated) Verdict.CONTRADICTED else Verdict.SUPPORTED, c.cite)
        }
        best.filter { it.nums.containsAll(claimed) }.minByOrNull { it.words }?.let { return Check(Verdict.SUPPORTED, it.cite) }
        best.filter { it.nums.isNotEmpty() }.minByOrNull { it.words }?.let { return Check(Verdict.CONTRADICTED, it.cite) }
        return Check(Verdict.NOT_MENTIONED, null)
    }
}
