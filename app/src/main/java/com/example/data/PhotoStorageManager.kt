package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max

data class ProcessedPhoto(
    val localPath: String,
    val thumbnailBase64: String,
    val visionBitmap: Bitmap
)

class PhotoStorageManager(private val context: Context) {

    fun createCameraCaptureUri(): Pair<Uri, File> {
        val capturesDir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
        val photoFile = File(capturesDir, "capture_${UUID.randomUUID()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            photoFile
        )
        return uri to photoFile
    }

    suspend fun processAndPersistUri(uid: String, uri: Uri): ProcessedPhoto = withContext(Dispatchers.IO) {
        val rawBitmap = decodeScaledBitmap(uri, maxEdge = 1024)
            ?: throw IllegalArgumentException("Could not decode image from selected photo.")
        val oriented = rotateIfNeeded(uri, rawBitmap)

        val userDir = File(context.filesDir, "wardrobe/$uid").apply { mkdirs() }
        val targetFile = File(userDir, "item_${UUID.randomUUID()}.jpg")
        FileOutputStream(targetFile).use { out ->
            oriented.compress(Bitmap.CompressFormat.JPEG, 82, out)
        }

        val thumbBitmap = scaleDown(oriented, maxEdge = 156)
        val thumbBytes = ByteArrayOutputStream().use { baos ->
            thumbBitmap.compress(Bitmap.CompressFormat.JPEG, 46, baos)
            baos.toByteArray()
        }
        val thumbB64 = Base64.encodeToString(thumbBytes, Base64.NO_WRAP)
            .take(38000)

        // Ensure bitmap sent to Gemini Vision stays compact and fast (< 768px edge)
        val visionBitmap = scaleDown(oriented, maxEdge = 768)

        if (thumbBitmap !== oriented && thumbBitmap !== visionBitmap) {
            thumbBitmap.recycle()
        }

        ProcessedPhoto(
            localPath = targetFile.absolutePath,
            thumbnailBase64 = thumbB64,
            visionBitmap = visionBitmap
        )
    }

    fun deleteLocalPhoto(path: String) {
        if (path.isBlank()) return
        runCatching {
            val file = File(path)
            if (file.exists() && file.absolutePath.startsWith(context.filesDir.absolutePath)) {
                file.delete()
            }
        }
    }

    private fun decodeScaledBitmap(uri: Uri, maxEdge: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (max(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > maxEdge * 2) {
            sampleSize *= 2
        }

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        } ?: return null

        return scaleDown(decoded, maxEdge)
    }

    private fun scaleDown(source: Bitmap, maxEdge: Int): Bitmap {
        val longest = max(source.width, source.height)
        if (longest <= maxEdge) return source
        val ratio = maxEdge.toFloat() / longest.toFloat()
        val width = (source.width * ratio).toInt().coerceAtLeast(1)
        val height = (source.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, width, height, true)
    }

    private fun rotateIfNeeded(uri: Uri, bitmap: Bitmap): Bitmap {
        val rotation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = android.media.ExifInterface(stream)
                when (exif.getAttributeInt(
                    android.media.ExifInterface.TAG_ORIENTATION,
                    android.media.ExifInterface.ORIENTATION_NORMAL
                )) {
                    android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)

        if (rotation == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(rotation) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
