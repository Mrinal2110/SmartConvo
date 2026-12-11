package app.smartconvo.engine.voice

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class VoiceSessionTest {
    @Test fun `commands and questions`() {
        val v = VoiceSession()
        assertIs<VoiceSession.Action.Ask>(v.heard("what is the rent?"))
        assertIs<VoiceSession.Action.StopTalking>(v.heard("Stop."))
        assertIs<VoiceSession.Action.GoBack>(v.heard("never mind"))
        assertEquals(VoiceSession.NOTHING_YET, (v.heard("repeat that") as VoiceSession.Action.Say).text)
        v.speak(AnswerRecord(Outcome.ANSWERED, "Rs. 20,000 a month.", "Rs. 20,000 a month."))
        assertEquals("Rs. 20,000 a month.", (v.heard("say that again") as VoiceSession.Action.Say).text)
        // "stop the lease" is a question, not the stop command
        assertIs<VoiceSession.Action.Ask>(v.heard("how do I stop the lease early"))
    }

    @Test fun `more reads the rest`() {
        val v = VoiceSession()
        v.speak(AnswerRecord(Outcome.ANSWERED, "x", "One is first. Two is second. Three is third. Four is fourth."))
        val more = (v.heard("more") as VoiceSession.Action.Say).text
        assertTrue(more.startsWith("Three is third."), more)
        v.heard("more")
        assertEquals(VoiceSession.NO_MORE, (v.heard("more") as VoiceSession.Action.Say).text)
    }

    @Test fun `silence reprompts once then ends`() {
        val v = VoiceSession()
        assertIs<VoiceSession.Action.Say>(v.onSilence())
        assertIs<VoiceSession.Action.EndSession>(v.onSilence())
        assertIs<VoiceSession.Action.Say>(v.onSilence())
    }

    @Test fun `spoken text stays short`() {
        val long = "The deposit is Rs. 40,000. It is refundable within 30 days. Deductions apply for damage. Interest is not paid."
        val s = VoiceSession.spoken(long)
        assertTrue(s.startsWith("The deposit is Rs. 40,000. It is refundable within 30 days."), s)
        assertTrue(s.endsWith("More on screen."), s)
        assertEquals("Five years.", VoiceSession.spoken("Five years."))
    }
}
