package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.example.model.DownloadCategory
import com.example.model.DownloadStatus
import com.example.model.DownloadTask

@Entity(tableName = "downloads")
data class DownloadEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val url: String,
  val fileName: String,
  val mimeType: String,
  val category: DownloadCategory,
  val status: DownloadStatus,
  val downloadedBytes: Long,
  val totalBytes: Long,
  val retryCount: Int,
  val maxRetries: Int,
  val supportsRange: Boolean,
  val tempFilePath: String,
  val mediaStoreUri: String?,
  val eTag: String?,
  val errorMessage: String?,
  val engineId: String,
  val createdAt: Long,
  val updatedAt: Long,
) {
  fun toDomain(speedBytesPerSec: Long = 0L): DownloadTask =
    DownloadTask(
      id = id,
      url = url,
      fileName = fileName,
      mimeType = mimeType,
      category = category,
      status = status,
      downloadedBytes = downloadedBytes,
      totalBytes = totalBytes,
      speedBytesPerSec = speedBytesPerSec,
      retryCount = retryCount,
      maxRetries = maxRetries,
      supportsRange = supportsRange,
      tempFilePath = tempFilePath,
      mediaStoreUri = mediaStoreUri,
      eTag = eTag,
      errorMessage = errorMessage,
      engineId = engineId,
      createdAt = createdAt,
      updatedAt = updatedAt,
    )

  companion object {
    fun fromDomain(task: DownloadTask): DownloadEntity =
      DownloadEntity(
        id = task.id,
        url = task.url,
        fileName = task.fileName,
        mimeType = task.mimeType,
        category = task.category,
        status = task.status,
        downloadedBytes = task.downloadedBytes,
        totalBytes = task.totalBytes,
        retryCount = task.retryCount,
        maxRetries = task.maxRetries,
        supportsRange = task.supportsRange,
        tempFilePath = task.tempFilePath,
        mediaStoreUri = task.mediaStoreUri,
        eTag = task.eTag,
        errorMessage = task.errorMessage,
        engineId = task.engineId,
        createdAt = task.createdAt,
        updatedAt = task.updatedAt,
      )
  }
}

class DownloadTypeConverters {
  @TypeConverter
  fun fromStatus(status: DownloadStatus): String = status.name

  @TypeConverter
  fun toStatus(value: String): DownloadStatus =
    runCatching { DownloadStatus.valueOf(value) }.getOrDefault(DownloadStatus.FAILED)

  @TypeConverter
  fun fromCategory(category: DownloadCategory): String = category.name

  @TypeConverter
  fun toCategory(value: String): DownloadCategory =
    runCatching { DownloadCategory.valueOf(value) }.getOrDefault(DownloadCategory.OTHER)
}
