package com.folenzo.app.communities

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.FakeAndroidKeyStore
import com.folenzo.app.ui.MainScreen
import com.folenzo.app.ui.PlanGate
import com.folenzo.app.ui.FolenzoTheme
import com.folenzo.app.ui.SpaceEdit
import com.folenzo.app.ui.TAB_SPACE
import com.folenzo.app.ui.UndoNote
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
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

/** My Space: the person's own files of any kind, their bookmarks, the menu behind the three dots, pasting and editing. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class SpaceTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var vm: AppViewModel
    private lateinit var phone: Application

    private val picture = ByteArrayOutputStream().also { o ->
        Bitmap.createBitmap(300, 420, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2E6F8E.toInt()); compress(Bitmap.CompressFormat.PNG, 100, o) }
    }.toByteArray()
    private val post = JSONObject().put("id", "t1").put("community_id", "pdev").put("community_handle", "dev.menon").put("community_name", "Dev Menon").put("personal", true)
        .put("title", "Split the bill").put("kind", "file").put("mime", "text/html").put("size", 5000).put("sha256", "x").put("status", "ready").put("allow_saving", true)
        .put("published_at", java.time.Instant.now().toString())

    private fun hasLabel(label: String) = SemanticsMatcher(label) { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }
    private fun wait(times: Int = 10) = repeat(times) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(8) }
    private fun shot(name: String) { rule.onAllNodes(isRoot()).let { all -> val n = all.fetchSemanticsNodes().size; (0 until n).forEach { i -> all[i].captureRoboImage("build/screens/space/$name${if (i == 0) "" else "-$i"}.png") } } }
    private fun tap(label: String) { rule.onAllNodes(hasLabel(label)).onLast().performClick(); wait() }
    private fun word(text: String) { rule.onNodeWithText(text).performClick(); wait() }
    private fun options(name: String) { rule.onNodeWithContentDescription("Options for $name").performClick(); wait() }

    @Before fun setUp() {
        FakeAndroidKeyStore.install()
        phone = ApplicationProvider.getApplicationContext()
        HomeCache.clear(phone); SpaceFiles.init(phone); SpaceFiles.use("me"); Posted.init(phone); Posted.use("me"); Saves.init(phone)
        CommunitiesEntry.init(phone)
        Api.fake = { _, path, _ ->
            when {
                path.startsWith("/app/look") -> JSONObject().put("home", JSONObject()).put("plan", JSONObject().put("premium_gate", true).put("details", true).put("community", true).put("preview_posts", 20))
                path == "/me/saves" -> JSONObject().put("items", JSONArray().put(JSONObject(post.toString()).put("saved_at", java.time.Instant.now().toString())))
                    .put("leaving", JSONArray().put(JSONObject().put("id", "gone1").put("file", 0).put("name", "Hostel packing list").put("kind", "file")
                        .put("mime", "text/plain").put("community_name", "Dev Menon").put("community_handle", "dev.menon").put("personal", true).put("until", java.time.Instant.now().plusSeconds(5 * 3600 - 60).toString())))
                else -> JSONObject().put("items", JSONArray())
            }
        }
        PlanGate.run { gate = true; details = true; previewPosts = 20 }
        vm = AppViewModel(phone)
        runBlocking { SpaceFiles.add("Birthday invite.html", "text/html", "<h1>Tara turns five</h1>".toByteArray()); SpaceFiles.add("River steps.png", "image/png", picture) }
        Posted.mark(SpaceFiles.rows.first { it.mime == "text/html" }.id, "n1")
        Saves.use("me")
    }

    @After fun tearDown() {
        Saves.erase(); Posted.erase(); SpaceFiles.erase(); HomeCache.clear(phone); Api.fake = null; UndoNote.clear(); SpaceEdit.now = null; com.folenzo.app.ui.SpaceTab.now = 0
        vm.documents.forEach { vm.delete(it.docId) }; wait(3)
    }

    private fun show(dark: Boolean = false) {
        rule.setContent { FolenzoTheme(dark) { androidx.compose.material3.Surface(color = Bg) { MainScreen(vm) } } }
        repeat(25) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        if (vm.documents.isEmpty()) { vm.importText("Shop opening notes", "Shop opening notes\nPaint the shutter before the first week of January.\nOpen at nine, close at eight."); wait(20) }
        vm.pendingPlace = TAB_SPACE; wait(12)
        ShadowLooper.idleMainLooper(6, TimeUnit.SECONDS); wait(12)
        rule.mainClock.autoAdvance = false
    }

    private fun tab(name: String) { tap(name) }

    @Test fun threeTabs() {
        show(); shot("my-space")
        rule.onNodeWithText("Private until you post them.").assertExists(); rule.onNodeWithText("River steps").assertExists(); rule.onNodeWithText("Shop opening notes").assertExists()
        assertEquals(2, rule.onAllNodesWithText("Private").fetchSemanticsNodes().size); rule.onNodeWithText("Birthday invite").assertDoesNotExist()
        tab("Code pins"); shot("code-pins"); rule.onNodeWithText("River steps").assertDoesNotExist(); rule.onNodeWithText("Posted").assertExists()
        options("Birthday invite"); shot("menu-posted")
        rule.onNodeWithText("HTML, web page").assertExists(); rule.onNodeWithText("Posted. Anyone can open it.").assertExists(); rule.onNodeWithText("Post it").assertDoesNotExist()
        word("Open"); shot("web-page"); rule.onNodeWithContentDescription("Back").performClick(); wait()
        tab("Bookmarks"); shot("bookmarks"); rule.onNodeWithText("Bookmark, code pin").assertExists(); rule.onNodeWithText("@dev.menon").assertExists()
        options("Split the bill"); shot("menu-bookmark"); rule.onNodeWithText("Bookmarked from @dev.menon").assertExists(); rule.onNodeWithText("Download").assertDoesNotExist()
        word("Remove bookmark"); assertTrue(Saves.open.isEmpty())
        // Its maker deleted this one: the row says so, opens nothing, and can be taken out early.
        rule.onNodeWithText("5 hours left").assertExists(); rule.onNodeWithText("Deleted by @dev.menon").assertExists(); assertTrue(!Saves.has("other", 0))
        tap("Open Hostel packing list"); assertEquals("Its maker deleted this file.", UndoNote.now?.text)
        options("Hostel packing list"); rule.onNodeWithText("Open").assertDoesNotExist()
        word("Remove bookmark"); assertTrue(Saves.rows.isEmpty()); shot("bookmarks-empty")
        rule.onNodeWithText("Tap the bookmark on any post and it shows here.").assertExists()
    }

    @Test fun searchLooksInAllThree() {
        show(); tap("Search"); rule.onNodeWithContentDescription("Search My Space").performTextReplacement("i"); wait(); shot("search")
        rule.onNodeWithText("Private until you post them.").assertDoesNotExist()
        for (t in listOf("Files", "Code pins", "Bookmarks", "River steps", "Birthday invite", "Split the bill")) rule.onNodeWithText(t).assertExists()
        rule.onNodeWithContentDescription("Search My Space").performTextReplacement("zzz"); wait()
        rule.onNodeWithText("Nothing in My Space matches \u201Czzz\u201D.").assertExists()
    }

    @Test fun aPictureFillsItsPageAndDeleteIsHeld() {
        show(dark = true); shot("my-space-dark")
        tap("Open River steps"); shot("picture-page"); rule.onNodeWithText("Private").assertExists()
        rule.onNodeWithContentDescription("Back").performClick(); wait()
        options("River steps")
        val hold = rule.onNodeWithContentDescription("Hold to delete River steps")
        hold.performTouchInput { down(center) }; wait(2); shot("held"); hold.performTouchInput { up() }; wait(2)
        assertEquals("let go early: nothing happens", 2, SpaceFiles.rows.size); rule.onNodeWithText("Hold longer").assertExists()
        hold.performTouchInput { down(center) }; wait(20)
        assertEquals(listOf("Birthday invite.html"), SpaceFiles.rows.map { it.name }); shot("deleted")
        tap("Undo"); assertEquals(2, SpaceFiles.rows.size)
    }

    @Test fun theOneBoxTakesWordsAndCode() {
        fun paste(text: String) {
            tap("Add"); tap("Add code")
            rule.onNode(hasLabel("Python")).assertDoesNotExist(); rule.onNodeWithText("Post").assertDoesNotExist()
            rule.onNodeWithContentDescription("Your code").performTextReplacement(text); wait(2)
            tap("Preview"); wait(20)
        }
        show(); paste("Packing list\nTwo shirts and one warm jacket."); shot("box-words")
        rule.onNodeWithText("Keep in My Space").performClick(); wait(20)
        assertTrue(vm.documents.any { it.name.startsWith("Packing list") })
        paste("for i in range(1, 11):\n    print(i * 7)"); shot("box-python")
        rule.onNodeWithText("Keep in My Space").performClick(); wait(20)
        assertEquals("PY", CommunitiesEntry.spaceFiles().first().type); assertEquals(1, com.folenzo.app.ui.SpaceTab.now) // its tab opened
        paste("<h1>Hello</h1>"); shot("box-page")
        rule.onNodeWithText("Keep in My Space").performClick(); wait(20)
        assertEquals("<h1>Hello</h1>", runBlocking { SpaceFiles.read(SpaceFiles.rows.first().id)!!.decodeToString() })
    }

    /** Only words and code can be changed, and nothing changes a file's name. */
    @Test fun editing() {
        show(); tab("Code pins"); options("Birthday invite"); word("Edit code"); shot("edit-code"); rule.onNodeWithContentDescription("Name").assertDoesNotExist()
        rule.onNodeWithContentDescription("Code").performTextReplacement("<h1>Tara turns six</h1>"); wait(2)
        rule.onNodeWithText("Save").performScrollTo().performClick(); wait(20)
        val f = SpaceFiles.rows.first { it.mime == "text/html" }
        assertEquals("Birthday invite.html", f.name); assertEquals("<h1>Tara turns six</h1>", runBlocking { SpaceFiles.read(f.id)!!.decodeToString() })
        tab("Files"); options("Shop opening notes"); shot("menu-text"); word("Edit text"); shot("edit-text")
        rule.onNodeWithContentDescription("Text").performTextReplacement("Closed on Tuesday, open on every other day."); wait(2)
        rule.onNodeWithText("Save").performScrollTo().performClick(); wait(20)
        assertEquals(1, vm.documents.size); assertTrue(vm.documents.first().blocks.any { "Closed on Tuesday" in it.text })
        options("River steps"); rule.onNodeWithText("Edit", substring = true).assertDoesNotExist()
    }

    @Test fun noTagsNoRename() {
        show(); options("Shop opening notes"); word("More"); shot("more")
        for (t in listOf("Read", "Details", "Select several", "Delete")) rule.onNodeWithText(t).assertExists()
        for (t in listOf("Rename", "Tag", "short name")) rule.onNodeWithText(t, substring = true).assertDoesNotExist()
        word("Select several"); shot("select"); rule.onNodeWithText("Tag").assertDoesNotExist()
    }
}
