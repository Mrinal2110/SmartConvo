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

    private fun open(ending: String, data: ByteArray, supplies: suspend (ByteArray) -> Supplies = { Supplies.NONE }): OpenedFile {
        val file = OpenedFile("k", ending) { attempt = it }
        rule.setContent {
            SmartConvoTheme(false) {
                val context = LocalContext.current; val density = LocalDensity.current; val measurer = rememberTextMeasurer()
                LaunchedEffect(file) { file.open(context, measurer, density, supplies) { data } }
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

    /** Nine of the ten tools at once, from their own sites, in a page nobody changed. */
    private val toolPage = """<!doctype html><meta name=viewport content='width=device-width'>
        <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin><link href="https://fonts.googleapis.com/css2?family=Inter:wght@400;700&amp;display=swap" rel="stylesheet">
        <link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/font-awesome/6.5.1/css/all.min.css" crossorigin="anonymous">
        <script src="https://cdn.tailwindcss.com"></script><script src="https://code.jquery.com/jquery-3.7.1.min.js"></script><script src="https://unpkg.com/lucide@latest"></script>
        <script src="https://cdn.jsdelivr.net/npm/chart.js"></script><script src="https://cdnjs.cloudflare.com/ajax/libs/gsap/3.12.5/gsap.min.js"></script><script src="https://cdnjs.cloudflare.com/ajax/libs/p5.js/1.9.0/p5.min.js"></script>
        <script crossorigin src="https://unpkg.com/react@18/umd/react.production.min.js"></script><script crossorigin src="https://unpkg.com/react-dom@18/umd/react-dom.production.min.js"></script>
        <script type="importmap">{"imports":{"three":"https://cdn.jsdelivr.net/npm/three@0.160.0/build/three.module.js","three/addons/":"https://cdn.jsdelivr.net/npm/three@0.160.0/examples/jsm/"}}</script>
        <body class="bg-slate-900 text-white p-6" style="font-family:Inter"><h1 id=h class="text-3xl font-bold flex gap-2"><i class="fa-solid fa-mug-hot"></i> Tea <i data-lucide="coffee"></i></h1><canvas id=c height=160></canvas><div id=r></div>
        <script>lucide.createIcons();new Chart(c,{type:'bar',data:{labels:['a','b'],datasets:[{data:[3,5]}]}});ReactDOM.createRoot(r).render(React.createElement('b',null,'React'))</script>
        <script type=module>import * as T from 'three';import {OrbitControls} from 'three/addons/controls/OrbitControls.js';window.three=T.REVISION+typeof OrbitControls</script>""".toByteArray()

    @Test fun aPageGetsTheToolsItNames() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        Suppliers.erase(context)
        var brought = Supplies.NONE
        val f = open("html", toolPage) { page -> Suppliers.gather(context, page).also { brought = it } }
        assertEquals(null, f.problem); assertEquals(emptyList<String>(), brought.missing)
        val asks = "[getComputedStyle(h).display,!!document.querySelector('svg.lucide'),window.three,jQuery.fn.jquery,gsap.version,typeof p5,Chart.getChart(c)?.config.type,r.textContent," +
            "[...document.fonts].filter(f=>f.status=='loaded').map(f=>f.family.replace(/\"/g,'')).filter((x,i,a)=>a.indexOf(x)==i).sort().join('+')].join(' ')"
        rule.runOnUiThread { grown = 1f }
        runCatching { until("the tools") { js(asks).let { "flex true 160function 3.7.1 3.12.5 function bar React" in it && "Font Awesome 6 Free+Inter" in it } } }.onFailure { throw AssertionError("page says ${js(asks)}, brought ${brought.addresses}", it) }
        Thread.sleep(800); shot("tools")
        Log.i("DEVICESHOT", "tools-size ${brought.pack().size}")
    }

    /** Having tools must not give a page a way out through the sites they came from. */
    @Test fun toolsAreNoWayOut() {
        val address = "https://cdn.jsdelivr.net/npm/jquery@3.7.1/dist/jquery.min.js"
        val held = Supplies(mapOf(address to Supply("text/javascript", "window.got=1".toByteArray()), "https://fonts.googleapis.com/css2?family=Inter" to Supply("text/css", "b{color:red}".toByteArray())))
        val f = open("html", """<p id=t></p><script src="$address"></script><script>
            const load=(n,u,k='src')=>new Promise((y,x)=>{const e=document.createElement(n);e.onload=y;e.onerror=x;if(n=='link')e.rel='stylesheet';e[k]=u;document.head.append(e);setTimeout(x,3000)});
            const tries={fetchHeld:()=>fetch('$address'),fetchSite:()=>fetch('https://cdn.jsdelivr.net/npm/x',{mode:'no-cors'}),post:()=>fetch('$address',{method:'POST',body:'secret',mode:'no-cors'}),
             query:()=>load('script','$address?secret=1'),other:()=>load('script','https://cdn.jsdelivr.net/npm/lodash@4/lodash.min.js'),picture:()=>load('img','https://cdn.jsdelivr.net/a.png?secret'),
             sheet:()=>load('link','https://fonts.googleapis.com/css2?family=secret','href').then(()=>{if(![...document.styleSheets].some(s=>{try{return s.cssRules[0]?.styleSheet?.cssRules.length}catch(e){return false}}))throw 0}),
             socket:()=>new Promise((y,x)=>{const s=new WebSocket('wss://cdn.jsdelivr.net/x');s.onopen=y;s.onerror=x}),
             frame:()=>new Promise((y,x)=>{const i=document.createElement('iframe');i.onload=()=>{try{i.contentDocument===null?x():x()}catch(e){x()}};i.src='$address';document.body.append(i);setTimeout(x,1500)})};
            (async()=>{const out=[];for(const k in tries)try{await tries[k]();out.push(k)}catch(e){}t.textContent='tool '+window.got+', got out: '+(out.join(',')||'nothing')})()</script>""".toByteArray()) { held }
        until("the tries", 60) { "got out" in js("t.textContent") }
        assertEquals("\"tool 1, got out: nothing\"", js("t.textContent")); assertEquals(null, f.problem)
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
