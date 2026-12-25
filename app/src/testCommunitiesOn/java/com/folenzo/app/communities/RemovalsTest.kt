package com.folenzo.app.communities

import android.app.Application
import android.app.job.JobScheduler
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.folenzo.app.ui.UndoNote
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** A delete reaches the server when folenzo was closed or offline during Undo, and nothing else is deleted with it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RemovalsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val gone = java.util.Collections.synchronizedList(mutableListOf<String>())
    private var answer: Exception? = null
    private var status = "draft"
    private val post = Publication(PUB)

    private fun Publication(id: String): com.folenzo.app.communities.Publication = kotlinx.coroutines.runBlocking { Api.fake = { _, _, _ -> JSONObject().put("publication", row(id, "ready")) }; Api.publication(id) }
    private fun row(id: String, status: String) = JSONObject().put("id", id).put("community_id", "pme").put("title", "Notes").put("kind", "file").put("mime", "text/plain").put("status", status)
    private fun after(ms: Long) = repeat(6) { ShadowLooper.idleMainLooper(if (it == 0) ms else 0, TimeUnit.MILLISECONDS); Thread.sleep(15) }
    /** The test's clock moves the app on, but not the time of day the list goes by. */
    private fun undoIsLongOver() { list().edit().putString(PUB, "POST|1").commit() }
    private fun list(uid: String = "me") = app.getSharedPreferences("folenzo_removals_$uid", Context.MODE_PRIVATE)

    @Before fun setUp() {
        listOf("me", "you").forEach { list(it).edit().clear().commit() }
        Api.fake = { method, path, _ ->
            answer?.let { throw it }
            if (method == "DELETE") gone += path
            JSONObject().put("publication", row(path.substringAfterLast('/'), status))
        }
        PostActs.deleted.clear(); Removals.init(app); Removals.use("me")
    }
    @After fun tearDown() { Removals.erase(); Removals.use(null); PostActs.deleted.clear(); UndoNote.clear(); Api.fake = null }

    @Test fun itGoesWhenUndoIsOver() {
        PostActs.delete(post)
        assertTrue("written down at once", list().contains(PUB)); assertNotNull(app.getSystemService(JobScheduler::class.java).getPendingJob(RemovalJob.ID))
        after(4_000); assertEquals(emptyList<String>(), gone.toList())
        after(1_500); assertEquals(listOf("/publications/p9"), gone.toList()); assertTrue(list().all.isEmpty()); assertTrue(PUB in PostActs.deleted)
    }

    @Test fun undoKeepsThePost() {
        PostActs.delete(post); after(2_000)
        UndoNote.now!!.undo!!.invoke()
        after(9_000); Removals.use("me"); after(6_000)
        assertTrue(gone.isEmpty()); assertTrue(list().all.isEmpty()); assertFalse(PUB in PostActs.deleted)
    }

    /** What a closed app leaves behind is only its list. */
    @Test fun closedDuringUndoItGoesTheNextTime() {
        list().edit().putString(PUB, "POST|${System.currentTimeMillis() - 1}").putString("d3", "COMMENT|1").commit()
        Removals.use("me"); assertTrue("it stays out of sight", PUB in PostActs.deleted)
        after(0); assertEquals(setOf("/publications/p9", "/discussions/d3"), gone.toSet()); assertTrue(list().all.isEmpty())
    }

    @Test fun androidSendsItWithTheAppClosed() {
        val job = Robolectric.buildService(RemovalJob::class.java).create().get()
        list().edit().putString(PUB, "POST|1").commit()
        job.onStartJob(org.robolectric.util.ReflectionHelpers.newInstance(android.app.job.JobParameters::class.java))
        repeat(6) { runCatching { ShadowLooper.idleMainLooper() }; Thread.sleep(15) }
        assertEquals(listOf("/publications/p9"), gone.toList())
    }

    @Test fun offlineItWaitsAndStaysHidden() {
        answer = java.io.IOException("no network")
        PostActs.delete(post); after(5_500)
        assertTrue(list().contains(PUB)); assertTrue(PUB in PostActs.deleted); assertTrue("as soon as you're connected" in UndoNote.now!!.text)
        answer = null; undoIsLongOver(); Removals.use("me"); after(0)
        assertEquals(listOf("/publications/p9"), gone.toList()); assertTrue(list().all.isEmpty())
    }

    @Test fun aRefusalBringsItBack() {
        answer = ApiError(403, "You can't do that here")
        PostActs.delete(post); after(5_500)
        assertFalse(PUB in PostActs.deleted); assertTrue(list().all.isEmpty()); assertEquals("You can't do that here", UndoNote.now?.text)
    }

    @Test fun goneAlreadyIsDone() {
        answer = ApiError(404, "Not found")
        PostActs.delete(post); after(5_500)
        assertTrue(PUB in PostActs.deleted); assertTrue(list().all.isEmpty())
    }

    @Test fun anotherAccountNeverSendsMine() {
        answer = java.io.IOException("no network"); PostActs.delete(post); after(5_500); answer = null; undoIsLongOver()
        Removals.use("you"); after(6_000); assertTrue(gone.isEmpty()); assertTrue(list().contains(PUB))
        Removals.use("me"); after(0); assertEquals(listOf("/publications/p9"), gone.toList())
    }

    /** folenzo stopped while a post went up: the half of it is taken down, but a post that did go out stays. */
    @Test fun aHalfSentPostIsTakenDown() {
        list().edit().putString("h1", "GOING|0").commit(); Removals.use("me"); after(0)
        assertEquals(listOf("/publications/h1"), gone.toList())
        status = "ready"; list().edit().putString("h2", "GOING|0").commit(); Removals.use("me"); after(0)
        assertEquals(listOf("/publications/h1"), gone.toList()); assertTrue(list().all.isEmpty())
        status = "draft"; Removals.going("h3"); Removals.use("me"); after(6_000)
        assertEquals("one on its way now is left alone", listOf("/publications/h1"), gone.toList()); Removals.posted("h3")
    }

    private companion object { const val PUB = "p9" }
}
