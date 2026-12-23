package app.smartconvo.communities

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.ui.Bar
import app.smartconvo.ui.Gold
import app.smartconvo.ui.Keywords
import app.smartconvo.ui.LocalReduceMotion
import app.smartconvo.ui.Muted
import app.smartconvo.ui.TextHi
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/*
 * The hashtags of Home (0.9.95 design, Mrinal, 23 Dec):
 *  1. Every post on screen has its own hashtag at its side, left and right in turn ([SideTag]). It is part of the post's
 *     row, so it scrolls with it. It glides out as the post arrives and back as it leaves ([SideMotion]).
 *  2. Tap one: only its posts show, and the tab bar stretches to hold its name (Dock).
 *  3. Hold a side and slide: the hashtags fan out ([Dial]). Let go to open one, move far across to cancel. A short tap
 *     between two hashtags opens the same list and keeps it open.
 */

/** Width of the strip at each side of Home that belongs to the hashtags. Posts never start inside it. */
internal val SIDE = 32.dp
private val MARK = 13.dp
private const val HOLD_MS = 280L

/** Starts and ends slowly, so nothing seems pushed. */
internal fun soft(v: Float): Float { val x = v.coerceIn(0f, 1f); return x * x * x * (x * (x * 6 - 15) + 10) }

/** How far out a post's hashtag is (0 hidden, 1 out), for a post whose middle is [y] down a page [height] tall, in dp. */
internal fun outAt(y: Float, height: Float): Float = soft((height - 50 - y) / 170) * soft((y - 10) / 130)

/** Moves the hashtags with the scroll. Only see-through and sideways change, and nothing is measured while scrolling. */
internal class SideMotion(private val list: LazyListState, private val density: Density) {
    class Spot { var out by mutableFloatStateOf(0f); var near by mutableFloatStateOf(0f) }
    private val spots = HashMap<Any, Spot>()
    private var last = 0L

    /** The post being read; the list opens on its hashtag. */
    var reading: Any? = null
        private set

    fun spot(key: Any): Spot = spots.getOrPut(key) { Spot() }

    /** Follows the list for as long as Home is there, and rests when nothing moves. */
    suspend fun run(still: Boolean) = snapshotFlow { list.layoutInfo }.collect {
        do { val busy = withFrameNanos { step(it, still) } } while (busy)
    }

    /** One moment of the movement. True while something is still easing. */
    private fun step(now: Long, still: Boolean): Boolean {
        val info = list.layoutInfo
        val rows = info.visibleItemsInfo
        val px = density.density
        val height = info.viewportSize.height / px
        // After a rest the first step counts as one ordinary frame.
        val pull = 1 - exp(-((now - last) / 1e9f).coerceIn(0.004f, 0.05f) * 7.5f)
        last = now
        fun down(offset: Int) = (offset - info.viewportStartOffset) / px
        // The line where people read: it starts at the first post and ends at the last one.
        val scrolled = rows.firstOrNull()?.takeIf { it.index == 0 }?.let { -it.offset / px } ?: Float.MAX_VALUE
        val left = rows.lastOrNull()?.takeIf { it.index == info.totalItemsCount - 1 }?.let { down(it.offset + it.size) + info.afterContentPadding / px - height } ?: Float.MAX_VALUE
        val line = when {
            scrolled < height * 0.45f - 150 -> 150 + scrolled
            left < height * 0.3f -> height * 0.45f + (height * 0.3f - left) * 0.75f
            else -> height * 0.45f
        }
        val posts = rows.filter { it.key in spots }
        reading = posts.minByOrNull { abs(down(it.offset) + it.size / px / 2 - line) }?.key
        var busy = false
        fun eased(from: Float, to: Float): Float = if (still || abs(to - from) < 0.004f) to else { busy = true; from + (to - from) * pull }
        posts.forEach {
            val s = spot(it.key)
            s.out = eased(s.out, outAt(down(it.offset) + it.size / px / 2, height))
            s.near = eased(s.near, if (it.key == reading) 1f else 0f)
        }
        val here = posts.mapTo(HashSet()) { it.key }
        spots.forEach { (k, s) -> if (k !in here) { s.out = 0f; s.near = 0f } } // it starts from hidden when it comes back
        return busy
    }
}

/** The faint row of marks down both sides, drawn in each row so it scrolls with it and runs on into the next one. */
internal fun Modifier.sideMarks(): Modifier = drawBehind {
    val n = (size.height / MARK.toPx()).roundToInt().coerceAtLeast(1)
    val mark = Size(7.dp.toPx(), 1.5.dp.toPx())
    val ink = TextHi.copy(alpha = 0.42f)
    repeat(n) {
        val y = size.height * it / n
        drawRect(ink, Offset(0f, y), mark)
        drawRect(ink, Offset(size.width - mark.width, y), mark)
    }
}

/** Lays a child on its side (text reading up on the left edge, down on the right) and swaps its width and height. */
private fun Modifier.sideways(left: Boolean): Modifier = layout { m, c ->
    val p = m.measure(Constraints(maxWidth = c.maxHeight))
    layout(p.height, p.width) {
        p.placeWithLayer(-(p.width - p.height) / 2, (p.width - p.height) / 2) { rotationZ = if (left) -90f else 90f }
    }
}

/** One post's hashtag, in the strip beside it. Taps are found by [sideGestures]; [onTap] here is for screen readers. */
@Composable
internal fun BoxScope.SideTag(tag: String, left: Boolean, spot: SideMotion.Spot, away: Boolean = false, onTap: () -> Unit) {
    val name = Keywords.tag(tag)
    // While one hashtag is open they are all away, and come back with the other posts.
    val here by animateFloatAsState(if (away) 0f else 1f, tween(if (LocalReduceMotion.current) 0 else 150), label = "side")
    if (away && here == 0f) return
    Box(Modifier.matchParentSize()) {
        Box(
            Modifier.align(if (left) Alignment.CenterStart else Alignment.CenterEnd).width(SIDE)
                .graphicsLayer {
                    alpha = here * spot.out * (0.78f + 0.22f * spot.near)
                    translationX = (if (left) -1 else 1) * (1 - spot.out) * 14.dp.toPx()
                }
                .drawBehind {
                    drawRect(Bar)
                    // Three longer marks lead up to the name from both ends.
                    listOf(17 to 0.9f, 12 to 0.65f, 9 to 0.5f).forEachIndexed { n, (wide, strong) ->
                        val w = wide.dp.toPx(); val h = 1.5.dp.toPx(); val y = MARK.toPx() * (2 - n) + 4.dp.toPx()
                        val x = if (left) 0f else size.width - w
                        drawRect(TextHi.copy(alpha = strong), Offset(x, y), Size(w, h))
                        drawRect(TextHi.copy(alpha = strong), Offset(x, size.height - y - h), Size(w, h))
                    }
                }
                .clearAndSetSemantics { contentDescription = "Show only $name"; role = Role.Button; onClick { onTap(); true } }
                .padding(vertical = 41.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(name, Modifier.sideways(left).widthIn(max = 180.dp), color = Gold, fontSize = 13.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The list that fans out from a side. Null [tags]: closed. */
internal class DialState {
    var tags by mutableStateOf<List<String>?>(null)
        private set
    var left by mutableStateOf(true)
        private set
    /** A finger is holding it: letting go picks. Otherwise it stays open and a tap picks. */
    var held by mutableStateOf(false)
        private set
    /** The finger went far across: letting go picks nothing. */
    var cancelling by mutableStateOf(false)
    /** Which hashtag is in the middle; between two while it slides. */
    var at by mutableFloatStateOf(0f)
        private set
    /** Where it is sliding to. */
    var to by mutableFloatStateOf(0f)
        private set
    /** Slow 0.6, normal 1, fast 1.7: set in the admin panel. */
    var speed = 1f
    /** Where the middle one stands, in pixels from the top. */
    var y by mutableFloatStateOf(0f)
        private set

    fun open(all: List<String>, first: String?, left: Boolean, y: Float, held: Boolean) {
        if (all.isEmpty()) return
        this.left = left; this.y = y; this.held = held; cancelling = false
        at = all.indexOfFirst { it.equals(first, true) }.coerceAtLeast(0).toFloat(); to = at
        tags = all
    }
    fun move(to: Float) { this.to = to.coerceIn(0f, (tags.orEmpty().size - 1).coerceAtLeast(0).toFloat()) }
    fun close() { tags = null; held = false; cancelling = false }
    val current: String? get() = tags?.getOrNull(to.roundToInt())

    /** Slides softly to where the finger asked, by time and not by frame, so 60 Hz and 120 Hz phones look the same. */
    suspend fun glide(still: Boolean) = snapshotFlow { to }.collectLatest {
        if (still) { at = to; return@collectLatest }
        var last = withFrameNanos { it }
        while (abs(to - at) >= 0.01f) withFrameNanos { now ->
            at += (to - at) * (1 - exp(-12 * ((now - last) / 1e9f).coerceIn(0.004f, 0.05f)))
            last = now
        }
        at = to
    }
}

/** How far the list moves for a finger that went [dp] down: slow and exact near the start, quicker the further it goes. */
internal fun pace(dp: Float, speed: Float): Float {
    val far = (abs(dp) - 60).coerceAtLeast(0f)
    return speed * (dp / 54 + (if (dp < 0) -1 else 1) * far * far / 9000)
}

private enum class Touch { SCROLL, TAP, HOLD }

/** Waits for what a finger on a side turns out to be. A quick swipe is left alone, so it scrolls the posts. */
private suspend fun AwaitPointerEventScope.touch(id: PointerId, from: Offset): Touch = try {
    withTimeout(HOLD_MS) {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            val c = e.changes.firstOrNull { it.id == id }
            if (c == null || e.changes.size > 1 || c.isConsumed || (c.position - from).getDistance() > viewConfiguration.touchSlop) return@withTimeout Touch.SCROLL
            if (!c.pressed) { c.consume(); return@withTimeout Touch.TAP }
        }
        @Suppress("UNREACHABLE_CODE") Touch.SCROLL
    }
} catch (_: PointerEventTimeoutCancellationException) { Touch.HOLD }

/**
 * The touches on both sides of the posts. [tap] gets where a short tap was and which side; [open] opens the list there;
 * [pick] gets the hashtag the finger let go on.
 */
internal fun Modifier.sideGestures(
    dial: DialState, list: LazyListState, tap: (Offset, Boolean) -> Unit, open: (Boolean, Float) -> Unit, pick: (String) -> Unit,
): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val onTap by rememberUpdatedState(tap)
    val onOpen by rememberUpdatedState(open)
    val onPick by rememberUpdatedState(pick)
    pointerInput(dial, list) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val left = down.position.x < SIDE.toPx()
            // A touch that stops a moving page is only that.
            if ((!left && down.position.x < size.width - SIDE.toPx()) || list.isScrollInProgress || dial.tags != null) return@awaitEachGesture
            when (touch(down.id, down.position)) {
                Touch.SCROLL -> return@awaitEachGesture
                Touch.TAP -> { onTap(down.position, left); return@awaitEachGesture }
                Touch.HOLD -> Unit
            }
            onOpen(left, down.position.y)
            if (dial.tags == null) return@awaitEachGesture
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            val first = dial.at
            var picked: String? = null
            try {
                while (true) {
                    val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    val cancelled = c.isConsumed // the phone took the touch away, for its own gesture or a call
                    c.consume()
                    if (!c.pressed) { if (!cancelled && !dial.cancelling) picked = dial.current; break }
                    dial.cancelling = (if (left) c.position.x else size.width - c.position.x) > size.width * 0.72f
                    if (!dial.cancelling) dial.move(first + pace((c.position.y - down.position.y).toDp().value, dial.speed))
                }
            } finally { dial.close() }
            picked?.let(onPick)
        }
    }
}

/** The fanned-out hashtags, over the whole page. */
@Composable
internal fun Dial(dial: DialState, onPick: (String) -> Unit) {
    val tags = dial.tags ?: return
    val left = dial.left
    val pick by rememberUpdatedState(onPick)
    BackHandler { dial.close() }
    val row = 36.dp
    val still = LocalReduceMotion.current
    LaunchedEffect(dial, still) { dial.glide(still) }
    // Only the names that can be seen exist, however long the list is.
    val near by remember(tags) { derivedStateOf { dial.at.roundToInt().let { (it - 6).coerceAtLeast(0)..(it + 6).coerceAtMost(tags.lastIndex) } } }
    val middle by remember(tags) { derivedStateOf { dial.at.roundToInt() } }
    Box(
        Modifier.fillMaxSize().background(Bar.copy(alpha = if (android.os.Build.VERSION.SDK_INT >= 31) 0.84f else 0.94f)).pointerInput(dial, tags) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val first = dial.at
                var moved = false
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    val cancelled = c.isConsumed
                    val dy = c.position.y - down.position.y
                    if (abs(dy) > viewConfiguration.touchSlop) moved = true
                    if (moved) dial.move(first - dy * dial.speed / 42.dp.toPx())
                    c.consume()
                    if (!c.pressed) {
                        if (moved) dial.move(dial.to.roundToInt().toFloat())
                        else if (!cancelled) {
                            val hit = (dial.at + (down.position.y - dial.y) / row.toPx()).roundToInt()
                            val across = if (left) down.position.x else size.width - down.position.x
                            dial.close()
                            if (across < size.width * 0.72f) tags.getOrNull(hit)?.let(pick)
                        }
                        break
                    }
                }
            }
        },
    ) {
        Text(
            if (dial.cancelling) "Let go to cancel" else if (dial.held) "Slide up or down, let go to open" else "Tap one, or slide the list",
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 20.dp), color = Muted, fontSize = 14.sp,
        )
        for (i in near) key(tags[i]) {
            val name = Keywords.tag(tags[i])
            Box(
                Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd).height(row).graphicsLayer {
                    val d = i - dial.at
                    val far = abs(d)
                    transformOrigin = TransformOrigin(if (left) 0f else 1f, 0.5f)
                    val size = (1 - far * 0.08f).coerceAtLeast(0.6f)
                    scaleX = size; scaleY = size
                    translationX = (if (left) 1 else -1) * (62 - (far * far * 2.6f).coerceAtMost(46f) + if (i == middle) 10 else 0).dp.toPx()
                    translationY = dial.y - row.toPx() / 2 + d * row.toPx() * (1 - far * 0.022f)
                    alpha = if (dial.cancelling) 0.12f else (1 - far * 0.17f).coerceAtLeast(0.12f)
                }.clearAndSetSemantics { contentDescription = name; role = Role.Button; onClick { dial.close(); pick(tags[i]); true } },
                contentAlignment = Alignment.Center,
            ) { Text(name, color = TextHi, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp, maxLines = 1, softWrap = false) }
        }
    }
}
