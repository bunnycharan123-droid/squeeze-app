package com.charan.squeeze

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.File

/** Fast scan through Android's media index (no slow folder walking). */
class Scanner(private val context: Context) {

    private val root = Environment.getExternalStorageDirectory().absolutePath
    private val backup = Registry.backupRoot().absolutePath

    fun scanAll(): Map<Category, List<MediaFile>> {
        val photos = query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, Category.PHOTOS, 300 * KB,
            listOf("image/jpeg", "image/png"),
        )
        val videos = query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, Category.VIDEOS, 5 * MB,
            emptyList(),
        )
        val files = MediaStore.Files.getContentUri("external")
        val pdfs = query(files, Category.PDFS, 200 * KB, listOf("application/pdf"))
        val docs = query(
            files, Category.DOCS, 200 * KB,
            listOf(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            ),
        )
        return mapOf(
            Category.PHOTOS to photos,
            Category.VIDEOS to videos,
            Category.PDFS to pdfs,
            Category.DOCS to docs,
        )
    }

    @Suppress("DEPRECATION")
    /** Every picture on the phone (also ones already squeezed) – used by the duplicate finder. */
    fun allImages(): List<MediaFile> = query(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, Category.PHOTOS, 20 * KB,
        listOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif"), skipDone = false, readQuality = false,
    )

    private fun query(
        base: Uri, cat: Category, minSize: Long, mimes: List<String>,
        skipDone: Boolean = true, readQuality: Boolean = true,
    ): List<MediaFile> {
        val cols = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.DURATION,
        )
        val sel = StringBuilder("${MediaStore.MediaColumns.SIZE} >= ?")
        val args = ArrayList<String>().apply { add(minSize.toString()) }
        if (mimes.isNotEmpty()) {
            sel.append(" AND ${MediaStore.MediaColumns.MIME_TYPE} IN (")
            sel.append(mimes.joinToString(",") { "?" }).append(")")
            args.addAll(mimes)
        }
        val out = ArrayList<MediaFile>()
        try {
            context.contentResolver.query(
                base, cols, sel.toString(), args.toTypedArray(),
                "${MediaStore.MediaColumns.SIZE} DESC",
            )?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val iData = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
                val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val iMod = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val iW = c.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val iH = c.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                val iDur = c.getColumnIndex(MediaStore.MediaColumns.DURATION)
                while (c.moveToNext()) {
                    val path = c.getString(iData) ?: continue
                    if (!allowed(path)) continue
                    val size = c.getLong(iSize)
                    if (skipDone && Registry.isDone(context, path, size)) continue
                    val name = c.getString(iName) ?: File(path).name
                    val uri = ContentUris.withAppendedId(base, c.getLong(iId))
                    var w = if (iW >= 0) c.getInt(iW) else 0
                    var h = if (iH >= 0) c.getInt(iH) else 0
                    if (readQuality && cat == Category.PHOTOS && (w <= 0 || h <= 0)) {
                        val b = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        android.graphics.BitmapFactory.decodeFile(path, b)
                        w = b.outWidth; h = b.outHeight
                    }
                    val dur = if (iDur >= 0) c.getLong(iDur) else 0L
                    val q = if (readQuality && cat == Category.PHOTOS && !name.endsWith(".png", true)) JpegInfo.quality(path) else 0
                    out.add(MediaFile(path, name, size, c.getLong(iMod) * 1000, cat, uri, w.coerceAtLeast(0), h.coerceAtLeast(0), dur, q))
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun allowed(path: String): Boolean {
        if (path.startsWith(backup)) return false
        if (path.startsWith("$root/Android/data") || path.startsWith("$root/Android/obb")) return false
        val name = path.substringAfterLast('/')
        if (name.startsWith(".")) return false
        return true
    }

    /** Turn a file chosen in the system picker into a real path we can replace. */
    @Suppress("DEPRECATION")
    fun fromPickedUri(uri: Uri): MediaFile? {
        val path = resolvePath(uri) ?: return null
        val f = File(path)
        if (!f.exists() || f.isDirectory) return null
        val cat = categoryForName(f.name)
        var w = 0
        var h = 0
        var dur = 0L
        if (cat == Category.PHOTOS) {
            val b = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(f.absolutePath, b)
            w = b.outWidth.coerceAtLeast(0); h = b.outHeight.coerceAtLeast(0)
        } else if (cat == Category.VIDEOS) {
            val r = android.media.MediaMetadataRetriever()
            try {
                r.setDataSource(f.absolutePath)
                dur = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } catch (_: Exception) {
            } finally {
                r.release()
            }
        }
        val q = if (cat == Category.PHOTOS && !f.name.endsWith(".png", true)) JpegInfo.quality(f.absolutePath) else 0
        return MediaFile(f.absolutePath, f.name, f.length(), f.lastModified(), cat, null, w, h, dur, q)
    }

    @Suppress("DEPRECATION")
    private fun resolvePath(uri: Uri): String? {
        try {
            if (DocumentsContract.isDocumentUri(context, uri)) {
                val id = DocumentsContract.getDocumentId(uri)
                when (uri.authority) {
                    "com.android.externalstorage.documents" -> {
                        val parts = id.split(":", limit = 2)
                        if (parts[0].equals("primary", true)) return "$root/${parts.getOrElse(1) { "" }}"
                        return "/storage/${parts[0]}/${parts.getOrElse(1) { "" }}"
                    }
                    "com.android.providers.downloads.documents" -> {
                        if (id.startsWith("raw:")) return id.removePrefix("raw:")
                        val num = id.substringAfter(":").toLongOrNull()
                        if (num != null) dataFor(ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), num))?.let { return it }
                    }
                    "com.android.providers.media.documents" -> {
                        val (type, num) = id.split(":", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                        val base = when (type) {
                            "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                            "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                            else -> MediaStore.Files.getContentUri("external")
                        }
                        num.toLongOrNull()?.let { n -> dataFor(ContentUris.withAppendedId(base, n))?.let { return it } }
                    }
                }
            }
            return dataFor(uri)
        } catch (_: Exception) {
            return null
        }
    }

    @Suppress("DEPRECATION")
    private fun dataFor(uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    } catch (_: Exception) {
        null
    }

    companion object {
        const val KB = 1024L
        const val MB = 1024L * 1024L
    }
}
