package com.example.download

import com.example.model.CategoryDetector
import com.example.model.DownloadStatus
import com.example.model.DownloadTask
import java.io.File
import okhttp3.Protocol
import okhttp3.Dispatcher
import kotlinx.coroutines.joinAll
import java.util.concurrent.atomic.AtomicLongArray
import java.io.RandomAccessFile
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class HttpDownloadEngine(
  private val okHttpClient: OkHttpClient = defaultClient(),
  private val minSegmentedBytes: Long = MIN_SEGMENTED_BYTES,
  private val connections: suspend () -> Int = { DEFAULT_CONNECTIONS },
  private val pieceBytes: Long = PIECE_BYTES,
) : DownloadEngine {

  // HTTP/2 would share one TCP connection, so segments are forced onto separate ones.
  private val segmentClient by lazy {
    okHttpClient.newBuilder()
      .protocols(listOf(Protocol.HTTP_1_1))
      .dispatcher(Dispatcher().apply { maxRequests = 32; maxRequestsPerHost = 24 })
      .build()
  }

  override val engineId: String = ENGINE_ID

  override fun supports(url: String): Boolean {
    val trimmed = url.trim().lowercase(Locale.ROOT)
    return trimmed.startsWith("http://") || trimmed.startsWith("https://")
  }

  override suspend fun run(
    task: DownloadTask,
    stagingFile: File,
    listener: DownloadEngineListener,
  ): DownloadEngineResult {
    stagingFile.parentFile?.mkdirs()

    var attempt = task.retryCount
    val maxRetries = task.maxRetries
    var currentETag = task.eTag
    var allowSegments = true
    var bytesAtLastFailure = SegmentStore.downloadedBytes(stagingFile)

    while (true) {
      coroutineContext.ensureActive()

      listener.onStatusChanged(
        status = if (attempt > 0) DownloadStatus.RETRYING else DownloadStatus.CONNECTING,
        retryCount = attempt,
      )

      try {
        if (allowSegments) {
          val segmented = downloadSegmented(task, stagingFile, listener)
          if (segmented != null) return segmented
        }
        if (SegmentStore.exists(stagingFile)) SegmentStore.delete(stagingFile)
        val existingBytes = if (stagingFile.exists()) stagingFile.length() else 0L
        val outcome = executeSingleAttempt(
          task = task,
          stagingFile = stagingFile,
          resumeOffset = existingBytes,
          knownETag = currentETag,
          listener = listener,
        )
        when (outcome) {
          is AttemptOutcome.Completed -> return outcome.result
          is AttemptOutcome.RetryWithNewETag -> {
            currentETag = outcome.newETag
            continue
          }
        }
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: SingleConnectionFallback) {
        // The server changed the file or refuses parallel requests: start over with one.
        SegmentStore.delete(stagingFile)
        allowSegments = false
        currentETag = null
      } catch (e: NonRetryableException) {
        return DownloadEngineResult.Failure(
          message = e.message ?: "HTTP download failed",
          retryCount = attempt,
        )
      } catch (e: Exception) {
        // A cancelled call surfaces as IOException; do not treat it as a network error.
        coroutineContext.ensureActive()
        val bytesNow = SegmentStore.downloadedBytes(stagingFile)
        if (bytesNow >= bytesAtLastFailure + pieceBytes) attempt = 0
        bytesAtLastFailure = bytesNow
        if (attempt >= maxRetries) {
          return DownloadEngineResult.Failure(
            message = e.message?.take(160) ?: "Network error",
            retryCount = attempt,
          )
        }
        attempt += 1
        listener.onStatusChanged(
          status = DownloadStatus.RETRYING,
          retryCount = attempt,
          errorMessage = e.message,
        )
        val backoffMs = 1500L * (1 shl (attempt - 1).coerceAtMost(4))
        delay(backoffMs)
      }
    }
  }

  /**
   * Downloads with several connections. Returns null when this download should use a single
   * connection instead (small file, no range support, or a partial single download exists).
   */
  private suspend fun downloadSegmented(
    task: DownloadTask,
    stagingFile: File,
    listener: DownloadEngineListener,
  ): DownloadEngineResult.Success? {
    val limit = connections().coerceIn(1, MAX_CONNECTIONS)
    var saved: SegmentPlan? = null
    if (SegmentStore.exists(stagingFile)) {
      saved = SegmentStore.load(stagingFile)
      if (saved == null) SegmentStore.delete(stagingFile)
    }
    if (saved == null && (limit < 2 || stagingFile.length() > 0L)) return null

    var mimeType: String? = task.mimeType
    var serverFileName: String? = null
    val plan = saved ?: run {
      val request = request(task).header("Range", "bytes=0-0").build()
      val call = segmentClient.newCall(request)
      call.awaitResponse().use { res ->
        val total = parseTotalFromContentRange(res.header("Content-Range"))
        // Without a validator a changed file could not be detected, so do not split it.
        val validator = res.header("ETag")?.takeUnless { it.startsWith("W/") }
          ?: res.header("Last-Modified")
        if (res.code != 206 || total < minSegmentedBytes || validator == null) {
          call.cancel()
          return null
        }
        mimeType = res.header("Content-Type")?.substringBefore(';')?.trim()
        val disposition = res.header("Content-Disposition")
        if (isUnexpectedWebPage(mimeType, disposition, task)) {
          throw NonRetryableException(ERROR_WEB_PAGE)
        }
        serverFileName = parseContentDispositionFileName(disposition)
        listener.onMetadataDetected(
          suggestedFileName = serverFileName,
          mimeType = mimeType,
          detectedCategory = CategoryDetector.detect(serverFileName ?: task.fileName, mimeType),
        )
        newPlan(total, validator)
      }
    }

    if (saved == null) {
      // Plan first, then preallocate (see SegmentStore).
      stagingFile.delete()
      stagingFile.createNewFile()
      RandomAccessFile(stagingFile, "rw").use { file ->
        SegmentStore.save(stagingFile, plan)
        file.setLength(plan.total)
      }
    }

    val done = AtomicLongArray(plan.segments.map { it.done }.toLongArray())
    fun snapshot() = plan.copy(
      segments = plan.segments.mapIndexed { i, s -> s.copy(done = done.get(i)) }
    )
    suspend fun report(speed: Long) = listener.onProgress(
      downloadedBytes = snapshot().downloaded,
      totalBytes = plan.total,
      speedBytesPerSec = speed,
      supportsRange = true,
      eTag = plan.validator,
    )

    listener.onStatusChanged(DownloadStatus.DOWNLOADING, task.retryCount)
    report(0L)

    try {
      coroutineScope {
        val reporter = launch {
          var lastBytes = snapshot().downloaded
          var lastTime = System.nanoTime()
          while (true) {
            delay(PROGRESS_INTERVAL_NS / 1_000_000L)
            val current = snapshot()
            val now = System.nanoTime()
            val speed = (current.downloaded - lastBytes) * 1_000_000_000L / (now - lastTime).coerceAtLeast(1L)
            lastBytes = current.downloaded
            lastTime = now
            SegmentStore.save(stagingFile, current)
            report(speed)
          }
        }
        val claimed = mutableSetOf<Int>()
        // The first unfinished piece at or after the player position, otherwise the first one.
        fun nextPiece(): Int? = synchronized(claimed) {
          val position = PlaybackPriority.get(stagingFile)
          val open = plan.segments.indices.filter {
            it !in claimed && done.get(it) < plan.segments[it].length
          }
          (open.firstOrNull { plan.segments[it].end >= position } ?: open.firstOrNull())
            ?.also { claimed.add(it) }
        }
        List(limit) {
          launch(Dispatchers.IO) {
            while (true) {
              val index = nextPiece() ?: break
              downloadSegment(task, stagingFile, plan, index, done)
            }
          }
        }.joinAll()
        reporter.cancel()
      }
    } finally {
      // Every writer has stopped here, so the saved progress matches the file.
      if (SegmentStore.exists(stagingFile)) SegmentStore.save(stagingFile, snapshot())
    }

    if (snapshot().downloaded != plan.total || stagingFile.length() != plan.total) {
      throw IOException("Incomplete download")
    }
    report(0L)
    SegmentStore.finish(stagingFile)
    return DownloadEngineResult.Success(
      finalBytes = plan.total,
      totalBytes = plan.total,
      mimeType = mimeType,
      fileNameFromServer = serverFileName,
    )
  }

  private suspend fun downloadSegment(
    task: DownloadTask,
    stagingFile: File,
    plan: SegmentPlan,
    index: Int,
    done: AtomicLongArray,
  ) = coroutineScope {
    val segment = plan.segments[index]
    val from = segment.start + done.get(index)
    val request = request(task)
      .header("Range", "bytes=$from-${segment.end}")
      .header("If-Range", plan.validator)
      .build()
    val call = segmentClient.newCall(request)
    val canceller = launch(Dispatchers.Unconfined) {
      try {
        awaitCancellation()
      } finally {
        call.cancel()
      }
    }
    try {
      call.awaitResponse().use { res ->
        val code = res.code
        val hasProgress = (0 until done.length()).any { done.get(it) > 0L }
        // 200 means the file changed; early refusals mean parallel requests are unwanted.
        if (code == 200 || code == 416 || (!hasProgress && code in listOf(403, 429, 503))) {
          throw SingleConnectionFallback()
        }
        if (code in listOf(400, 401, 403, 404, 410)) {
          throw NonRetryableException("HTTP $code ${res.message}".trim())
        }
        if (code != 206) throw IOException("HTTP $code ${res.message}".trim())
        val range = res.header("Content-Range").orEmpty()
        if (!range.startsWith("bytes $from-") || parseTotalFromContentRange(range) != plan.total) {
          throw SingleConnectionFallback()
        }

        val input = res.body?.byteStream() ?: throw IOException("Empty response body")
        RandomAccessFile(stagingFile, "rw").use { output ->
          output.seek(from)
          val buffer = ByteArray(16 * 1024)
          var remaining = segment.end - from + 1
          while (remaining > 0L) {
            coroutineContext.ensureActive()
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read == -1) throw IOException("Connection closed early")
            output.write(buffer, 0, read)
            remaining -= read
            done.addAndGet(index, read.toLong())
          }
        }
      }
    } catch (e: IOException) {
      // A cancelled call surfaces as IOException; report it as cancellation.
      coroutineContext.ensureActive()
      throw e
    } finally {
      canceller.cancel()
    }
  }

  private fun request(task: DownloadTask) = Request.Builder()
    .url(task.url)
    .header("User-Agent", USER_AGENT)

  /** Many small pieces, taken from the front, so a video can be played while downloading. */
  private fun newPlan(total: Long, validator: String): SegmentPlan {
    val size = maxOf(pieceBytes, total / MAX_PIECES + 1)
    val segments = (0L until total step size).map { start ->
      Segment(start = start, end = minOf(start + size, total) - 1, done = 0L)
    }
    return SegmentPlan(total, validator, segments)
  }

  private suspend fun executeSingleAttempt(
    task: DownloadTask,
    stagingFile: File,
    resumeOffset: Long,
    knownETag: String?,
    listener: DownloadEngineListener,
  ): AttemptOutcome {
    val requestBuilder = request(task)

    if (resumeOffset > 0L) {
      requestBuilder.header("Range", "bytes=$resumeOffset-")
      if (!knownETag.isNullOrBlank()) {
        requestBuilder.header("If-Range", knownETag)
      }
    }

    val call = okHttpClient.newCall(requestBuilder.build())
    return coroutineScope {
      // Cancels the socket as soon as the download is cancelled, unblocking input.read().
      val canceller = launch(Dispatchers.Unconfined) {
        try {
          awaitCancellation()
        } finally {
          call.cancel()
        }
      }
      try {
        readResponse(call, task, stagingFile, resumeOffset, knownETag, listener)
      } finally {
        canceller.cancel()
      }
    }
  }

  private suspend fun readResponse(
    call: Call,
    task: DownloadTask,
    stagingFile: File,
    resumeOffset: Long,
    knownETag: String?,
    listener: DownloadEngineListener,
  ): AttemptOutcome {
    val response = call.awaitResponse()

    response.use { res ->
      val code = res.code
      if (code == 416) {
        val totalFromHeader = parseTotalFromContentRange(res.header("Content-Range"))
        if (totalFromHeader > 0L && resumeOffset >= totalFromHeader) {
          return AttemptOutcome.Completed(
            DownloadEngineResult.Success(
              finalBytes = resumeOffset,
              totalBytes = totalFromHeader,
              mimeType = res.header("Content-Type")?.substringBefore(';')?.trim(),
              fileNameFromServer = parseContentDispositionFileName(res.header("Content-Disposition")),
            )
          )
        }
        if (stagingFile.exists()) {
          stagingFile.delete()
        }
        return AttemptOutcome.RetryWithNewETag(res.header("ETag"))
      }

      if (code == 404 || code == 403 || code == 401 || code == 400 || code == 410) {
        throw NonRetryableException("HTTP $code ${res.message}".trim())
      }

      if (!res.isSuccessful && code != 206) {
        throw IOException("HTTP $code ${res.message}".trim())
      }

      val body = res.body ?: throw IOException("Empty response body")
      val isPartial = code == 206
      val serverETag = res.header("ETag") ?: knownETag
      val acceptRanges = res.header("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true
      val supportsRange = isPartial || acceptRanges

      val contentLength = body.contentLength()
      val totalBytes = when {
        isPartial -> {
          val fromRange = parseTotalFromContentRange(res.header("Content-Range"))
          if (fromRange > 0L) fromRange else if (contentLength >= 0L) resumeOffset + contentLength else -1L
        }
        contentLength >= 0L -> contentLength
        else -> -1L
      }

      val serverMime = res.header("Content-Type")?.substringBefore(';')?.trim()
      val serverFileName = parseContentDispositionFileName(res.header("Content-Disposition"))
      if (isUnexpectedWebPage(serverMime, res.header("Content-Disposition"), task)) {
        throw NonRetryableException(ERROR_WEB_PAGE)
      }
      if (!serverFileName.isNullOrBlank() || !serverMime.isNullOrBlank()) {
        val candidateName = serverFileName ?: task.fileName
        val detectedCategory = CategoryDetector.detect(candidateName, serverMime)
        listener.onMetadataDetected(
          suggestedFileName = serverFileName,
          mimeType = serverMime,
          detectedCategory = detectedCategory,
        )
      }

      val restartedWithoutRange = resumeOffset > 0L && !isPartial
      var downloadedBytes = if (isPartial) resumeOffset else 0L

      listener.onStatusChanged(DownloadStatus.DOWNLOADING, task.retryCount)
      listener.onProgress(
        downloadedBytes = downloadedBytes,
        totalBytes = totalBytes,
        speedBytesPerSec = 0L,
        supportsRange = supportsRange,
        eTag = serverETag,
        restartedWithoutRange = restartedWithoutRange,
      )

      val buffer = ByteArray(16 * 1024)
      var lastEmitTimeNs = System.nanoTime()
      var bytesSinceLastEmit = 0L
      var smoothedSpeed = 0.0

      body.byteStream().use { input ->
        FileOutputStream(stagingFile, isPartial).use { output ->
          while (true) {
            coroutineContext.ensureActive()
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            downloadedBytes += read
            bytesSinceLastEmit += read

            val nowNs = System.nanoTime()
            val elapsedNs = nowNs - lastEmitTimeNs
            if (elapsedNs >= PROGRESS_INTERVAL_NS) {
              val instantSpeed = (bytesSinceLastEmit * 1_000_000_000.0) / elapsedNs.toDouble()
              smoothedSpeed = if (smoothedSpeed <= 0.0) instantSpeed else (0.65 * instantSpeed + 0.35 * smoothedSpeed)
              listener.onProgress(
                downloadedBytes = downloadedBytes,
                totalBytes = totalBytes,
                speedBytesPerSec = smoothedSpeed.toLong(),
                supportsRange = supportsRange,
                eTag = serverETag,
              )
              lastEmitTimeNs = nowNs
              bytesSinceLastEmit = 0L
            }
          }
          output.flush()
        }
      }

      val finalTotal = if (totalBytes > 0L) totalBytes else downloadedBytes
      listener.onProgress(
        downloadedBytes = downloadedBytes,
        totalBytes = finalTotal,
        speedBytesPerSec = 0L,
        supportsRange = supportsRange,
        eTag = serverETag,
      )

      return AttemptOutcome.Completed(
        DownloadEngineResult.Success(
          finalBytes = downloadedBytes,
          totalBytes = finalTotal,
          mimeType = serverMime,
          fileNameFromServer = serverFileName,
        )
      )
    }
  }

  private suspend fun Call.awaitResponse(): Response =
    suspendCancellableCoroutine { cont ->
      cont.invokeOnCancellation { cancel() }
      enqueue(
        object : Callback {
          override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) {
              cont.resumeWithException(e)
            }
          }

          override fun onResponse(call: Call, response: Response) {
            if (cont.isActive) {
              cont.resume(response)
            } else {
              response.close()
            }
          }
        }
      )
    }

  private sealed interface AttemptOutcome {
    data class Completed(val result: DownloadEngineResult) : AttemptOutcome
    data class RetryWithNewETag(val newETag: String?) : AttemptOutcome
  }

  private class NonRetryableException(message: String) : Exception(message)

  private class SingleConnectionFallback : Exception()

  companion object {
    const val ENGINE_ID = "HTTP"
    const val DEFAULT_CONNECTIONS = 4
    const val MAX_CONNECTIONS = 8
    private const val PIECE_BYTES = 1L * 1024 * 1024
    private const val MAX_PIECES = 2000
    private const val MIN_SEGMENTED_BYTES = 4L * 1024 * 1024
    private const val USER_AGENT = "KatalisDownloadManager/1.0 (Android)"
    private const val PROGRESS_INTERVAL_NS = 250_000_000L

    fun defaultClient(): OkHttpClient =
      OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    /** Stored as the task's error message and translated by the UI. */
    const val ERROR_WEB_PAGE = "error:web_page"

    /** A web page sent instead of the file, e.g. a login or "please wait" page. */
    private fun isUnexpectedWebPage(mime: String?, disposition: String?, task: DownloadTask): Boolean {
      val isHtml = mime.equals("text/html", true) || mime.equals("application/xhtml+xml", true)
      if (!isHtml || disposition?.trim()?.startsWith("attachment", true) == true) return false
      // Saving a page on purpose is still allowed.
      val askedFor = listOf(task.fileName, task.url.substringBefore('?').substringBefore('#'))
      return askedFor.none { it.endsWith(".html", true) || it.endsWith(".htm", true) }
    }

    internal fun parseTotalFromContentRange(header: String?): Long {
      if (header.isNullOrBlank()) return -1L
      val slashIdx = header.lastIndexOf('/')
      if (slashIdx == -1 || slashIdx >= header.length - 1) return -1L
      val totalStr = header.substring(slashIdx + 1).trim()
      return totalStr.toLongOrNull() ?: -1L
    }

    internal fun parseContentDispositionFileName(header: String?): String? {
      if (header.isNullOrBlank()) return null
      val extMatch = Regex("filename\\*=([^;]+)", RegexOption.IGNORE_CASE).find(header)
      if (extMatch != null) {
        val raw = extMatch.groupValues[1].trim().removeSurrounding("\"")
        val value = raw.substringAfter("''", raw)
        val decoded = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
        val sanitized = CategoryDetector.sanitizeFileName(decoded)
        if (sanitized.isNotBlank()) return sanitized
      }
      val stdMatch = Regex("filename\\s*=\\s*\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(header)
      if (stdMatch != null) {
        val sanitized = CategoryDetector.sanitizeFileName(stdMatch.groupValues[1])
        if (sanitized.isNotBlank()) return sanitized
      }
      return null
    }
  }
}
