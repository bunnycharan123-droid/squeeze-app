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
    val estimatedSaving: Long get() = saving(Quality.VISUAL)

    fun saving(level: Quality, heic: Boolean = false): Long {
            val ext = name.substringAfterLast('.', "").lowercase()
            val px = width.toLong() * height
            val est = when (category) {
                Category.PHOTOS -> {
                    // Resizing very large photos (Balanced / Max) shrinks them by the area ratio first.
                    val side = maxOf(width, height)
                    val area = if (level.maxPhotoSide in 1 until side) (level.maxPhotoSide.toDouble() / side).let { it * it } else 1.0
                    when {
                        level == Quality.STRICT -> if (ext == "png") size * 0.20 else 0.0
                        ext == "png" -> if (level.pngLossyQuality > 0) size * (1 - 0.35 * area) else size * 0.20
                        // HEIC keeps the same look in roughly half the bytes of JPEG, even for already-small photos.
                        heic -> size * (1 - HEIC_RATIO * area * (if (jpegQuality > 0) (1 - JpegInfo.expectedSaving(jpegQuality, level.estQuality)) else 0.8))
                        jpegQuality > 0 -> size * (1 - (1 - JpegInfo.expectedSaving(jpegQuality, level.estQuality)) * area)
                        px > 0 -> size - px * area * JPEG_BYTES_PER_PIXEL * level.estQuality / 88.0
                        else -> size * 0.15
                    }
                }
                Category.VIDEOS -> {
                    val mbps = if (durationMs > 0) size * 8.0 / (durationMs / 1000.0) / 1_000_000 else 10.0
                    when {
                        level == Quality.STRICT -> 0.0
                        mbps < 3.0 && level == Quality.VISUAL -> 0.0
                        else -> size * (1 - level.videoFactor * 1.1).coerceIn(0.0, 0.8)
                    }
                }
                Category.PDFS -> if (level == Quality.STRICT) size * 0.05 else size * (1 - level.pdfQuality * 1.0) 
                Category.DOCS -> size * 0.05
                Category.OTHER -> size * 0.10
            }
            // Anything under ~10% is skipped by the engine anyway ("already optimised").
            if (est < size * 0.10) return 0L
            return minOf(est, size * 0.85).toLong()
    }

    fun alreadyOptimised(level: Quality): Boolean = saving(level) == 0L

    companion object {
        /** Fallback when the quality can't be read: quality 88 is roughly 0.22 bytes per pixel. */
        const val JPEG_BYTES_PER_PIXEL = 0.22
        /** HEIC size relative to a JPEG of the same look. */
        const val HEIC_RATIO = 0.55
    }
}

/**
 * How hard to squeeze. Every level keeps the original in the backup until you delete it.
 *  - STRICT   : nothing re-encoded, every pixel and byte kept.
 *  - VISUAL   : "Smart" – each photo gets its own quality, checked by a perceptual score so it looks the same.
 *  - BALANCED : a small, hard-to-notice loss for much bigger savings; very large photos/videos are resized.
 *  - MAX      : biggest savings, loss visible when zoomed in; good for WhatsApp forwards and old videos.
 */
enum class Quality(
    val title: String,
    val tagline: String,
    val description: String,
    val ssim: Double,            // perceptual score each photo must keep (1.0 = identical)
    val qMin: Int,               // lowest JPEG quality allowed
    val qMax: Int,               // highest JPEG quality tried
    val estQuality: Int,         // typical quality chosen – used only for the on-screen estimate
    val maxPhotoSide: Int,       // 0 = never resize photos
    val videoFactor: Double,     // share of the original bitrate kept (HEVC needs ~half of H.264)
    val videoMaxShort: Int,      // 0 = keep resolution, else shorter side in px (1080 = Full HD)
    val pdfQuality: Float,
    val pdfMaxSide: Int,
    val pngLossyQuality: Int,    // 0 = PNG stays lossless WebP
) {
    STRICT(
        "Lossless", "Every pixel kept",
        "Nothing is re-encoded. Only PNGs, Office files and zips shrink, so savings are small.",
        1.0, 0, 0, 0, 0, 0.0, 0, 0f, 0, 0,
    ),
    VISUAL(
        "Smart", "Looks identical",
        "Each photo gets its own quality, checked on its most detailed areas, so it looks the same as before.",
        0.985, 70, 92, 84, 0, 0.55, 0, 0.80f, 2600, 0,
    ),
    BALANCED(
        "Balanced", "Tiny loss, much smaller",
        "Hard-to-notice loss. Photos above 4000 px and 4K videos are reduced to Full HD sizes.",
        0.972, 60, 88, 74, 4000, 0.42, 1080, 0.70f, 1800, 90,
    ),
    MAX(
        "Max saving", "Visible on zoom",
        "Biggest savings. Photos become 2560 px, videos 720p. Best for forwards, memes and old clips.",
        0.950, 50, 84, 64, 2560, 0.30, 720, 0.55f, 1400, 80,
    ),
}

data class Settings(
    val quality: Quality = Quality.VISUAL,
    val fast: Boolean = false,
    val keepBackup: Boolean = true,
    /** Save photos as HEIC (same picture, about half the size of JPEG). */
    val heic: Boolean = false,
    /** Squeeze new camera and WhatsApp media overnight while charging. */
    val auto: Boolean = false,
)

/** Settings are stored in one place so the app and the overnight job read the same values. */
fun readSettings(prefs: android.content.SharedPreferences) = Settings(
    quality = prefs.getString("level", null)?.let { n -> Quality.entries.firstOrNull { it.name == n } }
        ?: if (prefs.getBoolean("strict", false)) Quality.STRICT else Quality.VISUAL,
    fast = prefs.getBoolean("fast", false),
    keepBackup = prefs.getBoolean("backup", true),
    heic = prefs.getBoolean("heic", false),
    auto = prefs.getBoolean("auto", false),
)

fun writeSettings(prefs: android.content.SharedPreferences, s: Settings) {
    prefs.edit()
        .putBoolean("strict", s.quality == Quality.STRICT)
        .putString("level", s.quality.name)
        .putBoolean("fast", s.fast)
        .putBoolean("backup", s.keepBackup)
        .putBoolean("heic", s.heic)
        .putBoolean("auto", s.auto)
        .apply()
}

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
    "jpg", "jpeg", "png", "heic", "heif", "webp" -> Category.PHOTOS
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
