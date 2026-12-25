package com.folenzo.app.communities

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.IOException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The bookmark, which used to work only sometimes: a tap must survive a bad signal, a slow answer and a restart. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SavesTest {
    private val cloud = Collections.synchronizedSet(LinkedHashSet<Int>()) // the files of post "p" the cloud has
    private val sent = Collections.synchronizedList(ArrayList<String>())
    @Volatile private var answer: (String, String) -> JSONObject = ::online

    private fun file(i: Int) = JSONObject().put("index", i).put("name", "File $i").put("mime", "application/pdf").put("size", 1000)
    private fun post() = JSONObject().put("id", "p").put("community_id", "c").put("community_name", "Stats Club").put("title", "File 0").put("kind", "file")
        .put("files", JSONArray().put(file(0)).put(file(1)).put(file(2)))
    private val p by lazy { Api.postsOf(JSONObject().put("items", JSONArray().put(post())).toString()).items.first().first }

    private fun saves() = JSONObject().put("items", JSONArray().apply {
        if (cloud.isNotEmpty()) put(post().put("saved_files", JSONArray(cloud.toList())).put("saved_at", "2026-12-20T05:00:00+00:00"))
    })

    private fun online(method: String, path: String): JSONObject {
        if (path == "/me/saves") return saves()
        sent += "$method $path"
        val n = path.substringAfter("file=").toInt()
        if (method == "PUT") cloud += n else cloud -= n
        return JSONObject()
    }

    /** Lets the background calls finish; [seconds] moves the phone's clock on for the waits between tries. */
    private fun settle(seconds: Long = 0) = repeat(20) {
        Thread.sleep(10); ShadowLooper.idleMainLooper(seconds * 50, TimeUnit.MILLISECONDS)
    }

    @Before fun setUp() {
        Api.fake = { m, path, _ -> answer(m, path) }
        Saves.init(ApplicationProvider.getApplicationContext())
        Saves.use("a"); settle()
    }

    @After fun tearDown() { Saves.erase(); Api.fake = null }

    @Test fun onlyThePickedFileIsSaved() {
        Saves.toggle(p, p.files[1]); settle()
        assertEquals(listOf("p|1"), Saves.rows.map { it.id })
        assertEquals(listOf("PUT /publications/p/save?file=1"), sent)
        Saves.toggle(p, p.files[1]); settle()
        assertTrue(Saves.rows.isEmpty() && cloud.isEmpty())
    }

    @Test fun aTapWithoutSignalStaysAndIsSentLater() {
        answer = { _, _ -> throw IOException("no signal") }
        Saves.toggle(p, p.files[2]); settle()
        assertTrue(Saves.has("p", 2) && cloud.isEmpty())
        answer = ::online
        settle(seconds = 60)
        assertEquals(setOf(2), cloud.toSet())
        assertTrue(Saves.has("p", 2))
    }

    @Test fun aTapSurvivesClosingTheApp() {
        answer = { _, _ -> throw IOException("no signal") }
        Saves.toggle(p, p.files[0]); settle()
        Saves.use(null) // the list is gone from memory, as after a restart
        assertFalse(Saves.has("p", 0))
        answer = ::online
        Saves.use("a"); settle()
        assertTrue(Saves.has("p", 0))
        assertEquals(setOf(0), cloud.toSet())
    }

    @Test fun aSlowListFromTheCloudDoesNotUndoATap() {
        val asked = CountDownLatch(1); val go = CountDownLatch(1); var first = true
        answer = { m, path ->
            if (path == "/me/saves" && first) { first = false; val old = saves(); asked.countDown(); go.await(5, TimeUnit.SECONDS); old } else online(m, path)
        }
        Saves.refresh()
        assertTrue(asked.await(5, TimeUnit.SECONDS))
        Saves.toggle(p, p.files[1]) // while the cloud is still answering with the old, empty list
        settle(); go.countDown(); settle()
        assertTrue(Saves.has("p", 1))
        assertEquals(setOf(1), cloud.toSet())
    }

    @Test fun quickTapsEndAsTheLastOne() {
        repeat(5) { Saves.toggle(p, p.files[0]) }; settle()
        assertTrue(Saves.has("p", 0)); assertEquals(setOf(0), cloud.toSet())
        repeat(3) { Saves.toggle(p, p.files[0]) }; settle()
        assertFalse(Saves.has("p", 0)); assertTrue(cloud.isEmpty())
    }

    @Test fun aRefusedSaveComesBackOutWithTheReason() {
        answer = { m, path -> if (m == "PUT") throw ApiError(404, "Not found") else online(m, path) }
        Saves.toggle(p, p.files[1]); settle()
        assertFalse(Saves.has("p", 1))
        assertEquals("Not found", com.folenzo.app.ui.UndoNote.now?.text)
    }

    @Test fun accountsDoNotShareAList() {
        Saves.toggle(p, p.files[1]); settle()
        cloud.clear()
        Saves.use("b"); settle()
        assertTrue(Saves.rows.isEmpty())
    }
}
