package app.smartconvo.communities

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a page brings along: found in its text, held to the ten tools, and handed over for the very address it names. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SuppliesTest {
    private val asked = mutableListOf<String>()

    private fun gather(page: String, vararg web: Triple<String, String, String>): Supplies = runBlocking {
        asked.clear()
        Gatherer { a -> asked += a; web.firstOrNull { it.first == a }?.let { Fetched(a, it.second, it.third.toByteArray()) } }.gather(page)
    }

    @Test fun onlyTheTenToolsAreKnown() {
        assertEquals(10, Tool.entries.size)
        for ((a, t) in listOf(
            "https://cdn.tailwindcss.com" to Tool.TAILWIND, "https://cdn.jsdelivr.net/npm/@tailwindcss/browser@4" to Tool.TAILWIND,
            "https://fonts.googleapis.com/css2?family=Inter" to Tool.FONTS, "https://cdnjs.cloudflare.com/ajax/libs/font-awesome/6.4.0/css/all.min.css" to Tool.FONT_AWESOME,
            "https://unpkg.com/lucide@latest" to Tool.LUCIDE, "https://code.jquery.com/jquery-3.7.1.min.js" to Tool.JQUERY, "https://unpkg.com/react-dom@18/umd/react-dom.development.js" to Tool.REACT,
            "https://unpkg.com/@babel/standalone/babel.min.js" to Tool.REACT, "https://cdnjs.cloudflare.com/ajax/libs/three.js/r128/three.min.js" to Tool.THREE,
            "https://cdn.jsdelivr.net/npm/gsap@3.12.5/dist/gsap.min.js" to Tool.GSAP, "https://cdn.jsdelivr.net/npm/chart.js" to Tool.CHART, "https://cdnjs.cloudflare.com/ajax/libs/Chart.js/4.4.0/chart.umd.js" to Tool.CHART,
            "https://cdnjs.cloudflare.com/ajax/libs/p5.js/1.9.0/p5.min.js" to Tool.P5,
        )) assertEquals(a, t, Tool.at(a))
        for (a in listOf(
            "http://cdn.tailwindcss.com/", "https://cdn.tailwindcss.com.evil.example/", "https://cdn.tailwindcss.com@evil.example/", "https://evil.example/cdn.tailwindcss.com/", "https://cdn.jsdelivr.net/gh/someone/jquery/x.js",
            "https://cdn.jsdelivr.net/npm/jquery-evil@1/x.js", "https://cdn.jsdelivr.net/npm/jquery/../evil/x.js", "https://cdn.jsdelivr.net/npm/jquery/%2e%2e/evil/x.js", "https://cdn.jsdelivr.net/npm/@evil/jquery/x.js",
            "https://unpkg.com/", "https://192.168.1.1/jquery.js", "https://code.jquery.com/ui/1.13/x.js",
        )) assertNull(a, Tool.at(a))
    }

    @Test fun aSheetBringsItsFontsAndAModuleItsParts() {
        val page = """<link href="https://fonts.googleapis.com/css2?family=Inter:wght@400;700&amp;display=swap" rel="stylesheet">
            <script type="importmap">{"imports":{"three":"https://unpkg.com/three@0.160/build/three.module.js","three/addons/":"https://unpkg.com/three@0.160/examples/jsm/"}}</script>
            <script type="module">import * as T from 'three';import{OrbitControls}from"three/addons/controls/OrbitControls.js"</script>"""
        val sheet = "https://fonts.googleapis.com/css2?family=Inter:wght@400;700&display=swap"
        val s = gather(
            page, Triple(sheet, "text/css", "@font-face{src:url(https://fonts.gstatic.com/s/inter/a.woff2) format('woff2')}"),
            Triple("https://fonts.gstatic.com/s/inter/a.woff2", "font/woff2", "FONT"),
            Triple("https://unpkg.com/three@0.160/build/three.module.js", "text/javascript", "export const a=1"),
            Triple("https://unpkg.com/three@0.160/examples/jsm/controls/OrbitControls.js", "text/javascript", "import {a} from 'three';\nimport { b } from '../math/B.js';"),
            Triple("https://unpkg.com/three@0.160/examples/jsm/math/B.js", "text/javascript", "export const b=1"),
        )
        assertEquals(emptyList<String>(), s.missing)
        assertEquals(5, s.addresses.size)
        assertEquals("FONT", s.answer("https://fonts.gstatic.com/s/inter/a.woff2")!!.bytes.decodeToString())
    }

    @Test fun whatIsNotAToolIsNamedAndNeverAskedFor() {
        val s = gather("""<script src="https://evil.example/x.js"></script><img src="https://pics.example/a.jpg"><script>fetch('https://api.example/now')</script><a href="https://shop.example/">shop</a>""")
        assertEquals(emptyList<String>(), asked)
        assertTrue(s.isEmpty)
        assertEquals(setOf("https://evil.example/x.js", "https://pics.example/a.jpg", "https://api.example/now"), s.missing.toSet())
    }

    @Test fun aToolThatCannotBeHadIsNamed() = assertEquals(listOf("https://code.jquery.com/jquery-9.min.js"), gather("<script src=https://code.jquery.com/jquery-9.min.js></script>").missing)

    @Test fun itIsPackedAndOpenedAgain() {
        val s = Supplies(mapOf("https://cdn.tailwindcss.com" to Supply("text/javascript", byteArrayOf(1, 2, 3))), listOf("https://a.example/x"))
        val back = Supplies.unpack(s.pack())!!
        assertArrayEquals(byteArrayOf(1, 2, 3), back.answer("https://cdn.tailwindcss.com/")!!.bytes)
        assertEquals(s.missing, back.missing)
        assertNull(back.answer("https://cdn.tailwindcss.com/3.4.17")); assertNull(back.answer("https://cdn.tailwindcss.com/?plugins=forms"))
        assertNull(Supplies.unpack("no zip".toByteArray()))
        // Somebody else's phone made the packet: what isn't a tool in it is left out.
        assertTrue(Supplies.unpack(Supplies(mapOf("https://evil.example/x.js" to Supply("text/javascript", byteArrayOf(1)))).pack())!!.isEmpty)
    }

    @Test fun thePolicyNamesWholeAddressesAndKeepsCallsShut() {
        val plain = SealedWeb.policy(Supplies.NONE)
        val p = SealedWeb.policy(Supplies(mapOf("https://fonts.googleapis.com/css2?family=A;B" to Supply("text/css", byteArrayOf()), "https://unpkg.com/three@1/a;b.js" to Supply("text/javascript", byteArrayOf()))))
        assertTrue(p.startsWith("default-src data: blob: 'unsafe-inline' 'unsafe-eval' https://fonts.googleapis.com/css2 https://unpkg.com/three@1/a%3Bb.js; connect-src data: blob:;"))
        assertEquals(plain.substringAfter(';'), p.substringAfter(';'))
        assertFalse("https" in plain)
    }

    @Test fun onlyAHeldSheetComesInAndNoLinkTagIsLeft() {
        val s = Supplies(mapOf("https://fonts.googleapis.com/css2?family=A&display=swap" to Supply("text/css", byteArrayOf())))
        val page = """<link rel="preconnect" href="https://fonts.googleapis.com"><link rel=stylesheet media="print" onload="this.media='all'" href="https://fonts.googleapis.com/css2?family=A&amp;display=swap"><LINK rel=stylesheet href="https://evil.example/a.css">"""
        val out = SealedWeb.withoutLinks(page.toByteArray(), s).decodeToString()
        assertFalse(Regex("<link", RegexOption.IGNORE_CASE).containsMatchIn(out))
        assertTrue("<style>@import url(https://fonts.googleapis.com/css2?family=A&display=swap) ;</style>" in out)
        assertEquals(2, Regex("<meta").findAll(out).count())
    }

    @Test fun homeAndThePhoneItselfAreNeverAsked() {
        for (h in listOf("localhost", "127.0.0.1", "10.0.0.2", "192.168.1.1", "169.254.1.1", "100.64.0.1")) assertFalse(h, Suppliers.public(h))
        assertNull(Suppliers.fetch("https://192.168.1.1/x.js", "x"))
        assertTrue(Suppliers.public("8.8.8.8"))
    }
}
