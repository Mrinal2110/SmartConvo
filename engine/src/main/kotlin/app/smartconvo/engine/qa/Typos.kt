package app.smartconvo.engine.qa

/**
 * Fixes typing slips against the words that actually occur in the documents (plus everyday question
 * words): "wher did he studdy" → "where did he study", "dya pass" → "day pass". A word is only changed
 * when it occurs nowhere and exactly one close word wins; names and numbers are left alone.
 */
object Typos {
    fun fix(q: String, vocabulary: Map<String, Int>, minLength: Int = 3): String {
        if (vocabulary.isEmpty()) return q
        // Run-together words first ("howmuch is thebill" → "how much is the bill"), only after a miss.
        val split = if (minLength < 5) WORD.replace(q) { m -> segment(m.value, vocabulary) ?: m.value } else q
        return WORD.replace(split) { m ->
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

    /**
     * "howmuch" → "how much": a word that is not known but splits into two known words. The split whose
     * rarer half is commonest wins; names, IDs and anything with digits are never split.
     */
    internal fun segment(w: String, vocab: Map<String, Int>): String? {
        val low = w.lowercase()
        if (low.length < 6 || low in vocab || low in COMMON || w.first().isUpperCase() && w.drop(1).any { it.isLowerCase() }) return null
        fun known(x: String) = x.length >= 2 && (x in COMMON || (vocab[x] ?: 0) >= 1 && x.length >= 3)
        fun freq(x: String) = (if (x in COMMON) 1_000_000 else 0) + (vocab[x] ?: 0)
        val best = (2..low.length - 2).map { i -> low.substring(0, i) to low.substring(i) }
            .filter { (l, r) -> known(l) && known(r) }
            .maxByOrNull { (l, r) -> minOf(freq(l), freq(r)) } ?: return null
        return keepCase(w, "${best.first} ${best.second}")
    }

    /**
     * Symmetric-delete lookup (the SymSpell idea, own code): every word is filed under the strings made by
     * deleting up to two letters, and a typed word looks up its own deletes. Only words found that way are
     * measured, instead of the whole vocabulary.
     */
    private class DeleteIndex(words: Collection<String>) {
        val map = HashMap<String, MutableList<String>>()
        init { for (w in words) for (d in deletes(w, 2)) map.getOrPut(d) { mutableListOf() }.add(w) }
        fun candidates(w: String): Set<String> = deletes(w, if (w.length >= 8) 2 else 1).flatMap { map[it] ?: emptyList() }.toSet()
    }

    private fun deletes(w: String, depth: Int): Set<String> {
        val out = hashSetOf(w)
        var frontier = setOf(w)
        repeat(depth) {
            frontier = frontier.flatMap { x -> if (x.length <= 2) emptyList() else x.indices.map { i -> x.removeRange(i, i + 1) } }.toSet()
            out += frontier
        }
        return out
    }

    /**
     * Different words above which there is no lookup table: every word with up to two letters dropped is about 40
     * entries a word, so a long book's table took hundreds of MB. There each close-length word is measured
     * instead (a few tens of milliseconds a question), which finds the same words.
     */
    private const val BIG_VOCABULARY = 5_000

    private val indexCache = java.util.WeakHashMap<Map<String, Int>, DeleteIndex>()

    private fun indexFor(vocab: Map<String, Int>): DeleteIndex = synchronized(indexCache) {
        indexCache.getOrPut(vocab) { DeleteIndex(vocab.keys.filter { it.length >= 3 } + COMMON) }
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
        val candidates: Iterable<String> = if (vocab.size > BIG_VOCABULARY) (vocab.keys.asSequence().filter { it.length >= 3 } + COMMON.asSequence()).asIterable() else indexFor(vocab).candidates(w)
        for (c in candidates) consider(c, if (c in COMMON) 1_000_000 + (vocab[c] ?: 0) else vocab[c] ?: 0)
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
