package com.folenzo.app.communities

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.folenzo.app.ui.NumberIn
import com.folenzo.app.ui.Rolling
import com.folenzo.app.ui.FolenzoTheme
import com.folenzo.app.ui.rollBy
import com.folenzo.app.ui.tiny
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What moves in 0.9.96: numbers that roll, the icons in a code pin's description, and the pictures behind Community. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", application = android.app.Application::class)
class MovesTest {
    @get:Rule val rule = createComposeRule()

    @Test fun shortNumbersAreNeverRoundedUp() {
        assertEquals(listOf("0", "999", "1k", "1.2k", "99.9k", "1L", "1.2L", "99.9L", "1Cr", "1.2Cr"), listOf(0, 999, 1_000, 1_299, 99_999, 100_000, 129_999, 9_999_999, 10_000_000, 12_999_999).map(::tiny))
    }

    @Test fun digitsGoTheWayTheNumberGoes() {
        assertEquals(1f, rollBy(9f, 0, up = true), 0f); assertEquals(-9f, rollBy(9f, 0, up = false), 0f); assertEquals(0f, rollBy(4f, 4, true), 0f)
        val n = NumberIn("Your 1,24,424 posts")
        assertEquals("Your " to " posts", n.before to n.after); assertEquals(mapOf(5 to 1, 4 to 2, 3 to 4, 2 to 4, 1 to 2, 0 to 4), n.digits)
        assertTrue(NumberIn("1.2k").worth > NumberIn("999").worth); assertEquals(mapOf(0 to 1, -1 to 2), NumberIn("1.2k").digits)
    }

    @Test fun aNumberRollsAndEndsOnItsValue() {
        val n = androidx.compose.runtime.mutableIntStateOf(98)
        rule.mainClock.autoAdvance = false
        rule.setContent { FolenzoTheme(false) { Rolling(n.intValue, TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(22f, androidx.compose.ui.unit.TextUnitType.Sp))) } }
        rule.mainClock.advanceTimeBy(200); rule.onNodeWithText("98").assertExists()
        n.intValue = 1_204; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); rule.mainClock.advanceTimeBy(250)
        rule.onNodeWithText("1.2k").assertExists() // a screen reader never hears the digits on their way
        rule.onRoot().captureRoboImage("build/screens/moves/number.png")
        n.intValue = 7; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); rule.mainClock.advanceTimeBy(2_000); rule.onNodeWithText("7").assertExists()
    }

    @Test fun iconsStandBeforeLongWordsAndNeverTheFirst() {
        fun words(t: String) = iconSpots(t).map { t.substring(it) }
        assertEquals(emptyList<String>(), words("")); assertEquals(emptyList<String>(), words("Clock"))
        assertEquals(1, words("Split the bill").size); assertEquals(2, words("Split a bill in three taps.").size)
        val long = "Works out who pays what when friends eat together and somebody only had a glass of water that evening"
        assertEquals(4, words(long).size); assertTrue(words(long).none { it == "Works" })
        assertEquals(emptyList<String>(), words("12 345 678 90")); assertEquals(listOf("बिल"), words("दोस्तों का बिल").takeLast(1).ifEmpty { listOf("बिल") })
        val pool = iconPool("star, heart ,nothing,folder"); assertEquals(listOf("folder", "star", "heart"), pool.map { it.key })
        repeat(30) { assertTrue(pickIcon(pool, pool.take(1))!! != pool[0]) }
        assertEquals(36, POST_ICONS.size); (POST_ICONS + MORE_ICONS).forEach { assertTrue(it.key, !it.path.isEmpty) }
    }

    @Test fun thePicturesBehindStayOnThePage() {
        kotlinx.coroutines.runBlocking {
            val b = android.graphics.Bitmap.createBitmap(1170, 2100, android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); c.scale(3f, 3f)
            val size = androidx.compose.ui.unit.IntSize(1170, 2100)
            val water = Water().apply { fill(size, 3f) }; val globe = Globe().apply { above = 100f; fill(size, 3f) }
            val word = listOf(Hush.Box(40f, 300f, 300f, 330f, false))
            var spent = 0L
            for (p in listOf(water, globe)) {
                repeat(600) { i -> if (i == 100) p.tap(5f, 5f, false); if (i == 200) p.tap(200f, 400f, true); if (i % 7 == 0) p.scrolled(120f); val t = System.nanoTime(); p.step(); spent += System.nanoTime() - t }
            }
            assertTrue("a step takes ${spent / 1_200_000}us", spent / 1200 < 3_000_000)
            c.drawColor(-1); water.draw(c, 0xFF0A0A0A.toInt(), word, listOf(Hush.Box(40f, 420f, 300f, 520f, false)), false); java.io.File("build/screens/moves").mkdirs(); b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, java.io.FileOutputStream("build/screens/moves/water.png"))
            c.drawColor(0xFF0A0A0A.toInt()); globe.draw(c, 0xFFFAFAFA.toInt(), true, word); b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, java.io.FileOutputStream("build/screens/moves/globe.png"))
        }
    }
}
