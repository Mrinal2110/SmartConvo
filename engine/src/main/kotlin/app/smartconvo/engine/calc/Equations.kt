package app.smartconvo.engine.calc

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Outcome

/**
 * Simple linear equations in one letter: "solve 2x + 3 = 11", "3(x - 2) = 12", "5y - 7 = 2y + 8".
 * Each side is read as a·x + b with exact fractions, then x = (b₂ − b₁) / (a₁ − a₂). Anything that is not
 * linear (x², x·x, dividing by x) is left alone. Idea from Symja's solver (GPL, ideas only); own code.
 */
object Equations {
    private data class Lin(val a: Rational, val b: Rational) {
        operator fun plus(o: Lin) = Lin(a + o.a, b + o.b)
        operator fun minus(o: Lin) = Lin(a - o.a, b - o.b)
        operator fun unaryMinus() = Lin(-a, -b)
        val constant get() = a.isZero
        fun times(o: Lin): Lin {
            require(constant || o.constant) { "not linear" }
            return if (constant) Lin(o.a * b, o.b * b) else Lin(a * o.b, b * o.b)
        }
        fun div(o: Lin): Lin { require(o.constant && !o.b.isZero) { "not linear" }; return Lin(a / o.b, b / o.b) }
    }

    private val LEAD = Regex("^(?:(?:please |can you )?(?:solve|find|work out|what is)\\s+(?:for\\s+[a-z]\\s*(?:in|if|when|:)?\\s*)?)")

    fun answer(q: String): AnswerRecord? {
        var s = q.lowercase().trim().trimEnd('?', '.', '!', ' ')
        s = LEAD.replace(s, "").trim().replace('×', '*').replace('÷', '/').replace('−', '-')
        if (s.count { it == '=' } != 1) return null
        if (!Regex("[0-9a-z+\\-*/^(). =]+").matches(s)) return null
        val letters = s.filter { it.isLetter() }.toSet()
        if (letters.size != 1) return null
        val x = letters.first()
        // Words like "is" would show up as more than one letter; one letter appearing alone is the unknown.
        if (!Regex("(?<![a-z])$x(?![a-z])").containsMatchIn(s)) return null
        val (left, right) = s.split('=').map { it.replace(" ", "") }
        if (left.isEmpty() || right.isEmpty()) return null
        val l = try { Parser(left, x).parse() } catch (_: IllegalArgumentException) { return null } catch (_: ArithmeticException) { return null }
        val r = try { Parser(right, x).parse() } catch (_: IllegalArgumentException) { return null } catch (_: ArithmeticException) { return null }
        val coef = l.a - r.a
        val rest = r.b - l.b
        val eq = "${pretty(left)} = ${pretty(right)}"
        if (coef.isZero) {
            val t = if (rest.isZero) "Any value of $x works: both sides are always equal." else "No value of $x works: the two sides can never be equal."
            return AnswerRecord(Outcome.ANSWERED, t, t, calculation = listOf(eq))
        }
        val v = rest / coef
        val shown = when { v.isInteger -> v.fraction(); v.terminates -> "${v.fraction()} (${Calculator.exact(v)})"; else -> "${v.fraction()} (about ${Calculator.exact(v)})" }
        val lhs = when {
            coef == Rational.ONE -> "$x"
            coef == -Rational.ONE -> "-$x"
            coef.num.abs() == java.math.BigInteger.ONE && !coef.isInteger -> (if (coef.signum() < 0) "-" else "") + "$x/${coef.den}"
            else -> "${coef.fraction()}$x"
        }
        val working = listOf(eq, "$lhs = ${rest.fraction()}", "$x = $shown").distinct()
        return AnswerRecord(Outcome.ANSWERED, "$x = $shown.", "$x equals ${Calculator.spokenNumber(shown)}", calculation = listOf(working.joinToString("  →  ")))
    }

    private fun pretty(e: String) = e.replace("*", " × ").replace("+", " + ").replace(Regex("(?<=[\\w)])-"), " − ")

    /** + - * / ^ (whole-number powers of plain numbers only), brackets, and "2x" / "3(x-2)" / "(x+1)(2)" products. */
    private class Parser(val s: String, val x: Char) {
        var i = 0
        fun parse(): Lin { val v = sum(); require(i == s.length) { "extra" }; return v }
        fun sum(): Lin {
            var v = product()
            while (i < s.length && s[i] in "+-") { val op = s[i++]; val r = product(); v = if (op == '+') v + r else v - r }
            return v
        }
        fun product(): Lin {
            var v = unary()
            while (i < s.length) {
                when {
                    s[i] == '*' -> { i++; v = v.times(unary()) }
                    s[i] == '/' -> { i++; v = v.div(unary()) }
                    s[i] == '(' || s[i] == x || s[i].isDigit() -> v = v.times(power()) // implicit: 2x, 3(x-2)
                    else -> return v
                }
            }
            return v
        }
        fun unary(): Lin = when {
            i < s.length && s[i] == '-' -> { i++; -unary() }
            i < s.length && s[i] == '+' -> { i++; unary() }
            else -> power()
        }
        fun power(): Lin {
            val b = atom()
            if (i < s.length && s[i] == '^') {
                i++
                val e = atom()
                require(b.constant && e.constant && e.b.isInteger && e.b.num.abs().toInt() <= 12) { "not linear" }
                return Lin(Rational.ZERO, b.b.pow(e.b.num.toInt()))
            }
            return b
        }
        fun atom(): Lin {
            require(i < s.length) { "end" }
            if (s[i] == '(') { i++; val v = sum(); require(i < s.length && s[i] == ')') { "bracket" }; i++; return v }
            if (s[i] == x) { i++; return Lin(Rational.ONE, Rational.ZERO) }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            require(i > start) { "number" }
            return Lin(Rational.ZERO, Rational.parse(s.substring(start, i)))
        }
    }
}
