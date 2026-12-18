package app.smartconvo

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasImeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import app.smartconvo.ui.MainActivity
import app.smartconvo.ui.Scope
import app.smartconvo.ui.TurnState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * The 0.9.5 experiment, end to end on a device, with the real engine: import files (Word, text, a PDF made on
 * the phone), ask across them, "/" short names, My Space tags and select-several, a single PDF's chat with
 * Spotlight, the Chat view setting, delete, Settings and the light look. Every step is recorded in
 * files/shots/results.tsv (ok or failed, with the reason) and screenshotted, so one failure doesn't hide the rest.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ExperimentTourTest {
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

    private fun typeAndSend(q: String) {
        rule.onNode(hasSetTextAction() and hasImeAction(androidx.compose.ui.text.input.ImeAction.Send)).performTextInput(q)
        rule.onAllNodesWithContentDescription("Send question").onLast().performClick()
    }

    /** Asks in whatever chat is on screen and checks the answer the engine gave. */
    private fun ask(q: String, expect: String?) {
        val before = vm.chat.size
        typeAndSend(q)
        rule.waitUntil(20_000) { vm.chat.size > before && vm.chat.last().state == TurnState.DONE }
        val shown = vm.chat.last().answer?.display.orEmpty()
        if (expect != null) assertTrue("Expected \"$expect\" in the answer to \"$q\", got \"$shown\"", expect in shown)
    }

    private fun openMySpace() { rule.onAllNodesWithContentDescription("My Space").onLast().performClick(); rule.waitForIdle() }

    private fun sample(name: String, bytes: ByteArray): Uri = Uri.fromFile(File(File(ctx.cacheDir, "samples").apply { mkdirs() }, name).apply { writeBytes(bytes) })

    @Test fun experiment() {
        rule.waitUntil(30_000) { !vm.busy }
        step("opens") { rule.waitForIdle() }

        step("import-four-files") {
            val staff = sample("Staff.docx", docx("Heading1" to "Ravi Kumar", null to "Employee ID: EMP-00281", null to "Date of birth: 15 August 1995", null to "Annual leave: 24 days"))
            val manual = sample("Pump-Manual.txt", ("PUMP MANUAL\nOperate the pump between 5–45 °C inclusive. Do not run it dry.\n\nMAINTENANCE\nClean the inlet filter every 3 months. Replace the seal kit once a year.\n").toByteArray())
            val warranty = sample("Warranty-Card.txt", "Warranty: 36 calendar months after purchase\nPurchase date: 15 January 2024\n".toByteArray())
            val policy = sample("Leave-Policy.pdf", pdf(listOf(
                "LEAVE POLICY", "",
                "Annual leave is 24 days a year.",
                "Sick leave needs a doctor's note only when it is longer than 3 days in a row.",
                "Unused annual leave can be carried over up to 10 days.",
                "Notice period is 60 days for all staff.",
            )))
            rule.runOnUiThread { vm.import(listOf(staff, manual, warranty, policy)) }
            rule.waitUntil(30_000) { vm.documents.size == 4 }
        }

        step("ask-across-all-files") {
            ask("When does the warranty expire?", "15 January 2027")
            ask("How often should I clean the inlet filter?", "every 3 months")
            ask("When was Ravi born?", "15 August 1995")
        }

        step("slash-short-name") {
            val pump = vm.documents.first { it.name.startsWith("Pump") }
            rule.runOnUiThread { assertTrue(vm.setNickname(pump.docId, "pump") == null) }
            rule.waitForIdle()
            rule.onNode(hasSetTextAction() and hasImeAction(androidx.compose.ui.text.input.ImeAction.Send)).performTextInput("/pu")
            shot("slash-suggestions")
            // The suggestion row: "/pump" with the file's name under it.
            rule.waitUntilAtLeastOneExists(hasText("Pump Manual"), 5_000)
            rule.onAllNodesWithText("Pump Manual").onLast().performClick()
            rule.waitUntil(5_000) { rule.onAllNodesWithText("Pump Manual").fetchSemanticsNodes().isEmpty() }
            ask("Can I use it at 40 °C?", "40")
        }

        step("at-sign-no-longer-picks-files") {
            rule.onNode(hasSetTextAction() and hasImeAction(androidx.compose.ui.text.input.ImeAction.Send)).performTextReplacement("@pu")
            rule.waitForIdle(); Thread.sleep(500)
            assertTrue("@ should not suggest files", rule.onAllNodesWithText("Pump Manual").fetchSemanticsNodes().isEmpty())
            rule.onNode(hasSetTextAction() and hasImeAction(androidx.compose.ui.text.input.ImeAction.Send)).performTextReplacement("")
        }

        step("my-space") { openMySpace(); rule.waitUntilAtLeastOneExists(hasText("Timeline"), 5_000) }

        step("select-two-and-ask-together") {
            rule.onAllNodesWithText("Warranty Card", substring = true).onFirst().performTouchInput { longClick() }
            rule.waitUntilAtLeastOneExists(hasText("Select several"), 5_000)
            rule.onAllNodesWithText("Select several").onFirst().performClick()
            rule.onAllNodesWithText("/pump").onFirst().performClick()
            rule.waitUntilAtLeastOneExists(hasText("2 selected"), 5_000)
            shot("two-selected")
            rule.onAllNodesWithText("Ask together").onFirst().performClick()
            rule.waitUntilAtLeastOneExists(hasText("Tag and ask"), 5_000)
            rule.onNode(hasSetTextAction() and hasText("New tag", substring = true)).performTextReplacement("Pump papers")
            rule.onAllNodesWithText("Tag and ask").onFirst().performClick()
            rule.waitUntil(10_000) { vm.folders.any { it.name == "Pump papers" && it.docIds.size == 2 } }
            rule.waitUntil(10_000) { vm.scope is Scope.InFolder }
            ask("When does the warranty expire?", "15 January 2027")
        }

        step("tag-filters-my-space") {
            device.pressBack(); rule.waitForIdle()
            rule.waitUntilAtLeastOneExists(hasText("#Pump papers"), 5_000)
            rule.onAllNodesWithText("#Pump papers").onFirst().performClick()
            rule.waitUntilAtLeastOneExists(hasText("Ask #Pump papers"), 5_000)
            assertTrue("Staff should be hidden by the tag", rule.onAllNodesWithText("Staff", substring = true).fetchSemanticsNodes().isEmpty())
            rule.onAllNodesWithText("#Pump papers").onFirst().performClick()
            rule.waitForIdle()
        }

        step("pdf-chat-with-spotlight") {
            val pdfDoc = vm.documents.first { it.name.startsWith("Leave") }
            assertTrue("The PDF's original should be kept for Spotlight", vm.originals.has(pdfDoc.docId))
            // Tapping the file goes straight to its chat (the chevron alone opens its details).
            rule.onNode(androidx.compose.ui.test.hasTestTag("details-" + pdfDoc.docId)).performClick()
            rule.waitUntilAtLeastOneExists(hasText("View file", substring = true), 5_000)
            shot("details-from-chevron")
            rule.onNode(androidx.compose.ui.test.hasTestTag("details-" + pdfDoc.docId)).performClick()
            rule.waitUntil(5_000) { rule.onAllNodesWithText("View file", substring = true).fetchSemanticsNodes().isEmpty() }
            rule.onAllNodesWithText("Leave Policy", substring = true).onFirst().performClick()
            rule.waitUntil(10_000) { vm.scope == Scope.OneDocument(pdfDoc.docId) }
            ask("When do I need a doctor's note for sick leave?", "3 days")
            val cite = vm.chat.last().answer?.citations?.firstOrNull()
            assertTrue("The answer should cite a page of the PDF, got ${cite?.locator}", cite?.locator?.page != null)
        }

        step("spotlight-diagnosis") {
            // What the Spotlight has to draw with: the cited box, the kept original and a rendered page with ink on it.
            val pdfDoc = vm.documents.first { it.name.startsWith("Leave") }
            val a = vm.chat.last().answer!!
            val marks = app.smartconvo.ui.SourceJump.marks(vm, a, pdfDoc.docId)
            val file = vm.originals.viewCopy(pdfDoc.docId, pdfDoc.name)
            val pages = file?.let { app.smartconvo.ui.PdfPages(it) }
            val bmp = pages?.let { kotlinx.coroutines.runBlocking { it.render(0, 600) } }
            var ink = 0
            if (bmp != null) for (yy in 0 until bmp.height step 2) for (xx in 0 until bmp.width step 2) if (android.graphics.Color.red(bmp.getPixel(xx, yy)) < 128) ink++
            val info = "marks=${marks.map { "p${it.page} box=${it.box}" }} file=${file?.length()} pages=${pages?.count} size=${pages?.widths?.firstOrNull()}x${pages?.heights?.firstOrNull()} ink=$ink"
            pages?.close()
            assertTrue("Spotlight inputs: $info", marks.any { it.page != null && it.box != null } && ink > 50)
            results.append("spotlight-info\tinfo\t").append(info).append('\n')
            // The highlighter should sit on the answer's sentence, not the whole paragraph.
            val m = marks.first { it.box != null }
            val blockText = pdfDoc.blocks[m.ordinal].text
            val glyphs = vm.originals.read(pdfDoc.docId)?.let { app.smartconvo.data.PdfBoxTextSource.pageGlyphs(it, m.page ?: 1) }
            val lines = glyphs?.let { app.smartconvo.engine.layout.SpanBoxes.find(it, m.box!!, blockText.substring(m.start, m.end)) }
            results.append("spotlight-sentence\tinfo\t").append("block=${m.box} sentence=$lines").append('\n')
            assertTrue("The sentence should be found on the page and be smaller than its paragraph: $lines vs ${m.box}",
                lines != null && lines.sumOf { (it.y1 - it.y0).toDouble() } < (m.box!!.y1 - m.box!!.y0))
            // Is the page actually on screen behind the chat?
            Thread.sleep(1500)
            val stage = rule.onAllNodes(androidx.compose.ui.test.hasTestTag("spotlight-stage"), useUnmergedTree = true).fetchSemanticsNodes()
            val soft = rule.onAllNodes(androidx.compose.ui.test.hasTestTag("spotlight-soft"), useUnmergedTree = true).fetchSemanticsNodes()
            val drawn = "stage=${stage.map { it.boundsInRoot }} soft=${soft.map { it.boundsInRoot }} spotlight=${vm.spotlight}"
            results.append("spotlight-drawn\tinfo\t").append(drawn).append('\n')
            assertTrue("The page should be drawn behind the chat: $drawn", stage.isNotEmpty() && soft.isNotEmpty())
        }

        step("pdf-chat-keyboard-open") {
            rule.onNode(hasSetTextAction() and hasImeAction(androidx.compose.ui.text.input.ImeAction.Send)).performClick()
            Thread.sleep(800)
            val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            n++; bmp?.let { b -> File(dir, "%02d-keyboard-open.png".format(n)).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }

        step("chat-view-from-menu-turn-spotlight-off") {
            rule.onAllNodesWithContentDescription("File menu").onFirst().performClick()
            rule.waitUntilAtLeastOneExists(hasText("Chat view"), 5_000)
            rule.onAllNodesWithText("Chat view").onLast().performClick()
            rule.waitUntilAtLeastOneExists(hasText("Done"), 5_000)
            shot("chat-view-sheet")
            rule.onAllNodesWithText("Spotlight").onLast().performClick()
            rule.onAllNodesWithText("Done").onLast().performClick()
            rule.waitUntil(5_000) { !vm.spotlight }
            assertTrue("Where-it-came-from must be forced on with Spotlight off", vm.showWhere)
        }

        step("spotlight-off-shows-where") {
            rule.waitForIdle()
            rule.waitUntilAtLeastOneExists(hasText("Page 1", substring = true), 5_000)
        }

        step("spotlight-back-on") {
            rule.runOnUiThread { vm.updateSpotlight(true) }
            rule.waitForIdle()
            // The page must come back behind the chat, not leave a blank background.
            rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("spotlight-soft"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(600)
        }

        step("clear-chat") {
            rule.onAllNodesWithContentDescription("File menu").onFirst().performClick()
            rule.waitUntilAtLeastOneExists(hasText("Clear this chat"), 5_000)
            rule.onAllNodesWithText("Clear this chat").onLast().performClick()
            rule.waitForIdle()
            rule.onAllNodesWithText("Clear", substring = false).onLast().performClick()
            rule.waitUntil(5_000) { vm.chat.isEmpty() }
        }

        step("back-to-my-space") { device.pressBack(); rule.waitForIdle(); rule.waitUntilAtLeastOneExists(hasText("Timeline"), 5_000) }

        step("delete-one-file") {
            rule.onAllNodesWithText("Staff", substring = true).onFirst().performTouchInput { longClick() }
            rule.waitUntilAtLeastOneExists(hasText("Select several"), 5_000)
            rule.onAllNodesWithText("Select several").onFirst().performClick()
            rule.onAllNodesWithContentDescription("Delete the selected files").onFirst().performClick()
            rule.waitUntilAtLeastOneExists(hasText("Delete 1 document?", substring = true), 5_000)
            rule.onAllNodesWithText("Delete").onLast().performClick()
            rule.waitUntil(10_000) { vm.documents.size == 3 }
        }

        step("settings") {
            rule.onAllNodesWithContentDescription("Profile and settings").onFirst().performClick()
            rule.waitUntilAtLeastOneExists(hasText("Chat view"), 5_000)
        }

        step("settings-chat-view-open") {
            rule.onAllNodesWithText("Chat view").onFirst().performClick()
            rule.waitUntilAtLeastOneExists(hasText("Done"), 5_000)
        }

        step("light-look") {
            device.pressBack(); rule.waitForIdle()
            rule.runOnUiThread { vm.updateTheme("light") }
            openMySpace()
        }

        step("dark-look") { rule.runOnUiThread { vm.updateTheme("dark") }; rule.waitForIdle() }

        File(dir, "results.tsv").writeText(results.toString())
        assertTrue("$failed experiment step(s) failed; see results.tsv", failed == 0)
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
