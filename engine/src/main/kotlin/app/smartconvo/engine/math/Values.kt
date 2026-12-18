package app.smartconvo.engine.math

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** A number with an optional unit and period, parsed from source text. */
data class Quantity(val amount: BigDecimal, val unit: String?, val period: String?, val raw: String) {
    fun display(value: BigDecimal = amount): String = buildString {
        append(Numbers.plain(value))
        unit?.let {
            val u = if (value.compareTo(BigDecimal.ONE) == 0 && it.endsWith("s") && it.length > 2) it.dropLast(1) else it
            if (u.startsWith("°") || u == "%") append(u.let { x -> if (x == "%") x else " $x" }) else append(" ").append(u)
        }
    }
}

/** A closed or open numeric range from the source, e.g. "5–45 °C" or "up to 120 kg". */
data class Range(val min: BigDecimal?, val max: BigDecimal?, val unit: String?, val raw: String, val inclusive: Boolean = true)

object Numbers {
    fun plain(v: BigDecimal): String = v.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString()

    // Lab N1: Indian grouping ("1,50,000", "45,00,000") is one number, not "1" and "50,000".
    private const val NUM = "(\\d{1,2}(?:,\\d{2})+,\\d{3}(?:\\.\\d+)?|\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?)"
    private const val UNIT = "(°\\s?[CF]|degrees?\\s+(?:celsius|fahrenheit|c|f)|%|percent|calendar\\s+months?|days?|weeks?|months?|years?|hours?|hrs?|minutes?|mins?|kg|kilograms?|grams?|g|km|cm|mm|m|litres?|liters?|l|ml|volts?|v|watts?|w|kw|amps?|a|mah|rs\\.?|inr|₹)?"
    val QUANTITY = Regex("(?<![\\w.])$NUM\\s*$UNIT(?![\\p{L}])", RegexOption.IGNORE_CASE)
    private val RANGE = Regex("$NUM\\s*$UNIT\\s*(?:-|–|—|to|and)\\s*$NUM\\s*$UNIT", RegexOption.IGNORE_CASE)
    private val UPPER = Regex("(?:up to|maximum(?: of)?|max\\.?|not (?:to )?exceed(?:ing)?|no more than|at most|below|under|less than)\\s*$NUM\\s*$UNIT", RegexOption.IGNORE_CASE)
    private val LOWER = Regex("(?:at least|minimum(?: of)?|min\\.?|no less than|above|over|more than)\\s*$NUM\\s*$UNIT", RegexOption.IGNORE_CASE)
    private val PERIOD = Regex("\\b(?:per|a|each|every)\\s+(year|month|week|day|annum)\\b|\\b(annual|annually|yearly|monthly|weekly|daily)\\b", RegexOption.IGNORE_CASE)

    fun parseNumber(s: String): BigDecimal = BigDecimal(s.replace(",", ""))

    fun normalizeUnit(u: String?): String? {
        if (u.isNullOrBlank()) return null
        val l = u.lowercase().replace(Regex("\\s+"), " ").trim()
        return when {
            l.startsWith("°") -> "°" + l.last().uppercaseChar()
            l.startsWith("degree") -> if (l.endsWith("f") || l.contains("fahrenheit")) "°F" else "°C"
            l == "%" || l == "percent" -> "%"
            l.startsWith("calendar month") || l.startsWith("month") -> "months"
            l.startsWith("day") -> "days"
            l.startsWith("week") -> "weeks"
            l.startsWith("year") -> "years"
            l.startsWith("hour") || l.startsWith("hr") -> "hours"
            l.startsWith("min") -> "minutes"
            l == "kg" || l.startsWith("kilogram") -> "kg"
            l == "g" || l.startsWith("gram") -> "g"
            l.startsWith("litre") || l.startsWith("liter") || l == "l" -> "L"
            l.startsWith("volt") || l == "v" -> "V"
            l.startsWith("watt") || l == "w" -> "W"
            l.startsWith("amp") || l == "a" -> "A"
            l.startsWith("rs") || l == "inr" || l == "₹" -> "₹"
            else -> l
        }
    }

    fun periodOf(text: String): String? = PERIOD.find(text)?.let { m ->
        when ((m.groups[1]?.value ?: m.groups[2]!!.value).lowercase()) {
            "year", "annum", "annual", "annually", "yearly" -> "year"
            "month", "monthly" -> "month"
            "week", "weekly" -> "week"
            "day", "daily" -> "day"
            else -> null
        }
    }

    fun quantities(text: String): List<Quantity> = QUANTITY.findAll(text).map {
        Quantity(parseNumber(it.groupValues[1]), normalizeUnit(it.groupValues[2]), periodOf(text), it.value.trim())
    }.toList()

    fun firstQuantity(text: String): Quantity? = quantities(text).firstOrNull()

    fun ranges(text: String): List<Range> {
        val out = mutableListOf<Range>()
        RANGE.findAll(text).forEach { m ->
            val u = normalizeUnit(m.groupValues[4]) ?: normalizeUnit(m.groupValues[2])
            val u1 = normalizeUnit(m.groupValues[2])
            if (u1 != null && u != null && u1 != u) return@forEach
            val a = parseNumber(m.groupValues[1]); val b = parseNumber(m.groupValues[3])
            if (a <= b) out += Range(a, b, u, m.value.trim())
        }
        UPPER.findAll(text).forEach { m ->
            val strict = m.value.lowercase().let { it.startsWith("below") || it.startsWith("under") || it.startsWith("less") }
            out += Range(null, parseNumber(m.groupValues[1]), normalizeUnit(m.groupValues[2]), m.value.trim(), !strict)
        }
        LOWER.findAll(text).forEach { m ->
            val strict = m.value.lowercase().let { it.startsWith("above") || it.startsWith("over") || it.startsWith("more") }
            out += Range(parseNumber(m.groupValues[1]), null, normalizeUnit(m.groupValues[2]), m.value.trim(), !strict)
        }
        return out
    }

    fun divide(a: BigDecimal, b: BigDecimal): Pair<BigDecimal, Boolean> {
        require(b.signum() != 0) { "division by zero" }
        return try {
            a.divide(b) to false
        } catch (e: ArithmeticException) {
            a.divide(b, 2, RoundingMode.HALF_UP) to true
        }
    }
}

sealed class ParsedDate {
    data class Exact(val date: LocalDate, val raw: String) : ParsedDate()
    data class Ambiguous(val options: List<LocalDate>, val raw: String) : ParsedDate()
}

object Dates {
    private val MONTHS = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "sept" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
    )
    private const val MON = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private val DMY = Regex("\\b(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?$MON\\.?,?\\s+(\\d{4})\\b", RegexOption.IGNORE_CASE)
    private val MDY = Regex("\\b$MON\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?,?\\s+(\\d{4})\\b", RegexOption.IGNORE_CASE)
    private val ISO = Regex("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b")
    private val NUMERIC = Regex("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4})\\b")
    private val DISPLAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)

    fun display(d: LocalDate): String = DISPLAY.format(d)

    fun find(text: String): ParsedDate? {
        DMY.find(text)?.let { m -> return safe(m.groupValues[3].toInt(), month(m.groupValues[2]), m.groupValues[1].toInt(), m.value) }
        MDY.find(text)?.let { m -> return safe(m.groupValues[3].toInt(), month(m.groupValues[1]), m.groupValues[2].toInt(), m.value) }
        ISO.find(text)?.let { m -> return safe(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt(), m.value) }
        NUMERIC.find(text)?.let { m ->
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt(); val y = m.groupValues[3].toInt()
            val dmy = runCatching { LocalDate.of(y, b, a) }.getOrNull()
            val mdy = runCatching { LocalDate.of(y, a, b) }.getOrNull()
            return when {
                dmy != null && mdy != null && dmy != mdy -> ParsedDate.Ambiguous(listOf(dmy, mdy), m.value)
                dmy != null -> ParsedDate.Exact(dmy, m.value)
                mdy != null -> ParsedDate.Exact(mdy, m.value)
                else -> null
            }
        }
        return null
    }

    private fun month(s: String) = MONTHS[s.lowercase().take(3).let { if (it == "sep") "sep" else it }]!!

    private fun safe(y: Int, m: Int, d: Int, raw: String): ParsedDate? =
        runCatching { ParsedDate.Exact(LocalDate.of(y, m, d), raw) }.getOrNull()

    /** Completed years between [from] and [to] (age / tenure rule). */
    fun completedYears(from: LocalDate, to: LocalDate): Long = ChronoUnit.YEARS.between(from, to)

    /** Calendar arithmetic; month addition clamps to the last valid day of the month. */
    fun add(d: LocalDate, amount: Long, unit: String): LocalDate = when (unit) {
        "days" -> d.plusDays(amount)
        "weeks" -> d.plusWeeks(amount)
        "months" -> d.plusMonths(amount)
        "years" -> d.plusYears(amount)
        else -> throw IllegalArgumentException("unsupported unit $unit")
    }
}

object Spelling {
    private val DIGITS = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine")
    private val SYMBOLS = mapOf(
        '-' to "hyphen", '–' to "en dash", '—' to "em dash", '/' to "slash", '\\' to "backslash", '.' to "dot",
        '_' to "underscore", ' ' to "space", '#' to "hash", ':' to "colon", '+' to "plus", '@' to "at", '&' to "and",
    )

    /** Spoken spelling, e.g. "AB-00924" -> "A, B, hyphen, zero, zero, nine, two, four". */
    fun spell(value: String, explicitCase: Boolean = false): String = value.map { c ->
        when {
            c.isDigit() && c.code < 128 -> DIGITS[c - '0']
            c.isLetter() && explicitCase && c.isLowerCase() -> "lowercase ${c}"
            c.isLetter() && explicitCase && c.isUpperCase() -> "capital $c"
            c.isLetter() -> c.uppercaseChar().toString()
            else -> SYMBOLS[c] ?: "symbol U+%04X".format(c.code)
        }
    }.joinToString(", ")

    fun isIdentifier(value: String, label: String? = null): Boolean {
        val v = value.trim()
        if (v.isEmpty() || v.length > 40) return false
        if (Dates.find(v) != null) return false
        val labelSays = label != null && Regex("\\b(id|serial|sku|code|ref|reference|number|no|part|account|invoice|order|licen[cs]e)\\b", RegexOption.IGNORE_CASE).containsMatchIn(label)
        val shape = !v.contains(' ') && v.any { it.isDigit() } && (v.any { it.isLetter() } || v.any { it in "-–/_." } || v.startsWith("0"))
        return shape || (labelSays && !v.contains(' ') && v.any { it.isLetterOrDigit() })
    }
}


/**
 * Lab N2: the one place that reads amounts, percentages and Indian number words from source text.
 * The raw text and its offsets are kept, so a citation always quotes the document as written.
 */
object ValueText {
    enum class Kind { MONEY, PERCENT, NUMBER }
    data class Value(val kind: Kind, val amount: java.math.BigDecimal, val currency: String?, val raw: String, val range: IntRange)

    private const val NUM = "(\\d{1,2}(?:,\\d{2})+,\\d{3}(?:\\.\\d+)?|\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?)"
    private const val CUR = "(₹|rs\\.?|inr|rupees?)"
    private const val SCALE = "(lakhs?|lacs?|crores?|cr\\b|l\\b|k\\b)?"
    private val MONEY_PRE = Regex("(?<![\\p{L}])$CUR\\s?$NUM\\s?$SCALE(?:\\s?/-)?", RegexOption.IGNORE_CASE)
    private val MONEY_POST = Regex("(?<![\\d.,])$NUM\\s?$SCALE\\s?(rupees|inr)\\b", RegexOption.IGNORE_CASE)
    private val PERCENT = Regex("(?<![\\d.,])$NUM\\s?(%|percent|per cent)", RegexOption.IGNORE_CASE)
    private val NUMBER = Regex("(?<![\\d.,\\p{L}])$NUM\\s?$SCALE(?![\\d])", RegexOption.IGNORE_CASE)

    private fun scaled(n: String, scale: String?): java.math.BigDecimal {
        val v = java.math.BigDecimal(n.replace(",", ""))
        return when (scale?.lowercase()?.trimEnd('s')) {
            "lakh", "lac", "l" -> v.multiply(java.math.BigDecimal(100000))
            "crore", "cr" -> v.multiply(java.math.BigDecimal(10000000))
            "k" -> v.multiply(java.math.BigDecimal(1000))
            else -> v
        }.stripTrailingZeros()
    }

    /** Every value in [text], money first; a span is read once, by the most specific reading. */
    fun values(text: String): List<Value> {
        val out = mutableListOf<Value>()
        fun free(r: IntRange) = out.none { it.range.first <= r.last && r.first <= it.range.last }
        for (m in MONEY_PRE.findAll(text)) if (free(m.range)) out += Value(Kind.MONEY, scaled(m.groupValues[2], m.groupValues[3].ifBlank { null }), "INR", m.value.trim(), m.range)
        for (m in MONEY_POST.findAll(text)) if (free(m.range)) out += Value(Kind.MONEY, scaled(m.groupValues[1], m.groupValues[2].ifBlank { null }), "INR", m.value.trim(), m.range)
        for (m in PERCENT.findAll(text)) if (free(m.range)) out += Value(Kind.PERCENT, scaled(m.groupValues[1], null), null, m.value.trim(), m.range)
        for (m in NUMBER.findAll(text)) if (free(m.range)) out += Value(Kind.NUMBER, scaled(m.groupValues[1], m.groupValues[2].ifBlank { null }), null, m.value.trim(), m.range)
        return out.sortedBy { it.range.first }
    }

    /** True when every number stated in [claim] is a value of the same amount (and kind, when both say) in [source]. */
    private val LEADER_DOTS = Regex("[.…]{2,}|…")

    fun supported(claim: String, source: String): Boolean {
        // Plain numbers (years, counts, IDs) are left to the character check; this one owns money and percentages.
        val want = values(claim).filter { it.kind != Kind.NUMBER }
        if (want.isEmpty()) return true
        // Dotted leaders ("Exam 1 ........30%") are spacing, not decimal points.
        val have = values(source.replace(LEADER_DOTS, " "))
        return want.all { w -> have.any { h -> h.amount.compareTo(w.amount) == 0 && (w.kind == Kind.NUMBER || h.kind == Kind.NUMBER || w.kind == h.kind) } }
    }
}
