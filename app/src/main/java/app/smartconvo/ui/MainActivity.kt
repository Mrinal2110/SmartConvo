package app.smartconvo.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val SHEET_SHAPE = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
internal val MIMES = arrayOf(
    "application/pdf", "text/plain",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "application/vnd.oasis.opendocument.text",
    "application/vnd.oasis.opendocument.spreadsheet",
    "application/vnd.oasis.opendocument.presentation",
    "application/epub+zip",
    // RTF and the old Office 97-2003 formats (.doc, .xls, .ppt).
    "application/rtf", "text/rtf", "application/msword", "application/vnd.ms-excel", "application/vnd.ms-powerpoint",
    // CSV and TSV: phones label them in several ways.
    "text/csv", "text/comma-separated-values", "application/csv", "text/tab-separated-values",
)
/** The documents dore reads. */
internal val PICK_MIMES = MIMES
/** What "Add file" offers: anything, as a post takes (round 2, 23 Dec). The offline build keeps only documents. */
internal val ADD_MIMES: Array<String> get() = if (app.smartconvo.communities.CommunitiesEntry.ENABLED) arrayOf("*/*") else MIMES

/** Actions the screen headers share: the add sheet, Settings, and moving between places. */
internal class Shell(
    val onAdd: () -> Unit, val onSettings: () -> Unit,
    val onLibrary: () -> Unit = {}, val onCommunities: () -> Unit = {},
    /** The avatar: the Profile (kit 07) when Community is built in, otherwise Settings. */
    val onProfile: () -> Unit = onSettings,
    /** The one Search page. */
    val onSearch: () -> Unit = {},
    /** Search opened from one place ("space" or "community"): it searches only that place's things. */
    val onSearchIn: (String) -> Unit = { onSearch() },
)
internal val LocalShell = staticCompositionLocalOf { Shell({}, {}) }

/** What the Communities screens may do in the rest of the app (the module itself is behind a build flag). */
class CommunitiesHost(
    val vm: AppViewModel,
    val back: () -> Unit,
    /** Opens a Community page full screen on the app's back stack (route name and its argument). */
    val open: (route: String, arg: String) -> Unit = { _, _ -> },
    val openSettings: () -> Unit = {},
    /** The app's one Search page (files, stacks and communities). */
    val openSearch: () -> Unit = {},
)

/** Space the floating navigation takes at the bottom of each screen. */
internal val NAV_SPACE = 16.dp

class MainActivity : ComponentActivity() {
    internal val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeAtLaunch.beforeFirstFrame(this)
        if (savedInstanceState == null) receive(intent)
        setContent {
            // Status and navigation icons follow the app's own look (light unless dark is chosen), not the phone's.
            val dark = when (vm.theme) { "dark" -> true; "light" -> false; else -> androidx.compose.foundation.isSystemInDarkTheme() }
            androidx.compose.runtime.LaunchedEffect(dark) {
                val bar = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(bar, bar)
            }
            SmartConvoTheme(dark) {
                // Text size from Settings, on top of the phone's own font size.
                val density = androidx.compose.ui.platform.LocalDensity.current
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, density.fontScale * vm.textScale),
                ) {
                    Surface(Modifier.fillMaxSize(), color = Bg) {
                        app.smartconvo.communities.CommunitiesEntry.StartGate(vm) { MainScreen(vm) }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    /** Share to dore and Open with dore: files come into My Space (shared text becomes a text file). */
    private fun receive(intent: android.content.Intent?) {
        intent ?: return
        if (intent.data?.let(app.smartconvo.communities.CommunitiesEntry::openLink) == true) {
            vm.pendingPlace = TAB_HOME
            setIntent(android.content.Intent())
            return
        }
        val uris: List<android.net.Uri> = when (intent.action) {
            android.content.Intent.ACTION_SEND -> listOfNotNull(
                if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(android.content.Intent.EXTRA_STREAM),
            )
            android.content.Intent.ACTION_SEND_MULTIPLE -> (
                if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM)
                ).orEmpty()
            android.content.Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            else -> return
        }
        if (uris.isNotEmpty()) vm.importShared(uris)
        else intent.getStringExtra(android.content.Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let { text ->
            vm.importText(intent.getStringExtra(android.content.Intent.EXTRA_SUBJECT) ?: "Shared text", text)
        }
        vm.pendingPlace = TAB_SPACE
        setIntent(android.content.Intent())
    }
}

@Composable
internal fun AddChoice(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    // Kit 15: an amber kit icon, the title and a quiet line under it, hairlines between rows.
    Row(
        Modifier.fillMaxWidth().pressable(label = title, onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(androidx.compose.ui.res.painterResource(icon), null, Modifier.size(24.dp), tint = GoldText)
        Spacer(Modifier.width(18.dp))
        Column {
            Text(title, fontSize = 17.sp, fontFamily = Serif, fontWeight = FontWeight.Bold)
            Text(subtitle, fontSize = 14.sp, color = Muted)
        }
    }
    Hairline()
}
