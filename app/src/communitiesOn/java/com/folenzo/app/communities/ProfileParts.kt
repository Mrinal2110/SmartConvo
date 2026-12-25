package com.folenzo.app.communities

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.Pill
import com.folenzo.app.ui.Rolling
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.edged
import com.folenzo.app.ui.pressable

/** Loads [photo] once, big enough for the page. */
@Composable
internal fun rememberPortrait(photo: Photo?): ImageBitmap? {
    var out by remember(photo?.at) { mutableStateOf<ImageBitmap?>(null) }
    val px = (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp * androidx.compose.ui.platform.LocalDensity.current.density).toInt()
    LaunchedEffect(photo?.at, px) {
        out = photo?.let { runCatching { Seen.photo(it, px, px) }.getOrNull() }
    }
    return out
}

/** Three large numbers side by side; one with an action opens its list. */
@Composable
internal fun ThreeNumbers(rows: List<Triple<String, String, (() -> Unit)?>>, modifier: Modifier = Modifier, key: String? = null) {
    Row(modifier.fillMaxWidth().edged().padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.forEach { (n, label, open) ->
            Column(Modifier.weight(1f).then(if (open == null) Modifier else Modifier.pressable(label = "$n $label", onClick = open)).heightIn(min = 48.dp)) {
                Rolling(n, FIGURES.copy(fontSize = 22.ds, lineHeight = 26.ds, fontWeight = FontWeight.Bold, color = TextHi), key = key?.let { "$it:${label.substringAfterLast(' ').removeSuffix("s")}" })
                Text(label, fontSize = 12.ds, lineHeight = 15.ds, color = Muted)
            }
        }
    }
}

/** The same totals split between the two places a file can be. */
@Composable
internal fun WhereTheyAre(space: Totals, community: Totals) {
    Column(Modifier.fillMaxWidth()) {
        TableLine("", "My Space", "Community", head = true)
        listOf(Triple("Files", space.files.toLong(), community.files.toLong()), Triple("Pages", space.pages.toLong(), community.pages.toLong()), Triple("Words", space.words, community.words),
            Triple("Pictures", space.pictures.toLong(), community.pictures.toLong()), Triple("Tables", space.tables.toLong(), community.tables.toLong()), Triple("Topics", space.topics.toLong(), community.topics.toLong()),
        ).forEach { (label, a, b) -> TableLine(label, number(a), number(b)) }
    }
}

@Composable
private fun TableLine(label: String, a: String, b: String, head: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = if (head) 4.dp else 8.dp).then(Modifier), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.ds, color = TextHi, modifier = Modifier.weight(1f))
        listOf(a, b).forEach { Text(it, fontSize = if (head) 12.ds else 14.ds, fontWeight = if (head) FontWeight.Normal else FontWeight.SemiBold, color = if (head) Muted else TextHi, textAlign = TextAlign.End, modifier = Modifier.weight(1f)) }
    }
}

/** How many files there are of each kind, as bars against all of them. */
@Composable
internal fun KindBars(kinds: List<Pair<String, Int>>, all: Int) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        kinds.forEach { (label, n) ->
            Column {
                Row { Text(label, fontSize = 12.ds, color = TextHi, modifier = Modifier.weight(1f)); Text("$n", fontSize = 12.ds, fontWeight = FontWeight.SemiBold, color = TextHi) }
                Box(Modifier.padding(top = 5.dp).fillMaxWidth((n.toFloat() / all.coerceAtLeast(1)).coerceIn(0.03f, 1f)).height(4.dp).clip(CircleShape).background(Pill))
            }
        }
    }
}
