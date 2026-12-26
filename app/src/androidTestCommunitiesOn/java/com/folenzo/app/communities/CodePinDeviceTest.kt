package com.folenzo.app.communities

import android.app.Application
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.view.Choreographer
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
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
import com.folenzo.app.ui.DockFilter
import com.folenzo.app.ui.MainActivity
import com.folenzo.app.ui.MainScreen
import com.folenzo.app.ui.PlanGate
import com.folenzo.app.ui.FolenzoTheme
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The code pin on Home, used with real touches on a real feed: it opens in place, keeps running, and never starts again. */
@RunWith(AndroidJUnit4::class)
class CodePinDeviceTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val phone = UiDevice.getInstance(ins)
    private lateinit var act: MainActivity
    private lateinit var scenario: ActivityScenario<MainActivity>

    private fun tool(name: String, back: String) = """<!doctype html><meta name=viewport content='width=device-width'><style>body{margin:0;padding:18px;background:$back;font:20px sans-serif}input{font-size:20px;width:170px;height:44px}button{height:48px;width:90px;font-size:18px}</style>
        <h2>$name</h2><input id=a type=text placeholder='Bill'> <button id=b onclick='n.textContent=+n.textContent+1'>Add</button> <b id=n>0</b>
        <input id=low type=text placeholder='At the bottom' style='position:fixed;left:18px;bottom:18px'>
        <script>window.me=Math.random();window.rs=0;window.mv=0;window.cx=0;addEventListener('resize',()=>rs++);if(${name == "Game"})addEventListener('touchmove',()=>mv++);addEventListener('touchcancel',()=>cx++)</script>"""
    private val codes = mapOf(
        "split" to tool("Bill", "#dcebdf"), "tip" to tool("Tips", "#fff3d6"),
        "game" to tool("Game", "#e8dff7"), "slow" to tool("Clock", "#dfe6f7"), "stuck" to "<body style='background:#eee'><h2>Stuck</h2><script>setTimeout(()=>{for(;;){}},1500)</script>",
    )
    private val note = "A quiet note about the evening.".toByteArray()
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    /** Two bands of colour, so the glass has something to be made from. */
    private val picture = ByteArrayOutputStream().also { out ->
        Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF6FA8DC.toInt()); android.graphics.Canvas(this).drawRect(0f, 320f, 480f, 640f, android.graphics.Paint().apply { color = 0xFFF2B38F.toInt() }) }.compress(Bitmap.CompressFormat.PNG, 100, out)
    }.toByteArray()
    private fun bytes(id: String) = if (id == "cover") picture else codes[id]?.toByteArray() ?: note
    private fun file(i: Int, name: String, mime: String) = JSONObject().put("index", i).put("name", name).put("mime", mime).put("size", 4000).put("pages", JSONObject.NULL).put("words", 0)
    private fun post(n: Int, id: String, by: String, vararg files: JSONObject) = JSONObject().put("id", id).put("community_id", "c$id").put("community_handle", by.lowercase().replace(" ", "."))
        .put("community_name", by).put("personal", true).put("title", files[0].getString("name")).put("description", "Something to try this evening.").put("kind", "file").put("mime", files[0].getString("mime")).put("size", 4000)
        .put("sha256", sha(bytes(id))).put("status", "ready").put("published_at", java.time.Instant.now().minusSeconds(900L + 600 * n).toString()).put("allow_saving", true).put("useful", 31).put("reposts", 8)
        .put("hashtags", JSONArray().put("technology").put("code")).put("matched", JSONArray()).put("files", JSONArray(files.toList()))
    private val posts = listOf("n1", "n2", "n3", "split", "tip", "n4", "slow", "stuck", "n5", "n6", "n7", "n8", "game", "n9", "n10").mapIndexed { i, id ->
        when (id) {
            "split" -> post(i, id, "Kabir Sethi", file(0, "Split the bill", "text/html"), file(1, "How it works", "text/plain")).put("has_cover", true)
            "tip" -> post(i, id, "Zoya Khan", file(0, "Tip counter", "text/html"))
            "game" -> post(i, id, "Meera Iyer", file(0, "Flying bird", "text/html"))
            "slow" -> post(i, id, "Dominic Hale", file(0, "Slow clock", "text/html"))
            "stuck" -> post(i, id, "Farhan Ali", file(0, "Stuck page", "text/html"))
            else -> post(i, id, "Ananya Rao", file(0, "Evening note ${id.drop(1)}", "text/plain"))
        }
    }

    // ---- hands and eyes

    private fun say(what: String, v: Any?) { Log.i("DEVICESHOT", "# $what: $v") }
    private fun shot(name: String, picture: Bitmap? = ins.uiAutomation.takeScreenshot()) {
        val b = picture ?: return
        val s = Bitmap.createScaledBitmap(b, 360 * b.width / minOf(b.width, b.height), 360 * b.height / minOf(b.width, b.height), true)
        val out = ByteArrayOutputStream().also { s.compress(Bitmap.CompressFormat.JPEG, 70, it) }.toByteArray()
        Base64.encodeToString(out, Base64.NO_WRAP).chunked(3000).forEachIndexed { i, p -> Log.i("DEVICESHOT", "pin-$name $i $p") }
    }
    private fun webs(v: View): List<WebView> = if (v is WebView) listOf(v) else (v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { webs(g.getChildAt(it)) } }.orEmpty()
    private fun <T> ui(f: () -> T): T { var r: T? = null; ins.runOnMainSync { r = f() }; @Suppress("UNCHECKED_CAST") return r as T }
    private fun running() = ui { webs(act.window.decorView).size }
    private fun js(code: String): String {
        val done = CountDownLatch(1); var out = "no page"
        ins.runOnMainSync { webs(act.window.decorView).lastOrNull()?.evaluateJavascript(code) { out = it; done.countDown() } ?: done.countDown() }
        done.await(5, TimeUnit.SECONDS); return out.trim('"')
    }
    private fun until(what: String, seconds: Int = 25, done: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + seconds * 1000
        while (!done()) { if (SystemClock.uptimeMillis() > end) { shot("failed"); error("waited $seconds seconds for: $what") }; Thread.sleep(120) }
    }
    private fun touch(kind: Int, x: Float, y: Float, down: Long) {
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), kind, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        ins.uiAutomation.injectInputEvent(e, true); e.recycle()
    }
    private fun tap(x: Float, y: Float) { val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, x, y, d); Thread.sleep(50); touch(MotionEvent.ACTION_UP, x, y, d) }
    private fun swipe(x: Float, from: Float, to: Float) {
        val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, x, from, d)
        for (i in 1..20) { Thread.sleep(12); touch(MotionEvent.ACTION_MOVE, x, from + (to - from) * i / 20, d) }
        Thread.sleep(120); touch(MotionEvent.ACTION_UP, x, to, d); Thread.sleep(500)
    }
    /** The phone's own copy of the screen's words falls behind a moving list, so it is thrown away before each look. */
    private fun fresh() { if (android.os.Build.VERSION.SDK_INT >= 34) ins.uiAutomation.clearCache() }
    private fun text(t: String): UiObject2? = fresh().let { phone.findObject(By.text(t)) }
    private fun button(d: String): UiObject2? = fresh().let { phone.findObject(By.desc(d)) }
    private fun press(d: String) { until("the button $d") { button(d) != null }; val c = button(d)!!.visibleCenter; tap(c.x.toFloat(), c.y.toFloat()); Thread.sleep(900) }
    private fun tapNow(d: String) { until("the button $d") { button(d) != null }; val c = button(d)!!.visibleCenter; tap(c.x.toFloat(), c.y.toFloat()) }
    /** Pictures on the way, to see that nothing overlaps while the curtain moves. */
    private fun film(name: String) {
        val on = (1..5).mapNotNull { ins.uiAutomation.takeScreenshot().also { Thread.sleep(40) } }
        on.forEachIndexed { i, b -> shot("$name-$i", b) }; Thread.sleep(700)
    }
    private fun y(t: String) = text(t)?.visibleBounds?.centerY()
    /** Touches a part of the page, where it is on the screen. */
    private fun tapIn(id: String) { val (x, y) = at(id); tap(x, y); Thread.sleep(400) }
    private fun at(id: String): Pair<Float, Float> {
        val r = js("(()=>{const r=document.getElementById('$id').getBoundingClientRect();return (r.left+r.width/2)+','+(r.top+r.height/2)})()").split(',').map { it.toFloat() }
        val p = IntArray(2); val d = act.resources.displayMetrics.density
        ui { webs(act.window.decorView).last().getLocationOnScreen(p) }
        return p[0] + r[0] * d to p[1] + r[1] * d
    }
    private fun state() = js("[me,a.value,n.textContent,rs,innerWidth+'x'+innerHeight].join(' ')")
    private val wide get() = phone.displayWidth.toFloat()
    /** Just inside the right end of a card; the hashtags stand beside it. */
    private val edge get() = wide - 42 * act.resources.displayMetrics.density
    private val high get() = phone.displayHeight.toFloat()

    /** Scrolls Home, as a thumb does, until the name stands in the middle of the screen. */
    private fun find(t: String) {
        repeat(26) {
            Thread.sleep(250); val y = y(t)
            if (y != null && y > high * 0.2f && y < high * 0.7f) return
            if (y != null && y <= high * 0.2f) swipe(wide / 2, high * 0.4f, high * 0.6f) else swipe(wide * 0.5f, high * 0.7f, high * 0.52f)
        }
        shot("failed"); error("$t isn't on Home")
    }
    /** Taps the row far from the name: the whole row is the button. */
    private fun open(t: String) { tap(edge, y(t)!!.toFloat()); until("$t runs") { js("typeof me") == "number" && button("Close $t") != null }; Thread.sleep(900) }
    private fun frames(name: String, f: () -> Unit) {
        val gaps = mutableListOf<Long>(); var last = 0L; var on = true
        ins.runOnMainSync { Choreographer.getInstance().postFrameCallback(object : Choreographer.FrameCallback { override fun doFrame(t: Long) { if (last != 0L) gaps += (t - last) / 1_000_000; last = t; if (on) Choreographer.getInstance().postFrameCallback(this) } }) }
        f(); Thread.sleep(300); ins.runOnMainSync { on = false }
        say("$name frames", "${gaps.size}, longest gap ${gaps.maxOrNull()} ms, over 34 ms: ${gaps.count { it > 34 }}")
    }

    @Before fun setUp() {
        Configurator.getInstance().waitForIdleTimeout = 0; Configurator.getInstance().waitForSelectorTimeout = 0
        val app = ApplicationProvider.getApplicationContext<Application>()
        Api.fakeBytes = { url -> val id = url.substringAfterLast('/'); if (id == "slow") Thread.sleep(12_000); bytes(id) }
        Api.fake = { method, path, _ ->
            val id = path.removePrefix("/publications/").substringBefore('/')
            when {
                path.startsWith("/app/look") -> JSONObject().put("home", JSONObject()).put("plan", JSONObject().put("premium_gate", true).put("details", true).put("community", true).put("preview_posts", 20))
                path.startsWith("/posts") -> JSONObject().put("items", JSONArray(posts))
                path.endsWith("file=1") -> JSONObject().put("kind", "file").put("url", "https://x/note").put("sha256", sha(note)).put("mime", "text/plain").put("title", "How it works")
                path.startsWith("/publications/") && "/download" in path -> JSONObject().put("kind", "file").put("url", "https://x/$id").put("sha256", sha(bytes(id)))
                path.endsWith("/cover") -> JSONObject().put("url", "https://x/cover")
                path.startsWith("/people/") -> JSONObject().put("username", path.removePrefix("/people/").substringBefore('/')).put("name", "x").put("bio", "Small tools.").put("you_follow", method == "PUT")
                else -> JSONObject()
            }
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { a ->
            act = a
            Folenzo.verified.value = true; HomeCache.clear(app); FileBytes.clear(); SpaceFiles.init(app); SpaceFiles.use("me")
            PlanGate.run { gate = true; details = true; previewPosts = 20 }
            val vm = AppViewModel(app)
            a.setContent { FolenzoTheme(false) { Surface(color = Bg) { MainScreen(vm) } } }
        }
        until("Home") { phone.findObject(By.textStartsWith("Evening note")) != null }
    }

    @After fun tearDown() {
        phone.setOrientationNatural(); phone.unfreezeRotation()
        scenario.close(); Api.fake = null; Api.fakeBytes = null; DockFilter.covered = false
    }

    @Test fun opensInPlaceFillsAndClosesWithoutStartingAgain() {
        find("Split the bill"); shot("1-closed")
        assertEquals("nothing runs before a tap", 0, running())
        val was = y("Split the bill")!!
        frames("open") { open("Split the bill") }
        shot("2-open"); say("row moved", "$was -> ${y("Split the bill")}")
        val first = state(); say("open", first)

        tapIn("a"); Thread.sleep(900); ins.sendStringSync("27"); Thread.sleep(400); shot("3-typing")
        phone.pressBack(); Thread.sleep(900) // Android's own: the keyboard goes first
        tapIn("b"); val typed = state(); say("typed and tapped", typed)
        assertTrue(typed, " 27 1 0 " in typed && typed.startsWith(first.substringBefore(' ')))

        frames("fill") { press("Full screen") }; shot("4-full"); assertEquals(typed, state())
        assertTrue("the pill is away", DockFilter.covered)
        tapIn("low"); Thread.sleep(1500); ins.sendStringSync("tip"); Thread.sleep(400); shot("5-keyboard-full")
        assertEquals("tip", js("low.value")); val (_, lowY) = at("low"); say("low field", "$lowY of $high")
        phone.pressBack(); Thread.sleep(900); assertEquals(typed, state())
        phone.pressBack(); Thread.sleep(900); shot("6-back-on-home")
        assertTrue("Back goes to the card", button("Full screen") != null); assertEquals(typed, state())

        val here = y("Split the bill")
        val mid = here!! + 200 * act.resources.displayMetrics.density
        swipe(wide / 2, mid, mid - 300); assertTrue("a swipe on the code moves Home", (y("Split the bill") ?: 0) < here - 60); assertEquals(typed, state())
        repeat(4) { swipe(wide / 2, y("Split the bill")?.takeIf { it > high * 0.3f }?.toFloat() ?: (high * 0.85f), high * 0.12f) }; shot("7-scrolled-past")
        assertNull(text("Split the bill")); assertEquals("still kept", typed, state())
        repeat(16) { Thread.sleep(250); if ((y("Split the bill") ?: 0) < high * 0.2f) swipe(wide / 2, high * 0.62f, high * 0.85f) }
        assertEquals("the same after scrolling away and back", typed, state()); shot("8-back-after-scroll")

        frames("close") { press("Close Split the bill") }; shot("9-closed-again"); assertTrue(button("Full screen") == null)
        frames("open again") { open("Split the bill") }; assertEquals("it waited as it was left", typed, state())
        phone.pressBack(); Thread.sleep(900); assertNull("Back closes it", button("Full screen")); assertTrue(text("Split the bill") != null)
    }

    @Test fun aSecondPinClosesTheFirst() {
        find("Split the bill"); open("Split the bill"); val first = js("me")
        for (i in 1..6) { if ((y("Tip counter") ?: 9999) < high * 0.8f) break; swipe(wide * 0.4f, (y("Split the bill") ?: (high * 0.85f).toInt()).toFloat(), high * 0.12f); Thread.sleep(300) }
        until("the second in sight") { y("Tip counter") != null }; shot("20-second-below"); tap(edge, y("Tip counter")!!.toFloat())
        until("the second") { button("Close Tip counter") != null }; Thread.sleep(2500); shot("21-second-open")
        assertNull(button("Close Split the bill")); assertEquals("only one runs", 1, running()); assertNotEquals(first, js("me"))
        // This one has no use for a swipe, so Home scrolls also when the finger starts on it.
        val before = y("Tip counter")!!; val mid = before + 200 * act.resources.displayMetrics.density; swipe(wide / 2, mid, mid - 200)
        say("a swipe on a plain page moved Home", "$before -> ${y("Tip counter")}"); assertTrue(y("Tip counter")!! < before - 60)
        press("Full screen"); shot("22-second-full"); tapNow("Close Tip counter"); film("23-closing-from-full")
        tap(edge, y("Tip counter")!!.toFloat()); film("25-opening"); until("open again") { button("Close Tip counter") != null }; tapNow("Close Tip counter"); film("26-closing"); shot("27-closed")
        assertNull(button("Full screen")); assertTrue(!DockFilter.covered)
        repeat(3) { tap(edge, y("Tip counter")!!.toFloat()); Thread.sleep(120) }; Thread.sleep(1500); say("after three quick taps", "${button("Close Tip counter") != null}"); shot("24-quick-taps")
    }

    @Test fun codeThatUsesSwipesOpensFullAndNeverHoldsHome() {
        find("Flying bird"); tap(edge, y("Flying bird")!!.toFloat())
        until("the full screen") { button("Back to Home") != null }; Thread.sleep(900); shot("60-game-full")
        swipe(wide / 2, high * 0.7f, high * 0.4f); say("game touches", js("mv+' moves, '+cx+' cut off'"))
        assertTrue("the swipe is the game's", js("mv").toInt() > 5); assertEquals("0", js("cx"))
        phone.pressBack(); Thread.sleep(900); assertTrue(button("Full screen") != null); shot("61-game-small")
        val here = y("Flying bird")!!; val mid = here + 200 * act.resources.displayMetrics.density
        swipe(wide / 2, mid, mid - 300); assertTrue("on Home the swipe moves the feed", (y("Flying bird") ?: 0) < here - 60)
    }

    @Test fun turningThePhoneKeepsIt() {
        find("Split the bill"); open("Split the bill"); js("a.value='27'"); val me = js("me")
        phone.setOrientationLeft(); Thread.sleep(2500); shot("30-turned"); assertEquals(me, js("me")); assertEquals("27", js("a.value")); say("turned", state())
        press("Full screen"); shot("31-turned-full")
        phone.setOrientationNatural(); Thread.sleep(2500); shot("32-turned-back-full"); assertEquals(me, js("me")); assertEquals("27", js("a.value")); say("turned back", state())
        phone.pressBack(); Thread.sleep(900); shot("33-turned-back-open"); press("Close Split the bill")
        assertNull(button("Full screen"))
    }

    @Test fun aSlowAndABrokenPin() {
        find("Slow clock"); tap(edge, y("Slow clock")!!.toFloat()); val since = SystemClock.uptimeMillis(); Thread.sleep(900)
        val early = button("Full screen")?.visibleBounds?.toString(); val asked = SystemClock.uptimeMillis() - since; shot("40-slow-waiting"); say("full screen button while waiting", early)
        // A busy simulator may need longer for the question than the code needs to come.
        if (asked < 10_000) assertNull("the curtain waits for the code", early)
        until("the slow one") { button("Close Slow clock") != null && js("typeof me") == "number" }; Thread.sleep(900); shot("41-slow-open")
        assertEquals("it has drawn itself before the curtain opens", true, js("document.readyState") == "complete")
        press("Close Slow clock")
        find("Stuck page"); tap(edge, y("Stuck page")!!.toFloat())
        until("the broken one is stopped", 40) { fresh().let { phone }.findObject(By.textContains("stopped responding")) != null || fresh().let { phone }.findObject(By.textContains("crashed")) != null }; Thread.sleep(600); shot("42-stuck")
        press("Close Stuck page"); shot("43-stuck-closed"); assertNull(button("Close Stuck page")); assertTrue(text("Stuck page") != null)
        swipe(wide / 2, high * 0.7f, high * 0.4f); shot("44-home-still-scrolls")
    }

    @Test fun fullScreenHasTheMakerAndTheOtherFiles() {
        find("Split the bill"); open("Split the bill"); press("Full screen")
        until("Subscribe") { text("Subscribe") != null }; assertTrue(text("How it works") != null)
        val c = text("How it works")!!.visibleCenter; tap(c.x.toFloat(), c.y.toFloat()); Thread.sleep(2500); shot("50-other-file")
        phone.pressBack(); Thread.sleep(1200); assertTrue("back on the full screen", button("Back to Home") != null)
        ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); Thread.sleep(900); assertTrue(button("Full screen") != null)
    }
}
