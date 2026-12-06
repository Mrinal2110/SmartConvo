package app.smartconvo.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.smartconvo.companion.LinkState

/** Top bar button: shows whether the companion is connected and opens its sheet. */
@Composable
fun CompanionButton(vm: AppViewModel, onClick: () -> Unit) {
    val ui by vm.companion.ui.collectAsState()
    val (icon, label, tint) = when (ui.state) {
        LinkState.CONNECTED -> Triple(Icons.Default.BluetoothConnected, "Companion connected", Color(0xFF2E7D6B))
        LinkState.NOT_PAIRED -> Triple(Icons.Default.Bluetooth, "Pair a voice companion", Color.Unspecified)
        else -> Triple(Icons.Default.BluetoothDisabled, "Companion not connected", Color.Gray)
    }
    IconButton(onClick = onClick) { Icon(icon, label, tint = tint) }
}

/** Shown on the Ask screen after a live companion link drops: the phone's microphone still works. */
@Composable
fun CompanionLostBanner(vm: AppViewModel) {
    val ui by vm.companion.ui.collectAsState()
    if (!ui.lostLink) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Companion disconnected. Use the phone's microphone or type; it reconnects by itself.",
            Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Color(0xFFB26A00),
        )
        TextButton(onClick = vm.companion::dismissLostLink) { Text("OK") }
    }
}

@Composable
fun CompanionSheet(vm: AppViewModel) {
    val c = vm.companion
    val ui by c.ui.collectAsState()
    val afterPermission = remember { mutableStateOf<() -> Unit>({}) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (c.hasPermissions()) afterPermission.value()
        else c.explainPermissions()
    }
    fun withPermissions(action: () -> Unit) {
        if (c.hasPermissions()) action() else { afterPermission.value = action; permissions.launch(c.requiredPermissions()) }
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Text("Voice companion", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Ask out loud on the SmartConvo device. This phone still does all the work, offline: it hears the question, " +
                "finds the answer in your documents and speaks it back through the device. Sources stay here on the Ask screen.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(16.dp))

        val status = when (ui.state) {
            LinkState.NOT_PAIRED -> "No companion paired"
            LinkState.SEARCHING -> "Searching…"
            LinkState.PAIRING -> "Pairing with ${ui.deviceName ?: "companion"}…"
            LinkState.CONNECTING -> "Connecting to ${ui.deviceName ?: "companion"}…"
            LinkState.CONNECTED -> "Connected to ${ui.deviceName ?: "companion"}"
            LinkState.DISCONNECTED -> "${ui.deviceName ?: "Companion"} is not connected"
        }
        Text(status, style = MaterialTheme.typography.titleMedium, color = if (ui.state == LinkState.CONNECTED) Color(0xFF2E7D6B) else Color.Unspecified)
        ui.firmware?.takeIf { ui.state == LinkState.CONNECTED }?.let { Text("Firmware $it", style = MaterialTheme.typography.bodySmall, color = Color.Gray) }
        if (ui.state in setOf(LinkState.SEARCHING, LinkState.PAIRING, LinkState.CONNECTING)) {
            Spacer(Modifier.height(8.dp)); LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        ui.message?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (!c.transcriptionSupported) {
            Spacer(Modifier.height(8.dp))
            Text(
                if (Build.VERSION.SDK_INT < 33) "This phone runs Android ${Build.VERSION.RELEASE}. Understanding questions from the companion needs Android 13 or newer; answers to questions asked on the phone still work."
                else "Speech recognition isn't available on this phone, so questions spoken on the companion can't be understood yet.",
                style = MaterialTheme.typography.bodySmall, color = Color(0xFFB26A00),
            )
        }
        Spacer(Modifier.height(16.dp))

        if (ui.state == LinkState.SEARCHING || ui.found.isNotEmpty() && (ui.state == LinkState.NOT_PAIRED || ui.state == LinkState.DISCONNECTED)) {
            if (ui.found.isEmpty()) Text("Turn the companion on and tap its screen to allow pairing.", style = MaterialTheme.typography.bodySmall)
            ui.found.forEach { f ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { c.pair(f) }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Bluetooth, null)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(f.name, fontWeight = FontWeight.Medium)
                            Text("Tap to pair · signal ${f.rssi} dBm", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        Row {
            when (ui.state) {
                LinkState.NOT_PAIRED -> Button(onClick = { withPermissions(c::search) }) { Text("Pair a companion") }
                LinkState.DISCONNECTED -> {
                    Button(onClick = { withPermissions { c.connect() } }) { Text("Connect") }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { withPermissions(c::search) }) { Text("Pair a different one") }
                }
                else -> Unit
            }
        }
        if (ui.state == LinkState.CONNECTED || ui.state == LinkState.DISCONNECTED || ui.state == LinkState.CONNECTING) {
            Spacer(Modifier.height(16.dp)); HorizontalDivider(); Spacer(Modifier.height(8.dp))
            TextButton(onClick = c::forget) { Text("Forget this companion", color = MaterialTheme.colorScheme.error) }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "How to ask: hold the button on the device, speak, release. Tap while it speaks to stop it. Pairing uses a code shown on the device; the link is encrypted and audio is never stored.",
            style = MaterialTheme.typography.bodySmall, color = Color.Gray,
        )
    }
}
