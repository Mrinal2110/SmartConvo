package app.dore.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A clickable with Windows manners: hand cursor and a soft hover fill (hover timing from the tokens). */
@Composable
fun Modifier.hoverClick(enabled: Boolean = true, shape: RoundedCornerShape = RoundedCornerShape(10.dp), onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val fill by animateColorAsState(if (hovered && enabled) P.card2 else Color.Transparent, tween(Motion.hover, easing = Motion.Ui), label = "hover")
    return this.clip(shape).background(fill).hoverable(source)
        .pointerHoverIcon(PointerIcon.Hand).clickable(source, indication = null, enabled = enabled, onClick = onClick)
}

/** The ink pill: one main action per view. */
@Composable
fun PillButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(if (enabled) P.pill else P.card2)
            .pointerHoverIcon(PointerIcon.Hand).clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) { Text(text, color = if (enabled) P.onPill else P.muted, fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp) }
}

@Composable
fun QuietButton(text: String, color: Color = P.textHi, onClick: () -> Unit) {
    Box(Modifier.hoverClick(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(text, color = color, fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp)
    }
}

@Composable
fun Overline(text: String, modifier: Modifier = Modifier) =
    Text(text.uppercase(), style = Type.overline, color = P.muted, modifier = modifier)

/** A single-line text field in the hairline style. */
@Composable
fun LineField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, singleLine: Boolean = true) {
    Box(
        modifier.clip(RoundedCornerShape(10.dp)).background(P.card).border(1.dp, P.line, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (value.isEmpty()) Text(placeholder, color = P.muted, style = Type.body)
        BasicTextField(
            value, onChange, singleLine = singleLine, textStyle = Type.body.copy(color = P.textHi),
            cursorBrush = SolidColor(P.textHi), modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** A small dialog asking for one line of text (nickname, stack name). [check] returns a problem or null. */
@Composable
fun TextPrompt(
    title: String, label: String, initial: String, confirm: String,
    check: (String) -> String? = { null }, help: String? = null,
    onDismiss: () -> Unit, onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val problem = check(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = P.bg,
        title = { Text(title, style = Type.title, color = P.textHi) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                help?.let { Text(it, style = Type.body, color = P.muted) }
                LineField(text, { text = it }, label, Modifier.fillMaxWidth())
                problem?.let { Text(it, color = P.danger, fontSize = 13.sp, fontFamily = Sans) }
            }
        },
        confirmButton = { PillButton(confirm, enabled = problem == null) { onConfirm(text.trim()) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel", color = P.textHi, fontFamily = Sans) } },
    )
}

@Composable
fun Hairline(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(P.line))

@Composable
fun Chip(text: String, selected: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(if (selected) P.pill else P.card)
            .border(1.dp, if (selected) P.pill else P.line, RoundedCornerShape(50))
            .pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = if (selected) P.onPill else P.textHi, fontFamily = Sans, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}
