package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.index.Field
import app.smartconvo.engine.index.Subject

/** A real-world thing the user can talk about; a name alone never links two records. */
data class Entity(val name: String, val subjects: List<Subject>) {
    val key: String get() = subjects.single().key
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

    fun remember(question: String, answer: AnswerRecord) {
        turns.addLast(question to answer)
        while (turns.size > maxTurns) turns.removeFirst()
    }

    fun focus(e: Entity, aliasUsed: String?) {
        if (entity?.key != e.key) { lastField = null; alias = null }
        entity = e
        alias = aliasUsed ?: alias ?: shortName(e.name)
        recentEntities.removeAll { it.key == e.key }
        recentEntities.addLast(e)
        while (recentEntities.size > 3) recentEntities.removeFirst()
    }

    fun reset() {
        turns.clear(); entity = null; alias = null; lastField = null; lastQuestion = null; pending = null
        recentEntities.clear()
    }

    companion object {
        fun shortName(name: String): String = name.trim()
    }
}
