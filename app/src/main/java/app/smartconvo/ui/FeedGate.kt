package app.smartconvo.ui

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
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** What a person registered with: what dore already has ([values]), which boxes are still empty, and India's states. */
internal data class FeedDetails(val values: Map<String, String>, val missing: List<String>, val states: List<String>, val complete: Boolean)

/** The server wants another look at some boxes: what to say under each. */
internal class DetailsProblem(val fields: Map<String, String>) : Exception()

/**
 * What is open for this person (Console > Settings "Lock Home and Community"; Bru, 22 Dec). Off: everything. On: Home
 * shows the first [previewPosts] posts to look at, and the rest after the person gives their details; Community shows
 * only for people an admin allowed. The server refuses too; this decides what the app draws. The communities source
 * set fills it; builds without communities never turn it on.
 */
internal object PlanGate {
    var gate by mutableStateOf(false)
    var details by mutableStateOf(false)
    var community by mutableStateOf(false)
    var previewPosts by mutableIntStateOf(0)
    val homeLocked: Boolean get() = gate && !details
    val communityLocked: Boolean get() = gate && !community
    /** Set to show "Open your feed" from anywhere (Nav shows it). */
    var ask by mutableStateOf(false)
    var load: (suspend () -> FeedDetails)? = null
    var send: (suspend (Map<String, String>) -> FeedDetails)? = null
    /** What was typed so far, kept when the panel is closed. Never written to the phone's storage. */
    val draft = mutableStateMapOf<String, String>()

    /** Runs [go], or asks for the details first. */
    fun gated(go: () -> Unit) { if (homeLocked) ask = true else go() }

    /** Someone signed out: nothing of theirs stays. */
    fun reset() { gate = false; details = false; community = false; previewPosts = 0; ask = false; draft.clear() }
}

private val LABELS = listOf(
    "first_name" to "First name", "last_name" to "Last name", "mobile" to "Mobile (optional)", "country" to "Country", "state" to "State", "city" to "City",
)
/** The boxes, in the order the server knows them. */
internal val DETAILS = LABELS.map { it.first }
internal const val INDIA = "India"
internal val COUNTRIES = listOf(
    INDIA, "Australia", "Bangladesh", "Bhutan", "Canada", "France", "Germany", "Indonesia", "Ireland", "Italy", "Japan", "Kenya", "Kuwait",
    "Malaysia", "Maldives", "Mauritius", "Nepal", "Netherlands", "New Zealand", "Nigeria", "Oman", "Pakistan", "Philippines", "Qatar",
    "Saudi Arabia", "Singapore", "South Africa", "South Korea", "Spain", "Sri Lanka", "Sweden", "Switzerland", "Thailand",
    "United Arab Emirates", "United Kingdom", "United States", "Vietnam",
)

/** An Indian mobile: ten digits starting 6 to 9, with or without +91 or 0 in front. The server checks it again. */
internal fun indianMobile(raw: String): Boolean {
    if (raw.any { !it.isDigit() && it !in "+ -()." }) return false
    val d = raw.filter(Char::isDigit)
    val ten = when { d.length == 12 && d.startsWith("91") -> d.drop(2); d.length == 11 && d.startsWith("0") -> d.drop(1); else -> d }
    return ten.length == 10 && ten[0] in '6'..'9' && ten.toSet().size > 2
}

/** What is wrong with the boxes in [shown], before asking the server. */
internal fun detailProblems(v: Map<String, String>, shown: Collection<String>): Map<String, String> {
    val india = v["country"] == INDIA
    fun blank(k: String) = v[k].isNullOrBlank()
    return buildMap {
        if (blank("first_name")) put("first_name", "Enter your first name")
        if (blank("last_name")) put("last_name", "Enter your last name")
        if (blank("country")) put("country", "Choose your country")
        val mobile = v["mobile"].orEmpty()
        // It is theirs to give or not (round 4).
        if (mobile.isNotBlank() && if (india) !indianMobile(mobile) else mobile.count(Char::isDigit) !in 6..14) put("mobile", "Check this number, or leave it empty")
        if (blank("state")) put("state", if (india) "Choose your state" else "Enter your state")
        if (blank("city")) put("city", "Enter your city")
    }.filterKeys { it in shown }
}

/**
 * "Open your feed": shows what the sign-in already gave (name and email), and asks only for what is missing. The
 * keyboard stays down until a box is tapped. [onOpened] runs once the server has the details.
 */
@Composable
internal fun FeedSheet(onClose: () -> Unit, onOpened: () -> Unit) {
    val scope = rememberCoroutineScope()
    var have by remember { mutableStateOf<FeedDetails?>(null) }
    var editName by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var again by remember { mutableIntStateOf(0) }
    LaunchedEffect(again) {
        problem = null
        try { have = PlanGate.load?.invoke() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) {
            problem = "Can't reach dore right now. Check your connection."
        }
    }
    val d = have
    val v = d?.values.orEmpty() + PlanGate.draft
    fun set(k: String, value: String) { PlanGate.draft[k] = value; wrong = wrong - k; problem = null }
    // The country goes with the state.
    val shown = LABELS.map { it.first }.filter { k ->
        d != null && (k in d.missing || (k == "country" && "state" in d.missing) || (editName && k in listOf("first_name", "last_name")))
    }
    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("Open your feed", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.ds, lineHeight = 26.ds)
                Text("We need a few details first. You do this only once.", fontSize = 14.ds, lineHeight = 20.ds, color = Muted, modifier = Modifier.padding(top = 4.dp))
            }
            KitIconButton(app.smartconvo.R.drawable.nk_close, "Close", onClick = onClose)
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
                        when {
                            k == "country" -> Choice(label, v[k].orEmpty(), COUNTRIES) { if (it != v[k]) set("state", ""); set(k, it) }
                            k == "state" && v["country"] == INDIA -> Choice(label, v[k].orEmpty(), d.states) { set(k, it) }
                            else -> KitField(v[k].orEmpty(), { set(k, it.take(if (k == "mobile") 20 else 40)) }, label,
                                keyboard = if (k == "mobile") KeyboardOptions(keyboardType = KeyboardType.Phone) else KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                        }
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
        else PillButton("Open feed", modifier = Modifier.fillMaxWidth(), visual = 50.dp, enabled = !busy, busy = busy) {
            wrong = detailProblems(v, LABELS.map { it.first })
            if (wrong.keys.any { it in listOf("first_name", "last_name") }) editName = true
            val send = PlanGate.send
            if (wrong.isNotEmpty() || send == null) return@PillButton
            busy = true; problem = null
            scope.launch {
                try {
                    send(LABELS.associate { (k, _) -> k to v[k].orEmpty().trim() })
                    PlanGate.details = true; PlanGate.draft.clear()
                    onOpened()
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: DetailsProblem) { wrong = e.fields; if (e.fields.keys.any { it.endsWith("_name") }) editName = true }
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
            KitField(value, {}, label, enabled = false, labelled = labelled, trailing = { Icon(painterResource(app.smartconvo.R.drawable.nk_down), null, Modifier.size(18.dp), tint = Muted) })
        }
        DropdownMenu(open, { open = false }, Modifier.heightIn(max = 320.dp), containerColor = Card) {
            options.forEach { o -> DropdownMenuItem({ Text(o, fontSize = 14.ds, color = TextHi) }, onClick = { open = false; onPick(o) }) }
        }
    }
}
