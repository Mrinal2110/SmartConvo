package com.folenzo.app.communities

import com.folenzo.app.ui.ds
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.folenzo.app.ui.KitTop
import com.folenzo.app.ui.PillButton
import com.folenzo.app.ui.Serif
import com.folenzo.app.ui.TextHi

/** The Privacy policy ("privacy") or the Terms ("terms"), as staff wrote them in admin panel. Readable before signing in. */
@Composable
internal fun LegalPage(name: String, back: () -> Unit) {
    var text by remember(name) { mutableStateOf<String?>(null) }
    var error by remember(name) { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(name, tries) {
        error = null
        try { text = Api.legal(name) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { error = "This page couldn't be loaded. Check your connection." }
    }
    Column(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 20.dp)) {
        KitTop(if (name == "terms") "Terms" else "Privacy policy", back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            if (text == null && error == null) Spinner()
            error?.let { Status(it, true); PillButton("Try again") { tries++ } }
            text?.lines()?.map(String::trim)?.filter(String::isNotEmpty)?.forEach { line ->
                if (line.startsWith("# ")) Text(line.drop(2), fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.ds, lineHeight = 20.ds, color = TextHi, modifier = Modifier.padding(top = 22.dp, bottom = 4.dp))
                else Text(line, fontSize = 14.ds, lineHeight = 21.ds, color = TextHi, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}
