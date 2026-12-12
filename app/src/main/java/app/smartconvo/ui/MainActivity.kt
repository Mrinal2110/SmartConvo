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
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Storefront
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
internal class Shell(val deviceConnected: Boolean, val onAdd: () -> Unit, val onDevice: () -> Unit)
internal val LocalShell = staticCompositionLocalOf { Shell(false, {}, {}) }

/** Space the floating navigation takes at the bottom of each screen. */
internal val NAV_SPACE = 96.dp

class MainActivity : ComponentActivity() {
    internal val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Status and navigation icons follow the theme: dark on the light look, light on the dark one.
        enableEdgeToEdge(
            SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        setContent {
            SmartConvoTheme {
                Surface(Modifier.fillMaxSize(), color = Bg) {
                    // The Merchant side gets its own interface later; for now it shows a placeholder.
                    // Its code and data stay in place but are not opened.
                    var merchantPreview by rememberSaveable { mutableStateOf(false) }
                    val mode = vm.mode
                    when {
                        merchantPreview -> UnderConstructionScreen { merchantPreview = false }
                        mode == Mode.MERCHANT -> UnderConstructionScreen(vm::switchMode)
                        mode == null -> ModeScreen { m -> if (m == Mode.MERCHANT) merchantPreview = true else vm.chooseMode(m) }
                        else -> MainScreen(vm)
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------ mode

@Composable
fun ModeScreen(onChoose: (Mode) -> Unit) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp, vertical = 40.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Avatar(Modifier.riseIn(0), size = 52.dp)
        Text("SmartConvo", fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp, modifier = Modifier.padding(top = 22.dp).riseIn(1))
        Text("Talk to your documents. Private, on this phone.", color = Muted, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp).riseIn(2))
        Spacer(Modifier.height(32.dp))
        ModeCard(Icons.Default.Person, "Use for Personal documents", "Résumés, policies, bills", Yellow, Modifier.riseIn(3)) { onChoose(Mode.PERSONAL) }
        Spacer(Modifier.height(12.dp))
        ModeCard(Icons.Default.Storefront, "Use as Merchant", "Manuals, invoices, shop papers", Green, Modifier.riseIn(4)) { onChoose(Mode.MERCHANT) }
    }
}

@Composable
private fun ModeCard(icon: ImageVector, title: String, subtitle: String, accent: Color, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(24.dp), color = Card, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(16.dp)).background(accent), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = OnAccent)
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, fontSize = 13.sp, color = Muted)
            }
        }
    }
}

/** Placeholder for the Merchant interface, which is being built separately. */
@Composable
fun UnderConstructionScreen(onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp)) {
        Box(Modifier.padding(top = 8.dp)) { RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack) }
        Column(Modifier.fillMaxSize().padding(bottom = 80.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(22.dp)).background(Green).riseIn(0), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Storefront, null, Modifier.size(30.dp), tint = OnAccent)
            }
            Text("Under construction", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 20.dp).riseIn(1))
            Text("The Merchant side is coming soon.", color = Muted, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp).riseIn(2))
        }
    }
}

/** SmartConvo's mark: a plain dark disc with a speech bubble (no gradient, no borrowed logo). */
@Composable
internal fun Avatar(modifier: Modifier = Modifier, size: Dp = 38.dp) {
    Box(modifier.size(size).clip(CircleShape).background(Pill), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.ChatBubble, null, Modifier.size(size * 0.46f), tint = OnPill)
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
private fun DeviceSheet(connected: Boolean) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(if (connected) Green else Card2), contentAlignment = Alignment.Center) {
            Icon(if (connected) Icons.Default.BluetoothConnected else Icons.Default.BluetoothDisabled, null, tint = if (connected) OnAccent else Muted)
        }
        Text(if (connected) "Device connected" else "Device not connected", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
        Text(if (connected) "Ask out loud through your SmartConvo device." else "Your SmartConvo voice device will show here.", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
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
    val reduce = LocalReduceMotion.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) vm.import(uris) }

    CompositionLocalProvider(LocalShell provides Shell(vm.deviceConnected, { adding = true }, { deviceSheet = true })) {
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
            if (t == 0) DocumentsScreen(vm, onAsk = { scope -> vm.chooseScope(scope); tab = 1 }, onRead = { reading = it to null })
            else AskScreen(vm) { source = it }
        }
        FloatingNav(
            selected = tab, onSelect = { tab = it },
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 14.dp),
        )
    }
    }
    if (deviceSheet) {
        ModalBottomSheet(
            onDismissRequest = { deviceSheet = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card, shape = SHEET_SHAPE,
        ) { DeviceSheet(vm.deviceConnected) }
    }
    source?.let { a ->
        ModalBottomSheet(
            onDismissRequest = { source = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card, shape = SHEET_SHAPE,
        ) { EvidenceSheet(vm, a, onClose = { source = null }) { docId, ordinal -> source = null; reading = docId to ordinal } }
    }
    if (adding) {
        ModalBottomSheet(
            onDismissRequest = { adding = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card, shape = SHEET_SHAPE,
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
    reading?.let { (docId, focus) ->
        val doc = vm.document(docId)
        if (doc == null) reading = null else ReaderScreen(doc, focus) { reading = null }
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

/**
 * Floating pill navigation: Library and Chat. A light pill glides under the selected tab on a
 * spring, with a light haptic tick. Everything snaps when the phone's animations are off.
 */
@Composable
private fun FloatingNav(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    val reduce = LocalReduceMotion.current
    val tabW = 72.dp
    val gap = 6.dp
    val pad = 6.dp
    val x by animateDpAsState(
        (tabW + gap) * selected,
        if (reduce) snap<Dp>() else spring<Dp>(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow), label = "pill",
    )
    Box(modifier.shadow(6.dp, CircleShape).clip(CircleShape).background(Bar).border(1.dp, Line, CircleShape).padding(pad)) {
        Box(Modifier.offset(x = x).size(tabW, 46.dp).clip(CircleShape).background(Pill))
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            listOf(Icons.Default.Folder to "Documents", Icons.Default.ChatBubble to "Ask").forEachIndexed { i, (icon, label) ->
                val on = i == selected
                Box(
                    Modifier.size(tabW, 46.dp).clip(CircleShape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            if (!on) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSelect(i) }
                        }
                        .semantics { contentDescription = label; role = Role.Tab },
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, null, Modifier.size(22.dp), tint = if (on) OnPill else Muted) }
            }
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
        Spacer(Modifier.height(6.dp))
        a.citations.forEachIndexed { i, c -> SourcePassage(vm, c, Accents[i % Accents.size]) { onShow(c.docId, c.blockOrdinal) } }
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
private fun SourcePassage(vm: AppViewModel, c: Citation, accent: Color, onShow: () -> Unit) {
    // Revalidate: a citation whose revision was replaced or deleted is shown as stale.
    val current = vm.blockText(c.docId, c.revision, c.blockOrdinal)
    Column(Modifier.padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
            Spacer(Modifier.width(8.dp))
            Text(c.label(), fontSize = 12.sp, color = Muted, modifier = Modifier.weight(1f))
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
    cm.setPrimaryClip(ClipData.newPlainText("SmartConvo value", value))
    Toast.makeText(context, "Copied $value", Toast.LENGTH_SHORT).show()
}
