package com.example.model

import android.webkit.MimeTypeMap
import java.net.URLDecoder
import java.util.Locale

object CategoryDetector {

  private val videoExtensions = setOf("mp4", "mkv", "webm", "avi", "mov", "flv", "wmv", "m4v", "3gp", "ts")
  private val musicExtensions = setOf("mp3", "flac", "wav", "aac", "ogg", "m4a", "opus", "wma", "mid")
  private val documentExtensions = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "epub", "rtf", "odt")
  private val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic", "heif", "avif")
  private val apkExtensions = setOf("apk", "apks", "xapk", "aab")
  private val archiveExtensions = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso", "tgz")

  private val webPageExtensions = setOf("php", "asp", "aspx", "jsp", "cgi", "html", "htm")

  fun detect(fileName: String, mimeType: String? = null): DownloadCategory {
    val ext = extractExtension(fileName)
    if (ext.isNotEmpty()) {
      when {
        ext in apkExtensions -> return DownloadCategory.APK
        ext in videoExtensions -> return DownloadCategory.VIDEO
        ext in musicExtensions -> return DownloadCategory.MUSIC
        ext in documentExtensions -> return DownloadCategory.DOCUMENTS
        ext in imageExtensions -> return DownloadCategory.IMAGES
        ext in archiveExtensions -> return DownloadCategory.ARCHIVE
      }
    }

    val normalizedMime = mimeType?.lowercase(Locale.ROOT).orEmpty()
    return when {
      normalizedMime == "application/vnd.android.package-archive" -> DownloadCategory.APK
      normalizedMime.startsWith("video/") -> DownloadCategory.VIDEO
      normalizedMime.startsWith("audio/") -> DownloadCategory.MUSIC
      normalizedMime.startsWith("image/") -> DownloadCategory.IMAGES
      normalizedMime.startsWith("text/") ||
        normalizedMime == "application/pdf" ||
        normalizedMime.contains("document") ||
        normalizedMime.contains("spreadsheet") ||
        normalizedMime.contains("presentation") ||
        normalizedMime == "application/epub+zip" -> DownloadCategory.DOCUMENTS
      normalizedMime.contains("zip") ||
        normalizedMime.contains("compressed") ||
        normalizedMime.contains("archive") ||
        normalizedMime.contains("tar") ||
        normalizedMime.contains("7z") ||
        normalizedMime.contains("rar") -> DownloadCategory.ARCHIVE
      else -> DownloadCategory.OTHER
    }
  }

  fun extractExtension(fileName: String): String {
    val clean = fileName.substringBefore('?').substringBefore('#')
    val dot = clean.lastIndexOf('.')
    if (dot <= 0 || dot >= clean.length - 1) return ""
    return clean.substring(dot + 1).lowercase(Locale.ROOT)
  }

  /**
   * Keeps [fileName] and appends an extension when it has none, taken from the server's
   * file name, then the URL, then the MIME type. Returns it unchanged if none is known.
   */
  fun ensureExtension(fileName: String, serverName: String?, url: String, mimeExtension: String?): String {
    if (extractExtension(fileName).isNotEmpty()) return fileName
    val fromUrl = extractExtension(url.substringBefore('?').substringBefore('#').substringAfter("://").substringAfter('/', ""))
      .takeIf { it !in webPageExtensions }
    val extension = extractExtension(serverName.orEmpty()).ifEmpty { fromUrl.orEmpty() }
      .ifEmpty { mimeExtension.orEmpty() }
    // Only plain alphanumeric extensions: a URL segment must never inject other characters.
    if (!extension.matches(Regex("[a-z0-9]{1,10}"))) return fileName
    return "$fileName.$extension"
  }

  fun guessMimeType(fileName: String): String {
    val ext = extractExtension(fileName)
    if (ext == "apk") return "application/vnd.android.package-archive"
    if (ext.isNotEmpty()) {
      MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
    }
    return "application/octet-stream"
  }

  fun inferFileNameFromUrl(url: String): String {
    return try {
      val withoutFragment = url.substringBefore('#')
      val withoutQuery = withoutFragment.substringBefore('?')
      val rawSegment = withoutQuery.trimEnd('/').substringAfterLast('/', "")
      val decoded = URLDecoder.decode(rawSegment, "UTF-8")
      sanitizeFileName(decoded).ifBlank { "download_${System.currentTimeMillis()}" }
    } catch (_: Exception) {
      "download_${System.currentTimeMillis()}"
    }
  }

  fun sanitizeFileName(name: String): String {
    return name
      .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
      .trim()
      .take(180)
  }
}
