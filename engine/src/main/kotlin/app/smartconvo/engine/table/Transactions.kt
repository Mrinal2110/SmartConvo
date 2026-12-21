package app.smartconvo.engine.table

import java.math.BigDecimal
import java.time.LocalDate

/** What a column holds, from its header words (and, for unnamed columns, its cells). */
enum class ColumnRole { DATE, VALUE_DATE, DETAILS, DEBIT, CREDIT, AMOUNT, BALANCE, REFERENCE, QUANTITY, UNIT_PRICE, ITEM, OTHER }

object Columns {
    fun roleOf(header: String): ColumnRole {
        val h = header.lowercase()
        return when {
            Regex("value\\s*date|posting\\s*date|posted").containsMatchIn(h) -> ColumnRole.VALUE_DATE
            Regex("\\bdate\\b|\\btxn\\s*dt\\b").containsMatchIn(h) -> ColumnRole.DATE
            Regex("balance").containsMatchIn(h) -> ColumnRole.BALANCE
            Regex("debit|withdraw|\\bdr\\b|paid\\s*out|money\\s*out").containsMatchIn(h) -> ColumnRole.DEBIT
            Regex("credit|deposit|\\bcr\\b|paid\\s*in|money\\s*in").containsMatchIn(h) -> ColumnRole.CREDIT
            Regex("unit\\s*price|\\brate\\b|price\\s*each|^price$").containsMatchIn(h) -> ColumnRole.UNIT_PRICE
            Regex("\\bqty\\b|quantity|\\bunits?\\b").containsMatchIn(h) -> ColumnRole.QUANTITY
            Regex("\\bref|cheque|chq|utr").containsMatchIn(h) -> ColumnRole.REFERENCE
            Regex("details|description|narration|particulars|remarks").containsMatchIn(h) -> ColumnRole.DETAILS
            Regex("amount|total|price|charge|fee|cost").containsMatchIn(h) -> ColumnRole.AMOUNT
            Regex("item|product|service").containsMatchIn(h) -> ColumnRole.ITEM
            else -> ColumnRole.OTHER
        }
    }
}

/** One statement entry. [amount] is signed: money in is positive, money out negative. */
class Txn(
    val row: TableRow,
    val date: LocalDate,
    val time: String?,
    /** First line of the details: "Money Sent using UPI", "Interest Received", "ATM WDL/SECUNDERABAD". */
    val kind: String,
    /** Who the money went to or came from, when the details say. */
    val party: String?,
    val partyWord: String?,
    val upi: String?,
    val txnId: String?,
    val reference: String?,
    val amount: BigDecimal,
    val balance: BigDecimal?,
    /** The cell the amount was read from (cited in answers). */
    val amountCell: TableCell,
) {
    val isCredit: Boolean get() = amount.signum() > 0
    val details: String get() = row.cells.filterNotNull().joinToString("\n") { it.text }
}

/** A table read as a bank or wallet statement. [chained] is true when every balance follows from the one before. */
class Statement(val table: DocTable, val txns: List<Txn>, val currency: String?, val chained: Boolean, val parts: List<DocTable> = listOf(table)) {
    val opening: BigDecimal? get() = txns.firstOrNull()?.let { t -> t.balance?.minus(t.amount) }
    val closing: BigDecimal? get() = txns.lastOrNull()?.balance
    val credits get() = txns.filter { it.isCredit }
    val debits get() = txns.filter { !it.isCredit }
}

/** Finds statements among a document's tables and reads their rows as transactions. */
object Transactions {
    private const val MON = "(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?"
    private val DMY_WORDS = Regex("(?i)\\b(\\d{1,2})(?:st|nd|rd|th)?[\\s-]+$MON[\\s,-]+(\\d{2,4})\\b")
    private val MDY_WORDS = Regex("(?i)\\b$MON\\s+(\\d{1,2})(?:st|nd|rd|th)?,?\\s+(\\d{4})\\b")
    private val NUMERIC = Regex("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4})\\b")
    private val ISO = Regex("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b")
    private val TIME = Regex("(?i)\\b(\\d{1,2}:\\d{2}(?::\\d{2})?\\s*(?:am|pm)?)\\b")
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val PARTY = Regex("(?i)^(sent to|paid to|received from|transferred to|transfer to|paid successfully at|paid at|merchant)\\s*:?\\s*(.+)$")
    private val KEY_VALUE = Regex("^([A-Za-z][A-Za-z .]{1,30}?)\\s*:\\s*(\\S.*)$")
    private val CREDIT_WORDS = Regex("(?i)received|credit|refund|cashback|interest|deposit|reversal|\\bcr\\b")

    private val cache = object : LinkedHashMap<String, List<Statement>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Statement>>?) = size > Tables.KEPT
    }

    fun of(doc: app.smartconvo.engine.DocumentRevision): List<Statement> = synchronized(cache) {
        cache.getOrPut(doc.key) { joinPages(Tables.of(doc).mapNotNull { read(it) }) }
    }

    /** A statement that runs over several pages repeats its header on each: same columns in a row means one statement. */
    private fun joinPages(list: List<Statement>): List<Statement> {
        val out = mutableListOf<Statement>()
        for (s in list) {
            val prev = out.lastOrNull()
            if (prev != null && prev.table.columns.map { it.trim().lowercase() } == s.table.columns.map { it.trim().lowercase() } && prev.currency == s.currency) {
                val txns = prev.txns + s.txns
                val chained = txns.zipWithNext().all { (a, b) -> a.balance == null || b.balance == null || (a.balance + b.amount).compareTo(b.balance) == 0 }
                out[out.size - 1] = Statement(prev.table, txns, prev.currency, chained, prev.parts + s.table)
            } else out += s
        }
        return out
    }

    /** Day-first unless the table shows otherwise (a first part above 12, or US dollars). */
    private fun dayFirst(table: DocTable, col: Int): Boolean {
        var dmy = 0; var mdy = 0
        for (r in table.rows) NUMERIC.find(r.text(col) ?: continue)?.let { m ->
            if (m.groupValues[1].toInt() > 12) dmy++
            if (m.groupValues[2].toInt() > 12) mdy++
        }
        return when {
            dmy > 0 -> true
            mdy > 0 -> false
            else -> Money.currencyIn(table.rows.flatMap { it.cells }.filterNotNull().joinToString(" ") { it.text }) != "$"
        }
    }

    fun parseDate(text: String, dayFirst: Boolean = true): LocalDate? {
        DMY_WORDS.find(text)?.let { m -> return safe(year(m.groupValues[3]), MONTHS.indexOf(m.groupValues[2].lowercase().take(3)) + 1, m.groupValues[1].toInt()) }
        MDY_WORDS.find(text)?.let { m -> return safe(m.groupValues[3].toInt(), MONTHS.indexOf(m.groupValues[1].lowercase().take(3)) + 1, m.groupValues[2].toInt()) }
        ISO.find(text)?.let { m -> return safe(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }
        NUMERIC.find(text)?.let { m ->
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt(); val y = year(m.groupValues[3])
            return if (dayFirst) safe(y, b, a) ?: safe(y, a, b) else safe(y, a, b) ?: safe(y, b, a)
        }
        return null
    }

    private fun year(s: String) = s.toInt().let { if (it < 100) 2000 + it else it }
    private fun safe(y: Int, m: Int, d: Int) = runCatching { LocalDate.of(y, m, d) }.getOrNull()

    fun read(table: DocTable): Statement? {
        if (table.rows.size < 2) return null
        val roles = table.columns.map { Columns.roleOf(it) }
        // Columns by header, or by content when the table has no header.
        fun byContent(test: (String) -> Boolean): Int? = table.columns.indices.firstOrNull { k ->
            val vals = table.rows.mapNotNull { it.text(k) }
            vals.size * 2 >= table.rows.size && vals.count(test) * 10 >= vals.size * 7
        }
        val dateCol = roles.indexOf(ColumnRole.DATE).takeIf { it >= 0 } ?: byContent { parseDate(it) != null } ?: return null
        val df = dayFirst(table, dateCol)
        val debitCol = roles.indexOf(ColumnRole.DEBIT).takeIf { it >= 0 }
        val creditCol = roles.indexOf(ColumnRole.CREDIT).takeIf { it >= 0 }
        val balanceCol = roles.indexOf(ColumnRole.BALANCE).takeIf { it >= 0 }
        val amountCol = roles.indexOf(ColumnRole.AMOUNT).takeIf { it >= 0 }
            ?: if (debitCol == null && creditCol == null) table.columns.indices.firstOrNull { k -> k != balanceCol && k != dateCol && byContent(Money::isMoney).let { it != null } && table.rows.count { r -> r.text(k)?.let(Money::isMoney) == true } * 10 >= table.rows.size * 7 } else null
        if (amountCol == null && debitCol == null && creditCol == null) return null
        // A price list (city, date, price, state) is not a statement: with no debit, credit or balance column, the table must
        // name an amount and describe each row ("Description", "Narration"), as a signed-amount statement export does.
        if (table.hasHeader && debitCol == null && creditCol == null && balanceCol == null &&
            (ColumnRole.DETAILS !in roles || amountCol == null || !Regex("(?i)amount|transaction|txn|value|\\bamt\\b").containsMatchIn(table.columns[amountCol]))) return null
        val detailsCol = roles.indexOf(ColumnRole.DETAILS).takeIf { it >= 0 }
            ?: table.columns.indices.firstOrNull { k -> k != dateCol && k != amountCol && k != balanceCol && k != debitCol && k != creditCol && roles[k] != ColumnRole.VALUE_DATE && roles[k] != ColumnRole.REFERENCE }
        val refCol = roles.indexOf(ColumnRole.REFERENCE).takeIf { it >= 0 }
        val currency = Money.currencyIn(table.rows.flatMap { it.cells }.filterNotNull().joinToString(" ") { it.text })
            ?: Money.currencyIn(table.doc.blocks.take(80).joinToString(" ") { it.text })

        val txns = mutableListOf<Txn>()
        for (r in table.rows) {
            val dateText = r.text(dateCol) ?: continue
            val date = parseDate(dateText, df) ?: continue
            val details = detailsCol?.let { r.text(it) }.orEmpty()
            var cell: TableCell? = null
            val amount: BigDecimal = when {
                amountCol != null -> {
                    cell = r.cells[amountCol] ?: continue
                    val a = Money.parse(cell.text) ?: continue
                    // Unsigned amounts take their direction from the details ("Money Received", "Interest").
                    if (a.signed) a.value else if (CREDIT_WORDS.containsMatchIn(details)) a.value.abs() else a.value.abs().negate()
                }
                else -> {
                    val d = debitCol?.let { r.cells[it] }?.takeIf { Money.parse(it.text)?.value?.signum() != 0 && Money.parse(it.text) != null }
                    val c = creditCol?.let { r.cells[it] }?.takeIf { Money.parse(it.text)?.value?.signum() != 0 && Money.parse(it.text) != null }
                    when {
                        d != null -> { cell = d; Money.parse(d.text)!!.value.abs().negate() }
                        c != null -> { cell = c; Money.parse(c.text)!!.value.abs() }
                        else -> continue
                    }
                }
            }
            val balance = balanceCol?.let { r.text(it) }?.let { Money.parse(it)?.value }
            val lines = details.lines().map { it.trim() }.filter { it.isNotEmpty() }
            var party: String? = null; var partyWord: String? = null
            var upi: String? = null; var txnId: String? = null; var ref = refCol?.let { r.text(it) }?.trim()
            for (l in lines.drop(1)) {
                PARTY.find(l)?.let { m -> if (party == null) { partyWord = m.groupValues[1].lowercase(); party = m.groupValues[2].trim() } }
                KEY_VALUE.find(l)?.let { m ->
                    val k = m.groupValues[1].lowercase().trim(); val v = m.groupValues[2].trim()
                    when {
                        k.startsWith("vpa") || k.startsWith("upi id") -> upi = v
                        k.startsWith("transaction id") || k == "txn id" -> txnId = v
                        k.startsWith("reference") || k.startsWith("ref") || k.startsWith("utr") || k.startsWith("upi ref") -> ref = v
                    }
                }
            }
            val kind = lines.firstOrNull() ?: ""
            // "UPI/DR/Rapido": the last part names the other side.
            if (party == null && kind.count { it == '/' } >= 2) party = kind.substringAfterLast('/').trim().takeIf { it.any(Char::isLetter) }
            txns += Txn(r, date, TIME.find(dateText)?.value?.uppercase()?.replace(Regex("\\s+"), " "), kind, party, partyWord, upi, txnId, ref, amount, balance, cell!!)
        }
        if (txns.size < 2 || txns.size * 10 < table.rows.size * 7) return null
        // A scan can lose a minus sign ("−404.31" read as "404.31"). Where the running balance moves by exactly the
        // amount the other way, the balance is right and the sign was lost: money out stays money out.
        for (i in 1 until txns.size) {
            val prev = txns[i - 1].balance ?: continue
            val t = txns[i]; val bal = t.balance ?: continue
            val delta = bal - prev
            if (delta.signum() != 0 && delta.compareTo(t.amount.negate()) == 0)
                txns[i] = Txn(t.row, t.date, t.time, t.kind, t.party, t.partyWord, t.upi, t.txnId, t.reference, delta, t.balance, t.amountCell)
        }
        val chained = txns.zipWithNext().all { (a, b) -> a.balance == null || b.balance == null || (a.balance + b.amount).compareTo(b.balance) == 0 }
        return Statement(table, txns, currency, chained)
    }
}
