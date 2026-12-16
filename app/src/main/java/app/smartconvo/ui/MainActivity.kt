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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.selected
import kotlinx.coroutines.launch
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Folder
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

internal val SHEET_SHAPE = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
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

/** Actions the screen headers share: the add sheet, Settings, and moving between places. */
internal class Shell(
    val onAdd: () -> Unit, val onSettings: () -> Unit,
    val onLibrary: () -> Unit = {}, val onChat: () -> Unit = {}, val onCommunities: () -> Unit = {},
)
internal val LocalShell = staticCompositionLocalOf { Shell({}, {}) }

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
        if (savedInstanceState == null) receive(intent)
        setContent {
            // Status and navigation icons follow the app's own look (light unless dark is chosen), not the phone's.
            val dark = when (vm.theme) { "dark" -> true; "light" -> false; else -> androidx.compose.foundation.isSystemInDarkTheme() }
            androidx.compose.runtime.LaunchedEffect(dark) {
                val bar = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(bar, bar)
            }
            SmartConvoTheme(dark) {
                // Text size from Settings, on top of the phone's own font size.
                val density = androidx.compose.ui.platform.LocalDensity.current
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, density.fontScale * vm.textScale),
                ) {
                    Surface(Modifier.fillMaxSize(), color = Bg) {
                        app.smartconvo.communities.CommunitiesEntry.StartGate(vm) { MainScreen(vm) }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    /** Share to dore and Open with dore: files come into My Space (shared text becomes a text file). */
    private fun receive(intent: android.content.Intent?) {
        intent ?: return
        val uris: List<android.net.Uri> = when (intent.action) {
            android.content.Intent.ACTION_SEND -> listOfNotNull(
                if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(android.content.Intent.EXTRA_STREAM),
            )
            android.content.Intent.ACTION_SEND_MULTIPLE -> (
                if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM)
                ).orEmpty()
            android.content.Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            else -> return
        }
        if (uris.isNotEmpty()) vm.importShared(uris)
        else intent.getStringExtra(android.content.Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let { text ->
            vm.importText(intent.getStringExtra(android.content.Intent.EXTRA_SUBJECT) ?: "Shared text", text)
        }
        vm.pendingPlace = TAB_SPACE
        setIntent(android.content.Intent())
    }
}

/** Small round dark button for screen headers and sheets. */
@Composable
internal fun RoundIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(Card)
            .pressable(onClick = onClick).semantics { contentDescription = description; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(19.dp), tint = TextHi) }
}

/** One line: the serif title on the left, then the round buttons and Settings on the right. */
@Composable
internal fun ScreenHeader(title: String, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = Type.display, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        actions()
        RoundIcon(Icons.Outlined.Settings, "Settings", LocalShell.current.onSettings)
    }
}

/**
 * The bottom bar: one icon and a short name per place. The current place is ink with a filled icon and a
 * small gold mark above it; the others are quiet outlines. A hairline separates it from the page.
 */
@Composable
internal fun PlaceBar(places: List<String>, current: Int, onSelect: (Int) -> Unit) {
    // Kit nav: a hairline over the bar, kit icons, and a warm tinted pill behind the active place with its label in amber.
    Column(Modifier.fillMaxWidth().background(Bg)) {
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(Line))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(76.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            places.forEachIndexed { i, name ->
                val selected = i == current
                val ink by androidx.compose.animation.animateColorAsState(if (selected) GoldText else Muted, tween(200, easing = Motion.Ui), label = "place")
                val pill by androidx.compose.animation.animateColorAsState(if (selected) Tint else Color.Transparent, tween(200, easing = Motion.Ui), label = "pill")
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp))
                        .pressable(label = "Open $name") { onSelect(i) }
                        .semantics(mergeDescendants = true) { role = Role.Tab; this.selected = selected },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.size(width = 56.dp, height = 32.dp).clip(CircleShape).background(pill), contentAlignment = Alignment.Center) {
                        Icon(androidx.compose.ui.res.painterResource(placeIcon(name)), null, Modifier.size(24.dp), tint = ink)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(name, fontSize = 13.sp, fontFamily = Serif, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
                }
            }
        }
    }
}

private fun placeIcon(name: String): Int = when (name) {
    "My Space" -> app.smartconvo.R.drawable.nk_grid
    "Community" -> app.smartconvo.R.drawable.nk_people
    else -> app.smartconvo.R.drawable.nk_spark
}

@Composable
internal fun AddChoice(icon: ImageVector, title: String, subtitle: String, accent: Color, onClick: () -> Unit) {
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
            Text("Evidence", style = Type.title, modifier = Modifier.weight(1f))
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
