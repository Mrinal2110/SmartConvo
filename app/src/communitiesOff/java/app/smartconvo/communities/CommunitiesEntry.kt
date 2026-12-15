package app.smartconvo.communities

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

object CommunitiesEntry {
    fun init(app: Application) = Unit
    fun event(event: Event) = Unit
    @Composable fun Updates(open: () -> Unit) = Unit
    @Composable fun Screen(back: () -> Unit) {
        Column(Modifier.padding(24.dp)) {
            Text("Communities", style = MaterialTheme.typography.headlineLarge)
            Text("This edition works offline. Use the connected beta to follow friends and share readings.")
            TextButton(onClick = back) { Text("Back to DoRe") }
        }
    }
}
