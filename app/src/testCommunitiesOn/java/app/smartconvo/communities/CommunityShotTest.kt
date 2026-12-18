package app.smartconvo.communities

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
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
 * Screenshots of the Community pages against a fake server, to compare side by side with Bru's kit (07, 09, 10,
 * 11, 13, 14, 16, 18, 19, 20). Run with -Pdore.communities=true:
 * ./gradlew :app:testDebugUnitTest -Pdore.communities=true --tests '*CommunityShotTest*'
 * PNGs land in app/build/screens/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-night-xxhdpi", application = Application::class)
class CommunityShotTest {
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

    private fun discussion(id: String, name: String, text: String, reply: String? = null) = JSONObject().put("id", id).put("passage", "b2")
        .put("quote", "").put("label", "").put("text", text).put("name", name).put("publisher", false).put("mine", false)
        .put("created_at", "2026-12-16T05:00:00+00:00").apply { reply?.let { put("reply_to", it) } }

    private fun answer(method: String, path: String): JSONObject = when {
        path.startsWith("/discover") -> JSONObject()
            .put("popular", JSONArray().put(pub("p1", "The Little Prince", "book")).put(pub("p2", "Term 2 exam timetable", "notice", "Greenfield School")).put(pub("p3", "Water supply in December", "form")))
            .put("verified_new", JSONArray().put(pub("p4", "Parent–teacher meeting notes", "notes", "Greenfield School", "What was agreed on homework, fees and the January trip.")))
            .put("communities", JSONArray().put(community))
        path.startsWith("/publications/p1/passages") -> JSONObject().put("passages", JSONObject().put("b2", JSONObject().put("discussions", 4).put("understood", 3).put("loved", 1).put("doubt", 0)))
        path.contains("/discussions") -> JSONObject().put("items", JSONArray().put(discussion("d1", "Ananya", "I read this as a memory. She recognizes a sound before she recognizes a place."))
            .put(discussion("d2", "Rahul", "That explains why she keeps the map folded.", "d1")).put(discussion("d3", "Maya", "Does the river sound different at each bend?")))
        path.startsWith("/publications/p1/download") -> JSONObject().put("kind", "text").put("text", text).put("sha256", sha)
        path.startsWith("/publications/") -> JSONObject().put("publication", pub(path.split('/')[2], "The Little Prince", "book", desc = "A short, beautiful book about friendship. Chapters 1 to 27, with notes for class 8."))
        path.startsWith("/communities/c1/publications") -> JSONObject().put("items", JSONArray().put(pub("p2", "Term 2 exam timetable", "notice", "Greenfield School"))).put("drafts", JSONArray())
        path.startsWith("/communities/") -> community
        path.startsWith("/me/following") -> JSONObject().put("following", JSONArray()).put("owned", JSONArray().put(community))
        path.startsWith("/me/profile") -> JSONObject().put("name", "Mrinal Mandapaka").put("username", "livingasdesired").put("bio", "Notes and study material for students.")
            .put("setup_done", true).put("followers", 12).put("following", 4).put("communities", JSONArray().put(community))
        path.startsWith("/me/activity") -> JSONObject()
            .put("shelf", JSONArray().put(pub("p1", "The Little Prince", "book").put("busiest", JSONObject().put("label", "what is essential…").put("discussions", 5).put("doubts", 6)))
                .put(pub("p5", "Lease agreement guide", "notes")))
            .put("replies", JSONArray().put(discussion("d9", "Ananya", "Thanks, that clause makes sense now.").put("publication_id", "p5")))
            .put("from_communities", JSONArray().put(pub("p2", "Term 2 exam timetable", "notice", "Greenfield School")))
        path.startsWith("/me/inbox") -> JSONObject().put("items", JSONArray())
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
        vm.updateDisplayName("Mrinal Mandapaka")
        host = CommunitiesHost(vm, {}, {}, {})
    }

    @After fun tearDown() { Api.fake = null }

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent { SmartConvoTheme(dark) { androidx.compose.material3.Surface(color = Bg) { content() } } }
        repeat(30) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(30) }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screens/$name.png")
    }

    @Test fun community() = shot("09-community", dark = true) { CommunityHome(host) }
    @Test fun communityLight() = shot("09-community-light", dark = false) { CommunityHome(host) }
    @Test fun publication() = shot("11-publication") { PublicationPage(host, "p1") }
    @Test fun publish() = shot("10-publish") { PublishPage(host, "c1") }
    @Test fun notice() = shot("16-notice") { PublishPage(host, "c1|notice") }
    @Test fun profile() = shot("07-profile") { ProfilePage(host) }
    @Test fun activity() = shot("14-activity") { ActivityPage(host) }
    @Test fun reader() {
        shot("13-reader") { PublicationPage(host, "p1") }
        rule.onNodeWithText("Read").performClick()
        repeat(40) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(30) }
        rule.onRoot().captureRoboImage("build/screens/13-reader.png")
        rule.onNodeWithText("A blue line", substring = true).performClick()
        repeat(40) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(30) }
        rule.onRoot().captureRoboImage("build/screens/13-discussion.png")
    }
    @Test fun signIn() = shot("18-sign-in") { SignInScreen() }
    // The experiment's Home: the deck of posts with its top bar, rows and Loved / Bookmark / Ask.
    @Test fun homeDeck() { vm.updateKeywords(listOf("water", "exams", "science")); shot("30-home-deck", dark = true) { HomeDeck(host) {} } }
    @Test fun homeDeckLight() { vm.updateKeywords(listOf("water", "exams")); shot("30-home-deck-light", dark = false) { HomeDeck(host) {} } }
    @Test fun communityTabLight() = shot("31-community-tab-light", dark = false) { CommunityHome(host) }
    @Test fun setup() = shot("20-setup") { SetupScreen(vm) }
}
