package com.example

import com.example.download.DownloadEngineListener
import com.example.download.DownloadEngineResult
import com.example.download.GrowingFile
import com.example.download.HttpDownloadEngine
import com.example.download.PlaybackPriority
import com.example.download.SegmentStore
import com.example.model.DownloadCategory
import com.example.model.DownloadStatus
import com.example.model.DownloadTask
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SegmentedDownloadTest {

  @get:Rule val folder = TemporaryFolder()

  private val server = MockWebServer()
  private var content = Random(1).nextBytes(400_000)
  private var etag = "\"v1\""
  private var ranges = true
  private var refuseParallel = false
  private var slow = false
  private val partRequests = AtomicInteger()

  private val engine = HttpDownloadEngine(minSegmentedBytes = 1_000L, connections = { 4 }, pieceBytes = 50_000L)

  private val listener = object : DownloadEngineListener {
    override suspend fun onMetadataDetected(
      suggestedFileName: String?,
      mimeType: String?,
      detectedCategory: DownloadCategory?,
    ) = Unit

    override suspend fun onStatusChanged(status: DownloadStatus, retryCount: Int, errorMessage: String?) = Unit

    override suspend fun onProgress(
      downloadedBytes: Long,
      totalBytes: Long,
      speedBytesPerSec: Long,
      supportsRange: Boolean,
      eTag: String?,
      restartedWithoutRange: Boolean,
    ) = Unit
  }

  private fun task(): DownloadTask {
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        val range = request.getHeader("Range")
        val ifRange = request.getHeader("If-Range")
        val response = MockResponse().addHeader("ETag", etag)
        if (range == null || !ranges || (ifRange != null && ifRange != etag)) {
          return response.setBody(Buffer().write(content))
        }
        val (from, to) = range.removePrefix("bytes=").split('-')
        val start = from.toInt()
        val end = to.toIntOrNull() ?: (content.size - 1)
        if (end > 0) {
          partRequests.incrementAndGet()
          if (refuseParallel) return MockResponse().setResponseCode(429)
        }
        response.setResponseCode(206)
          .addHeader("Content-Range", "bytes $start-$end/${content.size}")
          .setBody(Buffer().write(content, start, end - start + 1))
        if (slow) response.throttleBody(8_192, 100, TimeUnit.MILLISECONDS)
        return response
      }
    }
    return DownloadTask(
      url = server.url("/file.bin").toString(),
      fileName = "file.bin",
      mimeType = "application/octet-stream",
      category = DownloadCategory.OTHER,
      status = DownloadStatus.QUEUED,
      downloadedBytes = 0L,
      totalBytes = -1L,
      tempFilePath = "",
      engineId = HttpDownloadEngine.ENGINE_ID,
    )
  }

  private fun download(task: DownloadTask, file: File) = runBlocking {
    val result = engine.run(task, file, listener)
    assertTrue(result.toString(), result is DownloadEngineResult.Success)
    assertArrayEquals(content, file.readBytes())
    assertTrue(!SegmentStore.exists(file))
  }

  /** Starts a slow download and cancels it part way, like the pause button. */
  private fun pauseMidway(task: DownloadTask, file: File) = runBlocking {
    slow = true
    val job = launch(Dispatchers.IO) { engine.run(task, file, listener) }
    delay(600)
    job.cancelAndJoin()
    slow = false
    val saved = SegmentStore.downloadedBytes(file)
    assertTrue("saved=$saved", saved > 0 && saved < content.size)
  }

  @After fun tearDown() = server.shutdown()

  @Test fun `splits a file and joins it byte for byte`() {
    download(task(), folder.newFile())
    assertEquals(8, partRequests.get())
  }

  @Test fun `resumes after pause with identical content`() {
    val task = task()
    val file = folder.newFile()
    pauseMidway(task, file)
    download(task, file)
  }

  @Test fun `reader only exposes bytes that match the source`() {
    val task = task()
    val file = folder.newFile()
    pauseMidway(task, file)
    GrowingFile(file).use { reader ->
      var checked = 0
      for (position in 0 until content.size step 10_000) {
        val length = minOf(reader.availableFrom(position.toLong()), 1_000L).toInt()
        if (length == 0) continue
        val buffer = ByteArray(length)
        val read = reader.read(position.toLong(), buffer, 0, length)
        assertArrayEquals(content.copyOfRange(position, position + read), buffer.copyOf(read))
        checked++
      }
      assertTrue(checked > 0)
      download(task, file)
      assertEquals(content.size.toLong(), reader.availableFrom(0L))
    }
  }

  @Test fun `fetches the part the player asks for first`() = runBlocking {
    val task = task()
    val file = folder.newFile()
    PlaybackPriority.set(file, 300_000L)
    slow = true
    val job = launch(Dispatchers.IO) { engine.run(task, file, listener) }
    delay(400)
    job.cancelAndJoin()
    PlaybackPriority.clear(file)
    GrowingFile(file).use {
      assertTrue(it.availableFrom(300_000L) > 0L)
      // Four workers: the two pieces from the player position, then the first two.
      assertEquals(0L, it.availableFrom(200_000L))
    }
  }

  @Test fun `restarts when the file changed while paused`() {
    val task = task()
    val file = folder.newFile()
    pauseMidway(task, file)
    content = Random(2).nextBytes(400_000)
    etag = "\"v2\""
    download(task, file)
  }

  @Test fun `uses one connection without range support`() {
    ranges = false
    download(task(), folder.newFile())
    assertEquals(0, partRequests.get())
  }

  @Test fun `falls back when the server refuses parallel requests`() {
    refuseParallel = true
    val task = task()
    download(task, folder.newFile())
  }
}
