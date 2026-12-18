package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.Outcome

/**
 * Questions about the library itself rather than about what a document says: "how many documents?",
 * "which files did I upload?", "what did I add last?", "how many PDFs?". Answered from the app's own list
 * of documents in this chat's scope, never by searching document text (a statement footer that happens to
 * say "document" is not an answer).
 */
object LibraryQuestions {
    fun answer(q: String, docs: List<DocumentRevision>): AnswerRecord? {
        val s = q.lowercase().replace('’', '\'').trim()
        // "How many documents do I need to submit?" asks what a document says.
        if (ABOUT_CONTENT.containsMatchIn(s)) return null
        val format = FORMAT_WORDS.entries.firstOrNull { (re, _) -> re.containsMatchIn(s) }?.value
        val noun = if (format != null) "${format.second}s" else "documents"
        return when {
            LAST.containsMatchIn(s) -> {
                val d = docs.maxByOrNull { it.importedAtMillis } ?: return none()
                done("The last one you added is ${nice(d)}.")
            }
            COUNT.containsMatchIn(s) -> {
                val pool = if (format != null) docs.filter { it.format in format.first } else docs
                val n = pool.size
                if (n == 0) return done(if (format != null) "There are no $noun here." else "There are no documents here yet.")
                val one = if (format != null) format.second else "document"
                val head = if (n == 1) "There's 1 $one here" else "There are $n $noun here"
                done("$head: ${list(pool.sortedBy { it.importedAtMillis }.map(::nice))}.")
            }
            LIST.containsMatchIn(s) -> {
                if (docs.isEmpty()) return done("There are no documents here yet.")
                val shown = docs.sortedBy { it.importedAtMillis }.map(::nice)
                val more = if (shown.size > MAX) ", and ${shown.size - MAX} more" else ""
                done("You have ${shown.size} ${if (shown.size == 1) "document" else "documents"}: ${list(shown.take(MAX))}$more.")
            }
            else -> null
        }
    }

    /** "Statement_Nov_23_XXXX0903.pdf" → "Statement Nov 23 XXXX0903". */
    fun nice(d: DocumentRevision): String = d.name.substringBeforeLast('.').replace('_', ' ').replace(Regex("(?<=[A-Za-z])-(?=[A-Za-z])"), " ").replace(Regex("\\s+"), " ").trim()

    private fun list(names: List<String>): String = when (names.size) {
        0 -> ""
        1 -> names[0]
        else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
    }

    private fun done(text: String) = AnswerRecord(Outcome.ANSWERED, text, text)
    private fun none() = done("There are no documents here yet.")

    private const val MAX = 8
    private val ABOUT_CONTENT = Regex("\\b(need|needed|required|require|submit|bring|carry|attach|mention(?:ed)?|listed|according)\\b")
    private const val DOCS = "(?:documents?|docs?|files?|pdfs?|uploads?|papers?|attachments?)"
    private val COUNT = Regex("\\bhow many $DOCS\\b|\\b(?:number|count|no\\.?) of $DOCS\\b|\\bhow many (?:did|have) i (?:upload|add|import|share)")
    private val LIST = Regex("\\b(?:which|what|list|show)(?: all)?(?: of)?(?: the| my)? $DOCS\\b(?! (?:say|says|mention|contain|cover))|\\bwhat (?:did|have) i (?:upload|add|import|share)(?:ed)?\\b|\\b$DOCS (?:do i have|are (?:here|there|uploaded|in here)|have i (?:uploaded|added))\\b")
    private val LAST = Regex("\\b(?:last|latest|most recent|newest) (?:document|doc|file|pdf|upload)\\b|\\bwhat did i (?:upload|add|import) last\\b|\\b(?:uploaded|added) (?:last|most recently)\\b")
    private val FORMAT_WORDS = linkedMapOf(
        Regex("\\bpdfs?\\b") to (setOf(DocFormat.PDF) to "PDF"),
        Regex("\\b(?:word|docx?) (?:documents?|files?|docs?)\\b") to (setOf(DocFormat.DOCX, DocFormat.DOC) to "Word file"),
        Regex("\\brtf (?:documents?|files?|docs?)\\b") to (setOf(DocFormat.RTF) to "RTF file"),
    )
}
