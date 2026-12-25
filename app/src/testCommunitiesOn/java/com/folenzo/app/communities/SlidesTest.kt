package com.folenzo.app.communities

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** PowerPoint slides drawn on the phone (testdata/slides/deck.pptx, made by build.py beside it). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class SlidesTest {
    private val deck = File("../testdata/slides/deck.pptx").readBytes()
    private fun near(want: Long, got: Int) = assertTrue("wanted ${want.toString(16)}, got ${Integer.toHexString(got)}",
        abs(Color.red(want.toInt()) - Color.red(got)) + abs(Color.green(want.toInt()) - Color.green(got)) + abs(Color.blue(want.toInt()) - Color.blue(got)) < 24)
    /** The colour at a place given in inches, as the deck was made. */
    private fun Bitmap.at(x: Double, y: Double) = getPixel((x / 13.333 * width).toInt(), (y / 7.5 * height).toInt())

    @Test fun slidesKeepTheirDesign() = runBlocking {
        val s = SlidePages.of("pptx", deck)!!
        assertEquals(6, s.count)
        val all = List(s.count) { s.page(it, 960)!! }
        File("build/screens/slides").mkdirs()
        all.forEachIndexed { i, b -> File("build/screens/slides/${i + 1}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        assertEquals(960 to 540, all[0].width to all[0].height)
        near(0xFF0F172A, all[0].at(0.4, 0.4))   // the background
        near(0xFFF59E0B, all[0].at(0.86, 3.0))  // the bar
        near(0xFFFF9A60, all[0].at(8.0, 0.3))   // the picture
        near(0xFFFFFFFF, all[1].at(0.4, 3.8))
        near(0xFFFFFFFF, all[1].at(2.6, 2.55))  // the round over the coloured card
        near(0xFF10B981, all[4].at(6.7, 5.4))   // the arrow
        near(0xFF4F81BD, all[4].at(3.0, 1.6))   // the table's first row
        assertTrue(s.words(4)!!.contains("₹199"))
        s.close()
        assertNull(s.page(1, 500))
    }

    @Test fun theSmallPictureShowsWholeSlides() = runBlocking {
        val f = OpenedFile("k", "pptx")
        f.open(androidx.test.core.app.ApplicationProvider.getApplicationContext(), androidx.compose.ui.text.TextMeasurer(
            androidx.compose.ui.text.font.createFontFamilyResolver(androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()), androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr),
            androidx.compose.ui.unit.Density(1f)) { deck }
        val still = stillOf(f)!!.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        assertEquals(480 to 640, still.width to still.height)
        assertTrue(!oneColour(still))
    }

    @Test fun onlyPowerPointFilesAreSlides() {
        assertNotNull(SlidePages.of("bin", deck)) // posted before folenzo knew the type
        assertNull(SlidePages.of("docx", deck))
        assertNull(SlidePages.of("pptx", "not a zip".toByteArray()))
        val other = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { it.putNextEntry(ZipEntry("a.xml")); it.closeEntry() } }.toByteArray()
        assertNull(SlidePages.of("bin", other))
        assertEquals("pptx" to PPTX, endingOf(PPTX) to mimeOf("Deck.PPTX"))
    }
}
