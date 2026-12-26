package com.folenzo.app.ui

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.folenzo.app.R
import org.json.JSONObject

/** One app on My Space's Code pins screen: the person's own code pin, or one they bookmarked. [line] stands under its name. */
internal class SpaceApp(val id: String, val name: String, val line: String, val at: Long, val changedAt: Long, val leaving: Boolean = false, val open: () -> Unit, val menu: @Composable (Boolean, () -> Unit) -> Unit)

internal enum class AppOrder(val word: String) { OPENED("Recently opened"), CHANGED("Recently changed"), NAME("A to Z") }

/** The order somebody chose for their apps, and when they last opened each. It stays on this phone. Each account has its own. */
internal object SpaceApps {
    private const val PREFS = "folenzo_space_apps"
    private const val MOST = 300
    private var ctx: Context? = null
    private var account: String? = null
    var order by mutableStateOf(AppOrder.OPENED); private set
    var openedAt by mutableStateOf<Map<String, Long>>(emptyMap()); private set

    fun init(context: Context) { ctx = context.applicationContext }
    private fun prefs() = ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Switches to an account's own (null: signed out). */
    fun use(uid: String?) {
        if (uid == account) return
        account = uid; order = AppOrder.OPENED; openedAt = emptyMap()
        uid?.let { prefs()?.getString(it, null) }?.let { raw ->
            runCatching {
                val o = JSONObject(raw); val seen = o.getJSONObject("opened")
                openedAt = seen.keys().asSequence().associateWith { seen.getLong(it) }
                order = AppOrder.valueOf(o.getString("order"))
            }
        }
    }

    fun erase() { val uid = account; use(null); if (uid != null) prefs()?.edit()?.remove(uid)?.apply() }
    fun choose(o: AppOrder) { order = o; keep() }
    fun opened(id: String) { openedAt = (openedAt + (id to System.currentTimeMillis())).entries.sortedByDescending { it.value }.take(MOST).associate { it.key to it.value }; keep() }

    private fun keep() {
        val uid = account ?: return
        prefs()?.edit()?.putString(uid, JSONObject().put("order", order.name).put("opened", JSONObject(openedAt)).toString())?.apply()
    }

    /** One just added stands with the ones just opened, so it isn't lost at the end. */
    fun sorted(apps: List<SpaceApp>): List<SpaceApp> = when (order) {
        AppOrder.OPENED -> apps.sortedByDescending { maxOf(it.at, openedAt[it.id] ?: 0) }
        AppOrder.CHANGED -> apps.sortedByDescending { maxOf(it.at, it.changedAt) }
        AppOrder.NAME -> apps.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }
}

// The picture for an app whose maker chose none: from a word in its name, else always the same one for the same app.
private val FACES = listOf(
    "health|medic|pill|doctor|bmi|blood" to "🩺", "water|drink|hydrat" to "💧", "fit|workout|gym|exercise|weight" to "💪", "sleep" to "😴", "run|runner|temple" to "🏃",
    "bird|flappy|flying|wings" to "🐤", "snake" to "🐍", "chess" to "♟️", "car|race|racing|drive" to "🏎️", "game|play|puzzle|arcade" to "🎮", "coin|money|budget|expense|spend|loan|emi|bill|split|tip" to "💰",
    "grocery|shop|shopping" to "🛒", "recipe|cook|food|meal|kitchen" to "🍳", "habit|streak" to "🔥", "todo|task|list|packing|check" to "✅", "note|journal|diary|write" to "📝",
    "timer|clock|pomodoro|time|stopwatch" to "⏰", "calendar|date|day|planner|plan" to "📅", "calc|calculator|math|maths|table|tables" to "🧮", "quiz|test|exam|study|flash|learn" to "🎓",
    "music|piano|drum|beat|song" to "🎵", "draw|paint|sketch|pixel|colour|color|art" to "🎨", "photo|camera|picture" to "📷", "map|travel|trip|flight" to "🗺️", "weather|rain|sun" to "⛅",
    "birthday|party|invite|wedding" to "🎂", "chart|graph|stats|data" to "📊", "word|words|spell|dictionary" to "🔤", "convert|converter|unit|units|currency" to "🔁", "dice|random|luck" to "🎲",
).flatMap { (words, face) -> words.split("|").map { it to face } }.toMap()
private val OTHERS = listOf("🚀", "🌟", "🧩", "🌈", "🍀", "🪁", "🎈", "🔮", "🐙", "🦊", "🌻", "🍩", "⚡", "🧭", "🪴", "🐳")
private val GROUNDS = listOf(0xFFFFD9D2, 0xFFFFE6B8, 0xFFDDF0C8, 0xFFC9EDE4, 0xFFCFE3FB, 0xFFDEDAFA, 0xFFF6D5EC, 0xFFE4E1DA).map { Color(it) }

internal fun faceOf(id: String, name: String): String =
    name.lowercase().split(Regex("[^\\p{L}]+")).firstNotNullOfOrNull { w -> FACES[w] ?: FACES[w.removeSuffix("s")] } ?: OTHERS[id.hashCode().mod(OTHERS.size)]

@Composable
internal fun AppFace(id: String, name: String, size: Dp) {
    val letters = with(LocalDensity.current) { (size * 0.52f).toSp() } // it grows with the square, not with the phone's text size
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.27f)).background(GROUNDS[id.hashCode().floorDiv(7).mod(GROUNDS.size)]), contentAlignment = Alignment.Center) {
        Text(faceOf(id, name), fontSize = letters, lineHeight = letters * 1.2f, modifier = Modifier.clearAndSetSemantics {})
    }
}

/** One row of the screen, [across] places wide. A tap opens an app, and holding it shows what can be done with it. */
@Composable
internal fun AppRow(apps: List<SpaceApp>, across: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        apps.forEach { a -> androidx.compose.runtime.key(a.id) { OneApp(a, Modifier.weight(1f)) } }
        repeat(across - apps.size) { Spacer(Modifier.weight(1f)) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OneApp(a: SpaceApp, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).combinedClickable(onClickLabel = "Open ${a.name}", onLongClickLabel = "Options for ${a.name}", onLongClick = { menu = true }, onClick = a.open)
                .semantics(mergeDescendants = true) {}.padding(vertical = 8.dp, horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppFace(a.id, a.name, 60.dp)
            Text(a.name, fontSize = 12.ds, lineHeight = 16.ds, fontWeight = FontWeight.Medium, color = TextHi, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            if (a.line.isNotEmpty()) Text(a.line, fontSize = 12.ds, lineHeight = 15.ds, fontWeight = if (a.leaving) FontWeight.SemiBold else FontWeight.Normal, color = if (a.leaving) TextHi else Muted, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        a.menu(menu) { menu = false }
    }
}

/** What the apps are sorted by, and the other ways. */
@Composable
internal fun AppOrderButton(modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(Modifier.heightIn(min = 48.dp).pressable(label = "Change the order") { open = true }.semantics(mergeDescendants = true) { stateDescription = "Sorted by ${SpaceApps.order.word}" }, verticalAlignment = Alignment.CenterVertically) {
            Text(SpaceApps.order.word, fontSize = 13.ds, fontWeight = FontWeight.Medium, color = TextHi)
            Icon(painterResource(R.drawable.nk_next), null, Modifier.padding(start = 4.dp).size(16.dp).rotate(90f), tint = TextHi)
        }
        KitMenu(open, { open = false }) {
            AppOrder.entries.forEach { o ->
                DropdownMenuItem({ Text(o.word, fontSize = 14.ds, color = TextHi) }, { open = false; SpaceApps.choose(o) },
                    trailingIcon = if (o == SpaceApps.order) ({ Icon(painterResource(R.drawable.nk_check), "Chosen", Modifier.size(18.dp), tint = TextHi) }) else null)
            }
        }
    }
}
