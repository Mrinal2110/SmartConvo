package com.folenzo.app.communities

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
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.DockFilter
import com.folenzo.app.ui.FakeAndroidKeyStore
import com.folenzo.app.ui.MainScreen
import com.folenzo.app.ui.FolenzoTheme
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

/** The hashtags beside Home's posts: what a tap, the card it opens and a quick swipe do, and the dock at rest. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class PostTagsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var vm: AppViewModel
    private val asked = mutableListOf<String>()
    private var filters = true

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
    private fun shot(name: String) { rule.onRoot().captureRoboImage("build/screens/tags/$name.png") }

    @Before fun setUp() {
        FakeAndroidKeyStore.install()
        Folenzo.verified.value = true
        HomeCache.clear(ApplicationProvider.getApplicationContext())
        vm = AppViewModel(ApplicationProvider.getApplicationContext())
        Api.fake = { _, path, _ ->
            asked += path
            when {
                path.startsWith("/app/look") -> JSONObject().put("home", JSONObject().put("hashtag_filter", filters)).put("plan", JSONObject().put("premium_gate", true).put("details", true).put("community", true).put("preview_posts", 20))
                path.startsWith("/posts?keywords=art&") -> JSONObject().put("items", JSONArray().put(post(1, "art")).put(post(77, "art")))
                path.startsWith("/posts") -> JSONObject().put("items", JSONArray(names.mapIndexed { i, n -> post(i, n) }))
                else -> JSONObject()
            }
        }
        com.folenzo.app.ui.PlanGate.run { gate = true; details = true; previewPosts = 20 }
        vm.updateKeywords(listOf("art", "budget"))
    }

    @After fun tearDown() { HomeCache.clear(ApplicationProvider.getApplicationContext()); Saves.use(null); Api.fake = null }

    private fun show(dark: Boolean = false) {
        rule.setContent { FolenzoTheme(dark) { androidx.compose.material3.Surface(color = Bg) { MainScreen(vm) } } }
        repeat(25) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        rule.mainClock.autoAdvance = false
    }

    @Test fun light() { show(); shot("light") }
    @Test fun dark() { show(dark = true); shot("dark") }

    @Test fun scrollingBringsThemAndTakesThem() {
        show()
        repeat(6) { rule.onRoot().performTouchInput { swipeUpBy(140f) }; wait(3); shot("scroll-$it") }
        assertTrue(rule.onAllNodesWithContentDescription("About #", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun aTapShowsOnlyItsPosts() {
        show()
        tap("Art"); wait(4); shot("card")
        assertNull("the first tap changes nothing", DockFilter.tag)
        rule.onNodeWithText("Show only these posts").performClick()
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

    private fun tap(tag: String) = rule.onNodeWithContentDescription("About #$tag").performTouchInput { down(center); advanceEventTime(50); up() }

    /** The panel's switch (Bru, 25 Dec): off, a tap on a hashtag does nothing, and a Home that shows one goes back to all. */
    @Test fun withTheFilterOffAHashtagIsOnlyAName() {
        filters = false; DockFilter.tag = "art"
        show(); shot("filter-off")
        assertNull(DockFilter.tag); rule.onNodeWithText("Post number 0", substring = true).assertExists()
        rule.onNodeWithContentDescription("About #Art").assertDoesNotExist()
        val before = asked.size
        rule.onNodeWithContentDescription("#Art").performTouchInput { down(center); advanceEventTime(50); up() }; wait(6)
        rule.onNodeWithText("Show only these posts").assertDoesNotExist(); assertNull(DockFilter.tag); assertEquals("nothing opened", before, asked.size)
    }

    @Test fun aTapElsewhereClosesTheCardAndDoesNothingMore() {
        show(dark = true)
        tap("Art"); wait(4); shot("card-dark"); rule.onNodeWithText("Show only these posts").assertIsDisplayed()
        val before = asked.size
        rule.onNodeWithText("Post number 0", substring = true).performTouchInput { down(center); advanceEventTime(50); up() }; wait(6)
        rule.onNodeWithText("Show only these posts").assertDoesNotExist()
        assertNull(DockFilter.tag); assertEquals("the post under the finger didn't open", before, asked.size)
    }

    @Test fun aScrollClosesTheCard() {
        show()
        tap("Art"); wait(4)
        rule.onRoot().performTouchInput { swipeUpBy(200f) }; wait(6)
        rule.onNodeWithText("Show only these posts").assertDoesNotExist(); assertNull(DockFilter.tag)
    }

    @Test fun theCardFollowsAHashtagAndKeepsSeven() {
        show()
        tap("Art"); wait(4)
        rule.onNodeWithText("Following").performClick(); wait(3)
        assertTrue("under seven nothing is taken off", "art" in vm.keywords)
        assertEquals("Home needs at least 7. Add another one first.", com.folenzo.app.ui.UndoNote.now?.text)
        com.folenzo.app.ui.UndoNote.clear()
        rule.runOnIdle { vm.updateKeywords(names.take(8)) }; wait(3)
        rule.onNodeWithText("Following").performClick(); wait(3)
        assertFalse("art" in vm.keywords); rule.onNodeWithText("Follow").assertExists()
    }

    @Test fun aQuickSwipeOnAHashtagScrolls() {
        show()
        val at = rule.onNodeWithContentDescription("About #Art").fetchSemanticsNode().boundsInRoot.center
        rule.onRoot().performTouchInput { down(at); repeat(10) { advanceEventTime(10); moveBy(Offset(0f, -height * 0.03f)) }; up() }
        wait(8)
        assertNull(DockFilter.tag); assertFalse(DockFilter.covered)
        rule.onNodeWithText("Post number 0", substring = true).assertDoesNotExist()
    }

    @Test fun aPostShowsTwoOfItsHashtags() {
        show()
        repeat(3) { rule.onRoot().performTouchInput { swipeUpBy(140f) }; wait(3) } // the post with eight is the third
        assertTrue(rule.onAllNodesWithContentDescription("About #MiniTools").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithContentDescription("About #SmallProjects").assertDoesNotExist()
    }

    @Test fun theDockKeepsItsSize() {
        show()
        val tab = { rule.onNode(hasLabel("Open folenzo")).fetchSemanticsNode().boundsInRoot }
        val before = tab()
        rule.mainClock.advanceTimeBy(30_000); wait(6)
        assertEquals(before, tab())
    }

    @Test fun aTappedHashtagKeepsItsPostInPlace() {
        show()
        val post = { rule.onNodeWithText("Post number 1,", substring = true).fetchSemanticsNode().boundsInRoot.top }
        val before = post()
        tap("Art"); wait(3); rule.onNodeWithText("Show only these posts").performClick()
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
        assertNull(com.folenzo.app.ui.UndoNote.now)
        wait(25); rule.onNodeWithText("Added").assertDoesNotExist()
        // My Space, a page to the left, has its own row for the same file.
        rule.onAllNodesWithContentDescription("Remove the bookmark on File 0").let { all -> all[all.fetchSemanticsNodes().indexOfFirst { it.boundsInRoot.left > 0 && it.boundsInRoot.width > 0 }] }.performClick(); wait(6); shot("removed")
        rule.onNodeWithText("Removed").assertExists()
    }

    private fun androidx.compose.ui.test.TouchInjectionScope.swipeUpBy(dp: Float) {
        down(center); repeat(8) { advanceEventTime(16); moveBy(Offset(0f, -dp * density / 8)) }; advanceEventTime(120); up()
    }
}
