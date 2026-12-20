package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.Synonyms
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.table.DocTable
import app.smartconvo.engine.table.Tables
import java.math.BigDecimal

/**
 * Product specification questions:
 *  - feature tick lists: "✓ 5G", "✕ Headphone jack" answer "does it support 5G?" with Yes / No;
 *  - comparison tables with models as columns (FL-240 | FL-310 | FL-415): pick the column(s) named in the
 *    question, the row asked about, then filter or operate ("price of FL-310", "compare FL-240 and FL-310",
 *    "which is the cheapest", "does FL-240 have an inverter compressor");
 *  - "what does IP68 mean": the document's own definition when it has one, otherwise an honest "not explained here".
 */
object SpecQuestions {
    private fun r(p: String) = Regex("(?i)$p")
    private val YES = Regex("^\\s*[✓✔☑√]\\s*(.+)$")
    private val NO = Regex("^\\s*[✕✗✘❌☒×]\\s*(.+)$")
    private val HAS_Q = r("^\\s*(?:does|do|is|are|can|will)\\s+(?:it|this|they|the [\\w -]{1,30}?)\\s+(?:have|has|support|supports|come with|include|includes|got|offer|offers|work with|there)\\s+(?:an?\\s+|the\\s+|any\\s+)?(.+?)\\s*\\??$|^\\s*is there (?:an?\\s+|any\\s+)?(.+?)\\s*\\??$|^\\s*(.+?)\\s+(?:hai kya|milta hai kya|support karta hai kya)\\s*\\??$|^\\s*(?!(?:what|how|who|whom|when|where|which|why|is|are|does|do|can)\\b)([\\p{L}][\\p{L}\\d -]{1,30}?)\\s*\\?\\s*$")
    private val MEANING = r("^\\s*(?:what does|what do)\\s+(.+?)\\s+(?:mean|stand for|refer to)\\s*\\??$|^\\s*(?:what is|what's)\\s+the\\s+(?:meaning|full form|expansion) of\\s+(.+?)\\s*\\??$|^\\s*(?:meaning|full form|expand)\\s+(?:of\\s+)?(.+?)\\s*\\??$|^\\s*(.+?)\\s+(?:ka|ki)\\s+(?:matlab|full form)\\s+(?:kya hai)?\\s*\\??$")
    private val MOST = r("\\b(?:which|what)\\b[\\w ]{0,25}\\b(?:most|biggest|largest|highest|maximum|max|best|more)\\b\\s*([\\w -]{0,30})|\\b(?:which|what)\\b[\\w ]{0,25}\\b(?:costliest|most expensive|heaviest|tallest|longest)\\b")
    private val LEAST = r("\\b(?:which|what)\\b[\\w ]{0,25}\\b(?:least|smallest|lowest|minimum|min|fewest|less)\\b\\s*([\\w -]{0,30})|\\b(?:which|what)\\b[\\w ]{0,25}\\b(?:cheapest|least expensive|lightest|shortest|most efficient)\\b")
    private val COMPARE = r("\\b(?:compare|comparison|difference between|differences between|vs\\.?|versus)\\b")

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? =
        meaning(q, docs) ?: ticks(q, docs) ?: comparison(q, docs)

    private fun cite(doc: DocumentRevision, b: Block, start: Int = 0, end: Int = b.text.length) =
        Citation(doc.docId, doc.revision, doc.name, b.ordinal, b.locator, start, end, b.text)

    private fun rec(text: String, cits: List<Citation>, outcome: Outcome = Outcome.ANSWERED) =
        AnswerRecord(outcome, text, text.replace(Regex("^- ", RegexOption.MULTILINE), ""), citations = cits)

    private fun words(s: String) = Text.contentTokens(s).filter { it !in FILLER }
    private val FILLER = setOf("it", "this", "model", "variant", "one", "phone", "product", "device", "which", "what", "does", "have", "has")

    // ------------------------------------------------------------------ ticks

    private fun ticks(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val m = HAS_Q.find(q) ?: return null
        val thing = m.groupValues.drop(1).first { it.isNotBlank() }.trim().trimEnd('?', '.')
        val want = words(thing).ifEmpty { return null }
        for (d in docs) for (b in d.blocks) {
            val yes = YES.find(b.text); val no = NO.find(b.text)
            val label = (yes ?: no)?.groupValues?.get(1)?.trim() ?: continue
            val have = words(label).flatMap { Synonyms.expand(it) }.toSet() + words(label)
            if (!want.all { w -> w in have || Synonyms.expand(w).any { it in have } }) continue
            val text = if (yes != null) "Yes, it has $label." else "No, it doesn't have ${label.replaceFirstChar { it.lowercase() }.let { if (it.firstOrNull()?.isUpperCase() == true) it else it }}."
            return rec(text, listOf(cite(d, b)))
        }
        return null
    }

    // ------------------------------------------------------------------ meaning of a short form

    private fun meaning(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val m = MEANING.find(q) ?: return null
        val term = m.groupValues.drop(1).first { it.isNotBlank() }.trim().trim('"', '“', '”', '?', '.').removePrefix("the ").trim()
        if (term.isEmpty() || term.length > 40 || Text.contentTokens(term).isEmpty() || term.lowercase() in setOf("that", "this", "it", "these", "those")) return null
        // Only short forms (APR, IP68, w.e.f.): defined words ("wages") are answered from the definitions.
        val shortForm = term.length <= 10 && !term.contains(' ') && (term.count { it.isUpperCase() } >= 2 || term.any { it.isDigit() } || term.contains('.'))
        if (!shortForm) return null
        val t = Regex.escape(term)
        val patterns = listOf(
            Regex("([A-Z][\\w-]*(?:\\s+(?:of|and|for|to|the|[A-Z][\\w-]*)){0,6})\\s*\\(\\s*$t\\s*\\)"),          // Annual Percentage Rate (APR)
            Regex("(?<![\\w])$t\\s*\\(([^)]{3,80})\\)"),                                                        // APR (Annual Percentage Rate)
            Regex("(?<![\\w])$t\\s*(?:[|–—:=]|-\\s)\\s*([^.\\n|]{3,120})"),                                      // APR – Annual …, EMI | Equated …
            Regex("(?i)(?<![\\w])$t\\s+(?:means|stands for|refers to|is short for|is defined as)\\s+([^.\\n]{3,160})"),
        )
        var mentioned: Pair<DocumentRevision, Block>? = null
        for (d in docs) for (b in d.blocks) {
            if (b.kind == BlockKind.FURNITURE) continue
            if (!Regex("(?i)(?<![\\w])$t(?![\\w])").containsMatchIn(b.text)) {
                // A glossary table: the term in one cell and its meaning in the next cell of the row.
                continue
            }
            if (mentioned == null) mentioned = d to b
            if (b.kind == BlockKind.CELL) {
                val next = d.blocks.firstOrNull { it.kind == BlockKind.CELL && it.locator.table == b.locator.table && it.locator.row == b.locator.row && it.locator.column == (b.locator.column ?: 0) + 1 }
                if (next != null && b.text.trim().equals(term, true)) return rec("$term means ${next.text.trim()}.", listOf(cite(d, next)))
            }
            if (b.kind == BlockKind.FIELD && b.text.substringBefore(':').trim().equals(term, true)) {
                val v = b.text.substringAfter(':').trim()
                if (v.isNotEmpty() && v.any { it.isLetter() } && !v.any { it.isDigit() }) return rec("$term means $v.", listOf(cite(d, b)))
            }
            for ((i, p) in patterns.withIndex()) {
                val mm = p.find(b.text) ?: continue
                val g = mm.groups[1] ?: continue
                val exp = g.value.trim().trimEnd(',', ';')
                if (exp.equals(term, true) || exp.length < 3) continue
                // "Annual Percentage Rate (APR)": the capitals of the expansion should spell the short form.
                if (i == 0 && !initialsFit(exp, term)) continue
                if (i == 1 && exp.any { it.isDigit() }) continue
                return rec("$term stands for $exp.", listOf(cite(d, b, g.range.first, g.range.last + 1)))
            }
        }
        val (d, b) = mentioned ?: return null
        return rec("Your document mentions $term but doesn't explain what it means.", listOf(cite(d, b)), Outcome.MISSING)
    }

    private fun initialsFit(exp: String, term: String): Boolean {
        val initials = exp.split(Regex("\\s+")).filter { it.isNotEmpty() && it[0].isUpperCase() }.joinToString("") { it[0].toString() }
        val letters = term.filter { it.isLetter() }.uppercase()
        return letters.isNotEmpty() && initials.uppercase().contains(letters.take(minOf(letters.length, initials.length)).ifEmpty { "#" }) && initials.length >= letters.length - 1
    }

    // ------------------------------------------------------------------ comparison tables

    /** A table whose columns after the first are models: named by the header row or by the first data row. */
    private class Spec(val table: DocTable, val models: List<String>, val modelCells: List<Block?>, val rows: List<app.smartconvo.engine.table.TableRow>)

    private fun specTables(docs: List<DocumentRevision>): List<Spec> = docs.flatMap { Tables.of(it) }.mapNotNull { t ->
        if (t.columns.size < 3) return@mapNotNull null
        // A data table with one row per company, vehicle or person (hundreds of rows) is not a model-comparison sheet.
        if (t.rows.size > 30) return@mapNotNull null
        val fromHeader = t.hasHeader && t.columns.drop(1).all { modelLike(it) }
        val first = t.rows.firstOrNull() ?: return@mapNotNull null
        val fromRow = !fromHeader && (1 until t.columns.size).all { k -> first.text(k)?.let(::modelLike) == true }
        if (!fromHeader && !fromRow) return@mapNotNull null
        val models = if (fromHeader) t.columns.drop(1) else (1 until t.columns.size).map { first.text(it)!! }
        val cells = if (fromHeader) models.map { null } else (1 until t.columns.size).map { first.cells.getOrNull(it)?.block }
        val rows = (if (fromHeader) t.rows else t.rows.drop(1)) + t.totals
        if (rows.size < 3) null else Spec(t, models, cells, rows)
    }

    /** The first column names the row's thing (Name, Vehicle, Flat, Employee…), so the header holds field names, not models. */
    private val ENTITY = Regex("(?i)^\\s*(name|vehicle|vehicle no\\.?|registration|reg\\.? no\\.?|flat|unit|employee|staff|customer|client|patient|student|member|tenant|company|person|id|s\\.? ?no\\.?|sr\\.? ?no\\.?|item|account)\\b")
    private fun entityRows(s: Spec): Boolean = s.table.hasHeader && ENTITY.containsMatchIn(s.table.columns.firstOrNull() ?: "")

    private fun modelLike(s: String): Boolean {
        val t = s.trim()
        if (t.length !in 2..24 || Money.isMoneyLike(t) || t.split(' ').size > 3 || !t.first().isLetterOrDigit()) return false
        // Ordinary column names (an invoice's Qty | Rate | Amount) are not models.
        if (Text.contentTokens(t).any { it in HEADER_WORDS }) return false
        return t.any { it.isDigit() } || t.first().isUpperCase()
    }
    private val HEADER_WORDS = setOf("qty", "quantity", "rate", "amount", "price", "total", "description", "date", "unit", "hsn", "sac",
        "tax", "gst", "cgst", "sgst", "igst", "balance", "debit", "credit", "item", "particular", "remark", "no", "sr", "serial", "value", "mrp", "discount", "time", "detail")

    private object Money { fun isMoneyLike(s: String) = app.smartconvo.engine.table.Money.isMoney(s) }

    private fun comparison(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val specs = specTables(docs).ifEmpty { return null }
        val ql = q.lowercase()
        for (s in specs) {
            val named = s.models.indices.filter { k -> Regex("(?<![\\w-])" + Regex.escape(s.models[k].lowercase()) + "(?![\\w-])").containsMatchIn(ql) }
            val asked = words(s.models.fold(ql) { acc, m -> acc.replace(m.lowercase(), " ") })
                .filter { it !in setOf("compare", "comparison", "difference", "between", "vs", "versus", "and", "model", "models", "cheapest", "costliest", "expensive", "most", "least", "best", "biggest", "largest", "smallest", "lowest", "highest", "lightest", "heaviest", "ki", "ka", "kitni", "kitna", "hai", "kya") }
            val row = bestRow(s, asked)
            val most = MOST.find(q); val least = LEAST.find(q)
            when {
                (most != null || least != null) && named.size != 1 -> {
                    val (rw, max) = superlativeRow(s, q, row) ?: continue
                    val vals = s.models.indices.mapNotNull { k -> number(rw.text(k + 1))?.let { k to it } }
                    if (vals.size < 2) continue
                    val pick = if (max) vals.maxByOrNull { it.second }!! else vals.minByOrNull { it.second }!!
                    val word = superlativeWord(q, max)
                    val v = rw.text(pick.first + 1)!!
                    return rec("The ${s.models[pick.first]} has the $word ${rw.label.lowercase()}: $v.", listOfNotNull(rw.cells.getOrNull(pick.first + 1)?.let { cite(it.doc, it.block) }))
                }
                COMPARE.containsMatchIn(q) && named.size >= 2 -> {
                    val rowsShown = if (row != null && asked.isNotEmpty()) listOf(row) else s.rows.take(8)
                    val lines = rowsShown.map { rw -> "- ${rw.label}: " + named.joinToString(" vs ") { k -> rw.text(k + 1) ?: "–" } }
                    val head = named.joinToString(" vs ") { s.models[it] }
                    return rec("$head:\n" + lines.joinToString("\n"), rowsShown.flatMap { rw -> named.mapNotNull { k -> rw.cells.getOrNull(k + 1)?.let { cite(it.doc, it.block) } } })
                }
                named.size == 1 && row != null -> {
                    val k = named.first()
                    val cell = row.cells.getOrNull(k + 1) ?: continue
                    val v = cell.text.trim()
                    val model = s.models[k]
                    val label = row.label
                    val yesNo = Regex("(?i)^(yes|no)$").find(v)?.value?.lowercase()
                    val text = when {
                        yesNo == "no" -> "No, the $model doesn't have ${label.replaceFirstChar { it.lowercase() }}."
                        yesNo == "yes" -> "Yes, the $model has ${label.replaceFirstChar { it.lowercase() }}."
                        // Rows are things (vehicles, flats, people) and columns their fields: say "AP28 EF 9012: Kilometres 25400",
                        // not "the AP28 EF 9012 of the Kilometres".
                        entityRows(s) -> "$label: $model $v."
                        else -> "The ${label.replaceFirstChar { it.lowercase() }} of the $model is $v."
                    }
                    return rec(text, listOf(cite(cell.doc, cell.block)))
                }
            }
        }
        return null
    }

    private fun bestRow(s: Spec, asked: List<String>): app.smartconvo.engine.table.TableRow? {
        if (asked.isEmpty()) return null
        val want = asked.flatMap { Synonyms.expand(it) + it }.toSet()
        return s.rows.map { rw -> rw to Text.contentTokens(rw.label).count { it in want || Synonyms.expand(it).any { e -> e in want } } }
            .filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }

    private fun superlativeRow(s: Spec, q: String, row: app.smartconvo.engine.table.TableRow?): Pair<app.smartconvo.engine.table.TableRow, Boolean>? {
        val ql = q.lowercase()
        fun named(vararg w: String) = s.rows.firstOrNull { rw -> w.any { it in rw.label.lowercase() } }
        return when {
            Regex("cheapest|least expensive|lowest price|lowest cost").containsMatchIn(ql) -> named("price", "cost", "mrp")?.let { it to false }
            Regex("costliest|most expensive|highest price").containsMatchIn(ql) -> named("price", "cost", "mrp")?.let { it to true }
            "lightest" in ql -> named("weight")?.let { it to false }
            "heaviest" in ql -> named("weight")?.let { it to true }
            "tallest" in ql -> named("height")?.let { it to true }
            "most efficient" in ql -> named("energy use", "consumption", "power")?.let { it to false }
            row != null -> row to (MOST.containsMatchIn(q))
            Regex("biggest|largest").containsMatchIn(ql) -> named("capacity", "size", "storage")?.let { it to true }
            Regex("smallest").containsMatchIn(ql) -> named("capacity", "size", "storage")?.let { it to false }
            else -> null
        }
    }

    private fun superlativeWord(q: String, max: Boolean): String {
        val m = Regex("(?i)\\b(cheapest|costliest|most expensive|least expensive|lightest|heaviest|tallest|most efficient|biggest|largest|smallest|highest|lowest|most|least|best)\\b").find(q)?.value?.lowercase()
        return when (m) {
            null, "most", "best" -> if (max) "highest" else "lowest"
            "least" -> "lowest"
            else -> m
        }
    }

    private fun number(s: String?): BigDecimal? {
        if (s == null) return null
        val m = Regex("(\\d[\\d,]*(?:\\.\\d+)?)").find(s) ?: return null
        return m.value.replace(",", "").toBigDecimalOrNull()
    }
}
