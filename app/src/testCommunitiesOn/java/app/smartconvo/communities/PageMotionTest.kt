package app.smartconvo.communities

import android.app.Application
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.smartconvo.ui.AppViewModel
import app.smartconvo.ui.Bg
import app.smartconvo.ui.FakeAndroidKeyStore
import app.smartconvo.ui.MainScreen
import app.smartconvo.ui.PlanGate
import app.smartconvo.ui.SmartConvoTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Going forward, back, and back by swipe: one page moves out as the other moves in, and each is whole all the way. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi", application = Application::class)
class PageMotionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val words = "## The first morning\n\nThe stall opened before the sun did, and the kettle was already singing."

    private val sha = java.security.MessageDigest.getInstance("SHA-256").digest(words.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun post(i: Int, kind: String = "text") = JSONObject().put("id", "m$i").put("community_id", "c1").put("community_handle", "ananya").put("community_name", "Ananya Rao").put("personal", true)
        .put("title", "Story number $i").put("description", "About story $i.").put("kind", kind).put("mime", "text/plain").put("size", 900).put("sha256", sha).put("status", "ready").put("published_at", java.time.Instant.now().minusSeconds(60L * i).toString())
        .put("hashtags", JSONArray().put("short stories")).put("matched", JSONArray())

    @Before fun setUp() {
        FakeAndroidKeyStore.install(); Dore.verified.value = true
        val app = ApplicationProvider.getApplicationContext<Application>()
        HomeCache.clear(app)
        Api.fake = { _, path, _ ->
            when {
                path.startsWith("/app/look") -> JSONObject().put("home", JSONObject()).put("plan", JSONObject().put("premium_gate", true).put("details", true).put("community", true).put("preview_posts", 20))
                path.startsWith("/posts") -> JSONObject().put("items", JSONArray((0..5).map { post(it, if (it == 1) "file" else "text") }))
                path.endsWith("/download") -> JSONObject().put("kind", "text").put("text", words).put("sha256", sha)
                path.startsWith("/publications/") -> JSONObject().put("publication", post(path.split('/')[2].drop(1).toInt()))
                path.startsWith("/people/") -> JSONObject().put("username", "ananya").put("name", "Ananya Rao").put("bio", "Stories.")
                else -> JSONObject()
            }
        }
        PlanGate.run { gate = true; details = true; community = true; previewPosts = 20 }
        val vm = AppViewModel(app)
        rule.setContent { SmartConvoTheme(false) { androidx.compose.material3.Surface(color = Bg) { MainScreen(vm) } } }
        repeat(25) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        rule.mainClock.autoAdvance = false
    }

    @After fun tearDown() { HomeCache.clear(ApplicationProvider.getApplicationContext()); Api.fake = null }

    private fun wait(times: Int = 10) = repeat(times) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(8) }
    private fun frames(name: String, n: Int = 4, step: Long = 80) = repeat(n) { rule.mainClock.advanceTimeBy(step); ShadowLooper.idleMainLooper(); shot("$name-$it") }
    private fun shot(name: String) { rule.onRoot().captureRoboImage("build/screens/motion/$name.png") }
    private fun hasLabel(label: String) = SemanticsMatcher(label) { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }
    private fun back(run: androidx.activity.OnBackPressedDispatcher.() -> Unit) { rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.run() }; ShadowLooper.idleMainLooper() }
    private fun finger(at: Float) = BackEventCompat(10f + 300 * at, 900f, at, BackEventCompat.EDGE_LEFT)
    private fun left(text: String) = rule.onAllNodesWithText(text).onLast().fetchSemanticsNode().boundsInRoot.left

    @Test fun anArticleComesAndGoesAsAPage() {
        rule.onNode(hasLabel("Read Story number 0")).performClick(); frames("forward"); wait(8); shot("article")
        rule.onNodeWithText("The first morning").assertExists()
        val rest = left("The first morning")
        // The page follows the finger, and comes to rest again when the finger returns.
        back { dispatchOnBackStarted(finger(0f)) }; back { dispatchOnBackProgressed(finger(0.5f)) }; wait(2); shot("swipe-half")
        assertTrue(left("The first morning") > rest)
        back { dispatchOnBackCancelled() }; wait(8); assertEquals(rest, left("The first morning"), 1f)
        // Let go: it leaves, and Home is as it was.
        back { dispatchOnBackStarted(finger(0f)) }; back { dispatchOnBackProgressed(finger(0.6f)) }; wait(1); back { onBackPressed() }; frames("swipe-back"); wait(8); shot("home-again")
        assertTrue(rule.onAllNodesWithText("The first morning").fetchSemanticsNodes().isEmpty())
        rule.onNode(hasLabel("Read Story number 0")).assertExists()
    }

    @Test fun anOpenedFileFollowsTheFingerDown() {
        rule.onNode(hasLabel("Details of Story number 1")).performClick(); wait(12); shot("file")
        back { dispatchOnBackStarted(finger(0f)) }; back { dispatchOnBackProgressed(finger(0.7f)) }; wait(1); shot("file-swipe")
        back { onBackPressed() }; frames("file-back", 3); wait(6)
        assertTrue(rule.onAllNodes(hasLabel("Close")).fetchSemanticsNodes().isEmpty())
    }

    @Test fun previewIsAStepOfTheSamePage() {
        rule.onNode(hasLabel("Add")).performClick(); wait(4); rule.onNode(hasLabel("New article")).performClick(); wait(8)
        NewArticle.clear(); NewArticle.paste("# My story\n\n$words"); wait(2)
        rule.onNodeWithText("Preview").performClick(); frames("preview"); wait(8)
        rule.onNodeWithText("By posting you say this is yours to share.").assertExists()
        back { onBackPressed() }; frames("preview-back"); wait(8)
        rule.onNodeWithContentDescription("Your text").assertExists(); NewArticle.clear()
    }

    @Test fun quickTapsLeaveOnePage() {
        rule.onNode(hasLabel("Read Story number 0")).performClick(); rule.mainClock.advanceTimeBy(90); ShadowLooper.idleMainLooper()
        back { onBackPressed() }; rule.mainClock.advanceTimeBy(60); ShadowLooper.idleMainLooper(); wait(10); shot("quick")
        rule.onNode(hasLabel("Read Story number 0")).assertExists(); assertTrue(rule.onAllNodesWithText("The first morning").fetchSemanticsNodes().isEmpty())
    }
}
