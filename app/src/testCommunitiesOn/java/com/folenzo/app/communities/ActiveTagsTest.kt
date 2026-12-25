package com.folenzo.app.communities

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.FakeAndroidKeyStore
import com.folenzo.app.ui.FirstHashtags
import com.folenzo.app.ui.Keywords
import com.folenzo.app.ui.FolenzoTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** People choose only from hashtags somebody posted with (23 Dec): none of them opens an empty Home. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class ActiveTagsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var vm: AppViewModel
    private val asked = mutableListOf<String>()
    private var live = JSONArray()

    private fun group(kind: String, vararg tags: String) = JSONObject().put("kind", kind).put("tags", JSONArray(tags.map { JSONObject().put("tag", it).put("uses", 1) }))
    private fun post(id: String, tag: String) = JSONObject().put("id", id).put("community_id", id).put("community_handle", id).put("community_name", "Lake Road Library").put("title", "Water notice")
        .put("description", "Water will be off on Thursday.").put("kind", "file").put("mime", "application/pdf").put("size", 4000).put("pages", 2).put("status", "published")
        .put("published_at", java.time.Instant.now().toString()).put("allow_saving", true).put("hashtags", JSONArray().put(tag)).put("matched", JSONArray())

    @Before fun setUp() {
        FakeAndroidKeyStore.install(); Folenzo.verified.value = true
        val context = ApplicationProvider.getApplicationContext<Application>()
        HomeCache.clear(context); forget(); vm = AppViewModel(context)
        Api.fake = { _, path, _ ->
            asked += path
            when {
                path.startsWith("/app/look") -> JSONObject().put("home", JSONObject()).put("plan", JSONObject().put("premium_gate", true).put("details", true).put("community", true).put("preview_posts", 20))
                path == "/hashtags?active=true" -> JSONObject().put("groups", live).put("hidden", JSONArray().put("gossip")).put("added", JSONArray().put(JSONObject().put("tag", "kite making").put("group", "Life").put("parent", "crafts")))
                path == "/hashtags/numbers" -> JSONObject()
                path.startsWith("/posts?") && "keywords=" in path && "keywords=&" !in path -> JSONObject().put("items", JSONArray())
                path.startsWith("/posts") -> JSONObject().put("items", JSONArray().put(post("a", "water")))
                else -> JSONObject()
            }
        }
        com.folenzo.app.ui.PlanGate.run { gate = true; details = true; previewPosts = 20 }
    }
    @After fun tearDown() { forget(); Api.fake = null; HomeCache.clear(ApplicationProvider.getApplicationContext()) }
    private fun forget() { Keywords.cloud = null; Keywords.hidden = emptySet(); Keywords.added = emptyMap(); Keywords.posts = emptyMap(); Keywords.load = null }

    private fun wait(n: Int = 25) = repeat(n) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(15) }
    private fun shot(name: String) { rule.onRoot().captureRoboImage("build/screens/active/$name.png") }
    private fun show(page: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent { FolenzoTheme(false) { androidx.compose.material3.Surface(color = Bg) { page() } } }; wait()
    }

    @Test fun onlyHashtagsWithPostsAreOffered() {
        live = JSONArray().put(group("School", "exams", "gossip")).put(group("Code", "code", "own word"))
        kotlinx.coroutines.runBlocking { Api.hashtags() }
        val shown = Keywords.groups.flatMap { it.second }
        assertEquals(setOf("exams", "code", "own word"), shown.toSet()); assertEquals("each once", shown.size, shown.toSet().size)
        assertTrue(Keywords.groups.none { it.second.isEmpty() })
        // Someone posting still finds the whole list, with what an admin added and without what was hidden.
        assertTrue("cricket" in Keywords.listed("crick")); assertEquals("kite making", Keywords.listed("#KiteMaking").first()); assertFalse("gossip" in Keywords.listed("gossip"))
    }

    /** Fewer than seven have posts: folenzo's own list fills the page, told apart, and Home opens at seven (Bru, 25 Dec). */
    @Test fun sevenOpenHome() {
        Keywords.cloud = listOf("School" to listOf("exams"), "Code" to listOf("code"), "Life" to listOf("water"))
        Keywords.posts = mapOf("code" to 3, "exams" to 9, "water" to 1)
        var picked by mutableStateOf(emptyList<String>()); var done = false
        show { FirstHashtags(picked, { picked = it }) { done = true } }; shot("first-few")
        rule.onNodeWithText("Pick at least 7").assertIsNotEnabled(); rule.onNodeWithText("0 of 7").assertExists()
        for (t in listOf("#Exams", "#Code", "#Water")) { rule.onNodeWithText(t).performClick(); wait(2) }
        rule.onNodeWithText("Pick 4 more").assertIsNotEnabled(); rule.onNodeWithText("No posts yet").assertExists()
        for (t in listOf("#Stories", "#Poems", "#Books")) { rule.onNodeWithText(t).performClick(); wait(2) }
        rule.onNodeWithText("Pick 1 more").performClick(); wait(2); assertFalse(done)
        rule.onNodeWithText("#Comics").performClick(); wait(2); shot("first-seven")
        rule.onNodeWithText("7 picked").assertExists()
        rule.onNodeWithText("Open Home").assertIsEnabled().performClick(); wait(3); assertTrue(done)
    }

    @Test fun withNoPostsNobodyIsStuck() {
        Keywords.cloud = emptyList(); var done = false
        show { FirstHashtags(emptyList(), {}) { done = true } }; shot("first-none")
        rule.onNodeWithText("There are no posts yet", substring = true).assertExists()
        rule.onNodeWithText("Open Home").performClick(); wait(3); assertTrue(done)
    }

    /** The first pick opens before Home has asked for anything, so it asks itself, and waits for the answer. */
    @Test fun theFirstPickAsksForTheHashtags() {
        live = JSONArray().put(group("School", "exams")); val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        Keywords.load = { gate.await(); loadHashtags() }
        show { FirstHashtags(emptyList(), {}) {} }
        rule.onNodeWithText("Open Home").assertIsNotEnabled(); gate.complete(Unit); wait()
        rule.onNodeWithText("#Exams").assertExists(); rule.onNodeWithText("Pick at least 7").assertIsNotEnabled()
    }

    @Test fun homeIsNeverBlankWhileOthersPost() {
        vm.updateKeywords(listOf("tax")); show { HomeFeed(CommunitiesHost(vm, {})) }; shot("home-every")
        rule.onNodeWithText("No posts for your hashtags yet").assertExists(); rule.onNodeWithText("Water will be off", substring = true).assertExists()
    }

    @Test fun aPostShowsItsCountAndFindsTheWholeList() {
        NewPost.clear(); var tags by mutableStateOf(listOf("exams"))
        show { androidx.compose.foundation.layout.Column { TagsSection(tags, true, "text", listOf("article"), { tags = tags - it }, { tags = tags + it.trim().lowercase(); true }) } }
        rule.onNodeWithText("1/${com.folenzo.app.engine.library.Hashtags.MAX_ON_POST}").assertExists()
        rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText)).performTextInput("crick"); wait(8); shot("post-typing")
        rule.onNode(SemanticsMatcher("Add #Cricket") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Add #Cricket" }).performClick(); wait(3)
        assertEquals(listOf("exams", "cricket"), tags)
    }
}
