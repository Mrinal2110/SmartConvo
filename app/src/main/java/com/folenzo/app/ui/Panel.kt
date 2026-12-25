package com.folenzo.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** How many panels are up. */
internal object BehindPanel { var open by mutableIntStateOf(0); var menus by mutableIntStateOf(0) }

/** Whatever opens from the bottom (Bru, 22 Dec): one card style, and the page behind it goes dark. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Panel(
    onDismissRequest: () -> Unit, sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor: Color = Bg, contentColor: Color = TextHi, shape: Shape = SHEET_SHAPE, grip: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    DisposableEffect(Unit) { BehindPanel.open++; onDispose { BehindPanel.open-- } }
    ModalBottomSheet(onDismissRequest, Modifier.liftedPanel { runCatching { sheetState.requireOffset() }.getOrNull() }, sheetState = sheetState, containerColor = containerColor, contentColor = contentColor, shape = shape, scrimColor = VEIL,
        dragHandle = if (grip) { { Grip() } } else null, content = content)
}

/** The bar at the top of a panel that is pulled down to close it. */
@Composable
internal fun Grip(modifier: Modifier = Modifier) = Box(modifier.padding(top = 12.dp, bottom = 14.dp).size(100.dp, 6.dp).clip(RoundedCornerShape(3.dp)).background(if (Colors.p.dark) Tint else Card2))

/** The heading of a panel with no grip. */
@Composable
internal fun PanelTitle(text: String, modifier: Modifier = Modifier) =
    if (text.firstOrNull()?.isDigit() == true) Rolling(text, Type.panel, modifier.semantics { heading() }) // "4 comments"
    else Text(text, modifier.semantics { heading() }, style = Type.panel)

/** One of a panel's buttons: filled for the main one, a thin edge for the other. */
@Composable
internal fun PanelButton(text: String, main: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = Box(
    modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).background(if (main) Pill else Card).border(1.dp, if (main) Pill else Line, RoundedCornerShape(8.dp))
        .pressable(label = text, enabled = enabled, onClick = onClick).semantics { role = Role.Button },
    contentAlignment = Alignment.Center,
) { Text(text, fontSize = 14.ds, fontWeight = FontWeight.Medium, color = (if (main) OnPill else TextHi).copy(alpha = if (enabled) 1f else 0.5f)) }

/** "Are you sure?": a question, one line on what happens, then Cancel and [yes]. While [busy] it can't be closed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AskPanel(title: String, text: String, yes: String, busy: Boolean = false, error: String? = null, onClose: () -> Unit, onYes: () -> Unit) {
    val now by rememberUpdatedState(busy)
    Panel({ if (!busy) onClose() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !now }), grip = false) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 26.dp)) {
            PanelTitle(title)
            Text(error ?: text, fontSize = 14.ds, lineHeight = 20.ds, color = if (error != null) Danger else Muted, modifier = Modifier.padding(top = 7.dp, bottom = 18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PanelButton("Cancel", main = false, Modifier.weight(1f), enabled = !busy, onClick = onClose)
                PanelButton(yes, main = true, Modifier.weight(1f), enabled = !busy, onClick = onYes)
            }
        }
    }
}


/** The thin edge along the top of a panel. [top] is where the panel begins, null before it is placed. */
@Composable
internal fun Modifier.liftedPanel(a: Float = 1f, top: () -> Float?): Modifier {
    val line = Line
    return drawBehind {
        val y = top() ?: return@drawBehind
        val w = 1.dp.toPx() // drawn behind the panel, so only what stands out above it is seen
        drawRoundRect(line.copy(alpha = line.alpha * a), Offset(0f, y - w), Size(size.width, 60.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(14.dp.toPx() + w))
    }
}

/** What covers the page behind a panel. */
internal val VEIL = Color.Black.copy(alpha = 0.5f)
