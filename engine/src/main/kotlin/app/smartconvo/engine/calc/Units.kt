package app.smartconvo.engine.calc

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.knowledge.Knowledge

/**
 * Units with dimensions, from knowledge/units.json: converts "5 km to miles" exactly, and knows that mAh
 * (charge) can never become W (power). The same table tells the answer-type check what a unit measures.
 */
object Units {
    data class Unit(val def: Knowledge.UnitDef, val factor: Rational)
    data class Amount(val value: Rational, val unit: Unit?, val range: IntRange)

    private val table: List<Unit> by lazy { Knowledge.bundled.units.map { Unit(it, Rational.parse(it.factor)) } }

    /** Every alias, longest first, so "km/h" wins over "km" and "mAh" over "m". */
    private val aliases: List<Pair<String, Unit>> by lazy {
        table.flatMap { u -> u.def.aliases.map { it.lowercase() to u } }.sortedByDescending { it.first.length }
    }
    private val aliasAlt by lazy { aliases.joinToString("|") { Regex.escape(it.first) } }
    private val AMOUNT by lazy { Regex("(?<![\\w.])(\\d[\\d,]*(?:\\.\\d+)?)\\s*(%|$aliasAlt)?(?![\\w/])", RegexOption.IGNORE_CASE) }
    private val CONVERT by lazy {
        Regex("^(?:convert\\s+|change\\s+|what(?:'s| is)\\s+|how much is\\s+)?(\\d[\\d,]*(?:\\.\\d+)?)\\s*($aliasAlt)\\s+(?:to|in|into|in to)\\s+($aliasAlt)$", RegexOption.IGNORE_CASE)
    }
    private val HOW_MANY by lazy {
        Regex("^how many\\s+($aliasAlt)\\s+(?:are\\s+)?(?:in|make|is)\\s+(\\d[\\d,]*(?:\\.\\d+)?)\\s*($aliasAlt)$", RegexOption.IGNORE_CASE)
    }

    fun unit(word: String): Unit? = aliases.firstOrNull { it.first == word.lowercase().trim() }?.second

    /** What a unit measures ("mAh" → "charge"), or null for an unknown word. */
    fun dimensionOf(word: String): String? = unit(word)?.def?.dim

    /** Numbers with their units, left to right ("150 km at 50 km/h" → 150 km, 50 km/h). A bare number has no unit; "8%" has the unit "%". */
    fun amounts(text: String): List<Amount> = AMOUNT.findAll(text).map { m ->
        val u = m.groupValues[2].takeIf { it.isNotEmpty() && it != "%" }?.let { unit(it) }
        val pct = m.groupValues[2] == "%"
        Amount(Rational.parse(m.groupValues[1]), u ?: if (pct) PERCENT else null, m.range)
    }.toList()

    fun convert(v: Rational, from: Unit, to: Unit): Rational = v * from.factor / to.factor

    /** "convert 5 km to miles", "how many ml in 2 litres", "72 km/h in m/s". */
    fun answer(q: String): AnswerRecord? {
        val s = q.lowercase().trim().trimEnd('?', '.', '!', ' ')
        val (value, from, to) = CONVERT.find(s)?.let { Triple(it.groupValues[1], it.groupValues[2], it.groupValues[3]) }
            ?: HOW_MANY.find(s)?.let { Triple(it.groupValues[2], it.groupValues[3], it.groupValues[1]) } ?: return null
        val a = unit(from) ?: return null
        val b = unit(to) ?: return null
        val v = Rational.parse(value)
        if (a.def.dim != b.def.dim) {
            val t = "Those measure different things: ${a.def.name} is ${a.def.dim} and ${b.def.name} is ${b.def.dim}, so one can't be turned into the other."
            return AnswerRecord(Outcome.ANSWERED, t, t)
        }
        val r = convert(v, a, b)
        val shown = Calculator.exact(r)
        val line = "$value ${a.def.show} = $shown ${b.def.show}"
        return AnswerRecord(Outcome.ANSWERED, "$shown ${b.def.show}.", "${Calculator.spokenNumber(shown)} ${b.def.show}", calculation = listOf(line))
    }

    val PERCENT = Unit(Knowledge.UnitDef("%", "percent", "1", listOf("%"), "%"), Rational.ONE)
}
