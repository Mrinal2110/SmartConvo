package app.smartconvo.communities

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.test.core.app.ApplicationProvider
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.ExtractionNotes
import app.smartconvo.engine.SourceLocator
import app.smartconvo.ui.sayDay
import app.smartconvo.ui.sayGroup
import app.smartconvo.ui.sayWhen
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.LocalDateTime
import java.time.ZoneId

/** The small parts under the design of 22 Dec: the install code, dates in words, tables in the reader, a photo's color, a deleted file. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NewPartsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val utc = ZoneId.of("UTC")
    private fun at(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0) = LocalDateTime.of(y, m, d, h, min).atZone(utc).toInstant().toEpochMilli()

    @After fun tearDown() { Api.fake = null }

    /** The code goes once for each account, is tried again after a bad network, and a normal build sends nothing. */
    @Test fun installCodeIsSentOnce() = runBlocking {
        val sent = mutableListOf<String>()
        Api.fake = { _, _, _ -> throw IOException("offline") }
        assertFalse(InstallCode.send(app, "u1", "abc"))
        Api.fake = { m, p, b -> sent += "$m $p $b"; JSONObject() }
        assertTrue(InstallCode.send(app, "u1", "abc"))
        assertFalse(InstallCode.send(app, "u1", "abc"))
        assertTrue(InstallCode.send(app, "u2", "abc"))
        assertFalse(InstallCode.send(app, "u3", ""))
        assertEquals(2, sent.size)
        assertTrue(sent[0].contains("abc"))
    }

    @Test fun datesInWords() {
        val now = at(2026, 12, 22)
        assertEquals("Just now", sayWhen(now - 20_000, now, utc))
        assertEquals("1 minute ago", sayWhen(now - 60_000, now, utc))
        assertEquals("2 hours ago", sayWhen(at(2026, 12, 22, 10), now, utc))
        assertEquals("Yesterday", sayWhen(at(2026, 12, 21, 23), now, utc))
        assertEquals("Sunday", sayDay(at(2026, 12, 20), now, utc))
        assertEquals("Last week", sayDay(at(2026, 12, 10), now, utc))
        assertEquals("1 December", sayDay(at(2026, 12, 1), now, utc))
        assertEquals("8 December 2025", sayDay(at(2025, 12, 8), now, utc))
        assertEquals(listOf("This week", "Last week", "November", "December 2025"), listOf(at(2026, 12, 18), at(2026, 12, 14), at(2026, 11, 3), at(2025, 12, 3)).map { sayGroup(it, now, utc) })
    }

    /** A table stays a table, where it stands, with an empty cell kept empty. */
    @Test fun readerKeepsTables() {
        fun cell(i: Int, r: Int, c: Int, t: String, role: String? = null) = Block(i, BlockKind.CELL, t, SourceLocator(page = 1, table = 1, row = r, column = c), role = role)
        val doc = DocumentRevision("d", 1, "stock.pdf", DocFormat.PDF, listOf(
            Block(0, BlockKind.PARAGRAPH, "Before", SourceLocator(page = 1)),
            cell(1, 1, 1, "Item", "HEADER"), cell(2, 1, 2, "Boxes", "HEADER"), cell(3, 2, 1, "Blue pens"), cell(4, 2, 2, "97"), cell(5, 3, 1, "Glue"), cell(6, 3, 2, ""),
            Block(7, BlockKind.PARAGRAPH, "After", SourceLocator(page = 1)),
        ), ExtractionNotes(), 9, 0)
        val out = pieces(doc)
        assertEquals(3, out.size)
        val t = out[1] as Piece.Table
        assertEquals(listOf(listOf("Item", "Boxes"), listOf("Blue pens", "97"), listOf("Glue", "")), t.rows)
        assertEquals(1, t.head)
    }

    @Test fun buttonTakesThePhotosColor() {
        fun photo(c: Int) = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }.asImageBitmap()
        assertNull(colorOf(photo(android.graphics.Color.GRAY)))
        val red = colorOf(photo(android.graphics.Color.RED))
        assertNotNull(red); assertTrue(red!!.red > red.blue && red.luminance() in 0.1f..0.6f)
    }

    /** The post stays when its owner deletes a file; that file says so and has no bookmark. */
    @Test fun deletedFileStaysAsGone() {
        fun file(i: Int, gone: Boolean) = JSONObject().put("index", i).put("name", "File $i").put("mime", "application/pdf").put("size", 10).put("pages", 2).put("gone", gone)
        val p = JSONObject().put("id", "p").put("community_id", "c").put("title", "Two files").put("kind", "file").put("files", JSONArray().put(file(0, false)).put(file(1, true)))
        val post = Api.postsOf(JSONObject().put("items", JSONArray().put(p)).toString()).items.first().first
        assertEquals(listOf(false, true), filesOf(post).map { it.gone })
    }
}
