package app.smartconvo.communities

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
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

    /** A post of three files, as the cloud sends it. */
    private fun threeFiles(allowSaving: Boolean = true) = pub("h1", "Statistics revision guide", "book", "Stats Club", "For the class 12 board exam.")
        .put("kind", "file").put("mime", "application/pdf").put("size", 2_400_000).put("allow_saving", allowSaving)
        .put("hashtags", JSONArray(tagged)).put("matched", JSONArray().put("central limit theorem"))
        .put("files", JSONArray().put(file(0, "Statistics revision guide", 2_400_000, 48, 9200)).put(file(1, "Solved papers, 2019 to 2026, with the marking scheme", 910_000, 22, 4100))
            .put(file(2, "Formula sheet", 80_000, 2, null)))

    private fun file(i: Int, name: String, size: Int, pages: Int, words: Int?) = JSONObject().put("index", i).put("name", name).put("mime", "application/pdf")
        .put("size", size).put("pages", pages).put("views", 128 - i * 40).put("comments", 6 - i * 2).put("words", words ?: JSONObject.NULL)
        .put("keywords", JSONArray().put("z score").put("sampling").put("null hypothesis"))

    private fun person(u: String, name: String, followers: Int, youFollow: Boolean = false) = JSONObject().put("username", u).put("name", name)
        .put("bio", "Notes for students.").put("followers", followers).put("following", 8).put("you_follow", youFollow)

    private fun comm(id: String, name: String, kind: String, followers: Int, following: Boolean = false, verified: Boolean = false) = JSONObject()
        .put("id", id).put("handle", id).put("name", name).put("description", "").put("verified", verified).put("followers", followers)
        .put("publications", followers / 20).put("following", following).put("role", "reader").put("kind", kind)

    private val tagged = listOf("confidence interval", "null hypothesis", "central limit theorem", "standard deviation", "z score", "linear regression")

    private fun discussion(id: String, name: String, text: String, reply: String? = null) = JSONObject().put("id", id).put("passage", "b2")
        .put("quote", "").put("label", "").put("text", text).put("name", name).put("username", name.lowercase().replace(" ", "_")).put("publisher", false).put("mine", false)
        .put("created_at", "2026-12-16T05:00:00+00:00").apply { reply?.let { put("reply_to", it) } }

    private fun answer(method: String, path: String): JSONObject = when {
        path.endsWith("/photo") -> JSONObject().put("url", "http://no.photo").put("photo_at", "2026-12-20T05:00:00+00:00")
        path.startsWith("/discover") -> JSONObject()
            .put("popular", JSONArray().put(pub("p1", "The Little Prince", "book")).put(pub("p2", "Term 2 exam timetable", "notice", "Greenfield School")).put(pub("p3", "Water supply in December", "form")))
            .put("verified_new", JSONArray().put(pub("p4", "Parent–teacher meeting notes", "notes", "Greenfield School", "What was agreed on homework, fees and the January trip.")))
            .put("communities", JSONArray().put(community).put(comm("c2", "Green Valley School", "school", 312)).put(comm("c3", "Hyderabad Public Library", "books", 2100, verified = true))
                .put(comm("c4", "NCERT Notes", "books", 880)).put(comm("c5", "Stats Club", "society", 520, following = true)).put(comm("c6", "Apex Coaching", "coaching", 4800))
                .put(comm("c7", "Spoken English Hub", "coaching", 730)))
            .put("people", JSONArray().put(person("greenreader", "Gita Rao", 210)).put(person("arjunk", "Arjun K", 95)).put(person("meera", "Meera S", 88)))
        path.startsWith("/hashtags/find") -> JSONObject().put("tags", JSONArray(listOf("tara comics", "neet").filter { app.smartconvo.ui.Keywords.tag(it).lowercase().contains(path.substringAfter("q=").lowercase()) }))
        path.startsWith("/hashtags") -> JSONObject().put("groups", JSONArray()
            .put(JSONObject().put("kind", "school").put("tags", JSONArray().put(JSONObject().put("tag", "admissions").put("uses", 842)).put(JSONObject().put("tag", "exam timetable").put("uses", 611))))
            .put(JSONObject().put("kind", "books").put("tags", JSONArray().put(JSONObject().put("tag", "ncert").put("uses", 512)).put(JSONObject().put("tag", "central limit theorem").put("uses", 77))))
            .put(JSONObject().put("kind", "coaching").put("tags", JSONArray().put(JSONObject().put("tag", "jee mains").put("uses", 1204)).put(JSONObject().put("tag", "neet").put("uses", 990)))))
        path.startsWith("/posts") -> JSONObject().put("items", JSONArray()
            .put(threeFiles())
            .put(pub("h2", "Admissions 2027: forms and dates", "notice", "Green Valley School").put("kind", "file").put("mime", "application/pdf").put("size", 120_000)
                .put("hashtags", JSONArray().put("admissions").put("forms")).put("matched", JSONArray().put("admissions"))))
        path.startsWith("/search") -> JSONObject().put("results", JSONArray().put(comm("c2", "Green Valley School", "school", 312)))
        path.startsWith("/people?") -> JSONObject().put("people", JSONArray().put(person("adm_office", "Admissions Desk", 40)))
        path == "/me/totals" -> JSONObject().put("space", JSONObject().put("files", 34).put("pages", 512).put("words", 148200).put("pictures", 61).put("tables", 18).put("topics", 96).put("types", JSONObject().put("pdf", 20).put("word", 9).put("sheet", 5)))
            .put("community", JSONObject().put("files", 6).put("pages", 41).put("words", 9100).put("pictures", 12).put("tables", 3).put("topics", 22))
            .put("saved", 9).put("comments", 14).put("questions", 2).put("communities_run", 1).put("communities_following", 0).put("people_following", 5).put("followers", 12)
        path.startsWith("/me/analytics") -> JSONObject().apply { for ((k, n) in listOf("followers" to 2, "community_followers" to 6, "useful" to 5, "saves" to 1, "doubts" to 3)) put(k, JSONObject().put("this_week", n).put("last_week", 1)) }
            .put("top_documents", JSONArray().put(JSONObject().put("id", "p1").put("title", "Application form").put("useful", 19)))
        path.startsWith("/me/doubts") -> JSONObject().put("items", JSONArray().put(JSONObject().put("id", "q9").put("publication_id", "p1").put("community_id", "c1")
            .put("title", "Application form").put("passage", "b2").put("text", "Which page has the last date?").put("name", "Kabir Rao").put("created_at", "2026-12-21T05:00:00+00:00").put("answer", JSONObject.NULL)))
        path.startsWith("/me/saves") -> JSONObject().put("items", JSONArray().put(pub("p1", "The Little Prince", "book").put("saved_at", "2026-12-20T05:00:00+00:00"))
            .put(threeFiles().put("saved_files", JSONArray().put(1)).put("saved_at", "2026-12-19T05:00:00+00:00")))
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
        path.endsWith("/stats") -> JSONObject().put("documents", 23).put("followers", 1412).put("useful", 386).put("doubts", 9)
        path.endsWith("/doubts") -> JSONObject().put("items", JSONArray()
            .put(JSONObject().put("id", "x1").put("publication_id", "h1").put("title", "Formula sheet").put("passage", "f2-b4").put("text", "Is the t table allowed in the exam?").put("name", "Ravi").put("created_at", "2026-12-20T05:00:00+00:00"))
            .put(JSONObject().put("id", "x2").put("publication_id", "h1").put("title", "Statistics revision guide").put("passage", "b9").put("text", "Why divide by n minus 1?").put("name", "Asha").put("created_at", "2026-12-18T05:00:00+00:00").put("answer", "It corrects the bias from using the sample mean.")))
        path.endsWith("/questions") && method == "GET" -> JSONObject().put("items", JSONArray()
            .put(JSONObject().put("id", "y1").put("text", "When do admissions open?").put("name", "Leela").put("created_at", "2026-12-20T05:00:00+00:00")))
        path.startsWith("/questions/") -> JSONObject().put("question", JSONObject().put("id", "y1").put("text", "When do admissions open?").put("name", "Leela").put("answer", "On 5 January."))
        path == "/communities/c7" || path == "/communities/c8" -> JSONObject(community.toString()).put("id", path.takeLast(2)).put("name", "Government Higher Secondary School, Lake Road")
            .put("poster_at", "2026-12-20T05:00:00+00:00").put("poster_ratio", if (path.endsWith("7")) 1.6 else 0.75)
        path.startsWith("/communities/c9") -> JSONObject(community.toString()).put("id", "c9").put("role", "reader").put("following", false).put("through_person", true)
        path.startsWith("/communities/") -> community
        path.startsWith("/me/following") -> JSONObject().put("following", JSONArray().put(comm("c5", "Stats Club", "society", 520, true)).put(comm("c3", "Hyderabad Public Library", "books", 2100, true, true)))
            .put("owned", JSONArray().put(community))
        path.startsWith("/me/profile") -> JSONObject().put("name", "Arvind Bhaskar").put("username", "arvind.reads").put("bio", "Notes and study material for students.")
            .put("setup_done", true).put("place", "Hyderabad").put("useful", 386).put("posts_left", 4).put("followers", 12).put("following", 4).put("communities", JSONArray().put(community))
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
        host = CommunitiesHost(vm, {})
    }

    @After fun tearDown() { Saves.use(null); app.smartconvo.ui.UndoNote.clear(); Api.fake = null }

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
        shot("13-reader") { ReadPage(host, "p1|0") }
        rule.onNodeWithText("A blue line", substring = true).performClick()
        repeat(40) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(30) }
        rule.onRoot().captureRoboImage("build/screens/13-discussion.png")
    }
    // The files on the page never stop drifting, so the clock is moved by hand.
    private fun signIn(name: String, dark: Boolean) {
        rule.mainClock.autoAdvance = false
        rule.setContent { SmartConvoTheme(dark) { androidx.compose.material3.Surface(color = Bg) { SignInScreen() } } }
        repeat(20) { rule.mainClock.advanceTimeBy(100) }
        rule.onRoot().captureRoboImage("build/screens/$name.png")
        rule.onNodeWithText("Continue with Google").assertExists()
        rule.onNodeWithText("I signed up with email before").assertExists()
    }
    @Test fun signIn() = signIn("18-sign-in", dark = false)
    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi") fun signInOnASmallPhone() = signIn("18-sign-in-small", dark = true)
    // The experiment's Home: the deck of posts with its top bar, rows and Loved / Bookmark / Ask.
    @Test fun homeDeck() { vm.updateKeywords(listOf("water", "exams", "science")); shot("30-home-deck", dark = true) { HomeFeed(host) } }
    @Test fun homeDeckLight() { vm.updateKeywords(listOf("water", "exams")); shot("30-home-deck-light", dark = false) { HomeFeed(host) } }
    @Test fun communityTabLight() = shot("31-community-tab-light", dark = false) { CommunityHome(host) }
    @Test fun setup() = shot("20-setup") { SetupScreen(vm) }

    // 19 Dec reorganisation: every Community, Profile and Home page as it is after the change.
    private fun settle() = repeat(30) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(30) }
    private fun tap(text: String) { rule.onAllNodesWithText(text).onFirst().performClick(); settle() }
    @Test fun r01HomeHashtags() { vm.updateKeywords(listOf("central limit theorem", "admissions")); shot("r01-home-hashtags", dark = false) { HomeFeed(host) } }
    @Test fun r02HomeNoHashtags() { vm.updateKeywords(emptyList()); shot("r02-home-no-hashtags", dark = false) { HomeFeed(host) } }
    @Test fun r03HashtagPicker() {
        app.smartconvo.ui.Keywords.cloud = listOf("school" to listOf("admissions", "exam timetable"), "coaching" to listOf("jee mains", "neet"))
        shot("r03-hashtag-picker", dark = false) { app.smartconvo.ui.KeywordPicker(listOf("admissions")) {} }
    }
    @Test fun r10Discover() = shot("r10-community-discover", dark = false) { CommunityHome(host) }
    @Test fun r10DiscoverDark() = shot("r10-community-discover-dark", dark = true) { CommunityHome(host) }
    @Test fun r11Following() { shot("r11-community-following", dark = false) { CommunityHome(host) }; tap("Following"); rule.onRoot().captureRoboImage("build/screens/r11-community-following.png") }
    @Test fun r12Yours() { shot("r12-community-yours", dark = false) { CommunityHome(host) }; tap("Yours"); rule.onRoot().captureRoboImage("build/screens/r12-community-yours.png") }
    @Test fun r13CommunityPage() = shot("r13-community-page", dark = false) { CommunityPage(host, "c1") }
    @Test fun g01Doubts() { shot("g01-doubts", dark = false) { CommunityPage(host, "c1") }; tap("Doubts"); rule.onNodeWithText("Is the t table allowed in the exam?").assertExists(); rule.onRoot().captureRoboImage("build/screens/g01-doubts.png") }
    @Test fun g02OwnerAnswersAQuestion() {
        shot("g02-questions-owner", dark = true) { CommunityPage(host, "c1") }; tap("Questions"); tap("Answer")
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("On 5 January."); settle()
        rule.onRoot().captureRoboImage("build/screens/g02-questions-owner.png")
        tap("Send"); rule.onNodeWithText("On 5 January.").assertExists(); rule.onNodeWithText("Your answer").assertDoesNotExist()
    }
    @Test fun g03ReaderWaits() {
        shot("g03-questions-reader", dark = false) { CommunityPage(host, "c9") }
        rule.onNodeWithText("Following").assertExists() // its posts come through the owner, so it can be stopped here
        tap("Questions"); rule.onRoot().captureRoboImage("build/screens/g03-questions-reader.png")
        rule.onNodeWithText("Waiting for an answer").assertExists(); rule.onNodeWithText("Answer").assertDoesNotExist()
    }
    /** What leaves the phone is upright and has none of the original's place or camera details. */
    @Test fun g06PhotoIsUprightAndClean() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val file = java.io.File(app.cacheDir, "camera.jpg")
        val wide = android.graphics.Bitmap.createBitmap(80, 40, android.graphics.Bitmap.Config.ARGB_8888)
        file.outputStream().use { wide.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        android.media.ExifInterface(file.path).apply {
            setAttribute(android.media.ExifInterface.TAG_ORIENTATION, "6"); setAttribute(android.media.ExifInterface.TAG_MODEL, "SECRETCAM")
            setAttribute(android.media.ExifInterface.TAG_GPS_LATITUDE, "17/1,23/1,0/1"); setAttribute(android.media.ExifInterface.TAG_GPS_LATITUDE_REF, "N"); saveAttributes()
        }
        org.junit.Assert.assertTrue(file.readBytes().toString(Charsets.ISO_8859_1).contains("SECRETCAM"))
        val sent = kotlinx.coroutines.runBlocking { uprightJpeg(app, android.net.Uri.fromFile(file)) }!!
        val raw = sent.toString(Charsets.ISO_8859_1)
        org.junit.Assert.assertFalse(raw.contains("SECRETCAM") || raw.contains("Exif"))
        val size = android.graphics.BitmapFactory.decodeByteArray(sent, 0, sent.size)
        org.junit.Assert.assertEquals(40 to 80, size.width to size.height)
    }
    // The space each photo shape takes (the picture itself needs the network).
    @Test fun g04WidePhoto() = shot("g04-photo-wide", dark = false) { CommunityPage(host, "c7") }
    @Test fun g05TallPhoto() = shot("g05-photo-tall", dark = true) { CommunityPage(host, "c8") }
    @Test fun r14Create() = shot("r14-create-community", dark = false) { CreatePage(host) }
    @Test fun r15Upload() = shot("r15-upload-a-file", dark = false) { PublishPage(host, "c1") }
    @Test fun r16Upload() = shot("r16-upload-page-detail", dark = false) { PublicationPage(host, "p1") }
    @Test fun r20Profile() = shot("r20-profile", dark = false) { ProfilePage(host) }
    /** Your own profile: the week's numbers and the doubts on your files, answered right there. */
    @Test fun n05OwnNumbersAndDoubts() {
        var sent: JSONObject? = null
        Api.fake = { m, p, body -> if (m == "POST" && p.endsWith("/discussions")) { sent = body; JSONObject().put("discussion", discussion("d1", "Arvind", "Page 2")) } else answer(m, p).apply { if (p == "/me/profile") put("communities", JSONArray().put(community)) } }
        shot("n05-own-profile", dark = false) { ProfilePage(host) }
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasText("Which page has the last date?")); settle()
        rule.onNodeWithText("Which page has the last date?").assertExists()
        rule.onRoot().captureRoboImage("build/screens/n05-own-profile-week.png")
        rule.onNodeWithText("Answer").performClick(); settle()
        rule.onNodeWithContentDescription("Your answer").performTextInput("Page 2"); settle()
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasText("Which page has the last date?")); rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performTouchInput { swipeUp() }; settle(); tap("Send")
        org.junit.Assert.assertEquals("q9", sent!!.getString("reply_to"))
    }
    @Test fun n06InboxQuestions() {
        fun row(id: String, kind: String) = JSONObject().put("id", id).put("title", "Greenfield School").put("community_id", "c1").put("kind", kind).put("read", false)
        Api.fake = { m, p, _ -> if (p.startsWith("/me/inbox?every=true")) JSONObject().put("items", JSONArray().put(row("q_1", "new_question")).put(row("a_1", "question_answer"))) else answer(m, p) }
        shot("n06-inbox-questions", dark = false) { ActivityPage(host) }
        rule.onNodeWithText("Someone asked about Greenfield School").assertExists(); rule.onNodeWithText("Greenfield School answered your question").assertExists()
    }
    /** Every line of Activity says what happened and opens the right place. */
    @Test fun n07ActivityLines() {
        fun n(kind: String, count: Int = 1) = Notice("x", "Tides", "c1", kind, false, "p1", "f1-b4", count)
        org.junit.Assert.assertEquals("3 new comments on Tides", noticeText(n("new_comment", 3)))
        org.junit.Assert.assertEquals("Someone answered you on Tides", noticeText(n("comment_reply")))
        org.junit.Assert.assertEquals("read" to "p1|1|f1-b4", noticeTarget(n("comment_reply")))
        org.junit.Assert.assertEquals("community" to "c1|questions", noticeTarget(n("question_answer")))
        org.junit.Assert.assertNull(noticeTarget(n("note_reply")))
    }
    /** Six numbers leave the phone and nothing else, once for each change; no word of a file is kept outside the library. */
    @Test fun n08SpaceTotals() {
        val phone = org.robolectric.RuntimeEnvironment.getApplication()
        val sent = mutableListOf<JSONObject>()
        Api.fake = { m, p, b -> if (m == "PUT" && p == "/me/space") sent += b!!; JSONObject() }
        fun block(i: Int, t: String) = app.smartconvo.engine.Block(i, app.smartconvo.engine.BlockKind.PARAGRAPH, t, app.smartconvo.engine.SourceLocator())
        val doc = app.smartconvo.engine.DocumentRevision("d1", 1, "Rent agreement.txt", app.smartconvo.engine.DocFormat.TXT,
            listOf(block(0, "Landlord and tenant agree on rent."), block(1, "The landlord repairs the house. The tenant's rent is due monthly.")), app.smartconvo.engine.ExtractionNotes(), 90, 0, 2)
        val originals = app.smartconvo.security.Originals(phone)
        kotlinx.coroutines.runBlocking {
            org.junit.Assert.assertEquals(Totals(1, 2, 17, 0, 0, 2, mapOf("text" to 1)), SpaceTotals.update(phone, "u1", listOf(doc), originals))
            SpaceTotals.update(phone, "u1", listOf(doc), originals)
            SpaceTotals.update(phone, "u1", emptyList(), originals)
        }
        org.junit.Assert.assertEquals(2, sent.size)
        org.junit.Assert.assertEquals(setOf("device", "files", "pages", "words", "pictures", "tables", "topics", "types"), sent[0].keys().asSequence().toSet())
        org.junit.Assert.assertEquals(0, sent[1].getInt("files"))
        val kept = phone.getSharedPreferences("dore_space_totals", 0).all.toString()
        org.junit.Assert.assertFalse(kept.contains("landlord", true) || kept.contains("Rent"))
    }
    @Test fun n09Comments() {
        shot("n09-comments", dark = false) { Reader(Seen.publications["p1"] ?: return@shot, 0, app.smartconvo.engine.DocumentRevision("d1", 1, "x", app.smartconvo.engine.DocFormat.TXT,
            listOf(app.smartconvo.engine.Block(0, app.smartconvo.engine.BlockKind.PARAGRAPH, "Science and maths papers are in the first week.", app.smartconvo.engine.SourceLocator())), app.smartconvo.engine.ExtractionNotes(), 9, 0), 0, {}, "b0") }
    }
    @Test fun n10Privacy() {
        Api.fake = { _, p, _ -> JSONObject().put("text", if (p == "/legal/privacy") "# Your own files\nFiles you add to My Space stay on your phone." else "") }
        shot("n10-privacy", dark = false) { LegalPage("privacy") {} }
        rule.onNodeWithText("Your own files").assertExists()
    }
    /** Two steps, what is missing is said in words, and what is sent. */
    @Test fun n01NewCommunity() {
        var sent: JSONObject? = null
        Api.fake = { m, p, b -> if (m == "POST" && p == "/communities") { sent = b; JSONObject().put("community", community) } else answer(m, p) }
        shot("n01-new-community", dark = false) { CreatePage(host) }
        tap("Next"); rule.onNodeWithText("Give it a name first").assertExists()
        rule.onNodeWithContentDescription("Name").performTextInput("Lake Road Residents")
        tap("Residents"); rule.onRoot().captureRoboImage("build/screens/n01-new-community.png"); tap("Next")
        tap("Staff"); tap("Download"); tap("Create"); rule.onNodeWithText("Tick the promise first").assertExists(); org.junit.Assert.assertNull(sent)
        rule.onNodeWithText("I'll post only", substring = true).performClick(); settle()
        rule.onRoot().captureRoboImage("build/screens/n02-new-community-2.png"); tap("Create")
        val o = sent!!
        org.junit.Assert.assertEquals(listOf("residents", "Staff", "true", "true", "true"), listOf("kind", "role", "allow_ask", "allow_saving", "rights_confirmed").map { o.getString(it) })
    }
    @Test fun n03ThreeCommunitiesMade() {
        Api.fake = { m, p, _ -> answer(m, p).apply { if (p == "/me/following") put("made", 3).put("communities_total", 3) } }
        shot("n03-communities-full", dark = false) { CreatePage(host) }
        rule.onNodeWithText("You have made 3 of 3 communities", substring = true).assertExists(); rule.onNodeWithText("Next").assertDoesNotExist()
    }
    @Test fun n04NewPost() {
        shot("n04-new-post", dark = false) { NewPostPage(host, "c1") }
        tap("Upload"); org.junit.Assert.assertEquals("Add a file first", app.smartconvo.ui.UndoNote.now?.text)
        org.junit.Assert.assertEquals("term 2-timetable", titleOf("term_2-timetable.pdf"))
    }
    /** dore suggests hashtags from the shared list; a tap confirms one, and the rest of the list is one tap away. */
    @Test fun n05PostHashtags() {
        app.smartconvo.ui.Keywords.cloud = null
        val file = Picked("Water_Cycle.pdf", "application/pdf", ByteArray(1), 1, emptyList(), "A tutorial.")
        val suggested = suggestTags("", "A comic for the science exam", listOf(file))
        org.junit.Assert.assertEquals(listOf("comics", "science", "exams"), suggested)
        var picked by androidx.compose.runtime.mutableStateOf(emptyList<String>())
        shot("n05-post-hashtags", dark = false) { androidx.compose.foundation.layout.Column { app.smartconvo.ui.PostHashtags(suggested, picked) { picked = it } } }
        org.junit.Assert.assertEquals(emptyList<String>(), picked)
        tap("#Comics"); org.junit.Assert.assertEquals(listOf("comics"), picked)
        tap("More hashtags"); rule.onNodeWithText("Kinds of work", substring = true, ignoreCase = true).assertExists()
    }
    // Each file of a post has its own bookmark, its own details, and Download only when the owner allows it.
    @Test fun f01HomeFileBookmarks() {
        Saves.use("a"); vm.updateKeywords(listOf("central limit theorem", "admissions"))
        shot("f01-home-file-bookmarks", dark = false) { HomeFeed(host); app.smartconvo.ui.Covers(); app.smartconvo.ui.UndoBar() }
        // A post with several files shows one number; its files open from the bottom, and each is saved from there.
        rule.onAllNodesWithText("files").onFirst().performClick(); settle()
        rule.onNode(androidx.compose.ui.test.SemanticsMatcher("Open Formula sheet") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == "Open Formula sheet" }).performScrollTo().performClick(); settle()
        rule.onNodeWithContentDescription("Bookmark Formula sheet").performClick(); settle()
        org.junit.Assert.assertTrue(Saves.has("h1", 2)); org.junit.Assert.assertFalse(Saves.has("h1", 0))
        tap("Undo"); org.junit.Assert.assertFalse(Saves.has("h1", 2))
    }
    private fun files(name: String, dark: Boolean, allow: Boolean) {
        val p = Api.postsOf(JSONObject().put("items", JSONArray().put(threeFiles(allow))).toString()).items.first().first
        shot(name, dark) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(20.dp)) { PostFiles(host, p, start = 1) {} } }
    }
    @Test fun f02Files() { files("f02-files", dark = false, allow = true); rule.onNodeWithText("Download").assertExists() }
    @Test fun f02FilesDark() = files("f02-files-dark", dark = true, allow = true)
    @Test fun f03FilesOnlineOnly() { files("f03-files-online-only", dark = false, allow = false); rule.onNodeWithText("Download").assertDoesNotExist() }
    @Test fun f04SavedFile() = shot("f04-saved-file", dark = false) { SpaceFilePage(host, "p1|0") }
    @Test fun f05MySpace() { Saves.use("a"); shot("f05-my-space", dark = false) { app.smartconvo.ui.SpaceScreen(vm) {} }; rule.onNodeWithText("The Little Prince").assertExists() }
    @Test fun f05MySpaceDark() { Saves.use("a"); shot("f05-my-space-dark", dark = true) { app.smartconvo.ui.SpaceScreen(vm) {} } }
    @Test fun f06HashtagTick() {
        var kept: List<String>? = null
        app.smartconvo.ui.Keywords.cloud = listOf("school" to listOf("admissions", "exam timetable"), "coaching" to listOf("jee mains", "neet"))
        shot("f06-hashtag-tick", dark = false) { app.smartconvo.ui.KeywordPicker(listOf("admissions"), androidx.compose.ui.Modifier.padding(20.dp), onDone = { kept = it }) }
        tap("#Neet"); org.junit.Assert.assertNull(kept)
        rule.onNodeWithContentDescription("Save hashtags").performClick()
        org.junit.Assert.assertEquals(listOf("admissions", "neet"), kept)
    }
    @Test fun f07FindAHashtagSomebodyTyped() {
        var kept: List<String>? = null
        app.smartconvo.ui.Keywords.cloud = listOf("school" to listOf("admissions"), "coaching" to listOf("jee mains", "neet"))
        app.smartconvo.ui.Keywords.search = Api::findHashtags
        shot("f07-find-a-hashtag", dark = false) { app.smartconvo.ui.KeywordPicker(listOf("admissions"), androidx.compose.ui.Modifier.padding(20.dp), onDone = { kept = it }) }
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("tara"); settle()
        rule.onRoot().captureRoboImage("build/screens/f07-find-a-hashtag.png")
        tap("#TaraComics")
        rule.onNodeWithContentDescription("Save hashtags").performClick()
        org.junit.Assert.assertEquals(listOf("admissions", "tara comics"), kept)
    }
    @Test fun r21Saved() { Saves.use("a"); shot("r21-saved", dark = false) { SavedPage(host) } }
    @Test fun r22Inbox() = shot("r22-inbox", dark = false) { ActivityPage(host) }
    @Test fun r23Activity() = shot("r23-activity", dark = false) { ActivityPage(host) }
    @Test fun r24People() = shot("r24-people", dark = false) { PeoplePage(host, 2) }
    @Test fun r25Person() = shot("r25-person", dark = false) { PersonPage(host, "greenreader") }
    @Test fun r30SearchCommunity() {
        app.smartconvo.ui.Keywords.cloud = listOf("school" to listOf("admissions"))
        shot("r30-search-community", dark = false) { CommunitySearchResults(host, "adm", withPeople = true) }
    }
}
