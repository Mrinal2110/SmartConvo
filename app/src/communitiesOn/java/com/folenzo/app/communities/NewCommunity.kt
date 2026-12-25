package com.folenzo.app.communities

import com.folenzo.app.ui.ds
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.folenzo.app.ui.Card2
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.KitChip
import com.folenzo.app.ui.KitField
import com.folenzo.app.ui.KitTop
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.OnPill
import com.folenzo.app.ui.Overline
import com.folenzo.app.ui.Pill
import com.folenzo.app.ui.PillButton
import com.folenzo.app.ui.QuietButton
import com.folenzo.app.ui.pressable
import com.folenzo.app.ui.TextHi
import com.folenzo.app.R
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle

/** The kinds of community (Bru, 22 Dec), in the order they are offered. The first is the server's word, the last the row title in Discover. */
internal val COMMUNITY_KINDS = listOf(
    Triple("school", "School", "Schools"), Triple("government", "Government", "Government"), Triple("company", "Company", "Companies"),
    Triple("residents", "Residents", "Residents"), Triple("club", "Club", "Clubs"), Triple("other", "Other", "More communities"),
)
private val ROLES = listOf("Staff", "Member", "Reader")

/**
 * New community, in two short steps (design of 22 Dec). First its card, name, kind and what it is about. Then who the
 * person is in it, what readers can do, and one promise. Posts never ask these again.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CreatePage(host: CommunitiesHost) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    var art by rememberSaveable { mutableStateOf("leaves") }
    var name by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf("") }
    var about by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }
    var promise by rememberSaveable { mutableStateOf(false) }
    val requestId = rememberSaveable { java.util.UUID.randomUUID().toString() } // a second tap after a lost answer makes no second one
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var count by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(Unit) { count = runCatching { Api.communityCount() }.getOrNull() }
    // The name is looked up while it is typed (Bru, 25 Dec); the server looks again at Create, so two people can't both get it.
    var seen by remember { mutableStateOf<Pair<String, NameCheck?>?>(null) } // the name asked about, and the answer; null: no connection
    var late by remember { mutableStateOf(false) } // it was free when it was typed
    val asked = name.trim()
    LaunchedEffect(asked) {
        if (asked.length < 2 || seen?.first == asked) return@LaunchedEffect
        late = false
        kotlinx.coroutines.delay(450)
        seen = asked to try { Api.communityName(asked) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
    }
    val answer = seen?.takeIf { it.first == asked }
    val refused = answer?.second != null && answer.second?.state != "free"
    val full = count?.let { (made, most) -> made >= most } == true

    fun next() {
        error = when {
            asked.length < 2 -> "Give it a name first"
            kind.isEmpty() -> "Pick a kind"
            else -> null
        }
        if (error == null) step = 1
    }
    fun create() {
        error = when {
            role.isEmpty() -> "Pick your role first"
            !promise -> "Tick the promise first"
            else -> null
        }
        if (error != null || busy) return
        scope.work({ busy = it }, { error = it }) {
            val c = try { Seen.keep(Api.create(asked, about.trim(), kind, role, link.trim(), allowAsk = true, allowSaving = false, requestId, CardLook(art = art))) }
            catch (e: ApiError) {
                val now = if (e.code == 409) runCatching { Api.communityName(asked) }.getOrNull()?.takeIf { it.state != "free" } else null
                if (now == null) throw e
                seen = asked to now; late = now.state == "taken"; step = 0 // somebody took it in the meantime: back to the name
                return@work
            }
            PushTokens.enable(); CommunitiesEntry.event(Event.COMMUNITY_CREATE)
            host.back(); host.open("community", c.id)
        }
    }

    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding().padding(horizontal = 20.dp)) {
        KitTop("New community", { if (step == 1 && !busy) { step = 0; error = null } else host.back() }, line = false) {
            if (!full) Text("${step + 1} of 2", fontSize = 14.ds, color = Muted, modifier = Modifier.padding(end = 12.dp))
        }
        if (full) {
            Text("You have made ${count?.first} of ${count?.second} communities. That is the most for one account for now.", fontSize = 14.ds, lineHeight = 20.ds, modifier = Modifier.padding(top = 12.dp))
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(2) { i -> Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(if (i <= step) Pill else Card2)) }
        }
        com.folenzo.app.ui.Steps(step, onBack = { step = 0; error = null }, Modifier.weight(1f), canGoBack = !busy) { at ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            ConfirmEmailBanner()
            if (at == 0) {
                CommunityCard(CardLook(art = art), name.trim().ifEmpty { "Your community" }, false, 150.dp, Modifier.padding(top = 18.dp), big = true)
                Overline("Name")
                KitField(name, { name = it.take(80); error = null }, "Name", if (refused) Modifier.border(1.dp, TextHi, RoundedCornerShape(8.dp)) else Modifier, labelled = true,
                    trailing = if (refused) ({ Icon(painterResource(R.drawable.nk_close), null, Modifier.size(18.dp), tint = TextHi) }) else if (answer?.second != null) ({ Icon(painterResource(R.drawable.nk_check), null, Modifier.size(18.dp), tint = TextHi) }) else null)
                val other = answer?.second?.other?.takeIf { refused }
                val start = when {
                    asked.length < 2 -> "No two communities can have the same name."
                    answer == null -> "Checking…"
                    answer.second == null -> "The name is checked when you create it."
                    !refused -> "This name is free."
                    answer.second?.state == "near" -> "Too close to a verified community's name."
                    answer.second?.state == "bad" -> "Choose a different name."
                    late -> "Someone just took it."
                    else -> "Already taken."
                }
                Row(Modifier.fillMaxWidth().then(if (other != null) Modifier.pressable(label = "Use $other") { name = other; error = null } else Modifier).padding(vertical = 6.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    Text(buildAnnotatedString {
                        append(start)
                        if (other != null) { append(" Try "); withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline)) { append(other) } }
                        else if (refused && answer?.second?.state == "taken") append(" Choose a different name.")
                    }, fontSize = 13.ds, lineHeight = 18.ds, color = if (refused) TextHi else Muted)
                }
                Overline("Kind")
                Choices(COMMUNITY_KINDS.map { it.second }, COMMUNITY_KINDS.indexOfFirst { it.first == kind }) { kind = COMMUNITY_KINDS[it].first; error = null }
                Overline("About")
                KitField(about, { about = it.take(500) }, "About", minLines = 2, labelled = true)
                CardPicker(CardLook(art = art)) { art = it.art }
            } else {
                Overline("Your role")
                Choices(ROLES, ROLES.indexOf(role)) { role = ROLES[it]; error = null }
                Spacer(Modifier.height(14.dp))
                Promise(promise) { promise = it; error = null }
            }
        }
        }
        Status(error, true)
        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step == 1) QuietButton("Back", enabled = !busy) { step = 0; error = null }
            PillButton(if (step == 0) "Next" else "Create", modifier = Modifier.weight(1f), visual = 48.dp, busy = busy, enabled = !busy && Folenzo.verified.value && (step == 1 || (answer != null && !refused))) { if (step == 0) next() else create() }
        }
    }
}

/** Chips that wrap onto more lines, one chosen (-1: none yet). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Choices(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, l -> KitChip(l, i == selected) { onSelect(i) } }
    }
}

/** Asked once for each community, not for each post. */
@Composable
internal fun Promise(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable { onChange(!on) }.semantics(mergeDescendants = true) { role = Role.Checkbox; stateDescription = if (on) "Ticked" else "Not ticked" }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("I'll post only documents I wrote or may share. People will rely on them.", fontSize = 14.ds, lineHeight = 19.ds, modifier = Modifier.weight(1f))
        Checkbox(on, null, Modifier.padding(start = 12.dp), colors = CheckboxDefaults.colors(checkedColor = Pill, checkmarkColor = OnPill, uncheckedColor = Muted))
    }
}
