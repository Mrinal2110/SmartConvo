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

    private val ASKS_PHONE = Regex("(?i)\\b(?:phone|mobile|cell|cont[ae]ct (?:number|no)|telephone|tel|whats ?app|call|helpline|number to call|how (?:do|can) i (?:book|reach|cont[ae]ct|call))\\b")
    private val WHO_CONTACT = Regex("(?i)\\bwho (?:do|can|should|shall) (?:i|we) (?:contact|ask|reach|email|call|write to|speak to|talk to|get in touch with)\\b|\\bwhom (?:to|do i) (?:contact|ask)\\b|\\bcont[ae]ct (?:person|details?|info(?:rmation)?)\\b|^\\s*cont[ae]cts?\\??\\s*$")
    private val ASKS_EMAIL = Regex("(?i)\\b(?:e-?mail|mail id|email address)\\b")
    private val MINE = Regex("(?i)\\b(?:my|mine|me)\\b")
    private val CONTACT_WORDS = setOf("contect", "details", "detail", "person", "phone", "mobile", "cell", "contact", "telephone", "tel", "number", "call", "email", "mail", "id", "address", "information", "info", "whatsapp", "book", "reach", "how", "helpline")

    /** A found phone number or email: its text as printed and where it sits in the block. */
    data class Hit(val value: String, val range: IntRange)

    /**
     * Phone-looking runs of 8–15 digits that are not dates, amounts or account-style IDs. Two numbers printed side
     * by side ("9876501234 98765 43210") are split apart, and a scanned "|" between them that reads as "1"
     * ("… 198765 43210") is dropped, so each number stands alone.
     */
    fun phones(text: String): List<Hit> = RUN.findAll(text).filter { m ->
        val before = text.substring(maxOf(0, m.range.first - 4), m.range.first)
        !before.contains('$') && !before.contains("Rs") && !before.contains('₹') && !m.value.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))
    }.flatMap { m ->
        val digits = m.value.count(Char::isDigit)
        when {
            digits < 8 -> emptyList()
            digits <= 13 -> if (PHONE.matches(m.value)) listOf(Hit(m.value, m.range)) else emptyList()
            else -> split(m.value, m.range.first)
        }
    }.toList()

    /** A whole run of digit groups ("9876501234 198765 43210"), read before deciding where one number ends. */
    private val RUN = Regex("(?<![\\w/.-])(?:\\+\\d{1,3}[ .-]?)?(?:\\(\\d{2,5}\\)[ .-]?)?\\d+(?:[ .-]\\d+)*(?![\\w/-])")

    /** Groups of digits joined into 10-digit numbers (Indian mobiles); a leading stray "1" before one is a separator. */
    private fun split(run: String, at: Int): List<Hit> {
        val groups = Regex("\\d+").findAll(run).toList()
        val out = mutableListOf<Hit>()
        var i = 0
        while (i < groups.size) {
            var j = i
            var n = 0
            while (j < groups.size && n < 10) { n += groups[j].value.length; j++ }
            val start = groups[i].range.first
            val end = groups[j - 1].range.last + 1
            val digits = run.substring(start, end).filter(Char::isDigit)
            when {
                n == 10 && digits[0] in '6'..'9' -> out += Hit(run.substring(start, end), (at + start) until (at + end))
                n == 11 && digits[0] == '1' && digits[1] in '6'..'9' && out.isNotEmpty() ->
                    out += Hit(run.substring(start + 1, end).trimStart(), (at + start + 1 + run.substring(start + 1, end).let { it.length - it.trimStart().length }) until (at + end))
                else -> return out
            }
            i = j
        }
        return out
    }

    /** Words that put a number in a contact line: "Contact for further details", "Call", "Mobile". */
    private val CUE = Regex("(?i)\\b(?:cont[ae]ct|call|phone|ph|mobile|mob|cell|tel|telephone|whats ?app|enquir(?:y|ies)|reach us|helpline|toll[ -]?free)\\b")

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        // "Who do I contact about …": any way to reach someone, email first.
        val wantAny = WHO_CONTACT.containsMatchIn(q)
        val wantPhone = ASKS_PHONE.containsMatchIn(q) && !wantAny
        val wantEmail = ASKS_EMAIL.containsMatchIn(q)
        if (!wantPhone && !wantEmail && !wantAny) return null
        val emails: (String) -> List<Hit> = { t -> EMAIL.findAll(t).map { Hit(it.value, it.range) }.toList() }
        val find: (String) -> List<Hit> = { t ->
            when {
                wantAny -> emails(t) + phones(t)
                wantEmail && !wantPhone -> emails(t)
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
        var all = blocks.filter { (d, _) -> about == null || d.docId in about!! }.flatMap { (d, b) -> find(b.text).map { Triple(d, b, it) } }.distinctBy { it.third.value.filter(Char::isDigit).ifEmpty { it.third.value } }
        // Many numbers in the document (a brochure's survey and approval numbers): keep the ones in a contact line,
        // or right under a "Contact …" heading.
        if (all.size > 3) all = all.filter { (d, b, _) -> CUE.containsMatchIn(b.text) || d.blocks.getOrNull(b.ordinal - 1)?.let { p -> p.text.length < 80 && CUE.containsMatchIn(p.text) } == true }
        if (all.isEmpty() || all.size > 3) return null
        val shown = all.joinToString(" or ") { it.third.value.trim() }
        return answered("$shown.", all.map { (d, b, m) -> cite(d, b, m.range.first, m.range.last + 1) })
    }
}
