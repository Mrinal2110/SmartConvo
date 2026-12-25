package com.folenzo.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** What a person registered with: what folenzo already has ([values]) and which boxes are still empty. */
internal data class FeedDetails(val values: Map<String, String>, val missing: List<String>, val complete: Boolean)

/** The server wants another look at some boxes: what to say under each. */
internal class DetailsProblem(val fields: Map<String, String>) : Exception()

/**
 * What is open for this person (Console > Settings "Lock Home and Community"; Bru, 22 Dec). Off: everything. On: Home
 * shows the first [previewPosts] posts to look at, and the rest after the person gives their details. Community is open
 * to everyone (Master, 24 Dec); what needs the details asks for them there too. The server refuses too; this decides what the app draws. The communities source
 * set fills it; builds without communities never turn it on.
 */
internal object PlanGate {
    var gate by mutableStateOf(false)
    var details by mutableStateOf(false)
    var previewPosts by mutableIntStateOf(0)
    val homeLocked: Boolean get() = gate && !details
    /** Set to show "Open your feed" from anywhere (Nav shows it). */
    var ask by mutableStateOf(false)
    var load: (suspend () -> FeedDetails)? = null
    var send: (suspend (Map<String, String>) -> FeedDetails)? = null
    /** What was typed so far, kept when the panel is closed. Never written to the phone's storage. */
    val draft = mutableStateMapOf<String, String>()

    /** Runs [go], or asks for the details first. */
    fun gated(go: () -> Unit) { if (homeLocked) ask = true else go() }

    /** Someone signed out: nothing of theirs stays. */
    fun reset() { gate = false; details = false; previewPosts = 0; ask = false; draft.clear() }
}

private val LABELS = listOf("first_name" to "First name", "last_name" to "Last name", "country" to "Where do you live?")
/** The boxes, in the order the server knows them. */
internal val DETAILS = LABELS.map { it.first }
/** The answers to "Where do you live?", the same words as the server's (access.py COUNTRIES). */
internal val COUNTRIES = listOf("United States", "India", "Another country")

/** What the phone's SIM card or network says, to begin with. The person can change it. */
internal fun likelyCountry(context: android.content.Context): String {
    val tel = context.getSystemService(android.content.Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
    return countryOf(tel?.simCountryIso.orEmpty().ifEmpty { tel?.networkCountryIso.orEmpty() })
}
internal fun countryOf(iso: String): String = when (iso.lowercase()) { "" -> ""; "us" -> COUNTRIES[0]; "in" -> COUNTRIES[1]; else -> COUNTRIES[2] }

/** What goes to the server: the names, and the country only when it is one of the three (an older account has others). */
internal fun answers(v: Map<String, String>): Map<String, String> =
    DETAILS.associateWith { v[it].orEmpty().trim() }.filter { (k, x) -> k != "country" || x in COUNTRIES }

/** What is wrong with the boxes, before asking the server. The last name may stay empty: many people have one name. */
internal fun detailProblems(v: Map<String, String>): Map<String, String> =
    mapOf("first_name" to "Enter your first name", "country" to "Choose where you live").filterKeys { v[it].isNullOrBlank() }

/**
 * "Open your feed": shows what the sign-in already gave (name and email), and asks only for a name that is missing. The
 * keyboard stays down until a box is tapped. [onOpened] runs once the server has the details.
 */
@Composable
internal fun FeedSheet(onClose: () -> Unit, onOpened: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var have by remember { mutableStateOf<FeedDetails?>(null) }
    var editName by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var again by remember { mutableIntStateOf(0) }
    LaunchedEffect(again) {
        problem = null
        try {
            have = PlanGate.load?.invoke()
            val missing = have?.missing.orEmpty()
            if ("country" in missing && "country" !in PlanGate.draft) likelyCountry(context).takeIf { it.isNotEmpty() }?.let { PlanGate.draft["country"] = it }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) {
            problem = "Can't reach ${Brand.name} right now. Check your connection."
        }
    }
    val d = have
    val v = d?.values.orEmpty() + PlanGate.draft
    fun set(k: String, value: String) { PlanGate.draft[k] = value; wrong = wrong - k; problem = null }
    val shown = DETAILS.filter { d != null && (editName && it != "country" || it in d.missing) }
    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("Open your feed", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.ds, lineHeight = 26.ds)
                Text("Check your name first. You do this only once.", fontSize = 14.ds, lineHeight = 20.ds, color = Muted, modifier = Modifier.padding(top = 4.dp))
            }
            KitIconButton(com.folenzo.app.R.drawable.nk_close, "Close", onClick = onClose)
        }
        if (d != null) {
            val name = listOf(v["first_name"], v["last_name"]).filterNot { it.isNullOrBlank() }.joinToString(" ")
            val email = v["email"].orEmpty()
            if (!editName && (name.isNotEmpty() || email.isNotEmpty())) Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (name.isNotEmpty()) Text(name, fontWeight = FontWeight.SemiBold, fontSize = 14.ds)
                    if (email.isNotEmpty()) Text(email, fontSize = 12.ds, color = Muted)
                }
                if ("first_name" !in shown) Text("Change", fontWeight = FontWeight.SemiBold, fontSize = 14.ds,
                    modifier = Modifier.pressable(label = "Change your name") { editName = true }.padding(vertical = 12.dp, horizontal = 8.dp))
            }
            Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LABELS.filter { it.first in shown }.forEach { (k, label) ->
                    Column {
                        if (k == "country") Choice(label, v[k].orEmpty(), COUNTRIES) { set(k, it) }
                        else KitField(v[k].orEmpty(), { set(k, it.take(40)) }, label, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                        wrong[k]?.let { Text(it, fontSize = 12.ds, color = Danger, modifier = Modifier.padding(start = 4.dp, top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
                    }
                }
            }
        } else if (problem == null) Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp), color = Muted, strokeWidth = 2.dp)
        }
        problem?.let { Text(it, fontSize = 13.ds, color = Danger, modifier = Modifier.padding(top = 12.dp)) }
        Spacer(Modifier.heightIn(min = 16.dp))
        if (d == null) { if (problem != null) PillButton("Try again", modifier = Modifier.fillMaxWidth()) { again++ } }
        else PillButton("Open feed", modifier = Modifier.fillMaxWidth(), visual = 44.dp, enabled = !busy, busy = busy) {
            wrong = detailProblems(v)
            if ("first_name" in wrong) editName = true
            val send = PlanGate.send
            if (wrong.isNotEmpty() || send == null) return@PillButton
            busy = true; problem = null
            scope.launch {
                try {
                    send(answers(v))
                    PlanGate.details = true; PlanGate.draft.clear()
                    onOpened()
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: DetailsProblem) { wrong = e.fields; if (e.fields.keys.any { it != "country" }) editName = true }
                catch (_: Exception) { problem = "Couldn't save your details. Check your connection and try again." }
                busy = false
            }
        }
    }
}

/** A box that opens a list to pick from. */
@Composable
internal fun Choice(label: String, value: String, options: List<String>, labelled: Boolean = false, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Box(Modifier.fillMaxWidth().pressable(label = "Choose $label") { open = true }) {
            KitField(value, {}, label, enabled = false, labelled = labelled, trailing = { Icon(painterResource(com.folenzo.app.R.drawable.nk_down), null, Modifier.size(18.dp), tint = Muted) })
        }
        KitMenu(open, { open = false }, Modifier.heightIn(max = 320.dp)) {
            options.forEach { o -> DropdownMenuItem({ Text(o, fontSize = 14.ds, color = TextHi) }, onClick = { open = false; onPick(o) }) }
        }
    }
}
