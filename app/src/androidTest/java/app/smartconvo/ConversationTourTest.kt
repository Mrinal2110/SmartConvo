package app.smartconvo

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.smartconvo.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Imports the four sample documents from testdata/ (a résumé PDF, a pitch-deck PDF, a leave policy TXT
 * and an invoice DOCX), asks every question in testdata/questions.tsv by typing it into the app, and
 * saves a screenshot of each answer plus a results.tsv table to files/shots/ (pulled by CI).
 */
@RunWith(AndroidJUnit4::class)
class ConversationTourTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val testAssets get() = InstrumentationRegistry.getInstrumentation().context.assets
    private val shots by lazy { File(ctx.filesDir, "shots").apply { deleteRecursively(); mkdirs() } }
    private val documents = listOf("Mrinal-Resume.pdf", "Forest-Cafe-Pitch-Deck.pdf", "Leave-Policy.txt", "Invoice-INV-2026-0417.docx")

    private data class Q(val conversation: String, val category: String, val question: String, val expect: String) {
        fun accepts(a: String) = expect.split("||").any { alt -> alt.split("&&").all { a.contains(it.trim(), ignoreCase = true) } }
    }

    private fun questions(): List<Q> {
        var conversation = ""
        return testAssets.open("questions.tsv").bufferedReader().readLines().mapNotNull { line ->
            when {
                line.isBlank() || line.startsWith("#") -> null
                line.startsWith("== ") -> { conversation = line.removePrefix("== ").trim(); null }
                else -> line.split('\t').let { Q(conversation, it[0], it[1], it[2]) }
            }
        }
    }

    private fun dismissSystemDialogs() {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        repeat(3) { device.findObject(By.text("Wait"))?.click() ?: return; Thread.sleep(500) }
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(500)
        dismissSystemDialogs()
        val full = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        // Two-thirds size keeps the text readable and the CI log small.
        val bmp = Bitmap.createScaledBitmap(full, full.width * 2 / 3, full.height * 2 / 3, true)
        File(shots, "$name.jpg").outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
    }

    private fun sample(name: String): Uri {
        val f = File(File(ctx.cacheDir, "samples").apply { mkdirs() }, name)
        testAssets.open(name).use { input -> f.outputStream().use { input.copyTo(it) } }
        return Uri.fromFile(f)
    }

    @Test fun conversations() {
        rule.onNodeWithText("Use for Personal documents").performClick()
        rule.waitForIdle()
        val vm = rule.activity.vm
        rule.waitUntil(30_000) { !vm.busy } // the library opens in the background
        rule.runOnUiThread { vm.import(documents.map(::sample)) }
        rule.waitUntil(60_000) { vm.imports.size == documents.size && vm.imports.all { it.ok != null } }
        assertEquals("Imports: ${vm.imports.toList()}", documents.size, vm.documents.size)
        Thread.sleep(2_000)
        // Ask only once MiniLM has embedded every passage and MobileBERT is loaded: the full on-device stack.
        rule.waitUntil(180_000) { vm.searchStatus?.contains("MobileBERT") == true }
        assertTrue("Status: ${vm.searchStatus}", vm.searchStatus!!.startsWith("Keyword + meaning"))
        shot("00-documents")

        rule.onNodeWithText("Ask").performClick()
        rule.waitForIdle()
        val rows = mutableListOf("n\tconversation\tcategory\tquestion\tresult\tms\tanswer")
        var conversation: String? = null
        var failed = 0
        for ((i, q) in questions().withIndex()) {
            if (q.conversation != conversation) { rule.runOnUiThread { vm.newConversation() }; conversation = q.conversation }
            val before = vm.chat.size
            val started = System.nanoTime()
            rule.onNode(hasSetTextAction()).performTextInput(q.question)
            rule.onNodeWithContentDescription("Send question").performClick()
            rule.waitUntil(30_000) { vm.chat.size > before && vm.chat.last().answer != null }
            val ms = (System.nanoTime() - started) / 1_000_000
            // Hide the keyboard so the screenshot shows the conversation. This works without window focus,
            // which the slow CI emulator can lose to a system "isn't responding" dialog (dismissed first).
            dismissSystemDialogs()
            rule.runOnUiThread {
                val w = rule.activity.window
                WindowCompat.getInsetsController(w, w.decorView).hide(WindowInsetsCompat.Type.ime())
            }
            val turn = vm.chat.last()
            assertEquals(q.question, turn.question)
            val answer = turn.answer!!.display.replace('\n', ' ')
            val pass = q.accepts(answer)
            if (!pass) failed++
            rows += "${i + 1}\t${q.conversation}\t${q.category}\t${q.question}\t${if (pass) "PASS" else "FAIL"}\t$ms\t$answer"
            Log.i("ConversationTour", "${if (pass) "PASS" else "FAIL"} [$ms ms] ${q.question} -> $answer")
            shot("%02d-%s".format(i + 1, if (pass) "pass" else "FAIL"))
        }
        File(shots, "results.tsv").writeText(rows.joinToString("\n"))
        assertEquals("questions failing on the device (see results.tsv)", 0, failed)
    }
}
