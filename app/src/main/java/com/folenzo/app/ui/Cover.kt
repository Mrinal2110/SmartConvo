package com.folenzo.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * What lies over the whole app: an opened file. It is drawn by the root ([Covers]) and not where it is asked for, so it
 * covers the tab bar and the status bar, a file can grow to the whole screen without starting again, and notes such as
 * "Added" still show on top of it.
 */
internal object Covered {
    val list = mutableStateListOf<Pair<Any, @Composable () -> Unit>>()
}

/** Shows [content] over the whole app for as long as this is composed. */
@Composable
internal fun Cover(content: @Composable () -> Unit) {
    val now by rememberUpdatedState(content)
    val id = remember { Any() }
    DisposableEffect(id) {
        Covered.list += id to { now() }
        onDispose { Covered.list.removeAll { it.first === id } }
    }
}

@Composable
internal fun Covers() = Covered.list.forEach { (id, content) -> key(id) { content() } }
