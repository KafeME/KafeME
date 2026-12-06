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
 * Zero-allocation, double-buffered Ambient Mode edge sampler:
 * - Native 1:1 mirrored resolution (240x160 portrait, 120x240 landscape) so Light blur = 0%
 *   produces a crisp, patch-free, pixel-aligned mirror reflection of the game screen
 * - Frame-rate-independent exponential Light smoothing: alpha = 1 - exp(-dt / tau), with 0s = instant tracking
 * - On Android 12+ (API 31+), hardware-accelerated GPU RenderEffect blur handles Light blur smoothly
 *   at full native resolution with zero CPU blur overhead; on Android 11 (API 30), uses a fast
 *   area-averaged multi-pass separable Gaussian blur fallback when blur > 0%.
 */
class AmbientEdgeSampler {

    companion object {
        // Native 1:1 resolution matching 240x320 (portrait) and 320x240 (landscape) framebuffers
        // Used only when Light blur <= 1% (pixel-aligned crisp mirror reflection)
        private const val PORTRAIT_NATIVE_W = 240
        private const val PORTRAIT_NATIVE_H = 160
        private const val LAND_NATIVE_W = 120
        private const val LAND_NATIVE_H = 240

        // Compact blurred-mode buffers on API 31+ (16x fewer pixels processed & uploaded to GPU blur!)
        private const val PORTRAIT_GPU_BLUR_W = 60
        private const val PORTRAIT_GPU_BLUR_H = 40
        private const val LAND_GPU_BLUR_W = 32
        private const val LAND_GPU_BLUR_H = 60

        // Compact CPU-blur buffers used only on Android 11 (API 30) when blur > 0%
        private const val PORTRAIT_CPU_BLUR_W = 64
        private const val PORTRAIT_CPU_BLUR_H = 44
        private const val LAND_CPU_BLUR_W = 36
        private const val LAND_CPU_BLUR_H = 64

        private const val MAX_CPU_BLUR_PASSES = 9

        /**
         * Generates a crisp, high-resolution preview edge bitmap containing distinct geometric
         * color zones so the Ambient mode settings preview demonstrates Light blur (razor-clean
         * reflection at 0% -> creamy cinema glow at 100%) and Light strength in real time.
         */
        fun createPreviewEdgeBitmap(blurAmount: Float): Bitmap {
            val clampedBlur = blurAmount.coerceIn(0f, 1f)
            val useCpuBlur = Build.VERSION.SDK_INT < Build.VERSION_CODES.S && clampedBlur > 0.01f
            val w = if (useCpuBlur) 96 else 240
            val h = if (useCpuBlur) 48 else 120
            val bufA = FloatArray(w * h * 3)
            val bufB = FloatArray(w * h * 3)
            val pixels = IntArray(w * h)

            var idx = 0
            for (y in 0 until h) {
                val ny = y.toFloat() / max(1, h - 1)
                for (x in 0 until w) {
                    val nx = x.toFloat() / max(1, w - 1)
                    val r: Float
                    val g: Float
                    val b: Float
                    when {
                        // Left cyan/emerald crystal zone
                        nx < 0.30f && ny < 0.72f -> {
                            r = 24f; g = 212f; b = 235f
                        }
                        // Center-left warm amber/coral burst
                        nx in 0.30f..0.58f && ((nx - 0.44f) * (nx - 0.44f) + (ny - 0.30f) * (ny - 0.30f) < 0.09f) -> {
                            r = 255f; g = 148f; b = 42f
                        }
                        // Center deep indigo backdrop
                        nx in 0.30f..0.68f -> {
                            r = 72f; g = 82f; b = 228f
                        }
                        // Right magenta/rose pillar
                        nx > 0.68f && ny < 0.80f -> {
                            r = 240f; g = 52f; b = 148f
                        }
                        else -> {
                            r = 26f; g = 38f; b = 88f
                        }
                    }
                    bufA[idx] = r
                    bufA[idx + 1] = g
                    bufA[idx + 2] = b
                    idx += 3
                }
            }

            if (useCpuBlur) {
                applyContinuousBlur(bufA, bufB, w, h, clampedBlur)
            }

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
            val scaledPasses = blurAmount.coerceIn(0f, 1f) * MAX_CPU_BLUR_PASSES
            if (scaledPasses <= 0.001f) return
            val wholePasses = floor(scaledPasses).toInt()
            val frac = scaledPasses - wholePasses

            repeat(wholePasses) {
                runSingleBlurPass(bufA, bufB, outW, outH, step = if (it >= 3) 2 else 1)
            }
            if (frac > 0.01f) {
                val totalFloats = outW * outH * 3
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

    // Native 1:1 mirrored double-buffered bitmaps (allocated lazily only when blur == 0%)
    private val portraitNativeBitmaps by lazy {
        arrayOf(
            Bitmap.createBitmap(PORTRAIT_NATIVE_W, PORTRAIT_NATIVE_H, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(PORTRAIT_NATIVE_W, PORTRAIT_NATIVE_H, Bitmap.Config.ARGB_8888)
        )
    }
    private val leftNativeBitmaps by lazy {
        arrayOf(
            Bitmap.createBitmap(LAND_NATIVE_W, LAND_NATIVE_H, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(LAND_NATIVE_W, LAND_NATIVE_H, Bitmap.Config.ARGB_8888)
        )
    }
    private val rightNativeBitmaps by lazy {
        arrayOf(
            Bitmap.createBitmap(LAND_NATIVE_W, LAND_NATIVE_H, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(LAND_NATIVE_W, LAND_NATIVE_H, Bitmap.Config.ARGB_8888)
        )
    }

    // Smoothed float RGB buffers for native 1:1 mode (lazy)
    private val portraitNativeSmooth by lazy { FloatArray(PORTRAIT_NATIVE_W * PORTRAIT_NATIVE_H * 3) }
    private val leftNativeSmooth by lazy { FloatArray(LAND_NATIVE_W * LAND_NATIVE_H * 3) }
    private val rightNativeSmooth by lazy { FloatArray(LAND_NATIVE_W * LAND_NATIVE_H * 3) }
    private val nativeArgbScratch by lazy {
        IntArray(max(PORTRAIT_NATIVE_W * PORTRAIT_NATIVE_H, LAND_NATIVE_W * LAND_NATIVE_H))
    }

    // Compact blurred-mode buffers for API 31+ (default fast path: 16x fewer pixels)
    private val portraitGpuBlurBitmaps by lazy {
        arrayOf(
            Bitmap.createBitmap(PORTRAIT_GPU_BLUR_W, PORTRAIT_GPU_BLUR_H, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(PORTRAIT_GPU_BLUR_W, PORTRAIT_GPU_BLUR_H, Bitmap.Config.ARGB_8888)
        )
    }
    private val leftGpuBlurBitmaps by lazy {
        arrayOf(
            Bitmap.createBitmap(LAND_GPU_BLUR_W, LAND_GPU_BLUR_H, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(LAND_GPU_BLUR_W, LAND_GPU_BLUR_H, Bitmap.Config.ARGB_8888)
        )
    }
    private val rightGpuBlurBitmaps by lazy {
        arrayOf(
            Bitmap.createBitmap(LAND_GPU_BLUR_W, LAND_GPU_BLUR_H, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(LAND_GPU_BLUR_W, LAND_GPU_BLUR_H, Bitmap.Config.ARGB_8888)
        )
    }
    private val portraitGpuBlurSmooth by lazy { FloatArray(PORTRAIT_GPU_BLUR_W * PORTRAIT_GPU_BLUR_H * 3) }
    private val leftGpuBlurSmooth by lazy { FloatArray(LAND_GPU_BLUR_W * LAND_GPU_BLUR_H * 3) }
    private val rightGpuBlurSmooth by lazy { FloatArray(LAND_GPU_BLUR_W * LAND_GPU_BLUR_H * 3) }
    private val gpuBlurArgbScratch by lazy {
        IntArray(max(PORTRAIT_GPU_BLUR_W * PORTRAIT_GPU_BLUR_H, LAND_GPU_BLUR_W * LAND_GPU_BLUR_H))
    }

    // API 30 CPU-blur fallback buffers (allocated lazily only on Android 11)
    private val portraitCpuBlurBitmaps by lazy {
        arrayOf(
            Bitmap.createBitmap(PORTRAIT_CPU_BLUR_W, PORTRAIT_CPU_BLUR_H, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(PORTRAIT_CPU_BLUR_W, PORTRAIT_CPU_BLUR_H, Bitmap.Config.ARGB_8888)
        )
    }
    private val leftCpuBlurBitmaps by lazy {
        arrayOf(
            Bitmap.createBitmap(LAND_CPU_BLUR_W, LAND_CPU_BLUR_H, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(LAND_CPU_BLUR_W, LAND_CPU_BLUR_H, Bitmap.Config.ARGB_8888)
        )
    }
    private val rightCpuBlurBitmaps by lazy {
        arrayOf(
            Bitmap.createBitmap(LAND_CPU_BLUR_W, LAND_CPU_BLUR_H, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(LAND_CPU_BLUR_W, LAND_CPU_BLUR_H, Bitmap.Config.ARGB_8888)
        )
    }
    private val portraitCpuBlurSmooth by lazy { FloatArray(PORTRAIT_CPU_BLUR_W * PORTRAIT_CPU_BLUR_H * 3) }
    private val leftCpuBlurSmooth by lazy { FloatArray(LAND_CPU_BLUR_W * LAND_CPU_BLUR_H * 3) }
    private val rightCpuBlurSmooth by lazy { FloatArray(LAND_CPU_BLUR_W * LAND_CPU_BLUR_H * 3) }
    private val cpuBlurMaxCells = max(PORTRAIT_CPU_BLUR_W * PORTRAIT_CPU_BLUR_H, LAND_CPU_BLUR_W * LAND_CPU_BLUR_H)
    private val cpuBlurA by lazy { FloatArray(cpuBlurMaxCells * 3) }
    private val cpuBlurB by lazy { FloatArray(cpuBlurMaxCells * 3) }
    private val cpuBlurArgbScratch by lazy { IntArray(cpuBlurMaxCells) }

    // Reusable source pixel capture buffer for zero-contention Bitmap sampling
    private var capturedPixels: IntArray = IntArray(0)
    private var capturedW: Int = 0
    private var capturedH: Int = 0

    private var portraitInitialized = false
    private var landscapeInitialized = false
    // Mode codes: 0 = native 1:1, 1 = compact GPU blur, 2 = compact CPU blur
    private var lastPortraitMode = -1
    private var lastLandscapeMode = -1
    private var swapIndex = 0
    private var revision = 0L

    /**
     * Copies raw ARGB pixels out of [bitmap] into the sampler's reusable scratch array.
     * Caller should hold `synchronized(bitmap)` during this brief copy, then call
     * [sampleCaptured] and [extractCapturedPalette] outside the lock.
     */
    fun captureBitmapPixels(bitmap: Bitmap): Boolean {
        if (bitmap.isRecycled) return false
        val w = bitmap.width
        val h = bitmap.height
        val needed = w * h
        if (needed <= 0) return false
        if (capturedPixels.size < needed) {
            capturedPixels = IntArray(needed)
        }
        bitmap.getPixels(capturedPixels, 0, w, 0, 0, w, h)
        capturedW = w
        capturedH = h
        return true
    }

    fun sampleCaptured(
        isLandscape: Boolean,
        dtSeconds: Float = 0.05f,
        smoothingSeconds: Float = 0.20f,
        blurAmount: Float = 0.25f,
        immediate: Boolean = false
    ): AmbientEdgeFrames = samplePixels(
        pixels = capturedPixels,
        srcW = capturedW,
        srcH = capturedH,
        isLandscape = isLandscape,
        dtSeconds = dtSeconds,
        smoothingSeconds = smoothingSeconds,
        blurAmount = blurAmount,
        immediate = immediate
    )

    fun extractCapturedPalette(): AmbientPalette =
        AmbientColorExtractor.extractFromPixels(capturedPixels, capturedW, capturedH)

    fun sample(
        framebuffer: J2meFramebuffer,
        isLandscape: Boolean,
        dtSeconds: Float = 0.05f,
        smoothingSeconds: Float = 0.20f,
        blurAmount: Float = 0.25f,
        immediate: Boolean = false
    ): AmbientEdgeFrames {
        framebuffer.syncPixelsFromSkia()
        return samplePixels(
            pixels = framebuffer.pixels,
            srcW = framebuffer.width,
            srcH = framebuffer.height,
            isLandscape = isLandscape,
            dtSeconds = dtSeconds,
            smoothingSeconds = smoothingSeconds,
            blurAmount = blurAmount,
            immediate = immediate
        )
    }

    private fun samplePixels(
        pixels: IntArray,
        srcW: Int,
        srcH: Int,
        isLandscape: Boolean,
        dtSeconds: Float,
        smoothingSeconds: Float,
        blurAmount: Float,
        immediate: Boolean
    ): AmbientEdgeFrames {
        if (srcW <= 0 || srcH <= 0 || pixels.size < srcW * srcH) {
            return AmbientEdgeFrames(revision = revision)
        }
        swapIndex = 1 - swapIndex
        revision++

        // Frame-rate-independent exponential smoothing:
        // smoothingSeconds == 0 -> alpha = 1f (instant zero-lag tracking)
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
        val mode = when {
            clampedBlur <= 0.01f -> 0
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> 2
            else -> 1
        }

        return if (isLandscape) {
            val modeChanged = mode != lastLandscapeMode
            val alpha = if (immediate || !landscapeInitialized || modeChanged) 1f else computedAlpha
            landscapeInitialized = true
            lastLandscapeMode = mode

            when (mode) {
                2 -> {
                    sampleCpuBlurredRegion(
                        pixels = pixels,
                        srcW = srcW,
                        srcH = srcH,
                        outW = LAND_CPU_BLUR_W,
                        outH = LAND_CPU_BLUR_H,
                        smoothBuf = leftCpuBlurSmooth,
                        temporalAlpha = alpha,
                        blurAmount = clampedBlur,
                        targetBitmap = leftCpuBlurBitmaps[swapIndex],
                        isPortraitBottom = false,
                        isLandscapeLeft = true
                    )
                    sampleCpuBlurredRegion(
                        pixels = pixels,
                        srcW = srcW,
                        srcH = srcH,
                        outW = LAND_CPU_BLUR_W,
                        outH = LAND_CPU_BLUR_H,
                        smoothBuf = rightCpuBlurSmooth,
                        temporalAlpha = alpha,
                        blurAmount = clampedBlur,
                        targetBitmap = rightCpuBlurBitmaps[swapIndex],
                        isPortraitBottom = false,
                        isLandscapeLeft = false
                    )
                    AmbientEdgeFrames(
                        bottomExtension = null,
                        leftExtension = leftCpuBlurBitmaps[swapIndex],
                        rightExtension = rightCpuBlurBitmaps[swapIndex],
                        revision = revision
                    )
                }
                1 -> {
                    sampleCompactGpuBlurRegion(
                        pixels = pixels,
                        srcW = srcW,
                        srcH = srcH,
                        outW = LAND_GPU_BLUR_W,
                        outH = LAND_GPU_BLUR_H,
                        smoothBuf = leftGpuBlurSmooth,
                        temporalAlpha = alpha,
                        blurAmount = clampedBlur,
                        targetBitmap = leftGpuBlurBitmaps[swapIndex],
                        isPortraitBottom = false,
                        isLandscapeLeft = true
                    )
                    sampleCompactGpuBlurRegion(
                        pixels = pixels,
                        srcW = srcW,
                        srcH = srcH,
                        outW = LAND_GPU_BLUR_W,
                        outH = LAND_GPU_BLUR_H,
                        smoothBuf = rightGpuBlurSmooth,
                        temporalAlpha = alpha,
                        blurAmount = clampedBlur,
                        targetBitmap = rightGpuBlurBitmaps[swapIndex],
                        isPortraitBottom = false,
                        isLandscapeLeft = false
                    )
                    AmbientEdgeFrames(
                        bottomExtension = null,
                        leftExtension = leftGpuBlurBitmaps[swapIndex],
                        rightExtension = rightGpuBlurBitmaps[swapIndex],
                        revision = revision
                    )
                }
                else -> {
                    sampleNativeRegion(
                        pixels = pixels,
                        srcW = srcW,
                        srcH = srcH,
                        outW = LAND_NATIVE_W,
                        outH = LAND_NATIVE_H,
                        smoothBuf = leftNativeSmooth,
                        temporalAlpha = alpha,
                        blurAmount = clampedBlur,
                        targetBitmap = leftNativeBitmaps[swapIndex],
                        isPortraitBottom = false,
                        isLandscapeLeft = true
                    )
                    sampleNativeRegion(
                        pixels = pixels,
                        srcW = srcW,
                        srcH = srcH,
                        outW = LAND_NATIVE_W,
                        outH = LAND_NATIVE_H,
                        smoothBuf = rightNativeSmooth,
                        temporalAlpha = alpha,
                        blurAmount = clampedBlur,
                        targetBitmap = rightNativeBitmaps[swapIndex],
                        isPortraitBottom = false,
                        isLandscapeLeft = false
                    )
                    AmbientEdgeFrames(
                        bottomExtension = null,
                        leftExtension = leftNativeBitmaps[swapIndex],
                        rightExtension = rightNativeBitmaps[swapIndex],
                        revision = revision
                    )
                }
            }
        } else {
            val modeChanged = mode != lastPortraitMode
            val alpha = if (immediate || !portraitInitialized || modeChanged) 1f else computedAlpha
            portraitInitialized = true
            lastPortraitMode = mode

            when (mode) {
                2 -> {
                    sampleCpuBlurredRegion(
                        pixels = pixels,
                        srcW = srcW,
                        srcH = srcH,
                        outW = PORTRAIT_CPU_BLUR_W,
                        outH = PORTRAIT_CPU_BLUR_H,
                        smoothBuf = portraitCpuBlurSmooth,
                        temporalAlpha = alpha,
                        blurAmount = clampedBlur,
                        targetBitmap = portraitCpuBlurBitmaps[swapIndex],
                        isPortraitBottom = true,
                        isLandscapeLeft = false
                    )
                    AmbientEdgeFrames(
                        bottomExtension = portraitCpuBlurBitmaps[swapIndex],
                        leftExtension = null,
                        rightExtension = null,
                        revision = revision
                    )
                }
                1 -> {
                    sampleCompactGpuBlurRegion(
                        pixels = pixels,
                        srcW = srcW,
                        srcH = srcH,
                        outW = PORTRAIT_GPU_BLUR_W,
                        outH = PORTRAIT_GPU_BLUR_H,
                        smoothBuf = portraitGpuBlurSmooth,
                        temporalAlpha = alpha,
                        blurAmount = clampedBlur,
                        targetBitmap = portraitGpuBlurBitmaps[swapIndex],
                        isPortraitBottom = true,
                        isLandscapeLeft = false
                    )
                    AmbientEdgeFrames(
                        bottomExtension = portraitGpuBlurBitmaps[swapIndex],
                        leftExtension = null,
                        rightExtension = null,
                        revision = revision
                    )
                }
                else -> {
                    sampleNativeRegion(
                        pixels = pixels,
                        srcW = srcW,
                        srcH = srcH,
                        outW = PORTRAIT_NATIVE_W,
                        outH = PORTRAIT_NATIVE_H,
                        smoothBuf = portraitNativeSmooth,
                        temporalAlpha = alpha,
                        blurAmount = clampedBlur,
                        targetBitmap = portraitNativeBitmaps[swapIndex],
                        isPortraitBottom = true,
                        isLandscapeLeft = false
                    )
                    AmbientEdgeFrames(
                        bottomExtension = portraitNativeBitmaps[swapIndex],
                        leftExtension = null,
                        rightExtension = null,
                        revision = revision
                    )
                }
            }
        }
    }

    /**
     * Compact 2x2 area-averaged edge capture (60x40 portrait / 32x60 landscape) for API 31+
     * blurred ambient mode. 16x fewer pixels than 1:1 native mode, slashes CPU smoothing and
     * GPU RenderEffect blur bandwidth while looking identically smooth once blurred.
     */
    private fun sampleCompactGpuBlurRegion(
        pixels: IntArray,
        srcW: Int,
        srcH: Int,
        outW: Int,
        outH: Int,
        smoothBuf: FloatArray,
        temporalAlpha: Float,
        blurAmount: Float,
        targetBitmap: Bitmap,
        isPortraitBottom: Boolean,
        isLandscapeLeft: Boolean
    ) {
        val instant = temporalAlpha >= 0.999f
        val invAlpha = 1f - temporalAlpha
        val depthFraction = if (isPortraitBottom) 0.50f else 0.375f
        val satBoost = 1.0f + 0.24f * blurAmount
        val expBoost = 1.0f + 0.08f * blurAmount
        val outWDiv = max(1, outW - 1).toFloat()
        val outHDiv = max(1, outH - 1).toFloat()

        var dstIdx = 0
        var idx3 = 0
        for (gy in 0 until outH) {
            val cy = if (isPortraitBottom) {
                val dist = gy.toFloat() / outHDiv
                ((1f - dist * depthFraction) * (srcH - 1)).toInt().coerceIn(0, srcH - 1)
            } else {
                (gy.toFloat() / outHDiv * (srcH - 1)).toInt().coerceIn(0, srcH - 1)
            }
            val cy2 = (cy + 1).coerceAtMost(srcH - 1)
            val rowOff = cy * srcW
            val rowOff2 = cy2 * srcW

            for (gx in 0 until outW) {
                val cx = when {
                    isPortraitBottom -> (gx.toFloat() / outWDiv * (srcW - 1)).toInt().coerceIn(0, srcW - 1)
                    isLandscapeLeft -> {
                        val dist = (outW - 1 - gx).toFloat() / outWDiv
                        (dist * depthFraction * (srcW - 1)).toInt().coerceIn(0, srcW - 1)
                    }
                    else -> {
                        val dist = gx.toFloat() / outWDiv
                        ((1f - dist * depthFraction) * (srcW - 1)).toInt().coerceIn(0, srcW - 1)
                    }
                }
                val cx2 = (cx + 1).coerceAtMost(srcW - 1)
                val p0 = pixels[rowOff + cx]
                val p1 = pixels[rowOff + cx2]
                val p2 = pixels[rowOff2 + cx]
                val p3 = pixels[rowOff2 + cx2]
                val sr = (((p0 ushr 16) and 0xFF) + ((p1 ushr 16) and 0xFF) + ((p2 ushr 16) and 0xFF) + ((p3 ushr 16) and 0xFF)) * 0.25f
                val sg = (((p0 ushr 8) and 0xFF) + ((p1 ushr 8) and 0xFF) + ((p2 ushr 8) and 0xFF) + ((p3 ushr 8) and 0xFF)) * 0.25f
                val sb = ((p0 and 0xFF) + (p1 and 0xFF) + (p2 and 0xFF) + (p3 and 0xFF)) * 0.25f

                val r: Float
                val g: Float
                val b: Float
                if (instant) {
                    r = sr; g = sg; b = sb
                    smoothBuf[idx3] = r
                    smoothBuf[idx3 + 1] = g
                    smoothBuf[idx3 + 2] = b
                } else {
                    r = smoothBuf[idx3] * invAlpha + sr * temporalAlpha
                    g = smoothBuf[idx3 + 1] * invAlpha + sg * temporalAlpha
                    b = smoothBuf[idx3 + 2] * invAlpha + sb * temporalAlpha
                    smoothBuf[idx3] = r
                    smoothBuf[idx3 + 1] = g
                    smoothBuf[idx3 + 2] = b
                }
                val lum = r * 0.299f + g * 0.587f + b * 0.114f
                val nr = ((lum + (r - lum) * satBoost) * expBoost).toInt().coerceIn(0, 255)
                val ng = ((lum + (g - lum) * satBoost) * expBoost).toInt().coerceIn(0, 255)
                val nb = ((lum + (b - lum) * satBoost) * expBoost).toInt().coerceIn(0, 255)
                gpuBlurArgbScratch[dstIdx++] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
                idx3 += 3
            }
        }
        targetBitmap.setPixels(gpuBlurArgbScratch, 0, outW, 0, 0, outW, outH)
    }

    /**
     * Exact 1:1 native pixel mirror capture (240x160 portrait / 120x240 landscape).
     * Eliminates low-res downsampling patches completely when Light blur = 0%.
     */
    private fun sampleNativeRegion(
        pixels: IntArray,
        srcW: Int,
        srcH: Int,
        outW: Int,
        outH: Int,
        smoothBuf: FloatArray,
        temporalAlpha: Float,
        blurAmount: Float,
        targetBitmap: Bitmap,
        isPortraitBottom: Boolean,
        isLandscapeLeft: Boolean
    ) {
        val instant = temporalAlpha >= 0.999f
        val unblurred = blurAmount <= 0.01f
        val invAlpha = 1f - temporalAlpha

        // At blur = 0%, preserve exact original game colors (zero saturation/exposure patch distortion).
        // As blur rises toward 100%, gently lift vibrance so heavily diffused ambient glow stays vivid.
        val satBoost = if (unblurred) 1.0f else (1.0f + 0.24f * blurAmount)
        val expBoost = if (unblurred) 1.0f else (1.0f + 0.08f * blurAmount)

        // Ultra-fast direct 1:1 copy when instant tracking + unblurred reflection
        if (instant && unblurred) {
            var dstIdx = 0
            if (isPortraitBottom) {
                for (gy in 0 until outH) {
                    val sy = (srcH - 1 - gy).coerceIn(0, srcH - 1)
                    val rowOff = sy * srcW
                    if (srcW == outW) {
                        for (gx in 0 until outW) {
                            val argb = pixels[rowOff + gx] or (0xFF shl 24)
                            nativeArgbScratch[dstIdx] = argb
                            val s3 = dstIdx * 3
                            smoothBuf[s3] = ((argb ushr 16) and 0xFF).toFloat()
                            smoothBuf[s3 + 1] = ((argb ushr 8) and 0xFF).toFloat()
                            smoothBuf[s3 + 2] = (argb and 0xFF).toFloat()
                            dstIdx++
                        }
                    } else {
                        for (gx in 0 until outW) {
                            val sx = (gx * (srcW - 1) / max(1, outW - 1)).coerceIn(0, srcW - 1)
                            val argb = pixels[rowOff + sx] or (0xFF shl 24)
                            nativeArgbScratch[dstIdx] = argb
                            val s3 = dstIdx * 3
                            smoothBuf[s3] = ((argb ushr 16) and 0xFF).toFloat()
                            smoothBuf[s3 + 1] = ((argb ushr 8) and 0xFF).toFloat()
                            smoothBuf[s3 + 2] = (argb and 0xFF).toFloat()
                            dstIdx++
                        }
                    }
                }
            } else {
                for (gy in 0 until outH) {
                    val sy = if (srcH == outH) gy else (gy * (srcH - 1) / max(1, outH - 1)).coerceIn(0, srcH - 1)
                    val rowOff = sy * srcW
                    for (gx in 0 until outW) {
                        val sx = if (isLandscapeLeft) {
                            (outW - 1 - gx).coerceIn(0, srcW - 1)
                        } else {
                            (srcW - 1 - gx).coerceIn(0, srcW - 1)
                        }
                        val argb = pixels[rowOff + sx] or (0xFF shl 24)
                        nativeArgbScratch[dstIdx] = argb
                        val s3 = dstIdx * 3
                        smoothBuf[s3] = ((argb ushr 16) and 0xFF).toFloat()
                        smoothBuf[s3 + 1] = ((argb ushr 8) and 0xFF).toFloat()
                        smoothBuf[s3 + 2] = (argb and 0xFF).toFloat()
                        dstIdx++
                    }
                }
            }
            targetBitmap.setPixels(nativeArgbScratch, 0, outW, 0, 0, outW, outH)
            return
        }

        // General native 1:1 path (supports temporal smoothing and optional blur vibrance lift)
        var dstIdx = 0
        var idx3 = 0
        for (gy in 0 until outH) {
            val sy = if (isPortraitBottom) {
                (srcH - 1 - gy).coerceIn(0, srcH - 1)
            } else {
                if (srcH == outH) gy else (gy * (srcH - 1) / max(1, outH - 1)).coerceIn(0, srcH - 1)
            }
            val rowOff = sy * srcW
            for (gx in 0 until outW) {
                val sx = when {
                    isPortraitBottom -> if (srcW == outW) gx else (gx * (srcW - 1) / max(1, outW - 1)).coerceIn(0, srcW - 1)
                    isLandscapeLeft -> (outW - 1 - gx).coerceIn(0, srcW - 1)
                    else -> (srcW - 1 - gx).coerceIn(0, srcW - 1)
                }
                val px = pixels[rowOff + sx]
                val sr = ((px ushr 16) and 0xFF).toFloat()
                val sg = ((px ushr 8) and 0xFF).toFloat()
                val sb = (px and 0xFF).toFloat()

                val r: Float
                val g: Float
                val b: Float
                if (instant) {
                    r = sr; g = sg; b = sb
                    smoothBuf[idx3] = r
                    smoothBuf[idx3 + 1] = g
                    smoothBuf[idx3 + 2] = b
                } else {
                    r = smoothBuf[idx3] * invAlpha + sr * temporalAlpha
                    g = smoothBuf[idx3 + 1] * invAlpha + sg * temporalAlpha
                    b = smoothBuf[idx3 + 2] * invAlpha + sb * temporalAlpha
                    smoothBuf[idx3] = r
                    smoothBuf[idx3 + 1] = g
                    smoothBuf[idx3 + 2] = b
                }

                if (unblurred) {
                    val nr = r.toInt().coerceIn(0, 255)
                    val ng = g.toInt().coerceIn(0, 255)
                    val nb = b.toInt().coerceIn(0, 255)
                    nativeArgbScratch[dstIdx] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
                } else {
                    val lum = r * 0.299f + g * 0.587f + b * 0.114f
                    val nr = ((lum + (r - lum) * satBoost) * expBoost).toInt().coerceIn(0, 255)
                    val ng = ((lum + (g - lum) * satBoost) * expBoost).toInt().coerceIn(0, 255)
                    val nb = ((lum + (b - lum) * satBoost) * expBoost).toInt().coerceIn(0, 255)
                    nativeArgbScratch[dstIdx] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
                }
                dstIdx++
                idx3 += 3
            }
        }
        targetBitmap.setPixels(nativeArgbScratch, 0, outW, 0, 0, outW, outH)
    }

    /**
     * Android 11 (API 30) fallback for Light blur > 0%: area-averages the mirrored edge region
     * cleanly into a compact buffer and applies continuous separable Gaussian blur.
     */
    private fun sampleCpuBlurredRegion(
        pixels: IntArray,
        srcW: Int,
        srcH: Int,
        outW: Int,
        outH: Int,
        smoothBuf: FloatArray,
        temporalAlpha: Float,
        blurAmount: Float,
        targetBitmap: Bitmap,
        isPortraitBottom: Boolean,
        isLandscapeLeft: Boolean
    ) {
        val invAlpha = 1f - temporalAlpha
        val depthFraction = if (isPortraitBottom) 0.50f else 0.375f

        var idx3 = 0
        for (gy in 0 until outH) {
            val cy = if (isPortraitBottom) {
                val dist = gy.toFloat() / max(1, outH - 1).toFloat()
                ((1f - dist * depthFraction) * (srcH - 1)).toInt().coerceIn(0, srcH - 1)
            } else {
                (gy.toFloat() / max(1, outH - 1).toFloat() * (srcH - 1)).toInt().coerceIn(0, srcH - 1)
            }
            val cy2 = (cy + 1).coerceAtMost(srcH - 1)
            val rowOff = cy * srcW
            val rowOff2 = cy2 * srcW

            for (gx in 0 until outW) {
                val cx = when {
                    isPortraitBottom -> (gx.toFloat() / max(1, outW - 1).toFloat() * (srcW - 1)).toInt().coerceIn(0, srcW - 1)
                    isLandscapeLeft -> {
                        val dist = (outW - 1 - gx).toFloat() / max(1, outW - 1).toFloat()
                        (dist * depthFraction * (srcW - 1)).toInt().coerceIn(0, srcW - 1)
                    }
                    else -> {
                        val dist = gx.toFloat() / max(1, outW - 1).toFloat()
                        ((1f - dist * depthFraction) * (srcW - 1)).toInt().coerceIn(0, srcW - 1)
                    }
                }
                val cx2 = (cx + 1).coerceAtMost(srcW - 1)
                val p0 = pixels[rowOff + cx]
                val p1 = pixels[rowOff + cx2]
                val p2 = pixels[rowOff2 + cx]
                val p3 = pixels[rowOff2 + cx2]
                val r = (((p0 ushr 16) and 0xFF) + ((p1 ushr 16) and 0xFF) + ((p2 ushr 16) and 0xFF) + ((p3 ushr 16) and 0xFF)) * 0.25f
                val g = (((p0 ushr 8) and 0xFF) + ((p1 ushr 8) and 0xFF) + ((p2 ushr 8) and 0xFF) + ((p3 ushr 8) and 0xFF)) * 0.25f
                val b = ((p0 and 0xFF) + (p1 and 0xFF) + (p2 and 0xFF) + (p3 and 0xFF)) * 0.25f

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

        val totalFloats = outW * outH * 3
        System.arraycopy(smoothBuf, 0, cpuBlurA, 0, totalFloats)
        applyContinuousBlur(cpuBlurA, cpuBlurB, outW, outH, blurAmount)

        val totalPixels = outW * outH
        val satBoost = 1.0f + 0.24f * blurAmount
        val expBoost = 1.0f + 0.08f * blurAmount
        var p3 = 0
        for (i in 0 until totalPixels) {
            val r = cpuBlurA[p3]
            val g = cpuBlurA[p3 + 1]
            val b = cpuBlurA[p3 + 2]
            val lum = r * 0.299f + g * 0.587f + b * 0.114f
            val nr = ((lum + (r - lum) * satBoost) * expBoost).toInt().coerceIn(0, 255)
            val ng = ((lum + (g - lum) * satBoost) * expBoost).toInt().coerceIn(0, 255)
            val nb = ((lum + (b - lum) * satBoost) * expBoost).toInt().coerceIn(0, 255)
            cpuBlurArgbScratch[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            p3 += 3
        }

        targetBitmap.setPixels(cpuBlurArgbScratch, 0, outW, 0, 0, outW, outH)
    }
}

/**
 * Ultra-fast sub-millisecond color extractor that samples the active J2ME framebuffer
 * to synthesize a harmonious Live Ambient Theme behind the virtual controls.
 */
object AmbientColorExtractor {

    fun extract(framebuffer: J2meFramebuffer): AmbientPalette {
        framebuffer.syncPixelsFromSkia()
        return extractFromPixels(framebuffer.pixels, framebuffer.width, framebuffer.height)
    }

    fun extractFromPixels(pixels: IntArray, w: Int, h: Int): AmbientPalette {
        if (w <= 0 || h <= 0 || pixels.size < w * h) return AmbientPalette()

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
