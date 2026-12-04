package com.example.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MediaStoreFileSaver(private val context: Context) {

  suspend fun saveToDownloads(
    stagingFile: File,
    fileName: String,
    mimeType: String,
  ): Uri = withContext(Dispatchers.IO) {
    if (!stagingFile.exists()) {
      throw IOException("Staging file missing")
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      saveViaMediaStoreDownloads(stagingFile, fileName, mimeType)
    } else {
      saveLegacyDownloads(stagingFile, fileName, mimeType)
    }
  }

  private fun saveViaMediaStoreDownloads(
    stagingFile: File,
    fileName: String,
    mimeType: String,
  ): Uri {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
      put(MediaStore.Downloads.DISPLAY_NAME, fileName)
      put(MediaStore.Downloads.MIME_TYPE, mimeType)
      put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
      put(MediaStore.Downloads.IS_PENDING, 1)
    }

    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
      ?: throw IOException("Failed to create MediaStore download entry")

    try {
      resolver.openOutputStream(uri)?.use { out ->
        FileInputStream(stagingFile).use { input ->
          input.copyTo(out, bufferSize = 32 * 1024)
        }
      } ?: throw IOException("Failed to open MediaStore output stream")

      val publishValues = ContentValues().apply {
        put(MediaStore.Downloads.IS_PENDING, 0)
      }
      resolver.update(uri, publishValues, null, null)
      stagingFile.delete()
      return uri
    } catch (e: Exception) {
      runCatching { resolver.delete(uri, null, null) }
      throw e
    }
  }

  @Suppress("DEPRECATION")
  private fun saveLegacyDownloads(
    stagingFile: File,
    fileName: String,
    mimeType: String,
  ): Uri {
    val publicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    val targetDir = if (publicDir != null && (publicDir.exists() || publicDir.mkdirs()) && publicDir.canWrite()) {
      publicDir
    } else {
      context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
    }
    if (!targetDir.exists()) targetDir.mkdirs()

    val destFile = resolveUniqueFile(targetDir, fileName)
    FileInputStream(stagingFile).use { input ->
      FileOutputStream(destFile).use { output ->
        input.copyTo(output, bufferSize = 32 * 1024)
      }
    }
    stagingFile.delete()

    MediaScannerConnection.scanFile(
      context,
      arrayOf(destFile.absolutePath),
      arrayOf(mimeType),
      null,
    )

    return runCatching {
      FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", destFile)
    }.getOrElse { Uri.fromFile(destFile) }
  }

  private fun resolveUniqueFile(dir: File, fileName: String): File {
    var candidate = File(dir, fileName)
    if (!candidate.exists()) return candidate
    val dot = fileName.lastIndexOf('.')
    val base = if (dot > 0) fileName.substring(0, dot) else fileName
    val ext = if (dot > 0) fileName.substring(dot) else ""
    var counter = 1
    while (candidate.exists()) {
      candidate = File(dir, "${base}_($counter)$ext")
      counter++
    }
    return candidate
  }
}
