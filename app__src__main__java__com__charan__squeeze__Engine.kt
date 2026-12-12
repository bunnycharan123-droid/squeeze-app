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
        val isPng = src.extension.equals("png", true)
        if (!isPng && strict) return Outcome(0, "JPEG kept (strict mode)")
        if (isPng && inAppFolder(src)) return Outcome(0, "app folder")

        val target = if (s.fast) 82 else 88
        if (!isPng) {
            val q = JpegInfo.quality(src.absolutePath)
            // Saved at or below our quality already: re-saving can only lose detail, never save space.
            if (q in 1..target + 3) return skip(src, "already optimised (quality $q)")
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(src.absolutePath, bounds)
        val pixels = bounds.outWidth.toLong() * bounds.outHeight
        val opts = BitmapFactory.Options()
        if (s.fast && !strict && pixels > 16_000_000L) opts.inSampleSize = 2  // e.g. 50 MP → 12.5 MP

        val bmp = BitmapFactory.decodeFile(src.absolutePath, opts) ?: return skip(src, "unreadable")
        val outName = if (isPng) src.nameWithoutExtension + ".webp" else src.name
        val dest = File(src.parentFile, outName)
        if (dest != src && dest.exists()) { bmp.recycle(); return Outcome(0, "name clash") }
        val tmp = File(src.parentFile, TMP + outName)
        try {
            FileOutputStream(tmp).use { out ->
                if (isPng) bmp.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, if (s.fast) 25 else 75, out)
                else bmp.compress(Bitmap.CompressFormat.JPEG, target, out)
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
        if (codec == MediaFormat.MIMETYPE_VIDEO_HEVC || codec == MediaFormat.MIMETYPE_VIDEO_AV1 ||
            codec == MediaFormat.MIMETYPE_VIDEO_VP9
        ) return skip(src, "already HEVC/AV1")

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
        if (s.fast && dispW > 0 && dispH > 0 && minOf(dispW, dispH) > 1080) {
            val k = 1080.0 / minOf(dispW, dispH)
            outW = ((dispW * k) / 2).roundToInt() * 2
            outH = ((dispH * k) / 2).roundToInt() * 2
            areaScale = k * k
        }

        // HEVC needs ~half the bitrate of H.264 for the same look
        val factor = if (s.fast) 0.45 else 0.55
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
        val quality = if (s.fast) 0.70f else 0.80f
        val maxSide = if (s.fast) 1800 else 2600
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
