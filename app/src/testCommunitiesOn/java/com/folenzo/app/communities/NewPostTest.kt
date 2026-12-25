package com.folenzo.app.communities

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.DockFilter
import com.folenzo.app.ui.FakeAndroidKeyStore
import com.folenzo.app.ui.MainScreen
import com.folenzo.app.ui.PlanGate
import com.folenzo.app.ui.FolenzoTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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

/** New post: its files, the hashtags folenzo picks, the upload at Post, and the post appearing on Home. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class NewPostTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var vm: AppViewModel
    private val asked = mutableListOf<Triple<String, String, JSONObject?>>()
    private val sent = mutableListOf<ByteArray>()
    /** What the server says to Post; null: it goes out. */
    private var refuse: ApiError? = null
    private var firstPost = false
    private var hold: java.util.concurrent.CountDownLatch? = null

    private val invite = "<h1>Tara turns five</h1><link rel=\"stylesheet\" href=\"style.css\"><script src=\"game.js\"></script>".toByteArray()
    private val notes = "Shop opening notes\n\nPaint the shutter before the first week of January.\n\nAsk the printer for two hundred bags with the new name.\n\nPaint the shutter twice.".toByteArray()

    private fun hasLabel(label: String) = SemanticsMatcher(label) { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }
    private fun wait(times: Int = 10) = repeat(times) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(8) }
    private fun shot(name: String) { rule.onRoot().captureRoboImage("build/screens/newpost/$name.png") }
    private fun tap(label: String) { rule.onNode(hasLabel(label)).performClick(); wait() }
    private fun file(name: String, bytes: ByteArray) = kotlinx.coroutines.runBlocking { looked(name, mimeOf(name), bytes) }

    @Before fun setUp() {
        FakeAndroidKeyStore.install()
        com.folenzo.app.ui.Keywords.cloud = null  // another test may have left its own list
        Folenzo.verified.value = true
        val app = ApplicationProvider.getApplicationContext<Application>()
        HomeCache.clear(app); SpaceFiles.init(app); SpaceFiles.use("me"); Posted.init(app); Posted.use("me"); NewPost.use("me"); NewPost.clear(); NewArticle.clear(); Posting.forget()
        vm = AppViewModel(app)
        Api.fakePut = { bytes, part -> part(bytes.size / 2); hold?.await(3, java.util.concurrent.TimeUnit.SECONDS); sent += bytes; part(bytes.size) }
        Api.fake = { method, path, body ->
            asked += Triple(method, path, body)
            when {
                path.startsWith("/app/look") -> JSONObject().put("home", JSONObject()).put("plan", JSONObject().put("premium_gate", true).put("details", true).put("community", true).put("preview_posts", 20))
                method == "POST" && path == "/me/publications" -> {
                    if (firstPost && !body!!.getBoolean("rights_confirmed")) throw ApiError(422, "confirm that you own this or have the right to share it")
                    val link = JSONObject().put("url", "https://x/0").put("headers", JSONObject())
                    JSONObject().put("publication", made(body!!, "draft")).put("upload", link)
                        .put("uploads", JSONArray((0 until (body.optJSONArray("files")?.length() ?: 0)).map { JSONObject().put("file", it + 1).put("url", "https://x/${it + 1}").put("headers", JSONObject()) }))
                }
                path.endsWith("/publish") -> { refuse?.let { throw it }; JSONObject().put("publication", made(started!!, "ready").put("description", body!!.getString("description")).put("hashtags", body.getJSONArray("hashtags"))) }
                method == "GET" && path == "/me/publications" -> JSONObject().put("items", JSONArray().apply { if (!firstPost) put(made(JSONObject().put("title", "An older one"), "ready").put("id", "o1")) })
                path == "/me/hashtags" -> JSONObject().put("items", JSONArray().put(JSONObject().put("tag", "tara turns five").put("posts", 1)))
                path.startsWith("/posts") -> JSONObject().put("items", JSONArray())
                else -> JSONObject()
            }
        }
        PlanGate.run { gate = true; details = true; previewPosts = 20 }
    }

    private var started: JSONObject? = null
    private fun made(body: JSONObject, status: String): JSONObject {
        started = body
        return JSONObject().put("id", "n1").put("community_id", "pme").put("community_handle", "arvind").put("community_name", "Arvind Bhaskar").put("personal", true)
            .put("title", body.getString("title")).put("kind", body.optString("kind", "file")).put("mime", body.optString("mime", "text/plain")).put("size", body.optInt("size")).put("sha256", body.optString("sha256"))
            .put("status", status).put("published_at", java.time.Instant.now().toString()).put("allow_saving", true)
    }

    @After fun tearDown() {
        hold?.countDown(); NewPost.clear(); Posting.forget(); Posted.erase(); SpaceFiles.erase()
        HomeCache.clear(ApplicationProvider.getApplicationContext()); Api.fake = null; Api.fakePut = null; com.folenzo.app.ui.UndoNote.clear()
    }

    private fun show(dark: Boolean = false) {
        rule.setContent { FolenzoTheme(dark) { androidx.compose.material3.Surface(color = Bg) { MainScreen(vm) } } }
        repeat(25) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        rule.mainClock.autoAdvance = false
    }
    private fun later(ms: Long) { ShadowLooper.idleMainLooper(ms, java.util.concurrent.TimeUnit.MILLISECONDS); wait(8) }
    private fun page() { rule.onNodeWithContentDescription("Community").performClick(); wait(20); rule.onNodeWithContentDescription("New post").performClick(); wait() }
    private fun read() { tap("Next"); wait(20); later(800) }

    @Test fun anEmptyPageSaysWhatFits() {
        show(); page(); shot("empty")
        tap("Which files can I add?"); rule.onNodeWithText("We look at these before they go up").assertExists(); shot("info")
        tap("Next"); rule.onNodeWithText("Add a file first").assertExists()
        assertTrue(asked.none { it.first != "GET" && it.second.endsWith("publications") })
    }

    @Test fun underTheirOwnNameOrACommunityOfTheirs() {
        val c = { id: String, name: String -> JSONObject().put("id", id).put("handle", id).put("name", name) }
        val before = Api.fake!!
        Api.fake = { m, path, b -> if (path == "/me/following") JSONObject().put("following", JSONArray()).put("owned", JSONArray().put(c("c1", "Lake Road Library")).put(c("c2", "Chess Club"))) else before(m, path, b) }
        rule.setContent { FolenzoTheme(false) { androidx.compose.material3.Surface(color = Bg) { NewPostPage(com.folenzo.app.ui.CommunitiesHost(vm, {}), "|you") } } }
        wait(20); shot("where")
        assertEquals("it starts on the person", null, NewPost.community)
        fun pick(name: String) { rule.onNode(SemanticsMatcher("box") { it.config.getOrNull(SemanticsActions.OnClick)?.label?.endsWith(". Change") == true }).performClick(); wait(); tap("Post as $name") }
        pick("Chess Club"); assertEquals("c2", NewPost.community)
        pick("Lake Road Library"); assertEquals("c1", NewPost.community)
    }

    @Test fun aPostWithCodeGoesOutWhole() {
        show(); page()
        listOf(file("Birthday_invite.html", invite), file("Shop opening notes.txt", notes), file("style.css", "h1 { color: red }".toByteArray()), file("game.js", "let n = 0".toByteArray())).forEach(NewPost::add)
        wait(15); shot("files")
        // Nobody is asked which file is the main one.
        rule.onNodeWithText("Tap the main file first").assertDoesNotExist()
        tap("Next"); wait(20); shot("read"); later(800)
        val found = NewPost.tags.size; assertTrue("${NewPost.tags}", found in 2..7 && "web pages" in NewPost.tags); shot("ready")
        assertTrue("nothing goes up before Post", sent.isEmpty())
        tap("Post"); rule.onNodeWithText("Say something about it first").assertExists()
        NewPost.description = "An invite you can open and change."; wait(2)
        val first = NewPost.tags.first()
        rule.onNode(hasLabel("Take out ${com.folenzo.app.ui.Keywords.tag(first)}")).performScrollTo().performClick(); wait(3)
        assertEquals(found - 1, NewPost.tags.size)
        rule.onNodeWithContentDescription("Add your own hashtag").performScrollTo().performTextInput("TaraTurnsFive"); wait(2)
        rule.onNodeWithContentDescription("Add your own hashtag").performImeAction(); wait(3)
        rule.onNodeWithContentDescription("Add your own hashtag").performTextInput("Garden party"); rule.onNodeWithContentDescription("Add your own hashtag").performImeAction(); wait(3)
        assertEquals("their own come on top", found + 1, NewPost.tags.size); shot("own-hashtags")
        hold = java.util.concurrent.CountDownLatch(1)
        tap("Post"); wait(8); shot("posting")
        rule.onNodeWithText("Posting").assertExists()
        hold!!.countDown(); hold = null; wait(10)
        later(1600); later(700); shot("posted")
        rule.onNodeWithText("Arvind Bhaskar").assertExists()
        val said = asked.last { it.second.endsWith("/publish") }.third!!
        assertEquals("tara turns five", said.getJSONArray("hashtags").getString(0)); assertEquals("tara turns five", said.getString("my_hashtag"))
        // The style and the script travel inside the page, so two files go up: the page and the notes.
        assertEquals(2, sent.size)
        val (page, own) = OwnFiles.split(sent[0])
        assertEquals(invite.decodeToString(), page.decodeToString())
        assertEquals("h1 { color: red }", own.answer("style.css")?.bytes?.decodeToString()); assertEquals("let n = 0", own.answer("game.js")?.bytes?.decodeToString())
        assertEquals(true, asked.first { it.first == "POST" && it.second == "/me/publications" }.third!!.let { it.getString("title") == "Birthday invite" && it.getJSONArray("files").length() == 1 })
        assertTrue(NewPost.items.isEmpty())
        assertEquals("the page is in My Space as one file, posted", setOf("Birthday invite"), SpaceFiles.rows.map { it.name }.toSet())
        assertTrue(SpaceFiles.rows.all { Posted.of[it.id] == "n1" })
    }

    @Test fun darkAndOneFile() {
        show(dark = true); page()
        NewPost.add(file("Shop opening notes.txt", notes)); wait(15); read(); shot("dark")
        // Nothing in the list fits a note like this, so none is guessed ("opening" once gave #Chess) and the person adds one.
        assertEquals(emptyList<String>(), NewPost.tags); rule.onNodeWithText("Add at least one, so people can find it.").assertExists()
    }

    /** Every kind of post gets hashtags from folenzo, and the person can take them out or add their own: an article too. */
    @Test fun anArticleGetsHashtagsTheyCanChange() {
        show(); tap("Add"); tap("New article"); shot("article-empty")
        NewArticle.paste("# Baking bread at home\n\nBread needs flour, water, salt and time.\n\n## The recipe\n\nThis recipe makes one loaf. Any recipe is a start.")
        assertEquals("Baking bread at home", NewArticle.title); wait(3); shot("article")
        rule.onNodeWithText("Preview").performClick(); wait(8); shot("article-preview")
        val found = NewArticle.tags
        assertTrue("$found", found.size in 2..7 && "recipes" in found)
        rule.onNode(hasLabel("Take out ${com.folenzo.app.ui.Keywords.tag(found.first())}")).performScrollTo().performClick(); wait(3)
        rule.onNodeWithContentDescription("Add your own hashtag").performScrollTo().performTextInput("SundayLoaf")
        rule.onNodeWithContentDescription("Add your own hashtag").performImeAction(); wait(3)
        rule.onNodeWithContentDescription("Back").performClick(); wait(8); rule.onNodeWithText("Preview").performClick(); wait(8) // looking again keeps their choice
        assertEquals(found.drop(1).toSet() + "sunday loaf", NewArticle.tags.toSet())
        rule.onNodeWithText("Post").performClick(); wait(10); later(1600); later(700); shot("article-posted")
        val said = asked.first { it.second == "/me/publications" && it.first == "POST" }.third!!
        assertEquals("text", said.getString("kind")); assertTrue("## The recipe" in said.getString("text"))
        val tags = asked.last { it.second.endsWith("/publish") }.third!!.getJSONArray("hashtags")
        assertEquals("sunday loaf", tags.getString(0)); assertEquals(found.size, tags.length())
        assertEquals("", NewArticle.title)
    }

    /** What the code box makes goes the same way as any file: its name and its words give the hashtags. */
    @Test fun codeGetsHashtagsTheyCanChange() {
        show(); page()
        NewPost.add(file("Snake game.html", "<title>Snake game</title><h1>Snake</h1><canvas></canvas>".toByteArray())); wait(15); read()
        val found = NewPost.tags
        assertTrue("$found", found.size in 2..7 && "web pages" in found && found.any { "game" in it || "snake" in it })
        NewPost.cutTag(found.first()); assertTrue(NewPost.addTag("RetroArcade"))
        assertEquals(found.drop(1) + "retro arcade", NewPost.tags)
        NewPost.clear(); wait(3)
        NewPost.add(file("dice.py", "import random\nprint(random.randint(1, 6))".toByteArray())); wait(15); read()
        assertTrue("${NewPost.tags}", "python" in NewPost.tags && "code" in NewPost.tags)
    }

    /** Nothing of a post leaves the phone before Post, whatever is done on the page (Bru, 25 Dec). */
    @Test fun nothingLeavesThePhoneBeforePost() {
        show(); page()
        NewPost.add(file("a.txt", notes)); wait(5); rule.onNodeWithText("Nothing leaves your phone until you tap Post.").assertExists()
        read(); assertEquals(PostStep.READY, NewPost.step)
        NewPost.description = "Notes"; NewPost.addTag("ShopNotes"); wait(3)
        NewPost.add(file("b.txt", notes)); wait(5); assertEquals("other files are read again", PostStep.FILES, NewPost.step)
        read(); rule.onNodeWithContentDescription("Back").performClick(); wait(10); NewPost.clear(); wait(10)
        assertEquals(emptyList<String>(), asked.filter { it.first != "GET" && "publications" in it.second }.map { it.second })
        assertTrue(sent.isEmpty())
    }

    @Test fun cancelStopsTheReading() {
        show(); page(); NewPost.add(file("a.txt", notes)); wait(5)
        rule.onNode(hasLabel("Next")).performClick(); NewPost.reset(); wait(20)
        assertEquals(PostStep.FILES, NewPost.step); assertTrue(sent.isEmpty())
        read(); assertEquals(PostStep.READY, NewPost.step)
    }

    @Test fun theFirstPostAsksForThePromise() {
        firstPost = true
        show(); page(); NewPost.add(file("a.txt", notes)); wait(5); read(); NewPost.description = "Notes"; NewPost.addTag("ShopNotes"); wait(2)
        assertTrue(NewPost.askRights); shot("promise")
        tap("Post"); rule.onNodeWithText("Tick the promise first").assertExists(); assertTrue(sent.isEmpty())
        NewPost.rights = true; wait(2); tap("Post"); wait(5); later(1600); later(700)
        assertEquals("n1", Posting.made?.id)
    }

    /** The server asks for the promise after all: the post comes back whole, with the promise on it. */
    @Test fun thePromiseCanStillBeAskedAtPost() {
        show(); page(); NewPost.add(file("a.txt", notes)); wait(5); read(); NewPost.description = "Notes"; NewPost.addTag("ShopNotes"); wait(2)
        firstPost = true
        tap("Post"); wait(10); tap("Open it again")
        assertTrue(NewPost.askRights); assertEquals(PostStep.READY, NewPost.step); assertEquals(listOf("shop notes"), NewPost.tags); assertTrue(sent.isEmpty())
    }

    @Test fun aPostThatDidntGoOutComesBack() {
        refuse = ApiError(503, "folenzo is busy reading other files, try again in a minute")
        show(); page(); NewPost.add(file("a.txt", notes)); wait(5); read(); NewPost.description = "Notes"; wait(2)
        NewPost.tags.toList().forEach(NewPost::cutTag); wait(2)
        tap("Post"); rule.onNodeWithText("Keep at least one hashtag").assertExists()
        NewPost.addTag("ShopNotes"); wait(2)
        tap("Post"); wait(10); shot("failed"); rule.onNodeWithText("Couldn't post").assertExists()
        assertEquals("not posted, so not on the server", 1, asked.count { it.first == "DELETE" && it.second == "/publications/n1" })
        tap("Open it again")
        assertEquals("Notes", NewPost.description); assertEquals(PostStep.READY, NewPost.step)
        refuse = null; tap("Post"); wait(5); later(1600); later(700)
        assertEquals("n1", Posting.made?.id); assertEquals(2, sent.size)
    }
}
