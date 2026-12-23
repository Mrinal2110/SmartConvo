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
}
