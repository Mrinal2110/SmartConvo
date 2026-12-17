package app.smartconvo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R
import kotlinx.coroutines.launch

/**
 * A file or a stack as one place (Morning Glacier 06, File chat, Stack chat, Stack talk): the header, for a stack
 * the reference strip (All files, then each file), and Talk | Chat as tabs over two pages you swipe between. The
 * file and the conversation stay with you on both pages.
 */
@Composable
internal fun FilePlace(
    vm: AppViewModel, docId: String?, stackId: String?, startTalk: Boolean,
    onOpenSource: (app.smartconvo.engine.AnswerRecord) -> Unit, active: Boolean,
) {
    LaunchedEffect(docId, stackId, active) {
        if (active) vm.chooseScope(stackId?.let { Scope.InFolder(it) } ?: docId?.let { Scope.OneDocument(it) } ?: Scope.All)
    }
    val pager = rememberPagerState(initialPage = if (startTalk) 0 else 1) { 2 }
    val scope = rememberCoroutineScope()
    var focus by rememberSaveable { mutableStateOf<String?>(null) }
    val stack = stackId?.let { id -> vm.folders.firstOrNull { it.id == id } }
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding()) {
        Box(Modifier.padding(horizontal = 12.dp)) {
            if (docId != null) DocHeader(vm, docId) else StackHeader(vm, stack)
        }
        if (stack != null) {
            // The reference strip: ask across all files, or pick one to focus the next question on it.
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RefChip(null, "All files", focus == null) { focus = null }
                stack.docIds.forEach { id -> if (vm.document(id) != null) RefChip(R.drawable.nk_file, vm.titleOf(id), focus == id) { focus = id } }
            }
        }
        // Talk is hidden for now (TALK_ENABLED): the place is its chat alone, with no tabs.
        if (!TALK_ENABLED) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp)) {
                AskScreen(vm, docId, onOpenSource, active = active, stackId = stackId, focusDoc = focus, embedded = true)
            }
            return@Column
        }
        // Talk | Chat: an underline under the chosen tab, a hairline under both (revision.css .seg).
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            listOf("Talk", "Chat").forEachIndexed { i, label ->
                val on = pager.targetPage == i
                Column(
                    Modifier.weight(1f).clickable { scope.launch { pager.animateScrollToPage(i) } }
                        .semantics { role = Role.Tab; selected = on; contentDescription = label },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.height(44.dp), contentAlignment = Alignment.Center) {
                        Text(label, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = if (on) Pill else Muted)
                    }
                    Box(Modifier.fillMaxWidth().height(2.dp).background(if (on) Pill else Line.copy(alpha = 0.5f)))
                }
            }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = 1) { page ->
            if (page == 0) TalkScreen(vm, focus ?: docId, onEnd = {}, stackId = stackId.takeIf { focus == null }, embedded = true)
            else Box(Modifier.fillMaxSize().padding(top = 8.dp)) {
                AskScreen(vm, docId, onOpenSource, active = active, stackId = stackId, focusDoc = focus, embedded = true)
            }
        }
    }
}

@Composable
private fun RefChip(icon: Int?, label: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.height(36.dp).clip(RoundedCornerShape(12.dp)).background(if (on) Tint else Card)
            .border(1.dp, if (on) Pill else Line, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).semantics { role = Role.Tab; selected = on }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(painterResource(icon), null, Modifier.size(17.dp), tint = if (on) Pill else TextHi); Spacer(Modifier.width(6.dp)) }
        Text(label, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (on) Pill else TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp))
    }
}

/** Glacier stack header: back, the stack's tile, its name and "Stack · N files", and the menu. */
@Composable
private fun StackHeader(vm: AppViewModel, stack: app.smartconvo.engine.library.Folder?) {
    val nav = LocalNav.current
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable { nav.pop() }.semantics { contentDescription = "Back"; role = Role.Button },
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.nk_back), null, Modifier.size(22.dp), tint = TextHi) }
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Tint), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.nk_stack), null, Modifier.size(22.dp), tint = Pill)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stack?.name ?: "Stack", fontFamily = Serif, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Stack · " + (stack?.docIds?.size ?: 0).let { if (it == 1) "1 file" else "$it files" }, fontSize = 14.sp, color = Muted, maxLines = 1)
        }
        if (stack != null) Box {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable { menu = true }.semantics { contentDescription = "Stack menu"; role = Role.Button },
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.nk_more), null, Modifier.size(22.dp), tint = TextHi) }
            DropdownMenu(menu, { menu = false }, containerColor = Card, shape = RoundedCornerShape(22.dp)) {
                DropdownMenuItem(
                    text = { Text("Rename stack", fontSize = 16.sp) },
                    leadingIcon = { Icon(painterResource(R.drawable.nk_rename), null, Modifier.size(22.dp), tint = TextHi) },
                    onClick = { menu = false; renaming = true },
                )
                DropdownMenuItem(
                    text = { Text("Clear this chat", fontSize = 16.sp) },
                    leadingIcon = { Icon(painterResource(R.drawable.nk_chat), null, Modifier.size(22.dp), tint = TextHi) },
                    onClick = { menu = false; vm.clearChat() },
                )
                HorizontalDivider(color = Line)
                DropdownMenuItem(
                    text = { Text("Delete stack", fontSize = 16.sp, color = Danger) },
                    leadingIcon = { Icon(painterResource(R.drawable.nk_trash), null, Modifier.size(22.dp), tint = Danger) },
                    onClick = { menu = false; deleting = true },
                )
            }
        }
    }
    if (renaming && stack != null) TextPrompt("Rename stack", null, stack.name, "Save", onDismiss = { renaming = false }) {
        vm.renameFolder(stack.id, it); renaming = false; null
    }
    if (deleting && stack != null) androidx.compose.material3.AlertDialog(
        onDismissRequest = { deleting = false }, containerColor = Card,
        title = { Text("Delete the stack ${stack.name}?") }, text = { Text("Only the stack goes. Its files stay in My Space.") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { deleting = false; nav.pop(); vm.deleteFolder(stack.id) }) { Text("Delete", color = Danger) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { deleting = false }) { Text("Keep") } },
    )
}
