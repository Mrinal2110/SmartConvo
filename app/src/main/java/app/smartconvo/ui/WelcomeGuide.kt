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
    Slide("Pick what you care about", "Choose up to ${Keywords.MAX} hashtags. Uploads that carry them come to your Home. Your hashtags stay on this phone.", app.smartconvo.R.drawable.nk_tag),
)

/**
 * The welcome guide, once, after a new account's profile or a first sign-in on this phone: four swipes on what dore
 * does, what stays on the phone and what leaves it, then the keyword picker. Skip goes straight to the picker.
 */
@Composable
internal fun WelcomeGuide(vm: AppViewModel) {
    val pages = SLIDES.size + 1
    val pager = rememberPagerState { pages }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages - 1
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            if (!last) TextButton(onClick = { scope.launch { pager.animateScrollToPage(pages - 1) } }) { Text("Skip", color = Muted) }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
            if (i < SLIDES.size) {
                val s = SLIDES[i]
                Column(Modifier.fillMaxSize().padding(horizontal = 32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(96.dp).clip(CircleShape).background(Tint), contentAlignment = Alignment.Center) {
                        Icon(painterResource(s.icon), null, Modifier.size(40.dp), tint = TextHi)
                    }
                    Spacer(Modifier.height(32.dp))
                    Text(s.title, style = Type.title, color = TextHi, textAlign = TextAlign.Center)
                    Text(s.body, fontSize = 16.sp, lineHeight = 23.sp, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
                }
            } else KeywordPicker(vm.keywords, Modifier.fillMaxSize().padding(horizontal = 20.dp)) { vm.updateKeywords(it) }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center) {
            repeat(pages) { i ->
                Box(Modifier.padding(horizontal = 4.dp).size(if (i == pager.currentPage) 18.dp else 7.dp, 7.dp).clip(CircleShape).background(if (i == pager.currentPage) Pill else Line))
            }
        }
        PillButton(
            when { last -> if (vm.keywords.isEmpty()) "Skip for now" else "Done"; pager.currentPage == SLIDES.size - 1 -> "Pick keywords"; else -> "Next" },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp).height(52.dp),
        ) {
            if (last) vm.finishWelcome() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
        }
    }
}
