package app.smartconvo

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.test.hasImeAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.smartconvo.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Walks through the app the way a user would and saves a screenshot of each screen to
 * files/shots/ (pulled by CI with run-as). Answers are asserted, so the tour is also a test.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ScreenshotTourTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var n = 0

    /** Taps My Space in the bottom bar (the last "My Space" on screen; the page title is the first). */
    private fun openMySpace() {
        rule.onAllNodesWithText("My Space").onLast().performClick()
        rule.waitForIdle()
        // My Space remembers an open stack (like any tab); the tour continues from the top level.
        rule.onAllNodesWithContentDescription("Back to all documents").fetchSemanticsNodes().takeIf { it.isNotEmpty() }?.let {
            rule.onNodeWithContentDescription("Back to all documents").performClick()
            rule.waitForIdle()
        }
    }

    private fun shot(name: String, keepKeyboard: Boolean = false) {
        if (!keepKeyboard) rule.runOnUiThread {
            // Hide the keyboard so the screenshot shows the screen, not the keys.
            val w = rule.activity.window
            androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        }
        rule.waitForIdle()
        Thread.sleep(600)
        dismissSystemDialogs()
        // The emulator sometimes returns no screenshot right after boot; try a few times before failing.
        var shotOrNull: Bitmap? = null
        repeat(5) { if (shotOrNull == null) { shotOrNull = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot(); if (shotOrNull == null) Thread.sleep(500) } }
        val bmp: Bitmap = shotOrNull ?: error("The emulator returned no screenshot for $name")
        val dir = File(ctx.filesDir, "shots").apply { mkdirs() }
        n++
        File(dir, "%02d-%s.png".format(n, name)).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val device get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    /** The slow CI emulator sometimes shows a system "isn't responding" dialog for the launcher; dismiss it. */
    private fun dismissSystemDialogs() {
        repeat(3) {
            val wait = device.findObject(By.text("Wait")) ?: return
            // The dialog can vanish between finding and clicking it; that is fine.
            runCatching { wait.click() }
            Thread.sleep(500)
        }
    }

    private fun closeEvidence() {
        // The sheet animates out; give each back press time to finish before trying again.
        // The sheet's own close button first; back and a tap outside only as fallbacks.
        runCatching { rule.onNodeWithContentDescription("Close evidence").performClick() }
        runCatching { rule.waitUntil(5_000) { rule.onAllNodesWithText("Evidence").fetchSemanticsNodes().isEmpty() } }
        repeat(4) {
            if (rule.onAllNodesWithText("Evidence").fetchSemanticsNodes().isEmpty()) return
            // Back first; if the sheet ignores it, tap the dimmed area above the sheet.
            if (it % 2 == 0) device.pressBack() else device.click(device.displayWidth / 2, device.displayHeight / 8)
            runCatching { rule.waitUntil(4_000) { rule.onAllNodesWithText("Evidence").fetchSemanticsNodes().isEmpty() } }
        }
        assertTrue("Evidence sheet did not close", rule.onAllNodesWithText("Evidence").fetchSemanticsNodes().isEmpty())
    }

    private fun ask(q: String, expect: String) {
        val vm = rule.activity.vm
        val before = vm.chat.size
        rule.onNode(hasSetTextAction() and hasImeAction(androidx.compose.ui.text.input.ImeAction.Send)).performTextInput(q)
        rule.onNodeWithContentDescription("Send question").performClick()
        // Wait on the app's own state, then check the answer text so a mismatch shows what was said.
        rule.waitUntil(15_000) { vm.chat.size > before && vm.chat.last().answer != null }
        val turn = vm.chat.last()
        assertEquals(q, turn.question)
        val shown = turn.answer!!.display
        assertTrue("Expected \"$expect\" in answer to \"$q\" but got \"$shown\"", expect in shown)
        // The slow emulator sometimes covers the app with a system "isn't responding" dialog; clear it first.
        dismissSystemDialogs()
        rule.waitUntilAtLeastOneExists(hasText(app.smartconvo.ui.keepTogether(expect), substring = true), 20_000)
    }

    @Test fun tour() {
        rule.waitForIdle()
        // The app opens straight into the Library.
        rule.waitUntil(30_000) { !rule.activity.vm.busy }
        rule.waitForIdle()
        shot("documents-empty")

        val staff = sampleFile("Staff.docx", docx(
            "Heading1" to "Ravi Kumar",
            null to "Employee ID: EMP-00281",
            null to "Date of birth: 15 August 1995",
            null to "Annual leave: 24 days",
            null to "Department: Accounts",
            "Heading1" to "Priya Sharma",
            null to "Employee ID: EMP-00305",
            null to "Date of birth: 2 March 1990",
            null to "Address: 14 Lake Road, Pune",
        ))
        val manual = sampleFile("Pump-Manual.txt", (
            "PUMP P-200 MANUAL\n\nSerial number: AB-00924\n\nOPERATING CONDITIONS\n" +
                "Operate the pump between 5–45 °C inclusive. Do not run it dry.\n\n" +
                "MAINTENANCE\nClean the inlet filter every 3 months. Replace the seal kit once a year.\n"
            ).toByteArray())
        val warranty = sampleFile("Warranty-Card.txt", "Warranty: 36 calendar months after purchase\nPurchase date: 15 January 2024\n".toByteArray())
        rule.runOnUiThread { rule.activity.vm.import(listOf(staff, manual, warranty)) }
        rule.waitUntil(15_000) { rule.activity.vm.documents.size == 3 }
        shot("chat-ready")
        // The app opens on DoRe; My Space is in the bottom bar.
        openMySpace()
        shot("documents-imported")

        // Adding documents: one slim bar, no step labels. A scanned file's pages are read afterwards in the
        // background, with a slim bar on that document's row.
        val fake = app.smartconvo.ui.ImportStatus(
            "Scanned-Receipt.pdf", "Scanning the text", null,
            stage = app.smartconvo.ui.ImportStage.SCAN, step = 0.4f, stepNote = "Page 3 of 8", scanned = true,
        )
        val manualId = rule.activity.vm.documents.first { it.name.startsWith("Pump-Manual") }.docId
        rule.runOnUiThread {
            rule.activity.vm.imports.add(fake)
            rule.activity.vm.backgroundReading[manualId] = 0.4f to "page 3 of 8"
        }
        rule.waitUntilAtLeastOneExists(hasContentDescription("Adding documents"), 5_000)
        rule.waitUntilAtLeastOneExists(hasContentDescription("Reading scanned pages"), 5_000)
        shot("progress-bar")
        rule.runOnUiThread { rule.activity.vm.imports.remove(fake); rule.activity.vm.backgroundReading.remove(manualId) }
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Reading scanned pages").fetchSemanticsNodes().isEmpty() }

        // Folders: long-press one document, tick another, Group, name it, open it, ask inside it.
        rule.onNodeWithText("Pump Manual").performTouchInput { longClick() }
        rule.onNodeWithText("Warranty Card").performClick()
        rule.waitUntilAtLeastOneExists(hasText("2 selected"), 5_000)
        shot("select-documents")
        rule.onNodeWithText("New stack").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Create stack"), 5_000)
        rule.onNode(hasSetTextAction() and hasText("New stack")).performTextReplacement("Pump papers")
        shot("name-folder")
        rule.onNodeWithText("Create stack").performClick()
        rule.waitUntil(10_000) { rule.activity.vm.folders.any { it.name == "Pump papers" && it.docIds.size == 2 } }
        rule.waitUntilAtLeastOneExists(hasText("Pump papers"), 5_000)
        shot("folders")
        rule.onNodeWithText("Pump papers").performClick()
        rule.waitUntilAtLeastOneExists(hasContentDescription("Ask in this stack"), 5_000)
        // Opening a folder points Chat at that folder; the Library itself means all documents.
        rule.waitUntil(5_000) { rule.activity.vm.scope is app.smartconvo.ui.Scope.InFolder }
        shot("folder-view")
        rule.onNodeWithContentDescription("Ask in this stack").performClick()
        rule.waitForIdle()
        ask("When does the warranty expire?", "15 January 2027")
        ask("How often should I clean the inlet filter?", "every 3 months")
        ask("When was Ravi born?", "couldn't find")
        shot("ask-in-folder")
        rule.onNodeWithContentDescription("Choose what to ask in").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Ask in"), 5_000)
        shot("scope-selector")
        rule.onNodeWithText("All documents").performClick()
        rule.waitUntil(5_000) { rule.activity.vm.scope.let { it == app.smartconvo.ui.Scope.All || it == app.smartconvo.ui.Scope.Loose } }
        rule.waitForIdle()

        ask("When was Ravi born?", "Ravi was born on 15 August 1995.")
        ask("How old is he?", "Ravi is 31")
        ask("What's his ID?", "His employee ID is EMP-00281.")
        ask("And his address?", "I couldn't find Ravi's address")
        shot("ask-ravi-follow-ups")

        ask("What about his annual leave?", "His annual leave is 24 days.")
        ask("What's that per month on average?", "That averages 2 days per month")
        shot("ask-calculation")

        ask("Can I use it at 40 °C?", "Yes, 40 °C is fine.")
        ask("When does the warranty expire?", "15 January 2027")
        shot("ask-range-and-warranty")

        rule.onAllNodesWithText("calculated", substring = true).let { it[it.fetchSemanticsNodes().size - 1] }.performClick()
        rule.waitUntilAtLeastOneExists(hasText("Calculation"), 5_000)
        shot("evidence-calculation")
        closeEvidence()
        rule.waitForIdle()

        ask("How often should I clean the inlet filter?", "every 3 months")
        ask("Forecast next month's sales", "outside this assistant's scope")
        shot("ask-prose-and-unsupported")

        // The newest answer is first (the chat is drawn from the bottom) and always fully on screen.
        rule.onAllNodesWithText("Pump Manual ·", substring = true)[0].performClick()
        rule.waitUntilAtLeastOneExists(hasText("Evidence"), 5_000)
        shot("evidence-source-passage")
        closeEvidence()

        // Paste text: saved as a TXT document and asked about like any file.
        openMySpace()
        rule.waitForIdle()
        // Back in My Space the question place stays what was last chosen ("All documents" above): every document.
        assertTrue("Library should ask in every document", rule.activity.vm.scope.let { it == app.smartconvo.ui.Scope.All || it == app.smartconvo.ui.Scope.Loose })
        shot("library-dark")
        // Settings from the header gear.
        rule.onAllNodesWithContentDescription("Settings").onFirst().performClick()
        rule.waitUntilAtLeastOneExists(hasText("Dark look"), 5_000)
        shot("settings")
        device.pressBack()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Dark look").fetchSemanticsNodes().isEmpty() }
        // The segmented filter.
        rule.onNodeWithText("Stacks").performClick()
        rule.waitForIdle()
        shot("library-folders")
        rule.onNodeWithText("Documents").performClick()
        rule.waitForIdle()
        shot("library-documents")
        // The round "+" opens the add sheet: import files or paste text.
        rule.onNodeWithContentDescription("Add documents").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Paste text"), 5_000)
        shot("add-sheet")
        rule.onNodeWithText("Paste text").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Save as document"), 5_000)
        rule.onNode(hasText("Pasted text.txt") and hasSetTextAction()).performTextReplacement("Shop-Notice.txt")
        rule.onNode(hasText("Text") and hasSetTextAction()).performTextInput(
            "SHOP NOTICE\nOpening hours: 9 AM to 8 PM\nWeekly holiday: Tuesday\nRefund window: 7 days from the bill date\n",
        )
        rule.waitForIdle()
        shot("paste-text-dialog", keepKeyboard = true)
        rule.onNodeWithText("Save as document").performClick()
        rule.waitUntil(10_000) { rule.activity.vm.documents.size == 4 }
        rule.onNodeWithText("Documents").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Shop Notice"), 5_000)
        shot("documents-with-pasted-text")
        rule.onNodeWithContentDescription("Ask").performClick()
        rule.waitForIdle()
        ask("What is the weekly holiday?", "Tuesday")
        ask("What is the refund window?", "7 days from the bill date")
        shot("ask-pasted-text")

        // An older version of the notice: the current one answers and the older value is mentioned with its source.
        rule.runOnUiThread { rule.activity.vm.importText("Old-Shop-Notice.txt", "OLD SHOP NOTICE\nRefund window: 14 days from the bill date\n") }
        rule.waitUntil(10_000) { rule.activity.vm.documents.size == 5 }
        rule.runOnUiThread { rule.activity.vm.newConversation() }
        ask("What is the refund window?", "older version")
        shot("ask-conflict")

        // Saved chats (the clock button at the top of DoRe).
        rule.onNodeWithContentDescription("Chats").performClick()
        rule.waitUntilAtLeastOneExists(hasText("New chat"), 5_000)
        shot("chats")
        device.pressBack()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("New chat").fetchSemanticsNodes().isEmpty() }

        // The reader: open a document from My Space.
        openMySpace()
        rule.onNodeWithText("Pump Manual").performClick()
        rule.waitUntilAtLeastOneExists(hasContentDescription("Close document"), 5_000)
        shot("reader")
        rule.onNodeWithContentDescription("Close document").performClick()
        rule.waitForIdle()

        // Nicknames: "@pump" on the DoRe screen calls up the Pump Manual and asks in it alone.
        val pump = rule.activity.vm.documents.first { it.name.contains("Pump", ignoreCase = true) && it.name.contains("Manual", ignoreCase = true) }
        rule.runOnUiThread { assertTrue(rule.activity.vm.setNickname(pump.docId, "pump") == null) }
        rule.waitForIdle()
        shot("nickname-in-my-space")
        rule.onNodeWithContentDescription("Ask").performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and hasImeAction(androidx.compose.ui.text.input.ImeAction.Send)).performTextInput("@pu")
        rule.waitUntilAtLeastOneExists(hasText("pump"), 5_000)
        shot("mention-suggestions", keepKeyboard = true)
        rule.onAllNodesWithText("pump").onFirst().performClick()
        rule.waitUntil(5_000) { rule.activity.vm.scope == app.smartconvo.ui.Scope.OneDocument(pump.docId) }
        ask("When does the warranty expire?", "15 January 2027")
        shot("ask-with-nickname")
        rule.onNodeWithContentDescription("Ask all documents").performClick()
        rule.waitUntil(5_000) { rule.activity.vm.scope == app.smartconvo.ui.Scope.All }

        // Light look again, for the record.
        rule.runOnUiThread { rule.activity.vm.updateTheme("light") }
        rule.waitForIdle()
        shot("library-light")
    }

    private fun sampleFile(name: String, bytes: ByteArray): Uri {
        val dir = File(ctx.cacheDir, "samples").apply { mkdirs() }
        val f = File(dir, name)
        f.writeBytes(bytes)
        return Uri.fromFile(f)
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
