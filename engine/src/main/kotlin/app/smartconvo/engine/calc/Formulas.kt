package app.smartconvo.engine.calc

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.knowledge.Knowledge

/**
 * Word formulas from knowledge/formulas.json ("speed = distance / time", "simple interest = P × R × T / 100").
 * Each is a product: constant = Π var^power, so any one unknown can be solved from the others. The question
 * must give every other value with a unit of the right kind ("150 km at 50 km/h"); otherwise nothing fires,
 * so "what is the speed of the fan" stays a document question.
 */
object Formulas {
    private val formulas get() = Knowledge.bundled.formulas

    fun answer(q: String): AnswerRecord? {
        val s = q.lowercase().trim().trimEnd('?', '.', '!', ' ')
        val amounts = Units.amounts(s)
        if (amounts.isEmpty()) return null
        for (f in formulas) {
            if (f.needs.isNotEmpty() && f.needs.none { s.contains(it) }) continue
            solve(f, s, amounts)?.let { return it }
        }
        return null
    }

    private fun dimOf(a: Units.Amount): String = when {
        a.unit == null -> "money"
        else -> a.unit.def.dim
    }

    private fun solve(f: Knowledge.Formula, s: String, amounts: List<Units.Amount>): AnswerRecord? {
        // Give each value to the first free variable of its kind; the one left over is the unknown.
        val given = LinkedHashMap<Knowledge.FormulaVar, Units.Amount>()
        val asked = askedVar(f, s)
        for (a in amounts) {
            val v = f.vars.firstOrNull { it !in given && it != asked && it.dim == dimOf(a) } ?: return null
            given[v] = a
        }
        val unknown = f.vars.filter { it !in given }
        if (unknown.size != 1) return null
        val target = unknown[0]
        if (asked != null && asked != target) return null
        // constant = Π v^p  →  target^p_t = constant / Π(others)
        var rest = Rational.parse(f.constant)
        for ((v, a) in given) rest = rest / inUnit(a, v).pow(v.power)
        val value = root(rest, target.power) ?: return null
        val (shown, unitShown) = display(target, value, given.values)
        val working = f.vars.joinToString(", ") { v -> given[v]?.let { "${v.name} ${Calculator.exact(it.value)}${it.unit?.let { u -> if (u.def.dim == "percent") "%" else " " + u.def.show } ?: ""}" } ?: "${v.name} = ?" }
        val line = "${f.name}: $working → ${target.name} = $shown$unitShown"
        return AnswerRecord(Outcome.CALCULATED, "$shown$unitShown.", Calculator.spokenNumber(shown) + unitShown, calculation = listOf(line))
    }

    /** The variable the question names ("how far" → distance), if any. */
    private fun askedVar(f: Knowledge.Formula, s: String): Knowledge.FormulaVar? =
        f.vars.filter { v -> v.asks.any { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(s) } }
            .minByOrNull { v -> v.asks.mapNotNull { a -> Regex("\\b${Regex.escape(a)}\\b").find(s)?.range?.first }.minOrNull() ?: Int.MAX_VALUE }

    /** The value in the unit the formula works in (km → m for speed; months → years for interest; 8% → 8). */
    private fun inUnit(a: Units.Amount, v: Knowledge.FormulaVar): Rational {
        val u = a.unit ?: return a.value
        if (u.def.dim == "percent") return a.value
        val want = Units.unit(v.unit) ?: return a.value
        return Units.convert(a.value, u, want)
    }

    private fun root(x: Rational, p: Int): Rational? = when (p) {
        1 -> x
        -1 -> if (x.isZero) null else Rational.ONE / x
        else -> null
    }

    /** Shows the result in the units the asker used (km and hours → km/h; a time under an hour in minutes). */
    private fun display(target: Knowledge.FormulaVar, value: Rational, given: Collection<Units.Amount>): Pair<String, String> {
        val base = Units.unit(target.unit)
        if (base == null || target.dim == "percent") return Calculator.exact(value) to if (target.dim == "percent") "%" else ""
        val units = given.mapNotNull { it.unit }
        val metricKm = units.any { it.def.name == "km" || it.def.name == "km/h" }
        val miles = units.any { it.def.name == "mile" || it.def.name == "mph" }
        val pick = when (target.dim) {
            "speed" -> when { miles -> "mph"; metricKm || units.any { it.def.name == "h" } -> "km/h"; else -> "m/s" }
            "length" -> when { miles -> "mile"; metricKm -> "km"; else -> "m" }
            "time" -> when {
                units.any { it.def.name in setOf("km/h", "mph", "h") } || metricKm || miles -> "h"
                target.unit == "year" -> "year"
                else -> "s"
            }
            else -> target.unit
        }
        var to = Units.unit(pick) ?: base
        var v = Units.convert(value, base, to)
        if (to.def.name == "h" && v < Rational.ONE) { to = Units.unit("min")!!; v = Units.convert(value, base, to) }
        return Calculator.exact(v) to " " + to.def.show
    }
}
