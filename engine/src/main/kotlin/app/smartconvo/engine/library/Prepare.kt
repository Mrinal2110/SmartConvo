package app.smartconvo.engine.library

import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.qa.TableQuestions
import app.smartconvo.engine.structure.Medical
import app.smartconvo.engine.table.RowLookup
import app.smartconvo.engine.table.TableEngine
import app.smartconvo.engine.table.Tables
import app.smartconvo.engine.table.Transactions

/**
 * Reads a document's tables and kind once, at upload, so that no question has to (Bru, 21 Dec: a document is read and
 * tagged at upload, never again for each question). Only speed depends on this: a question that comes first works the
 * same facts out itself, or waits for the one being worked out, and gives the same answer.
 */
object Prepare {
    fun document(doc: DocumentRevision) {
        for (t in Tables.of(doc)) {
            RowLookup.prepare(t)
            TableEngine.prepare(t)
            TableQuestions.prepare(t)
        }
        Transactions.of(doc)
        Medical.isMedical(doc)
    }
}
