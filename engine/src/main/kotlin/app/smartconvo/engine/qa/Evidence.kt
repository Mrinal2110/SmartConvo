package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.Field
import app.smartconvo.engine.index.LibraryIndex

/** A selected revision never silently resolves to a new version or the full library. */
sealed interface SearchScope {
    data object Library : SearchScope
    data class Source(val docId: String, val revision: Int) : SearchScope
}

internal fun Field.sameRecord(other: Field): Boolean {
    val a = citation
    val b = other.citation
    return a.docId == b.docId && a.revision == b.revision && subjectKey == other.subjectKey &&
        a.locator.page == b.locator.page && a.locator.table == b.locator.table
}

internal object Evidence {
    fun valid(c: Citation, index: LibraryIndex): Boolean {
        val doc = index.docById[c.docId] ?: return false
        val block = doc.blocks.getOrNull(c.blockOrdinal) ?: return false
        return doc.revision == c.revision && doc.name == c.docName && block.text == c.blockText &&
            block.locator == c.locator && c.start >= 0 && c.end > c.start && c.end <= block.text.length
    }

    fun check(answer: AnswerRecord, index: LibraryIndex): AnswerRecord {
        val sources = answer.citations
        val calculated = answer.outcome == Outcome.CALCULATED
        if (sources.any { !valid(it, index) } ||
            (calculated && (sources.map { it.docId }.distinct().size != 1 || answer.calculation.isEmpty())) ||
            (answer.outcome == Outcome.ANSWERED && answer.rawValue != null &&
                sources.none { it.spanText.trim() == answer.rawValue })) {
            return AnswerRecord(Outcome.MISSING, "I couldn't verify this answer against the selected source.")
        }
        if (calculated && sources.any { it.locator.page in index.docById.getValue(it.docId).notes.uncertainOrderPages }) {
            return AnswerRecord(Outcome.MISSING, "I couldn't verify the reading order on this page. Please check the source.", citations = sources)
        }
        if (answer.outcome == Outcome.MISSING && "no readable text" !in answer.display) {
            val skipped = index.docs.sumOf { it.notes.skippedPages.size }
            if (skipped > 0) return answer.copy(display = answer.display + " I couldn't read $skipped page(s).")
        }
        return answer
    }
}
