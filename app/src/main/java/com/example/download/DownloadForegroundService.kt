package com.example.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.KatalisApp
import com.example.MainActivity
import com.example.R
import com.example.model.DownloadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class DownloadForegroundService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var observerJob: Job? = null

  override fun onCreate() {
    super.onCreate()
    createNotificationChannel()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        stopForegroundCompat()
        stopSelf()
        return START_NOT_STICKY
      }
      ACTION_PAUSE_ALL -> {
        (application as KatalisApp).coordinator.pauseAll()
        stopForegroundCompat()
        stopSelf()
        return START_NOT_STICKY
      }
      else -> {
        startForegroundWithNotification(buildNotification(emptyList()))
        observeDownloads()
      }
    }
    return START_STICKY
  }

  // Android 15+ limits dataSync services to 6 hours per day; stopping late crashes the app.
  override fun onTimeout(startId: Int, fgsType: Int) {
    (application as KatalisApp).coordinator.pauseAll()
    stopForegroundCompat()
    stopSelf()
  }

  private fun observeDownloads() {
    if (observerJob != null) return
    val repository = (application as KatalisApp).repository
    observerJob = serviceScope.launch {
      repository.downloads.collectLatest { tasks ->
        val running = tasks.filter { it.status.isRunning }
        if (running.isEmpty()) {
          stopForegroundCompat()
          stopSelf()
        } else {
          val manager = getSystemService(NotificationManager::class.java)
          manager?.notify(NOTIFICATION_ID, buildNotification(running))
        }
      }
    }
  }

  private fun startForegroundWithNotification(notification: Notification) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  @Suppress("DEPRECATION")
  private fun stopForegroundCompat() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      stopForeground(STOP_FOREGROUND_REMOVE)
    } else {
      stopForeground(true)
    }
  }

  private fun buildNotification(running: List<com.example.model.DownloadTask>): Notification {
    val openAppIntent = PendingIntent.getActivity(
      this,
      0,
      Intent(this, MainActivity::class.java),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val pauseAllIntent = PendingIntent.getService(
      this,
      1,
      Intent(this, DownloadForegroundService::class.java).apply { action = ACTION_PAUSE_ALL },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val builder = NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(android.R.drawable.stat_sys_download)
      .setContentIntent(openAppIntent)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setPriority(NotificationCompat.PRIORITY_LOW)

    if (running.size == 1) {
      val item = running.first()
      val indeterminate = item.totalBytes <= 0L || item.status != DownloadStatus.DOWNLOADING
      builder
        .setContentTitle(item.fileName)
        .setContentText(getString(R.string.notif_downloading_single, item.fileName, item.progressPercent))
        .setProgress(100, item.progressPercent, indeterminate)
    } else {
      val knownTotals = running.filter { it.totalBytes > 0L }
      val progress = if (knownTotals.isNotEmpty()) {
        val sumDown = knownTotals.sumOf { it.downloadedBytes }
        val sumTotal = knownTotals.sumOf { it.totalBytes }.coerceAtLeast(1L)
        ((sumDown * 100L) / sumTotal).toInt().coerceIn(0, 100)
      } else {
        0
      }
      builder
        .setContentTitle(getString(R.string.notif_downloading_title, running.size.coerceAtLeast(1)))
        .setProgress(100, progress, knownTotals.isEmpty())
    }

    builder.addAction(
      android.R.drawable.ic_media_pause,
      getString(R.string.action_pause_all),
      pauseAllIntent,
    )

    return builder.build()
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel = NotificationChannel(
        CHANNEL_ID,
        getString(R.string.notif_channel_name),
        NotificationManager.IMPORTANCE_LOW,
      ).apply {
        description = getString(R.string.notif_channel_desc)
      }
      val manager = getSystemService(NotificationManager::class.java)
      manager?.createNotificationChannel(channel)
    }
  }

  override fun onDestroy() {
    serviceScope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  companion object {
    const val ACTION_START_OR_UPDATE = "com.example.action.START_OR_UPDATE"
    const val ACTION_STOP = "com.example.action.STOP"
    const val ACTION_PAUSE_ALL = "com.example.action.PAUSE_ALL"
    private const val CHANNEL_ID = "katalis_downloads"
    private const val NOTIFICATION_ID = 2001
  }
}
