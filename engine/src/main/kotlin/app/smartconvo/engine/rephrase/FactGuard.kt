package app.smartconvo.engine.rephrase

/**
 * Decides whether a reworded answer may replace the verified one. The rule is simple: the new text
 * may change wording, never facts. Every number, date, name, identifier and amount in it must already
 * be in the verified answer or its quoted source; the answer's own numbers must survive; negations
 * must not appear or disappear; and it must stay short. Anything else falls back to the plain answer.
 */
object FactGuard {
    const val MAX_CHARS = 320
    const val MAX_SENTENCES = 3
    /** Content words that are in neither the question nor the sources. Above this, it is adding things. */
    const val MAX_NEW_WORDS = 1

    sealed interface Verdict {
        data object Ok : Verdict
        data class Rejected(val reason: String) : Verdict
    }

    fun check(output: String, question: String, answer: String, sources: List<String>): Verdict {
        val text = output.trim()
        if (text.isEmpty()) return Verdict.Rejected("empty")
        if (text.length > MAX_CHARS) return Verdict.Rejected("too long")
        if (sentences(text) > MAX_SENTENCES) return Verdict.Rejected("more than $MAX_SENTENCES sentences")
        if (text.contains('\n') || text.contains("<|")) return Verdict.Rejected("not a plain answer")

        val evidence = (sources + answer).joinToString("\n")
        val evidenceNumbers = numbers(evidence)
        val outNumbers = numbers(text)
        outNumbers.firstOrNull { it !in evidenceNumbers }?.let { return Verdict.Rejected("new number $it") }
        numbers(answer).firstOrNull { it !in outNumbers }?.let { return Verdict.Rejected("dropped number $it") }

        val evidenceWords = words(evidence).toSet()
        for (t in idLike(text)) if (t.lowercase() !in evidence.lowercase()) return Verdict.Rejected("new identifier $t")
        val evidenceStems = evidenceWords.map(::stem).toSet()
        for (w in properWords(text)) if (stem(w) !in evidenceStems) return Verdict.Rejected("new name $w")

        val evNeg = hasNegation(evidence); val outNeg = hasNegation(text)
        if (outNeg && !evNeg) return Verdict.Rejected("adds a negation")
        if (hasNegation(answer) && !outNeg) return Verdict.Rejected("drops a negation")

        val known = (evidenceWords + words(question)).map(::stem).toSet()
        val novel = words(text).filter { it.length > 3 && it !in COMMON && stem(it) !in known }.distinct()
        if (novel.size > MAX_NEW_WORDS) return Verdict.Rejected("new words: ${novel.joinToString(", ")}")
        return Verdict.Ok
    }

    // ---------------------------------------------------------------- facts

    /** Numbers as plain digits: "₹1,20,000" and "120000" are the same; number words count too. */
    fun numbers(s: String): Set<String> {
        val out = HashSet<String>()
        Regex("\\d[\\d,]*(?:\\.\\d+)?").findAll(s).forEach { m ->
            val v = m.value.trimEnd(',', '.').replace(",", "")
            out += v.trimStart('0').ifEmpty { "0" }.let { if ('.' in it) it.trimEnd('0').trimEnd('.') else it }
        }
        words(s).forEach { w -> NUMBER_WORDS[w]?.let { out += it } }
        return out
    }

    /** Codes such as "INV-2024-117" or "AB12CD": letters with digits, or capitals joined by a dash or slash. */
    private fun idLike(s: String): List<String> =
        Regex("\\b(?=[A-Za-z0-9/-]*\\d)(?=[A-Za-z0-9/-]*[A-Za-z])[A-Za-z0-9]+(?:[/-][A-Za-z0-9]+)*\\b|\\b[A-Z]{2,}(?:[/-][A-Z0-9]+)+\\b")
            .findAll(s).map { it.value }.toList()

    /** Capitalised words that are not ordinary sentence openers: names, places, months, products. */
    private fun properWords(s: String): List<String> =
        Regex("\\b[A-Z][\\p{L}'’]*").findAll(s).map { it.value.removeSuffix("'s").removeSuffix("’s").lowercase() }
            .filter { it !in OPENERS && it.length > 1 }.toList()

    private fun hasNegation(s: String): Boolean = Regex("\\b(not|no|never|none|cannot|without|isn't|aren't|wasn't|weren't|doesn't|don't|didn't|can't|won't|n't)\\b", RegexOption.IGNORE_CASE).containsMatchIn(s.replace('’', '\''))

    private fun sentences(s: String): Int = Regex("[.!?]+(?=\\s+[A-Z\"“]|\\s*$)").findAll(s.trim()).count().coerceAtLeast(1)

    private fun words(s: String): List<String> = Regex("[\\p{L}][\\p{L}'’]*").findAll(s.lowercase()).map { it.value.removeSuffix("'s").removeSuffix("’s") }.toList()

    /** Light suffix stripping so "worked"/"works"/"working" match; enough for a "did it add a word" check. */
    private fun stem(w: String): String {
        var x = w.lowercase()
        MONTHS[x]?.let { return it } // "July" and "Jul" are the same month

        for (suf in listOf("ing", "ed", "es", "s", "ly")) if (x.length > suf.length + 3 && x.endsWith(suf)) { x = x.dropLast(suf.length); break }
        return x
    }

    private val MONTHS = listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")
        .flatMap { m -> listOf(m to m.take(3), m.take(3) to m.take(3)) }.toMap() + ("sept" to "sep")

    private val NUMBER_WORDS = mapOf(
        "zero" to "0", "one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5", "six" to "6",
        "seven" to "7", "eight" to "8", "nine" to "9", "ten" to "10", "eleven" to "11", "twelve" to "12",
        "twenty" to "20", "thirty" to "30", "forty" to "40", "fifty" to "50", "hundred" to "100", "thousand" to "1000",
        "lakh" to "100000", "million" to "1000000",
    )

    private val OPENERS = setOf(
        "the", "a", "an", "it", "its", "it's", "he", "she", "they", "his", "her", "their", "this", "that", "these", "those",
        "yes", "no", "sure", "you", "your", "i", "we", "our", "there", "here", "according", "from", "in", "on", "at",
        "as", "for", "to", "of", "and", "but", "so", "also", "according", "based", "great", "good", "well", "okay", "ok",
        "currently", "today", "each", "every", "both", "all", "only", "just", "if", "when", "what", "where", "how",
        "why", "who", "please", "however", "then", "after", "before", "with", "by", "unfortunately", "do", "don't", "can",
    )

    /** Function words and friendly filler a rewording may add without adding a fact. */
    private val COMMON = setOf(
        "that", "this", "with", "from", "they", "them", "their", "there", "here", "have", "has", "had", "been", "were",
        "will", "would", "could", "should", "about", "which", "what", "when", "where", "while", "your", "yours", "into",
        "also", "just", "only", "very", "some", "each", "every", "than", "then", "does", "said", "says", "listed",
        "lists", "mentions", "mentioned", "document", "documents", "according", "states", "stated", "shows", "note",
        "sure", "great", "happy", "help", "glad", "answer", "question", "currently", "total", "costs", "cost", "price",
        "priced", "available", "described", "describes", "called", "named", "work", "worked", "works", "working", "role",
        "since", "until", "during", "between", "around", "over", "under", "after", "before", "per", "is", "are",
        "here's", "it's", "that's", "there's", "you'll", "you're", "page", "file", "source", "mention", "says",
    )
}
