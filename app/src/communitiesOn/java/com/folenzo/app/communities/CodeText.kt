package com.folenzo.app.communities

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.folenzo.app.R
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.Hairline
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.UndoNote
import com.folenzo.app.ui.ds
import com.folenzo.app.ui.pressable

/** One row of the code: its line's number, or null where a very long line goes on. */
internal class CodeLine(val number: Int?, val text: String)

/** More letters than this in one line go on in the next row: a page squeezed onto one line would be too wide to draw. */
private const val WIDEST = 400

/** The code as rows, exactly as it was written. */
internal fun codeLines(code: String): List<CodeLine> = code.replace("\r\n", "\n").replace('\r', '\n').trimEnd('\n').split("\n").flatMapIndexed { i, line ->
    val s = line.replace("\t", "    ")
    if (s.length <= WIDEST) listOf(CodeLine(i + 1, s)) else s.chunked(WIDEST).mapIndexed { n, part -> CodeLine((i + 1).takeIf { n == 0 }, part) }
}

/** A code pin's own code, in the place where it runs: its type and length, Copy, and every line with its number. */
@Composable
internal fun CodeText(type: String, code: String?, problem: String? = null, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(modifier.fillMaxSize().background(Bg)) {
        if (code == null) { Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.TopCenter) { if (problem == null) Spinner() else Text(problem, fontSize = 14.ds, lineHeight = 20.ds, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 34.dp)) }; return@Column }
        val rows = remember(code) { codeLines(code) }
        Row(Modifier.fillMaxWidth().height(44.dp).padding(start = 18.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$type · ${count(rows.count { it.number != null }, "line")}", fontSize = 12.ds, color = Muted, modifier = Modifier.weight(1f))
            Row(
                Modifier.fillMaxHeight().pressable(label = "Copy the code") {
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Code", code))
                    UndoNote.show("Code copied")
                }.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(painterResource(R.drawable.nk_copy), null, Modifier.size(16.dp), tint = TextHi)
                Text("Copy", fontSize = 13.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
            }
        }
        Hairline()
        val style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.ds, lineHeight = 21.ds, color = TextHi)
        val measure = rememberTextMeasurer()
        val letter = remember(style) { measure.measure("0".repeat(20), style, softWrap = false).size.width / 20f }
        val aside = rememberScrollState()
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val wide = with(LocalDensity.current) { (rows.maxOf { it.text.length } * letter).toDp() } + NUMBERS + 18.dp + 2.dp
            val least = maxWidth
            // All of it goes sideways together, and the numbers stay at the edge.
            Box(Modifier.fillMaxSize().horizontalScroll(aside)) {
                LazyColumn(Modifier.width(maxOf(wide, least)).fillMaxHeight(), contentPadding = PaddingValues(top = 10.dp, bottom = 16.dp)) {
                    itemsIndexed(rows) { _, r ->
                        Box {
                            Text(r.text, Modifier.padding(start = NUMBERS), style = style, softWrap = false, maxLines = 1)
                            Text(r.number?.toString().orEmpty(), Modifier.offset { IntOffset(aside.value, 0) }.width(NUMBERS).background(Bg).padding(end = 12.dp).clearAndSetSemantics {}, style = style.copy(fontSize = 12.ds, color = Muted, textAlign = TextAlign.End), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

private val NUMBERS = 46.dp
