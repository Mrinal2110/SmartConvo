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
 * Keywords: what the person wants to see on Home. They are saved on the phone; Home sends them to the cloud only to search posts, and the cloud does not keep them. About 100 are offered in groups;
 * a person picks up to [MAX]. A post shows on Home when it comes from someone they follow or mentions one of them.
 */
object Keywords {
    const val MAX = 21
    val GROUPS: List<Pair<String, List<String>>> = listOf(
        "Topics" to listOf("tech", "science", "farming", "education", "health", "policy", "finance", "jobs", "exams", "admissions", "scholarships", "research", "climate", "water", "roads", "housing", "transport", "energy", "tax", "budget", "law", "safety", "sports", "arts", "music", "history", "books", "library", "maths", "physics", "coding", "ai", "startups", "business", "environment", "tourism", "culture", "festivals", "events", "notices"),
        "Farming & food" to listOf("seeds", "irrigation", "weather", "markets", "millets", "rice", "dairy", "fisheries", "organic", "recipes", "mangoes", "spices", "street food", "nutrition", "baking"),
        "Places" to listOf("pune", "mumbai", "hyderabad", "chennai", "bengaluru", "delhi", "kerala", "texas", "austin", "dallas", "london", "dubai", "singapore", "toronto", "new york"),
        "People & life" to listOf("students", "teachers", "parents", "children", "seniors", "women", "careers", "training", "internships", "volunteering", "mental health", "fitness", "cricket", "football", "yoga"),
        "Work & money" to listOf("banking", "insurance", "pensions", "permits", "courts", "media", "news", "robotics", "space", "engineering", "medicine", "monsoon", "maps", "vaccines", "results"),
    )

    /** The first picked keyword that [text] mentions as a whole word, if any. */
    fun firstMatch(text: String, picked: List<String>): String? {
        val t = text.lowercase()
        return picked.firstOrNull { k -> Regex("\\b" + Regex.escape(k.lowercase()) + "\\b").containsMatchIn(t) }
    }
}

/** The keyword picker: groups of chips, a count, and the limit. Used on Home (#) and at the end of the welcome guide. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KeywordPicker(picked: List<String>, modifier: Modifier = Modifier, onChange: (List<String>) -> Unit) {
    Column(modifier.verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Keywords", style = Type.title, modifier = Modifier.weight(1f))
            Text("${picked.size}/${Keywords.MAX}", color = Muted, fontSize = 14.sp)
        }
        Text("Posts that mention them come to Home. Saved on this phone; used only to search posts.", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        Keywords.GROUPS.forEach { (group, list) ->
            Overline(group)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                list.forEach { k ->
                    val on = k in picked
                    val full = !on && picked.size >= Keywords.MAX
                    Box(
                        Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(if (on) Pill else androidx.compose.ui.graphics.Color.Transparent)
                            .border(1.dp, if (on) Pill else Line, RoundedCornerShape(18.dp))
                            .pressable(label = k) { if (!full) onChange(if (on) picked - k else picked + k) }
                            .semantics { role = Role.Checkbox; selected = on }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(k, color = if (on) OnPill else if (full) Muted else TextHi, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal) }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
