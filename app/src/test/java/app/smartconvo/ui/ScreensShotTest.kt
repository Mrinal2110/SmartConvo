package app.smartconvo.ui

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * Screenshots of the main screens on the JVM (this machine has no emulator), to compare with Bru's Nocturne kit.
 * Run: ./gradlew :app:testDebugUnitTest --tests '*ScreensShotTest*' -Proborazzi.test.record=true
 * PNGs land in app/build/screens/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-night-xxhdpi", application = Application::class)
class ScreensShotTest {
    @get:Rule val rule = createComposeRule()

    private fun vm(): AppViewModel {
        FakeAndroidKeyStore.install()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app)
        vm.updateDisplayName("Arvind Bhaskar")
        // The library opens in the background; import once it's there.
        val lib = AppViewModel::class.java.getDeclaredField("library").apply { isAccessible = true }
        repeat(200) { if (lib.get(vm) == null) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
        vm.importText("Statement Nov 23", SAMPLE) {}
        vm.importText("Offer letter ScaleTech", "Offer letter. ScaleTech is pleased to offer you the role of Engineer.") {}
        repeat(200) { if (vm.documents.size < 2) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
        println("SHOTDEBUG docs=${vm.documents.size} busy=${vm.busy} imports=${vm.imports.map { it.name + ":" + it.state + ":" + it.detail }}")
        return vm
    }

    private fun shot(name: String, dark: Boolean = true, then: (() -> Unit)? = null, content: @Composable () -> Unit) {
        rule.setContent { SmartConvoTheme(dark) { androidx.compose.material3.Surface(color = Bg) { content() } } }
        rule.mainClock.advanceTimeBy(1500)
        then?.let { it(); rule.mainClock.advanceTimeBy(800) }
        rule.onRoot().captureRoboImage("build/screens/$name.png")
    }

    @Test fun home() { val v = vm(); shot("01-home") { MainScreen(v) } }
    @Test fun space() { val v = vm(); shot("03-my-space") { SpaceScreen(v) {} } }
    @Test fun talk() { val v = vm(); val id = v.documents.first { it.name.startsWith("Statement") }.docId; shot("06-talk") { FilePlace(v, id, null, startTalk = true, onOpenSource = {}, active = true) } }
    @Test fun talkLight() { val v = vm(); val id = v.documents.first { it.name.startsWith("Statement") }.docId; shot("06-talk-light", dark = false) { FilePlace(v, id, null, startTalk = true, onOpenSource = {}, active = true) } }
    @Test fun spaceLight() { val v = vm(); shot("03-my-space-light", dark = false) { SpaceScreen(v) {} } }
    @Test fun spaceExpanded() {
        val v = vm()
        shot("03-file-details-light", dark = false, then = { rule.onAllNodes(androidx.compose.ui.test.hasText("Statement Nov 23"))[0].performClick() }) { SpaceScreen(v) {} }
    }
    // 19 Dec reorganisation: My Space without its title, details without Chat/Talk, the round + menu, search.
    @Test fun r40Space() { val v = vm(); shot("r40-my-space", dark = false) { SpaceScreen(v) {} } }
    @Test fun r41Details() {
        val v = vm()
        shot("r41-file-details", dark = false, then = { rule.onAllNodesWithContentDescription("Show details")[0].performClick() }) { SpaceScreen(v) {} }
    }
    @Test fun r42AddMenu() {
        val v = vm()
        shot("r42-add-menu-my-space", dark = false) {
            androidx.compose.foundation.layout.Box {
                SpaceScreen(v) {}
                AddButton(true, {}, listOf(
                    AddAction(app.smartconvo.R.drawable.nk_file, "Add a file") {}, AddAction(app.smartconvo.R.drawable.nk_paste, "Paste text") {},
                    AddAction(app.smartconvo.R.drawable.nk_folder, "Follow a folder") {}))
            }
        }
    }
    @Test fun r43AddMenuCommunity() {
        val v = vm()
        shot("r43-add-menu-community", dark = false) {
            AddButton(true, {}, listOf(AddAction(app.smartconvo.R.drawable.nk_up, "Upload a file") {}, AddAction(app.smartconvo.R.drawable.nk_people, "Create a community") {}))
        }
    }
    /** Search opens in My Space's own bar and narrows the list under it. */
    @Test fun r44SearchSpace() {
        val v = vm()
        shot("r44-search-my-space", dark = false, then = {
            rule.onNodeWithContentDescription("Search").performClick(); rule.mainClock.advanceTimeBy(800)
            rule.onNodeWithContentDescription("Search My Space").performTextInput("state")
        }) { SpaceScreen(v) {} }
        rule.onNodeWithText("Statement Nov 23").assertExists(); rule.onNodeWithText("Offer letter ScaleTech").assertDoesNotExist()
    }
    /** A deleted file and a cleared chat both come back with Undo. */
    @Test fun undoBringsBack() {
        val v = vm()
        fun settle(done: () -> Boolean) = repeat(100) { if (!done()) { ShadowLooper.idleMainLooper(); Thread.sleep(30) } }
        val id = v.documents.first { it.name.startsWith("Statement") }.docId
        val back = v.hide(id)
        org.junit.Assert.assertEquals(1, v.documents.size)
        back(); org.junit.Assert.assertEquals(2, v.documents.size)
        v.chooseScope(Scope.OneDocument(id)); v.ask("What is the closing balance?"); settle { v.chat.isNotEmpty() && !v.busy }
        val asked = v.chat.size
        v.clearChatWithUndo(); settle { v.chat.isEmpty() }
        org.junit.Assert.assertEquals(0, v.chat.size)
        UndoNote.now!!.undo!!(); settle { v.chat.size == asked }
        org.junit.Assert.assertEquals(asked, v.chat.size)
    }
    @Test fun r45Settings() { val v = vm(); shot("r45-settings", dark = false) { SettingsScreen(v) {} } }
    @Test fun r46Welcome() { val v = vm(); shot("r46-welcome", dark = false) { WelcomeGuide(v) } }

    @Test fun stackChat() {
        val v = vm()
        v.createFolder("Money", v.documents.map { it.docId }.toSet())
        repeat(40) { if (v.folders.isEmpty()) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
        val f = v.folders.first().id
        shot("06-stack-chat-light", dark = false) { FilePlace(v, null, f, startTalk = false, onOpenSource = {}, active = true) }
    }
    @Test fun pickerLight() {
        val v = vm()
        // A still lake, so the screen settles before the tap (the live lake draws frames continuously).
        android.provider.Settings.Global.putFloat(ApplicationProvider.getApplicationContext<Application>().contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        shot("02-picker-light", dark = false, then = { rule.onNodeWithContentDescription("Choose a document").performClick() }) { MainScreen(v) }
    }
    @Test fun settings() { val v = vm(); shot("08-settings", dark = false) { SettingsScreen(v) {} } }
    @Test fun docChat() {
        val v = vm()
        val id = v.documents.first { it.name.startsWith("Statement") }.docId
        v.chooseScope(Scope.OneDocument(id))
        repeat(20) { ShadowLooper.idleMainLooper(); Thread.sleep(50) }
        v.ask("What is the closing balance?")
        repeat(200) { if (v.chat.lastOrNull()?.state != TurnState.DONE) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
        shot("02-doc-chat-light", dark = false) { FilePlace(v, id, null, startTalk = false, onOpenSource = {}, active = true) }
    }
    @Test fun whatDoreRead() {
        val v = vm(); val doc = v.documents.first { it.name.startsWith("Statement") }
        shot("05-what-dore-read") { ReaderScreen(v, doc, null, facts = FactsHook(v.factsVersion, { v.keyFacts(doc) }, { v.factHistory(doc, it) }, { l, x -> v.correctFact(doc, l, x) }, { v.undoFact(doc, it) }), testing = true) {} }
    }
    /** Spotlight: the text view opened from an answer, at the cited passage with the quoted words lit. */
    @Test fun whatDoreReadAtSource() {
        val v = vm(); val doc = v.documents.first { it.name.startsWith("Statement") }
        val b = doc.blocks.first { it.kind == app.smartconvo.engine.BlockKind.PARAGRAPH || it.kind == app.smartconvo.engine.BlockKind.LINE }
        shot("05b-what-dore-read-source") { ReaderScreen(v, doc, b.ordinal, highlight = 0 until minOf(12, b.text.length)) {} }
    }
    private fun lake(h: Hour) {
        rule.setContent { SmartConvoTheme(false) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.size(390.dp, 505.dp)) { androidx.compose.runtime.CompositionLocalProvider(LocalReduceMotion provides true) { Scene(h, androidx.compose.ui.Modifier.size(390.dp, 505.dp)) } } } }
        repeat(60) { rule.mainClock.advanceTimeBy(100); Thread.sleep(40) }
        rule.onRoot().captureRoboImage("build/screens/lake-${h.name.lowercase()}.png")
    }
    @Test fun lakeMorning() = lake(Hour.MORNING)
    @Test fun lakeAfternoon() = lake(Hour.AFTERNOON)
    @Test fun lakeEvening() = lake(Hour.EVENING)
    @Test fun lakeNight() = lake(Hour.NIGHT)
    // The experiment's screens.
    @Test fun welcome() { val v = vm(); shot("40-welcome-light", dark = false) { WelcomeGuide(v) } }
    @Test fun welcomeDark() { val v = vm(); shot("40-welcome-dark") { WelcomeGuide(v) } }
    @Test fun keywords() { val v = vm(); v.updateKeywords(listOf("water", "exams", "tax")); shot("41-keywords-light", dark = false) { KeywordPicker(v.keywords) { v.updateKeywords(it) } } }
    @Test fun chatView() { val v = vm(); shot("42-chat-view-light", dark = false) { ChatViewSetting(v, startOpen = true) } }
    @Test fun chatViewSpotOff() { val v = vm(); v.updateSpotlight(false); shot("42-chat-view-spotlight-off", dark = false) { ChatViewSetting(v, startOpen = true) } }
    @Test fun spaceTags() {
        val v = vm()
        v.createFolder("Money", v.documents.map { it.docId }.toSet())
        repeat(40) { if (v.folders.isEmpty()) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
        shot("43-my-space-tag-on-light", dark = false, then = { rule.onAllNodes(androidx.compose.ui.test.hasText("#Money"))[0].performClick() }) { SpaceScreen(v) {} }
    }
    @Test fun spaceSelect() {
        val v = vm()
        shot("44-my-space-select-light", dark = false, then = {
            rule.onAllNodes(androidx.compose.ui.test.hasText("Statement Nov 23"))[0].performTouchInput { longClick() }
            rule.mainClock.advanceTimeBy(800)
            rule.onAllNodes(androidx.compose.ui.test.hasText("Select several"))[0].performClick()
        }) { SpaceScreen(v) {} }
    }
    @Test fun homeLight() { val v = vm(); shot("01-home-light", dark = false) { MainScreen(v) } }

    companion object {
        const val SAMPLE = "Payments Bank\nStatement of account\nNAME : MEENA JOSHI\nOpening balance : Rs. 12,000.00\nClosing balance : Rs. 17,488.00\n"
    }
}
