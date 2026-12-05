package com.example.ui.components

import com.example.model.DownloadCategory
import com.example.PlayerActivity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.FilledTonalButton
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.download.HttpDownloadEngine
import com.example.model.DownloadStatus
import com.example.model.DownloadTask
import com.example.util.Formatters
import java.net.URI

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadItemCard(
  task: DownloadTask,
  isSelected: Boolean,
  inSelectionMode: Boolean,
  onToggleSelect: () -> Unit,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onRetry: () -> Unit,
  onOpen: () -> Unit,
  onShare: () -> Unit,
  onCopyUrl: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val categoryVisual = task.category.visual()
  var menuExpanded by remember { mutableStateOf(false) }

  val locale = LocalConfiguration.current.locales[0]
  val isIndonesian = locale?.language == "in" || locale?.language == "id"

  val animatedProgress by animateFloatAsState(
    targetValue = task.progressFraction,
    label = "download_progress_${task.id}",
  )

  val borderColor = when {
    isSelected -> MaterialTheme.colorScheme.primary
    task.status == DownloadStatus.FAILED -> MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
  }

  val containerColor = if (isSelected) {
    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
  } else {
    MaterialTheme.colorScheme.surface
  }

  Surface(
    modifier = modifier
      .fillMaxWidth()
      .clip(MaterialTheme.shapes.medium)
      .combinedClickable(
        onClick = {
          if (inSelectionMode) {
            onToggleSelect()
          } else if (task.status == DownloadStatus.COMPLETED) {
            onOpen()
          }
        },
        onLongClick = onToggleSelect,
      )
      .testTag("download_item_card_${task.id}"),
    shape = MaterialTheme.shapes.medium,
    color = containerColor,
    tonalElevation = if (isSelected) 3.dp else 1.dp,
    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
              if (isSelected) MaterialTheme.colorScheme.primary
              else categoryVisual.accentColor.copy(alpha = 0.14f)
            ),
          contentAlignment = Alignment.Center,
        ) {
          if (isSelected) {
            Icon(
              imageVector = Icons.Rounded.CheckCircle,
              contentDescription = stringResource(R.string.action_select),
              tint = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.size(24.dp),
            )
          } else {
            Icon(
              imageVector = categoryVisual.icon,
              contentDescription = stringResource(categoryVisual.labelRes),
              tint = categoryVisual.accentColor,
              modifier = Modifier.size(24.dp),
            )
          }
        }

        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = task.fileName,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(2.dp))
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = extractHost(task.url),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            Text(
              text = "•",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = stringResource(categoryVisual.labelRes),
              style = MaterialTheme.typography.labelSmall,
              color = categoryVisual.accentColor,
            )
          }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          when (task.status) {
            DownloadStatus.QUEUED,
            DownloadStatus.CONNECTING,
            DownloadStatus.DOWNLOADING,
            DownloadStatus.RETRYING -> {
              FilledTonalIconButton(
                onClick = onPause,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("pause_button_${task.id}"),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                  containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                  contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Pause,
                  contentDescription = stringResource(R.string.action_pause),
                )
              }
            }

            DownloadStatus.PAUSED -> {
              FilledTonalIconButton(
                onClick = onResume,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("resume_button_${task.id}"),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                  containerColor = MaterialTheme.colorScheme.primaryContainer,
                  contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
              ) {
                Icon(
                  imageVector = Icons.Rounded.PlayArrow,
                  contentDescription = stringResource(R.string.action_resume),
                )
              }
            }

            DownloadStatus.FAILED -> {
              FilledTonalIconButton(
                onClick = onRetry,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("retry_button_${task.id}"),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                  containerColor = MaterialTheme.colorScheme.errorContainer,
                  contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Refresh,
                  contentDescription = stringResource(R.string.action_retry),
                )
              }
            }

            DownloadStatus.COMPLETED -> {
              FilledTonalIconButton(
                onClick = onOpen,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("open_button_${task.id}"),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                  containerColor = MaterialTheme.colorScheme.primaryContainer,
                  contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                  contentDescription = stringResource(R.string.action_open),
                )
              }
            }

            DownloadStatus.SAVING -> Unit
          }

          Box {
            IconButton(
              onClick = { menuExpanded = true },
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("item_menu_button_${task.id}"),
            ) {
              Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = stringResource(R.string.action_delete_item),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            DropdownMenu(
              expanded = menuExpanded,
              onDismissRequest = { menuExpanded = false },
            ) {
              if (task.status == DownloadStatus.COMPLETED && !task.mediaStoreUri.isNullOrBlank()) {
                DropdownMenuItem(
                  text = { Text(stringResource(R.string.action_open)) },
                  leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                  onClick = {
                    menuExpanded = false
                    onOpen()
                  },
                )
                DropdownMenuItem(
                  text = { Text(stringResource(R.string.action_share)) },
                  leadingIcon = { Icon(Icons.Rounded.Share, null) },
                  onClick = {
                    menuExpanded = false
                    onShare()
                  },
                )
              }
              DropdownMenuItem(
                text = { Text(stringResource(R.string.action_copy_url)) },
                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                onClick = {
                  menuExpanded = false
                  onCopyUrl()
                },
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.action_delete_item)) },
                leadingIcon = {
                  Icon(
                    Icons.Rounded.DeleteOutline,
                    null,
                    tint = MaterialTheme.colorScheme.error,
                  )
                },
                onClick = {
                  menuExpanded = false
                  onDelete()
                },
              )
            }
          }
        }
      }

      val canWatch = task.category == DownloadCategory.VIDEO &&
        task.status != DownloadStatus.COMPLETED && task.status != DownloadStatus.SAVING &&
        task.totalBytes > 0L && task.downloadedBytes > 0L && task.tempFilePath.isNotBlank()
      if (canWatch && !inSelectionMode) {
        val context = LocalContext.current
        FilledTonalButton(
          onClick = {
            context.startActivity(PlayerActivity.intent(context, task.tempFilePath, task.totalBytes))
          },
          modifier = Modifier.testTag("watch_button_${task.id}"),
        ) {
          Icon(Icons.Rounded.PlayArrow, contentDescription = null)
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.action_watch))
        }
      }

      if (task.status != DownloadStatus.COMPLETED) {
        val isIndeterminate = (task.status == DownloadStatus.CONNECTING ||
          task.status == DownloadStatus.QUEUED ||
          task.status == DownloadStatus.SAVING ||
          (task.status == DownloadStatus.DOWNLOADING && task.totalBytes <= 0L))

        if (isIndeterminate) {
          LinearProgressIndicator(
            modifier = Modifier
              .fillMaxWidth()
              .height(6.dp)
              .clip(CircleShape),
            color = if (task.status == DownloadStatus.RETRYING) {
              MaterialTheme.colorScheme.tertiary
            } else {
              MaterialTheme.colorScheme.primary
            },
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
          )
        } else {
          LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
              .fillMaxWidth()
              .height(6.dp)
              .clip(CircleShape),
            color = when (task.status) {
              DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
              DownloadStatus.PAUSED -> MaterialTheme.colorScheme.tertiary
              else -> MaterialTheme.colorScheme.primary
            },
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        StatusPill(task = task)

        val sizeText = when {
          task.status == DownloadStatus.COMPLETED -> Formatters.formatBytes(
            if (task.totalBytes > 0L) task.totalBytes else task.downloadedBytes
          )
          task.totalBytes > 0L -> "${Formatters.formatBytes(task.downloadedBytes)} / ${Formatters.formatBytes(task.totalBytes)} (${task.progressPercent}%)"
          task.downloadedBytes > 0L -> Formatters.formatBytes(task.downloadedBytes)
          else -> stringResource(R.string.size_unknown)
        }

        Text(
          text = sizeText,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      if (task.status == DownloadStatus.DOWNLOADING) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = Formatters.formatSpeed(task.speedBytesPerSec),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
          )

          val etaSec = task.etaSeconds
          val etaText = if (etaSec != null) {
            stringResource(R.string.eta_remaining, Formatters.formatDuration(etaSec, isIndonesian))
          } else {
            stringResource(R.string.eta_unknown)
          }
          Text(
            text = etaText,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (task.status == DownloadStatus.FAILED && !task.errorMessage.isNullOrBlank()) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(15.dp),
          )
          Text(
            text = if (task.errorMessage == HttpDownloadEngine.ERROR_WEB_PAGE) {
              stringResource(R.string.error_web_page)
            } else {
              task.errorMessage
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun StatusPill(task: DownloadTask) {
  val (label, bgColor, fgColor) = when (task.status) {
    DownloadStatus.QUEUED -> Triple(
      stringResource(R.string.status_queued),
      MaterialTheme.colorScheme.surfaceVariant,
      MaterialTheme.colorScheme.onSurfaceVariant,
    )
    DownloadStatus.CONNECTING -> Triple(
      stringResource(R.string.status_connecting),
      MaterialTheme.colorScheme.secondaryContainer,
      MaterialTheme.colorScheme.onSecondaryContainer,
    )
    DownloadStatus.DOWNLOADING -> Triple(
      stringResource(R.string.status_downloading),
      MaterialTheme.colorScheme.primaryContainer,
      MaterialTheme.colorScheme.onPrimaryContainer,
    )
    DownloadStatus.PAUSED -> Triple(
      stringResource(R.string.status_paused),
      MaterialTheme.colorScheme.tertiaryContainer,
      MaterialTheme.colorScheme.onTertiaryContainer,
    )
    DownloadStatus.RETRYING -> Triple(
      stringResource(R.string.status_retrying, task.retryCount, task.maxRetries),
      MaterialTheme.colorScheme.tertiaryContainer,
      MaterialTheme.colorScheme.onTertiaryContainer,
    )
    DownloadStatus.SAVING -> Triple(
      stringResource(R.string.status_saving),
      MaterialTheme.colorScheme.primaryContainer,
      MaterialTheme.colorScheme.onPrimaryContainer,
    )
    DownloadStatus.COMPLETED -> Triple(
      stringResource(R.string.status_completed),
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
      MaterialTheme.colorScheme.primary,
    )
    DownloadStatus.FAILED -> Triple(
      stringResource(R.string.status_failed),
      MaterialTheme.colorScheme.errorContainer,
      MaterialTheme.colorScheme.onErrorContainer,
    )
  }

  Row(
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Surface(
      shape = RoundedCornerShape(8.dp),
      color = bgColor,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = fgColor,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
      )
    }

    if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.PAUSED) {
      val rangeText = if (task.supportsRange) {
        stringResource(R.string.range_supported)
      } else {
        stringResource(R.string.range_unsupported)
      }
      Text(
        text = rangeText,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

private fun extractHost(url: String): String =
  runCatching { URI(url).host?.removePrefix("www.") ?: url }.getOrDefault(url)
