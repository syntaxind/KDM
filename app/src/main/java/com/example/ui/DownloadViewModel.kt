package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppLanguage
import com.example.data.DownloadRepository
import com.example.data.ThemeMode
import com.example.data.UserPreferences
import com.example.data.UserPreferencesRepository
import com.example.download.CoordinatorEvent
import com.example.download.DownloadEngineRegistry
import com.example.download.DownloadManagerCoordinator
import com.example.model.CategoryDetector
import com.example.model.DownloadCategory
import com.example.model.DownloadSortOrder
import com.example.model.DownloadStatus
import com.example.model.DownloadTab
import com.example.model.DownloadTask
import com.example.model.LinkSource
import com.example.model.PendingDownloadRequest
import com.example.util.LinkParser
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TabCounts(
  val all: Int = 0,
  val active: Int = 0,
  val completed: Int = 0,
  val failed: Int = 0,
)

data class DeletePromptState(
  val singleTask: DownloadTask? = null,
  val selectedIds: Set<Long> = emptySet(),
)

data class DownloadUiState(
  val selectedTab: DownloadTab = DownloadTab.ALL,
  val selectedCategory: DownloadCategory? = null,
  val searchQuery: String = "",
  val isSearchVisible: Boolean = false,
  val sortOrder: DownloadSortOrder = DownloadSortOrder.NEWEST,
  val allTasksCount: Int = 0,
  val tabCounts: TabCounts = TabCounts(),
  val categoryCounts: Map<DownloadCategory, Int> = emptyMap(),
  val visibleTasks: List<DownloadTask> = emptyList(),
  val activeAggregateSpeed: Long = 0L,
  val hasRunningTasks: Boolean = false,
  val hasPausedTasks: Boolean = false,
  val hasCompletedTasks: Boolean = false,
  val hasFailedTasks: Boolean = false,
  val selectedIds: Set<Long> = emptySet(),
  val showAddUrlDialog: Boolean = false,
  val addUrlInitialValue: String = "",
  val addUrlErrorRes: Int? = null,
  val pendingConfirmation: PendingDownloadRequest? = null,
  val deletePrompt: DeletePromptState? = null,
  val showPreferencesSheet: Boolean = false,
  val preferences: UserPreferences = UserPreferences(),
)

sealed interface UiToastEvent {
  data object RestartedWithoutRange : UiToastEvent
  data object UnsupportedLink : UiToastEvent
}

private data class FilterState(
  val tab: DownloadTab = DownloadTab.ALL,
  val category: DownloadCategory? = null,
  val searchQuery: String = "",
  val isSearchVisible: Boolean = false,
  val sortOrder: DownloadSortOrder = DownloadSortOrder.NEWEST,
  val selectedIds: Set<Long> = emptySet(),
)

private data class DialogState(
  val showAddUrlDialog: Boolean = false,
  val addUrlInitialValue: String = "",
  val addUrlErrorRes: Int? = null,
  val pendingConfirmation: PendingDownloadRequest? = null,
  val deletePrompt: DeletePromptState? = null,
  val showPreferencesSheet: Boolean = false,
)

class DownloadViewModel(
  private val repository: DownloadRepository,
  private val coordinator: DownloadManagerCoordinator,
  private val engineRegistry: DownloadEngineRegistry,
  private val preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

  private val filterState = MutableStateFlow(FilterState())
  private val dialogState = MutableStateFlow(DialogState())

  private val _events = MutableSharedFlow<UiToastEvent>(extraBufferCapacity = 8)
  val events: SharedFlow<UiToastEvent> = _events.asSharedFlow()

  val uiState: StateFlow<DownloadUiState> =
    combine(
      repository.downloads,
      filterState,
      dialogState,
      preferencesRepository.preferences,
    ) { tasks, filter, dialogs, prefs ->
      val tabCounts = TabCounts(
        all = tasks.size,
        active = tasks.count { it.status.isActive },
        completed = tasks.count { it.status == DownloadStatus.COMPLETED },
        failed = tasks.count { it.status == DownloadStatus.FAILED },
      )

      val tabFiltered = when (filter.tab) {
        DownloadTab.ALL -> tasks
        DownloadTab.ACTIVE -> tasks.filter { it.status.isActive }
        DownloadTab.COMPLETED -> tasks.filter { it.status == DownloadStatus.COMPLETED }
        DownloadTab.FAILED -> tasks.filter { it.status == DownloadStatus.FAILED }
      }

      val categoryCounts = tabFiltered.groupingBy { it.category }.eachCount()

      val categoryFiltered = filter.category?.let { cat ->
        tabFiltered.filter { it.category == cat }
      } ?: tabFiltered

      val query = filter.searchQuery.trim()
      val searchFiltered = if (query.isEmpty()) {
        categoryFiltered
      } else {
        categoryFiltered.filter {
          it.fileName.contains(query, ignoreCase = true) ||
            it.url.contains(query, ignoreCase = true)
        }
      }

      val sorted = when (filter.sortOrder) {
        DownloadSortOrder.NEWEST -> searchFiltered.sortedByDescending { it.createdAt }
        DownloadSortOrder.OLDEST -> searchFiltered.sortedBy { it.createdAt }
        DownloadSortOrder.NAME_ASC -> searchFiltered.sortedBy { it.fileName.lowercase() }
        DownloadSortOrder.NAME_DESC -> searchFiltered.sortedByDescending { it.fileName.lowercase() }
        DownloadSortOrder.SIZE_DESC -> searchFiltered.sortedByDescending { it.totalBytes }
        DownloadSortOrder.SIZE_ASC -> searchFiltered.sortedBy { if (it.totalBytes < 0L) Long.MAX_VALUE else it.totalBytes }
        DownloadSortOrder.PROGRESS_DESC -> searchFiltered.sortedByDescending { it.progressFraction }
      }

      val validIds = tasks.map { it.id }.toSet()
      val activeSelected = filter.selectedIds.intersect(validIds)

      DownloadUiState(
        selectedTab = filter.tab,
        selectedCategory = filter.category,
        searchQuery = filter.searchQuery,
        isSearchVisible = filter.isSearchVisible,
        sortOrder = filter.sortOrder,
        allTasksCount = tasks.size,
        tabCounts = tabCounts,
        categoryCounts = categoryCounts,
        visibleTasks = sorted,
        activeAggregateSpeed = tasks.filter { it.status == DownloadStatus.DOWNLOADING }.sumOf { it.speedBytesPerSec },
        hasRunningTasks = tasks.any { it.status.isRunning },
        hasPausedTasks = tasks.any { it.status == DownloadStatus.PAUSED },
        hasCompletedTasks = tasks.any { it.status == DownloadStatus.COMPLETED },
        hasFailedTasks = tasks.any { it.status == DownloadStatus.FAILED },
        selectedIds = activeSelected,
        showAddUrlDialog = dialogs.showAddUrlDialog,
        addUrlInitialValue = dialogs.addUrlInitialValue,
        addUrlErrorRes = dialogs.addUrlErrorRes,
        pendingConfirmation = dialogs.pendingConfirmation,
        deletePrompt = dialogs.deletePrompt,
        showPreferencesSheet = dialogs.showPreferencesSheet,
        preferences = prefs,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = DownloadUiState(),
    )

  init {
    viewModelScope.launch {
      coordinator.events.collect { event ->
        when (event) {
          CoordinatorEvent.RestartedWithoutRange -> _events.tryEmit(UiToastEvent.RestartedWithoutRange)
        }
      }
    }
  }

  fun selectTab(tab: DownloadTab) {
    filterState.update { it.copy(tab = tab) }
  }

  fun selectCategory(category: DownloadCategory?) {
    filterState.update { current ->
      val next = if (current.category == category) null else category
      current.copy(category = next)
    }
  }

  fun toggleSearch(visible: Boolean) {
    filterState.update { current ->
      if (!visible) {
        current.copy(isSearchVisible = false, searchQuery = "")
      } else {
        current.copy(isSearchVisible = true)
      }
    }
  }

  fun updateSearchQuery(query: String) {
    filterState.update { it.copy(searchQuery = query) }
  }

  fun setSortOrder(order: DownloadSortOrder) {
    filterState.update { it.copy(sortOrder = order) }
  }

  fun toggleItemSelection(id: Long) {
    filterState.update { current ->
      val next = if (id in current.selectedIds) current.selectedIds - id else current.selectedIds + id
      current.copy(selectedIds = next)
    }
  }

  fun selectAllVisible() {
    val visibleIds = uiState.value.visibleTasks.map { it.id }.toSet()
    filterState.update { it.copy(selectedIds = visibleIds) }
  }

  fun clearSelection() {
    filterState.update { it.copy(selectedIds = emptySet()) }
  }

  fun openAddUrlDialog(initialUrl: String = "") {
    dialogState.update {
      it.copy(
        showAddUrlDialog = true,
        addUrlInitialValue = initialUrl,
        addUrlErrorRes = null,
      )
    }
  }

  fun dismissAddUrlDialog() {
    dialogState.update { it.copy(showAddUrlDialog = false, addUrlErrorRes = null) }
  }

  fun submitManualUrlForConfirmation(rawUrl: String, customFileName: String, errorResInvalid: Int) {
    val parsed = LinkParser.parseUserUrl(
      rawInput = rawUrl,
      customFileName = customFileName,
      source = LinkSource.MANUAL,
      supportedCheck = { engineRegistry.findForUrl(it) != null },
    )
    if (parsed == null) {
      dialogState.update { it.copy(addUrlErrorRes = errorResInvalid) }
      return
    }
    dialogState.update {
      it.copy(
        showAddUrlDialog = false,
        addUrlErrorRes = null,
        pendingConfirmation = parsed,
      )
    }
  }

  fun handleSharedText(sharedText: String) {
    val parsed = LinkParser.parseSharedText(
      sharedText = sharedText,
      supportedCheck = { engineRegistry.findForUrl(it) != null },
    )
    if (parsed == null) {
      _events.tryEmit(UiToastEvent.UnsupportedLink)
    } else {
      dialogState.update { it.copy(pendingConfirmation = parsed, showAddUrlDialog = false) }
    }
  }

  fun handleDeepLink(uriString: String) {
    val parsed = LinkParser.parseDeepLinkUri(
      uriString = uriString,
      supportedCheck = { engineRegistry.findForUrl(it) != null },
    )
    if (parsed == null) {
      _events.tryEmit(UiToastEvent.UnsupportedLink)
    } else {
      dialogState.update { it.copy(pendingConfirmation = parsed, showAddUrlDialog = false) }
    }
  }

  fun handleBrowserDownload(url: String) {
    handleDeepLink(url)
    dialogState.update { state ->
      state.copy(pendingConfirmation = state.pendingConfirmation?.copy(source = LinkSource.BROWSER))
    }
  }

  fun updatePendingFileName(newName: String) {
    dialogState.update { state ->
      val current = state.pendingConfirmation ?: return@update state
      val category = CategoryDetector.detect(newName)
      state.copy(
        pendingConfirmation = current.copy(
          suggestedFileName = newName,
          detectedCategory = category,
        )
      )
    }
  }

  fun confirmPendingDownload() {
    val pending = dialogState.value.pendingConfirmation ?: return
    val sanitized = CategoryDetector.sanitizeFileName(pending.suggestedFileName)
      .ifBlank { CategoryDetector.inferFileNameFromUrl(pending.url) }
    coordinator.enqueueAndStart(
      pending.copy(
        suggestedFileName = sanitized,
        detectedCategory = CategoryDetector.detect(sanitized),
      )
    )
    dialogState.update { it.copy(pendingConfirmation = null) }
  }

  fun dismissPendingConfirmation() {
    dialogState.update { it.copy(pendingConfirmation = null) }
  }

  fun pauseDownload(id: Long) = coordinator.pause(id)
  fun resumeDownload(id: Long) = coordinator.resume(id)
  fun retryDownload(id: Long) = coordinator.retry(id)
  fun pauseAll() = coordinator.pauseAll()
  fun resumeAll() = coordinator.resumeAll()

  fun requestDeleteSingle(task: DownloadTask) {
    dialogState.update { it.copy(deletePrompt = DeletePromptState(singleTask = task)) }
  }

  fun requestDeleteSelected() {
    val ids = uiState.value.selectedIds
    if (ids.isEmpty()) return
    dialogState.update { it.copy(deletePrompt = DeletePromptState(selectedIds = ids)) }
  }

  fun confirmDeletePrompt() {
    val prompt = dialogState.value.deletePrompt ?: return
    when {
      prompt.singleTask != null -> coordinator.deleteTasks(listOf(prompt.singleTask.id))
      prompt.selectedIds.isNotEmpty() -> {
        coordinator.deleteTasks(prompt.selectedIds.toList())
        clearSelection()
      }
    }
    dialogState.update { it.copy(deletePrompt = null) }
  }

  fun dismissDeletePrompt() {
    dialogState.update { it.copy(deletePrompt = null) }
  }

  fun clearCompleted() = coordinator.deleteByStatus(DownloadStatus.COMPLETED)
  fun clearFailed() = coordinator.deleteByStatus(DownloadStatus.FAILED)
  fun clearAll() {
    coordinator.deleteAll()
    clearSelection()
  }

  fun setPreferencesSheetVisible(visible: Boolean) {
    dialogState.update { it.copy(showPreferencesSheet = visible) }
  }

  fun setThemeMode(mode: ThemeMode) {
    viewModelScope.launch { preferencesRepository.setThemeMode(mode) }
  }

  fun setConnections(count: Int) {
    viewModelScope.launch { preferencesRepository.setConnections(count) }
  }

  fun setLanguage(language: AppLanguage) {
    viewModelScope.launch { preferencesRepository.setLanguage(language) }
  }

  class Factory(
    private val repository: DownloadRepository,
    private val coordinator: DownloadManagerCoordinator,
    private val engineRegistry: DownloadEngineRegistry,
    private val preferencesRepository: UserPreferencesRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return DownloadViewModel(repository, coordinator, engineRegistry, preferencesRepository) as T
    }
  }
}
