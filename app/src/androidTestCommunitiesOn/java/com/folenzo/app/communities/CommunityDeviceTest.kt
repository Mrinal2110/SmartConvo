package com.folenzo.app.communities

import android.app.Application
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.compose.material3.Surface
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.MainActivity
import com.folenzo.app.ui.MainScreen
import com.folenzo.app.ui.PlanGate
import com.folenzo.app.ui.FolenzoTheme
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Community used with real touches: the ruler against the phone's own back swipe, You and Subs, and a comment on a paragraph. */
@RunWith(AndroidJUnit4::class)
class CommunityDeviceTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val phone = UiDevice.getInstance(ins)
    private lateinit var scenario: ActivityScenario<MainActivity>
    private val text = "Bread needs flour, water, salt and time.\n\nMix 500 grams of flour with 350 grams of water. Cover it and leave it overnight.\n\nIn the morning, fold it three times and let it rise for an hour."
    private val sent = mutableListOf<JSONObject>()
    private val asked = mutableListOf<String>()

    private fun post(i: Int, words: Boolean = false) = JSONObject().put("id", "w$i").put("community_id", "me").put("community_handle", "arvind").put("community_name", "Arvind Bhaskar").put("personal", true)
        .put("title", if (words) "Baking bread at home" else "Piece of work $i").put("kind", if (words) "text" else "file").put("mime", if (words) "text/plain" else "text/html").put("size", 400).put("status", "ready")
        .put("published_at", java.time.Instant.now().minusSeconds(86400L * i).toString()).put("hashtags", JSONArray().put(if (i % 2 == 0) "code" else "recipes"))
        .put("sha256", MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) })
    private fun talk(id: String, says: String, to: String?) = JSONObject().put("id", id).put("passage", "b2").put("text", says).put("name", "x").put("username", "meera").put("mine", false).put("reply_to", to ?: JSONObject.NULL).put("created_at", "2026-12-20T05:00:00+00:00")
    private fun tag(t: String, seen: Int) = JSONObject().put("tag", t).put("posts", 6).put("seen", seen).put("opened", seen / 4).put("useful", seen / 20).put("subscribers", seen / 30).put("comments", 4).put("bookmarks", 5).put("week", 3)
        .put("weeks", JSONObject().put("seen", JSONArray().put(seen / 5).put(seen / 6)))

    private fun shot(name: String) {
        val b = ins.uiAutomation.takeScreenshot() ?: return
        val s = Bitmap.createScaledBitmap(b, 360 * b.width / minOf(b.width, b.height), 360 * b.height / minOf(b.width, b.height), true)
        val out = ByteArrayOutputStream().also { s.compress(Bitmap.CompressFormat.JPEG, 70, it) }.toByteArray()
        Base64.encodeToString(out, Base64.NO_WRAP).chunked(3000).forEachIndexed { i, p -> Log.i("DEVICESHOT", "com-$name $i $p") }
    }
    private fun fresh() { if (android.os.Build.VERSION.SDK_INT >= 34) ins.uiAutomation.clearCache() }
    private fun text(t: String): UiObject2? = fresh().let { phone.findObject(By.textContains(t)) }
    private fun button(d: String): UiObject2? = fresh().let { phone.findObject(By.descContains(d)) }
    private fun until(what: String, seconds: Int = 25, done: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + seconds * 1000
        while (!done()) { if (SystemClock.uptimeMillis() > end) { shot("failed"); error("waited $seconds seconds for: $what") }; Thread.sleep(120) }
    }
    private fun touch(kind: Int, x: Float, y: Float, down: Long) {
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), kind, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        ins.uiAutomation.injectInputEvent(e, true); e.recycle()
    }
    private fun tap(o: UiObject2) { val c = o.visibleCenter; val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, c.x.toFloat(), c.y.toFloat(), d); Thread.sleep(50); touch(MotionEvent.ACTION_UP, c.x.toFloat(), c.y.toFloat(), d); Thread.sleep(900) }
    private fun drag(x0: Float, y0: Float, x1: Float, y1: Float) {
        val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, x0, y0, d)
        for (i in 1..24) { Thread.sleep(12); touch(MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 24, y0 + (y1 - y0) * i / 24, d) }
        Thread.sleep(100); touch(MotionEvent.ACTION_UP, x1, y1, d); Thread.sleep(900)
    }

    @Before fun setUp() {
        Configurator.getInstance().waitForIdleTimeout = 0; Configurator.getInstance().waitForSelectorTimeout = 0
        // The phone's back swipe starts at the edge the ruler stands on, so it is on here.
        phone.executeShellCommand("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural"); Thread.sleep(2500)
        val app = ApplicationProvider.getApplicationContext<Application>()
        val sha = post(1).getString("sha256")
        Api.fake = { method, path, body ->
            synchronized(asked) { asked += "$method $path" }
            when {
                path.startsWith("/app/look") -> JSONObject().put("home", JSONObject()).put("plan", JSONObject().put("premium_gate", true).put("details", true).put("community", true).put("preview_posts", 20))
                path.startsWith("/me/numbers/posts") -> JSONObject().put("items", JSONArray((1..14).map { i -> post(i, i == 1).put("numbers", JSONObject().put("seen", 90).put("opened", 30).put("subscribers", 4)) }))
                path.startsWith("/me/numbers") -> JSONObject().put("subscribers", 84).put("week", 24).put("updated_at", "2026-12-24T05:00:00+00:00").put("hashtags", JSONArray().put(tag("code", 1325)).put(tag("recipes", 700)).put(tag("exams", 300)))
                path == "/me/profile" -> JSONObject().put("name", "Arvind Bhaskar").put("username", "arvind").put("place", "Hyderabad")
                path.startsWith("/me/publications") -> JSONObject().put("items", JSONArray((1..14).map { i -> post(i, i == 1) }))
                path.startsWith("/me/subs") -> JSONObject().put("items", JSONArray().put(JSONObject().put("kind", "person").put("person", JSONObject().put("username", "kabir").put("name", "Kabir Sethi")).put("last", post(2))))
                path == "/publications/w1" -> JSONObject().put("publication", post(1, true))
                path.endsWith("/download") -> JSONObject().put("kind", "text").put("text", text).put("sha256", sha)
                path.endsWith("/passages") -> JSONObject().put("passages", JSONObject().put("b2", JSONObject().put("discussions", 2)))
                "/discussions" in path && method == "POST" -> { sent += body!!; JSONObject().put("discussion", talk("n1", body.getString("text"), body.optString("reply_to").ifBlank { null }).put("mine", true)) }
                "/discussions" in path -> JSONObject().put("items", JSONArray().put(talk("t1", "Does this work with atta?", null)).put(talk("t2", "It worked. Denser, but good.", "t1")))
                else -> JSONObject()
            }
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { a ->
            Folenzo.verified.value = true; HomeCache.clear(app); SpaceFiles.init(app); SpaceFiles.use("me")
            PlanGate.run { gate = true; details = true; previewPosts = 20 }
            val vm = AppViewModel(app)
            a.setContent { FolenzoTheme(false) { Surface(color = Bg) { MainScreen(vm) } } }
        }
        until("the bar at the bottom") { button("Community") != null }
        tap(button("Community")!!); until("You") { text("Arvind Bhaskar") != null && text("84") != null }
    }
    @After fun tearDown() {
        scenario.close(); Api.fake = null; You.clear()
        phone.executeShellCommand("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton"); Thread.sleep(1500)
    }

    /** Community's place in the bar: a tap changes between You and Subs, a flick goes one way, and it stays where it was left. */
    @Test fun communitysPlaceInTheBarHoldsYouAndSubs() {
        val wide = phone.displayWidth.toFloat(); val high = phone.displayHeight.toFloat()
        shot("1-you")
        tap(button("Community")!!); until("Subs") { text("Kabir Sethi") != null }; shot("2-subs")
        fun at() = button("Community")!!.visibleBounds
        at().let { drag(it.exactCenterX(), it.exactCenterY() - 10, it.exactCenterX(), it.exactCenterY() + 90) }; until("a flick down goes to You") { text("Only you see how they came") != null }; shot("3-you-again")
        at().let { drag(it.exactCenterX(), it.exactCenterY() + 10, it.exactCenterX(), it.exactCenterY() - 90) }; until("a flick up goes to Subs") { text("Kabir Sethi") != null }
        // Sideways on the page changes the place in the bar; Community stays on Subs.
        drag(wide * 0.2f, high * 0.6f, wide * 0.85f, high * 0.6f); until("Home") { text("+ New") == null }; shot("5-home")
        tap(button("Community")!!); until("Subs again") { text("Kabir Sethi") != null }
    }

    @Test fun theCircleSlidesAndAParagraphIsAnswered() {
        val circle = button("Choose what the circle shows")!!.visibleBounds
        drag(circle.right - 20f, circle.exactCenterY(), circle.left + 20f, circle.exactCenterY()); until("the next hashtag") { button("#Recipes: seen") != null }; shot("6-circle")
        val wide = phone.displayWidth.toFloat(); val high = phone.displayHeight.toFloat()
        fun row() = fresh().let { phone.findObject(By.text("Baking bread at home")) }?.takeIf { it.visibleCenter.y in (high * 0.2f).toInt()..(high * 0.8f).toInt() }
        repeat(8) { if (row() == null) drag(wide * 0.4f, high * 0.7f, wide * 0.4f, high * 0.5f) }
        tap(row() ?: error("the post isn't among Your posts")); until("the article") { text("Tap any paragraph") != null && text("Mix 500 grams") != null }; shot("7-article")
        tap(text("Mix 500 grams")!!); until("its comments") { text("Does this work with atta?") != null }; shot("8-comments")
        tap(text("Reply")!!); until("who is answered") { text("Replying to @meera") != null }; Thread.sleep(1200); shot("9-keyboard")
        ins.sendStringSync("yes"); Thread.sleep(500); tap(button("Send")!!); until("it is sent") { sent.isNotEmpty() }; Thread.sleep(700); shot("10-sent")
        assertTrue(sent[0].getString("passage") == "b2" && sent[0].getString("reply_to") == "t1")
    }
}
