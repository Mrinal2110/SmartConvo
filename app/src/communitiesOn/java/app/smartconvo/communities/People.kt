package app.smartconvo.communities

import app.smartconvo.ui.ds
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.smartconvo.ui.Card2
import app.smartconvo.ui.Muted
import app.smartconvo.ui.OnPill
import app.smartconvo.ui.Pill
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.pressable

/** A person in what search finds: name and @username, and Subscribe. [action] null: it is yourself. */
@Composable
internal fun PersonRow(x: Person, action: String?, primary: Boolean, onOpen: () -> Unit, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).pressable(label = "Open ${x.name}'s page", onClick = onOpen)) {
            Text(x.name, fontWeight = FontWeight.SemiBold, fontSize = 14.ds, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("@${x.username}", fontSize = 12.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (action != null) SmallButton(action, primary, onAction)
    }
}

@Composable
internal fun SmallButton(label: String, primary: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(38.dp).clip(RoundedCornerShape(12.dp)).background(if (primary) Pill else Card2)
            .pressable(label = label, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 12.ds, fontWeight = FontWeight.SemiBold, color = if (primary) OnPill else TextHi, maxLines = 1) }
}
