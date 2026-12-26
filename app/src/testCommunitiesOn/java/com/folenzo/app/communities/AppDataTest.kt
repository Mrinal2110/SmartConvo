package com.folenzo.app.communities

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.folenzo.app.ui.FakeAndroidKeyStore
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** What people type into apps they keep: it is there again next time, and nobody else, and no other app, gets to it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppDataTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val folder = File(app.filesDir, "app_data")

    private fun post(id: String): Publication = Api.postsOf(JSONObject().put("items", JSONArray().put(
        JSONObject().put("id", id).put("community_id", "c").put("community_name", "Club").put("title", id).put("kind", "file")
            .put("files", JSONArray().put(JSONObject().put("index", 0).put("name", id).put("mime", "text/html").put("size", 1000))))).toString()).items.first().first

    private fun settle() = repeat(8) { Thread.sleep(10); ShadowLooper.idleMainLooper(1, TimeUnit.MILLISECONDS) }
    private fun <T> wait(f: suspend () -> T): T {
        val a = CoroutineScope(Dispatchers.Main.immediate).async { f() }
        repeat(400) { if (a.isCompleted) return@repeat; Thread.sleep(5); ShadowLooper.idleMainLooper(5, TimeUnit.MILLISECONDS) }
        @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class) return a.getCompleted()
    }
    private fun open(id: String) = wait { AppData.open(id) }!!
    private fun signIn(uid: String?) { AppData.use(uid); Saves.use(uid); SpaceFiles.use(uid); settle() }
    private fun bookmark(id: String) { val p = post(id); if (!Saves.has(id, 0)) Saves.toggle(p, p.files[0]); settle() }
    private fun files() = folder.walkTopDown().filter { it.isFile }.toList()

    @Before fun setUp() {
        FakeAndroidKeyStore.install()
        Api.fake = { _, _, _ -> throw java.io.IOException("no signal") }
        Saves.init(app); SpaceFiles.init(app); AppData.init(app)
        signIn("a")
    }

    @After fun tearDown() {
        for (who in listOf("a", "b")) { signIn(who); AppData.erase(); Saves.erase(); SpaceFiles.erase() }
        settle(); folder.deleteRecursively(); Api.fake = null
    }

    @Test fun whatWasTypedIsThereAfterARestart() {
        bookmark("p")
        open("p|0").keep("rent 900"); settle()
        signIn(null); signIn("a")
        assertEquals("rent 900", open("p|0").start)
    }

    @Test fun anotherAppFindsNothing() {
        bookmark("p"); bookmark("q")
        open("p|0").keep("rent 900"); settle()
        assertNull(open("q|0").start)
        assertNull("another file of the same post", open("p|1").start)
        assertNull("a name made to climb out of the folder", open("../a/p|0").start)
    }

    @Test fun anotherPersonOnThisPhoneFindsNothing() {
        bookmark("p")
        val hers = open("p|0"); hers.keep("rent 900"); settle()
        signIn("b"); bookmark("p")
        assertNull(open("p|0").start)
        hers.keep("written by a page that still ran"); settle()
        assertTrue(hers.outdated); assertNull(open("p|0").start)
        signIn(null)
        assertNull("nobody is signed in", wait { AppData.open("p|0") })
        signIn("a")
        assertEquals("rent 900", open("p|0").start)
    }

    @Test fun theFileOnThePhoneCantBeRead() {
        bookmark("p")
        open("p|0").keep("rent 900"); settle()
        assertEquals(1, files().size)
        assertFalse("rent" in files()[0].readBytes().toString(Charsets.ISO_8859_1))
        assertFalse("p|0" in files()[0].path || "/a/" in files()[0].path.substringAfter("app_data"))
    }

    @Test fun onlyWhatIsInMySpaceRemembers() {
        val m = open("p|0"); m.keep("just looking"); settle()
        assertTrue(files().isEmpty())
        bookmark("p"); m.keep("now it counts"); settle()
        assertEquals("now it counts", open("p|0").start)
    }

    @Test fun theOlderOfTwoOpenPagesNeverWritesOverTheNewer() {
        bookmark("p")
        val old = open("p|0")
        old.ask = { then -> old.keep("typed a moment ago"); then() }
        val new = open("p|0")
        assertEquals("it handed over its last words", "typed a moment ago", new.start)
        new.keep("newer"); old.keep("older"); settle()
        assertTrue(old.outdated && !new.outdated)
        assertEquals("newer", open("p|0").start)
    }

    @Test fun aPageThatDoesntAnswerIsNotWaitedForLong() {
        bookmark("p"); open("p|0").also { it.keep("kept") }.ask = {}
        assertEquals("kept", open("p|0").start)
    }

    @Test fun theAppItselfIsKeptOnlyWhileItIsBookmarked() {
        AppData.keepCode("p|0", "<p>app".toByteArray()); settle()
        assertNull(wait { AppData.code("p|0") })
        bookmark("p"); open("p|0").keep("rent 900"); AppData.keepCode("p|0", "<p>app".toByteArray()); settle()
        assertEquals("<p>app", wait { AppData.code("p|0") }!!.decodeToString())
        assertEquals("the app and what was typed are apart", "rent 900", open("p|0").start)
        Saves.toggle(post("p"), post("p").files[0]); settle()
        assertNull(wait { AppData.code("p|0") }); assertEquals("rent 900", open("p|0").start)
    }

    @Test fun aCopyOfAnAppThatWasTakenDownStopsOpening() {
        bookmark("p"); AppData.keepCode("p|0", "<p>app".toByteArray()); settle()
        files().forEach { it.setLastModified(System.currentTimeMillis() - 8 * 24 * 3_600_000L) }
        assertNull("nobody confirmed it for a week", wait { AppData.code("p|0") })
        AppData.confirmCode(listOf("p|0"), emptyList()); settle()
        assertEquals("<p>app", wait { AppData.code("p|0") }!!.decodeToString())
        Api.fake = { _, path, _ -> if (path == "/me/saves") JSONObject().put("items", JSONArray()) else JSONObject() }
        Saves.refresh(); settle(); Saves.refresh(); settle()
        assertTrue("the phone was online and the app is gone", files().isEmpty())
    }

    /** The cloud's answer: "p" was removed by its maker and works for [hours] more, or it isn't there at all. */
    private fun cloudSays(hours: Long?, newId: String? = null) {
        val gone = JSONArray()
        if (hours != null) gone.put(JSONObject().put("id", "p").put("file", 0).put("name", "p").put("kind", "file").put("mime", "text/html").put("community_name", "Club")
            .put("saved_at", "2026-12-20T05:00:00+00:00").put("until", java.time.OffsetDateTime.now().plusHours(hours).toString()).put("new_id", newId ?: JSONObject.NULL))
        Api.fake = { m, path, _ -> if (path == "/me/saves") JSONObject().put("items", JSONArray()).put("leaving", gone) else if (m == "PUT") JSONObject() else throw ApiError(404, "publication not found") }
        settle()
    }
    private fun added() { bookmark("p"); open("p|0").keep("rent 900"); AppData.keepCode("p|0", "<p>app".toByteArray()); settle() }

    @Test fun anAppItsMakerRemovedWorksUntilItsDayIsOver() {
        added()
        cloudSays(5, newId = "q"); Saves.refresh(); settle(); Saves.refresh(); settle()
        assertEquals("<p>app", wait { lastDay("p|0") }!!.decodeToString())
        assertEquals("and it still remembers", "rent 900", open("p|0").start)
        val row = CommunitiesEntry.savedFiles().single()
        assertEquals("q", row.newId); assertTrue(row.pin && row.leavesAtMillis!! > System.currentTimeMillis())
        signIn(null); signIn("a")
        assertEquals("also after a restart", "q", CommunitiesEntry.savedFiles().single().newId)
        Api.fake = { _, _, _ -> throw java.io.IOException("no signal") }
        val over = Saves.rows.single().copy(until = System.currentTimeMillis() - 1)
        app.getSharedPreferences("folenzo_saves", 0).edit().putString("a", JSONObject().put("rows", JSONArray().put(JSONObject().put("p", over.pid).put("f", 0).put("n", "p").put("t", "html")
            .put("c", "Club").put("a", 1L).put("u", over.until))).put("waiting", JSONObject()).toString()).commit()
        signIn(null); signIn("a")
        assertTrue(Saves.rows.isEmpty()); assertNull("the day is over, with no internet too", wait { AppData.code("p|0") })
    }

    @Test fun anAppThatFolenzoTookDownStopsAtOnce() {
        added(); cloudSays(5); Saves.refresh(); settle(); Saves.refresh(); settle()
        assertEquals("<p>app", wait { lastDay("p|0") }!!.decodeToString())
        cloudSays(null)
        assertNull(wait { lastDay("p|0") }); settle()
        assertNull(wait { AppData.code("p|0") })
    }

    @Test fun aBookmarkedAppIsOnThePhoneBeforeItWasEverOpened() {
        val page = "<p>app".toByteArray()
        Api.fake = { _, path, _ -> if ("download" in path) JSONObject().put("kind", "file").put("url", "u").put("sha256", Api.sha256(page)) else if (path == "/me/saves") throw java.io.IOException() else JSONObject() }
        Api.fakeBytes = { page }
        FileBytes.clear()
        val p = Seen.keep(Api.postsOf(JSONObject().put("items", JSONArray().put(JSONObject().put("id", "k").put("community_id", "c").put("community_name", "Club").put("title", "k").put("kind", "file").put("sha256", Api.sha256(page))
            .put("files", JSONArray().put(JSONObject().put("index", 0).put("name", "k").put("mime", "text/html").put("size", 6))))).toString()).items.first().first)
        Saves.toggle(p, p.files[0]); settle(); settle()
        assertEquals("<p>app", wait { AppData.code("k|0") }!!.decodeToString())
        Api.fakeBytes = null; FileBytes.clear()
    }

    @Test fun aBrokenFileStartsEmptyInsteadOfCrashing() {
        bookmark("p"); open("p|0").keep("rent 900"); settle()
        files()[0].writeBytes(ByteArray(40))
        assertNull(open("p|0").start)
    }

    @Test fun deletingTheAccountOrTheFileTakesItsDataToo() {
        val f = wait { SpaceFiles.add("Mine", "text/html", "<p>".toByteArray()) }
        open(f.id).keep("mine"); bookmark("p"); open("p|0").keep("rent 900"); settle()
        assertEquals(2, files().size)
        SpaceFiles.hide(f.id); ShadowLooper.idleMainLooper(60, TimeUnit.SECONDS); settle()
        assertEquals(1, files().size)
        AppData.erase(); settle()
        assertTrue(files().isEmpty())
    }
}
