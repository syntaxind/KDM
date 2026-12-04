package com.example.download

import com.example.model.DownloadCategory
import com.example.model.DownloadStatus
import com.example.model.DownloadTask
import java.io.File

/**
 * Protocol-agnostic download engine contract.
 * Implementations can support HTTP(S), and future engines (e.g., Torrent/Magnet)
 * can implement this interface and register in [DownloadEngineRegistry].
 */
interface DownloadEngine {
  val engineId: String

  fun supports(url: String): Boolean

  suspend fun run(
    task: DownloadTask,
    stagingFile: File,
    listener: DownloadEngineListener,
  ): DownloadEngineResult
}

interface DownloadEngineListener {
  suspend fun onMetadataDetected(
    suggestedFileName: String?,
    mimeType: String?,
    detectedCategory: DownloadCategory?,
  )

  suspend fun onStatusChanged(
    status: DownloadStatus,
    retryCount: Int,
    errorMessage: String? = null,
  )

  suspend fun onProgress(
    downloadedBytes: Long,
    totalBytes: Long,
    speedBytesPerSec: Long,
    supportsRange: Boolean,
    eTag: String?,
    restartedWithoutRange: Boolean = false,
  )
}

sealed interface DownloadEngineResult {
  data class Success(
    val finalBytes: Long,
    val totalBytes: Long,
    val mimeType: String?,
    val fileNameFromServer: String?,
  ) : DownloadEngineResult

  data class Failure(
    val message: String,
    val retryCount: Int,
  ) : DownloadEngineResult
}
