package app.smartconvo.ui

import app.smartconvo.communities.CommunitiesEntry
import app.smartconvo.communities.Event
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.BlockKind
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.qa.SearchScope
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

internal val Paper = Color(0xFFFCFAF3)
internal val Ink = Color(0xFF173E37)
internal val Mist = Color(0xFFE2ECE3)
private val destinations = listOf("My Space", "DoRe", "Communities")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: AppViewModel, mode: Mode) {
    val pager = rememberPagerState(initialPage = 1) { destinations.size }
    val scope = rememberCoroutineScope()
    fun go(page: Int) { scope.launch { pager.animateScrollToPage(page) } }
    var reading by rememberSaveable { mutableStateOf<String?>(null) }
    val book = vm.documents.find { it.key == reading }
    var evidence by remember(vm.session.conversationId) { mutableStateOf<AnswerRecord?>(null) }
    var switching by remember { mutableStateOf(false) }
    BackHandler(book != null || pager.currentPage != 1) {
        if (book != null) reading = null else go(1)
    }
    Column(Modifier.fillMaxSize().background(Paper).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (book != null) IconButton(onClick = { reading = null }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to library")
            }
            Text("DoRe", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 23.sp, color = Ink)
            if (book == null && pager.currentPage == 1) CommunitiesEntry.Updates { go(2) }
            if (book == null && pager.currentPage == 1 && vm.chat.isNotEmpty()) {
                IconButton(onClick = vm::newConversation) { Icon(Icons.Default.Refresh, "New conversation", tint = Pine) }
            }
            if (book == null) TextButton(onClick = { switching = true }) {
                Text(mode.title)
                Icon(Icons.Default.SwapHoriz, "Switch library", Modifier.padding(start = 6.dp))
            }
        }
        if (vm.busy) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (book != null) {
            LaunchedEffect(book.key) { CommunitiesEntry.event(Event.READING_OPEN) }
            Reader(book, onAsk = {
                vm.session.select(SearchScope.Source(book.docId, book.revision))
                reading = null
                go(1)
            })
        } else {
            HorizontalPager(pager, Modifier.weight(1f)) { page ->
                when (page) {
                    0 -> DocumentsScreen(vm) { reading = it.key }
                    1 -> AskScreen(vm, { go(0) }, { reading = it.key }) { evidence = it }
                    2 -> if (pager.currentPage == 2) CommunitiesEntry.Screen { go(1) }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) {
                destinations.forEachIndexed { i, title ->
                    val active = i == pager.currentPage
                    Box(
                        Modifier.weight(if (i == 2) 1.25f else 1f).heightIn(min = 48.dp)
                            .background(if (active) Mist else Color.Transparent, CircleShape)
                            .selectable(active, role = Role.Tab, onClick = { go(i) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(title, color = Ink, fontSize = 14.sp, textAlign = TextAlign.Center,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
    evidence?.let { answer ->
        LaunchedEffect(answer) { CommunitiesEntry.event(Event.SOURCE_OPEN) }
        ModalBottomSheet(onDismissRequest = { evidence = null }) { EvidenceSheet(vm, answer) }
    }
    if (switching) {
        val next = if (mode == Mode.PERSONAL) Mode.MERCHANT else Mode.PERSONAL
        AlertDialog(
            onDismissRequest = { switching = false },
            title = { Text("Switch to ${next.title}?") },
            text = { Text("This clears the current chat and draft. Your readings stay in separate libraries.") },
            confirmButton = { TextButton(onClick = { vm.switchMode(); vm.chooseMode(next) }) { Text("Switch") } },
            dismissButton = { TextButton(onClick = { switching = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun Welcome(vm: AppViewModel, onSpace: () -> Unit, onRead: (DocumentRevision) -> Unit) {
    val now = LocalDateTime.now()
    val greeting = when (now.hour) {
        in 0..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(now.format(DateTimeFormatter.ofPattern("EEEE, MMMM d")), color = Pine, fontSize = 15.sp)
        Image(painterResource(R.drawable.dore_thread), null,
            Modifier.padding(vertical = 20.dp).widthIn(max = 520.dp).fillMaxWidth().aspectRatio(410f / 148f))
        Text(greeting, fontFamily = FontFamily.Serif, fontSize = 36.sp, lineHeight = 43.sp,
            color = Ink, textAlign = TextAlign.Center)
        Text("What’s on your mind?", Modifier.padding(top = 10.dp), color = Pine, fontSize = 17.sp)
        Spacer(Modifier.height(30.dp))
        val latest = vm.documents.maxByOrNull { it.importedAtMillis }
        if (latest == null) {
            OutlinedButton(onClick = onSpace) { Text("Add something to read") }
        } else {
            Column(Modifier.padding(horizontal = 24.dp).fillMaxWidth().clickable { onRead(latest) }) {
                HorizontalDivider()
                Text("Recently added", Modifier.padding(top = 16.dp), color = Color(0xFF994321), fontSize = 14.sp)
                Text(latest.name, Modifier.padding(vertical = 8.dp), color = Ink,
                    fontFamily = FontFamily.Serif, fontSize = 22.sp, maxLines = 2)
                Text("Open reading", color = Pine, modifier = Modifier.padding(bottom = 16.dp))
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun ColumnScope.Reader(doc: DocumentRevision, onAsk: () -> Unit) {
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(22.dp)) {
        item {
            Text(doc.name, fontFamily = FontFamily.Serif, color = Ink, fontSize = 30.sp, lineHeight = 38.sp)
            doc.notes.warnings.forEach { Text(it, color = Color(0xFF994321)) }
            Spacer(Modifier.height(20.dp))
        }
        items(doc.blocks, key = { it.ordinal }) { block ->
            val heading = block.kind == BlockKind.HEADING
            val page = block.locator.page
            if (page != null && doc.blocks.getOrNull(block.ordinal - 1)?.locator?.page != page) {
                Text("Page $page", color = Pine, modifier = Modifier.padding(vertical = 8.dp))
            }
            Text(block.text, Modifier.padding(bottom = 12.dp), color = Ink, fontFamily = FontFamily.Serif,
                fontSize = if (heading) 24.sp else 19.sp, lineHeight = 30.sp,
                fontWeight = if (heading) FontWeight.Bold else FontWeight.Normal)
        }
    }
    Button(onClick = onAsk, modifier = Modifier.padding(16.dp).fillMaxWidth().heightIn(min = 48.dp)) {
        Text("Ask about this reading")
    }
}
