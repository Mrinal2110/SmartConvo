package app.dory.phonetest

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.smartconvo.engine.Block
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.extract.Importer
import java.io.File

/** Every page of a PDF, drawn by the phone itself, one under the other. */
class PdfPages(context: Context, file: File) : RecyclerView(context) {
    private val pdf = PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
    val count = pdf.pageCount
    val pageOnTop get() = (layoutManager as LinearLayoutManager).findFirstVisibleItemPosition() + 1

    init {
        layoutManager = LinearLayoutManager(context)
        setBackgroundColor(0xFFE4E7EA.toInt())
        adapter = object : Adapter<Page>() {
            override fun getItemCount() = count
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Page(ImageView(context).apply {
                adjustViewBounds = true
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
            })

            override fun onBindViewHolder(holder: Page, position: Int) = pdf.openPage(position).use { page ->
                val wide = resources.displayMetrics.widthPixels
                val picture = Bitmap.createBitmap(wide, wide * page.height / page.width, Bitmap.Config.ARGB_8888)
                picture.eraseColor(Color.WHITE)
                page.render(picture, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                holder.image.setImageBitmap(picture)
            }
        }
    }

    fun close() = pdf.close()

    class Page(val image: ImageView) : ViewHolder(image)
}

/** A drawing, painting or photo, whole and never stretched. Big ones are read smaller so they can't fill the phone's memory. */
class Picture(context: Context, bytes: ByteArray) : ImageView(context) {
    init {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        val small = BitmapFactory.Options().apply { inSampleSize = 1; while (maxOf(size.outWidth, size.outHeight) / inSampleSize > MOST) inSampleSize *= 2 }
        setImageBitmap(requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, small)) { "It isn't a picture this phone can read." })
        scaleType = ScaleType.FIT_CENTER
        setBackgroundColor(Color.WHITE)
    }

    companion object {
        const val MOST = 3000
        val ENDINGS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic")
    }
}

/** A Word, Excel, text or similar file as a page to read, made from what Dory's own reader finds in it. */
object ReadingPage {
    fun of(name: String, bytes: ByteArray): String = page(Importer.extract(name, bytes, pdf = null).blocks)

    fun page(blocks: List<Block>): String = buildString {
        append("<!doctype html><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\"><title>Document</title>")
        append("<style>body{margin:0;padding:22px;font:18px/1.65 serif;color:#16181b;background:#fff;overflow-wrap:anywhere}h1,h2,h3{line-height:1.25;margin:22px 0 8px}")
        append("p{margin:0 0 12px}.t{overflow-x:auto;margin:0 0 16px}table{border-collapse:collapse;font:15px/1.4 sans-serif}td{border:1px solid #cfd4d9;padding:7px 9px;vertical-align:top}</style>")
        var i = 0
        while (i < blocks.size) {
            val b = blocks[i]
            val table = b.locator.table
            if (b.kind == BlockKind.CELL && table != null) {
                val cells = blocks.drop(i).takeWhile { it.kind == BlockKind.CELL && it.locator.table == table }
                append("<div class=\"t\"><table>")
                cells.groupBy { it.locator.row }.values.forEach { row ->
                    append("<tr>")
                    row.forEach { append("<td>").append(safe(it.text)).append("</td>") }
                    append("</tr>")
                }
                append("</table></div>")
                i += cells.size
                continue
            }
            if (b.kind == BlockKind.HEADING) {
                val n = (b.level ?: 2).coerceIn(1, 3)
                append("<h$n>").append(safe(b.text)).append("</h$n>")
            } else append("<p>").append(safe(b.text)).append("</p>")
            i++
        }
    }

    private fun safe(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>")
}
