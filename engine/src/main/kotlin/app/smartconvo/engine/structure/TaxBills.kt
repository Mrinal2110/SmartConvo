package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.structure.StructureQuestions.Companion.answered
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite

/**
 * Municipal tax and utility demand bills (property tax, water tax): bill / PTI numbers, owners, the net
 * amount, and the "pay by" table where the amount grows month by month (with an early-payment rebate on the
 * first row). "How much if I pay by June 30?" picks that month's row and says what it is made of.
 */
object TaxBills {
    data class Value(val label: String, val value: String, val block: Block)
    data class PayRow(val label: String, val total: String, val parts: List<Pair<String, String>>, val block: Block)
    data class Bill(val doc: DocumentRevision, val fields: List<Value>, val rows: List<PayRow>, val rules: List<Block>) {
        fun field(re: Regex) = fields.firstOrNull { re.containsMatchIn(it.label) }
    }

    fun isTaxBill(doc: DocumentRevision): Boolean =
        doc.blocks.take(12).any { TAX_TITLE.containsMatchIn(it.text) }

    private val cache = java.util.WeakHashMap<DocumentRevision, Bill>()
    fun of(doc: DocumentRevision): Bill = synchronized(cache) { cache.getOrPut(doc) { read(doc) } }

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val bills = docs.filter { isTaxBill(it) }
        if (bills.isEmpty()) return null
        val s = q.lowercase().replace('’', '\'')
        if (bills.size < docs.size && !TAX_WORDS.containsMatchIn(s)) return null
        val b = of(bills.first())
        val month = MONTHS.indexOfFirst { m -> Regex("\\b$m[a-z]*\\b").containsMatchIn(s) }
        return when {
            month >= 0 && (AMOUNT_Q.containsMatchIn(s) || PAY_Q.containsMatchIn(s)) -> byMonth(b, month)
            REBATE_Q.containsMatchIn(s) -> rebate(b)
            OWNER_Q.containsMatchIn(s) -> owners(b)
            DUE_Q.containsMatchIn(s) -> rule(b, DUE_RULE)
            INTEREST_Q.containsMatchIn(s) -> rule(b, INTEREST_RULE)
            NET_Q.containsMatchIn(s) -> b.field(NET_LABEL)?.let { v -> answered("The net total is ${v.value}.", listOf(cite(b.doc, v.block))) }
            else -> idField(b, s)
        }
    }

    private fun byMonth(b: Bill, month: Int): AnswerRecord? {
        val row = b.rows.firstOrNull { r -> Regex("(?i)\\b${MONTHS[month]}").containsMatchIn(r.label) } ?: return null
        val made = row.parts.filter { (_, v) -> v.trim().trimStart('0').isNotEmpty() }.joinToString(" + ") { (k, v) -> "$v ${k.lowercase()}" }
        val rebate = if (REBATE.containsMatchIn(row.label)) ", with the ${REBATE.find(row.label)!!.value.trim('(', ')', ' ')} included" else ""
        val text = "If you pay by ${dateOf(row.label)}, it's ${row.total}$rebate." + if (made.isNotEmpty()) "\nMade up of $made." else ""
        return answered(text, listOf(cite(b.doc, row.block)), "If you pay by ${dateOf(row.label)}, it's ${row.total}$rebate.")
    }

    private fun rebate(b: Bill): AnswerRecord? {
        val row = b.rows.firstOrNull { REBATE.containsMatchIn(it.label) } ?: return null
        val pct = REBATE.find(row.label)!!.value.trim('(', ')', ' ')
        val later = b.rows.getOrNull(b.rows.indexOf(row) + 1)
        val save = later?.let { ", against ${it.total} a month later" } ?: ""
        return answered("Pay by ${dateOf(row.label)} to get the $pct: ${row.total}$save.", listOf(cite(b.doc, row.block)))
    }

    private fun owners(b: Bill): AnswerRecord? {
        val v = b.field(NAME_LABEL) ?: return null
        val names = v.value.split(Regex("(?:^|\\s)\\d+[.)]?\\s+")).map { it.trim().trim(',', ';', '.') }.filter { n -> n.count { it.isLetter() } >= 3 }
            .map { n -> n.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } } }
        if (names.isEmpty()) return null
        val text = if (names.size == 1) "The owner is ${names[0]}." else "${names.size} owners: ${names.dropLast(1).joinToString(", ")} and ${names.last()}."
        return answered(text, listOf(cite(b.doc, v.block)))
    }

    private fun rule(b: Bill, re: Regex): AnswerRecord? {
        val r = b.rules.firstOrNull { re.containsMatchIn(it.text) } ?: return null
        val t = r.text.replace(Regex("^\\s*\\d+[.)]\\s*"), "").trim()
        return answered(t.trimEnd('.') + ".", listOf(cite(b.doc, r)))
    }

    private fun idField(b: Bill, s: String): AnswerRecord? {
        for ((ask, label) in ID_QUESTIONS) if (ask.containsMatchIn(s)) {
            val v = b.field(label) ?: continue
            return answered("${v.label.trimEnd('.', ':', ' ')}: ${v.value}.", listOf(cite(b.doc, v.block)))
        }
        return null
    }

    /** "April-30th (5% Rebate)" → "30 April". */
    private fun dateOf(label: String): String {
        val m = Regex("(?i)([a-z]{3,9})\\W*(\\d{1,2})").find(label) ?: return label
        val mon = m.groupValues[1].lowercase()
        val full = FULL_MONTHS.firstOrNull { it.startsWith(mon.take(3)) } ?: return label
        return "${m.groupValues[2].toInt()} ${full.replaceFirstChar { it.uppercase() }}"
    }

    // ------------------------------------------------------------------ reading

    private fun read(doc: DocumentRevision): Bill {
        val fields = mutableListOf<Value>()
        val rows = mutableListOf<PayRow>()
        val cells = doc.blocks.filter { it.kind == BlockKind.CELL && it.locator.table != null }
        for ((_, t) in cells.groupBy { it.locator.page to it.locator.table }) {
            val grid = t.groupBy { it.locator.row ?: 0 }.toSortedMap()
            val head = grid.values.first().sortedBy { it.locator.column }
            if (PAY_HEAD.containsMatchIn(head.first().text) && head.any { TOTAL.matches(it.text.trim()) }) {
                val totalCol = head.last { TOTAL.matches(it.text.trim()) }.locator.column
                for ((_, r) in grid.entries.drop(1)) {
                    val sorted = r.sortedBy { it.locator.column }
                    val label = sorted.firstOrNull() ?: continue
                    val total = sorted.firstOrNull { it.locator.column == totalCol }?.text?.trim() ?: continue
                    val parts = sorted.drop(1).filter { it.locator.column != totalCol }.mapNotNull { c ->
                        head.firstOrNull { it.locator.column == c.locator.column }?.text?.trim()?.let { h -> h to c.text.trim() }
                    }
                    rows += PayRow(label.text.trim(), total, parts, label)
                }
                continue
            }
            // Label | ": value" pairs, side by side.
            for ((_, r) in grid) {
                val sorted = r.sortedBy { it.locator.column }
                for (k in 0 until sorted.size - 1 step 2) {
                    val label = sorted[k].text.trim()
                    val value = sorted[k + 1].text.trim().trimStart(':', ' ')
                    if (label.any { it.isLetter() } && value.isNotEmpty()) fields += Value(label, value, sorted[k + 1])
                }
            }
        }
        for (b in doc.blocks) for (f in b.fields) fields += Value(f.label, b.text.substring(f.start, f.end).trim(), b)
        for (b in doc.blocks.filter { it.kind != BlockKind.CELL }) {
            val m = LABEL_LINE.find(b.text) ?: continue
            if (fields.none { it.block == b }) fields += Value(m.groupValues[1].trim(), m.groupValues[2].trim(), b)
        }
        val rules = doc.blocks.filter { it.kind != BlockKind.CELL && (DUE_RULE.containsMatchIn(it.text) || INTEREST_RULE.containsMatchIn(it.text)) }
        return Bill(doc, fields, rows, rules)
    }

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val FULL_MONTHS = listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")
    private val TAX_TITLE = Regex("(?i)\\b(property|house|water|land|municipal|professional) tax\\b.*\\b(bill|demand|notice)\\b|\\bdemand (bill|notice)\\b|\\btax (bill|demand|notice)\\b")
    private val TAX_WORDS = Regex("\\b(tax|demand|pti|rebate|arrears?|owners?|municipal|property|docket|circle)\\b")
    private val PAY_HEAD = Regex("(?i)\\bif paid\\b|\\bpay(?:able)? (?:by|before)\\b|\\bdue (?:by|date)\\b|\\bmonth\\b")
    private val TOTAL = Regex("(?i)total|amount|net amount")
    private val LABEL_LINE = Regex("^\\s*([A-Za-z][A-Za-z ./]{1,40}?)\\s*:\\s*(\\S.{0,60})$")
    private val REBATE = Regex("(?i)\\(?\\d+(?:\\.\\d+)?\\s*%\\s*(?:rebate|discount|off)\\)?")
    private val NET_LABEL = Regex("(?i)\\bnet (?:total|amount|payable|demand)\\b|\\btotal (?:due|payable|demand)\\b")
    private val NAME_LABEL = Regex("(?i)^(?:owner(?:'s)?\\s*)?name(?:\\s*of (?:the )?(?:owner|assessee))?$|^owners?$|^assessee$")
    private val DUE_RULE = Regex("(?i)shall be paid by|to be paid by|last date|due (?:date|by)")
    private val INTEREST_RULE = Regex("(?i)interest of \\d|\\d+\\s*% (?:p\\.?m|per month|simple interest)")

    private val AMOUNT_Q = Regex("\\b(how much|amount|total|pay|payable|due|cost)\\b")
    private val PAY_Q = Regex("\\b(by|before|on|in|till|until)\\b")
    private val REBATE_Q = Regex("\\b(rebate|discount|early ?bird|early payment|save)\\b")
    private val OWNER_Q = Regex("\\b(owners?|who owns|whose (?:name|property|house)|name on (?:the )?bill|in whose name|assessee)\\b")
    private val DUE_Q = Regex("\\b(by when|due date|last date|deadline|when (?:should|do|must|can) i pay|when is it due)\\b")
    private val INTEREST_Q = Regex("\\b(interest|penalty|penal|late fee|fine)\\b")
    private val NET_Q = Regex("\\b(net total|net amount|total (?:due|amount|payable|demand)|how much (?:do i|should i|to) (?:owe|pay)|amount (?:due|payable)|how much is (?:the )?(?:bill|tax))\\b")
    private val ID_QUESTIONS = listOf(
        Regex("\\b(?:bill|invoice) (?:no|number|#)\\b") to Regex("(?i)^bill no"),
        Regex("\\bpti\\b|\\bproperty (?:tax )?(?:id|index|number|no)\\b|\\bassessment (?:no|number)\\b") to Regex("(?i)^pti|property (?:tax )?(?:id|index)|assessment no"),
        Regex("\\bdocket\\b") to Regex("(?i)^docket"),
        Regex("\\bcircle\\b|\\bward\\b") to Regex("(?i)^circle|^ward"),
        Regex("\\bdoor (?:no|number)\\b|\\bhouse (?:no|number)\\b") to Regex("(?i)^door no|^house no"),
        Regex("\\blocality\\b|\\barea\\b|\\bcolony\\b") to Regex("(?i)^locality"),
    )
}
