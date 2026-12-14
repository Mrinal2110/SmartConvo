package app.smartconvo.engine.doc

/**
 * Main language of a text from the scripts its letters are written in, plus a few very common words for
 * Latin text. Script tags follow ISO 15924 ("Latn", "Deva", "Telu"). Honest about doubt: Latin text
 * that reads like romanised Hindi is "und-Latn", not a guess.
 */
object Language {
    private val SCRIPT_TAGS = mapOf(
        Character.UnicodeScript.LATIN to "Latn", Character.UnicodeScript.DEVANAGARI to "Deva",
        Character.UnicodeScript.TELUGU to "Telu", Character.UnicodeScript.TAMIL to "Taml",
        Character.UnicodeScript.KANNADA to "Knda", Character.UnicodeScript.BENGALI to "Beng",
        Character.UnicodeScript.GUJARATI to "Gujr", Character.UnicodeScript.GURMUKHI to "Guru",
        Character.UnicodeScript.MALAYALAM to "Mlym", Character.UnicodeScript.ORIYA to "Orya",
        Character.UnicodeScript.ARABIC to "Arab", Character.UnicodeScript.CYRILLIC to "Cyrl",
        Character.UnicodeScript.HAN to "Hani", Character.UnicodeScript.GREEK to "Grek",
    )

    /** Scripts with one main Indian language; Devanagari is mostly Hindi (Marathi and Nepali share it). */
    private val SCRIPT_LANGUAGE = mapOf(
        "Deva" to "hi", "Telu" to "te", "Taml" to "ta", "Knda" to "kn", "Beng" to "bn",
        "Gujr" to "gu", "Guru" to "pa", "Mlym" to "ml", "Orya" to "or",
    )

    private val ENGLISH = setOf("the", "and", "of", "to", "in", "is", "for", "on", "with", "by", "this", "that", "be", "are", "or", "as", "at", "from", "your", "you", "will", "an", "a")

    fun of(text: String, sample: Int = 200_000): Pair<String, Map<String, Float>> {
        val counts = HashMap<String, Int>()
        var letters = 0
        val s = if (text.length > sample) text.substring(0, sample) else text
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            if (Character.isLetter(cp)) {
                val tag = SCRIPT_TAGS[Character.UnicodeScript.of(cp)] ?: "Zyyy"
                counts.merge(tag, 1, Int::plus); letters++
            }
            i += Character.charCount(cp)
        }
        if (letters == 0) return "und" to emptyMap()
        val shares = counts.entries.sortedByDescending { it.value }.associate { it.key to it.value.toFloat() / letters }
        val main = shares.keys.first()
        val lang = when {
            main == "Latn" -> latin(s)
            main in SCRIPT_LANGUAGE -> SCRIPT_LANGUAGE.getValue(main)
            else -> "und-$main"
        }
        return lang to shares
    }

    /** Hindi written in Latin letters ("kiraya har mahine ... hai"), common in chats and notes. */
    private val HINGLISH = setOf("hai", "hain", "ka", "ki", "ke", "ko", "mein", "nahi", "aur", "kya", "se", "par", "bhi", "tha", "thi", "kar", "karna", "dena", "har")

    /**
     * Latin text is English unless romanised Hindi's common words outnumber English ones and make up a
     * few percent of the words; then it is Latin text of another language ("und-Latn"). Bills and spec
     * sheets are mostly nouns and figures, so missing function words alone don't make text non-English.
     */
    private fun latin(s: String): String {
        val words = s.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return "und-Latn"
        val en = words.count { it in ENGLISH }; val hi = words.count { it in HINGLISH }
        return if (hi >= en && hi >= words.size * 0.03) "und-Latn" else "en"
    }
}
