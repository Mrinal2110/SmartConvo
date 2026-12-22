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
import androidx.compose.foundation.layout.heightIn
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
    val stack = stackId?.let { id -> vm.folders.firstOrNull { it.id == id } }
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding()) {
        Box(Modifier.padding(horizontal = 12.dp)) {
            if (docId != null) DocHeader(vm, docId) else StackHeader(vm, stack)
        }
        if (stack != null) {
            TagFiles(vm, stack.docIds.filter { vm.document(it) != null })
        }
        // Talk is hidden for now (TALK_ENABLED): the place is its chat alone, with no tabs.
        if (!TALK_ENABLED) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp)) {
                AskScreen(vm, docId, onOpenSource, active = active, stackId = stackId, embedded = true)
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
            if (page == 0) TalkScreen(vm, docId, onEnd = {}, stackId = stackId, embedded = true)
            else Box(Modifier.fillMaxSize().padding(top = 8.dp)) {
                AskScreen(vm, docId, onOpenSource, active = active, stackId = stackId, embedded = true)
            }
        }
    }
}

/**
 * The files a tag's questions go to (Bru, 22 Dec): blocks with only the type and the name. One fills the row, two share
 * it, three or more swipe sideways with the next one showing at the edge. They can't be tapped: to chat with one file,
 * open it from My Space.
 */
@Composable
private fun TagFiles(vm: AppViewModel, ids: List<String>) {
    if (ids.isEmpty()) return
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp)) {
        val gap = 8.dp
        val room = maxWidth - 40.dp
        val each = when (ids.size) { 1 -> room; 2 -> (room - gap) / 2; else -> (room - gap * 2) / 2.3f }
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        androidx.compose.foundation.lazy.LazyRow(
            Modifier.fillMaxWidth(), state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(gap),
            flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(list, androidx.compose.foundation.gestures.snapping.SnapPosition.Start),
        ) {
            items(ids.size, key = { ids[it] }) { i ->
                val doc = vm.document(ids[i])
                Row(
                    Modifier.width(each).heightIn(min = 58.dp).clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(18.dp)).padding(10.dp)
                        .semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TypeSquare(doc?.let { formatTag(it.format) }.orEmpty(), 30.dp, 36.dp)
                    Text(vm.titleOf(ids[i]), fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, color = TextHi, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp))
                }
            }
        }
    }
}

/** Glacier stack header: back, the stack's tile, its name and "Stack · N files", and the menu. */
@Composable
private fun StackHeader(vm: AppViewModel, stack: app.smartconvo.engine.library.Folder?) {
    val nav = LocalNav.current
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().bleed(12.dp).padding(horizontal = BAR_INSET).padding(top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        BackButton({ nav.pop() })
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Tint), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.nk_stack), null, Modifier.size(22.dp), tint = Pill)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stack?.name?.let { "#$it" } ?: "Tag", fontFamily = Serif, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Tag · " + (stack?.docIds?.size ?: 0).let { if (it == 1) "1 file" else "$it files" }, fontSize = 14.sp, color = Muted, maxLines = 1)
        }
        if (stack != null) Box {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable { menu = true }.semantics { contentDescription = "Stack menu"; role = Role.Button },
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.nk_more), null, Modifier.size(22.dp), tint = TextHi) }
            DropdownMenu(menu, { menu = false }, containerColor = Card, shape = RoundedCornerShape(22.dp)) {
                DropdownMenuItem(
                    text = { Text("Clear chat", fontSize = 16.sp) },
                    leadingIcon = { Icon(painterResource(R.drawable.nk_chat), null, Modifier.size(22.dp), tint = TextHi) },
                    onClick = { menu = false; vm.clearChatWithUndo() },
                )
            }
        }
    }
}
