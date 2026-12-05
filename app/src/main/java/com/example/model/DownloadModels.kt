package com.example.model

enum class DownloadStatus {
  QUEUED,
  CONNECTING,
  DOWNLOADING,
  PAUSED,
  RETRYING,
  SAVING,
  COMPLETED,
  FAILED;

  val isActive: Boolean
    get() = this == QUEUED || this == CONNECTING || this == DOWNLOADING || this == RETRYING || this == SAVING || this == PAUSED

  val isRunning: Boolean
    get() = this == QUEUED || this == CONNECTING || this == DOWNLOADING || this == RETRYING || this == SAVING
}

enum class DownloadTab {
  ALL,
  ACTIVE,
  COMPLETED,
  FAILED,
}

enum class DownloadSortOrder {
  NEWEST,
  OLDEST,
  NAME_ASC,
  NAME_DESC,
  SIZE_DESC,
  SIZE_ASC,
  PROGRESS_DESC,
}

enum class DownloadCategory {
  VIDEO,
  MUSIC,
  DOCUMENTS,
  IMAGES,
  APK,
  ARCHIVE,
  OTHER,
}

enum class LinkSource {
  MANUAL,
  SHARE_INTENT,
  DEEP_LINK,
  BROWSER,
}

data class PendingDownloadRequest(
  val url: String,
  val suggestedFileName: String,
  val detectedCategory: DownloadCategory,
  val source: LinkSource,
  val engineId: String,
)
