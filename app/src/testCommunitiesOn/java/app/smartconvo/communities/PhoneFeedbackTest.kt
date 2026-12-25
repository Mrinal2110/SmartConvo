package app.smartconvo.communities

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import app.smartconvo.ui.AppViewModel
import app.smartconvo.ui.Bg
import app.smartconvo.ui.DockFilter
import app.smartconvo.ui.FakeAndroidKeyStore
import app.smartconvo.ui.MainScreen
import app.smartconvo.ui.PlanGate
import app.smartconvo.ui.SmartConvoTheme
import com.github.takahirom.roborazzi.captureScreenRoboImage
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

/** What the first try on a real phone asked for (Mrinal, 23 Dec): code pins, one +, search in place, the photo's place. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi", application = Application::class)
class PhoneFeedbackTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val vm by lazy { AppViewModel(ApplicationProvider.getApplicationContext()) }
    private var totals = 3

    private fun pin(id: String, title: String = "Water bill") = JSONObject().put("id", id).put("community_id", "pme").put("community_handle", "arvind").put("community_name", "Arvind Bhaskar").put("personal", true)
        .put("title", title).put("description", "Works out a bill.").put("kind", "file").put("mime", "text/html").put("size", 900).put("sha256", "x").put("status", "ready").put("published_at", java.time.Instant.now().toString())
        .put("hashtags", JSONArray().put("technology").put("code"))

    @Before fun setUp() {
        FakeAndroidKeyStore.install(); Dore.verified.value = true
        HomeCache.clear(ApplicationProvider.getApplicationContext())
        Api.fake = { method, path, body ->
            when {
                path.startsWith("/app/look") -> JSONObject().put("home", JSONObject()).put("plan", JSONObject().put("premium_gate", true).put("details", true).put("community", true).put("preview_posts", 20))
                path.startsWith("/hashtags?") -> JSONObject().put("groups", JSONArray().put(JSONObject().put("kind", "Code").put("tags", JSONArray().put(JSONObject().put("tag", "technology")))))
                path.startsWith("/posts") -> JSONObject().put("items", JSONArray().put(pin("h1", "Planet clock").put("matched", JSONArray())))
                path.startsWith("/publications/") -> JSONObject().put("publication", pin(path.split('/')[2]))
                path == "/me/profile" -> JSONObject().put("name", "Arvind Bhaskar").put("username", "arvind").put("people_followers", 0).put("people_following", 0)
                path == "/me/publications" -> JSONObject().put("publications", JSONArray().put(pin("p1"))).put("items", JSONArray().put(pin("p1")))
                path.startsWith("/people/arvind/publications") -> JSONObject().put("items", JSONArray().put(pin("p1")))
                path.startsWith("/people/arvind") -> JSONObject().put("name", "Arvind Bhaskar").put("username", "arvind").put("me", true).put("work", JSONObject().put("posts", 1).put("hashtags", JSONArray().put(JSONObject().put("tag", "code").put("posts", 1))))
                path.startsWith("/me/totals") -> JSONObject().put("space", JSONObject()).put("community", JSONObject().put("files", totals).put("pages", 12).put("words", 3400))
                path == "/me/details" -> JSONObject().put("city", "Hyderabad").put("country", "India").put("show_place", false)
                path == "/me/place" && method == "PUT" -> { placeSent = body?.optBoolean("show"); JSONObject().put("show_place", placeSent) }
                else -> JSONObject()
            }
        }
        PlanGate.run { gate = true; details = true; previewPosts = 20 }
        app.smartconvo.ui.Keywords.cloud = null // another test may have left its own list
    }

    @After fun tearDown() { HomeCache.clear(ApplicationProvider.getApplicationContext()); OpenHere.post = null; Api.fake = null; DockFilter.tag = null }

    private fun show() {
        rule.setContent { SmartConvoTheme(false) { androidx.compose.material3.Surface(color = Bg) { MainScreen(vm) } } }
        repeat(25) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        rule.mainClock.autoAdvance = false
    }
    private fun wait(times: Int = 10) = repeat(times) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(8) }
    private fun hasLabel(label: String) = SemanticsMatcher(label) { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }
    private fun tap(label: String) { rule.onAllNodes(hasLabel(label)).onLast().performClick(); wait(8) }
    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun shot(name: String) = captureScreenRoboImage("build/screens/feedback/$name.png")
    private fun none(text: String) = assertTrue("$text is there", rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty())

    @Test fun aCodePinRunsWhereverItIsOpened() {
        show(); rule.onNodeWithContentDescription("Community").performClick(); wait(20); rule.onNodeWithText("Public view").performClick()
        wait(15); shot("profile")
        for (gone in listOf("Write an article", "Post files", "So far", "words", "pages", "pictures")) none(gone)
        rule.onNode(hasText("Water bill", substring = true)).performScrollTo().performClick(); wait(15); shot("pin")
        rule.onNodeWithText("Code pin").assertExists(); rule.onNodeWithText("Works out a bill.").assertExists(); rule.onNodeWithText("#Technology #Code").assertExists()
        for (gone in listOf("Read", "Save", "Words", "To read", "Read as text")) none(gone)
    }

    @Test fun oneButtonAddsTheSameThreeOnHomeAndCommunity() {
        show(); tap("Add"); shot("plus-home")
        for (t in listOf("New post", "New article", "New code pin")) rule.onNodeWithText(t).assertExists()
        tap("New code pin"); wait(10); shot("new-code-pin"); rule.onNodeWithText("New code pin").assertExists(); tap("Back"); wait(10)
        rule.onNodeWithContentDescription("Community").performClick(); wait(20)
        // In Community the + stands beside the name on You and leads to the same three; a new community is "+ New" on Subs.
        assertTrue(rule.onAllNodes(hasLabel("Add")).fetchSemanticsNodes().isEmpty())
        tap("New post"); wait(10); shot("plus-community")
        for (t in listOf("Files", "Article", "Code pin")) rule.onAllNodesWithText(t).onLast().assertExists()
    }

    @Test fun communitySearchOpensInItsBarAndTechFindsTechnology() {
        show(); rule.onNodeWithContentDescription("Community").performClick(); wait(20); shot("community")
        tap("Search")
        rule.onNodeWithContentDescription("Search Community").performTextInput("tech"); wait(12); shot("search")
        rule.onNodeWithText("#Technology").performClick(); wait(20); shot("tech-on-home")
        assertEquals("technology", DockFilter.tag); rule.onAllNodesWithText("Planet clock", substring = true).onLast().assertExists()
    }

    private var placeSent: Boolean? = null

    @Test fun cityAndCountryAreAChoiceInSettings() {
        rule.setContent { SmartConvoTheme(false) { androidx.compose.material3.Surface(color = Bg) { app.smartconvo.ui.SettingsScreen(vm) {} } } }
        wait(20); rule.onNodeWithText("Show my city and country").performScrollTo(); shot("place-off")
        assertEquals("nothing is shown unasked", null, placeSent)
        rule.onNodeWithText("Show my city and country").performClick(); wait(10); shot("place-on")
        assertEquals(true, placeSent); rule.onNodeWithText("Hyderabad, India shows under your name on your posts.").assertExists()
    }

    @Test fun fileNumbersAreInSettings() {
        val host = app.smartconvo.ui.CommunitiesHost(vm, {})
        rule.setContent { SmartConvoTheme(false) { androidx.compose.material3.Surface(color = Bg) { FilesAnalyticsPage(host) } } }
        wait(20); shot("analytics"); rule.onNodeWithText("So far").assertExists(); rule.onNodeWithText("17 min").assertExists()
    }

    @Test fun beforeAnyFileTheNumbersSaySo() {
        totals = 0
        val host = app.smartconvo.ui.CommunitiesHost(vm, {})
        rule.setContent { SmartConvoTheme(false) { androidx.compose.material3.Surface(color = Bg) { FilesAnalyticsPage(host) } } }
        wait(20); shot("analytics-empty"); rule.onNode(hasText("Nothing to count yet", substring = true)).assertExists()
    }

    @Test fun thePhotoIsMovedAndSizedBeforeItIsSaved() {
        // A tall photo with the head at the very top: red hair, then the rest.
        val b = android.graphics.Bitmap.createBitmap(600, 1000, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(b).run { drawColor(android.graphics.Color.LTGRAY); drawRect(0f, 0f, 600f, 150f, android.graphics.Paint().apply { color = android.graphics.Color.RED }) }
        var saved: android.graphics.Bitmap? = null
        rule.setContent { SmartConvoTheme(false) { PhotoFrame(b, false, null, { saved = it }) {} } }
        shot("photo-first")
        rule.onNode(hasContentDescription("Your photo", substring = true)).performTouchInput { down(center); moveBy(Offset(0f, 60f)); moveBy(Offset(0f, 700f)); up() }; wait(3); shot("photo-moved")
        rule.onNodeWithText("Save").performClick(); wait(3)
        assertEquals(600, saved!!.width); assertEquals(600, saved!!.height)
        assertEquals("the hair is in it now", android.graphics.Color.RED, saved!!.getPixel(300, 60))
    }
    @Test fun theFrameNeverLeavesThePicture() {
        val c = PhotoCrop(600, 1000)
        assertEquals(0f, c.moved(Offset(0f, 9_000f), 1f, Offset(100f, 100f), 200f).top, 0.01f)
        val near = c.moved(Offset.Zero, 100f, Offset(0f, 0f), 200f)
        assertEquals(600f / PhotoCrop.CLOSEST, near.side, 0.01f); assertEquals(c.left, near.left, 0.01f); assertEquals(c.top, near.top, 0.01f)
        assertEquals(c.side, near.moved(Offset.Zero, 0.001f, Offset(0f, 0f), 200f).side, 0.01f)
    }
}
