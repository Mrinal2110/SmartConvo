package app.smartconvo.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Motion outside Home, set by admins in DoRe Console (App look > Uploads and My Space). Defaults until the cloud answers. */
data class MotionSettings(
    val planeMs: Int = 900, val planeCloseMs: Int = 900, val hideBtnMs: Int = 2000, val spaceLines: Boolean = true,
    /** A My Space row growing into its details, and how long Delete is held. */
    val detailsMs: Int = 380, val deleteHoldMs: Int = 2000, val tagDriftS: Int = 14,
)

/** Filled from the Home look the cloud sends (Community builds); a build without Community keeps the defaults. */
object MotionGate {
    var settings by mutableStateOf(MotionSettings())
}
