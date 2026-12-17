package app.smartconvo.engine

import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.library.CommitResult
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.qa.AskQueue
import java.util.Collections
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.test.*

class AskQueueTest {
    private fun engine() = AnswerEngine(Library("personal", InMemoryStore()).apply {
        assertIs<CommitResult.Committed>(add(Importer.extract("card.txt", "Name: Ravi\nEmployee ID: EMP-111".toByteArray(), null)))
    })

    @Test fun answersComeBackInAskOrder() {
        val q = AskQueue(engine())
        val done = Collections.synchronizedList(mutableListOf<Int>())
        val gate = CountDownLatch(1)
        // Hold the queue with the first question, then line up the rest one by one. The order is recorded
        // inside the queue (stillWanted runs when a question gets its turn), not after it returns.
        val first = thread { q.ask("What is the employee ID?", null, stillWanted = { gate.await(); done += 0; true }) }
        Thread.sleep(50)
        val rest = (1..4).map { i -> thread { q.ask("What is the employee ID?", null, stillWanted = { done += i; true }) }.also { Thread.sleep(50) } }
        gate.countDown()
        (listOf(first) + rest).forEach { it.join() }
        assertEquals(listOf(0, 1, 2, 3, 4), done)
    }

    @Test fun clearedChatSkipsTheQuestion() {
        assertNull(AskQueue(engine()).ask("What is the employee ID?", null, stillWanted = { false }))
    }

    @Test fun changedSourcesNeverAnswerFromAGoneSource() {
        var version = 1L
        val a = AskQueue(engine()).ask("What is the employee ID?", null, sourcesVersion = { version++ })
        assertEquals(Outcome.MISSING, a?.outcome)
        assertEquals(AskQueue.SOURCES_CHANGED, a?.display)
    }
}
