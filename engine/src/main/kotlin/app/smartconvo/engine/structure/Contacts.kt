package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.index.Text
import app.smartconvo.engine.structure.StructureQuestions.Companion.answered
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite

/**
 * Phone numbers and email addresses, labelled or not. "Supervisor phone" looks in the lines that name the
 * supervisor; "my phone" in a letter means the recipient's; a brochure's "phone number?" lists the numbers
 * the document has when there are only a few.
 */
object Contacts {
    val PHONE = Regex("(?<![\\w/.-])(?:\\+\\d{1,3}[\\s.-]?)?(?:\\(\\d{2,5}\\)[\\s.-]?)?\\d{2,5}(?:[\\s.-]?\\d{2,5}){1,3}(?![\\w/-])")
    val EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

    private val ASKS_PHONE = Regex("(?i)\\b(?:phone|mobile|cell|contact number|telephone|tel|whats ?app|call|helpline|number to call|how (?:do|can) i (?:book|reach|contact|call))\\b")
    private val WHO_CONTACT = Regex("(?i)\\bwho (?:do|can|should|shall) (?:i|we) (?:contact|ask|reach|email|call|write to|speak to|talk to|get in touch with)\\b|\\bwhom (?:to|do i) (?:contact|ask)\\b|\\bcontact (?:person|details)\\b")
    private val ASKS_EMAIL = Regex("(?i)\\b(?:e-?mail|mail id|email address)\\b")
    private val MINE = Regex("(?i)\\b(?:my|mine|me)\\b")
    private val CONTACT_WORDS = setOf("phone", "mobile", "cell", "contact", "telephone", "tel", "number", "call", "email", "mail", "id", "address", "information", "info", "whatsapp", "book", "reach", "how", "helpline")

    /** A phone-looking run of 8–15 digits that is not a date, an amount or an account-style ID. */
    fun phones(text: String): List<MatchResult> = PHONE.findAll(text).filter { m ->
        val digits = m.value.count(Char::isDigit)
        val before = text.substring(maxOf(0, m.range.first - 4), m.range.first)
        digits in 8..15 && !before.contains('$') && !before.contains("Rs") && !before.contains('₹') && !m.value.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))
    }.toList()

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        // "Who do I contact about …": any way to reach someone, email first.
        val wantAny = WHO_CONTACT.containsMatchIn(q)
        val wantPhone = ASKS_PHONE.containsMatchIn(q) && !wantAny
        val wantEmail = ASKS_EMAIL.containsMatchIn(q)
        if (!wantPhone && !wantEmail && !wantAny) return null
        val find: (String) -> List<MatchResult> = { t ->
            when {
                wantAny -> EMAIL.findAll(t).toList() + phones(t)
                wantEmail && !wantPhone -> EMAIL.findAll(t).toList()
                else -> phones(t)
            }
        }
        val subject = Text.contentTokens(q).filter { it !in CONTACT_WORDS && it.length > 1 } // "HR" counts
        // "My phone" in a letter: the recipient block.
        if (MINE.containsMatchIn(q)) for (d in docs) {
            val r = Letters.recipient(d) ?: continue
            val text = r.extra ?: r.block.text
            find(text).firstOrNull()?.let { m -> return answered("${m.value.trim()}.", listOf(cite(d, r.block, r.block.text.indexOf(m.value).coerceAtLeast(0), (r.block.text.indexOf(m.value) + m.value.length).coerceAtLeast(m.value.length)))) }
        }
        val blocks = docs.flatMap { d -> d.blocks.filter { it.kind != BlockKind.FURNITURE }.map { d to it } }
        // Documents that name the subject ("Arvind's email": the résumé, not the HR policy's "contact HR at").
        var about: Set<String>? = null
        if (subject.isNotEmpty()) {
            val named = blocks.filter { (_, b) -> val tt = Text.tokens(b.text); subject.all { it in tt } }
            if (named.isNotEmpty()) about = named.map { it.first.docId }.toSet()
            for ((d, b) in named) find(b.text).firstOrNull()?.let { m -> return answered("${m.value.trim()}.", listOf(cite(d, b, m.range.first, m.range.last + 1))) }
            // The subject names a section of a brochure ("book a tent"): fall through to the document's numbers.
            if (named.isNotEmpty() && subject.size >= 2) return null
        }
        val all = blocks.filter { (d, _) -> about == null || d.docId in about!! }.flatMap { (d, b) -> find(b.text).map { Triple(d, b, it) } }.distinctBy { it.third.value.filter(Char::isDigit).ifEmpty { it.third.value } }
        if (all.isEmpty() || all.size > 3) return null
        val shown = all.joinToString(" or ") { it.third.value.trim() }
        return answered("$shown.", all.map { (d, b, m) -> cite(d, b, m.range.first, m.range.last + 1) })
    }
}
