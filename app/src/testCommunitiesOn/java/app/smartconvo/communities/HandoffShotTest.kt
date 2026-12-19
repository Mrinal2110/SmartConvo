package app.smartconvo.communities

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.smartconvo.ui.AppViewModel
import app.smartconvo.ui.Bg
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.FakeAndroidKeyStore
import app.smartconvo.ui.SmartConvoTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.security.MessageDigest

/**
 * Handoff before/after screenshots (throwaway branch, not for main). Same fake server as CommunityShotTest.
 * Screenshots of the Community pages against a fake server, to compare side by side with Bru's kit (07, 09, 10,
 * 11, 13, 14, 16, 18, 19, 20). Run with -Pdore.communities=true:
 * ./gradlew :app:testDebugUnitTest -Pdore.communities=true --tests '*CommunityShotTest*'
 * PNGs land in app/build/screens/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-night-xxhdpi", application = Application::class)
class HandoffShotTest {
    @get:Rule val rule = createComposeRule()

    private val text = "Chapter 21\nThe last light had slipped behind the hills. At the open window, Mira unfolded the map she had kept in her pocket all day.\n\n" +
        "A blue line ran from the edge of town to a small circle by the river. Someone had written a single word beside it.\n\n" +
        "She knew the way home by the sound of the water, long before she could see the lights.\n\n" +
        "For years she had drawn the river as a straight line. Now she noticed every bend."
    private val sha = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun pub(id: String, title: String, category: String, community: String = "Greenfield Library", desc: String = "") = JSONObject()
        .put("id", id).put("community_id", "c1").put("community_handle", "greenfield").put("community_name", community)
        .put("verified", true).put("title", title).put("kind", "text").put("mime", "text/plain").put("size", 900).put("sha256", sha)
        .put("status", "published").put("published_at", "2026-12-16T04:00:00+00:00").put("allow_saving", true).put("category", category)
        .put("description", desc).put("pages", 96).put("discussions", 38).put("saves", 12)
        .put("reactions", JSONObject().put("understood", 31).put("loved", 18).put("doubt", 6))
        .put("contents", JSONArray().put(JSONObject().put("title", "The drawing of the boa").put("page", 3))
            .put(JSONObject().put("title", "The pilot and the prince").put("page", 7)).put(JSONObject().put("title", "The asteroid B-612").put("page", 12)))

    private val community = JSONObject().put("id", "c1").put("handle", "greenfield").put("name", "Greenfield School").put("description", "Notices, timetables and notes for parents and students.")
        .put("verified", true).put("followers", 412).put("publications", 23).put("following", true).put("role", "owner").put("kind", "school")

    private fun person(u: String, name: String, followers: Int, youFollow: Boolean = false) = JSONObject().put("username", u).put("name", name)
        .put("bio", "Notes for students.").put("followers", followers).put("following", 8).put("you_follow", youFollow)

    private fun comm(id: String, name: String, kind: String, followers: Int, following: Boolean = false, verified: Boolean = false) = JSONObject()
        .put("id", id).put("handle", id).put("name", name).put("description", "").put("verified", verified).put("followers", followers)
        .put("publications", followers / 20).put("following", following).put("role", "reader").put("kind", kind)

    private val tagged = listOf("confidence interval", "null hypothesis", "central limit theorem", "standard deviation", "z score", "linear regression")

    private fun discussion(id: String, name: String, text: String, reply: String? = null) = JSONObject().put("id", id).put("passage", "b2")
        .put("quote", "").put("label", "").put("text", text).put("name", name).put("publisher", false).put("mine", false)
        .put("created_at", "2026-12-16T05:00:00+00:00").apply { reply?.let { put("reply_to", it) } }

    private fun answer(method: String, path: String): JSONObject = when {
        path.startsWith("/discover") -> JSONObject()
            .put("popular", JSONArray().put(pub("p1", "The Little Prince", "book")).put(pub("p2", "Term 2 exam timetable", "notice", "Greenfield School")).put(pub("p3", "Water supply in December", "form")))
            .put("verified_new", JSONArray().put(pub("p4", "Parent–teacher meeting notes", "notes", "Greenfield School", "What was agreed on homework, fees and the January trip.")))
            .put("communities", JSONArray().put(community).put(comm("c2", "Green Valley School", "school", 312)).put(comm("c3", "Hyderabad Public Library", "books", 2100, verified = true))
                .put(comm("c4", "NCERT Notes", "books", 880)).put(comm("c5", "Stats Club", "society", 520, following = true)).put(comm("c6", "Apex Coaching", "coaching", 4800))
                .put(comm("c7", "Spoken English Hub", "coaching", 730)))
            .put("people", JSONArray().put(person("greenreader", "Gita Rao", 210)).put(person("arjunk", "Arjun K", 95)).put(person("meera", "Meera S", 88)))
        path.startsWith("/hashtags") -> JSONObject().put("groups", JSONArray()
            .put(JSONObject().put("kind", "school").put("tags", JSONArray().put(JSONObject().put("tag", "admissions").put("uses", 842)).put(JSONObject().put("tag", "exam timetable").put("uses", 611))))
            .put(JSONObject().put("kind", "books").put("tags", JSONArray().put(JSONObject().put("tag", "ncert").put("uses", 512)).put(JSONObject().put("tag", "central limit theorem").put("uses", 77))))
            .put(JSONObject().put("kind", "coaching").put("tags", JSONArray().put(JSONObject().put("tag", "jee mains").put("uses", 1204)).put(JSONObject().put("tag", "neet").put("uses", 990)))))
        path.startsWith("/posts") -> JSONObject().put("items", JSONArray()
            .put(pub("h1", "Statistics revision guide", "book", "Stats Club", "For the class 12 board exam.").put("kind", "file").put("mime", "application/pdf").put("size", 2_400_000)
                .put("hashtags", JSONArray(tagged)).put("matched", JSONArray().put("central limit theorem")))
            .put(pub("h2", "Admissions 2027: forms and dates", "notice", "Green Valley School").put("kind", "file").put("mime", "application/pdf").put("size", 120_000)
                .put("hashtags", JSONArray().put("admissions").put("forms")).put("matched", JSONArray().put("admissions"))))
        path.startsWith("/search") -> JSONObject().put("results", JSONArray().put(comm("c2", "Green Valley School", "school", 312)))
        path.startsWith("/people?") -> JSONObject().put("people", JSONArray().put(person("adm_office", "Admissions Desk", 40)))
        path.startsWith("/me/saves") -> JSONObject().put("items", JSONArray().put(pub("p1", "The Little Prince", "book")).put(pub("h1", "Statistics revision guide", "book", "Stats Club")))
        path.startsWith("/me/people") -> JSONObject().put("followers", JSONArray().put(person("greenreader", "Gita Rao", 210, true)))
            .put("following", JSONArray().put(person("greenreader", "Gita Rao", 210, true)).put(person("meera", "Meera S", 88, true))).put("friends", JSONArray().put(person("greenreader", "Gita Rao", 210, true)))
        path.startsWith("/people/") -> person("greenreader", "Gita Rao", 210, true).put("communities", JSONArray().put(comm("c5", "Stats Club", "society", 520, following = true)))
            .put("posts", JSONArray().put(pub("h1", "Statistics revision guide", "book", "Stats Club")))
        path.startsWith("/publications/p1/passages") -> JSONObject().put("passages", JSONObject().put("b2", JSONObject().put("discussions", 4).put("understood", 3).put("loved", 1).put("doubt", 0)))
        path.contains("/discussions") -> JSONObject().put("items", JSONArray().put(discussion("d1", "Ananya", "I read this as a memory. She recognizes a sound before she recognizes a place."))
            .put(discussion("d2", "Rahul", "That explains why she keeps the map folded.", "d1")).put(discussion("d3", "Maya", "Does the river sound different at each bend?")))
        path.startsWith("/publications/p1/download") -> JSONObject().put("kind", "text").put("text", text).put("sha256", sha)
        path.startsWith("/publications/") -> JSONObject().put("publication", pub(path.split('/')[2], "The Little Prince", "book", desc = "A short, beautiful book about friendship. Chapters 1 to 27, with notes for class 8.")
            .put("hashtags", JSONArray().put("little prince").put("friendship").put("asteroid").put("pilot").put("rose")))
        path.startsWith("/communities/c1/publications") -> JSONObject().put("items", JSONArray().put(pub("p2", "Term 2 exam timetable", "notice", "Greenfield School"))).put("drafts", JSONArray())
        path.startsWith("/communities/") -> community
        path.startsWith("/me/following") -> JSONObject().put("following", JSONArray().put(comm("c5", "Stats Club", "society", 520, true)).put(comm("c3", "Hyderabad Public Library", "books", 2100, true, true)))
            .put("owned", JSONArray().put(community))
        path.startsWith("/me/profile") -> JSONObject().put("name", "Arvind Bhaskar").put("username", "arvind.reads").put("bio", "Notes and study material for students.")
            .put("setup_done", true).put("followers", 12).put("following", 4).put("communities", JSONArray().put(community))
        path.startsWith("/me/activity") -> JSONObject()
            .put("shelf", JSONArray().put(pub("p1", "The Little Prince", "book").put("busiest", JSONObject().put("label", "what is essential…").put("discussions", 5).put("doubts", 6)))
                .put(pub("p5", "Lease agreement guide", "notes")))
            .put("replies", JSONArray().put(discussion("d9", "Ananya", "Thanks, that clause makes sense now.").put("publication_id", "p5")))
            .put("from_communities", JSONArray().put(pub("p2", "Term 2 exam timetable", "notice", "Greenfield School")))
        path.startsWith("/me/inbox") -> JSONObject().put("items", JSONArray()
            .put(JSONObject().put("id", "n1").put("title", "Admissions 2027: forms and dates").put("community_id", "c2").put("kind", "publication").put("read", false))
            .put(JSONObject().put("id", "n2").put("title", "Unit test 3 answer key").put("community_id", "c5").put("kind", "publication").put("read", true)))
        path.startsWith("/feed") -> JSONObject().put("items", JSONArray()
            .put(pub("f1", "Term 2 exam timetable", "notice", "Greenfield School", "Exams start 12 January. Science and maths papers are in the first week.").put("kind", "file").put("mime", "application/pdf").put("size", 340_000))
            .put(pub("f2", "Water supply in December", "notice", "Ward 12 Council", "Water will be off on Tuesdays for pipe repairs on Lake Road.").put("kind", "file").put("mime", "application/vnd.openxmlformats-officedocument.wordprocessingml.document").put("size", 52_000).put("pinned_until", "2026-12-30T00:00:00+00:00"))
            .put(pub("f3", "😊", "other", "Anita Rao")))
        path.startsWith("/usernames/") -> JSONObject().put("available", true)
        else -> JSONObject()
    }

    private lateinit var vm: AppViewModel
    private lateinit var host: CommunitiesHost

    @Before fun setUp() {
        FakeAndroidKeyStore.install()
        Api.fake = { m, p, _ -> answer(m, p) }
        Dore.verified.value = true
        vm = AppViewModel(ApplicationProvider.getApplicationContext())
        vm.updateDisplayName("Arvind Bhaskar")
        host = CommunitiesHost(vm, {}, {}, {})
    }

    @After fun tearDown() { Api.fake = null }

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent { SmartConvoTheme(dark) { androidx.compose.material3.Surface(color = Bg) { content() } } }
        repeat(30) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(30) }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screens/$name.png")
    }

    private fun tap(text: String) {
        rule.onAllNodesWithText(text).onFirst().performClick()
        repeat(30) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(30) }
    }

    private val all21 = listOf("central limit theorem", "admissions", "exam timetable", "ncert", "jee mains", "neet", "water",
        "physics", "class12", "maths", "chemistry", "biology", "history", "geography", "english", "hindi", "economics",
        "accounts", "fees", "holidays", "sports")

    private fun both(name: String, content: @Composable () -> Unit) {
        shot("$name-light", dark = false, content)
    }
    private fun dark(name: String, content: @Composable () -> Unit) {
        shot("$name-dark", dark = true, content)
    }

    @Test fun aHome21L() { vm.updateKeywords(all21); both("a-home-21-hashtags") { HomeFeed(host) {} } }
    @Test fun aHome21D() { vm.updateKeywords(all21); dark("a-home-21-hashtags") { HomeFeed(host) {} } }
    @Test fun bHome3L() { vm.updateKeywords(listOf("central limit theorem", "admissions", "physics")); both("b-home-3-hashtags") { HomeFeed(host) {} } }
    @Test fun bHome3D() { vm.updateKeywords(listOf("central limit theorem", "admissions", "physics")); dark("b-home-3-hashtags") { HomeFeed(host) {} } }
    @Test fun cSignInL() = both("c-sign-in") { SignInScreen() }
    @Test fun cSignInD() = dark("c-sign-in") { SignInScreen() }
    @Test fun dSettingsL() = both("d-settings") { app.smartconvo.ui.SettingsScreen(vm) {} }
    @Test fun dSettingsD() = dark("d-settings") { app.smartconvo.ui.SettingsScreen(vm) {} }
    @Test fun eCreateL() = both("e-new-community") { CreatePage(host) }
    @Test fun eCreateD() = dark("e-new-community") { CreatePage(host) }
    @Test fun fUploadPageL() = both("f-upload-page") { PublicationPage(host, "p1") }
    @Test fun fUploadPageD() = dark("f-upload-page") { PublicationPage(host, "p1") }
    @Test fun gPublishL() = both("g-upload-a-file") { PublishPage(host, "c1") }
    @Test fun gPublishD() = dark("g-upload-a-file") { PublishPage(host, "c1") }
    @Test fun hProfileL() = both("h-profile") { ProfilePage(host) }
    @Test fun hProfileD() = dark("h-profile") { ProfilePage(host) }
    @Test fun iCommunityL() = both("i-community") { CommunityHome(host) }
    @Test fun iCommunityD() = dark("i-community") { CommunityHome(host) }
    @Test fun jSetupL() = both("j-set-up-profile") { SetupScreen(vm) }
    @Test fun jSetupD() = dark("j-set-up-profile") { SetupScreen(vm) }

    private fun withFiles() {
        val lib = AppViewModel::class.java.getDeclaredField("library").apply { isAccessible = true }
        repeat(200) { if (lib.get(vm) == null) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
        vm.importText("Statement Nov 23", "Account statement for November. Opening balance 12,400. Rent paid 18,000 on 3 Nov.") {}
        vm.importText("Offer letter ScaleTech", "Offer letter. ScaleTech is pleased to offer you the role of Engineer.") {}
        vm.importText("Lease agreement", "This lease runs from 1 January 2027 for eleven months. Rent is due on the 5th.") {}
        repeat(200) { if (vm.documents.size < 3) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
    }
    /** One file chat and one tag chat in the phone's chat store, so recent chats has something to show. */
    private fun withChats() {
        withFiles()
        val store = AppViewModel::class.java.getDeclaredField("store").apply { isAccessible = true }.get(vm) as app.smartconvo.data.ChatStore
        val lease = vm.documents.first { it.name.startsWith("Lease") }.docId
        var tag: String? = null
        vm.createFolderThen("Money", vm.documents.filter { !it.name.startsWith("Lease") }.map { it.docId }) { tag = it }
        repeat(200) { if (tag == null) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
        val now = System.currentTimeMillis()
        store.saveTurn(vm.libraryId, "doc:$lease", app.smartconvo.data.StoredTurn(1, now - 60_000, "When is rent due?", null))
        tag?.let { store.saveTurn(vm.libraryId, "folder:$it", app.smartconvo.data.StoredTurn(2, now - 3_600_000, "How much did I pay in rent?", null)) }
    }
    @Test fun kSpaceL() { withChats(); both("k-my-space") { app.smartconvo.ui.SpaceScreen(vm) {} } }
    @Test fun kSpaceD() { withChats(); dark("k-my-space") { app.smartconvo.ui.SpaceScreen(vm) {} } }
}
