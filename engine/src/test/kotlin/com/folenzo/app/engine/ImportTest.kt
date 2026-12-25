package com.folenzo.app.engine

import com.folenzo.app.engine.extract.DocxExtractor
import com.folenzo.app.engine.extract.ImportException
import com.folenzo.app.engine.extract.Importer
import com.folenzo.app.engine.extract.PdfPages
import com.folenzo.app.engine.extract.TxtExtractor
import com.folenzo.app.engine.library.CommitResult
import com.folenzo.app.engine.library.InMemoryStore
import com.folenzo.app.engine.library.Library
import com.folenzo.app.engine.library.LibraryStore
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

fun docx(vararg paragraphs: Pair<String?, String>, tableRows: List<List<String>> = emptyList()): ByteArray {
    val body = StringBuilder()
    for ((style, text) in paragraphs) {
        body.append("<w:p>")
        if (style != null) body.append("<w:pPr><w:pStyle w:val=\"$style\"/></w:pPr>")
        body.append("<w:r><w:t xml:space=\"preserve\">${text.replace("&", "&amp;").replace("<", "&lt;")}</w:t></w:r></w:p>")
    }
    if (tableRows.isNotEmpty()) {
        body.append("<w:tbl>")
        for (r in tableRows) {
            body.append("<w:tr>")
            for (c in r) body.append("<w:tc><w:p><w:r><w:t>$c</w:t></w:r></w:p></w:tc>")
            body.append("</w:tr>")
        }
        body.append("</w:tbl>")
    }
    val xml = """<?xml version="1.0" encoding="UTF-8"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body</w:body></w:document>"""
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { z ->
        z.putNextEntry(ZipEntry("[Content_Types].xml")); z.write("<Types/>".toByteArray()); z.closeEntry()
        z.putNextEntry(ZipEntry("word/document.xml")); z.write(xml.toByteArray()); z.closeEntry()
    }
    return out.toByteArray()
}

class ImportAndQuotaTest {
    @Test fun `no file count cap and no text allowance`() {
        val l = Library("m", InMemoryStore())
        repeat(60) { i -> assertIs<CommitResult.Committed>(l.add(TxtExtractor.extract("d$i.txt", "doc $i".toByteArray()))) }

        // Bru, 18 Dec: no cap. More than the old 10 MB of text goes in.
        val big = Library("b", InMemoryStore())
        val line = "a".repeat(999) + "\n\n"
        assertIs<CommitResult.Committed>(big.add(TxtExtractor.extract("big.txt", line.repeat(10_000).toByteArray())))
        assertIs<CommitResult.Committed>(big.add(TxtExtractor.extract("more.txt", line.repeat(2_000).toByteArray())))
        assertTrue(big.textBytes > 10_000_000)
    }

    @Test fun `failed replacement keeps previous revision`() {
        val failing = object : LibraryStore by InMemoryStore() {
            var fail = false
            override fun commit(libraryId: String, rev: DocumentRevision, replacedKey: String?) { if (fail) error("disk full") }
        }
        val l = Library("p", failing)
        val first = (l.add(TxtExtractor.extract("a.txt", "Warranty: 24 months".toByteArray())) as CommitResult.Committed).revision
        failing.fail = true
        assertIs<CommitResult.Rejected>(l.replace(first.docId, TxtExtractor.extract("a.txt", "Warranty: 36 months".toByteArray())))
        assertEquals(1, l.find(first.docId)!!.revision)
        assertEquals("Warranty: 24 months", l.find(first.docId)!!.blocks.single().text)
    }

    @Test fun `txt encodings`() {
        assertEquals("héllo", TxtExtractor.decode("héllo".toByteArray(Charsets.UTF_8)))
        assertEquals("héllo", TxtExtractor.decode(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "héllo".toByteArray(Charsets.UTF_16LE)))
        val e = assertFailsWith<ImportException> { TxtExtractor.decode(byteArrayOf(0x68, 0xE9.toByte(), 0x6C)) }
        assertTrue("UTF-8" in e.reason)
    }

    @Test fun `docx paragraphs headings and cells`() {
        val blocks = DocxExtractor.extract("t.docx", docx("Heading1" to "Ravi Kumar", null to "A & B", tableRows = listOf(listOf("x", "y")))).blocks
        assertEquals(BlockKind.HEADING, blocks[0].kind)
        assertEquals("A & B", blocks[1].text)
        assertEquals(BlockKind.CELL, blocks[2].kind)
    }

    @Test fun `bad files give specific reasons`() {
        assertTrue("password" in assertFailsWith<ImportException> { Importer.extract("x.docx", byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0, 0), null) }.reason)
        assertTrue("corrupt" in assertFailsWith<ImportException> { Importer.extract("x.pdf", "hello".toByteArray(), null) }.reason)
        assertTrue("Unsupported" in assertFailsWith<ImportException> { Importer.extract("x.bin", byteArrayOf(1, 0, 2, 0), null) }.reason)
    }

    @Test fun `pdf skipped pages are marked`() {
        val d = PdfPages.build("m.pdf", listOf("Serial number: AB-00924\nThis page has text.", "   ", "Warranty: 24 months for all parts"))
        assertEquals(listOf(2), d.notes.skippedPages)
        assertEquals(3, d.blocks.last().locator.page)
    }
}
