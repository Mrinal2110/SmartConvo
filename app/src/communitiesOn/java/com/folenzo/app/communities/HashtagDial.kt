package com.folenzo.app.communities

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.folenzo.app.ui.Bar
import com.folenzo.app.ui.Card2
import com.folenzo.app.ui.Keywords
import com.folenzo.app.ui.LocalReduceMotion
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

/*
 * The hashtags of Home (design of 24 Dec):
 *  1. A post's first two hashtags stand at its top right, beside the three dots. They glide in as the post arrives and out as
 *     it leaves ([TagMotion]), and the clock lines down both sides grow longer beside them.
 *  2. Tap one: only its posts show, and the tab bar stretches to hold its name (Dock).
 *  3. Hold one and slide: the names turn in their own place, and the clock lines turn along ([DialState]). Let go to open the
 *     one in the middle, or move the finger far to the side to leave everything as it was.
 */

/** The strip at each side of Home that belongs to the clock lines. Posts never start inside it. */
internal val SIDE = 32.dp
/** How many of a post's hashtags stand on it; the post itself lists them all. */
internal const val ON_POST = 2
private val PITCH = 13.dp
private const val HOLD_MS = 280L

/** How long a clock line is and how dark, beside hashtags whose middle is [far] dp away and that are [out] (0 to 1). */
internal fun lineLift(far: Float, out: Float): Float = out * exp(-(far / 17f) * (far / 17f))

/** The row of clock lines keeps its even step while it moves by [by] pixels. */
internal fun turned(phase: Float, by: Float, pitch: Float): Float = ((phase + by) % pitch + pitch) % pitch

/** Where the posts' hashtags are and how far out, and the clock lines that go with them. Nothing is measured while scrolling. */
internal class TagMotion(private val list: LazyListState, private val density: Density) {
    class Spot {
        /** 0 hidden, 1 out. The post being read has its hashtags at full strength. */
        var out by mutableFloatStateOf(0f)
        /** The middle of the hashtags, down the post's row, in pixels. */
        var middle by mutableFloatStateOf(0f)
        internal var row: LayoutCoordinates? = null
    }
    private val spots = HashMap<Any, Spot>()
    private var last = 0L
    private var phase = 0f
    private var before: Map<Any, Int> = emptyMap()
    /** The bottom of the top bar and the top of the tab bar, in pixels: between them hashtags are out. */
    var top = 0f
    var foot = 0f

    /** The post being read. */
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
        val high = info.viewportSize.height
        // After a rest the first step counts as one ordinary frame.
        val pull = 1 - exp(-((now - last) / 1e9f).coerceIn(0.004f, 0.05f) * 7.5f)
        last = now
        val posts = info.visibleItemsInfo.filter { it.key in spots }
        fun down(offset: Int) = (offset - info.viewportStartOffset).toFloat()
        val line = top + (high - top) * 0.12f
        reading = (posts.firstOrNull { down(it.offset) <= line && down(it.offset) + it.size > line } ?: posts.firstOrNull())?.key
        val half = with(density) { 17.dp.toPx() }
        var busy = false
        posts.forEach {
            val s = spot(it.key)
            val y = down(it.offset) + s.middle
            val to = if (y - half > top + 4 && y + half < high - foot) (if (it.key == reading) 1f else 0.78f) else 0f
            s.out = if (still || abs(to - s.out) < 0.004f) to else { busy = true; s.out + (to - s.out) * pull }
        }
        val here = posts.mapTo(HashSet()) { it.key }
        spots.forEach { (k, s) -> if (k !in here) s.out = 0f } // it starts from hidden when it comes back
        return busy
    }

    /**
     * One even run of clock lines down both sides, from the first post to the last, behind the posts. They move with the posts
     * and grow longer beside their hashtags. [turn]: how far a held hashtag has turned them, in pixels. [here]: 0 while one
     * hashtag is open.
     */
    fun lines(turn: () -> Float, here: () -> Float): Modifier = Modifier.drawBehind {
        val info = list.layoutInfo
        val rows = info.visibleItemsInfo.filter { it.key is String && (it.key as String).startsWith("p:") }
        if (rows.isEmpty()) return@drawBehind
        val pitch = PITCH.toPx()
        // The lines stay with the posts: as far as one of them moved, and no jump when one leaves the page.
        rows.firstOrNull { it.key in before }?.let { phase = turned(phase, (it.offset - before.getValue(it.key)).toFloat(), pitch) }
        before = rows.associate { it.key to it.offset }
        fun down(offset: Int) = (offset - info.viewportStartOffset).toFloat()
        val from = down(rows.first().offset); val end = down(rows.last().offset + rows.last().size)
        val out = rows.mapNotNull { r -> spots[r.key]?.let { (down(r.offset) + it.middle) to (it.out / 0.78f).coerceAtMost(1f) * here() } }
        val ink = TextHi
        var y = turned(phase, turn(), pitch) - pitch
        while (y < size.height) {
            if (y in from..end) {
                val lift = out.maxOfOrNull { (m, n) -> lineLift((y - m) / 1.dp.toPx(), n) } ?: 0f
                val mark = Size((7 + 10 * lift).dp.toPx(), 1.5.dp.toPx())
                val c = ink.copy(alpha = 0.42f + 0.58f * lift)
                drawRect(c, Offset(0f, y), mark)
                drawRect(c, Offset(size.width - mark.width, y), mark)
            }
            y += pitch
        }
    }
}

/** Marks a post's row, so its hashtags know where in it they stand. */
internal fun Modifier.tagRow(spot: TagMotion.Spot): Modifier = onPlaced { spot.row = it }

private val NAME = TextStyle(fontSize = 12.ds, lineHeight = 17.ds, fontWeight = FontWeight.Medium, textAlign = TextAlign.End)
private val WIDEST = 112.dp

/** One hashtag of a post at a time, out of its first three: they slide upwards in turn. Hold it and slide to turn through [all]. With the phone's movement switched off, the first two stand one over the other. */
@Composable
internal fun PostTags(tags: List<String>, spot: TagMotion.Spot, dial: DialState, away: Boolean, moves: HomeMoves, id: String, all: () -> List<String>, onTap: (String) -> Unit) {
    // While one hashtag is open they are all away, and come back with the other posts.
    val here by animateFloatAsState(if (away) 0f else 1f, tween(if (LocalReduceMotion.current) 0 else 150), label = "tags")
    if (away && here == 0f) return
    val still = LocalReduceMotion.current
    val turns = remember(tags) { tags.distinct().take(ON_LINE) }
    val n = (moves.tagAt[id] ?: 0) % turns.size.coerceAtLeast(1)
    val shown = if (still) turns.take(ON_POST) else listOf(turns[n])
    val turning = dial.on === spot
    Box(
        Modifier.onGloballyPositioned { c -> spot.row?.takeIf { it.isAttached }?.let { spot.middle = it.localPositionOf(c, Offset.Zero).y + c.size.height / 2f } }
            .graphicsLayer { alpha = here * spot.out; translationX = (1 - (spot.out / 0.78f).coerceAtMost(1f)) * 14.dp.toPx() }
            .then(if (away) Modifier else Modifier.tagTouch(dial, spot, moves, shown, all, onTap)).padding(vertical = 14.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(Modifier.graphicsLayer { alpha = if (turning) 0f else 1f }, horizontalAlignment = Alignment.End, verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
            if (still) shown.forEach { t ->
                val name = Keywords.tag(t)
                // Its own button for a screen reader, not a part of the post around it.
                Pillow(name, { onTap(t) }) { Text(name, Modifier.clearAndSetSemantics {}, color = TextHi, style = NAME, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            else Pillow(Keywords.tag(shown[0]), { onTap(shown[0]) }) { Slider(turns, n) }
        }
        if (turning) Wheel(dial)
    }
}

/** The soft field a post's hashtag stands on. */
@Composable
private fun Pillow(name: String, onTap: () -> Unit, content: @Composable () -> Unit) = Box(
    Modifier.widthIn(max = WIDEST + 18.dp).height(23.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Card2).padding(horizontal = 9.dp)
        .semantics(mergeDescendants = true) { contentDescription = "Show only $name"; role = Role.Button; onClick { onTap(); true } },
    contentAlignment = Alignment.Center,
) { content() }

/** The names in one place, as wide as the widest, so nothing beside them moves. The next one pushes the last one up. */
@Composable
private fun Slider(names: List<String>, at: Int) {
    val k = remember { androidx.compose.animation.core.Animatable(1f) }
    var now by remember { androidx.compose.runtime.mutableIntStateOf(at) }
    var before by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    LaunchedEffect(at) { if (at != now) { before = now; now = at; k.snapTo(0f); k.animateTo(1f, tween(500, easing = SoftOut)); before = -1 } }
    Box(Modifier.fillMaxHeight().clipToBounds(), contentAlignment = Alignment.CenterEnd) {
        names.forEachIndexed { i, t ->
            Text(Keywords.tag(t), Modifier.widthIn(max = WIDEST).clearAndSetSemantics {}.graphicsLayer {
                val v = k.value
                when (i) { now -> { translationY = (1f - v) * 1.05f * 23.dp.toPx(); alpha = v }; before -> { translationY = -v * 1.05f * 23.dp.toPx(); alpha = 1f - v }; else -> alpha = 0f }
            }, color = TextHi, style = NAME, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The names turning in the place of a post's own hashtags: the one in the middle opens when the finger lets go. */
@Composable
private fun Wheel(dial: DialState) {
    val names = dial.tags ?: return
    val still = LocalReduceMotion.current
    LaunchedEffect(dial, still) { dial.glide(still) }
    // Only the names that can be seen exist, however long the list is.
    val near by remember(names) { derivedStateOf { dial.at.roundToInt().let { (it - 2).coerceAtLeast(0)..(it + 2).coerceAtMost(names.lastIndex) } } }
    Box(Modifier.width(WIDEST).requiredHeight(54.dp).clipToBounds().background(Bar), contentAlignment = Alignment.CenterEnd) {
        for (i in near) key(names[i]) {
            Text(Keywords.tag(names[i]), Modifier.graphicsLayer {
                val d = i - dial.at
                translationY = d * 17.dp.toPx()
                alpha = if (abs(d) > 1.6f) 0f else (1 - abs(d) * 0.68f).coerceAtLeast(0f) * if (dial.cancelling) 0.3f else 1f
            }, color = TextHi, style = NAME, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The hashtags turning under a finger. Null [tags]: none. */
internal class DialState {
    var tags by mutableStateOf<List<String>?>(null)
        private set
    /** The post whose hashtag is held. */
    var on by mutableStateOf<TagMotion.Spot?>(null)
        private set
    /** The finger went far to the side: letting go opens nothing. */
    var cancelling by mutableStateOf(false)
    /** Which hashtag is in the middle; between two while it turns. */
    var at by mutableFloatStateOf(0f)
        private set
    /** Where it is turning to. */
    var to by mutableFloatStateOf(0f)
        private set
    private var first = 0f
    /** Slow 0.6, normal 1, fast 1.7: set in the admin panel. */
    var speed = 1f
    /** How many names it has turned since the finger went down; the clock lines turn along. */
    val gone: Float get() = if (tags == null) 0f else first - at

    fun open(all: List<String>, held: String, spot: TagMotion.Spot) {
        // The held one is always there, also when no other post has it.
        val names = if (all.any { it.equals(held, true) }) all else listOf(held) + all
        first = names.indexOfFirst { it.equals(held, true) }.toFloat()
        at = first; to = first; cancelling = false; on = spot
        tags = names
    }
    /** The finger went [dp] down from where it held: down brings the names before, up the ones after. */
    fun move(dp: Float) { to = (first - dp * speed / 26f).coerceIn(0f, (tags.orEmpty().size - 1).coerceAtLeast(0).toFloat()) }
    fun close() { tags = null; on = null; cancelling = false }
    val current: String? get() = tags?.getOrNull(to.roundToInt())

    /** Turns softly to where the finger asked, by time and not by frame, so 60 Hz and 120 Hz phones look the same. */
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

private enum class Touch { SCROLL, TAP, HOLD }

/** Waits for what a finger on a hashtag turns out to be. A quick swipe is left alone, so it scrolls the posts. */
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

/** Tap a hashtag to open it; hold it and slide to turn through all of them. */
private fun Modifier.tagTouch(dial: DialState, spot: TagMotion.Spot, moves: HomeMoves, shown: List<String>, all: () -> List<String>, open: (String) -> Unit): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val onOpen by rememberUpdatedState(open)
    val list by rememberUpdatedState(all)
    val names by rememberUpdatedState(shown)
    // Where the hashtags are: they grow to the left while they turn, so the finger is measured on the page and not on them.
    val place = androidx.compose.runtime.remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    onGloballyPositioned { place[0] = it }.pointerInput(dial, spot) {
        awaitEachGesture {
            val down = awaitFirstDown()
            fun onPage(at: Offset) = place[0]?.takeIf { it.isAttached }?.localToRoot(at) ?: at
            val from = onPage(down.position)
            val shown = names // the ones there when the finger came down; they wait for it
            if (dial.tags != null || shown.isEmpty()) return@awaitEachGesture
            moves.finger = true; try {
            down.consume() // the post itself doesn't open
            val tag = shown[(down.position.y * shown.size / size.height).toInt().coerceIn(0, shown.lastIndex)]
            when (touch(down.id, down.position)) {
                Touch.SCROLL -> return@awaitEachGesture
                Touch.TAP -> { onOpen(tag); return@awaitEachGesture }
                Touch.HOLD -> Unit
            }
            dial.open(list(), tag, spot)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            var moved = false
            var picked: String? = null
            try {
                while (true) {
                    val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    val taken = c.isConsumed // the phone took the touch away, for its own gesture or a call
                    c.consume()
                    if (!c.pressed) { if (!taken && moved && !dial.cancelling) picked = dial.current; break }
                    val gone = onPage(c.position) - from
                    dial.cancelling = abs(gone.x) > 150.dp.toPx()
                    if (abs(gone.y) > 5.dp.toPx()) moved = true
                    if (!dial.cancelling) dial.move(gone.y.toDp().value)
                }
            } finally { dial.close() }
            picked?.let(onOpen)
            } finally { moves.finger = false }
        }
    }
}
