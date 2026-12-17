package app.smartconvo.engine.plan

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.table.TableEngine
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * 0.9.3: arithmetic and comparison over values the documents state in prose.
 *
 * The question becomes a small plan (operation + operands). Each operand is resolved to exactly one
 * cited number in one document; the result is computed here, never read from text. When any operand
 * is missing or ambiguous the executor returns null and the existing answer path runs unchanged.
 * Tables are left to [TableEngine]; this covers "the primary figure minus the secondary figure",
 * "is A greater than B", "if A is doubled", "what percentage of A is B".
 */
object PlanExecutor {

    enum class Op { SUM, DIFFERENCE, SCALE, GREATER, LESS, WHICH_LARGER, WHICH_SMALLER, PERCENT, RATIO, SECTION_TOTAL }

    data class Plan(val op: Op, val operands: List<String>, val factor: BigDecimal? = null)

    private data class Value(val number: BigDecimal, val shown: String, val cite: Citation)

    private const val OPERAND = "(?:the )?([a-z][a-z0-9 '-]{2,60}?)"
    private val RULES: List<Pair<Regex, (MatchResult) -> Plan?>> = listOf(
        Regex("(?:sum|total) of $OPERAND and $OPERAND(?: in |\\?|$)") to { m -> Plan(Op.SUM, listOf(m.groupValues[1], m.groupValues[2])) },
        Regex("$OPERAND plus $OPERAND(?: in |\\?|$)") to { m -> Plan(Op.SUM, listOf(m.groupValues[1], m.groupValues[2])) },
        Regex("(?:what is |what's )?$OPERAND minus $OPERAND(?: in |\\?|$)") to { m -> Plan(Op.DIFFERENCE, listOf(m.groupValues[1], m.groupValues[2])) },
        Regex("difference between $OPERAND and $OPERAND(?: in |\\?|$)") to { m -> Plan(Op.DIFFERENCE, listOf(m.groupValues[1], m.groupValues[2])) },
        Regex("subtract $OPERAND from $OPERAND(?: in |\\?|$)") to { m -> Plan(Op.DIFFERENCE, listOf(m.groupValues[2], m.groupValues[1])) },
        Regex("if $OPERAND (?:is|were|was) (doubled|tripled|halved)") to { m ->
            Plan(Op.SCALE, listOf(m.groupValues[1]), when (m.groupValues[2]) { "doubled" -> BigDecimal(2); "tripled" -> BigDecimal(3); else -> BigDecimal("0.5") })
        },
        Regex("^(?:is|are|was|were) $OPERAND (?:greater|larger|higher|more|bigger) than $OPERAND(?: in |\\?|$)") to { m -> Plan(Op.GREATER, listOf(m.groupValues[1], m.groupValues[2])) },
        Regex("^(?:is|are|was|were) $OPERAND (?:less|smaller|lower|fewer) than $OPERAND(?: in |\\?|$)") to { m -> Plan(Op.LESS, listOf(m.groupValues[1], m.groupValues[2])) },
        Regex("which is (larger|greater|higher|bigger|smaller|lower|less)\\b[^,]*, $OPERAND or (?:the )?([a-z][a-z0-9 '-]{0,60}?)\\??$") to { m ->
            val big = m.groupValues[1] in setOf("larger", "greater", "higher", "bigger")
            val a = m.groupValues[2]; val b = m.groupValues[3]
            // "the first or second numeric figure": the shared noun follows the second item
            val tail = b.substringAfter(' ', "")
            val aFull = if (a in ORD_INDEX && tail.isNotEmpty()) "$a $tail" else a
            Plan(if (big) Op.WHICH_LARGER else Op.WHICH_SMALLER, listOf(aFull, b))
        },
        Regex("how much (?:do|does|did) $OPERAND and $OPERAND (?:add up to|come to|total)(?: in |\\?|$)") to { m -> Plan(Op.SUM, listOf(m.groupValues[1], m.groupValues[2])) },
        Regex("how much more (?:does|do|did|is|was) $OPERAND (?:earn|make|get|cost|pay|charge)?\\s*than $OPERAND(?: in |\\?|$)") to { m -> Plan(Op.DIFFERENCE, listOf(m.groupValues[1], m.groupValues[2])) },
        Regex("what (?:percent|per cent) of $OPERAND is $OPERAND(?: in |\\?|$)") to { m -> Plan(Op.PERCENT, listOf(m.groupValues[2], m.groupValues[1])) },
        Regex("^(?:what is |what's |how much is )?(?:the )?total (?:household |monthly |family )?([a-z]{3,20})\\?$") to { m -> Plan(Op.SECTION_TOTAL, listOf(m.groupValues[1])) },
        Regex("what percentage of $OPERAND is $OPERAND(?: in |\\?|$)") to { m -> Plan(Op.PERCENT, listOf(m.groupValues[2], m.groupValues[1])) },
        Regex("$OPERAND as a percentage of $OPERAND(?: in |\\?|$)") to { m -> Plan(Op.PERCENT, listOf(m.groupValues[1], m.groupValues[2])) },
        Regex("ratio of $OPERAND to $OPERAND(?: in |\\?|$)") to { m -> Plan(Op.RATIO, listOf(m.groupValues[1], m.groupValues[2])) },
    )

    /** The plan for a question, or null when the question is not one of these operations. */
    fun plan(q: String): Plan? {
        val ql = q.lowercase().replace(Regex("\\s+"), " ").trim().trimEnd('.', '?') + "?"
        for ((rx, make) in RULES) rx.find(ql)?.let { m -> return make(m)?.takeIf { p -> p.operands.all { it.isNotBlank() } } }
        return null
    }

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val p = plan(q) ?: return null
        val doc = pickDoc(q, docs) ?: return null
        if (p.op == Op.SECTION_TOTAL) return sectionTotal(p.operands[0], doc)
        val values = p.operands.map { resolve(it, doc) ?: return null }
        if (values.map { it.cite.blockOrdinal to it.number }.distinct().size < values.size) return null // same value twice: not trusted
        val cites = values.map { it.cite }.distinct()
        fun rec(text: String) = AnswerRecord(Outcome.ANSWERED, text, text, citations = cites)
        val f = TableEngine::fmt
        val (a, b) = values[0] to values.getOrNull(1)
        return when (p.op) {
            Op.SUM -> rec("${f(a.number + b!!.number)} (${a.shown} + ${b.shown})")
            Op.DIFFERENCE -> rec("${f(a.number - b!!.number)} (${a.shown} − ${b.shown})")
            Op.SCALE -> rec("${f(a.number * p.factor!!)} (${a.shown} × ${f(p.factor)})")
            Op.GREATER -> rec(if (a.number > b!!.number) "Yes. ${a.shown} is greater than ${b.shown}." else "No. ${a.shown} is not greater than ${b.shown}.")
            Op.LESS -> rec(if (a.number < b!!.number) "Yes. ${a.shown} is less than ${b.shown}." else "No. ${a.shown} is not less than ${b.shown}.")
            Op.WHICH_LARGER, Op.WHICH_SMALLER -> {
                if (a.number.compareTo(b!!.number) == 0) return rec("They are equal (${a.shown}).")
                val aWins = (a.number > b.number) == (p.op == Op.WHICH_LARGER)
                val (w, l) = if (aWins) p.operands[0] to p.operands[1] else p.operands[1] to p.operands[0]
                val (wv, lv) = if (aWins) a to b else b to a
                rec("The ${w.trim()} (${wv.shown}) is ${if (p.op == Op.WHICH_LARGER) "larger" else "smaller"} than the ${l.trim()} (${lv.shown}).")
            }
            Op.PERCENT -> if (b!!.number.signum() == 0) null else rec("${f(a.number.multiply(BigDecimal(100)).divide(b.number, MathContext.DECIMAL64).setScale(2, RoundingMode.HALF_UP))}% (${a.shown} of ${b.shown})")
            Op.SECTION_TOTAL -> null
            Op.RATIO -> if (b!!.number.signum() == 0) null else rec("${f(a.number.divide(b.number, MathContext.DECIMAL64).setScale(2, RoundingMode.HALF_UP))} : 1 (${a.shown} to ${b.shown})")
        }
    }

    // ---------- operand resolution ----------

    private val STOP = setOf("the", "a", "an", "of", "in", "for", "and", "or", "is", "to", "this", "that", "its", "value", "values")
    private val ORDINAL = Regex("^(first|second|third|fourth|fifth|1st|2nd|3rd|4th|5th) (?:numeric |numerical )?(?:figure|number|value|amount)$")
    private val ORD_INDEX = mapOf("first" to 0, "1st" to 0, "second" to 1, "2nd" to 1, "third" to 2, "3rd" to 2, "fourth" to 3, "4th" to 3, "fifth" to 4, "5th" to 4)
    private val NUMBER = Regex("(?<![\\w.-])(?:₹|rs\\.? ?|\\$)?(\\d{1,3}(?:,\\d{2,3})+|\\d+)(\\.\\d+)?(?![\\w-]|\\.\\d)")

    private fun numbersIn(b: Block) = NUMBER.findAll(b.text).map { m ->
        Triple(BigDecimal(m.groupValues[1].replace(",", "") + m.groupValues[2]), m.value, m.range)
    }.toList()

    private fun cite(doc: DocumentRevision, b: Block, r: IntRange) =
        Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, r.first, r.last + 1, b.text)

    /**
     * "What is the total household income?" over a section headed "Income": the sum of the one amount on each
     * line of that section. Null unless the section exists and every line under it holds exactly one amount.
     */
    private fun sectionTotal(name: String, doc: DocumentRevision): AnswerRecord? {
        val start = doc.blocks.indexOfFirst { b -> b.text.trim().trimEnd(':').let { it.equals(name, true) || it.equals(name + "s", true) } }
        if (start < 0) return null
        val body = doc.blocks.drop(start + 1).takeWhile { it.kind != app.smartconvo.engine.BlockKind.HEADING }
        val values = mutableListOf<Value>()
        for (b in body) {
            var offset = 0
            for (line in b.text.split('\n')) {
                if (line.isNotBlank()) {
                    val ns = NUMBER.findAll(line).toList()
                    if (ns.size != 1) return null
                    val m = ns.single()
                    val r = (offset + m.range.first)..(offset + m.range.last)
                    values += Value(BigDecimal(m.groupValues[1].replace(",", "") + m.groupValues[2]), m.value.trim(), cite(doc, b, r))
                }
                offset += line.length + 1
            }
        }
        if (values.size < 2) return null
        val total = values.fold(BigDecimal.ZERO) { a, v -> a + v.number }
        val text = "${TableEngine.fmt(total)} (${values.joinToString(" + ") { it.shown }})"
        return AnswerRecord(Outcome.ANSWERED, text, text, citations = values.map { it.cite })
    }

    /** Exactly one number for the operand, or null. */
    private fun resolve(operand: String, doc: DocumentRevision): Value? {
        val op = operand.trim().removePrefix("the ").trim()
        ORDINAL.find(op)?.let { m ->
            val all = doc.blocks.drop(1).flatMap { b -> numbersIn(b).map { (n, s, r) -> Value(n, s.trim(), cite(doc, b, r)) } }
            return all.getOrNull(ORD_INDEX.getValue(m.groupValues[1]))
        }
        val words = op.split(' ').filter { it.isNotBlank() && it !in STOP }
        if (words.isEmpty()) return null
        val label = Regex("\\b" + words.joinToString("\\s+(?:\\w+\\s+)?") { Regex.escape(it) } + "s?\\b", RegexOption.IGNORE_CASE)
        val found = doc.blocks.flatMap { b ->
            label.findAll(b.text).mapNotNull { lm ->
                // the first number after the label, within a short window and not across a sentence end
                val window = b.text.substring(lm.range.last + 1, minOf(b.text.length, lm.range.last + 1 + 40))
                val cut = Regex("(?<!\\b[Rr]s)(?<!\\bno)(?<!\\bNo)[.;](?:\\s|$)").find(window)?.range?.first ?: window.length
                val nm = NUMBER.find(window.substring(0, cut)) ?: return@mapNotNull null
                val gap = window.substring(0, nm.range.first)
                if (Regex("\\b(and|or|but|while)\\b").containsMatchIn(gap)) return@mapNotNull null
                val r = (lm.range.last + 1 + nm.range.first)..(lm.range.last + nm.range.last + 1)
                Value(BigDecimal(nm.groupValues[1].replace(",", "") + nm.groupValues[2]), nm.value.trim(), cite(doc, b, r))
            }.toList()
        }
        return found.distinctBy { it.number }.singleOrNull()?.let { v -> found.first { it.number == v.number } }
    }

    /** The one document the question is about: the only one, or the clear best title match. */
    private fun pickDoc(q: String, docs: List<DocumentRevision>): DocumentRevision? {
        if (docs.size == 1) return docs[0]
        val qw = Regex("[a-z0-9]+").findAll(q.lowercase()).map { it.value }.filter { it !in STOP }.toSet()
        val scored = docs.map { d ->
            val title = (d.blocks.firstOrNull()?.text ?: "") + " " + d.name.substringBeforeLast('.').replace(Regex("[-_]"), " ")
            d to Regex("[a-z0-9]+").findAll(title.lowercase()).map { it.value }.filter { it !in STOP && it in qw }.toSet().size
        }.sortedByDescending { it.second }
        val best = scored.first()
        return if (best.second >= 2 && (scored.size < 2 || scored[1].second < best.second)) best.first else null
    }
}
