package app.smartconvo.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Motion outside Home, set by admins in DoRe Console (App look > Chat, uploads and My Space). Defaults until the cloud answers. */
data class MotionSettings(
    val typeOn: Boolean = true, val typeLps: Int = 45, val typeMaxMs: Int = 1800,
    val planeMs: Int = 900, val planeCloseMs: Int = 900, val hideBtnMs: Int = 2000, val spaceLines: Boolean = true,
    /** A My Space row growing into its details, and how long Delete is held. */
    val detailsMs: Int = 380, val deleteHoldMs: Int = 2000, val tagDriftS: Int = 14,
)

/** Chat with a file, set by admins in DoRe Console (App look > Chat). The two switches count until the person changes theirs. */
data class ChatSettings(val textSp: Int = 14, val spotlight: Boolean = true, val sourceLine: Boolean = true)

/** Filled from the Home look the cloud sends (Community builds) the cloud sends (Community builds); a build without Community keeps the defaults. */
object MotionGate {
    var settings by mutableStateOf(MotionSettings())
    var chat by mutableStateOf(ChatSettings())
}
