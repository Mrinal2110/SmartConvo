package app.smartconvo.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.R

/**
 * Search, opened from the search button on each place. Each place searches its own things (Bru, 19 Dec):
 * - My Space ([scope] "space"): your files (by name, /nickname or tag) and your chats (every question asked). Nothing
 *   from Community.
 * - Community ("community"): communities, people and hashtags.
 * - dore's own chat ("all"): files, tags and, when Community is built in, communities.
 */
@Composable
fun SearchScreen(vm: AppViewModel, host: CommunitiesHost, scope: String = "all", onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val nav = LocalNav.current
    val shell = LocalShell.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BackHandler(onBack = onBack)
    val community = scope == "community" && app.smartconvo.communities.CommunitiesEntry.ENABLED
    val space = scope == "space" || (scope == "community" && !community)
    val q = query.trim().lowercase().removePrefix("#").removePrefix("@").removePrefix("/")
    val docs = if (q.isEmpty() || community) emptyList() else vm.documents.filter { d ->
        vm.titleOf(d.docId).lowercase().contains(q) || vm.nicknames[d.docId]?.lowercase()?.contains(q) == true ||
            vm.stacksOf(d.docId).any { it.name.lowercase().contains(q) }
    }.sortedByDescending { it.importedAtMillis }
    val stacks = if (q.isEmpty() || space || community) emptyList() else vm.folders.filter { it.name.lowercase().contains(q) }
    var chats by remember { mutableStateOf<List<AppViewModel.ChatHit>>(emptyList()) }
    LaunchedEffect(q, space) {
        if (!space || q.length < 2) { chats = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(200)
        // Only one file's chats and tag chats: Chat with dore (all files) is taken out in the handoff experiment.
        chats = vm.searchChats(q).filter { it.scope is Scope.OneDocument || it.scope is Scope.InFolder }
    }
    val openChat: (Scope) -> Unit = { s ->
        when (s) {
            is Scope.OneDocument -> nav.push(Dest.DocChat(s.docId))
            is Scope.InFolder -> nav.push(Dest.StackChat(s.folderId))
            else -> { vm.pendingTarget = s; shell.onChat() }
        }
    }
    FullScreen {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp)) {
            KitTop(if (community) "Search Community" else if (space) "Search My Space" else "Search", onBack)
            KitField(
                query, { query = it.take(60) },
                when {
                    community -> "Communities, people or hashtags"
                    space -> "Files or chats"
                    app.smartconvo.communities.CommunitiesEntry.ENABLED -> "Files, tags or communities"
                    else -> "Files or tags"
                },
                Modifier.focusRequester(focus),
            )
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)) {
                if (stacks.isNotEmpty()) {
                    item { Overline("Tags") }
                    items(stacks, key = { "s" + it.id }) { f ->
                        ResultRow(R.drawable.nk_stack, "#" + f.name, countLabel(f.docIds.size)) { nav.push(Dest.StackChat(f.id)) }
                    }
                }
                if (docs.isNotEmpty()) {
                    item { Overline(if (space) "Files" else "My Space") }
                    items(docs, key = { "d" + it.docId }) { d ->
                        val sub = listOfNotNull(vm.nicknames[d.docId]?.let { "/$it" }, formatTag(d.format), vm.stacksOf(d.docId).firstOrNull()?.let { "#" + it.name })
                        ResultRow(R.drawable.nk_file, vm.titleOf(d.docId), sub.joinToString(" · ")) { nav.push(Dest.DocChat(d.docId)) }
                    }
                }
                if (chats.isNotEmpty()) {
                    item { Overline("Chats") }
                    items(chats, key = { "c" + it.scope.hashCode() + it.atMillis }) { c ->
                        ResultRow(R.drawable.nk_chat, "\u201C" + c.question + "\u201D", vm.scopeLabel(c.scope) + " · " + dayLabel(c.atMillis)) { openChat(c.scope) }
                    }
                }
                if (!community && q.length >= 2 && docs.isEmpty() && stacks.isEmpty() && chats.isEmpty()) item {
                    Text(if (space) "No files or chats match \"${query.trim()}\"." else "No files or tags match \"${query.trim()}\".", color = Muted, fontSize = 15.sp, modifier = Modifier.padding(vertical = 16.dp))
                }
                if (!space) item { app.smartconvo.communities.CommunitiesEntry.SearchResults(host, query.trim(), withPeople = community) }
            }
        }
    }
}

@Composable
internal fun ResultRow(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).pressable(label = title, onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = Pill)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = Serif, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) Text(subtitle, fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Hairline()
}
