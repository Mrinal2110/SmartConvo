package app.smartconvo.communities

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.smartconvo.ui.AppViewModel
import app.smartconvo.ui.Bg
import app.smartconvo.ui.DockFilter
import app.smartconvo.ui.FakeAndroidKeyStore
import app.smartconvo.ui.MainScreen
import app.smartconvo.ui.PlanGate
import app.smartconvo.ui.SmartConvoTheme
import app.smartconvo.ui.detailProblems
import app.smartconvo.ui.indianMobile
import com.github.takahirom.roborazzi.captureRoboImage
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

/** Home before and after a person gives their details, and what signing out leaves on the phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class FeedGateTest {
    @get:Rule val rule = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var vm: AppViewModel
    private val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
    @Volatile private var given = false
    @Volatile private var community = false
    @Volatile private var sent: JSONObject? = null

    private fun post(i: Int) = JSONObject().put("id", "h$i").put("community_id", "c1").put("community_handle", "greenfield").put("community_name", "Greenfield School")
        .put("title", "Notice $i").put("kind", "text").put("mime", "text/plain").put("size", 900).put("status", "ready")
        .put("published_at", "2026-12-1${9 - i}T04:00:00+00:00").put("matched", JSONArray().put("exams"))

    private fun details() = JSONObject().put("first_name", "Asha").put("last_name", "Rao").put("email", "asha@example.com").put("country", "India")
        .put("mobile", "").put("state", "").put("city", "").put("missing", JSONArray(if (given) emptyList<String>() else listOf("mobile", "state", "city")))
        .put("states", JSONArray(listOf("Karnataka", "Kerala"))).put("complete", given)

    private fun answer(method: String, path: String, body: JSONObject?): JSONObject {
        asked += "$method $path"
        return when {
            path == "/app/look" -> JSONObject().put("home", JSONObject()).put("plan", JSONObject().put("premium_gate", true).put("details", given)
                .put("signed_up", given).put("home", given).put("community", given && community).put("preview_posts", if (given) JSONObject.NULL else 20))
            path.startsWith("/posts") -> JSONObject().put("items", JSONArray((0 until if (given) 4 else 2).map(::post))).put("locked", !given)
            path == "/me/details" && method == "PUT" -> { sent = body; given = true; details() }
            path == "/me/details" -> details()
            else -> JSONObject()
        }
    }

    @Before fun setUp() {
        FakeAndroidKeyStore.install()
        Api.fake = ::answer
        android.provider.Settings.Global.putFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        vm = AppViewModel(ApplicationProvider.getApplicationContext())
        repeat(200) { if (vm.busy) { ShadowLooper.idleMainLooper(); Thread.sleep(20) } }
        HomeCache.clear(context); HomeCache.use(context, "a")
    }

    @After fun tearDown() { HomeCache.clear(context); Api.fake = null }

    private fun settle() = repeat(20) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(20) }
    private fun show(content: @Composable () -> Unit) {
        kotlinx.coroutines.runBlocking { HomeCache.refreshLook(context) }
        rule.setContent { SmartConvoTheme(false) { androidx.compose.material3.Surface(color = Bg) { content() } } }
        settle()
    }
    private fun picture(name: String) = rule.onAllNodes(isRoot()).onLast().captureRoboImage("build/screens/$name.png")

    @Test fun startsOnMySpaceAndHidesCommunity() {
        show { MainScreen(vm) }
        rule.onNodeWithContentDescription("My Space").assertExists()
        rule.onAllNodesWithContentDescription("Community").assertCountEquals(0)
        rule.onNodeWithContentDescription("Add").let { runCatching { it.assertExists() } }
        assertTrue(asked.none { it.startsWith("GET /posts") }) // the free posts aren't used up before hashtags are picked
    }

    @Test fun looksThenGivesDetailsThenHomeIsOpen() {
        vm.updateKeywords(listOf("exams")); community = true
        show { MainScreen(vm) }
        rule.onAllNodesWithContentDescription("dore").onLast().performClick(); settle()
        rule.onAllNodesWithText("Notice 0").onFirst().assertExists(); picture("60-home-before-details")
        rule.onAllNodesWithText("Notice 0").onFirst().performClick(); settle()
        rule.onNodeWithText("asha@example.com").assertExists(); rule.onAllNodesWithText("First name").assertCountEquals(0)
        rule.onNodeWithText("Open feed").performClick(); settle()
        rule.onNodeWithText("Choose your state").assertExists(); assertNull(sent)
        picture("61-open-your-feed")
        rule.onNodeWithContentDescription("Mobile (optional)").performTextInput("12")
        rule.onNodeWithContentDescription("City").performTextInput("Mysuru")
        PlanGate.draft["state"] = "Karnataka"; settle()
        rule.onNodeWithText("Open feed").performScrollTo().performClick(); settle()
        rule.onNodeWithText("Check this number, or leave it empty").assertExists(); assertNull(sent) // it can be left empty, but not wrong
        PlanGate.draft["mobile"] = ""; settle()
        rule.onNodeWithText("Open feed").performScrollTo().performClick(); settle()
        assertEquals("", sent!!.optString("mobile")); assertEquals("Asha", sent!!.getString("first_name"))
        assertFalse(PlanGate.homeLocked); assertTrue(PlanGate.draft.isEmpty())
        rule.onAllNodesWithText("Notice 2").onFirst().assertExists()
        settle(); rule.onNodeWithContentDescription("Community").assertExists() // an admin had allowed it
    }

    @Test fun anotherAccountStartsClean() {
        HomeCache.prefs(context).edit().putString("feed", "{}").commit(); DockFilter.tag = "exams"
        kotlinx.coroutines.runBlocking { HomeCache.refreshLook(context) }
        assertTrue(HomeCache.use(context, "a")); assertEquals("{}", HomeCache.prefs(context).getString("feed", null))
        assertFalse(HomeCache.use(context, "b")); assertNull(HomeCache.prefs(context).getString("feed", null))
        assertFalse(PlanGate.gate); assertNull(DockFilter.tag)
    }

    @Test fun mobileNumbers() {
        listOf("9845012345", "+91 98450 12345", "09845012345", "919845012345").forEach { assertTrue(it, indianMobile(it)) }
        listOf("", "12345", "5845012345", "9999999999", "9898989898", "98450x12345").forEach { assertFalse(it, indianMobile(it)) }
        assertEquals(setOf("state"), detailProblems(mapOf("country" to "India", "mobile" to "9845012345"), listOf("mobile", "state")).keys)
    }
}
