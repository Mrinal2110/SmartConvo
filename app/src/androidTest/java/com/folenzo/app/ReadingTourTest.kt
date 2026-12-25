package com.folenzo.app

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.folenzo.app.ui.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * The app end to end on a device: import files (Word, text, a PDF made on the phone), read them, tag one and see only
 * that tag's files, search, delete with Undo and Settings. Every step is recorded in files/shots/results.tsv (ok or
 * failed, with the reason) and screenshotted, so one failure doesn't hide the rest.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ReadingTourTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val device get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val vm get() = rule.activity.vm
    private val dir by lazy { File(ctx.filesDir, "shots").apply { deleteRecursively(); mkdirs() } }
    private val results = StringBuilder("step\tresult\tdetail\n")
    private var failed = 0
    private var n = 0

    private fun step(name: String, block: () -> Unit) {
        val r = runCatching(block)
        if (r.isFailure) failed++
        val why = r.exceptionOrNull()?.let { (it.message ?: it.javaClass.simpleName).replace('\n', ' ').take(300) }.orEmpty()
        results.append(name).append('\t').append(if (r.isSuccess) "ok" else "FAILED").append('\t').append(why).append('\n')
        runCatching { shot(name) }
        File(dir, "results.tsv").writeText(results.toString())
    }

    private fun shot(name: String) {
        rule.runOnUiThread {
            val w = rule.activity.window
            androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        }
        rule.waitForIdle(); Thread.sleep(700); dismissSystemDialogs()
        var bmp: Bitmap? = null
        repeat(5) { if (bmp == null) { bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot(); if (bmp == null) Thread.sleep(500) } }
        n++
        bmp?.let { b -> File(dir, "%02d-%s.png".format(n, name)).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    private fun dismissSystemDialogs() {
        repeat(3) { val wait = device.findObject(By.text("Wait")) ?: return; runCatching { wait.click() }; Thread.sleep(500) }
    }

    private fun sample(name: String, bytes: ByteArray): Uri = Uri.fromFile(File(File(ctx.cacheDir, "samples").apply { mkdirs() }, name).apply { writeBytes(bytes) })

    private fun has(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun await(text: String) = rule.waitUntilAtLeastOneExists(hasText(text, substring = true), 10_000)
    private fun tap(text: String) { await(text); rule.onAllNodesWithText(text, substring = true).onFirst().performClick(); rule.waitForIdle() }
    private fun back() { device.pressBack(); rule.waitForIdle() }

    @Test fun reading() {
        rule.waitUntil(30_000) { !vm.busy }
        step("empty") { await("Nothing here yet") }

        step("import") {
            val files = listOf(
                sample("Staff-List.docx", docx("Heading1" to "Ravi Kumar", null to "Annual leave: 24 days", "Heading1" to "Priya Sharma", null to "Address: 14 Lake Road, Pune")),
                sample("Pump-Manual.txt", "PUMP P-200 MANUAL\n\nOperate the pump between 5 and 45 degrees.\n\nClean the inlet filter every 3 months.\n".toByteArray()),
                sample("Leave-Policy.pdf", pdf(listOf("LEAVE POLICY", "", "Each full time employee gets 24 days of paid leave.", "Sick leave longer than 3 days needs a note from a doctor."))),
            )
            rule.runOnUiThread { vm.import(files) }
            rule.waitUntil(30_000) { vm.documents.size == 3 }
            await("Leave Policy")
        }

        step("no-answering-left") {
            for (gone in listOf("Chat", "Ask", "Talk", "Spotlight")) assertTrue("\"$gone\" is still on My Space", !has(gone))
        }

        step("word-file-opens-in-the-reader") { tap("Staff List"); await("Annual leave: 24 days"); await("Listen") }
        step("listen") { tap("Listen"); rule.waitUntilAtLeastOneExists(hasContentDescription("Sleep timer"), 10_000) }
        step("back-from-the-reader") { back(); await("Pump Manual") }

        step("pdf-opens-as-pages") {
            tap("Leave Policy")
            await("Page 1 of 1")
            rule.waitUntilAtLeastOneExists(hasContentDescription("Page 1"), 10_000)
        }
        step("pdf-text-view") {
            rule.onAllNodesWithContentDescription("Text view and Listen").onFirst().performClick()
            await("24 days of paid leave")
        }
        step("back-to-my-space") { back(); back(); await("Pump Manual") }

        step("tag-shows-only-its-files") {
            val pump = vm.documents.first { it.name.startsWith("Pump") }.docId
            rule.runOnUiThread { vm.createFolder("Machines", listOf(pump)) }
            tap("#Machines")
            rule.waitUntil(5_000) { !has("Staff List") }
            assertTrue("The tagged file should stay", has("Pump Manual"))
        }
        step("tag-off-shows-all") { tap("#Machines"); await("Staff List") }

        step("search") {
            rule.onAllNodesWithContentDescription("Search").onFirst().performClick()
            rule.onNode(hasSetTextAction()).performTextInput("pump")
            rule.waitUntil(5_000) { !has("Staff List") }
            assertTrue("Search should find the file", has("Pump Manual"))
            rule.onAllNodesWithContentDescription("Close search").onFirst().performClick()
            await("Staff List")
        }

        step("file-menu") {
            rule.onAllNodesWithText("Staff List", substring = true).onFirst().performTouchInput { longClick() }
            await("Open the original"); await("Select several")
        }
        step("close-menu") { back(); rule.waitUntil(5_000) { !has("Select several") } }

        step("delete-and-undo") {
            val id = vm.documents.first { it.name.startsWith("Staff") }.docId
            rule.runOnUiThread { vm.deleteWithUndo(id) }
            rule.waitUntil(5_000) { vm.documents.size == 2 }
            tap("Undo")
            rule.waitUntil(5_000) { vm.documents.size == 3 }
        }

        step("settings") {
            rule.onAllNodesWithContentDescription("Settings").onFirst().performClick()
            await("Reading voice")
            for (gone in listOf("Chat view", "Accuracy check", "Delete old chats")) assertTrue("\"$gone\" is still in Settings", !has(gone))
        }
        step("dark-look") { rule.runOnUiThread { vm.updateTheme("dark") }; rule.waitForIdle() }

        File(dir, "results.tsv").writeText(results.toString())
        assertTrue("$failed step(s) failed; see results.tsv", failed == 0)
    }

    /** A real PDF with a text layer, drawn on the phone (A4 at 72 dpi). */
    private fun pdf(lines: List<String>): ByteArray {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val paint = Paint().apply { textSize = 13f; isAntiAlias = true }
        var y = 72f
        for (l in lines) { if (l.isNotEmpty()) page.canvas.drawText(l, 56f, y, paint); y += 26f }
        doc.finishPage(page)
        return ByteArrayOutputStream().also { doc.writeTo(it); doc.close() }.toByteArray()
    }

    private fun docx(vararg paragraphs: Pair<String?, String>): ByteArray {
        val body = StringBuilder()
        for ((style, text) in paragraphs) {
            body.append("<w:p>")
            if (style != null) body.append("<w:pPr><w:pStyle w:val=\"$style\"/></w:pPr>")
            body.append("<w:r><w:t xml:space=\"preserve\">$text</w:t></w:r></w:p>")
        }
        val xml = """<?xml version="1.0" encoding="UTF-8"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body</w:body></w:document>"""
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("[Content_Types].xml")); z.write("<Types/>".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("word/document.xml")); z.write(xml.toByteArray()); z.closeEntry()
        }
        return out.toByteArray()
    }
}
