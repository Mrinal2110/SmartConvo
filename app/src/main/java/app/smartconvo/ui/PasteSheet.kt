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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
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

private val EXAMPLES = mapOf(
    Paste.TEXT to ("Packing list" to "Packing list\nTwo shirts and one warm jacket.\nPhone charger, torch and water bottle.\nTickets, printed."),
    Paste.PYTHON to ("Times table" to "number = 7\nfor i in range(1, 11):\n    print(f\"{number} x {i} = {number * i}\")"),
    Paste.WEB to ("Colour button" to """<button id="b">Tap me</button>
<style>
  body { display: grid; place-items: center; height: 100vh; margin: 0; transition: .3s }
  button { font: 700 22px system-ui; padding: 16px 28px; border-radius: 16px }
</style>
<script>
  b.onclick = () =>
    document.body.style.background = "hsl(" + Math.random() * 360 + " 80% 65%)";
</script>"""),
)

/** A file of the person's own being changed. [body] is null when only its name can be (Word, Excel,
 * PDF). [wrap]: a web page, so script on its own is put in one. */
internal class Editing(val id: String, val name: String, val kind: Paste, val body: String?, val wrap: Boolean = false)

/**
 * Paste text or code into My Space, or change a file that is already there. New text or code runs before it can be added,
 * so the person sees what it does. [onSave] gets the kind, the name and the words (null when only the name can change).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun PasteSheet(edit: Editing? = null, onClose: () -> Unit, onSave: (Paste, String, String?) -> Unit) {
    val kinds = if (CommunitiesEntry.ENABLED) Paste.entries else listOf(Paste.TEXT)
    var kind by rememberSaveable { mutableStateOf(edit?.kind ?: kinds.first()) }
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
    Panel(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 22.dp)) {
            Text(if (edit != null) "Edit" else "Paste", style = Type.title)
            if (edit == null && kinds.size > 1) Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                kinds.forEach { k ->
                    val on = k == kind
                    Box(
                        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(13.dp)).background(if (on) Pill else Card2)
                            .pressable(label = k.label) { if (!on) { kind = k; changed() } }.semantics { role = Role.Button; selected = on }.padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(k.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (on) OnPill else TextHi) }
                }
            }
            FieldName("Name")
            Field(name, { name = it.replace('\n', ' ').take(60) }, "Name", single = true)
            if (nameOnly) Text("Only the name can be changed here.", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 10.dp))
            else {
                val what = if (kind == Paste.TEXT) "Text" else if (edit != null) "Code" else "Text or code"
                FieldName(what)
                Field(body, { body = it; if (edit == null) changed() }, what, single = false, code = kind != Paste.TEXT)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (edit == null) SheetPill("Use an example", main = false, Modifier.weight(1f)) { EXAMPLES.getValue(kind).let { (n, b) -> name = n; body = b }; run() }
                    SheetPill("Preview", main = edit == null, Modifier.weight(1f)) { run() }
                }
                ran?.let { r ->
                    Box(Modifier.fillMaxWidth().padding(top = 12.dp).height(280.dp).clip(RoundedCornerShape(16.dp)).background(Card2).border(1.dp, Line, RoundedCornerShape(16.dp))) {
                        CommunitiesEntry.Preview(kind.ending, if (kind == Paste.WEB) asPage(r) else r) { problem = it }
                    }
                }
                problem?.let {
                    Text("The code has a problem: ${it.take(160)}", fontSize = 13.5.sp, lineHeight = 19.sp, color = Danger, modifier = Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
            if (edit != null || ran != null) SheetPill(if (edit != null) "Save" else "Add to My Space", main = true, Modifier.fillMaxWidth().padding(top = 14.dp)) {
                val words = body.trim()
                if (edit != null && (name.isBlank() || (!nameOnly && words.isEmpty()))) { UndoNote.show("Nothing to save yet"); return@SheetPill }
                onSave(kind, name.trim().ifEmpty { kind.unnamed }, if (nameOnly) null else if (if (edit != null) edit.wrap else kind == Paste.WEB) asPage(words) else words)
            }
        }
    }
}

@Composable
private fun FieldName(text: String) = Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.padding(top = 16.dp, bottom = 7.dp))

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, single: Boolean, code: Boolean = false) = BasicTextField(
    value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = label }, singleLine = single,
    textStyle = TextStyle(color = TextHi, fontSize = if (code) 13.5.sp else 15.sp, lineHeight = if (code) 19.sp else 21.sp, fontFamily = if (code) FontFamily.Monospace else Sans),
    keyboardOptions = if (code) KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false) else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    cursorBrush = SolidColor(TextHi),
    decorationBox = { inner -> Box(Modifier.heightIn(min = if (single) 48.dp else 140.dp, max = if (single) 48.dp else 260.dp).clip(RoundedCornerShape(14.dp)).background(Card2).padding(horizontal = 14.dp, vertical = 13.dp), contentAlignment = if (single) Alignment.CenterStart else Alignment.TopStart) { inner() } },
)

@Composable
private fun SheetPill(text: String, main: Boolean, modifier: Modifier, onClick: () -> Unit) = Box(
    modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(15.dp)).background(if (main) Pill else Card2).pressable(label = text, onClick = onClick).semantics { role = Role.Button },
    contentAlignment = Alignment.Center,
) { Text(text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = if (main) OnPill else TextHi) }
