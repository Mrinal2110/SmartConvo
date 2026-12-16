package app.smartconvo.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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

/** The dock's own colours, the same in both themes: an ink pill, the chosen place on ivory with an amber icon. */
private val DockInk get() = if (Colors.p.dark) Color(0xFF20222B) else Color(0xFF25232B)
private val DockIvory = Color(0xFFFAF7F1)
private val DockAmber = Color(0xFF8B4A10)

/**
 * Bru's Dock (Dock.html, Swipe.png): a floating pill over full-screen places, with page dots above it. Each place
 * is an icon; the chosen one widens on an ivory pill and shows its name. Dragging along the dock moves between
 * places like swiping the page. Tapping dore while on dore puts the cursor in the message box.
 */
@Composable
internal fun Dock(places: List<String>, pager: PagerState, onSelect: (Int) -> Unit) {
    val reduce = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val drag = rememberDraggableState { pager.dispatchRawDelta(-it * 2.4f) }
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Page dots: the current one stretches into a short amber bar, following the swipe.
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 10.dp).semantics { contentDescription = "Page ${pager.currentPage + 1} of ${places.size}" }) {
            places.indices.forEach { i ->
                val near = (1f - abs(pager.currentPage + pager.currentPageOffsetFraction - i)).coerceIn(0f, 1f)
                Box(
                    Modifier.height(5.dp).width((5 + 11 * near).dp).clip(CircleShape)
                        .background(if (near > 0.5f) GoldText else Muted.copy(alpha = 0.45f)),
                )
            }
        }
        Row(
            Modifier.shadow(18.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f))
                .clip(CircleShape).background(DockInk)
                .then(if (Colors.p.dark) Modifier.border(0.5.dp, Line, CircleShape) else Modifier)
                .draggable(drag, Orientation.Horizontal, onDragStopped = { v ->
                    scope.launch {
                        val target = when {
                            v < -600f -> pager.currentPage + 1; v > 600f -> pager.currentPage - 1
                            else -> (pager.currentPage + pager.currentPageOffsetFraction).let { Math.round(it) }
                        }.coerceIn(0, places.lastIndex)
                        if (reduce) pager.scrollToPage(target) else pager.animateScrollToPage(target)
                    }
                })
                .padding(7.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            places.forEachIndexed { i, name ->
                val on = i == pager.targetPage
                val width by animateDpAsState(if (on) (64 + name.length * 8).dp else 48.dp, if (reduce) snap() else tween(320, easing = Motion.Ui), label = "dock")
                val bg by animateColorAsState(if (on) DockIvory else Color.Transparent, tween(if (reduce) 0 else 260), label = "dockBg")
                Row(
                    Modifier.width(width).height(48.dp).clip(CircleShape).background(bg)
                        .pressable(label = "Open $name") { onSelect(i) }
                        .semantics(mergeDescendants = true) { role = Role.Tab; selected = on; contentDescription = name },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(placeIcon(name)), null, Modifier.size(22.dp), tint = if (on) DockAmber else DockIvory.copy(alpha = 0.78f))
                    if (on && width > 70.dp) {
                        Spacer(Modifier.width(8.dp))
                        Text(name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF25232B), maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

private fun placeIcon(name: String): Int = when (name) {
    "My Space" -> app.smartconvo.R.drawable.nk_grid
    "Communities", "Community" -> app.smartconvo.R.drawable.nk_people
    else -> app.smartconvo.R.drawable.nk_spark
}

/** While the library opens: the launch artwork on black, with its glancing eyes (kit launch art). */
@Composable
internal fun LaunchHold(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(LaunchBlack), contentAlignment = Alignment.Center) {
        LaunchMark(Modifier.width(220.dp))
    }
}
