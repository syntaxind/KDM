package com.example

import android.app.Application
import com.example.data.DownloadRepository
import com.example.data.KatalisDatabase
import com.example.data.UserPreferencesRepository
import com.example.download.DownloadEngineRegistry
import com.example.download.DownloadManagerCoordinator
import com.example.download.HttpDownloadEngine
import com.example.download.MediaStoreFileSaver
import kotlinx.coroutines.flow.first

class KatalisApp : Application() {

  val database: KatalisDatabase by lazy { KatalisDatabase.getInstance(this) }
  val repository: DownloadRepository by lazy { DownloadRepository(database.downloadDao()) }
  val preferencesRepository: UserPreferencesRepository by lazy { UserPreferencesRepository(this) }

  val engineRegistry: DownloadEngineRegistry by lazy {
    DownloadEngineRegistry(
      listOf(
        HttpDownloadEngine(connections = { preferencesRepository.preferences.first().connections }),
        // Future engines (e.g., TorrentDownloadEngine) plug in here
      )
    )
  }

  val fileSaver: MediaStoreFileSaver by lazy { MediaStoreFileSaver(this) }

  val coordinator: DownloadManagerCoordinator by lazy {
    DownloadManagerCoordinator(
      context = this,
      repository = repository,
      engineRegistry = engineRegistry,
      fileSaver = fileSaver,
    )
  }
}
