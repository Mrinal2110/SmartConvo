package app.smartconvo.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Motion outside Home, set by admins in DoRe Console (App look > Chat, uploads and My Space). Defaults until the cloud answers. */
data class MotionSettings(
    val typeOn: Boolean = true, val typeLps: Int = 45, val typeMaxMs: Int = 1800,
    val planeMs: Int = 900, val planeCloseMs: Int = 900, val hideBtnMs: Int = 2000, val spaceLines: Boolean = true,
)

/** Filled from the Home look the cloud sends (Community builds); a build without Community keeps the defaults. */
object MotionGate {
    var settings by mutableStateOf(MotionSettings())
}
