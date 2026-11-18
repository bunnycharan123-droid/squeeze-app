package com.charan.squeeze

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.ArrayDeque
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.max

enum class Category(val label: String) {
    PHOTO("Photos"), VIDEO("Videos"), OFFICE("Office documents"), ARCHIVE("Other files (zip)")
}

data class Candidate(val file: File, val category: Category)

data class Options(
    val photos: Boolean,
    val videos: Boolean,
    val office: Boolean,
    val archive: Boolean,
    val strictLossless: Boolean,
    val keepBackup: Boolean,
)

/**
 * The compression engine. Every method except [runVideoTransformer]'s inner block
 * runs on a background thread.
 *
 * Engines used (all open source, all on-device, no internet):
 *  - Photos  JPEG -> JPEG q88 via libjpeg-turbo (Android's built-in encoder), EXIF kept
 *            PNG  -> lossless WebP via libwebp (pixel-identical)
 *  - Videos  H.264 -> H.265/HEVC via Media3 Transformer + phone's hardware encoder
 *  - Office  .docx/.xlsx/.pptx re-packed with maximum Deflate (bit-exact contents)
 *  - Other   zipped with maximum Deflate (bit-exact, must unzip to open)
 */
class Engine(
    private val context: Context,
    private val opts: Options,
    private val log: (String) -> Unit,
) {
    @Volatile var cancelled = false

    private val root: File = Environment.getExternalStorageDirectory()
    private val main = Handler(Looper.getMainLooper())
    private val registryFile = File(context.filesDir, "done.txt")
    private val registry = HashSet<String>()

    init {
        if (registryFile.exists()) registry.addAll(registryFile.readLines())
    }

    companion object {
        const val BACKUP_DIR_NAME = "Squeeze Backup"
        const val TMP_PREFIX = ".sqz_"

        val PHOTO_EXT = setOf("jpg", "jpeg", "png")
        val VIDEO_EXT = setOf("mp4", "mov", "3gp", "m4v", "mkv", "webm")
        val OFFICE_EXT = setOf("docx", "xlsx", "pptx")

        // Already-compressed or system-sensitive formats: zipping them gains nothing or breaks them
        val NO_ARCHIVE_EXT = setOf(
            "zip", "rar", "7z", "gz", "xz", "bz2", "zst", "tgz", "apk", "apks", "xapk", "obb",
            "jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "avif",
            "mp4", "mov", "mkv", "webm", "3gp", "m4v", "mp3", "m4a", "aac", "ogg", "opus", "flac", "amr",
            "docx", "xlsx", "pptx", "odt", "ods", "odp", "epub", "jar", "db", "crypt14", "crypt15", "nomedia",
        )

        private const val MB = 1024L * 1024L

        fun backupRoot(): File = File(Environment.getExternalStorageDirectory(), BACKUP_DIR_NAME)

        fun dirSize(dir: File): Long {
            if (!dir.exists()) return 0
            var total = 0L
            val stack = ArrayDeque<File>().apply { add(dir) }
            while (stack.isNotEmpty()) {
                val d = stack.removeLast()
                d.listFiles()?.forEach { if (it.isDirectory) stack.add(it) else total += it.length() }
            }
            return total
        }

        fun formatSize(bytes: Long): String {
            val b = bytes.toDouble()
            return when {
                b >= 1024.0 * MB -> String.format("%.2f GB", b / (1024.0 * MB))
                b >= MB -> String.format("%.1f MB", b / MB)
                b >= 1024 -> String.format("%.0f KB", b / 1024)
                else -> "$bytes B"
            }
        }
    }

    // ------------------------------------------------------------------ scanning

    fun scan(): List<Candidate> {
        val out = ArrayList<Candidate>()
        val backup = backupRoot().absolutePath
        val stack = ArrayDeque<File>().apply { add(root) }
        while (stack.isNotEmpty() && !cancelled) {
            val dir = stack.removeLast()
            val children = dir.listFiles() ?: continue
            for (f in children) {
                val path = f.absolutePath
                if (f.isDirectory) {
                    if (f.name.startsWith(".")) continue
                    if (path == backup) continue
                    if (path.startsWith("${root.absolutePath}/Android/data")) continue
                    if (path.startsWith("${root.absolutePath}/Android/obb")) continue
                    stack.add(f)
                    continue
                }
                if (f.name.startsWith(TMP_PREFIX)) { f.delete(); continue } // leftover from a stopped run
                if (f.name.startsWith(".")) continue
                if (registry.contains(key(f))) continue
                categorize(f)?.let { out.add(Candidate(f, it)) }
            }
        }
        return out
    }

    private fun categorize(f: File): Category? {
        val ext = f.extension.lowercase()
        val size = f.length()
        val inAppFolder = isInAppFolder(f)
        return when {
            ext in PHOTO_EXT -> if (opts.photos && size >= 300 * 1024) Category.PHOTO else null
            ext in VIDEO_EXT -> if (opts.videos && size >= 5 * MB) Category.VIDEO else null
            ext in OFFICE_EXT -> if (opts.office && size >= 200 * 1024) Category.OFFICE else null
            opts.archive && !inAppFolder && ext !in NO_ARCHIVE_EXT && size >= 1 * MB -> Category.ARCHIVE
            else -> null
        }
    }

    /** Files under Android/ (e.g. WhatsApp media) must keep their exact names. */
    private fun isInAppFolder(f: File) = f.absolutePath.startsWith("${root.absolutePath}/Android/")

    private fun key(f: File) = "${f.absolutePath}|${f.length()}"

    private fun remember(f: File) {
        val k = key(f)
        if (registry.add(k)) registryFile.appendText(k + "\n")
    }

    // ------------------------------------------------------------------ main loop

    /** Returns total bytes saved. */
    fun run(items: List<Candidate>, progress: (done: Int, total: Int, saved: Long, current: String) -> Unit): Long {
        File(backupRoot(), ".nomedia").let { if (opts.keepBackup && !it.exists()) { it.parentFile?.mkdirs(); it.createNewFile() } }
        var saved = 0L
        items.forEachIndexed { i, c ->
            if (cancelled) return saved
            progress(i, items.size, saved, c.file.name)
            if (!c.file.exists()) return@forEachIndexed
            val s = try {
                when (c.category) {
                    Category.PHOTO -> photo(c.file)
                    Category.VIDEO -> video(c.file)
                    Category.OFFICE -> office(c.file)
                    Category.ARCHIVE -> archive(c.file)
                }
            } catch (oom: OutOfMemoryError) {
                log("Skipped (too large to open): ${c.file.name}"); 0L
            } catch (e: Exception) {
                log("Skipped ${c.file.name}: ${e.message}"); 0L
            }
            if (s > 0) {
                saved += s
                log("✓ ${c.file.name}  −${formatSize(s)}")
            } else if (c.file.exists()) {
                remember(c.file) // don't try this file again next time
            }
        }
        progress(items.size, items.size, saved, "")
        return saved
    }

    // ------------------------------------------------------------------ photos

    private fun photo(src: File): Long {
        val isPng = src.extension.equals("png", ignoreCase = true)
        if (!isPng && opts.strictLossless) return 0          // JPEG can't be re-encoded bit-exactly
        if (isPng && isInAppFolder(src)) return 0            // can't rename .png -> .webp there

        val bmp = BitmapFactory.decodeFile(src.absolutePath) ?: return 0
        val outName = if (isPng) src.nameWithoutExtension + ".webp" else src.name
        val dest = File(src.parentFile, outName)
        if (dest != src && dest.exists()) { bmp.recycle(); return 0 }
        val tmp = File(src.parentFile, TMP_PREFIX + outName)
        try {
            FileOutputStream(tmp).use { out ->
                if (isPng) bmp.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, out)
                else bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
        } finally {
            bmp.recycle()
        }
        if (!isPng) copyExif(src, tmp)
        return finish(src, tmp, dest, if (isPng) 0.95 else 0.90)
    }

    @Suppress("DEPRECATION")
    private fun copyExif(from: File, to: File) {
        try {
            val a = ExifInterface(from.absolutePath)
            val b = ExifInterface(to.absolutePath)
            val tags = arrayOf(
                ExifInterface.TAG_ORIENTATION, ExifInterface.TAG_DATETIME,
                ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
                ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
                ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
                ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
                ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
                ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
                ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
                ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
                ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_EXPOSURE_TIME,
                ExifInterface.TAG_ISO_SPEED_RATINGS, ExifInterface.TAG_FOCAL_LENGTH,
                ExifInterface.TAG_FLASH, ExifInterface.TAG_WHITE_BALANCE,
            )
            for (t in tags) a.getAttribute(t)?.let { b.setAttribute(t, it) }
            b.saveAttributes()
        } catch (_: Exception) { /* metadata is best-effort */ }
    }

    // ------------------------------------------------------------------ videos

    private val hevcEncoder: Boolean by lazy {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, true) }
        }
    }

    private fun video(src: File): Long {
        if (opts.strictLossless) return 0
        if (!hevcEncoder) { log("This phone has no HEVC encoder – videos skipped"); return 0 }
        val isMp4 = src.extension.equals("mp4", true)
        if (!isMp4 && isInAppFolder(src)) return 0

        val codec = videoCodec(src) ?: return 0
        if (codec == MediaFormat.MIMETYPE_VIDEO_HEVC || codec == MediaFormat.MIMETYPE_VIDEO_AV1 ||
            codec == MediaFormat.MIMETYPE_VIDEO_VP9) return 0 // already efficient

        val r = MediaMetadataRetriever()
        val (bitrate, durationMs) = try {
            r.setDataSource(src.absolutePath)
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val br = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
                ?: if (dur > 0) src.length() * 8_000 / dur else 0L
            br to dur
        } finally {
            r.release()
        }
        if (bitrate <= 0 || durationMs <= 0) return 0

        // HEVC needs roughly half the bitrate of H.264 for the same visual quality.
        val target = max(1_500_000L, ((bitrate - 256_000) * 0.55).toLong()).toInt()
        if (target >= bitrate * 0.85) return 0 // already low bitrate – not worth it

        val dest = File(src.parentFile, src.nameWithoutExtension + ".mp4")
        if (dest != src && dest.exists()) return 0
        val tmp = File(src.parentFile, TMP_PREFIX + src.nameWithoutExtension + ".mp4")
        val ok = runVideoTransformer(src, tmp, target)
        if (!ok) { tmp.delete(); return 0 }
        return finish(src, tmp, dest, 0.85)
    }

    private fun videoCodec(src: File): String? {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(src.absolutePath)
            for (i in 0 until ex.trackCount) {
                val mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) return mime
            }
            return null
        } catch (_: Exception) {
            return null
        } finally {
            ex.release()
        }
    }

    /** Media3 Transformer must run on the main thread; we block this worker until it finishes. */
    @OptIn(markerClass = [UnstableApi::class])
    private fun runVideoTransformer(src: File, out: File, bitrate: Int): Boolean {
        val latch = CountDownLatch(1)
        var success = false
        var transformer: Transformer? = null
        main.post {
            try {
                val encoderFactory = DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(
                        VideoEncoderSettings.Builder().setBitrate(bitrate).build()
                    )
                    .setEnableFallback(true)
                    .build()
                val t = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H265)
                    .setEncoderFactory(encoderFactory)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            success = true
                            latch.countDown()
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException,
                        ) {
                            log("Video error (${src.name}): ${exportException.message}")
                            latch.countDown()
                        }
                    })
                    .build()
                transformer = t
                t.start(MediaItem.fromUri(Uri.fromFile(src)), out.absolutePath)
            } catch (e: Exception) {
                log("Video error (${src.name}): ${e.message}")
                latch.countDown()
            }
        }
        while (!latch.await(500, TimeUnit.MILLISECONDS)) {
            if (cancelled) {
                main.post { transformer?.cancel() }
                return false
            }
        }
        return success
    }

    // ------------------------------------------------------------------ office files

    private fun office(src: File): Long {
        val tmp = File(src.parentFile, TMP_PREFIX + src.name)
        try {
            ZipInputStream(BufferedInputStream(FileInputStream(src))).use { zin ->
                ZipOutputStream(BufferedOutputStream(FileOutputStream(tmp))).use { zout ->
                    zout.setLevel(Deflater.BEST_COMPRESSION)
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val e = zin.nextEntry ?: break
                        val ne = ZipEntry(e.name).apply { time = e.time }
                        zout.putNextEntry(ne)
                        if (!e.isDirectory) {
                            while (true) {
                                val n = zin.read(buf)
                                if (n < 0) break
                                zout.write(buf, 0, n)
                            }
                        }
                        zout.closeEntry()
                    }
                }
            }
        } catch (e: Exception) {
            tmp.delete()
            return 0
        }
        return finish(src, tmp, src, 0.97)
    }

    // ------------------------------------------------------------------ other files

    private fun archive(src: File): Long {
        val dest = File(src.parentFile, src.name + ".zip")
        if (dest.exists()) return 0
        val tmp = File(src.parentFile, TMP_PREFIX + src.name + ".zip")
        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(tmp))).use { zout ->
                zout.setLevel(Deflater.BEST_COMPRESSION)
                zout.putNextEntry(ZipEntry(src.name).apply { time = src.lastModified() })
                FileInputStream(src).use { it.copyTo(zout, 64 * 1024) }
                zout.closeEntry()
            }
        } catch (e: Exception) {
            tmp.delete()
            return 0
        }
        return finish(src, tmp, dest, 0.90)
    }

    // ------------------------------------------------------------------ swap in the result

    /**
     * Keeps the new file only if it is at most [maxRatio] of the original size.
     * The original is moved to the backup folder (or deleted if backups are off).
     */
    private fun finish(src: File, tmp: File, dest: File, maxRatio: Double): Long {
        val oldSize = src.length()
        if (!tmp.exists() || tmp.length() == 0L || tmp.length() > oldSize * maxRatio) {
            tmp.delete()
            return 0
        }
        val modified = src.lastModified()
        if (opts.keepBackup) {
            val rel = src.absolutePath.removePrefix(root.absolutePath).trimStart('/')
            val backup = File(backupRoot(), rel)
            backup.parentFile?.mkdirs()
            if (backup.exists()) backup.delete()
            if (!src.renameTo(backup)) {
                src.copyTo(backup, overwrite = true)
                src.delete()
            }
        } else {
            src.delete()
        }
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
        dest.setLastModified(modified)
        remember(dest)
        MediaScannerConnection.scanFile(context, arrayOf(src.absolutePath, dest.absolutePath), null, null)
        return oldSize - dest.length()
    }
}
