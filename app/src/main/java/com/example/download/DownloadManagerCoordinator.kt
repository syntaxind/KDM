package com.example.download

import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import com.example.data.DownloadRepository
import com.example.model.CategoryDetector
import com.example.model.DownloadCategory
import com.example.model.DownloadStatus
import com.example.model.DownloadTask
import com.example.model.PendingDownloadRequest
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

sealed interface CoordinatorEvent {
  data object RestartedWithoutRange : CoordinatorEvent
}

class DownloadManagerCoordinator(
  private val context: Context,
  private val repository: DownloadRepository,
  private val engineRegistry: DownloadEngineRegistry,
  private val fileSaver: MediaStoreFileSaver,
) {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val activeJobs = ConcurrentHashMap<Long, Job>()
  private val concurrencySemaphore = Semaphore(MAX_CONCURRENT_DOWNLOADS)
  private val stagingDir: File = File(context.filesDir, "staging").apply { mkdirs() }

  private val _events = MutableSharedFlow<CoordinatorEvent>(extraBufferCapacity = 8)
  val events: SharedFlow<CoordinatorEvent> = _events.asSharedFlow()

  private val commandMutex = Mutex()

  init {
    command { recoverStaleActiveDownloads() }
  }

  /**
   * Runs control actions one at a time, in the order they were requested, so that a new
   * writer never touches a staging file before the previous one has fully stopped.
   */
  private fun command(block: suspend () -> Unit) {
    scope.launch(start = CoroutineStart.UNDISPATCHED) {
      commandMutex.withLock { withContext(Dispatchers.IO) { block() } }
    }
  }

  private suspend fun recoverStaleActiveDownloads() {
    val stale = repository.getByStatuses(
      listOf(
        DownloadStatus.QUEUED,
        DownloadStatus.CONNECTING,
        DownloadStatus.DOWNLOADING,
        DownloadStatus.RETRYING,
        DownloadStatus.SAVING,
      )
    )
    stale.forEach { task ->
      if (!activeJobs.containsKey(task.id)) {
        val fileLen = File(task.tempFilePath).takeIf { task.tempFilePath.isNotBlank() && it.exists() }
          ?.let { SegmentStore.downloadedBytes(it) }
          ?: task.downloadedBytes
        repository.updateProgress(
          id = task.id,
          status = DownloadStatus.PAUSED,
          downloadedBytes = fileLen,
          totalBytes = task.totalBytes,
          supportsRange = task.supportsRange,
          eTag = task.eTag,
          retryCount = 0,
          errorMessage = null,
        )
      }
    }
  }

  fun enqueueAndStart(request: PendingDownloadRequest) {
    command {
      val safeName = CategoryDetector.sanitizeFileName(request.suggestedFileName)
        .ifBlank { CategoryDetector.inferFileNameFromUrl(request.url) }
      val mimeType = CategoryDetector.guessMimeType(safeName)
      val category = CategoryDetector.detect(safeName, mimeType)
      val stagingFile = File(stagingDir, "katalis_${System.nanoTime()}.part")

      val newTask = DownloadTask(
        url = request.url,
        fileName = safeName,
        mimeType = mimeType,
        category = category,
        status = DownloadStatus.QUEUED,
        downloadedBytes = 0L,
        totalBytes = -1L,
        tempFilePath = stagingFile.absolutePath,
        engineId = request.engineId,
      )
      val id = repository.insert(newTask)
      val inserted = repository.getById(id) ?: newTask.copy(id = id)
      launchTask(inserted)
    }
  }

  fun pause(id: Long) {
    command {
      pauseLocked(id)
      syncForegroundService()
    }
  }

  private suspend fun pauseLocked(id: Long) {
    activeJobs.remove(id)?.cancelAndJoin()
    repository.clearLiveSpeed(id)
    // Read after the job has stopped: it may have completed or failed in the meantime.
    val task = repository.getById(id) ?: return
    if (task.status == DownloadStatus.COMPLETED || task.status == DownloadStatus.FAILED) return
    val stagingLen = task.tempFilePath.takeIf { it.isNotBlank() }?.let { path ->
      File(path).takeIf { it.exists() }?.let { SegmentStore.downloadedBytes(it) }
    } ?: task.downloadedBytes
    repository.updateProgress(
      id = id,
      status = DownloadStatus.PAUSED,
      downloadedBytes = stagingLen,
      totalBytes = task.totalBytes,
      supportsRange = task.supportsRange,
      eTag = task.eTag,
      retryCount = 0,
      errorMessage = null,
    )
  }

  fun resume(id: Long) {
    command {
      if (activeJobs.containsKey(id)) return@command
      val task = repository.getById(id) ?: return@command
      if (task.status == DownloadStatus.COMPLETED) return@command
      val updated = task.copy(status = DownloadStatus.QUEUED, errorMessage = null)
      repository.updateStatus(id, DownloadStatus.QUEUED, null)
      launchTask(updated)
    }
  }

  fun retry(id: Long) {
    command {
      activeJobs.remove(id)?.cancelAndJoin()
      val task = repository.getById(id) ?: return@command
      repository.updateProgress(
        id = id,
        status = DownloadStatus.QUEUED,
        downloadedBytes = task.downloadedBytes,
        totalBytes = task.totalBytes,
        supportsRange = task.supportsRange,
        eTag = task.eTag,
        retryCount = 0,
        errorMessage = null,
      )
      launchTask(task.copy(status = DownloadStatus.QUEUED, retryCount = 0, errorMessage = null))
    }
  }

  fun pauseAll() {
    command {
      val running = repository.getByStatuses(
        listOf(
          DownloadStatus.QUEUED,
          DownloadStatus.CONNECTING,
          DownloadStatus.DOWNLOADING,
          DownloadStatus.RETRYING,
        )
      )
      // Cancel everything first so a freed slot cannot start another queued download.
      running.forEach { activeJobs[it.id]?.cancel() }
      running.forEach { pauseLocked(it.id) }
      syncForegroundService()
    }
  }

  fun resumeAll() {
    command {
      val paused = repository.getByStatuses(listOf(DownloadStatus.PAUSED))
      paused.forEach { task ->
        if (!activeJobs.containsKey(task.id)) {
          repository.updateStatus(task.id, DownloadStatus.QUEUED, null)
          launchTask(task.copy(status = DownloadStatus.QUEUED, errorMessage = null))
        }
      }
    }
  }

  fun deleteTasks(ids: List<Long>) {
    if (ids.isEmpty()) return
    command {
      ids.forEach { id ->
        activeJobs.remove(id)?.cancelAndJoin()
        val task = repository.getById(id)
        task?.tempFilePath?.takeIf { it.isNotBlank() }?.let { SegmentStore.delete(File(it)) }
      }
      repository.deleteByIds(ids)
      syncForegroundService()
    }
  }

  fun deleteByStatus(status: DownloadStatus) {
    command {
      val items = repository.getByStatuses(listOf(status))
      items.forEach { task ->
        activeJobs.remove(task.id)?.cancelAndJoin()
        task.tempFilePath.takeIf { it.isNotBlank() }?.let { SegmentStore.delete(File(it)) }
      }
      repository.deleteByStatus(status)
      syncForegroundService()
    }
  }

  fun deleteAll() {
    command {
      val jobs = activeJobs.values.toList()
      jobs.forEach { it.cancel() }
      jobs.joinAll()
      activeJobs.clear()
      stagingDir.listFiles()?.forEach { it.delete() }
      repository.deleteAll()
      syncForegroundService()
    }
  }

  private fun launchTask(task: DownloadTask) {
    if (activeJobs.containsKey(task.id)) return
    val job = scope.launch {
      syncForegroundService()
      concurrencySemaphore.withPermit {
        executeTask(task)
      }
    }
    activeJobs[task.id] = job
    job.invokeOnCompletion {
      activeJobs.remove(task.id, job)
      scope.launch { syncForegroundService() }
    }
  }

  private suspend fun executeTask(initialTask: DownloadTask) {
    val engine = engineRegistry.findById(initialTask.engineId)
      ?: engineRegistry.findForUrl(initialTask.url)
    if (engine == null) {
      repository.updateStatus(
        id = initialTask.id,
        status = DownloadStatus.FAILED,
        errorMessage = "Unsupported engine: ${initialTask.engineId}",
      )
      return
    }

    val stagingFile = if (initialTask.tempFilePath.isNotBlank()) {
      File(initialTask.tempFilePath)
    } else {
      File(stagingDir, "katalis_${initialTask.id}.part")
    }

    var latestFileName = initialTask.fileName
    var latestMimeType = initialTask.mimeType
    var latestCategory = initialTask.category
    var latestDownloaded = initialTask.downloadedBytes
    var latestTotal = initialTask.totalBytes
    var latestSupportsRange = initialTask.supportsRange
    var latestETag = initialTask.eTag
    var latestRetry = initialTask.retryCount
    var lastDbWriteMs = 0L

    val listener = object : DownloadEngineListener {
      override suspend fun onMetadataDetected(
        suggestedFileName: String?,
        mimeType: String?,
        detectedCategory: DownloadCategory?,
      ) {
        val currentExt = CategoryDetector.extractExtension(latestFileName)
        val serverName = suggestedFileName?.takeIf { it.isNotBlank() }
        // Prefer the server's name unless the user typed their own.
        val isAutomaticName = latestFileName == CategoryDetector.inferFileNameFromUrl(initialTask.url)
        val resolvedName = when {
          serverName != null && currentExt.isEmpty() && isAutomaticName -> serverName
          else -> CategoryDetector.ensureExtension(
            fileName = latestFileName,
            serverName = serverName,
            url = initialTask.url,
            mimeExtension = mimeType
              ?.takeIf { it != "application/octet-stream" && it != "text/html" }
              ?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) },
          )
        }
        val resolvedMime = mimeType?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
          ?: CategoryDetector.guessMimeType(resolvedName)
        val resolvedCategory = CategoryDetector.detect(resolvedName, resolvedMime)

        if (resolvedName != latestFileName || resolvedMime != latestMimeType || resolvedCategory != latestCategory) {
          latestFileName = resolvedName
          latestMimeType = resolvedMime
          latestCategory = resolvedCategory
          repository.updateFileMetadata(
            id = initialTask.id,
            fileName = resolvedName,
            mimeType = resolvedMime,
            category = resolvedCategory,
          )
        }
      }

      override suspend fun onStatusChanged(
        status: DownloadStatus,
        retryCount: Int,
        errorMessage: String?,
      ) {
        latestRetry = retryCount
        repository.updateProgress(
          id = initialTask.id,
          status = status,
          downloadedBytes = latestDownloaded,
          totalBytes = latestTotal,
          supportsRange = latestSupportsRange,
          eTag = latestETag,
          retryCount = retryCount,
          errorMessage = errorMessage,
        )
      }

      override suspend fun onProgress(
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long,
        supportsRange: Boolean,
        eTag: String?,
        restartedWithoutRange: Boolean,
      ) {
        latestDownloaded = downloadedBytes
        latestTotal = totalBytes
        latestSupportsRange = supportsRange
        latestETag = eTag
        repository.updateLiveSpeed(initialTask.id, speedBytesPerSec)

        if (restartedWithoutRange) {
          _events.tryEmit(CoordinatorEvent.RestartedWithoutRange)
        }

        val now = System.currentTimeMillis()
        if (now - lastDbWriteMs >= DB_PERSIST_INTERVAL_MS || (totalBytes > 0L && downloadedBytes >= totalBytes)) {
          lastDbWriteMs = now
          repository.updateProgress(
            id = initialTask.id,
            status = DownloadStatus.DOWNLOADING,
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            supportsRange = supportsRange,
            eTag = eTag,
            retryCount = latestRetry,
            errorMessage = null,
          )
        }
      }
    }

    try {
      when (val result = engine.run(initialTask, stagingFile, listener)) {
        is DownloadEngineResult.Success -> {
          // Not cancellable: stopping halfway would lose track of the saved file.
          withContext(NonCancellable) {
            repository.clearLiveSpeed(initialTask.id)
            repository.updateStatus(initialTask.id, DownloadStatus.SAVING)
            val finalMime = result.mimeType?.takeIf { it.isNotBlank() } ?: latestMimeType
            val savedUri = fileSaver.saveToDownloads(
              stagingFile = stagingFile,
              fileName = latestFileName,
              mimeType = finalMime,
            )
            val finalSize = if (result.totalBytes > 0L) result.totalBytes else result.finalBytes
            repository.markCompleted(
              id = initialTask.id,
              mediaStoreUri = savedUri.toString(),
              downloadedBytes = result.finalBytes,
              totalBytes = finalSize,
            )
          }
        }

        is DownloadEngineResult.Failure -> {
          repository.clearLiveSpeed(initialTask.id)
          repository.updateProgress(
            id = initialTask.id,
            status = DownloadStatus.FAILED,
            downloadedBytes = if (stagingFile.exists()) SegmentStore.downloadedBytes(stagingFile) else latestDownloaded,
            totalBytes = latestTotal,
            supportsRange = latestSupportsRange,
            eTag = latestETag,
            retryCount = result.retryCount,
            errorMessage = result.message,
          )
        }
      }
    } catch (ce: CancellationException) {
      repository.clearLiveSpeed(initialTask.id)
      throw ce
    } catch (e: Exception) {
      repository.clearLiveSpeed(initialTask.id)
      repository.updateProgress(
        id = initialTask.id,
        status = DownloadStatus.FAILED,
        downloadedBytes = if (stagingFile.exists()) SegmentStore.downloadedBytes(stagingFile) else latestDownloaded,
        totalBytes = latestTotal,
        supportsRange = latestSupportsRange,
        eTag = latestETag,
        retryCount = latestRetry,
        errorMessage = e.message ?: "Save failed",
      )
    }
  }

  private fun syncForegroundService() {
    val hasActive = activeJobs.isNotEmpty()
    val intent = Intent(context, DownloadForegroundService::class.java)
    if (hasActive) {
      intent.action = DownloadForegroundService.ACTION_START_OR_UPDATE
      runCatching { ContextCompat.startForegroundService(context, intent) }
    } else {
      intent.action = DownloadForegroundService.ACTION_STOP
      runCatching { context.startService(intent) }
    }
  }

  companion object {
    private const val MAX_CONCURRENT_DOWNLOADS = 3
    private const val DB_PERSIST_INTERVAL_MS = 1200L
  }
}
