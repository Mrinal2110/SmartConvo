package app.smartconvo.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import kotlinx.coroutines.delay
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.launch

/** What the tab bar holds besides the places. Home sets the hashtag; the bar or Home clears it. */
internal object DockFilter {
    var tag by mutableStateOf<String?>(null)
    /** Home's list of hashtags is open over the page, so the dock and the + step aside. */
    var covered by mutableStateOf(false)
    /** Home is on screen with the bar, so a bookmark can say its word there. */
    var onHome = false
    /** Home is the place that is open, not only kept ready beside another one. */
    var front by mutableStateOf(true)
    /** A bookmark's word: true "Added", false "Removed". The number tells two in a row apart. */
    var word by mutableStateOf<Pair<Int, Boolean>?>(null)
        private set
    private var words = 0
    fun say(added: Boolean) { word = ++words to added }
    fun quiet() { word = null }
    /** Home's own icon was tapped while Home was open: to the newest post, or back to the one being read. */
    var homeTaps by mutableIntStateOf(0)
}

/** Starts at once and lands softly, with no bounce: the one speed of the tab bar and Home's posts. */
internal val Settle = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)

private const val WORD_MS = 2_400L
private const val STRETCH_MS = 360
private val SLOT = 44.dp
private val SLOT_GAP = 6.dp
/** The bar: a circle of the same size as the + with 4 dp around it. */
internal val DOCK_HIGH = 52.dp

/**
 * How far the bar and the + stay from the bottom of the screen: as near as they can (Mrinal, 23 Dec). Just over the
 * gesture line, or just over Android's three buttons where a phone has them, so neither is tapped by mistake.
 */
@Composable
internal fun dockFoot(): androidx.compose.ui.unit.Dp {
    val bars = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val buttons = WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding() > 0.dp // 0 with the gesture line
    return if (buttons) bars + 4.dp else (bars - 8.dp).coerceAtLeast(if (bars > 0.dp) 14.dp else 8.dp)
}

/** What one slot of the bar shows. */
private sealed interface Held {
    data object Place : Held
    data class Tag(val tag: String) : Held
    data class Word(val added: Boolean) : Held
}

/**
 * The tab bar: icons only. The current place sits in a drop of water that flows to the next icon as the page moves.
 * One place in it stretches to hold a hashtag ("#Art ×", a tap clears it) or a bookmark's word, then comes back. The bar
 * itself is always there at its full size.
 * Dragging along it moves between places like swiping the page.
 */
@Composable
internal fun Dock(places: List<String>, pager: PagerState, onSelect: (Int) -> Unit, filterAt: Int = -1) {
    val reduce = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val drag = rememberDraggableState { pager.dispatchRawDelta(-it * 2.4f) }
    val filter = DockFilter.tag
    val word = DockFilter.word

    LaunchedEffect(word) { if (word != null) { delay(WORD_MS); DockFilter.quiet() } }

    // The slot of the bookmark's word: the hashtag's own slot while one is open, else the first.
    val wordAt = if (word == null) -1 else if (filter != null) filterAt else 0
    fun held(i: Int): Held = when {
        i == wordAt && word != null -> Held.Word(word.second)
        i == filterAt && filter != null -> Held.Tag(filter)
        else -> Held.Place
    }
    val measure = rememberTextMeasurer()
    val density = LocalDensity.current
    fun wide(text: String) = with(density) { measure.measure(text, TextStyle(fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 13.ds), maxLines = 1).size.width.toDp() + 1.dp }
    val wants = places.indices.map { i ->
        when (val h = held(i)) {
            is Held.Tag -> wide(Keywords.tag(h.tag)).coerceAtMost(149.dp) + 52.dp
            is Held.Word -> wide("Removed") + 58.dp // the same for both words, so the bar never changes size between them
            Held.Place -> SLOT
        }
    }
    val widths = wants.map { want -> animateDpAsState(want, if (reduce) snap() else tween(STRETCH_MS, easing = Settle), label = "slot").value }

    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = dockFoot()).height(DOCK_HIGH), contentAlignment = Alignment.Center) {
        // A long hashtag makes the bar wide: it then moves left a little, so it never touches the +.
        val all = wants.fold(8.dp + SLOT_GAP * places.lastIndex) { a, w -> a + w }
        val nudge by animateDpAsState((all / 2 - maxWidth / 2 + 76.dp).coerceAtLeast(0.dp), if (reduce) snap() else tween(STRETCH_MS, easing = Settle), label = "nudge")
        Box(
            Modifier.offset { androidx.compose.ui.unit.IntOffset(-nudge.roundToPx(), 0) }.height(DOCK_HIGH)
                .soft(CircleShape, high = true)
                .clip(CircleShape).background(Card).border(1.dp, Line, CircleShape)
                .draggable(drag, Orientation.Horizontal, onDragStopped = { v ->
                    scope.launch {
                        val target = when {
                            v < -600f -> pager.currentPage + 1; v > 600f -> pager.currentPage - 1
                            else -> (pager.currentPage + pager.currentPageOffsetFraction).let { Math.round(it) }
                        }.coerceIn(0, places.lastIndex)
                        if (reduce) pager.scrollToPage(target) else pager.animateScrollToPage(target, animationSpec = DropFlow)
                    }
                })
                .padding(4.dp),
        ) {
            val pill = Pill
            // The drop, from the pager's live position (DockDrop.kt), then one soft settle where it lands.
            val squash = remember { Animatable(0f) }
            val at by remember { derivedStateOf {
                val pos = pager.currentPage + pager.currentPageOffsetFraction
                if (abs(pos - pager.targetPage) < 0.03f) pager.targetPage else -1
            } }
            var landed by remember { mutableIntStateOf(pager.currentPage) }
            LaunchedEffect(at, reduce) {
                if (at < 0 || at == landed) return@LaunchedEffect
                landed = at
                if (!reduce) squash.animateTo(0f, spring(1f, 320f), initialVelocity = 5.5f)
            }
            val path = remember { androidx.compose.ui.graphics.Path() }
            Box(Modifier.matchParentSize().drawBehind {
                val pos = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, places.lastIndex.toFloat())
                val i = pos.toInt().coerceAtMost(places.lastIndex - 1).coerceAtLeast(0)
                val px = widths.map { it.toPx() }
                fun slotAt(k: Int): ClosedFloatingPointRange<Float> = (px.take(k).sum() + k * SLOT_GAP.toPx()).let { it..(it + px[k]) }
                path.waterDrop(slotAt(i), slotAt((i + 1).coerceAtMost(places.lastIndex)), pos - i, size.height, squash.value)
                drawPath(path, pill)
            })
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SLOT_GAP)) {
                places.forEachIndexed { i, name ->
                    val pos = pager.currentPage + pager.currentPageOffsetFraction
                    val near = (1f - abs(pos - i)).coerceIn(0f, 1f) // 1 = the drop is on this icon
                    val h = held(i)
                    val fg = androidx.compose.ui.graphics.lerp(Muted, OnPill, near)
                    val clears = h is Held.Tag && pager.currentPage == i
                    Box(
                        Modifier.width(widths[i]).fillMaxHeight().clip(CircleShape)
                            .pressable(label = if (clears) "Clear the filter" else "Open $name") { if (clears) DockFilter.tag = null else onSelect(i) }
                            .semantics(mergeDescendants = true) { role = Role.Tab; selected = pager.targetPage == i; contentDescription = name },
                        contentAlignment = Alignment.Center,
                    ) {
                        // The old content fades out and the new one fades in at its full size; only the bar around it moves.
                        AnimatedContent(
                            h, contentAlignment = Alignment.Center, label = "held",
                            transitionSpec = {
                                if (reduce) (EnterTransition.None togetherWith ExitTransition.None).using(null)
                                else (fadeIn(tween(200, 70)) togetherWith fadeOut(tween(130))).using(null)
                            },
                        ) { what ->
                            Row(Modifier.wrapContentWidth(unbounded = true), verticalAlignment = Alignment.CenterVertically) {
                                when (what) {
                                    is Held.Tag -> {
                                        BarText(Keywords.tag(what.tag), fg, Modifier.widthIn(max = 149.dp))
                                        Icon(painterResource(app.smartconvo.R.drawable.nk_close), null, Modifier.padding(start = 8.dp).size(14.dp), tint = fg)
                                    }
                                    is Held.Word -> {
                                        val ink = if (near > 0.5f) OnPill else TextHi
                                        Icon(painterResource(if (what.added) app.smartconvo.R.drawable.nk_save_on else app.smartconvo.R.drawable.nk_save), null, Modifier.size(19.dp), tint = ink)
                                        BarText(if (what.added) "Added" else "Removed", ink, Modifier.padding(start = 7.dp).semantics { liveRegion = LiveRegionMode.Polite })
                                    }
                                    Held.Place -> Icon(painterResource(placeIcon(name)), null, Modifier.size(20.dp), tint = fg)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BarText(text: String, color: Color, modifier: Modifier = Modifier) = Text(
    text, modifier, color = color, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 13.ds, maxLines = 1, softWrap = false,
    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
)

/** How a place slides in: long enough to see the drop flow, and it ends softly. */
internal val DropFlow = tween<Float>(460, easing = androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 0.15f, 1f))

private fun placeIcon(name: String): Int = when (name) {
    "My Space" -> app.smartconvo.R.drawable.nk_stack
    "Communities", "Community" -> app.smartconvo.R.drawable.nk_people
    else -> app.smartconvo.R.drawable.nk_wave
}

/** While the library opens: the launch artwork on black, with its glancing eyes (kit launch art). */
@Composable
internal fun LaunchHold(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(LaunchBlack), contentAlignment = Alignment.Center) {
        LaunchMark(Modifier.width(220.dp))
    }
}

/** One choice in the round + button's menu. */
internal class AddAction(val icon: Int, val label: String, val run: () -> Unit)

/**
 * The round + at the bottom right, beside the dock (Bru, 19 Dec), on My Space and Home; it shrinks away in Community ([shown]). Tap it and its
 * choices open above it in one card (My Space: add a file, code, link a folder; Home and Community: a new post, article
 * or code pin); tap anywhere else, the ✕ or Back to close. Draw it last in a
 * full-screen Box so a tap anywhere closes it.
 */
@Composable
internal fun AddButton(open: Boolean, onOpen: (Boolean) -> Unit, actions: List<AddAction>, shown: Boolean = true) {
    val reduce = LocalReduceMotion.current
    val only = actions.singleOrNull() // one thing to add: the + does it at once
    androidx.activity.compose.BackHandler(open) { onOpen(false) }
    Box(Modifier.fillMaxSize()) {
        androidx.compose.animation.AnimatedVisibility(
            open, Modifier.fillMaxSize(),
            enter = androidx.compose.animation.fadeIn(tween(if (reduce) 0 else 160)),
            exit = androidx.compose.animation.fadeOut(tween(if (reduce) 0 else 140)),
        ) {
            Box(
                Modifier.fillMaxSize()
                    .clickable(interactionSource = null, indication = null, onClickLabel = "Close") { onOpen(false) },
            )
        }
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = dockFoot() + (DOCK_HIGH - SLOT) / 2),
            horizontalAlignment = Alignment.End,
        ) {
            // One white card, as in the design: it grows out of the +.
            androidx.compose.animation.AnimatedVisibility(
                open,
                enter = androidx.compose.animation.fadeIn(tween(if (reduce) 0 else 140)) + androidx.compose.animation.scaleIn(
                    tween(if (reduce) 0 else 200, easing = Motion.Ui), 0.9f, androidx.compose.ui.graphics.TransformOrigin(1f, 1f)),
                exit = androidx.compose.animation.fadeOut(tween(if (reduce) 0 else 100)),
            ) {
                Column(
                    Modifier.padding(bottom = 12.dp).width(206.dp).soft(RoundedCornerShape(18.dp), high = true)
                        .clip(RoundedCornerShape(18.dp)).background(Card).padding(6.dp),
                ) {
                    actions.forEach { a ->
                        Row(
                            Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp))
                                .pressable(label = a.label) { onOpen(false); a.run() }.semantics { role = Role.Button }.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(painterResource(a.icon), null, Modifier.size(20.dp), tint = TextHi)
                            Spacer(Modifier.width(11.dp))
                            Text(a.label, fontSize = 14.ds, fontWeight = FontWeight.Medium, color = TextHi, maxLines = 1)
                        }
                    }
                }
            }
            val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 45f else 0f, tween(if (reduce) 0 else 220, easing = Motion.Ui), label = "plus")
            val here by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0f, tween(if (reduce) 0 else 280, easing = Motion.Ui), label = "here")
            if (here > 0f) Box(
                Modifier.size(44.dp).graphicsLayer { rotationZ = turn; alpha = here; scaleX = 0.4f + 0.6f * here; scaleY = scaleX }
                    .soft(CircleShape, high = true)
                    .clip(CircleShape).background(Pill)
                    .pressable(enabled = shown, label = only?.label ?: if (open) "Close" else "Add") { if (only != null) only.run() else onOpen(!open) }
                    .semantics { role = Role.Button },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(app.smartconvo.R.drawable.nk_plus), null, Modifier.size(20.dp), tint = OnPill)
            }
        }
    }
}
