package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.structure.StructureQuestions.Companion.answered
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite

/**
 * Who a bill is to, from, and shipped to. A party is a label ("Bill to", "Ship to", "Sold by") with the party
 * under it or after it: as a heading over a paragraph, as one block "Bill to: Meera Kapoor …", or as a field.
 * The seller often has no label at all: it is the name block at the top of the page, before any party label.
 */
object Parties {
    enum class Role { BILL_TO, SHIP_TO, SELLER }

    data class Party(val role: Role, val name: String, val address: String?, val block: Block)

    fun isBill(doc: DocumentRevision): Boolean =
        doc.blocks.take(25).any { BILL_WORDS.containsMatchIn(it.text) } && doc.blocks.take(40).any { b -> labelOf(b.text) != null || TOTALISH.containsMatchIn(b.text) }

    fun of(doc: DocumentRevision): List<Party> {
        val blocks = doc.blocks.filter { it.kind != BlockKind.FURNITURE }
        val out = mutableListOf<Party>()
        var firstLabel = -1
        for ((i, b) in blocks.withIndex()) {
            val (role, rest) = labelOf(b.text) ?: continue
            if (firstLabel < 0) firstLabel = i
            val value = rest.ifBlank {
                blocks.getOrNull(i + 1)?.takeIf { it.kind == BlockKind.PARAGRAPH && labelOf(it.text) == null }?.text.orEmpty()
            }
            if (value.isBlank()) continue
            val src = if (rest.isBlank()) blocks[i + 1] else b
            val (name, address) = nameAndAddress(value)
            if (name.isNotEmpty() && out.none { it.role == role }) out += Party(role, name, address, src)
        }
        if (out.none { it.role == Role.SELLER }) {
            // The unlabelled block at the top: a name line, not the document title or a field.
            val top = blocks.take(if (firstLabel > 0) firstLabel else 8)
            val seller = top.firstOrNull { b ->
                val t = b.text.trim()
                b.kind != BlockKind.CELL && b.kind != BlockKind.FIELD && !BILL_WORDS.containsMatchIn(t) && labelOf(t) == null &&
                    t.lines().first().let { l -> l.any(Char::isLetter) && l.length <= 60 && l.count(Char::isDigit) <= 2 && '@' !in l && !PAGE.containsMatchIn(l) }
            }
            if (seller != null) {
                val next = blocks.getOrNull(blocks.indexOf(seller) + 1)?.takeIf { it.kind == BlockKind.PARAGRAPH && ADDRESSY.containsMatchIn(it.text) && labelOf(it.text) == null }
                val (name, inner) = nameAndAddress(seller.text)
                out += Party(Role.SELLER, name, inner ?: next?.let { addressOf(it.text) }, seller)
            }
        }
        return out
    }

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val s = q.lowercase().replace('’', '\'')
        if (DUE_Q.containsMatchIn(s)) dueDate(docs.filter { isBill(it) })?.let { return it }
        if (HOW_PAY.containsMatchIn(s)) payment(docs.filter { isBill(it) })?.let { return it }
        val role = when {
            SHIP_Q.containsMatchIn(s) -> Role.SHIP_TO
            SELLER_Q.containsMatchIn(s) -> Role.SELLER
            BUYER_Q.containsMatchIn(s) -> Role.BILL_TO
            else -> return null
        }
        if (LETTER.containsMatchIn(s)) return null
        val bills = docs.filter { isBill(it) }
        if (bills.isEmpty()) return null
        // In a mixed chat, only a question that names a bill is about one.
        if (bills.size < docs.size && !BILL_WORDS.containsMatchIn(s) && !Regex("\\b(bill|billed|ship|shipped|seller|vendor|supplier|buyer|customer)\\b").containsMatchIn(s)) return null
        val wantsAddress = ADDRESS_Q.containsMatchIn(s)
        for (d in bills) {
            val parties = of(d)
            val p = parties.firstOrNull { it.role == role }
                ?: if (role == Role.SHIP_TO) parties.firstOrNull { it.role == Role.BILL_TO }?.let { b -> return answered("No separate shipping address is given. It's billed to ${b.name}" + (b.address?.let { a -> ", $a" } ?: "") + ".", listOf(cite(d, b.block))) } ?: continue
                else continue
            val text = when {
                role == Role.SHIP_TO -> listOfNotNull(p.name, p.address).joinToString(", ")
                wantsAddress -> p.address?.let { "${p.name}, $it" } ?: "${p.name}. No address is given."
                else -> p.name
            }
            return answered(text.trimEnd('.') + ".", listOf(cite(d, p.block)))
        }
        return null
    }

    /** "By when should I pay?": the due-date field. */
    private fun dueDate(bills: List<DocumentRevision>): AnswerRecord? {
        for (d in bills) for (b in d.blocks) for (f in b.fields) {
            if (!DUE_LABEL.containsMatchIn(f.label)) continue
            val v = b.text.substring(f.start, f.end).trim()
            if (v.any(Char::isDigit)) return answered("$v.", listOf(cite(d, b, f.start, f.end)))
        }
        // Plain text has no typed fields: "Payment Due By: 28/03/2026" written as a label line.
        for (d in bills) for (b in d.blocks) for (m in LABEL_LINE.findAll(b.text)) {
            if (!DUE_LABEL.containsMatchIn(m.groupValues[1])) continue
            val g = m.groups[2]!!
            if (DATE_LIKE.containsMatchIn(g.value)) return answered("${g.value.trim()}.", listOf(cite(d, b, g.range.first, g.range.last + 1)))
        }
        return null
    }
    private val DATE_LIKE = Regex("(?i)\\b\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4}\\b|\\b\\d{1,2}(?:st|nd|rd|th)?\\s+(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)|\\b(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?\\s+\\d{1,2}\\b")
    private val LABEL_LINE = Regex("(?m)^[ \\t]*([^:\\n]{2,40}):[ \\t]*([^\\n]+?)[ \\t]*$")

    /** "How do I pay?": the line that gives the payment method or bank details. */
    private fun payment(bills: List<DocumentRevision>): AnswerRecord? {
        for (d in bills) {
            val b = d.blocks.filter { it.kind != BlockKind.FURNITURE }.firstOrNull { PAY_LINE.containsMatchIn(it.text) } ?: continue
            val text = Clean.text(b.text).replace(Regex("\\s*[·•|]\\s*"), "; ").replace(Regex("\\s+"), " ").trim().trimEnd('.')
            return answered("$text.", listOf(cite(d, b)))
        }
        return null
    }

    /** Label at the start of a block: role and the text after it. */
    fun labelOf(text: String): Pair<Role, String>? {
        val t = text.trim()
        val m = LABEL.find(t) ?: return null
        val word = m.groupValues[1].lowercase()
        val role = when {
            Regex("ship|deliver|consignee").containsMatchIn(word) -> Role.SHIP_TO
            Regex("from|by|seller|vendor|supplier|issued|pay to|remit|payee").containsMatchIn(word) -> Role.SELLER
            else -> Role.BILL_TO
        }
        return role to t.substring(m.range.last + 1).trim().trimStart(':', '-', '–').trim()
    }

    /** First line (or the words before the first number) is the name; the rest, joined, the address. */
    private fun nameAndAddress(value: String): Pair<String, String?> {
        val lines = value.lines().map { Clean.title(it) }.filter { it.isNotEmpty() }
        if (lines.size >= 2) {
            // A person over their company ("Meera Kapoor" / "Kapoor Interiors") are both the name.
            val second = lines[1]
            val both = second.none(Char::isDigit) && !ADDRESSY.containsMatchIn(second) && lines[0].none(Char::isDigit) && '@' !in second && lines.size >= 3
            val name = if (both) "${lines[0]}, $second" else lines[0]
            val rest = lines.drop(if (both) 2 else 1).filter { '@' !in it }
            return name to rest.joinToString(", ").ifEmpty { null }
        }
        val one = lines.firstOrNull() ?: return "" to null
        val cut = Regex("\\s(?=\\d)").find(one)?.range?.first
        return if (cut != null && cut > 3) one.substring(0, cut).trim() to one.substring(cut).trim() else one to null
    }

    private fun addressOf(text: String): String = text.lines().map { Clean.title(it) }
        .filter { it.isNotEmpty() && '@' !in it && !Regex("(?i)^(gstin|gst|pan|vat|tax id|phone|tel|mobile|email)\\b").containsMatchIn(it) }
        .joinToString(", ")

    private val LABEL = Regex("(?i)^(bill(?:ed)?\\s+to|invoice(?:d)?\\s+to|sold\\s+to|customer(?:\\s+details)?|client|buyer|recipient|ship(?:ped)?\\s+to|deliver(?:y|ed)?\\s+to|delivery\\s+address|consignee|billed\\s+by|sold\\s+by|from|seller|vendor|supplier|issued\\s+by|pay\\s+to|remit\\s+to|payee)\\b\\s*:?")
    private val BILL_WORDS = Regex("(?i)\\b(invoice|bill|receipt|quotation|estimate|purchase order|credit note|debit note)\\b")
    private val TOTALISH = Regex("(?i)\\b(total|amount due|balance due|subtotal)\\b")
    private val ADDRESSY = Regex("(?i)\\d|\\b(road|rd|street|st|avenue|ave|lane|nagar|colony|sector|plot|floor|suite|apt|building|city|state|pin|zip|india|usa)\\b")
    private val PAGE = Regex("(?i)\\bpage \\d")
    private val SHIP_Q = Regex("\\b(ship(?:ped|ping)?(?: to)?|deliver(?:y|ed|ing)?(?: to| address)?|consignee|where (?:is it|will it be|are (?:they|the goods|the items)) (?:going|sent|delivered|shipped))\\b")
    private val SELLER_Q = Regex("\\b(who (?:sent|issued|raised|made|created|wrote|prepared|billed|charged)|by whom|from whom|who(?:'s| is) (?:it|this|the)(?: (?:invoice|bill|receipt))? from|who is the (?:seller|vendor|supplier|sender|biller)|seller|vendor|supplier|sender|which (?:company|shop|store|business)|company name|who (?:should|do) i pay|pay (?:to )?whom|whom (?:should|do) i pay)\\b")
    private val BUYER_Q = Regex("\\b(to whom|for whom|who(?:'s| is) (?:it|this|the (?:invoice|bill|receipt))(?: bill)? (?:for|to|addressed to|issued to|billed to)|who(?:'s| is) this bill for|bill(?:ed)? to|invoiced to|sold to|customer|client|buyer|recipient|who (?:has to|must|should|will) pay|who pays|whose (?:invoice|bill))\\b")
    private val DUE_Q = Regex("\\bby when\\b|\\bwhen (?:should|do|must|can|is|will) (?:i |we )?(?:pay|it (?:be )?due|payment due|the payment)\\b|\\b(?:due|last) date\\b|\\bdeadline\\b|\\bpay (?:it )?by when\\b|\\b(?:have|need) to pay(?: it| this)? by\\b")
    private val DUE_LABEL = Regex("(?i)\\b(due|pay by|payable by|last date)\\b")
    private val HOW_PAY = Regex("\\bhow (?:do|can|should|to) (?:i |we )?(?:make (?:the )?)?pay(?:ment)?\\b|\\bpayment (?:method|mode|details|options|instructions|info)\\b|\\bbank (?:details|account)\\b|\\bwhere (?:do|should|can) i pay\\b")
    private val PAY_LINE = Regex("(?i)\\b(bank transfer|pay by|payable to|upi|ifsc|account (?:no|number)|a/c|cheque|payment (?:mode|method|instructions)|neft|rtgs|imps|swift|iban)\\b")
    private val ADDRESS_Q = Regex("\\b(address|where|located|location)\\b")
    private val LETTER = Regex("\\b(letter|offer|mail|e-?mail|note)\\b")
}
