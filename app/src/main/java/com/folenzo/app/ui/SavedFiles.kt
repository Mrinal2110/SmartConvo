package com.folenzo.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folenzo.app.R
import kotlinx.coroutines.delay

/**
 * A file bookmarked in Community, as My Space lists it. Nothing is downloaded: the row holds only its name and where
 * it came from, and the file is read from the cloud when it is opened. [id] is for [CommunitiesEntry] to open it by;
 * [docId] is its copy among folenzo's documents once it was downloaded.
 */
data class SavedFile(val id: String, val name: String, val type: String, val community: String, val savedAtMillis: Long, val docId: String? = null,
    /** "Web page", "Python" or "Picture"; empty for a document. */
    val what: String = "",
    /** Its maker removed it: the time its row goes too. Null for a file that is still there. */
    val leavesAtMillis: Long? = null,
    /** It runs when it is opened. */ val pin: Boolean = false,
    /** Its maker changed it: the post with the new one. */ val newId: String? = null,
    /** Written in the app, not a file: it stands under Articles. */ val article: Boolean = false)

/** The short message at the bottom of the app after a bookmark changes, with Undo. One at a time. */
object UndoNote {
    data class Note(val text: String, val undo: (() -> Unit)?)

    var now by mutableStateOf<Note?>(null)
        private set

    fun show(text: String, undo: (() -> Unit)? = null) { now = Note(text, undo) }
    fun clear() { now = null }
}

internal const val UNDO_MS = 5_000L

/** Draws [UndoNote] above the dock, over whatever page is open. */
@Composable
internal fun UndoBar() {
    val note = UndoNote.now ?: return
    LaunchedEffect(note) { delay(UNDO_MS); if (UndoNote.now === note) UndoNote.clear() }
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = DOCK_SPACE + 12.dp), contentAlignment = Alignment.BottomCenter) {
        Row(
            Modifier.fillMaxWidth().soft(RoundedCornerShape(10.dp), high = true).clip(RoundedCornerShape(10.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(10.dp)).heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(note.text, color = TextHi, fontSize = 13.ds, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
            note.undo?.let { undo ->
                Box(Modifier.height(48.dp).pressable(label = "Undo") { UndoNote.clear(); undo() }.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.height(30.dp).clip(RoundedCornerShape(6.dp)).background(Pill).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                        Text("Undo", color = OnPill, fontWeight = FontWeight.Medium, fontSize = 13.ds)
                    }
                }
            }
        }
    }
}

/** A bookmarked file in a list: tap to open it, tap the bookmark to take it out. */
@Composable
internal fun SavedFileRow(f: SavedFile, at: String, modifier: Modifier = Modifier, onRemove: () -> Unit, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 62.dp).pressable(label = "Open ${f.name}", onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TypeSquare(f.type)
        Column(Modifier.weight(1f).padding(start = 11.dp, top = 8.dp, bottom = 8.dp)) {
            Text(f.name, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 14.ds, color = TextHi, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(f.community, at).filter { it.isNotBlank() }.joinToString(" · "), fontSize = 12.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp))
        }
        KitIconButton(R.drawable.nk_save_on, "Remove the bookmark on ${f.name}", size = 18, onClick = onRemove)
    }
}
