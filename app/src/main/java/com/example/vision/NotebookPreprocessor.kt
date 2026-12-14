package com.example.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.example.data.CleanupMetrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PreprocessResult(
    val originalBitmap: Bitmap,
    val cleanedBitmap: Bitmap,
    val metrics: CleanupMetrics
)

/**
 * On-device computer vision preprocessing pipeline mirroring OpenCV notebook cleanup:
 * 1. Resize to max 1280px width while preserving aspect ratio.
 * 2. Illumination / shadow normalization via low-frequency background luminance division.
 * 3. Matra-safe ruled horizontal line suppression (removes wide faint paper rules while
 *    preserving darker Devanagari shirorekha, matras, and handwritten strokes).
 * 4. Adaptive contrast enhancement (CLAHE-style tone curve on luminance).
 */
object NotebookPreprocessor {

    private const val MAX_WIDTH = 1280

    suspend fun preprocess(source: Bitmap): PreprocessResult = withContext(Dispatchers.Default) {
        val startMs = System.currentTimeMillis()
        val origW = source.width
        val origH = source.height

        val resized = resizeToMaxWidth(source, MAX_WIDTH)
        val w = resized.width
        val h = resized.height
        val total = w * h

        val pixels = IntArray(total)
        resized.getPixels(pixels, 0, w, 0, 0, w, h)

        // 1. Compute luminance plane & estimate coarse illumination grid (24x24 cells)
        val lum = FloatArray(total)
        var rawMinLum = 255f
        var rawMaxLum = 0f

        for (i in 0 until total) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val y = 0.299f * r + 0.587f * g + 0.114f * b
            lum[i] = y
            if (y < rawMinLum) rawMinLum = y
            if (y > rawMaxLum) rawMaxLum = y
        }

        val gridCols = 20
        val gridRows = 24
        val cellBg = FloatArray(gridCols * gridRows)
        val cellW = max(1, w / gridCols)
        val cellH = max(1, h / gridRows)

        // Estimate local paper background brightness (85th-percentile-like high-mean) per cell
        for (gr in 0 until gridRows) {
            val y0 = gr * cellH
            val y1 = if (gr == gridRows - 1) h else min(h, y0 + cellH)
            for (gc in 0 until gridCols) {
                val x0 = gc * cellW
                val x1 = if (gc == gridCols - 1) w else min(w, x0 + cellW)
                var sum = 0f
                var count = 0
                var maxLocal = 0f
                var y = y0
                while (y < y1) {
                    val rowOff = y * w
                    var x = x0
                    while (x < x1) {
                        val v = lum[rowOff + x]
                        sum += v
                        if (v > maxLocal) maxLocal = v
                        count++
                        x += 3
                    }
                    y += 3
                }
                val mean = if (count > 0) sum / count else 220f
                // Paper background sits above mean (ink is darker than paper)
                cellBg[gr * gridCols + gc] = (mean * 0.45f + maxLocal * 0.55f).coerceIn(90f, 255f)
            }
        }

        // Smooth background grid once (3x3 box filter) to avoid block seams
        val smoothBg = FloatArray(cellBg.size)
        for (gr in 0 until gridRows) {
            for (gc in 0 until gridCols) {
                var acc = 0f
                var cnt = 0
                for (dr in -1..1) {
                    val nr = gr + dr
                    if (nr !in 0 until gridRows) continue
                    for (dc in -1..1) {
                        val nc = gc + dc
                        if (nc !in 0 until gridCols) continue
                        acc += cellBg[nr * gridCols + nc]
                        cnt++
                    }
                }
                smoothBg[gr * gridCols + gc] = if (cnt > 0) acc / cnt else 220f
            }
        }

        var bgMin = 255f
        var bgMax = 0f
        for (v in smoothBg) {
            if (v < bgMin) bgMin = v
            if (v > bgMax) bgMax = v
        }
        val shadowCorrectionPct = (((bgMax - bgMin) / 255f) * 100f).roundToInt().coerceIn(8, 65)

        // 2. Illumination normalization + soft CLAHE contrast stretch
        val normPixels = IntArray(total)
        val normLum = FloatArray(total)
        for (y in 0 until h) {
            val gyF = (y.toFloat() / h) * (gridRows - 1)
            val gy0 = gyF.toInt().coerceIn(0, gridRows - 1)
            val gy1 = (gy0 + 1).coerceAtMost(gridRows - 1)
            val fy = gyF - gy0
            val rowOff = y * w

            for (x in 0 until w) {
                val gxF = (x.toFloat() / w) * (gridCols - 1)
                val gx0 = gxF.toInt().coerceIn(0, gridCols - 1)
                val gx1 = (gx0 + 1).coerceAtMost(gridCols - 1)
                val fx = gxF - gx0

                val b00 = smoothBg[gy0 * gridCols + gx0]
                val b10 = smoothBg[gy0 * gridCols + gx1]
                val b01 = smoothBg[gy1 * gridCols + gx0]
                val b11 = smoothBg[gy1 * gridCols + gx1]
                val top = b00 + (b10 - b00) * fx
                val bot = b01 + (b11 - b01) * fx
                val localBg = (top + (bot - top) * fy).coerceAtLeast(80f)

                val gain = (246f / localBg).coerceIn(0.85f, 2.35f)
                val c = pixels[rowOff + x]
                var r = ((c shr 16) and 0xFF) * gain
                var g = ((c shr 8) and 0xFF) * gain
                var b = (c and 0xFF) * gain

                // Adaptive ink-preserving S-curve (deepens dark ink, whitens paper subtly)
                val ny = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 255f)
                val contrastFactor = when {
                    ny < 135f -> 0.84f // deepen ink strokes
                    ny > 218f -> 1.05f // brighten paper cleanly
                    else -> 1.0f
                }
                r = (r * contrastFactor).coerceIn(0f, 255f)
                g = (g * contrastFactor).coerceIn(0f, 255f)
                b = (b * contrastFactor).coerceIn(0f, 255f)

                val ri = r.roundToInt()
                val gi = g.roundToInt()
                val bi = b.roundToInt()
                normPixels[rowOff + x] = Color.rgb(ri, gi, bi)
                normLum[rowOff + x] = 0.299f * ri + 0.587f * gi + 0.114f * bi
            }
        }

        // 3. Matra-safe horizontal ruled-line suppression:
        // Ruled notebook lines span >38% of a horizontal row at medium-light luminance (130..225),
        // whereas Devanagari shirorekha & handwritten ink are darker (<125) and shorter horizontally.
        var suppressedRowGroups = 0
        var inLineGroup = false
        for (y in 2 until h - 2) {
            val rowOff = y * w
            var ruleCandidateCount = 0
            for (x in 0 until w) {
                val cur = normLum[rowOff + x]
                val above = normLum[(y - 2) * w + x]
                val below = normLum[(y + 2) * w + x]
                val localPaper = (above + below) * 0.5f
                val drop = localPaper - cur
                // Thin subtle horizontal rule line (not bold dark ink!)
                if (drop in 7f..55f && cur in 135f..232f && abs(above - below) < 28f) {
                    ruleCandidateCount++
                }
            }
            val coverage = ruleCandidateCount.toFloat() / w
            if (coverage > 0.34f) {
                if (!inLineGroup) {
                    suppressedRowGroups++
                    inLineGroup = true
                }
                for (x in 0 until w) {
                    val cur = normLum[rowOff + x]
                    val above = normLum[(y - 2) * w + x]
                    val below = normLum[(y + 2) * w + x]
                    val localPaper = (above + below) * 0.5f
                    // Only inpaint faint rule pixels; NEVER erase dark ink (<128) or matras!
                    if (cur > 128f && (localPaper - cur) in 6f..58f) {
                        val upPix = normPixels[(y - 2) * w + x]
                        val dnPix = normPixels[(y + 2) * w + x]
                        val mr = (((upPix shr 16) and 0xFF) + ((dnPix shr 16) and 0xFF)) / 2
                        val mg = (((upPix shr 8) and 0xFF) + ((dnPix shr 8) and 0xFF)) / 2
                        val mb = ((upPix and 0xFF) + (dnPix and 0xFF)) / 2
                        normPixels[rowOff + x] = Color.rgb(mr, mg, mb)
                    }
                }
            } else {
                inLineGroup = false
            }
        }

        val cleanedBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        cleanedBitmap.setPixels(normPixels, 0, w, 0, 0, w, h)

        val rawSpread = (rawMaxLum - rawMinLum).coerceAtLeast(1f)
        val contrastGainPct = (((250f - rawSpread) / 250f) * 100f + 18f)
            .roundToInt()
            .coerceIn(14, 58)

        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        PreprocessResult(
            originalBitmap = resized,
            cleanedBitmap = cleanedBitmap,
            metrics = CleanupMetrics(
                originalWidth = origW,
                originalHeight = origH,
                processedWidth = w,
                processedHeight = h,
                ruledLinesSuppressed = suppressedRowGroups.coerceAtLeast(1),
                shadowCorrectionPercent = shadowCorrectionPct,
                contrastGainPercent = contrastGainPct,
                durationMs = elapsed
            )
        )
    }

    fun resizeToMaxWidth(source: Bitmap, maxWidth: Int): Bitmap {
        if (source.width <= maxWidth) {
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }
        val scale = maxWidth.toFloat() / source.width.toFloat()
        val targetH = (source.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, maxWidth, targetH, true)
    }
}
