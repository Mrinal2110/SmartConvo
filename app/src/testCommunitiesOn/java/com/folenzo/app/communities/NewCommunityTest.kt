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
import androidx.compose.ui.test.performTextReplacement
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

/** No two communities have the same name (Bru, 25 Dec): it is looked up while it is typed, and once more when it is made. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", application = Application::class)
class NewCommunityTest {
    @get:Rule val rule = createComposeRule()
    private var taken = setOf("stats club")
    private val asked = mutableListOf<String>()
    private var online = true

    @Before fun setUp() {
        FakeAndroidKeyStore.install(); Folenzo.verified.value = true
        Api.fake = { m, path, _ ->
            asked += "$m $path"
            when {
                path.startsWith("/community-names") -> {
                    if (!online) throw java.io.IOException("no connection")
                    val n = java.net.URLDecoder.decode(path.substringAfter("name="), "UTF-8")
                    JSONObject().put("name", n).put("state", if (n.lowercase() in taken) "taken" else if ("Greenfield School" in n) "near" else "free").apply { if (n.lowercase() in taken) put("try", "$n Hyderabad") }
                }
                m == "POST" && path == "/communities" -> throw ApiError(409, "that name is taken")
                else -> JSONObject()
            }
        }
    }
    @After fun tearDown() { Api.fake = null }

    private fun wait(n: Int = 12) = repeat(n) { rule.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper(); Thread.sleep(10) }
    private fun shot(name: String) { rule.onRoot().captureRoboImage("build/screens/community/$name.png") }
    private fun type(text: String) { rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextReplacement(text); wait() }

    @Test fun theNameIsLookedUpWhileItIsTyped() {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        rule.setContent { FolenzoTheme(false) { androidx.compose.material3.Surface(color = Bg) { CreatePage(CommunitiesHost(vm, {})) } } }; wait()
        rule.onNodeWithText("No two communities can have the same name.").assertExists(); rule.onNodeWithText("Next").assertIsNotEnabled()
        type("stats club"); shot("taken"); rule.onNodeWithText("Already taken. Try stats club Hyderabad").assertExists(); rule.onNodeWithText("Next").assertIsNotEnabled()
        rule.onNodeWithText("Already taken. Try stats club Hyderabad").performClick(); wait(); shot("free")
        rule.onNodeWithText("This name is free.").assertExists(); rule.onNodeWithText("Next").assertIsEnabled()
        type("Greenfield School Pune"); shot("near"); rule.onNodeWithText("Too close to a verified community's name.").assertExists(); rule.onNodeWithText("Next").assertIsNotEnabled()
        // Free while it was typed, and somebody took it before Create.
        type("Chess Friends"); rule.onNodeWithText("Club").performClick(); rule.onNodeWithText("Next").performClick(); wait()
        rule.onNodeWithText("Member").performClick(); rule.onNodeWithText("I'll post only documents", substring = true).performClick(); wait(3)
        taken = taken + "chess friends"; rule.onNodeWithText("Create").performClick(); wait(); shot("just-taken")
        assertTrue("POST /communities" in asked); rule.onNodeWithText("Someone just took it. Try Chess Friends Hyderabad").assertExists(); rule.onNodeWithText("Next").assertIsNotEnabled()
        // Without a connection nobody is stuck here: the server looks at Create.
        online = false; type("River Readers"); rule.onNodeWithText("The name is checked when you create it.").assertExists(); rule.onNodeWithText("Next").assertIsEnabled()
    }
}
