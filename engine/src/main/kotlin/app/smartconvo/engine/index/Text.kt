package app.smartconvo.engine.index

import java.text.Normalizer

/** Normalization used only for *locating* candidates. Displayed values always come from the original span. */
object Text {
    // Vowel signs and viramas (\p{M}) stay inside a word: Indian scripts are written with them ("किराया").
    private val SPLIT = Regex("[^\\p{L}\\p{M}\\p{N}]+")

    val STOPWORDS = setOf(
        "a", "an", "the", "is", "are", "was", "were", "be", "been", "of", "for", "to", "in", "on", "at", "by",
        "and", "or", "what", "whats", "what's", "which", "who", "whom", "when", "where", "how", "does", "do", "did",
        "can", "could", "should", "would", "will", "doe", "i", "me", "my", "we", "our", "you", "your", "it", "its", "this",
        "that", "these", "those", "he", "she", "his", "her", "him", "they", "their", "them", "about", "with", "from",
        "as", "tell", "please", "there", "any", "has", "have", "had", "get", "gets", "much", "many", "s",
        "also", "then", "than", "if", "into", "per", "use", "say", "says", "find", "give", "show", "know",
        "mean", "meant", "asked", "ask", "said", "told", "no", "not", "yes", "ok", "okay", "hey", "hi", "assistant", "number", "value", "listed",
    )

    // Accents are dropped only after Latin, Greek and Cyrillic letters ("Café" = "cafe"). In Indian scripts the marks
    // are vowels, so dropping them would make "कुल" (total) and "कल" (tomorrow) the same word.
    private val MARKS = Regex("(?<=[\\x{0000}-\\x{052F}\\x{1E00}-\\x{1FFF}])\\p{Mn}+")

    /** Digits of any script (०१२, ౧౨౩, ١٢٣) read as 0-9, so "₹१२,०००" and "₹12,000" match. */
    private fun asciiDigits(s: String): String {
        if (s.none { it.isDigit() && it !in '0'..'9' }) return s
        return buildString(s.length) { for (c in s) append(if (c.isDigit() && c !in '0'..'9') ('0' + Character.digit(c, 10)) else c) }
    }

    /** Lowercase, compatibility forms folded and accents dropped, so "Café" and "cafe" are the same word. */
    fun normalize(s: String): String =
        if (s.all { it.code < 128 }) s.lowercase() else Normalizer.normalize(MARKS.replace(Normalizer.normalize(asciiDigits(s), Normalizer.Form.NFKD), ""), Normalizer.Form.NFC).lowercase()
            .replace('’', '\'').replace('–', '-').replace('—', '-')

    fun tokens(s: String): List<String> =
        expandShortForms(normalize(s)).split(SPLIT).filter { it.isNotEmpty() }.map(::stem)

    /**
     * Common written short forms read as their words for matching, in documents and questions alike
     * ("w.e.f." → "with effect from", "qty" → "quantity", "128GB" → "128 gb"). Short forms a document
     * defines itself are handled where the question is answered; unknown ones are left as written.
     */
    private val SHORT_FORMS = listOf(
        Regex("\\bw\\.?\\s?e\\.?\\s?f\\.?(?=\\s|$|[,;:])") to " with effect from effective ",
        Regex("\\bqty\\b\\.?") to " quantity ",
        Regex("\\bapprox\\b\\.?") to " approximately ",
        Regex("\\bp\\.\\s?a\\.") to " per annum yearly ",
        Regex("\\bdob\\b") to " date of birth ",
        Regex("(\\d)(gb|tb|mb|mah|ghz|mhz|hz|mm|cm|km|kg|kwh|kw|mp|rpm)\\b") to "$1 $2",
    )
    /** Text without any of these cannot hold a short form, so the patterns are not tried (most cells of a sheet). */
    private fun mayHoldShortForm(s: String) = s.any { it in '0'..'9' } || 'w' in s && 'f' in s || "qty" in s || "approx" in s || "p." in s || "dob" in s
    private fun expandShortForms(s: String): String { if (!mayHoldShortForm(s)) return s; var t = s; for ((re, to) in SHORT_FORMS) t = re.replace(t, to); return t }

    fun contentTokens(s: String): List<String> = tokens(s).filter { (it !in STOPWORDS && it.length > 1) || it.any(Char::isDigit) }

    fun stem(t: String): String = when {
        t.length > 4 && (t.endsWith("ies") || t.endsWith("ied")) -> t.dropLast(3) + "y"
        // "encashed" → "encash", "carried" → "carry" (above); short words such as "based" or "speed" stay as they are.
        // British doubling: "travelled", "cancelled" → "travel", "cancel" ("spelled" stays "spell").
        t.length > 7 && t.endsWith("lled") && t[t.length - 5] == 'e' -> t.dropLast(3)
        t.length > 5 && t.endsWith("ed") && !t.endsWith("eed") -> t.dropLast(2)
        t.length > 3 && t.endsWith("es") && (t.endsWith("sses") || t.endsWith("ches") || t.endsWith("shes") || t.endsWith("xes")) -> t.dropLast(2)
        t.length > 3 && t.endsWith("s") && !t.endsWith("ss") && !t.endsWith("us") && !t.endsWith("is") -> t.dropLast(1)
        else -> t
    }

    /** "PROFESSIONAL EXPERIENCE", "CORE SKILLS": a short all-caps line without digits. */
    fun isSectionTitle(t: String): Boolean {
        val s = t.trim().trimEnd(':')
        val letters = s.filter { it.isLetter() }
        return letters.length >= 3 && s.length <= 40 && letters.all { it.isUpperCase() } && s.none { it.isDigit() } && s.split(' ').size <= 5
    }

    /** True when [phrase] appears in [text] as whole normalized words. */
    fun containsPhrase(text: String, phrase: String): Boolean {
        val tt = tokens(text)
        val pt = tokens(phrase)
        if (pt.isEmpty() || pt.size > tt.size) return false
        for (i in 0..tt.size - pt.size) if (tt.subList(i, i + pt.size) == pt) return true
        return false
    }

    /** Splits a block into sentences, returning [start, end) character offsets into the original text. */
    fun sentences(text: String): List<IntRange> {
        val out = mutableListOf<IntRange>()
        var start = 0
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val boundary = (c == '.' || c == '?' || c == '!' || c == '\n' || c == ';') &&
                (i + 1 >= text.length || text[i + 1].isWhitespace()) &&
                !(c == '.' && i > 0 && text[i - 1].isDigit() && i + 1 < text.length && text[i + 1].isDigit()) &&
                !(c == '.' && abbreviationBefore(text, i)) &&
                !(c == '.' && listNumberBefore(text, i))
            if (boundary) {
                addTrimmed(text, start, i + (if (c == '\n') 0 else 1), out)
                start = i + 1
            }
            i++
        }
        addTrimmed(text, start, text.length, out)
        return out
    }

    // Lab DC-009: "Rs. 2,287", "No. 14", "Mr. Rao" are not sentence ends.
    private val TITLE_ABBR = setOf("mr", "mrs", "ms", "dr", "prof", "shri", "smt", "e.g", "i.e", "vs", "approx")
    private val NUMBER_ABBR = setOf("rs", "no", "nos", "inr", "rs/-", "sl", "ph")
    private fun abbreviationBefore(text: String, dot: Int): Boolean {
        var s = dot
        while (s > 0 && (text[s - 1].isLetter() || text[s - 1] == '.')) s--
        if (s > 0 && text[s - 1].isLetterOrDigit()) return false
        val word = text.substring(s, dot).lowercase()
        if (word in TITLE_ABBR) return true
        if (word !in NUMBER_ABBR) return false
        var n = dot + 1
        while (n < text.length && text[n] == ' ') n++
        return n < text.length && text[n].isDigit()
    }

    // Lab DC-014: "1. Inform the insurer…" at a line start (or right after a colon) is a step number, not a sentence.
    private fun listNumberBefore(text: String, dot: Int): Boolean {
        var s = dot
        while (s > 0 && text[s - 1].isDigit()) s--
        val digits = dot - s
        if (digits !in 1..2) return false
        var p = s - 1
        while (p >= 0 && (text[p] == ' ' || text[p] == '\t')) p--
        if (p >= 0 && text[p] != '\n' && text[p] != ':') return false
        var n = dot + 1
        while (n < text.length && text[n] == ' ') n++
        return n < text.length && n > dot + 1 && text[n].isLetter()
    }

    private fun addTrimmed(text: String, s0: Int, e0: Int, out: MutableList<IntRange>) {
        var s = s0; var e = e0
        while (s < e && text[s].isWhitespace()) s++
        while (e > s && text[e - 1].isWhitespace()) e--
        if (e - s >= 2) out += s until e
    }
}

/** Synonym groups that connect everyday question words to document field labels. */
object Synonyms {
    // Loaded from knowledge/synonyms.json, so an update pack can add groups without a code change.
    private val groups: List<Pair<String, Set<String>>> =
        app.smartconvo.engine.knowledge.Knowledge.bundled.synonyms.map { it.name to it.words.toSet() }

    private val index: Map<String, Set<String>> = buildMap {
        for ((_, words) in groups) {
            val stems = words.map { Text.stem(Text.normalize(it)) }.toSet()
            for (w in stems) put(w, (get(w) ?: emptySet()) + stems)
        }
    }

    fun expand(token: String): Set<String> = (index[token] ?: emptySet()) + token

    /** A readable name for a field the user asked about, used when the field is missing. */
    fun canonicalFor(tokens: Collection<String>): String? {
        for ((name, words) in groups) {
            val stems = words.map { Text.stem(Text.normalize(it)) }
            if (tokens.any { it in stems }) return name
        }
        return null
    }

    val isFieldWord: (String) -> Boolean = { t -> index.containsKey(t) }
}
