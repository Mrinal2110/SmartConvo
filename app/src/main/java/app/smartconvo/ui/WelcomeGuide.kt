package app.smartconvo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private class Slide(val title: String, val body: String, val icon: Int)

private val SLIDES = listOf(
    Slide("Ask your files anything", "PDFs, Word, sheets, slides or a photo of a page. dore answers with the exact passage, and lights it up on the page behind the chat.", app.smartconvo.R.drawable.nk_chat),
    Slide("Your files stay on this phone", "My Space is yours alone. dore reads your files on the phone, with no internet needed. Nothing leaves the phone unless you upload it to Community.", app.smartconvo.R.drawable.nk_stack),
    Slide("Upload to share, follow to learn", "Only what you upload goes to the cloud, for your followers to read and ask. Follow a community or a person to see their new uploads under Community > Following.", app.smartconvo.R.drawable.nk_people),
    Slide("Pick what you care about", "Choose ${Keywords.MIN} to ${Keywords.MAX} hashtags. Uploads that carry them come to your Home. Your hashtags stay on this phone.", app.smartconvo.R.drawable.nk_tag),
)

/** One welcome slide: round icon, title, body. */
@Composable
private fun SlidePage(s: Slide, iconDp: Int = 96, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(iconDp.dp).clip(CircleShape).background(Tint), contentAlignment = Alignment.Center) {
            Icon(painterResource(s.icon), null, Modifier.size((iconDp * 0.42f).dp), tint = TextHi)
        }
        Spacer(Modifier.height(if (iconDp >= 96) 32.dp else 16.dp))
        Text(s.title, style = if (iconDp >= 96) Type.title else Type.title.copy(fontSize = 20.sp, lineHeight = 26.sp), color = TextHi, textAlign = TextAlign.Center)
        Text(s.body, fontSize = if (iconDp >= 96) 16.sp else 14.sp, lineHeight = if (iconDp >= 96) 23.sp else 20.sp, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
    }
}

/**
 * The welcome slides on the Sign in page, where the picture was (handoff 19 Dec): swipe them, tap a dot, or let them
 * move on by themselves every [autoMs] ms.
 */
@Composable
internal fun WelcomeSlides(modifier: Modifier = Modifier, autoMs: Long = 4_000L) {
    val pager = rememberPagerState { SLIDES.size }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager.currentPage, pager.isScrollInProgress) {
        if (pager.isScrollInProgress) return@LaunchedEffect
        kotlinx.coroutines.delay(autoMs)
        pager.animateScrollToPage((pager.currentPage + 1) % SLIDES.size)
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i -> SlidePage(SLIDES[i], modifier = Modifier.fillMaxSize()) }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.Center) {
            repeat(SLIDES.size) { i ->
                Box(Modifier.size(28.dp).pressable(label = "Slide ${i + 1}") { scope.launch { pager.animateScrollToPage(i) } }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(if (i == pager.currentPage) 18.dp else 7.dp, 7.dp).clip(CircleShape).background(if (i == pager.currentPage) Pill else Line))
                }
            }
        }
    }
}

/**
 * The welcome guide, once, after a new account's profile or a first sign-in on this phone. Since the 19 Dec handoff
 * the four slides live on the Sign in page, so a new account goes straight to the hashtag picker; [slides] = true
 * (Settings > Welcome guide > Show again) still shows the four swipes first. Skip goes straight to the picker.
 */
@Composable
internal fun WelcomeGuide(vm: AppViewModel, slides: Boolean = true) {
    val shown = if (slides) SLIDES else emptyList()
    val pages = shown.size + 1
    val pager = rememberPagerState { pages }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages - 1
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            if (!last) TextButton(onClick = { scope.launch { pager.animateScrollToPage(pages - 1) } }) { Text("Skip", color = Muted) }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
            if (i < shown.size) SlidePage(shown[i], modifier = Modifier.fillMaxSize()) else KeywordPicker(vm.keywords, Modifier.fillMaxSize().padding(horizontal = 20.dp)) { vm.updateKeywords(it) }
        }
        if (pages > 1) Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center) {
            repeat(pages) { i ->
                Box(Modifier.padding(horizontal = 4.dp).size(if (i == pager.currentPage) 18.dp else 7.dp, 7.dp).clip(CircleShape).background(if (i == pager.currentPage) Pill else Line))
            }
        }
        // Round 1 (Master, 20 Dec): at least Keywords.MIN hashtags before Continue. A meter fills as they are picked.
        val need = (Keywords.MIN - vm.keywords.size).coerceAtLeast(0)
        if (last) androidx.compose.material3.LinearProgressIndicator(
            progress = { (vm.keywords.size / Keywords.MIN.toFloat()).coerceAtMost(1f) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 10.dp).height(4.dp).clip(CircleShape),
            color = Pill, trackColor = Line,
        )
        PillButton(
            when { last -> if (need > 0) "Pick $need more" else "Continue"; pager.currentPage == shown.size - 1 -> "Pick hashtags"; else -> "Next" },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp).height(52.dp),
            enabled = !last || need == 0,
        ) {
            if (last) vm.finishWelcome() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
        }
    }
}
