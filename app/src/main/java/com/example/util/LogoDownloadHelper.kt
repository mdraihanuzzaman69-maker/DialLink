package com.example.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object LogoDownloadHelper {
    const val FILE_NAME = "NxtSip_Logo.jpg"

    suspend fun saveLogoJpgToDevice(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.resources.openRawResource(R.raw.nxtsip_logo).use { it.readBytes() }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val relativePath = "${Environment.DIRECTORY_PICTURES}/NxtSip"
                // Reuse cleanly by inserting a unique timestamped JPG if an identical name already exists
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, FILE_NAME)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create gallery entry")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        out.flush()
                    } ?: error("Could not open output stream")
                    val ready = ContentValues().apply {
                        put(MediaStore.Images.Media.IS_PENDING, 0)
                    }
                    resolver.update(uri, ready, null, null)
                } catch (t: Throwable) {
                    resolver.delete(uri, null, null)
                    throw t
                }
                "Pictures/NxtSip/$FILE_NAME"
            } else {
                val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                    ?: context.filesDir
                val targetDir = File(baseDir, "NxtSip").apply { mkdirs() }
                val outFile = File(targetDir, FILE_NAME)
                FileOutputStream(outFile).use { out ->
                    out.write(bytes)
                    out.flush()
                }
                outFile.absolutePath
            }
        }
    }

    suspend fun saveLogoAndToast(context: Context) {
        val result = saveLogoJpgToDevice(context)
        withContext(Dispatchers.Main) {
            result.onSuccess { path ->
                Toast.makeText(
                    context,
                    "Saved NxtSip logo JPG to $path",
                    Toast.LENGTH_SHORT
                ).show()
            }.onFailure {
                Toast.makeText(
                    context,
                    "Could not save logo image",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
}
