package app.smartconvo.communities

import app.smartconvo.ui.ds
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.LocalDockSpace
import app.smartconvo.ui.Muted

/** Settings > Files analytics: how many files, pages, words and the rest you have so far (off the profile: Mrinal, 23 Dec). */
@Composable
internal fun FilesAnalyticsPage(host: CommunitiesHost) {
    val context = LocalContext.current
    var totals by remember { mutableStateOf<MyTotals?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(host.vm.documents) {
        Dore.uid?.let { SpaceTotals.update(context, it, host.vm.documents, host.vm.originals) } // the newest My Space counts first
        runCatching { Api.myTotals() }.onSuccess { totals = it; error = null }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; error = "Couldn't get your numbers. Check your connection." }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        KitTop("Files analytics", host.back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp + LocalDockSpace.current)) {
            val t = totals
            if (t == null) { if (error == null) Spinner() else Status(error, true) }
            else if (t.space.files + t.community.files == 0) Status("Nothing to count yet. Add a file to My Space or post one, and its pages, words and pictures show up here.")
            else {
                Text("Only you can see these numbers.", fontSize = 12.ds, color = Muted, modifier = Modifier.padding(top = 4.dp))
                TotalsSoFar(t)
            }
        }
    }
}
