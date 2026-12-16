package app.smartconvo.ui

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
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
        vm.updateDisplayName("Mrinal Mandapaka")
        // The library opens in the background; import once it's there.
        val lib = AppViewModel::class.java.getDeclaredField("library").apply { isAccessible = true }
        repeat(200) { if (lib.get(vm) == null) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
        vm.importText("Statement Nov 23", SAMPLE) {}
        vm.importText("Offer letter ScaleTech", "Offer letter. ScaleTech is pleased to offer you the role of Engineer.") {}
        repeat(200) { if (vm.documents.size < 2) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
        println("SHOTDEBUG docs=${vm.documents.size} busy=${vm.busy} imports=${vm.imports.map { it.name + ":" + it.state + ":" + it.detail }}")
        return vm
    }

    private fun shot(name: String, dark: Boolean = true, content: @Composable () -> Unit) {
        rule.setContent { SmartConvoTheme(dark) { androidx.compose.material3.Surface(color = Bg) { content() } } }
        rule.mainClock.advanceTimeBy(1500)
        rule.onRoot().captureRoboImage("build/screens/$name.png")
    }

    @Test fun home() { val v = vm(); shot("01-home") { MainScreen(v) } }
    @Test fun space() { val v = vm(); shot("03-my-space") { SpaceScreen(v) {} } }
    @Test fun talk() { val v = vm(); shot("06-talk") { TalkScreen(v, v.documents.firstOrNull()?.docId) {} } }
    @Test fun settings() { val v = vm(); shot("08-settings") { SettingsScreen(v) {} } }
    @Test fun docChat() {
        val v = vm()
        val id = v.documents.first { it.name.startsWith("Statement") }.docId
        v.chooseScope(Scope.OneDocument(id))
        repeat(20) { ShadowLooper.idleMainLooper(); Thread.sleep(50) }
        v.ask("What is the closing balance?")
        repeat(200) { if (v.chat.lastOrNull()?.state != TurnState.DONE) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
        shot("02-doc-chat") { AskScreen(v, id, {}) }
    }
    @Test fun whatDoreRead() {
        val v = vm(); val doc = v.documents.first { it.name.startsWith("Statement") }
        shot("05-what-dore-read") { ReaderScreen(doc, null, FactsHook(v.factsVersion, { v.keyFacts(doc) }, { v.factHistory(doc, it) }, { l, x -> v.correctFact(doc, l, x) }, { v.undoFact(doc, it) }), testing = true) {} }
    }
    @Test fun homeLight() { val v = vm(); shot("01-home-light", dark = false) { MainScreen(v) } }

    companion object {
        const val SAMPLE = "Payments Bank\nStatement of account\nNAME : MRINAL MANDAPAKA\nOpening balance : Rs. 12,000.00\nClosing balance : Rs. 17,488.00\n"
    }
}
