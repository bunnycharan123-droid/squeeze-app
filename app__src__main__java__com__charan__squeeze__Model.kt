package com.charan.squeeze

import android.net.Uri
import java.io.File

enum class Category(val title: String, val subtitle: String) {
    PHOTOS("Photos", "JPEG · PNG"),
    VIDEOS("Videos", "MP4 · MOV → HEVC"),
    PDFS("PDFs", "Scans & documents"),
    DOCS("Office files", "Word · Excel · PPT"),
    OTHER("Other files", "Zipped losslessly"),
}

data class MediaFile(
    val path: String,
    val name: String,
    val size: Long,
    val modified: Long,          // epoch millis
    val category: Category,
    val uri: Uri? = null,        // MediaStore uri, used for thumbnails
) {
    val file: File get() = File(path)
    val isVideo get() = category == Category.VIDEOS

    /** Rough expected saving, shown as "~" in the UI. */
    val estimatedSaving: Long
        get() {
            val ext = name.substringAfterLast('.', "").lowercase()
            val ratio = when (category) {
                Category.PHOTOS -> if (ext == "png") 0.25 else 0.40
                Category.VIDEOS -> 0.45
                Category.PDFS -> 0.30
                Category.DOCS -> 0.08
                Category.OTHER -> 0.15
            }
            return (size * ratio).toLong()
        }
}

enum class Quality { VISUAL, STRICT }

data class Settings(
    val quality: Quality = Quality.VISUAL,
    val fast: Boolean = false,
    val keepBackup: Boolean = true,
)

data class Outcome(val saved: Long, val note: String, val before: String? = null, val after: String? = null)

data class LogLine(val name: String, val saved: Long, val note: String)

/** A compressed file whose original is still in the backup folder – used for before/after compare. */
data class ComparePair(
    val name: String,
    val before: String,
    val after: String,
    val saved: Long,
    val category: Category = categoryForName(name),
    val beforeSize: Long = 0,
    val afterSize: Long = 0,
    /** When the file was squeezed (ms since epoch). */
    val modified: Long = 0,
)

data class Progress(
    val total: Int,
    val done: Int = 0,
    val saved: Long = 0,
    val current: List<String> = emptyList(),
    val lines: List<LogLine> = emptyList(),
    val startedAt: Long,
    val stopping: Boolean = false,
)

data class RunResult(
    val saved: Long,
    val compressed: Int,
    val skipped: Int,
    val millis: Long,
    val stopped: Boolean,
    val compare: List<ComparePair> = emptyList(),
    val beforeBytes: Long = 0,
)

fun categoryForName(name: String): Category = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg", "png" -> Category.PHOTOS
    "mp4", "mov", "3gp", "m4v", "mkv", "webm" -> Category.VIDEOS
    "pdf" -> Category.PDFS
    "docx", "xlsx", "pptx" -> Category.DOCS
    else -> Category.OTHER
}

fun formatSize(bytes: Long): String {
    val b = bytes.toDouble()
    val mb = 1024.0 * 1024.0
    return when {
        b >= 1024 * mb -> String.format("%.2f GB", b / (1024 * mb))
        b >= 100 * mb -> String.format("%.0f MB", b / mb)
        b >= mb -> String.format("%.1f MB", b / mb)
        b >= 1024 -> String.format("%.0f KB", b / 1024)
        else -> "$bytes B"
    }
}

fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return if (s < 60) "${s}s" else "${s / 60}m ${s % 60}s"
}
