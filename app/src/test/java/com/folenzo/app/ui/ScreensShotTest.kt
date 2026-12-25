package com.folenzo.app.ui

import android.app.Application
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.foundation.layout.size
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * Screenshots of the main screens on the JVM (this machine has no emulator), to compare with Bru's Nocturne kit.
 * Run: ./gradlew :app:testDebugUnitTest --tests '*ScreensShotTest*' -Proborazzi.test.record=true
 * PNGs land in app/build/screens/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-night-xxhdpi", application = Application::class)
class ScreensShotTest {
    @get:Rule val rule = createComposeRule()

    private fun vm(): AppViewModel {
        FakeAndroidKeyStore.install()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app)
        vm.updateDisplayName("Arvind Bhaskar")
        // The library opens in the background; import once it's there.
        val lib = AppViewModel::class.java.getDeclaredField("library").apply { isAccessible = true }
        repeat(200) { if (lib.get(vm) == null) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
        vm.importText("Statement Nov 23", SAMPLE) {}
        vm.importText("Offer letter ScaleTech", "Offer letter. ScaleTech is pleased to offer you the role of Engineer.") {}
        repeat(200) { if (vm.documents.size < 2) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
        println("SHOTDEBUG docs=${vm.documents.size} busy=${vm.busy} imports=${vm.imports.map { it.name + ":" + it.state + ":" + it.detail }}")
        return vm
    }

    private fun shot(name: String, dark: Boolean = true, then: (() -> Unit)? = null, content: @Composable () -> Unit) {
        rule.setContent { FolenzoTheme(dark) { androidx.compose.material3.Surface(color = Bg) { content() } } }
        rule.mainClock.advanceTimeBy(1500)
        then?.let { it(); rule.mainClock.advanceTimeBy(800) }
        rule.onRoot().captureRoboImage("build/screens/$name.png")
    }

    @Test fun home() { val v = vm(); shot("01-home") { MainScreen(v) } }
    @Test fun space() { val v = vm(); shot("03-my-space") { SpaceScreen(v) {} } }
    @Test fun reader() { val v = vm(); val d = v.documents.first { it.name.startsWith("Statement") }; shot("06-reader") { ReaderScreen(v, d) {} } }
    @Test fun readerLight() { val v = vm(); val d = v.documents.first { it.name.startsWith("Statement") }; shot("06-reader-light", dark = false) { ReaderScreen(v, d) {} } }
    @Test fun spaceLight() { val v = vm(); shot("03-my-space-light", dark = false) { SpaceScreen(v) {} } }
    /** A document's details open from its three dots, More, then Details. */
    private fun details(name: String) {
        rule.onNodeWithContentDescription("Options for $name").performClick(); rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("More").performClick(); rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Details").performClick(); rule.mainClock.advanceTimeBy(800)
    }
    @Test fun spaceExpanded() {
        val v = vm()
        shot("03-file-details-light", dark = false, then = { details("Statement Nov 23") }) { SpaceScreen(v) {} }
    }
    // 19 Dec reorganisation: My Space without its title, details without Chat/Talk, the round + menu, search.
    @Test fun r40Space() { val v = vm(); shot("r40-my-space", dark = false) { SpaceScreen(v) {} } }
    @Test fun r41Details() {
        val v = vm()
        shot("r41-file-details", dark = false, then = { details("Statement Nov 23") }) { SpaceScreen(v) {} }
    }
    @Test fun r42AddMenu() {
        val v = vm()
        shot("r42-add-menu-my-space", dark = false) {
            androidx.compose.foundation.layout.Box {
                SpaceScreen(v) {}
                AddButton(true, {}, listOf(
                    AddAction(com.folenzo.app.R.drawable.nk_file, "Add file") {}, AddAction(com.folenzo.app.R.drawable.nk_code, "Add code") {}))
            }
        }
    }
    @Test fun r43AddMenuCommunity() {
        val v = vm()
        shot("r43-add-menu-community", dark = false) {
            AddButton(true, {}, listOf(AddAction(com.folenzo.app.R.drawable.nk_up, "New post") {}, AddAction(com.folenzo.app.R.drawable.nk_rename, "New article") {}))
        }
    }
    /** Search opens in My Space's own bar and narrows the list under it. */
    @Test fun r44SearchSpace() {
        val v = vm()
        shot("r44-search-my-space", dark = false, then = {
            rule.onNodeWithContentDescription("Search").performClick(); rule.mainClock.advanceTimeBy(800)
            rule.onNodeWithContentDescription("Search My Space").performTextInput("state")
        }) { SpaceScreen(v) {} }
        rule.onNodeWithText("Statement Nov 23").assertExists(); rule.onNodeWithText("Offer letter ScaleTech").assertDoesNotExist()
    }
    /** A deleted file comes back with Undo. */
    @Test fun undoBringsBack() {
        val v = vm()
        val id = v.documents.first { it.name.startsWith("Statement") }.docId
        val back = v.hide(id)
        org.junit.Assert.assertEquals(1, v.documents.size)
        back(); org.junit.Assert.assertEquals(2, v.documents.size)
    }
    @Test fun r45Settings() {
        val v = vm(); shot("r45-settings", dark = false) { SettingsScreen(v) {} }
        rule.onNodeWithText("Files").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithText("Files on this phone").assertExists(); rule.onNodeWithText("Done").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Clear chats").assertDoesNotExist(); rule.onNodeWithText("folenzo").performScrollTo(); rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screens/r45-settings-end.png")
    }
    @Test fun launch() { shot("00-launch") { LaunchHold() } }
    /** Another name from the panel, before anybody drew it: plain text that fits between the buttons. */
    @Test fun aLongPlainName() {
        Brand.take(Brand.Look("A Name That Is Long", "0 0 9 9", "M0 0h9v9z", "", ""))
        try {
            shot("00-long-name", dark = false) {
                androidx.compose.foundation.layout.Column {
                    BrandTitle("You", androidx.compose.ui.Modifier.widthIn(max = 120.dp)); BrandMark(36f)
                }
            }
            rule.onNodeWithContentDescription("A Name That Is Long, You").assertExists()
        } finally { Brand.take(Brand.BUILT_IN) }
    }
    @Test fun r46Welcome() { val v = vm(); shot("r46-welcome", dark = false) { WelcomeGuide(v) } }

    /** Tapping a file reads it, and tapping a tag shows only its files; tapping it again shows them all. */
    @Test fun tapReadsAndTagFilters() {
        val v = vm()
        val id = v.documents.first { it.name.startsWith("Statement") }.docId
        v.createFolder("Money", setOf(id))
        repeat(40) { if (v.folders.isEmpty()) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
        var opened: String? = null
        shot("06-tag-files-light", dark = false, then = { rule.onNodeWithText("#Money").performClick() }) { SpaceScreen(v) { opened = it } }
        rule.onNodeWithText("Offer letter ScaleTech").assertDoesNotExist()
        rule.onNodeWithText("Statement Nov 23").performClick()
        org.junit.Assert.assertEquals(id, opened)
        rule.runOnIdle { v.openTag = null }
        rule.mainClock.advanceTimeBy(800)
        rule.onNodeWithText("Offer letter ScaleTech").assertExists()
    }
    /** A page an earlier version saved (a chat) is dropped when folenzo is brought back, instead of crashing it. */
    @Test fun oldPagesAreDropped() {
        for (old in listOf("dore", "doc", "stack", "talk", "search")) org.junit.Assert.assertNull(decodeDest("""{"k":"$old","doc":"d1","stack":"s1"}"""))
        for (d in listOf(Dest.Tabs, Dest.Settings, Dest.FileView("d1"), Dest.WhatWasRead("d1"))) org.junit.Assert.assertEquals(d, decodeDest(encodeDest(d)))
    }
    /** Questions saved by an earlier version stay until the person deletes them in Settings. */
    @Test fun oldChatsStayUntilDeleted() {
        FakeAndroidKeyStore.install()
        val store = com.folenzo.app.data.SqliteLibraryStore(ApplicationProvider.getApplicationContext<Application>())
        store.writableDatabase.execSQL("INSERT INTO chats(library_id, scope_key, seq, asked_at, question) VALUES('personal', 'all', 1, 1, 'q')")
        val v = vm()
        org.junit.Assert.assertTrue(v.oldChats)
        v.deleteOldChats()
        repeat(100) { if (store.hasChats("personal")) { ShadowLooper.idleMainLooper(); Thread.sleep(30) } }
        org.junit.Assert.assertFalse(store.hasChats("personal")); org.junit.Assert.assertFalse(v.oldChats)
        org.junit.Assert.assertEquals(2, v.documents.size)
    }
    @Test fun settings() { val v = vm(); shot("08-settings", dark = false) { SettingsScreen(v) {} } }
    @Test fun whatWasRead() {
        val v = vm(); val doc = v.documents.first { it.name.startsWith("Statement") }
        shot("05-what-was-read") { ReaderScreen(v, doc, testing = true) {} }
    }
    // The experiment's screens.
    @Test fun welcome() { val v = vm(); shot("40-welcome-light", dark = false) { WelcomeGuide(v) } }
    @Test fun welcomeDark() { val v = vm(); shot("40-welcome-dark") { WelcomeGuide(v) } }
    @Test fun keywords() { val v = vm(); Keywords.cloud = listOf("Life" to listOf("water", "tax"), "School" to listOf("exams")); v.updateKeywords(listOf("water", "exams", "tax")); shot("41-keywords-light", dark = false) { FirstHashtags(v.keywords, { v.updateKeywords(it) }) {} } }
    @Test fun spaceTags() {
        val v = vm()
        v.createFolder("Money", v.documents.map { it.docId }.toSet())
        repeat(40) { if (v.folders.isEmpty()) { ShadowLooper.idleMainLooper(); Thread.sleep(50) } }
        shot("43-my-space-tag-on-light", dark = false, then = { rule.onAllNodes(androidx.compose.ui.test.hasText("#Money"))[0].performClick() }) { SpaceScreen(v) {} }
    }
    @Test fun spaceSelect() {
        val v = vm()
        shot("44-my-space-select-light", dark = false, then = {
            rule.onAllNodes(androidx.compose.ui.test.hasText("Statement Nov 23"))[0].performTouchInput { longClick() }
            rule.mainClock.advanceTimeBy(800)
            rule.onAllNodes(androidx.compose.ui.test.hasText("Select several"))[0].performClick()
        }) { SpaceScreen(v) {} }
    }
    @Test fun homeLight() { val v = vm(); shot("01-home-light", dark = false) { MainScreen(v) } }

    companion object {
        const val SAMPLE = "Payments Bank\nStatement of account\nNAME : MEENA JOSHI\nOpening balance : Rs. 12,000.00\nClosing balance : Rs. 17,488.00\n"
    }
}
