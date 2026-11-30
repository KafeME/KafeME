package com.example.engine

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.PadActionPurpleTop
import com.example.ui.theme.PadBackdropBottomDefault
import com.example.ui.theme.PadBackdropTopDefault
import com.example.ui.theme.PadDockLeftDefault
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class AmbientPalette(
    val topColor: Color = PadBackdropTopDefault,
    val bottomColor: Color = PadBackdropBottomDefault,
    val dockHighlight: Color = PadDockLeftDefault,
    val accentGlow: Color = PadActionPurpleTop
)

/**
 * Spatial edge-extension ambient light frames sampled live from the running J2ME framebuffer:
 * - Portrait: bottomExtension extends the bottom of the 240x320 screen downward behind the controls
 * - Landscape: leftExtension & rightExtension extend the left and right edges of the 320x240 screen outward
 */
data class AmbientEdgeFrames(
    val bottomExtension: Bitmap? = null,
    val leftExtension: Bitmap? = null,
    val rightExtension: Bitmap? = null,
    val revision: Long = 0L
)

/**
 * Zero-allocation, double-buffered YouTube / Morphe Enhanced Ambient Mode edge sampler:
 * - Higher-resolution 96x48 (portrait) / 48x96 (landscape) mirrored edge capture so Light blur = 0%
 *   genuinely preserves recognizable game shapes right next to the viewport
 * - Frame-rate-independent exponential Light smoothing: alpha = 1 - exp(-dt / tau), with 0s = instant tracking
 * - Continuous Light blur (0%..100%): 0 passes at 0% scaling smoothly up to multi-pass separable Gaussian blur
 */
class AmbientEdgeSampler {

    companion object {
        private const val PORTRAIT_W = 96
        private const val PORTRAIT_H = 48
        private const val LAND_W = 48
        private const val LAND_H = 96
        private const val EDGE_DEPTH_FRACTION = 0.48f
        private const val MAX_BLUR_PASSES = 6

        /**
         * Generates a vivid preview edge bitmap containing distinct geometric color zones
         * so the Ambient mode settings preview demonstrates Light blur (sharp shapes at 0% -> creamy glow at 100%)
         * and Light strength in real time.
         */
        fun createPreviewEdgeBitmap(blurAmount: Float): Bitmap {
            val w = 72
            val h = 36
            val bufA = FloatArray(w * h * 3)
            val bufB = FloatArray(w * h * 3)
            val pixels = IntArray(w * h)

            var idx = 0
            for (y in 0 until h) {
                val ny = y.toFloat() / (h - 1)
                for (x in 0 until w) {
                    val nx = x.toFloat() / (w - 1)
                    // Distinct scene shapes mimicking a live colorful J2ME game bottom edge
                    val r: Float
                    val g: Float
                    val b: Float
                    when {
                        // Left glowing cyan/emerald crystal zone
                        nx < 0.30f && ny < 0.65f -> {
                            r = 22f; g = 215f; b = 235f
                        }
                        // Center-left warm sunset / fire burst shape
                        nx in 0.30f..0.56f && ((nx - 0.43f) * (nx - 0.43f) + (ny - 0.25f) * (ny - 0.25f) < 0.09f) -> {
                            r = 255f; g = 148f; b = 36f
                        }
                        // Center deep indigo night sky backdrop
                        nx in 0.30f..0.68f -> {
                            r = 68f; g = 74f; b = 225f
                        }
                        // Right neon magenta / crimson pillar
                        nx > 0.68f && ny < 0.78f -> {
                            r = 242f; g = 48f; b = 148f
                        }
                        else -> {
                            r = 28f; g = 40f; b = 92f
                        }
                    }
                    bufA[idx] = r
                    bufA[idx + 1] = g
                    bufA[idx + 2] = b
                    idx += 3
                }
            }

            applyContinuousBlur(bufA, bufB, w, h, blurAmount.coerceIn(0f, 1f))

            var p3 = 0
            for (i in 0 until w * h) {
                val nr = bufA[p3].toInt().coerceIn(0, 255)
                val ng = bufA[p3 + 1].toInt().coerceIn(0, 255)
                val nb = bufA[p3 + 2].toInt().coerceIn(0, 255)
                pixels[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
                p3 += 3
            }

            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, w, 0, 0, w, h)
            }
        }

        private fun applyContinuousBlur(
            bufA: FloatArray,
            bufB: FloatArray,
            outW: Int,
            outH: Int,
            blurAmount: Float
        ) {
            val maxPasses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MAX_BLUR_PASSES
            } else {
                MAX_BLUR_PASSES + 4
            }
            val scaledPasses = blurAmount.coerceIn(0f, 1f) * maxPasses
            if (scaledPasses <= 0.001f) return
            val wholePasses = floor(scaledPasses).toInt()
            val frac = scaledPasses - wholePasses

            repeat(wholePasses) {
                runSingleBlurPass(bufA, bufB, outW, outH, step = if (it >= 3) 2 else 1)
            }
            if (frac > 0.01f) {
                val totalFloats = outW * outH * 3
                // Snapshot pre-pass into bufB via a temporary blend using a single step
                val pre = bufA.copyOf(totalFloats)
                runSingleBlurPass(bufA, bufB, outW, outH, step = if (wholePasses >= 3) 2 else 1)
                val invFrac = 1f - frac
                for (i in 0 until totalFloats) {
                    bufA[i] = pre[i] * invFrac + bufA[i] * frac
                }
            }
        }

        private fun runSingleBlurPass(
            bufA: FloatArray,
            bufB: FloatArray,
            outW: Int,
            outH: Int,
            step: Int
        ) {
            // Horizontal pass: bufA -> bufB
            for (y in 0 until outH) {
                val rowBase = y * outW
                for (x in 0 until outW) {
                    val xm = (x - step).coerceAtLeast(0)
                    val xp = (x + step).coerceAtMost(outW - 1)
                    val i0 = (rowBase + xm) * 3
                    val i1 = (rowBase + x) * 3
                    val i2 = (rowBase + xp) * 3
                    bufB[i1] = (bufA[i0] + bufA[i1] * 2f + bufA[i2]) * 0.25f
                    bufB[i1 + 1] = (bufA[i0 + 1] + bufA[i1 + 1] * 2f + bufA[i2 + 1]) * 0.25f
                    bufB[i1 + 2] = (bufA[i0 + 2] + bufA[i1 + 2] * 2f + bufA[i2 + 2]) * 0.25f
                }
            }
            // Vertical pass: bufB -> bufA
            for (y in 0 until outH) {
                val ym = (y - step).coerceAtLeast(0) * outW
                val y0 = y * outW
                val yp = (y + step).coerceAtMost(outH - 1) * outW
                for (x in 0 until outW) {
                    val i0 = (ym + x) * 3
                    val i1 = (y0 + x) * 3
                    val i2 = (yp + x) * 3
                    bufA[i1] = (bufB[i0] + bufB[i1] * 2f + bufB[i2]) * 0.25f
                    bufA[i1 + 1] = (bufB[i0 + 1] + bufB[i1 + 1] * 2f + bufB[i2 + 1]) * 0.25f
                    bufA[i1 + 2] = (bufB[i0 + 2] + bufB[i1 + 2] * 2f + bufB[i2 + 2]) * 0.25f
                }
            }
        }
    }

    private val portraitBitmaps = arrayOf(
        Bitmap.createBitmap(PORTRAIT_W, PORTRAIT_H, Bitmap.Config.ARGB_8888),
        Bitmap.createBitmap(PORTRAIT_W, PORTRAIT_H, Bitmap.Config.ARGB_8888)
    )
    private val leftBitmaps = arrayOf(
        Bitmap.createBitmap(LAND_W, LAND_H, Bitmap.Config.ARGB_8888),
        Bitmap.createBitmap(LAND_W, LAND_H, Bitmap.Config.ARGB_8888)
    )
    private val rightBitmaps = arrayOf(
        Bitmap.createBitmap(LAND_W, LAND_H, Bitmap.Config.ARGB_8888),
        Bitmap.createBitmap(LAND_W, LAND_H, Bitmap.Config.ARGB_8888)
    )

    // Smoothed float RGB buffers (3 floats per cell)
    private val portraitSmooth = FloatArray(PORTRAIT_W * PORTRAIT_H * 3)
    private val leftSmooth = FloatArray(LAND_W * LAND_H * 3)
    private val rightSmooth = FloatArray(LAND_W * LAND_H * 3)

    // Reusable scratch buffers for multi-pass separable blur
    private val maxCells = max(PORTRAIT_W * PORTRAIT_H, LAND_W * LAND_H)
    private val blurA = FloatArray(maxCells * 3)
    private val blurB = FloatArray(maxCells * 3)
    private val argbScratch = IntArray(maxCells)

    private var portraitInitialized = false
    private var landscapeInitialized = false
    private var swapIndex = 0
    private var revision = 0L

    fun sample(
        framebuffer: J2meFramebuffer,
        isLandscape: Boolean,
        dtSeconds: Float = 0.05f,
        smoothingSeconds: Float = 0.20f,
        blurAmount: Float = 0.25f,
        immediate: Boolean = false
    ): AmbientEdgeFrames {
        swapIndex = 1 - swapIndex
        revision++

        // Frame-rate-independent exponential smoothing:
        // smoothingSeconds == 0 -> alpha = 1f (follows the game closely with zero lag)
        // smoothingSeconds > 0  -> alpha = 1 - exp(-dt / tau)
        val clampedSmoothing = smoothingSeconds.coerceIn(0f, 2.0f)
        val computedAlpha = if (clampedSmoothing <= 0.005f) {
            1f
        } else {
            (1.0 - exp(-dtSeconds.coerceIn(0.004f, 0.25f).toDouble() / clampedSmoothing.toDouble()))
                .toFloat()
                .coerceIn(0.015f, 1f)
        }
        val clampedBlur = blurAmount.coerceIn(0f, 1f)

        return if (isLandscape) {
            val alpha = if (immediate || !landscapeInitialized) 1f else computedAlpha
            landscapeInitialized = true

            // Left extension: left 48% of game mirrored horizontally so rightmost col touches x=0 seamlessly
            sampleRegion(
                fb = framebuffer,
                outW = LAND_W,
                outH = LAND_H,
                smoothBuf = leftSmooth,
                temporalAlpha = alpha,
                blurAmount = clampedBlur,
                targetBitmap = leftBitmaps[swapIndex],
                srcXMapper = { gx, gw, srcW ->
                    val distFromSeam = (gw - 1 - gx).toFloat() / max(1, gw - 1).toFloat()
                    (distFromSeam * EDGE_DEPTH_FRACTION * (srcW - 1)).toInt()
                },
                srcYMapper = { gy, gh, srcH ->
                    (gy.toFloat() / max(1, gh - 1).toFloat() * (srcH - 1)).toInt()
                }
            )

            // Right extension: right 48% of game mirrored horizontally so leftmost col touches x=w-1 seamlessly
            sampleRegion(
                fb = framebuffer,
                outW = LAND_W,
                outH = LAND_H,
                smoothBuf = rightSmooth,
                temporalAlpha = alpha,
                blurAmount = clampedBlur,
                targetBitmap = rightBitmaps[swapIndex],
                srcXMapper = { gx, gw, srcW ->
                    val distFromSeam = gx.toFloat() / max(1, gw - 1).toFloat()
                    ((1f - distFromSeam * EDGE_DEPTH_FRACTION) * (srcW - 1)).toInt()
                },
                srcYMapper = { gy, gh, srcH ->
                    (gy.toFloat() / max(1, gh - 1).toFloat() * (srcH - 1)).toInt()
                }
            )

            AmbientEdgeFrames(
                bottomExtension = null,
                leftExtension = leftBitmaps[swapIndex],
                rightExtension = rightBitmaps[swapIndex],
                revision = revision
            )
        } else {
            val alpha = if (immediate || !portraitInitialized) 1f else computedAlpha
            portraitInitialized = true

            // Bottom extension: bottom 48% of game mirrored vertically so row 0 touches y=h-1 seamlessly
            sampleRegion(
                fb = framebuffer,
                outW = PORTRAIT_W,
                outH = PORTRAIT_H,
                smoothBuf = portraitSmooth,
                temporalAlpha = alpha,
                blurAmount = clampedBlur,
                targetBitmap = portraitBitmaps[swapIndex],
                srcXMapper = { gx, gw, srcW ->
                    (gx.toFloat() / max(1, gw - 1).toFloat() * (srcW - 1)).toInt()
                },
                srcYMapper = { gy, gh, srcH ->
                    val distFromSeam = gy.toFloat() / max(1, gh - 1).toFloat()
                    ((1f - distFromSeam * EDGE_DEPTH_FRACTION) * (srcH - 1)).toInt()
                }
            )

            AmbientEdgeFrames(
                bottomExtension = portraitBitmaps[swapIndex],
                leftExtension = null,
                rightExtension = null,
                revision = revision
            )
        }
    }

    private inline fun sampleRegion(
        fb: J2meFramebuffer,
        outW: Int,
        outH: Int,
        smoothBuf: FloatArray,
        temporalAlpha: Float,
        blurAmount: Float,
        targetBitmap: Bitmap,
        srcXMapper: (gx: Int, gw: Int, srcW: Int) -> Int,
        srcYMapper: (gy: Int, gh: Int, srcH: Int) -> Int
    ) {
        val pixels = fb.pixels
        val srcW = fb.width
        val srcH = fb.height
        val invAlpha = 1f - temporalAlpha
        val crispCapture = blurAmount <= 0.04f

        // 1. Sample mirrored edge pixels (direct crisp sampling at blur=0, 2x2 area average otherwise)
        var idx3 = 0
        for (gy in 0 until outH) {
            val cy = srcYMapper(gy, outH, srcH).coerceIn(0, srcH - 1)
            val cy2 = (cy + 1).coerceAtMost(srcH - 1)
            val rowOff = cy * srcW
            val rowOff2 = cy2 * srcW
            for (gx in 0 until outW) {
                val cx = srcXMapper(gx, outW, srcW).coerceIn(0, srcW - 1)
                val r: Float
                val g: Float
                val b: Float
                if (crispCapture) {
                    val px = pixels[rowOff + cx]
                    r = ((px ushr 16) and 0xFF).toFloat()
                    g = ((px ushr 8) and 0xFF).toFloat()
                    b = (px and 0xFF).toFloat()
                } else {
                    val cx2 = (cx + 1).coerceAtMost(srcW - 1)
                    val p0 = pixels[rowOff + cx]
                    val p1 = pixels[rowOff + cx2]
                    val p2 = pixels[rowOff2 + cx]
                    val p3 = pixels[rowOff2 + cx2]
                    r = (((p0 ushr 16) and 0xFF) + ((p1 ushr 16) and 0xFF) + ((p2 ushr 16) and 0xFF) + ((p3 ushr 16) and 0xFF)) * 0.25f
                    g = (((p0 ushr 8) and 0xFF) + ((p1 ushr 8) and 0xFF) + ((p2 ushr 8) and 0xFF) + ((p3 ushr 8) and 0xFF)) * 0.25f
                    b = ((p0 and 0xFF) + (p1 and 0xFF) + (p2 and 0xFF) + (p3 and 0xFF)) * 0.25f
                }

                if (temporalAlpha >= 0.999f) {
                    smoothBuf[idx3] = r
                    smoothBuf[idx3 + 1] = g
                    smoothBuf[idx3 + 2] = b
                } else {
                    smoothBuf[idx3] = smoothBuf[idx3] * invAlpha + r * temporalAlpha
                    smoothBuf[idx3 + 1] = smoothBuf[idx3 + 1] * invAlpha + g * temporalAlpha
                    smoothBuf[idx3 + 2] = smoothBuf[idx3 + 2] * invAlpha + b * temporalAlpha
                }
                idx3 += 3
            }
        }

        // 2. Copy smoothed buffer to blurA and apply continuous separable Gaussian blur proportional to blurAmount
        val totalFloats = outW * outH * 3
        System.arraycopy(smoothBuf, 0, blurA, 0, totalFloats)
        applyContinuousBlur(blurA, blurB, outW, outH, blurAmount)

        // 3. Apply YouTube-style cinema vibrance & natural exposure (keeps dark scenes genuinely dark)
        val totalPixels = outW * outH
        val satBoost = 1.12f + 0.22f * blurAmount
        val expBoost = 1.04f + 0.08f * blurAmount
        var p3 = 0
        for (i in 0 until totalPixels) {
            val r = blurA[p3]
            val g = blurA[p3 + 1]
            val b = blurA[p3 + 2]
            val lum = r * 0.299f + g * 0.587f + b * 0.114f
            val nr = ((lum + (r - lum) * satBoost) * expBoost).toInt().coerceIn(0, 255)
            val ng = ((lum + (g - lum) * satBoost) * expBoost).toInt().coerceIn(0, 255)
            val nb = ((lum + (b - lum) * satBoost) * expBoost).toInt().coerceIn(0, 255)
            argbScratch[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            p3 += 3
        }

        targetBitmap.setPixels(argbScratch, 0, outW, 0, 0, outW, outH)
    }
}

/**
 * Ultra-fast sub-millisecond color extractor that samples the active J2ME framebuffer
 * to synthesize a harmonious Live Ambient Theme behind the virtual controls.
 */
object AmbientColorExtractor {

    fun extract(framebuffer: J2meFramebuffer): AmbientPalette {
        val pixels = framebuffer.pixels
        val w = framebuffer.width
        val h = framebuffer.height

        var topR = 0L; var topG = 0L; var topB = 0L; var topCount = 0
        var botR = 0L; var botG = 0L; var botB = 0L; var botCount = 0
        var bestSatScore = -1f
        var accentR = 176; var accentG = 37; var accentB = 201
        var bestDockScore = -1f
        var dockR = 26; var dockG = 155; var dockB = 232

        val stepX = max(8, w / 16)
        val stepY = max(8, h / 16)

        var y = stepY / 2
        while (y < h) {
            val rowOffset = y * w
            val isBottomHalf = y >= h / 2
            var x = stepX / 2
            while (x < w) {
                val argb = pixels[rowOffset + x]
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF

                if (isBottomHalf) {
                    botR += r; botG += g; botB += b; botCount++
                } else {
                    topR += r; topG += g; topB += b; topCount++
                }

                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val chroma = (maxC - minC).toFloat()
                val lum = (r * 0.299f + g * 0.587f + b * 0.114f)

                val satScore = chroma * 1.4f + (if (lum in 45f..225f) 40f else 0f)
                if (satScore > bestSatScore) {
                    bestSatScore = satScore
                    accentR = r; accentG = g; accentB = b
                }

                if (x < w / 2) {
                    val dockScore = chroma + (b * 0.25f) + (g * 0.15f)
                    if (dockScore > bestDockScore) {
                        bestDockScore = dockScore
                        dockR = r; dockG = g; dockB = b
                    }
                }
                x += stepX
            }
            y += stepY
        }

        val avgTop = liftAmbientTone(
            r = if (topCount > 0) (topR / topCount).toInt() else 83,
            g = if (topCount > 0) (topG / topCount).toInt() else 140,
            b = if (topCount > 0) (topB / topCount).toInt() else 230
        )
        val avgBot = liftAmbientTone(
            r = if (botCount > 0) (botR / botCount).toInt() else 140,
            g = if (botCount > 0) (botG / botCount).toInt() else 114,
            b = if (botCount > 0) (botB / botCount).toInt() else 209
        )
        val dockCol = boostVibrance(dockR, dockG, dockB, minBright = 75)
        val accentCol = boostVibrance(accentR, accentG, accentB, minBright = 95)

        return AmbientPalette(
            topColor = avgTop,
            bottomColor = avgBot,
            dockHighlight = dockCol,
            accentGlow = accentCol
        )
    }

    private fun liftAmbientTone(r: Int, g: Int, b: Int): Color {
        val boost = if (r + g + b < 140) 48 else 18
        val nr = (r + boost).coerceIn(32, 215)
        val ng = (g + boost).coerceIn(32, 215)
        val nb = (b + boost + 12).coerceIn(48, 232)
        return Color(nr, ng, nb, 255)
    }

    private fun boostVibrance(r: Int, g: Int, b: Int, minBright: Int): Color {
        val avg = (r + g + b) / 3
        val sr = (avg + ((r - avg) * 1.45f).toInt()).coerceIn(minBright / 2, 245)
        val sg = (avg + ((g - avg) * 1.45f).toInt()).coerceIn(minBright / 2, 245)
        val sb = (avg + ((b - avg) * 1.45f).toInt()).coerceIn(minBright / 2, 245)
        return Color(sr, sg, sb, 255)
    }
}
