package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.structure.StructureQuestions.Companion.answered
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite

/**
 * Who a letter is to and from. The recipient block starts with "To" (or "Dear …"); the sender signs
 * under a closing such as "With best wishes", "Sincerely" or "Regards": name, then title, then organisation.
 */
object Letters {
    data class Person(val name: String, val title: String?, val org: String?, val doc: DocumentRevision, val block: Block, val extra: String? = null)

    fun signer(doc: DocumentRevision): Person? {
        val blocks = doc.blocks.filter { it.kind != BlockKind.FURNITURE }
        val close = blocks.indexOfLast { CLOSING.containsMatchIn(it.text.trim()) }
        if (close < 0) return null
        // The sign-off may share the closing's block ("Sincerely,\nDana Whitfield\nService Manager").
        val after = blocks[close].text.trim().replace(CLOSING_LINE, "").trim()
        val candidates = (if (after.isNotEmpty()) listOf(blocks[close] to after) else emptyList()) +
            blocks.drop(close + 1).take(4).map { it to it.text.trim() }
        for ((b, text) in candidates) {
            if (text.isEmpty() || NOT_NAME.containsMatchIn(text)) continue
            return split(text, doc, b)
        }
        return null
    }

    fun recipient(doc: DocumentRevision): Person? {
        val blocks = doc.blocks.filter { it.kind != BlockKind.FURNITURE }.take(25)
        for ((i, b) in blocks.withIndex()) {
            val t = b.text.trim()
            val m = TO.find(t) ?: continue
            val rest = m.groupValues[1].trim().ifEmpty { blocks.getOrNull(i + 1)?.text?.trim().orEmpty() }
            if (rest.isEmpty()) continue
            val name = rest.split(Regex("[,\\n]|\\s+(?=\\S+@)|\\s+(?=\\+?\\d)")).first().trim()
            if (name.split(' ').size in 1..5 && name.first().isUpperCase()) return Person(name, null, null, doc, b, rest)
        }
        return null
    }

    /** "Himasree Raghumudri Chief People Officer Nirmaan Organization." → name, title, organisation. */
    private fun split(text: String, doc: DocumentRevision, b: Block): Person {
        val lines = text.lines().map { it.trim().trimEnd('.', ',') }.filter { it.isNotEmpty() }
        if (lines.size >= 2) return Person(lines[0], lines.getOrNull(1), lines.getOrNull(2), doc, b)
        val words = text.trimEnd('.', ',').split(Regex("\\s+"))
        val t = words.indexOfFirst { it.trimEnd(',', '.') in TITLE_WORDS }.takeIf { it > 0 } ?: return Person(text.trimEnd('.'), null, null, doc, b)
        val o = (t + 1 until words.size).firstOrNull { k -> words[k].trimEnd(',', '.') !in TITLE_WORDS && words[k].lowercase() !in TITLE_GLUE && words.drop(k).any { it.trimEnd('.', ',') in ORG_WORDS } }
        val name = words.take(t).joinToString(" ")
        val title = words.subList(t, o ?: words.size).joinToString(" ").trimEnd(',', '.')
        val org = o?.let { words.drop(it).joinToString(" ").trimEnd('.') }
        return Person(name, title, org, doc, b)
    }

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val asksSigner = SIGNER.containsMatchIn(q)
        val asksRecipient = RECIPIENT.containsMatchIn(q)
        if (!asksSigner && !asksRecipient) return null
        for (d in docs) {
            if (asksSigner) {
                val p = signer(d) ?: continue
                if (TITLE_ASKED.containsMatchIn(q)) {
                    val title = p.title ?: continue
                    return answered("$title" + (p.org?.let { ", $it" } ?: "") + ".", listOf(cite(d, p.block)))
                }
                return answered(p.name + (p.title?.let { ", $it" } ?: "") + (p.org?.let { ", $it" } ?: "") + ".", listOf(cite(d, p.block)))
            }
            val r = recipient(d) ?: continue
            return answered("${r.name}.", listOf(cite(d, r.block)))
        }
        return null
    }

    private val CLOSING = Regex("(?im)^(?:with (?:best|warm|kind) (?:wishes|regards)|best wishes|(?:best |kind |warm )?regards|sincerely|yours (?:sincerely|faithfully|truly)|thanks(?: and regards)?|thank you|cordially|respectfully)\\s*,?")
    private val CLOSING_LINE = Regex("(?im)^(?:with (?:best|warm|kind) (?:wishes|regards)|best wishes|(?:best |kind |warm )?regards|sincerely|yours (?:sincerely|faithfully|truly)|thanks(?: and regards)?|thank you|cordially|respectfully)\\s*,?")
    private val NOT_NAME = Regex("(?i)^(?:note|digitally signed|encl|cc|p\\.s\\.|page \\d)")
    private val TO = Regex("^(?:To|TO)\\b[,:]?\\s*(.*)$", RegexOption.DOT_MATCHES_ALL)
    private val SIGNER = Regex("(?i)\\b(?:who (?:signed|wrote|sent|issued)|signed by|signator(?:y|ies)|signer|sender|written by|issued by|who is (?:it|this|the letter) from|from whom|who(?:'s| is) the (?:letter|document) from|signer'?s?)\\b")
    private val RECIPIENT = Regex("(?i)\\b(?:addressed to|who is (?:it|this|the letter) (?:for|to|addressed to)|recipient|sent to whom|to whom)\\b")
    private val TITLE_ASKED = Regex("(?i)\\b(?:title|designation|position|role|post)\\b")

    private val TITLE_WORDS = setOf(
        "Chief", "Head", "Director", "Manager", "Officer", "President", "Vice", "Senior", "Lead", "Founder", "Co-Founder", "CEO", "CTO", "CFO",
        "COO", "CHRO", "HR", "Executive", "Secretary", "Partner", "Associate", "Engineer", "Analyst", "Coordinator", "Supervisor", "Principal",
        "Dean", "Registrar", "Advocate", "Proprietor", "Owner", "Authorized", "Authorised", "Signatory", "Administrator", "Accountant", "General",
        "Managing", "Assistant", "Deputy", "Consultant", "Specialist", "Representative", "Agent", "Treasurer", "Chairman", "Chairperson", "Trustee",
    )
    private val TITLE_GLUE = setOf("of", "and", "&", "for", "the", "people", "operations", "human", "resources", "programs", "global", "(partnership)", "sales", "marketing", "finance", "service", "services")
    private val ORG_WORDS = setOf("Organization", "Organisation", "Foundation", "Ltd", "Limited", "Pvt", "Inc", "LLC", "LLP", "Company", "Co", "Corporation", "Corp", "Bank", "University", "College", "School", "Trust", "Society", "Group", "Institute", "Hospital", "Services")
}
