package app.smartconvo.engine.calc

/** Periods written in words or digits: "4 years and 7 months", "five years", "240 days". */
object Durations {
    data class Period(val years: Int, val months: Int, val days: Int) {
        val totalMonths get() = years * 12 + months
        fun describe(): String = listOfNotNull(
            years.takeIf { it > 0 }?.let { "$it year${if (it == 1) "" else "s"}" },
            months.takeIf { it > 0 }?.let { "$it month${if (it == 1) "" else "s"}" },
            days.takeIf { it > 0 }?.let { "$it day${if (it == 1) "" else "s"}" },
        ).joinToString(" ").ifEmpty { "0 days" }
    }

    fun parse(text: String): Period? {
        var y = 0; var m = 0; var d = 0; var found = false
        for (hit in PART.findAll(text.lowercase())) {
            val n = number(hit.groupValues[1]) ?: continue
            found = true
            when (hit.groupValues[2].first()) { 'y' -> y += n; 'm' -> m += n; 'w' -> d += n * 7; else -> d += n }
        }
        return if (found) Period(y + m / 12, m % 12, d) else null
    }

    fun number(w: String): Int? = w.toIntOrNull() ?: WORDS[w] ?: w.split('-', ' ').let { p -> if (p.size == 2) (WORDS[p[0]] ?: return null) + (WORDS[p[1]] ?: return null) else null }

    private val WORDS = mapOf(
        "a" to 1, "an" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9,
        "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15, "sixteen" to 16, "seventeen" to 17,
        "eighteen" to 18, "nineteen" to 19, "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "ninety" to 90,
        "hundred" to 100, "two hundred and forty" to 240,
    )
    private const val NUM = "(\\d+|[a-z]+(?:-[a-z]+)?)"
    private val PART = Regex("\\b$NUM\\s+(years?|yrs?|months?|weeks?|days?)\\b")
}
