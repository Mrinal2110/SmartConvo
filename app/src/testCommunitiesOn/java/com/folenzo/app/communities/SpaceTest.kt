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
import com.folenzo.app.ui.SpaceApps
import androidx.compose.ui.test.performSemanticsAction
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

    private fun other(id: String, title: String, kind: String, mime: String?) = JSONObject(post.toString()).put("id", id).put("title", title).put("kind", kind).put("mime", mime ?: JSONObject.NULL).put("saved_at", java.time.Instant.now().minusSeconds(60).toString())
    private fun hasLabel(label: String) = SemanticsMatcher(label) { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }
    private fun wait(times: Int = 10) = repeat(times) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(8) }
    private fun shot(name: String) { rule.onAllNodes(isRoot()).let { all -> val n = all.fetchSemanticsNodes().size; (0 until n).forEach { i -> all[i].captureRoboImage("build/screens/space/$name${if (i == 0) "" else "-$i"}.png") } } }
    private fun tap(label: String) { rule.onAllNodes(hasLabel(label)).onLast().performClick(); wait() }
    private fun word(text: String) { rule.onNodeWithText(text).performClick(); wait() }
    /** An app is held, as on a phone. */
    private fun hold(name: String) { rule.onNode(hasLabel("Open $name")).performSemanticsAction(SemanticsActions.OnLongClick); wait() }
    private fun options(name: String) { rule.onNodeWithContentDescription("Options for $name").performClick(); wait() }

    @Before fun setUp() {
        FakeAndroidKeyStore.install()
        phone = ApplicationProvider.getApplicationContext()
        HomeCache.clear(phone); SpaceFiles.init(phone); SpaceFiles.use("me"); Posted.init(phone); Posted.use("me"); Saves.init(phone); SpaceApps.init(phone); SpaceApps.use("me")
        CommunitiesEntry.init(phone)
        val taken = java.util.Collections.synchronizedSet(HashSet<String>()) // bookmarks taken out: the cloud leaves them out from then on
        fun left(a: JSONArray) = JSONArray((0 until a.length()).map { a.getJSONObject(it) }.filter { it.getString("id") !in taken })
        Api.fake = { method, path, _ ->
            if (method == "DELETE") taken += path.split("/")[2]
            when {
                path.startsWith("/app/look") -> JSONObject().put("home", JSONObject()).put("plan", JSONObject().put("premium_gate", true).put("details", true).put("community", true).put("preview_posts", 20))
                path == "/me/saves" -> JSONObject().put("items", left(JSONArray().put(JSONObject(post.toString()).put("saved_at", java.time.Instant.now().toString()))
                    .put(other("d1", "Exam timetable", "file", "application/pdf")).put(other("w1", "Why rivers bend", "text", null))))
                    .put("leaving", left(JSONArray().put(JSONObject().put("id", "gone1").put("file", 0).put("name", "Hostel packing list").put("kind", "file")
                        .put("mime", "text/plain").put("community_name", "Dev Menon").put("community_handle", "dev.menon").put("personal", true).put("until", java.time.Instant.now().plusSeconds(5 * 3600 - 60).toString()))))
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
        SpaceApps.erase(); Saves.erase(); Posted.erase(); SpaceFiles.erase(); HomeCache.clear(phone); Api.fake = null; UndoNote.clear(); SpaceEdit.now = null; com.folenzo.app.ui.SpaceTab.now = 0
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

    @Test fun everyKindHasItsPlace() {
        show(); shot("my-space")
        for (t in listOf("Yours are private until you post them.", "River steps", "Shop opening notes", "Exam timetable")) rule.onNodeWithText(t).assertExists()
        for (t in listOf("Birthday invite", "Split the bill", "Why rivers bend")) rule.onNodeWithText(t).assertDoesNotExist()
        assertEquals(2, rule.onAllNodesWithText("Private").fetchSemanticsNodes().size)
        tab("Articles"); shot("articles"); rule.onNodeWithText("Why rivers bend").assertExists(); rule.onNodeWithText("Exam timetable").assertDoesNotExist()
        tab("Bookmarks"); shot("bookmarks"); for (t in listOf("Split the bill", "Exam timetable", "Why rivers bend", "Bookmark, code pin")) rule.onNodeWithText(t).assertExists()
        rule.onNodeWithText("River steps").assertDoesNotExist()
        options("Split the bill"); shot("menu-bookmark"); rule.onNodeWithText("Bookmarked from @dev.menon").assertExists(); rule.onNodeWithText("Download").assertDoesNotExist()
        word("Remove bookmark"); assertEquals(2, Saves.open.size)
        tab("Code pins"); rule.onNodeWithText("Split the bill").assertDoesNotExist(); tab("Bookmarks")
        // Its maker deleted this one: the row says so, opens nothing, and can be taken out early.
        rule.onNodeWithText("5 hours left").assertExists(); rule.onNodeWithText("Deleted by @dev.menon").assertExists(); assertTrue(!Saves.has("other", 0))
        tap("Open Hostel packing list"); assertEquals("Its maker deleted this file.", UndoNote.now?.text)
        options("Hostel packing list"); rule.onNodeWithText("Open").assertDoesNotExist()
        word("Remove bookmark"); Saves.rows.forEach { Saves.remove(it.id) }; wait(); shot("bookmarks-empty")
        rule.onNodeWithText("Tap the bookmark on any post and it shows here.").assertExists()
        tab("Articles"); rule.onNodeWithText("Bookmark an article and it shows here.").assertExists()
    }

    private fun inOrder(vararg names: String) = assertEquals(names.toList(), names.sortedWith(compareBy({ rule.onNode(hasLabel("Open $it")).fetchSemanticsNode().positionInRoot.y }, { rule.onNode(hasLabel("Open $it")).fetchSemanticsNode().positionInRoot.x })))

    @Test fun codePinsStandAsApps() {
        runBlocking { SpaceFiles.add("Water diary.html", "text/html", "<p>1".toByteArray()); SpaceFiles.add("Zebra maze.html", "text/html", "<p>2".toByteArray()); SpaceFiles.add("quiz night.py", "text/x-python", "print(1)".toByteArray()) }
        show(); tab("Code pins"); shot("apps")
        rule.onNodeWithText("River steps").assertDoesNotExist(); rule.onNodeWithText("Posted").assertExists(); rule.onNodeWithText("@dev.menon").assertExists()
        inOrder("quiz night", "Zebra maze", "Water diary", "Birthday invite")
        hold("Birthday invite"); shot("menu-posted")
        rule.onNodeWithText("HTML, web page").assertExists(); rule.onNodeWithText("Posted. Anyone can open it.").assertExists(); rule.onNodeWithText("Post it").assertDoesNotExist()
        word("Open"); shot("web-page"); rule.onNodeWithContentDescription("Back").performClick(); wait()
        inOrder("Birthday invite", "quiz night", "Zebra maze", "Water diary") // the one just opened stands first
        tap("Change the order"); shot("apps-order"); word("A to Z"); inOrder("Birthday invite", "quiz night", "Split the bill", "Water diary", "Zebra maze")
        runBlocking { SpaceFiles.change(SpaceFiles.rows.first { it.name.startsWith("Water") }.id, "Water diary.html", "<p>3".toByteArray()) }
        tap("Change the order"); word("Recently changed"); inOrder("Water diary", "quiz night", "Zebra maze", "Birthday invite"); shot("apps-changed")
        SpaceApps.use(null); SpaceApps.use("me"); assertEquals("remembered", com.folenzo.app.ui.AppOrder.CHANGED, SpaceApps.order)
        SpaceApps.use("somebody else"); assertTrue(SpaceApps.openedAt.isEmpty()); SpaceApps.use("me"); assertEquals(1, SpaceApps.openedAt.size)
    }

    @Test fun appsAtNight() { show(dark = true); tab("Code pins"); shot("apps-dark") }

    @Test fun searchLooksEverywhere() {
        show(); tap("Search"); rule.onNodeWithContentDescription("Search My Space").performTextReplacement("i"); wait(); shot("search")
        rule.onNodeWithText("Yours are private until you post them.").assertDoesNotExist(); rule.onNodeWithText("Bookmarks").assertDoesNotExist()
        for (t in listOf("Files", "Articles", "Code pins", "River steps", "Birthday invite", "Split the bill", "Exam timetable", "Why rivers bend")) rule.onNodeWithText(t).assertExists() // each once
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
        show(); tab("Code pins"); hold("Birthday invite"); word("Edit code"); shot("edit-code"); rule.onNodeWithContentDescription("Name").assertDoesNotExist()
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
