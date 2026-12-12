package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.index.Field
import app.smartconvo.engine.index.Subject
import app.smartconvo.engine.index.Text

/** A real-world thing the user can talk about; the same name in several documents is one entity. */
data class Entity(val name: String, val subjects: List<Subject>) {
    val key: String get() = Text.normalize(name).trim()
    val keys: Set<String> get() = subjects.map { it.key }.toSet()
}

data class Pending(val question: String, val options: List<Entity>)

/**
 * Short conversational memory: the resolved entity, the last field used, and any pending
 * clarification. A previous answer is never used as evidence; follow-ups re-read the source.
 */
class ConversationState(private val maxTurns: Int = 10) {
    val turns = ArrayDeque<Pair<String, AnswerRecord>>()
    var entity: Entity? = null
    /** How the user last referred to the entity ("Ravi"), used to phrase answers naturally. */
    var alias: String? = null
    var lastField: Field? = null
    var lastQuestion: String? = null
    var pending: Pending? = null
    val recentEntities = ArrayDeque<Entity>()
    var libraryGeneration: Long = -1
    /** The dated entry (job, study period) the last answer was about, for "before that?" and "what does that company do?". */
    var lastEntry: app.smartconvo.engine.index.TimelineEntry? = null

    fun remember(question: String, answer: AnswerRecord) {
        turns.addLast(question to answer)
        while (turns.size > maxTurns) turns.removeFirst()
    }

    fun focus(e: Entity, aliasUsed: String?) {
        entity = e
        alias = aliasUsed ?: alias?.takeIf { entity?.key == e.key } ?: e.name
        recentEntities.removeAll { it.key == e.key }
        recentEntities.addLast(e)
        while (recentEntities.size > 3) recentEntities.removeFirst()
    }

    fun reset() {
        turns.clear(); entity = null; alias = null; lastField = null; lastQuestion = null; pending = null; lastEntry = null
        recentEntities.clear()
    }
}
