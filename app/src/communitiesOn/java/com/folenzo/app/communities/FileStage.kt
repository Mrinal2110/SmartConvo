package com.folenzo.app.communities

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.folenzo.app.ui.ds
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.folenzo.app.engine.extract.Importer
import com.folenzo.app.ui.Line
import com.folenzo.app.ui.Muted
import java.nio.ByteBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** What a file is once it is open. Its code is never shown, only what it makes. */
internal sealed interface Shown {
    /** A web page, or Python and JavaScript wrapped in one. It runs in the sealed box. */
    class Live(val page: ByteArray, val supplies: Supplies, val memory: AppMemory? = null) : Shown
    class Pictures(val pages: PagePictures) : Shown
    class Picture(val image: Drawable) : Shown
    class Written(val pages: List<WrittenPage>) : Shown
}

/** The kinds that run code, and what the line under their name says. */
internal fun runsCode(ending: String) = ending in setOf("html", "htm", "js", "py")
internal fun isPicture(ending: String) = ending in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic")

/** One open file. It keeps what was read, and its page, while it moves between small and full screen. */
internal class OpenedFile(
    val key: String, private val ending: String,
    /** The name its saved data is kept under ([AppData]), or null for a preview, which saves nothing. */
    private val memory: String? = null,
    private val onAttempt: (kind: String) -> Unit = {},
) {
    var shown by mutableStateOf<Shown?>(null)
        private set
    /** The phone's density its pages were laid out for. */
    var madeAt = 1f
        private set
    var problem by mutableStateOf<String?>(null)
    /** Every page is laid out, so their number is known. */
    var done by mutableStateOf(false)
        private set
    /** Told the first error in the code, for the preview of something just pasted. */
    var onCodeError: ((String) -> Unit)? = null
    /** Told an outside address the page asked for and didn't get, for the preview. */
    var onRefused: ((String) -> Unit)? = null
    /** What a tap on a page does while it is small. */
    var onTap by mutableStateOf<(() -> Unit)?>(null)
    val pager = PagerState { pageCount }
    val pageCount get() = when (val s = shown) { is Shown.Pictures -> s.pages.count; is Shown.Written -> s.pages.size; null -> 0; else -> 1 }
    val live get() = runsCode(ending)

    suspend fun open(context: Context, measurer: TextMeasurer, density: Density, supplies: suspend (page: ByteArray) -> Supplies = { Supplies.NONE }, bytes: suspend () -> ByteArray) {
        if (shown != null) return
        problem = null
        madeAt = density.density
        try {
            if (live && !SealedWeb.canRunCode(context)) { problem = SealedWeb.TOO_OLD; return }
            val data = bytes()
            when {
                live -> {
                    val page = withContext(Dispatchers.Default) { livePage(context, ending, data) }
                    run(page, if (ending == "py") Supplies.NONE else supplies(page))
                }
                ending == "pdf" -> { val pdf = SealedPdf.open(context, data); shown = Shown.Pictures(pdf) }
                isPicture(ending) -> shown = Shown.Picture(withContext(Dispatchers.Default) { pictureOf(context, data) })
                else -> {
                    val slides = withContext(Dispatchers.Default) { SlidePages.of(ending, data) }
                    if (slides != null) { shown = Shown.Pictures(slides); done = true; return }
                    val pages = mutableStateListOf<WrittenPage>()
                    withContext(Dispatchers.Default) {
                        val name = "file." + if (ending in PLAIN) "txt" else ending
                        val blocks = Importer.extract(name, data, null).blocks
                        PageMaker(measurer, Density(density.density, 1f)) { page ->
                            kotlinx.coroutines.runBlocking(Dispatchers.Main.immediate) { pages += page; if (shown == null) shown = Shown.Written(pages) }
                        }.make(blocks)
                    }
                    if (shown == null) problem = "There is nothing to read in this file."
                }
            }
            done = problem == null
        } catch (e: CancellationException) { throw e
        } catch (e: ApiError) { problem = if (e.code == 404) "This file isn't there any more." else e.message
        } catch (e: java.io.IOException) { problem = "Can't reach ${com.folenzo.app.ui.Brand.name} right now. Check your connection."
        } catch (e: com.folenzo.app.engine.extract.ImportException) { problem = e.message ?: CANT
        } catch (_: OutOfMemoryError) { problem = "This file is too big for this phone."
        } catch (_: Exception) { problem = CANT }
    }

    /** Starts the page with what it saved before. When the same file was used somewhere else since, it starts once more, with that. */
    private suspend fun run(page: ByteArray, supplies: Supplies) {
        val m = memory?.let { AppData.open(it) }
        val live = Shown.Live(page, supplies, m)
        m?.onOutdated = { again.launch { if (shown === live) run(page, supplies) } }
        shown = live
    }

    fun stopped(why: String, attempt: String?) {
        shown = null
        problem = why
        attempt?.let(onAttempt)
    }

    fun close() { (shown as? Shown.Pictures)?.pages?.close(); shown = null }

    companion object {
        private val again = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        const val CANT = "This file couldn't be opened."
        /** Plain writing, whatever its ending. */
        private val PLAIN = setOf("txt", "md", "css", "json")

        /** The page the sealed box shows for a web page, a script or Python. */
        fun livePage(context: Context, ending: String, data: ByteArray): ByteArray = when (ending) {
            "py" -> context.assets.open("python.html").use { it.readBytes() }.decodeToString()
                .replace("/*SRC*/\"\"", JSONObject.quote(data.decodeToString()).replace("<", "\\u003c")).toByteArray()
            "js" -> ("<!doctype html><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\"><body><script>" + data.decodeToString() + "</script>").toByteArray()
            else -> data
        }

        private const val MOST = 3000

        /** A drawing, painting or photo, whole. Big ones are read smaller, so they can't fill the phone's memory. */
        private fun pictureOf(context: Context, data: ByteArray): Drawable {
            if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(data))) { d, info, _ ->
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > MOST) d.setTargetSampleSize((longest + MOST - 1) / MOST)
            }
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, size)
            val small = BitmapFactory.Options().apply { inSampleSize = 1; while (maxOf(size.outWidth, size.outHeight) / inSampleSize > MOST) inSampleSize *= 2 }
            return BitmapDrawable(context.resources, requireNotNull(BitmapFactory.decodeByteArray(data, 0, data.size, small)))
        }
    }
}

/** The small view shows pages at this part of their size, so a whole page fits without scrolling. */
internal const val SMALL = 0.62f
internal val SMALL_HIGH = 276.dp

/**
 * The file itself. [grown] runs from 0, the small view inside the sheet, to 1, the whole screen; the space it gets is
 * decided outside. The same view does both, so nothing starts again and the page stays where it was. [full] is the room
 * it has at 1.
 */
@Composable
internal fun FileStage(f: OpenedFile, grown: Float, fullWide: Dp, fullHigh: Dp, name: String, modifier: Modifier = Modifier) {
    Box(modifier.clipToBounds(), contentAlignment = Alignment.TopCenter) {
        when (val s = f.shown) {
            null -> f.problem.let { why ->
                Box(Modifier.fillMaxSize().padding(horizontal = 34.dp), contentAlignment = Alignment.Center) {
                    if (why == null) Spinner() else Text(why, fontSize = 14.ds, lineHeight = 20.ds, color = Muted, textAlign = TextAlign.Center)
                }
            }
            is Shown.Live -> key(s) { Live(f, s, grown, fullWide, fullHigh, name) }
            is Shown.Picture -> Zoomed(grown, onTap = f.onTap) { Page(grown, fullWide, fullHigh, Modifier.align(Alignment.Center)) { PictureView(s.image, name) } }
            is Shown.Pictures -> Pages(f, grown, fullWide, fullHigh, s.pages.count, Frame.of(s.pages, fullWide)) { i, wide -> DrawnPicture(s.pages, i, wide, name) }
            is Shown.Written -> Pages(f, grown, fullWide, fullHigh, s.pages.size) { i, wide -> s.pages.getOrNull(i)?.let { WrittenView(it, wide) } }
        }
    }
}

@Composable
private fun Live(f: OpenedFile, s: Shown.Live, grown: Float, fullWide: Dp, fullHigh: Dp, name: String) {
    var web by remember(s) { mutableStateOf<SealedWeb?>(null) }
    val owner = LocalLifecycleOwner.current
    // A page nobody can see is paused.
    DisposableEffect(owner, web) {
        val look = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) web?.sleep(true) else if (e == Lifecycle.Event.ON_START) web?.sleep(false) }
        owner.lifecycle.addObserver(look)
        onDispose { owner.lifecycle.removeObserver(look) }
    }
    // It takes its big size at once and is uncovered by the movement: a page that changes size on every frame would stutter.
    val big = grown > 0f
    val from = web?.smallScale ?: 1f
    AndroidView(
        factory = { c -> SealedWeb(c, s.page, s.supplies, s.memory, opened = {}, stopped = f::stopped).also { web = it; it.onError = f.onCodeError; it.onRefused = f.onRefused } },
        update = { it.big = big },
        onRelease = { it.close() },
        modifier = (if (big) Modifier.requiredSizeFromTop(fullWide, fullHigh) else Modifier.fillMaxSize())
            .graphicsLayer { val k = if (big) lerp(from, 1f, grown) else 1f; scaleX = k; scaleY = k; transformOrigin = TransformOrigin(0.5f, 0f) }
            .semantics { contentDescription = "$name, running" },
    )
}

/** Laid out at a size of its own from the top middle, however much room there is. */
private fun Modifier.requiredSizeFromTop(w: Dp, h: Dp): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w.roundToPx(), h.roundToPx()))
    layout(constraints.maxWidth, constraints.maxHeight) { p.place((constraints.maxWidth - p.width) / 2, 0) }
}

/** A page's size: a sheet of paper at [SMALL] of its size, or a slide as wide as the sheet allows, with the next one showing. */
private class Frame(val high: Float, private val small: Float) {
    /** How big it is drawn: small in the sheet, and as big as fits on the whole screen. */
    fun scale(grown: Float, fullWide: Dp, fullHigh: Dp) = lerp(small, minOf(fullWide.value / PAGE_W, fullHigh.value / high), grown)
    val smallWide get() = (PAGE_W * small).dp

    companion object {
        val PAPER = Frame(PAGE_H, SMALL)
        fun of(pages: PagePictures, fullWide: Dp): Frame {
            val shape = pages.high ?: return PAPER
            val wide = minOf(fullWide.value - if (pages.count > 1) 54 else 36, (SMALL_HIGH.value - 16) / shape)
            return Frame(PAGE_W * shape, wide / PAGE_W)
        }
    }
}

@Composable
private fun Page(grown: Float, fullWide: Dp, fullHigh: Dp, modifier: Modifier = Modifier, frame: Frame = Frame.PAPER, content: @Composable () -> Unit) {
    val z = frame.scale(grown, fullWide, fullHigh)
    val shape = RoundedCornerShape((7 * SMALL * (1 - grown)).dp)
    Box(modifier.size((PAGE_W * z).dp, (frame.high * z).dp).clip(shape).background(Color.White).then(if (grown < 1f) Modifier.border(1.dp, Line, shape) else Modifier)) { content() }
}

@Composable
private fun Pages(f: OpenedFile, grown: Float, fullWide: Dp, fullHigh: Dp, count: Int, frame: Frame = Frame.PAPER, page: @Composable (Int, Dp) -> Unit) {
    val z = frame.scale(grown, fullWide, fullHigh)
    val small = frame.smallWide
    // One page sits in the middle; several start at the left, with the next one showing at the edge.
    val side = if (count == 1) (fullWide - (PAGE_W * z).dp).coerceAtLeast(0.dp) / 2 else lerp(18f, 0f, grown).dp
    Zoomed(grown, f.pager.currentPage, f.onTap) { zoomed ->
        HorizontalPager(
            f.pager, Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = if (count == 1) 0.dp else side),
            pageSize = if (count == 1) PageSize.Fill else PageSize.Fixed(lerp(small.value, fullWide.value, grown).dp),
            pageSpacing = lerp(10f, 0f, grown).dp, beyondViewportPageCount = 1, userScrollEnabled = !zoomed, key = { it },
        ) { i ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Page(grown, fullWide, fullHigh, frame = frame) { page(i, (PAGE_W * z).dp) } }
        }
    }
}

/** Two fingers make a full-screen page bigger; then one finger moves it. A new page starts whole again. */
@Composable
private fun Zoomed(grown: Float, page: Int = 0, onTap: (() -> Unit)? = null, content: @Composable androidx.compose.foundation.layout.BoxScope.(zoomed: Boolean) -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var at by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(grown == 1f, page) { zoom = 1f; at = Offset.Zero }
    Box(
        Modifier.fillMaxSize().then(if (onTap == null) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Full screen", onClick = onTap)).then(if (grown < 1f) Modifier else Modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                do {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val fingers = e.changes.count { it.pressed }
                    if (fingers >= 2 || zoom > 1f) {
                        val before = zoom
                        zoom = (zoom * e.calculateZoom()).coerceIn(1f, 5f)
                        val middle = e.calculateCentroid(useCurrent = false).takeIf { it != Offset.Unspecified } ?: Offset(size.width / 2f, size.height / 2f)
                        val c = middle - Offset(size.width / 2f, size.height / 2f)
                        val moved = (at - c) * (zoom / before) + c + e.calculatePan()
                        val mx = size.width * (zoom - 1) / 2; val my = size.height * (zoom - 1) / 2
                        at = Offset(moved.x.coerceIn(-mx, mx), moved.y.coerceIn(-my, my))
                        e.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (e.changes.any { it.pressed })
            }
        }).graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = at.x; translationY = at.y },
    ) { content(zoom > 1f) }
}

@Composable
private fun PictureView(image: Drawable, name: String) {
    DisposableEffect(image) {
        val moving = if (Build.VERSION.SDK_INT >= 28) image as? AnimatedImageDrawable else null
        if (Build.VERSION.SDK_INT >= 28) moving?.start()
        onDispose { if (Build.VERSION.SDK_INT >= 28) moving?.stop() }
    }
    val still = (image as? BitmapDrawable)?.bitmap
    if (still != null) Image(still.asImageBitmap(), name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    else AndroidView({ ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setImageDrawable(image) } }, Modifier.fillMaxSize().semantics { contentDescription = name })
}

/** A file's first page in a small frame of [wide], as it looks when it is opened. One that can't be shown says its [type]. */
@Composable
internal fun FileThumb(f: OpenedFile, wide: Dp, high: Dp, name: String, type: String) {
    Box(Modifier.size(wide, high).clipToBounds(), contentAlignment = Alignment.TopCenter) {
        when (val s = f.shown) {
            is Shown.Written -> Sheet(wide) { s.pages.firstOrNull()?.let { WrittenView(it, wide) } }
            is Shown.Pictures -> s.pages.high.let { shape ->
                if (shape == null) Sheet(wide) { DrawnPicture(s.pages, 0, wide, name) }
                else Box(Modifier.align(Alignment.Center).size(wide, wide * shape).background(Color.White)) { DrawnPicture(s.pages, 0, wide, name) }
            }
            is Shown.Picture -> Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) { PictureView(s.image, name) }
            is Shown.Live -> {
                val full = 330.dp
                val k = wide / full
                var web by remember(s) { mutableStateOf<SealedWeb?>(null) }
                DisposableEffect(s) { onDispose { web?.sleep(true) } }
                AndroidView(
                    factory = { c -> SealedWeb(c, s.page, s.supplies, opened = {}, stopped = f::stopped).also { web = it; it.big = true } }, onRelease = { it.close() },
                    modifier = Modifier.requiredSizeFromTop(full, high / k).graphicsLayer { scaleX = k; scaleY = k; transformOrigin = TransformOrigin(0.5f, 0f) }.semantics { contentDescription = "$name, running" },
                )
            }
            null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(type, fontSize = 22.ds, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = Muted, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Sheet(wide: Dp, content: @Composable () -> Unit) = Box(Modifier.size(wide, wide * (PAGE_H.toFloat() / PAGE_W)).background(Color.White)) { content() }

@Composable
private fun DrawnPicture(pages: PagePictures, index: Int, wide: Dp, name: String) {
    val full = LocalContext.current.resources.displayMetrics.widthPixels
    val shownPx = with(LocalDensity.current) { wide.toPx() }
    // Drawn once for the small view and once, sharper than the screen, for the big one.
    val px = if (shownPx > full * 0.7f) (full * 3 / 2).coerceAtMost(2400) else (full * 0.7f).toInt()
    var picture by remember(pages, index) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(pages, index) { mutableStateOf(false) }
    LaunchedEffect(pages, index, px) { pages.page(index, px).let { if (it != null) picture = it else if (picture == null) failed = true } }
    val p = picture
    if (p != null) Image(p.asImageBitmap(), if (pages.high == null) "$name, page ${index + 1}" else listOfNotNull("$name, slide ${index + 1}", pages.words(index)?.ifBlank { null }).joinToString(". "), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    else if (failed) Box(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) { Text("This ${if (pages.high == null) "page" else "slide"} couldn't be drawn.", fontSize = 13.ds, color = Color(0xFF5B6169), textAlign = TextAlign.Center) }
}

@Composable
private fun WrittenView(page: WrittenPage, wide: Dp) {
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = page.words }) {
        val k = size.width / (PAGE_W * density)
        scale(k, k, Offset.Zero) { page.drawOn(this) }
    }
}
