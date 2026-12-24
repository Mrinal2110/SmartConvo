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

    /** Hashtags with at least one live post, by group, as the cloud last said (Community fills it in); null until it has answered. */
    var cloud by mutableStateOf<List<Pair<String, List<String>>>?>(null)
    /** Hashtags an admin hid: never offered, picked or shown. */
    var hidden by mutableStateOf<Set<String>>(emptySet())
    /** Words an admin added to the list since this app was made: hashtag to its group. */
    var added by mutableStateOf<Map<String, String>>(emptyMap())

    /**
     * What people choose and browse: only hashtags somebody posted with (Mrinal, 23 Dec), so none of them opens an empty
     * Home. One comes with its first live post and goes with its last. Empty groups are not there.
     */
    val groups: List<Pair<String, List<String>>> get() {
        val live = cloud.orEmpty().map { (n, l) -> n to l.filter(::offered) }.filter { it.second.isNotEmpty() }
        val tags = live.flatMap { it.second }.toSet()
        val known = HASHTAG_TOPICS.map { (n, l) -> n to l.filter { it in tags } }.filter { it.second.isNotEmpty() }
        val placed = known.flatMap { it.second }.toSet()
        return known + live.map { (n, l) -> n to l.filter { it !in placed } }.filter { it.second.isNotEmpty() }
    }
    fun busiest(l: List<String>): List<String> = l.sortedByDescending { posts[it] ?: 0 }

    /** Asks the cloud for hashtags that hold what was typed, people's own ones too (Community fills it in). */
    var search: (suspend (String) -> List<String>)? = null

    /** How many posts each hashtag has, once the cloud has said (Community fills it in). */
    var posts by mutableStateOf<Map<String, Int>>(emptyMap())
    /** Asks the cloud for [cloud] and [posts] (Community fills it in). */
    var load: (suspend () -> Unit)? = null

    fun offered(k: String): Boolean = k !in hidden

    /** For a post being written: the whole list, used or not, that holds what was typed; those that start with it first. */
    fun listed(typed: String): List<String> {
        val want = typed.trim().lowercase().removePrefix("#").replace(" ", "")
        if (want.length < 2) return emptyList()
        return (listOfNotNull(Hashtags.typed(want)?.takeIf { it in Hashtags.all || it in added }) + (Hashtags.all + added.keys).filter { it.replace(" ", "").contains(want) }.sortedByDescending { it.replace(" ", "").startsWith(want) })
            .distinct().filter(::offered)
    }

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
    Text("People find your post by these. Tap up to ${Hashtags.MAX_ON_POST}.", color = Muted, fontSize = 12.ds, modifier = Modifier.padding(bottom = 10.dp))
    Chips((picked + suggested).distinct())
    if (all) {
        KitField(find, { find = it.take(40) }, "Find a hashtag", Modifier.padding(top = 12.dp))
        val want = find.trim().lowercase().removePrefix("#").replace(" ", "")
        if (want.isEmpty()) Hashtags.groups.forEach { (group, list) -> Overline(group); Chips(list.filter(Keywords::offered)) }
        else {
            val found = (Keywords.listed(find) + cloud).distinct().take(30)
            Overline(if (found.isEmpty()) "No hashtag like that yet" else "Found")
            Chips(found)
        }
    } else {
        QuietButton("More hashtags", Modifier.padding(top = 10.dp)) { all = true }
    }
}
