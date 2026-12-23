package app.smartconvo.communities

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.smartconvo.ui.SmartConvoTheme
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What only a real web viewer and Android's own process walls can show: somebody's code runs, and stays in its box. */
@RunWith(AndroidJUnit4::class)
class SealedDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var grown by mutableFloatStateOf(0f)
    private var attempt by mutableStateOf<String?>(null)

    /** Under this rule the screen changes only when its clock is moved, so waiting moves it. */
    private fun until(what: String, seconds: Int = 20, done: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000
        while (!done()) { check(System.currentTimeMillis() < end) { "waited $seconds seconds for: $what" }; rule.mainClock.advanceTimeBy(160); Thread.sleep(150) }
    }

    private fun web(v: View): WebView? = v as? WebView ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { web(g.getChildAt(it)) } }

    private fun js(code: String): String {
        val done = CountDownLatch(1); var out = ""
        rule.runOnUiThread { web(rule.activity.window.decorView)?.evaluateJavascript(code) { out = it; done.countDown() } ?: done.countDown() }
        done.await(5, TimeUnit.SECONDS)
        return out
    }

    /** A small picture of the screen, as text in the log: files are hard to fetch from a test phone. */
    private fun shot(name: String, picture: Bitmap? = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()) {
        val b = picture ?: return
        val small = Bitmap.createScaledBitmap(b, 240, 240 * b.height / b.width, true)
        val bytes = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 60, it) }.toByteArray()
        android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("DEVICESHOT", "$name $i $part") }
    }

    private fun open(ending: String, data: ByteArray): OpenedFile {
        val file = OpenedFile("k", ending) { attempt = it }
        rule.setContent {
            SmartConvoTheme(false) {
                val context = LocalContext.current; val density = LocalDensity.current; val measurer = rememberTextMeasurer()
                LaunchedEffect(file) { file.open(context, measurer, density) { data } }
                Box(Modifier.fillMaxSize()) { FileStage(file, grown, 360.dp, 640.dp, "Sample") }
            }
        }
        until("the file to open", 40) { file.shown != null || file.problem != null }
        return file
    }

    @Test fun aWebPageWorksSmallAndBig() {
        val f = open("html", "<meta name=viewport content='width=device-width'><body style='background:#dcebdf;font-size:40px'><b id=n>0</b><button onclick='n.textContent=+n.textContent+1'>One more</button>".toByteArray())
        assertEquals(null, f.problem)
        until("the page") { js("n.textContent") == "\"0\"" }
        js("document.querySelector('button').click()"); shot("page-small")
        rule.runOnUiThread { grown = 1f }; rule.mainClock.advanceTimeBy(160); Thread.sleep(700); shot("page-big")
        assertEquals("it keeps its place when it grows", "\"1\"", js("n.textContent"))
    }

    @Test fun pythonRuns() {
        val f = open("py", "for i in range(3):\n    print('lamp', i + 1)\n".toByteArray())
        val errors = mutableListOf<String>()
        f.onCodeError = { errors += it }
        fun says() = js("document.title+' | '+document.querySelector('pre').textContent")
        runCatching { until("Python", 60) { "lamp 3" in says() } }.onFailure { shot("python-failed"); throw AssertionError("problem=${f.problem} page=${says()} errors=$errors", it) }
        shot("python")
    }

    @Test fun nothingLeavesTheBox() {
        val f = open("html", """<p id=t></p><script>
            const tries={web:()=>fetch('https://example.com',{mode:'no-cors'}),call:()=>new RTCPeerConnection(),
             picture:()=>new Promise((y,n)=>{const i=new Image();i.onload=y;i.onerror=n;i.src='https://example.com/a.png'}),
             socket:()=>new Promise((y,n)=>{const s=new WebSocket('wss://example.com');s.onopen=y;s.onerror=n}),
             router:()=>fetch('http://192.168.1.1/',{mode:'no-cors'})};
            (async()=>{const out=[];for(const k in tries)try{await tries[k]();out.push(k)}catch(e){}
             const bridge=Object.getOwnPropertyNames(self).filter(k=>/^(android|dore|app|bridge|native)/i.test(k));
             t.textContent='got out: '+(out.concat(bridge).join(',')||'nothing')})()</script>""".toByteArray())
        until("the tries", 40) { "got out" in js("t.textContent") }
        shot("sealed"); assertEquals("\"got out: nothing\"", js("t.textContent")); assertEquals(null, f.problem)
    }

    @Test fun aPageThatWantsThePhonesFilesIsClosed() {
        val f = open("html", "<p>x<script>setTimeout(()=>fetch('file:///data/data/app.smartconvo/files/x').catch(()=>{}),500)</script>".toByteArray())
        until("the page to be closed") { f.problem != null }
        assertEquals(SealedWeb.ALARM, f.problem); assertEquals("phone_files", attempt); shot("closed")
    }

    @Test fun aStuckPageIsClosed() {
        val f = open("html", "<p>x<script>setTimeout(()=>{for(;;);},300)</script>".toByteArray())
        until("the stuck page to be closed", 40) { f.problem != null }
    }

    /** The mini picture on Home and on the shared page. */
    @Test fun aPageAndCodeGetTheirPicture() {
        rule.setContent { SmartConvoTheme(false) { StillPage(); Box(Modifier.fillMaxSize().background(Color.White)) } }
        for ((ending, data) in listOf("html" to "<meta name=viewport content='width=device-width'><body style='margin:0;background:#fde8d7'><h1 style='color:#5a1f2b'>Seven</h1>", "py" to "print('a lamp')\n")) {
            val asked = CoroutineScope(Dispatchers.Main).async { StillMaker.make(Picked("a.$ending", "text/plain", data.toByteArray(), null, emptyList(), data)) }
            until("the $ending picture", 40) { asked.isCompleted }
            val picture = runBlocking { asked.await() }
            assertNotNull("a picture of the $ending file", picture)
            val b = BitmapFactory.decodeByteArray(picture, 0, picture!!.size)
            assertEquals(480 to 640, b.width to b.height); assertTrue(!oneColour(b)); shot("still-$ending", b)
            rule.runOnUiThread { StillMaker.done() }
        }
    }
}
