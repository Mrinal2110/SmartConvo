package app.smartconvo.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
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
 * Free/Premium (Console > Settings "Premium gate", round 1). Gate off: free for all. Gate on and not signed up with
 * dore: Home's feed shows, but taps on posts and the Community place ask for the dore sign-up (Premium sheet).
 * Home (communities source set) fills [gate], [signedUp] and [signUp]; builds without communities never turn it on.
 */
internal object PlanGate {
    var gate by mutableStateOf(false)
    var signedUp by mutableStateOf(false)
    val locked: Boolean get() = gate && !signedUp
    /** Set to show the sign-up sheet from anywhere (Nav shows it). */
    var ask by mutableStateOf(false)
    var signUp: (suspend (name: String, mobile: String, city: String) -> Unit)? = null
}

/**
 * The dock (round 1, Master 20 Dec): icons only, compact. The current place sits in a filled drop that stretches
 * toward the next icon while you swipe (its leading edge runs ahead, the trailing edge catches up) and snaps round
 * on landing; the current icon glows. On Home a hashtag filter pops into the centre pill as "#Tag ×" (tap clears).
 * A locked place (Premium gate) is dimmed with a small lock. Dragging along the dock moves between places like
 * swiping the page. Tapping dore while on dore puts the cursor in the message box.
 */
@Composable
internal fun Dock(places: List<String>, pager: PagerState, onSelect: (Int) -> Unit, locked: Int = -1, filterAt: Int = -1) {
    val reduce = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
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
                        if (reduce) pager.scrollToPage(target) else pager.animateScrollToPage(target)
                    }
                })
                .padding(5.dp),
        ) {
            val pill = Pill
            // The drop: from the pager's live position. Left and right edges ease differently, so it stretches mid-swipe.
            Box(Modifier.matchParentSize().drawBehind {
                val pos = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, places.lastIndex.toFloat())
                val i = pos.toInt().coerceAtMost(places.lastIndex - 1).coerceAtLeast(0)
                val t = if (places.size < 2) 0f else (pos - i).coerceIn(0f, 1f)
                val px = widths.map { with(density) { it.toPx() } }
                fun left(k: Int) = px.take(k).sum()
                val l0 = left(i); val l1 = left((i + 1).coerceAtMost(places.lastIndex))
                val r0 = l0 + px[i]; val r1 = l1 + px[(i + 1).coerceAtMost(places.lastIndex)]
                val easeIn = t * t; val easeOut = 1f - (1f - t) * (1f - t)
                val l = l0 + (l1 - l0) * easeIn
                val r = r0 + (r1 - r0) * easeOut
                val h = size.height
                // Mid-stretch the drop thins a little, like water pulled along.
                val squeeze = 4f * t * (1f - t) * h * 0.12f
                drawRoundRect(pill, androidx.compose.ui.geometry.Offset(l, squeeze / 2f),
                    androidx.compose.ui.geometry.Size(r - l, h - squeeze), androidx.compose.ui.geometry.CornerRadius(h / 2f))
            })
            Row(verticalAlignment = Alignment.CenterVertically) {
                places.forEachIndexed { i, name ->
                    val pos = pager.currentPage + pager.currentPageOffsetFraction
                    val near = (1f - kotlin.math.abs(pos - i)).coerceIn(0f, 1f) // 1 = the drop is on this icon
                    val isLocked = i == locked
                    val showFilter = i == filterAt && filter != null
                    val fg = androidx.compose.ui.graphics.lerp(Muted, OnPill, near)
                    Box(
                        Modifier.width(widths[i]).height(40.dp).clip(CircleShape)
                            .pressable(label = if (showFilter) "Clear the filter" else "Open $name") {
                                if (showFilter && pager.currentPage == i) DockFilter.tag = null else onSelect(i)
                            }
                            .semantics(mergeDescendants = true) { role = Role.Tab; selected = pager.targetPage == i; contentDescription = if (isLocked) "$name, Premium" else name },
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
                            Icon(painterResource(placeIcon(name)), null, Modifier.size(20.dp).alpha(if (isLocked) 0.45f else 1f), tint = fg)
                            if (isLocked) Icon(painterResource(app.smartconvo.R.drawable.nk_lock), null,
                                Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 4.dp).size(11.dp), tint = fg)
                        }
                    }
                }
            }
        }
    }
}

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
 * choices rise above it one after another over a soft veil (My Space: add a file, paste text, camera, follow a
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
                    .shadow(14.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.2f), spotColor = Color.Black.copy(alpha = 0.2f))
                    .clip(CircleShape).background(Pill)
                    .pressable(label = if (open) "Close" else "Add") { onOpen(!open) }
                    .semantics { role = Role.Button },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(app.smartconvo.R.drawable.nk_plus), null, Modifier.size(24.dp).graphicsLayer { rotationZ = turn }, tint = OnPill)
            }
        }
    }
}
