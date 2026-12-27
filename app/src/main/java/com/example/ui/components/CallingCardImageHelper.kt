package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object CallingCardImageHelper {
    private val bitmapCache = LruCache<String, ImageBitmap>(16)

    fun copyPickedPhotoToInternal(context: Context, sourceUri: Uri): String? {
        return runCatching {
            val dir = File(context.filesDir, "calling_cards").apply { mkdirs() }
            val outFile = File(dir, "card_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            if (outFile.length() <= 0L) {
                outFile.delete()
                return null
            }
            outFile.absolutePath
        }.getOrNull()
    }

    fun decodeSampledBitmap(path: String, maxSizePx: Int = 640): Bitmap? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sampleSize = 1
            while ((bounds.outWidth / sampleSize) > maxSizePx ||
                (bounds.outHeight / sampleSize) > maxSizePx
            ) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull()
    }

    fun getCachedOrNull(path: String): ImageBitmap? =
        if (path.isBlank()) null else bitmapCache.get(path)

    fun getCachedOrDecode(path: String): ImageBitmap? {
        if (path.isBlank()) return null
        bitmapCache.get(path)?.let { return it }
        val decoded = decodeSampledBitmap(path)?.asImageBitmap() ?: return null
        bitmapCache.put(path, decoded)
        return decoded
    }
}

@Composable
fun CallingCardPhotoAvatar(
    photoPath: String,
    fallbackName: String,
    size: Dp,
    modifier: Modifier = Modifier,
    fallbackBgColor: Color? = null
) {
    val cachedImmediately = remember(photoPath) {
        if (photoPath.isBlank()) null else CallingCardImageHelper.getCachedOrNull(photoPath)
    }
    val imageState = produceState<ImageBitmap?>(initialValue = cachedImmediately, key1 = photoPath) {
        value = if (photoPath.isBlank()) {
            null
        } else {
            cachedImmediately ?: withContext(Dispatchers.IO) {
                CallingCardImageHelper.getCachedOrDecode(photoPath)
            }
        }
    }
    val bmp = imageState.value
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = "$fallbackName photo",
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(fallbackBgColor ?: Color(0xFF28303D), CircleShape)
        )
    } else {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            ContactAvatar(
                name = fallbackName,
                size = size,
                precomputedColor = fallbackBgColor
            )
        }
    }
}
