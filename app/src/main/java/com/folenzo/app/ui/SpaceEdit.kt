package com.folenzo.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.folenzo.app.communities.CommunitiesEntry
import com.folenzo.app.engine.DocFormat
import com.folenzo.app.engine.extract.CsvReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.viewModelScope

/** The one file being edited, from My Space's list or from the file's own page. */
internal object SpaceEdit {
    var now by mutableStateOf<Editing?>(null)

    fun start(vm: AppViewModel, id: String) {
        vm.viewModelScope.launch {
            val d = vm.document(id)
            now = if (d == null) CommunitiesEntry.editing(id) else {
                // Plain text can be changed whole; for the rest only the name can.
                val text = if (d.format != DocFormat.TXT || CsvReader.isCsv(d.name)) null
                    else withContext(Dispatchers.IO) { runCatching { vm.originals.read(id)?.decodeToString() }.getOrNull() } ?: d.blocks.joinToString("\n") { it.text }
                Editing(id, vm.titleOf(id), Paste.TEXT, text)
            }
        }
    }
}

/** Draws the Edit sheet over whatever page asked for it. */
@Composable
internal fun SpaceEditSheet(vm: AppViewModel) {
    val e = SpaceEdit.now ?: return
    PasteSheet(e, onClose = { SpaceEdit.now = null }) { _, name, body ->
        SpaceEdit.now = null
        if (vm.document(e.id) == null) { CommunitiesEntry.saveEdit(e.id, name, body); return@PasteSheet }
        if (name != vm.titleOf(e.id)) vm.rename(e.id, name)
        if (body != null && body != e.body?.trim()) vm.replaceText(e.id, body) else UndoNote.show("Saved")
    }
}
