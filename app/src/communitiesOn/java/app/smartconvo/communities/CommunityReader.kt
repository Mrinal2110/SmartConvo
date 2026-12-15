package app.smartconvo.communities

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.data.PdfBoxTextSource
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.DocumentRevision
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.extract.ImportException
import app.smartconvo.engine.library.*
import app.smartconvo.engine.qa.AnswerEngine
import kotlinx.coroutines.*

/** A separate in-memory library prevents accidental cross-search with My Space. */
internal class CommunityReading(val revision: DocumentRevision, val engine: AnswerEngine) {
    companion object {
        fun open(name: String, bytes: ByteArray): CommunityReading {
            val lib = Library("community", InMemoryStore())
            val extracted = Importer.extract(name, bytes, PdfBoxTextSource())
            return when (val result = lib.add(extracted)) {
                is CommitResult.Committed -> CommunityReading(result.revision, AnswerEngine(lib))
                is CommitResult.Rejected -> throw ImportException(result.reason)
            }
        }
    }
}

@Composable
internal fun PublicationPage(p: Publication, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf<CommunityReading?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<AnswerRecord?>(null) }
    var sending by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        error = null
        try {
            reading = withContext(Dispatchers.IO) {
                CommunityReading.open(if (p.kind == "text") "Post.txt" else fileName(p), Api.download(p))
            }
            CommunitiesEntry.event(Event.PUBLICATION_OPEN)
        } catch (e: CancellationException) { throw e }
        catch (e: ImportException) { error = e.reason }
        catch (e: ApiError) { error = if (e.code == 403) "Follow this community to read it." else e.message }
        catch (_: Exception) { error = "Couldn’t open this reading." }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            TextButton(onClick = back) { Text("Back") }
            Text(p.title, style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Serif)
            Text(p.communityName)
            TextButton(onClick = { reporting = true }) { Text("Report publication") }
        }
        val book = reading
        if (book == null) {
            item {
                if (error == null) CircularProgressIndicator() else {
                    Text(error.orEmpty())
                    TextButton(onClick = { retry++ }) { Text("Try again") }
                }
            }
        } else {
            item {
                OutlinedTextField(question, { question = it.take(500); answer = null },
                    Modifier.fillMaxWidth(), enabled = !asking, label = { Text("Ask on this device") })
                Button(enabled = !asking && question.isNotBlank(), onClick = {
                    asking = true
                    scope.launch {
                        try {
                            val result = withContext(Dispatchers.Default) { book.engine.ask(question.trim()) }
                            answer = result
                            CommunitiesEntry.event(Event.answer(result.outcome))
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { answer = null; error = "Couldn’t check this question." }
                        finally { asking = false }
                    }
                }) { Text(if (asking) "Checking…" else "Ask DoRe") }
                answer?.let { result ->
                    Text(result.display, style = MaterialTheme.typography.titleMedium)
                    result.citations.forEach { Text(it.label() + "\n“" + it.blockText + "”") }
                } ?: error?.let { Text(it) }
                TextButton(enabled = question.isNotBlank() && !asking, onClick = { sending = true }) { Text("Ask publisher privately…") }
                HorizontalDivider()
            }
            items(book.revision.blocks) { Text(it.text, fontSize = 19.sp, lineHeight = 29.sp, fontFamily = FontFamily.Serif) }
        }
    }
    if (sending) AskPublisherDialog(Link(p.id, p.sha256, p.title, p.communityName), question.trim()) { sending = false }
    if (reporting) ReportDialog("publication", p.id) { reporting = false }
}
