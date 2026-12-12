package com.charan.squeeze

import java.io.File
import java.io.RandomAccessFile

/**
 * Reads a JPEG's quantisation table (a few KB at the start of the file) to find the quality it was
 * saved at. This tells us, before doing any work, whether re-saving at quality 88 will really
 * shrink it – the same rule is used for the estimate on screen and by the engine, so they agree.
 */
object JpegInfo {

    private val STD_LUMA = intArrayOf(
        16, 11, 10, 16, 24, 40, 51, 61, 12, 12, 14, 19, 26, 58, 60, 55,
        14, 13, 16, 24, 40, 57, 69, 56, 14, 17, 22, 29, 51, 87, 80, 62,
        18, 22, 37, 56, 68, 109, 103, 77, 24, 35, 55, 64, 81, 104, 113, 92,
        49, 64, 78, 87, 103, 121, 120, 101, 72, 92, 95, 98, 112, 100, 103, 99,
    )

    /** Estimated JPEG quality 1–100, or 0 if it can't be read. */
    fun quality(path: String): Int = try {
        RandomAccessFile(File(path), "r").use { f ->
            if (f.readUnsignedByte() != 0xFF || f.readUnsignedByte() != 0xD8) return 0
            var guard = 0
            while (f.filePointer < f.length() && guard++ < 200) {
                var b = f.readUnsignedByte()
                if (b != 0xFF) return 0
                while (b == 0xFF) b = f.readUnsignedByte()
                val marker = b
                if (marker == 0xD8 || marker == 0x01 || marker in 0xD0..0xD7) continue
                if (marker == 0xD9 || marker == 0xDA) return 0          // end / image data: no table found
                val len = f.readUnsignedShort()
                if (len < 2) return 0
                val end = f.filePointer + len - 2
                if (marker == 0xDB) {
                    while (f.filePointer < end) {
                        val pqTq = f.readUnsignedByte()
                        val sixteen = (pqTq shr 4) != 0
                        val id = pqTq and 0x0F
                        val table = IntArray(64) { if (sixteen) f.readUnsignedShort() else f.readUnsignedByte() }
                        if (id == 0) return fromTable(table)
                    }
                }
                f.seek(end)
            }
            0
        }
    } catch (_: Exception) {
        0
    }

    /** The "Exif\0\0…" block of a JPEG (APP1 segment payload), or null. Used to carry metadata into HEIC. */
    fun exifSegment(path: String): ByteArray? = try {
        RandomAccessFile(File(path), "r").use { f ->
            if (f.readUnsignedByte() != 0xFF || f.readUnsignedByte() != 0xD8) return null
            var guard = 0
            while (f.filePointer < f.length() && guard++ < 200) {
                var b = f.readUnsignedByte()
                if (b != 0xFF) return null
                while (b == 0xFF) b = f.readUnsignedByte()
                if (b == 0xD8 || b == 0x01 || b in 0xD0..0xD7) continue
                if (b == 0xD9 || b == 0xDA) return null
                val len = f.readUnsignedShort()
                val end = f.filePointer + len - 2
                if (b == 0xE1 && len > 8) {
                    val data = ByteArray(len - 2)
                    f.readFully(data)
                    if (data[0] == 'E'.code.toByte() && data[1] == 'x'.code.toByte() && data[2] == 'i'.code.toByte() &&
                        data[3] == 'f'.code.toByte() && data[4] == 0.toByte() && data[5] == 0.toByte()
                    ) return data
                }
                f.seek(end)
            }
            null
        }
    } catch (_: Exception) {
        null
    }

    private fun fromTable(t: IntArray): Int {
        val sum = t.sum().toDouble()
        if (sum <= 0) return 0
        val scale = 100.0 * sum / STD_LUMA.sum()
        val q = if (scale <= 100) (200 - scale) / 2 else 5000 / scale
        return q.toInt().coerceIn(1, 100)
    }

    // Relative file size of the same picture at each JPEG quality (measured on phone photos).
    private val SIZE = listOf(
        60 to 0.52, 70 to 0.60, 75 to 0.68, 80 to 0.78, 82 to 0.82, 85 to 0.92, 88 to 1.05,
        90 to 1.18, 92 to 1.35, 95 to 1.75, 98 to 2.40, 100 to 3.20,
    )

    private fun rel(q: Int): Double {
        if (q <= SIZE.first().first) return SIZE.first().second
        for (i in 1 until SIZE.size) {
            val (q1, s1) = SIZE[i - 1]
            val (q2, s2) = SIZE[i]
            if (q <= q2) return s1 + (s2 - s1) * (q - q1) / (q2 - q1).toDouble()
        }
        return SIZE.last().second
    }

    /** Fraction of the file we expect to save when re-saving from [source] quality at [target]. */
    fun expectedSaving(source: Int, target: Int): Double =
        if (source <= 0) 0.0 else (1 - rel(target) / rel(source)).coerceAtLeast(0.0)
}
