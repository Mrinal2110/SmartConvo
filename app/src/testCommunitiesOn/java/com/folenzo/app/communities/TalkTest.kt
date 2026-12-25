package com.folenzo.app.communities

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.FakeAndroidKeyStore
import com.folenzo.app.ui.FolenzoTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Comments on a paragraph with their chains, Post as, New post from You, communities and Activity (24 Dec). Pictures: app/build/screens/t-*.png. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi", application = Application::class)
class TalkTest {
    @get:Rule val rule = createComposeRule()
    private val calls = mutableListOf<Triple<String, String, JSONObject?>>()
    private val opened = mutableListOf<Pair<String, String>>()
    private var runs = true
    private var subscribedHere = false

    private val text = "Bread needs flour, water, salt and time.\n\n## The recipe\n\nMix 500 grams of flour with 350 grams of water, two teaspoons of salt and a pinch of yeast. Cover it and leave it overnight.\n\nIn the morning, fold it three times and let it rise for an hour. Bake it hot, in a pot with a lid, for forty minutes."
    private fun talk(id: String, who: String, says: String, to: String? = null, mine: Boolean = false, gone: Boolean = false) = JSONObject().put("id", id).put("passage", "b3").put("text", if (gone) "" else says)
        .put("name", "x").put("username", if (gone) JSONObject.NULL else who).put("publisher", false).put("mine", mine).put("reply_to", to ?: JSONObject.NULL).put("created_at", "2026-12-20T05:00:0${id.last()}+00:00").apply { if (gone) put("deleted", true) }
    private val talks = listOf(talk("t1", "ananya_rao", "He is based on a real man at Kacheguda station."), talk("t2", "", "", "t1", gone = true), talk("t3", "ananya_rao", "No. He moved to his son's shop when they rebuilt the platform.", "t2"),
        talk("t4", "kabir_sethi", "Then the ending is kinder than what happened.", "t3"), talk("t5", "arvind_reads", "Or sadder. He never says he is leaving.", "t4", mine = true), talk("t6", "meera", "The whole man in one line."))

    private fun community(id: String, name: String, role: String) = JSONObject().put("id", id).put("handle", id).put("name", name).put("description", "Notices, timetables and notes for parents and students.")
        .put("verified", true).put("followers", 412).put("publications", 23).put("role", role).put("following", subscribedHere).put("owner", "arvind_reads")
    private fun file(id: String, title: String) = JSONObject().put("id", id).put("community_id", "c1").put("community_handle", "greenfield").put("community_name", "Greenfield School").put("title", title)
        .put("kind", "file").put("mime", "application/pdf").put("size", 9000).put("pages", 2).put("status", "ready").put("published_at", "2026-12-20T05:00:00+00:00").put("sha256", "x")
    private fun article() = JSONObject().put("id", "a1").put("community_id", "me").put("community_handle", "arvind_reads").put("community_name", "Arvind Bhaskar").put("personal", true).put("title", "Baking bread at home")
        .put("kind", "text").put("mime", "text/plain").put("size", text.length).put("status", "ready").put("published_at", "2026-12-20T05:00:00+00:00").put("sha256", Api.sha256(text.toByteArray())).put("discussions", 6)

    private fun answer(m: String, p: String, b: JSONObject?): JSONObject = when {
        p.startsWith("/publications/a1/download") -> JSONObject().put("kind", "text").put("text", text).put("sha256", Api.sha256(text.toByteArray()))
        p.endsWith("/passages") -> JSONObject().put("passages", JSONObject().put("b3", JSONObject().put("discussions", 5)))
        p.contains("/discussions") && m == "POST" -> JSONObject().put("discussion", talk("t9", "arvind_reads", b!!.getString("text"), b.optString("reply_to").ifBlank { null }, mine = true))
        p.contains("/discussions") -> JSONObject().put("items", if ("b3" in p || "?" !in p) JSONArray(talks) else JSONArray())
        p == "/publications/a1" -> JSONObject().put("publication", article())
        p.startsWith("/me/following") -> JSONObject().put("following", JSONArray()).put("owned", if (runs) JSONArray().put(community("c1", "Greenfield School", "owner")) else JSONArray())
        p.startsWith("/me/profile") -> JSONObject().put("name", "Arvind Bhaskar").put("username", "arvind_reads").put("setup_done", true).put("communities", JSONArray())
        p.endsWith("/stats") -> JSONObject().put("documents", 23).put("followers", 412).put("useful", 386).put("doubts", 0)
        p.endsWith("/follow") -> { subscribedHere = m == "PUT"; JSONObject().put("topic", "t") }
        p.startsWith("/communities/c1/publications") -> JSONObject().put("items", JSONArray().put(file("f1", "Term 2 exam timetable")).put(file("f2", "Parent-teacher meeting notes")))
        p.startsWith("/communities/c1") -> community("c1", "Greenfield School", if (runs) "owner" else "reader")
        p.startsWith("/me/inbox") -> JSONObject().put("items", JSONArray()
            .put(JSONObject().put("id", "n1").put("title", "Baking bread at home").put("community_id", "me").put("kind", "new_comment").put("read", false).put("count", 2).put("publication_id", "a1").put("passage", "b3").put("created_at", "2026-12-24T05:00:00+00:00"))
            .put(JSONObject().put("id", "n2").put("title", "x").put("community_id", "me").put("kind", "new_follower").put("read", true).put("count", 2).put("created_at", "2026-12-23T05:00:00+00:00"))
            .put(JSONObject().put("id", "n3").put("title", "Stats Club").put("community_id", "c5").put("kind", "question_answer").put("read", false)))
        else -> JSONObject()
    }

    private fun pub(o: JSONObject) = Api.postsOf(JSONObject().put("items", JSONArray().put(o)).toString()).items.first().first
    private lateinit var host: CommunitiesHost
    @Before fun setUp() {
        ApplicationProvider.getApplicationContext<Application>().getSharedPreferences("folenzo_you", 0).edit().putBoolean("told subscribe ${Folenzo.uid}", true).commit() // the first-time question has its own test
        FakeAndroidKeyStore.install(); You.clear(); Seen.clear(); NewPost.reset(); NewArticle.clear()
        HomeCache.username = "arvind_reads"
        Api.fake = { m, p, b -> calls += Triple(m, p, b); answer(m, p, b) }
        Folenzo.verified.value = true
        host = CommunitiesHost(AppViewModel(ApplicationProvider.getApplicationContext()), {}, open = { r, a -> opened += r to a })
    }
    @After fun tearDown() { You.clear(); PostActs.forget(); NewPost.reset(); NewArticle.clear(); com.folenzo.app.ui.UndoNote.clear(); Api.fake = null; HomeCache.username = null }

    private fun settle(n: Int = 20) { repeat(n) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(25) }; rule.waitForIdle() }
    private fun show(dark: Boolean = false, content: @Composable () -> Unit) { rule.setContent { FolenzoTheme(dark) { androidx.compose.material3.Surface(color = Bg) { Box { content() } } } }; settle() }
    private fun picture(name: String, over: Boolean = false) = (if (over) rule.onAllNodes(isRoot()).onLast() else rule.onAllNodes(isRoot()).onFirst()).captureRoboImage("build/screens/t-$name.png")

    @Test fun aChainStepsInTwiceThenStaysInLine() {
        fun d(id: String, to: String? = null, gone: Boolean = false) = Discussion(id, "b3", "", "", "x", "@$id", false, false, to, null, deleted = gone)
        val rows = chain(listOf(d("a"), d("b", "a"), d("c", "b"), d("e", "c"), d("f", "e"), d("g"), d("h", "g", gone = true), d("i", "g")))
        assertEquals(listOf("a" to 0, "b" to 1, "c" to 2, "e" to 2, "f" to 2, "g" to 0, "i" to 1), rows.map { it.d.id to it.step })
        assertEquals(listOf(null, null, null, "@c", "@e", null, null), rows.map { it.to })
        // Deleted here a moment ago: its place stays while something under it stands.
        assertEquals(listOf("a", "b"), chain(listOf(d("a"), d("b", "a")), setOf("a")).map { it.d.id })
        assertTrue(chain(listOf(d("a"), d("b", "a")), setOf("a", "b")).isEmpty())
        // The comment above it isn't there at all: it still shows.
        assertEquals(1, chain(listOf(d("b", "zz"))).size)
    }

    @Test fun anArticlesParagraphIsTalkedAbout() {
        val p = Seen.keep(pub(article()))
        show { ArticleView(p, open = { r, a -> opened += r to a }, onClose = {}) }
        rule.onNodeWithText("Tap any paragraph to talk about it").assertIsDisplayed()
        rule.onNodeWithContentDescription("5 comments", useUnmergedTree = true).assertExists()
        picture("article")
        rule.onNodeWithText("Mix 500 grams", substring = true).performClick(); settle()
        rule.onNodeWithText("5 comments").assertExists()
        rule.onNodeWithText("Comment deleted").assertExists()
        rule.onNodeWithText("to @ananya_rao").assertExists()
        picture("talk", over = true)
        rule.onAllNodesWithText("Reply").onFirst().performClick(); settle(6)
        rule.onNodeWithText("Replying to @ananya_rao").assertExists()
        rule.onNode(hasSetTextAction()).performTextInput("Thank you")
        rule.onNodeWithContentDescription("Send").performClick(); settle(8)
        val sent = calls.last { it.first == "POST" }
        assertEquals("b3", sent.third!!.getString("passage")); assertEquals("t1", sent.third!!.getString("reply_to"))
        rule.onNodeWithText("6 comments").assertExists()
        picture("talk-sent", over = true)
    }

    /** Master, 24 Dec: who posted hears about a comment, and what happens to it is up to them. */
    @Test fun whoPostedCanDeleteAnyComment() {
        talks.forEach { it.put("can_delete", true) }
        val p = Seen.keep(pub(article()))
        show { ArticleView(p, open = { _, _ -> }, onClose = {}, passage = "b3") }
        settle()
        picture("talk-poster", over = true)
        assertEquals(rule.onAllNodesWithText("Reply").fetchSemanticsNodes().size, rule.onAllNodesWithText("Delete").fetchSemanticsNodes().size) // every one on the screen
        rule.onAllNodesWithText("Delete").onFirst().performClick(); settle(6)
        rule.onNodeWithText("4 comments").assertExists()
    }

    @Test fun talkInTheDark() {
        val p = Seen.keep(pub(article()))
        show(true) { ArticleView(p, open = { _, _ -> }, onClose = {}, passage = "b3") }
        settle()
        rule.onNodeWithText("5 comments").assertExists() // a line of Activity opens it with its comments up
        picture("talk-dark", over = true)
    }

    @Test fun aFilesParagraphIsTalkedAbout() {
        val lib = com.folenzo.app.engine.library.Library("t", com.folenzo.app.engine.library.InMemoryStore())
        val doc = (lib.add(com.folenzo.app.engine.extract.Importer.extract("tea.txt", "THE LAST TEA STALL\n\nEvery evening at six, Raghu lit the stove and the whole platform turned towards the smell of ginger.\n\nHe had run the stall for thirty-one years.".toByteArray(),
            com.folenzo.app.engine.extract.PdfTextSource { error("no pdf") })) as com.folenzo.app.engine.library.CommitResult.Committed).revision
        val p = pub(file("f1", "The last tea stall"))
        show { Reader(p, 0, doc, 0, {}) }
        rule.onNodeWithText("Tap any paragraph to talk about it").assertIsDisplayed()
        picture("file")
        rule.onNodeWithText("Every evening", substring = true).performClick(); settle()
        rule.onNodeWithText("Add a comment").assertExists()
        assertEquals("p0-b0", passageId(0, 0)); assertEquals("b4", passageId(0, 4)); assertEquals("f2-b0", passageId(2, 0))
    }

    @Test fun postAsStartsOnThePersonAndListsTheirCommunities() {
        show { NewPostPage(host, "|you") }
        rule.onNodeWithText("Post as").assertIsDisplayed(); rule.onNodeWithText("Arvind Bhaskar").assertIsDisplayed()
        picture("new-post")
        rule.onNodeWithText("Arvind Bhaskar").performClick(); settle(8)
        picture("post-as", over = true)
        rule.onNodeWithText("Greenfield School").performClick(); settle(8)
        assertEquals("c1", NewPost.community)
        rule.onNodeWithText("Your community").assertIsDisplayed()
        rule.onNodeWithText("Article").performClick(); assertEquals("article" to "c1", opened.last())
        rule.onNodeWithText("Code pin").performClick(); settle(); rule.onNodeWithText("New code pin").assertExists()
    }
    @Test fun postAsIsHiddenForSomeoneWithoutACommunity() {
        runs = false
        show(true) { NewPostPage(host, "") }
        rule.onNodeWithText("Post as").assertDoesNotExist(); rule.onNodeWithText("Code pin").assertDoesNotExist()
        picture("new-post-dark")
    }

    @Test fun yourCommunity() {
        show { CommunityPage(host, "c1") }
        rule.onNodeWithText("subscribers").assertExists(); rule.onNodeWithText("New post").assertExists()
        picture("community-mine")
        rule.onNodeWithContentDescription("More").performClick(); settle(6)
        rule.onNodeWithText("Post a notice").assertExists(); rule.onNodeWithText("Private questions").assertDoesNotExist()
    }
    @Test fun subscribingToACommunity() {
        runs = false
        show { CommunityPage(host, "c1") }
        picture("community")
        rule.onNodeWithText("Subscribe").performClick(); settle()
        assertTrue(calls.any { it.first == "PUT" && it.second.startsWith("/communities/c1/follow") })
        rule.onNodeWithText("Subscribed").assertExists()
        rule.onNodeWithText("Follow", substring = true).assertDoesNotExist()
    }

    @Test fun activitySaysHowManyNeverWho() {
        show { ActivityPage(host) }
        rule.onNodeWithText("2 people subscribed to you").assertExists()
        rule.onNodeWithText("question", substring = true).assertDoesNotExist()
        picture("activity")
        rule.onNodeWithText("2 new comments on Baking bread at home").performClick()
        assertEquals("read" to "a1|0|b3", opened.last())
        rule.onNodeWithText("2 people subscribed to you").performClick(); assertEquals("profile", opened.last().first)
    }
}
