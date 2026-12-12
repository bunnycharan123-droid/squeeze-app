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
import androidx.heifwriter.HeifWriter
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Compression engine. Thread-safe: photos/PDFs/docs may run in parallel;
 * videos run one at a time (hardware encoder).
 *
 * Open-source engines: libjpeg-turbo + libwebp (Android built-in), Google Media3
 * Transformer (H.265/HEVC hardware encode), Apache PDFBox (PDF image recompression),
 * java.util.zip Deflate (Office files / other files).
 */
class Engine(private val context: Context, private val s: Settings) {

    @Volatile var cancelled = false

    private val root: File = Environment.getExternalStorageDirectory()
    private val main = Handler(Looper.getMainLooper())
    private val strict get() = s.quality == Quality.STRICT

    companion object {
        const val TMP = ".sqz_"
        private const val MB = 1024L * 1024L
        @Volatile private var pdfReady = false

        val hevcEncoder: Boolean by lazy {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, true) }
            }
        }
    }

    fun process(src: File): Outcome {
        if (!src.exists()) return Outcome(0, "missing")
        return try {
            when (categoryForName(src.name)) {
                Category.PHOTOS -> photo(src)
                Category.VIDEOS -> video(src)
                Category.PDFS -> pdf(src)
                Category.DOCS -> office(src)
                Category.OTHER -> archive(src)
            }
        } catch (oom: OutOfMemoryError) {
            Outcome(0, "too large")
        } catch (e: SecurityException) {
            Outcome(0, "SecurityException permission")
        } catch (e: java.io.FileNotFoundException) {
            Outcome(0, "FileNotFound permission")
        } catch (e: Exception) {
            Outcome(0, e.javaClass.simpleName)
        }
    }

    private fun skip(src: File, why: String): Outcome {
        if (src.exists()) Registry.remember(context, src)
        return Outcome(0, why)
    }

    private fun inAppFolder(f: File) = f.absolutePath.startsWith("${root.absolutePath}/Android/")

    // ------------------------------------------------------------------ photos

    private fun photo(src: File): Outcome {
        val level = s.quality
        val isPng = src.extension.equals("png", true)
        if (!isPng && strict) return Outcome(0, "JPEG kept (strict mode)")
        if (isPng && inAppFolder(src)) return Outcome(0, "app folder")
        val wantHeic = s.heic && !strict && (!isPng || level.pngLossyQuality > 0)

        val srcQ = if (isPng) 0 else JpegInfo.quality(src.absolutePath)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(src.absolutePath, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        val willResize = !isPng && level.maxPhotoSide in 1 until longest
        // Nothing to gain as JPEG: already at or below the quality this level would pick, and no resize.
        if (!isPng && !wantHeic && !willResize && srcQ in 1..level.qMin + 2) return skip(src, "already optimised (quality $srcQ)")

        val opts = BitmapFactory.Options()
        val pixels = bounds.outWidth.toLong() * bounds.outHeight
        if (s.fast && pixels > 16_000_000L) opts.inSampleSize = 2  // e.g. 50 MP → 12.5 MP
        var bmp = BitmapFactory.decodeFile(src.absolutePath, opts) ?: return skip(src, "unreadable")
        if (willResize || (isPng && level.maxPhotoSide in 1 until maxOf(bmp.width, bmp.height))) {
            val k = level.maxPhotoSide.toFloat() / maxOf(bmp.width, bmp.height)
            if (k < 1f) {
                val scaled = Bitmap.createScaledBitmap(bmp, (bmp.width * k).roundToInt().coerceAtLeast(1), (bmp.height * k).roundToInt().coerceAtLeast(1), true)
                if (scaled != bmp) bmp.recycle()
                bmp = scaled
            }
        }
        val resized = opts.inSampleSize > 1 || bmp.width < bounds.outWidth

        try {
            // ---- HEIC: same look in about half the bytes. Falls back to JPEG if this phone can't.
            if (wantHeic) {
                val r = heic(src, bmp, level)
                if (r != null) return r
            }

            val outName = if (isPng) src.nameWithoutExtension + ".webp" else src.name
            val dest = File(src.parentFile, outName)
            if (dest != src && dest.exists()) return Outcome(0, "name clash")
            val tmp = File(src.parentFile, TMP + outName)
            var note = ""
            if (isPng) {
                FileOutputStream(tmp).use { out ->
                    if (level.pngLossyQuality > 0) bmp.compress(Bitmap.CompressFormat.WEBP_LOSSY, level.pngLossyQuality, out)
                    else bmp.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, if (s.fast) 25 else 75, out)
                }
            } else {
                if (!willResize && srcQ in 1..level.qMin + 2) return skip(src, "already optimised (quality $srcQ)")
                // Never go above the photo's own quality – that only adds bytes.
                val top = if (srcQ > 0 && !resized) minOf(level.qMax, srcQ - 2) else level.qMax
                val r = Perceptual.smallestGoodJpeg(bmp, level.qMin, top, level.ssim, if (s.fast) 3 else 5)
                    ?: return skip(src, "already optimised (quality $srcQ)")
                FileOutputStream(tmp).use { it.write(r.bytes) }
                note = "q${r.quality}"
            }
            if (!isPng) copyExif(src, tmp)
            val out = finish(src, tmp, dest, if (isPng) 0.95 else 0.92)
            return if (out.saved > 0 && note.isNotEmpty()) out.copy(note = note) else out
        } finally {
            bmp.recycle()
        }
    }

    /** Quality used for HEIC at each level (HEVC quality scale), then checked with the perceptual score. */
    private fun heicQuality(level: Quality) = when (level) {
        Quality.VISUAL -> 86
        Quality.BALANCED -> 76
        Quality.MAX -> 64
        Quality.STRICT -> 95
    }

    private fun heic(src: File, bmpIn: Bitmap, level: Quality): Outcome? {
        val dest = File(src.parentFile, src.nameWithoutExtension + ".heic")
        if (dest.exists()) return null
        val tmp = File(src.parentFile, TMP + src.nameWithoutExtension + ".heic")
        // HEIC stores the picture upright, so apply the JPEG's rotation to the pixels.
        val rot = try {
            when (ExifInterface(src.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (_: Exception) { 0 }
        val bmp = if (rot != 0) {
            Bitmap.createBitmap(bmpIn, 0, 0, bmpIn.width, bmpIn.height, android.graphics.Matrix().apply { postRotate(rot.toFloat()) }, true)
        } else bmpIn
        try {
            val exif = if (src.extension.equals("png", true)) null else uprightExif(src)
            var q = heicQuality(level)
            for (attempt in 0..1) {
                tmp.delete()
                if (!writeHeic(bmp, q, tmp, exif)) return null
                val score = Perceptual.scoreOf(bmp, tmp.readBytes())
                if (score >= level.ssim || level == Quality.MAX) {
                    val out = finish(src, tmp, dest, 0.92)
                    return if (out.saved > 0) out.copy(note = "HEIC q$q") else out
                }
                q = minOf(97, q + 8)
            }
            tmp.delete()
            return null
        } catch (_: Throwable) {
            tmp.delete()
            return null
        } finally {
            if (bmp != bmpIn) bmp.recycle()
        }
    }

    private fun writeHeic(bmp: Bitmap, quality: Int, out: File, exif: ByteArray?): Boolean = try {
        val argb = if (bmp.config == Bitmap.Config.ARGB_8888) bmp else bmp.copy(Bitmap.Config.ARGB_8888, false)
        try {
            HeifWriter.Builder(out.absolutePath, argb.width, argb.height, HeifWriter.INPUT_MODE_BITMAP)
                .setQuality(quality)
                .setMaxImages(1)
                .build()
                .use { w ->
                    w.start()
                    w.addBitmap(argb)
                    if (exif != null) w.addExifData(0, exif, 0, exif.size)
                    w.stop(30_000)
                }
        } finally {
            if (argb != bmp) argb.recycle()
        }
        out.exists() && out.length() > 0
    } catch (_: Throwable) {
        out.delete()
        false
    }

    /** Camera details, date and location from the original, with orientation reset to upright. */
    private fun uprightExif(src: File): ByteArray? = try {
        val tmp = File(context.cacheDir, "exif_${Thread.currentThread().id}.jpg")
        val tiny = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        FileOutputStream(tmp).use { tiny.compress(Bitmap.CompressFormat.JPEG, 50, it) }
        tiny.recycle()
        copyExif(src, tmp)
        ExifInterface(tmp.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            saveAttributes()
        }
        JpegInfo.exifSegment(tmp.absolutePath).also { tmp.delete() }
    } catch (_: Exception) {
        null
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
                ExifInterface.TAG_SUBSEC_TIME_ORIGINAL, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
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
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------------ videos

    private fun video(src: File): Outcome {
        if (strict) return Outcome(0, "video kept (strict mode)")
        if (!hevcEncoder) return Outcome(0, "no HEVC encoder on this phone")
        if (!src.extension.equals("mp4", true) && inAppFolder(src)) return Outcome(0, "app folder")

        val codec = videoCodec(src) ?: return skip(src, "unreadable")
        val modern = codec == MediaFormat.MIMETYPE_VIDEO_HEVC || codec == MediaFormat.MIMETYPE_VIDEO_AV1 ||
            codec == MediaFormat.MIMETYPE_VIDEO_VP9
        // Smart mode only converts to HEVC; Balanced / Max may also shrink videos that are already HEVC.
        if (modern && s.quality == Quality.VISUAL) return skip(src, "already HEVC/AV1")

        val r = MediaMetadataRetriever()
        var bitrate = 0L
        var duration = 0L
        var w = 0
        var h = 0
        var rot = 0
        try {
            r.setDataSource(src.absolutePath)
            duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            bitrate = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
                ?: if (duration > 0) src.length() * 8_000 / duration else 0
            w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        } finally {
            r.release()
        }
        if (bitrate <= 0 || duration <= 0) return skip(src, "unreadable")

        // Displayed size (portrait videos are stored rotated)
        val dispW = if (rot == 90 || rot == 270) h else w
        val dispH = if (rot == 90 || rot == 270) w else h
        var outW = dispW
        var outH = dispH
        var areaScale = 1.0
        val maxShort = when {
            s.quality.videoMaxShort > 0 -> s.quality.videoMaxShort
            s.fast -> 1080
            else -> 0
        }
        if (maxShort > 0 && dispW > 0 && dispH > 0 && minOf(dispW, dispH) > maxShort) {
            val k = maxShort.toDouble() / minOf(dispW, dispH)
            outW = ((dispW * k) / 2).roundToInt() * 2
            outH = ((dispH * k) / 2).roundToInt() * 2
            areaScale = k * k
        }

        // HEVC needs ~half the bitrate of H.264 for the same look
        val base = if (s.fast && s.quality == Quality.VISUAL) 0.45 else s.quality.videoFactor
        // An HEVC/AV1 source has no codec gain left, so keep more of its bitrate.
        val factor = if (modern) minOf(0.85, base * 1.8) else base
        val target = max(1_200_000L, ((bitrate - 256_000) * factor * areaScale).toLong()).toInt()
        if (target >= bitrate * 0.85) return skip(src, "already small")

        val dest = File(src.parentFile, src.nameWithoutExtension + ".mp4")
        if (dest != src && dest.exists()) return Outcome(0, "name clash")
        val tmp = File(src.parentFile, TMP + src.nameWithoutExtension + ".mp4")
        val resize = if (outW != dispW || outH != dispH) outW to outH else null
        if (!runTransformer(src, tmp, target, resize)) {
            tmp.delete()
            return Outcome(0, if (cancelled) "stopped" else "encoder error")
        }
        return finish(src, tmp, dest, 0.85)
    }

    private fun videoCodec(src: File): String? {
        val ex = MediaExtractor()
        return try {
            ex.setDataSource(src.absolutePath)
            (0 until ex.trackCount)
                .mapNotNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME) }
                .firstOrNull { it.startsWith("video/") }
        } catch (_: Exception) {
            null
        } finally {
            ex.release()
        }
    }

    @OptIn(markerClass = [UnstableApi::class])
    private fun runTransformer(src: File, out: File, bitrate: Int, resize: Pair<Int, Int>?): Boolean {
        val latch = CountDownLatch(1)
        var success = false
        var transformer: Transformer? = null
        main.post {
            try {
                val encoders = DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build())
                    .setEnableFallback(true)
                    .build()
                val t = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H265)
                    .setEncoderFactory(encoders)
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
                            latch.countDown()
                        }
                    })
                    .build()
                transformer = t
                val item = MediaItem.fromUri(Uri.fromFile(src))
                if (resize != null) {
                    val edited = EditedMediaItem.Builder(item)
                        .setEffects(
                            Effects(
                                listOf(),
                                listOf(
                                    Presentation.createForWidthAndHeight(
                                        resize.first, resize.second, Presentation.LAYOUT_SCALE_TO_FIT,
                                    )
                                ),
                            )
                        )
                        .build()
                    t.start(edited, out.absolutePath)
                } else {
                    t.start(item, out.absolutePath)
                }
            } catch (e: Exception) {
                latch.countDown()
            }
        }
        while (!latch.await(400, TimeUnit.MILLISECONDS)) {
            if (cancelled) {
                main.post { transformer?.cancel() }
                return false
            }
        }
        return success
    }

    // ------------------------------------------------------------------ PDFs

    private fun pdf(src: File): Outcome {
        if (strict) return archive(src)
        if (!pdfReady) synchronized(Engine::class.java) {
            if (!pdfReady) { PDFBoxResourceLoader.init(context.applicationContext); pdfReady = true }
        }
        val tmp = File(src.parentFile, TMP + src.name)
        val quality = if (s.fast && s.quality == Quality.VISUAL) 0.70f else s.quality.pdfQuality
        val maxSide = if (s.fast && s.quality == Quality.VISUAL) 1800 else s.quality.pdfMaxSide
        var changed = 0
        PDDocument.load(src).use { doc ->
            if (doc.isEncrypted) return Outcome(0, "password-protected")
            val seen = HashSet<Any>()
            for (page in doc.pages) {
                val res = page.resources ?: continue
                for (name in res.xObjectNames) {
                    if (cancelled) return Outcome(0, "stopped")
                    val x = res.getXObject(name) as? PDImageXObject ?: continue
                    val cos = x.cosObject
                    if (!seen.add(cos)) continue
                    if (x.isStencil || cos.containsKey(COSName.SMASK) || cos.containsKey(COSName.MASK)) continue
                    val oldLen = cos.length
                    if (oldLen < 40_000) continue
                    var bmp = x.image ?: continue
                    val longest = maxOf(bmp.width, bmp.height)
                    if (longest > maxSide) {
                        val k = maxSide.toFloat() / longest
                        val scaled = Bitmap.createScaledBitmap(
                            bmp, (bmp.width * k).toInt().coerceAtLeast(1), (bmp.height * k).toInt().coerceAtLeast(1), true,
                        )
                        if (scaled != bmp) bmp.recycle()
                        bmp = scaled
                    }
                    val jpg = JPEGFactory.createFromImage(doc, bmp, quality)
                    bmp.recycle()
                    if (jpg.cosObject.length < oldLen * 0.85) {
                        res.put(name, jpg)
                        changed++
                    }
                }
            }
            if (changed == 0) return skip(src, "already optimised")
            doc.save(tmp)
        }
        return finish(src, tmp, src, 0.92)
    }

    // ------------------------------------------------------------------ Office files

    private fun office(src: File): Outcome {
        val tmp = File(src.parentFile, TMP + src.name)
        try {
            ZipInputStream(BufferedInputStream(FileInputStream(src))).use { zin ->
                ZipOutputStream(BufferedOutputStream(FileOutputStream(tmp))).use { zout ->
                    zout.setLevel(if (s.fast) 6 else Deflater.BEST_COMPRESSION)
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val e = zin.nextEntry ?: break
                        zout.putNextEntry(ZipEntry(e.name).apply { time = e.time })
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
            return skip(src, "unreadable")
        }
        return finish(src, tmp, src, 0.97)
    }

    // ------------------------------------------------------------------ anything else

    private fun archive(src: File): Outcome {
        if (inAppFolder(src)) return Outcome(0, "app folder")
        val dest = File(src.parentFile, src.name + ".zip")
        if (dest.exists()) return Outcome(0, "name clash")
        val tmp = File(src.parentFile, TMP + src.name + ".zip")
        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(tmp))).use { zout ->
                zout.setLevel(if (s.fast) 6 else Deflater.BEST_COMPRESSION)
                zout.putNextEntry(ZipEntry(src.name).apply { time = src.lastModified() })
                FileInputStream(src).use { it.copyTo(zout, 64 * 1024) }
                zout.closeEntry()
            }
        } catch (e: Exception) {
            tmp.delete()
            return Outcome(0, "unreadable")
        }
        return finish(src, tmp, dest, 0.90)
    }

    // ------------------------------------------------------------------ swap in the result

    private fun finish(src: File, tmp: File, dest: File, maxRatio: Double): Outcome {
        val oldSize = src.length()
        if (!tmp.exists() || tmp.length() == 0L || tmp.length() > oldSize * maxRatio) {
            val pct = if (tmp.exists() && oldSize > 0) ((oldSize - tmp.length()) * 100 / oldSize).coerceAtLeast(0) else 0
            tmp.delete()
            return skip(src, "already optimised (only $pct% smaller)")
        }
        val modified = src.lastModified()
        var backupPath: String? = null
        if (s.keepBackup) {
            val rel = src.absolutePath.removePrefix(root.absolutePath).trimStart('/')
            val backup = File(Registry.backupRoot(), rel)
            backup.parentFile?.mkdirs()
            File(Registry.backupRoot(), ".nomedia").let { if (!it.exists()) it.createNewFile() }
            if (backup.exists()) backup.delete()
            if (!src.renameTo(backup)) {
                src.copyTo(backup, overwrite = true)
                src.delete()
            }
            backupPath = backup.absolutePath
        } else {
            src.delete()
        }
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
        dest.setLastModified(modified)
        Registry.remember(context, dest)
        MediaScannerConnection.scanFile(context, arrayOf(src.absolutePath, dest.absolutePath), null, null)
        return Outcome(oldSize - dest.length(), "", backupPath, dest.absolutePath)
    }
}
