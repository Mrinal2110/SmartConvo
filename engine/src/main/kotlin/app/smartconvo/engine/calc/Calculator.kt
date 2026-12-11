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
        val expr = expression(question) ?: return null
        val value = try { Parser(expr).parse() } catch (_: ArithmeticException) { return failed() } catch (_: IllegalArgumentException) { return null }
        val shown = format(value)
        val working = "${pretty(expr)} = $shown"
        return AnswerRecord(Outcome.ANSWERED, "$shown.", spoken(shown), calculation = listOf(working))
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
    private val DATE_LIKE = Regex("\\b\\d{1,4}[/-]\\d{1,2}[/-]\\d{1,4}\\b")
    private val PHONE_LIKE = Regex("(?:^|\\s)\\+?\\d{3,6}-\\d{4,8}(?:$|\\s)")
    private val ONLY_MATH = Regex("[0-9.+\\-*/^()]+")

    /** Small recursive-descent parser: + - * / ^, unary minus, brackets. Exact decimals. */
    private class Parser(val s: String) {
        var i = 0
        val mc = MathContext(20)
        fun parse(): BigDecimal { val v = sum(); require(i == s.length); return v }
        fun sum(): BigDecimal { var v = product(); while (i < s.length && s[i] in "+-") { val op = s[i++]; val r = product(); v = if (op == '+') v.add(r) else v.subtract(r) }; return v }
        fun product(): BigDecimal { var v = power(); while (i < s.length && s[i] in "*/") { val op = s[i++]; val r = power(); v = if (op == '*') v.multiply(r) else { if (r.signum() == 0) throw ArithmeticException(); v.divide(r, mc) } }; return v }
        fun power(): BigDecimal { val b = unary(); if (i < s.length && s[i] == '^') { i++; val e = power(); require(e.stripTrailingZeros().scale() <= 0 && e.abs() <= BigDecimal(64)); return if (e.signum() >= 0) b.pow(e.toInt(), mc) else BigDecimal.ONE.divide(b.pow(-e.toInt(), mc), mc) }; return b }
        fun unary(): BigDecimal { if (i < s.length && s[i] == '-') { i++; return unary().negate() }; if (i < s.length && s[i] == '+') { i++; return unary() }; return atom() }
        fun atom(): BigDecimal {
            require(i < s.length)
            if (s[i] == '(') { i++; val v = sum(); require(i < s.length && s[i] == ')'); i++; return v }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            require(i > start)
            return BigDecimal(s.substring(start, i))
        }
    }
}
