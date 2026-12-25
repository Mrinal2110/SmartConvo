package com.folenzo.app.communities

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.FakeAndroidKeyStore
import com.folenzo.app.ui.FolenzoTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** 18 and over, the box to agree, blocking, and reporting a person or a comment (Bru, 25 Dec: the US first). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class UsRulesTest {
    @get:Rule val rule = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val calls = java.util.Collections.synchronizedList(mutableListOf<Pair<String, JSONObject?>>())
    private val blocked = java.util.Collections.synchronizedList(mutableListOf("noise_bot" to "Deals Daily"))
    @Volatile private var first = "Maya"
    @Volatile private var last = "Collins"
    @Volatile private var record = JSONObject().put("agreed", false).put("under_age", false)

    private fun people(all: List<Pair<String, String>>) =
        JSONObject().put("items", JSONArray(all.map { JSONObject().put("username", it.first).put("name", it.second) }))

    private fun answer(method: String, path: String, body: JSONObject?): JSONObject {
        calls += "$method $path" to body
        return when {
            path == "/me/agree" -> {
                if (method == "PUT") record = JSONObject().put("agreed", body!!.getBoolean("adult") && body.getBoolean("terms")).put("under_age", !body.getBoolean("adult"))
                record
            }
            path == "/reports" -> JSONObject().put("ok", true).put("away", away != null).put("username", away?.ifEmpty { null } ?: JSONObject.NULL)
            path == "/me/blocks" -> people(blocked)
            path.startsWith("/me/blocks/find") -> people(listOf("rick_harlan" to "Rick Harlan", "ricky_t" to "Ricky Tran"))
            path == "/people/rick_harlan/block" -> { blocked.add(0, "rick_harlan" to "Rick Harlan"); people(blocked) }
            path == "/me/details" -> JSONObject().put("first_name", first).put("last_name", last).put("country", "").put("email", "maya.collins@example.com").put("missing", JSONArray().put("country")).put("complete", false)
            path.startsWith("/usernames/") -> JSONObject().put("available", true)
            path.contains("/discussions") -> JSONObject().put("items", JSONArray()
                .put(comment("d1", "@jo_reads", "The part about tides is wrong, I think.", false)).put(comment("d2", "@maya_c", "Thanks, I'll check it.", true)))
            path.startsWith("/people/") -> JSONObject().put("username", "rick_harlan").put("name", "Rick Harlan").put("followers", 12).put("following", 3)
            path.startsWith("/legal/") -> JSONObject().put("text", "# What this covers\nThis policy says what we collect.")
            else -> JSONObject()
        }
    }
    private fun comment(id: String, name: String, text: String, mine: Boolean) = JSONObject().put("id", id).put("passage", "b0").put("quote", "").put("label", "")
        .put("text", text).put("name", name).put("username", name.drop(1)).put("mine", mine).put("can_delete", mine).put("created_at", "2026-12-24T05:00:00+00:00")

    /** Who a report is about: "" when the server doesn't say, null when nobody goes out of sight. */
    private var away: String? = null

    @Before fun setUp() {
        FakeAndroidKeyStore.install()
        android.provider.Settings.Global.putFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        context.getSharedPreferences("folenzo_agreed", Context.MODE_PRIVATE).edit().clear().commit()
        Agreed.use(context); Agreed.forget(); Agreed.ticked = false
        Api.fake = ::answer
    }
    @After fun tearDown() { Api.fake = null; com.folenzo.app.ui.UndoNote.clear(); PostActs.forget() }

    private fun hasLabel(label: String) = SemanticsMatcher(label) { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }
    private fun settle() = repeat(15) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(20) }
    private fun show(dark: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent { FolenzoTheme(dark) { androidx.compose.material3.Surface(color = Bg) { content() } } }
        settle()
    }
    private fun picture(name: String) { settle(); rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/screens/$name.png") }
    private fun type(box: String, text: String) { rule.onNodeWithContentDescription(box).performTextInput(text); settle() }
    private fun born(day: String, year: String) {
        rule.onNode(hasLabel("Choose Month")).performClick(); settle()
        rule.onNodeWithText("March").performClick(); settle()
        type("Day", day); type("Year", year)
        rule.onNodeWithText("Continue").performClick(); settle()
    }

    @Test fun eighteenIsCountedToTheDay() {
        val today = LocalDate.of(2026, 12, 25)
        assertTrue(oldEnough(LocalDate.of(2008, 12, 25), today)); assertFalse(oldEnough(LocalDate.of(2008, 12, 26), today))
        assertTrue(oldEnough(LocalDate.of(2008, 2, 29), LocalDate.of(2026, 3, 1)))
        assertNull(birthDate(2, "30", "1990", today)); assertNull(birthDate(3, "4", "90", today)); assertNull(birthDate(1, "1", "2027", today)); assertNull(birthDate(1, "1", "1890", today))
        assertEquals(LocalDate.of(1990, 3, 4), birthDate(3, "4", "1990", today))
    }

    @Test fun anAdultGoesFromTheDateToTheBoxToGoogle() {
        show { AgeFirst { SignInScreen() } }
        rule.onAllNodesWithText("18", substring = true).assertCountEquals(0) // the page doesn't say what to answer
        rule.onNode(hasLabel("Choose Month")).performClick(); settle(); rule.onNodeWithText("March").performClick(); settle(); type("Day", "31"); type("Year", "91")
        rule.onNodeWithText("Continue").performClick(); settle()
        rule.onNodeWithText("Check this date. Write the year with four numbers.").assertExists()
        rule.onNodeWithContentDescription("Year").performTextReplacement("1991"); picture("us-1-age")
        Agreed.answered(true); settle()
        rule.onNodeWithText("Continue with Google").performClick(); settle() // the box is still empty
        rule.onNodeWithText("Tick the box to go on.").assertExists()
        picture("us-3-sign-in-box-empty")
        rule.onNodeWithContentDescription("I agree to the Terms and have read the Privacy policy.").performClick(); settle()
        assertTrue(Agreed.ticked); rule.onAllNodesWithText("Tick the box to go on.").assertCountEquals(0)
        picture("us-3-sign-in")
        assertTrue(calls.isEmpty()) // nothing was sent anywhere yet
    }

    @Test fun somebodyYoungerIsTurnedAwayAndThePhoneRemembers() {
        show { AgeFirst { SignInScreen() } }
        born("4", "${LocalDate.now().year - 14}")
        rule.onNodeWithText("Thanks for your interest.", substring = true).assertExists()
        rule.onAllNodesWithText("Continue with Google").assertCountEquals(0)
        picture("us-2-too-young")
        Agreed.use(context) // the app starts again
        assertTrue(Agreed.refused); assertFalse(Agreed.adult); assertTrue(calls.isEmpty())
        assertFalse(context.getSharedPreferences("folenzo_agreed", Context.MODE_PRIVATE).all.toString().contains("${LocalDate.now().year - 14}"))
    }

    @Test fun anAccountFromBeforeIsAskedOnce() {
        show { AgreeFirst("u1") { androidx.compose.material3.Text("Inside") } }
        born("4", "1991")
        rule.onNodeWithText("Before you go on").assertExists()
        rule.onNodeWithText("Continue").performClick(); settle()
        rule.onNodeWithText("Tick the box to go on.").assertExists(); assertTrue(calls.none { it.first == "PUT /me/agree" })
        rule.onNodeWithContentDescription("I agree to the Terms and have read the Privacy policy.").performClick(); picture("us-5-agree-once")
        rule.onNodeWithText("Continue").performClick(); settle()
        rule.onNodeWithText("Inside").assertExists()
        val sent = calls.single { it.first == "PUT /me/agree" }.second!!
        assertEquals(setOf("adult", "terms"), sent.keys().asSequence().toSet()) // never the date
        Agreed.use(context); assertEquals("u1", Agreed.account)
    }

    @Test fun anAccountOfSomebodyYoungerCanOnlyBeDeleted() {
        show { AgreeFirst("u1") { androidx.compose.material3.Text("Inside") } }
        born("4", "${LocalDate.now().year - 15}")
        rule.onNodeWithText("Delete my account").assertExists(); rule.onAllNodesWithText("Inside").assertCountEquals(0)
        picture("us-6-account-closed")
    }

    @Test fun onlyANameAndAUsernameAreAsked() {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        show { SetupScreen(vm) }
        listOf("State", "City", "Mobile").forEach { rule.onAllNodesWithText(it, substring = true).assertCountEquals(0) }
        rule.onNodeWithText("Save and pick hashtags").assertExists()
        type("Username", "maya_c")
        rule.onNodeWithText("Save and pick hashtags").performClick(); settle()
        rule.onNodeWithText("Choose where you live").assertExists() // a phone without a SIM card suggests nothing
        assertTrue(calls.none { it.first.startsWith("PUT") })
        rule.onNode(hasLabel("Choose Country")).performClick(); settle(); rule.onNodeWithText("United States").performClick(); settle()
        picture("us-4-your-details")
    }

    @Test fun aFriendInIndiaWithOneNameJoins() {
        first = "\u092a\u094d\u0930\u093f\u092f\u093e"; last = ""
        org.robolectric.Shadows.shadowOf(context.getSystemService(android.telephony.TelephonyManager::class.java)).setSimCountryIso("in")
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        show { SetupScreen(vm) }
        rule.onNodeWithText("India").assertExists(); rule.onNodeWithText("Only one name? Leave it empty.").assertExists()
        type("Username", "priya_in"); picture("us-11-india-one-name")
        rule.onNodeWithText("Save and pick hashtags").performClick(); settle()
        assertEquals(first, calls.first { it.first == "PUT /me/profile" }.second!!.getString("name"))
        val sent = calls.first { it.first == "PUT /me/details" }.second!!
        assertEquals("India", sent.getString("country")); assertEquals("", sent.getString("last_name"))
    }

    @Test fun thePhonesSimSuggestsTheCountry() =
        assertEquals(listOf("United States", "India", "Another country", ""), listOf("us", "IN", "gb", "").map { com.folenzo.app.ui.countryOf(it) })

    @Test fun aDayIsTheDayWhereThePersonIs() { // 20:00 in London on the 24th is already the 25th in India
        val at = java.time.Instant.parse("2026-12-24T20:00:00Z").toEpochMilli(); val now = java.time.Instant.parse("2026-12-25T06:00:00Z").toEpochMilli()
        assertEquals("Today", com.folenzo.app.ui.sayDay(at, now, java.time.ZoneId.of("Asia/Kolkata")))
        assertEquals("Yesterday", com.folenzo.app.ui.sayDay(at, now, java.time.ZoneId.of("America/Chicago")))
    }

    @Test fun blockingInSettings() {
        show { BlockedPanel({}) {} }
        rule.onNodeWithText("Deals Daily").assertExists(); picture("us-7-blocked-people")
        type("Name or @username", "rick")
        repeat(3) { settle() }
        picture("us-8-find-to-block")
        rule.onNode(hasLabel("Block Rick Harlan")).performClick(); settle()
        assertTrue(calls.any { it.first == "PUT /people/rick_harlan/block" })
        rule.onNodeWithText("@rick_harlan").assertExists()
    }

    @Test fun reportingAPerson() {
        show { ReportSheet("person", "rick_harlan", "@rick_harlan") {} }
        picture("us-9-report-person")
        rule.onNodeWithText("Is under 18").performClick(); settle()
        val sent = calls.single { it.first == "POST /reports" }.second!!
        assertEquals("person rick_harlan underage", listOf("target", "id", "reason").joinToString(" ") { sent.getString(it) })
    }

    @Test fun reportingAComment() {
        show { CommentsPanel(Publication("p1", "c1", "ann", "Ann", false, "Tides", "text", "text/plain", 900, "", "ready", null)) {} }
        picture("us-10-comments")
        rule.onAllNodesWithText("Report").assertCountEquals(1) // not on my own
        rule.onNode(hasLabel("Report the comment of @jo_reads")).performClick(); settle()
        rule.onNodeWithText("Nude or sexual, shown without agreement").performScrollTo().performClick(); settle()
        val sent = calls.single { it.first == "POST /reports" }.second!!
        assertEquals("comment d1 intimate", listOf("target", "id", "reason").joinToString(" ") { sent.getString(it) })
    }

    @Test fun whoeverIReportIsOutOfSightAtOnce() {
        away = "rick_harlan"
        val post = Seen.keep(Publication("p7", "c7", "rick_harlan", "Rick Harlan", false, "Deals", "text", "text/plain", 900, "", "ready", null, personal = true))
        val other = Seen.keep(post.copy(id = "p8"))
        var closed = false; var gone = false
        show { if (!closed) ReportPost(post, onAway = { gone = true }) { closed = true } }
        rule.onNodeWithText("Abuse or hate").performScrollTo().performClick(); settle()
        rule.onNodeWithText("You won't see @rick_harlan until our team decides. They are not told.").assertExists()
        assertFalse(gone); picture("us-12-reported")
        rule.onNodeWithText("Done").performClick(); settle()
        assertTrue(closed && gone && post.id in PostActs.deleted && other.id in PostActs.deleted)
        assertTrue(calls.none { it.first.startsWith("PUT") }) // blocking is only offered
        PostActs.forget(); assertTrue(PostActs.deleted.isEmpty())
    }

    @Test fun afterAReportThePersonCanBeBlockedForGood() {
        away = "rick_harlan"
        show { ReportSheet("person", "rick_harlan", "@rick_harlan") {} }
        rule.onNodeWithText("Is under 18").performClick(); settle()
        rule.onNodeWithText("Block for good").performClick(); settle()
        assertTrue(calls.any { it.first == "PUT /people/rick_harlan/block" })
    }

    @Test fun aReportInACommunityNamesNobody() {
        away = ""
        show { ReportSheet("publication", "p9", "Harbor News") {} }
        rule.onNodeWithText("Spam", substring = true).performScrollTo().performClick(); settle()
        rule.onNodeWithText("You won't see whoever posted this until our team decides. They are not told.").assertExists()
        rule.onAllNodesWithText("Block for good").assertCountEquals(0)
    }

    @Test fun theirOtherCommentsGoToo() {
        away = "jo_reads"
        show { CommentsPanel(Publication("p1", "c1", "ann", "Ann", false, "Tides", "text", "text/plain", 900, "", "ready", null)) {} }
        rule.onNode(hasLabel("Report the comment of @jo_reads")).performClick(); settle()
        rule.onNodeWithText("Spam", substring = true).performScrollTo().performClick(); settle()
        rule.onNodeWithText("Done").performClick(); settle()
        rule.onAllNodesWithText("The part about tides", substring = true).assertCountEquals(0)
        rule.onNodeWithText("Thanks, I'll check it.").assertExists()
    }
}
