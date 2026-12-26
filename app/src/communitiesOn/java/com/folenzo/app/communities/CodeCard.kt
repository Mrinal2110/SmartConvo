package com.folenzo.app.communities

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.folenzo.app.R
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.Card
import com.folenzo.app.ui.Card2
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.Line
import com.folenzo.app.ui.LocalReduceMotion
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.OnPill
import com.folenzo.app.ui.Pill
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.faced
import com.folenzo.app.ui.pressable
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/*
 * A code pin on Home (Mrinal, 23 Dec). In the feed it is a file's row that wears the top of its own page. A tap opens it like a theatre curtain: the
 * code already stands behind it at its full-screen size, and only the opening gets bigger or smaller. The code never changes
 * size, moves inside or fades, so it never starts again. The arrows open the curtain all the way, the cross closes it, the third button shows the code itself,
 * and the last one waits as it was left. Code that uses swipes opens on the full screen at once, so on Home a swipe always moves the feed.
 */

/** The row, how far the curtain opens on Home, and the strip under the code on the full screen. */
private val ROW = 66.dp
private val SHOW = 360.dp
private val FOOT = 96.dp
private const val CORNER = 14f
/** How long after it opened a page may still go to the full screen by itself. */
private const val SETTLED = 3_000L

/** Soft, without a bounce, about half a second. A new target bends the movement and never restarts it. */
private fun <T> curtain(near: T, still: Boolean): AnimationSpec<T> = if (still) snap() else spring(1f, 225f, near)

/** One code pin that runs, or waits behind its closed curtain. */
internal class CodeRun(val p: Publication, start: PostFile, rowPx: Float) {
    var f by mutableStateOf(start); private set
    var file by mutableStateOf(opened(start)); private set
    /** The curtain is open, or on its way. */
    var on by mutableStateOf(false)
    var full by mutableStateOf(false)
    /** Tapped, and the code isn't there yet. */
    var waiting by mutableStateOf(true)
    /** The page has drawn itself. */
    var there by mutableStateOf(false)
    /** The page uses swipes, like a game or a long list, so it opens on the full screen. */
    var swipes = false
    var raised = 0L
    /** Its code shows in the place where it runs. The page waits behind it as it was left. */
    var code by mutableStateOf(false)
    var text by mutableStateOf<String?>(null); private set
    var unread by mutableStateOf<String?>(null); private set
    private var bytes: (suspend () -> ByteArray)? = null
    /** The row and what is open under it, in pixels; and how far it is on its way to the full screen. */
    val high = Animatable(rowPx)
    val grown = Animatable(0f)
    /** Where its row stands on the screen. */
    var at: LayoutCoordinates? = null
    /** How far the row was from the top when it went to the full screen. */
    var lift by mutableStateOf(0f)
    /** How far the full screen is pushed up, so the keyboard doesn't cover what is being typed. */
    var pan by mutableStateOf(0f)
    var turn = 0
    var loading: Job? = null

    private fun opened(f: PostFile) = OpenedFile("${p.id}|${f.index}", endingOf(f.mime), "${p.id}|${f.index}") { kind -> Alarm.ring(p.id, f.index, kind) }
    fun change(to: PostFile) { file.close(); f = to; there = false; swipes = false; code = false; text = null; unread = null; bytes = null; file = opened(to) }
    fun rowY(): Float? = at?.takeIf { it.isAttached }?.positionInRoot()?.y
    fun close() { loading?.cancel(); file.close() }

    /** Reads the code and waits until it is drawn, so the curtain never opens on an empty stage. */
    suspend fun load(context: Context, measurer: TextMeasurer, density: Density, host: CommunitiesHost) {
        val now = file; val from = f
        bytes = { FileBytes.of(host, p, from) }
        now.open(context, measurer, density, { FileBytes.supplies(context, p.id, f.index, it) }) { FileBytes.of(host, p, f) }
        if (now.shown == null) return
        withTimeoutOrNull(DRAWN_BY) { snapshotFlow { there || now.problem != null }.first { it } }
    }
    /** The code itself. The page has asked for the same file already, so it is on this phone. */
    suspend fun read() {
        if (text != null) return
        unread = null
        try { bytes?.invoke()?.let { text = it.toString(Charsets.UTF_8).removePrefix("\uFEFF") } }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { unread = (e as? ApiError)?.message ?: "The code couldn't be read. Check your connection." }
    }
    private companion object { const val DRAWN_BY = 8_000L }
}

/** Home's one stage: the code pin that is open, or the last one, and the one closing behind it. */
internal class CodeStage(private val scope: CoroutineScope, private val list: LazyListState) {
    var now by mutableStateOf<CodeRun?>(null); private set
    private var leaving by mutableStateOf<CodeRun?>(null)
    private var keeper: Job? = null

    // Home's measures, in pixels. A code pin keeps the ones it opened with.
    var wide by mutableStateOf(0)
    var tall by mutableStateOf(0)
    var top by mutableStateOf(0)
    var foot by mutableStateOf(0)
    var headLow = 0f
    var still = false
    lateinit var density: Density
    lateinit var load: suspend (CodeRun) -> Unit

    val rowPx get() = with(density) { ROW.toPx() }
    /** The code's one size, for as long as it runs. */
    val codeHigh get() = (tall - top - foot - with(density) { (ROW + FOOT).toPx() }).roundToInt().coerceAtLeast(1)

    /** The phone was turned: only then does an open code pin get a new size. */
    fun sized(w: Int, h: Int) {
        val turned = wide != 0 && w != wide
        wide = w; tall = h
        val r = now?.takeIf { it.on } ?: return
        if (turned) scope.launch {
            r.high.snapTo(rowPx + showPx(r)); r.grown.snapTo(if (r.full) 1f else 0f)
            repeat(3) { withFrameNanos {} }
            if (r.full) r.rowY()?.let { r.lift = it - top }
        }
    }

    /** Brings the field being typed in above the keyboard: Home scrolls a little, the full screen is pushed up. */
    suspend fun clearKeyboard(r: CodeRun, hidden: Float) {
        if (r.full) { r.pan += hidden; return }
        list.animateScrollBy(hidden, tween(180))
    }

    val full get() = now?.full == true
    /** A curtain is open or moving. The posts around it then go exactly with its edge, without a movement of their own. */
    val busy by derivedStateOf { now?.let { it.on || it.high.isRunning } == true || leaving != null }
    val grown get() = now?.grown?.value ?: 0f
    fun of(id: String): CodeRun? = now?.takeIf { it.p.id == id } ?: leaving?.takeIf { it.p.id == id }
    private fun showPx(r: CodeRun) = minOf(with(density) { (if (r.file.problem != null) 150.dp else SHOW).toPx() }, codeHigh.toFloat())
    /** How far the curtain is open on Home, 0 to 1. */
    fun open01(r: CodeRun) = ((r.high.value - rowPx) / showPx(r)).coerceIn(0f, 1f)

    /** The whole row was tapped: open it, or close it. */
    fun tap(p: Publication, f: PostFile) {
        val was = now
        if (was?.p?.id == p.id) {
            if (was.waiting) { was.close(); now = null } else if (was.on) { if (!was.full) shut() } else if (was.file.shown == null) { drop(was); begin(p, f) } else raise(was)
            return
        }
        if (was != null) {
            leaving?.close()
            leaving = was.takeIf { it.high.value > rowPx }
            if (leaving == null) was.close() else lower(was) { if (leaving === was) { leaving = null; was.close() } }
        }
        begin(p, f)
    }

    private fun begin(p: Publication, f: PostFile) {
        val r = CodeRun(p, f, rowPx); now = r
        r.loading = scope.launch { load(r); r.waiting = false; if (now === r) raise(r) }
    }

    /** Another code file of the same post, in the same place. */
    fun change(f: PostFile) {
        val r = now ?: return
        if (r.f.index == f.index) return
        r.loading?.cancel(); r.change(f)
        r.loading = scope.launch { load(r) }
    }

    private fun raise(r: CodeRun) {
        r.on = true
        r.raised = SystemClock.elapsedRealtime()
        val to = rowPx + showPx(r)
        // The row stays under the finger, and is lifted only when the open card and the buttons under it wouldn't fit above the bar.
        val y = r.rowY()
        if (r.swipes && y != null) { keeper?.cancel(); r.lift = y - top; r.full = true; move(r, to, 1f) {}; return }
        if (y != null) {
            val over = y + to - (tall - foot - with(density) { (52 + 76).dp.toPx() })
            keep(r, y, if (over > 0) maxOf(minOf(headLow + with(density) { 10.dp.toPx() }, y), y - over) else y)
        }
        move(r, to, 0f) {}
    }

    private fun lower(r: CodeRun, end: () -> Unit) { r.on = false; r.full = false; r.code = false; move(r, rowPx, 0f, end) }

    fun shut() {
        val r = now?.takeIf { it.on } ?: return
        if (!r.full && r.grown.value == 0f) r.rowY()?.let { keep(r, it, it) }
        lower(r) {}
    }

    fun fill() {
        val r = now?.takeIf { it.on && !it.full } ?: return
        keeper?.cancel()
        if (r.grown.value == 0f) r.lift = (r.rowY() ?: return) - top
        r.full = true
        move(r, r.high.targetValue, 1f) {}
    }

    /** The page turned out to use swipes. Some only show it a moment after they are open; later than that, nothing jumps under somebody's hands. */
    fun swipes(r: CodeRun) { r.swipes = true; if (now === r && SystemClock.elapsedRealtime() - r.raised < SETTLED) fill() }

    fun back() {
        val r = now?.takeIf { it.full } ?: return
        r.full = false
        move(r, r.high.targetValue, 0f) {}
    }

    private fun move(r: CodeRun, high: Float, grown: Float, end: () -> Unit) {
        val turn = ++r.turn
        scope.launch {
            coroutineScope {
                launch { r.high.animateTo(high, curtain(0.5f, still)) }
                launch { r.grown.animateTo(grown, curtain(0.001f, still)) }
            }
            if (turn == r.turn) end()
        }
    }

    /** Holds the row where it is, or brings it to [to], while the cards around it change. A finger on Home always wins. */
    private fun keep(r: CodeRun, from: Float, to: Float) {
        keeper?.cancel()
        keeper = scope.launch {
            list.scroll {
                fun aim(y: Float) { r.rowY()?.let { if (kotlin.math.abs(it - y) > 0.5f) scrollBy(it - y) } }
                if (from != to) animate(from, to, animationSpec = curtain(0.5f, still)) { y, _ -> aim(y) }
                do { withFrameNanos {}; aim(to) } while (r.high.isRunning || leaving?.high?.isRunning == true)
            }
        }
    }

    /** Whether [at], on Home, is on the open card. */
    fun covers(at: Offset): Boolean {
        val r = now?.takeIf { it.on } ?: return false
        if (r.full) return true
        val y = r.rowY() ?: return false
        return at.y in y..(y + r.high.value)
    }

    /** The posts on Home changed. A code pin whose post is gone goes with it. */
    fun onHome(ids: Set<String>) { if (now?.p?.id?.let { it !in ids } == true || leaving?.p?.id?.let { it !in ids } == true) clear() }

    private fun drop(r: CodeRun) { r.close(); if (now === r) now = null }
    fun clear() { now?.close(); leaving?.close(); now = null; leaving = null }
}

/** A code pin's place in its post: its row, and what is open under it. */
@Composable
internal fun CodeCard(stage: CodeStage, p: Publication, f: PostFile, awake: Boolean, onTap: () -> Unit, foot: @Composable (CodeRun) -> Unit) {
    val r = stage.of(p.id)
    // Its row may scroll away; the code stays as it was left.
    val pins = LocalPinnableContainer.current
    DisposableEffect(pins, r != null) { val held = if (r != null) pins?.pin() else null; onDispose { held?.release() } }
    val line = Line
    val pan by animateFloatAsState(if (r?.full == true) r.pan else 0f, tween(180), label = "pan")
    fun open(): Float = if (r == null) 0f else stage.open01(r)
    Box(
        Modifier.padding(top = 4.dp, bottom = 6.dp).fillMaxWidth().onGloballyPositioned { r?.at = it }.layout { m, c ->
            val row = ROW.roundToPx()
            val high = r?.high?.value?.roundToInt() ?: row
            val g = r?.grown?.value ?: 0f
            val side = (stage.wide - c.maxWidth) / 2f * open()
            val card = m.measure(Constraints.fixed((c.maxWidth + 2 * side).roundToInt(), lerp(high.toFloat(), (stage.tall - stage.top).toFloat(), g).roundToInt().coerceAtLeast(row)))
            layout(c.maxWidth, high) { card.place(-side.roundToInt(), -((r?.lift ?: 0f) * g + pan).roundToInt()) }
        }.graphicsLayer { shape = RoundedCornerShape((CORNER * (1 - open())).dp); clip = true }.background(Card)
            .drawWithContent {
                drawContent()
                val k = 1 - open()
                if (k > 0f) drawRoundRect(line, Offset(0.5f, 0.5f), Size(size.width - 1, size.height - 1), CornerRadius(CORNER * k * density), Stroke(1.dp.toPx()))
            },
    ) {
        // All of this has its own size and stands still on the screen while the card's edges move over it.
        @Composable
        fun Behind(y: Int, high: Int, content: @Composable () -> Unit) = Box((if (r?.on == true) Modifier else Modifier.clearAndSetSemantics {}).layout { m, c ->
            val b = m.measure(Constraints.fixed(stage.wide, high.coerceAtLeast(0)))
            layout(c.maxWidth, c.maxHeight) { b.place(-((stage.wide - c.maxWidth) / 2f).roundToInt(), y) }
        }) { content() }
        val rowPx = with(LocalDensity.current) { ROW.roundToPx() }
        if (r != null) {
            // Taken once: nothing but turning the phone may change the code's size, not even the keyboard.
            val high = remember(r, stage.wide) { stage.codeHigh }
            Behind(rowPx, high) { Code(r, awake && (r.on || r.high.isRunning) && !r.code, { stage.swipes(r) }) { stage.clearKeyboard(r, it) } }
            if (r.full || r.grown.value > 0f) Behind(rowPx + high, stage.tall - stage.top - rowPx - high) { foot(r) }
        }
        PageRow(p, r?.f ?: f, r?.on == true, r?.waiting == true, onTap) { ink ->
            PinButtons(ink) {
                if (r != null) CodeButton(r, ink)
                RowIcon(if (r?.full == true) R.drawable.nk_shrink else R.drawable.nk_full, if (r?.full == true) "Back to Home" else "Full screen", ink) { if (stage.full) stage.back() else stage.fill() }
                RowIcon(R.drawable.nk_close, "Close ${(r?.f ?: f).name}", ink) { stage.shut() }
            }
        }
    }
}

/** The running code at its one size, or the reason it can't run. */
@Composable
private fun Code(r: CodeRun, awake: Boolean, onSwipes: () -> Unit, whole: Boolean = r.full, clearKeyboard: suspend (Float) -> Unit) {
    val file = r.file
    val shown = file.shown as? Shown.Live
    Box(Modifier.fillMaxSize().background(Card2), contentAlignment = Alignment.TopCenter) {
        if (shown == null) file.problem.let { why ->
            if (why != null) Text(why, fontSize = 14.ds, lineHeight = 20.ds, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 34.dp, vertical = 44.dp))
            else Box(Modifier.padding(top = 60.dp)) { Spinner() }
        } else key(shown) {
            var stopped by remember { mutableStateOf(false) }
            var box by remember { mutableStateOf<SealedWeb?>(null) }
            var at by remember { mutableStateOf<LayoutCoordinates?>(null) }
            // The page's size never follows the keyboard, so what is typed in is brought above it instead.
            val density = LocalDensity.current
            val keys = WindowInsets.ime
            val typing by remember(density) { derivedStateOf { keys.getBottom(density) > 0 } }
            LaunchedEffect(typing && awake, box) {
                val b = box
                if (!typing || !awake || b == null) { r.pan = 0f; return@LaunchedEffect }
                while (true) {
                    val end = suspendCancellableCoroutine<Float?> { c -> b.fieldEnd { if (c.isActive) c.resume(it) } } ?: 0f
                    val c = at?.takeIf { it.isAttached }
                    if (c == null || end == 0f) { delay(100); continue }
                    val hidden = c.positionInRoot().y + c.size.height * end.coerceIn(0f, 1f) + with(density) { 12.dp.toPx() } - (c.findRootCoordinates().size.height - keys.getBottom(density))
                    // Looked at again while the keyboard comes up, and later when another field is tapped.
                    if (b.hasFocus() && hidden > 1f) { clearKeyboard(hidden); delay(200) } else delay(100)
                }
            }
            val owner = LocalLifecycleOwner.current
            DisposableEffect(owner) {
                val look = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) stopped = true else if (e == Lifecycle.Event.ON_START) stopped = false }
                owner.lifecycle.addObserver(look)
                onDispose { owner.lifecycle.removeObserver(look) }
            }
            AndroidView(
                factory = { c -> SealedWeb(c, shown.page, shown.supplies, shown.memory, opened = { r.there = true }, stopped = file::stopped).also { it.big = true; it.onSwipes = onSwipes; box = it } },
                // Code nobody can see is paused, and can't be reached by a screen reader or the keyboard.
                update = {
                    it.holds = whole
                    it.sleep(r.there && (stopped || !awake))
                    it.importantForAccessibility = if (awake) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    if (!awake && it.hasFocus()) it.clearFocus()
                },
                onRelease = { it.close() }, modifier = Modifier.fillMaxSize().onGloballyPositioned { at = it }.semantics { contentDescription = "${r.f.name}, running" },
            )
        }
        val still = LocalReduceMotion.current
        androidx.compose.animation.AnimatedVisibility(r.code, enter = androidx.compose.animation.fadeIn(tween(if (still) 0 else 180)), exit = androidx.compose.animation.fadeOut(tween(if (still) 0 else 180))) {
            LaunchedEffect(r.f) { r.read() }
            CodeText(extOf(r.p.kind, r.f.mime), r.text, r.unread)
        }
    }
}

/**
 * A code pin's name over the top of its own page, sharp as it is, in dark or white words, whichever can be read on it. A page
 * with a busy top gives only its main colour. The whole row is the button.
 */
@Composable
private fun PageRow(p: Publication, f: PostFile, on: Boolean, waiting: Boolean, onTap: () -> Unit, buttons: @Composable (Color) -> Unit) {
    val still = LocalReduceMotion.current
    var page by remember(p.id) { mutableStateOf<ImageBitmap?>(null) }
    var look by remember(p.id) { mutableStateOf<RowLook?>(null) }
    val wide = with(LocalDensity.current) { androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
    if (p.hasCover) LaunchedEffect(p.id, wide) {
        val got = runCatching { Seen.cover(p.id, wide, wide * 4 / 3) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull() ?: return@LaunchedEffect
        look = withContext(Dispatchers.Default) { rowLook(got) }
        page = got
    }
    val words = look?.ink ?: TextHi
    val seen by animateFloatAsState(if (on) 1f else 0f, tween(if (still) 0 else 180), label = "buttons")
    Box(Modifier.fillMaxWidth().height(ROW).background(look?.plain ?: Card2)) {
        page?.takeIf { look?.plain == null }?.let { Image(it, null, Modifier.fillMaxSize(), alignment = Alignment.TopCenter, contentScale = ContentScale.Crop) }
        Row(
            Modifier.fillMaxSize()
                .pressable(label = if (on) "Close ${f.name}" else "Open ${f.name}", onClick = onTap).semantics { stateDescription = if (on) "Open" else if (waiting) "Opening" else "Closed" }
                .padding(start = 12.dp, end = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiniPicture(p, f, over = words)
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 6.dp)) {
                Text(f.name, fontFamily = com.folenzo.app.ui.Headline, fontWeight = FontWeight.SemiBold, fontSize = 14.ds, lineHeight = 18.ds, color = words, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val files = filesOf(p).size
                Text(if (files > 1) "Code pin, $files files" else "Code pin", fontSize = 12.ds, lineHeight = 16.ds, color = words, maxLines = 1)
            }
            if (waiting) Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(18.dp), color = words, strokeWidth = 2.dp) }
            else if (on || seen > 0f) Row(Modifier.graphicsLayer { alpha = seen }) { buttons(words) }
        }
    }
}

/** How a page's row looks: the words on it, and one colour in place of the page's top when that is too busy to read on. */
internal class RowLook(val ink: Color, val plain: Color?)

/** Looks at the strip of [page] that stands under the row: how light it is, and how much of it is far from its main colour. */
internal fun rowLook(page: ImageBitmap): RowLook {
    val b = page.asAndroidBitmap().let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
    val high = (b.width * 66 / 330).coerceIn(1, b.height)
    val dots = ArrayList<Int>()
    for (y in 0 until high step (high / 10).coerceAtLeast(1)) for (x in 0 until b.width step (b.width / 32).coerceAtLeast(1)) dots += b.getPixel(x, y)
    // The main colour: the middle of the most common of 64 coarse ones.
    fun coarse(c: Int) = (c shr 22 and 3 shl 4) or (c shr 14 and 3 shl 2) or (c shr 6 and 3)
    val most = dots.groupBy(::coarse).values.maxBy { it.size }
    fun mid(shift: Int) = most.sumOf { it shr shift and 255 } / most.size
    val main = Color(mid(16), mid(8), mid(0))
    fun far(c: Int) = maxOf(kotlin.math.abs((c shr 16 and 255) - mid(16)), kotlin.math.abs((c shr 8 and 255) - mid(8)), kotlin.math.abs((c and 255) - mid(0)))
    return RowLook(if (main.luminance() > 0.3f) Color(0xFF15171A) else Color.White, main.takeIf { dots.count { far(it) > 60 } > dots.size * 0.15f })
}

/** The buttons of an open code pin: one soft field in the colour of the row's own words, so they can be read on any page. */
@Composable
private fun PinButtons(ink: Color, buttons: @Composable () -> Unit) {
    val light = ink == Color.White
    Row(Modifier.clip(CircleShape).background(ink.copy(alpha = if (light) 0.14f else 0.07f)).border(1.dp, ink.copy(alpha = if (light) 0.24f else 0.13f), CircleShape).semantics(mergeDescendants = false) {}) { buttons() }
}

/** Shows a code pin's code where it runs, and goes back to the page. */
@Composable
private fun CodeButton(r: CodeRun, ink: Color) = RowIcon(R.drawable.nk_code_file, if (r.code) "Back to the page" else "View code", ink, on = r.code) { r.code = !r.code }

/** One of them; [on] while what it opened is there. */
@Composable
private fun RowIcon(icon: Int, label: String, ink: Color, on: Boolean = false, onClick: () -> Unit) = Box(
    Modifier.size(44.dp).pressable(label = label, onClick = onClick).semantics { contentDescription = label; role = Role.Button; if (on) selected = true },
    contentAlignment = Alignment.Center,
) {
    if (on) Box(Modifier.size(36.dp).clip(CircleShape).background(ink))
    Icon(painterResource(icon), null, Modifier.size(20.dp), tint = if (!on) ink else if (ink == Color.White) Color(0xFF15171A) else Color.White)
}

/** Under the code on the full screen: who made it, the post's other files, Subscribe, and what can be done with the post. */
@Composable
internal fun CodeFoot(p: Publication, now: PostFile, about: Boolean, open: (String, String) -> Unit, onFile: (PostFile) -> Unit, more: @Composable () -> Unit = {}, actions: @Composable () -> Unit) {
    val maker = remember(p.id) { MakerOf(p) }; val first = rememberSubscribeAsk()
    LaunchedEffect(maker) { maker.load() }
    val scope = rememberCoroutineScope()
    val line = Line
    Column(Modifier.fillMaxSize().background(Bg).drawWithContent { drawContent(); drawRect(line, Offset.Zero, Size(size.width, 1.dp.toPx())) }.padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().height(50.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val others = filesOf(p).filter { !it.gone && it.index != now.index }
            Column(Modifier.then(if (others.isEmpty()) Modifier.weight(1f) else Modifier.widthIn(max = 150.dp)).pressable(label = "Open ${p.byline}") {
                if (p.personal && p.communityHandle.isNotBlank()) open("person", p.communityHandle) else if (!p.personal) open("community", p.communityId)
            }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.byline, fontSize = 14.ds, lineHeight = 19.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Verified(p.verified)
                }
                if (about && p.description.isNotBlank()) Text(p.description, fontSize = 12.ds, lineHeight = 16.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                else maker.problem?.let { Text(it, fontSize = 12.ds, lineHeight = 16.ds, color = com.folenzo.app.ui.Danger, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            if (others.isNotEmpty()) Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                others.forEach { x ->
                    Box(Modifier.height(44.dp).pressable(label = "Open ${x.name}") { onFile(x) }, contentAlignment = Alignment.Center) {
                        Text(x.name, fontSize = 13.ds, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.faced(false).padding(horizontal = 12.dp, vertical = 8.dp).widthIn(max = 180.dp))
                    }
                }
            }
            if (!maker.mine) maker.following?.let { on ->
                Box(Modifier.height(38.dp).widthIn(min = 76.dp).faced(!on)
                    .pressable(label = if (on) "Unsubscribe from ${p.byline}" else "Subscribe to ${p.byline}") { if (on) scope.launch { maker.toggle() } else first(p.communityName, !p.personal) { scope.launch { maker.toggle() } } }.padding(horizontal = 15.dp), contentAlignment = Alignment.Center) {
                    Text(if (on) "Subscribed" else "Subscribe", fontSize = 13.ds, fontWeight = FontWeight.Medium, color = if (on) TextHi else OnPill)
                }
            }
            more()
        }
        actions()
    }
}

/**
 * A code pin opened from anywhere but Home: a profile, a community, search or an alert. The same full screen as on Home, which
 * comes up from the bottom in one movement and goes the same way.
 */
@Composable
internal fun CodeCover(host: CommunitiesHost, p: Publication, start: Int, onFile: (PostFile) -> Unit, onReport: () -> Unit, onClose: () -> Unit) {
    val still = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val context = LocalContext.current
    val measurer = rememberTextMeasurer(0)
    val files = filesOf(p)
    val r = remember(p.id) { CodeRun(p, files.firstOrNull { it.index == start } ?: files.first(), 0f) }
    val down = remember { Animatable(if (still) 0f else 1f) }
    var leaving by remember { mutableStateOf(false) }
    var talking by remember { mutableStateOf(OpenHere.talk && p.allowDiscussions) }
    LaunchedEffect(Unit) { OpenHere.talk = false }
    var sharing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { down.animateTo(0f, curtain(0.001f, still)) }
    LaunchedEffect(r.file) {
        r.waiting = true; r.load(context, measurer, density, host); r.waiting = false
        if (r.file.shown != null) runCatching { Api.view(p.id, r.f.index) }
    }
    DisposableEffect(r) { onDispose { r.close() } }
    fun close(then: () -> Unit = {}) {
        if (leaving) return
        leaving = true; then()
        scope.launch { down.animateTo(1f, curtain(0.01f, still)); onClose() }
    }
    com.folenzo.app.ui.BackSwipe(onSwipe = { if (!still && !leaving) down.snapTo(it * 0.4f) }, onCancel = { down.animateTo(0f, tween(200)) }) { close() }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val low = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { translationY = down.value * size.height }.background(Bg).semantics { paneTitle = r.f.name }) {
        val high = remember(maxWidth) { maxHeight - top - low - ROW - FOOT }
        val pan by animateFloatAsState(r.pan, tween(180), label = "pan")
        Column(Modifier.fillMaxSize().padding(top = top).graphicsLayer { translationY = -pan }) {
            PageRow(p, r.f, true, r.waiting, {}) { ink -> PinButtons(ink) { CodeButton(r, ink); RowIcon(R.drawable.nk_close, "Close ${r.f.name}", ink) { close() } } }
            Box(Modifier.fillMaxWidth().height(high)) { Code(r, !r.code, {}, whole = true) { r.pan += it } }
            CodeFoot(p, r.f, true, { route, arg -> close { host.open(route, arg) } }, { x -> if (runsCode(endingOf(x.mime))) r.change(x) else onFile(x) }, { PostDots(p, onReport) }) {
                Row(Modifier.offset(x = (-9).dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    AwayActions(p, { talking = true }) { sharing = true }
                    if (p.hashtags.isNotEmpty()) Text(p.hashtags.joinToString(" ") { com.folenzo.app.ui.Keywords.tag(it) }, Modifier.weight(1f).padding(start = 8.dp), fontSize = 12.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
                }
            }
        }
    }
    if (talking) CommentsPanel(p) { talking = false }
    if (sharing) SharePanel(p) { sharing = false }
}
