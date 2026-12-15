package app.smartconvo.ui

import app.smartconvo.engine.Outcome
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.SearchScope
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class AskSessionTest {
    private fun file(text: String) = Importer.extract("test.txt", text.toByteArray(), null)
    private val lib = Library("test", InMemoryStore()).apply {
        add(file("Name: Ravi\nDate of birth: 15 August 1995"))
    }

    @Test fun rapidFollowUp() = runBlocking {
        val session = AskSession(this)
        session.update(lib)
        assertTrue(session.submit("When was Ravi born?"))
        assertTrue(session.submit("How old is he?"))
        coroutineContext.job.children.toList().joinAll()
        assertEquals(listOf(Outcome.ANSWERED, Outcome.CALCULATED), session.chat.map { it.answer?.outcome })
    }

    @Test fun resetAndReplacementDiscardPendingResults() = runBlocking {
        val session = AskSession(this)
        session.update(lib)
        session.submit("When was Ravi born?")
        yield()
        session.reset()
        session.submit("How old is he?")
        coroutineContext.job.children.toList().joinAll()
        assertEquals(Outcome.CLARIFICATION, session.chat.single().answer?.outcome)
        session.submit("When was Ravi born?")
        val id = lib.documents.single().docId
        lib.replace(id, file("Rent: 12500"))
        session.update(lib)
        session.submit("What is the rent?")
        coroutineContext.job.children.toList().joinAll()
        assertEquals("12500", session.chat.single().answer?.rawValue)
        lib.delete(id)
        session.update(lib)
        assertTrue(session.chat.isEmpty())
        assertFalse(session.submit("What is the rent?"))
    }

    @Test fun multipleImportsDoNotKeepFirstAutomaticChoice() = runBlocking {
        val session = AskSession(this)
        session.update(lib)
        assertTrue(session.scope is SearchScope.Source)
        lib.add(file("Rent: 10000"))
        session.update(lib)
        assertNull(session.scope)
    }

    @Test fun multiSourceRequiresSelectionAndNeverMixesQueues() = runBlocking {
        lib.add(file("Rent: 6000"))
        val session = AskSession(this)
        session.update(lib)
        assertFalse(session.submit("What is the rent?"))
        session.select(SearchScope.Library)
        session.submit("What is the rent?")
        yield()
        session.select(SearchScope.Source(lib.documents.first().docId, 1))
        session.submit("What is the rent?")
        coroutineContext.job.children.toList().joinAll()
        assertEquals(Outcome.MISSING, session.chat.single().answer?.outcome)
    }
}
