package com.charan.squeeze

import android.graphics.Bitmap

/**
 * Google's jpegli JPEG encoder, built into the app (native code).
 * Same standard .jpg that opens everywhere, but smarter quantisation means smaller files at the
 * same look. If the native library can't load on a phone, Squeeze falls back to Android's encoder.
 */
object Jpegli {
    val available: Boolean = try {
        System.loadLibrary("squeeze_jpegli")
        true
    } catch (_: Throwable) {
        false
    }

    @JvmStatic
    external fun encode(bitmap: Bitmap, quality: Int): ByteArray?

    /** jpegli when possible, Android's encoder otherwise. */
    fun encodeOrFallback(bmp: Bitmap, quality: Int): ByteArray {
        if (available && bmp.config == Bitmap.Config.ARGB_8888) {
            try {
                encode(bmp, quality)?.let { return it }
            } catch (_: Throwable) {
            }
        }
        return java.io.ByteArrayOutputStream(bmp.width * bmp.height / 4)
            .also { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
    }
}
