package com.folenzo.app.communities

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.OnPill
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.faced
import com.folenzo.app.ui.pressable

/** A person in what search finds: name and @username, and Subscribe. [action] null: it is yourself. */
@Composable
internal fun PersonRow(x: Person, action: String?, primary: Boolean, onOpen: () -> Unit, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).pressable(label = "Open ${x.name}'s page", onClick = onOpen)) {
            Text(x.name, fontWeight = FontWeight.SemiBold, fontSize = 14.ds, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Under 10, the number stays with the person themselves.
            Text("@${x.username}" + if (x.followers >= PUBLIC_FROM) " · ${count(x.followers, "subscriber").replaceFirst("${x.followers}", number(x.followers.toLong()))}" else "", fontSize = 12.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (action != null) SmallButton(action, primary, onAction)
    }
}

@Composable
internal fun SmallButton(label: String, primary: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(38.dp).faced(primary)
            .pressable(label = label, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 13.ds, fontWeight = FontWeight.Medium, color = if (primary) OnPill else TextHi, maxLines = 1) }
}
