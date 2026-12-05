package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppLanguage
import com.example.data.ThemeMode
import com.example.data.UserPreferences
import com.example.model.DownloadSortOrder
import com.example.model.LinkSource
import com.example.model.PendingDownloadRequest
import com.example.ui.DeletePromptState

@Composable
fun AddUrlDialog(
  initialUrl: String,
  errorRes: Int?,
  onDismiss: () -> Unit,
  onContinue: (rawUrl: String, customName: String) -> Unit,
) {
  var urlInput by remember(initialUrl) { mutableStateOf(initialUrl) }
  var fileNameInput by remember { mutableStateOf("") }
  val clipboardManager = LocalClipboardManager.current

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = stringResource(R.string.dialog_add_url_title),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = urlInput,
          onValueChange = { urlInput = it },
          label = { Text(stringResource(R.string.label_url)) },
          placeholder = { Text(stringResource(R.string.placeholder_url)) },
          isError = errorRes != null,
          supportingText = if (errorRes != null) {
            { Text(stringResource(errorRes)) }
          } else {
            null
          },
          singleLine = true,
          trailingIcon = {
            IconButton(
              onClick = {
                clipboardManager.getText()?.text?.let { urlInput = it }
              },
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("paste_url_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.ContentPaste,
                contentDescription = stringResource(R.string.btn_paste),
              )
            }
          },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("add_url_input"),
        )

        OutlinedTextField(
          value = fileNameInput,
          onValueChange = { fileNameInput = it },
          label = { Text(stringResource(R.string.label_filename)) },
          placeholder = { Text(stringResource(R.string.hint_filename_auto)) },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("add_filename_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onContinue(urlInput, fileNameInput) },
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("add_url_continue_button"),
      ) {
        Text(stringResource(R.string.btn_continue))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.minimumInteractiveComponentSize(),
      ) {
        Text(stringResource(R.string.btn_cancel))
      }
    },
  )
}

@Composable
fun ConfirmDownloadDialog(
  request: PendingDownloadRequest,
  onFileNameChange: (String) -> Unit,
  onConfirm: () -> Unit,
  onCancel: () -> Unit,
) {
  val categoryVisual = request.detectedCategory.visual()

  AlertDialog(
    onDismissRequest = onCancel,
    icon = {
      Icon(
        imageVector = Icons.Rounded.Download,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = stringResource(R.string.dialog_confirm_title),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = stringResource(R.string.dialog_confirm_subtitle),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (request.source != LinkSource.MANUAL) {
          val sourceLabel = when (request.source) {
            LinkSource.SHARE_INTENT -> stringResource(R.string.dialog_source_share)
            LinkSource.DEEP_LINK -> stringResource(R.string.dialog_source_deeplink)
            LinkSource.BROWSER -> stringResource(R.string.dialog_source_browser)
            LinkSource.MANUAL -> ""
          }
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(10.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Link,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = sourceLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
          }
        }

        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
          shape = RoundedCornerShape(10.dp),
        ) {
          Text(
            text = request.url,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
              .fillMaxWidth()
              .padding(10.dp),
          )
        }

        OutlinedTextField(
          value = request.suggestedFileName,
          onValueChange = onFileNameChange,
          label = { Text(stringResource(R.string.label_filename)) },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("confirm_filename_input"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            color = categoryVisual.accentColor.copy(alpha = 0.14f),
            shape = RoundedCornerShape(10.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = categoryVisual.icon,
                contentDescription = null,
                tint = categoryVisual.accentColor,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = "${stringResource(R.string.label_detected_category)}: ${stringResource(categoryVisual.labelRes)}",
                style = MaterialTheme.typography.labelMedium,
                color = categoryVisual.accentColor,
              )
            }
          }

          Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            shape = RoundedCornerShape(10.dp),
          ) {
            Text(
              text = request.engineId,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("confirm_download_button"),
      ) {
        Text(stringResource(R.string.btn_download_now))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onCancel,
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("cancel_download_confirm_button"),
      ) {
        Text(stringResource(R.string.btn_cancel))
      }
    },
  )
}

@Composable
fun SortDownloadsDialog(
  currentSort: DownloadSortOrder,
  onSelect: (DownloadSortOrder) -> Unit,
  onDismiss: () -> Unit,
) {
  val options = listOf(
    DownloadSortOrder.NEWEST to R.string.sort_newest,
    DownloadSortOrder.OLDEST to R.string.sort_oldest,
    DownloadSortOrder.NAME_ASC to R.string.sort_name_asc,
    DownloadSortOrder.NAME_DESC to R.string.sort_name_desc,
    DownloadSortOrder.SIZE_DESC to R.string.sort_size_desc,
    DownloadSortOrder.SIZE_ASC to R.string.sort_size_asc,
    DownloadSortOrder.PROGRESS_DESC to R.string.sort_progress_desc,
  )

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = stringResource(R.string.sort_title),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Column {
        options.forEach { (order, labelRes) ->
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .minimumInteractiveComponentSize()
              .selectable(
                selected = order == currentSort,
                role = Role.RadioButton,
                onClick = {
                  onSelect(order)
                  onDismiss()
                },
              )
              .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            RadioButton(
              selected = order == currentSort,
              onClick = null,
            )
            Text(
              text = stringResource(labelRes),
              style = MaterialTheme.typography.bodyLarge,
            )
          }
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.minimumInteractiveComponentSize(),
      ) {
        Text(stringResource(R.string.btn_cancel))
      }
    },
  )
}

@Composable
fun DeleteConfirmDialog(
  prompt: DeletePromptState,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  val message = when {
    prompt.singleTask != null -> stringResource(R.string.dialog_delete_single_message, prompt.singleTask.fileName)
    else -> stringResource(R.string.dialog_delete_multiple_message, prompt.selectedIds.size)
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = stringResource(R.string.dialog_delete_title),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
      )
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        colors = ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.error,
          contentColor = MaterialTheme.colorScheme.onError,
        ),
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .testTag("confirm_delete_button"),
      ) {
        Text(stringResource(R.string.btn_confirm_delete))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.minimumInteractiveComponentSize(),
      ) {
        Text(stringResource(R.string.btn_cancel))
      }
    },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreferencesBottomSheet(
  preferences: UserPreferences,
  onThemeChange: (ThemeMode) -> Unit,
  onLanguageChange: (AppLanguage) -> Unit,
  onConnectionsChange: (Int) -> Unit,
  onDismiss: () -> Unit,
) {
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text(
        text = stringResource(R.string.prefs_title),
        style = MaterialTheme.typography.titleLarge,
      )

      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = stringResource(R.string.prefs_theme_label),
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          val themes = listOf(
            ThemeMode.SYSTEM to R.string.prefs_theme_system,
            ThemeMode.LIGHT to R.string.prefs_theme_light,
            ThemeMode.DARK to R.string.prefs_theme_dark,
          )
          themes.forEach { (mode, labelRes) ->
            FilterChip(
              selected = preferences.themeMode == mode,
              onClick = { onThemeChange(mode) },
              label = { Text(stringResource(labelRes)) },
              modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}"),
            )
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = stringResource(R.string.prefs_language_label),
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          val langs = listOf(
            AppLanguage.SYSTEM to R.string.prefs_language_system,
            AppLanguage.INDONESIAN to R.string.prefs_language_id,
            AppLanguage.ENGLISH to R.string.prefs_language_en,
          )
          langs.forEach { (lang, labelRes) ->
            FilterChip(
              selected = preferences.language == lang,
              onClick = { onLanguageChange(lang) },
              label = { Text(stringResource(labelRes)) },
              modifier = Modifier.testTag("lang_chip_${lang.name.lowercase()}"),
            )
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = stringResource(R.string.prefs_connections_label),
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(1, 2, 4, 8).forEach { count ->
            FilterChip(
              selected = preferences.connections == count,
              onClick = { onConnectionsChange(count) },
              label = { Text(count.toString()) },
              modifier = Modifier.testTag("connections_chip_$count"),
            )
          }
        }
      }

      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.Shield,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = stringResource(R.string.prefs_privacy_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Spacer(modifier = Modifier.height(4.dp))
    }
  }
}
