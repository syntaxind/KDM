package com.example.ui.components

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R
import com.example.model.DownloadCategory

data class CategoryVisual(
  @StringRes val labelRes: Int,
  val icon: ImageVector,
  val accentColor: Color,
)

fun DownloadCategory.visual(): CategoryVisual =
  when (this) {
    DownloadCategory.VIDEO -> CategoryVisual(R.string.category_video, Icons.Rounded.Videocam, Color(0xFFE11D48))
    DownloadCategory.MUSIC -> CategoryVisual(R.string.category_music, Icons.Rounded.MusicNote, Color(0xFF9333EA))
    DownloadCategory.DOCUMENTS -> CategoryVisual(R.string.category_documents, Icons.Rounded.Description, Color(0xFF2563EB))
    DownloadCategory.IMAGES -> CategoryVisual(R.string.category_images, Icons.Rounded.Image, Color(0xFF0D9488))
    DownloadCategory.APK -> CategoryVisual(R.string.category_apk, Icons.Rounded.Android, Color(0xFF16A34A))
    DownloadCategory.ARCHIVE -> CategoryVisual(R.string.category_archive, Icons.Rounded.FolderZip, Color(0xFFD97706))
    DownloadCategory.OTHER -> CategoryVisual(R.string.category_other, Icons.Rounded.InsertDriveFile, Color(0xFF475569))
  }
