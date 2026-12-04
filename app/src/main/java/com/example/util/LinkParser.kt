package com.example.util

import com.example.model.CategoryDetector
import com.example.model.DownloadCategory
import com.example.model.LinkSource
import com.example.model.PendingDownloadRequest
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

object LinkParser {

  private val urlRegex = Regex("(https?://[^\\s<>\"']+|katalisdm://[^\\s<>\"']+)", RegexOption.IGNORE_CASE)

  fun parseUserUrl(
    rawInput: String,
    customFileName: String? = null,
    source: LinkSource = LinkSource.MANUAL,
    supportedCheck: (String) -> Boolean,
  ): PendingDownloadRequest? {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return null

    val resolved = if (trimmed.lowercase(Locale.ROOT).startsWith("katalisdm://")) {
      unwrapKatalisScheme(trimmed)
    } else {
      ExtractedLink(url = trimmed, suggestedName = null)
    } ?: return null

    if (!supportedCheck(resolved.url)) return null
    if (!isValidHttpUrl(resolved.url)) return null

    val name = customFileName?.trim()?.takeIf { it.isNotBlank() }
      ?: resolved.suggestedName?.takeIf { it.isNotBlank() }
      ?: CategoryDetector.inferFileNameFromUrl(resolved.url)
    val sanitized = CategoryDetector.sanitizeFileName(name)
    val category = CategoryDetector.detect(sanitized)

    return PendingDownloadRequest(
      url = resolved.url,
      suggestedFileName = sanitized,
      detectedCategory = category,
      source = source,
      engineId = HttpEngineId,
    )
  }

  fun parseSharedText(
    sharedText: String,
    supportedCheck: (String) -> Boolean,
  ): PendingDownloadRequest? {
    val match = urlRegex.find(sharedText)?.value ?: return null
    val cleaned = match.trimEnd('.', ',', ';', ')', ']')
    return parseUserUrl(
      rawInput = cleaned,
      source = LinkSource.SHARE_INTENT,
      supportedCheck = supportedCheck,
    )
  }

  fun parseDeepLinkUri(
    uriString: String,
    supportedCheck: (String) -> Boolean,
  ): PendingDownloadRequest? {
    return parseUserUrl(
      rawInput = uriString,
      source = LinkSource.DEEP_LINK,
      supportedCheck = supportedCheck,
    )
  }

  private fun unwrapKatalisScheme(raw: String): ExtractedLink? {
    return try {
      val uri = URI(raw)
      val query = uri.rawQuery
      if (!query.isNullOrBlank()) {
        val params = query.split("&").associate { pair ->
          val idx = pair.indexOf('=')
          if (idx == -1) {
            URLDecoder.decode(pair, "UTF-8") to ""
          } else {
            URLDecoder.decode(pair.substring(0, idx), "UTF-8") to
              URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
          }
        }
        val targetUrl = params["url"] ?: params["link"] ?: params["u"]
        if (!targetUrl.isNullOrBlank()) {
          return ExtractedLink(
            url = targetUrl.trim(),
            suggestedName = params["name"] ?: params["filename"],
          )
        }
      }
      val stripped = raw.substringAfter("://").trim()
      if (stripped.startsWith("http://", ignoreCase = true) || stripped.startsWith("https://", ignoreCase = true)) {
        ExtractedLink(url = stripped, suggestedName = null)
      } else if (stripped.contains('.')) {
        ExtractedLink(url = "https://$stripped", suggestedName = null)
      } else {
        null
      }
    } catch (_: Exception) {
      null
    }
  }

  private fun isValidHttpUrl(url: String): Boolean {
    return try {
      val uri = URI(url)
      val scheme = uri.scheme?.lowercase(Locale.ROOT)
      (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
    } catch (_: Exception) {
      false
    }
  }

  private data class ExtractedLink(
    val url: String,
    val suggestedName: String?,
  )

  private const val HttpEngineId = "HTTP"
}

object Formatters {
  fun formatBytes(bytes: Long): String {
    if (bytes < 0L) return "—"
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
  }

  fun formatSpeed(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return "0 KB/s"
    return "${formatBytes(bytesPerSec)}/s"
  }

  fun formatDuration(seconds: Long, isIndonesian: Boolean): String {
    if (seconds < 0L) return "—"
    val hrs = seconds / 3600
    val mins = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (isIndonesian) {
      when {
        hrs > 0 -> "${hrs}j ${mins}m"
        mins > 0 -> "${mins}m ${secs}d"
        else -> "${secs} dtk"
      }
    } else {
      when {
        hrs > 0 -> "${hrs}h ${mins}m"
        mins > 0 -> "${mins}m ${secs}s"
        else -> "${secs}s"
      }
    }
  }
}
