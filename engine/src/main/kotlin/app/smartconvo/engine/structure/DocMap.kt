package app.smartconvo.engine.structure

import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.index.ListMarkers
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite
import app.smartconvo.engine.table.Money
import app.smartconvo.engine.table.Tables
import app.smartconvo.engine.table.Transactions
import java.math.BigDecimal
import java.time.YearMonth

/**
 * The document map: what each block is (title, running text, list item, table cell, label and value,
 * address, contact line, page furniture), what kind of document it is, and a digest built only from
 * the document's own words. Every fact in the digest points at the block it came from and is checked
 * against it word for word; sums are cross-checked (items against the subtotal, subtotal plus tax
 * against the total). Nothing is made up: a fact that can't be confirmed is marked, not stated.
 */
object DocMap {
    enum class Element { TITLE, TEXT, LIST_ITEM, TABLE_CELL, KEY_VALUE, ADDRESS, CONTACT, FURNITURE }
    enum class Type(val word: String) { RESUME("résumé"), INVOICE("bill"), STATEMENT("statement"), LETTER("letter"), LAW("legal document"), MEDICAL("medical document"), GENERIC("document") }

    data class Fact(val label: String, val value: String, val citation: Citation?, val verified: Boolean, val corrected: Boolean = false)
    data class Digest(val doc: DocumentRevision, val type: Type, val summary: String?, val facts: List<Fact>, val warnings: List<String>) {
        val citations: List<Citation> get() = facts.mapNotNull { it.citation }.distinctBy { it.blockOrdinal }
    }

    private val CONTACT = Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+|\\+?\\d[\\d ()-]{8,}\\d|linkedin\\.com|github\\.com")
    private val ADDRESS = Regex("(?i)\\b\\d{5,6}\\b|\\b(road|rd\\.|street|st\\.|avenue|ave|lane|nagar|colony|sector|plot|floor|suite|apt|building|district)\\b")

    fun element(b: Block): Element = when {
        b.kind == BlockKind.FURNITURE -> Element.FURNITURE
        b.kind == BlockKind.CELL -> Element.TABLE_CELL
        b.kind == BlockKind.FIELD -> Element.KEY_VALUE
        b.kind == BlockKind.HEADING -> Element.TITLE
        ListMarkers.of(b.text.trimStart()) != null -> Element.LIST_ITEM
        CONTACT.containsMatchIn(b.text) && b.text.length < 200 -> Element.CONTACT
        b.text.lines().size >= 2 && b.text.lines().all { it.length <= 48 } && ADDRESS.containsMatchIn(b.text) -> Element.ADDRESS
        else -> Element.TEXT
    }

    fun type(doc: DocumentRevision): Type = when {
        Resume.of(doc).isResume() -> Type.RESUME
        Transactions.of(doc).isNotEmpty() -> Type.STATEMENT
        Parties.isBill(doc) -> Type.INVOICE
        Medical.isMedical(doc) -> Type.MEDICAL
        Letters.signer(doc) != null && Letters.recipient(doc) != null -> Type.LETTER
        doc.blocks.count { Regex("(?i)^\\s*(section|article|clause|chapter)\\s+\\d").containsMatchIn(it.text) || Outline.BARE_ACT.containsMatchIn(it.text) } >= 3 -> Type.LAW
        else -> Type.GENERIC
    }

    private val cache = java.util.WeakHashMap<DocumentRevision, Digest>()

    /** The digest, with the person's corrections applied on top. */
    fun digest(doc: DocumentRevision, corrections: Corrections? = null, today: YearMonth = YearMonth.now()): Digest {
        val base = synchronized(cache) { cache.getOrPut(doc) { build(doc, today) } }
        return corrections?.applyTo(base) ?: base
    }

    private fun build(doc: DocumentRevision, today: YearMonth): Digest = when (type(doc)) {
        Type.RESUME -> resume(doc, today)
        Type.INVOICE -> invoice(doc)
        Type.STATEMENT -> statement(doc)
        else -> Digest(doc, type(doc), null, emptyList(), emptyList())
    }

    // ------------------------------------------------------------------ per type

    private fun resume(doc: DocumentRevision, today: YearMonth): Digest {
        val r = Resume.of(doc)
        val facts = mutableListOf<Fact>()
        r.name?.let { facts += fact(doc, "Name", it, r.nameBlock) }
        val cur = r.jobs.sortedByDescending { it.start }.firstOrNull()
        if (cur != null) {
            cur.role?.let { facts += fact(doc, "Role", it, cur.block) }
            cur.company?.let { facts += fact(doc, "Company", it, cur.block) }
        }
        val top = r.education.minByOrNull { it.level.ordinal }
        top?.let { facts += fact(doc, "Education", it.degree, it.block) }
        val name = r.name ?: "This person"
        val parts = mutableListOf<String>()
        if (cur != null) parts += (if (cur.end == null) "currently " else "most recently ") + cur.label()
        if (r.jobs.isNotEmpty()) {
            val first = r.jobs.minOf { it.start }
            val years = (java.time.temporal.ChronoUnit.MONTHS.between(first, today) / 12).toInt()
            if (years >= 1) parts += "working since ${first.year}"
        }
        top?.let { parts += "with a ${it.label()}" }
        val summary = if (parts.isEmpty()) null else "$name's résumé: " + parts.joinToString(", ") + "."
        return Digest(doc, Type.RESUME, summary, facts, emptyList())
    }

    private fun invoice(doc: DocumentRevision): Digest {
        val facts = mutableListOf<Fact>()
        val warnings = mutableListOf<String>()
        val parties = Parties.of(doc)
        parties.firstOrNull { it.role == Parties.Role.SELLER }?.let { facts += fact(doc, "From", it.name, it.block) }
        parties.firstOrNull { it.role == Parties.Role.BILL_TO }?.let { facts += fact(doc, "Billed to", it.name, it.block) }
        var labelledTotal: Pair<String, Block>? = null
        for ((label0, v, b) in labelValues(doc)) {
            val label = label0.lowercase()
            when {
                Regex("invoice (no|number|#)|bill (no|number)|receipt (no|number)").containsMatchIn(label) -> if (facts.none { it.label == "Number" }) facts += fact(doc, "Number", v, b)
                Regex("sub\\s?-?total").containsMatchIn(label) -> {}
                Regex("\\b(grand total|total|amount due|balance due|net payable)\\b").containsMatchIn(label) && Money.isMoney(v) -> labelledTotal = v to b
                Regex("\\bdue\\b").containsMatchIn(label) -> if (facts.none { it.label == "Due" }) facts += fact(doc, "Due", v, b)
                Regex("date").containsMatchIn(label) -> if (facts.none { it.label == "Date" }) facts += fact(doc, "Date", v, b)
            }
        }
        val tables = Tables.of(doc)
        val totalRow = tables.flatMap { it.totals }.lastOrNull { Regex("(?i)\\b(grand\\s+)?total\\b|amount due|net payable").containsMatchIn(it.label + " " + it.cells.filterNotNull().joinToString(" ") { c -> c.text }) && !Regex("(?i)sub\\s?-?total").containsMatchIn(it.label + it.cells.filterNotNull().joinToString(" ") { c -> c.text }) }
        val totalCell = totalRow?.cells?.filterNotNull()?.lastOrNull { Money.isMoney(it.text) }
        totalCell?.let { c -> facts += fact(doc, "Total", c.text.trim(), c.block) } ?: labelledTotal?.let { (v, b) -> facts += fact(doc, "Total", v, b) }
        // Cross-checks: the items add up to the subtotal, and the subtotal plus the other lines to the total.
        val itemsTable = tables.firstOrNull { t -> t.rows.isNotEmpty() && t.rows.all { r -> r.cells.filterNotNull().any { Money.isMoney(it.text) } } }
        if (itemsTable != null) {
            val amounts = itemsTable.rows.mapNotNull { r -> r.cells.filterNotNull().lastOrNull { Money.isMoney(it.text) }?.let { Money.parse(it.text)?.value } }
            val sum = amounts.fold(BigDecimal.ZERO) { a, v -> a + v }
            val lines = itemsTable.totals.map { r -> r to r.cells.filterNotNull().joinToString(" ") { it.text } }
            val sub = lines.firstOrNull { (_, t) -> Regex("(?i)sub\\s?-?total").containsMatchIn(t) }?.first?.cells?.filterNotNull()?.lastOrNull { Money.isMoney(it.text) }?.let { Money.parse(it.text)?.value }
            val total = totalCell?.let { Money.parse(it.text)?.value }
            if (sub != null && amounts.size == itemsTable.rows.size && sum.compareTo(sub) != 0) warnings += "The items add up to ${Money.format(sum, null)}, but the subtotal says ${Money.format(sub, null)}."
            if (sub != null && total != null) {
                val extras = lines.filter { (_, t) -> !Regex("(?i)sub\\s?-?total|\\btotal\\b|amount due|balance|paid").containsMatchIn(t) }
                    .mapNotNull { (r, t) -> r.cells.filterNotNull().lastOrNull { Money.isMoney(it.text) }?.let { c -> Money.parse(c.text)?.value?.let { v -> if (Regex("(?i)discount|less|rebate").containsMatchIn(t)) v.abs().negate() else v } } }
                val expect = extras.fold(sub) { a, v -> a + v }
                if (extras.isNotEmpty() && expect.compareTo(total) != 0) warnings += "The subtotal and charges add up to ${Money.format(expect, null)}, but the total says ${Money.format(total, null)}."
            }
            facts += Fact("Items", itemsTable.rows.size.toString(), null, verified = true)
        }
        val from = facts.firstOrNull { it.label == "From" }?.value
        val to = facts.firstOrNull { it.label == "Billed to" }?.value
        val total = facts.firstOrNull { it.label == "Total" }?.value
        val due = facts.firstOrNull { it.label == "Due" }?.value
        val n = facts.firstOrNull { it.label == "Items" }?.value?.toInt()
        val summary = buildString {
            append(kindOf(doc))
            from?.let { append(" from $it") }
            to?.let { append(" to $it") }
            total?.let { append(" for $it") }
            due?.let { append(", due $it") }
            append(".")
            if (n != null && n > 0) append(" It lists ${if (n == 1) "one item" else "$n items"}.")
        }.takeIf { from != null || to != null || total != null }
        return Digest(doc, Type.INVOICE, summary, facts, warnings)
    }

    private fun statement(doc: DocumentRevision): Digest {
        val st = Transactions.of(doc).first()
        val first = st.txns.minOf { it.date }; val last = st.txns.maxOf { it.date }
        val fmt = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH)
        val inSum = st.credits.fold(BigDecimal.ZERO) { a, t -> a + t.amount }
        val outSum = st.debits.fold(BigDecimal.ZERO) { a, t -> a + t.amount.abs() }
        val summary = "A statement from ${fmt.format(first)} to ${fmt.format(last)}: ${st.txns.size} transactions, " +
            "${Money.format(inSum, st.currency)} in and ${Money.format(outSum, st.currency)} out."
        val warnings = if (st.chained) emptyList() else listOf("Some balances don't follow from the row before, so a row may have been misread.")
        return Digest(doc, Type.STATEMENT, summary, listOf(Fact("Transactions", st.txns.size.toString(), null, true)), warnings)
    }

    /** "A tax invoice", "A receipt": what the document calls itself near the top. */
    private fun kindOf(doc: DocumentRevision): String {
        val m = doc.blocks.take(8).firstNotNullOfOrNull { Regex("(?i)\\b(tax invoice|proforma invoice|invoice|receipt|quotation|estimate|purchase order|credit note|bill)\\b").find(it.text) }
        val w = m?.value?.lowercase() ?: "bill"
        return (if (w.first() in "aeiou") "An " else "A ") + w
    }

    /** Labelled values: layout fields plus "Label: value" lines in plain paragraphs (Word files). */
    fun labelValues(doc: DocumentRevision): List<Triple<String, String, Block>> {
        val out = mutableListOf<Triple<String, String, Block>>()
        for (b in doc.blocks) {
            if (b.kind == BlockKind.FURNITURE || b.kind == BlockKind.CELL) continue
            if (b.fields.isNotEmpty()) for (f in b.fields) out += Triple(f.label, b.text.substring(f.start, f.end).trim(), b)
            else for (line in b.text.lines()) LABEL_LINE.find(line.trim())?.let { m -> out += Triple(m.groupValues[1].trim(), m.groupValues[2].trim(), b) }
        }
        return out
    }
    private val LABEL_LINE = Regex("^([A-Za-z][A-Za-z ()%#./]{1,30}?)\\s*:\\s*(\\S.{0,80})$")

    /** A fact checked against its block: every word of the value must be there. */
    private fun fact(doc: DocumentRevision, label: String, value: String, block: Block?): Fact {
        if (block == null) return Fact(label, value, null, verified = false)
        val src = norm(block.text)
        val ok = Regex("[\\p{L}\\p{N}]+").findAll(value).all { norm(it.value) in src }
        return Fact(label, value, cite(doc, block), verified = ok)
    }

    private fun norm(s: String) = s.lowercase().replace(",", "").replace(' ', ' ')
}

/**
 * The person's own corrections to digest facts ("the total is 41,300, not 4,130"), kept per document and
 * label with every earlier version, so a correction can be undone. Stored by the app; nothing leaves the phone.
 */
class Corrections {
    private val versions = mutableMapOf<Pair<String, String>, MutableList<String>>()

    @Synchronized fun correct(docId: String, label: String, value: String) { versions.getOrPut(docId to label) { mutableListOf() } += value.trim() }

    /** Takes back the latest correction; returns the value now in force (null = the document's own). */
    @Synchronized fun undo(docId: String, label: String): String? {
        val list = versions[docId to label] ?: return null
        if (list.isNotEmpty()) list.removeAt(list.size - 1)
        if (list.isEmpty()) versions.remove(docId to label)
        return list.lastOrNull()
    }

    @Synchronized fun history(docId: String, label: String): List<String> = versions[docId to label].orEmpty().toList()

    @Synchronized fun applyTo(d: DocMap.Digest): DocMap.Digest {
        val mine = versions.filterKeys { it.first == d.doc.docId }
        if (mine.isEmpty()) return d
        val facts = d.facts.map { f -> mine[d.doc.docId to f.label]?.lastOrNull()?.let { f.copy(value = it, corrected = true, verified = true) } ?: f }
        val added = mine.filter { (k, _) -> d.facts.none { it.label == k.second } }.map { (k, v) -> DocMap.Fact(k.second, v.last(), null, true, corrected = true) }
        return d.copy(facts = facts + added)
    }

    /** One line per correction, for the app's private store: docId \t label \t v1 \u001f v2 … */
    @Synchronized fun save(): String = versions.entries.joinToString("\n") { (k, v) -> "${k.first}\t${k.second}\t${v.joinToString("\u001f")}" }

    @Synchronized fun load(text: String) {
        versions.clear()
        for (line in text.lines()) {
            val p = line.split('\t'); if (p.size != 3) continue
            versions[p[0] to p[1]] = p[2].split('\u001f').filter { it.isNotEmpty() }.toMutableList()
        }
    }
}
