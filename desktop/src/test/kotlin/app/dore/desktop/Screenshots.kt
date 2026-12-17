package app.dore.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import app.dore.desktop.data.PdfBoxTextSource
import app.dore.desktop.data.SqliteStore
import app.dore.desktop.security.DevelopmentOnly
import app.dore.desktop.security.Originals
import app.dore.desktop.security.Vault
import app.dore.desktop.ui.DoreTheme
import app.dore.desktop.ui.Place
import app.dore.desktop.ui.Shell
import app.dore.desktop.ui.SignInScreen
import app.dore.desktop.usage.Usage
import kotlinx.coroutines.Dispatchers
import org.jetbrains.skia.EncodedImageFormat
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test

/**
 * Renders the real screens off-screen with sample files, into -Pdore.shotsDir (skipped when not set). Used to
 * check the look and to attach screenshots to the pull request; no window or display is needed.
 */
class Screenshots {
    @TempDir lateinit var dir: File

    private fun shoot(out: File, name: String, dark: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
        val scene = ImageComposeScene(1280, 820, Density(1.5f)) { DoreTheme(dark) { content() } }
        repeat(3) { scene.render(it * 16_000_000L) } // let entrance effects settle
        val img = scene.render(200_000_000L)
        File(out, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        scene.close()
    }

    @Test fun screens() {
        val outPath = System.getProperty("dore.shotsDir").orEmpty()
        assumeTrue(outPath.isNotBlank())
        val out = File(outPath).apply { mkdirs() }
        val vault = Vault.open(dir, DevelopmentOnly)
        val store = SqliteStore(File(dir, "dore.db"), vault)
        val settings = Settings(File(dir, "settings.json"))
        val usage = Usage(settings, "", "0.8.0", { null })
        val now = Dispatchers.Unconfined
        val state = AppState(store, Originals(File(dir, "o"), vault), settings, usage, main = now, io = now, work = now)

        shoot(out, "1-sign-in") { SignInScreen(true, false, null) {} }
        shoot(out, "2-my-space-empty") { Shell(state, null, Place.SPACE, {}, {}, {}, {}) }

        val files = listOf("Leave-Policy.txt", "Mrinal-Resume.pdf", "Invoice-INV-2026-0417.docx", "Forest-Cafe-Pitch-Deck.pdf").map { name ->
            File(dir, name).apply { writeBytes(Screenshots::class.java.getResourceAsStream("/$name")!!.readBytes()) }
        }
        state.importFiles(files)
        state.dismissImports()
        val leave = state.documents.first { it.name == "Leave-Policy.txt" }
        val invoice = state.documents.first { it.name.startsWith("Invoice") }
        state.setNickname(leave.docId, "hr rules")
        state.setNickname(invoice.docId, "invoice")
        state.createStack("Work", listOf(leave.docId, invoice.docId))
        shoot(out, "3-my-space") { Shell(state, null, Place.SPACE, {}, {}, {}, {}) }
        shoot(out, "4-dore-greeting") { Shell(state, null, Place.DORE, {}, {}, {}, {}) }

        state.ask("How many days of annual leave do I get?")
        state.ask("What is the total on @invoice?")
        state.ask("What's Mrinal's email?")
        shoot(out, "5-dore-chat") { Shell(state, null, Place.DORE, {}, {}, {}, {}) }
        shoot(out, "6-dore-chat-dark", dark = true) { Shell(state, null, Place.DORE, {}, {}, {}, {}) }
        store.close()
    }
}
