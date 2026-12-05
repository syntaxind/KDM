package com.example.download

import java.io.File
import java.io.IOException

/** One byte range of a file; [end] is inclusive and [done] counts bytes already written. */
data class Segment(val start: Long, val end: Long, val done: Long) {
  val length: Long get() = end - start + 1
}

data class SegmentPlan(val total: Long, val validator: String, val segments: List<Segment>) {
  val downloaded: Long get() = segments.sumOf { it.done }
}

/**
 * Progress of a multi-connection download, kept next to the staging file. The staging file
 * is preallocated to the full size, so its length says nothing while a plan exists.
 */
object SegmentStore {

  private fun planFile(staging: File) = File(staging.path + ".parts")

  fun exists(staging: File): Boolean = planFile(staging).exists()

  fun load(staging: File): SegmentPlan? = runCatching {
    val lines = planFile(staging).readLines()
    val total = lines[0].toLong()
    val segments = lines.drop(2).map { line ->
      val (start, end, done) = line.split(' ').map(String::toLong)
      Segment(start, end, done)
    }
    // Segments must cover the whole file without gaps.
    var next = 0L
    segments.forEach {
      require(it.start == next && it.done in 0..it.length)
      next = it.end + 1
    }
    require(next == total && staging.length() == total)
    SegmentPlan(total, lines[1], segments)
  }.getOrNull()

  /** Written to a temporary file first so a killed process never leaves half a plan. */
  fun save(staging: File, plan: SegmentPlan) {
    val temp = File(staging.path + ".parts.tmp")
    temp.writeText(
      buildString {
        appendLine(plan.total)
        appendLine(plan.validator)
        plan.segments.forEach { appendLine("${it.start} ${it.end} ${it.done}") }
      }
    )
    if (!temp.renameTo(planFile(staging))) throw IOException("Cannot save download progress")
  }

  fun downloadedBytes(staging: File): Long = when {
    exists(staging) -> load(staging)?.downloaded ?: 0L
    staging.exists() -> staging.length()
    else -> 0L
  }

  /** Marks a finished download: from now on the staging file is a normal complete file. */
  fun finish(staging: File) {
    planFile(staging).delete()
  }

  /** Removes the data first: a full-size file without its plan would look complete. */
  fun delete(staging: File) {
    if (staging.exists() && !staging.delete()) throw IOException("Cannot delete partial file")
    planFile(staging).delete()
    File(staging.path + ".parts.tmp").delete()
  }
}
