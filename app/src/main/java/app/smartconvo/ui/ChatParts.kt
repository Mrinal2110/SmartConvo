package app.smartconvo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.res.painterResource
import app.smartconvo.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Outcome
import java.util.Calendar

// ------------------------------------------------------------------------------------------ home

/** Home header (kit 01): chats on the left, the "dore" name in the middle, your picture on the right. Over the
 *  panorama the buttons lose their fill and the name turns white, like the kit. */
@Composable
internal fun HomeHeader(vm: AppViewModel, onHistory: () -> Unit, overScene: Boolean = false) {
    val shell = LocalShell.current
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp).height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        // Glacier: round buttons on a soft dark glass over the morning lake, the white "dore." in the middle.
        val glass = if (overScene) Modifier.background(Color(0x5C1A2430)) else Modifier.background(Card)
        val ink = if (overScene) Color.White else TextHi
        Box(
            Modifier.size(46.dp).clip(CircleShape).then(glass).clickable(onClick = onHistory)
                .semantics { contentDescription = "Chats"; role = Role.Button },
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.nk_stack), null, Modifier.size(22.dp), tint = ink) }
        // No "dore" here: the dock at the bottom already shows it (Bru, 2026-12-16).
        Spacer(Modifier.weight(1f))
        // The app's one Search, beside the one Profile.
        Box(
            Modifier.size(46.dp).clip(CircleShape).then(glass).clickable { shell.onSearch() }
                .semantics { contentDescription = "Search"; role = Role.Button },
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.nk_search), null, Modifier.size(22.dp), tint = ink) }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.size(46.dp).clip(CircleShape).then(glass).clickable { shell.onProfile() }
                .semantics { contentDescription = "Profile and settings"; role = Role.Button },
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.nk_person), null, Modifier.size(22.dp), tint = ink) }
    }
}

/** The first letter of the name on a gold circle (a photo comes with the profile). */
@Composable
internal fun Avatar(name: String, size: androidx.compose.ui.unit.Dp, onClick: (() -> Unit)? = null) {
    // Kit: the initial in amber on the warm tint, so the amber fill stays for the one main action on screen.
    Box(
        Modifier.size(size).clip(CircleShape).background(Tint)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick).semantics { contentDescription = "Profile and settings"; role = Role.Button } else Modifier),
        contentAlignment = Alignment.Center,
    ) { Text(name.trim().take(1).uppercase().ifEmpty { "D" }, fontFamily = Serif, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold, color = GoldText) }
}

/** "Good morning," and the first name in an italic serif, in amber (kit 01), at the foot of the panorama. */
@Composable
internal fun Greeting(vm: AppViewModel, hour: Hour = Hour.now()) {
    val first = vm.displayName.ifEmpty { app.smartconvo.communities.CommunitiesEntry.accountName.orEmpty() }.trim().substringBefore(' ')
    Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 18.dp), verticalArrangement = Arrangement.Bottom) {
        Text(
            if (first.isEmpty()) hour.greeting + "." else hour.greeting + ",",
            style = Type.display.copy(fontSize = 38.sp, lineHeight = 44.sp), color = TextHi, modifier = Modifier.riseIn(0),
        )
        if (first.isNotEmpty()) Text(
            first, color = GoldText, modifier = Modifier.riseIn(1),
            style = androidx.compose.ui.text.TextStyle(
                fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                fontSize = 45.sp, lineHeight = 52.sp,
            ),
        )
        if (vm.documents.isEmpty()) Text(
            "Add a file in My Space, then ask anything about it. Files stay on this phone.",
            fontSize = 15.sp, color = Muted, modifier = Modifier.padding(top = 14.dp).riseIn(2),
        )
        Spacer(Modifier.height(24.dp))
    }
}

/** Talk to dore (kit 01): one amber circle with the wave. Long-press for the voice choices. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun TalkPill(vm: AppViewModel, onTalk: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(Pill)
                .combinedClickable(onClick = onTalk, onLongClick = { open = true }, onLongClickLabel = "Voice choices")
                .semantics { contentDescription = "Talk to dore"; role = Role.Button },
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.nk_wave), null, Modifier.size(22.dp), tint = OnPill) }
        DropdownMenu(open, { open = false }, containerColor = Card2) {
            DropdownMenuItem(text = { Text("Talk to dore") }, leadingIcon = { Icon(painterResource(R.drawable.nk_wave), null) }, onClick = { open = false; onTalk() })
            DropdownMenuItem(
                text = { Text("Read answers aloud") },
                trailingIcon = { Switch(vm.readAloud, null) },
                onClick = { vm.updateReadAloud(!vm.readAloud) },
            )
        }
    }
}

// ------------------------------------------------------------------------------------------ document chat

/**
 * A document's chat header, like a WhatsApp chat: back, the file, what it is, talk, and the ⋮ menu that holds
 * everything about the file (View file, Rename, Nickname, Stack, Share, Clear, Delete).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DocHeader(vm: AppViewModel, docId: String) {
    val nav = LocalNav.current
    val doc = vm.document(docId)
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var nicknaming by remember { mutableStateOf(false) }
    var stacking by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    // Kit 06 File chat: back, the file's tile, its name with "My Space · @nickname", the menu; then Chat | Talk to dore.
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable { nav.pop() }.semantics { contentDescription = "Back"; role = Role.Button },
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.nk_back), null, Modifier.size(22.dp), tint = TextHi) }
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Tint), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.nk_file), null, Modifier.size(22.dp), tint = Pill)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(vm.titleOf(docId), fontFamily = Serif, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (doc != null) Text(
                listOfNotNull("My Space", formatTag(doc.format), readState(vm, doc).takeIf { it != "all read" }).joinToString(" · "),
                fontSize = 14.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable { menu = true }.semantics { contentDescription = "File menu"; role = Role.Button },
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.nk_more), null, Modifier.size(22.dp), tint = TextHi) }
            DropdownMenu(menu, { menu = false }, containerColor = Card, shape = RoundedCornerShape(22.dp)) {
                fun item(icon: Int, text: String, color: Color = TextHi, onClick: () -> Unit) =
                    @Composable {
                        DropdownMenuItem(
                            text = { Text(text, color = color, fontSize = 16.sp) },
                            leadingIcon = { Icon(painterResource(icon), null, Modifier.size(22.dp), tint = color) },
                            onClick = { menu = false; onClick() },
                        )
                    }
                item(R.drawable.nk_file, "View file") { if (vm.originals.has(docId)) nav.push(Dest.FileView(docId)) else nav.push(Dest.WhatDoreRead(docId)) }()
                if (vm.showWhatDoreRead) DropdownMenuItem(
                    text = { Row { Text("What dore read "); Text("(testing)", color = Muted, fontSize = 12.sp) } },
                    leadingIcon = { Icon(painterResource(R.drawable.nk_search), null, Modifier.size(22.dp), tint = TextHi) },
                    onClick = { menu = false; nav.push(Dest.WhatDoreRead(docId)) },
                )
                item(R.drawable.nk_rename, "Rename") { renaming = true }()
                item(R.drawable.nk_tag, "Change nickname" + (vm.nicknames[docId]?.let { " (@$it)" } ?: "")) { nicknaming = true }()
                item(R.drawable.nk_grid, "Add to a stack") { stacking = true }()
                if (app.smartconvo.communities.CommunitiesEntry.ENABLED) item(R.drawable.nk_people, "Share to Community") { nav.push(Dest.Extra("publish", "|doc=$docId")) }()
                item(R.drawable.nk_chat, "Clear this chat") { clearing = true }()
                HorizontalDivider(color = Line)
                item(R.drawable.nk_trash, "Delete document", Danger) { deleting = true }()
            }
        }
    }
    if (renaming) TextPrompt("Rename", "The file stays as it is; dore shows this name.", vm.titleOf(docId), "Save", onDismiss = { renaming = false }) {
        vm.rename(docId, it); renaming = false; null
    }
    if (nicknaming) TextPrompt("Nickname", "Ask about it from home with @nickname.", vm.nicknames[docId].orEmpty(), "Save", onDismiss = { nicknaming = false }) {
        vm.setNickname(docId, it).also { e -> if (e == null) nicknaming = false }
    }
    if (stacking) ModalBottomSheet(
        onDismissRequest = { stacking = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("Add to a stack", style = Type.title)
            Text("Stacks group files. The file stays where it is and keeps its own chat.", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            val inStacks = vm.stacksOf(docId).map { it.id }.toSet()
            vm.folders.forEach { f ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                        if (f.id in inStacks) vm.removeFromFolder(f.id, listOf(docId)) else vm.addToFolder(f.id, listOf(docId))
                    }.padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("#" + f.name, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    if (f.id in inStacks) Icon(kit(app.smartconvo.R.drawable.nk_check), "In this stack", tint = GoldText)
                }
            }
            var naming by remember { mutableStateOf(false) }
            TextButton(onClick = { naming = true }) { Text("New stack", color = GoldText) }
            if (naming) TextPrompt("New stack", null, vm.suggestFolderName(), "Create", onDismiss = { naming = false }) {
                vm.createFolder(it.trim().ifEmpty { vm.suggestFolderName() }, listOf(docId)); naming = false; null
            }
        }
    }
    if (clearing) AlertDialog(
        onDismissRequest = { clearing = false }, containerColor = Card,
        title = { Text("Clear this chat?") }, text = { Text("The questions and answers go. The file stays.") },
        confirmButton = { TextButton(onClick = { vm.clearChat(); clearing = false }) { Text("Clear", color = Danger) } },
        dismissButton = { TextButton(onClick = { clearing = false }) { Text("Keep") } },
    )
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false }, containerColor = Card,
        title = { Text("Delete ${vm.titleOf(docId)}?") }, text = { Text("The file and its chat are removed from this phone.") },
        confirmButton = { TextButton(onClick = { deleting = false; nav.pop(); vm.delete(docId) }) { Text("Delete", color = Danger) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Keep") } },
    )
}

private fun readState(vm: AppViewModel, doc: app.smartconvo.engine.DocumentRevision): String =
    if (doc.notes.skippedPages.isNotEmpty()) "${doc.notes.skippedPages.size} unreadable" else "all read"

/** Glacier Chat, before the first question: what you can ask here, then three questions to start with. */
@Composable
internal fun ChatIntro(vm: AppViewModel, docId: String?, stackId: String?, onAsk: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { Suggestions(vm, docId, stackId, onAsk) }
}

/** One text box in a dialog. [onSave] returns an error to show, or null when done. */
@Composable
internal fun TextPrompt(title: String, hint: String?, initial: String, action: String, onDismiss: () -> Unit, onSave: (String) -> String?) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Card,
        title = { Text(title) },
        text = {
            Column {
                hint?.let { Text(it, fontSize = 13.sp, color = Muted, modifier = Modifier.padding(bottom = 8.dp)) }
                OutlinedTextField(text, { text = it.take(80); error = null }, singleLine = true, isError = error != null)
                error?.let { Text(it, color = Danger, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
            }
        },
        confirmButton = { TextButton(onClick = { error = onSave(text) }) { Text(action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ------------------------------------------------------------------------------------------ answer check

/**
 * "Did I make a mistake?" and Report: dore asks the same question again from scratch and shows what it found
 * and the four checks. If it is still wrong, the person says what was off and reports it for review.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AnswerCheckSheet(vm: AppViewModel, turn: ChatTurn, onClose: () -> Unit, reportOnly: Boolean = false) {
    var fresh by remember { mutableStateOf<AnswerRecord?>(null) }
    // Report goes straight to "what was off"; "Did I make a mistake?" checks again first (kit 21, 22).
    var done by remember { mutableStateOf(reportOnly) }
    var reason by remember { mutableStateOf<String?>(null) }
    var sent by remember { mutableStateOf(false) }
    LaunchedEffect(turn.seq) { if (!reportOnly) { fresh = vm.recheck(turn); done = true } }
    ModalBottomSheet(
        onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Card, contentColor = TextHi, shape = SHEET_SHAPE,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp).verticalScroll(rememberScrollState())) {
            Text(if (reportOnly) "Report this answer" else if (done) "I checked again" else "Checking again…", style = Type.title)
            Spacer(Modifier.height(12.dp))
            val before = turn.answer
            val after = fresh
            if (reportOnly) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card2).padding(14.dp)) {
                Text(before?.display?.substringBefore('\n').orEmpty(), fontSize = 15.sp, lineHeight = 21.sp)
                Text("You asked: ${turn.question}", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
            }
            if (done && !reportOnly) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Tint).padding(14.dp)) {
                val same = after != null && before != null && after.display.substringBefore('\n') == before.display.substringBefore('\n')
                Text(
                    when {
                        after == null -> "I couldn't check this one again."
                        same -> "Same answer: ${after.display.substringBefore('\n')}"
                        after.outcome == Outcome.MISSING -> "This time I couldn't find it for sure, so the first answer may be wrong."
                        else -> "This time I found: ${after.display.substringBefore('\n')}"
                    },
                    fontSize = 15.sp, lineHeight = 21.sp,
                )
                val checks = (after ?: before)?.checks.orEmpty()
                if (checks.isNotEmpty()) Column(Modifier.padding(top = 10.dp)) {
                    checks.forEach { c ->
                        Row(Modifier.padding(vertical = 2.dp)) {
                            Text(when (c.passed) { true -> "✓"; false -> "✕"; null -> "·" }, color = when (c.passed) { true -> Green; false -> Danger; null -> Muted }, fontSize = 13.sp, modifier = Modifier.width(18.dp))
                            Text(c.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("  " + c.note, fontSize = 13.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (done && !sent) {
                Text(if (reportOnly) "What was off?" else "Still wrong? Tell dore what was off", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                listOf("Wrong number or name", "Wrong part of the file", "Something is missing", "It should have said it wasn't there").forEach { r ->
                    val on = reason == r
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (on) Tint else Color.Transparent).border(1.dp, if (on) GoldText else Line, RoundedCornerShape(14.dp)).clickable { reason = r }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(18.dp).clip(CircleShape).border(1.5.dp, if (on) Gold else Muted, CircleShape), contentAlignment = Alignment.Center) {
                            if (on) Box(Modifier.size(9.dp).clip(CircleShape).background(Gold))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(r, fontSize = 15.sp)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuietButton(if (reportOnly) "Cancel" else "Looks right now", Modifier.weight(1f).height(50.dp)) { onClose() }
                    PillButton("Report", modifier = Modifier.weight(1f), enabled = reason != null) { vm.reportAnswer(turn, reason!!); sent = true }
                }
                Text(
                    "Only the question, the answer and the kind of value are sent. Document text stays on your phone.",
                    fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 10.dp),
                )
            }
            if (sent) Text("Thanks. A person will look at it, and a confirmed mistake becomes a permanent test.", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 16.dp))
        }
    }
}
