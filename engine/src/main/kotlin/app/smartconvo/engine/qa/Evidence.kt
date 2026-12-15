package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.Field
import app.smartconvo.engine.index.LibraryIndex

/**
 * What a question may search: one exact revision of one source, or the whole library.
 * A selected revision never silently resolves to a new version or to the full library.
 * (From the DoRe friends beta.)
 */
sealed interface SearchScope {
    data object Library : SearchScope
    data class Source(val docId: String, val revision: Int) : SearchScope
}

/** Two fields belong to one record: same revision, same subject, same page and table. */
internal fun Field.sameRecord(other: Field): Boolean {
    val a = citation
    val b = other.citation
    return a.docId == b.docId && a.revision == b.revision && subjectKey == other.subjectKey &&
        a.locator.page == b.locator.page && a.locator.table == b.locator.table
}

/** Last check before an answer is shown: every citation must still point at real text in this index. */
internal object Evidence {
    fun valid(c: Citation, index: LibraryIndex): Boolean {
        val doc = index.docById[c.docId] ?: return false
        val block = doc.blocks.getOrNull(c.blockOrdinal) ?: return false
        return doc.revision == c.revision && block.text == c.blockText &&
            block.locator == c.locator && c.start >= 0 && c.end > c.start && c.end <= block.text.length
    }

    fun check(answer: AnswerRecord, index: LibraryIndex): AnswerRecord {
        val sources = answer.citations
        if (sources.any { !valid(it, index) }) return AnswerRecord(Outcome.MISSING, MISSING, MISSING)
        // Arithmetic on a page whose reading order is uncertain could join the wrong lines.
        if (answer.outcome == Outcome.CALCULATED && sources.any { it.locator.page in index.docById.getValue(it.docId).notes.uncertainOrderPages }) {
            return AnswerRecord(Outcome.MISSING, ORDER, ORDER, citations = sources)
        }
        // Not found may only mean "not on the pages I could read".
        if (answer.outcome == Outcome.MISSING && "no readable text" !in answer.display) {
            val skipped = index.docs.sumOf { it.notes.skippedPages.size }
            if (skipped > 0) {
                val note = " I couldn't read $skipped page(s)."
                return answer.copy(display = answer.display + note, speech = answer.speech + note)
            }
        }
        return answer
    }

    private const val MISSING = "I couldn't verify this answer against the selected source."
    private const val ORDER = "I couldn't verify the reading order on this page. Please check the source."
}
