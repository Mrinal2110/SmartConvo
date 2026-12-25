package com.folenzo.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folenzo.app.BuildConfig
import com.folenzo.app.communities.CommunitiesEntry
import kotlinx.coroutines.launch

/**
 * Profile and settings in one place: the account at the top, then how folenzo looks and keeps files,
 * then usage, testing and the account actions. Every choice is saved as soon as it is made.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel, onLegal: (String) -> Unit = {}, onHashtags: () -> Unit = {}, onAnalytics: () -> Unit = {}, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmOut by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    var editingName by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<String?>(null) }
    var aboutFiles by remember { mutableStateOf(false) }
    val shell = LocalShell.current
    // Morning Glacier 08: the account row above the groups; each group a white card of short rows with the value
    // and a chevron on the right; overlines in the accent. Rows with a value open a short list to choose from.
    FullScreen {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            KitTop("Settings", onBack, edge = 0.dp)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).navigationBarsPadding().padding(bottom = 28.dp),
            ) {
                val name = vm.displayName.ifEmpty { CommunitiesEntry.accountName.orEmpty() }
                Row(
                    Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(14.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(14.dp))
                        .clickable { if (CommunitiesEntry.ENABLED) shell.onProfile() else editingName = true }.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(42.dp).clip(CircleShape).background(Card2), contentAlignment = Alignment.Center) {
                        Icon(androidx.compose.ui.res.painterResource(com.folenzo.app.R.drawable.nk_person), null, Modifier.size(21.dp), tint = TextHi)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name.ifEmpty { "Add your name" }, fontSize = 14.ds, lineHeight = 20.ds, fontWeight = FontWeight.SemiBold, fontFamily = Serif, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(CommunitiesEntry.accountKind + if (CommunitiesEntry.ENABLED) " · signed in" else "", fontSize = 12.ds, lineHeight = 16.ds, color = Muted, maxLines = 1)
                    }
                    Chevron()
                }

                Section("Look") {
                    SetRow("Theme", THEMES.firstOrNull { it.first == vm.theme }?.second ?: "System") { picking = "theme" }
                    SetRow("Text size", SIZES.minByOrNull { kotlin.math.abs(it.first - vm.textScale) }?.second ?: "Default") { picking = "size" }
                }

                if (CommunitiesEntry.ENABLED) Section("Home") {
                    // The same page as the # at the top of Home.
                    SetRow("Hashtags", if (vm.keywords.isEmpty()) "None yet" else "${vm.keywords.size} of ${Keywords.MAX}") { onHashtags() }
                    var alerts by remember { mutableStateOf(CommunitiesEntry.notifications) }
                    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}
                    SwitchRow("Notifications", alerts) {
                        alerts = it; CommunitiesEntry.setNotifications(it)
                        if (it && android.os.Build.VERSION.SDK_INT >= 33) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                    SetRow("Phone notification settings", if (androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()) "On" else "Off") {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                }

                Section("Data") {
                    SetRow("Files", "${vm.documents.size + CommunitiesEntry.spaceFiles().size} on this phone") { aboutFiles = true }
                    if (CommunitiesEntry.ENABLED) {
                        SetRow("Files analytics", "Pages, words, pictures") { onAnalytics() }
                        var shared by remember { mutableStateOf(CommunitiesEntry.usageShared) }
                        SwitchRow("Share usage", shared, "Which features you use and your file types. Kept with your account for one year, and counted by Google Analytics. Never your files or what is in them.") { shared = it; CommunitiesEntry.shareUsage(it) }
                        SwitchRow("Send crash reports", CommunitiesEntry.crashReports, "When the app stops by mistake. Never your files, their names or your account. Off: it asks each time.") { CommunitiesEntry.sendCrashReports(it) }
                    }
                }

                if (CommunitiesEntry.ENABLED) Section("Account") {
                    CommunitiesEntry.BlockedRow()
                    SetRow("Sign out") { confirmOut = true }
                    SetRow("Delete account", color = Red) { confirmDelete = true }
                }

                CommunitiesEntry.StaffConsoleRow()

                if (CommunitiesEntry.ENABLED) Section("Policies") {
                    SetRow("Privacy policy") { onLegal("privacy") }
                    SetRow("Terms") { onLegal("terms") }
                }

                Section("For testers") {
                    CommunitiesEntry.UpdateRow()
                    SwitchRow("What ${Brand.name} read", vm.showWhatWasRead, "Shows what was found in a file at the top of its text view.") { vm.updateShowWhatWasRead(it) }
                }

                Section("About") {
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF0A0A0A)), contentAlignment = Alignment.Center) {
                            BrandSymbol(30f, Color.White)
                        }
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(Brand.name, fontSize = 14.ds, lineHeight = 20.ds, fontWeight = FontWeight.Bold)
                            Text("Version ${BuildConfig.VERSION_NAME}" + if (BuildConfig.BUILD_NUMBER > 0) ", build ${BuildConfig.BUILD_NUMBER}" else "", fontSize = 12.ds, lineHeight = 18.ds, color = Muted)
                        }
                    }
                    if (CommunitiesEntry.ENABLED) SetRow("Welcome guide", "Show again") { vm.replayWelcome() }
                }
            }
        }
    }

    picking?.let { what ->
        val (title, options, current) = when (what) {
            "theme" -> Triple("Theme", THEMES, vm.theme)
            "size" -> Triple("Text size", SIZES.map { "%.2f".format(it.first) to it.second }, "%.2f".format(SIZES.minByOrNull { kotlin.math.abs(it.first - vm.textScale) }?.first ?: 1f))
            else -> Triple("", emptyList<Pair<String, String>>(), "")
        }
        Panel(onDismissRequest = { picking = null }, grip = false) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 26.dp)) {
                PanelTitle(title, Modifier.padding(bottom = 6.dp))
                options.forEach { (key, label) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable {
                            when (what) {
                                "theme" -> vm.updateTheme(key)
                                "size" -> vm.updateTextScale(key.toFloat())
                                else -> {}
                            }
                            picking = null
                        }.semantics { role = Role.RadioButton; selected = key == current },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(label, fontSize = 14.ds, fontWeight = FontWeight.Medium, color = TextHi, modifier = Modifier.weight(1f))
                        if (key == current) Icon(androidx.compose.ui.res.painterResource(com.folenzo.app.R.drawable.nk_check), null, Modifier.size(20.dp), tint = TextHi)
                    }
                }
                if (what == "size") Text("Text looks like this.", fontSize = (14 * vm.textScale).ds, color = Muted, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
    if (editingName) TextPrompt("Your name", "Shown in your greeting and on what you upload", vm.displayName.ifEmpty { CommunitiesEntry.accountName.orEmpty() }, "Save", onDismiss = { editingName = false }) {
        if (it.isBlank()) "Enter a name" else { vm.updateDisplayName(it); editingName = false; null }
    }
    if (aboutFiles) AlertDialog(
        onDismissRequest = { aboutFiles = false }, containerColor = Card,
        title = { Text("Files on this phone") },
        text = { Text("They are in My Space and never leave this phone, unless you post one. Their text takes ${readable(vm.textBytes)}.", color = Muted) },
        confirmButton = { TextButton(onClick = { aboutFiles = false }) { Text("Done", color = Pill) } },
    )
    if (confirmOut) AskPanel("Sign out?", "Your files stay on this phone.", "Sign out", onClose = { confirmOut = false }) {
        confirmOut = false; scope.launch { CommunitiesEntry.signOut(context) }
    }
    if (confirmDelete) AskPanel(
        "Delete your account?",
        "Your profile, posts, comments, hashtags, subscribers and the communities you own are deleted, and this account's files on this phone. This cannot be undone.",
        if (deleting) "Deleting" else "Delete", busy = deleting, error = deleteError, onClose = { confirmDelete = false },
    ) {
        deleting = true; deleteError = null
        scope.launch {
            runCatching { CommunitiesEntry.deleteAccount(context) { vm.wipeThisAccount() } }
                .onSuccess { confirmDelete = false }
                .onFailure { deleteError = "Couldn't delete the account: ${it.message ?: "try again"}. Sign out and in again, then retry." }
            deleting = false
        }
    }
}

private fun readable(bytes: Long): String = when {
    bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0)
    bytes >= 1_000 -> "${bytes / 1_000} KB"
    else -> "$bytes bytes"
}

private val THEMES = listOf("system" to "System", "light" to "Light", "dark" to "Dark")
private val SIZES = listOf(0.9f to "Small", 1.0f to "Default", 1.15f to "Large", 1.3f to "Larger")

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Overline(title)
    RowsCard(content = content)
}

@Composable
private fun Chevron() = Icon(androidx.compose.ui.res.painterResource(com.folenzo.app.R.drawable.nk_next), null, Modifier.size(20.dp), tint = Muted)

/** Every settings row (plain or switch) is this tall, so the left edges and heights line up. */
private val ROW_MIN = 48.dp

/** One settings row: the label, then its value and a chevron. */
@Composable
internal fun SetRow(title: String, value: String? = null, color: Color = TextHi, valueColor: Color = Muted, chevron: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = ROW_MIN).clickable(onClick = onClick).semantics { role = Role.Button }, verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 14.ds, lineHeight = 20.ds, fontWeight = FontWeight.Medium, color = color, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        // A long value shortens with … instead of pushing the row out (handoff 19 Dec).
        if (value != null && value[0].isDigit()) Rolling(value, androidx.compose.ui.text.TextStyle(fontFamily = Sans, fontSize = 14.ds, lineHeight = 20.ds, color = valueColor), Modifier.widthIn(max = 170.dp).padding(start = 10.dp, end = if (chevron) 12.dp else 0.dp), key = "set:$title") // "3 of 21"
        else if (value != null) Text(value, fontSize = 14.ds, lineHeight = 20.ds, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.widthIn(max = 170.dp).padding(start = 10.dp, end = if (chevron) 12.dp else 0.dp))
        if (chevron) Chevron()
    }
}

@Composable
internal fun SwitchRow(title: String, on: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = ROW_MIN).clickable { onChange(!on) }.padding(vertical = if (subtitle == null) 0.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.ds, lineHeight = 20.ds, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, fontSize = 12.ds, lineHeight = 17.ds, color = Muted)
        }
        Spacer(Modifier.width(12.dp))
        KitSwitch(on, onChange = onChange)
    }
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
                hint?.let { Text(it, fontSize = 12.ds, color = Muted, modifier = Modifier.padding(bottom = 8.dp)) }
                androidx.compose.material3.OutlinedTextField(text, { text = it.take(80); error = null }, shape = RoundedCornerShape(8.dp), singleLine = true, isError = error != null)
                error?.let { Text(it, color = Danger, fontSize = 12.ds, modifier = Modifier.padding(top = 4.dp)) }
            }
        },
        confirmButton = { TextButton(onClick = { error = onSave(text) }) { Text(action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
