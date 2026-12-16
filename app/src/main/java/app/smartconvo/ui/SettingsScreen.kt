package app.smartconvo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.BuildConfig
import app.smartconvo.communities.CommunitiesEntry
import kotlinx.coroutines.launch

/**
 * Profile and settings in one place: the account at the top, then how dore looks, talks and keeps files,
 * then usage, testing and the account actions. Every choice is saved as soon as it is made.
 */
@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmClear by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    var editingName by remember { mutableStateOf(false) }

    FullScreen {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack).semantics { contentDescription = "Back"; role = Role.Button }, contentAlignment = Alignment.Center) {
                    Icon(androidx.compose.ui.res.painterResource(app.smartconvo.R.drawable.nk_back), null, Modifier.size(22.dp), tint = TextHi)
                }
                Spacer(Modifier.width(12.dp))
                Text("Settings", style = Type.title.copy(fontSize = 22.sp))
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding().padding(bottom = 28.dp),
            ) {
                // Account
                val name = vm.displayName.ifEmpty { CommunitiesEntry.accountName.orEmpty() }
                val shell = LocalShell.current
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(24.dp)).background(Card)
                        .clickable { if (CommunitiesEntry.ENABLED) shell.onProfile() else editingName = true }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(name, 56.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name.ifEmpty { "Add your name" }, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = Serif, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        CommunitiesEntry.accountEmail?.let { Text(it, fontSize = 14.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        Text(CommunitiesEntry.accountKind + if (CommunitiesEntry.ENABLED) " · signed in" else "", fontSize = 13.sp, color = Muted)
                    }
                    Text(if (CommunitiesEntry.ENABLED) "Profile" else "Edit", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = GoldText)
                }

                // Kit 08 Account rows: profile (name and @handle) and the phone's notification settings for dore.
                Section("Account") {
                    Action("Profile, name and @handle", if (CommunitiesEntry.ENABLED) "Your shelf, bio and username" else "Your name in the greeting", TextHi) {
                        if (CommunitiesEntry.ENABLED) shell.onProfile() else editingName = true
                    }
                    Action("Notification settings", "New publications and replies from your communities", TextHi) {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                }

                Section("Answers and voice") {
                    Label("Voice speed", "%.2fx".format(vm.speechRate))
                    Slider(
                        value = vm.speechRate, onValueChange = { vm.updateSpeechRate((it * 20).toInt() / 20f) }, valueRange = 0.6f..1.6f,
                        colors = SliderDefaults.colors(thumbColor = Pill, activeTrackColor = Pill, inactiveTrackColor = Card2),
                    )
                    Spacer(Modifier.height(12.dp))
                    Label("dore's voice language")
                    Choices(listOf("en-IN" to "English", "hi-IN" to "हिन्दी", "te-IN" to "తెలుగు"), vm.voiceLanguage) { vm.updateVoiceLanguage(it) }
                    Text(
                        "dore speaks and listens in this language. The app's text follows your phone's language. " +
                            "If a language isn't on your phone yet, get its voice pack once (it then works offline).",
                        fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        "Get voice packs", color = GoldText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                        modifier = Modifier.padding(top = 6.dp).heightIn(min = 48.dp).clickable {
                            runCatching {
                                context.startActivity(android.content.Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                            }.onFailure { runCatching { context.startActivity(android.content.Intent("com.android.settings.TTS_SETTINGS").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                        }.semantics { role = Role.Button }.padding(vertical = 12.dp),
                    )
                    Toggle("Read answers aloud", "In chats too, not only in Talk to dore", vm.readAloud) { vm.updateReadAloud(it) }
                    Toggle("Show sources under answers", "The page and passage each answer came from", vm.showSources) { vm.updateShowSources(it) }
                }

                Section("Appearance") {
                    Label("Theme")
                    Choices(listOf("system" to "System", "light" to "Light", "dark" to "Dark"), vm.theme) { vm.updateTheme(it) }
                    Spacer(Modifier.height(14.dp))
                    Label("Text size", "${(vm.textScale * 100).toInt()}%")
                    Slider(
                        value = vm.textScale, onValueChange = { vm.updateTextScale((it * 20).toInt() / 20f) }, valueRange = 0.85f..1.3f,
                        colors = SliderDefaults.colors(thumbColor = Pill, activeTrackColor = Pill, inactiveTrackColor = Card2),
                    )
                    Text("Answers look like this.", fontSize = (16 * vm.textScale).sp, color = Muted)
                }

                Section("Your data") {
                    Label("Where files are kept")
                    Choices(listOf("phone" to "This phone only", "cloud" to "Phone and dore cloud"), vm.keepFiles ?: "") { vm.updateKeepFiles(it) }
                    Text(
                        if (vm.keepFiles == "cloud") "Cloud backup is not switched on in this version. Nothing is uploaded until it is, and you'll be asked first."
                        else "Files, chats and answers stay on this phone. Deleting the app deletes them.",
                        fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 8.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    if (vm.watchedFolders.isNotEmpty()) {
                        Label("Folders dore follows")
                        vm.watchedFolders.forEach { f ->
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(vm.folderLabel(f), fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Stop", color = Danger, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.clickable { vm.unwatchFolder(f) }.semantics { role = Role.Button }.padding(12.dp))
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    InfoLine("Storage", "${vm.documents.size} ${if (vm.documents.size == 1) "file" else "files"} · ${readable(vm.textBytes)} of text")
                    Action("Clear chat history", "Every chat is deleted; your files stay", Danger) { confirmClear = true }
                }

                if (CommunitiesEntry.ENABLED) Section("Usage") {
                    var shared by remember { mutableStateOf(CommunitiesEntry.usageShared) }
                    Toggle("Share anonymous usage stats", "Which screens are opened, never your files or questions", shared) { shared = it; CommunitiesEntry.shareUsage(it) }
                }

                Section("Testing") {
                    Toggle("Show what dore read", "Adds the text dore read to each document's menu, to check its reading", vm.showWhatDoreRead) { vm.updateShowWhatDoreRead(it) }
                }

                Section("About") {
                    InfoLine("Version", "dore ${BuildConfig.VERSION_NAME}")
                    InfoLine("Answers", "Read on this phone. Every answer is checked against the page before it's shown.")
                }

                if (CommunitiesEntry.ENABLED) Section("Sign out or delete") {
                    Action("Sign out", "Your files stay on this phone for when you sign in again", TextHi) { scope.launch { CommunitiesEntry.signOut(context) } }
                    Action("Delete account and all data", "Your account and what it holds on dore's servers, and this account's files and chats on this phone", Danger) { confirmDelete = true }
                }
            }
        }
    }

    if (editingName) TextPrompt("Your name", "Shown in your greeting and on what you publish", vm.displayName.ifEmpty { CommunitiesEntry.accountName.orEmpty() }, "Save", onDismiss = { editingName = false }) {
        if (it.isBlank()) "Enter a name" else { vm.updateDisplayName(it); editingName = false; null }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false }, containerColor = Card,
        title = { Text("Clear all chats?") }, text = { Text("Every conversation is deleted from this phone. Your files stay.", color = Muted) },
        confirmButton = { TextButton(onClick = { vm.clearAllChats(); confirmClear = false }) { Text("Clear", color = Danger) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Keep", color = TextHi) } },
    )
    if (confirmDelete) AlertDialog(
        onDismissRequest = { if (!deleting) confirmDelete = false }, containerColor = Card,
        title = { Text("Delete your account?") },
        text = {
            Text(
                deleteError ?: "This deletes your dore account and everything it holds on dore's servers: your profile, communities you own, " +
                    "what you published, follows and reports, and this account's files and chats on this phone. It can't be undone.",
                color = if (deleteError != null) Danger else Muted,
            )
        },
        confirmButton = {
            TextButton(enabled = !deleting, onClick = {
                deleting = true; deleteError = null
                scope.launch {
                    runCatching { CommunitiesEntry.deleteAccount(context) { vm.wipeThisAccount() } }
                        .onSuccess { confirmDelete = false }
                        .onFailure { deleteError = "Couldn't delete the account: ${it.message ?: "try again"}. Sign out and in again, then retry." }
                    deleting = false
                }
            }) { Text(if (deleting) "Deleting…" else "Delete forever", color = Danger) }
        },
        dismissButton = { TextButton(enabled = !deleting, onClick = { confirmDelete = false }) { Text("Keep account", color = TextHi) } },
    )
}

private fun readable(bytes: Long): String = when {
    bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0)
    bytes >= 1_000 -> "${bytes / 1_000} KB"
    else -> "$bytes bytes"
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted, letterSpacing = 1.sp, modifier = Modifier.padding(start = 6.dp, top = 24.dp, bottom = 8.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Card).padding(16.dp), content = content)
}

@Composable
private fun Label(text: String, value: String? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (value != null) Text(value, fontSize = 14.sp, color = Muted)
    }
}

/** Two or three equal choices in one row; none is filled until chosen. */
@Composable
internal fun Choices(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (key, label) ->
            val on = key == selected
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(if (on) Tint else Card2)
                    .then(if (on) Modifier.border(1.dp, GoldText.copy(alpha = 0.35f), RoundedCornerShape(14.dp)) else Modifier)
                    .clickable { onPick(key) }.semantics { role = Role.RadioButton; contentDescription = label + if (on) ", selected" else "" }
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (on) GoldText else TextHi, maxLines = 2) }
        }
    }
}

@Composable
private fun Toggle(title: String, subtitle: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = Muted)
        }
        Spacer(Modifier.width(12.dp))
        Switch(on, onChange, colors = SwitchDefaults.colors(checkedTrackColor = Pill, checkedThumbColor = OnPill, uncheckedTrackColor = Card2, uncheckedBorderColor = Line))
    }
}

@Composable
private fun InfoLine(title: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(value, fontSize = 14.sp, color = Muted)
    }
}

@Composable
private fun Action(title: String, subtitle: String?, color: Color, onClick: () -> Unit) {
    HorizontalDivider(color = Line.copy(alpha = 0.6f), thickness = 0.5.dp)
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).semantics { role = Role.Button }.padding(vertical = 12.dp)) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = color)
        if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = Muted)
    }
}
