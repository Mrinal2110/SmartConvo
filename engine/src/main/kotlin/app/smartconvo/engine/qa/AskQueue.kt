package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Outcome
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Questions answered one at a time, in the order they were asked, so a follow-up always sees the answer
 * before it. Platform-neutral (no Android, no coroutines): Android, Windows and iOS ports call [ask] from a
 * background thread and get the same behaviour.
 *
 * - A question whose chat was cleared or replaced while it waited is skipped ([stillWanted] false): null.
 * - If the sources changed while answering ([sourcesVersion] moved), the follow-up context is dropped and
 *   the answer is a plain "ask again", never an answer from a source that is gone.
 */
class AskQueue(val engine: AnswerEngine) {
    // A fair lock hands the engine to waiting questions in arrival order.
    private val order = ReentrantLock(true)

    /** [ask], plus the engine step that produced the answer (read under the same lock, so it matches). */
    fun askWithRoute(
        question: String,
        scopeDocIds: Set<String>?,
        stillWanted: () -> Boolean = { true },
        sourcesVersion: () -> Long? = { null },
    ): Pair<AnswerRecord, String>? = order.withLock {
        ask(question, scopeDocIds, stillWanted, sourcesVersion)?.let { it to engine.lastRoute }
    }

    fun ask(
        question: String,
        scopeDocIds: Set<String>?,
        stillWanted: () -> Boolean = { true },
        sourcesVersion: () -> Long? = { null },
    ): AnswerRecord? = order.withLock {
        if (!stillWanted()) return null
        val before = sourcesVersion()
        val answer = try { engine.setScope(scopeDocIds); engine.ask(question) } catch (e: Exception) { return null }
        if (sourcesVersion() != before) {
            engine.newConversation()
            AnswerRecord(Outcome.MISSING, SOURCES_CHANGED, SOURCES_CHANGED)
        } else answer
    }

    companion object {
        const val SOURCES_CHANGED = "Your sources changed. Please ask again."
    }
}
