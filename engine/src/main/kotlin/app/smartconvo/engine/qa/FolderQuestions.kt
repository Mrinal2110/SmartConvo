package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.Citation
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.library.FolderLinks
import app.smartconvo.engine.library.FolderLinks.Kind
import java.math.BigDecimal

/**
 * Questions about a folder as one family of documents (two or more in scope):
 *   "how are these documents connected?"  → shared people, companies, references, amounts; amendments; versions
 *   "which documents mention Sharma Traders?"
 *   "was the invoice paid?"               → invoice total matched to a payment by reference or amount
 *   "summarise this folder"               → one line per document, then what links them
 */
object FolderQuestions {
    private fun r(p: String) = Regex("(?i)$p")
    private val CONNECTED = r("^(?:are|is|do|can you)\\s+(?:these|the|they|those|both|all)\\b[\\w ]{0,30}\\b(?:connected|linked|related|link|connect)\\b(?: (?:to each other|together|somehow|in any way))?\\s*[?.!]*$|\\b(?:how|in what way)\\s+(?:are|is|do)\\s+(?:these|the|they|those|all|this folder'?s?)\\b[\\w ]{0,30}\\b(?:connected|linked|related|tied|connect|link|relate)\\b|\\bwhat (?:links|connects|ties|relates) (?:them|these|the documents|the files)\\b|\\bwhat do (?:these|they|the documents|the files|all of them)[\\w ]{0,15} have in common\\b|\\b(?:common|shared) (?:details|things|points|items|info|information|names|references)\\b|\\b(?:links?|connections?|relations?) between (?:the |these )?(?:documents|files)\\b")
    private val MENTIONS = r("^\\s*(?:which|what) (?:documents?|files?|papers?|ones?) (?:mention|mentions|has|have|contain|contains|talk about|talks about|refer to|refers to|include|includes|name|names)\\s+(.+?)\\s*\\??$|^\\s*where (?:is|are) (.+?) mentioned\\s*\\??$")
    private val PAID = r("\\b(?:was|is|has|have|were)\\b[\\w ]{0,30}\\b(?:invoice|bill)\\b[\\w ./-]{0,30}\\b(?:paid|settled|cleared)\\b|\\bdid (?:i|we|they|he|she|you) (?:pay|settle|clear) (?:the |this |that )?(?:invoice|bill)\\b|\\b(?:invoice|bill)\\b[\\w ./-]{0,30}\\b(?:paid|payment status)\\b")
    private val OVERVIEW = r("\\b(?:summari[sz]e|summary of|overview of|what(?:'s| is) in)\\s+(?:this|the|my)\\s+folder\\b|\\b(?:summari[sz]e|summary of|overview of)\\s+(?:these|all|all the|the)\\s+(?:documents|files|papers)\\b|^\\s*what are these (?:documents|files)\\b")
    private val INVOICE = r("\\b(?:tax invoice|invoice|bill of supply|bill no|bill)\\b")
    private val TOTAL = r("\\b(?:grand total|total due|amount due|balance due|total payable|net payable|total amount|total)\\b")
    private val REF_IN_Q = Regex("(?<![\\w/-])(?=[A-Za-z0-9/-]*\\d)[A-Za-z0-9]+(?:[-/][A-Za-z0-9]+)+(?![\\w/-])|\\b[A-Z]{2,5}\\d{3,}\\b")
    private val AMOUNT = Regex("(?:₹|Rs\\.?|INR)\\s*(\\d{1,3}(?:,\\d{2,3})+(?:\\.\\d{1,2})?|\\d{3,}(?:\\.\\d{1,2})?)")

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        if (docs.size < 2) return null
        return when {
            OVERVIEW.containsMatchIn(q) -> overview(docs)
            CONNECTED.containsMatchIn(q) -> connected(docs)
            PAID.containsMatchIn(q) -> paid(q, docs)
            else -> MENTIONS.find(q)?.let { m -> mentions(m.groupValues.drop(1).first { it.isNotBlank() }, docs) }
        }
    }

    private fun name(d: DocumentRevision) = Templates.friendlyName(d.name)
    private fun names(ds: List<DocumentRevision>) = joinAnd(ds.map(::name))
    private fun joinAnd(xs: List<String>) = when (xs.size) { 0 -> ""; 1 -> xs[0]; else -> xs.dropLast(1).joinToString(", ") + " and " + xs.last() }

    private fun rec(outcome: Outcome, text: String, cits: List<Citation>) =
        AnswerRecord(outcome, text, text.replace(Regex("^- ", RegexOption.MULTILINE), ""), citations = cits.distinctBy { it.docId to it.blockOrdinal })

    private fun connected(docs: List<DocumentRevision>): AnswerRecord {
        val links = FolderLinks.links(docs)
        val rels = FolderLinks.relations(docs)
        if (links.isEmpty() && rels.isEmpty()) {
            return rec(Outcome.ANSWERED, "I couldn't find a name, reference, account or amount that these documents share. I still answer from all of them together, but each one stands on its own.", emptyList())
        }
        val lines = mutableListOf<String>()
        for (rl in rels.take(3)) lines += "${name(rl.from)} ${rl.verb} ${name(rl.to)}"
        val picked = links.filter { it.kind != Kind.AMOUNT }.take(6).ifEmpty { links.take(3) } +
            (if (links.any { it.kind != Kind.AMOUNT }) links.filter { it.kind == Kind.AMOUNT }.take(2) else emptyList())
        for (l in picked.distinct()) lines += "${l.value} (${l.kind.label}) is in ${names(l.docs)}"
        val text = "Here's what links them:\n" + lines.joinToString("\n") { "- $it" }
        return rec(Outcome.ANSWERED, text, picked.flatMap { l -> l.seen.map { it.citation } })
    }

    private fun mentions(phraseRaw: String, docs: List<DocumentRevision>): AnswerRecord? {
        val phrase = phraseRaw.trim().trimEnd('?', '.', '!').removePrefix("the ").removePrefix("The ")
        if (phrase.length < 3) return null
        val seen = FolderLinks.mentions(docs, phrase)
        if (seen.isEmpty()) return rec(Outcome.MISSING, "None of these documents mention $phrase.", emptyList())
        val text = if (seen.size == docs.size && docs.size > 2) "All of them mention $phrase." else "$phrase is mentioned in ${names(seen.map { it.doc })}."
        return rec(Outcome.ANSWERED, text.replaceFirstChar { it.uppercase() }, seen.map { it.citation })
    }

    /** The invoice's total: the amount on a "total" line (largest), else the largest amount in the document. */
    private fun invoiceTotal(d: DocumentRevision): Pair<BigDecimal, Citation>? {
        var best: Pair<BigDecimal, Citation>? = null
        var bestAny: Pair<BigDecimal, Citation>? = null
        for (b in d.blocks) for (m in AMOUNT.findAll(b.text)) {
            val v = BigDecimal(m.groupValues[1].replace(",", ""))
            val cit = Citation(d.docId, d.revision, d.name, b.ordinal, b.locator, m.range.first, m.range.last + 1, b.text)
            if (bestAny == null || v > bestAny.first) bestAny = v to cit
            val labelled = TOTAL.containsMatchIn(b.text) || (b.kind == BlockKind.CELL && b.header?.let { TOTAL.containsMatchIn(it) } == true)
            if (labelled && (best == null || v > best.first)) best = v to cit
        }
        return best ?: bestAny
    }

    private fun paid(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val ref = REF_IN_Q.find(q)?.value
        val refKey = ref?.uppercase()?.filter(Char::isLetterOrDigit)
        fun hasRef(d: DocumentRevision) = refKey != null && d.blocks.any { it.text.uppercase().filter(Char::isLetterOrDigit).contains(refKey) }
        fun title(d: DocumentRevision) = d.name + " " + d.blocks.take(3).joinToString(" ") { it.text.take(80) }
        val invoice = docs.firstOrNull { hasRef(it) && INVOICE.containsMatchIn(title(it)) }
            ?: docs.firstOrNull { INVOICE.containsMatchIn(title(it)) && (refKey == null || hasRef(it)) }
            ?: return null
        val (total, totalCit) = invoiceTotal(invoice) ?: return null
        val shown = "Rs " + Indian.group(total)
        val invoiceRef = refKey?.let { ref } ?: FolderLinks.values(invoice).entries.firstOrNull { it.key.first == Kind.REFERENCE }?.value?.first
        val invKey = invoiceRef?.uppercase()?.filter(Char::isLetterOrDigit)
        // A payment elsewhere: the same reference, or the same amount.
        for (d in docs) {
            if (d.docId == invoice.docId) continue
            for (b in d.blocks) {
                val key = b.text.uppercase().filter(Char::isLetterOrDigit)
                val byRef = invKey != null && invKey.length >= 4 && key.contains(invKey)
                val m = AMOUNT.findAll(b.text).firstOrNull { BigDecimal(it.groupValues[1].replace(",", "")).compareTo(total) == 0 }
                    ?: Regex("(?<![\\d,.])(\\d{1,3}(?:,\\d{2,3})+(?:\\.\\d{1,2})?)(?![\\d,])").findAll(b.text).firstOrNull { BigDecimal(it.groupValues[1].replace(",", "")).compareTo(total) == 0 }
                if (m == null && !byRef) continue
                val start = m?.range?.first ?: 0
                val end = m?.range?.last?.plus(1) ?: b.text.length
                val payCit = Citation(d.docId, d.revision, d.name, b.ordinal, b.locator, start, end, b.text)
                val how = when {
                    byRef && m != null -> "with the same reference and amount"
                    byRef -> "with the same reference"
                    else -> "for the same amount"
                }
                val line = b.text.replace(Regex("\\s+"), " ").trim().take(120)
                val text = "It looks paid. ${name(d)} shows a payment $how as the invoice${invoiceRef?.let { " $it" } ?: ""} ($shown): $line"
                return rec(Outcome.ANSWERED, text, listOf(totalCit, payCit))
            }
        }
        val text = "I couldn't find a payment of $shown${invoiceRef?.let { " for invoice $it" } ?: ""} in the other documents here."
        return rec(Outcome.ANSWERED, text, listOf(totalCit))
    }

    private fun overview(docs: List<DocumentRevision>): AnswerRecord {
        val lines = docs.map { d ->
            val head = d.blocks.firstOrNull { it.kind != BlockKind.FURNITURE }?.text?.lineSequence()?.firstOrNull()?.trim()?.take(70).orEmpty()
            val label = name(d)
            if (head.isNotBlank() && Text0.norm(head) != Text0.norm(label)) "$label: $head" else label
        }
        val links = FolderLinks.links(docs).filter { it.kind != Kind.AMOUNT }.take(3)
        val rels = FolderLinks.relations(docs).take(2)
        val tail = buildList {
            rels.forEach { add("${name(it.from)} ${it.verb} ${name(it.to)}.") }
            if (links.isNotEmpty()) add("They share " + joinAnd(links.map { it.value }) + ".")
        }
        val text = "This folder has ${docs.size} documents:\n" + lines.joinToString("\n") { "- $it" } + (if (tail.isEmpty()) "" else "\n" + tail.joinToString(" "))
        return rec(Outcome.ANSWERED, text, links.flatMap { l -> l.seen.map { it.citation } })
    }

    private object Text0 { fun norm(s: String) = s.lowercase().filter(Char::isLetterOrDigit) }

    /** 49560 → "49,560", 1234567.5 → "12,34,567.50" (Indian grouping). */
    private object Indian {
        fun group(v: BigDecimal): String {
            val s = v.setScale(2, java.math.RoundingMode.HALF_UP)
            val whole = s.toBigInteger().toString()
            val cents = s.toPlainString().substringAfter('.')
            val g = if (whole.length <= 3) whole else whole.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + whole.takeLast(3)
            return if (cents == "00") g else "$g.$cents"
        }
    }
}
