package app.smartconvo.communities

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.smartconvo.ui.Bg
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.Muted
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.ds

/** The square of a picture that is kept: its middle and its side, in the picture's own pixels. It never leaves the picture. */
internal data class PhotoCrop(val w: Int, val h: Int, val x: Float = w / 2f, val y: Float = h / 2f, val side: Float = minOf(w, h).toFloat()) {
    val left get() = x - side / 2
    val top get() = y - side / 2

    /** After the fingers moved by [pan] and spread by [zoom] around [at], in a frame [frame] wide. What is under the fingers stays under them. */
    fun moved(pan: Offset, zoom: Float, at: Offset, frame: Float): PhotoCrop {
        val whole = minOf(w, h).toFloat()
        val now = (side / zoom).coerceIn(whole / CLOSEST, whole)
        val fx = at.x / frame - 0.5f
        val fy = at.y / frame - 0.5f
        val nx = x + fx * (side - now) - pan.x * now / frame
        val ny = y + fy * (side - now) - pan.y * now / frame
        return copy(x = nx.coerceIn(now / 2, w - now / 2), y = ny.coerceIn(now / 2, h - now / 2), side = now)
    }

    fun cut(b: Bitmap): Bitmap {
        val s = side.toInt().coerceIn(1, minOf(b.width, b.height))
        return Bitmap.createBitmap(b, left.toInt().coerceIn(0, b.width - s), top.toInt().coerceIn(0, b.height - s), s, s)
    }

    companion object { const val CLOSEST = 5f }
}

/** After choosing a profile picture: move it and size it in its frame, then save. The circle is what posts show of it. */
@Composable
internal fun PhotoFrame(picture: Bitmap, busy: Boolean, problem: String?, onSave: (Bitmap) -> Unit, onClose: () -> Unit) {
    var crop by remember(picture) { mutableStateOf(PhotoCrop(picture.width, picture.height)) }
    val image = remember(picture) { picture.asImageBitmap() }
    androidx.activity.compose.BackHandler { if (!busy) onClose() }
    Column(Modifier.fillMaxSize().background(Bg).pointerInput(Unit) { detectTapGestures {} }.statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
        KitTop("Place your photo", { if (!busy) onClose() })
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(
                Modifier.widthIn(max = 520.dp).aspectRatio(1f).clip(RoundedCornerShape(18.dp)).semantics { contentDescription = "Your photo. Drag to move it, pinch to size it" }
                    .pointerInput(picture, busy) { if (!busy) detectTransformGestures { at, pan, zoom, _ -> crop = crop.moved(pan, zoom, at, size.width.toFloat()) } }
                    .pointerInput(picture, busy) { if (!busy) detectTapGestures(onDoubleTap = { at -> crop = if (crop.side < minOf(crop.w, crop.h) * 0.9f) PhotoCrop(crop.w, crop.h) else crop.moved(Offset.Zero, 2f, at, size.width.toFloat()) }) },
            ) {
                val k = size.width / crop.side
                drawImage(image, dstOffset = IntOffset((-crop.left * k).toInt(), (-crop.top * k).toInt()), dstSize = IntSize((crop.w * k).toInt() + 1, (crop.h * k).toInt() + 1), filterQuality = FilterQuality.Medium)
                drawPath(Path().apply { fillType = PathFillType.EvenOdd; addRect(Rect(Offset.Zero, size)); addOval(Rect(Offset.Zero, size)) }, Color.Black.copy(alpha = 0.4f))
                drawCircle(Color.White.copy(alpha = 0.9f), size.width / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
            }
        }
        Text("Drag to move it, pinch to size it. Your profile shows the square, your posts the circle.", fontSize = 14.ds, lineHeight = 20.ds, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp))
        Status(problem, true)
        PillButton("Save", modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp), busy = busy, enabled = !busy) { onSave(crop.cut(picture)) }
    }
}
