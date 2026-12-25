package com.folenzo.app.communities

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.MainScreen
import com.folenzo.app.ui.FolenzoTheme
import com.folenzo.app.ui.FakeAndroidKeyStore
import com.github.takahirom.roborazzi.captureRoboImage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The whole app standing on Home, dock included, with the Community lock on as it is at release. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class HomeShotTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var vm: AppViewModel

    private fun ago(hours: Long) = java.time.Instant.now().minusSeconds(hours * 3600).toString()

    private fun file(i: Int, name: String, pages: Int) = JSONObject().put("index", i).put("name", name).put("mime", "application/pdf").put("size", 400_000).put("pages", pages).put("comments", 3)

    private fun post(id: String, by: String, headline: String, hours: Long, tag: String, useful: Int, repost: Int, verified: Boolean, vararg names: String) = JSONObject()
        .put("id", id).put("community_id", id).put("community_handle", id).put("community_name", by).put("verified", verified).put("title", names[0])
        .put("description", headline).put("kind", "file").put("mime", "application/pdf").put("size", 400_000).put("pages", 6).put("status", "published")
        .put("published_at", ago(hours)).put("allow_saving", true).put("category", "notice").put("useful", useful).put("reposts", repost)
        .put("hashtags", JSONArray().put(tag)).put("matched", JSONArray().put(tag))
        .put("files", JSONArray(names.mapIndexed { i, n -> file(i, n, 6 + i) }))

    private val some = listOf(
        post("a", "Ward 12 Council", "Who can apply for the housing scheme this year, the income limits, and the form to fill in.", 2, "housing", 214, 63, true, "Housing scheme guidelines", "Application form", "Income limits", "List of papers"),
        post("b", "Science with Meera", "Photosynthesis for class 9. Read page 2 before Thursday.", 5, "photosynthesis", 41, 6, false, "Photosynthesis notes"),
        post("c", "Greenfield School", "Term 2 exams start on Tuesday 12 January.", 26, "exams", 96, 18, true, "Term 2 exam timetable"),
        post("d", "Ward 12 Council", "Water will be off on Lake Road on Thursday from 9 am to 1 pm.", 30, "water", 52, 47, true, "Water notice, Lake Road"),
    )

    private fun show(name: String, dark: Boolean, community: Boolean, posts: List<JSONObject>, tags: List<String> = listOf("housing", "photosynthesis", "exams", "water", "timetable")) {
        Api.fake = { _, path, _ ->
            when {
                path.startsWith("/app/look") -> JSONObject().put("home", JSONObject()).put("plan", JSONObject().put("premium_gate", true).put("details", true).put("community", community).put("preview_posts", 20))
                // The bell is only for people who post or have asked something.
                path.startsWith("/me/inbox") -> JSONObject().put("show", community).put("items", JSONArray().put(JSONObject().put("id", "n1").put("title", "Water notice, Lake Road").put("community_id", "d").put("kind", "publication").put("read", false)))
                path.startsWith("/posts") && "keywords=" !in path && posts.isNotEmpty() -> JSONObject().put("items", JSONArray(posts + post("e", "Mehul", "A small dice roller for board games.", 40, "board games", 12, 2, false, "Dice roller").put("personal", true)))
                path.startsWith("/posts") -> JSONObject().put("items", JSONArray(posts))
                else -> JSONObject()
            }
        }
        com.folenzo.app.ui.PlanGate.run { gate = true; details = true; previewPosts = 20 }
        vm.updateKeywords(tags)
        rule.setContent { FolenzoTheme(dark) { androidx.compose.material3.Surface(color = Bg) { MainScreen(vm) } } }
        repeat(40) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(30) }
        rule.onRoot().captureRoboImage("build/screens/$name.png")
    }

    @Before fun setUp() {
        FakeAndroidKeyStore.install()
        Folenzo.verified.value = true
        HomeCache.clear(ApplicationProvider.getApplicationContext())
        vm = AppViewModel(ApplicationProvider.getApplicationContext())
    }

    @After fun tearDown() { HomeCache.clear(ApplicationProvider.getApplicationContext()); Saves.use(null); Api.fake = null }

    @Test fun normalLight() = show("h1-home-normal-light", false, false, some)
    @Test fun normalDark() = show("h1-home-normal-dark", true, false, some)
    @Test fun communityLight() = show("h2-home-community-light", false, true, some)
    @Test fun communityDark() = show("h2-home-community-dark", true, true, some)
    @Test fun emptyLight() { show("h3-home-empty-light", false, false, emptyList()); rule.onNodeWithText("No posts yet").assertExists() }
    @Test fun emptyDark() = show("h3-home-empty-dark", true, false, emptyList())
    @Test fun noHashtagsYet() { show("h4-home-no-hashtags-light", false, false, emptyList(), emptyList()); rule.onNodeWithText("There are no posts yet", substring = true).assertExists() }

    @Test fun afterTheLastPostComeOtherHashtags() {
        show("h6-home-start", false, true, some)
        repeat(6) { rule.onRoot().performTouchInput { swipeUp(durationMillis = 150) }; repeat(8) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(20) } }
        rule.onNodeWithText("From other hashtags").assertExists()
        rule.onNodeWithText("New posts outside the 5 you follow").assertExists()
        rule.onNodeWithText("dice roller", substring = true).assertExists()
        rule.onRoot().captureRoboImage("build/screens/h6-home-other-hashtags.png")
    }

    /** The dock's drop, frame by frame: Home to Community, on to My Space, and back. Frames go to build/screens/drop. */
    private fun drop(dark: Boolean) {
        show("h5-drop-start", dark, true, some)
        rule.mainClock.autoAdvance = false
        var n = 0
        fun frames(count: Int) = repeat(count) {
            rule.mainClock.advanceTimeBy(16); ShadowLooper.idleMainLooper()
            rule.onRoot().captureRoboImage("build/screens/drop/${if (dark) "dark" else "light"}-%03d.png".format(n++))
        }
        fun tab(place: String) = rule.onNode(androidx.compose.ui.test.hasContentDescription(place) and androidx.compose.ui.test.isSelectable())
        frames(6)
        for (place in listOf("Community", "My Space", "folenzo")) { tab(place).performClick(); frames(70) }
        tab("folenzo").assertIsSelected()
    }
    @Test fun dropLight() = drop(false)
    @Test fun dropDark() = drop(true)
}
