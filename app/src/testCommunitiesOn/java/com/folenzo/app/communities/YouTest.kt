package com.folenzo.app.communities

import androidx.compose.ui.semantics.getOrNull
import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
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

/** Community of 24 Dec: You, the Community page, search, the hashtag page and people's pages. Pictures land in app/build/screens/y-*.png. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi", application = Application::class)
class YouTest {
    @get:Rule val rule = createComposeRule()
    private val calls = mutableListOf<String>()
    private val opened = mutableListOf<Pair<String, String>>()
    private var bare = false
    private var counted = true

    private fun post(id: String, title: String, kind: String, tag: String, pages: Int? = null, status: String = "ready") = JSONObject().put("id", id)
        .put("community_id", "me").put("community_handle", "arvind_reads").put("community_name", "Arvind Bhaskar").put("personal", true).put("title", title)
        .put("kind", if (kind == "text") "text" else "file").put("mime", when (kind) { "code" -> "text/html"; "pdf" -> "application/pdf"; else -> "text/plain" })
        .put("size", 900).put("status", status).put("published_at", java.time.OffsetDateTime.now().minusDays((id.last() - '0').toLong()).toString()).put("hashtags", JSONArray().put(tag))
        .put("pages", pages ?: JSONObject.NULL)

    private val mine = listOf(post("w1", "Birthday invite", "code", "code"), post("w2", "Baking bread at home", "text", "recipes"), post("w3", "Multiplication race", "code", "code"),
        post("w4", "Term 2 exam timetable", "pdf", "exams", 2), post("w5", "Times table clock", "code", "code"), post("w6", "Dal for six", "text", "recipes"))
    private val brought = listOf(31, 14, 11, 11, 6, 5)

    private fun numbers(i: Int, seen: Int) = JSONObject().put("seen", seen).put("opened", seen / 4).put("useful", seen / 20).put("subscribers", brought[i]).put("comments", 2).put("bookmarks", 3)
        .put("days", JSONArray(List(14) { if (it < 7) 0 else 40 - it * 2 }))

    private fun tag(t: String, seen: Int, opened: Int, subs: Int, week: Int, now: Int, last: Int?) = JSONObject().put("tag", t).put("posts", 2).put("seen", seen).put("opened", opened)
        .put("useful", opened / 5).put("comments", 4).put("bookmarks", 9).put("subscribers", subs).put("week", week)
        .put("weeks", JSONObject().put("seen", JSONArray().put(now).put(last ?: JSONObject.NULL)).put("opened", JSONArray().put(12).put(9)))

    private fun community(id: String, name: String, role: String = "reader") = JSONObject().put("id", id).put("handle", id).put("name", name).put("description", "Notices, timetables and notes")
        .put("verified", true).put("followers", 412).put("publications", 9).put("role", role)

    private fun person(u: String, name: String, followers: Int) = JSONObject().put("username", u).put("name", name).put("bio", "Maps, streets and how towns work.").put("followers", followers).put("place", "Kochi")

    private fun answer(m: String, p: String): JSONObject = when {
        p.startsWith("/me/numbers/posts") -> JSONObject().put("seen", 1325).put("opened", 312).put("subscribers", 48).put("updated_at", if (counted) java.time.OffsetDateTime.now().minusMinutes(20).toString() else JSONObject.NULL)
            .put("items", JSONArray().apply { mine.forEachIndexed { i, x -> if (!bare && ("hashtag=code" !in p || "code" in x.getJSONArray("hashtags").toString())) put(JSONObject(x.toString()).put("numbers", numbers(i, 900 / (i + 1)))) } })
        p.startsWith("/me/numbers") -> JSONObject().put("subscribers", if (bare) 0 else 84).put("week", if (bare) 0 else 24).put("updated_at", if (counted) "2026-12-24T05:00:00+00:00" else JSONObject.NULL)
            .put("hashtags", if (bare) JSONArray() else JSONArray().put(tag("code", 1325, 312, 48, 14, 250, 309)).put(tag("recipes", 700, 184, 19, 5, 126, 100)).put(tag("exams", 300, 96, 11, 3, 8, 3)).put(tag("short stories", 90, 41, 6, 2, 30, null)))
        p.startsWith("/me/publications") -> JSONObject().put("items", if (bare) JSONArray() else JSONArray(mine + post("d1", "Rain on glass", "code", "code", status = "draft")))
        p.startsWith("/me/profile") -> JSONObject().put("name", "Arvind Bhaskar").put("username", "arvind_reads").put("bio", "Notes, recipes and interactive web pages built for students.").put("setup_done", true).put("place", "Hyderabad")
            .put("communities", if (bare) JSONArray() else JSONArray().put(community("c1", "Greenfield School", "owner")))
        p.startsWith("/me/analytics") -> JSONObject().put("useful", JSONObject().put("this_week", 5).put("last_week", 1))
        p.startsWith("/me/inbox") -> JSONObject().put("items", JSONArray().put(JSONObject().put("id", "n1").put("title", "Dal").put("community_id", "me").put("kind", "new_follower").put("read", false)))
        p.startsWith("/me/subs") -> JSONObject().put("made", 1).put("communities_total", 3).put("items", if (bare) JSONArray() else JSONArray()
            .put(JSONObject().put("kind", "person").put("person", JSONObject().put("username", "kabir_sethi").put("name", "Kabir Sethi")).put("last", post("k0", "Split the bill", "code", "code")))
            .put(JSONObject().put("kind", "person").put("person", JSONObject().put("username", "ananya").put("name", "Ananya Rao")).put("last", post("k2", "The last tea stall", "pdf", "short stories", 3)))
            .put(JSONObject().put("kind", "community").put("mine", true).put("community", community("c1", "Greenfield School", "owner")).put("last", post("k3", "School closed Friday for annual day", "text", "school").put("category", "notice")))
            .put(JSONObject().put("kind", "community").put("community", community("c5", "Stats Club").put("following", true)).put("last", JSONObject.NULL)))
        p.startsWith("/me/circle") -> JSONObject().put("news", if (bare) JSONArray() else JSONArray()
            .put(JSONObject().put("when", "today").put("at", java.time.OffsetDateTime.now().minusHours(2).toString()).put("count", 1).put("person", JSONObject().put("username", "dev_menon").put("name", "Dev Menon")).put("community", JSONObject.NULL))
            .put(JSONObject().put("when", "today").put("at", java.time.OffsetDateTime.now().minusHours(5).toString()).put("count", 1).put("person", JSONObject().put("username", "gita_rao").put("name", "Gita Rao")).put("community", JSONObject().put("id", "c1").put("name", "Greenfield School")))
            .put(JSONObject().put("when", "yesterday").put("at", java.time.OffsetDateTime.now().minusHours(26).toString()).put("count", 5).put("person", JSONObject.NULL).put("community", JSONObject().put("id", "c1").put("name", "Greenfield School")))
            .put(JSONObject().put("when", "week").put("at", java.time.OffsetDateTime.now().minusDays(4).toString()).put("count", 12).put("person", JSONObject.NULL).put("community", JSONObject.NULL)))
            .put("people", if (bare) JSONArray() else JSONArray()
                .put(JSONObject().put("username", "rohan_das").put("name", "Rohan Das").put("hashtags", JSONArray(listOf("code", "exams", "recipes"))).put("post", post("r1", "Fractions as pizza", "code", "code").put("community_name", "Rohan Das").put("community_handle", "rohan_das")))
                .put(JSONObject().put("username", "gita_rao").put("name", "Gita Rao").put("hashtags", JSONArray(listOf("exams"))).put("post", post("r2", "Class 8 science notes", "pdf", "exams", 14).put("community_name", "Gita Rao").put("community_handle", "gita_rao")))
                .put(JSONObject().put("username", "meera").put("name", "Meera S").put("hashtags", JSONArray(listOf("recipes"))).put("post", post("r3", "Lemon rice", "text", "recipes").put("community_name", "Meera S"))))
        p.contains("/publications") && p.startsWith("/people/") -> JSONObject().put("items", JSONArray(mine.filter { "about=" !in p || p.substringAfter("about=") in it.getJSONArray("hashtags").toString() }))
        p.startsWith("/people?") -> JSONObject().put("people", JSONArray().put(person("kabir_sethi", "Kabir Sethi", 4)).put(person("meera", "Meera S", 88).put("you_follow", true)))
        p.endsWith("/follow") -> if (p.startsWith("/people")) person("dev_menon", "Dev Menon", 97).put("you_follow", m == "PUT") else JSONObject().put("topic", "t")
        p.startsWith("/people/") -> (if ("arvind" in p) person("arvind_reads", "Arvind Bhaskar", 84).put("me", true) else person("dev_menon", "Dev Menon", if (bare) 3 else 96)).put("posts", JSONArray(mine.take(3)))
            .put("communities", JSONArray().put(community("c1", "Greenfield School")))
            .put("work", JSONObject().put("posts", 6).put("useful", 44).put("hashtags", JSONArray().put(JSONObject().put("tag", "code").put("posts", 3)).put(JSONObject().put("tag", "recipes").put("posts", 2)).put(JSONObject().put("tag", "exams").put("posts", 1))))
        p.startsWith("/search") -> JSONObject().put("results", JSONArray().put(community("c2", "Green Valley School")))
        else -> JSONObject()
    }

    private lateinit var host: CommunitiesHost

    @Before fun setUp() {
        ApplicationProvider.getApplicationContext<Application>().getSharedPreferences("folenzo_you", 0).edit().putBoolean("told subscribe ${Folenzo.uid}", true).commit() // the first-time question has its own test
        FakeAndroidKeyStore.install()
        You.clear(); Seen.clear(); HomeCache.hasActivity = true; com.folenzo.app.ui.DockFilter.place = com.folenzo.app.ui.TAB_COMMUNITY
        Api.fake = { m, p, _ -> calls += "$m $p"; answer(m, p) }
        Folenzo.verified.value = true
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        vm.updateKeywords(listOf("code", "recipes", "exams", "short stories", "physics", "history", "school"))
        host = CommunitiesHost(vm, {}, open = { r, a -> opened += r to a })
    }
    @After fun tearDown() { You.clear(); com.folenzo.app.ui.UndoNote.clear(); Api.fake = null }

    private fun settle(n: Int = 20) { repeat(n) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(25) }; rule.waitForIdle() }
    private fun show(dark: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent { FolenzoTheme(dark) { androidx.compose.material3.Surface(color = Bg) { Box { content() } } } }
        settle()
    }
    /** In a test nothing moves by itself, so what lives behind measures the page once more here, as it does twice a second on a phone. */
    private fun picture(name: String) {
        com.folenzo.app.ui.BehindPanel.open++; settle(2); com.folenzo.app.ui.BehindPanel.open--; settle(2)
        rule.onRoot().captureRoboImage("build/screens/y-$name.png")
    }

    @Test fun youLight() {
        show { CommunityHome(host) }
        picture("you")
        rule.onNodeWithText("84").assertIsDisplayed(); rule.onNodeWithText("+24 this week").assertIsDisplayed()
        rule.onNodeWithText("Birthday invite brought the most people.").assertExists()
        rule.onNodeWithText("15 in 100 who open #Code posts subscribe.").assertExists()
        rule.onNode(androidx.compose.ui.test.SemanticsMatcher("New post") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == "New post" }).performClick()
        assertEquals("publish" to "|you", opened.last())
        rule.onNodeWithText("Saved").performScrollTo(); settle(6); picture("you-end")
        rule.onNodeWithText("Greenfield School").assertExists()
        rule.onNodeWithText("1 new").assertExists()
    }
    @Test fun youDark() { show(true) { CommunityHome(host) }; picture("you-dark") }
    @Test @Config(qualifiers = "w360dp-h740dp-xhdpi") fun youOnANarrowPhone() { show { CommunityHome(host) }; picture("you-360") }

    @Test fun slidingTheCircleGoesToTheNextHashtag() {
        show { CommunityHome(host) }
        val circle = rule.onNodeWithContentDescription("#Code: seen 1,325, opened 312, useful 62, subscribed 48. Choose what the circle shows")
        circle.performTouchInput { swipeLeft(startX = centerX + 60f, endX = centerX - 200f) }
        settle()
        rule.onNodeWithContentDescription("#Recipes: seen 700, opened 184, useful 36, subscribed 19. Choose what the circle shows").assertExists()
        rule.onNodeWithContentDescription("#Recipes, seen up 26% from last week. Open your posts").performClick()
        assertEquals("my-hashtag" to "recipes", opened.last())
        picture("you-second")
    }

    @Test fun theBlocksShowTheNumberYouPick() {
        show { CommunityHome(host) }
        rule.onNodeWithContentDescription("#Code, seen down 19% from last week. Open your posts").assertExists()
        rule.onNodeWithText("against last week").performClick(); settle(5)
        rule.onNodeWithText("Bookmarks").assertExists()
        picture("you-menu")
        rule.onAllNodesWithText("Opened").onFirst().let { }
        rule.onNodeWithText("Change against last week").assertExists()
    }

    @Test fun beforeViewsAreCountedSeenIsLeftOut() {
        counted = false
        show { CommunityHome(host) }
        rule.onNodeWithContentDescription("#Code: opened 312, useful 62, subscribed 48. Choose what the circle shows").assertExists()
        rule.onNodeWithText("Seen").assertDoesNotExist()
        picture("you-no-seen")
    }

    @Test fun nobodyYet() {
        bare = true
        show { CommunityHome(host) }
        picture("you-new")
        rule.onNodeWithText("Nobody yet.", substring = true).assertIsDisplayed()
        rule.onNode(androidx.compose.ui.test.SemanticsMatcher("New post") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == "New post" }).performClick()
        assertEquals("publish" to "|you", opened.last())
    }

    /** The switch is gone: Post stands where the round + was, and only your own page is shown. */
    @Test fun noSwitchAndThreeTotals() {
        show { CommunityHome(host) }
        rule.onNodeWithText("Public view").assertDoesNotExist(); rule.onNodeWithText("Self view").assertDoesNotExist()
        rule.onNodeWithText("Hashtags you follow").performScrollTo(); settle(5)
        picture("you-hashtags")
    }

    @Test fun communityPage() {
        show { CommunityHome(host) }
        com.folenzo.app.ui.DockFilter.community = 1; settle() // what its place in the bar does
        picture("circle")
        rule.onNodeWithText("Dev Menon subscribed to you").assertIsDisplayed()
        rule.onNodeWithText("Gita Rao joined you through Greenfield School").assertExists()
        rule.onNodeWithText("5 people joined you through Greenfield School").assertExists(); rule.onNodeWithText("This week").assertExists()
        rule.onNodeWithText("Dev Menon subscribed to you").performClick(); assertEquals("person" to "dev_menon", opened.last())
        rule.onNodeWithText("Also posts in #Code, #Exams, #Recipes").assertExists()
        rule.onNodeWithText("Your communities").performScrollTo(); settle(5); picture("circle-end")
        rule.onNodeWithText("Split the bill · code pin").assertExists(); rule.onNodeWithText("Creator").assertDoesNotExist()
        rule.onNodeWithText("Kabir Sethi").performClick(); assertEquals("person" to "kabir_sethi", opened.last())
        rule.onNodeWithText("+ New").performClick()
        assertEquals("create" to "", opened.last())
    }
    @Test fun communityPageDark() { You.place = 1; show(true) { CommunityHome(host) }; picture("circle-dark") }
    @Test fun communityPageWithNobodyNew() {
        bare = true; You.place = 1; show { CommunityHome(host) }; picture("circle-bare")
        rule.onNodeWithText("Nobody new this week.").assertExists(); rule.onNodeWithText("Subscribe to someone from their post on Home.").assertExists()
    }

    /** They may see my name: said once, before the first time. */
    @Test fun subscribingSaysOnceThatTheySeeMyName() {
        told(false); You.place = 1; show { CommunityHome(host) }
        rule.onAllNodesWithText("Subscribe").onFirst().performClick(); settle(8)
        rule.onNodeWithText("Subscribe to Rohan Das?").assertExists(); rule.onNodeWithText("They may see your name. We say this once.").assertExists()
        assertTrue(calls.none { it.startsWith("PUT") })
        rule.onNodeWithText("Cancel").performClick(); settle(8); assertTrue(calls.none { it.startsWith("PUT") })
        rule.onAllNodesWithText("Subscribe").onFirst().performClick(); settle(8)
        rule.onNode(androidx.compose.ui.test.hasText("Subscribe") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())).performClick(); settle(10)
        assertTrue(calls.any { it.startsWith("PUT /people/rohan_das/follow?post=r1") })
        rule.onAllNodesWithText("Subscribe").onFirst().performClick(); settle(8) // the next one goes at once
        assertTrue(calls.any { it.startsWith("PUT /people/gita_rao/follow") })
    }
    private fun told(yes: Boolean) = ApplicationProvider.getApplicationContext<Application>().getSharedPreferences("folenzo_you", 0).edit().putBoolean("told subscribe ${Folenzo.uid}", yes).commit()

    @Test fun theOwnNameTypesTheUsernameAndGoesBack() {
        show { CommunityHome(host) }
        rule.onNodeWithText("@arvind_reads", substring = true).assertExists() // read out once with the name
        rule.onNodeWithText("Hyderabad").assertExists()
        assertEquals(listOf("👩‍🏫", "a", "é"), lettersOf("👩‍🏫aé"))
        assertEquals(7_000L, nameHold(7)); assertEquals(3_000L, nameHold(0)); assertEquals(60_000L, nameHold(999))
    }

    @Test fun searchStretchesOutAndSubscribes() {
        show { CommunityHome(host) }
        rule.onNodeWithContentDescription("Search").performClick(); settle(5)
        rule.onNodeWithContentDescription("Search Community").performTextInput("green"); settle()
        picture("search")
        rule.onNodeWithText("Green Valley School").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText("412 subscribers").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("@kabir_sethi").assertExists()
        assertEquals(1, rule.onAllNodesWithText("Subscribed").fetchSemanticsNodes().size)
        rule.onAllNodesWithText("Subscribe").onFirst().performClick(); settle(8)
        assertTrue("PUT /communities/c2/follow" in calls.joinToString("\n"))
        assertEquals(2, rule.onAllNodesWithText("Subscribed").fetchSemanticsNodes().size)
    }

    @Test fun yourPostsUnderAHashtag() {
        show { MyHashtagPage(host, "code") }
        picture("hashtag")
        rule.onNodeWithText("Your 3 posts. Only you see these numbers").assertIsDisplayed()
        rule.onNodeWithText("People who saw it, day by day").assertIsDisplayed()
        rule.onNodeWithText("Open the post").performClick()
        assertEquals("publication" to "w1", opened.last())
    }
    @Test fun yourPostsUnderAHashtagDark() { show(true) { MyHashtagPage(host, "code") }; picture("hashtag-dark") }

    @Test fun anotherPerson() {
        show { PersonPage(host, "dev_menon") }
        picture("person")
        rule.onNodeWithText("96").assertIsDisplayed()
        Came.from(Seen.publications["w1"]!!.copy(communityHandle = "dev_menon"), "code")
        rule.onNodeWithText("Subscribe").performClick(); settle(8)
        assertTrue(calls.any { it == "PUT /people/dev_menon/follow?post=w1&hashtag=code" })
        rule.onNodeWithText("97").assertExists(); rule.onNodeWithText("Subscribed").assertExists()
        rule.onRoot().performTouchInput { swipeUp() }; settle(8)
        picture("person-scrolled")
    }
    @Test fun fewSubscribersAreNotShownToOthers() { bare = true; show { PersonPage(host, "dev_menon") }; rule.onNodeWithText("subscribers").assertDoesNotExist(); rule.onNodeWithText("found useful").assertExists() }

    @Test fun lockedOutOfCommunityStillHasYou() { show { YouAlone(host) }; picture("you-alone"); rule.onNodeWithText("84").assertIsDisplayed(); rule.onNodeWithContentDescription("Back").assertExists() }

    @Test fun howNumbersAreSaid() {
        assertEquals("New", changeOf(4, null).text); assertEquals("None yet", changeOf(0, null).text); assertEquals("Same", changeOf(3, 3).text)
        assertEquals("+5", changeOf(8, 3).text); assertEquals("−2", changeOf(1, 3).text); assertEquals(0, changeOf(8, 3).way)
        assertEquals("19%" to -1, changeOf(250, 309).let { it.text to it.way }); assertEquals("1%", changeOf(1001, 1000).text)
        assertEquals("1,24,424", shortNumber(124424)); assertEquals("12.4 lakh", shortNumber(1_240_000)); assertEquals("1.2 crore", shortNumber(12_000_000))
        assertEquals("Fewer than 1", in100(1, 400)); assertEquals(null, in100(1, 0))
        assertEquals(listOf(1f, 0.5f, 0f), reach(listOf(100, 25, 0), 100)); assertEquals(0.07f, reach(listOf(100000, 1), 100000)[1])
        fun h(t: String, o: Int, s: Int, w: Int) = HashtagScore(t, 1, o * 3, o, s, w)
        assertTrue(nextStep(listOf(h("code", 300, 48, 4)), 0, 48).startsWith("Your strongest"))
        assertTrue(nextStep(listOf(h("code", 300, 48, 4), h("exams", 90, 11, 0)), 1, 59).startsWith("Nobody new"))
        assertTrue(nextStep(listOf(h("code", 30, 4, 4)), 0, 4).startsWith("Too early"))
    }
}
