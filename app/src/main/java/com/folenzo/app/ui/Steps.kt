package com.folenzo.app.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The back swipe for something that lies over a page. [onSwipe] gets 0 to 1 while the finger moves, so it can move along;
 * then [onBack] when it is let go, or [onCancel] when the finger returns. The back button calls [onBack] alone.
 */
@Composable
internal fun BackSwipe(enabled: Boolean = true, onSwipe: suspend (Float) -> Unit, onCancel: suspend () -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    PredictiveBackHandler(enabled) { swipe ->
        try { swipe.collect { onSwipe(it.progress) } } catch (e: CancellationException) { scope.launch { onCancel() }; throw e }
        onBack()
    }
}

/**
 * The steps inside one page, such as writing and Preview. They move exactly as the app's pages do ([PageMotion]): the next
 * one comes in from the right, back goes out to the right, and the back swipe follows the finger. [canGoBack] false keeps
 * the person here while something is being sent.
 */
@Composable
internal fun Steps(step: Int, onBack: () -> Unit, modifier: Modifier = Modifier, canGoBack: Boolean = true, content: @Composable (Int) -> Unit) {
    val reduce = LocalReduceMotion.current
    val state = remember { SeekableTransitionState(step) }
    LaunchedEffect(step) { if (state.currentState != step || state.targetState != step) if (reduce) state.snapTo(step) else state.animateTo(step) }
    BackSwipe(step > 0, onSwipe = { if (canGoBack && !reduce) state.seekTo(it, step - 1) }, onCancel = { state.animateTo(step) }) { if (canGoBack) onBack() }
    rememberTransition(state, "steps").AnimatedContent(
        modifier.fillMaxSize(), transitionSpec = { if (targetState >= initialState) PageMotion.forward(reduce) else PageMotion.back(reduce) },
    ) { at -> Box(Modifier.fillMaxSize().background(Bg)) { content(at) } }
}
