package app.smartconvo.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

/**
 * Where the app can be. The three places (My Space, dore, Community) sit side by side under [Tabs] and swipe;
 * everything else is a screen on the back stack, so back always goes one step, with Android's predictive-back
 * preview: a sheet, then a screen, then dore, then out of the app.
 */
sealed interface Dest {
    data object Tabs : Dest
    /** The file itself: its pages, or its text and tables. */
    data class FileView(val docId: String) : Dest
    /** dore's text view: Listen, find in the file, bookmarks and the page's look. */
    data class WhatDoreRead(val docId: String) : Dest
    data object Settings : Dest
    /** Search; [scope] is the place it was opened from: "space", "community" or "all". */
    data class Search(val scope: String = "all") : Dest
    /** A Community page, by route and argument (the module is behind a build flag, so it names its own pages). */
    data class Extra(val route: String, val arg: String) : Dest
}

/** Opens screens from anywhere below [MainScreen]. */
internal class Navigator(val push: (Dest) -> Unit, val pop: () -> Unit, val tab: (Int) -> Unit)
internal val LocalNav = androidx.compose.runtime.staticCompositionLocalOf { Navigator({}, {}, {}) }

/**
 * Where a tapped file opens: its own pages when dore can draw them, else dore's text view. Office and EPUB originals
 * would leave dore for another app, so they open as text; "Open the original" in the file's menu still hands them over.
 */
internal fun readDest(vm: AppViewModel, docId: String): Dest =
    if (vm.originals.has(docId) && vm.document(docId)?.format?.let(::drawnHere) == true) Dest.FileView(docId) else Dest.WhatDoreRead(docId)

/** Home is the deck of posts, and is there only when Community is built in. The offline build has My Space alone. */
val HOME_DECK: Boolean get() = app.smartconvo.communities.CommunitiesEntry.ENABLED

const val TAB_SPACE = 0
private val PASTE get() = if (HOME_DECK) "Add code" else "Paste text"
private val PASTE_ICON get() = if (HOME_DECK) app.smartconvo.R.drawable.nk_code else app.smartconvo.R.drawable.nk_paste
const val TAB_HOME = 1
const val TAB_COMMUNITY = 2

/** Room the floating dock and its dots take at the bottom of each place; 0 while the keyboard is open. */
internal val LocalDockSpace = androidx.compose.runtime.compositionLocalOf { 0.dp }
internal val DOCK_SPACE = 72.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MainScreen(vm: AppViewModel) {
    // Community is there only for people who may open it (Console's lock).
    val places = when {
        !HOME_DECK -> listOf("My Space")
        PlanGate.communityLocked -> listOf("My Space", "dore")
        else -> listOf("My Space", "dore", "Community")
    }
    // The place dore opens on: Home, or My Space until the person has given their details (Bru, 22 Dec).
    val first = if (!HOME_DECK || PlanGate.homeLocked) TAB_SPACE else TAB_HOME
    // A cold start always opens there with nothing stacked on top. Rotating, folding, a dark-mode switch or Android
    // closing the app in the background keep the tab and every page you opened, so back still knows where to go.
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = first) { places.size }
    val backStack = androidx.compose.runtime.saveable.rememberSaveable(saver = DestStackSaver) { mutableStateListOf<Dest>(Dest.Tabs) }
    val scope = rememberCoroutineScope()
    val reduce = LocalReduceMotion.current
    fun go(page: Int) { scope.launch { if (reduce) pager.scrollToPage(page) else pager.animateScrollToPage(page, animationSpec = DropFlow) } }
    // Opening a page that is already open further down goes back to it instead of stacking a copy (no loops such as
    // Profile > Settings > Profile > Settings, where back would walk through every repeat).
    fun push(d: Dest) {
        val at = backStack.indexOf(d)
        if (at < 0) backStack.add(d) else while (backStack.size > at + 1) backStack.removeAt(backStack.lastIndex)
    }
    fun pop() { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }

    // "Open your feed", and which page is Community (-1 when it isn't there).
    var feedSheet by remember { mutableStateOf(false) }
    var goneBatch by remember { mutableStateOf("") }
    val communityTab = if (places.size > TAB_COMMUNITY) TAB_COMMUNITY else -1
    var adding by remember { mutableStateOf(false) }
    var pasting by remember { mutableStateOf(false) }
    var pinning by remember { mutableStateOf(false) } // the same box, opened to post a code pin
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) vm.importShared(uris) }
    val top = backStack.lastOrNull()
    LaunchedEffect(top) {
        if (top is Dest.FileView || top is Dest.WhatDoreRead) app.smartconvo.communities.CommunitiesEntry.event(app.smartconvo.communities.Event.READING_OPEN)
    }

    // Brought up by Share or Open with: show My Space, where the new files appear. The linked folders are looked through whenever dore comes on screen, and every minute while it is there.
    LaunchedEffect(vm.pendingPlace) { vm.pendingPlace?.let { place ->
        // From another page the place is made ready first, so there is one movement and not two.
        if (backStack.size > 1) { if (place < pager.pageCount) pager.scrollToPage(place); backStack.retainAll { it == Dest.Tabs } } else go(place)
        vm.pendingPlace = null
    } }
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(life, vm.busy) {
        if (!vm.busy) life.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) { while (true) { vm.scanFolders(); kotlinx.coroutines.delay(60_000) } }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) { vm.watchFolder(uri); go(TAB_SPACE) } }
    val nav = Navigator(::push, ::pop, ::go)
    val host = CommunitiesHost(
        vm, back = { pop() },
        open = { r, a -> if (!app.smartconvo.communities.CommunitiesEntry.opensHere(r, a)) push(Dest.Extra(r, a)) }, openSettings = { push(Dest.Settings) },
        openSearch = { push(Dest.Search("community")) },
    )
    // The one + for posting, the same three on Home and Community (Mrinal, 23 Dec). In My Space it adds from the phone.
    fun newPosts(to: String, pin: () -> Unit) = listOf(
        AddAction(app.smartconvo.R.drawable.nk_up, "New post") { PlanGate.gated { host.open("publish", to) } },
        AddAction(app.smartconvo.R.drawable.nk_rename, "New article") { PlanGate.gated { host.open("article", "") } },
        AddAction(app.smartconvo.R.drawable.nk_code, "New code pin") { PlanGate.gated(pin) },
    )
    CompositionLocalProvider(
        LocalNav provides nav,
        LocalShell provides Shell(
            { adding = true }, { push(Dest.Settings) }, onLibrary = { go(TAB_SPACE) }, onCommunities = { go(TAB_COMMUNITY) },
            onProfile = { if (app.smartconvo.communities.CommunitiesEntry.ENABLED) push(Dest.Extra("profile", "")) else push(Dest.Settings) },
            onSearch = { push(Dest.Search()) }, onSearchIn = { push(Dest.Search(it)) },
        ),
    ) {
        NavDisplay(
            backStack = backStack,
            // Under an opened file the page can't be reached by a screen reader either.
            modifier = Modifier.behindPanel().then(if (Covered.list.isEmpty()) Modifier else Modifier.clearAndSetSemantics {}),
            onBack = { pop() },
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
            // 300 ms slides instead of the library's 700 ms cross-fade: forward comes in from the right, back goes out
            // to the right, and the back swipe follows your thumb. Off when the phone's animations are off.
            transitionSpec = { PageMotion.forward(reduce) },
            popTransitionSpec = { PageMotion.back(reduce) },
            predictivePopTransitionSpec = { PageMotion.back(reduce) },
            entryProvider = entryProvider {
                entry<Dest.Tabs> {
                    // Back from the other places returns to the first one; from there it leaves the app.
                    BackHandler(pager.currentPage != first) { go(first) }
                    // An admin took Community away while the person stood in it.
                    LaunchedEffect(places.size) { if (pager.currentPage > places.lastIndex) pager.scrollToPage(first) }
                    val typing = WindowInsets.isImeVisible
                    // Kit Dock: three full-screen pages that swipe, with a floating pill dock and page dots over them.
                    CompositionLocalProvider(LocalDockSpace provides if (typing) 0.dp else DOCK_SPACE) {
                        Box(Modifier.fillMaxSize()) {
                            // A bookmark says "Added" in the bar while Home and the bar are what is on screen.
                            val homeUp = HOME_DECK && !typing && pager.settledPage == TAB_HOME && BehindPanel.open == 0 && Covered.list.isEmpty()
                            androidx.compose.runtime.DisposableEffect(homeUp) { DockFilter.onHome = homeUp; onDispose { DockFilter.onHome = false } }
                            if (vm.busy) LaunchHold(Modifier.align(Alignment.Center))
                            else if (vm.loadError != null) LoadFailed(vm.loadError!!, Modifier.align(Alignment.Center)) { vm.retryOpen() }
                            // Swipe left and right between the places; lists inside scroll first.
                            else HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { places[it] }) { page ->
                                when (page) {
                                    TAB_SPACE -> Box(Modifier.fillMaxSize().statusBarsPadding()) { SpaceScreen(vm, onOpen = { push(readDest(vm, it)) }) }
                                    TAB_COMMUNITY -> Box(Modifier.fillMaxSize().statusBarsPadding()) { app.smartconvo.communities.CommunitiesEntry.Screen(host) }
                                    else -> app.smartconvo.communities.CommunitiesEntry.Home(host)
                                }
                            }
                            androidx.compose.animation.AnimatedVisibility(
                                !typing && !DockFilter.covered && places.size > 1, Modifier.align(Alignment.BottomCenter),
                                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 },
                                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it / 2 },
                            ) {
                                Dock(
                                    places, pager,
                                    onSelect = { if (it == TAB_HOME && pager.settledPage == TAB_HOME) DockFilter.homeTaps++ else go(it) },
                                    filterAt = if (HOME_DECK) TAB_HOME else -1,
                                )
                            }
                            // My Space imports fly in the paper-plane drawer (round 1): Add file, Paste, followed
                            // folders (start-up rescans too) and Share into dore. One drawer per batch, closed once seen.
                            UploadDrawer(spaceFlight(vm, goneBatch, { goneBatch = it }, { picker.launch(ADD_MIMES) }), Modifier.align(Alignment.TopCenter)) {
                                goneBatch = batchKey(vm)
                            }
                            // The round + beside the dock (Bru, 19 Dec; on Home too, Mrinal, 23 Dec): what can be added there.
                            var plusOpen by remember { mutableStateOf(false) }
                            val place = pager.targetPage
                            LaunchedEffect(place) { plusOpen = false }
                            if (!typing && !DockFilter.covered && !vm.busy && vm.loadError == null) AddButton(
                                plusOpen, { plusOpen = it },
                                if (HOME_DECK && place == TAB_HOME) newPosts("") { pinning = true }
                                else if (place == communityTab) newPosts("|here") { pinning = true } + listOf(
                                    AddAction(app.smartconvo.R.drawable.nk_people, "New community") { host.open("create", "") },
                                ) else listOf(
                                    AddAction(app.smartconvo.R.drawable.nk_file, "Add file") { picker.launch(ADD_MIMES) },
                                    AddAction(PASTE_ICON, PASTE) { pasting = true },
                                    AddAction(app.smartconvo.R.drawable.nk_folder, "Link folder") { folderPicker.launch(null) },
                                ),
                            )
                        }
                    }
                }
                entry<Dest.FileView> { d ->
                    val doc = vm.document(d.docId)
                    if (doc == null) LaunchedEffect(Unit) { pop() }
                    else OriginalViewer(vm.originals, doc, onTextView = { push(Dest.WhatDoreRead(d.docId)) }) { pop() }
                }
                entry<Dest.WhatDoreRead> { d ->
                    val doc = vm.document(d.docId)
                    if (doc == null) LaunchedEffect(Unit) { pop() }
                    else ReaderScreen(vm, doc, testing = vm.showWhatDoreRead) { pop() }
                }
                entry<Dest.Settings> { FullScreen { SettingsScreen(vm, onBack = { pop() }, onLegal = { push(Dest.Extra("legal", it)) }, onHashtags = { push(Dest.Extra("hashtags", "")) }, onAnalytics = { push(Dest.Extra("analytics", "")) }) } }
                entry<Dest.Search> { d -> FullScreen { SearchScreen(vm, host, d.scope, onBack = { pop() }) } }
                // Community pages (publication, profile, publish, …) open full screen over the places.
                entry<Dest.Extra> { d -> FullScreen { Box(Modifier.fillMaxSize().statusBarsPadding()) { app.smartconvo.communities.CommunitiesEntry.Route(host, d.route, d.arg) } } }
            },
        )
    }
    app.smartconvo.communities.CommunitiesEntry.OpenedHere(host)
    Covers()
    UndoBar()
    if (adding) {
        Panel(
            onDismissRequest = { adding = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
        ) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Add to My Space", fontFamily = Serif, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 22.sp, modifier = Modifier.weight(1f))
                    KitIconButton(app.smartconvo.R.drawable.nk_close, "Close") { adding = false }
                }
                Spacer(Modifier.height(6.dp))
                AddChoice(app.smartconvo.R.drawable.nk_file, "Add file", if (HOME_DECK) "Documents, pictures, web pages, code" else "PDF, Word, Excel, CSV, slides or EPUB") { adding = false; picker.launch(ADD_MIMES) }
                AddChoice(PASTE_ICON, PASTE, if (HOME_DECK) "Paste it, or add your files or folder" else "Turn what you copied into a file") { adding = false; pasting = true }
                AddChoice(app.smartconvo.R.drawable.nk_folder, "Link folder", "Files you save in it show up here by themselves") { adding = false; folderPicker.launch(null) }
            }
        }
    }
    LaunchedEffect(PlanGate.ask) { if (PlanGate.ask) { feedSheet = true; PlanGate.ask = false } }
    if (feedSheet) Panel(
        onDismissRequest = { feedSheet = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
    ) { FeedSheet(onClose = { feedSheet = false }) { feedSheet = false; backStack.retainAll { it == Dest.Tabs }; go(TAB_HOME) } }
    if ((pasting || pinning) && app.smartconvo.communities.CommunitiesEntry.ENABLED) app.smartconvo.communities.CommunitiesEntry.CodeBoxSheet(
        vm, if (pinning) "New code pin" else PASTE, onClose = { pasting = false; pinning = false }, onKept = { go(TAB_SPACE) }, onPost = { id -> host.open("publish", "|space=$id") },
    )
    else if (pasting) PasteSheet(onClose = { pasting = false }) { _, name, body ->
        pasting = false
        vm.importText(name, body.orEmpty())
        go(TAB_SPACE)
    }
    SpaceEditSheet(vm)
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
private fun spaceFlight(vm: AppViewModel, gone: String, close: (String) -> Unit, chooseFile: () -> Unit): Flight? {
    // Followed-folder rescans run quietly (Master, 20 Dec: the drawer showed with no upload of theirs).
    val batch = vm.imports.drop(vm.batchStart).filterNot { it.auto }
    if (batch.isEmpty()) return null
    val key = batchKey(vm)
    if (key == gone) return null
    val left = batch.firstOrNull { it.ok == null }
    val failed = batch.filter { it.ok == false }
    val stages = ImportStage.entries.size
    val progress = batch.sumOf { s -> (if (s.ok != null) 1f else (s.stage.ordinal + s.step) / stages).toDouble() }.toFloat() / batch.size
    return Flight(
        title = if (batch.size > 1) "Adding ${batch.size} files" else batch.first().name,
        step = left?.let { if (it.stage == ImportStage.UPLOAD) "Copying in" else it.stage.working } ?: "",
        file = (batch.count { it.ok != null } + 1).coerceAtMost(batch.size), files = batch.size, progress = progress,
        words = vm.keywords,
        failure = if (left != null || failed.isEmpty()) null
            else if (failed.size == 1) "${failed[0].name} wasn't added. ${failed[0].detail.orEmpty()}".trim()
            else "${failed.size} of ${batch.size} files weren't added. ${failed[0].name}: ${failed[0].detail.orEmpty()}".trim(),
        finished = left == null && failed.isEmpty(),
        primary = "Choose another file" to { close(key); chooseFile() },
        secondary = "Close" to { close(key) },
    )
}

/**
 * Page-to-page motion for the back stack: one duration and one curve everywhere. The page on top never fades: a
 * see-through page let the one behind it show on the way back. So every page pushed on top must paint
 * its own background (FullScreen does it for those that don't).
 */
/** How one page takes another's place. Nothing fades: a page is whole from the first moment to the last, so none shines through. */
internal object PageMotion {
    const val MS = 300
    private fun <T> spec() = androidx.compose.animation.core.tween<T>(MS, easing = Motion.Move)

    fun forward(reduce: Boolean): androidx.compose.animation.ContentTransform =
        if (reduce) androidx.compose.animation.ContentTransform(androidx.compose.animation.EnterTransition.None, androidx.compose.animation.ExitTransition.None)
        else androidx.compose.animation.ContentTransform(
            androidx.compose.animation.slideInHorizontally(spec()) { it },
            androidx.compose.animation.slideOutHorizontally(spec()) { -it / 4 },
        )

    fun back(reduce: Boolean): androidx.compose.animation.ContentTransform =
        if (reduce) androidx.compose.animation.ContentTransform(androidx.compose.animation.EnterTransition.None, androidx.compose.animation.ExitTransition.None)
        else androidx.compose.animation.ContentTransform(
            androidx.compose.animation.slideInHorizontally(spec()) { -it / 4 },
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
        is Dest.FileView -> o.put("k", "file").put("doc", d.docId)
        is Dest.WhatDoreRead -> o.put("k", "read").put("doc", d.docId)
        is Dest.Extra -> o.put("k", "extra").put("route", d.route).put("arg", d.arg)
    }
    return o.toString()
}

internal fun decodeDest(s: String): Dest? {
    val o = org.json.JSONObject(s)
    return when (o.getString("k")) {
        "tabs" -> Dest.Tabs
        "settings" -> Dest.Settings
        "search" -> Dest.Search(o.optString("scope").ifEmpty { "all" })
        "file" -> Dest.FileView(o.getString("doc"))
        "read" -> Dest.WhatDoreRead(o.getString("doc"))
        "extra" -> Dest.Extra(o.getString("route"), o.getString("arg"))
        else -> null // a page this version no longer has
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
