package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation

/**
 * One shape for the conversation, read the same way by the chat screen, the history, follow-ups, the
 * read-aloud voice and the companion device: each message has a role and typed parts. The answer text, what
 * to say aloud, where it came from, the evidence span, any working and reply choices are separate parts,
 * so no reader has to pick them apart from a sentence.
 */
enum class Role { USER, ASSISTANT }

sealed interface Part {
    data class Text(val text: String) : Part
    data class Spoken(val text: String) : Part
    data class Source(val citation: Citation, val label: String) : Part
    data class Evidence(val citation: Citation, val text: String) : Part
    data class Working(val lines: List<String>) : Part
    data class Choices(val options: List<String>) : Part
}

data class ChatMessage(val role: Role, val parts: List<Part>) {
    val text: String get() = parts.filterIsInstance<Part.Text>().joinToString("\n") { it.text }
    /** What a voice says: the spoken part when there is one, else the text. Never the sources. */
    val spoken: String get() = parts.filterIsInstance<Part.Spoken>().firstOrNull()?.text ?: text
    val sources: List<Part.Source> get() = parts.filterIsInstance<Part.Source>()
    /** "Leave Policy · p. 2 · +1", or "Show calculation" for a calculation with no source. */
    val sourceHint: String?
        get() {
            val s = sources.firstOrNull()
            val working = parts.any { it is Part.Working }
            if (s == null) return if (working) "Show calculation" else null
            val others = sources.map { it.citation.docId }.distinct().size - 1
            return listOfNotNull(s.label, if (others > 0) "+$others" else null, if (working) "calculated" else null).joinToString(" · ")
        }
}

object ChatMessages {
    fun question(q: String) = ChatMessage(Role.USER, listOf(Part.Text(q)))

    fun answer(a: AnswerRecord, name: (String) -> String = { Templates.friendlyName(it) }): ChatMessage {
        val parts = mutableListOf<Part>(Part.Text(a.display))
        val spoken = a.spokenText()
        if (spoken != a.display) parts += Part.Spoken(spoken)
        for (c in a.citations) {
            val where = c.locator.page?.let { "p. $it" } ?: c.locator.lineStart?.let { "line $it" }
            parts += Part.Source(c, listOfNotNull(name(c.docName), where).joinToString(" · "))
        }
        a.citations.firstOrNull()?.let { c -> parts += Part.Evidence(c, c.spanText) }
        if (a.calculation.isNotEmpty()) parts += Part.Working(a.calculation)
        if (a.options.isNotEmpty()) parts += Part.Choices(a.options)
        return ChatMessage(Role.ASSISTANT, parts)
    }

    fun turn(q: String, a: AnswerRecord?): List<ChatMessage> = listOfNotNull(question(q), a?.let { answer(it) })
}
