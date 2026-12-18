package app.smartconvo.communities

import app.smartconvo.engine.Outcome

/**
 * Usage events for the opt-in analytics. Fixed names only: no document text, questions, file names or
 * messages are ever attached. Sent only after the person turns "Share usage stats" on.
 * Same names, same order as design/analytics.json, which iOS and Windows follow too (checked by
 * cloud/tests/test_usage.py).
 */
enum class Event {
    BETA_OPEN, BETA_OPT_IN, IMPORT_SUCCESS, READING_OPEN, SOURCE_OPEN,
    QUESTION_ANSWERED, QUESTION_CALCULATED, QUESTION_CLARIFICATION, QUESTION_MISSING,
    QUESTION_UNSUPPORTED, QUESTION_CONFLICTING, COMMUNITY_OPEN, COMMUNITY_FOLLOW,
    COMMUNITY_CREATE, PUBLICATION_OPEN, PUBLICATION_PUBLISH, NOTE_SENT, NOTE_REPLIED,
    LISTEN_START, LISTEN_FINISH, READ_ALONG_START, BOOKMARK_ADD, FIND_IN_FILE, SLEEP_TIMER_SET, VOICE_CHOSEN, PRONUNCIATIONS_SAVED,
    SPOTLIGHT_ANSWER, SOURCE_CHANGED, IMPORT_FAILED;

    companion object {
        fun answer(outcome: Outcome) = runCatching { valueOf("QUESTION_${outcome.name}") }.getOrNull()
    }
}
