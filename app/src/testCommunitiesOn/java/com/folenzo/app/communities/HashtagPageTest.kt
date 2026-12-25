package com.folenzo.app.communities

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.FakeAndroidKeyStore
import com.folenzo.app.ui.FirstHashtags
import com.folenzo.app.ui.Keywords
import com.folenzo.app.ui.FolenzoTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The hashtag page of version 15: five seconds to change one's mind under Yours, never fewer than seven, and Activity. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class HashtagPageTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var vm: AppViewModel
    private val sent = mutableListOf<String>()
    private var works = true
    private val mine = listOf("technology", "code", "exams", "recipes", "short stories", "reading", "housing", "statistics")

    @Before fun setUp() {
        FakeAndroidKeyStore.install(); Folenzo.verified.value = true
        val context = ApplicationProvider.getApplicationContext<Application>()
        context.getSharedPreferences("folenzo_hashtags", 0).edit().clear().commit(); context.getSharedPreferences("settings", 0).edit().clear().commit()
        vm = AppViewModel(context); vm.updateKeywords(mine); com.folenzo.app.ui.UndoNote.clear()
        Api.fake = { m, path, body ->
            when {
                path == "/me/home-hashtags" -> { sent += "$m $body"; if (!works) throw java.io.IOException("no connection"); JSONObject() }
                path == "/hashtags/numbers" -> JSONObject().put("tags", JSONObject().apply {
                    (mine + listOf("code pin", "article", "web pages")).forEachIndexed { i, t ->
                        val week = List(7) { d -> (i * 3 + d * 5) % (9 - i.coerceAtMost(7)) }
                        put(t, JSONObject().put("posts", 40 - i * 3).put("week", JSONArray(week)).put("people", 4).put("reach", 4400 / (i + 1)).put("before", if (i % 3 == 2) week.sum() else 8))
                    }
                })
                path == "/hashtags?active=true" -> JSONObject().put("groups", JSONArray().put(JSONObject().put("kind", "All").put("tags", JSONArray((mine + listOf("code pin", "article", "web pages")).map { JSONObject().put("tag", it) }))))
                path == "/me/hashtags" -> JSONObject().put("items", JSONArray())
                else -> JSONObject()
            }
        }
        Keywords.cloud = null
    }
    @After fun tearDown() { Keywords.cloud = null; Keywords.posts = emptyMap(); Api.fake = null }

    private fun wait(n: Int = 25) = repeat(n) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(10) }
    private fun shot(name: String) { rule.onRoot().captureRoboImage("build/screens/tags/$name.png") }
    private fun show(dark: Boolean = false) { rule.setContent { FolenzoTheme(dark) { androidx.compose.material3.Surface(color = Bg) { HashtagPage(vm, onSee = {}, onClose = {}) } } }; wait() }

    @Test fun takenOffStaysFiveSeconds() {
        show(); shot("yours")
        rule.onNodeWithContentDescription("Take #Code off your Home").performClick(); wait(5); shot("taken-off")
        rule.onNodeWithText("Taken off. Tap + to keep it").assertExists(); assertEquals(7, vm.keywords.size)
        wait(35); rule.onNodeWithText("#Code").assertExists()
        rule.onNodeWithContentDescription("Add #Code to your Home").performClick(); wait(3); assertTrue("code" in vm.keywords)
        rule.onNodeWithText("Taken off. Tap + to keep it").assertDoesNotExist()
        rule.onNodeWithContentDescription("Take #Exams off your Home").performClick(); wait(65)
        rule.onNodeWithText("#Exams").assertDoesNotExist()
        // Seven are left: the next one can't go.
        rule.onNodeWithContentDescription("Take #Code off your Home").performClick(); wait(3)
        assertEquals(7, vm.keywords.size); assertTrue("at least 7" in com.folenzo.app.ui.UndoNote.now!!.text)
    }

    @Test fun activityShowsThisWeekBesideTheOneBefore() {
        show(); rule.onNodeWithText("Activity").performClick(); wait(); shot("activity")
        rule.onNodeWithText("Posts in the last 7 days, against the 7 before.").assertExists()
        rule.onNodeWithText("#CodePin").assertDoesNotExist(); rule.onNodeWithText("#Article").assertDoesNotExist()
        rule.onNodeWithText("Rising").performClick(); wait(); shot("activity-rising"); rule.onNodeWithText("Quietest").performClick(); wait(); shot("activity-quietest")
    }
    @Test fun activityDark() { show(true); rule.onNodeWithText("Activity").performClick(); wait(); shot("activity-dark") }

    @Test fun whatAPostIsHasItsOwnCategory() {
        show(); rule.onNodeWithText("Kinds of post").performClick(); wait(); shot("kinds")
        rule.onNodeWithText("#CodePin").assertExists(); rule.onNodeWithText("#Article").assertExists(); rule.onNodeWithText("#Code").assertDoesNotExist()
    }

    @Test fun whatIFollowIsKeptWithTheAccount() {
        val context = ApplicationProvider.getApplicationContext<Application>(); works = false
        fun note() = com.folenzo.app.ui.UndoNote.now?.text
        rule.setContent { androidx.compose.runtime.LaunchedEffect(vm.keywords) { keepTags(context, "u1", vm.keywords, told = true) } }
        wait(20); assertEquals(1, sent.size); assertEquals(null, note())
        works = true; wait(310); assertEquals(2, sent.size); assertTrue("PUT" in sent[1] && "short stories" in sent[1]); assertTrue("kept with your account" in note()!!)
        rule.runOnIdle { vm.updateKeywords(mine.take(6)) }; wait(40); assertEquals("never fewer than seven", 2, sent.size)
        rule.runOnIdle { vm.updateKeywords(mine) }; wait(40); assertEquals("nothing new", 2, sent.size)
    }
}
