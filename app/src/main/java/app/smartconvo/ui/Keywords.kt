package app.smartconvo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Hashtags (were "keywords" until 19 Dec): what the person wants to see on Home. Home shows uploads that carry one
 * of them. They are saved on this phone; Home sends them to the cloud only to search uploads, and the cloud does not
 * keep them. The # list comes from the cloud ([cloud]: the most used hashtags in uploads, grouped by the kind of
 * community that uses them); before it arrives, or offline, the fixed [GROUPS] below. A person picks up to [MAX].
 * Stored folded, like the cloud's: lowercase, words joined by a space ("street food"); shown as #StreetFood.
 */
object Keywords {
    const val MAX = 21
    /** Sign-up needs at least this many (round 1, Master 20 Dec), so Home has something to show from day one. */
    const val MIN = 7
    val GROUPS: List<Pair<String, List<String>>> = listOf(
        "Topics" to listOf("tech", "science", "farming", "education", "health", "policy", "finance", "jobs", "exams", "admissions", "scholarships", "research", "climate", "water", "roads", "housing", "transport", "energy", "tax", "budget", "law", "safety", "sports", "arts", "music", "history", "books", "library", "maths", "physics", "coding", "ai", "startups", "business", "environment", "tourism", "culture", "festivals", "events", "notices"),
        "Farming & food" to listOf("seeds", "irrigation", "weather", "markets", "millets", "rice", "dairy", "fisheries", "organic", "recipes", "mangoes", "spices", "street food", "nutrition", "baking"),
        "Places" to listOf("pune", "mumbai", "hyderabad", "chennai", "bengaluru", "delhi", "kerala", "texas", "austin", "dallas", "london", "dubai", "singapore", "toronto", "new york"),
        "People & life" to listOf("students", "teachers", "parents", "children", "seniors", "women", "careers", "training", "internships", "volunteering", "mental health", "fitness", "cricket", "football", "yoga"),
        "Work & money" to listOf("banking", "insurance", "pensions", "permits", "courts", "media", "news", "robotics", "space", "engineering", "medicine", "monsoon", "maps", "vaccines", "results"),
    )

    /** The cloud's popular hashtags by kind (Community fills it in); null until it has answered. */
    var cloud by mutableStateOf<List<Pair<String, List<Pair<String, Int>>>>?>(null)

    /** "street food" -> "#StreetFood". */
    fun tag(k: String): String = "#" + k.split(' ', '-', '_').filter { it.isNotEmpty() }.joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }

}

/** The kinds of community, as the # list groups them. */
private val KIND_NAMES = mapOf("school" to "Schools", "government" to "Government", "company" to "Companies", "residents" to "Residents", "club" to "Clubs", "books" to "Books",
    "society" to "Societies", "coaching" to "Coaching", "other" to "Other")

/**
 * The hashtag picker: a search box, the ones you picked, then groups of chips (Schools, Books, Societies, Coaching,
 * Other, most used first; how many uploads carry each is shown only in DoRe Console), a count and the limit. Used on Home (#), in Settings and
 * at the end of the welcome guide.
 *
 * With [onDone] the picks are only kept when the tick at the top is tapped: closing the sheet leaves them as they were.
 * Without it (the welcome guide, which has its own button) every tap is kept at once through [onChange].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KeywordPicker(kept: List<String>, modifier: Modifier = Modifier, onDone: ((List<String>) -> Unit)? = null, onChange: (List<String>) -> Unit = {}) {
    var draft by remember { mutableStateOf(kept) }
    val picked = if (onDone != null) draft else kept
    val pick: (List<String>) -> Unit = if (onDone != null) { l -> draft = l } else onChange
    var find by remember { mutableStateOf("") }
    val want = find.trim().lowercase().removePrefix("#")
    val fromCloud = Keywords.cloud
    val groups: List<Pair<String, List<Pair<String, Int?>>>> = fromCloud?.filter { it.second.isNotEmpty() }?.map { (kind, tags) -> (KIND_NAMES[kind] ?: kind.replaceFirstChar(Char::uppercaseChar)) to tags.map { it.first to it.second } }
        ?: Keywords.GROUPS.map { (g, l) -> g to l.map { it to null } }
    fun matches(k: String) = want.isEmpty() || k.contains(want) || k.replace(" ", "").contains(want.replace(" ", ""))
    Column(modifier) {
        // The title, the count and the tick stay put while the hashtags scroll.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Hashtags", style = Type.title, modifier = Modifier.weight(1f))
            Text("${picked.size}/${Keywords.MAX}", color = Muted, fontSize = 14.sp)
            if (onDone != null) KitIconButton(app.smartconvo.R.drawable.nk_check, "Save hashtags") { onDone(draft) }
        }
        Text("Uploads that carry them come to Home. Saved on this phone; used only to find uploads.", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        KitField(find, { find = it.take(40) }, "Find a hashtag", Modifier.padding(top = 12.dp))
        Column(Modifier.verticalScroll(rememberScrollState())) {
            @Composable
            fun Chips(list: List<Pair<String, Int?>>) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    list.forEach { (k, _) ->
                        val on = k in picked
                        val full = !on && picked.size >= Keywords.MAX
                        Row(
                            Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(if (on) Pill else androidx.compose.ui.graphics.Color.Transparent)
                                .border(1.dp, if (on) Pill else Line, RoundedCornerShape(18.dp))
                                .pressable(label = Keywords.tag(k)) { if (!full) pick(if (on) picked - k else picked + k) }
                                .semantics { role = Role.Checkbox; selected = on }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(Keywords.tag(k), color = if (on) OnPill else if (full) Muted else TextHi, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
            }
            val mine = picked.filter(::matches)
            if (mine.isNotEmpty()) { Overline("Yours"); Chips(mine.map { it to null }) }
            var any = mine.isNotEmpty()
            groups.forEach { (group, list) ->
                val shown = list.filter { (k, _) -> k !in picked && matches(k) }
                if (shown.isNotEmpty()) { any = true; Overline(group); Chips(shown) }
            }
            if (!any && want.isNotEmpty()) Text("No hashtag like \"${find.trim()}\" yet.", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp))
            Spacer(Modifier.height(24.dp))
        }
    }
}
