package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.example.download.GrowingFile
import com.example.download.PlaybackPriority
import java.io.File
import java.io.InterruptedIOException

/** Plays a video while it is still downloading. */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

  private var player: ExoPlayer? = null
  private var source: GrowingFile? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val staging = File(intent.getStringExtra(EXTRA_PATH).orEmpty())
    val total = intent.getLongExtra(EXTRA_TOTAL, -1L)
    val growing = runCatching { GrowingFile(staging) }.getOrNull()
    if (growing == null || total <= 0L) {
      growing?.close()
      Toast.makeText(this, R.string.player_error, Toast.LENGTH_LONG).show()
      finish()
      return
    }
    source = growing

    val factory = DataSource.Factory { GrowingDataSource(growing, staging, total) }
    val exo = ExoPlayer.Builder(this).build()
    exo.addListener(object : Player.Listener {
      override fun onPlayerError(error: PlaybackException) {
        Toast.makeText(this@PlayerActivity, R.string.player_error, Toast.LENGTH_LONG).show()
      }
    })
    exo.setMediaSource(
      ProgressiveMediaSource.Factory(factory)
        .createMediaSource(MediaItem.fromUri(Uri.fromFile(staging)))
    )
    val view = PlayerView(this).apply {
      player = exo
      keepScreenOn = true
      setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
    }
    setContentView(view)
    exo.prepare()
    exo.playWhenReady = true
    player = exo
  }

  override fun onStop() {
    player?.pause()
    super.onStop()
  }

  override fun onDestroy() {
    player?.release()
    source?.close()
    super.onDestroy()
  }

  private class GrowingDataSource(
    private val file: GrowingFile,
    private val staging: File,
    private val total: Long,
  ) : BaseDataSource(false) {

    private var position = 0L
    private var uri: Uri? = null

    override fun open(dataSpec: DataSpec): Long {
      uri = dataSpec.uri
      position = dataSpec.position
      PlaybackPriority.set(staging, position)
      transferInitializing(dataSpec)
      transferStarted(dataSpec)
      return total - position
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
      if (length == 0) return 0
      if (position >= total) return C.RESULT_END_OF_INPUT
      var available = file.availableFrom(position)
      while (available <= 0L) {
        PlaybackPriority.set(staging, position)
        try {
          Thread.sleep(200)
        } catch (e: InterruptedException) {
          Thread.currentThread().interrupt()
          throw InterruptedIOException()
        }
        available = file.availableFrom(position)
      }
      val read = file.read(position, buffer, offset, minOf(length.toLong(), available).toInt())
      if (read <= 0) return C.RESULT_END_OF_INPUT
      position += read
      bytesTransferred(read)
      return read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
      if (uri != null) {
        uri = null
        transferEnded()
      }
    }
  }

  companion object {
    private const val EXTRA_PATH = "path"
    private const val EXTRA_TOTAL = "total"

    fun intent(context: Context, path: String, total: Long): Intent =
      Intent(context, PlayerActivity::class.java)
        .putExtra(EXTRA_PATH, path)
        .putExtra(EXTRA_TOTAL, total)
  }
}
