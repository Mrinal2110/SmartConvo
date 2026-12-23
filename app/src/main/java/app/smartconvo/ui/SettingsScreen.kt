package app.smartconvo.ui

import androidx.compose.foundation.layout.widthIn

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
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel, onLegal: (String) -> Unit = {}, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmClear by remember { mutableStateOf(false) }
    var pickingKeywords by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    var editingName by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<String?>(null) }
    var choosingVoice by remember { mutableStateOf(false) }
    var editingSay by remember { mutableStateOf(false) }
    val shell = LocalShell.current
    // Morning Glacier 08: the account row above the groups; each group a white card of short rows with the value
    // and a chevron on the right; overlines in the accent. Rows with a value open a short list to choose from.
    FullScreen {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            KitTop("Settings", onBack, edge = 0.dp)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).navigationBarsPadding().padding(bottom = 28.dp),
            ) {
                val name = vm.displayName.ifEmpty { CommunitiesEntry.accountName.orEmpty() }
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(18.dp))
                        .clickable { if (CommunitiesEntry.ENABLED) shell.onProfile() else editingName = true }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(42.dp).clip(CircleShape).background(Tint), contentAlignment = Alignment.Center) {
                        Icon(androidx.compose.ui.res.painterResource(app.smartconvo.R.drawable.nk_person), null, Modifier.size(21.dp), tint = Pill)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name.ifEmpty { "Add your name" }, fontSize = 17.sp, fontWeight = FontWeight.Bold, fontFamily = Serif, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(CommunitiesEntry.accountKind + if (CommunitiesEntry.ENABLED) " · signed in" else "", fontSize = 14.sp, color = Muted, maxLines = 1)
                    }
                    Chevron()
                }

                Section("Look") {
                    SetRow("Theme", THEMES.firstOrNull { it.first == vm.theme }?.second ?: "System") { picking = "theme" }
                    SetRow("Text size", SIZES.minByOrNull { kotlin.math.abs(it.first - vm.textScale) }?.second ?: "Default") { picking = "size" }
                }

                Section("Voice") {
                    SetRow("Language", VOICES.firstOrNull { it.first == vm.voiceLanguage }?.second ?: "English") { picking = "voice" }
                    SetRow("Speed", app.smartconvo.voice.ReadAloud.speedLabel(vm.speechRate)) { picking = "speed" }
                    SetRow("Reading voice", vm.voiceName?.let { voiceLabel(it) } ?: "Best offline voice") { choosingVoice = true }
                    SetRow("Say it like this", if (vm.pronunciations.isEmpty()) "None" else "${vm.pronunciations.size}") { editingSay = true }
                }

                if (CommunitiesEntry.ENABLED) Section("Home") {
                    // Keywords live on the phone; Home also has them behind its # button.
                    SetRow("Hashtags", if (vm.keywords.isEmpty()) "None yet" else "${vm.keywords.size} of ${Keywords.MAX}") { pickingKeywords = true }
                    SetRow("Welcome guide", "Show again") { vm.replayWelcome() }
                    var alerts by remember { mutableStateOf(CommunitiesEntry.notifications) }
                    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}
                    SwitchRow("Notifications", "Answers, comments and new posts. Activity in the app keeps every line either way.", alerts) {
                        alerts = it; CommunitiesEntry.setNotifications(it)
                        if (it && android.os.Build.VERSION.SDK_INT >= 33) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                    SetRow("Phone settings for notifications", if (androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()) "On" else "Off") {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                }

                Section("Data") {
                    // 0.9.3 keeps files on the phone only: a statement, not a choice.
                    SetRow("Your files", "Never leave this phone", chevron = false) {}
                    vm.watchedFolders.forEach { f -> SetRow("Follows " + vm.folderLabel(f), "Stop", valueColor = Danger, chevron = false) { vm.unwatchFolder(f) } }
                    SetRow("Storage", "${vm.documents.size} ${if (vm.documents.size == 1) "file" else "files"} · ${readable(vm.textBytes)}", chevron = false) {}
                    // Only for people whose earlier version answered questions and saved them here.
                    if (vm.oldChats) SetRow("Delete old chats", chevron = false) { confirmClear = true }
                    if (CommunitiesEntry.ENABLED) {
                        var shared by remember { mutableStateOf(CommunitiesEntry.usageShared) }
                        SwitchRow("Share anonymous usage stats", "Which features you use and your file types. Never your files or what is in them. Kept one year.", shared) { shared = it; CommunitiesEntry.shareUsage(it) }
                    }
                }

                if (CommunitiesEntry.ENABLED) Section("Account") {
                    SetRow("Sign out") { scope.launch { CommunitiesEntry.signOut(context) } }
                    SetRow("Delete account") { confirmDelete = true }
                }

                CommunitiesEntry.StaffConsoleRow()

                Section("Testing") {
                    SwitchRow("What dore read", "Shows what was found in a file at the top of its text view", vm.showWhatDoreRead) { vm.updateShowWhatDoreRead(it) }
                    CommunitiesEntry.UpdateRow()
                }

                if (CommunitiesEntry.ENABLED) Section("Policies") {
                    SetRow("Privacy policy") { onLegal("privacy") }
                    SetRow("Terms") { onLegal("terms") }
                }

                Section("About") {
                    SetRow("Version", "dore beta ${BuildConfig.VERSION_NAME}" +
                        if (BuildConfig.BUILD_NUMBER > 0) " · build ${BuildConfig.BUILD_NUMBER}" else "", chevron = false) {}
                }
            }
        }
    }

    picking?.let { what ->
        val (title, options, current) = when (what) {
            "voice" -> Triple("Voice language", VOICES, vm.voiceLanguage)
            "speed" -> Triple("Speaking speed", SPEEDS.map { "%.2f".format(it) to app.smartconvo.voice.ReadAloud.speedLabel(it) }, "%.2f".format(vm.speechRate))
            "theme" -> Triple("Theme", THEMES, vm.theme)
            "size" -> Triple("Text size", SIZES.map { "%.2f".format(it.first) to it.second }, "%.2f".format(SIZES.minByOrNull { kotlin.math.abs(it.first - vm.textScale) }?.first ?: 1f))
            else -> Triple("", emptyList<Pair<String, String>>(), "")
        }
        AlertDialog(
            onDismissRequest = { picking = null }, containerColor = Card,
            title = { Text(title) },
            text = {
                Column {
                    options.forEach { (key, label) ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable {
                                when (what) {
                                    "voice" -> vm.updateVoiceLanguage(key)
                                    "speed" -> vm.updateSpeechRate(key.toFloat())
                                    "theme" -> vm.updateTheme(key)
                                    "size" -> vm.updateTextScale(key.toFloat())
                                    else -> {}
                                }
                                picking = null
                            }.semantics { role = Role.RadioButton }.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.RadioButton(key == current, null, colors = androidx.compose.material3.RadioButtonDefaults.colors(selectedColor = Pill))
                            Spacer(Modifier.width(10.dp))
                            Text(label, fontSize = 16.sp)
                        }
                    }
                    when (what) {
                        "voice" -> Text(
                            "Get voice packs", color = Pill, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                            modifier = Modifier.padding(top = 6.dp).clickable {
                                runCatching {
                                    context.startActivity(android.content.Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure { runCatching { context.startActivity(android.content.Intent("com.android.settings.TTS_SETTINGS").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                            }.padding(8.dp),
                        )
                        "size" -> Text("Text looks like this.", fontSize = (16 * vm.textScale).sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = null }) { Text("Done", color = Pill) } },
        )
    }
    if (choosingVoice) VoicePicker(vm) { choosingVoice = false }
    if (editingSay) SayItLikeThis(vm) { editingSay = false }
    if (editingName) TextPrompt("Your name", "Shown in your greeting and on what you upload", vm.displayName.ifEmpty { CommunitiesEntry.accountName.orEmpty() }, "Save", onDismiss = { editingName = false }) {
        if (it.isBlank()) "Enter a name" else { vm.updateDisplayName(it); editingName = false; null }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false }, containerColor = Card,
        title = { Text("Delete old chats?") }, text = { Text("Questions and answers saved by an earlier version are deleted from this phone. Your files stay.", color = Muted) },
        confirmButton = { TextButton(onClick = { vm.deleteOldChats(); confirmClear = false }) { Text("Delete", color = Danger) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Keep", color = TextHi) } },
    )
    if (confirmDelete) AlertDialog(
        onDismissRequest = { if (!deleting) confirmDelete = false }, containerColor = Card,
        title = { Text("Delete your account?") },
        text = {
            Text(
                deleteError ?: "This deletes your dore account and everything it holds on dore's servers: your profile, communities you own, " +
                    "what you published, follows and reports, and this account's files on this phone. It can't be undone.",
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
    if (pickingKeywords) app.smartconvo.ui.Panel(
        onDismissRequest = { pickingKeywords = false },
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
    ) { KeywordPicker(vm.keywords, Modifier.padding(horizontal = 20.dp), onDone = { vm.updateKeywords(it); pickingKeywords = false }) }
}

private fun readable(bytes: Long): String = when {
    bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0)
    bytes >= 1_000 -> "${bytes / 1_000} KB"
    else -> "$bytes bytes"
}

private val VOICES = listOf("en-IN" to "English", "hi-IN" to "हिन्दी", "te-IN" to "తెలుగు")
private val SPEEDS = app.smartconvo.voice.ReadAloud.SPEEDS
private val THEMES = listOf("system" to "System", "light" to "Light", "dark" to "Dark")
private val SIZES = listOf(0.9f to "Small", 1.0f to "Default", 1.15f to "Large", 1.3f to "Larger")

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Overline(title)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(18.dp)).padding(horizontal = 18.dp),
    ) {
        content()
    }
}

@Composable
private fun Chevron() = Icon(androidx.compose.ui.res.painterResource(app.smartconvo.R.drawable.nk_next), null, Modifier.size(16.dp), tint = TextHi)

/** Every settings row (plain or switch) shares one height and padding so the left edges and dividers line up (handoff 19 Dec). */
private val ROW_MIN = 56.dp // the switch's 48 dp touch area + padding, so plain rows match switch rows
private val ROW_PAD = 4.dp

/** One settings row: the label, then its value and a chevron. A hairline separates rows. */
@Composable
private fun SetRow(title: String, value: String? = null, color: Color = TextHi, valueColor: Color = Muted, chevron: Boolean = true, onClick: () -> Unit) {
    Column {
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth().heightIn(min = ROW_MIN).clickable(onClick = onClick).semantics { role = Role.Button }.padding(vertical = ROW_PAD),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, fontFamily = Serif, color = color, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            // A long value shortens with … instead of pushing the row out (handoff 19 Dec).
            if (value != null) Text(value, fontSize = 14.sp, color = valueColor, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.widthIn(max = 170.dp).padding(start = 10.dp, end = 8.dp))
            if (chevron) Chevron()
        }
        HorizontalDivider(color = Line.copy(alpha = 0.6f), thickness = 0.5.dp)
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    Column {
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth().heightIn(min = ROW_MIN).clickable { onChange(!on) }.padding(vertical = ROW_PAD),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, fontFamily = Serif, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = Muted)
            }
            Spacer(Modifier.width(12.dp))
            Switch(on, onChange, colors = switchColors())
        }
        HorizontalDivider(color = Line.copy(alpha = 0.6f), thickness = 0.5.dp)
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

/** "en-in-x-ene-local" → "Voice ENE (India)": installed voice names are system ids, so show something readable. */
private fun voiceLabel(name: String): String {
    val parts = name.split('-')
    val region = parts.getOrNull(1)?.uppercase()?.let { java.util.Locale("", it).displayCountry }?.takeIf { it.isNotBlank() }
    val id = parts.getOrNull(3)?.uppercase() ?: name
    return "Voice $id" + (region?.let { " ($it)" } ?: "")
}

/**
 * Reading voice: every installed voice for dore's language, marked offline or online, with a sample to
 * hear before choosing (dore's take on a voice library; only the phone's own voices, nothing downloaded by dore).
 */
@Composable
private fun VoicePicker(vm: AppViewModel, onDone: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var voices by remember { mutableStateOf<List<android.speech.tts.Voice>?>(null) }
    val tts = remember {
        var holder: android.speech.tts.TextToSpeech? = null
        holder = android.speech.tts.TextToSpeech(context.applicationContext) { status ->
            val t = holder ?: return@TextToSpeech
            if (status == android.speech.tts.TextToSpeech.SUCCESS) {
                val lang = java.util.Locale.forLanguageTag(vm.voiceLanguage).language
                voices = runCatching { t.voices.orEmpty().filter { it.locale.language == lang && !it.features.orEmpty().contains("notInstalled") } }
                    .getOrDefault(emptyList()).sortedWith(compareBy<android.speech.tts.Voice> { it.isNetworkConnectionRequired }.thenByDescending { it.quality }.thenBy { it.name })
            } else voices = emptyList()
        }
        holder
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { tts.stop(); tts.shutdown() } }
    AlertDialog(
        onDismissRequest = onDone, containerColor = Card,
        title = { Text("Reading voice") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text("Used for Listen and read-along. Offline voices work without the internet.", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(bottom = 8.dp))
                val list = voices
                when {
                    list == null -> Text("Looking for voices…", color = Muted)
                    list.isEmpty() -> Text("No voice for this language is installed. Use Get voice packs under Language.", color = Muted)
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable { vm.updateVoiceName(null) }.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.RadioButton(vm.voiceName == null, null, colors = androidx.compose.material3.RadioButtonDefaults.colors(selectedColor = Pill))
                    Spacer(Modifier.width(10.dp))
                    Text("Best offline voice (dore picks)", fontSize = 16.sp)
                }
                list.orEmpty().forEach { v ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).clickable { vm.updateVoiceName(v.name) }.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(vm.voiceName == v.name, null, colors = androidx.compose.material3.RadioButtonDefaults.colors(selectedColor = Pill))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(voiceLabel(v.name), fontSize = 16.sp)
                            Text(if (v.isNetworkConnectionRequired) "Needs internet" else "Offline", fontSize = 12.sp, color = if (v.isNetworkConnectionRequired) Muted else Ok)
                        }
                        TextButton(onClick = {
                            runCatching { tts.voice = v; tts.setSpeechRate(vm.speechRate); tts.speak("This is how dore will read your files.", android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "sample") }
                        }) { Text("Hear", color = Pill) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Done", color = Pill) } },
    )
}

/** Say it like this: words the voice should say differently, whole words only ("GST" → "G S T", "Arvind" → "Ar-vind"). */
@Composable
private fun SayItLikeThis(vm: AppViewModel, onDone: () -> Unit) {
    val rows = remember { androidx.compose.runtime.mutableStateListOf<Pair<String, String>>().apply { addAll(vm.pronunciations.toList()); add("" to "") } }
    AlertDialog(
        onDismissRequest = onDone, containerColor = Card,
        title = { Text("Say it like this") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text("For names, short forms and terms the voice gets wrong. Used when dore reads aloud.", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(bottom = 8.dp))
                rows.forEachIndexed { i, (word, say) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.OutlinedTextField(word, { rows[i] = it.take(40) to rows[i].second; if (i == rows.lastIndex && it.isNotBlank()) rows.add("" to "") }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Word") })
                        Text("→", Modifier.padding(horizontal = 6.dp), color = Muted)
                        androidx.compose.material3.OutlinedTextField(say, { rows[i] = rows[i].first to it.take(60) }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Say") })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.updatePronunciations(rows.filter { it.first.isNotBlank() && it.second.isNotBlank() }.toMap()); onDone() }) { Text("Save", color = Pill) } },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel", color = TextHi) } },
    )
}

/** One text box in a dialog. [onSave] returns an error to show, or null when done. */
@Composable
private fun TextPrompt(title: String, hint: String?, initial: String, action: String, onDismiss: () -> Unit, onSave: (String) -> String?) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Card,
        title = { Text(title) },
        text = {
            Column {
                hint?.let { Text(it, fontSize = 13.sp, color = Muted, modifier = Modifier.padding(bottom = 8.dp)) }
                androidx.compose.material3.OutlinedTextField(text, { text = it.take(80); error = null }, singleLine = true, isError = error != null)
                error?.let { Text(it, color = Danger, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
            }
        },
        confirmButton = { TextButton(onClick = { error = onSave(text) }) { Text(action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
