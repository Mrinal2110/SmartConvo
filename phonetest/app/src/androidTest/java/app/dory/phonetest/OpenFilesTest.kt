package app.dory.phonetest

import android.graphics.Bitmap
import android.util.Log
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class OpenFilesTest {
    private lateinit var app: ActivityScenario<MainActivity>
    private val tools = InstrumentationRegistry.getInstrumentation()

    @Before fun start() { app = ActivityScenario.launch(MainActivity::class.java) }
    @After fun stop() { app.onActivity { say(it.resultText()) }; app.close() }

    private fun say(s: String) = s.lines().filter { it.isNotBlank() }.forEach { Log.i("PHONETEST", it) }
    private fun <T> on(f: (MainActivity) -> T): T { var r: T? = null; app.onActivity { r = f(it) }; @Suppress("UNCHECKED_CAST") return r as T }
    private fun until(what: String, seconds: Int = 20, f: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000
        while (!f()) { check(System.currentTimeMillis() < end) { "waited $seconds seconds for: $what" }; Thread.sleep(150) }
    }

    private fun js(code: String): String {
        val done = CountDownLatch(1); var out = ""
        on { a -> (a.content as? SealedWeb)?.web?.evaluateJavascript(code) { out = it; done.countDown() } ?: done.countDown() }
        done.await(5, TimeUnit.SECONDS)
        return out
    }

    private fun shot(name: String) {
        Thread.sleep(500)
        val dir = File(tools.targetContext.filesDir, "shots").apply { mkdirs() }
        tools.uiAutomation.takeScreenshot()?.let { b -> File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    private fun open(name: String) {
        on { a -> a.openFile(a.items.first { it.name == name }) }
        until("$name to open") { on { it.results[name]?.millis != null } }
    }

    private fun full(on: Boolean) { on { it.full(on) }; Thread.sleep(700) }

    @Test fun pdf() {
        open("The-cat-minds-the-shop.pdf"); shot("pdf-preview"); full(true); shot("pdf-full")
        assertTrue(on { (it.content as RecyclerView).childCount } > 0)
        full(false); assertEquals(false, on { it.isFull })
    }

    @Test fun picture() {
        open("Two-boats.jpg"); shot("picture-preview"); full(true); shot("picture-full")
        assertTrue(on { it.content is Picture })
    }

    @Test fun word() {
        open("Invoice-INV-2026-0417.docx")
        shot("word-preview"); full(true); shot("word-full")
    }

    /** Code runs only where it can be sealed; an older web viewer must say so instead. */
    private fun runsCode(): Boolean {
        if (SealedWeb.canRunCode) return true
        on { a -> a.openFile(a.items.first { it.name == "Split-the-bill.html" }) }
        until("the too-old message") { on { it.results["Split-the-bill.html"]?.note == MainActivity.TOO_OLD } }
        shot("too-old")
        return false
    }

    @Test fun toolKeepsWhatWasTyped() {
        if (!runsCode()) return
        open("Split-the-bill.html")
        until("the tool") { js("out.textContent").contains("460") }
        js("who.value=8;who.oninput()"); shot("tool-preview")
        full(true); shot("tool-full"); assertTrue(js("out.textContent").contains("230"))
        full(false); assertTrue(js("out.textContent").contains("230")); shot("tool-back")
        assertEquals("a page can keep settings while it is open", "\"7|1|7\"", js("localStorage.setItem('a',7);localStorage.getItem('a')+'|'+localStorage.length+'|'+localStorage.a"))
    }

    @Test fun animationMoves() {
        if (!runsCode()) return
        open("Rain.html"); full(true)
        js("window.n=0;(function f(){n++;requestAnimationFrame(f)})()"); Thread.sleep(2000)
        val frames = js("n").toInt(); say("Rain frames in 2 seconds: $frames"); shot("rain")
        assertTrue("frames $frames", frames > 10)
    }

    @Test fun widePageFits() { if (!runsCode()) return; open("Wide-page.html"); shot("wide-preview"); full(true); shot("wide-full") }

    @Test fun pythonRuns() {
        if (!runsCode()) return
        open("Rangoli.py")
        until("Python", 40) { js("document.title").contains("done") }
        shot("python"); val text = js("document.querySelector('pre').textContent"); assertTrue(text.take(300), text.contains("Day 3: 9 lamps"))
    }

    @Test fun nothingGetsOut() {
        if (!runsCode()) return
        // Without internet on the phone itself, "Blocked" would prove nothing.
        val c = URL("https://example.com/").openConnection() as HttpURLConnection
        assertEquals("the test phone has internet", 200, c.responseCode)
        open("Safety-check.html")
        until("the check to finish", 70) { js("document.title").let { it.contains("SAFE") || it.contains("LEAK") } }
        shot("safety"); assertEquals("\"SAFE\"", js("document.title"))
    }

    @Test fun aStuckPageIsClosed() {
        if (!runsCode()) return
        open("Never-stops.html")
        until("the stuck page to be closed", 30) { on { it.results["Never-stops.html"]?.note != null } }
        shot("stuck"); say(on { it.results["Never-stops.html"]!!.note!! })
        on { it.closeFile() }
        open("Split-the-bill.html"); until("another file to work after it") { js("out.textContent").contains("460") }
    }

    @Test fun list() = shot("list")
}
