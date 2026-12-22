package app.smartconvo.engine.math

import java.time.LocalDate

/**
 * Every full date in a text, in the forms papers print them: "04-11-2026", "18/03/18", "2026.05.01", "14/MAY/2017", "3rd Oct 2026",
 * "5th day of June, 2026", "June 5, 2026", "28-Nov-2026". Day before month unless the text itself shows otherwise.
 */
object DateFinder {
    class Found(val date: LocalDate, val range: IntRange, /** Both day-first and month-first are possible. */ val unsure: Boolean = false)

    private const val MON = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private const val S = "[\\s\\u00a0]"
    private val NUMERIC = Regex("(?<![\\d/.:-])(\\d{1,2})$S?([-/.])$S?(\\d{1,2})$S?\\2$S?(\\d{4}|\\d{2})(?!\\d|[-/.]\\d|$S?%)")
    private val YEAR_FIRST = Regex("(?<![\\d/.-])((?:19|20)\\d{2})([-/.])(\\d{1,2})\\2(\\d{1,2})(?!\\d|[-/.]\\d)")
    private val DAY_MONTH = Regex("(?i)(?<![\\d/.-])(\\d{1,2})$S*(?:st|nd|rd|th)?$S*(?:day$S+)?(?:of$S+)?[-/.,]?$S*$MON\\b\\.?$S*[-/.,'’]?$S*((?:19|20)\\d{2}|\\d{2})(?!\\d|:\\d|$S?(?:am|pm|hrs)\\b)")
    private val MONTH_DAY = Regex("(?i)\\b$MON\\.?$S*[-/.]?$S*(\\d{1,2})(?:st|nd|rd|th)?$S*[-/.,]?$S*((?:19|20)\\d{2})(?!\\d)")
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    fun all(text: String, monthFirst: Boolean = false): List<Found> {
        if (text.none(Char::isDigit)) return emptyList()
        val out = mutableListOf<Found>()
        fun add(y: Int, m: Int, d: Int, r: IntRange, unsure: Boolean = false) {
            if (out.any { it.range.first <= r.last && r.first <= it.range.last }) return
            runCatching { LocalDate.of(y, m, d) }.getOrNull()?.let { out += Found(it, r, unsure) }
        }
        for (m in YEAR_FIRST.findAll(text)) add(m.groupValues[1].toInt(), m.groupValues[3].toInt(), m.groupValues[4].toInt(), m.range)
        for (m in DAY_MONTH.findAll(text)) add(year(m.groupValues[3]), month(m.groupValues[2]), m.groupValues[1].toInt(), m.range)
        for (m in MONTH_DAY.findAll(text)) add(m.groupValues[3].toInt(), month(m.groupValues[1]), m.groupValues[2].toInt(), m.range)
        for (m in NUMERIC.findAll(text)) {
            val a = m.groupValues[1].toInt(); val b = m.groupValues[3].toInt()
            // "1.5.20" is as likely a clause or version number as a date.
            if (m.groupValues[2] == "." && m.groupValues[4].length == 2 && m.groupValues[1].length == 1) continue
            val y = year(m.groupValues[4])
            if (y !in 1900..2100) continue
            if (monthFirst && a <= 12 || b > 12) add(y, a, b, m.range, a <= 12 && b <= 12 && a != b) else add(y, b, a, m.range, a <= 12 && b <= 12 && a != b)
        }
        return out.sortedBy { it.range.first }
    }

    /** A paper that prints "10/23/2026" writes the month first in all its dates. */
    fun monthFirst(texts: Sequence<String>): Boolean {
        var first = 0; var second = 0
        for (t in texts) for (m in NUMERIC.findAll(t)) { if (m.groupValues[1].toInt() in 13..31) second++; if (m.groupValues[3].toInt() in 13..31) first++ }
        return first > 0 && second == 0
    }

    private fun month(s: String) = MONTHS.indexOf(s.lowercase().take(3)) + 1
    /** "18" is 2018 and "91" is 1991. */
    private fun year(s: String) = s.toInt().let { if (s.length > 2) it else if (it <= 60) 2000 + it else 1900 + it }
}
