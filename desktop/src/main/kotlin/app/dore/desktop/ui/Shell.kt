package app.dore.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dore.desktop.AppState
import app.dore.desktop.auth.Session

enum class Place(val label: String) { SPACE("My Space"), DORE("dore") }

/**
 * The window's layout: a left rail with the wordmark and the two places of this version (My Space and dore;
 * Community comes later), and the page on the right. Android's bottom bar, adapted to a wide window.
 */
@Composable
fun Shell(
    state: AppState, session: Session?, place: Place, onPlace: (Place) -> Unit,
    onAddFiles: () -> Unit, onPaste: () -> Unit, onSignOut: () -> Unit,
) {
    var settings by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxSize().background(P.bg)) {
        Column(Modifier.width(220.dp).fillMaxHeight().background(P.bar).padding(horizontal = 14.dp, vertical = 18.dp)) {
            Text("dore", style = Type.wordmark, color = P.textHi, modifier = Modifier.padding(start = 10.dp, bottom = 22.dp))
            RailItem(Icons.Outlined.Home, "My Space", place == Place.SPACE) { onPlace(Place.SPACE) }
            RailItem(Icons.Outlined.Search, "Ask dore", place == Place.DORE) { onPlace(Place.DORE) }
            Spacer(Modifier.weight(1f))
            RailItem(Icons.Outlined.Settings, "Settings", false) { settings = true }
            session?.let {
                Text(
                    it.displayName.ifBlank { it.email }, color = P.muted, fontFamily = Sans, fontSize = 12.sp, maxLines = 1,
                    modifier = Modifier.padding(start = 12.dp, top = 8.dp),
                )
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(P.line))
        Box(Modifier.weight(1f).fillMaxHeight()) {
            when (place) {
                Place.SPACE -> MySpaceScreen(state, onAddFiles, onPaste) { onPlace(Place.DORE) }
                Place.DORE -> AskScreen(state, onAddFiles)
            }
        }
    }
    if (settings) SettingsDialog(state, session, onSignOut) { settings = false }
}

@Composable
private fun RailItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(10.dp)).background(if (selected) P.card2 else P.bar)
            .hoverClick(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (selected) P.textHi else P.muted, modifier = Modifier.size(18.dp))
        Text(label, color = P.textHi, fontFamily = Sans, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.padding(start = 12.dp).weight(1f))
        // Gold marks the current place: the one small jewel on the screen.
        if (selected) Box(Modifier.size(6.dp).clip(CircleShape).background(P.gold))
    }
}

@Composable
private fun SettingsDialog(state: AppState, session: Session?, onSignOut: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose, containerColor = P.bg,
        title = { Text("Settings", style = Type.title, color = P.textHi) },
        text = {
            Column(Modifier.widthIn(min = 380.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ToggleRow("Dark theme", "Light is the default.", state.dark) { state.updateDark(it) }
                ToggleRow(
                    "Share usage stats",
                    "Off unless you turn it on. Sends counts only, such as \"a file was added\" or \"a question was answered\". Never your files, questions, answers or file names.",
                    state.shareUsage,
                ) { state.updateShareUsage(it) }
                session?.let {
                    Column {
                        Overline("Account")
                        Text(it.email, color = P.textHi, style = Type.body, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                Text("dore beta ${System.getProperty("dore.version") ?: "dev"} for Windows", color = P.muted, fontFamily = Sans, fontSize = 12.sp)
            }
        },
        confirmButton = { PillButton("Done", onClick = onClose) },
        dismissButton = { if (session != null) QuietButton("Sign out", color = P.danger) { onClose(); onSignOut() } },
    )
}

@Composable
private fun ToggleRow(title: String, body: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, color = P.textHi, fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 15.sp)
            Text(body, color = P.muted, fontFamily = Sans, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Switch(
            on, onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = P.pill, checkedThumbColor = P.onPill, uncheckedTrackColor = P.card2, uncheckedBorderColor = P.line),
        )
    }
}

/** Sign-in at start: required in this beta, as on Android. Opens Google's page in the default browser. */
@Composable
fun SignInScreen(configured: Boolean, busy: Boolean, error: String?, onSignIn: () -> Unit) {
    Box(Modifier.fillMaxSize().background(P.bg), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("dore", style = Type.wordmark.copy(fontSize = 56.sp, lineHeight = 64.sp), color = P.textHi)
            Text("Answers from your own files, on this PC.", color = P.muted, style = Type.body)
            Spacer(Modifier.size(10.dp))
            when {
                !configured -> Text("Sign-in isn't set up in this build.", color = P.danger, style = Type.body)
                busy -> Text("Finish signing in in your browser…", color = P.muted, style = Type.body)
                else -> PillButton("Continue with Google", onClick = onSignIn)
            }
            error?.let { Text(it, color = P.danger, style = Type.body) }
            Text(
                "Your files stay on this PC, encrypted. Signing in only identifies you to dore.",
                color = P.muted, fontFamily = Sans, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 18.dp),
            )
        }
    }
}

/** Paste text as a new file. */
@Composable
fun PasteDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = P.bg,
        title = { Text("Paste text", style = Type.title, color = P.textHi) },
        text = {
            Column(Modifier.widthIn(min = 460.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LineField(name, { name = it }, "Name (optional)", Modifier.fillMaxWidth())
                LineField(text, { text = it }, "Paste or type the text", Modifier.fillMaxWidth().size(width = 460.dp, height = 220.dp), singleLine = false)
            }
        },
        confirmButton = { PillButton("Add to My Space", enabled = text.isNotBlank()) { onSave(name, text) } },
        dismissButton = { QuietButton("Cancel", onClick = onDismiss) },
    )
}
