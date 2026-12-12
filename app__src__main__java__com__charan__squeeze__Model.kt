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
    val width: Int = 0,          // photos/videos, 0 = unknown
    val height: Int = 0,
    val durationMs: Long = 0,    // videos, 0 = unknown
    val jpegQuality: Int = 0,    // JPEG photos, 0 = unknown
) {
    val file: File get() = File(path)
    val isVideo get() = category == Category.VIDEOS

    /**
     * Realistic expected saving. Photos are judged by how many bytes each pixel already uses,
     * so pictures that are already compressed (WhatsApp, downloads, screenshots saved as JPEG)
     * correctly show ~0 instead of a hopeful 40%.
     */
    val estimatedSaving: Long
        get() {
            val ext = name.substringAfterLast('.', "").lowercase()
            val px = width.toLong() * height
            val est = when (category) {
                Category.PHOTOS -> when {
                    ext == "png" -> size * 0.20
                    jpegQuality > 0 -> size * JpegInfo.expectedSaving(jpegQuality, 88)
                    px > 0 -> size - px * JPEG_BYTES_PER_PIXEL
                    else -> size * 0.15
                }
                Category.VIDEOS -> {
                    val mbps = if (durationMs > 0) size * 8.0 / (durationMs / 1000.0) / 1_000_000 else 10.0
                    if (mbps < 3.0) 0.0 else size * 0.40
                }
                Category.PDFS -> size * 0.20
                Category.DOCS -> size * 0.05
                Category.OTHER -> size * 0.10
            }
            // Anything under ~12% is skipped by the engine anyway ("already optimised").
            if (est < size * 0.12) return 0
            return minOf(est, size * 0.60).toLong()
        }

    val alreadyOptimised: Boolean get() = estimatedSaving == 0L

    companion object {
        /** Fallback when the quality can't be read: quality 88 is roughly 0.22 bytes per pixel. */
        const val JPEG_BYTES_PER_PIXEL = 0.22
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
    /** Why files were not shrunk, most common first, e.g. "Already optimised" to 12. */
    val reasons: List<Pair<String, Int>> = emptyList(),
)

/** Turns the engine's short notes into words a person understands. */
fun friendlyReason(note: String): String = when {
    note.startsWith("already optimised") || note == "no real gain" -> "Already optimised – shrinking further would lose quality"
    note.contains("strict") -> "Kept as-is in Strict (lossless) mode"
    note == "app folder" -> "Inside an app's private folder"
    note == "already small" -> "Video is already well compressed"
    note.startsWith("already HEVC") -> "Video is already in a modern format (HEVC/AV1)"
    note.startsWith("no HEVC") -> "This phone has no HEVC video encoder"
    note == "name clash" -> "A file with the new name already exists"
    note == "missing" -> "File no longer exists"
    note == "unreadable" -> "File could not be read"
    note == "too large" -> "Too large to process on this phone"
    note.contains("FileNotFound") || note.contains("Security") || note.contains("permission", true) ->
        "No permission to change this folder – allow All files access"
    note.isBlank() -> "Skipped"
    else -> "Error: $note"
}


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
