package app.smartconvo.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import app.smartconvo.engine.DocFormat
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.security.Originals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * View shows the document as it was imported, read-only: PDF pages drawn on the phone, text and CSV
 * natively, and Office/EPUB files handed to an installed viewer app with a temporary read-only grant.
 * Nothing is edited, run or sent anywhere. [onTextView] switches to our extracted reading view.
 *
 * Spotlight: opened from an answer, a PDF starts on the cited [page] and each cited block in [marks] is drawn
 * over its page in gold, or as an amber outline when dore was [unsure]. The box is the whole passage, as the
 * layout reader measured it; the exact quoted words are in the chat and the text view.
 */
@Composable
fun OriginalViewer(
    originals: Originals, doc: DocumentRevision, onTextView: () -> Unit,
    page: Int? = null, marks: List<app.smartconvo.engine.Block> = emptyList(), unsure: Boolean = false,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    FullScreen {
        var noApp by remember { mutableStateOf(false) }
        val opened by produceState<Loaded>(Loaded.Loading, doc.docId, doc.revision) {
            value = withContext(Dispatchers.IO) { runCatching { load(originals, doc) }.getOrElse { Loaded.Failed } }
        }
        val loaded = if (noApp) Loaded.NoApp else opened
        // Close the page reader this effect was started with. Reading `opened` inside onDispose closed the NEW reader:
        // when the PDF arrives the key changes from Loading, the Loading effect is disposed, and `opened` already holds
        // the PDF, so every page then drew as a blank white box (the page count still showed). Same fix as SpotlightBackdrop.
        DisposableEffect(opened) {
            val held = opened as? Loaded.Pdf
            onDispose { held?.let { it.pages.close(); originals.clearViewCopies() } }
        }
        LaunchedEffect(opened) {
            val ext = opened as? Loaded.External ?: return@LaunchedEffect
            // The other app reads the copy after we close, so the copy stays until the next View or app start.
            if (openElsewhere(context, ext.file, ext.mime)) onClose() else noApp = true
        }
        var jump by remember { mutableStateOf(false) }
        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val shownPage by remember { derivedStateOf { listState.firstVisibleItemIndex + 1 } }
        // Open on the cited page once the pages are known.
        LaunchedEffect(opened) {
            val pdf = opened as? Loaded.Pdf ?: return@LaunchedEffect
            val p = page ?: return@LaunchedEffect
            if (p in 1..pdf.pages.count) listState.scrollToItem(p - 1)
        }
        Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = BAR_INSET, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                BackButton(onClose)
                Column(Modifier.weight(1f)) {
                    Text(displayTitle(doc.name), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val pdf = loaded as? Loaded.Pdf
                    val scanned = marks.any { it.origin != app.smartconvo.engine.Origin.TYPED }
                    val sub = if (pdf != null) "Page $shownPage of ${pdf.pages.count}" + (if (scanned) " · read from a scan" else if (marks.isNotEmpty()) " · source marked" else " · pinch to zoom") else formatTag(doc.format)
                    Text(sub, fontSize = 12.sp, color = Muted, modifier = if (pdf != null && pdf.pages.count > 1) Modifier.clickable { jump = true } else Modifier)
                }
                IconButton(onClick = onTextView) { Icon(kit(app.smartconvo.R.drawable.nk_file), "Text view", tint = TextHi) }
            }
            when (val l = loaded) {
                // Never a blank page: say what is happening while a large file is unlocked and its pages are measured.
                Loaded.Loading -> Opening("Opening the file…")
                is Loaded.External -> Opening("Opening in another app…")
                is Loaded.Pdf -> PdfPages(l.pages, listState, marks.filter { it.box != null && it.locator.page != null }, unsure)
                is Loaded.Plain -> PlainText(l.paragraphs)
                is Loaded.Grid -> CsvGrid(l.rows)
                Loaded.NoApp -> Note("No app on this phone opens this kind of file. The text view shows what DoRe read from it.", onTextView)
                Loaded.Failed -> Note("The original file could not be opened. The text view shows what DoRe read from it.", onTextView)
            }
        }
        val pdf = loaded as? Loaded.Pdf
        if (jump && pdf != null) PageJump(pdf.pages.count, onDismiss = { jump = false }) { n -> jump = false; scope.launch { listState.scrollToItem(n - 1) } }
    }
}

private sealed interface Loaded {
    data object Loading : Loaded
    data object Failed : Loaded
    data object NoApp : Loaded
    class Pdf(val pages: PdfPages) : Loaded
    class Plain(val paragraphs: List<String>) : Loaded
    class Grid(val rows: List<List<String>>) : Loaded
    class External(val file: File, val mime: String) : Loaded
}

private fun load(originals: Originals, doc: DocumentRevision): Loaded {
    val started = SystemClock.elapsedRealtime()
    val name = doc.name
    val result = when (doc.format) {
        DocFormat.PDF -> originals.viewCopy(doc.docId, name)?.let { Loaded.Pdf(PdfPages(it)) }
        DocFormat.TXT -> originals.read(doc.docId)?.let { bytes ->
            val text = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
            val sep = when { name.endsWith(".csv", true) -> ','; name.endsWith(".tsv", true) -> '\t'; else -> null }
            if (sep != null) Loaded.Grid(csvRows(text, sep)) else Loaded.Plain(paragraphs(text))
        }
        else -> originals.viewCopy(doc.docId, name)?.let { Loaded.External(it, mimeOf(doc.format)) }
    } ?: Loaded.Failed
    Log.i(TAG, "open ${doc.format} in ${SystemClock.elapsedRealtime() - started} ms")
    return result
}

private fun openElsewhere(context: Context, file: File, mime: String): Boolean {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".view", file)
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return try { context.startActivity(intent); true } catch (e: ActivityNotFoundException) { false } catch (e: SecurityException) { false }
}

private fun mimeOf(f: DocFormat) = when (f) {
    DocFormat.DOCX -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    DocFormat.XLSX -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    DocFormat.PPTX -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    DocFormat.ODT -> "application/vnd.oasis.opendocument.text"
    DocFormat.ODS -> "application/vnd.oasis.opendocument.spreadsheet"
    DocFormat.ODP -> "application/vnd.oasis.opendocument.presentation"
    DocFormat.EPUB -> "application/epub+zip"
    DocFormat.PDF -> "application/pdf"
    DocFormat.TXT -> "text/plain"
    DocFormat.RTF -> "application/rtf"
    DocFormat.DOC -> "application/msword"
    DocFormat.XLS -> "application/vnd.ms-excel"
    DocFormat.PPT -> "application/vnd.ms-powerpoint"
}

/**
 * The PDF's pages, drawn on demand by the phone's own PdfRenderer (one page at a time, it is not
 * thread-safe) and kept in a small memory-bounded cache so scrolling back is instant.
 */
class PdfPages(file: File) {
    private val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = PdfRenderer(fd)
    private val lock = Mutex()
    val count = renderer.pageCount
    /** Width / height of each page, read once up front so the list can lay out before drawing. */
    /** Each page's size in points, as drawn (crop box, rotation applied), read once up front so the list can lay out before drawing. */
    val widths: List<Float>
    val heights: List<Float>
    init {
        val sizes = List(count) { i -> renderer.openPage(i).use { p -> p.width.toFloat().coerceAtLeast(1f) to p.height.toFloat().coerceAtLeast(1f) } }
        widths = sizes.map { it.first }; heights = sizes.map { it.second }
    }
    val ratios: List<Float> = List(count) { i -> widths[i] / heights[i] }
    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }
    @Volatile private var closed = false

    suspend fun render(index: Int, widthPx: Int): Bitmap? = lock.withLock {
        if (closed) return@withLock null
        val w = widthPx.coerceIn(200, MAX_WIDTH)
        val key = "$index@$w"
        cache.get(key)?.let { return@withLock it }
        val bmp = renderer.openPage(index).use { p ->
            val h = (w.toFloat() * p.height / p.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                it.eraseColor(AColor.WHITE)
                p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }
        cache.put(key, bmp)
        bmp
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { renderer.close() }; runCatching { fd.close() }
        cache.evictAll()
    }

    companion object {
        private const val CACHE_BYTES = 40 * 1024 * 1024
        private const val MAX_WIDTH = 2400
    }
}

/** Pages one under another; pinch (or double-tap) to zoom, then scroll both ways. Pages are re-drawn sharper when zoomed. */
@Composable
private fun PdfPages(pages: PdfPages, state: androidx.compose.foundation.lazy.LazyListState, marks: List<app.smartconvo.engine.Block> = emptyList(), unsure: Boolean = false) {
    var zoom by remember { mutableFloatStateOf(1f) }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Card2)
            .pointerInput(Unit) {
                // Two fingers zoom; one finger is left to the lists for scrolling.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } >= 2) {
                            val z = event.calculateZoom()
                            if (z != 1f) { zoom = (zoom * z).coerceIn(1f, MAX_ZOOM); event.changes.forEach { it.consume() } }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        val viewW = maxWidth
        val pageW = viewW * zoom
        val density = LocalDensity.current
        // Draw at the size shown, in steps, so a small pinch does not re-draw every page.
        val step = if (zoom < 1.5f) 1f else if (zoom < 2.5f) 2f else 3f
        val drawPx = with(density) { (viewW * step).roundToPx() }
        Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState(), enabled = zoom > 1f)) {
            LazyColumn(state = state, modifier = Modifier.width(pageW).fillMaxSize(), contentPadding = PaddingValues(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(pages.count, key = { it }) { i ->
                    val bmp by produceState<Bitmap?>(null, i, drawPx) { value = withContext(Dispatchers.IO) { pages.render(i, drawPx) } }
                    Box(
                        Modifier.fillMaxWidth().padding(horizontal = if (zoom > 1f) 0.dp else 10.dp).aspectRatio(pages.ratios[i]).background(Color.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        bmp?.let { Image(it.asImageBitmap(), "Page ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
                        val here = marks.filter { it.locator.page == i + 1 }
                        if (here.isNotEmpty()) SourceMarks(here.mapNotNull { it.box }, pages.widths[i], pages.heights[i], unsure)
                    }
                }
            }
        }
    }
}

/**
 * The cited passages on one page: [boxes] are in page points, scaled to the page as drawn. A small margin
 * keeps the mark off the letters. Gold fill when dore is sure; an amber outline asks you to check.
 */
@Composable
private fun SourceMarks(boxes: List<app.smartconvo.engine.Box>, pageW: Float, pageH: Float, unsure: Boolean) {
    val fill = Gold
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize().semantics { contentDescription = if (unsure) "Source marked, check it" else "Source marked" }) {
        val pad = 3.dp.toPx()
        for (b in boxes) {
            val (l, t, r0, b0) = SourceJump.onPage(b, pageW, pageH, size.width, size.height).let { listOf(it[0], it[1], it[2], it[3]) }
            val tl = androidx.compose.ui.geometry.Offset(l - pad, t - pad)
            val sz = androidx.compose.ui.geometry.Size(r0 - l + 2 * pad, b0 - t + 2 * pad)
            val r = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
            if (unsure) drawRoundRect(fill, tl, sz, r, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx()))))
            else {
                drawRoundRect(fill.copy(alpha = 0.30f), tl, sz, r, blendMode = androidx.compose.ui.graphics.BlendMode.Multiply)
                drawRect(fill, tl.copy(x = tl.x - 4.dp.toPx()), androidx.compose.ui.geometry.Size(2.5.dp.toPx(), sz.height))
            }
        }
    }
}

@Composable
private fun PlainText(paragraphs: List<String>) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp)) {
        items(paragraphs.size) { i -> Text(paragraphs[i], fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(vertical = 5.dp)) }
    }
}

@Composable
private fun CsvGrid(rows: List<List<String>>) {
    val cols = rows.maxOfOrNull { it.size } ?: 0
    val widths = List(cols) { c -> (rows.take(200).maxOfOrNull { it.getOrNull(c)?.length ?: 0 } ?: 0).coerceIn(4, 28) * 8 + 20 }
    Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
        LazyColumn(Modifier.width(widths.sum().dp + 32.dp), contentPadding = PaddingValues(16.dp)) {
            items(rows.size) { r ->
                Row(Modifier.background(if (r == 0) Card2 else if (r % 2 == 0) Card else Bg)) {
                    for (c in 0 until cols) Text(
                        rows[r].getOrNull(c).orEmpty(), Modifier.width(widths[c].dp).padding(horizontal = 8.dp, vertical = 6.dp),
                        fontSize = 13.sp, fontWeight = if (r == 0) FontWeight.SemiBold else FontWeight.Normal, fontFamily = FontFamily.Default,
                        maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun Note(text: String, onTextView: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, fontSize = 15.sp, color = Muted)
        Spacer(Modifier.height(14.dp))
        Text("Open text view", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Card2).clickable(onClick = onTextView).padding(horizontal = 18.dp, vertical = 10.dp))
    }
}

@Composable
private fun PageJump(count: Int, onDismiss: () -> Unit, onGo: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    val n = text.toIntOrNull()?.takeIf { it in 1..count }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Card, titleContentColor = TextHi, textContentColor = TextHi,
        title = { Text("Go to page") },
        text = { OutlinedTextField(text, { text = it.filter(Char::isDigit).take(5) }, singleLine = true, placeholder = { Text("1–$count") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
        confirmButton = { TextButton(onClick = { n?.let(onGo) }, enabled = n != null) { Text("Go") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Paragraphs split at blank lines, so a long text file scrolls lazily. */
internal fun paragraphs(text: String): List<String> =
    text.replace("\r\n", "\n").split(Regex("\n\\s*\n")).map { it.trimEnd() }.filter { it.isNotBlank() }

/** CSV/TSV rows, quote-aware ("a, b" stays one cell; "" is a quote). */
internal fun csvRows(text: String, sep: Char): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val cell = StringBuilder()
    var quoted = false
    var i = 0
    while (i < text.length) {
        val ch = text[i]
        when {
            quoted && ch == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
            ch == '"' && (quoted || cell.isEmpty()) -> quoted = !quoted
            !quoted && ch == sep -> { row += cell.toString().trim(); cell.clear() }
            !quoted && (ch == '\n' || ch == '\r') -> {
                if (ch == '\r' && text.getOrNull(i + 1) == '\n') i++
                row += cell.toString().trim(); cell.clear()
                if (row.any { it.isNotEmpty() }) rows += row
                row = mutableListOf()
            }
            else -> cell.append(ch)
        }
        i++
    }
    if (cell.isNotEmpty() || row.isNotEmpty()) { row += cell.toString().trim(); if (row.any { it.isNotEmpty() }) rows += row }
    return rows
}

private const val MAX_ZOOM = 4f
private const val TAG = "OriginalViewer"

/** A calm placeholder while the original is prepared, so the page is never blank. */
@Composable
private fun Opening(text: String) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.material3.CircularProgressIndicator(Modifier.size(28.dp), color = Pill, strokeWidth = 2.5.dp)
        Text(text, fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 14.dp))
    }
}
