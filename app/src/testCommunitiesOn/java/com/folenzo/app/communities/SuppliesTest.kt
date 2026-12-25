package com.folenzo.app.communities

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

/** What a page brings along: found in its text, only from public sites, and handed over for the very address it names. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SuppliesTest {
    private val asked = mutableListOf<String>()

    private fun gather(page: String, vararg web: Triple<String, String, String>): Supplies = runBlocking {
        asked.clear()
        Gatherer { a -> asked += a; web.firstOrNull { it.first == a }?.let { Fetched(a, it.second, it.third.toByteArray()) } }.gather(page)
    }

    @Test fun onlyPublicSitesAreAsked() {
        for (a in listOf("https://cdn.tailwindcss.com", "https://cdn.jsdelivr.net/npm/feather-icons/dist/feather.min.js", "https://fonts.googleapis.com/css2?family=Inter:wght@400;700", "https://images.unsplash.com/photo-1?w=800", "https://a.example:443/x.js")) assertTrue(a, Supplies.outside(a))
        for (a in listOf(
            "http://cdn.tailwindcss.com/", "https://192.168.1.1/x.js", "https://127.0.0.1/", "https://[::1]/x.js", "https://2130706433/", "https://0x7f.1/", "https://localhost/x.js", "https://router/x.js", "https://printer.local/x.js", "https://nas.home/x.js",
            "https://a.example:8443/x.js", "https://me:pass@a.example/x.js", "https://cdn.example@192.168.1.1/x.js", "https://a.example\\@b/x", "file:///etc/hosts", "https://a.example/x y", "https://here.invalid/x.js", "https://",
        )) assertFalse(a, Supplies.outside(a))
        for (t in listOf("text/javascript", "text/css", "image/png", "font/woff2", "audio/mpeg", "application/octet-stream")) assertTrue(t, Supplies.brought(t))
        for (t in listOf("text/html", "application/xhtml+xml", "application/pdf", "application/vnd.android.package-archive", "x")) assertFalse(t, Supplies.brought(t))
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

    @Test fun picturesAndAnyLibraryComeAlongButLiveInformationDoesNot() {
        val s = gather("""<script src="https://cdn.jsdelivr.net/npm/feather-icons/dist/feather.min.js"></script><img src="https://pics.example/a.jpg"><script>const all=["https://images.unsplash.com/photo-1?w=800"];fetch('https://api.example/now');fetch("/api/me");window.open('https://share.example/x')</script><iframe src="https://film.example/1"></iframe><a href="https://shop.example/">shop</a>""",
            Triple("https://cdn.jsdelivr.net/npm/feather-icons/dist/feather.min.js", "text/javascript", "1"), Triple("https://pics.example/a.jpg", "image/jpeg", "J"), Triple("https://images.unsplash.com/photo-1?w=800", "image/jpeg", "U"))
        assertEquals(3, s.addresses.size); assertEquals(3, asked.size); assertEquals(emptyList<String>(), s.missing)
        assertEquals(setOf("https://api.example/now", "/api/me", "https://film.example/1"), s.live.toSet())
        assertEquals(s.live, Supplies.unpack(s.pack())!!.live)
        assertTrue("api.example and film.example" in wontWork(s)!!)
    }

    @Test fun anotherSitesPageIsNeverBroughtAlong() = assertEquals(listOf("https://x.example/a.js"), gather("<script src=https://x.example/a.js></script>", Triple("https://x.example/a.js", "text/html", "<p>")).missing)

    @Test fun thePagesOwnFilesAreReadAndNotLookedForOutside() = runBlocking {
        val own = OwnFiles(mapOf("a.css" to "@import url(https://fonts.googleapis.com/css2?family=A);b{background:url(img/x.png)}".toByteArray(), "m.js" to "import x from 'https://esm.sh/x';fetch('/api/levels.json')".toByteArray(), "api/levels.json" to "[]".toByteArray()))
        val s = Gatherer { a -> Fetched(a, if ("css2" in a) "text/css" else "text/javascript", "".toByteArray()) }.gather("<p>", own)
        assertEquals(setOf("https://fonts.googleapis.com/css2?family=A", "https://esm.sh/x"), s.addresses.toSet())
        assertEquals(emptyList<String>(), s.missing + s.live)
    }

    @Test fun whenTimeIsUpWhatIsThereStillCounts() = runBlocking {
        var n = 0
        val s = Gatherer({ n < 1 }) { a -> n++; Fetched(a, "image/png", byteArrayOf(1)) }.gather("<script src=https://a.example/1.js></script>" + (2..9).joinToString("") { "<img src=https://a.example/$it.png>" })
        assertTrue(s.addresses.isNotEmpty() && s.missing.isNotEmpty()); assertEquals(9, s.addresses.size + s.missing.size)
    }

    @Test fun aToolThatCannotBeHadIsNamed() = assertEquals(listOf("https://code.jquery.com/jquery-9.min.js"), gather("<script src=https://code.jquery.com/jquery-9.min.js></script>").missing)

    @Test fun itIsPackedAndOpenedAgain() {
        val s = Supplies(mapOf("https://cdn.tailwindcss.com" to Supply("text/javascript", byteArrayOf(1, 2, 3))), listOf("https://a.example/x"))
        val back = Supplies.unpack(s.pack())!!
        assertArrayEquals(byteArrayOf(1, 2, 3), back.answer("https://cdn.tailwindcss.com/")!!.bytes)
        assertEquals(s.missing, back.missing)
        assertNull(back.answer("https://cdn.tailwindcss.com/3.4.17")); assertNull(back.answer("https://cdn.tailwindcss.com/?plugins=forms"))
        assertNull(Supplies.unpack("no zip".toByteArray()))
        // Somebody else's phone made the packet: a web page or an address at home in it is left out.
        assertTrue(Supplies.unpack(Supplies(mapOf("https://evil.example/x.js" to Supply("text/html", byteArrayOf(1)), "https://192.168.1.1/x.js" to Supply("text/javascript", byteArrayOf(1)))).pack())!!.isEmpty)
    }

    @Test fun thePolicyNamesWholeAddressesAndKeepsCallsShut() {
        val plain = SealedWeb.policy(Supplies.NONE)
        val p = SealedWeb.policy(Supplies(mapOf("https://fonts.googleapis.com/css2?family=A;B" to Supply("text/css", byteArrayOf()), "https://unpkg.com/three@1/a;b.js" to Supply("text/javascript", byteArrayOf()))))
        assertTrue(p.startsWith("default-src data: blob: 'unsafe-inline' 'unsafe-eval' https://fonts.googleapis.com/css2 https://unpkg.com/three@1/a%3Bb.js; connect-src data: blob:;"))
        assertEquals(plain.substringAfter(';'), p.substringAfter(';'))
        assertFalse("https" in plain)
        val home = "https://fabc.invalid/"
        assertEquals("default-src data: blob: 'unsafe-inline' 'unsafe-eval' $home; connect-src data: blob: $home; " + plain.substringAfter("; ").substringAfter("; "), SealedWeb.policy(Supplies.NONE, home))
    }

    @Test fun onlyAHeldSheetComesInAndNoLinkTagIsLeft() {
        val s = Supplies(mapOf("https://fonts.googleapis.com/css2?family=A&display=swap" to Supply("text/css", byteArrayOf())))
        val page = """<link rel="preconnect" href="https://fonts.googleapis.com"><link rel=stylesheet media="print" onload="this.media='all'" href="https://fonts.googleapis.com/css2?family=A&amp;display=swap"><LINK rel=stylesheet href="https://evil.example/a.css">"""
        val out = SealedWeb.withoutLinks(page.toByteArray(), s).decodeToString()
        assertFalse(Regex("<link", RegexOption.IGNORE_CASE).containsMatchIn(out))
        assertTrue("<style>@import url(https://fonts.googleapis.com/css2?family=A&display=swap) ;</style>" in out)
        assertEquals(2, Regex("<meta").findAll(out).count())
    }

    @Test fun aSheetOfThePagesOwnComesInWithoutALinkTag() {
        val out = SealedWeb.withoutLinks("<link rel=stylesheet href=css/a.css><link rel=stylesheet href=gone.css>".toByteArray(), Supplies.NONE, OwnFiles(mapOf("css/a.css" to byteArrayOf(1)))).decodeToString()
        assertTrue("@import url(css/a.css)" in out); assertFalse("<link" in out); assertEquals(1, Regex("<meta").findAll(out).count())
    }

    @Test fun homeAndThePhoneItselfAreNeverAsked() {
        for (h in listOf("localhost", "127.0.0.1", "10.0.0.2", "192.168.1.1", "169.254.1.1", "100.64.0.1")) assertFalse(h, Suppliers.public(h))
        assertNull(Suppliers.fetch("https://192.168.1.1/x.js", "x"))
        assertTrue(Suppliers.public("8.8.8.8"))
    }

    /** esm.sh names the parts of a library by a range of versions. */
    @Test fun aPartNamedByARangeOfVersionsComesAlong() {
        val part = "https://esm.sh/scheduler@^0.23.2?target=es2022"
        assertEquals("https://esm.sh/scheduler@%5E0.23.2?target=es2022", Gatherer.resolve("https://esm.sh/react-dom@^18/client.mjs", "/scheduler@^0.23.2?target=es2022"))
        val s = kotlinx.coroutines.runBlocking {
            Gatherer { a -> Fetched(a, "text/javascript", (if ("react-dom" in a) "import*as s from\"/scheduler@^0.23.2?target=es2022\";" else "export default 1").toByteArray()) }
                .gather("<script type=\"module\">import d from 'https://esm.sh/react-dom@18.3.1'</script>")
        }
        assertTrue("${s.addresses}", s.answer(part) != null && s.missing.isEmpty())
    }

    @Test fun whatIsLeftBehindIsAlwaysTold() {
        val page = (1..Supplies.MOST_FILES + 5).joinToString("") { "<img src='https://cdn.example.com/$it.png'>" }
        val s = kotlinx.coroutines.runBlocking { Gatherer { a -> Fetched(a, "image/png", ByteArray(1)) }.gather(page) }
        assertEquals(Supplies.MOST_FILES, s.addresses.size); assertEquals(5, s.missing.size)
    }
}
