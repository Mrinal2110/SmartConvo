package app.smartconvo.communities

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import app.smartconvo.ui.AppViewModel
import app.smartconvo.ui.Bg
import app.smartconvo.ui.DockFilter
import app.smartconvo.ui.FakeAndroidKeyStore
import app.smartconvo.ui.MainScreen
import app.smartconvo.ui.SmartConvoTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The hashtags beside Home's posts: what a tap, a hold, a slide and a quick swipe do, and the dock at rest. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class HashtagDialTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var vm: AppViewModel
    private val asked = mutableListOf<String>()

    private val names = listOf("short stories", "art", "mini tools", "budget", "python", "comics", "housing", "exams", "recipes")
    private val more = listOf("apps", "small projects", "made by me", "calculators", "interactive", "websites", "code") // the third post has eight
    private fun post(i: Int, tag: String) = JSONObject().put("id", "p$i").put("community_id", "c$i").put("community_handle", "person_$i").put("community_name", "Person $i").put("personal", true)
        .put("title", "File $i").put("description", "Post number $i, with something to read in it.").put("kind", "file").put("mime", "application/pdf").put("size", 4000).put("pages", 3)
        .put("status", "published").put("published_at", java.time.Instant.now().minusSeconds(i * 3600L).toString()).put("allow_saving", true).put("useful", 3).put("reposts", 1)
        .put("hashtags", JSONArray().put(tag).apply { if (i == 2) more.forEach(::put) }).put("matched", JSONArray())
        .put("files", JSONArray().put(JSONObject().put("index", 0).put("name", "File $i").put("mime", "application/pdf").put("size", 4000).put("pages", 3)))

    private fun hasLabel(label: String) = androidx.compose.ui.test.SemanticsMatcher(label) { n ->
        n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsActions.OnClick) { null }?.label == label }
    private fun wait(times: Int = 10) = repeat(times) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(5) }
    private fun shot(name: String) { rule.onRoot().captureRoboImage("build/screens/dial/$name.png") }

    @Before fun setUp() {
        FakeAndroidKeyStore.install()
        Dore.verified.value = true
        HomeCache.clear(ApplicationProvider.getApplicationContext())
        vm = AppViewModel(ApplicationProvider.getApplicationContext())
        Api.fake = { _, path, _ ->
            asked += path
            when {
                path.startsWith("/app/look") -> JSONObject().put("home", JSONObject()).put("plan", JSONObject().put("premium_gate", true).put("details", true).put("community", true).put("preview_posts", 20))
                path.startsWith("/posts?keywords=art&") -> JSONObject().put("items", JSONArray().put(post(1, "art")).put(post(77, "art")))
                path.startsWith("/posts") -> JSONObject().put("items", JSONArray(names.mapIndexed { i, n -> post(i, n) }))
                else -> JSONObject()
            }
        }
        app.smartconvo.ui.PlanGate.run { gate = true; details = true; community = true; previewPosts = 20 }
        vm.updateKeywords(listOf("art", "budget"))
    }

    @After fun tearDown() { HomeCache.clear(ApplicationProvider.getApplicationContext()); Saves.use(null); Api.fake = null }

    private fun show(dark: Boolean = false) {
        rule.setContent { SmartConvoTheme(dark) { androidx.compose.material3.Surface(color = Bg) { MainScreen(vm) } } }
        repeat(25) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        rule.mainClock.autoAdvance = false
    }

    @Test fun light() { show(); shot("light") }
    @Test fun dark() { show(dark = true); shot("dark") }

    @Test fun scrollingBringsThemAndTakesThem() {
        show()
        repeat(6) { rule.onRoot().performTouchInput { swipeUpBy(140f) }; wait(3); shot("scroll-$it") }
        assertTrue(rule.onAllNodesWithContentDescription("Show only", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun aTapShowsOnlyItsPosts() {
        show()
        rule.onNodeWithContentDescription("Show only #Art").performTouchInput { down(center); advanceEventTime(50); up() }
        repeat(6) { rule.mainClock.advanceTimeBy(60); ShadowLooper.idleMainLooper(); shot("open-$it") }
        wait(20)
        assertEquals("art", DockFilter.tag)
        rule.onNodeWithText("Post number 77", substring = true).assertExists() // one only the cloud knew
        rule.onNodeWithText("Post number 0", substring = true).assertDoesNotExist()
        shot("only-art")
        rule.onNode(hasLabel("Clear the filter")).performClick(); wait(15)
        assertNull(DockFilter.tag)
        rule.onNodeWithText("Post number 0", substring = true).assertExists()
    }

    private fun hold(tag: String, by: Offset) {
        val at = rule.onNodeWithContentDescription("Show only #$tag").fetchSemanticsNode().boundsInRoot.center
        rule.onRoot().performTouchInput { down(at) }
        rule.mainClock.advanceTimeBy(400); wait(2); shot("held")
        rule.onRoot().performTouchInput { repeat(10) { moveBy(by * density / 10f) } }; wait(4); shot("turned")
    }

    @Test fun holdAndSlideTurnsTheNamesInTheirPlace() {
        show()
        hold("Art", Offset(0f, -26f)) // up: the next one
        assertTrue(DockFilter.covered)
        rule.onRoot().performTouchInput { up() }; wait(10)
        assertFalse(DockFilter.covered)
        assertEquals("the reader's second hashtag comes after the first", "budget", DockFilter.tag)
    }

    @Test fun holdingWithoutMovingOpensNothing() {
        show()
        hold("Art", Offset.Zero)
        rule.onRoot().performTouchInput { up() }; wait(5)
        assertNull(DockFilter.tag); assertFalse(DockFilter.covered)
    }

    @Test fun farAcrossCancels() {
        show()
        hold("Art", Offset(-200f, -60f)); shot("cancel")
        rule.onRoot().performTouchInput { up() }; wait(5)
        assertNull(DockFilter.tag); assertFalse(DockFilter.covered)
    }

    @Test fun aQuickSwipeOnAHashtagScrolls() {
        show()
        val at = rule.onNodeWithContentDescription("Show only #Art").fetchSemanticsNode().boundsInRoot.center
        rule.onRoot().performTouchInput { down(at); repeat(10) { advanceEventTime(10); moveBy(Offset(0f, -height * 0.03f)) }; up() }
        wait(8)
        assertNull(DockFilter.tag); assertFalse(DockFilter.covered)
        rule.onNodeWithText("Post number 0", substring = true).assertDoesNotExist()
    }

    @Test fun aPostShowsTwoOfItsHashtags() {
        show()
        repeat(3) { rule.onRoot().performTouchInput { swipeUpBy(140f) }; wait(3) } // the post with eight is the third
        assertTrue(rule.onAllNodesWithContentDescription("Show only #MiniTools").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithContentDescription("Show only #SmallProjects").assertDoesNotExist()
    }

    @Test fun theDockKeepsItsSize() {
        show()
        val tab = { rule.onNode(hasLabel("Open dore")).fetchSemanticsNode().boundsInRoot }
        val before = tab()
        rule.mainClock.advanceTimeBy(30_000); wait(6)
        assertEquals(before, tab())
    }

    @Test fun aTappedHashtagKeepsItsPostInPlace() {
        show()
        val post = { rule.onNodeWithText("Post number 1,", substring = true).fetchSemanticsNode().boundsInRoot.top }
        val before = post()
        rule.onNodeWithContentDescription("Show only #Art").performTouchInput { down(center); advanceEventTime(50); up() }
        wait(12)
        // Only one other post comes before or after it, so it can't stay lower than the page allows.
        assertTrue("$before to ${post()}", post() <= before + 1)
        rule.onNode(hasLabel("Clear the filter")).performClick(); wait(15)
        assertTrue(rule.onNodeWithText("Post number 1,", substring = true).fetchSemanticsNode().boundsInRoot.top >= 0)
        rule.onNodeWithText("Post number 1,", substring = true).assertIsDisplayed()
    }

    @Test fun aBookmarkSaysItsWordInTheBar() {
        Saves.use("a")
        show()
        rule.onAllNodesWithContentDescription("Bookmark File 0")[0].performClick(); wait(6); shot("added")
        rule.onNodeWithText("Added").assertExists()
        assertNull(app.smartconvo.ui.UndoNote.now)
        wait(25); rule.onNodeWithText("Added").assertDoesNotExist()
        // My Space, a page to the left, has its own row for the same file.
        rule.onAllNodesWithContentDescription("Remove the bookmark on File 0").let { all -> all[all.fetchSemanticsNodes().indexOfFirst { it.boundsInRoot.left > 0 && it.boundsInRoot.width > 0 }] }.performClick(); wait(6); shot("removed")
        rule.onNodeWithText("Removed").assertExists()
    }

    @Test fun theNamesFollowTheFinger() {
        val d = DialState(); val spot = TagMotion.Spot()
        d.open(listOf("art", "budget", "exams"), "budget", spot)
        assertEquals("budget", d.current)
        d.move(26f); assertEquals("down brings the one before", "art", d.current)
        d.move(-26f); assertEquals("exams", d.current)
        d.move(-500f); assertEquals("it stops at the last", "exams", d.current)
        d.speed = 0.5f; d.move(26f); assertEquals("the admin panel's slow", 0.5f, d.to, 0.001f)
        d.open(listOf("art"), "rare", spot); assertEquals("the held one is always there", "rare", d.current)
        d.close(); assertNull(d.current); assertEquals(0f, d.gone, 0f)
    }

    @Test fun theLinesKeepOneEvenStep() {
        assertEquals(1f, lineLift(0f, 1f), 0.001f)
        assertTrue("only the lines beside the hashtags grow", lineLift(40f, 1f) < 0.01f)
        assertEquals(0f, lineLift(0f, 0f), 0f)
        assertEquals(3f, turned(1f, 15f, 13f), 0.001f); assertEquals(12f, turned(1f, -2f, 13f), 0.001f)
    }

    private fun androidx.compose.ui.test.TouchInjectionScope.swipeUpBy(dp: Float) {
        down(center); repeat(8) { advanceEventTime(16); moveBy(Offset(0f, -dp * density / 8)) }; advanceEventTime(120); up()
    }
}
