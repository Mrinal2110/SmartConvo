package app.smartconvo.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.smartconvo.engine.eval.AccuracyCheck
import app.smartconvo.engine.eval.AccuracyCheck.label
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings > Testing > Accuracy check. The person imports their documents as usual (scans are read by the phone's
 * OCR), then picks a questions file. Every question is asked on its own and scored right, not sure or wrong, with
 * the step that failed. The report can be saved as a Markdown file wherever the person chooses. Nothing is uploaded.
 */
@Composable
fun AccuracyCheckScreen(vm: AppViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0 to 0) }
    var report by remember { mutableStateOf<AccuracyCheck.Report?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        val r = report ?: return@rememberLauncherForActivityResult
        if (uri != null) scope.launch(Dispatchers.IO) {
            val ok = runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(r.markdown().toByteArray()) } != null }.getOrDefault(false)
            withContext(Dispatchers.Main) { if (!ok) error = "The report couldn't be saved there." }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            error = null; report = null; running = true; progress = 0 to 0
            val text = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull() }
            val r = if (text == null) null else vm.accuracyCheck(text) { done, total -> scope.launch(Dispatchers.Main) { progress = done to total } }
            running = false
            when {
                text == null -> error = "That file couldn't be opened."
                r == null -> error = "Your documents aren't loaded yet. Try again in a moment."
                r.total == 0 -> error = "No questions found. Each line needs: document, question, phrase from the right line, page (optional), separated by tabs."
                else -> report = r
            }
        }
    }

    Dialog(onDismissRequest = { if (!running) onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FullScreen {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 22.dp)) {
                KitTop("Accuracy check", if (running) null else onClose, subtitle = "${vm.documents.size} documents on this phone", edge = 22.dp)
                val r = report
                if (r == null) {
                    Text(
                        "Import the documents first. Then pick a questions file (plain text, one question per line): " +
                            "document, question, a few words from the line that answers it, and the page, separated by tabs. " +
                            "Write NOT IN DOC when the documents don't answer it. Nothing leaves this phone.",
                        fontSize = 14.sp, color = Muted,
                    )
                    Spacer(Modifier.height(16.dp))
                    if (running) {
                        val (done, total) = progress
                        Text(if (total == 0) "Starting…" else "Question $done of $total", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(progress = { if (total == 0) 0f else done.toFloat() / total }, modifier = Modifier.fillMaxWidth(), color = Pill, trackColor = Line)
                    } else {
                        TextButton(onClick = { pick.launch(arrayOf("text/*", "application/octet-stream")) }) {
                            Text("Choose questions file", color = Pill, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                    }
                } else {
                    Text(r.summary(), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (r.passes) Ok else Danger)
                    if (r.results.any { it.stage != null }) Text(
                        "Misses: reading the file ${r.stageCount(AccuracyCheck.Stage.READING)} · finding the line ${r.stageCount(AccuracyCheck.Stage.FINDING)} · picking the line ${r.stageCount(AccuracyCheck.Stage.PICKING)}",
                        fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 4.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { save.launch("dore-accuracy-report.md") }) { Text("Save report", color = Pill, fontWeight = FontWeight.Bold) }
                        TextButton(onClick = { pick.launch(arrayOf("text/*", "application/octet-stream")) }) { Text("Run again", color = Pill, fontWeight = FontWeight.Bold) }
                    }
                    r.skipped.forEach { Text(it, fontSize = 12.sp, color = Muted) }
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
                        itemsIndexed(r.results) { i, res -> ResultRow(i + 1, res) }
                    }
                }
                error?.let { Text(it, color = Danger, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp)) }
            }
        }
    }
}

@Composable
private fun ResultRow(n: Int, r: AccuracyCheck.Result) {
    val tone: Color = when (r.verdict) {
        AccuracyCheck.Verdict.RIGHT -> Ok
        AccuracyCheck.Verdict.NOT_SURE -> Muted
        AccuracyCheck.Verdict.WRONG -> Danger
    }
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(14.dp)).background(Card)
            .border(1.dp, Line, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text("$n · ${r.verdict.label()}" + (r.problem ?: r.stage?.label())?.let { " · $it" }.orEmpty(), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = tone)
        Text(r.question.question, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp))
        Text("Expected: " + r.question.expected + (r.question.page?.let { " (page $it)" } ?: ""), fontSize = 13.sp, color = Muted)
        if (r.answer.isNotBlank()) Text("dore: " + r.answer.take(200), fontSize = 13.sp, maxLines = 4)
        if (r.cited.isNotBlank()) Text(r.cited, fontSize = 12.sp, color = Muted, maxLines = 3)
    }
}
