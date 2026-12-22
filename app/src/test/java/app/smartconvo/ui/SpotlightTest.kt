package app.smartconvo.ui

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import app.smartconvo.engine.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Spotlight: every new answer is lit, only an answer with a place on the page says so, and the band lands on a quote. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class SpotlightTest {
    @get:Rule val rule = createComposeRule()

    private var why: () -> Any? = { null }

    private fun settle(done: () -> Boolean) {
        repeat(400) { if (!done()) { ShadowLooper.idleMainLooper(); Thread.sleep(30) } }
        assertTrue("timed out: ${why()}", done())
    }

    private fun vm(): AppViewModel {
        FakeAndroidKeyStore.install()
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        val lib = AppViewModel::class.java.getDeclaredField("library").apply { isAccessible = true }
        settle { lib.get(vm) != null }
        return vm
    }

    private fun leave(vm: AppViewModel): String {
        var id: String? = null
        vm.importBytes("Leave.pdf", javaClass.getResourceAsStream("/Leave.pdf")!!.readBytes()) { id = it }
        why = { vm.imports.map { it.name + " " + it.state + " " + it.detail } }
        settle { id != null && vm.document(id!!) != null }
        return id!!
    }

    private fun lit() = rule.onAllNodesWithText("Lit on the page behind", useUnmergedTree = true).fetchSemanticsNodes().size

    /** The screen first draws this answer when it is already done, as happens with a quick one; reopened, it stays unlit. */
    @Test fun aQuickAnswerIsLit() {
        val v = vm(); val id = leave(v)
        assertTrue(spotlightPossible(v, id))
        val open = androidx.compose.runtime.mutableStateOf(true)
        rule.setContent { SmartConvoTheme(false) { if (open.value) FilePlace(v, id, null, startTalk = false, onOpenSource = {}, active = true) } }
        rule.mainClock.advanceTimeBy(1500)
        settle { v.scope == Scope.OneDocument(id) }
        rule.mainClock.autoAdvance = false // no frame is drawn while the question is being answered
        v.ask("What is the notice period?")
        settle { v.chat.lastOrNull()?.state == TurnState.DONE }
        assertTrue(spotlightLit(v, id, v.chat.last().answer))
        rule.mainClock.autoAdvance = true
        rule.mainClock.advanceTimeBy(3000)
        assertEquals(1, lit())
        rule.runOnUiThread { open.value = false }; rule.waitForIdle()
        rule.runOnUiThread { open.value = true }; rule.mainClock.advanceTimeBy(3000)
        assertEquals(0, lit())
    }

    /** In a chat longer than the screen, each quick answer comes into view with its own light. */
    @Test fun everyQuickAnswerInALongChatIsShownAndLit() {
        val v = vm(); val id = leave(v)
        rule.setContent { SmartConvoTheme(false) { FilePlace(v, id, null, startTalk = false, onOpenSource = {}, active = true) } }
        rule.mainClock.advanceTimeBy(1500)
        settle { v.scope == Scope.OneDocument(id) }
        val questions = listOf("What is the notice period?", "How many days of annual leave?", "How many days can be carried over?")
        val missed = (1..12).filter { n ->
            val q = questions[n % questions.size]
            rule.mainClock.autoAdvance = false
            v.ask(q)
            settle { v.chat.size == n && v.chat.last().state == TurnState.DONE }
            rule.mainClock.autoAdvance = true
            rule.mainClock.advanceTimeBy(3000)
            fun tops(text: String) = rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot.top }
            val asked = tops(q).maxOrNull()
            asked == null || tops("Lit on the page behind").none { it > asked }
        }
        assertEquals(emptyList<Int>(), missed)
    }

    /** A page past the ones dore reads positions for has nothing to light, so the chat must not say it is lit. */
    @Test fun aPageWithoutPlacesIsNotCalledLit() {
        val v = vm(); val id = leave(v)
        v.chooseScope(Scope.OneDocument(id))
        v.ask("What is the notice period?")
        settle { v.chat.lastOrNull()?.state == TurnState.DONE }
        val a = v.chat.last().answer!!
        val marks = SourceJump.marks(v, a, id)
        assertTrue(hasPlace(marks))
        assertFalse(hasPlace(marks.map { it.copy(box = null) }))
    }

    @Test fun theBandLandsOnAQuote() {
        fun line(y: Float) = Box(50f, y, 300f, y + 12f)
        assertNull(spotCentre(emptyList(), 100f))
        assertEquals("both fit: the middle of both", 131f, spotCentre(listOf(line(100f), line(150f)), 100f)!!, 0.01f)
        assertEquals("far apart: the first quote, not the gap", 106f, spotCentre(listOf(line(100f), line(600f)), 100f)!!, 0.01f)
        assertEquals("the first quote with its near neighbour", 616f, spotCentre(listOf(line(600f), line(100f), line(620f)), 100f)!!, 0.01f)
    }
}
