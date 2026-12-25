package com.folenzo.app.communities

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.test.core.app.ApplicationProvider
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.FakeAndroidKeyStore
import com.folenzo.app.ui.FolenzoTheme
import com.folenzo.app.ui.MainScreen
import com.folenzo.app.ui.PlanGate
import com.folenzo.app.ui.TAB_COMMUNITY
import com.folenzo.app.ui.TAB_SPACE
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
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

/** Backgrounds an admin uploaded: what a phone takes, keeps and shows. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class UploadedTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var phone: Application
    private val asked = java.util.Collections.synchronizedList(ArrayList<String>())
    private val one = "a".repeat(20); private val two = "b".repeat(20)
    private var kind = "still"

    /** Hard on the words: broad stripes of the strongest ink. */
    private fun drawn(paper: Int, ink: Int) = ByteArrayOutputStream().also { o ->
        val b = Bitmap.createBitmap(720, 1600, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(paper)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; strokeWidth = 60f }
        for (i in -8..12) c.drawLine(i * 160f, 0f, i * 160f + 900f, 1600f, p)
        b.compress(Bitmap.CompressFormat.PNG, 100, o)
    }.toByteArray()
    private val light = drawn(-1, 0xFF0A0A0A.toInt()); private val dark = drawn(0xFF0A0A0A.toInt(), -1)
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private fun known(b: ByteArray) = JSONObject().put("sha256", sha(b)).put("size", b.size)
    private var backs = JSONObject()
    private fun look() = JSONObject().put("home", JSONObject()).put("plan", JSONObject().put("premium_gate", true).put("details", true).put("community", true).put("preview_posts", 20)).put("backgrounds", backs)
        .put("pictures", JSONObject().apply { for (i in listOf(one, two)) put(i, JSONObject().put("kind", kind).put("light", known(light)).put("dark", known(dark))) })

    @Before fun setUp() {
        FakeAndroidKeyStore.install(); phone = ApplicationProvider.getApplicationContext()
        java.io.File(phone.filesDir, "backgrounds").deleteRecursively()
        HomeCache.clear(phone); SpaceFiles.init(phone); SpaceFiles.use("me"); Saves.init(phone); CommunitiesEntry.init(phone)
        Api.fake = { _, path, _ -> asked += path; when {
            path == "/app/look" -> look()
            path.startsWith("/app/backgrounds/") -> JSONObject().put("url", "https://x.test$path")
            else -> JSONObject().put("items", JSONArray())
        } }
        Api.fakeBytes = { if (it.endsWith("dark")) dark else light }
        PlanGate.run { gate = true; details = true; previewPosts = 20 }
    }

    @After fun tearDown() { HomeCache.clear(phone); SpaceFiles.erase(); Api.fake = null; Api.fakeBytes = null }

    private fun taken() { runBlocking { HomeCache.refreshLook(phone) }; repeat(100) { if (java.io.File(phone.filesDir, "backgrounds").list().orEmpty().none { !it.endsWith(".part") }) Thread.sleep(20) } }
    private fun wait(times: Int = 12) = repeat(times) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(20) }

    @Test fun onlyWhatIsWholeAndOnIsTaken() {
        val p = look().getJSONObject("pictures")
        fun of(vararg v: Pair<String, Any>) = BackLook.of(JSONObject(mapOf(*v)), p)
        assertNull(of("space_on" to false, "space_pic" to one).space); assertNull(of("space_on" to true, "space_pic" to "").space)
        assertNull(of("space_on" to true, "space_pic" to "c".repeat(20)).space); assertNull(of("space_on" to true, "space_pic" to "../../x").space)
        assertNull(of("you_on" to false, "you_pic" to one).youPic); assertEquals(WaterLook(), of("you_on" to true, "you_pic" to one).you)
        val s = of("space_on" to true, "space_pic" to one, "space_fade" to 90, "space_moves" to false).space!!
        assertEquals(PicLook(Uploaded(one, false, sha(light), sha(dark)), false, 0.4f), s)
        assertNull(BackLook.of(JSONObject().put("space_on", true).put("space_pic", one), JSONObject().put(one, JSONObject().put("kind", "page").put("light", known(light)).put("dark", known(dark)))).space)
    }

    @Test fun aFileThatIsNotTheRightOneIsNotKept() {
        backs = JSONObject().put("space_on", true).put("space_pic", one)
        Api.fakeBytes = { "<script>".toByteArray() }
        runBlocking { BackFiles.fetch(phone, Uploaded(one, false, sha(light), sha(dark)), false) }
        assertNull(BackFiles.file(phone, sha(light)))
        Api.fakeBytes = { light }
        runBlocking { BackFiles.fetch(phone, Uploaded(one, false, sha(light), sha(dark)), false) }
        assertNotNull(BackFiles.file(phone, sha(light))); asked.clear()
        runBlocking { BackFiles.fetch(phone, Uploaded(one, false, sha(light), sha(dark)), false) }
        assertTrue(asked.isEmpty()) // once is enough
        BackFiles.prepare(phone, BackLook(), false) // nobody sees it any more
        repeat(100) { if (BackFiles.file(phone, sha(light)) != null) Thread.sleep(20) }
        assertNull(BackFiles.file(phone, sha(light)))
    }

    private fun show(name: String, night: Boolean, at: Int, page: Int = 0) {
        val vm = AppViewModel(phone); com.folenzo.app.ui.DockFilter.community = page
        rule.setContent { FolenzoTheme(night) { androidx.compose.material3.Surface(color = Bg) { MainScreen(vm) } } }
        wait(15); vm.importText("Shop opening notes", "Shop opening notes\nPaint the shutter before the first week of January."); wait(15)
        taken(); vm.pendingPlace = at; wait(15); ShadowLooper.idleMainLooper(6, TimeUnit.SECONDS); wait(15)
        rule.onAllNodes(isRoot()).onFirst().captureRoboImage("build/screens/uploaded/$name.png")
    }
    private val everywhere get() = JSONObject().apply { for (p in listOf("you", "globe", "space")) { put("${p}_on", true); put("${p}_pic", one); put("${p}_fade", 40) } }

    @Test fun mySpace() { backs = everywhere; show("space-light", false, TAB_SPACE); assertEquals(1, asked.count { it.startsWith("/app/backgrounds/") }) }
    @Test fun mySpaceDark() { backs = everywhere; show("space-dark", true, TAB_SPACE) }
    @Test fun mySpaceOff() { backs = everywhere.put("space_on", false); show("space-off", false, TAB_SPACE) }
    @Test fun profile() { backs = everywhere; show("you-light", false, TAB_COMMUNITY) }
    @Test fun profileDark() { backs = everywhere; show("you-dark", true, TAB_COMMUNITY) }
    @Test fun community() { backs = everywhere; show("community-light", false, TAB_COMMUNITY, 1) }
    @Test fun profileHidden() { backs = everywhere.put("you_on", false); show("you-off", false, TAB_COMMUNITY) }
    /** The test phone has no player, so this only says that a page with a video opens. */
    @Test fun aVideoOpens() { kind = "moving"; backs = everywhere; show("space-video", false, TAB_SPACE) }
}
