package com.example.util

import java.net.URI
import java.net.URLEncoder
import java.util.Locale

/** Pure rules for the built-in browser. */
object BrowserRules {

  private val videoExtensions = setOf("mp4", "m4v", "webm", "mkv", "mov", "3gp")

  // Downloading from these services outside their own features breaks their terms.
  private val blockedHosts = listOf("youtube.com", "youtu.be", "googlevideo.com", "youtube-nocookie.com")

  fun toAddress(input: String): String {
    val text = input.trim()
    if (text.startsWith("http://", true) || text.startsWith("https://", true)) return text
    if (text.contains('.') && !text.contains(' ')) return "https://$text"
    return "https://www.google.com/search?q=" + URLEncoder.encode(text, "UTF-8")
  }

  fun isBlocked(url: String?): Boolean {
    val host = hostAndPath(url)?.first ?: return false
    return blockedHosts.any { host == it || host.endsWith(".$it") }
  }

  /** True for a link that points straight at one complete video file. */
  fun isDirectVideo(url: String?): Boolean {
    val path = hostAndPath(url)?.second ?: return false
    return !isBlocked(url) && path.substringAfterLast('.', "").lowercase(Locale.ROOT) in videoExtensions
  }

  private fun hostAndPath(url: String?): Pair<String, String>? {
    val uri = runCatching { URI(url.orEmpty().substringBefore('?').substringBefore('#')) }.getOrNull()
      ?: return null
    if (!uri.scheme.equals("http", true) && !uri.scheme.equals("https", true)) return null
    val host = uri.host?.lowercase(Locale.ROOT) ?: return null
    return host to uri.path.orEmpty()
  }
}
