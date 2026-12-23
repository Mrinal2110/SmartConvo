package app.smartconvo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.communities.CommunitiesEntry

/** What can be pasted, or written by hand. [ending] is the file it becomes. */
internal enum class Paste(val label: String, val ending: String, val unnamed: String) {
    WEB("Web page", "html", "Pasted code"), PYTHON("Python", "py", "Pasted code"), TEXT("Text", "txt", "Note")
}

/** Script on its own becomes a page that runs it. */
internal fun asPage(code: String) = if (Regex("(?i)<[a-z!]").containsMatchIn(code)) code else "<!doctype html>\n<body>\n<script>\n$code\n</script>"

private const val EXAMPLE_NAME = "Packing list"
private const val EXAMPLE = "Packing list\nTwo shirts and one warm jacket.\nPhone charger, torch and water bottle.\nTickets, printed."

/** A file of the person's own being changed. [body] is null when only its name can be (Word, Excel,
 * PDF). [wrap]: a web page, so script on its own is put in one. */
internal class Editing(val id: String, val name: String, val kind: Paste, val body: String?, val wrap: Boolean = false)

/**
 * Paste text into My Space, or change a file that is already there. New code goes through the one code box instead. New text
 * is shown before it can be added. [onSave] gets the kind, the name and the words (null when only the name can change).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun PasteSheet(edit: Editing? = null, onClose: () -> Unit, onSave: (Paste, String, String?) -> Unit) {
    val kind = edit?.kind ?: Paste.TEXT
    var name by rememberSaveable { mutableStateOf(edit?.name.orEmpty()) }
    var body by rememberSaveable { mutableStateOf(edit?.body.orEmpty()) }
    /** What Preview last ran. Changing the words takes it away, and Add with it. */
    var ran by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    fun changed() { ran = null; problem = null }
    fun run() {
        focus.clearFocus()
        problem = null
        ran = body.trim().ifEmpty { UndoNote.show("Paste something first"); null }
    }
    val nameOnly = edit != null && edit.body == null
    Panel(onDismissRequest = onClose, grip = false) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 26.dp)) {
            PanelTitle(if (edit != null) "Edit" else "Paste")
            FieldName("Name")
            Field(name, { name = it.replace('\n', ' ').take(60) }, "Name", single = true)
            if (nameOnly) Text("Only the name can be changed here.", fontSize = 14.ds, color = Muted, modifier = Modifier.padding(top = 10.dp))
            else {
                val what = if (kind == Paste.TEXT) "Text" else "Code"
                FieldName(what)
                Field(body, { body = it; if (edit == null) changed() }, what, single = false, code = kind != Paste.TEXT)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (edit == null) PanelButton("Use an example", main = false, Modifier.weight(1f)) { name = EXAMPLE_NAME; body = EXAMPLE; run() }
                    PanelButton("Preview", main = edit == null, Modifier.weight(1f)) { run() }
                }
                ran?.let { r ->
                    Box(Modifier.fillMaxWidth().padding(top = 12.dp).height(220.dp).clip(RoundedCornerShape(16.dp)).background(Card2).border(1.dp, Line, RoundedCornerShape(16.dp))) {
                        CommunitiesEntry.Preview(kind.ending, if (kind == Paste.WEB) asPage(r) else r) { problem = it }
                    }
                }
                problem?.let {
                    Text("The code has a problem: ${it.take(160)}", fontSize = 13.5.ds, lineHeight = 19.ds, color = Danger, modifier = Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
            if (edit != null || ran != null) PanelButton(if (edit != null) "Save" else "Add to My Space", main = true, Modifier.fillMaxWidth().padding(top = 10.dp)) {
                val words = body.trim()
                if (edit != null && (name.isBlank() || (!nameOnly && words.isEmpty()))) { UndoNote.show("Nothing to save yet"); return@PanelButton }
                onSave(kind, name.trim().ifEmpty { kind.unnamed }, if (nameOnly) null else if (if (edit != null) edit.wrap else kind == Paste.WEB) asPage(words) else words)
            }
        }
    }
}

@Composable
private fun FieldName(text: String) = Text(text, fontSize = 13.ds, lineHeight = 19.ds, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.padding(top = 10.dp, bottom = 5.dp))

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, single: Boolean, code: Boolean = false) = BasicTextField(
    value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = label }, singleLine = single,
    textStyle = TextStyle(color = TextHi, fontSize = 16.ds, lineHeight = 23.ds, fontFamily = if (single) Sans else FontFamily.Monospace),
    keyboardOptions = if (code) KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false) else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    cursorBrush = SolidColor(TextHi),
    decorationBox = { inner -> Box(Modifier.heightIn(min = if (single) 46.dp else 163.dp, max = if (single) 46.dp else 260.dp).clip(RoundedCornerShape(14.dp)).background(Bg).border(1.dp, Line, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 11.dp), contentAlignment = if (single) Alignment.CenterStart else Alignment.TopStart) { inner() } },
)
