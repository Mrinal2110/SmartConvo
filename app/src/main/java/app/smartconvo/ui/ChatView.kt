package app.smartconvo.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Chat view (0.9.5 experiment): one row that opens in place, never a page inside a page. Two checkboxes and Done.
 * - Spotlight: the page behind a single PDF's chat.
 * - Where it came from: page, paragraph and lines under each answer. Locked on while Spotlight is off, so an
 *   answer's source is never hidden.
 * Shown in Settings and in a file chat's menu.
 */
@Composable
internal fun ChatViewSetting(vm: AppViewModel, startOpen: Boolean = false, onSaved: () -> Unit = {}) {
    var open by remember { mutableStateOf(startOpen) }
    var spot by remember(open) { mutableStateOf(vm.spotlight) }
    var where by remember(open) { mutableStateOf(vm.showWherePref) }
    var saved by remember { mutableStateOf(false) }
    val summary = (if (vm.spotlight) "Spotlight on" else "Spotlight off") + " · " + (if (vm.showWhere) "where shown" else "where hidden")
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Card).border(1.dp, Line, shape).animateContentSize()) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.semantics { role = Role.Button; stateDescription = if (open) "Open" else "Closed" }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Chat view", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextHi)
                Text((if (saved) "Saved · " else "") + summary, fontSize = 13.sp, color = Muted)
            }
            Icon(painterResource(app.smartconvo.R.drawable.nk_next), null, Modifier.size(18.dp).rotate(if (open) 90f else 0f), tint = Muted)
        }
        if (open) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
            CheckLine(
                "Spotlight", "The page sits behind a single PDF's chat, with the answer's passage lit. Other files show page, paragraph and line instead.",
                checked = spot, enabled = true,
            ) { spot = it }
            CheckLine(
                "Where it came from, under each answer",
                if (spot) "Page, paragraph and line, under each answer." else "Stays on while Spotlight is off, so you can always see where an answer came from.",
                checked = where || !spot, enabled = spot,
            ) { where = it }
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp)).background(Pill)
                    .clickable { vm.updateSpotlight(spot); vm.updateShowWhere(where); saved = true; open = false; onSaved() }
                    .semantics { role = Role.Button },
                contentAlignment = Alignment.Center,
            ) { Text("Done", color = OnPill, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
        }
    }
}

@Composable
private fun CheckLine(title: String, detail: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().graphicsLayer { alpha = if (enabled) 1f else 0.55f }
            .clickable(enabled = enabled) { onChange(!checked) }
            .semantics { role = Role.Checkbox; stateDescription = if (checked) "Checked" else "Not checked" }
            .padding(vertical = 10.dp),
    ) {
        Box(
            Modifier.size(22.dp).clip(RoundedCornerShape(7.dp)).background(if (checked) TextHi else androidx.compose.ui.graphics.Color.Transparent)
                .border(1.5.dp, if (checked) TextHi else Muted, RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) { if (checked) Icon(Icons.Default.Check, null, Modifier.size(15.dp), tint = Bg) }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextHi)
            Text(detail, fontSize = 13.sp, color = Muted, lineHeight = 18.sp)
        }
    }
}
