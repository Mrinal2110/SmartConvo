package app.smartconvo.communities

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.smartconvo.ui.Card2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PICTURE_PX = 1600
/** The cloud takes pictures up to 1.5 MB. */
private const val PICTURE_MAX = 1_500_000

/** A person's photo, cropped to 4:5 like every tall photo. */
@Composable
internal fun PersonPhoto(photo: Photo, name: String, modifier: Modifier = Modifier) {
    var picture by remember(photo.at) { mutableStateOf<ImageBitmap?>(null) }
    BoxWithConstraints(modifier.width(168.dp).aspectRatio(4f / 5f).clip(RoundedCornerShape(18.dp)).background(Card2)) {
        val w = constraints.maxWidth; val h = constraints.maxHeight
        LaunchedEffect(photo.at, w, h) { picture = runCatching { Seen.photo(photo, w, h) }.getOrNull() }
        picture?.let { Image(it, "Photo of $name", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/**
 * The picked picture as the cloud wants it: turned the right way up, at most [PICTURE_PX] on its long side, a JPEG of
 * at most [PICTURE_MAX] bytes. It is drawn afresh, so the place, the time and the camera's details in the original don't go with it.
 */
internal suspend fun uprightJpeg(context: Context, uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
    runCatching {
        val bmp = if (Build.VERSION.SDK_INT >= 28) android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
            d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE // it is read back to write the JPEG
            val k = PICTURE_PX.toFloat() / maxOf(info.size.width, info.size.height)
            if (k < 1f) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
        } else oldPhonePicture(context, uri)
        bmp?.let { b ->
            listOf(85, 70, 55, 40).firstNotNullOfOrNull { q ->
                java.io.ByteArrayOutputStream().use { out -> b.compress(Bitmap.CompressFormat.JPEG, q, out); out.toByteArray() }.takeIf { it.size <= PICTURE_MAX }
            }
        }
    }.getOrNull()
}

/** Android 8 has no ImageDecoder, so the camera's rotation is applied by hand. */
private fun oldPhonePicture(context: Context, uri: Uri): Bitmap? {
    fun <T> open(use: (java.io.InputStream) -> T): T? = context.contentResolver.openInputStream(uri)?.use(use)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > PICTURE_PX) sample *= 2
    val bmp = open { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
    val turn = when (runCatching { open { android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 0) } }.getOrNull()) {
        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> return bmp
    }
    return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(turn) }, true)
}
