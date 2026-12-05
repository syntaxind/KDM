package com.example.download

import com.example.model.CategoryDetector
import com.example.model.DownloadStatus
import com.example.model.DownloadTask
import java.io.File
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
) : DownloadEngine {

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

    while (true) {
      coroutineContext.ensureActive()
      val existingBytes = if (stagingFile.exists()) stagingFile.length() else 0L

      listener.onStatusChanged(
        status = if (attempt > 0) DownloadStatus.RETRYING else DownloadStatus.CONNECTING,
        retryCount = attempt,
      )

      try {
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
      } catch (e: NonRetryableException) {
        return DownloadEngineResult.Failure(
          message = e.message ?: "HTTP download failed",
          retryCount = attempt,
        )
      } catch (e: Exception) {
        // A cancelled call surfaces as IOException; do not treat it as a network error.
        coroutineContext.ensureActive()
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

  private suspend fun executeSingleAttempt(
    task: DownloadTask,
    stagingFile: File,
    resumeOffset: Long,
    knownETag: String?,
    listener: DownloadEngineListener,
  ): AttemptOutcome {
    val requestBuilder = Request.Builder()
      .url(task.url)
      .header("User-Agent", "KatalisDownloadManager/1.0 (Android)")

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

  companion object {
    const val ENGINE_ID = "HTTP"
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
