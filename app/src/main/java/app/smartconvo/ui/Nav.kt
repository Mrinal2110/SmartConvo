package app.smartconvo.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import app.smartconvo.engine.AnswerRecord
import kotlinx.coroutines.launch

/**
 * Where the app can be. The three places (My Space, dore, Community) sit side by side under [Tabs] and swipe;
 * everything else is a screen on the back stack, so back always goes one step, with Android's predictive-back
 * preview: a sheet, then a screen, then dore, then out of the app.
 */
sealed interface Dest {
    data object Tabs : Dest
    data class DocChat(val docId: String) : Dest
    /** A stack as one place (Glacier Stack chat / Stack talk). */
    data class StackChat(val stackId: String, val talk: Boolean = false) : Dest
    /** The file itself; [page] opens it there and [marks] are cited blocks drawn on their pages (PDF). */
    data class FileView(val docId: String, val page: Int? = null, val marks: List<Int> = emptyList(), val unsure: Boolean = false) : Dest
    /** dore's text view; [focus] is a cited block, and [start]..[end] the exact cited characters in it. */
    data class WhatDoreRead(val docId: String, val focus: Int? = null, val start: Int? = null, val end: Int? = null) : Dest
    data object Settings : Dest
    /** The one Search page. */
    data object Search : Dest
    data class Talk(val docId: String? = null) : Dest
    /** A Community page, by route and argument (the module is behind a build flag, so it names its own pages). */
    data class Extra(val route: String, val arg: String) : Dest
}

/** Opens screens from anywhere below [MainScreen]. */
internal class Navigator(val push: (Dest) -> Unit, val pop: () -> Unit, val tab: (Int) -> Unit)
internal val LocalNav = androidx.compose.runtime.staticCompositionLocalOf { Navigator({}, {}, {}) }

/**
 * Talk to dore (the spoken conversation and Listen) is hidden for now: Chat is the one screen (Bru, 2026-12-16).
 * Its code stays; set this to true to bring back the Talk button, the Talk | Chat tabs and Talk on My Space.
 */
const val TALK_ENABLED = false

const val TAB_SPACE = 0
const val TAB_DORE = 1
const val TAB_COMMUNITY = 2

/** Room the floating dock and its dots take at the bottom of each place; 0 while the keyboard is open. */
internal val LocalDockSpace = androidx.compose.runtime.compositionLocalOf { 0.dp }
/** Ticks when dore is tapped in the dock while already on dore: the composer takes the cursor. */
internal val LocalComposerFocus = androidx.compose.runtime.staticCompositionLocalOf { androidx.compose.runtime.mutableIntStateOf(0) }
internal val DOCK_SPACE = 88.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MainScreen(vm: AppViewModel) {
    val places = if (app.smartconvo.communities.CommunitiesEntry.ENABLED) listOf("My Space", "dore", "Community") else listOf("My Space", "dore")
    // Not saved: a cold start always opens on dore, with nothing stacked on top and the keyboard closed.
    val pager = remember { PagerState(currentPage = TAB_DORE) { places.size } }
    val backStack = remember { mutableStateListOf<Dest>(Dest.Tabs) }
    val scope = rememberCoroutineScope()
    val reduce = LocalReduceMotion.current
    fun go(page: Int) { scope.launch { if (reduce) pager.scrollToPage(page) else pager.animateScrollToPage(page) } }
    fun push(d: Dest) { if (backStack.lastOrNull() != d) backStack.add(d) }
    fun pop() { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }

    var source by remember { mutableStateOf<AnswerRecord?>(null) }
    var adding by remember { mutableStateOf(false) }
    var pasting by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) vm.importShared(uris) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) vm.importPhoto(bmp)
    }
    LaunchedEffect(source) { if (source != null) app.smartconvo.communities.CommunitiesEntry.event(app.smartconvo.communities.Event.SOURCE_OPEN) }
    val top = backStack.lastOrNull()
    LaunchedEffect(top) {
        if (top is Dest.FileView || top is Dest.WhatDoreRead) app.smartconvo.communities.CommunitiesEntry.event(app.smartconvo.communities.Event.READING_OPEN)
    }

    // Brought up by Share or Open with: show My Space, where the new files appear. On start: check followed folders.
    LaunchedEffect(vm.pendingPlace) { vm.pendingPlace?.let { backStack.retainAll { it == Dest.Tabs }; go(it); vm.pendingPlace = null } }
    LaunchedEffect(Unit) { vm.scanFolders() }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) { vm.watchFolder(uri); go(TAB_SPACE) } }
    val nav = Navigator(::push, ::pop, ::go)
    val composerFocus = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val host = CommunitiesHost(
        vm, openChat = { push(Dest.DocChat(it)) }, openDocument = { push(Dest.FileView(it)) }, back = { pop() },
        open = { r, a -> push(Dest.Extra(r, a)) }, openSettings = { push(Dest.Settings) },
        openSearch = { push(Dest.Search) },
    )
    CompositionLocalProvider(
        LocalNav provides nav,
        LocalShell provides Shell(
            { adding = true }, { push(Dest.Settings) }, onLibrary = { go(TAB_SPACE) }, onChat = { go(TAB_DORE) }, onCommunities = { go(TAB_COMMUNITY) },
            onProfile = { if (app.smartconvo.communities.CommunitiesEntry.ENABLED) push(Dest.Extra("profile", "")) else push(Dest.Settings) },
            onSearch = { push(Dest.Search) },
        ),
    ) {
        NavDisplay(
            backStack = backStack,
            onBack = { pop() },
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
            entryProvider = entryProvider {
                entry<Dest.Tabs> {
                    // Back from My Space or Community returns to dore; from dore it leaves the app.
                    BackHandler(pager.currentPage != TAB_DORE) { go(TAB_DORE) }
                    val typing = WindowInsets.isImeVisible
                    // Kit Dock: three full-screen pages that swipe, with a floating pill dock and page dots over them.
                    CompositionLocalProvider(LocalDockSpace provides if (typing) 0.dp else DOCK_SPACE, LocalComposerFocus provides composerFocus) {
                        Box(Modifier.fillMaxSize()) {
                            if (vm.busy) LaunchHold(Modifier.align(Alignment.Center))
                            // Swipe left and right between the places; lists inside scroll first.
                            else HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { places[it] }) { page ->
                                when (page) {
                                    TAB_SPACE -> Box(Modifier.fillMaxSize().statusBarsPadding()) { SpaceScreen(vm, onOpen = { push(Dest.DocChat(it)) }) }
                                    TAB_COMMUNITY -> Box(Modifier.fillMaxSize().statusBarsPadding()) { app.smartconvo.communities.CommunitiesEntry.Screen(host) }
                                    else -> AskScreen(vm, docId = null, onOpenSource = { source = it }, active = pager.currentPage == TAB_DORE && top == Dest.Tabs)
                                }
                            }
                            androidx.compose.animation.AnimatedVisibility(
                                !typing, Modifier.align(Alignment.BottomCenter),
                                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 },
                                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it / 2 },
                            ) {
                                Dock(places, pager, onSelect = { i -> if (i == TAB_DORE && pager.currentPage == TAB_DORE) composerFocus.intValue++ else go(i) })
                            }
                        }
                    }
                }
                entry<Dest.DocChat> { d -> FilePlace(vm, d.docId, null, startTalk = false, onOpenSource = { source = it }, active = top == d) }
                entry<Dest.StackChat> { d -> FilePlace(vm, null, d.stackId, startTalk = d.talk, onOpenSource = { source = it }, active = top == d) }
                entry<Dest.FileView> { d ->
                    val doc = vm.document(d.docId)
                    if (doc == null) LaunchedEffect(Unit) { pop() }
                    else OriginalViewer(
                        vm.originals, doc, page = d.page, marks = d.marks.mapNotNull { doc.blocks.getOrNull(it) }, unsure = d.unsure,
                        onTextView = { push(Dest.WhatDoreRead(d.docId, d.marks.firstOrNull())) },
                    ) { pop() }
                }
                entry<Dest.WhatDoreRead> { d ->
                    val doc = vm.document(d.docId)
                    if (doc == null) LaunchedEffect(Unit) { pop() }
                    else ReaderScreen(
                        vm, doc, d.focus,
                        highlight = if (d.start != null && d.end != null && d.end > d.start) d.start until d.end else null,
                        facts = FactsHook(vm.factsVersion, { vm.keyFacts(doc) }, { vm.factHistory(doc, it) }, { l, v -> vm.correctFact(doc, l, v) }, { vm.undoFact(doc, it) }),
                        testing = vm.showWhatDoreRead,
                    ) { pop() }
                }
                entry<Dest.Settings> { SettingsScreen(vm, onBack = { pop() }) }
                entry<Dest.Search> { SearchScreen(vm, host, onBack = { pop() }) }
                entry<Dest.Talk> { d -> if (d.docId != null) FilePlace(vm, d.docId, null, startTalk = true, onOpenSource = { source = it }, active = top == d) else TalkScreen(vm, null, onEnd = { pop() }) }
                // Community pages (publication, profile, publish, …) open full screen over the places.
                entry<Dest.Extra> { d -> FullScreen { Box(Modifier.fillMaxSize().statusBarsPadding()) { app.smartconvo.communities.CommunitiesEntry.Route(host, d.route, d.arg) } } }
            },
        )
    }
    source?.let { a ->
        ModalBottomSheet(
            onDismissRequest = { source = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
        ) {
            val context = androidx.compose.ui.platform.LocalContext.current
            EvidenceSheet(vm, a, onClose = { source = null }) { c ->
                source = null
                // "Show in document": the file itself when it is kept, else the reading view at that passage.
                SourceJump.open(vm, nav, context, a, c)
            }
        }
    }
    if (adding) {
        ModalBottomSheet(
            onDismissRequest = { adding = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
        ) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Add to My Space", fontFamily = Serif, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 22.sp, modifier = Modifier.weight(1f))
                    KitIconButton(app.smartconvo.R.drawable.nk_close, "Close") { adding = false }
                }
                Spacer(Modifier.height(6.dp))
                AddChoice(app.smartconvo.R.drawable.nk_file, "Add a file", "PDF, Word, Excel, CSV, slides, EPUB or a photo") { adding = false; picker.launch(PICK_MIMES) }
                AddChoice(app.smartconvo.R.drawable.nk_paste, "Paste text", "Turn copied text into a file") { adding = false; pasting = true }
                AddChoice(app.smartconvo.R.drawable.nk_camera, "Camera", "Scan pages with dore") { adding = false; camera.launch(null) }
                AddChoice(app.smartconvo.R.drawable.nk_folder, "Follow a folder", "Downloads, Documents or WhatsApp: new files come in by themselves") { adding = false; folderPicker.launch(null) }
            }
        }
    }
    if (pasting) PasteTextDialog(onDismiss = { pasting = false }) { name, text -> vm.importText(name, text); pasting = false; go(TAB_SPACE) }
}
