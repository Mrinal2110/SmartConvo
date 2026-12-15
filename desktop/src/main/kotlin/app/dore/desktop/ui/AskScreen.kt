package app.dore.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dore.desktop.AppState
import app.dore.desktop.ChatTurn
import app.dore.desktop.Mentionable
import app.dore.desktop.Mentions
import app.dore.desktop.Scope
import app.dore.desktop.TurnState
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Citation

/** dore: ask My Space. Answers come from the files' own words, with the source under each answer. */
@Composable
fun AskScreen(state: AppState, onAddFiles: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScopeBar(state)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            if (state.chat.isEmpty()) Greeting(state) else ChatList(state)
        }
        MessageBar(state, onAddFiles)
    }
}

@Composable
private fun ScopeBar(state: AppState) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 14.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Chip("All of My Space", state.current == Scope.All) { state.choose(Scope.All) }
        state.folders.forEach { f -> Chip("# ${f.name}", state.current == Scope.InStack(f.id)) { state.choose(Scope.InStack(f.id)) } }
        val one = state.current as? Scope.OneDocument
        if (one != null) Chip(state.label(one), true) {}
        Spacer(Modifier.weight(1f))
        if (state.chat.isNotEmpty()) QuietButton("New chat") { state.newChat() }
    }
}

@Composable
private fun Greeting(state: AppState) {
    Column(Modifier.widthIn(max = 720.dp).padding(top = 96.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("dore", style = Type.wordmark.copy(fontSize = 56.sp, lineHeight = 64.sp), color = P.textHi)
        Spacer(Modifier.size(8.dp))
        Text(
            if (state.documents.isEmpty()) "Add files to My Space, then ask anything about them."
            else "Ask about ${state.label()}. Type @ to pick a file or # for a stack.",
            color = P.muted, style = Type.body,
        )
    }
}

@Composable
private fun ChatList(state: AppState) {
    val list = rememberLazyListState()
    LaunchedEffect(state.chat.size, state.chat.lastOrNull()?.state) { if (state.chat.isNotEmpty()) list.animateScrollToItem(state.chat.size - 1) }
    LazyColumn(
        state = list, modifier = Modifier.widthIn(max = 760.dp).fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item { Spacer(Modifier.size(8.dp)) }
        items(state.chat, key = { it.seq }) { turn -> Turn(state, turn) }
        item { Spacer(Modifier.size(16.dp)) }
    }
}

@Composable
private fun Turn(state: AppState, turn: ChatTurn) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // The question: right-aligned, in a quiet card.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            SelectionContainer {
                Text(
                    turn.question, style = Type.body, color = P.textHi,
                    modifier = Modifier.widthIn(max = 560.dp).clip(RoundedCornerShape(16.dp)).background(P.card2).padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
        when (turn.state) {
            TurnState.THINKING -> Text("Reading…", color = P.muted, style = Type.body)
            TurnState.FAILED -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("That question didn't finish.", color = P.muted, style = Type.body)
                QuietButton("Retry") { state.retry(turn.seq) }
            }
            TurnState.DONE -> turn.answer?.let { Answer(state, it) }
        }
    }
}

@Composable
private fun Answer(state: AppState, a: AnswerRecord) {
    var open by remember { mutableStateOf<Citation?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SelectionContainer { Text(a.display, style = Type.answer, color = P.textHi) }
        if (a.calculation.isNotEmpty()) Text(a.calculation.joinToString("\n"), color = P.muted, fontFamily = Sans, fontSize = 14.sp)
        if (a.options.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { a.options.take(4).forEach { o -> Chip(o) { state.ask(o) } } }
        // The source capsule: small, gold-marked; the file name never appears in the answer text itself.
        if (a.citations.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            a.citations.distinctBy { it.docId to it.blockOrdinal }.take(3).forEach { c ->
                val doc = state.document(c.docId)
                val name = doc?.let(state::shownName) ?: app.dore.desktop.displayTitle(c.docName)
                Row(
                    Modifier.clip(RoundedCornerShape(50)).border(1.dp, P.line, RoundedCornerShape(50))
                        .hoverClick(shape = RoundedCornerShape(50)) { open = if (open == c) null else c.also { state.sourceOpened() } }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(P.gold))
                    Text("  $name · ${c.shortLabel()}", color = P.goldText, fontFamily = Sans, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        open?.let { c ->
            SelectionContainer {
                Text(
                    c.blockText, color = P.textHi, fontFamily = Sans, fontSize = 14.sp, lineHeight = 21.sp,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(P.card).border(1.dp, P.line, RoundedCornerShape(12.dp)).padding(14.dp),
                )
            }
        }
    }
}

/**
 * The message bar: one slim row (+, the text, send), growing to four lines at most. Enter sends, Shift+Enter
 * adds a line. Typing @ suggests files by nickname or title, # suggests stacks.
 */
@Composable
private fun MessageBar(state: AppState, onAddFiles: () -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue("")) }
    var pick by remember { mutableStateOf(0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    val typing = Mentions.typing(value.text.substring(0, value.selection.end.coerceIn(0, value.text.length)))
    val suggestions: List<Mentionable> = typing?.let { t ->
        val pool = state.mentionables().filter { if (t.mark == '#') it.stackDocIds != null else it.stackDocIds == null }
        Mentions.suggest(t.query, pool)
    }.orEmpty()
    if (pick >= suggestions.size) pick = 0

    fun choose(m: Mentionable) {
        val before = value.text.substring(0, value.selection.end)
        val after = value.text.substring(value.selection.end)
        val done = Mentions.complete(before, m)
        value = TextFieldValue(done + after, TextRange(done.length))
    }
    fun send() {
        val t = value.text.trim()
        if (t.isEmpty()) return
        state.ask(t)
        value = TextFieldValue("")
    }

    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (suggestions.isNotEmpty()) {
            Column(
                Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(12.dp)).background(P.bar)
                    .border(1.dp, P.line, RoundedCornerShape(12.dp)).padding(4.dp),
            ) {
                suggestions.forEachIndexed { i, m ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (i == pick) P.card2 else P.bar)
                            .hoverClick { choose(m) }.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text((if (m.stackDocIds != null) "#" else "@") + Mentions.handle(m), color = P.goldText, fontFamily = Sans, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        val sub = if (m.stackDocIds != null) "${m.stackDocIds.size} files" else if (m.nickname != null) m.title else ""
                        if (sub.isNotEmpty()) Text("   $sub", color = P.muted, fontFamily = Sans, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Row(
            Modifier.widthIn(max = 760.dp).fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).background(P.bar)
                .border(1.dp, P.line, RoundedCornerShape(26.dp)).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(36.dp).hoverClick(shape = RoundedCornerShape(50), onClick = onAddFiles), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Add, "Add files", tint = P.muted)
            }
            Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                if (value.text.isEmpty()) Text("Ask dore", color = P.muted, style = Type.body)
                BasicTextField(
                    value, { value = it }, maxLines = 4, textStyle = Type.body.copy(color = P.textHi), cursorBrush = SolidColor(P.textHi),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when {
                            suggestions.isNotEmpty() && e.key == Key.DirectionDown -> { pick = (pick + 1) % suggestions.size; true }
                            suggestions.isNotEmpty() && e.key == Key.DirectionUp -> { pick = (pick - 1 + suggestions.size) % suggestions.size; true }
                            suggestions.isNotEmpty() && (e.key == Key.Tab || e.key == Key.Enter) -> { choose(suggestions[pick]); true }
                            e.key == Key.Enter && !e.isShiftPressed -> { send(); true }
                            else -> false
                        }
                    },
                )
            }
            val ready = value.text.isNotBlank()
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(if (ready) P.pill else P.card2).hoverClick(enabled = ready, shape = RoundedCornerShape(50)) { send() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "Send", tint = if (ready) P.onPill else P.muted, modifier = Modifier.size(18.dp)) }
        }
    }
}
