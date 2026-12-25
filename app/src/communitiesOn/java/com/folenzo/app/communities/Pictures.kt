package com.folenzo.app.communities

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PICTURE_PX = 1600
/** The cloud takes pictures up to 1.5 MB. */
private const val PICTURE_MAX = 1_500_000

/**
 * The picked picture as the cloud wants it: turned the right way up, at most [PICTURE_PX] on its long side, a JPEG of
 * at most [PICTURE_MAX] bytes. It is drawn afresh, so the place, the time and the camera's details in the original don't go with it.
 */
internal suspend fun uprightJpeg(context: Context, uri: Uri): ByteArray? = uprightPicture(context, uri)?.let { jpegOf(it) }

/** The picked picture turned the right way up, at most [PICTURE_PX] on its long side. */
internal suspend fun uprightPicture(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        if (Build.VERSION.SDK_INT >= 28) android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
            d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE // it is read back to write the JPEG
            val k = PICTURE_PX.toFloat() / maxOf(info.size.width, info.size.height)
            if (k < 1f) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
        } else oldPhonePicture(context, uri)
    }.getOrNull()
}

/** A JPEG of at most [PICTURE_MAX] bytes. */
internal suspend fun jpegOf(b: Bitmap): ByteArray? = withContext(Dispatchers.IO) {
    listOf(85, 70, 55, 40).firstNotNullOfOrNull { q ->
        java.io.ByteArrayOutputStream().use { out -> b.compress(Bitmap.CompressFormat.JPEG, q, out); out.toByteArray() }.takeIf { it.size <= PICTURE_MAX }
    }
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
