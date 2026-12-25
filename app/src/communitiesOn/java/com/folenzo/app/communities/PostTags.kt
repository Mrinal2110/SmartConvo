package com.folenzo.app.communities

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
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
import com.folenzo.app.ui.Card2
import com.folenzo.app.ui.Keywords
import com.folenzo.app.ui.LocalReduceMotion
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import kotlin.math.abs
import kotlin.math.exp

/*
 * The hashtags of Home. One of a post's first three stands at its top right, beside the three dots, and they take turns. It
 * glides in as the post arrives and out as it leaves ([TagMotion]). A tap says what the hashtag is (HashtagCard.kt); only a
 * second tap there changes what Home shows, so a thumb that scrolls and lands on one loses nothing.
 */

/** The space at each side of Home. */
internal val SIDE = 18.dp
/** How many of a post's hashtags stand on it when nothing may move; the post itself lists them all. */
internal const val ON_POST = 2

/** Where the posts' hashtags are and how far out. Nothing is measured while scrolling. */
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
}

/** Marks a post's row, so its hashtags know where in it they stand. */
internal fun Modifier.tagRow(spot: TagMotion.Spot): Modifier = onPlaced { spot.row = it }

private val NAME = TextStyle(fontSize = 12.ds, lineHeight = 17.ds, fontWeight = FontWeight.Medium, textAlign = TextAlign.End)
private val WIDEST = 112.dp

/**
 * One hashtag of a post at a time, out of its first three: they slide upwards in turn. With the phone's movement switched off, the first two stand one over the other.
 * [onTap] null: they only say what the post is about, and a tap on one does nothing.
 */
@Composable
internal fun PostTags(tags: List<String>, spot: TagMotion.Spot, away: Boolean, moves: HomeMoves, id: String, onTap: ((String) -> Unit)?) {
    // While one hashtag is open they are all away, and come back with the other posts.
    val here by animateFloatAsState(if (away) 0f else 1f, tween(if (LocalReduceMotion.current) 0 else 150), label = "tags")
    if (away && here == 0f) return
    val still = LocalReduceMotion.current
    val turns = remember(tags) { tags.distinct().take(ON_LINE) }
    val n = (moves.tagAt[id] ?: 0) % turns.size.coerceAtLeast(1)
    val shown = if (still) turns.take(ON_POST) else listOf(turns[n])
    Box(
        Modifier.onGloballyPositioned { c -> spot.row?.takeIf { it.isAttached }?.let { spot.middle = it.localPositionOf(c, Offset.Zero).y + c.size.height / 2f } }
            .graphicsLayer { alpha = here * spot.out; translationX = (1 - (spot.out / 0.78f).coerceAtMost(1f)) * 14.dp.toPx() }
            .then(if (away) Modifier else Modifier.tagTouch(moves, shown, onTap ?: {})).padding(vertical = 14.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(horizontalAlignment = Alignment.End, verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
            if (still) shown.forEach { t ->
                val name = Keywords.tag(t)
                // Its own button for a screen reader, not a part of the post around it.
                Pillow(name, onTap?.let { tap -> { tap(t) } }) { Text(name, Modifier.clearAndSetSemantics {}, color = TextHi, style = NAME, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            else Pillow(Keywords.tag(shown[0]), onTap?.let { tap -> { tap(shown[0]) } }) { Slider(turns, n) }
        }
    }
}

/** The soft field a post's hashtag stands on. Without a tap there is no field, only the name. */
@Composable
private fun Pillow(name: String, onTap: (() -> Unit)?, content: @Composable () -> Unit) = Box(
    Modifier.widthIn(max = WIDEST + 18.dp).height(23.dp).clip(androidx.compose.foundation.shape.CircleShape).then(if (onTap != null) Modifier.background(Card2).padding(horizontal = 9.dp) else Modifier)
        .semantics(mergeDescendants = true) { if (onTap == null) contentDescription = name else { contentDescription = "About $name"; role = Role.Button; onClick { onTap(); true } } },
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

/** A tap opens the hashtag that was there when the finger came down; while a finger is on one they wait. A swipe scrolls the posts. */
private fun Modifier.tagTouch(moves: HomeMoves, shown: List<String>, open: (String) -> Unit): Modifier = composed {
    val onOpen by rememberUpdatedState(open)
    val names by rememberUpdatedState(shown)
    pointerInput(moves) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val there = names
            if (there.isEmpty()) return@awaitEachGesture
            moves.finger = true
            try {
                down.consume() // the post itself doesn't open
                val tag = there[(down.position.y * there.size / size.height).toInt().coerceIn(0, there.lastIndex)]
                waitForUpOrCancellation()?.let { it.consume(); onOpen(tag) }
            } finally { moves.finger = false }
        }
    }
}
