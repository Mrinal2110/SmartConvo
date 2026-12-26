package com.folenzo.app.communities

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.BehindPanel
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.FakeAndroidKeyStore
import com.folenzo.app.ui.MainScreen
import com.folenzo.app.ui.FolenzoTheme
import java.util.Collections
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Which posts count as seen, and when the phone says so. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h800dp-mdpi", application = Application::class)
class PostViewsTest {
    @get:Rule val rule = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val calls = Collections.synchronizedList(mutableListOf<List<String>>())
    private val paths = Collections.synchronizedList(mutableListOf<String>())
    @Volatile private var refuse: Int? = null

    @Before fun setUp() {
        Api.fake = { method, path, body ->
            paths += "$method $path"
            if (path == "/me/seen") { refuse?.let { throw ApiError(it, "no") }; calls += body!!.getJSONArray("ids").let { a -> List(a.length()) { a.getString(it) } } }
            when {
                path == "/app/look" -> JSONObject().put("home", JSONObject())
                path.startsWith("/posts") -> JSONObject().put("items", JSONArray((0 until 4).map(::post)))
                path.startsWith("/me/numbers/posts") -> JSONObject().put("tag", "code").put("seen", 9).put("opened", 3).put("subscribers", 1).put("updated_at", "2026-12-24T18:00:00+00:00")
                    .put("items", JSONArray().put(post(1).put("numbers", JSONObject().put("seen", 9).put("opened", 3).put("useful", 2).put("subscribers", 1).put("comments", 4).put("bookmarks", 5).put("used", 6).put("days", JSONArray(List(14) { it })))))
                path == "/me/numbers" -> JSONObject().put("subscribers", 84).put("week", 9).put("other", 12).put("other_week", 1).put("updated_at", JSONObject.NULL)
                    .put("hashtags", JSONArray().put(JSONObject().put("tag", "study notes").put("posts", 3).put("seen", 900).put("opened", 120).put("subscribers", 48).put("week", 6).put("useful", 7).put("comments", 8).put("bookmarks", 10)
                        .put("weeks", JSONObject().put("seen", JSONArray(listOf(30, 0))).put("opened", JSONArray().put(4).put(JSONObject.NULL)))))
                else -> JSONObject()
            }
        }
        PostViews.read(context); PostViews.clear()
    }

    @After fun tearDown() { PostViews.clear(); Api.fake = null; BehindPanel.open = 0 }

    private fun post(i: Int) = JSONObject().put("id", "h$i").put("community_id", "c1").put("community_handle", "greenfield").put("community_name", "Greenfield School")
        .put("title", "Notice $i").put("kind", "text").put("mime", "text/plain").put("size", 900).put("status", "ready").put("published_at", "2026-12-1${9 - i}T04:00:00+00:00")

    /** Lets what was started finish: the calls run on another thread. */
    private fun settle() = repeat(8) { ShadowLooper.idleMainLooper(); Thread.sleep(15) }
    private fun sentNow(): Set<String> { PostViews.send(); settle(); return calls.flatten().toSet() }

    private lateinit var list: LazyListState
    private var clear by mutableStateOf(true)
    /** Rows of the given heights on a screen of 800, with bars of 100 at the top and the bottom. */
    private fun rows(vararg high: Int) {
        rule.mainClock.autoAdvance = false
        list = LazyListState()
        rule.setContent {
            PostViews.Watch(list, top = { 100f }, foot = { 100 }) { clear }
            LazyColumn(Modifier.height(800.dp), state = list, contentPadding = PaddingValues(top = 100.dp, bottom = 100.dp)) {
                item(key = "note") { Box(Modifier.fillMaxWidth().height(10.dp)) }
                items(high.indices.toList(), key = { "p:r$it" }) { Box(Modifier.fillMaxWidth().height(high[it].dp)) }
            }
        }
        rule.mainClock.advanceTimeBy(50)
    }
    private fun stay(ms: Long) = repeat((ms / 48).toInt()) {
        Snapshot.sendApplyNotifications(); ShadowLooper.idleMainLooper(); rule.mainClock.advanceTimeBy(48); ShadowLooper.idleMainLooper()
    }

    @Test fun halfAPostForASecondCounts() {
        rows(300, 200, 300, 200) // in sight from 100 to 700: r0 and r1 whole, r2 less than half, r3 not at all
        stay(800); assertTrue(sentNow().isEmpty())
        stay(400); assertEquals(setOf("r0", "r1"), sentNow())
    }

    @Test fun scrollingPastDoesNotCount() {
        rows(600, 600, 600, 600)
        rule.runOnUiThread { runBlocking { list.scrollToItem(1) } }; stay(400)
        rule.runOnUiThread { runBlocking { list.scrollToItem(3) } }; stay(1_200)
        assertEquals(setOf("r2"), sentNow())
    }

    @Test fun aPostTallerThanTheScreenCountsWhenItFillsHalfOfIt() {
        rows(3000, 200); stay(1_200)
        assertEquals(setOf("r0"), sentNow())
    }

    @Test fun nothingCountsUnderAPanel() {
        BehindPanel.open = 1
        rows(300, 200); stay(1_500); assertTrue(sentNow().isEmpty())
        BehindPanel.open = 0; clear = false; stay(1_500); assertTrue(sentNow().isEmpty())
        clear = true; stay(1_500); assertEquals(setOf("r0", "r1"), sentNow())
    }

    @Test fun waitsForTheHourOrForAUseful() {
        PostViews.saw("a"); PostViews.saw("b"); settle()
        assertTrue(calls.isEmpty())
        runBlocking { Api.mark("a", "useful", true) }; settle()
        assertEquals(listOf(listOf("a", "b")), calls.toList())
        PostViews.saw("a"); PostViews.saw("c"); settle(); assertEquals(1, calls.size) // a was sent before
        ShadowLooper.idleMainLooper(59, java.util.concurrent.TimeUnit.MINUTES); settle(); assertEquals(1, calls.size)
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.MINUTES); settle(); assertEquals(listOf("c"), calls.last())
        PostViews.saw("d"); runBlocking { Api.save("d", true, 0) }; settle(); assertEquals(listOf("d"), calls.last())
    }

    @Test fun whatDidNotGetThroughIsKeptOnThePhone() {
        refuse = 503
        PostViews.saw("a"); assertTrue(sentNow().isEmpty())
        PostViews.read(context) // folenzo opens again
        refuse = null
        assertEquals(setOf("a"), sentNow())
        PostViews.read(context); PostViews.saw("a"); PostViews.send(); settle()
        assertEquals(1, calls.size) // also after opening again it isn't sent twice
    }

    @Test fun aRefusedOneIsLetGo() {
        refuse = 422; PostViews.saw("a"); sentNow(); refuse = null
        assertTrue(sentNow().isEmpty())
    }

    @Test fun goesInHundredsAndNotForAnotherAccount() {
        repeat(230) { PostViews.saw("x$it") }; sentNow()
        assertEquals(listOf(100, 100, 30), calls.map { it.size })
        PostViews.saw("mine"); HomeCache.clear(context); calls.clear()
        assertTrue(sentNow().isEmpty())
        PostViews.read(context); assertTrue(sentNow().isEmpty())
    }

    @Test fun homeSaysWhatItShowed() {
        FakeAndroidKeyStore.install()
        android.provider.Settings.Global.putFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        repeat(200) { if (vm.busy) { ShadowLooper.idleMainLooper(); Thread.sleep(20) } }
        HomeCache.clear(context); HomeCache.use(context, "a")
        rule.setContent { FolenzoTheme(false) { androidx.compose.material3.Surface(color = Bg) { MainScreen(vm) } } }
        fun on() = repeat(20) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        on(); sentNow().let { assertTrue("$it", "h0" in it && "h3" !in it) }
        rule.onAllNodesWithContentDescription("My Space").onLast().performClick(); on()
        PostViews.clear(); calls.clear(); on()
        assertTrue(sentNow().isEmpty()) // Home is kept ready beside My Space, and nobody looks at it
        rule.onAllNodesWithContentDescription("folenzo").onLast().performClick(); on()
        assertTrue("h0" in sentNow())
        HomeCache.clear(context)
    }

    @Test fun readsTheNumbers() {
        val n = runBlocking { Api.myNumbers() }
        assertEquals(84, n.subscribers); assertEquals(12, n.other); assertNull(n.updatedAt)
        val h = n.hashtags.single()
        assertEquals(listOf(3, 900, 120, 48, 6, 7, 8, 10), listOf(h.posts, h.seen, h.opened, h.subscribers, h.week, h.useful, h.comments, h.bookmarks))
        assertEquals(30 to 0, h.weeks["seen"]); assertEquals(4 to null, h.weeks["opened"]); assertNull(h.weeks["useful"])
        val p = runBlocking { Api.myPostNumbers("study notes") }
        assertTrue(paths.last().startsWith("GET /me/numbers/posts?hashtag=study"))
        assertEquals("h1", p.items.single().first.id); assertEquals(PostNumbers(9, 3, 2, 1, 4, 5, List(14) { it }, used = 6), p.items.single().second)
    }

    @Test fun subscribingSaysWhatBroughtThem() {
        runBlocking { Api.followPerson("asha", "p1", "study notes"); Api.followPerson("asha"); runCatching { Api.follow("c1", post = "p1") } }
        assertTrue(paths[0].startsWith("PUT /people/asha/follow?post=p1&hashtag=study"))
        assertEquals("PUT /people/asha/follow", paths[1]); assertEquals("PUT /communities/c1/follow?post=p1", paths[2])
    }
}
