package com.folenzo.app.communities

import android.app.Application
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.FakeAndroidKeyStore
import com.folenzo.app.ui.MainScreen
import com.folenzo.app.ui.PlanGate
import com.folenzo.app.ui.FolenzoTheme
import com.folenzo.app.ui.UndoNote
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

/** Sending a post as a link, and a link that opens the app. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class SharePostTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var vm: AppViewModel
    private var gone = false

    private fun post(id: String, say: String) = JSONObject().put("id", id).put("community_id", "c$id").put("community_handle", "meera_iyer").put("personal", true).put("community_name", "Meera Iyer")
        .put("title", "Boats").put("description", say).put("kind", "file").put("mime", "image/png").put("size", 9).put("status", "ready")
        .put("published_at", java.time.Instant.now().minusSeconds(if (id.endsWith("2")) 90_000 else 9_000).toString()).put("hashtags", JSONArray().put("art"))
        .put("files", JSONArray().put(JSONObject().put("index", 0).put("name", "Boats").put("mime", "image/png").put("size", 9)))

    @Before fun setUp() {
        FakeAndroidKeyStore.install()
        Folenzo.verified.value = true
        HomeCache.clear(ApplicationProvider.getApplicationContext())
        vm = AppViewModel(ApplicationProvider.getApplicationContext())
        PlanGate.run { gate = true; details = true; previewPosts = 20 }
        Api.fake = { _, path, _ ->
            when {
                path.startsWith("/app/look") -> JSONObject().put("home", JSONObject()).put("plan", JSONObject().put("premium_gate", true).put("details", PlanGate.details).put("community", false).put("preview_posts", 20))
                path == "/publications/linkedpost01" -> if (gone) throw ApiError(404, "publication not found") else JSONObject().put("publication", post("linkedpost01", "The one from the link"))
                path.startsWith("/posts") -> JSONObject().put("items", JSONArray().put(post("feedpost0001", "Two boats at dusk")).put(post("feedpost0002", "A second one")))
                else -> JSONObject()
            }
        }
    }

    @After fun tearDown() { Arrived.post = null; Arrived.comment = null; OpenHere.post = null; OpenHere.talk = false; UndoNote.clear(); HomeCache.clear(ApplicationProvider.getApplicationContext()); Saves.use(null); Api.fake = null; PlanGate.reset() }

    private fun later(times: Int = 25) = repeat(times) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(15) }

    private fun show() {
        rule.setContent { FolenzoTheme(false) { androidx.compose.material3.Surface(color = Bg) { MainScreen(vm) } } }
        later()
    }

    @Test fun aPostIsSentAsALink() {
        show()
        rule.onAllNodes(hasContentDescription("Share", substring = true) and hasClickAction()).onFirst().performClick(); later()
        rule.onNodeWithText("Anyone can open it, even without the app.").assertExists()
        rule.onNodeWithText("/p/feedpost0001", substring = true).assertExists()
        rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/screens/share-panel.png")
        rule.onNodeWithText("Copy link").performClick()
        assertEquals("Link copied", UndoNote.now?.text)
        val clip = ApplicationProvider.getApplicationContext<Application>().getSystemService(android.content.ClipboardManager::class.java).primaryClip!!
        assertTrue(clip.getItemAt(0).text.endsWith("/p/feedpost0001"))
    }

    @Test fun aLinkShowsItsPostFirst() {
        assertTrue(Arrived.from(Uri.parse("folenzo://post/linkedpost01")))
        show()
        rule.onNodeWithText("The one from the link", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Two boats at dusk", substring = true).assertExists()
        rule.onRoot().captureRoboImage("build/screens/share-arrived.png")
        assertNull(Arrived.post)
    }

    @Test fun aLinkToAPostThatIsGoneSaysSo() {
        gone = true
        show()
        Arrived.from(Uri.parse("folenzo://post/linkedpost01")); later(5)
        assertEquals("This post isn't here any more", UndoNote.now?.text)
        rule.onNodeWithText("Two boats at dusk", substring = true).assertExists()
    }

    @Test fun beforeTheDetailsALinkAsksForThemFirst() {
        PlanGate.details = false
        Arrived.from(Uri.parse("folenzo://post/linkedpost01")); vm.pendingPlace = com.folenzo.app.ui.TAB_HOME
        show()
        rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/screens/share-details.png")
        rule.onNodeWithText("Open your feed").assertExists() // the details sheet is up
        assertEquals("linkedpost01", Arrived.post) // kept, and shown once they are given
    }

    /** The notice on the phone leads to the comment, not only to folenzo. */
    @Test fun anAlertAboutACommentOpensThePostThere() {
        assertTrue(Arrived.from(Arrived.commentLink("linkedpost01", "f1-b4", "c_linkedpost01")))
        assertEquals("linkedpost01|1|f1-b4" to "c_linkedpost01", Arrived.comment)
        Arrived.from(Arrived.commentLink("linkedpost01", null, null)); assertEquals("linkedpost01|0|b0" to null, Arrived.comment)
        Arrived.comment = null
        Arrived.from(Uri.parse("folenzo://comment/x%2F..%2Fme?at=b1")); assertNull(Arrived.comment)
        Arrived.from(Uri.parse("folenzo://comment/linkedpost01?at=../../me")); assertEquals("linkedpost01|0|b0", Arrived.comment?.first)
        vm.pendingPlace = com.folenzo.app.ui.TAB_HOME
        show(); later(20)
        assertNull(Arrived.comment)
        rule.onAllNodesWithText("Comments").onFirst().assertExists() // the post's own comments are up
        rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/screens/share-comment.png")
    }

    @Test fun onlyAnIdIsTakenFromALink() {
        assertFalse(Arrived.from(Uri.parse("https://example.com/p/linkedpost01")))
        assertFalse(Arrived.from(Uri.parse("content://files/1")))
        for (odd in listOf("folenzo://post/../../me", "folenzo://post/a?b=c", "folenzo://post/", "folenzo://post/x%2F..%2Fme%2Fdetails")) { Arrived.from(Uri.parse(odd)); assertNull(odd, Arrived.post) }
    }
}
