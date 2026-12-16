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
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi-night", application = Application::class)
class ScreensShotTest {
    @get:Rule val rule = createComposeRule()

    private fun vm(): AppViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app)
        vm.updateDisplayName("Mrinal Mandapaka")
        vm.importText("Statement Nov 23", SAMPLE) {}
        vm.importText("Offer letter ScaleTech", "Offer letter. ScaleTech is pleased to offer you the role of Engineer.") {}
        repeat(40) { ShadowLooper.idleMainLooper(); Thread.sleep(50) }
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
    @Test fun homeLight() { val v = vm(); shot("01-home-light", dark = false) { MainScreen(v) } }

    companion object {
        const val SAMPLE = "Payments Bank\nStatement of account\nNAME : MRINAL MANDAPAKA\nOpening balance : Rs. 12,000.00\nClosing balance : Rs. 17,488.00\n"
    }
}
