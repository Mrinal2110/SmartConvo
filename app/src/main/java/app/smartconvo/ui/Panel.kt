package app.smartconvo.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** How many panels are up: the page behind is blurred while there is one. */
internal object BehindPanel { var open by mutableIntStateOf(0) }

/** Whatever opens from the bottom (Bru, 22 Dec): one card style, and the page behind it goes blurry. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Panel(
    onDismissRequest: () -> Unit, sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor: Color = Card, contentColor: Color = TextHi, shape: Shape = SHEET_SHAPE, content: @Composable ColumnScope.() -> Unit,
) {
    DisposableEffect(Unit) { BehindPanel.open++; onDispose { BehindPanel.open-- } }
    ModalBottomSheet(onDismissRequest, sheetState = sheetState, containerColor = containerColor, contentColor = contentColor, shape = shape, content = content)
}

/** The page under a panel. Phones before Android 12 can't blur a live page, so there it only dims (the panel's own veil). */
@Composable
internal fun Modifier.behindPanel(): Modifier {
    val k by animateFloatAsState(if (BehindPanel.open > 0) 1f else 0f, tween(if (LocalReduceMotion.current) 0 else 220), label = "behind")
    return if (k == 0f) this else blur(14.dp * k)
}
