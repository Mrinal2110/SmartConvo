package app.smartconvo.engine.eval

import app.smartconvo.engine.extract.FileFacts
import app.smartconvo.engine.extract.LegacyOffice
import app.smartconvo.engine.suite.ConversationSuite
import kotlin.test.Test
import kotlin.test.assertEquals

class FileFactsTest {
    @Test fun `imported files give only fixed choices`() {
        val lib = ConversationSuite.libraryOf(listOf(
            "Leave-Policy.txt" to javaClass.getResource("/Leave-Policy.txt")!!.readBytes(),
            "Forest-Cafe-Pitch-Deck.pdf" to javaClass.getResource("/Forest-Cafe-Pitch-Deck.pdf")!!.readBytes(),
        ))
        val txt = lib.documents.first { it.name.endsWith(".txt") }
        assertEquals(mapOf("format" to "txt", "pages" to "none", "scan" to "none"), FileFacts.imported(txt))
        assertEquals("pasted", FileFacts.imported(txt, pasted = true)["format"])
        val pdf = lib.documents.first { it.name.endsWith(".pdf") }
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
        assertEquals("unread_scan", FileFacts.reasonOf(app.smartconvo.engine.extract.Importer.UNREAD_SCAN))
        assertEquals("other", FileFacts.reasonOf("Unexpected error while reading the file."))
    }
}
