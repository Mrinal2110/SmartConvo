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

/**
 * The Morning Glacier dock (Prototypes/studio.js, studio.css): a floating surface pill with a hairline edge and a
 * soft shadow over full-screen places. Each place is an icon; the chosen one widens on the accent pill and shows
 * its name (dore shows its icon only). The accent pill slides between places with the swipe. Dragging along the dock
 * moves between places like swiping the page. Tapping dore while on dore puts the cursor in the message box.
 */
@Composable
internal fun Dock(places: List<String>, pager: PagerState, onSelect: (Int) -> Unit) {
    val reduce = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val drag = rememberDraggableState { pager.dispatchRawDelta(-it * 2.4f) }
    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 72.dp, end = 72.dp, bottom = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.fillMaxWidth().height(50.dp)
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
            verticalAlignment = Alignment.CenterVertically,
        ) {
            places.forEachIndexed { i, name ->
                val on = i == pager.targetPage
                val weight by androidx.compose.animation.core.animateFloatAsState(if (on) 2f else 1f, if (reduce) snap() else tween(320, easing = Motion.Ui), label = "dock")
                val bg by animateColorAsState(if (on) Pill else Color.Transparent, tween(if (reduce) 0 else 240), label = "dockBg")
                val fg = if (on) OnPill else Muted
                Row(
                    Modifier.weight(weight).height(40.dp).clip(CircleShape).background(bg)
                        .pressable(label = "Open $name") { onSelect(i) }
                        .semantics(mergeDescendants = true) { role = Role.Tab; selected = on; contentDescription = name },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(placeIcon(name)), null, Modifier.size(20.dp), tint = fg)
                    // Home (dore) shows its icon only: the logo is already in the top bar (Bru, 0.9.6).
                    if (on && weight > 1.6f && placeIcon(name) != app.smartconvo.R.drawable.nk_wave) {
                        Spacer(Modifier.width(8.dp))
                        Text(name, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = fg, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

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
