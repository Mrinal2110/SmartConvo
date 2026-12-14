package app.smartconvo.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation

internal val SHEET_SHAPE = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
internal val MIMES = arrayOf(
    "application/pdf", "text/plain",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "application/vnd.oasis.opendocument.text",
    "application/vnd.oasis.opendocument.spreadsheet",
    "application/vnd.oasis.opendocument.presentation",
    "application/epub+zip",
)

/** Actions the screen headers share: the add sheet and the device sheet, plus the device state. */
internal class Shell(
    val deviceConnected: Boolean, val onAdd: () -> Unit, val onDevice: () -> Unit,
    val onLibrary: () -> Unit = {}, val onChat: () -> Unit = {}, val onCommunities: () -> Unit = {},
)
internal val LocalShell = staticCompositionLocalOf { Shell(false, {}, {}) }

/** What the Communities screens may do in the rest of the app (the module itself is behind a build flag). */
class CommunitiesHost(
    val vm: AppViewModel,
    val openChat: (docId: String) -> Unit,
    val openDocument: (docId: String) -> Unit,
    val back: () -> Unit,
)

/** Space the floating navigation takes at the bottom of each screen. */
internal val NAV_SPACE = 16.dp

class MainActivity : ComponentActivity() {
    internal val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            // Status and navigation icons follow the app's own look (light unless dark is chosen), not the phone's.
            val dark = vm.darkMode
            androidx.compose.runtime.LaunchedEffect(dark) {
                val bar = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(bar, bar)
            }
            SmartConvoTheme(dark) {
                Surface(Modifier.fillMaxSize(), color = Bg) {
                    // Opens straight into the Library (no start screen, no Merchant side).
                    app.smartconvo.communities.CommunitiesEntry.StartGate { MainScreen(vm) }
                }
            }
        }
    }
}

/** Small round dark button for screen headers and sheets. */
@Composable
internal fun RoundIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(Card)
            .clickable(onClick = onClick).semantics { contentDescription = description; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(19.dp), tint = TextHi) }
}

/**
 * Voice device status: a Bluetooth icon with a green dot when the device is connected and active,
 * grey when not. Driven by one value so it can be wired to the real link later.
 */
@Composable
internal fun DeviceChip(connected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.height(40.dp).clip(CircleShape).background(Card).clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = if (connected) "Device connected" else "Device not connected" }
            .padding(start = 12.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (connected) Icons.Default.BluetoothConnected else Icons.Default.Bluetooth, null, Modifier.size(18.dp), tint = if (connected) TextHi else Muted)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (connected) Green else Muted.copy(alpha = 0.6f)))
    }
}

@Composable
private fun DeviceSheet(connected: Boolean, dark: Boolean, onDark: (Boolean) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(if (connected) Green else Card2), contentAlignment = Alignment.Center) {
            Icon(if (connected) Icons.Default.BluetoothConnected else Icons.Default.BluetoothDisabled, null, tint = if (connected) OnAccent else Muted)
        }
        Text(if (connected) "Device connected" else "Device not connected", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
        Text(if (connected) "Ask out loud through your DoRe device." else "Your DoRe voice device will show here.", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        Row(
            Modifier.fillMaxWidth().padding(top = 24.dp).clip(RoundedCornerShape(16.dp)).background(Card2)
                .toggleable(value = dark, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onDark)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Dark look", fontSize = 16.sp, modifier = Modifier.weight(1f))
            Switch(checked = dark, onCheckedChange = null)
        }
    }
}

/** One line: the bold title on the left, then the device status and round buttons on the right. */
@Composable
internal fun ScreenHeader(title: String, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            title, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        val shell = LocalShell.current
        DeviceChip(shell.deviceConnected, shell.onDevice)
        actions()
    }
}

// ------------------------------------------------------------------------------------------ main

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: AppViewModel) {
    var tab by rememberSaveable { mutableStateOf(if (vm.documents.isEmpty()) 0 else 1) }
    var source by remember { mutableStateOf<AnswerRecord?>(null) }
    var adding by remember { mutableStateOf(false) }
    var pasting by remember { mutableStateOf(false) }
    var deviceSheet by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf<Pair<String, Int?>?>(null) } // document id, cited block
    var viewing by remember { mutableStateOf<String?>(null) } // document id shown as the original file
    val reduce = LocalReduceMotion.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) vm.import(uris) }

    CompositionLocalProvider(LocalShell provides Shell(vm.deviceConnected, { adding = true }, { deviceSheet = true }, onLibrary = { tab = 0 }, onChat = { tab = 1 }, onCommunities = { tab = 2 })) {
    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        if (vm.busy) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Pill)
        else AnimatedContent(
            targetState = tab,
            transitionSpec = {
                // Direction-aware: the new screen comes in from the side of the tab that was tapped.
                val dir = if (targetState > initialState) 1 else -1
                if (reduce) fadeIn(snap()) togetherWith fadeOut(snap())
                else (slideInHorizontally(tween(460, easing = Smooth)) { dir * it / 6 } + fadeIn(tween(280))) togetherWith
                    (slideOutHorizontally(tween(460, easing = Smooth)) { -dir * it / 6 } + fadeOut(tween(200)))
            },
            label = "tab",
        ) { t ->
            if (t == 0) DocumentsScreen(vm, onAsk = { scope -> vm.chooseScope(scope); tab = 1 }, onRead = { if (vm.originals.has(it)) viewing = it else reading = it to null })
            else if (t == 2 && app.smartconvo.communities.CommunitiesEntry.ENABLED) app.smartconvo.communities.CommunitiesEntry.Screen(
                CommunitiesHost(
                    vm, openChat = { vm.chooseScope(Scope.OneDocument(it)); tab = 1 },
                    openDocument = { if (vm.originals.has(it)) viewing = it else reading = it to null }, back = { tab = 0 },
                ),
            )
            else AskScreen(vm) { source = it }
        }
    }
    }
    if (deviceSheet) {
        ModalBottomSheet(
            onDismissRequest = { deviceSheet = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
        ) { DeviceSheet(vm.deviceConnected, vm.darkMode, vm::updateDarkMode) }
    }
    source?.let { a ->
        ModalBottomSheet(
            onDismissRequest = { source = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
        ) { EvidenceSheet(vm, a, onClose = { source = null }) { docId, ordinal -> source = null; reading = docId to ordinal } }
    }
    if (adding) {
        ModalBottomSheet(
            onDismissRequest = { adding = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
        ) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text("Add", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(14.dp))
                AddChoice(Icons.Default.UploadFile, "Import files", "PDF, Word, Excel, slides, EPUB", Yellow) { adding = false; picker.launch(MIMES) }
                Spacer(Modifier.height(10.dp))
                AddChoice(Icons.Default.ContentPaste, "Paste text", "Keep copied text as a document", Green) { adding = false; pasting = true }
            }
        }
    }
    viewing?.let { docId ->
        val doc = vm.document(docId)
        if (doc == null) viewing = null else OriginalViewer(vm.originals, doc, onTextView = { viewing = null; reading = docId to null }) { viewing = null }
    }
    reading?.let { (docId, focus) ->
        val doc = vm.document(docId)
        if (doc == null) reading = null else ReaderScreen(
            doc, focus,
            FactsHook(vm.factsVersion, { vm.keyFacts(doc) }, { vm.factHistory(doc, it) }, { l, v -> vm.correctFact(doc, l, v) }, { vm.undoFact(doc, it) }),
        ) { reading = null }
    }
    if (pasting) PasteTextDialog(onDismiss = { pasting = false }) { name, text -> vm.importText(name, text); pasting = false; tab = 0 }
}

@Composable
private fun AddChoice(icon: ImageVector, title: String, subtitle: String, accent: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card2).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(accent), contentAlignment = Alignment.Center) { Icon(icon, null, tint = OnAccent) }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 12.sp, color = Muted)
        }
    }
}

// ------------------------------------------------------------------------------------------ evidence

/** Slide-up sheet with the exact source passages (highlighted) and any calculation. */
@Composable
fun EvidenceSheet(vm: AppViewModel, a: AnswerRecord, onClose: () -> Unit = {}, onShow: (String, Int) -> Unit = { _, _ -> }) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 32.dp).verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Evidence", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Close evidence", tint = Muted) }
        }
        // The document's name once, not on every source line.
        a.citations.map { it.docName }.distinct().singleOrNull()?.let { name ->
            Text(name.substringBeforeLast('.').replace('_', ' '), fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(6.dp))
        val manyDocs = a.citations.map { it.docId }.distinct().size > 1
        a.citations.forEachIndexed { i, c -> SourcePassage(vm, c, Accents[i % Accents.size], manyDocs) { onShow(c.docId, c.blockOrdinal) } }
        if (a.calculation.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("Calculation", fontWeight = FontWeight.SemiBold)
            a.calculation.forEach { Text("• $it", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 4.dp)) }
        }
        if (a.isIdentifier && a.rawValue != null) {
            OutlinedButton(onClick = { copy(context, a.rawValue!!) }, modifier = Modifier.padding(top = 12.dp)) { Text("Copy ${a.rawValue}") }
        }
    }
}

@Composable
private fun SourcePassage(vm: AppViewModel, c: Citation, accent: Color, manyDocs: Boolean, onShow: () -> Unit) {
    // Revalidate: a citation whose revision was replaced or deleted is shown as stale.
    val current = vm.blockText(c.docId, c.revision, c.blockOrdinal)
    Column(Modifier.padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
            Spacer(Modifier.width(8.dp))
            val where = if (manyDocs) "${c.docName.substringBeforeLast('.').replace('_', ' ')} · ${c.shortLabel()}" else c.shortLabel()
            Text(where, fontSize = 12.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (current != null) TextButton(onClick = onShow) { Text("Show in document", fontSize = 12.sp) }
        }
        Spacer(Modifier.height(8.dp))
        if (current == null) {
            Text("This source was replaced or removed. Ask again to use the current documents.", color = Danger)
        } else {
            val text = buildAnnotatedString {
                append(current.substring(0, c.start))
                withStyle(SpanStyle(background = Yellow, color = OnAccent, fontWeight = FontWeight.SemiBold)) { append(current.substring(c.start, c.end)) }
                append(current.substring(c.end))
            }
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card2).padding(14.dp)) {
                Text(text, fontSize = 15.sp, lineHeight = 22.sp)
            }
        }
    }
}

internal fun copy(context: Context, value: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("DoRe value", value))
    Toast.makeText(context, "Copied $value", Toast.LENGTH_SHORT).show()
}
