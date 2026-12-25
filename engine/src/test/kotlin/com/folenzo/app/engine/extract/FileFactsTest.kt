package com.folenzo.app.engine.extract

import com.folenzo.app.engine.library.InMemoryStore
import com.folenzo.app.engine.library.Library
import com.folenzo.app.engine.suite.JvmPdfGlyphs
import kotlin.test.Test
import kotlin.test.assertEquals

class FileFactsTest {
    @Test fun `imported files give only fixed choices`() {
        fun read(name: String) = Library("t", InMemoryStore()).let { l ->
            l.add(Importer.extract(name, javaClass.getResource("/$name")!!.readBytes(), JvmPdfGlyphs)); l.documents.single()
        }
        val txt = read("Leave-Policy.txt")
        assertEquals(mapOf("format" to "txt", "pages" to "none", "scan" to "none"), FileFacts.imported(txt))
        assertEquals("pasted", FileFacts.imported(txt, pasted = true)["format"])
        val pdf = read("Forest-Cafe-Pitch-Deck.pdf")
        assertEquals("pdf", FileFacts.imported(pdf)["format"])
        assertEquals("none", FileFacts.imported(pdf)["scan"])
    }

    @Test fun `page ranges, names and reasons`() {
        assertEquals(listOf("none", "1", "2-5", "6-20", "21-100", "101+"), listOf(null, 1, 5, 20, 100, 101).map(FileFacts::pages))
        assertEquals("xlsx", FileFacts.formatOfName("Fees 2026.XLSM"))
        assertEquals("other", FileFacts.formatOfName("photo.jpg"))
        assertEquals("protected", FileFacts.reasonOf(LegacyOffice.PROTECTED))
        assertEquals("too_large", FileFacts.reasonOf("The file is larger than 50 MB and cannot be imported."))
        assertEquals("corrupt", FileFacts.reasonOf("This Word file is damaged and cannot be opened."))
        assertEquals("unsupported", FileFacts.reasonOf("Unsupported file type. Supported imports are PDF…"))
        assertEquals("unread_scan", FileFacts.reasonOf(Importer.UNREAD_SCAN))
        assertEquals("other", FileFacts.reasonOf("Unexpected error while reading the file."))
    }
}
