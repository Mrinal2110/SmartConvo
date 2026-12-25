package com.folenzo.app.engine.index

/** Dated lines such as a job in a résumé: "Senior Analyst | Google [Aug 2019 – Mar 2023]". */
object Timeline {
    private const val MON = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private const val POINT = "(?:$MON\\.?,?\\s+)?((?:19|20)\\d{2}|['’]\\d{2})"
    private const val NUMERIC_POINT = "(0?[1-9]|1[0-2])[/.](\\d{4})"
    private const val OPEN = "(present|current|now|today|till date|to date|date|ongoing)"

    /** "Jul 2025 – Present", "2015-2016", "Aug 2019 to Mar 2023", "03/2019 – 05/2021", "Apr '16 - Dec '19", "Since Jan 2020". */
    val RANGE = Regex(
        "(?<![\\p{L}\\p{N}/])(?:(?:$POINT|$NUMERIC_POINT)\\s*(?:-|–|—|to|until|till)\\s*(?:$POINT|$NUMERIC_POINT|$OPEN)|since\\s+$POINT)(?![\\p{L}\\p{N}])",
        RegexOption.IGNORE_CASE,
    )

    private const val TRIM = " \t[({|,;:–—-•·\u200b\u200c\u200d\u00a0\ufeff"
    private const val MAX_TITLE_WORDS = 14
    private val WS = Regex("\\s+")

    /** True when a line holds a dated entry, so extractors keep it as its own block. */
    fun isEntryLine(line: String): Boolean {
        val m = RANGE.find(line) ?: return false
        val before = line.substring(0, m.range.first).trim(*TRIM.toCharArray())
        return before.split(WS).count { it.isNotBlank() } <= MAX_TITLE_WORDS
    }
}
