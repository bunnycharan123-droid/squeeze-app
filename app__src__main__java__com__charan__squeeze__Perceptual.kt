package com.charan.squeeze

import android.graphics.Bitmap
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import java.io.ByteArrayOutputStream

/**
 * Squeeze's "Smart quality": instead of one fixed JPEG quality for every photo, each photo gets
 * the LOWEST quality whose result still scores above a perceptual threshold (SSIM, the standard
 * measure of how alike two images look). It is measured on the most detailed parts of the photo –
 * where compression damage shows first – so a sky photo may drop to quality ~72 while a photo of
 * fur or grass stays at ~90. Same look, as small as possible.
 */
object Perceptual {

    class Result(val bytes: ByteArray, val quality: Int, val score: Double)

    private const val C1 = (0.01 * 255) * (0.01 * 255)
    private const val C2 = (0.03 * 255) * (0.03 * 255)

    /** Up to [n] square tiles from the most detailed areas of the picture. */
    private fun pickTiles(bmp: Bitmap, n: Int): List<Rect> {
        val w = bmp.width
        val h = bmp.height
        val t = if (minOf(w, h) >= 1500) 256 else 128
        if (w < t || h < t) return listOf(Rect(0, 0, w - w % 8, h - h % 8))
        val step = maxOf(t, minOf(w, h) / 6)
        val px = IntArray(t * t)
        val cands = ArrayList<Pair<Double, Rect>>()
        var y = 0
        while (y + t <= h) {
            var x = 0
            while (x + t <= w) {
                bmp.getPixels(px, 0, t, x, y, t, t)
                var sum = 0.0
                var sq = 0.0
                var k = 0
                var i = 0
                while (i < px.size) {          // every 4th pixel is enough to rank detail
                    val l = luma(px[i]); sum += l; sq += l * l; k++; i += 4
                }
                val mean = sum / k
                cands.add((sq / k - mean * mean) to Rect(x, y, x + t, y + t))
                x += step
            }
            y += step
        }
        return cands.sortedByDescending { it.first }.take(n).map { it.second }
    }

    private fun luma(c: Int): Double =
        0.299 * ((c shr 16) and 0xFF) + 0.587 * ((c shr 8) and 0xFF) + 0.114 * (c and 0xFF)

    /** Mean SSIM over 8×8 blocks of two same-size ARGB tiles. */
    private fun ssim(a: IntArray, b: IntArray, w: Int, h: Int): Double {
        var total = 0.0
        var blocks = 0
        val n = 64.0
        var by = 0
        while (by + 8 <= h) {
            var bx = 0
            while (bx + 8 <= w) {
                var sa = 0.0; var sb = 0.0; var saa = 0.0; var sbb = 0.0; var sab = 0.0
                for (yy in by until by + 8) {
                    val row = yy * w
                    for (xx in bx until bx + 8) {
                        val la = luma(a[row + xx]); val lb = luma(b[row + xx])
                        sa += la; sb += lb; saa += la * la; sbb += lb * lb; sab += la * lb
                    }
                }
                val ma = sa / n; val mb = sb / n
                val va = saa / n - ma * ma; val vb = sbb / n - mb * mb; val cov = sab / n - ma * mb
                total += ((2 * ma * mb + C1) * (2 * cov + C2)) / ((ma * ma + mb * mb + C1) * (va + vb + C2))
                blocks++
                bx += 8
            }
            by += 8
        }
        return if (blocks == 0) 1.0 else total / blocks
    }

    // jpegli (Google's newer encoder) when available: ~10–15% smaller at the same perceptual score.
    private fun encode(bmp: Bitmap, q: Int): ByteArray = Jpegli.encodeOrFallback(bmp, q)

    @Suppress("DEPRECATION")
    private fun score(bytes: ByteArray, tiles: List<Rect>, ref: List<IntArray>): Double {
        val dec = BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false) ?: return 0.0
        try {
            var s = 0.0
            tiles.forEachIndexed { i, r ->
                val part = dec.decodeRegion(r, null) ?: return 0.0
                val px = IntArray(r.width() * r.height())
                part.getPixels(px, 0, r.width(), 0, 0, r.width(), r.height())
                part.recycle()
                s += ssim(ref[i], px, r.width(), r.height())
            }
            return s / tiles.size
        } finally {
            dec.recycle()
        }
    }

    /** Perceptual score of an already-encoded picture (JPEG, HEIC, WebP) against [bmp]. */
    fun scoreOf(bmp: Bitmap, encoded: ByteArray): Double {
        val tiles = pickTiles(bmp, 5)
        val ref = tiles.map { r -> IntArray(r.width() * r.height()).also { bmp.getPixels(it, 0, r.width(), r.left, r.top, r.width(), r.height()) } }
        return score(encoded, tiles, ref)
    }

    /**
     * Binary-searches the lowest JPEG quality in [qMin]..[qMax] that keeps the perceptual score
     * at or above [threshold]. Returns null when even [qMax] can't reach it.
     */
    fun smallestGoodJpeg(bmp: Bitmap, qMin: Int, qMax: Int, threshold: Double, maxSteps: Int): Result? {
        if (qMax < qMin) return null
        val tiles = pickTiles(bmp, 5)
        val ref = tiles.map { r -> IntArray(r.width() * r.height()).also { bmp.getPixels(it, 0, r.width(), r.left, r.top, r.width(), r.height()) } }
        var lo = qMin
        var hi = qMax
        var best: Result? = null
        var steps = 0
        while (lo <= hi && steps < maxSteps) {
            val q = (lo + hi) / 2
            val bytes = encode(bmp, q)
            val s = score(bytes, tiles, ref)
            if (s >= threshold) { best = Result(bytes, q, s); hi = q - 1 } else lo = q + 1
            steps++
        }
        if (best == null) {
            // Never passed during the search: check the top of the range once.
            val bytes = encode(bmp, qMax)
            val s = score(bytes, tiles, ref)
            if (s >= threshold) best = Result(bytes, qMax, s)
        }
        return best
    }
}
