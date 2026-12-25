package com.folenzo.app.communities

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.folenzo.app.ui.ds
import androidx.core.content.FileProvider
import com.folenzo.app.BuildConfig
import kotlinx.coroutines.launch
import java.io.File

/**
 * Settings > About > Check for updates (tester builds, Community build only).
 *
 * CI uploads each tester APK with app/latest.json; the server answers signed-in testers with the newest build
 * number and a 10-minute link. The APK is checked against its SHA-256, then handed to Android's installer, which
 * installs it over this one: same app id and same folenzo key, so files and sign-in stay.
 */
internal object Updates {
    sealed interface State {
        data object Idle : State
        data object Checking : State
        data class UpToDate(val build: Int) : State
        data class Available(val build: Int, val size: Long) : State
        data class Downloading(val build: Int, val percent: Int) : State
        data class Ready(val build: Int, val file: File) : State
        data class Failed(val message: String) : State
    }

    var state by mutableStateOf<State>(State.Idle)
        private set

    private fun dir(context: Context) = File(context.cacheDir, "update")

    suspend fun check(context: Context) {
        state = State.Checking
        state = runCatching {
            dir(context).deleteRecursively() // an older download is never installed
            val j = Api.latestApp()
            val build = j.getInt("build")
            if (build > BuildConfig.BUILD_NUMBER) State.Available(build, j.optLong("size")) else State.UpToDate(build)
        }.getOrElse { e ->
            if (e is ApiError && e.code == 404) State.UpToDate(BuildConfig.BUILD_NUMBER)
            else State.Failed(e.message ?: "Couldn't check, try again")
        }
    }

    suspend fun download(context: Context) {
        val target = (state as? State.Available)?.build ?: return
        state = State.Downloading(target, 0)
        state = runCatching {
            val j = Api.latestApp() // a fresh link: the one from the check may have expired
            val build = j.getInt("build")
            val size = j.optLong("size").coerceAtLeast(1)
            val file = File(dir(context), "folenzo-$build.apk")
            val sha = Api.downloadTo(j.getString("url"), file) { done ->
                state = State.Downloading(build, ((done * 100) / size).toInt().coerceIn(0, 99))
            }
            if (!sha.equals(j.getString("sha256"), ignoreCase = true)) {
                file.delete()
                State.Failed("The download was damaged. Tap Check for updates to try again.")
            } else State.Ready(build, file)
        }.getOrElse { State.Failed(it.message ?: "Download failed, try again") }
    }

    /** Android asks the tester to confirm; the first time, it asks them to allow folenzo to install updates. */
    fun install(context: Context) {
        val file = (state as? State.Ready)?.file?.takeIf { it.exists() } ?: run { state = State.Idle; return }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.view", file)
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { state = State.Failed("Couldn't open the installer") }
    }

    @Composable
    fun Row() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val s = state
        val (title, detail) = when (s) {
            State.Idle -> "Check for updates" to "Get the newest tester build. Your files stay."
            State.Checking -> "Checking for updates" to "One moment"
            is State.UpToDate -> "You're up to date" to "Build ${BuildConfig.BUILD_NUMBER} is the newest. Tap to check again."
            is State.Available -> "Update to build ${s.build}" to
                (if (s.size > 0) "%.0f MB. ".format(s.size / 1_000_000.0) else "") + "Tap to download. Your files stay."
            is State.Downloading -> "Downloading build ${s.build}" to "${s.percent}%"
            is State.Ready -> "Install build ${s.build}" to
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls())
                    "First allow ${com.folenzo.app.ui.Brand.name} to install updates, then come back and tap again."
                else "Tap, then Update. ${com.folenzo.app.ui.Brand.name} restarts with your files and sign-in."
            is State.Failed -> "Check for updates" to s.message
        }
        Column(
            Modifier.fillMaxWidth().clickable {
                when (s) {
                    State.Checking, is State.Downloading -> {}
                    is State.Available -> scope.launch { download(context.applicationContext) }
                    is State.Ready -> install(context)
                    else -> scope.launch { check(context.applicationContext) }
                }
            }.padding(vertical = 10.dp),
        ) {
            Text(title, fontSize = 14.ds, lineHeight = 20.ds, fontWeight = FontWeight.Medium, color = com.folenzo.app.ui.TextHi)
            Text(detail, fontSize = 12.ds, lineHeight = 17.ds, color = com.folenzo.app.ui.Muted)
        }
    }
}
