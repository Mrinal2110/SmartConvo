package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.table.ColumnRole
import app.smartconvo.engine.table.Columns
import app.smartconvo.engine.table.DocTable
import app.smartconvo.engine.table.Money
import app.smartconvo.engine.table.Statement
import app.smartconvo.engine.table.TableCell
import app.smartconvo.engine.table.TableRow
import app.smartconvo.engine.table.Tables
import app.smartconvo.engine.table.Transactions
import app.smartconvo.engine.table.Txn
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Answers from tables: statement transactions (by date, reference, person, type; counts, totals, biggest,
 * balances), a given row or column ("amount of the 3rd transaction", "total of the debit column"), and
 * rows of other tables (invoice items, fee charts). Every value comes from one cell of the asked row and
 * column; money in, money out and balances are never mixed. Returns null when the question is not about a table.
 */
class TableQuestions {
    /** The transactions of the last list answer, for "the second one" and "only the money received". */
    private var lastList: List<Txn> = emptyList()
    private var lastStatement: Statement? = null

    /** The item row the last price lookup answered, for "how many of those?". */
    private var lastItem: Pair<DocTable, TableRow>? = null

    fun reset() { lastList = emptyList(); lastStatement = null; lastItem = null }

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val statements = docs.flatMap { Transactions.of(it) }
        val tables = docs.flatMap { Tables.of(it) }
        if (tables.isEmpty()) return null
        val ql = q.lowercase()
        followUp(ql)?.let { return it }
        if (statements.isNotEmpty()) statementAnswer(q, ql, statements)?.let { return it }
        val others = tables.filter { t -> statements.none { s -> s.parts.any { it === t } } }
        grandTotal(ql, others)?.let { return it }
        totalsRow(ql, others)?.let { return it }
        return tableAnswer(q, ql, others, statements)
    }

    private val GRAND_TOTAL_Q = Regex("^\\s*(?:what(?:'s| is| was)\\s+)?(?:the\\s+)?(?:grand\\s+|final\\s+|bill\\s+|receipt\\s+|invoice\\s+)?total(?:\\s+(?:amount|bill|due|payable|paid|cost|price))?(?:\\s+(?:of|on)\\s+(?:the\\s+)?(?:bill|receipt|invoice))?\\s*\\??\\s*$|^\\s*how much (?:is|was) the (?:total|bill|receipt)\\s*\\??\\s*$")

    /** "What is the total?": the money on the table's Total row (the last one when there are several). */
    private fun grandTotal(ql: String, tables: List<DocTable>): AnswerRecord? {
        if (!GRAND_TOTAL_Q.matches(ql)) return null
        // "Total Discount", "Total Tax", "Total Items" are totals of something else: never the bill's total.
        val partial = Regex("(?i)\\b(discount|savings?|saved|tax|gst|cgst|sgst|igst|cess|items?|qty|quantity|taxable|tds|round(ed)?\\s*off)\\b")
        val rows = tables.flatMap { it.totals }.filter { r -> Regex("(?i)\\b(?:grand\\s+)?total\\b|amount\\s+due|net\\s+payable").containsMatchIn(r.label) && !partial.containsMatchIn(r.label) }
        val row = rows.lastOrNull { Regex("(?i)\\bgrand\\s+total|amount\\s+due|net\\s+payable|total\\s+payable").containsMatchIn(it.label) } ?: rows.lastOrNull() ?: return null
        val cell = row.cells.filterNotNull().lastOrNull { Money.isMoney(it.text) } ?: return null
        val text = "The total is ${cell.text.trim()}."
        return AnswerRecord(Outcome.ANSWERED, text, text, field = "Total", rawValue = cell.text.trim(), citations = listOf(cite(cell)))
    }

    /** "How much is GST?", "subtotal", "shipping charges": the totals row whose label the question names. */
    private fun totalsRow(ql: String, tables: List<DocTable>): AnswerRecord? {
        val q = Text.contentTokens(ql.replace(TAX_WORDS, " tax ")).map { Text.stem(it) }.filter { it !in GENERIC_STEMS && it !in setOf("much", "amount", "total") }.toSet()
        val subtotalAsked = Regex("\\bsub\\s?-?total\\b").containsMatchIn(ql)
        if (q.isEmpty() && !subtotalAsked) return null
        for (t in tables) for (row in t.totals) {
            val label = row.label.ifEmpty { row.cells.filterNotNull().firstOrNull { c -> !Money.isMoney(c.text) && c.text.any(Char::isLetter) }?.text.orEmpty() }
            val lt = Text.contentTokens(label.lowercase().replace(TAX_WORDS, " tax ")).map { Text.stem(it) }.toSet()
            val hit = (subtotalAsked && Regex("(?i)sub\\s?-?total").containsMatchIn(label)) ||
                (!subtotalAsked && lt.isNotEmpty() && lt.intersect(q).isNotEmpty() && "total" !in lt)
            if (!hit) continue
            val cell = row.cells.filterNotNull().lastOrNull { Money.isMoney(it.text) } ?: continue
            val text = "${label.trim().trimEnd(':')} is ${cell.text.trim()}."
            return rec(Outcome.ANSWERED, text, cites = listOf(cite(cell)))
        }
        return null
    }

    // ------------------------------------------------------------------ follow-ups on the last list

    /** "Received in total?" right after "transactions on 7 Mar": the total of the transactions just listed, not of the whole statement. */
    fun totalOfLast(q: String): AnswerRecord? {
        val st = lastStatement ?: return null
        if (lastList.isEmpty() || !TOTAL_FOLLOW_UP.matches(q.trim())) return null
        val dir = direction(q.lowercase()) ?: return null
        return listAnswer(st, lastList.filter { t -> if (dir > 0) t.isCredit else !t.isCredit }, if (dir > 0) "money received" else "money out", null)
    }

    private fun followUp(ql: String): AnswerRecord? {
        val list = lastList
        val st = lastStatement ?: return null
        if (list.isEmpty()) return null
        ONLY_FOLLOW_UP.find(ql)?.let {
            val dir = direction(ql) ?: return null
            val picked = list.filter { t -> if (dir > 0) t.isCredit else !t.isCredit }
            return listAnswer(st, picked, if (dir > 0) "money received" else "money out", null)
        }
        ORDINAL_ONLY.find(ql.trim())?.let { m ->
            val i = ordinal(m.groupValues[1], list.size) ?: return null
            return list.getOrNull(i)?.let { detail(st, it) }
        }
        return null
    }

    // ------------------------------------------------------------------ statements

    private val NAMED_PARTY = Regex("\\b(?:the|at|to|from|for|with)\\s+([A-Z][A-Za-z&'.-]+(?:\\s+[A-Z0-9][A-Za-z0-9&'.-]*)*)")
    private val MONTH_WORDS = setOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december",
        "jan", "feb", "mar", "apr", "jun", "jul", "aug", "sep", "sept", "oct", "nov", "dec", "upi", "neft", "imps", "rtgs", "atm")

    private fun statementAnswer(q: String, ql: String, statements: List<Statement>): AnswerRecord? {
        val date = statements.firstNotNullOfOrNull { s -> questionDate(ql, s)?.let { s to it } }
        val st = date?.first ?: statements.first()
        val dir = direction(ql)

        // A reference, transaction ID or UTR typed in the question.
        val ids = ID_TOKEN.findAll(q).map { it.value }.toList()
        for (id in ids) {
            val hit = statements.firstNotNullOfOrNull { s -> s.txns.firstOrNull { t -> listOfNotNull(t.reference, t.txnId).any { it.equals(id, true) } }?.let { s to it } }
            if (hit != null) return detail(hit.first, hit.second)
        }
        if (ids.isNotEmpty() && REF_WORDS.containsMatchIn(ql)) {
            return rec(Outcome.MISSING, "There's no transaction with reference ${ids.first()} in this statement.")
        }

        // A row or column asked by position: "amount of the 3rd transaction", "last row".
        rowByPosition(ql, st.table)?.let { return it }
        columnTotal(ql, st.table, st)?.let { return it }
        missingColumn(ql, st.table)?.let { return it }

        if (date != null) return byDate(ql, st, date.second, dir)

        if (OPENING_CLOSING.containsMatchIn(ql) || BALANCE_ONLY.matches(ql.trim())) return openingClosing(ql, st)
        if (BALANCE_EXTREME.containsMatchIn(ql)) return balanceExtreme(ql, st)

        if (!TXN_WORDS.containsMatchIn(ql)) return null
        var picked = st.txns
        val filters = mutableListOf<String>()
        dir?.let { d -> picked = picked.filter { if (d > 0) it.isCredit else !it.isCredit }; filters += if (d > 0) "money received" else "money out" }
        if (Regex("\\bupi\\b").containsMatchIn(ql)) { picked = picked.filter { it.upi != null || it.kind.contains("UPI", true) }; filters += "UPI" }
        if (ql.contains("interest")) { picked = picked.filter { it.kind.contains("interest", true) }; filters += "interest" }
        if (ql.contains("bank account")) { picked = picked.filter { it.kind.contains("bank account", true) }; filters += "from your bank account" }
        val party = partyFilter(ql, st)
        party?.let { (name, ts) -> picked = picked.filter { it in ts }; filters += name }
        // "How much was the Larkspur Hardware transaction?" when no row names Larkspur: not the statement's totals.
        if (party == null) NAMED_PARTY.find(q)?.groupValues?.get(1)?.let { name ->
            val first = name.split(' ').first().lowercase()
            if (first !in MONTH_WORDS && st.txns.none { t -> listOfNotNull(t.party, t.kind).any { it.lowercase().contains(first) } })
                return rec(Outcome.MISSING, "I couldn't find a transaction for $name in this statement.")
        }
        val what = filters.joinToString(", ").ifEmpty { "transactions" }

        EXTREME.find(ql)?.let { m -> return extreme(st, picked, m, ql) }
        if (HOW_MANY.containsMatchIn(ql)) return countAnswer(st, picked, what)
        if (HOW_MUCH.containsMatchIn(ql)) return totalAnswer(st, picked, what, ql)
        if (YES_NO.containsMatchIn(ql)) {
            if (picked.isEmpty()) return rec(Outcome.ANSWERED, "No, there are no $what in this statement.")
            return listAnswer(st, picked, what, null, lead = "Yes. ")
        }
        return listAnswer(st, picked, what, null)
    }

    private fun byDate(ql: String, st: Statement, day: LocalDate, dir: Int?): AnswerRecord {
        val onDay = st.txns.filter { it.date == day }
        if (BALANCE_WORD.containsMatchIn(ql)) {
            val last = st.txns.lastOrNull { !it.date.isAfter(day) } ?: return rec(Outcome.MISSING, "The statement has no balance for ${fmt(day)}.")
            val text = "Balance at the end of ${fmt(day)}: ${money(last.balance ?: BigDecimal.ZERO, st)}."
            return rec(Outcome.ANSWERED, text, cites = listOf(cite(last.row.cells.lastOrNull { it != null } ?: last.amountCell)))
        }
        if (onDay.isEmpty()) {
            val near = st.txns.map { it.date }.distinct().sortedBy { kotlin.math.abs(it.toEpochDay() - day.toEpochDay()) }.take(2).sorted()
            return rec(Outcome.MISSING, "No transactions on ${fmt(day)}." + if (near.isNotEmpty()) " Nearest days with some: ${near.joinToString(" and ") { fmt(it) }}." else "")
        }
        val picked = dir?.let { d -> onDay.filter { if (d > 0) it.isCredit else !it.isCredit } } ?: onDay
        val what = when (dir) { 1 -> "money received"; -1 -> "money out"; else -> "transactions" }
        if (HOW_MUCH.containsMatchIn(ql) && !HOW_MANY.containsMatchIn(ql)) return totalAnswer(st, picked, "$what on ${fmt(day)}")
        if (HOW_MANY.containsMatchIn(ql)) return countAnswer(st, picked, "$what on ${fmt(day)}")
        return listAnswer(st, picked, what, day)
    }

    /** "4 transactions on 7 Mar 2024: 2 in (Rs 3,500.00), 2 out (Rs 469.00)." then up to 5 rows. */
    private fun listAnswer(st: Statement, picked: List<Txn>, what: String, day: LocalDate?, lead: String = ""): AnswerRecord {
        lastList = picked; lastStatement = st
        if (picked.isEmpty()) return rec(Outcome.MISSING, "No ${if (what == "transactions") "transactions" else what}" + (day?.let { " on ${fmt(it)}" } ?: "") + ".")
        val ins = picked.filter { it.isCredit }; val outs = picked.filter { !it.isCredit }
        val head = buildString {
            append(lead).append(counted(picked.size, what))
            day?.let { append(" on ").append(fmt(it)) }
            val parts = mutableListOf<String>()
            if (ins.isNotEmpty()) parts += "${ins.size} in (${money(sum(ins), st)})"
            if (outs.isNotEmpty()) parts += "${outs.size} out (${money(sum(outs).abs(), st)})"
            if (parts.isNotEmpty()) append(": ").append(parts.joinToString(", "))
            append('.')
        }
        val shown = picked.take(MAX_ROWS)
        val lines = shown.map { t -> "• " + rowLine(t, st, withDate = day == null) }
        val more = if (picked.size > MAX_ROWS) listOf("+ ${picked.size - MAX_ROWS} more") else emptyList()
        val tail = if (day != null) picked.last().balance?.let { listOf("Balance at end of day: ${money(it, st)}") } ?: emptyList() else emptyList()
        val display = (listOf(head) + lines + more + tail).joinToString("\n")
        val speech = (listOf(head) + shown.take(3).map { rowLine(it, st, withDate = day == null) } + if (picked.size > 3) listOf("Say more to hear the rest") else emptyList()).joinToString(". ")
        return rec(Outcome.ANSWERED, display, speech, sources(picked), listOf("${picked.size} rows; in and out totals added") + rowsUsed(picked, st) + note(st))
    }

    /** Every row a sum or count used, one line each (date, time, who, amount), so the working can be checked. */
    private fun rowsUsed(picked: List<Txn>, st: Statement): List<String> {
        val lines = picked.take(MAX_CALC_ROWS).map { rowLine(it, st, withDate = true) }
        return if (picked.size > MAX_CALC_ROWS) lines + "+ ${picked.size - MAX_CALC_ROWS} more rows" else lines
    }

    /** Source passages for the rows used; the evidence sheet says when there are more than it shows. */
    private fun sources(picked: List<Txn>) = picked.take(MAX_CITES).map { cite(it.amountCell) }

    private fun rowLine(t: Txn, st: Statement, withDate: Boolean): String {
        val `when` = if (withDate) fmt(t.date) + (t.time?.let { ", $it" } ?: "") else t.time ?: fmt(t.date)
        return "$`when`, ${who(t)}, ${Money.format(t.amount, st.currency, sign = true)}"
    }

    private fun who(t: Txn): String {
        val p = t.party ?: return t.kind.lowercase().replaceFirstChar { it.uppercase() }.ifEmpty { "entry" }
        val w = when {
            t.partyWord == null -> if (t.isCredit) "from" else "to"
            t.partyWord!!.contains("from") -> "from"
            t.partyWord!!.contains(" at") || t.partyWord == "merchant" -> "at"
            else -> "to"
        }
        val kind = when {
            t.kind.contains("interest", true) -> "interest"
            else -> if (t.isCredit) "received" else if (w == "at") "paid" else "sent"
        }
        return "$kind $w $p"
    }

    private fun detail(st: Statement, t: Txn): AnswerRecord {
        lastStatement = st
        val sb = StringBuilder()
        sb.append(fmt(t.date)).append(t.time?.let { ", $it" } ?: "").append(": ")
        sb.append(Money.format(t.amount, st.currency, sign = true)).append(", ").append(who(t)).append('.')
        val extra = listOfNotNull(
            t.upi?.let { "UPI ID $it" },
            t.reference?.let { "Reference $it" },
            t.txnId?.let { "Transaction ID $it" },
            t.balance?.let { "Balance after: ${money(it, st)}" },
        )
        if (extra.isNotEmpty()) sb.append(' ').append(extra.joinToString(". ")).append('.')
        return rec(Outcome.ANSWERED, sb.toString(), cites = listOf(cite(t.amountCell)))
    }

    private fun countAnswer(st: Statement, picked: List<Txn>, what: String): AnswerRecord {
        lastList = picked; lastStatement = st
        val ins = picked.filter { it.isCredit }; val outs = picked.filter { !it.isCredit }
        val text = when {
            picked.isEmpty() -> "None: no $what in this statement."
            ins.isEmpty() -> "${counted(picked.size, what)}: ${money(sum(outs).abs(), st)} out."
            outs.isEmpty() -> "${counted(picked.size, what)}: ${money(sum(ins), st)} in."
            else -> "${counted(picked.size, what)}: ${ins.size} in (${money(sum(ins), st)}), ${outs.size} out (${money(sum(outs).abs(), st)})."
        }
        return rec(Outcome.CALCULATED, text, cites = sources(picked), calc = listOf("${picked.size} rows counted") + rowsUsed(picked, st) + note(st))
    }

    private fun totalAnswer(st: Statement, picked: List<Txn>, what: String, asked: String = ""): AnswerRecord {
        lastList = picked; lastStatement = st
        if (picked.isEmpty()) return rec(Outcome.MISSING, "There are no $what in this statement.")
        val ins = picked.filter { it.isCredit }; val outs = picked.filter { !it.isCredit }
        val text = when {
            ins.isEmpty() -> "${money(sum(outs).abs(), st)} out, over ${plural(outs.size, "transaction")} ($what)."
            outs.isEmpty() -> "${money(sum(ins), st)} received, over ${plural(ins.size, "transaction")} ($what)."
            else -> "${money(sum(ins), st)} in (${ins.size}) and ${money(sum(outs).abs(), st)} out (${outs.size}) ($what)." +
                if (DIFFERENCE.containsMatchIn(asked)) {
                    val net = sum(ins) - sum(outs).abs()
                    " That's ${money(net.abs(), st)} more ${if (net.signum() >= 0) "in than out" else "out than in"}."
                } else ""
        }
        val calc = listOf("${picked.size} rows added") + rowsUsed(picked, st) + note(st)
        return rec(Outcome.CALCULATED, text, cites = sources(picked), calc = calc)
    }

    private fun extreme(st: Statement, picked0: List<Txn>, m: MatchResult, ql: String): AnswerRecord {
        val big = m.groupValues[1].let { it.startsWith("big") || it.startsWith("larg") || it.startsWith("high") || it.startsWith("top") || it.startsWith("max") }
        // "Biggest payment" is money out unless the question says received.
        val picked = if (direction(ql) == null) picked0.filter { !it.isCredit }.ifEmpty { picked0 } else picked0
        if (picked.isEmpty()) return rec(Outcome.MISSING, "There are no matching transactions in this statement.")
        val sorted = picked.sortedBy { it.amount.abs() }.let { if (big) it.reversed() else it }
        val n = Regex("\\btop\\s+(\\d{1,2})\\b").find(ql)?.groupValues?.get(1)?.toInt()
        if (n != null && n > 1) return listAnswer(st, sorted.take(n), "largest", null)
        return detail(st, sorted.first())
    }

    private fun openingClosing(ql: String, st: Statement): AnswerRecord {
        val open = st.opening; val close = st.closing
        val wantsOpen = ql.contains("open") || !ql.contains("clos")
        val wantsClose = ql.contains("clos") || !ql.contains("open") || ql.contains(" and ")
        val parts = mutableListOf<String>()
        if (wantsOpen && open != null) parts += "Opening balance ${money(open, st)}"
        if (wantsClose && close != null) parts += "closing balance ${money(close, st)}"
        if (parts.isEmpty()) return rec(Outcome.MISSING, "The statement doesn't show a balance.")
        val text = parts.joinToString(", ").replaceFirstChar { it.uppercase() } + "."
        val cites = listOfNotNull(st.txns.first().row.cells.lastOrNull { it != null }, st.txns.last().row.cells.lastOrNull { it != null }).map { cite(it) }
        return rec(Outcome.ANSWERED, text, cites = cites, calc = listOf("Opening = first balance ${money(st.txns.first().balance ?: BigDecimal.ZERO, st)} minus first amount ${Money.format(st.txns.first().amount, st.currency, true)}") + note(st))
    }

    private fun balanceExtreme(ql: String, st: Statement): AnswerRecord? {
        val withBal = st.txns.filter { it.balance != null }.ifEmpty { return null }
        val low = ql.contains("low") || ql.contains("min")
        val t = if (low) withBal.minBy { it.balance!! } else withBal.maxBy { it.balance!! }
        val text = "${if (low) "Lowest" else "Highest"} balance: ${money(t.balance!!, st)}, on ${fmt(t.date)}${t.time?.let { " at $it" } ?: ""}."
        return rec(Outcome.ANSWERED, text, cites = listOf(cite(t.row.cells.lastOrNull { it != null } ?: t.amountCell)))
    }

    /** People or shops named in the question that appear as the other side of transactions. */
    private fun partyFilter(ql: String, st: Statement): Pair<String, Set<Txn>>? {
        val words = Text.contentTokens(ql).filter { it.length >= 4 && it !in GENERIC }.toSet()
        if (words.isEmpty()) return null
        val hits = st.txns.filter { t -> t.party?.let { p -> Text.contentTokens(p).any { it in words } } == true }
        if (hits.isEmpty()) return null
        val name = hits.groupingBy { it.party!! }.eachCount().maxBy { it.value }.key
        return name to hits.toSet()
    }

    // ------------------------------------------------------------------ rows and columns by position or name

    /** "amount of the 3rd transaction", "balance after the 3rd row", "what's in the Amount column on the last row?" */
    private fun rowByPosition(ql: String, table: DocTable): AnswerRecord? {
        val m = ROW_POSITION.find(ql) ?: return null
        val i = ordinal(m.groupValues[1].ifEmpty { m.groupValues[2] }, table.rows.size) ?: return null
        val row = table.rows.getOrNull(i) ?: return rec(Outcome.MISSING, "There are only ${table.rows.size} rows in this table.")
        val col = askedColumn(ql, table)
        if (col == -1) return missingColumn(ql, table)
        if (col == null) {
            val parts = table.columns.indices.mapNotNull { k -> row.text(k)?.let { "${colName(table, k)}: ${it.lines().first()}" } }
            return rec(Outcome.ANSWERED, "Row ${row.number}: " + parts.joinToString("; ") + ".", cites = row.cells.filterNotNull().take(1).map { cite(it) })
        }
        val cell = row.cells.getOrNull(col)
        val name = colName(table, col)
        if (cell == null || cell.text.isBlank()) return rec(Outcome.ANSWERED, "Row ${row.number} has no $name.")
        return rec(Outcome.ANSWERED, "${shown(cell, null)} ($name, row ${row.number}).", cites = listOf(cite(cell)))
    }

    /** "total of the withdrawal column": adds that column's cells only, never totals rows or other columns. */
    private fun columnTotal(ql: String, table: DocTable, st: Statement?): AnswerRecord? {
        if (!COLUMN_TOTAL.containsMatchIn(ql)) return null
        val col = askedColumn(ql, table)
        if (col == -1) return missingColumn(ql, table)
        if (col != null) {
            val vals = table.rows.mapNotNull { r -> r.text(col)?.let { Money.parse(it) } }
            if (vals.isEmpty()) return null
            val role = Columns.roleOf(table.columns[col])
            val wantSign = if (role == ColumnRole.AMOUNT && st != null) direction(ql) else null
            val use = vals.filter { a -> wantSign == null || (wantSign > 0) == (a.value.signum() > 0) }
            val total = use.fold(BigDecimal.ZERO) { s, a -> s + a.value }
            val cur = use.firstNotNullOfOrNull { it.currency } ?: st?.currency
            return rec(Outcome.CALCULATED, "${Money.format(total.abs(), cur)}: the ${colName(table, col)} column added up over ${use.size} rows.", calc = listOf("${use.size} cells added"))
        }
        // A signed amount column asked as "debit" or "credit".
        if (st != null && direction(ql) != null) {
            val d = direction(ql)!!
            val picked = st.txns.filter { if (d > 0) it.isCredit else !it.isCredit }
            return totalAnswer(st, picked, if (d > 0) "money received" else "money out")
        }
        return null
    }

    /** "value date of the first row" on a table with no such column: name the columns it has. */
    private fun missingColumn(ql: String, table: DocTable): AnswerRecord? {
        if (askedColumn(ql, table) != -1) return null
        val names = table.columns.filter { !it.startsWith(DocTable.UNNAMED) }
        return rec(Outcome.MISSING, "This table has ${names.size} columns: ${table.columns.indices.filter { !table.columns[it].startsWith(DocTable.UNNAMED) }.joinToString(", ") { colName(table, it) }}. There's no ${askedColumnWord(ql)} column.")
    }

    /**
     * The column the question names: by its header words, or by meaning ("balance", "sent", "qty").
     * Returns -1 when the question names a kind of column the table does not have, null when it names none.
     */
    private fun askedColumn(ql: String, table: DocTable): Int? {
        val roles = table.columns.map { Columns.roleOf(it) }
        // Header words, longest header first ("value date" before "date").
        val byHeader = table.columns.indices.filter { !table.columns[it].startsWith(DocTable.UNNAMED) }
            .sortedByDescending { table.columns[it].length }
            .firstOrNull { k -> val h = Text.tokens(table.columns[k]).filter { it.length > 1 && it !in setOf("no", "of", "the", "and") }; h.isNotEmpty() && h.all { w -> Regex("\\b${Regex.escape(w)}\\b").containsMatchIn(ql) } }
        if (byHeader != null) return byHeader
        val role = when {
            Regex("value\\s*date").containsMatchIn(ql) -> ColumnRole.VALUE_DATE
            Regex("\\bbalance|\\bleft\\b|remaining").containsMatchIn(ql) -> ColumnRole.BALANCE
            Regex("\\b(debit|withdrawal|sent|spent|paid out)").containsMatchIn(ql) -> ColumnRole.DEBIT
            Regex("\\b(credit|deposit|received)").containsMatchIn(ql) -> ColumnRole.CREDIT
            Regex("\\b(qty|quantity)\\b").containsMatchIn(ql) -> ColumnRole.QUANTITY
            Regex("unit price|price each|\\brate\\b").containsMatchIn(ql) -> ColumnRole.UNIT_PRICE
            // "How much is one waiting chair?" is the price of a piece, not the line's amount for twelve.
            ColumnRole.UNIT_PRICE in roles && ONE_PIECE.containsMatchIn(ql) -> ColumnRole.UNIT_PRICE
            Regex("\\b(reference|ref|cheque)\\b").containsMatchIn(ql) -> ColumnRole.REFERENCE
            Regex("\\b(amount|how much)\\b").containsMatchIn(ql) -> ColumnRole.AMOUNT
            Regex("\\b(details|description|narration)\\b").containsMatchIn(ql) -> ColumnRole.DETAILS
            Regex("\\b(date|when)\\b").containsMatchIn(ql) -> ColumnRole.DATE
            else -> return null
        }
        roles.indexOf(role).takeIf { it >= 0 }?.let { return it }
        // A signed Amount column holds both money in and money out.
        if ((role == ColumnRole.DEBIT || role == ColumnRole.CREDIT) && ColumnRole.AMOUNT in roles) return roles.indexOf(ColumnRole.AMOUNT)
        if (role == ColumnRole.AMOUNT) roles.indexOfFirst { it == ColumnRole.DEBIT || it == ColumnRole.CREDIT }.takeIf { it >= 0 }?.let { return it }
        return if (role == ColumnRole.VALUE_DATE || role == ColumnRole.REFERENCE || role == ColumnRole.QUANTITY || role == ColumnRole.UNIT_PRICE) -1 else null
    }

    private fun askedColumnWord(ql: String): String = when {
        Regex("value\\s*date").containsMatchIn(ql) -> "Value date"
        Regex("\\b(reference|ref|cheque)\\b").containsMatchIn(ql) -> "Reference"
        Regex("\\b(qty|quantity)\\b").containsMatchIn(ql) -> "Quantity"
        Regex("unit price|price each|\\brate\\b").containsMatchIn(ql) -> "Unit price"
        else -> "such"
    }

    private fun colName(t: DocTable, k: Int): String {
        val h = t.columns[k].replace('\n', ' ').trim()
        return if (h.none { it.isLowerCase() }) h.lowercase().replaceFirstChar { it.uppercase() } else h
    }

    /** A cell as an answer: amounts written the same way everywhere ("+Rs 2,500.00"), other text as printed. */
    private fun shown(c: TableCell, currency: String?): String {
        val t = c.text.lines().first().trim()
        if (!Money.isMoney(t)) return t
        val a = Money.parse(t) ?: return t
        return Money.format(a.value, a.currency ?: currency, sign = a.signed)
    }

    // ------------------------------------------------------------------ other tables: items, fee charts

    private fun tableAnswer(q: String, ql: String, tables: List<DocTable>, statements: List<Statement>): AnswerRecord? {
        if (tables.isEmpty()) return null
        val itemTables = tables.filter { t -> t.columns.map { Columns.roleOf(it) }.let { ColumnRole.AMOUNT in it && (ColumnRole.QUANTITY in it || ColumnRole.UNIT_PRICE in it) } }
        for (t in tables) {
            rowByPosition(ql, t)?.let { if (ROW_POSITION.containsMatchIn(ql)) return it }
            columnTotal(ql, t, null)?.let { return it }
        }
        lastItem?.let { (t, r) ->
            if (!QTY_FOLLOW.containsMatchIn(ql)) return@let
            val k = t.columns.indexOfFirst { Columns.roleOf(it) == ColumnRole.QUANTITY }.takeIf { it >= 0 } ?: return@let
            val cell = r.cells.getOrNull(k) ?: return@let
            return rec(Outcome.ANSWERED, "${cell.text.trim()} of ${r.label}.", cites = listOf(cite(cell)))
        }
        if (itemTables.isNotEmpty()) {
            if (ITEMS.containsMatchIn(ql)) return itemsAnswer(itemTables)
            if (HOW_MANY_ITEMS.containsMatchIn(ql)) {
                val n = itemTables.sumOf { it.rows.size }
                return rec(Outcome.CALCULATED, "${plural(n, "item")}: " + itemTables.flatMap { it.rows }.take(MAX_ROWS).joinToString(", ") { it.label } + ".")
            }
            if (BARE_HOW_MUCH.matches(ql.trim())) {
                val total = itemTables.flatMap { it.totals }.lastOrNull()
                val cell = total?.cells?.lastOrNull { it != null && Money.isMoney(it.text) }
                if (cell != null) return rec(Outcome.ANSWERED, "${cell.text.trim()} (${total.label.ifEmpty { "Total" }}).", cites = listOf(cite(cell)))
            }
        }
        if (!COST_WORDS.containsMatchIn(ql)) return null
        return rowLookup(ql, tables)
    }

    /** "Extra storage (100 GB), 2 × $6.00 = $12.00". */
    private fun itemsAnswer(tables: List<DocTable>): AnswerRecord {
        val lines = mutableListOf<String>()
        val cites = mutableListOf<Citation>()
        for (t in tables) {
            val roles = t.columns.map { Columns.roleOf(it) }
            val desc = roles.indexOfFirst { it == ColumnRole.DETAILS || it == ColumnRole.ITEM || it == ColumnRole.OTHER }.takeIf { it >= 0 } ?: 0
            for (r in t.rows) {
                val name = r.text(desc)?.lines() ?: continue
                val qty = roles.indexOf(ColumnRole.QUANTITY).takeIf { it >= 0 }?.let { r.text(it) }
                val unit = roles.indexOf(ColumnRole.UNIT_PRICE).takeIf { it >= 0 }?.let { r.text(it) }
                val amt = roles.indexOf(ColumnRole.AMOUNT).takeIf { it >= 0 }?.let { r.text(it) }
                val calc = listOfNotNull(qty?.let { q -> unit?.let { "$q × $it" } }, amt).joinToString(" = ")
                val extra = name.drop(1).joinToString(" ").takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                lines += "${name.first()}${if (calc.isNotEmpty()) ", $calc" else ""}$extra"
                r.cells.filterNotNull().firstOrNull()?.let { cites += cite(it) }
            }
        }
        val total = tables.flatMap { it.totals }.lastOrNull()?.let { tr -> tr.cells.lastOrNull { it != null && Money.isMoney(it.text) }?.text?.trim()?.let { "Total: $it" } }
        val display = if (lines.size == 1) lines.single() + "." + (total?.let { " $it." } ?: "")
        else (listOf("${lines.size} items:") + lines.take(MAX_ROWS).map { "• $it" } + listOfNotNull(if (lines.size > MAX_ROWS) "+ ${lines.size - MAX_ROWS} more" else null, total)).joinToString("\n")
        return rec(Outcome.ANSWERED, display, cites = cites.take(MAX_ROWS))
    }

    /** "cost to clean the oven?", "blinds charge", "price of extra storage": the row whose name the question uses. */
    private fun rowLookup(ql: String, tables: List<DocTable>): AnswerRecord? {
        val qTokens = Text.contentTokens(ql).map { Text.stem(it) }.filter { it !in GENERIC_STEMS }.toSet()
        if (qTokens.isEmpty()) return null
        data class Hit(val t: DocTable, val r: TableRow, val words: Set<String>, val score: Double)
        val hits = tables.flatMap { t ->
            // Only rows whose own name shares a word with the question can match.
            rowsByName(t).let { byName -> qTokens.flatMapTo(java.util.TreeSet()) { byName[it].orEmpty() } }.map { t.rows[it] }.mapNotNull { r ->
                val labelCells = r.cells.withIndex().filter { (k, c) -> c != null && !Money.isMoney(c.text) && Columns.roleOf(t.columns[k]) !in setOf(ColumnRole.QUANTITY, ColumnRole.UNIT_PRICE, ColumnRole.AMOUNT) }
                val label = labelCells.joinToString(" ") { it.value!!.text.lines().first() }
                val lt = Text.contentTokens(label).map { Text.stem(it) }.toSet()
                if (lt.isEmpty()) return@mapNotNull null
                val common = lt.intersect(qTokens)
                // The row's own name (its last label cell: "Interior" under "Door") must be asked for.
                val own = Text.contentTokens(labelCells.last().value!!.text.lines().first()).map { Text.stem(it) }.toSet()
                if (common.isEmpty() || own.intersect(qTokens).isEmpty()) return@mapNotNull null
                Hit(t, r, common, common.size.toDouble() / lt.size + common.size * 0.1)
            }
        }
        val best = hits.maxByOrNull { it.score } ?: return null
        val ties = hits.filter { kotlin.math.abs(it.score - best.score) < 1e-9 && it !== best }
        // "Total amount in Pune" over 100 Pune rows: the words name many rows, so no single one of them is the answer.
        // A total or an average is worked out over all of them by TableEngine; more than can be shown side by side is no lookup either.
        val named = hits.count { it.t === best.t && it.words.containsAll(best.words) }
        if (named > SHOWN_TIES || (named > 1 && OVER_ROWS.containsMatchIn(ql))) return null
        // "Average amount in 2023": the year is when, not a shop that happens to be called "Store 2023".
        if (best.words.all { YEAR_WORD.matches(it) }) return null
        val col = askedColumn(ql, best.t)?.takeIf { it >= 0 }
            ?: best.t.columns.indices.lastOrNull { k -> best.r.text(k)?.let(Money::isMoney) == true }
            ?: return null
        val cell = best.r.cells.getOrNull(col) ?: return null
        val where = listOfNotNull(best.t.title, best.r.group).firstOrNull()
        fun labelOf(t: DocTable, r: TableRow, skip: Int) = r.cells.filterIndexed { k, c ->
            c != null && k != skip && !Money.isMoney(c.text) && c.text.any { it.isLetter() } && Columns.roleOf(t.columns[k]) != ColumnRole.QUANTITY
        }.joinToString(" › ") { it!!.text.lines().first() }
        val label = labelOf(best.t, best.r, col)
        lastItem = best.t to best.r
        var text = "${cell.text.trim()} for $label" + (where?.let { " ($it)" } ?: "") + "."
        // "price of extra storage" on an invoice line of 2: the price is per piece; the line total follows.
        val roles = best.t.columns.map { Columns.roleOf(it) }
        val unitK = roles.indexOf(ColumnRole.UNIT_PRICE); val qtyK = roles.indexOf(ColumnRole.QUANTITY)
        if (askedColumn(ql, best.t) == null && PRICE_ONLY.containsMatchIn(ql) && !Regex("\\b(total|amount|altogether|line)\\b").containsMatchIn(ql) && unitK >= 0 && qtyK >= 0) {
            val unit = best.r.cells.getOrNull(unitK); val qty = best.r.text(qtyK)?.trim()
            val qn = qty?.replace(",", "")?.toDoubleOrNull()
            if (unit != null && qn != null && qn != 1.0) {
                text = "${unit.text.trim()} each for $label, so ${cell.text.trim()} for $qty."
                return rec(Outcome.ANSWERED, text, cites = listOf(cite(unit)))
            }
        }
        if (ties.isNotEmpty()) {
            val alts = ties.take(2).mapNotNull { h -> h.t.columns.indices.lastOrNull { k -> h.r.text(k)?.let(Money::isMoney) == true }?.let { h.r.cells[it] }?.let { c -> "${c.text.trim()} for ${labelOf(h.t, h.r, -1)}" + (listOfNotNull(h.t.title, h.r.group).firstOrNull()?.let { " ($it)" } ?: "") } }
            if (alts.isNotEmpty()) text += " Also: " + alts.joinToString("; ") + "."
        }
        return rec(Outcome.ANSWERED, text, cites = listOf(cite(cell)))
    }

    // ------------------------------------------------------------------ helpers

    /** A day named in the question ("Nov 2", "2nd November", "02/11/2023"), in the statement's year when it gives none. */
    private fun questionDate(ql: String, st: Statement): LocalDate? {
        Transactions.parseDate(ql)?.let { return it }
        DAY_MONTH.find(ql)?.let { m -> return pick(st, MONTHS.indexOf(m.groupValues[2].take(3)) + 1, m.groupValues[1].toInt()) }
        MONTH_DAY.find(ql)?.let { m -> return pick(st, MONTHS.indexOf(m.groupValues[1].take(3)) + 1, m.groupValues[2].toInt()) }
        NUM_DAY_MONTH.find(ql)?.let { n -> return pick(st, n.groupValues[2].toInt(), n.groupValues[1].toInt()) }
        return null
    }

    private fun pick(st: Statement, month: Int, day: Int): LocalDate? {
        if (month !in 1..12) return null
        val years = st.txns.map { it.date.year }.distinct()
        return years.firstNotNullOfOrNull { y -> runCatching { LocalDate.of(y, month, day) }.getOrNull()?.takeIf { d -> st.txns.any { it.date == d } } }
            ?: years.firstNotNullOfOrNull { y -> runCatching { LocalDate.of(y, month, day) }.getOrNull() }
    }

    /** +1 money in, -1 money out, null either. */
    private fun direction(ql: String): Int? {
        val inn = IN_WORDS.containsMatchIn(ql); val out = OUT_WORDS.containsMatchIn(ql)
        return when { inn && !out -> 1; out && !inn -> -1; else -> null }
    }

    private fun ordinal(s: String, size: Int): Int? {
        val t = s.lowercase().trim()
        if (t.contains("last")) return if (t.contains("second")) size - 2 else size - 1
        ORDINALS.indexOf(t).takeIf { it >= 0 }?.let { return it }
        return Regex("(\\d{1,4})").find(t)?.groupValues?.get(1)?.toInt()?.minus(1)
    }

    private fun sum(ts: List<Txn>) = ts.fold(BigDecimal.ZERO) { s, t -> s + t.amount }
    private fun money(v: BigDecimal, st: Statement) = Money.format(v, st.currency)
    private fun note(st: Statement) = if (st.chained) emptyList() else listOf("This table may not have been read perfectly: some balances don't follow from the row before.")
    private fun fmt(d: LocalDate) = DAY.format(d)
    private fun plural(n: Int, w: String) = "$n ${if (n == 1) w else w + "s"}"

    /** "9 transactions", "3 transactions (money out, UPI)", "1 transaction (money out on 5 Mar 2024)". */
    private fun counted(n: Int, what: String): String {
        val rest = what.removePrefix("transactions").trim()
        return plural(n, "transaction") + if (rest.isEmpty()) "" else if (rest.startsWith("on ")) " $rest" else " ($rest)"
    }

    private fun cite(c: TableCell): Citation =
        Citation(c.doc.docId, c.doc.revision, c.doc.name, c.block.ordinal, c.block.locator, 0, c.block.text.length, c.block.text)

    private fun rec(outcome: Outcome, text: String, speech: String = text.replace("\n• ", ". ").replace('\n', ' '), cites: List<Citation> = emptyList(), calc: List<String> = emptyList()) =
        AnswerRecord(outcome, text, speech, citations = cites, calculation = calc)

    companion object {
        /** The words of each row's own name (its last label cell) → row numbers. */
        private fun rowsByName(t: DocTable): Map<String, List<Int>> = t.once("rowsByName") {
            val naming = t.columns.map { Columns.roleOf(it) !in setOf(ColumnRole.QUANTITY, ColumnRole.UNIT_PRICE, ColumnRole.AMOUNT) }
            val words = HashMap<String, Set<String>>() // the same name repeats over many rows
            val out = HashMap<String, MutableList<Int>>()
            t.rows.forEachIndexed { i, r ->
                val own = r.cells.withIndex().lastOrNull { (k, c) -> c != null && naming[k] && !Money.isMoney(c.text) }?.value?.text?.lines()?.first() ?: return@forEachIndexed
                for (w in words.getOrPut(own) { Text.contentTokens(own).map { Text.stem(it) }.toSet() }) out.getOrPut(w) { mutableListOf() } += i
            }
            out
        }

        /** Works out now what the first question about [t] would otherwise wait for. */
        fun prepare(t: DocTable) { rowsByName(t) }

        /** Questions worth trying on tables even when they are phrased as "explain …". */
        fun looksTabular(q: String): Boolean = q.lowercase().let { TXN_WORDS.containsMatchIn(it) || ROW_POSITION.containsMatchIn(it) || COLUMN_TOTAL.containsMatchIn(it) }

        private const val MAX_ROWS = 5
        private const val MAX_CITES = 12
        private const val MAX_CALC_ROWS = 60
        private val DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
        private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        private const val MON = "(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?"
        private val DAY_MONTH = Regex("\\b(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?$MON")
        private val MONTH_DAY = Regex("\\b$MON\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b(?!\\s*:)")
        private val NUM_DAY_MONTH = Regex("\\b(\\d{1,2})/(\\d{1,2})\\b(?!/)")
        private val ORDINALS = listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth")
        private const val ORD = "(first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|second last|last|\\d{1,4}(?:st|nd|rd|th)?)"
        private val ROW_POSITION = Regex("\\b(?:the\\s+)?$ORD\\s+(?:row|transaction|entry|line item|item|payment|line)\\b|\\brow\\s+(?:no\\.?\\s*|number\\s*|#)?(\\d{1,4})\\b")
        private val ORDINAL_ONLY = Regex("^(?:and\\s+)?(?:the\\s+)?$ORD(?:\\s+one)?\\s*\\??$")
        private val TOTAL_FOLLOW_UP = Regex("(?i)(?:and\\s+)?(?:how much\\s+)?(?:received|credited|came in|spent|paid|sent|debited|went out)\\s+(?:in total|altogether|in all)\\s*\\??")
        private val ONLY_FOLLOW_UP = Regex("^(?:and\\s+)?(?:only|just)\\b")
        private val ID_TOKEN = Regex("\\b(?=[A-Za-z0-9]*\\d)[A-Za-z]{0,3}\\d{6,}\\b")
        private val REF_WORDS = Regex("\\b(reference|ref|transaction id|txn|utr|upi ref)\\b")
        private val TXN_WORDS = Regex("\\b(transactions?|payments?|paid|pay|sent|send|spent|spend|received?|receive|credits?|credited|debits?|debited|withdrawals?|deposits?|upi|interest|cashback|money|spending|transfers?)\\b")
        private val IN_WORDS = Regex("\\b(received?|receive|got|credits?|credited|deposits?|incoming|money in|came in)\\b")
        private val OUT_WORDS = Regex("\\b(sent|send|spent|spend|paid|pay|payments?|debits?|debited|withdrawals?|outgoing|money out)\\b")
        private val HOW_MANY = Regex("\\bhow many\\b|\\bnumber of\\b|\\bcount\\b")
        private val DIFFERENCE = Regex("\\bmore\\b.*\\bthan\\b|\\bless\\b.*\\bthan\\b|\\bdifference\\b|\\bnet\\b|\\bsaved\\b")
        private val HOW_MUCH = Regex("\\bhow much\\b|\\btotal\\b|\\bsum\\b|\\baltogether\\b")
        private val YES_NO = Regex("^(?:are|is|was|were|did|do|does|have|has)\\b|\\bany\\b")
        private val EXTREME = Regex("\\b(biggest|largest|highest|top|maximum|max|smallest|lowest|least|minimum)\\b")
        private val BALANCE_WORD = Regex("\\bbalance\\b")
        private val BALANCE_EXTREME = Regex("\\b(lowest|highest|minimum|maximum)\\s+balance\\b")
        private val OPENING_CLOSING = Regex("\\b(opening|closing)\\b")
        private val BALANCE_ONLY = Regex("^(?:what(?:'s| is) (?:the |my )?)?balance\\??$")
        private val COLUMN_TOTAL = Regex("\\b(total|sum|add up)\\b.*\\bcolumn\\b|\\bcolumn\\b.*\\b(total|sum)\\b")
        private val TAX_WORDS = Regex("(?i)\\b(gst|igst|cgst|sgst|vat|tax(?:es)?)\\b")
        private val ITEMS = Regex("\\bwhat am i paying for\\b|\\bwhat (?:is|was) (?:this|the) (?:invoice|bill) for\\b|\\b(?:list|show)(?: me)? (?:the |all )?(?:line )?items\\b|\\bline items\\b|\\bwhat did i (?:buy|pay for|order)\\b|\\b(?:what|which) (?:items|products|services|things)\\b|\\bitems? (?:billed|bought|ordered|charged|purchased|included|listed)\\b|\\bwhat(?:'s| is| was)? (?:billed|charged|included)\\b")
        private val QTY_FOLLOW = Regex("^(?:and\\s+)?(?:how many(?: of)? (?:those|them|these|it|that)|how many (?:did i|were) (?:buy|bought|order|ordered|get)|(?:what|which) quantity\\s*\\??$|qty\\s*\\??$)")
        /** Rows one lookup answer can put side by side: the best one and two alternatives. */
        private const val SHOWN_TIES = 3
        private val YEAR_WORD = Regex("(?:19|20)\\d{2}")
        private val OVER_ROWS = Regex("\\b(?:total|sum|altogether|combined|average|mean|avg)\\b")
        private val ONE_PIECE = Regex("\\b(?:how much|price|cost|costs)\\b.*\\b(?:one|a single|per (?:piece|item|unit)|apiece|each$)\\b")
        private val PRICE_ONLY = Regex("\\b(price|cost|costs|rate)\\b")
        private val HOW_MANY_ITEMS = Regex("\\bhow many (?:line )?items\\b")
        private val BARE_HOW_MUCH = Regex("^(?:so |and )?(?:how much|total|amount)\\s*\\??$")
        private val COST_WORDS = Regex("\\b(price|cost|costs|charge|charges|charged|fee|fees|how much|rate|qty|quantity|unit price|amount)\\b")
        private val GENERIC = setOf("money", "transaction", "transactions", "payment", "payments", "sent", "spent", "received", "receive", "much", "many", "total", "times", "statement", "using", "account", "bank", "interest", "credit", "debit", "balance", "amount", "with", "from", "were", "made", "send", "paid")
        private val GENERIC_STEMS = setOf("price", "cost", "charg", "charge", "fee", "much", "rate", "amount", "total", "pay", "paid", "unit", "qty", "quantiti", "quantity", "clean", "item", "list", "per")
    }
}
