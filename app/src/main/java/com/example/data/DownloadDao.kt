package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.model.DownloadCategory
import com.example.model.DownloadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

  @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
  fun observeAll(): Flow<List<DownloadEntity>>

  @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
  suspend fun getById(id: Long): DownloadEntity?

  @Query("SELECT * FROM downloads WHERE status IN (:statuses)")
  suspend fun getByStatuses(statuses: List<DownloadStatus>): List<DownloadEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(entity: DownloadEntity): Long

  @Update
  suspend fun update(entity: DownloadEntity)

  @Query(
    """
    UPDATE downloads
    SET status = :status,
        downloadedBytes = :downloadedBytes,
        totalBytes = :totalBytes,
        supportsRange = :supportsRange,
        eTag = :eTag,
        retryCount = :retryCount,
        errorMessage = :errorMessage,
        updatedAt = :updatedAt
    WHERE id = :id
    """
  )
  suspend fun updateProgress(
    id: Long,
    status: DownloadStatus,
    downloadedBytes: Long,
    totalBytes: Long,
    supportsRange: Boolean,
    eTag: String?,
    retryCount: Int,
    errorMessage: String?,
    updatedAt: Long,
  )

  @Query(
    """
    UPDATE downloads
    SET fileName = :fileName,
        mimeType = :mimeType,
        category = :category,
        updatedAt = :updatedAt
    WHERE id = :id
    """
  )
  suspend fun updateFileMetadata(
    id: Long,
    fileName: String,
    mimeType: String,
    category: DownloadCategory,
    updatedAt: Long,
  )

  @Query(
    """
    UPDATE downloads
    SET status = :status,
        mediaStoreUri = :mediaStoreUri,
        downloadedBytes = :downloadedBytes,
        totalBytes = :totalBytes,
        errorMessage = NULL,
        updatedAt = :updatedAt
    WHERE id = :id
    """
  )
  suspend fun markCompleted(
    id: Long,
    status: DownloadStatus = DownloadStatus.COMPLETED,
    mediaStoreUri: String,
    downloadedBytes: Long,
    totalBytes: Long,
    updatedAt: Long,
  )

  @Query(
    """
    UPDATE downloads
    SET status = :status,
        errorMessage = :errorMessage,
        updatedAt = :updatedAt
    WHERE id = :id
    """
  )
  suspend fun updateStatus(
    id: Long,
    status: DownloadStatus,
    errorMessage: String? = null,
    updatedAt: Long = System.currentTimeMillis(),
  )

  @Query("DELETE FROM downloads WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("DELETE FROM downloads WHERE id IN (:ids)")
  suspend fun deleteByIds(ids: List<Long>)

  @Query("DELETE FROM downloads WHERE status = :status")
  suspend fun deleteByStatus(status: DownloadStatus)

  @Query("DELETE FROM downloads")
  suspend fun deleteAll()
}
