package com.folenzo.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A linked folder: what becomes one row in My Space, and what is left alone. */
class LinkedFolderTest {
    private fun f(path: String, stamp: String = "1") = FolderFile(path, path, stamp)
    private fun pieces(words: Map<String, String>, vararg paths: String) =
        LinkedFolder.pieces(paths.map { f(it) }) { words[it.path] }.associate { p -> p.main.path to p.parts.map { it.path }.toSet() }

    @Test fun aPageBringsWhatItNames() {
        val words = mapOf("snake.html" to "<script src=game.js></script><link href=look.css>", "game.js" to "load('levels.json')", "look.css" to "")
        assertEquals(
            mapOf("snake.html" to setOf("snake.html", "game.js", "look.css", "levels.json"), "Lease.pdf" to setOf("Lease.pdf")),
            pieces(words, "snake.html", "game.js", "look.css", "levels.json", "Lease.pdf"),
        )
    }

    @Test fun aFolderWithAnIndexIsOneThing() = assertEquals(
        mapOf("site/index.html" to setOf("site/index.html", "site/about.html", "site/js/a.js"), "notes.txt" to setOf("notes.txt")),
        pieces(emptyMap(), "site/index.html", "site/about.html", "site/js/a.js", "notes.txt"),
    )

    @Test fun anUnfinishedProjectWaitsForItsPage() {
        assertEquals(emptyMap<String, Any>(), pieces(emptyMap(), "app/package.json", "app/src/main.tsx", "app/index.html"))
        assertEquals(setOf("app/dist/index.html"), pieces(emptyMap(), "app/package.json", "app/dist/index.html", "app/dist/a.js").keys)
    }

    @Test fun hiddenAndHalfDownloadedFilesStayOut() =
        assertTrue(pieces(emptyMap(), ".secret/a.pdf", "node_modules/x/index.html", "film.crdownload", "Thumbs.db").isEmpty())

    @Test fun aChangedPartChangesThePage() {
        fun stamp(js: String) = LinkedFolder.pieces(listOf(f("a.html"), f("a.js", js))) { if (it.path == "a.html") "a.js" else "" }.single().stamp
        assertTrue(stamp("1") != stamp("2")); assertEquals(stamp("1"), stamp("1"))
    }
}
