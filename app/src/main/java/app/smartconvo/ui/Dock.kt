package app.smartconvo.ui

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.shadow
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
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlinx.coroutines.launch

/** Home's hashtag filter (round 1): shown as "#Tag ×" in the dock's centre pill. Home sets it; the pill or Home clears it. */
internal object DockFilter { var tag by mutableStateOf<String?>(null) }

/**
 * The dock (round 1, Master 20 Dec): icons only, compact. The current place sits in a drop of water that
 * flows to the next icon as the page moves, and wobbles softly where it lands (Bru, 22 Dec); the current icon glows. On Home a hashtag filter pops into the centre pill as "#Tag ×" (tap clears).
 * Dragging along the dock moves between places like
 * swiping the page. Tapping dore while on dore puts the cursor in the message box.
 */
@Composable
internal fun Dock(places: List<String>, pager: PagerState, onSelect: (Int) -> Unit, filterAt: Int = -1) {
    val reduce = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val drag = rememberDraggableState { pager.dispatchRawDelta(-it * 2.4f) }
    val filter = DockFilter.tag
    // Each slot is 52 dp; the filtered Home slot widens to hold "#Tag ×".
    val slot = 52.dp
    val widths = places.indices.map { i ->
        val want = if (i == filterAt && filter != null) (slot + (filter.length.coerceAtMost(14) * 7.5f + 30f).dp) else slot
        animateDpAsState(want, if (reduce) snap() else androidx.compose.animation.core.spring(0.62f, 380f), label = "slot$i").value
    }
    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.height(50.dp)
                .shadow(14.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.14f), spotColor = Color.Black.copy(alpha = 0.14f))
                .clip(CircleShape).background(Card).border(1.dp, Line.copy(alpha = 0.6f), CircleShape)
                .draggable(drag, Orientation.Horizontal, onDragStopped = { v ->
                    scope.launch {
                        val target = when {
                            v < -600f -> pager.currentPage + 1; v > 600f -> pager.currentPage - 1
                            else -> (pager.currentPage + pager.currentPageOffsetFraction).let { Math.round(it) }
                        }.coerceIn(0, places.lastIndex)
                        if (reduce) pager.scrollToPage(target) else pager.animateScrollToPage(target, animationSpec = DropFlow)
                    }
                })
                .padding(5.dp),
        ) {
            val pill = Pill
            // The drop, from the pager's live position (DockDrop.kt), then a soft wobble where it lands.
            val wobble = remember { Animatable(0f) }
            // Where it has as good as landed (-1 on the way): the wobble starts as the water arrives, not after a pause.
            val at by remember { derivedStateOf {
                val pos = pager.currentPage + pager.currentPageOffsetFraction
                if (abs(pos - pager.targetPage) < 0.03f) pager.targetPage else -1
            } }
            var landed by remember { mutableIntStateOf(pager.currentPage) }
            LaunchedEffect(at, reduce) {
                if (at < 0 || at == landed) return@LaunchedEffect
                landed = at
                if (!reduce) wobble.animateTo(0f, spring(0.28f, 320f), initialVelocity = 5.5f)
            }
            val path = remember { androidx.compose.ui.graphics.Path() }
            Box(Modifier.matchParentSize().drawBehind {
                val pos = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, places.lastIndex.toFloat())
                val i = pos.toInt().coerceAtMost(places.lastIndex - 1).coerceAtLeast(0)
                val px = widths.map { it.toPx() }
                fun slotAt(k: Int): ClosedFloatingPointRange<Float> = px.take(k).sum().let { it..(it + px[k]) }
                path.waterDrop(slotAt(i), slotAt((i + 1).coerceAtMost(places.lastIndex)), pos - i, size.height, wobble.value)
                // A soft edge around the water, the water, and light falling on it from above.
                for (w in 3 downTo 1) drawPath(path, pill.copy(alpha = 0.05f), style = androidx.compose.ui.graphics.drawscope.Stroke((w * 2.5f).dp.toPx()))
                drawPath(path, pill)
                drawPath(path, androidx.compose.ui.graphics.Brush.verticalGradient(0f to OnPill.copy(alpha = 0.16f), 0.55f to Color.Transparent))
            })
            Row(verticalAlignment = Alignment.CenterVertically) {
                places.forEachIndexed { i, name ->
                    val pos = pager.currentPage + pager.currentPageOffsetFraction
                    val near = (1f - kotlin.math.abs(pos - i)).coerceIn(0f, 1f) // 1 = the drop is on this icon
                    val showFilter = i == filterAt && filter != null
                    val fg = androidx.compose.ui.graphics.lerp(Muted, OnPill, near)
                    Box(
                        Modifier.width(widths[i]).height(40.dp).clip(CircleShape)
                            .pressable(label = if (showFilter) "Clear the filter" else "Open $name") {
                                if (showFilter && pager.currentPage == i) DockFilter.tag = null else onSelect(i)
                            }
                            .semantics(mergeDescendants = true) { role = Role.Tab; selected = pager.targetPage == i; contentDescription = name },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (showFilter) Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("#" + filter, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = fg, maxLines = 1, softWrap = false,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 110.dp))
                            Text("  ×", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = fg)
                        } else Box(contentAlignment = Alignment.Center) {
                            // The glow (LED) behind the current icon: soft, no colour of its own.
                            if (near > 0.01f && !reduce) Box(Modifier.size(34.dp).graphicsLayer { alpha = near }.drawBehind {
                                drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(OnPillGlow, Color.Transparent)), radius = size.minDimension / 2f)
                            })
                            Icon(painterResource(placeIcon(name)), null, Modifier.size(20.dp).graphicsLayer { val k = 0.94f + 0.1f * near; scaleX = k; scaleY = k }, tint = fg)
                        }
                    }
                }
            }
        }
    }
}

/** How a place slides in: long enough to see the drop flow, and it ends softly. */
internal val DropFlow = tween<Float>(460, easing = androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 0.15f, 1f))

/** The glow colour under the current dock icon: the pill's ink, faint. */
private val OnPillGlow: Color get() = OnPill.copy(alpha = 0.35f)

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
 * The round + at the bottom right, beside the dock (Bru, 19 Dec), on My Space and Community. Tap it and its
 * choices rise above it one after another over a soft veil (My Space: add a file, paste text, follow a
 * folder; Community: upload a file, create a community); tap the veil, the ✕ or Back to close. Draw it last in a
 * full-screen Box so the veil covers the page.
 */
@Composable
internal fun AddButton(open: Boolean, onOpen: (Boolean) -> Unit, actions: List<AddAction>) {
    val reduce = LocalReduceMotion.current
    androidx.activity.compose.BackHandler(open) { onOpen(false) }
    Box(Modifier.fillMaxSize()) {
        androidx.compose.animation.AnimatedVisibility(
            open, Modifier.fillMaxSize(),
            enter = androidx.compose.animation.fadeIn(tween(if (reduce) 0 else 160)),
            exit = androidx.compose.animation.fadeOut(tween(if (reduce) 0 else 140)),
        ) {
            Box(
                Modifier.fillMaxSize().background(Bg.copy(alpha = 0.72f))
                    .clickable(interactionSource = null, indication = null, onClickLabel = "Close") { onOpen(false) },
            )
        }
        Column(
            Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 12.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.End,
        ) {
            actions.forEachIndexed { i, a ->
                // The one nearest the + comes first; each next one a little later.
                val delay = if (reduce) 0 else (actions.lastIndex - i) * 35
                androidx.compose.animation.AnimatedVisibility(
                    open,
                    enter = androidx.compose.animation.fadeIn(tween(if (reduce) 0 else 160, delay)) +
                        androidx.compose.animation.slideInVertically(tween(if (reduce) 0 else 220, delay, Motion.Ui)) { it / 2 },
                    exit = androidx.compose.animation.fadeOut(tween(if (reduce) 0 else 100)),
                ) {
                    Row(
                        Modifier.padding(bottom = 10.dp).height(46.dp)
                            .shadow(8.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.14f), spotColor = Color.Black.copy(alpha = 0.14f))
                            .clip(CircleShape).background(Card).border(1.dp, Line.copy(alpha = 0.6f), CircleShape)
                            .pressable(label = a.label) { onOpen(false); a.run() }
                            .padding(start = 14.dp, end = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painterResource(a.icon), null, Modifier.size(20.dp), tint = TextHi)
                        Spacer(Modifier.width(10.dp))
                        Text(a.label, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextHi, maxLines = 1)
                    }
                }
            }
            val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 45f else 0f, tween(if (reduce) 0 else 220, easing = Motion.Ui), label = "plus")
            Box(
                Modifier.size(50.dp)
                    .shadow(14.dp, RoundedCornerShape(16.dp), ambientColor = Color.Black.copy(alpha = 0.2f), spotColor = Color.Black.copy(alpha = 0.2f))
                    .clip(RoundedCornerShape(16.dp)).background(Pill)
                    .pressable(label = if (open) "Close" else "Add") { onOpen(!open) }
                    .semantics { role = Role.Button },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(app.smartconvo.R.drawable.nk_plus), null, Modifier.size(24.dp).graphicsLayer { rotationZ = turn }, tint = OnPill)
            }
        }
    }
}
