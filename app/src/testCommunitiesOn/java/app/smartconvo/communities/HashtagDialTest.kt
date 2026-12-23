package app.smartconvo.communities

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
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
        rule.onNodeWithContentDescription("Clear the filter").performClick(); wait(15)
        assertNull(DockFilter.tag)
        rule.onNodeWithText("Post number 0", substring = true).assertExists()
    }

    @Test fun holdAndSlideOpensTheOneLetGoOn() {
        show()
        val root = rule.onRoot()
        root.performTouchInput { down(Offset(20f, height * 0.5f)) }
        rule.mainClock.advanceTimeBy(400); wait(2)
        assertTrue(DockFilter.covered); shot("held")
        rule.onNodeWithText("Slide up or down, let go to open").assertIsDisplayed()
        root.performTouchInput { repeat(10) { moveBy(Offset(0f, 54f * density / 5)) } }; wait(2); shot("slid")
        root.performTouchInput { up() }; wait(10)
        assertFalse(DockFilter.covered)
        assertTrue("one was picked", DockFilter.tag in names + more)
    }

    @Test fun farAcrossCancels() {
        show()
        val root = rule.onRoot()
        root.performTouchInput { down(Offset(width - 20f, height * 0.5f)) }
        rule.mainClock.advanceTimeBy(400); wait(2)
        root.performTouchInput { moveTo(Offset(width * 0.15f, height * 0.5f)) }; wait(2)
        rule.onNodeWithText("Let go to cancel").assertIsDisplayed(); shot("cancel")
        root.performTouchInput { up() }; wait(5)
        assertNull(DockFilter.tag); assertFalse(DockFilter.covered)
    }

    @Test fun aQuickSwipeOnASideScrolls() {
        show()
        rule.onRoot().performTouchInput { down(Offset(20f, height * 0.7f)); repeat(10) { advanceEventTime(10); moveBy(Offset(0f, -height * 0.04f)) }; up() }
        wait(8)
        assertNull(DockFilter.tag); assertFalse(DockFilter.covered)
        rule.onNodeWithText("Post number 0", substring = true).assertDoesNotExist()
    }

    @Test fun aTapBetweenOpensTheListAndATapPicks() {
        show()
        // The first post has one hashtag, so the other side beside it is free.
        rule.onRoot().performTouchInput { down(Offset(if (homeSide("short stories") == 0) width - 20f else 20f, height * 0.2f)); advanceEventTime(50); up() }; wait(3)
        rule.onNodeWithText("Tap one, or slide the list").assertIsDisplayed(); shot("list")
        val second = rule.onNode(hasContentDescription("#Budget")).fetchSemanticsNode().boundsInRoot
        rule.onRoot().performTouchInput { down(second.center); advanceEventTime(50); up() }; wait(5)
        assertEquals("budget", DockFilter.tag)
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
        rule.onNodeWithContentDescription("Clear the filter").performClick(); wait(15)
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

    @Test fun theListMovesSlowlyNearTheStart() {
        assertEquals(1f, pace(54f, 1f), 0.001f)
        assertEquals("the admin panel's fast", 1.7f, pace(54f, 1.7f), 0.001f)
        assertTrue("quicker further away", pace(200f, 1f) > 200f / 54 + 2)
        assertEquals(-pace(120f, 1f), pace(-120f, 1f), 0.001f)
    }

    @Test fun hashtagsStandInsideTheirOwnPost() {
        val tags = listOf("exams", "class 10", "school", "notes", "maths", "science", "physics", "tuition")
        val long = tags.map { it.length * 8f }
        val placed = placeTags(tags, long, 210f)
        assertTrue("several fit, not all: ${placed.size}", placed.size in 4..7)
        assertEquals("the first is always there", 0, placed.minOf { it.index }); assertEquals(homeSide("exams") == 0, placed.first { it.index == 0 }.left)
        for (left in listOf(true, false)) placed.filter { it.left == left }.sortedBy { it.top }.let { side ->
            side.forEach { assertTrue("$it", it.top >= 0 && it.top + it.high <= 210f) }
            side.zipWithNext { a, b -> assertTrue("$a over $b", a.top + a.high <= b.top + 0.01f) }
        }
        val one = placeTags(listOf("exams"), listOf(45f), 210f).single()
        assertEquals("alone it has all its clock marks", 3, one.marks); assertEquals("and stands in the middle", 105f, one.top + one.high / 2, 0.5f)
        assertEquals("a post too small for it shows none", emptyList<Placed>(), placeTags(listOf("exams"), listOf(120f), 60f))
    }

    @Test fun softStartsAndEndsStill() {
        assertEquals(0f, soft(-1f)); assertEquals(1f, soft(2f)); assertEquals(0.5f, soft(0.5f), 0.001f)
        assertEquals("in the middle of the page it is out", 1f, outAt(400f, 844f), 0.001f)
        assertEquals("under the top it is hidden", 0f, outAt(5f, 844f), 0.001f)
        assertEquals("at the bottom it is hidden", 0f, outAt(800f, 844f), 0.001f)
    }

    private fun androidx.compose.ui.test.TouchInjectionScope.swipeUpBy(dp: Float) {
        down(center); repeat(8) { advanceEventTime(16); moveBy(Offset(0f, -dp * density / 8)) }; advanceEventTime(120); up()
    }
}
