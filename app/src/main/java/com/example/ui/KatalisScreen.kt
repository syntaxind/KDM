package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.DownloadCategory
import com.example.model.DownloadTab
import com.example.model.DownloadTask
import com.example.ui.components.AddUrlDialog
import com.example.ui.components.ConfirmDownloadDialog
import com.example.ui.components.DeleteConfirmDialog
import com.example.ui.components.DownloadItemCard
import com.example.ui.components.PreferencesBottomSheet
import com.example.ui.components.SortDownloadsDialog
import com.example.ui.components.visual
import com.example.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KatalisScreen(
  state: DownloadUiState,
  snackbarHostState: SnackbarHostState,
  onSelectTab: (DownloadTab) -> Unit,
  onSelectCategory: (DownloadCategory?) -> Unit,
  onToggleSearch: (Boolean) -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onSortOrderChange: (com.example.model.DownloadSortOrder) -> Unit,
  onOpenAddUrl: () -> Unit,
  onOpenBrowser: () -> Unit,
  onDismissAddUrl: () -> Unit,
  onSubmitManualUrl: (String, String) -> Unit,
  onPendingFileNameChange: (String) -> Unit,
  onConfirmPendingDownload: () -> Unit,
  onCancelPendingDownload: () -> Unit,
  onPauseAll: () -> Unit,
  onResumeAll: () -> Unit,
  onPauseItem: (Long) -> Unit,
  onResumeItem: (Long) -> Unit,
  onRetryItem: (Long) -> Unit,
  onOpenItem: (DownloadTask) -> Unit,
  onShareItem: (DownloadTask) -> Unit,
  onCopyUrl: (String) -> Unit,
  onToggleSelectItem: (Long) -> Unit,
  onSelectAllVisible: () -> Unit,
  onClearSelection: () -> Unit,
  onRequestDeleteSingle: (DownloadTask) -> Unit,
  onRequestDeleteSelected: () -> Unit,
  onConfirmDeletePrompt: () -> Unit,
  onDismissDeletePrompt: () -> Unit,
  onClearCompleted: () -> Unit,
  onClearFailed: () -> Unit,
  onClearAll: () -> Unit,
  onShowPreferences: (Boolean) -> Unit,
  onThemeChange: (com.example.data.ThemeMode) -> Unit,
  onLanguageChange: (com.example.data.AppLanguage) -> Unit,
) {
  var showSortDialog by remember { mutableStateOf(false) }
  var showDeleteMenu by remember { mutableStateOf(false) }

  val inSelectionMode = state.selectedIds.isNotEmpty()

  BackHandler(enabled = inSelectionMode || state.isSearchVisible) {
    when {
      inSelectionMode -> onClearSelection()
      state.isSearchVisible -> onToggleSearch(false)
    }
  }

  Scaffold(
    contentWindowInsets = WindowInsets.safeDrawing,
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.surface,
        ),
        navigationIcon = {
          if (inSelectionMode) {
            IconButton(
              onClick = onClearSelection,
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.action_clear_selection),
              )
            }
          } else if (state.isSearchVisible) {
            IconButton(
              onClick = { onToggleSearch(false) },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.action_close_search),
              )
            }
          }
        },
        title = {
          when {
            inSelectionMode -> {
              Text(
                text = stringResource(R.string.selected_count, state.selectedIds.size),
                style = MaterialTheme.typography.titleLarge,
              )
            }
            state.isSearchVisible -> {
              OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text(stringResource(R.string.search_placeholder)) },
                singleLine = true,
                trailingIcon = {
                  if (state.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                      Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_clear_search),
                      )
                    }
                  }
                },
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 4.dp)
                  .testTag("search_input"),
              )
            }
            else -> {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                      Brush.linearGradient(
                        listOf(
                          MaterialTheme.colorScheme.primary,
                          MaterialTheme.colorScheme.secondary,
                        )
                      )
                    ),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp),
                  )
                }
                Column {
                  Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                  )
                  if (state.activeAggregateSpeed > 0L) {
                    Text(
                      text = Formatters.formatSpeed(state.activeAggregateSpeed),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.primary,
                    )
                  }
                }
              }
            }
          }
        },
        actions = {
          if (inSelectionMode) {
            IconButton(
              onClick = onSelectAllVisible,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("select_all_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.SelectAll,
                contentDescription = stringResource(R.string.action_select_all),
              )
            }
            IconButton(
              onClick = onRequestDeleteSelected,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("delete_selected_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = stringResource(R.string.action_delete),
                tint = MaterialTheme.colorScheme.error,
              )
            }
          } else {
            if (!state.isSearchVisible) {
              IconButton(
                onClick = { onToggleSearch(true) },
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("toolbar_search_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Search,
                  contentDescription = stringResource(R.string.action_search),
                )
              }
            }
            IconButton(
              onClick = { showSortDialog = true },
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("toolbar_sort_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.Sort,
                contentDescription = stringResource(R.string.action_sort),
              )
            }
            Box {
              IconButton(
                onClick = { showDeleteMenu = true },
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("toolbar_delete_menu_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.DeleteOutline,
                  contentDescription = stringResource(R.string.action_delete),
                )
              }
              DeleteActionMenu(
                expanded = showDeleteMenu,
                state = state,
                onDismiss = { showDeleteMenu = false },
                onDeleteSelected = {
                  showDeleteMenu = false
                  onRequestDeleteSelected()
                },
                onClearCompleted = {
                  showDeleteMenu = false
                  onClearCompleted()
                },
                onClearFailed = {
                  showDeleteMenu = false
                  onClearFailed()
                },
                onClearAll = {
                  showDeleteMenu = false
                  onClearAll()
                },
              )
            }
            IconButton(
              onClick = { onShowPreferences(true) },
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("toolbar_preferences_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = stringResource(R.string.action_settings),
              )
            }
          }
        },
      )
    },
    floatingActionButton = {
      Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        ExtendedFloatingActionButton(
          onClick = onOpenBrowser,
          icon = { Icon(imageVector = Icons.Rounded.Language, contentDescription = null) },
          text = { Text(stringResource(R.string.action_browser)) },
          modifier = Modifier.testTag("fab_browser"),
        )
        ExtendedFloatingActionButton(
          onClick = onOpenAddUrl,
          icon = {
            Icon(
              imageVector = Icons.Rounded.Add,
              contentDescription = null,
            )
          },
          text = { Text(stringResource(R.string.action_add_url)) },
          containerColor = MaterialTheme.colorScheme.primary,
          contentColor = MaterialTheme.colorScheme.onPrimary,
          modifier = Modifier.testTag("fab_add_url"),
        )
      }
    },
  ) { innerPadding ->
    BoxWithConstraints(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      val isExpanded = maxWidth >= 840.dp

      if (isExpanded) {
        Row(modifier = Modifier.fillMaxSize()) {
          KatalisNavigationRail(
            selectedTab = state.selectedTab,
            counts = state.tabCounts,
            onSelectTab = onSelectTab,
          )
          Column(
            modifier = Modifier
              .weight(1f)
              .fillMaxHeight(),
          ) {
            BatchControlToolbar(
              state = state,
              onOpenAddUrl = onOpenAddUrl,
              onPauseAll = onPauseAll,
              onResumeAll = onResumeAll,
              onOpenDeleteMenu = { showDeleteMenu = true },
            )
            CategoryFilterStrip(
              selectedCategory = state.selectedCategory,
              counts = state.categoryCounts,
              onSelectCategory = onSelectCategory,
            )
            DownloadListContent(
              tasks = state.visibleTasks,
              allTasksCount = state.allTasksCount,
              selectedIds = state.selectedIds,
              isExpanded = true,
              onOpenAddUrl = onOpenAddUrl,
              onToggleSelect = onToggleSelectItem,
              onPause = onPauseItem,
              onResume = onResumeItem,
              onRetry = onRetryItem,
              onOpen = onOpenItem,
              onShare = onShareItem,
              onCopyUrl = onCopyUrl,
              onDelete = onRequestDeleteSingle,
            )
          }
        }
      } else {
        Column(modifier = Modifier.fillMaxSize()) {
          StatusTabRow(
            selectedTab = state.selectedTab,
            counts = state.tabCounts,
            onSelectTab = onSelectTab,
          )
          BatchControlToolbar(
            state = state,
            onOpenAddUrl = onOpenAddUrl,
            onPauseAll = onPauseAll,
            onResumeAll = onResumeAll,
            onOpenDeleteMenu = { showDeleteMenu = true },
          )
          CategoryFilterStrip(
            selectedCategory = state.selectedCategory,
            counts = state.categoryCounts,
            onSelectCategory = onSelectCategory,
          )
          DownloadListContent(
            tasks = state.visibleTasks,
            allTasksCount = state.allTasksCount,
            selectedIds = state.selectedIds,
            isExpanded = false,
            onOpenAddUrl = onOpenAddUrl,
            onToggleSelect = onToggleSelectItem,
            onPause = onPauseItem,
            onResume = onResumeItem,
            onRetry = onRetryItem,
            onOpen = onOpenItem,
            onShare = onShareItem,
            onCopyUrl = onCopyUrl,
            onDelete = onRequestDeleteSingle,
          )
        }
      }
    }
  }

  if (state.showAddUrlDialog) {
    AddUrlDialog(
      initialUrl = state.addUrlInitialValue,
      errorRes = state.addUrlErrorRes,
      onDismiss = onDismissAddUrl,
      onContinue = onSubmitManualUrl,
    )
  }

  state.pendingConfirmation?.let { pending ->
    ConfirmDownloadDialog(
      request = pending,
      onFileNameChange = onPendingFileNameChange,
      onConfirm = onConfirmPendingDownload,
      onCancel = onCancelPendingDownload,
    )
  }

  if (showSortDialog) {
    SortDownloadsDialog(
      currentSort = state.sortOrder,
      onSelect = onSortOrderChange,
      onDismiss = { showSortDialog = false },
    )
  }

  state.deletePrompt?.let { prompt ->
    DeleteConfirmDialog(
      prompt = prompt,
      onConfirm = onConfirmDeletePrompt,
      onDismiss = onDismissDeletePrompt,
    )
  }

  if (state.showPreferencesSheet) {
    PreferencesBottomSheet(
      preferences = state.preferences,
      onThemeChange = onThemeChange,
      onLanguageChange = onLanguageChange,
      onDismiss = { onShowPreferences(false) },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatusTabRow(
  selectedTab: DownloadTab,
  counts: TabCounts,
  onSelectTab: (DownloadTab) -> Unit,
) {
  val tabs = listOf(
    Triple(DownloadTab.ALL, R.string.tab_all, counts.all),
    Triple(DownloadTab.ACTIVE, R.string.tab_active, counts.active),
    Triple(DownloadTab.COMPLETED, R.string.tab_completed, counts.completed),
    Triple(DownloadTab.FAILED, R.string.tab_failed, counts.failed),
  )
  val selectedIndex = tabs.indexOfFirst { it.first == selectedTab }.coerceAtLeast(0)

  PrimaryTabRow(
    selectedTabIndex = selectedIndex,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    tabs.forEach { (tab, labelRes, count) ->
      Tab(
        selected = tab == selectedTab,
        onClick = { onSelectTab(tab) },
        modifier = Modifier.testTag("tab_${tab.name.lowercase()}"),
        text = {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Text(
              text = stringResource(labelRes),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (count > 0) {
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (tab == selectedTab) {
                  MaterialTheme.colorScheme.primaryContainer
                } else {
                  MaterialTheme.colorScheme.surfaceVariant
                },
              ) {
                Text(
                  text = count.toString(),
                  style = MaterialTheme.typography.labelSmall,
                  color = if (tab == selectedTab) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                  } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                  },
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                )
              }
            }
          }
        },
      )
    }
  }
}

@Composable
private fun KatalisNavigationRail(
  selectedTab: DownloadTab,
  counts: TabCounts,
  onSelectTab: (DownloadTab) -> Unit,
) {
  val items = listOf(
    Triple(DownloadTab.ALL, R.string.tab_all, Icons.Rounded.FolderOpen to counts.all),
    Triple(DownloadTab.ACTIVE, R.string.tab_active, Icons.Rounded.Download to counts.active),
    Triple(DownloadTab.COMPLETED, R.string.tab_completed, Icons.Rounded.CheckCircle to counts.completed),
    Triple(DownloadTab.FAILED, R.string.tab_failed, Icons.Rounded.ErrorOutline to counts.failed),
  )
  NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
    Spacer(modifier = Modifier.height(8.dp))
    items.forEach { (tab, labelRes, iconAndCount) ->
      val (icon, count) = iconAndCount
      NavigationRailItem(
        selected = selectedTab == tab,
        onClick = { onSelectTab(tab) },
        icon = {
          BadgedBox(
            badge = {
              if (count > 0) {
                Badge { Text(count.toString()) }
              }
            }
          ) {
            Icon(icon, contentDescription = stringResource(labelRes))
          }
        },
        label = { Text(stringResource(labelRes)) },
      )
    }
  }
}

@Composable
private fun BatchControlToolbar(
  state: DownloadUiState,
  onOpenAddUrl: () -> Unit,
  onPauseAll: () -> Unit,
  onResumeAll: () -> Unit,
  onOpenDeleteMenu: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .background(MaterialTheme.colorScheme.surface)
      .horizontalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    FilledTonalButton(
      onClick = onOpenAddUrl,
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
      modifier = Modifier
        .minimumInteractiveComponentSize()
        .testTag("toolbar_add_url_button"),
    ) {
      Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text(stringResource(R.string.action_add_url))
    }

    OutlinedButton(
      onClick = onPauseAll,
      enabled = state.hasRunningTasks,
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
      modifier = Modifier
        .minimumInteractiveComponentSize()
        .testTag("toolbar_pause_all_button"),
    ) {
      Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text(stringResource(R.string.action_pause_all))
    }

    OutlinedButton(
      onClick = onResumeAll,
      enabled = state.hasPausedTasks,
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
      modifier = Modifier
        .minimumInteractiveComponentSize()
        .testTag("toolbar_resume_all_button"),
    ) {
      Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text(stringResource(R.string.action_resume_all))
    }

    OutlinedButton(
      onClick = onOpenDeleteMenu,
      enabled = state.allTasksCount > 0,
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
      modifier = Modifier
        .minimumInteractiveComponentSize()
        .testTag("toolbar_delete_button"),
    ) {
      Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text(stringResource(R.string.action_delete))
    }
  }
}

@Composable
private fun CategoryFilterStrip(
  selectedCategory: DownloadCategory?,
  counts: Map<DownloadCategory, Int>,
  onSelectCategory: (DownloadCategory?) -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .horizontalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    FilterChip(
      selected = selectedCategory == null,
      onClick = { onSelectCategory(null) },
      label = { Text(stringResource(R.string.category_all)) },
      modifier = Modifier.testTag("category_chip_all"),
    )

    DownloadCategory.entries.forEach { category ->
      val visual = category.visual()
      val count = counts[category] ?: 0
      val labelText = if (count > 0) {
        "${stringResource(visual.labelRes)} ($count)"
      } else {
        stringResource(visual.labelRes)
      }
      FilterChip(
        selected = selectedCategory == category,
        onClick = { onSelectCategory(category) },
        leadingIcon = {
          Icon(
            imageVector = visual.icon,
            contentDescription = null,
            tint = if (selectedCategory == category) {
              MaterialTheme.colorScheme.onPrimaryContainer
            } else {
              visual.accentColor
            },
            modifier = Modifier.size(16.dp),
          )
        },
        label = { Text(labelText) },
        colors = FilterChipDefaults.filterChipColors(
          selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
          selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        modifier = Modifier.testTag("category_chip_${category.name.lowercase()}"),
      )
    }
  }
}

@Composable
private fun DownloadListContent(
  tasks: List<DownloadTask>,
  allTasksCount: Int,
  selectedIds: Set<Long>,
  isExpanded: Boolean,
  onOpenAddUrl: () -> Unit,
  onToggleSelect: (Long) -> Unit,
  onPause: (Long) -> Unit,
  onResume: (Long) -> Unit,
  onRetry: (Long) -> Unit,
  onOpen: (DownloadTask) -> Unit,
  onShare: (DownloadTask) -> Unit,
  onCopyUrl: (String) -> Unit,
  onDelete: (DownloadTask) -> Unit,
) {
  if (tasks.isEmpty()) {
    EmptyDownloadsView(
      hasAnyDownloads = allTasksCount > 0,
      onAddUrl = onOpenAddUrl,
    )
    return
  }

  val inSelectionMode = selectedIds.isNotEmpty()

  if (isExpanded) {
    LazyVerticalGrid(
      columns = GridCells.Adaptive(minSize = 360.dp),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      modifier = Modifier.fillMaxSize(),
    ) {
      items(tasks, key = { it.id }) { task ->
        DownloadItemCard(
          task = task,
          isSelected = task.id in selectedIds,
          inSelectionMode = inSelectionMode,
          onToggleSelect = { onToggleSelect(task.id) },
          onPause = { onPause(task.id) },
          onResume = { onResume(task.id) },
          onRetry = { onRetry(task.id) },
          onOpen = { onOpen(task) },
          onShare = { onShare(task) },
          onCopyUrl = { onCopyUrl(task.url) },
          onDelete = { onDelete(task) },
        )
      }
    }
  } else {
    LazyColumn(
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
      modifier = Modifier
        .fillMaxSize()
        .testTag("download_list"),
    ) {
      items(tasks, key = { it.id }) { task ->
        DownloadItemCard(
          task = task,
          isSelected = task.id in selectedIds,
          inSelectionMode = inSelectionMode,
          onToggleSelect = { onToggleSelect(task.id) },
          onPause = { onPause(task.id) },
          onResume = { onResume(task.id) },
          onRetry = { onRetry(task.id) },
          onOpen = { onOpen(task) },
          onShare = { onShare(task) },
          onCopyUrl = { onCopyUrl(task.url) },
          onDelete = { onDelete(task) },
        )
      }
    }
  }
}

@Composable
private fun EmptyDownloadsView(
  hasAnyDownloads: Boolean,
  onAddUrl: () -> Unit,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier.widthIn(max = 360.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Image(
        painter = painterResource(id = R.drawable.img_empty_downloads_1796373005353),
        contentDescription = stringResource(R.string.empty_illustration_desc),
        contentScale = ContentScale.Crop,
        modifier = Modifier
          .size(width = 220.dp, height = 165.dp)
          .clip(RoundedCornerShape(20.dp)),
      )
      Text(
        text = stringResource(
          if (hasAnyDownloads) R.string.empty_filtered_title else R.string.empty_all_title
        ),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
      )
      Text(
        text = stringResource(
          if (hasAnyDownloads) R.string.empty_filtered_subtitle else R.string.empty_all_subtitle
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      AnimatedVisibility(visible = !hasAnyDownloads) {
        FilledTonalButton(
          onClick = onAddUrl,
          modifier = Modifier
            .padding(top = 4.dp)
            .minimumInteractiveComponentSize()
            .testTag("empty_add_url_button"),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.action_add_url))
        }
      }
    }
  }
}

@Composable
private fun DeleteActionMenu(
  expanded: Boolean,
  state: DownloadUiState,
  onDismiss: () -> Unit,
  onDeleteSelected: () -> Unit,
  onClearCompleted: () -> Unit,
  onClearFailed: () -> Unit,
  onClearAll: () -> Unit,
) {
  DropdownMenu(
    expanded = expanded,
    onDismissRequest = onDismiss,
  ) {
    if (state.selectedIds.isNotEmpty()) {
      DropdownMenuItem(
        text = { Text(stringResource(R.string.dialog_delete_menu_selected, state.selectedIds.size)) },
        onClick = onDeleteSelected,
      )
    }
    DropdownMenuItem(
      text = { Text(stringResource(R.string.dialog_delete_menu_completed)) },
      enabled = state.hasCompletedTasks,
      onClick = onClearCompleted,
    )
    DropdownMenuItem(
      text = { Text(stringResource(R.string.dialog_delete_menu_failed)) },
      enabled = state.hasFailedTasks,
      onClick = onClearFailed,
    )
    DropdownMenuItem(
      text = {
        Text(
          text = stringResource(R.string.dialog_delete_menu_all),
          color = if (state.allTasksCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        )
      },
      enabled = state.allTasksCount > 0,
      onClick = onClearAll,
    )
  }
}
