package app.smartconvo.communities

import app.smartconvo.engine.Outcome

/**
 * Usage events for the opt-in beta analytics (friends beta). Fixed names only: no document text,
 * questions, file names or messages are ever attached. Sent only after the person turns analytics on.
 */
enum class Event {
    BETA_OPEN, BETA_OPT_IN, READING_OPEN, IMPORT_SUCCESS, SOURCE_OPEN,
    QUESTION_ANSWERED, QUESTION_CALCULATED, QUESTION_CLARIFICATION, QUESTION_MISSING,
    QUESTION_UNSUPPORTED, QUESTION_CONFLICTING, COMMUNITY_OPEN, COMMUNITY_FOLLOW,
    COMMUNITY_CREATE, PUBLICATION_OPEN, PUBLICATION_PUBLISH, NOTE_SENT, NOTE_REPLIED;

    companion object {
        fun answer(outcome: Outcome) = runCatching { valueOf("QUESTION_${outcome.name}") }.getOrNull()
    }
}
