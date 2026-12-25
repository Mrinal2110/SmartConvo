package com.folenzo.app.engine.extract

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Turns a spreadsheet cell's stored number into the text a person sees in Excel, using the cell's number
 * format: 45231 with a date format reads "1 Nov 2023", 0.125 with "0.0%" reads "12.5%", 1234.5 with
 * "[$₹-4009]#,##0.00" reads "₹1,234.50". Shared by the .xlsx reader (styles.xml) and the old .xls reader
 * (FORMAT and XF records), which use the same format codes and built-in format numbers.
 *
 * Dates are always written day-month-year with the month as a word ("1 Nov 2023"), whatever order the
 * file used, so a date is never ambiguous (is 03/04 March or April?). Negative numbers get a leading
 * minus sign even when the format shows parentheses, so the calculator reads them as negative.
 * Formats this does not understand (fractions, scientific, text) leave the number as Excel's General would.
 */
object NumberFormats {
    /** Built-in format numbers that are dates or times (ECMA-376 18.8.30, plus the East Asian date ids). */
    private val BUILTIN = mapOf(
        0 to "General", 1 to "0", 2 to "0.00", 3 to "#,##0", 4 to "#,##0.00",
        5 to "#,##0;-#,##0", 6 to "#,##0;-#,##0", 7 to "#,##0.00;-#,##0.00", 8 to "#,##0.00;-#,##0.00",
        9 to "0%", 10 to "0.00%", 11 to "0.00E+00", 12 to "# ?/?", 13 to "# ??/??",
        14 to "d-mmm-yyyy", 15 to "d-mmm-yy", 16 to "d-mmm", 17 to "mmm-yy",
        18 to "h:mm AM/PM", 19 to "h:mm:ss AM/PM", 20 to "h:mm", 21 to "h:mm:ss", 22 to "d-mmm-yyyy h:mm",
        37 to "#,##0;-#,##0", 38 to "#,##0;-#,##0", 39 to "#,##0.00;-#,##0.00", 40 to "#,##0.00;-#,##0.00",
        41 to "#,##0;-#,##0", 42 to "#,##0;-#,##0", 43 to "#,##0.00;-#,##0.00", 44 to "#,##0.00;-#,##0.00",
        45 to "mm:ss", 46 to "[h]:mm:ss", 47 to "mm:ss.0", 48 to "##0.0E+0", 49 to "@",
    ) + (27..36).associateWith { "d-mmm-yyyy" } + (50..58).associateWith { "d-mmm-yyyy" }

    /** The format code for a number format id when the file gave no custom code for it. */
    fun builtin(id: Int): String? = BUILTIN[id]

    /**
     * [raw] is the stored number as text ("45231", "0.125"). [code] is the format code, or null for General.
     * [date1904] is the workbook's 1904 date system flag (old Mac files).
     */
    fun format(raw: String, code: String?, date1904: Boolean = false): String {
        val v = raw.trim().toDoubleOrNull() ?: return raw
        if (v.isNaN() || v.isInfinite()) return raw
        if (code == null || code.isBlank() || code.equals("General", ignoreCase = true)) return general(v)
        val sections = splitSections(code)
        val section = when {
            v < 0 && sections.size >= 2 && sections[1].isNotBlank() -> sections[1]
            v == 0.0 && sections.size >= 3 && sections[2].isNotBlank() -> sections[2]
            else -> sections[0]
        }
        return try { formatSection(v, section, date1904) ?: general(v) } catch (e: Exception) { general(v) }
    }

    /** Excel's General: whole numbers without ".0", others to at most 10 decimals with float noise removed. */
    fun general(v: Double): String {
        if (v == Math.rint(v) && kotlin.math.abs(v) < 1e15) return v.toLong().toString()
        val bd = BigDecimal(v).round(java.math.MathContext(15)).setScale(10, RoundingMode.HALF_UP).stripTrailingZeros()
        return bd.toPlainString()
    }

    private fun splitSections(code: String): List<String> {
        val out = mutableListOf<String>(); val sb = StringBuilder(); var quoted = false; var i = 0
        while (i < code.length) {
            val c = code[i]
            when {
                c == '"' -> { quoted = !quoted; sb.append(c) }
                c == '\\' && i + 1 < code.length -> { sb.append(c).append(code[i + 1]); i++ }
                c == ';' && !quoted -> { out += sb.toString(); sb.clear() }
                else -> sb.append(c)
            }
            i++
        }
        out += sb.toString()
        return out
    }

    private sealed interface Tok
    private data class Lit(val s: String) : Tok
    private data class Code(val s: String) : Tok

    /** Splits a section into literal text (quoted, escaped, currency) and format characters. */
    private fun tokens(section: String): Pair<List<Tok>, List<String>> {
        val out = mutableListOf<Tok>(); val brackets = mutableListOf<String>(); var i = 0
        while (i < section.length) {
            val c = section[i]
            when {
                c == '"' -> { val end = section.indexOf('"', i + 1).let { if (it < 0) section.length else it }; out += Lit(section.substring(i + 1, end)); i = end }
                c == '\\' && i + 1 < section.length -> { out += Lit(section[i + 1].toString()); i++ }
                c == '_' && i + 1 < section.length -> { out += Lit(" "); i++ }   // padding as wide as the next char
                c == '*' && i + 1 < section.length -> i++                         // fill character
                c == '[' -> {
                    val end = section.indexOf(']', i + 1).let { if (it < 0) section.length else it }
                    val inner = section.substring(i + 1, end)
                    brackets += inner
                    when {
                        inner.startsWith("$") -> inner.substring(1).substringBefore('-').takeIf { it.isNotEmpty() }?.let { out += Lit(it) }
                        inner.lowercase().matches(Regex("h+|m+|s+")) -> out += Code("[" + inner.lowercase() + "]")
                        else -> Unit // colours, conditions
                    }
                    i = end
                }
                c in "$€£₹¥+-() " -> out += Lit(c.toString())
                else -> out += Code(c.toString())
            }
            i++
        }
        return out to brackets
    }

    private fun formatSection(v: Double, section: String, date1904: Boolean): String? {
        val (toks, brackets) = tokens(section)
        // Literal text becomes a space so "d-mmm-yy h:mm" keeps its parts apart.
        val codeText = toks.joinToString("") { if (it is Code) it.s else " " }
        val lower = codeText.lowercase()
        if (lower.trim() == "@") return general(v)
        if (lower.contains("general")) return general(v)
        if (isDateTime(lower)) return dateTime(v, lower, date1904)
        if (Regex("[eE][+-]").containsMatchIn(section)) return null
        if ('?' in lower && '/' in lower) return null
        return number(v, toks, brackets)
    }

    private fun isDateTime(lower: String): Boolean {
        val stripped = lower.replace(Regex("\\[(h+|m+|s+)]"), "h")
        return stripped.any { it in "dyhs" } || (stripped.contains('m') && !stripped.contains('0') && !stripped.contains('#'))
    }

    private val MONTH = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
    private val MONTH_ONLY = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)

    /** A spreadsheet date serial to a date and time (1900 system, with Excel's fake 29 Feb 1900; or 1904). */
    fun serialToDateTime(v: Double, date1904: Boolean): LocalDateTime? {
        if (v < 0 || v > 2_958_465) return null
        var days = kotlin.math.floor(v).toLong()
        val base = if (date1904) LocalDate.of(1904, 1, 1) else LocalDate.of(1899, 12, 31)
        if (!date1904 && days >= 60) days -= 1 // serial 60 is the 29 Feb 1900 that never was
        val secs = Math.round((v - kotlin.math.floor(v)) * 86_400.0)
        return base.plusDays(days).atStartOfDay().plusSeconds(secs)
    }

    private fun dateTime(v: Double, lower: String, date1904: Boolean): String? {
        // Elapsed time ([h]:mm) is a duration, not a clock time.
        if (Regex("\\[(h+|m+|s+)]").containsMatchIn(lower)) {
            val totalSec = Math.round(v * 86_400.0)
            val h = totalSec / 3600; val m = (totalSec % 3600) / 60; val s = totalSec % 60
            return if (lower.contains('s')) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(h, m)
        }
        val dt = serialToDateTime(v, date1904) ?: return null
        val ampm = lower.contains("am/pm") || lower.contains("a/p")
        val runs = Regex("[a-z]+").findAll(lower.replace("am/pm", " ").replace("a/p", " ")).map { it.value }.toList()
        // An "m" run is minutes when it follows an hour or comes before seconds; otherwise it is the month.
        val hasMonth = runs.indices.any { i -> runs[i][0] == 'm' && !(runs.getOrNull(i - 1)?.startsWith("h") == true || runs.getOrNull(i + 1)?.startsWith("s") == true) }
        val hasDay = runs.any { it[0] == 'd' }
        val hasYear = runs.any { it[0] == 'y' }
        val hasTime = runs.any { it[0] == 'h' || it[0] == 's' }
        val date = when {
            hasDay -> dt.format(MONTH)
            hasYear || hasMonth -> dt.format(MONTH_ONLY)
            else -> null
        }
        val time = if (hasTime) {
            val hours = runs.any { it[0] == 'h' }
            val secs = runs.any { it[0] == 's' }
            val pattern = when {
                !hours -> "mm:ss"
                ampm -> "h:mm" + (if (secs) ":ss" else "") + " a"
                else -> "HH:mm" + (if (secs) ":ss" else "")
            }
            dt.format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))
        } else null
        return listOfNotNull(date, time).joinToString(" ").ifEmpty { null }
    }

    private fun number(v: Double, toks: List<Tok>, brackets: List<String>): String {
        fun code(i: Int) = (toks[i] as? Code)?.s ?: ""
        val digits = toks.indices.filter { code(it).length == 1 && code(it)[0] in "0#?" }
        if (digits.isEmpty()) return general(v)
        val first = digits.first(); val last = digits.last()
        val pattern = (first..last).joinToString("") { code(it) }
        // Commas right after the last digit placeholder scale by a thousand each ("#,##0," shows thousands).
        var scale = 0; var j = last + 1
        while (j < toks.size && code(j) == ",") { scale++; j++ }
        val percents = toks.indices.count { code(it) == "%" }
        var x = kotlin.math.abs(v) * Math.pow(100.0, percents.toDouble()) / Math.pow(1000.0, scale.toDouble())
        val intPart = pattern.substringBefore('.')
        val decPart = if ('.' in pattern) pattern.substringAfter('.') else ""
        val minDec = decPart.count { it == '0' }
        val maxDec = decPart.count { it in "0#?" }
        val minInt = intPart.count { it == '0' }
        val s = BigDecimal(x).setScale(maxDec, RoundingMode.HALF_UP).toPlainString()
        var ip = s.substringBefore('.')
        val dp = (if ('.' in s) s.substringAfter('.') else "").trimEnd('0').padEnd(minDec, '0')
        if (ip == "0" && minInt == 0) ip = ""
        ip = ip.padStart(minInt, '0')
        fun outside(r: IntRange) = r.joinToString("") { i -> when (val t = toks[i]) { is Lit -> t.s; is Code -> if (t.s == "%") "%" else "" } }
        val prefix = outside(0 until first).replace("(", "").replace(")", "")
        val suffix = outside(j until toks.size).replace("(", "").replace(")", "")
        val indian = (prefix + suffix).let { it.contains('₹') || it.contains("Rs") } ||
            brackets.any { it.startsWith("$") && it.substringAfter('-', "").lowercase() in INDIAN_LCIDS }
        if (intPart.contains(',') && ip.isNotEmpty()) ip = group(ip, indian)
        val body = ip.ifEmpty { "0" } + (if (dp.isNotEmpty()) ".$dp" else "")
        val text = (prefix + body + suffix).replace(Regex("\\s+"), " ").trim()
        return if (v < 0 && body.any { it in '1'..'9' }) "-$text" else text
    }

    /** Locale ids of Indian languages (en-IN, hi-IN, ...): lakh and crore grouping (12,34,567). */
    private val INDIAN_LCIDS = setOf("4009", "439", "44a", "449", "44e", "447", "445", "446", "44b", "44c", "448", "44d", "457")

    private fun group(digits: String, indian: Boolean): String {
        if (digits.length <= 3) return digits
        if (!indian) return digits.reversed().chunked(3).joinToString(",").reversed()
        val last3 = digits.takeLast(3)
        val rest = digits.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
        return "$rest,$last3"
    }
}
