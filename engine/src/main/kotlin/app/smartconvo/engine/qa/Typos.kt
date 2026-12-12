package app.smartconvo.engine.qa

/**
 * Fixes typing slips against the words that actually occur in the documents (plus everyday question
 * words): "wher did he studdy" → "where did he study", "dya pass" → "day pass". A word is only changed
 * when it occurs nowhere and exactly one close word wins; names and numbers are left alone.
 */
object Typos {
    fun fix(q: String, vocabulary: Map<String, Int>, minLength: Int = 3): String {
        if (vocabulary.isEmpty()) return q
        return WORD.replace(q) { m ->
            val w = m.value
            val low = w.lowercase()
            if (low.length < minLength || low in vocabulary || low in COMMON || low in Phrases.HINGLISH_VOCAB || w.first().isUpperCase() && w.drop(1).any { it.isLowerCase() }) w
            else best(low, vocabulary)?.takeIf { minLength < 5 || missingOneLetter(low, it) }?.let { keepCase(w, it) } ?: w
        }
    }

    /** "refrsh" → "refresh": [typed] is [word] with one letter left out (the safest slip to fix unasked). */
    private fun missingOneLetter(typed: String, word: String): Boolean {
        // "month" → "months" is a different word form, not a slip.
        if (word.length != typed.length + 1 || word.startsWith(typed)) return false
        var i = 0
        for (c in word) if (i < typed.length && typed[i] == c) i++
        return i == typed.length
    }

    private fun best(w: String, vocab: Map<String, Int>): String? {
        val maxD = if (w.length >= 8) 2 else 1
        // Rank: fewer edits, then a missing or extra letter over a wrong one (the commoner slip), then frequency.
        var bestWord: String? = null; var bestKey: Triple<Int, Int, Int>? = null; var tie = false
        fun consider(c: String, freq: Int) {
            if (kotlin.math.abs(c.length - w.length) > maxD || c.first() != w.first() && w.length <= 4) return
            val d = distance(w, c, maxD)
            if (d > maxD) return
            // Three-letter words: only a swapped pair counts ("dya" → "day"), never a replaced letter.
            if (w.length <= 3 && !(d == 1 && w.toSet() == c.toSet() && w.length == c.length)) return
            val key = Triple(d, if (c.length == w.length) 1 else 0, -freq)
            val cmp = bestKey?.let { compareValuesBy(key, it, { k -> k.first }, { k -> k.second }, { k -> k.third }) } ?: -1
            when {
                cmp < 0 -> { bestWord = c; bestKey = key; tie = false }
                cmp == 0 && c != bestWord -> tie = true
            }
        }
        for (c in COMMON) consider(c, 1_000_000 + (vocab[c] ?: 0))
        for ((c, f) in vocab) if (c.length >= 3 && c !in COMMON) consider(c, f)
        return bestWord.takeIf { !tie }
    }

    /** Optimal string alignment distance (insert, delete, replace, swap neighbours), stopping early past [cap]. */
    internal fun distance(a: String, b: String, cap: Int): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) {
            var rowMin = Int.MAX_VALUE
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, d[i - 2][j - 2] + 1)
                d[i][j] = v
                rowMin = minOf(rowMin, v)
            }
            if (rowMin > cap) return cap + 1
        }
        return d[a.length][b.length]
    }

    private fun keepCase(original: String, fixed: String) = if (original.all { it.isUpperCase() }) fixed.uppercase() else fixed

    private val WORD = Regex("(?<![\\p{L}\\d@.])\\p{L}+(?![\\p{L}\\d@])")

    /** Question and everyday words that may not occur in any document but are typed all the time. */
    val COMMON = setOf(
        "what", "when", "where", "which", "who", "whom", "whose", "why", "how", "much", "many", "long", "often",
        "is", "are", "was", "were", "does", "did", "do", "can", "could", "should", "would", "will", "have", "has", "had",
        "the", "this", "that", "these", "those", "there", "their", "they", "them", "his", "her", "hers", "him", "its", "my", "mine", "your", "you", "our",
        "about", "after", "before", "until", "between", "during", "within", "without", "from", "into", "with", "for", "and", "but", "not", "any", "all",
        "tell", "show", "give", "list", "explain", "mean", "means", "meaning", "say", "says", "said", "get", "gets", "need", "want", "know",
        "total", "amount", "price", "cost", "date", "time", "name", "number", "address", "phone", "email", "document", "file", "page",
        "study", "studied", "work", "worked", "working", "job", "pay", "paid", "due", "owe", "rent", "leave", "days", "years", "months",
        "please", "thanks", "thank", "hello", "okay", "yes", "no",
        "percent", "percentage", "per", "cent", "plus", "minus", "times", "divided", "multiplied", "into", "over", "squared", "calculate", "compute", "sum", "average",
        "contact", "contacts", "call", "reach", "refund", "deposit", "salary", "free", "open", "opening", "close", "closing",
    )
}
