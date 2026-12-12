package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.structure.StructureQuestions.Companion.answered
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite

/**
 * "GSTIN?", "what is the IFSC": an identifier written inline after its label in running text
 * ("… Bengaluru 560025 GSTIN 29ABCDE1234F1Z5 accounts@…"). The answer is the value alone, never the line.
 */
object InlineIds {
    private const val LABELS = "gstin|gst no\\.?|gst number|pan|ifsc|upi(?: id)?|cin|tin|vat(?: no\\.?| number)?|hsn|sac|swift|iban|a/c(?: no\\.?)?|account (?:no\\.?|number)|policy (?:no\\.?|number)|order (?:id|no\\.?|number)|ref(?:erence)?(?: no\\.?| number)?|customer id|consumer (?:no\\.?|number)|registration (?:no\\.?|number)"
    private val ASK = Regex("(?i)^\\s*(?:what(?:'s| is)\\s+)?(?:the\\s+|my\\s+|their\\s+|its\\s+)?($LABELS)(?:\\s+(?:no\\.?|number|code|id))?\\s*\\??\\s*$")

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val label = ASK.find(q)?.groupValues?.get(1)?.trim() ?: return null
        val inText = Regex("(?i)\\b${Regex.escape(label).replace("\\ ", "\\s+")}\\b\\s*[:#.\\-]?\\s*([A-Z0-9][A-Z0-9/\\-]{3,}[A-Z0-9])")
        for (d in docs) for (b in d.blocks) {
            val m = inText.find(b.text) ?: continue
            val v = m.groupValues[1]
            if (v.none(Char::isDigit)) continue
            val g = m.groups[1]!!
            return answered("$v.", listOf(cite(d, b, g.range.first, g.range.last + 1)))
        }
        return null
    }
}
