package app.smartconvo

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.ui.*
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Spotlight on made-up PDFs: is the page drawn, is a passage lit, and does reopening and jumping to the source work. */
@RunWith(AndroidJUnit4::class)
class SpotlightTourTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val vm get() = rule.activity.vm
    private val dir by lazy { File(inst.targetContext.filesDir, "shots").apply { deleteRecursively(); mkdirs() } }
    private val out = StringBuilder()
    private var failed = 0
    private var n = 0
    private var shown by mutableStateOf<Any?>(null) // docId (String), Dest.FileView, or null

    private fun note(s: String) { out.append(s.replace('\n', ' ')).append('\n'); File(dir, "results.tsv").writeText(out.toString()) }
    private fun step(name: String, block: () -> Unit) {
        val r = runCatching(block); if (r.isFailure) failed++
        note("$name\t${if (r.isSuccess) "ok" else "FAILED"}\t${r.exceptionOrNull()?.message.orEmpty().take(300)}")
    }
    private fun shot(name: String, waitMs: Long = 7000): Bitmap? {
        rule.waitForIdle(); Thread.sleep(waitMs); rule.waitForIdle()
        UiDevice.getInstance(inst).findObject(By.text("Wait"))?.click()
        val b = inst.uiAutomation.takeScreenshot()?.copy(Bitmap.Config.ARGB_8888, false) ?: return null
        n++; File(dir, "%02d-%s.jpg".format(n, name)).outputStream().use { Bitmap.createScaledBitmap(b, 540, 540 * b.height / b.width, true).compress(Bitmap.CompressFormat.JPEG, 80, it) }
        return b
    }
    private fun label(l: String) = SemanticsMatcher("label $l") { it.config.getOrNull(SemanticsActions.OnClick)?.label == l }
    private fun state() = "lit=${rule.onAllNodesWithText("Lit on the page behind", useUnmergedTree = true).fetchSemanticsNodes().size} page=${rule.onAllNodes(hasTestTag("spotlight-soft"), useUnmergedTree = true).fetchSemanticsNodes().size}"
    private fun ask(q: String): AnswerRecord {
        val before = vm.chat.size; rule.runOnUiThread { vm.ask(q) }
        rule.waitUntil(30_000) { vm.chat.size > before && vm.chat.last().state == TurnState.DONE }
        return vm.chat.last().answer!!
    }
    private fun add(f: String): String {
        val bytes = inst.context.assets.open(f).readBytes(); var id: String? = null; var done = false
        rule.runOnUiThread { vm.importBytes(f, bytes) { id = it; done = true } }
        rule.waitUntil(180_000) { done }
        return requireNotNull(id) { "$f not imported: ${vm.imports.lastOrNull()?.detail}" }
    }

    @Test fun spotlight() {
        rule.waitUntil(60_000) { !vm.busy }
        Thread.sleep(2000)
        rule.runOnUiThread { rule.activity.setContent { SmartConvoTheme(false) { androidx.compose.material3.Surface(color = Bg) {
            when (val s = shown) {
                is String -> FilePlace(vm, s, null, startTalk = false, onOpenSource = { a -> shown = SourceJump.dest(vm, a) }, active = true)
                is Dest.FileView -> OriginalViewer(vm.originals, vm.document(s.docId)!!, onTextView = {}, page = s.page, marks = s.marks.mapNotNull { vm.document(s.docId)!!.blocks.getOrNull(it) }, unsure = s.unsure) { shown = null }
                else -> androidx.compose.material3.Text("nothing open")
            }
        } } } }
        note("Android ${android.os.Build.VERSION.SDK_INT}")
        for ((f, qs) in listOf(
            "Leave.pdf" to listOf("What is the notice period?", "How many days of annual leave?"),
            "Lease.pdf" to listOf("what is the rent?"), "Fridge.pdf" to listOf("capacity of FL-310"), "Resume.pdf" to listOf("does he know python"),
            "Wallet.pdf" to listOf("payments to Anil Kumar"), "Long.pdf" to listOf("How long is the pump warranty?"),
            "Scan.pdf" to listOf("What is the total?"), "Tilted.pdf" to listOf("What is the total?"),
        )) step(f) {
            val id = add(f); val name = f.removeSuffix(".pdf")
            rule.waitUntil(180_000) { vm.backgroundReading.isEmpty() }
            rule.runOnUiThread { shown = id }
            rule.waitUntil(10_000) { vm.scope == Scope.OneDocument(id) }
            val g = vm.document(id)!!.let { d -> app.smartconvo.data.PdfBoxTextSource.pageGlyphs(vm.originals.read(id)!!, 1)?.size to d.blocks.count { it.box != null } }
            note("$f\tinfo\tglyphs on page 1 and blocks with a box: $g")
            for ((i, q) in qs.withIndex()) {
                val a = ask(q); val before = state(); shot("$name-${i + 1}")
                a.citations.take(3).forEach { c -> val b = vm.document(id)!!.blocks[c.blockOrdinal]; note("$f\tinfo\tspan ${c.start}-${c.end} of ${b.text.length} box ${b.box} lines ${b.box?.let { x -> app.smartconvo.data.PdfBoxTextSource.pageGlyphs(vm.originals.read(id)!!, c.locator.page ?: 1)?.let { gl -> app.smartconvo.engine.layout.SpanBoxes.find(gl, x, c.spanText) } }}") }
                note("$f\tinfo\t$q -> ${a.display.take(120)} | at once: $before | after: ${state()} | cites ${a.citations.take(3).map { "p" + it.locator.page + " " + it.spanText.take(40) }}")
            }
            if (f == "Leave.pdf") step("new-answers-lit") {
                var lit = 0; var all = 0; val misses = mutableListOf<String>()
                for (k in 1..5) for (q in listOf("What is the notice period?", "How many days of annual leave?", "When do I need a doctor's note for sick leave?", "How many days can be carried over?")) {
                    ask(q); rule.waitForIdle(); Thread.sleep(700); rule.waitForIdle(); all++
                    val newest = rule.onAllNodesWithText(q, useUnmergedTree = true).fetchSemanticsNodes().maxOf { it.boundsInRoot.top }
                    if (rule.onAllNodesWithText("Lit on the page behind", useUnmergedTree = true).fetchSemanticsNodes().any { it.boundsInRoot.top > newest }) lit++ else misses += "$all"
                }
                note("new answers lit\tinfo\t$lit of $all, missed $misses")
            }
            if (f == "Leave.pdf") {
                step("tap-first-answer") { rule.onAllNodes(label("Show its source behind the chat")).onLast().performSemanticsAction(SemanticsActions.OnClick); shot("Leave-tapped-first"); note("tapped\tinfo\t${state()}") }
                step("reopen") { rule.runOnUiThread { shown = null }; rule.waitForIdle(); rule.runOnUiThread { shown = id }; shot("Leave-reopened"); note("reopened\tinfo\t${state()}") }
                step("tap-after-reopen") { rule.onAllNodes(label("Show its source behind the chat")).onLast().performSemanticsAction(SemanticsActions.OnClick); shot("Leave-reopened-tapped"); note("reopened, tapped\tinfo\t${state()}") }
            }
            step("$name-source") { rule.onAllNodes(label("Show the source")).onFirst().performSemanticsAction(SemanticsActions.OnClick); rule.waitUntil(10_000) { shown is Dest.FileView }; shot("$name-source-1s", 1000); shot("$name-source"); note("$f source\tinfo\t$shown") }
            rule.runOnUiThread { shown = null }
        }
        assertTrue("$failed steps failed", failed == 0)
    }
}
