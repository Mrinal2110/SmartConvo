package app.smartconvo.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** How many panels are up: the page behind is blurred while there is one. */
internal object BehindPanel { var open by mutableIntStateOf(0) }

/** Whatever opens from the bottom (Bru, 22 Dec): one card style, and the page behind it goes blurry. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Panel(
    onDismissRequest: () -> Unit, sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor: Color = Card, contentColor: Color = TextHi, shape: Shape = SHEET_SHAPE, grip: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    DisposableEffect(Unit) { BehindPanel.open++; onDispose { BehindPanel.open-- } }
    ModalBottomSheet(onDismissRequest, Modifier.liftedPanel { runCatching { sheetState.requireOffset() }.getOrNull() }, sheetState = sheetState, containerColor = containerColor, contentColor = contentColor, shape = shape, scrimColor = VEIL,
        dragHandle = if (grip) { { BottomSheetDefaults.DragHandle() } } else null, content = content)
}

/** The heading of a panel with no grip. */
@Composable
internal fun PanelTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, style = Type.title.copy(fontSize = 17.ds, lineHeight = 25.ds, letterSpacing = 0.sp))

/** One of a panel's buttons: black for the main one, gray for the other. */
@Composable
internal fun PanelButton(text: String, main: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = Box(
    modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).background(if (main) Pill else Card2)
        .pressable(label = text, enabled = enabled, onClick = onClick).semantics { role = Role.Button },
    contentAlignment = Alignment.Center,
) { Text(text, fontSize = 14.ds, fontWeight = FontWeight.SemiBold, color = (if (main) OnPill else TextHi).copy(alpha = if (enabled) 1f else 0.5f)) }

/** "Are you sure?": a question, one line on what happens, then Cancel and [yes]. While [busy] it can't be closed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AskPanel(title: String, text: String, yes: String, busy: Boolean = false, error: String? = null, onClose: () -> Unit, onYes: () -> Unit) {
    val now by rememberUpdatedState(busy)
    Panel({ if (!busy) onClose() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !now }), grip = false) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 26.dp)) {
            PanelTitle(title)
            Text(error ?: text, fontSize = 14.ds, lineHeight = 20.5.ds, color = if (error != null) Danger else Muted, modifier = Modifier.padding(top = 7.dp, bottom = 18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PanelButton("Cancel", main = false, Modifier.weight(1f), enabled = !busy, onClick = onClose)
                PanelButton(yes, main = true, Modifier.weight(1f), enabled = !busy, onClick = onYes)
            }
        }
    }
}


/** The shadow above a panel, which keeps its edge clear on the light veil. [top] is where the panel begins, null before it is placed. */
internal fun Modifier.liftedPanel(a: Float = 1f, top: () -> Float?): Modifier = drawBehind {
    val y = top() ?: return@drawBehind
    val from = y - 44.dp.toPx(); val to = y + 24.dp.toPx() // under the round corners too
    drawRect(
        Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color.Black.copy(alpha = 0.03f * a), 0.65f to Color.Black.copy(alpha = 0.11f * a), 1f to Color.Black.copy(alpha = 0.2f * a), startY = from, endY = to),
        Offset(0f, from), Size(size.width, to - from),
    )
}

/** The light veil over the page behind a panel: the page's own colour, thicker on phones that can't blur. */
internal val VEIL: Color @Composable get() = Bg.copy(alpha = if (android.os.Build.VERSION.SDK_INT >= 31) 0.52f else 0.82f)

/** The page under a panel. Phones before Android 12 can't blur a live page, so there it only dims (the panel's own veil). */
@Composable
internal fun Modifier.behindPanel(): Modifier {
    val k by animateFloatAsState(if (BehindPanel.open > 0) 1f else 0f, tween(if (LocalReduceMotion.current) 0 else 220), label = "behind")
    return if (k == 0f) this else blur(18.dp * k)
}
