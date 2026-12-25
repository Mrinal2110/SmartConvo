package com.folenzo.app

import android.content.Intent
import android.os.Debug
import android.util.Log
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.folenzo.app.security.Originals
import com.folenzo.app.ui.PdfPages
import com.folenzo.app.ui.csvRows
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The original-file viewer on a real Android runtime: the kept copy is encrypted at rest and removed with
 * the document, PDF pages draw with PdfRenderer (time and memory logged per file), CSV splits into cells,
 * and Office files get a read-only content link for an installed viewer.
 */
@RunWith(AndroidJUnit4::class)
class OriginalViewerDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets
    private val originals = Originals(ctx)

    @Test fun keptCopyIsEncryptedAndDeleted() {
        val bytes = assets.open("lookalike/Invoice-QX42ZP7B.pdf").use { it.readBytes() }
        originals.save("viewer-test", bytes)
        val stored = File(ctx.filesDir, "originals/viewer-test.bin")
        assertTrue(stored.isFile)
        val head = String(stored.readBytes().copyOfRange(0, 64), Charsets.ISO_8859_1)
        assertFalse("kept copy must not be plain PDF", "%PDF" in head)
        assertArrayEquals(bytes, originals.read("viewer-test"))
        originals.delete("viewer-test")
        assertFalse(stored.exists())
        assertFalse(originals.has("viewer-test"))
    }

    @Test fun pdfPagesDrawWithinBudget() = runBlocking {
        val table = StringBuilder("VIEW TABLE | file | KB | pages | open ms | first page ms (1080 px) | sharp page ms (2160 px) | all pages ms | heap+native MB\n")
        for (file in listOf("lookalike/Statement-Apr-24-bank.pdf", "lookalike/Lease-Maple-Court.pdf", "lookalike/Lakeview-Camp-Brochure.pdf", "scanned/Scanned-Receipt-Photo.pdf")) {
            val bytes = assets.open(file).use { it.readBytes() }
            val id = "viewer-" + file.substringAfterLast('/').substringBefore('.')
            originals.save(id, bytes)
            val memBefore = used()
            val t0 = System.nanoTime()
            val copy = originals.viewCopy(id, file.substringAfterLast('/'))
            assertNotNull(copy)
            val pages = PdfPages(copy!!)
            val tOpen = ms(t0)
            val t1 = System.nanoTime(); val first = pages.render(0, 1080); val tFirst = ms(t1)
            val t2 = System.nanoTime(); pages.render(0, 2160); val tSharp = ms(t2)
            val t3 = System.nanoTime(); for (i in 0 until pages.count) pages.render(i, 1080); val tAll = ms(t3)
            val mem = (used() - memBefore) / 1_048_576.0
            assertNotNull(first)
            assertTrue("page drawn blank", first!!.width == 1080 && first.height > 100)
            pages.close()
            originals.clearViewCopies()
            originals.delete(id)
            table.append("VIEW TABLE | ${file.substringAfterLast('/')} | ${bytes.size / 1024} | ${pages.count} | $tOpen | $tFirst | $tSharp | $tAll | ${"%.1f".format(mem)}\n")
            assertTrue("first page too slow: $tFirst ms", tFirst < 3000)
        }
        table.lines().forEach { if (it.isNotBlank()) Log.i(TAG, it) }
        assertFalse("view copies must be cleared", File(ctx.cacheDir, Originals.VIEW_DIR).listFiles()?.isNotEmpty() == true)
    }

    @Test fun officeFilesGetReadOnlyLink() {
        originals.save("viewer-docx", "PK fake docx".toByteArray())
        val copy = originals.viewCopy("viewer-docx", "Notes.docx")!!
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".view", copy)
        assertEquals("content", uri.scheme)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
        val apps = ctx.packageManager.queryIntentActivities(intent, 0).size
        Log.i(TAG, "VIEW OFFICE | content link ok | viewer apps on this phone: $apps")
        originals.clearViewCopies(); originals.delete("viewer-docx")
    }

    @Test fun csvSplitsQuotedCells() {
        val rows = csvRows("Item,Note,Amount\n\"Drill, cordless\",\"said \"\"new\"\"\",4250\r\nBits,,980\n", ',')
        assertEquals(listOf(listOf("Item", "Note", "Amount"), listOf("Drill, cordless", "said \"new\"", "4250"), listOf("Bits", "", "980")), rows)
    }

    private fun used(): Long { System.gc(); return Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() } + Debug.getNativeHeapAllocatedSize() }
    private fun ms(t: Long) = (System.nanoTime() - t) / 1_000_000

    private companion object { const val TAG = "ViewerDeviceTest" }
}
