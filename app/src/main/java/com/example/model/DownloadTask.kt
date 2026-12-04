package com.example.model

data class DownloadTask(
  val id: Long = 0L,
  val url: String,
  val fileName: String,
  val mimeType: String,
  val category: DownloadCategory,
  val status: DownloadStatus,
  val downloadedBytes: Long = 0L,
  val totalBytes: Long = -1L,
  val speedBytesPerSec: Long = 0L,
  val retryCount: Int = 0,
  val maxRetries: Int = 3,
  val supportsRange: Boolean = false,
  val tempFilePath: String = "",
  val mediaStoreUri: String? = null,
  val eTag: String? = null,
  val errorMessage: String? = null,
  val engineId: String = "HTTP",
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = System.currentTimeMillis(),
) {
  val progressFraction: Float
    get() = when {
      status == DownloadStatus.COMPLETED -> 1f
      totalBytes > 0L -> (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
      else -> 0f
    }

  val progressPercent: Int
    get() = (progressFraction * 100f).toInt().coerceIn(0, 100)

  val etaSeconds: Long?
    get() {
      if (status != DownloadStatus.DOWNLOADING) return null
      if (totalBytes <= 0L || speedBytesPerSec <= 0L) return null
      val remaining = (totalBytes - downloadedBytes).coerceAtLeast(0L)
      return remaining / speedBytesPerSec
    }
}
