package app.smartconvo.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.draw.clip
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
    /** The dore chat (all your files), opened from Home's chat button when Home is the deck. */
    data object DoreChat : Dest
    /** Search; [scope] is the place it was opened from: "space", "community" or "all". */
    data class Search(val scope: String = "all") : Dest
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

/**
 * Home is the deck of posts (people and communities you follow, and your keywords) when Community is built in;
 * the dore chat then opens from Home's chat button. The offline build keeps the dore chat in the middle.
 */
val HOME_DECK: Boolean get() = app.smartconvo.communities.CommunitiesEntry.ENABLED

const val TAB_SPACE = 0
const val TAB_DORE = 1
const val TAB_COMMUNITY = 2

/** Room the floating dock and its dots take at the bottom of each place; 0 while the keyboard is open. */
internal val LocalDockSpace = androidx.compose.runtime.compositionLocalOf { 0.dp }
/** Ticks when dore is tapped in the dock while already on dore: the composer takes the cursor. */
internal val LocalComposerFocus = androidx.compose.runtime.staticCompositionLocalOf { androidx.compose.runtime.mutableIntStateOf(0) }
internal val DOCK_SPACE = 76.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MainScreen(vm: AppViewModel) {
    val places = if (app.smartconvo.communities.CommunitiesEntry.ENABLED) listOf("My Space", "dore", "Community") else listOf("My Space", "dore")
    // A cold start always opens on dore with nothing stacked on top. Rotating, folding, a dark-mode switch or Android
    // closing the app in the background keep the tab and every page you opened, so back still knows where to go.
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = TAB_DORE) { places.size }
    val backStack = androidx.compose.runtime.saveable.rememberSaveable(saver = DestStackSaver) { mutableStateListOf<Dest>(Dest.Tabs) }
    val scope = rememberCoroutineScope()
    val reduce = LocalReduceMotion.current
    fun go(page: Int) { scope.launch { if (reduce) pager.scrollToPage(page) else pager.animateScrollToPage(page) } }
    // Opening a page that is already open further down goes back to it instead of stacking a copy (no loops such as
    // Profile > Settings > Profile > Settings, where back would walk through every repeat).
    fun push(d: Dest) {
        val at = backStack.indexOf(d)
        if (at < 0) backStack.add(d) else while (backStack.size > at + 1) backStack.removeAt(backStack.lastIndex)
    }
    fun pop() { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }

    var source by remember { mutableStateOf<AnswerRecord?>(null) }
    // Free/Premium (round 1): the Premium sheet, and which page is Community (-1 in the offline build).
    var premiumSheet by remember { mutableStateOf(false) }
    var goneBatch by remember { mutableStateOf("") }
    val communityTab = if (places.size > TAB_COMMUNITY) TAB_COMMUNITY else -1
    val navContext = androidx.compose.ui.platform.LocalContext.current
    var adding by remember { mutableStateOf(false) }
    var pasting by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) vm.importShared(uris) }
    // Camera: the phone's own camera app takes each page at full size into a file of ours; dore cleans it up and reads it.
    // Kept across Android closing dore in the background while the camera app is open (common on budget phones).
    var shooting by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var askMorePages by remember { mutableStateOf(false) }
    var cameraMissing by remember { mutableStateOf(false) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        shooting?.let { vm.addScanPage(java.io.File(it), saved) }
        shooting = null
        if (vm.scanPages.isNotEmpty()) askMorePages = true
    }
    // Google's document scanner first; a phone that can't run it (no Play services, under 1.7 GB of memory) uses the camera app.
    val context = androidx.compose.ui.platform.LocalContext.current
    val docScanner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pdf?.uri?.let { vm.importScannedPdf(it); go(TAB_SPACE) }
        }
    }
    fun scanPages(fallback: () -> Unit) {
        var c = context
        while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
        val activity = c as? android.app.Activity ?: return fallback()
        val options = com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(false) // paper pages only: image files aren't imported (Bru, 18 Dec)
            .setPageLimit(30) // the most scanned pages dore reads from one file
            .setResultFormats(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        runCatching {
            com.google.mlkit.vision.documentscanner.GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
                .addOnSuccessListener { sender -> runCatching { docScanner.launch(androidx.activity.result.IntentSenderRequest.Builder(sender).build()) }.onFailure { fallback() } }
                .addOnFailureListener { fallback() }
        }.onFailure { fallback() }
    }
    fun shootPage() {
        val (file, uri) = vm.nextScanPage()
        shooting = file.path
        try { camera.launch(uri) } catch (e: android.content.ActivityNotFoundException) {
            vm.addScanPage(file, false); shooting = null; cameraMissing = true
            if (vm.scanPages.isNotEmpty()) askMorePages = true
        }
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
    // A single file's chat opens the source straight away: the PDF page, or the text with the answer's sentence lit.
    val openDirect: (AnswerRecord) -> Unit = { a -> SourceJump.open(vm, nav, navContext, a) }
    val composerFocus = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val host = CommunitiesHost(
        vm, openChat = { push(Dest.DocChat(it)) }, openDocument = { push(Dest.FileView(it)) }, back = { pop() },
        open = { r, a -> push(Dest.Extra(r, a)) }, openSettings = { push(Dest.Settings) },
        openSearch = { push(Dest.Search("community")) },
    )
    CompositionLocalProvider(
        LocalNav provides nav,
        LocalShell provides Shell(
            { adding = true }, { push(Dest.Settings) }, onLibrary = { go(TAB_SPACE) }, onChat = { if (HOME_DECK) push(Dest.DoreChat) else go(TAB_DORE) }, onCommunities = { go(TAB_COMMUNITY) },
            onProfile = { if (app.smartconvo.communities.CommunitiesEntry.ENABLED) push(Dest.Extra("profile", "")) else push(Dest.Settings) },
            onSearch = { push(Dest.Search()) }, onSearchIn = { push(Dest.Search(it)) },
        ),
    ) {
        NavDisplay(
            backStack = backStack,
            onBack = { pop() },
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
            // 300 ms slides instead of the library's 700 ms cross-fade: forward comes in from the right, back goes out
            // to the right, and the back swipe follows your thumb. Off when the phone's animations are off.
            transitionSpec = { PageMotion.forward(reduce) },
            popTransitionSpec = { PageMotion.back(reduce) },
            predictivePopTransitionSpec = { PageMotion.back(reduce) },
            entryProvider = entryProvider {
                entry<Dest.Tabs> {
                    // Back from My Space or Community returns to dore; from dore it leaves the app.
                    BackHandler(pager.currentPage != TAB_DORE) { go(TAB_DORE) }
                    // Premium gate on (Console): a swipe to Community bounces back to Home and shows the Premium sheet.
                    LaunchedEffect(pager.settledPage, PlanGate.locked) {
                        if (PlanGate.locked && pager.settledPage == communityTab) { go(TAB_DORE); premiumSheet = true }
                    }
                    val typing = WindowInsets.isImeVisible
                    // Kit Dock: three full-screen pages that swipe, with a floating pill dock and page dots over them.
                    CompositionLocalProvider(LocalDockSpace provides if (typing) 0.dp else DOCK_SPACE, LocalComposerFocus provides composerFocus) {
                        Box(Modifier.fillMaxSize()) {
                            if (vm.busy) LaunchHold(Modifier.align(Alignment.Center))
                            else if (vm.loadError != null) LoadFailed(vm.loadError!!, Modifier.align(Alignment.Center)) { vm.retryOpen() }
                            // Swipe left and right between the places; lists inside scroll first.
                            else HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { places[it] }) { page ->
                                when (page) {
                                    TAB_SPACE -> Box(Modifier.fillMaxSize().statusBarsPadding()) { SpaceScreen(vm, onOpen = { push(Dest.DocChat(it)) }) }
                                    TAB_COMMUNITY -> Box(Modifier.fillMaxSize().statusBarsPadding()) { app.smartconvo.communities.CommunitiesEntry.Screen(host) }
                                    else -> if (HOME_DECK) app.smartconvo.communities.CommunitiesEntry.Home(host) { push(Dest.DoreChat) }
                                        else AskScreen(vm, docId = null, onOpenSource = { source = it }, active = pager.currentPage == TAB_DORE && top == Dest.Tabs)
                                }
                            }
                            androidx.compose.animation.AnimatedVisibility(
                                !typing, Modifier.align(Alignment.BottomCenter),
                                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 },
                                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it / 2 },
                            ) {
                                Dock(
                                    places, pager,
                                    onSelect = { i ->
                                        when {
                                            i == communityTab && PlanGate.locked -> premiumSheet = true
                                            i == TAB_DORE && pager.currentPage == TAB_DORE -> composerFocus.intValue++
                                            else -> go(i)
                                        }
                                    },
                                    locked = if (PlanGate.locked) communityTab else -1,
                                    filterAt = if (HOME_DECK) TAB_DORE else -1,
                                )
                            }
                            // My Space imports fly in the paper-plane drawer (round 1): Add file, Paste, Camera, followed
                            // folders (start-up rescans too) and Share into dore. One drawer per batch, closed once seen.
                            UploadDrawer(spaceFlight(vm, goneBatch, { goneBatch = it }, { picker.launch(PICK_MIMES) }, { scanPages { shootPage() } }), Modifier.align(Alignment.TopCenter)) {
                                goneBatch = batchKey(vm)
                            }
                            // The AI ink button (Master, 20 Dec): bottom left on the dock row, only for admins and the
                            // usernames picked in Console. Hidden while typing, like the dock and the +; not on pages opened on top.
                            InkGate.settings?.let { ink -> InkButton(ink, show = !typing && !vm.busy && vm.loadError == null) }
                            // The round + beside the dock on My Space and Community (Bru, 19 Dec): what can be added there.
                            var plusOpen by remember { mutableStateOf(false) }
                            val place = pager.targetPage
                            LaunchedEffect(place) { plusOpen = false }
                            if (!typing && !vm.busy && vm.loadError == null && place != TAB_DORE) AddButton(
                                plusOpen, { plusOpen = it },
                                if (place == TAB_COMMUNITY) listOf(
                                    AddAction(app.smartconvo.R.drawable.nk_up, "Upload a file") { host.open("publish", "") },
                                    AddAction(app.smartconvo.R.drawable.nk_people, "Create a community") { host.open("create", "") },
                                ) else listOf(
                                    AddAction(app.smartconvo.R.drawable.nk_file, "Add a file") { picker.launch(PICK_MIMES) },
                                    AddAction(app.smartconvo.R.drawable.nk_paste, "Paste text") { pasting = true },
                                    AddAction(app.smartconvo.R.drawable.nk_camera, "Camera") { scanPages { shootPage() } },
                                    AddAction(app.smartconvo.R.drawable.nk_folder, "Follow a folder") { folderPicker.launch(null) },
                                ),
                            )
                        }
                    }
                }
                entry<Dest.DocChat> { d -> FilePlace(vm, d.docId, null, startTalk = false, onOpenSource = openDirect, active = top == d) }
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
                entry<Dest.Settings> { FullScreen { SettingsScreen(vm, onBack = { pop() }) } }
                entry<Dest.DoreChat> { FullScreen { AskScreen(vm, docId = null, onOpenSource = { source = it }, active = top == Dest.DoreChat, onBack = { pop() }) } }
                entry<Dest.Search> { d -> FullScreen { SearchScreen(vm, host, d.scope, onBack = { pop() }) } }
                entry<Dest.Talk> { d -> if (d.docId != null) FilePlace(vm, d.docId, null, startTalk = true, onOpenSource = { source = it }, active = top == d) else FullScreen { TalkScreen(vm, null, onEnd = { pop() }) } }
                // Community pages (publication, profile, publish, …) open full screen over the places.
                entry<Dest.Extra> { d -> FullScreen { Box(Modifier.fillMaxSize().statusBarsPadding()) { app.smartconvo.communities.CommunitiesEntry.Route(host, d.route, d.arg) } } }
            },
        )
    }
    UndoBar()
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
                AddChoice(app.smartconvo.R.drawable.nk_file, "Add a file", "PDF, Word, Excel, CSV, slides or EPUB") { adding = false; picker.launch(PICK_MIMES) }
                AddChoice(app.smartconvo.R.drawable.nk_paste, "Paste text", "Turn copied text into a file") { adding = false; pasting = true }
                AddChoice(app.smartconvo.R.drawable.nk_camera, "Camera", "Scan paper pages with your camera") { adding = false; scanPages { shootPage() } }
                AddChoice(app.smartconvo.R.drawable.nk_folder, "Follow a folder", "Downloads, Documents or WhatsApp: new files come in by themselves") { adding = false; folderPicker.launch(null) }
            }
        }
    }
    LaunchedEffect(PlanGate.ask) { if (PlanGate.ask) { premiumSheet = true; PlanGate.ask = false } }
    if (premiumSheet) ModalBottomSheet(
        onDismissRequest = { premiumSheet = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
    ) { PremiumSheet { premiumSheet = false } }
    if (askMorePages) {
        val n = vm.scanPages.size
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {}, containerColor = Card,
            title = { Text(if (n == 1) "1 page scanned" else "$n pages scanned") },
            text = { Text("Add the next page of the same document, or finish and dore reads it.", color = Muted) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { askMorePages = false; vm.finishScan(); go(TAB_SPACE) }) { Text("Done", color = Pill) } },
            dismissButton = {
                Row {
                    androidx.compose.material3.TextButton(onClick = { askMorePages = false; vm.cancelScan() }) { Text("Discard", color = Danger) }
                    androidx.compose.material3.TextButton(onClick = { askMorePages = false; shootPage() }) { Text("Add another page", color = Pill) }
                }
            },
        )
    }
    if (cameraMissing) androidx.compose.material3.AlertDialog(
        onDismissRequest = { cameraMissing = false }, containerColor = Card,
        title = { Text("No camera app") }, text = { Text("This phone has no camera app that dore can open.", color = Muted) },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { cameraMissing = false }) { Text("OK", color = Pill) } },
    )
    if (pasting) PasteTextDialog(onDismiss = { pasting = false }) { name, text -> vm.importText(name, text); pasting = false; go(TAB_SPACE) }
}

/**
 * Free/Premium (round 1 design, Master 20 Dec): "Sign up with dore" with name, mobile and city. No OTP, no email
 * check, no billing. Once sent, the cloud remembers it, so posts and Community open on every phone.
 */
@Composable
private fun PremiumSheet(onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val digits = mobile.count(Char::isDigit)
    val ready = name.trim().length >= 2 && digits in 7..15 && city.trim().length >= 2 && !busy
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp).imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Card2), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(app.smartconvo.R.drawable.nk_lock), null, Modifier.size(26.dp), tint = TextHi)
        }
        Text("Sign up with dore", fontFamily = Serif, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 20.sp,
            modifier = Modifier.padding(top = 14.dp))
        Text("Open posts, save them, mark them Useful or Repost, and follow communities. Home and My Space stay free.",
            color = Muted, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(14.dp))
        androidx.compose.material3.OutlinedTextField(name, { name = it.take(80); problem = null }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Name") })
        androidx.compose.material3.OutlinedTextField(mobile, { v -> mobile = v.filter { it.isDigit() || it in "+ -" }.take(20); problem = null },
            Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true, label = { Text("Mobile") },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone))
        androidx.compose.material3.OutlinedTextField(city, { city = it.take(60); problem = null }, Modifier.fillMaxWidth().padding(top = 8.dp),
            singleLine = true, label = { Text("City") })
        problem?.let { Text(it, color = Danger, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(16.dp))
        PillButton("Sign up", enabled = ready, busy = busy) {
            val send = PlanGate.signUp ?: return@PillButton onClose()
            busy = true
            scope.launch {
                runCatching { send(name.trim(), mobile.trim(), city.trim()) }
                    .onSuccess { PlanGate.signedUp = true; onClose() }
                    .onFailure { problem = "Couldn't sign you up. Check the details and try again." }
                busy = false
            }
        }
    }
}

/** Names one My Space import batch, so a drawer that was closed stays closed until the next batch. */
private fun batchKey(vm: AppViewModel): String {
    val batch = vm.imports.drop(vm.batchStart).filterNot { it.auto }
    return "${vm.batchStart}:${batch.firstOrNull()?.name}:${batch.size}"
}

/**
 * The drawer for the current My Space batch, or null. Step text only ("Copying in": files never leave the phone),
 * "N of M" for several files, and the person's own hashtags drifting past (never words from the file).
 */
private fun spaceFlight(vm: AppViewModel, gone: String, close: (String) -> Unit, chooseFile: () -> Unit, camera: () -> Unit): Flight? {
    // Followed-folder rescans run quietly (Master, 20 Dec: the drawer showed with no upload of theirs).
    val batch = vm.imports.drop(vm.batchStart).filterNot { it.auto }
    if (batch.isEmpty()) return null
    val key = batchKey(vm)
    if (key == gone) return null
    val left = batch.firstOrNull { it.ok == null }
    val failed = batch.filter { it.ok == false }
    val stages = ImportStage.entries.size
    val progress = batch.sumOf { s -> (if (s.ok != null) 1f else (s.stage.ordinal + s.step) / stages).toDouble() }.toFloat() / batch.size
    val photo = failed.any { it.detail == PHOTO_NOT_TAKEN }
    return Flight(
        title = if (batch.size > 1) "Adding ${batch.size} files" else batch.first().name,
        step = left?.let { if (it.stage == ImportStage.UPLOAD) "Copying in" else it.stage.working } ?: "",
        file = (batch.count { it.ok != null } + 1).coerceAtMost(batch.size), files = batch.size, progress = progress,
        words = vm.keywords,
        failure = if (left != null || failed.isEmpty()) null
            else if (failed.size == 1) "${failed[0].name} wasn't added. ${failed[0].detail.orEmpty()}".trim()
            else "${failed.size} of ${batch.size} files weren't added. ${failed[0].name}: ${failed[0].detail.orEmpty()}".trim(),
        finished = left == null && failed.isEmpty(),
        primary = if (photo) "Use Camera" to { close(key); camera() } else "Choose another file" to { close(key); chooseFile() },
        secondary = "Close" to { close(key) },
    )
}

/**
 * Page-to-page motion for the back stack: one duration and one curve everywhere. The page on top never fades: a
 * see-through chat let its Spotlight page show over My Space on the way back. So every page pushed on top must paint
 * its own background (FullScreen does it for those that don't).
 */
internal object PageMotion {
    const val MS = 300
    private fun <T> spec() = androidx.compose.animation.core.tween<T>(MS, easing = Motion.Move)
    private fun fade() = androidx.compose.animation.core.tween<Float>(MS / 2, easing = Motion.Ui)

    fun forward(reduce: Boolean): androidx.compose.animation.ContentTransform =
        if (reduce) androidx.compose.animation.ContentTransform(androidx.compose.animation.EnterTransition.None, androidx.compose.animation.ExitTransition.None)
        else androidx.compose.animation.ContentTransform(
            androidx.compose.animation.slideInHorizontally(spec()) { it },
            androidx.compose.animation.slideOutHorizontally(spec()) { -it / 4 } + androidx.compose.animation.fadeOut(fade()),
        )

    fun back(reduce: Boolean): androidx.compose.animation.ContentTransform =
        if (reduce) androidx.compose.animation.ContentTransform(androidx.compose.animation.EnterTransition.None, androidx.compose.animation.ExitTransition.None)
        else androidx.compose.animation.ContentTransform(
            androidx.compose.animation.slideInHorizontally(spec()) { -it / 4 } + androidx.compose.animation.fadeIn(fade()),
            androidx.compose.animation.slideOutHorizontally(spec()) { it },
            targetContentZIndex = -1f,
        )
}

/** Saves the back stack across rotation and process death as short JSON lines. */
internal val DestStackSaver = androidx.compose.runtime.saveable.listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<Dest>, String>(
    save = { stack -> stack.map(::encodeDest) },
    restore = { saved ->
        mutableStateListOf<Dest>().apply {
            addAll(saved.mapNotNull { runCatching { decodeDest(it) }.getOrNull() })
            if (isEmpty() || first() != Dest.Tabs) { remove(Dest.Tabs); add(0, Dest.Tabs) }
        }
    },
)

internal fun encodeDest(d: Dest): String {
    val o = org.json.JSONObject()
    when (d) {
        Dest.Tabs -> o.put("k", "tabs")
        Dest.Settings -> o.put("k", "settings")
        is Dest.Search -> o.put("k", "search").put("scope", d.scope)
        Dest.DoreChat -> o.put("k", "dore")
        is Dest.DocChat -> o.put("k", "doc").put("doc", d.docId)
        is Dest.StackChat -> o.put("k", "stack").put("stack", d.stackId).put("talk", d.talk)
        is Dest.FileView -> o.put("k", "file").put("doc", d.docId).put("page", d.page ?: -1).put("unsure", d.unsure)
            .put("marks", org.json.JSONArray(d.marks))
        is Dest.WhatDoreRead -> o.put("k", "read").put("doc", d.docId).put("focus", d.focus ?: -1).put("start", d.start ?: -1).put("end", d.end ?: -1)
        is Dest.Talk -> o.put("k", "talk").put("doc", d.docId ?: "")
        is Dest.Extra -> o.put("k", "extra").put("route", d.route).put("arg", d.arg)
    }
    return o.toString()
}

internal fun decodeDest(s: String): Dest? {
    val o = org.json.JSONObject(s)
    fun int(k: String) = o.optInt(k, -1).takeIf { it >= 0 }
    return when (o.getString("k")) {
        "tabs" -> Dest.Tabs
        "settings" -> Dest.Settings
        "search" -> Dest.Search(o.optString("scope").ifEmpty { "all" })
        "dore" -> Dest.DoreChat
        "doc" -> Dest.DocChat(o.getString("doc"))
        "stack" -> Dest.StackChat(o.getString("stack"), o.optBoolean("talk"))
        "file" -> Dest.FileView(
            o.getString("doc"), int("page"),
            o.optJSONArray("marks")?.let { a -> List(a.length()) { a.getInt(it) } }.orEmpty(), o.optBoolean("unsure"),
        )
        "read" -> Dest.WhatDoreRead(o.getString("doc"), int("focus"), int("start"), int("end"))
        "talk" -> Dest.Talk(o.optString("doc").ifEmpty { null })
        "extra" -> Dest.Extra(o.getString("route"), o.getString("arg"))
        else -> null
    }
}

/** Shown when this phone's files couldn't be opened: what happened, and a way to try again (was an endless launch mark). */
@Composable
private fun LoadFailed(message: String, modifier: Modifier = Modifier, onRetry: () -> Unit) {
    androidx.compose.foundation.layout.Column(
        modifier.padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        androidx.compose.material3.Text(message, color = TextHi, fontSize = 17.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        androidx.compose.foundation.layout.Spacer(Modifier.height(20.dp))
        PillButton("Try again", onClick = onRetry)
    }
}
