package com.charan.squeeze

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.os.Environment
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/** A set of pictures that are the same (or almost the same). The first one is the one to keep. */
data class DupGroup(
    val files: List<MediaFile>,
    val exact: Boolean,          // byte-for-byte copies vs. look-alikes (bursts, re-saves, forwards)
) {
    val keep: MediaFile get() = files.first()
    val extraBytes: Long get() = files.drop(1).sumOf { it.size }
}

/**
 * Finds duplicate and near-duplicate photos.
 *  - Exact copies: same size and same content fingerprint (e.g. a WhatsApp photo saved twice).
 *  - Look-alikes: a 64-bit "difference hash" of each picture's thumbnail. Pictures whose hashes
 *    differ in only a few bits look the same to a person – burst shots, edited/re-saved copies,
 *    screenshots of the same thing. Bursts (taken within 2 minutes) may differ a little more.
 */
object Duplicates {

    private const val SAME_ANYTIME = 4      // max differing bits for look-alikes taken at any time
    private const val SAME_BURST = 9        // max differing bits for shots taken within BURST_MS
    private const val BURST_MS = 2 * 60_000L

    suspend fun find(context: Context, onProgress: (Int, Int) -> Unit): List<DupGroup> = coroutineScope {
        val all = Scanner(context).allImages()
        if (all.size < 2) return@coroutineScope emptyList()
        val gate = Semaphore(4)
        var done = 0
        val hashes = all.map { f ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    val h = dHash(context, f)
                    synchronized(this@Duplicates) { done++; if (done % 25 == 0 || done == all.size) onProgress(done, all.size) }
                    h
                }
            }
        }.awaitAll()

        // Union-find over all pairs (fast: thousands of photos → a few million bit comparisons).
        val n = all.size
        val parent = IntArray(n) { it }
        fun root(i: Int): Int { var x = i; while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x] }; return x }
        fun join(a: Int, b: Int) { val ra = root(a); val rb = root(b); if (ra != rb) parent[rb] = ra }

        // exact copies: same size, then same fingerprint
        all.indices.groupBy { all[it].size }.values.filter { it.size > 1 }.forEach { same ->
            same.groupBy { fingerprint(all[it].path) }.forEach { (fp, idx) ->
                if (fp != null && idx.size > 1) idx.drop(1).forEach { join(idx[0], it) }
            }
        }
        for (i in 0 until n) {
            val hi = hashes[i] ?: continue
            for (j in i + 1 until n) {
                val hj = hashes[j] ?: continue
                val d = java.lang.Long.bitCount(hi xor hj)
                if (d <= SAME_ANYTIME) join(i, j)
                else if (d <= SAME_BURST && kotlin.math.abs(all[i].modified - all[j].modified) <= BURST_MS) join(i, j)
            }
        }

        val groups = (0 until n).groupBy { root(it) }.values.filter { it.size > 1 }
        groups.map { idx ->
            val files = idx.map { all[it] }.sortedWith(
                // Keep the best one: most pixels, then the biggest file (least compressed), then the oldest.
                compareByDescending<MediaFile> { it.width.toLong() * it.height }
                    .thenByDescending { it.size }
                    .thenBy { it.modified }
            )
            val sizes = files.map { it.size }.toSet()
            DupGroup(files, exact = sizes.size == 1)
        }.sortedByDescending { it.extraBytes }
    }

    /** 64-bit difference hash of the picture's thumbnail. */
    private fun dHash(context: Context, f: MediaFile): Long? = try {
        val thumb: Bitmap = f.uri?.let { context.contentResolver.loadThumbnail(it, Size(96, 96), null) }
            ?: return null
        val small = Bitmap.createScaledBitmap(thumb, 9, 8, true)
        if (small != thumb) thumb.recycle()
        val px = IntArray(72)
        small.getPixels(px, 0, 9, 0, 0, 9, 8)
        small.recycle()
        var h = 0L
        var bit = 0
        for (y in 0 until 8) for (x in 0 until 8) {
            val a = px[y * 9 + x]; val b = px[y * 9 + x + 1]
            val la = (a shr 16 and 0xFF) * 3 + (a shr 8 and 0xFF) * 6 + (a and 0xFF)
            val lb = (b shr 16 and 0xFF) * 3 + (b shr 8 and 0xFF) * 6 + (b and 0xFF)
            if (la > lb) h = h or (1L shl bit)
            bit++
        }
        h
    } catch (_: Throwable) {
        null
    }

    /** Hash of the first and last 64 KB – enough to tell exact copies apart quickly. */
    private fun fingerprint(path: String): String? = try {
        RandomAccessFile(path, "r").use { f ->
            val md = MessageDigest.getInstance("MD5")
            val buf = ByteArray(64 * 1024)
            val n1 = f.read(buf); if (n1 > 0) md.update(buf, 0, n1)
            if (f.length() > buf.size * 2) { f.seek(f.length() - buf.size); val n2 = f.read(buf); if (n2 > 0) md.update(buf, 0, n2) }
            md.digest().joinToString("") { "%02x".format(it) }
        }
    } catch (_: Exception) {
        null
    }

    /** Moves the chosen extra copies into "Squeeze Backup/Duplicates" so they can still be recovered. */
    fun moveToBackup(context: Context, files: List<MediaFile>): Long {
        val root = Environment.getExternalStorageDirectory()
        val dupRoot = File(Registry.backupRoot(), "Duplicates")
        dupRoot.mkdirs()
        File(Registry.backupRoot(), ".nomedia").let { if (!it.exists()) it.createNewFile() }
        var freed = 0L
        val scanned = ArrayList<String>()
        for (f in files) {
            val src = File(f.path)
            if (!src.exists()) continue
            val rel = src.absolutePath.removePrefix(root.absolutePath).trimStart('/')
            val dest = File(dupRoot, rel)
            dest.parentFile?.mkdirs()
            val ok = src.renameTo(dest) || runCatching { src.copyTo(dest, overwrite = true); src.delete() }.getOrDefault(false)
            if (ok) { freed += f.size; scanned.add(src.absolutePath) }
        }
        if (scanned.isNotEmpty()) MediaScannerConnection.scanFile(context, scanned.toTypedArray(), null, null)
        return freed
    }
}
