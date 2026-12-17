package app.dore.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.dore.desktop.auth.Auth
import app.dore.desktop.auth.AuthConfig
import app.dore.desktop.auth.Session
import app.dore.desktop.auth.SignInException
import app.dore.desktop.data.SqliteStore
import app.dore.desktop.security.KeyProtector
import app.dore.desktop.security.Originals
import app.dore.desktop.security.Vault
import app.dore.desktop.ui.DoreTheme
import app.dore.desktop.ui.PasteDialog
import app.dore.desktop.ui.Place
import app.dore.desktop.ui.Shell
import app.dore.desktop.ui.SignInScreen
import app.dore.desktop.usage.Usage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetDropEvent
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.util.prefs.Preferences
import kotlin.system.exitProcess

private const val API_URL_PROPERTY = "dore.apiUrl"

fun main() {
    val dir = AppPaths.dataDir
    // One dore at a time: two windows writing the same library would fight over it.
    val lock: FileLock? = runCatching { RandomAccessFile(File(dir, ".lock"), "rw").channel.tryLock() }.getOrNull()
    if (lock == null) { System.err.println("dore is already running."); exitProcess(0) }

    val vault = Vault.open(dir, KeyProtector.forThisPc(AppPaths.isWindows))
    val store = SqliteStore(File(dir, "dore.db"), vault)
    val settings = Settings(File(dir, "settings.json"))
    val auth = Auth(AuthConfig.fromSystem(), vault, File(dir, "session.bin"), openBrowser = { Desktop.getDesktop().browse(it) })
    val usage = Usage(
        settings, apiUrl = System.getProperty(API_URL_PROPERTY).orEmpty(), appVersion = System.getProperty("dore.version") ?: "dev",
        idToken = { auth.idToken() },
    )

    application {
        val win = rememberWindowState(size = DpSize(1180.dp, 780.dp))
        val prefs = remember { Preferences.userRoot().node("app/dore/window") }
        val ui = rememberCoroutineScope()
        val state = remember { AppState(store, Originals(File(dir, "originals"), vault), settings, usage) }
        var session by remember { mutableStateOf(auth.session) }
        var signingIn by remember { mutableStateOf(false) }
        var signInError by remember { mutableStateOf<String?>(null) }
        var place by remember { mutableStateOf(if (state.documents.isEmpty()) Place.SPACE else Place.DORE) }
        var pasting by remember { mutableStateOf(false) }
        val frame = remember { arrayOfNulls<java.awt.Frame>(1) }

        LaunchedEffect(Unit) {
            if (session != null) usage.record("beta_open")
            // Send queued usage events in the background, at most every 30 seconds, only when switched on.
            while (true) { withContext(Dispatchers.IO) { usage.flush() }; delay(30_000) }
        }

        Window(
            onCloseRequest = {
                ui.launch(Dispatchers.IO) { usage.flush(force = true) }
                store.close(); lock.release(); exitApplication()
            },
            state = win, title = "dore",
            onKeyEvent = { e ->
                // Ctrl+O adds files, Ctrl+N starts a new chat, Ctrl+1 and Ctrl+2 switch places.
                if (e.type != KeyEventType.KeyDown || !e.isCtrlPressed) false else when (e.key) {
                    Key.O -> { frame[0]?.let(::chooseFiles)?.let { state.importFiles(it); place = Place.SPACE }; true }
                    Key.N -> { state.newChat(); place = Place.DORE; true }
                    Key.One -> { place = Place.SPACE; true }
                    Key.Two -> { place = Place.DORE; true }
                    else -> false
                }
            },
        ) {
            LaunchedEffect(Unit) {
                frame[0] = window
                window.minimumSize = java.awt.Dimension(900, 600)
                // Files dropped from Explorer go straight into My Space.
                window.dropTarget = object : DropTarget() {
                    @Synchronized override fun drop(e: DropTargetDropEvent) {
                        e.acceptDrop(DnDConstants.ACTION_COPY)
                        @Suppress("UNCHECKED_CAST")
                        val files = runCatching { e.transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File> }.getOrDefault(emptyList())
                        if (files.isNotEmpty() && session != null) { state.importFiles(files.filter { it.isFile }); place = Place.SPACE }
                        e.dropComplete(true)
                    }
                }
                prefs.getInt("w", 0).takeIf { it > 0 }?.let { w -> window.setSize(w, prefs.getInt("h", 780)) }
                window.addComponentListener(object : java.awt.event.ComponentAdapter() {
                    override fun componentResized(e: java.awt.event.ComponentEvent) { prefs.putInt("w", window.width); prefs.putInt("h", window.height) }
                })
            }

            DoreTheme(state.dark) {
                // Sign-in is required: there is no way past this screen without a Google account (no guest, no skip).
                if (session == null) {
                    SignInScreen(AuthConfig.fromSystem().complete, signingIn, signInError) {
                        signingIn = true; signInError = null
                        ui.launch(Dispatchers.IO) {
                            val result = runCatching { auth.signIn() }
                            withContext(Dispatchers.Main) {
                                signingIn = false
                                result.onSuccess { session = it; usage.record("beta_open"); window.toFront() }
                                result.onFailure { signInError = (it as? SignInException)?.message ?: "Sign-in failed. Try again." }
                            }
                        }
                    }
                } else {
                    Shell(
                        state, session, place, { place = it },
                        onAddFiles = { chooseFiles(window)?.let { state.importFiles(it); place = Place.SPACE } },
                        onPaste = { pasting = true },
                        onSignOut = { auth.signOut(); session = null },
                    )
                    if (pasting) PasteDialog({ pasting = false }) { name, text -> state.importText(name, text); pasting = false }
                }
            }
        }
    }
}

/** The real Windows open dialog, several files at once. */
private fun chooseFiles(parent: java.awt.Frame): List<File>? {
    val d = FileDialog(parent, "Add files to My Space", FileDialog.LOAD).apply {
        isMultipleMode = true
        file = "*.pdf;*.docx;*.xlsx;*.pptx;*.epub;*.odt;*.ods;*.odp;*.txt"
        isVisible = true
    }
    return d.files.toList().takeIf { it.isNotEmpty() }
}

