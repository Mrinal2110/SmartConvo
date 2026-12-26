package com.folenzo.app.communities

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.FolenzoTheme
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * User A posted a health tracker, user B bookmarked it and uses it from My Space. The script closes folenzo completely between
 * the two tests, so what the second one finds can only come from the phone's own storage. They run only from that script.
 */
@RunWith(AndroidJUnit4::class)
class RestartDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var open by mutableStateOf(false)
    private val tracker = """<!doctype html><meta name=viewport content='width=device-width'><h2>Health tracker</h2><input id=w type=number><button id=add>Add</button><p id=t></p>
        <script>let days=JSON.parse(localStorage.getItem('days')||'[]');const show=()=>t.textContent=days.length+' days: '+days.join(', ');
        add.onclick=()=>{days.push(+w.value);localStorage.setItem('days',JSON.stringify(days));show()};show()</script>""".toByteArray()
    private val post = JSONObject().put("id", "health").put("community_id", "a").put("community_handle", "user.a").put("community_name", "User A").put("personal", true).put("title", "Health tracker")
        .put("kind", "file").put("mime", "text/html").put("size", tracker.size).put("status", "ready").put("allow_saving", true)
        .put("sha256", MessageDigest.getInstance("SHA-256").digest(tracker).joinToString("") { "%02x".format(it) })
        .put("files", JSONArray().put(JSONObject().put("index", 0).put("name", "Health tracker").put("mime", "text/html").put("size", tracker.size)))

    private fun until(what: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 30_000
        while (!done()) { check(System.currentTimeMillis() < end) { "waited 30 seconds for: $what, the page says ${js("document.body.innerText")}" }; rule.mainClock.advanceTimeBy(160); Thread.sleep(100) }
    }
    private fun web(v: View): WebView? = v as? WebView ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { web(g.getChildAt(it)) } }
    private fun js(code: String): String {
        val done = CountDownLatch(1); var out = ""
        rule.runOnUiThread { web(rule.activity.window.decorView)?.evaluateJavascript(code) { out = it; done.countDown() } ?: done.countDown() }
        done.await(5, TimeUnit.SECONDS); return out.trim('"')
    }
    private fun signIn(who: String) = rule.runOnUiThread { Saves.use(who); SpaceFiles.use(who); AppData.use(who) }
    private fun bookmark() = rule.runOnUiThread {
        val p = Api.postsOf(JSONObject().put("items", JSONArray().put(post)).toString()).items.first().first
        if (!Saves.has("health", 0)) Saves.toggle(p, p.files[0])
    }
    private fun openIt() { rule.runOnUiThread { open = true }; until("the tracker") { "days:" in js("t.textContent") } }
    private fun closeIt() { rule.runOnUiThread { open = false }; until("it to close") { js("1") == "" } }
    private fun add(n: Int) { js("w.value=$n;add.click()") }

    private fun online() {
        Api.fakeBytes = { tracker }
        Api.fake = { _, path, _ ->
            when {
                path == "/me/saves" -> throw IOException("not now") // the phone's own list counts
                "/supplies" in path -> throw ApiError(404, "none")
                "/download" in path -> JSONObject().put("kind", "file").put("url", "https://x/health").put("sha256", post.getString("sha256")).put("mime", "text/html").put("title", "Health tracker")
                path == "/publications/health" -> JSONObject().put("publication", post)
                else -> JSONObject()
            }
        }
    }

    @Before fun setUp() {
        assumeTrue("only from the script", InstrumentationRegistry.getArguments().getString("restart") == "yes")
        rule.runOnUiThread { Saves.init(app); SpaceFiles.init(app); AppData.init(app) }
        lateinit var host: CommunitiesHost
        rule.runOnUiThread { host = CommunitiesHost(AppViewModel(app), {}) }
        rule.setContent { FolenzoTheme(false) { if (open) SpaceFilePage(host, "health|0") } }
    }
    @After fun tearDown() { Api.fake = null; Api.fakeBytes = null }

    @Test fun userBTypesInUserAsTracker() {
        online(); signIn("user-b"); bookmark()
        openIt(); assertEquals("0 days:", js("t.textContent").trim())
        add(72); add(71); assertEquals("2 days: 72, 71", js("t.textContent"))
        closeIt(); openIt(); assertEquals("2 days: 72, 71", js("t.textContent"))
        add(70); closeIt(); Thread.sleep(2_000)
    }

    /** folenzo was closed completely, and there is no internet. */
    @Test fun afterARestartItIsStillThere() {
        Api.fake = { _, _, _ -> throw IOException("no internet") }
        signIn("user-b"); openIt()
        assertEquals("3 days: 72, 71, 70", js("t.textContent"))
        add(69); assertEquals("4 days: 72, 71, 70, 69", js("t.textContent")); closeIt()
        // User A opens the same tracker on this phone and has none of it.
        online(); signIn("user-a"); bookmark(); openIt(); assertEquals("0 days:", js("t.textContent").trim()); closeIt()
        signIn("user-b"); openIt(); assertEquals("4 days: 72, 71, 70, 69", js("t.textContent"))
    }
}
