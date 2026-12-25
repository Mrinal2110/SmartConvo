package com.folenzo.app.communities

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Canvas as DrawingCanvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/*
 * The still picture of a post's main file, for Home and for the page a shared link opens. The poster's own phone makes it
 * while the post goes up, so nobody's code ever has to run on folenzo's server.
 */

/** The picture's size. The shared page shows it at 240 by 320. */
private const val STILL_W = 480
private const val STILL_H = 640
/** A post isn't held up longer than this for its picture. */
internal const val STILL_WAIT = 8_000L
/** What a page gets to draw itself before its picture is taken, and how often it is tried. */
private const val SETTLE_MS = 1_000L
private const val LOOKS = 6

private fun blank() = Bitmap.createBitmap(STILL_W, STILL_H, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }

private suspend fun packed(b: Bitmap): ByteArray = withContext(Dispatchers.Default) {
    @Suppress("DEPRECATION") // the newer names need Android 11
    ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.WEBP, 80, it) }.toByteArray()
}

/** The first page of a document, or the picture itself, from a file that is already open. Null when there is nothing to show. */
internal suspend fun stillOf(f: OpenedFile): ByteArray? = when (val s = f.shown) {
    is Shown.Written -> s.pages.firstOrNull()?.let { page ->
        val b = blank()
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, DrawingCanvas(b.asImageBitmap()), Size(STILL_W.toFloat(), STILL_H.toFloat())) {
            // The page was laid out in the phone's own pixels.
            val k = STILL_W / (PAGE_W * f.madeAt)
            scale(k, k, Offset.Zero) { page.drawOn(this) }
        }
        packed(b)
    }
    is Shown.Pictures -> if (s.pages.high != null) slides(s.pages) else s.pages.page(0, STILL_W)?.let { p -> packed(fitted(p.width, p.height) { c, w, h -> c.drawBitmap(p, null, android.graphics.Rect(0, 0, w, h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }) }
    is Shown.Picture -> packed(drawn(s.image))
    else -> null
}

/** Slides are wide and the frame is tall, so the first ones stand under each other, whole. */
private suspend fun slides(pages: PagePictures): ByteArray? {
    val gap = 12
    val high = (STILL_W * (pages.high ?: return null)).toInt().coerceAtLeast(1)
    val fit = ((STILL_H + gap) / (high + gap)).coerceIn(1, pages.count)
    val drawn = (0 until fit).map { pages.page(it, STILL_W) ?: return null }
    val b = blank().apply { eraseColor(0xFFE9EBEE.toInt()) }
    var y = ((STILL_H - fit * high - (fit - 1) * gap) / 2f).coerceAtLeast(0f)
    for (p in drawn) { Canvas(b).drawBitmap(p, 0f, y, null); y += high + gap }
    return packed(b)
}

/** A small copy of a picture, filled to the frame from its middle. */
private fun drawn(d: Drawable): Bitmap {
    val copy = d.constantState?.newDrawable() ?: d // the one on screen keeps its own size
    return fitted(d.intrinsicWidth, d.intrinsicHeight) { c, w, h -> copy.setBounds(0, 0, w, h); copy.draw(c) }
}

private fun fitted(wide: Int, high: Int, draw: (Canvas, Int, Int) -> Unit): Bitmap {
    val b = blank()
    val k = maxOf(STILL_W.toFloat() / wide.coerceAtLeast(1), STILL_H.toFloat() / high.coerceAtLeast(1))
    val w = (wide * k).toInt(); val h = (high * k).toInt()
    // A tall page shows its top; a wide one its middle.
    draw(Canvas(b).apply { translate((STILL_W - w) / 2f, 0f) }, w, h)
    return b
}

/** Draws a web page, or code wrapped in one, in the sealed box and takes its picture. */
internal object StillMaker {
    internal class Ask(val file: Picked, val supplies: Supplies, val answer: CompletableDeferred<ByteArray?> = CompletableDeferred())
    var now by mutableStateOf<Ask?>(null)
        private set

    suspend fun make(file: Picked, supplies: Supplies = Supplies.NONE): ByteArray? = Ask(file, supplies).also { now = it }.answer.await()
    fun done() { now?.answer?.complete(null); now = null }
}

/** Where [StillMaker]'s page stands while its picture is taken: behind the page that asked, so it is never seen. */
@Composable
internal fun StillPage() {
    // Each file gets a box of its own: a second one asked for at once would otherwise find the first one's page.
    StillMaker.now?.let { ask -> androidx.compose.runtime.key(ask) { StillPage(ask) } }
}

@Composable
private fun StillPage(ask: StillMaker.Ask) {
    val context = LocalContext.current
    if (!SealedWeb.canRunCode(context)) { LaunchedEffect(ask) { ask.answer.complete(null) }; return }
    val page = remember(ask) { OpenedFile.livePage(context, ask.file.ending, ask.file.bytes) }
    var web by remember(ask) { mutableStateOf<SealedWeb?>(null) }
    var there by remember(ask) { mutableStateOf(false) }
    LaunchedEffect(ask, web, there) {
        val w = web?.takeIf { there } ?: return@LaunchedEffect
        // A page draws itself in steps, and Python has to start first; a slow phone gets a few more looks.
        repeat(LOOKS) {
            delay(SETTLE_MS)
            if (ask.file.ending == "py" && !w.finished) return@repeat
            val b = blank()
            val ok = runCatching { w.draw(Canvas(b).apply { val k = STILL_W / w.width.coerceAtLeast(1).toFloat(); scale(k, k) }) }.isSuccess
            if (ok && !oneColour(b)) { ask.answer.complete(packed(b)); return@LaunchedEffect }
        }
        // A page drawn only by the graphics chip comes out empty: then the file's type stands in its place.
        ask.answer.complete(null)
    }
    Box(Modifier.fillMaxSize().clipToBounds().clearAndSetSemantics {}, contentAlignment = Alignment.TopCenter) {
        AndroidView(
            factory = { c -> SealedWeb(c, page, ask.supplies, opened = { there = true }, stopped = { _, _ -> ask.answer.complete(null) }).also { it.big = true; web = it } },
            onRelease = { it.close() }, modifier = Modifier.requiredSize(330.dp, 440.dp).background(androidx.compose.ui.graphics.Color.White),
        )
    }
}

/** True when nothing is drawn. Every point counts: one short line of code leaves only a few. */
internal fun oneColour(b: Bitmap): Boolean {
    val points = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    return points.all { it == points[0] }
}
