package app.dore.desktop.data

// Same format as the Android app (app/src/main/java/app/smartconvo/data), so saved chats mean the same everywhere.

/** One saved question and its answer (as JSON, see ChatCodec). [answerJson] is null while unanswered. */
data class StoredTurn(val seq: Long, val askedAtMillis: Long, val question: String, val answerJson: String?)

/** A past conversation: where it was asked, how many questions, when, and the last question. */
data class ChatSummary(val scopeKey: String, val turns: Int, val lastAtMillis: Long, val lastQuestion: String)

/** Chat history, always per profile (library) and per place asked (scope key). */
interface ChatStore {
    fun loadChat(libraryId: String, scopeKey: String): List<StoredTurn>
    fun saveTurn(libraryId: String, scopeKey: String, turn: StoredTurn)
    fun clearChat(libraryId: String, scopeKey: String)
    fun chatSummaries(libraryId: String): List<ChatSummary>
}
