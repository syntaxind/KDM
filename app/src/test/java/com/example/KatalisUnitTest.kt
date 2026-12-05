package com.example

import com.example.download.DownloadEngineRegistry
import com.example.download.HttpDownloadEngine
import com.example.model.CategoryDetector
import com.example.model.DownloadCategory
import com.example.model.LinkSource
import com.example.util.BrowserRules
import com.example.util.Formatters
import com.example.util.LinkParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KatalisUnitTest {

  private val registry = DownloadEngineRegistry(listOf(HttpDownloadEngine()))

  @Test
  fun `category detector maps extensions accurately`() {
    assertEquals(DownloadCategory.VIDEO, CategoryDetector.detect("trailer.mp4"))
    assertEquals(DownloadCategory.MUSIC, CategoryDetector.detect("track.flac"))
    assertEquals(DownloadCategory.DOCUMENTS, CategoryDetector.detect("report.pdf"))
    assertEquals(DownloadCategory.IMAGES, CategoryDetector.detect("photo.webp"))
    assertEquals(DownloadCategory.APK, CategoryDetector.detect("release-v2.apk"))
    assertEquals(DownloadCategory.ARCHIVE, CategoryDetector.detect("backup.tar.gz"))
    assertEquals(DownloadCategory.OTHER, CategoryDetector.detect("data.bin"))
  }

  @Test
  fun `link parser handles share text and katalisdm scheme`() {
    val shared = LinkParser.parseSharedText(
      sharedText = "Check this file https://cdn.example.com/archive/build-1.2.zip?token=abc!",
      supportedCheck = { registry.findForUrl(it) != null },
    )
    assertNotNull(shared)
    assertEquals("https://cdn.example.com/archive/build-1.2.zip?token=abc!", shared!!.url)
    assertEquals("build-1.2.zip", shared.suggestedFileName)
    assertEquals(DownloadCategory.ARCHIVE, shared.detectedCategory)
    assertEquals(LinkSource.SHARE_INTENT, shared.source)

    val deepLink = LinkParser.parseDeepLinkUri(
      uriString = "katalisdm://download?url=https%3A%2F%2Fexample.com%2Fmovie.mkv&name=film.mkv",
      supportedCheck = { registry.findForUrl(it) != null },
    )
    assertNotNull(deepLink)
    assertEquals("https://example.com/movie.mkv", deepLink!!.url)
    assertEquals("film.mkv", deepLink.suggestedFileName)
    assertEquals(DownloadCategory.VIDEO, deepLink.detectedCategory)
    assertEquals(LinkSource.DEEP_LINK, deepLink.source)
  }

  @Test
  fun `link parser rejects invalid schemes`() {
    val bad = LinkParser.parseUserUrl(
      rawInput = "ftp://example.com/file.zip",
      supportedCheck = { registry.findForUrl(it) != null },
    )
    assertNull(bad)
  }

  @Test
  fun `http engine supports http and https only`() {
    val engine = HttpDownloadEngine()
    assertTrue(engine.supports("https://example.com/a.zip"))
    assertTrue(engine.supports("http://example.com/a.zip"))
    assertFalse(engine.supports("magnet:?xt=urn:btih:123"))
  }

  @Test
  fun `http engine parses content range and content disposition`() {
    assertEquals(4096L, HttpDownloadEngine.parseTotalFromContentRange("bytes 0-1023/4096"))
    assertEquals(-1L, HttpDownloadEngine.parseTotalFromContentRange("bytes 0-1023/*"))
    assertEquals(
      "Katalis Guide.pdf",
      HttpDownloadEngine.parseContentDispositionFileName("attachment; filename*=UTF-8''Katalis%20Guide.pdf"),
    )
    assertEquals(
      "installer.apk",
      HttpDownloadEngine.parseContentDispositionFileName("attachment; filename=\"installer.apk\""),
    )
  }

  @Test
  fun `missing extension is restored without renaming`() {
    val url = "https://example.com/files/clip.mp4?token=a.b"
    assertEquals("Liburan.mp4", CategoryDetector.ensureExtension("Liburan", null, url, null))
    assertEquals("Liburan.mkv", CategoryDetector.ensureExtension("Liburan", "a.mkv", url, null))
    assertEquals("Liburan.pdf", CategoryDetector.ensureExtension("Liburan", null, "https://example.com/get.php", "pdf"))
    assertEquals("film.avi", CategoryDetector.ensureExtension("film.avi", "a.mkv", url, null))
    assertEquals("data", CategoryDetector.ensureExtension("data", null, "https://example.com", null))
  }

  @Test
  fun `browser rules detect direct videos and skip blocked services`() {
    assertTrue(BrowserRules.isDirectVideo("https://cdn.example.com/a/movie.MP4?token=1"))
    assertFalse(BrowserRules.isDirectVideo("https://cdn.example.com/live/index.m3u8"))
    assertFalse(BrowserRules.isDirectVideo("https://example.mov"))
    assertFalse(BrowserRules.isDirectVideo("https://r1.googlevideo.com/clip.mp4"))
    assertTrue(BrowserRules.isBlocked("https://m.youtube.com/watch?v=x"))
    assertFalse(BrowserRules.isBlocked("https://notyoutube.com/"))
    assertEquals("https://archive.org", BrowserRules.toAddress("archive.org"))
    assertEquals("https://www.google.com/search?q=film+pendek", BrowserRules.toAddress("film pendek"))
  }

  @Test
  fun `formatters format bytes and duration`() {
    assertEquals("512 B", Formatters.formatBytes(512))
    assertEquals("2.0 KB", Formatters.formatBytes(2048))
    assertEquals("14 dtk", Formatters.formatDuration(14, isIndonesian = true))
    assertEquals("14s", Formatters.formatDuration(14, isIndonesian = false))
  }
}
