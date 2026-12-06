package app.smartconvo.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation

class MainActivity : ComponentActivity() {
    internal val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SmartConvoTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val mode = vm.mode
                    if (mode == null) ModeScreen(vm::chooseMode) else MainScreen(vm, mode)
                }
            }
        }
    }
}

@Composable
fun ModeScreen(onChoose: (Mode) -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 48.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Forum, null, tint = Indigo)
        }
        Spacer(Modifier.height(20.dp))
        Text("SmartConvo", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Ask your documents anything, in your own words. Everything stays on this phone.",
            style = MaterialTheme.typography.bodyLarge, color = Muted,
        )
        Spacer(Modifier.height(32.dp))
        ModeCard(Icons.Default.Person, "Use for Personal documents", "Résumés, policies, bills and notes") { onChoose(Mode.PERSONAL) }
        Spacer(Modifier.height(12.dp))
        ModeCard(Icons.Default.Storefront, "Use as Merchant", "Manuals, invoices and shop documents") { onChoose(Mode.MERCHANT) }
        Spacer(Modifier.height(20.dp))
        Text(
            "Each mode keeps its own library. You can switch any time.",
            style = MaterialTheme.typography.bodySmall, color = Muted,
        )
    }
}

@Composable
private fun ModeCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Indigo)
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: AppViewModel, mode: Mode) {
    var tab by rememberSaveable { mutableStateOf(if (vm.documents.isEmpty()) 0 else 1) }
    var source by remember { mutableStateOf<AnswerRecord?>(null) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(if (tab == 0) "Your documents" else "Ask your documents", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text("SmartConvo · ${mode.title}", style = MaterialTheme.typography.labelMedium, color = Muted)
                    }
                },
                actions = {
                    if (tab == 1) IconButton(onClick = vm::newConversation) { Icon(Icons.Default.Refresh, "New conversation", tint = Muted) }
                    IconButton(onClick = vm::switchMode) { Icon(Icons.Default.SwapHoriz, "Switch mode", tint = Muted) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest, tonalElevation = 0.dp) {
                val itemColors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer, selectedIconColor = Indigo, selectedTextColor = Indigo)
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(if (tab == 0) Icons.Default.Description else Icons.Outlined.Description, null) }, label = { Text("Documents") }, colors = itemColors)
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(if (tab == 1) Icons.Default.Forum else Icons.Outlined.Forum, null) }, label = { Text("Ask") }, colors = itemColors)
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (vm.busy) CircularProgressIndicator(Modifier.align(Alignment.Center))
            else if (tab == 0) DocumentsScreen(vm, onAsk = { scope -> vm.chooseScope(scope); tab = 1 })
            else AskScreen(vm) { source = it }
        }
    }
    source?.let { a ->
        ModalBottomSheet(onDismissRequest = { source = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            EvidenceSheet(vm, a)
        }
    }
}

/** Slide-up sheet with the exact source passages (highlighted) and any calculation. */
@Composable
fun EvidenceSheet(vm: AppViewModel, a: AnswerRecord) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 32.dp).verticalScroll(rememberScrollState())) {
        Text("Evidence", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text("Where this answer comes from", style = MaterialTheme.typography.bodySmall, color = Muted)
        Spacer(Modifier.height(8.dp))
        a.citations.forEach { c -> SourcePassage(vm, c) }
        if (a.calculation.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("Calculation", style = MaterialTheme.typography.titleSmall)
            a.calculation.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
        }
        if (a.isIdentifier && a.rawValue != null) {
            OutlinedButton(onClick = { copy(context, a.rawValue!!) }, modifier = Modifier.padding(top = 12.dp)) { Text("Copy ${a.rawValue}") }
        }
    }
}

@Composable
private fun SourcePassage(vm: AppViewModel, c: Citation) {
    // Revalidate: a citation whose revision was replaced or deleted is shown as stale.
    val current = vm.blockText(c.docId, c.revision, c.blockOrdinal)
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(c.label(), style = MaterialTheme.typography.labelMedium, color = Muted)
        Spacer(Modifier.height(6.dp))
        if (current == null) {
            Text("This source was replaced or removed. Ask again to use the current documents.", color = Danger)
        } else {
            val text = buildAnnotatedString {
                append(current.substring(0, c.start))
                withStyle(SpanStyle(background = Color(0xFFFFF1A8), fontWeight = FontWeight.SemiBold)) { append(current.substring(c.start, c.end)) }
                append(current.substring(c.end))
            }
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                Text(text, Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

internal fun copy(context: Context, value: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("SmartConvo value", value))
    Toast.makeText(context, "Copied $value", Toast.LENGTH_SHORT).show()
}
