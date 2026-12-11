package app.smartconvo.engine.voice

import app.smartconvo.engine.AnswerRecord

/**
 * The hands-free side of a conversation, independent of where the audio comes from (phone mic now,
 * a voice device later). It decides what a spoken utterance means before it reaches the question
 * pipeline: a few built-in commands, or a question for vm.ask. It also owns the spoken form of an
 * answer (short, with detail left on screen) and the silence rule: re-prompt once, then stop.
 */
class VoiceSession {
    sealed interface Action {
        /** Send to the question pipeline (the same entry point as typed questions). */
        data class Ask(val question: String) : Action
        data class Say(val text: String, val thenListen: Boolean) : Action
        data object StopTalking : Action
        data object EndSession : Action
        /** Undo the last question's context: the next question starts fresh. */
        data object GoBack : Action
    }

    private var lastSpoken: String? = null
    private var remainder: String? = null
    private var silences = 0
    private var misses = 0

    fun heard(utterance: String): Action {
        silences = 0
        val u = utterance.lowercase().trim().trimEnd('.', '!', '?')
        return when {
            u.isEmpty() -> onSilence()
            REPEAT.matches(u) -> lastSpoken?.let { Action.Say(it, thenListen = true) } ?: Action.Say(NOTHING_YET, thenListen = true)
            STOP.matches(u) -> Action.StopTalking
            END.matches(u) -> Action.EndSession
            HELP.matches(u) -> Action.Say(HELP_TEXT, thenListen = true)
            MORE.matches(u) -> remainder?.let { r -> spoken(r).also { lastSpoken = it; remainder = rest(r) }.let { Action.Say(it, thenListen = true) } }
                ?: Action.Say(NO_MORE, thenListen = true)
            BACK.matches(u) -> Action.GoBack
            else -> Action.Ask(utterance.trim())
        }
    }

    /** Nothing was heard: ask once more, then end quietly. */
    fun onSilence(): Action = if (++silences == 1) Action.Say(REPROMPT, thenListen = true) else { silences = 0; Action.EndSession }

    /** What to say for an answer, remembered for "repeat". */
    fun speak(answer: AnswerRecord): String {
        val full = answer.spokenText()
        remainder = rest(full)
        // Catch-all: after two answers in a row that found nothing, say how to ask instead of failing again.
        misses = if (answer.outcome == app.smartconvo.engine.Outcome.MISSING) misses + 1 else 0
        val say = spoken(full) + if (misses >= 2) " $REPHRASE" else ""
        if (misses >= 2) misses = 0
        return say.also { lastSpoken = it }
    }

    /** The part of [full] that [spoken] left out, for "more". */
    private fun rest(full: String): String? {
        val said = spoken(full).removeSuffix(" More on screen.").removeSuffix(". More on screen.")
        val idx = full.indexOf(said)
        val r = if (idx >= 0) full.substring(idx + said.length).trim() else ""
        return r.takeIf { it.length > 2 }
    }

    companion object {
        /** Said when an answer takes longer than this, so silence never feels like a dropped question. */
        const val CHECKING_AFTER_MS = 700L
        const val CHECKING = "Checking."
        const val REPROMPT = "I'm listening. What would you like to know?"
        const val NOTHING_YET = "I haven't answered anything yet."
        const val HELP_TEXT = "Ask anything about your documents. You can also say repeat, more, stop, or go back."
        const val NO_MORE = "That's all of it."
        const val REPHRASE = "Try naming what you're after, like the rent amount or the end date."

        /**
         * Speech is short: the first two sentences, at most about 220 characters, ending on a full
         * sentence. Lists are read as the first three items. The rest stays on screen.
         */
        fun spoken(text: String, max: Int = 220): String {
            val t = text.replace(Regex("\\s+"), " ").trim()
            val sentences = Regex("(?<=[.!?])\\s+(?=[A-Z0-9\"“(])").split(t).fold(mutableListOf<String>()) { acc, piece ->
                // "Rs. 40,000" and "No. 12" are not sentence ends.
                if (acc.isNotEmpty() && ABBREV.containsMatchIn(acc.last())) acc[acc.lastIndex] = acc.last() + " " + piece else acc += piece
                acc
            }
            val sb = StringBuilder()
            for ((i, s) in sentences.withIndex()) {
                if (i >= 2 || (sb.isNotEmpty() && sb.length + s.length > max)) { sb.append(" More on screen."); break }
                if (sb.isNotEmpty()) sb.append(' ')
                sb.append(s)
            }
            var out = sb.toString()
            if (out.length > max + 20) out = out.substring(0, out.lastIndexOf(' ', max).coerceAtLeast(max / 2)).trimEnd(',', ';') + ". More on screen."
            return out
        }

        private val ABBREV = Regex("(?i)\\b(?:rs|no|nos|mr|mrs|ms|dr|st|sr|jr|p|pp|e\\.g|i\\.e|vs|approx|inc|ltd|co|sec|art|cl)\\.$")
        private val REPEAT = Regex("(?:please )?(?:repeat(?: that| it)?|say (?:that|it) again|again|come again|pardon|what did you say)(?: please)?")
        private val STOP = Regex("(?:stop|quiet|be quiet|shush|enough|ok stop|okay stop|stop talking|cancel)(?: please)?")
        private val END = Regex("(?:that's all|that is all|bye|goodbye|thank you,? that's all|exit|close|done|i'm done|end)(?: please)?")
        private val MORE = Regex("(?:more|tell me more|go on|continue|next|and then|what else|keep going)(?: please)?")
        private val HELP = Regex("(?:help|what can (?:i|you) (?:say|do|ask)|how does this work)")
        private val BACK = Regex("(?:go back|start over|new question|forget that|never mind|nevermind)")
    }
}
