package com.example

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AppLanguage
import com.example.model.DownloadTask
import com.example.ui.BrowserScreen
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.ui.BrowserSession
import com.example.ui.DownloadViewModel
import com.example.ui.KatalisScreen
import com.example.ui.UiToastEvent
import com.example.ui.theme.KatalisTheme
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
class MainActivity : ComponentActivity() {

  private val viewModel: DownloadViewModel by viewModels {
    val app = application as KatalisApp
    DownloadViewModel.Factory(
      repository = app.repository,
      coordinator = app.coordinator,
      engineRegistry = app.engineRegistry,
      preferencesRepository = app.preferencesRepository,
    )
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    if (savedInstanceState == null) {
      dispatchIncomingIntent(intent)
    }

    setContent {
      val uiState by viewModel.uiState.collectAsStateWithLifecycle()
      val baseContext = LocalContext.current
      val localizedContext = remember(baseContext, uiState.preferences.language) {
        createLocalizedContext(baseContext, uiState.preferences.language)
      }

      CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalConfiguration provides localizedContext.resources.configuration,
      ) {
        val snackbarHostState = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        var showBrowser by rememberSaveable { mutableStateOf(false) }
        val browserSession = rememberSaveable(saver = BrowserSession.Saver) { BrowserSession() }
        DisposableEffect(browserSession) { onDispose { browserSession.destroy() } }
        val browserSnackbar = remember { SnackbarHostState() }

        // While browsing, stay on the page and only offer to show the download list.
        fun confirmDownload() {
          viewModel.confirmPendingDownload()
          if (showBrowser) {
            scope.launch {
              val result = browserSnackbar.showSnackbar(
                message = localizedContext.getString(R.string.msg_download_started),
                actionLabel = localizedContext.getString(R.string.action_view),
                duration = SnackbarDuration.Short,
              )
              if (result == SnackbarResult.ActionPerformed) showBrowser = false
            }
          }
        }

        val notificationPermissionLauncher = rememberLauncherForActivityResult(
          contract = ActivityResultContracts.RequestPermission(),
        ) { _ ->
          confirmDownload()
        }

        LaunchedEffect(localizedContext) {
          viewModel.events.collect { event ->
            val message = when (event) {
              UiToastEvent.RestartedWithoutRange -> localizedContext.getString(R.string.msg_restart_no_range)
              UiToastEvent.UnsupportedLink -> localizedContext.getString(R.string.error_unsupported_scheme)
            }
            (if (showBrowser) browserSnackbar else snackbarHostState).showSnackbar(message)
          }
        }

        KatalisTheme(themeMode = uiState.preferences.themeMode) {
          val keyboardOpen = WindowInsets.isImeVisible
          Column(modifier = Modifier.fillMaxSize()) {
            Box(
              modifier = Modifier
                .weight(1f)
                // The bottom bar already covers the navigation bar area.
                .then(if (keyboardOpen) Modifier else Modifier.consumeWindowInsets(WindowInsets.navigationBars)),
            ) {
                KatalisScreen(
                  state = uiState,
                  snackbarHostState = snackbarHostState,
                  onSelectTab = viewModel::selectTab,
                  onSelectCategory = viewModel::selectCategory,
                  onToggleSearch = viewModel::toggleSearch,
                  onSearchQueryChange = viewModel::updateSearchQuery,
                  onSortOrderChange = viewModel::setSortOrder,
                  onOpenAddUrl = { viewModel.openAddUrlDialog() },
                  onDismissAddUrl = viewModel::dismissAddUrlDialog,
                  onSubmitManualUrl = { url, name ->
                    viewModel.submitManualUrlForConfirmation(
                      rawUrl = url,
                      customFileName = name,
                      errorResInvalid = R.string.error_invalid_url,
                    )
                  },
                  onPendingFileNameChange = viewModel::updatePendingFileName,
                  onConfirmPendingDownload = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                      ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS,
                      ) != PackageManager.PERMISSION_GRANTED
                    ) {
                      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                      confirmDownload()
                    }
                  },
                  onCancelPendingDownload = viewModel::dismissPendingConfirmation,
                  onPauseAll = {
                    viewModel.pauseAll()
                    scope.launch {
                      snackbarHostState.showSnackbar(localizedContext.getString(R.string.msg_paused_all))
                    }
                  },
                  onResumeAll = {
                    viewModel.resumeAll()
                    scope.launch {
                      snackbarHostState.showSnackbar(localizedContext.getString(R.string.msg_resumed_all))
                    }
                  },
                  onPauseItem = viewModel::pauseDownload,
                  onResumeItem = viewModel::resumeDownload,
                  onRetryItem = viewModel::retryDownload,
                  onOpenItem = { task ->
                    openDownloadedFile(
                      task = task,
                      onError = {
                        scope.launch {
                          snackbarHostState.showSnackbar(localizedContext.getString(R.string.msg_cannot_open_file))
                        }
                      },
                    )
                  },
                  onShareItem = { task -> shareDownloadedFile(task) },
                  onCopyUrl = { url ->
                    copyUrlToClipboard(url)
                    scope.launch {
                      snackbarHostState.showSnackbar(localizedContext.getString(R.string.msg_url_copied))
                    }
                  },
                  onToggleSelectItem = viewModel::toggleItemSelection,
                  onSelectAllVisible = viewModel::selectAllVisible,
                  onClearSelection = viewModel::clearSelection,
                  onRequestDeleteSingle = viewModel::requestDeleteSingle,
                  onRequestDeleteSelected = viewModel::requestDeleteSelected,
                  onConfirmDeletePrompt = viewModel::confirmDeletePrompt,
                  onDismissDeletePrompt = viewModel::dismissDeletePrompt,
                  onClearCompleted = viewModel::clearCompleted,
                  onClearFailed = viewModel::clearFailed,
                  onClearAll = viewModel::clearAll,
                  onShowPreferences = viewModel::setPreferencesSheetVisible,
                  onThemeChange = viewModel::setThemeMode,
                  onLanguageChange = viewModel::setLanguage,
                  onConnectionsChange = viewModel::setConnections,
                )
              // Drawn over the list; the confirmation dialog still appears above it.
              if (showBrowser) {
                BrowserScreen(
                  session = browserSession,
                  onDownload = viewModel::handleBrowserDownload,
                  onExit = { showBrowser = false },
                )
                SnackbarHost(
                  hostState = browserSnackbar,
                  modifier = Modifier.align(Alignment.BottomCenter),
                )
              }
            }
            if (!keyboardOpen) {
              NavigationBar {
                NavigationBarItem(
                  selected = !showBrowser,
                  onClick = { showBrowser = false },
                  icon = {
                    val active = uiState.tabCounts.active
                    BadgedBox(badge = { if (active > 0) Badge { Text(active.toString()) } }) {
                      Icon(Icons.Rounded.Download, contentDescription = null)
                    }
                  },
                  label = { Text(localizedContext.getString(R.string.nav_downloads)) },
                )
                NavigationBarItem(
                  selected = showBrowser,
                  onClick = { showBrowser = true },
                  icon = { Icon(Icons.Rounded.Language, contentDescription = null) },
                  label = { Text(localizedContext.getString(R.string.action_browser)) },
                )
              }
            }
          }
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    dispatchIncomingIntent(intent)
  }

  private fun dispatchIncomingIntent(intent: Intent?) {
    if (intent == null) return
    when (intent.action) {
      Intent.ACTION_SEND -> {
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
          ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
        if (!sharedText.isNullOrBlank()) {
          viewModel.handleSharedText(sharedText)
        }
      }

      Intent.ACTION_VIEW -> {
        val dataUri = intent.data ?: return
        val scheme = dataUri.scheme?.lowercase(Locale.ROOT)
        if (scheme == "katalisdm" || scheme == "http" || scheme == "https") {
          viewModel.handleDeepLink(dataUri.toString())
        }
      }
    }
  }

  private fun openDownloadedFile(task: DownloadTask, onError: () -> Unit) {
    val uriStr = task.mediaStoreUri ?: return onError()
    val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return onError()
    val intent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, task.mimeType)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { startActivity(intent) }.onFailure { onError() }
  }

  private fun shareDownloadedFile(task: DownloadTask) {
    val uriStr = task.mediaStoreUri ?: return
    val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return
    val intent = Intent(Intent.ACTION_SEND).apply {
      type = task.mimeType
      putExtra(Intent.EXTRA_STREAM, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
      startActivity(Intent.createChooser(intent, task.fileName))
    }
  }

  private fun copyUrlToClipboard(url: String) {
    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Download URL", url))
  }

  private fun createLocalizedContext(base: Context, language: AppLanguage): Context {
    val tag = language.tag ?: return base
    val locale = Locale.forLanguageTag(tag)
    val config = Configuration(base.resources.configuration)
    config.setLocale(locale)
    return base.createConfigurationContext(config)
  }
}
