package com.example.download

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap

/** Where a player is reading, so the engine can fetch that part first. */
object PlaybackPriority {
  private val positions = ConcurrentHashMap<String, Long>()

  fun set(staging: File, position: Long) {
    positions[staging.path] = position
  }

  fun get(staging: File): Long = positions[staging.path] ?: 0L

  fun clear(staging: File) {
    positions.remove(staging.path)
  }
}

/**
 * Reads a file that is still downloading. The handle stays open for the whole playback, so
 * it keeps working after the finished file is moved out of staging.
 */
class GrowingFile(private val staging: File) : Closeable {

  // RandomAccessFile on purpose: interrupting a FileChannel read would close it for good.
  private val file = RandomAccessFile(staging, "r")
  private var knownFrom = 0L
  private var knownUntil = 0L

  /** Number of downloaded bytes that can be read without a gap, starting at [position]. */
  @Synchronized
  fun availableFrom(position: Long): Long {
    if (position >= knownFrom && position < knownUntil) return knownUntil - position
    val until = if (SegmentStore.exists(staging)) {
      var end = position
      SegmentStore.load(staging)?.segments?.forEach {
        if (end >= it.start && end <= it.end) end = maxOf(end, it.start + it.done)
      }
      end
    } else {
      file.length()
    }
    knownFrom = position
    knownUntil = until
    return (until - position).coerceAtLeast(0L)
  }

  @Synchronized
  fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
    file.seek(position)
    return file.read(buffer, offset, length)
  }

  @Synchronized
  override fun close() {
    file.close()
    PlaybackPriority.clear(staging)
  }
}
