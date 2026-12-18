package app.smartconvo.engine

import app.smartconvo.engine.library.InMemoryNicknameStore
import app.smartconvo.engine.library.Mentions
import app.smartconvo.engine.library.Nicknames
import kotlin.test.*

class NicknamesTest {
    @Test
    fun nicknamesAreKeptUniqueAndSurviveReload() {
        val store = InMemoryNicknameStore()
        val n = Nicknames("lib", store)
        assertEquals(Nicknames.Result.Saved("lease"), n.set("d1", "  @lease "))
        assertEquals(Nicknames.Result.Taken("d1"), n.set("d2", "LEASE"))
        assertEquals(Nicknames.Result.Saved("rent 2026"), n.set("d2", "rent   2026"))
        assertIs<Nicknames.Result.Invalid>(n.set("d3", "a/b"))
        assertIs<Nicknames.Result.Invalid>(n.set("d3", "x".repeat(Nicknames.MAX + 1)))
        assertEquals("lease", Nicknames("lib", store).of("d1"))
        assertEquals(Nicknames.Result.Saved(null), n.set("d1", " "))
        assertNull(Nicknames("lib", store).of("d1"))
        n.sync(setOf("d1"))
        assertNull(Nicknames("lib", store).of("d2"))
    }

    @Test
    fun mentionTokenIsFoundOnlyAtAWordStart() {
        assertEquals(Mentions.Token('/', "lea", 0, 4), Mentions.active("/lea"))
        assertEquals(Mentions.Token('#', "ta", 8, 11), Mentions.active("what is #ta"))
        assertEquals(Mentions.Token('/', "", 5, 6), Mentions.active("rent /"))
        assertNull(Mentions.active("mail bru@example"))
        assertNull(Mentions.active("@bru")) // "@" is for people, never a file
        assertNull(Mentions.active("rent and/or"))
        assertNull(Mentions.active("/lease when"))
        assertNull(Mentions.active("plain text"))
        val t = Mentions.active("when is rent due /lea")!!
        assertEquals("when is rent due ", Mentions.remove("when is rent due /lea", t))
        assertEquals("when is rent due", Mentions.remove("/lea when is rent due", Mentions.active("/lea when is rent due", 4)!!))
    }

    @Test
    fun suggestionsPreferNicknamesAndBetterMatches() {
        val docs = listOf(
            Mentions.Candidate("a", "Bank statement", null, listOf("Bank statement March.pdf")),
            Mentions.Candidate("b", "lease", "Flat 4B rental agreement.pdf", listOf("lease", "Flat 4B rental agreement.pdf")),
            Mentions.Candidate("c", "Release notes", null, listOf("Release notes.docx")),
        )
        assertEquals(listOf("b", "c"), Mentions.suggest("lea", docs).map { it.id })
        assertEquals(listOf("b"), Mentions.suggest("rental", docs).map { it.id })
        assertEquals(listOf("a", "b", "c"), Mentions.suggest("", docs).map { it.id })
        assertTrue(Mentions.suggest("zzz", docs).isEmpty())
    }
}
