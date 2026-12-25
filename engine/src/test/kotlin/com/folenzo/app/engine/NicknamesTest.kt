package com.folenzo.app.engine

import com.folenzo.app.engine.library.InMemoryNicknameStore
import com.folenzo.app.engine.library.Nicknames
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
}
