package app.smartconvo.communities

import app.smartconvo.engine.Outcome
import org.junit.Assert.*
import org.junit.Test

class CommunityTest {
    @Test fun separateReadingsHaveSeparateEvidence() {
        val a = CommunityReading.open("a.txt", "Name: Ravi\nDate of birth: 15 August 1995".toByteArray())
        val b = CommunityReading.open("b.txt", "Name: Ravi\nDate of birth: 21 May 2001".toByteArray())
        for ((reading, expected) in listOf(a to "15 August 1995", b to "21 May 2001")) {
            val result = reading.engine.ask("When was Ravi born?")
            assertEquals(Outcome.ANSWERED, result.outcome)
            assertTrue(result.citations.any { expected in it.blockText })
            assertTrue(expected in result.display)
        }
    }

    @Test fun outcomesUseFixedEventNames() {
        assertEquals(Outcome.entries.size, Outcome.entries.map(Event::answer).distinct().size)
        assertTrue(Event.entries.all { it.name.lowercase().matches(Regex("[a-z][a-z_]{0,39}")) })
    }

    @Test fun publicationDigestUsesLowercaseHex() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Api.sha256("abc".toByteArray()))
    }
}
