package com.folenzo.app.communities

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.folenzo.app.ui.FolenzoTheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** An app in My Space, in a real web viewer: what is typed is there again after closing, and another app never sees it. */
@RunWith(AndroidJUnit4::class)
class AppMemoryDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var file by mutableStateOf<OpenedFile?>(null)
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var one: SpaceFile
    private lateinit var two: SpaceFile
    private val list = "<meta name=viewport content='width=device-width'><p id=t></p><script>t.textContent='list: '+(localStorage.getItem('list')||'empty')</script>".toByteArray()

    private fun until(what: String, seconds: Int = 30, done: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000
        while (!done()) { check(System.currentTimeMillis() < end) { "waited $seconds seconds for: $what" }; rule.mainClock.advanceTimeBy(160); Thread.sleep(100) }
    }
    private fun web(v: View): WebView? = v as? WebView ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { web(g.getChildAt(it)) } }
    private fun js(code: String): String {
        val done = CountDownLatch(1); var out = ""
        rule.runOnUiThread { web(rule.activity.window.decorView)?.evaluateJavascript(code) { out = it; done.countDown() } ?: done.countDown() }
        done.await(5, TimeUnit.SECONDS); return out.trim('"')
    }

    private fun show() = rule.setContent {
        FolenzoTheme(false) {
            val context = LocalContext.current; val density = LocalDensity.current; val measurer = rememberTextMeasurer()
            file?.let { f ->
                LaunchedEffect(f) { f.open(context, measurer, density) { SpaceFiles.read(f.key)!! } }
                Box(Modifier.fillMaxSize()) { FileStage(f, 1f, 360.dp, 640.dp, "App") }
            }
        }
    }
    private fun open(f: SpaceFile) { rule.runOnUiThread { file = OpenedFile(f.id, f.ending, f.id) }; until("the page") { js("typeof t") == "object" } }
    private fun close() { rule.runOnUiThread { file?.close(); file = null }; until("the page to go") { js("1") == "" } }

    @Before fun setUp() {
        rule.runOnUiThread { SpaceFiles.init(app); SpaceFiles.use("memory-test"); AppData.init(app); AppData.use("memory-test") }
        runBlocking { withContext(Dispatchers.Main) {
            one = SpaceFiles.add("Groceries", "text/html", list); two = SpaceFiles.add("Other", "text/html", list)
        } }
        show()
    }
    @After fun tearDown() { rule.runOnUiThread { file?.close(); AppData.erase(); SpaceFiles.erase() } }

    @Test fun itRemembersAndTheOtherAppSeesNothing() {
        open(one); assertEquals("list: empty", js("t.textContent"))
        // Closed in the same moment: the last words are still heard.
        js("localStorage.setItem('list','milk')"); close()
        open(two); assertEquals("list: empty", js("t.textContent")); js("localStorage.setItem('list','not yours')"); close()
        open(one); assertEquals("list: milk", js("t.textContent"))
    }

    @Test fun startingThePageAgainKeepsTheLastChange() {
        open(one)
        js("localStorage.setItem('list','eggs');location.reload()")
        until("the page again") { js("t.textContent") == "list: eggs" }
        js("localStorage.clear();location.reload()")
        until("the empty page") { js("t.textContent") == "list: empty" }
    }

    @Test fun anotherPersonFindsNothing() {
        open(one); js("localStorage.setItem('list','milk')"); close()
        rule.runOnUiThread { AppData.use("somebody-else") }
        open(one); assertEquals("list: empty", js("t.textContent")); close()
        rule.runOnUiThread { AppData.use("memory-test") }
        open(one); assertEquals("list: milk", js("t.textContent"))
    }
}
