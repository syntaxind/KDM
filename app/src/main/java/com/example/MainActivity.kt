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
import com.example.ui.DownloadViewModel
import com.example.ui.KatalisScreen
import com.example.ui.UiToastEvent
import com.example.ui.theme.KatalisTheme
import java.util.Locale
import kotlinx.coroutines.launch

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

        val notificationPermissionLauncher = rememberLauncherForActivityResult(
          contract = ActivityResultContracts.RequestPermission(),
        ) { _ ->
          viewModel.confirmPendingDownload()
        }

        LaunchedEffect(localizedContext) {
          viewModel.events.collect { event ->
            val message = when (event) {
              UiToastEvent.RestartedWithoutRange -> localizedContext.getString(R.string.msg_restart_no_range)
              UiToastEvent.UnsupportedLink -> localizedContext.getString(R.string.error_unsupported_scheme)
            }
            snackbarHostState.showSnackbar(message)
          }
        }

        KatalisTheme(themeMode = uiState.preferences.themeMode) {
          KatalisScreen(
            state = uiState,
            snackbarHostState = snackbarHostState,
            onSelectTab = viewModel::selectTab,
            onSelectCategory = viewModel::selectCategory,
            onToggleSearch = viewModel::toggleSearch,
            onSearchQueryChange = viewModel::updateSearchQuery,
            onSortOrderChange = viewModel::setSortOrder,
            onOpenAddUrl = { viewModel.openAddUrlDialog() },
            onOpenBrowser = { showBrowser = true },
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
                  this,
                  Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
              ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
              } else {
                viewModel.confirmPendingDownload()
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
          )
          // Drawn over the list; the confirmation dialog still appears above it.
          if (showBrowser) {
            BrowserScreen(
              onDownload = viewModel::handleBrowserDownload,
              onClose = { showBrowser = false },
            )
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
