package app.smartconvo.engine.structure

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.structure.StructureQuestions.Companion.answered
import app.smartconvo.engine.structure.StructureQuestions.Companion.cite

/**
 * The header fields of a bank or wallet statement, as a concept dictionary: each concept is the many ways
 * people ask for it ("final balance", "how much is left") and the labels banks print for it ("CLOSING
 * BALANCE:"). The printed value is quoted with its label's page, so wording stops mattering. Totals printed
 * here are what the statement says; [app.smartconvo.engine.qa.AnswerChecks] recalculates them from the rows.
 */
object StatementFields {
    enum class Concept(val label: String, val asked: Regex, val printed: Regex) {
        ACCOUNT_NO("Account number", Regex("\\b(?:a/?c|acc|acct|account)\\.?\\s*(?:no|num|number|#)\\b\\.?|\\baccount number\\b"), Regex("(?i)\\b(?:account\\s*(?:number|no\\.?)|a/c\\s*(?:no\\.?|number))")),
        ACCOUNT_TYPE("Account type", Regex("\\baccount type\\b|\\btype of (?:the )?account\\b|\\bkind of account\\b|\\bsavings or current\\b|\\bcurrent or savings\\b"), Regex("(?i)\\baccount\\s*type")),
        OPENED("Account opened on", Regex("\\baccount open(?:ing|ed)? date\\b|\\bwhen (?:was|did) (?:the |my |this )?account (?:opened|open|start)\\b|\\bsince when\\b.*\\baccount\\b|\\baccount opened\\b|\\bdate of opening\\b"), Regex("(?i)\\b(?:account\\s*opened\\s*on|date\\s*of\\s*(?:account\\s*)?opening|account\\s*open(?:ing)?\\s*date)")),
        PERIOD("Statement period", Regex("\\bstatement period\\b|^period\\??$|\\bwhich dates\\b|\\bfrom when to when\\b|\\bdate range\\b|\\bwhat period\\b|\\bstatement (?:for|covers?) (?:which|what)\\b"), Regex("(?i)\\b(?:statement\\s*period|account\\s*statement\\s*for|statement\\s*for|period)")),
        OPENING("Opening balance", Regex("\\bopening balance\\b|\\bstart(?:ing)? balance\\b|\\bbalance at the (?:start|beginning)\\b"), Regex("(?i)\\bopening\\s*balance")),
        CLOSING("Closing balance", Regex("\\bclosing balance\\b|\\bend(?:ing)? balance\\b|\\bfinal balance\\b|\\bbalance at the end\\b|\\bhow much is left\\b|\\bwhat(?:'s| is) left\\b|\\bleft in (?:the|my) account\\b|\\bhow much (?:money )?(?:do i have|have i got|is there)(?: now| left)?\\b|\\b(?:current|available) balance\\b|^closing\\??$"), Regex("(?i)\\bclosing\\s*balance")),
        CREDITS("Total deposits", Regex("\\bhow much (?:money )?came in\\b|^money in\\??$|\\btotal (?:deposits?|credits?|received|money (?:credited|received)|money in)\\b|\\breceived in total\\b"), Regex("(?i)\\btotal\\s*(?:deposits?|credits?)")),
        DEBITS("Total withdrawals", Regex("\\bhow much did i spend\\b|\\bhow much (?:money )?went out\\b|^money out\\??$|\\btotal (?:debits?|spent|spends|withdrawals?|money out)\\b|^(?:and )?withdrawals\\??$"), Regex("(?i)\\btotal\\s*(?:withdrawals?|debits?)")),
        IFSC("IFSC", Regex("\\bifsc\\b|\\bbank code\\b|\\bbranch code\\b"), Regex("(?i)\\bifsc(?:\\s*code)?")),
        RATE("Interest rate", Regex("\\binterest rate\\b|\\brate of interest\\b|\\bwhat interest\\b"), Regex("(?i)\\b(?:interest\\s*rate|rate\\s*of\\s*interest)")),
        NOMINEE("Nominee", Regex("\\bnomin\\w*\\b|\\bwho did i nominate\\b"), Regex("(?i)\\bnominee(?:'s)?(?:\\s*name)?")),
        BRANCH("Branch", Regex("\\bbranch\\b"), Regex("(?i)\\bbranch(?:\\s*name)?")),
    }

    fun isStatement(doc: DocumentRevision): Boolean =
        STATEMENT.containsMatchIn(doc.name) || doc.blocks.take(20).any { STATEMENT.containsMatchIn(it.text) }

    fun concept(q: String): Concept? {
        val s = q.lowercase().replace('’', '\'').trim()
        if (Regex("\\b(he|his|she|her|they|their)\\b").containsMatchIn(s) && !Regex("\\b(?:balance|total|deposit|withdraw|account)").containsMatchIn(s)) return null
        return Concept.entries.firstOrNull { it.asked.containsMatchIn(s) }
    }

    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val statements = docs.filter { isStatement(it) }
        if (statements.isEmpty()) return null
        // "Opening balance and closing?": one concept per part, answered together.
        val parts = q.split(Regex("(?i)\\s+and\\s+|\\s*,\\s*|\\s*&\\s*")).filter { it.isNotBlank() }
        val concepts = (if (parts.size > 1) parts.mapNotNull { concept(it) } else listOfNotNull(concept(q))).distinct()
        if (concepts.isEmpty()) return null
        if (parts.size > 1 && concepts.size < parts.size) return null
        val found = concepts.map { c -> statements.firstNotNullOfOrNull { d -> read(d, c) } ?: return null }
        if (found.size == 1) return found.single()
        return answered(found.joinToString("\n") { it.display }, found.flatMap { it.citations })
    }

    private fun read(d: DocumentRevision, c: Concept): AnswerRecord? {
        for (b in d.blocks) {
            if (b.kind == BlockKind.CELL || b.kind == BlockKind.FURNITURE) continue
            for (m in c.printed.findAll(b.text)) {
                val after = b.text.substring(m.range.last + 1)
                val sep = Regex("^\\s*[:\\-–]\\s*").find(after) ?: continue
                val start = m.range.last + 1 + sep.value.length
                val rest = b.text.substring(start)
                // The value runs to the line's end or to the next printed label ("… ACCOUNT OPENED ON: …").
                val stop = listOfNotNull(rest.indexOf('\n').takeIf { it >= 0 }, NEXT_LABEL.find(rest)?.range?.first).minOrNull() ?: rest.length
                val value = rest.substring(0, stop).trim().trimEnd(',', ';')
                if (value.isEmpty()) continue
                return answered("${c.label}: $value.", listOf(cite(d, b, start, start + value.length)))
            }
        }
        if (c == Concept.BRANCH) {
            // No "Branch:" label: the issuer's own address line names it ("SNPB Pune branch, Tower B, …").
            for (b in d.blocks.take(12)) {
                val line = b.text.lines().firstOrNull { Regex("(?i)\\bbranch\\b").containsMatchIn(it) } ?: continue
                val start = b.text.indexOf(line)
                val text = b.text.lines().takeWhile { !Regex("(?i)gstin|cin\\b").containsMatchIn(it) }.joinToString(" ") { it.trim() }
                    .replace(Regex("\\s*-\\s*$"), "").replace(Regex("-\\s+"), ", ").trim().trimEnd(',')
                return answered("Branch: $text.", listOf(cite(d, b, start, start + line.length)))
            }
        }
        return null
    }

    private val STATEMENT = Regex("(?i)\\bstatement\\b|\\bpassbook\\b")
    private val NEXT_LABEL = Regex("\\s{1,3}(?=[A-Z][A-Z .&/]{3,30}:)")
}
