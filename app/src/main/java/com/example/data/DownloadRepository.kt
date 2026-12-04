package com.example.data

import com.example.model.DownloadCategory
import com.example.model.DownloadStatus
import com.example.model.DownloadTask
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update

class DownloadRepository(private val dao: DownloadDao) {

  private val liveSpeeds = MutableStateFlow<Map<Long, Long>>(emptyMap())

  val downloads: Flow<List<DownloadTask>> =
    combine(dao.observeAll(), liveSpeeds) { entities, speeds ->
      entities.map { entity ->
        val speed = if (entity.status == DownloadStatus.DOWNLOADING) speeds[entity.id] ?: 0L else 0L
        entity.toDomain(speedBytesPerSec = speed)
      }
    }

  fun updateLiveSpeed(downloadId: Long, bytesPerSecond: Long) {
    liveSpeeds.update { current ->
      if (bytesPerSecond <= 0L) current - downloadId else current + (downloadId to bytesPerSecond)
    }
  }

  fun clearLiveSpeed(downloadId: Long) {
    liveSpeeds.update { it - downloadId }
  }

  suspend fun getById(id: Long): DownloadTask? = dao.getById(id)?.toDomain(liveSpeeds.value[id] ?: 0L)

  suspend fun getByStatuses(statuses: List<DownloadStatus>): List<DownloadTask> =
    dao.getByStatuses(statuses).map { it.toDomain() }

  suspend fun insert(task: DownloadTask): Long = dao.insert(DownloadEntity.fromDomain(task))

  suspend fun updateProgress(
    id: Long,
    status: DownloadStatus,
    downloadedBytes: Long,
    totalBytes: Long,
    supportsRange: Boolean,
    eTag: String?,
    retryCount: Int,
    errorMessage: String? = null,
  ) {
    dao.updateProgress(
      id = id,
      status = status,
      downloadedBytes = downloadedBytes,
      totalBytes = totalBytes,
      supportsRange = supportsRange,
      eTag = eTag,
      retryCount = retryCount,
      errorMessage = errorMessage,
      updatedAt = System.currentTimeMillis(),
    )
  }

  suspend fun updateFileMetadata(
    id: Long,
    fileName: String,
    mimeType: String,
    category: DownloadCategory,
  ) {
    dao.updateFileMetadata(
      id = id,
      fileName = fileName,
      mimeType = mimeType,
      category = category,
      updatedAt = System.currentTimeMillis(),
    )
  }

  suspend fun markCompleted(
    id: Long,
    mediaStoreUri: String,
    downloadedBytes: Long,
    totalBytes: Long,
  ) {
    clearLiveSpeed(id)
    dao.markCompleted(
      id = id,
      mediaStoreUri = mediaStoreUri,
      downloadedBytes = downloadedBytes,
      totalBytes = totalBytes,
      updatedAt = System.currentTimeMillis(),
    )
  }

  suspend fun updateStatus(id: Long, status: DownloadStatus, errorMessage: String? = null) {
    if (status != DownloadStatus.DOWNLOADING) {
      clearLiveSpeed(id)
    }
    dao.updateStatus(
      id = id,
      status = status,
      errorMessage = errorMessage,
      updatedAt = System.currentTimeMillis(),
    )
  }

  suspend fun deleteByIds(ids: List<Long>) {
    ids.forEach { clearLiveSpeed(it) }
    dao.deleteByIds(ids)
  }

  suspend fun deleteByStatus(status: DownloadStatus) {
    dao.deleteByStatus(status)
  }

  suspend fun deleteAll() {
    liveSpeeds.value = emptyMap()
    dao.deleteAll()
  }
}
