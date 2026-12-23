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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.engine.library.Hashtags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Hashtags: what the person wants to see on Home, which shows posts that carry one of them. They come from one
 * shared list, the same one posts are given ([Hashtags]). The person's picks are saved on this phone; Home sends them to
 * the cloud only to find posts, and the cloud does not keep them. A person picks up to [MAX].
 * Stored folded: lowercase, words joined by a space ("study notes"); shown as #StudyNotes.
 */
object Keywords {
    const val MAX = 21
    /** Sign-up needs at least this many (round 1, Master 20 Dec), so Home has something to show from day one. */
    const val MIN = 7

    /** The cloud's copy of the list, without the ones an admin hid (Community fills it in); null until it has answered. */
    var cloud by mutableStateOf<List<Pair<String, List<String>>>?>(null)

    /** The list by group: the cloud's copy, else the one in the app. */
    val groups: List<Pair<String, List<String>>> get() = cloud.orEmpty().filter { it.second.isNotEmpty() }.ifEmpty { Hashtags.groups }

    /** Asks the cloud for hashtags that hold what was typed, people's own ones too (Community fills it in). */
    var search: (suspend (String) -> List<String>)? = null

    /** False for a hashtag of the short list that an admin hid. (The cloud drops a hidden one of the longer list itself.) */
    fun offered(k: String): Boolean = k !in short || groups.any { k in it.second }
    private val short: Set<String> by lazy { Hashtags.groups.flatMap { it.second }.toSet() }

    /** "study notes" -> "#StudyNotes". */
    fun tag(k: String): String = "#" + k.split(' ', '-', '_').filter { it.isNotEmpty() }.joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
}

/** The cloud's hashtags for what is being typed, a moment after the typing stops. Empty while it is asked, or without a connection. */
@Composable
internal fun foundHashtags(typed: String): List<String> {
    val want = typed.trim().removePrefix("#").trim()
    var found by remember { mutableStateOf<Pair<String, List<String>>>("" to emptyList()) }
    LaunchedEffect(want) {
        if (want.replace(" ", "").length < 2) return@LaunchedEffect
        delay(300)
        try { found = want to Keywords.search?.invoke(want).orEmpty() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { }
    }
    return if (found.first == want) found.second else emptyList()
}

/**
 * The hashtag picker: a search box, the ones you picked, then the list by group, a count and the limit. Used on Home (#),
 * in Settings and at the end of the welcome guide.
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
    fun matches(k: String) = want.isEmpty() || k.contains(want) || k.replace(" ", "").contains(want.replace(" ", ""))
    val cloud = foundHashtags(find)
    Column(modifier) {
        // The title, the count and the tick stay put while the hashtags scroll.
        Row(verticalAlignment = Alignment.CenterVertically) {
            PanelTitle("Your hashtags", Modifier.weight(1f))
            Text("${picked.size} of ${Keywords.MAX}", color = Muted, fontSize = 13.ds, lineHeight = 19.ds)
            if (onDone != null) Box(
                Modifier.padding(start = 10.dp).size(44.dp).clip(RoundedCornerShape(15.dp)).background(Pill)
                    .pressable(label = "Save hashtags") { onDone(draft) }.semantics { contentDescription = "Save hashtags"; role = Role.Button },
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(app.smartconvo.R.drawable.nk_check), null, Modifier.size(20.dp), tint = OnPill) }
        }
        if (onDone == null) Text("Posts that carry them come to Home. Saved on this phone; used only to find posts.", color = Muted, fontSize = 14.ds, lineHeight = 20.ds, modifier = Modifier.padding(top = 4.dp))
        KitField(find, { find = it.take(40) }, "Find a hashtag", Modifier.padding(top = 12.dp))
        Column(Modifier.verticalScroll(rememberScrollState())) {
            @Composable
            fun Chips(list: List<String>) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    list.forEach { k ->
                        val on = k in picked
                        val full = !on && picked.size >= Keywords.MAX
                        Row(
                            Modifier.height(38.dp).clip(RoundedCornerShape(13.dp)).background(if (on) Pill else Card2)
                                .pressable(label = Keywords.tag(k)) { if (!full) pick(if (on) picked - k else picked + k) }
                                .semantics { role = Role.Checkbox; selected = on }
                                .padding(horizontal = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(Keywords.tag(k), color = if (on) OnPill else if (full) Muted else TextHi, fontSize = 13.5.ds, lineHeight = 19.ds, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            val mine = picked.filter(::matches)
            if (mine.isNotEmpty()) { Overline("Yours"); Chips(mine) }
            var any = mine.isNotEmpty()
            Keywords.groups.forEach { (group, list) ->
                val shown = list.filter { k -> k !in picked && matches(k) }
                if (shown.isNotEmpty()) { any = true; Overline(group); Chips(shown) }
            }
            val others = cloud.filter { k -> k !in picked && Keywords.groups.none { k in it.second } }
            if (others.isNotEmpty()) { any = true; Overline("From people's posts"); Chips(others) }
            if (!any && want.isNotEmpty()) Text("No hashtag like \"${find.trim()}\" yet.", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp))
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * The hashtags of a post being written: dore's suggestions first; "More hashtags" opens a search over every
 * hashtag, with the short list under it. A tap confirms one. Nothing is chosen by itself, and a post carries up to [Hashtags.MAX_ON_POST].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PostHashtags(suggested: List<String>, picked: List<String>, onChange: (List<String>) -> Unit) {
    var all by remember { mutableStateOf(false) }
    var find by remember { mutableStateOf("") }
    val cloud = foundHashtags(find)
    @Composable
    fun Chips(list: List<String>) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        list.forEach { k ->
            val on = k in picked
            KitChip(Keywords.tag(k), on) { if (on) onChange(picked - k) else if (picked.size < Hashtags.MAX_ON_POST) onChange(picked + k) }
        }
    }
    Overline("Hashtags")
    Text("People find your post by these. Tap up to ${Hashtags.MAX_ON_POST}.", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 10.dp))
    Chips((picked + suggested).distinct())
    if (all) {
        KitField(find, { find = it.take(40) }, "Find a hashtag", Modifier.padding(top = 12.dp))
        val want = find.trim().lowercase().removePrefix("#").replace(" ", "")
        if (want.isEmpty()) Hashtags.groups.forEach { (group, list) -> Overline(group); Chips(list.filter(Keywords::offered)) }
        else {
            // The ones that start with the typed letters first.
            val found = Hashtags.all.filter { it.replace(" ", "").contains(want) && Keywords.offered(it) }.plus(cloud).distinct().sortedByDescending { it.replace(" ", "").startsWith(want) }.take(30)
            Overline(if (found.isEmpty()) "No hashtag like that yet" else "Found")
            Chips(found)
        }
    } else {
        QuietButton("More hashtags", Modifier.padding(top = 10.dp)) { all = true }
    }
}
