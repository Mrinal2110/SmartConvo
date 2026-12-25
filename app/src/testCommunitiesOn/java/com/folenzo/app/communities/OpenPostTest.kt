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

/** An opened post on Home: small, on the whole screen and back, its other files, download, bookmark and Follow. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class OpenPostTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var vm: AppViewModel
    private val asked = mutableListOf<String>()

    private val story = ("The last tea stall\n\nEvery evening at six, Raghu lit the stove and the whole platform turned towards the smell of ginger.\n\n" +
        "He had run the stall for thirty-one years. He knew who took sugar, who had stopped taking sugar, and who only said they had.\n\n" +
        "On the first Monday of March a man in a clean shirt put up a notice. The platform would be rebuilt. All stalls were to be removed in ten days.\n\n" +
        "Raghu read it twice, folded his cloth, and made the next cup.\n\n").repeat(3).toByteArray()
    private val painting = ByteArrayOutputStream().also { out ->
        Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFE2A06B.toInt()); Canvas(this).drawCircle(150f, 160f, 60f, Paint().apply { color = 0xFFFBE3A6.toInt() }) }.compress(Bitmap.CompressFormat.PNG, 100, out)
    }.toByteArray()

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private fun file(i: Int, name: String, mime: String, pages: Int? = null) = JSONObject().put("index", i).put("name", name).put("mime", mime).put("size", 4000).put("pages", pages ?: JSONObject.NULL).put("words", if (mime == "text/plain") 198 else 0)
    private fun post(id: String, by: String, says: String, kind: String, body: ByteArray, vararg files: JSONObject) = JSONObject().put("id", id).put("community_id", "c$id").put("community_handle", by.lowercase().replace(" ", "."))
        .put("community_name", by).put("personal", true).put("title", files[0].getString("name")).put("description", says).put("kind", kind).put("mime", files[0].getString("mime")).put("size", 4000).put("sha256", sha(body))
        .put("status", "ready").put("published_at", java.time.Instant.now().minusSeconds(1200L + 60 * listOf("s", "a", "b", "w").indexOf(id)).toString()).put("allow_saving", true).put("useful", 31).put("reposts", 8)
        .put("hashtags", JSONArray().put("short stories")).put("matched", JSONArray()).put("files", JSONArray(files.toList()))

    private val posts = listOf(
        post("a", "Ananya Rao", "A short story about a tea stall on its last ten days.", "file", story, file(0, "The last tea stall", "text/plain")),
        post("b", "Farhan Ali", "A three-page comic about a cat left in charge.", "file", ByteArray(4), file(0, "The cat minds the shop", "application/pdf", 3), file(1, "Two boats at dusk", "image/png")),
        post("w", "Kabir Sethi", "Split a bill with friends.", "file", "<h1>Hi</h1>".toByteArray(), file(0, "Split the bill", "text/html")).put("has_cover", true).put("place", "Delhi, India"),
    )

    private val article = "## The first morning\n\nThe stall opened before the sun did, and the kettle was already singing.\n\n## The last one\n\nNobody asked for a second cup."
    private val slides = java.io.File("../testdata/slides/deck.pptx").readBytes()
    private var onHome = posts

    private fun hasLabel(label: String) = SemanticsMatcher(label) { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }
    private fun wait(times: Int = 10) = repeat(times) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(8) }
    private fun shot(name: String) { rule.onRoot().captureRoboImage("build/screens/open/$name.png") }

    @Before fun setUp() {
        ApplicationProvider.getApplicationContext<Application>().getSharedPreferences("folenzo_you", 0).edit().putBoolean("told subscribe ${Folenzo.uid}", true).commit() // the first-time question has its own test
        FakeAndroidKeyStore.install()
        Folenzo.verified.value = true
        val app = ApplicationProvider.getApplicationContext<Application>()
        HomeCache.clear(app); FileBytes.clear()
        SpaceFiles.init(app); SpaceFiles.use("me")
        vm = AppViewModel(app)
        SealedPdf.fake = {
            object : PagePictures {
                override val count = 3
                override suspend fun page(index: Int, wide: Int): Bitmap = Bitmap.createBitmap(wide, wide * 4 / 3, Bitmap.Config.ARGB_8888).apply { eraseColor(listOf(0xFFF7DDA0, 0xFFBFE0DC, 0xFFF2B38F)[index].toInt()) }
                override fun close() {}
            }
        }
        Api.fakeBytes = { url -> if (url.endsWith("story")) story else if (url.endsWith("1")) painting else if (url.endsWith("s")) slides else if (url.endsWith("/w")) "<h1>Hi</h1>".toByteArray() else ByteArray(4) }
        Api.fake = { method, path, _ ->
            asked += "$method $path"
            when {
                path.startsWith("/app/look") -> JSONObject().put("home", JSONObject()).put("plan", JSONObject().put("premium_gate", true).put("details", true).put("community", true).put("preview_posts", 20))
                path.startsWith("/posts") -> JSONObject().put("items", JSONArray(onHome))
                path == "/publications/a/download" -> JSONObject().put("kind", "file").put("url", "https://x/story").put("sha256", sha(story))
                path == "/publications/t/download" -> JSONObject().put("kind", "text").put("text", article).put("sha256", sha(article.toByteArray()))
                path == "/publications/b/download" -> JSONObject().put("kind", "file").put("url", "https://x/0").put("sha256", sha(ByteArray(4)))
                path == "/publications/b/download?file=1" -> JSONObject().put("url", "https://x/1").put("sha256", sha(painting)).put("title", "Two boats at dusk").put("mime", "image/png")
                path == "/publications/w/download" -> JSONObject().put("kind", "file").put("url", "https://x/w").put("sha256", sha("<h1>Hi</h1>".toByteArray()))
                path == "/publications/s/download" -> JSONObject().put("kind", "file").put("url", "https://x/s").put("sha256", sha(slides)).put("mime", PPTX)
                path.startsWith("/people/") -> JSONObject().put("username", path.removePrefix("/people/").substringBefore('/')).put("name", "x").put("bio", "I post a short story every Friday.").put("you_follow", method == "PUT")
                path == "/publications/w/cover" -> JSONObject().put("url", "https://x/1")
                else -> JSONObject()
            }
        }
        PlanGate.run { gate = true; details = true; previewPosts = 20 }
    }

    @After fun tearDown() {
        HomeCache.clear(ApplicationProvider.getApplicationContext()); Saves.use(null); SpaceFiles.erase(); Api.fake = null; Api.fakeBytes = null; SealedPdf.fake = null
        com.folenzo.app.ui.UndoNote.clear(); DockFilter.covered = false
    }

    private fun show(dark: Boolean = false) {
        rule.setContent { FolenzoTheme(dark) { androidx.compose.material3.Surface(color = Bg) { MainScreen(vm) } } }
        repeat(25) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        rule.mainClock.autoAdvance = false
    }

    private fun open(label: String) { rule.onNode(hasLabel(label)).performClick(); wait(15) }

    @Test fun aStoryOpensSmallThenFills() {
        show(); open("Details of The last tea stall")
        shot("story-small")
        rule.onNode(hasLabel("Open @ananya.rao")).assertExists()
        rule.onNodeWithContentDescription("Full screen").performClick()
        wait(1); wait(1); shot("story-growing"); wait(6); shot("story-full")
        rule.onNodeWithContentDescription("Back").performClick(); wait(8)
        rule.onNodeWithContentDescription("Full screen").assertExists()
        assertTrue(asked.any { it == "PUT /publications/a/view?file=0" })
    }

    @Test fun dark() { show(dark = true); open("Details of The last tea stall"); shot("story-small-dark") }

    @Test fun severalFilesSitInOneRow() {
        show(); open("Open 2 files")
        shot("comic-small")
        rule.onNodeWithText("1 of 3").assertExists()
        rule.onNode(hasLabel("Open Two boats at dusk")).performClick(); wait()
        shot("painting-small")
        rule.onNode(hasLabel("Download all")).assertDoesNotExist() // files are saved in the app, not downloaded (round 4)
    }

    /** A PowerPoint file opens as its slides, wide and one beside the other, with their design. */
    @Test fun aPowerPointOpensAsItsSlides() {
        onHome = listOf(post("s", "Ananya Rao", "Our first deck.", "file", slides, file(0, "A quieter way to share work", PPTX)))
        show(); open("Details of A quieter way to share work"); wait(30)
        rule.onNodeWithText("1 of 6").assertExists()
        rule.onNodeWithText("6 slides", substring = true).assertExists()
        rule.onNodeWithContentDescription("A quieter way to share work, slide 1. A quieter way\nto share work", substring = true).assertExists()
        shot("slides-small")
        rule.onNodeWithContentDescription("Full screen").performClick(); wait(30)
        shot("slides-full")
        rule.onRoot().performTouchInput { swipe(center.copy(x = right * 0.9f), center.copy(x = right * 0.1f), 200) }; wait(30)
        rule.onNodeWithText("2 of 6").assertExists()
        shot("slides-full-2")
    }

    @Test fun subscribeAndClose() {
        show(); open("Details of The last tea stall")
        rule.onNode(hasLabel("Subscribe to @ananya.rao")).performClick(); wait(3)
        assertTrue(asked.any { it.startsWith("PUT /people/ananya.rao/follow?post=") })
        rule.onNodeWithText("Subscribed").assertExists()
        rule.onNodeWithContentDescription("Close").performClick(); wait()
        assertTrue(rule.onAllNodes(hasLabel("Close")).fetchSemanticsNodes().isEmpty())
    }

    /**
     * A code pin opens in its own place on Home, never in the sheet. Robolectric has no web viewer, as a phone with one that is
     * years old: the page's code doesn't run, and the card says so. The running code is tried in CodePinDeviceTest.
     */
    @Test fun aCodePinOpensInPlace() {
        show()
        rule.onRoot().performTouchInput { swipe(center, center.copy(y = center.y - 900f), 300) }; wait()
        shot("pin-closed")
        open("Open Split the bill")
        rule.onNodeWithText(SealedWeb.TOO_OLD).assertExists()
        shot("pin-open")
        rule.onNodeWithContentDescription("View code").performClick(); wait(6); shot("pin-code")
        rule.onNodeWithText("Copy").assertExists()
        rule.onNodeWithContentDescription("Full screen").performClick(); wait(12); shot("pin-code-full")
        rule.onNodeWithContentDescription("Back to Home").performClick(); wait(12)
        rule.onNodeWithContentDescription("Back to the page").performClick(); wait(6)
        rule.onNodeWithText("Copy").assertDoesNotExist()
        rule.onNodeWithContentDescription("Full screen").performClick(); wait(12)
        shot("pin-full")
        assertTrue(DockFilter.covered)
        rule.onNode(hasLabel("Subscribe to @kabir.sethi")).performClick(); wait(3)
        assertTrue(asked.any { it.startsWith("PUT /people/kabir.sethi/follow?post=") })
        rule.onNodeWithContentDescription("Back to Home").performClick(); wait(12)
        assertTrue(!DockFilter.covered)
        rule.onNodeWithContentDescription("Close Split the bill").performClick(); wait(12)
        rule.onNodeWithText(SealedWeb.TOO_OLD).assertDoesNotExist()
        rule.onNode(hasLabel("Open Split the bill")).assertExists()
    }

    @Test fun aCodePinInTheDark() { onHome = listOf(posts[2], posts[0]); show(dark = true); shot("pin-closed-dark"); open("Open Split the bill"); shot("pin-open-dark"); rule.onNodeWithContentDescription("View code").performClick(); wait(6); shot("pin-code-dark") }

    @Test fun codeShowsAsItWasWritten() {
        val rows = codeLines("<b>\r\n\tone</b>\n" + "x".repeat(900) + "\n")
        assertEquals(listOf(1, 2, 3, null, null), rows.map { it.number })
        assertEquals("    one</b>", rows[1].text); assertEquals(900, rows.drop(2).sumOf { it.text.length })
    }

    @Test fun aPageIsShownWholeAndNeverTiny() {
        assertEquals(1f, SealedWeb.pageScale(390, 276, 200), 0f)
        assertEquals(276f / 552, SealedWeb.pageScale(390, 276, 552), 0.001f)
        assertEquals(0.42f, SealedWeb.pageScale(390, 276, 9000), 0.001f)
    }

    @Test fun anyShapeOfPdfPageStaysInBounds() {
        assertEquals(600 to 3600, PdfDrawing.sizeOf(600, 1, 1_000_000))
        assertEquals(600 to 1, PdfDrawing.sizeOf(600, 1_000_000, 0))
    }

    @Test fun linkTagsAreTakenOut() {
        assertEquals("<meta rel=x><svg:meta/>".replace("svg:meta", "meta"), SealedWeb.withoutLinks("<link rel=x><svg:link/>".toByteArray()).decodeToString())
        assertNull(SpaceFiles.find("none"))
    }
}
