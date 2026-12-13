package app.smartconvo.engine.calc

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Outcome
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Built-in arithmetic for clear calculation questions: "what is 2,500 x 12", "18% of 45000",
 * "calculate (1200 + 800) / 4". It only fires when the question is plain arithmetic, so
 * "rent per month" or "how much per week" stay document lookups.
 */
object Calculator {

    fun answer(question: String): AnswerRecord? {
        Equations.answer(question)?.let { return it }
        Units.answer(question)?.let { return it }
        Formulas.answer(question)?.let { return it }
        val expr = expression(question) ?: return null
        val value = try { Parser(expr).parse() } catch (_: ArithmeticException) { return failed() } catch (_: IllegalArgumentException) { return null }
        // Typed fractions ("3/4 - 1/8") get a fraction back, with its decimal: 5/8 (0.625).
        val shown = if (FRACTION.containsMatchIn(question) && !value.isInteger) {
            if (value.terminates) "${value.fraction()} (${exact(value)})" else "${value.fraction()} (about ${format(value.toBigDecimal())})"
        } else format(value.toBigDecimal())
        val working = "${pretty(expr)} = $shown"
        return AnswerRecord(Outcome.ANSWERED, "$shown.", spoken(shown), calculation = listOf(working))
    }

    /** Exact when the decimal ends within 4 places (0.625), otherwise 2 places; thousands grouped. */
    fun exact(v: Rational): String {
        val bd = v.toBigDecimal()
        val t = bd.stripTrailingZeros()
        return if (v.terminates && t.scale() <= 4) group(if (t.scale() < 0) t.setScale(0).toPlainString() else t.toPlainString()) else format(bd)
    }

    fun spokenNumber(s: String) = spoken(s)

    private fun group(plain: String): String {
        val (int, frac) = plain.split('.').let { it[0] to it.getOrNull(1) }
        val neg = int.startsWith("-")
        val grouped = int.trimStart('-').reversed().chunked(3).joinToString(",").reversed()
        return (if (neg) "-" else "") + grouped + (frac?.let { ".$it" } ?: "")
    }

    /** The arithmetic part of [q], with words turned into operators, or null when it is not a sum. */
    internal fun expression(q: String): String? {
        var s = q.lowercase().trim().trimEnd('?', '.', '!', ' ')
        // "98450-12345" or "12/03/2024" typed as such are a phone number or a date, not a subtraction or division.
        if (DATE_LIKE.containsMatchIn(s) || PHONE_LIKE.containsMatchIn(s)) return null
        s = LEAD.replace(s, "").trim()
        if (s.isEmpty()) return null
        // "18% of 45000" and "18 percent of 45000"
        s = s.replace(Regex("(\\d[\\d,]*(?:\\.\\d+)?)\\s*(?:%|percent|per cent)\\s+of\\s+"), "($1/100)*")
        // "2/3 of 900"
        s = s.replace(Regex("(?<![\\d.])(\\d+\\s*/\\s*\\d+)\\s+of\\s+"), "($1)*")
        s = s.replace(Regex("(?:rs\\.?|inr|₹|\\$|usd)\\s*"), "")
        for ((w, op) in WORD_OPS) s = s.replace(Regex("\\b$w\\b"), " $op ")
        s = s.replace(Regex("(?<=\\d)\\s*[x×]\\s*(?=[\\d(])"), "*").replace('÷', '/').replace(Regex("(?<=\\d),(?=\\d{2,3}\\b)"), "")
        s = s.replace(Regex("\\s+"), "")
        if (!ONLY_MATH.matches(s) || !s.any { it in "+-*/^" } || !s.any { it.isDigit() }) return null
        return s
    }

    private fun failed() = AnswerRecord(Outcome.MISSING, "That sum can't be worked out (it divides by zero).", "That sum can't be worked out.")

    fun format(v: BigDecimal): String {
        val r = v.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
        val plain = r.toPlainString()
        val (int, frac) = plain.split('.').let { it[0] to it.getOrNull(1) }
        val neg = int.startsWith("-")
        val digits = int.trimStart('-')
        val grouped = digits.reversed().chunked(3).joinToString(",").reversed()
        return (if (neg) "-" else "") + grouped + (frac?.let { ".$it" } ?: "")
    }

    private fun pretty(e: String) = e.replace("*", " × ").replace("/", " ÷ ").replace("+", " + ").replace(Regex("(?<=[\\d)])-"), " − ").replace("^", " ^ ")
    private fun spoken(s: String) = s.replace(",", "")

    private val LEAD = Regex("^(?:(?:can you |please |pls )?(?:calculate|compute|work out|what(?:'s| is)|how much is|tell me|solve|find)\\s+)+|^=\\s*")
    private val WORD_OPS = listOf("plus" to "+", "added to" to "+", "minus" to "-", "less" to "-", "times" to "*", "multiplied by" to "*", "into" to "*", "divided by" to "/", "over" to "/", "to the power of" to "^", "squared" to "^2")
    private val FRACTION = Regex("(?<![\\d.)])\\d+\\s*/\\s*\\d+(?![\\d.])")
    private val DATE_LIKE = Regex("\\b\\d{1,4}[/-]\\d{1,2}[/-]\\d{1,4}\\b")
    private val PHONE_LIKE = Regex("(?:^|\\s)\\+?\\d{3,6}-\\d{4,8}(?:$|\\s)")
    private val ONLY_MATH = Regex("[0-9.+\\-*/^()]+")

    /** Small recursive-descent parser: + - * / ^, unary minus, brackets. Exact fractions throughout. */
    private class Parser(val s: String) {
        var i = 0
        fun parse(): Rational { val v = sum(); require(i == s.length); return v }
        fun sum(): Rational { var v = product(); while (i < s.length && s[i] in "+-") { val op = s[i++]; val r = product(); v = if (op == '+') v + r else v - r }; return v }
        fun product(): Rational { var v = power(); while (i < s.length && s[i] in "*/") { val op = s[i++]; val r = power(); v = if (op == '*') v * r else v / r }; return v }
        fun power(): Rational { val b = unary(); if (i < s.length && s[i] == '^') { i++; val e = power(); require(e.isInteger && e.num.abs() <= java.math.BigInteger.valueOf(64)); return b.pow(e.num.toInt()) }; return b }
        fun unary(): Rational { if (i < s.length && s[i] == '-') { i++; return -unary() }; if (i < s.length && s[i] == '+') { i++; return unary() }; return atom() }
        fun atom(): Rational {
            require(i < s.length)
            if (s[i] == '(') { i++; val v = sum(); require(i < s.length && s[i] == ')'); i++; return v }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            require(i > start)
            return Rational.parse(s.substring(start, i))
        }
    }
}
