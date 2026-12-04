package com.example.download

class DownloadEngineRegistry(private val engines: List<DownloadEngine>) {

  fun findForUrl(url: String): DownloadEngine? = engines.firstOrNull { it.supports(url) }

  fun findById(engineId: String): DownloadEngine? =
    engines.firstOrNull { it.engineId.equals(engineId, ignoreCase = true) }

  fun supportedEngineIds(): List<String> = engines.map { it.engineId }
}
