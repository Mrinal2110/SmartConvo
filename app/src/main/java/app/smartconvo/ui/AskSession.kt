package app.smartconvo.ui

import app.smartconvo.communities.CommunitiesEntry
import app.smartconvo.communities.Event
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Outcome
import app.smartconvo.engine.index.LibraryIndex
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import app.smartconvo.engine.qa.SearchScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatTurn(val id: Long, val question: String, val answer: AnswerRecord? = null)

/** Main-thread owner of one ordered conversation. Only the engine runs off the UI thread. */
class AskSession(private val owner: CoroutineScope) {
    val chat = mutableStateListOf<ChatTurn>()
    var scope by mutableStateOf<SearchScope?>(null)
        private set
    var conversationId by mutableStateOf(0L)
        private set
    private var nextId = 0L
    private var snapshot: LibraryIndex? = null
    private var library: Library? = null
    private var engine: AnswerEngine? = null
    private var worker: Job? = null

    fun update(lib: Library?) {
        val current = lib?.index
        if (snapshot === current && library === lib) return
        // A provisional one-file selection must not win a multi-file import race.
        val previous = (scope as? SearchScope.Source)?.takeIf { snapshot?.docs?.size != 1 }
        val keep = if (library === lib) previous?.let { current?.docById?.get(it.docId) } else null
        library = lib
        snapshot = current
        val one = current?.docs?.singleOrNull()
        scope = when {
            one != null -> SearchScope.Source(one.docId, one.revision)
            previous != null && keep != null && keep.revision == previous.revision -> previous
            else -> null
        }
        reset()
    }

    fun select(next: SearchScope) {
        val index = snapshot ?: return
        if (next is SearchScope.Source && index.docById[next.docId]?.revision != next.revision) return
        if (scope == next) return
        scope = next
        reset()
    }

    fun reset() {
        worker?.cancel()
        worker = null
        conversationId++
        chat.clear()
        engine = library?.let { AnswerEngine(it) }
    }

    fun submit(text: String): Boolean {
        val lib = library ?: return false
        val selected = scope ?: return false
        val active = engine ?: return false
        val session = conversationId
        if (text.isBlank() || snapshot !== lib.index) return false
        chat += ChatTurn(++nextId, text.trim())
        if (worker?.isActive == true) return true
        worker = owner.launch {
            while (session == conversationId && snapshot === lib.index) {
                val turn = chat.firstOrNull { it.answer == null } ?: break
                val result = try {
                    withContext(Dispatchers.Default) { active.ask(turn.question, selected) }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    active.newConversation()
                    AnswerRecord(Outcome.MISSING, "I couldn't check this answer. Please ask again.")
                }
                if (session != conversationId || snapshot !== lib.index) break
                val position = chat.indexOfFirst { it.id == turn.id }
                CommunitiesEntry.event(Event.answer(result.outcome))
                if (position >= 0) chat[position] = turn.copy(answer = result)
            }
        }
        return true
    }
}
