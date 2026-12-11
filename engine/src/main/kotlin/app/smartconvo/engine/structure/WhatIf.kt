package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.calc.Durations
import app.smartconvo.engine.structure.StructureQuestions.Companion.answered
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite

/**
 * "What if I worked 4 years and 7 months?": applies the document's own rounding rule
 * ("more than six months counts as a full year") and minimum ("not less than five years")
 * to the period asked about, and shows the working in one line.
 */
internal object WhatIf {
    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        if (!ASK.containsMatchIn(q)) return null
        val period = Durations.parse(q) ?: return null
        for (d in docs) {
            val round = findSentence(d, ROUND) ?: continue
            val threshold = Durations.number(ROUND.find(round.second)!!.groupValues.let { it[1].ifEmpty { it[2] } }) ?: continue
            var years = period.years + if (period.months > threshold) 1 else 0
            val rounded = years != period.years
            val min = findSentence(d, MINIMUM)
            val minYears = min?.let { Durations.number(MINIMUM.find(it.second)!!.groupValues[1]) }
            val counted = if (rounded) "${period.describe()} counts as $years years, because a part year of more than ${word(threshold)} months counts as a completed year."
                else "${period.describe()} counts as ${period.years} years; the extra ${period.months} months are not more than ${word(threshold)} months, so they don't make a completed year."
            val verdict = minYears?.let { if (years >= it) " That meets the minimum of ${word(it)} years." else " That is short of the minimum of ${word(it)} years." } ?: ""
            val cites = listOfNotNull(cite(d, round.first), min?.let { cite(d, it.first) }).distinctBy { it.blockOrdinal }
            val rec = answered(counted + verdict, cites)
            return rec.copy(calculation = listOf("${period.describe()} → $years years" + (minYears?.let { " (minimum $it)" } ?: "")))
        }
        return null
    }

    private fun findSentence(d: DocumentRevision, r: Regex) = d.blocks.firstNotNullOfOrNull { b -> r.find(b.text)?.let { b to b.text } }

    private fun word(n: Int) = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve").getOrNull(n) ?: n.toString()

    private val ASK = Regex("(?i)\\b(?:what if|suppose|if i (?:have )?(?:worked|served|completed|work|serve)|i (?:have )?(?:worked|served|completed) for)\\b")
    // "completed year … or part thereof in excess of six months" (either order, same sentence)
    private val ROUND = Regex("(?i)(?:\\b(?:completed|full|whole) years?\\b[^.]{0,80}?\\b(?:in excess of|more than|exceeding)\\s+(\\w+)\\s+months?\\b)|(?:\\b(?:in excess of|more than|exceeding)\\s+(\\w+)\\s+months?\\b[^.]{0,80}?\\b(?:completed|full|whole) years?\\b)")
    private val MINIMUM = Regex("(?i)\\bnot less than\\s+(\\w+)\\s+years?\\b")
}
