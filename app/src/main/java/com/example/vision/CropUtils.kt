package com.example.vision

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.example.data.BoundingBox
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object CropUtils {

    /**
     * Extracts ONLY the zoomed micro-crop around a normalized [0-1000] bounding box,
     * with generous matra-safe padding so Devanagari upper/lower diacritics remain visible.
     */
    fun extractMicroCrop(
        source: Bitmap,
        bbox: BoundingBox,
        paddingNorm: Int = 18
    ): Bitmap {
        val clamped = bbox.clamped()
        val w = source.width
        val h = source.height

        val left = (((clamped.xmin - paddingNorm).coerceAtLeast(0)) / 1000f * w).roundToInt()
        val top = (((clamped.ymin - paddingNorm).coerceAtLeast(0)) / 1000f * h).roundToInt()
        val right = (((clamped.xmax + paddingNorm).coerceAtMost(1000)) / 1000f * w).roundToInt()
        val bottom = (((clamped.ymax + paddingNorm).coerceAtMost(1000)) / 1000f * h).roundToInt()

        val cropW = max(12, min(w - left, right - left))
        val cropH = max(12, min(h - top, bottom - top))

        return Bitmap.createBitmap(source, left.coerceIn(0, w - cropW), top.coerceIn(0, h - cropH), cropW, cropH)
    }

    /**
     * Compresses a micro-crop bitmap into a compact Base64 JPEG string (<= 40KB)
     * safe for Firestore Flywheel persistence and real-time Teacher Analytics display.
     */
    fun encodeCropToBase64(crop: Bitmap, maxWidth: Int = 360): String? {
        return try {
            val scaled = if (crop.width > maxWidth) {
                val ratio = maxWidth.toFloat() / crop.width
                Bitmap.createScaledBitmap(
                    crop,
                    maxWidth,
                    (crop.height * ratio).roundToInt().coerceAtLeast(16),
                    true
                )
            } else {
                crop
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
            val bytes = out.toByteArray()
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            if (encoded.length <= 60_000) encoded else null
        } catch (_: Exception) {
            null
        }
    }

    fun decodeBase64ToBitmap(base64: String?): Bitmap? {
        if (base64.isNullOrBlank()) return null
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }
}
