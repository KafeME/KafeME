package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * High-performance J2ME-Loader-style framebuffer backed by Android's native Skia
 * [Bitmap] + [Canvas] pipeline on device (ARM NEON accelerated blitting, Matrix
 * transforms, clipping, and Porter-Duff compositing), with an automatic pure-Kotlin
 * [IntArray] software fallback for headless JVM unit tests.
 *
 * Primary display framebuffers are strictly locked to 240x320 or 320x240;
 * offscreen mutable MIDP Image buffers can be created via [createOffscreen].
 */
class J2meFramebuffer private constructor(
    val width: Int,
    val height: Int,
    @Suppress("UNUSED_PARAMETER") allowArbitrarySize: Boolean,
    private val hasAlphaChannel: Boolean = false
) {
    constructor(width: Int, height: Int) : this(width, height, false, false) {
        require(
            (width == 240 && height == 320) || (width == 320 && height == 240)
        ) {
            "KafeME strictly enforces 240x320 portrait or 320x240 landscape resolution (got ${width}x${height})."
        }
    }

    val pixels: IntArray = IntArray(width * height)

    /**
     * Native Android Skia backing surface (null on headless JVM unit tests where android.jar is stubbed).
     */
    internal val backingBitmap: Bitmap? = runCatching {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    }.getOrNull()

    private val skiaCanvas: Canvas? = backingBitmap?.let { bmp ->
        runCatching { Canvas(bmp) }.getOrNull()
    }

    val useSkia: Boolean = backingBitmap != null && skiaCanvas != null

    private val baseSaveCount: Int = if (useSkia) skiaCanvas!!.save() else 0
    private val srcXfermode: PorterDuffXfermode? = if (useSkia) PorterDuffXfermode(PorterDuff.Mode.SRC) else null
    private val clearXfermode: PorterDuffXfermode? = if (useSkia) PorterDuffXfermode(PorterDuff.Mode.CLEAR) else null

    private val fillPaint: Paint? = if (useSkia) Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = false
        isFilterBitmap = false
        isDither = false
    } else null

    private val strokePaint: Paint? = if (useSkia) Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        isAntiAlias = false
        isFilterBitmap = false
        isDither = false
    } else null

    private val alphaBitmapPaint: Paint? = if (useSkia) Paint().apply {
        isAntiAlias = false
        isFilterBitmap = false
        isDither = false
    } else null

    private val opaqueBitmapPaint: Paint? = if (useSkia) Paint().apply {
        isAntiAlias = false
        isFilterBitmap = false
        isDither = false
        xfermode = srcXfermode
    } else null

    private val srcRect: Rect? = if (useSkia) Rect() else null
    private val dstRect: Rect? = if (useSkia) Rect() else null
    private val rectF: RectF? = if (useSkia) RectF() else null
    private val drawMatrix: Matrix? = if (useSkia) Matrix() else null
    private val drawPath: Path? = if (useSkia) Path() else null

    // Cached Skia Paint state to eliminate redundant JNI calls when color/xfermode is unchanged
    private var lastFillColor: Int = 0
    private var lastFillXferId: Int = -1
    private var lastStrokeColor: Int = 0
    private var lastStrokeXferId: Int = -1

    private fun configureFillPaint(color: Int, alpha: Int): Paint {
        val p = fillPaint!!
        if (color != lastFillColor) {
            p.color = color
            lastFillColor = color
        }
        val xferId = when (alpha) {
            255 -> 1
            0 -> 2
            else -> 0
        }
        if (xferId != lastFillXferId) {
            p.xfermode = when (xferId) {
                1 -> srcXfermode
                2 -> clearXfermode
                else -> null
            }
            lastFillXferId = xferId
        }
        return p
    }

    private fun configureStrokePaint(color: Int, alpha: Int): Paint {
        val p = strokePaint!!
        if (color != lastStrokeColor) {
            p.color = color
            lastStrokeColor = color
        }
        val xferId = if (alpha == 255) 1 else 0
        if (xferId != lastStrokeXferId) {
            p.xfermode = if (xferId == 1) srcXfermode else null
            lastStrokeXferId = xferId
        }
        return p
    }

    // Reusable scratch surface for Graphics.drawRGB() -> Skia without full-screen sync
    private var rgbScratchBitmap: Bitmap? = null
    private var rgbScratchPixels: IntArray? = null

    private fun ensureRgbScratchBitmap(minW: Int, minH: Int): Bitmap {
        var scratchBmp = rgbScratchBitmap
        if (scratchBmp == null || scratchBmp.isRecycled || scratchBmp.width < minW || scratchBmp.height < minH) {
            val bw = max(minW, scratchBmp?.width ?: 64)
            val bh = max(minH, scratchBmp?.height ?: 64)
            scratchBmp?.recycle()
            scratchBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            rgbScratchBitmap = scratchBmp
        }
        return scratchBmp!!
    }

    private fun ensureRgbScratchPixels(needed: Int): IntArray {
        var scratchPx = rgbScratchPixels
        if (scratchPx == null || scratchPx.size < needed) {
            scratchPx = IntArray(max(needed, 4096))
            rgbScratchPixels = scratchPx
        }
        return scratchPx
    }

    // Reusable 4-slot Canvas cache for zero-alloc copyToBitmap(target) across a 3-bitmap presentation ring
    private val targetBitmaps = arrayOfNulls<Bitmap>(4)
    private val targetCanvases = arrayOfNulls<Canvas>(4)
    private var nextTargetSlot: Int = 0

    @Volatile
    private var pixelsDirtyFromSkia: Boolean = false

    @Volatile
    private var skiaDirtyFromPixels: Boolean = false

    // Lazy Skia clip/translate sync: avoids JNI restore/save/clipRect churn for off-clip culled draws
    // and consecutive setClip/resetState/translate calls.
    private var skiaClipDirty: Boolean = false
    private var syncedClipX: Int = 0
    private var syncedClipY: Int = 0
    private var syncedClipW: Int = width
    private var syncedClipH: Int = height
    private var syncedTransX: Int = 0
    private var syncedTransY: Int = 0

    var currentColor: Int = 0xFF000000.toInt()
        private set
    var clipX: Int = 0
        private set
    var clipY: Int = 0
        private set
    var clipW: Int = width
        private set
    var clipH: Int = height
        private set
    var translateX: Int = 0
        private set
    var translateY: Int = 0
        private set

    init {
        if (useSkia) {
            skiaCanvas!!.save()
        }
    }

    /**
     * Synchronizes [pixels] from [backingBitmap] if Skia draws occurred since the last sync.
     * Used by AmbientColorExtractor, Image.getRGB(), and ResolutionProbeRecorder.
     */
    fun syncPixelsFromSkia() {
        if (!useSkia || !pixelsDirtyFromSkia) return
        backingBitmap!!.getPixels(pixels, 0, width, 0, 0, width, height)
        pixelsDirtyFromSkia = false
    }

    /**
     * Marks [pixels] as modified directly by caller so Skia will re-upload before the next Skia draw.
     */
    fun markPixelsModified() {
        if (useSkia) {
            skiaDirtyFromPixels = true
            pixelsDirtyFromSkia = false
        }
    }

    internal fun syncSkiaFromPixels() {
        if (!useSkia || !skiaDirtyFromPixels) return
        backingBitmap!!.setPixels(pixels, 0, width, 0, 0, width, height)
        skiaDirtyFromPixels = false
    }

    private fun prepareSkiaWrite() {
        if (skiaDirtyFromPixels) {
            backingBitmap!!.setPixels(pixels, 0, width, 0, 0, width, height)
            skiaDirtyFromPixels = false
        }
        if (skiaClipDirty) {
            if (clipX != syncedClipX || clipY != syncedClipY ||
                clipW != syncedClipW || clipH != syncedClipH ||
                translateX != syncedTransX || translateY != syncedTransY
            ) {
                syncSkiaClipAndTranslate()
            }
            skiaClipDirty = false
        }
        pixelsDirtyFromSkia = true
    }

    private fun syncSkiaClipAndTranslate() {
        if (!useSkia) return
        val c = skiaCanvas!!
        c.restoreToCount(baseSaveCount)
        c.save()
        if (clipX != 0 || clipY != 0 || clipW != width || clipH != height) {
            c.clipRect(clipX, clipY, clipX + clipW, clipY + clipH)
        }
        if (translateX != 0 || translateY != 0) {
            c.translate(translateX.toFloat(), translateY.toFloat())
        }
        syncedClipX = clipX
        syncedClipY = clipY
        syncedClipW = clipW
        syncedClipH = clipH
        syncedTransX = translateX
        syncedTransY = translateY
    }

    fun resetState() {
        val unchanged = translateX == 0 && translateY == 0 &&
            clipX == 0 && clipY == 0 && clipW == width && clipH == height
        translateX = 0
        translateY = 0
        clipX = 0
        clipY = 0
        clipW = width
        clipH = height
        currentColor = 0xFF000000.toInt()
        if (useSkia && !unchanged) {
            skiaClipDirty = true
        }
    }

    fun setColor(rgb: Int) {
        currentColor = rgb or (0xFF shl 24)
    }

    fun setARGBColor(argb: Int) {
        currentColor = argb
    }

    fun setColor(r: Int, g: Int, b: Int) {
        currentColor = (0xFF shl 24) or
            ((r.coerceIn(0, 255)) shl 16) or
            ((g.coerceIn(0, 255)) shl 8) or
            b.coerceIn(0, 255)
    }

    fun setClip(x: Int, y: Int, w: Int, h: Int) {
        val sx = x + translateX
        val sy = y + translateY
        val x0 = sx.coerceIn(0, width)
        val y0 = sy.coerceIn(0, height)
        val x1 = (sx + w).coerceIn(x0, width)
        val y1 = (sy + h).coerceIn(y0, height)
        val newW = x1 - x0
        val newH = y1 - y0
        if (x0 == clipX && y0 == clipY && newW == clipW && newH == clipH) return
        clipX = x0
        clipY = y0
        clipW = newW
        clipH = newH
        if (useSkia) skiaClipDirty = true
    }

    fun clipRect(x: Int, y: Int, w: Int, h: Int) {
        val sx = x + translateX
        val sy = y + translateY
        val nx0 = max(clipX, sx).coerceIn(0, width)
        val ny0 = max(clipY, sy).coerceIn(0, height)
        val nx1 = min(clipX + clipW, sx + w).coerceIn(nx0, width)
        val ny1 = min(clipY + clipH, sy + h).coerceIn(ny0, height)
        val newW = nx1 - nx0
        val newH = ny1 - ny0
        if (nx0 == clipX && ny0 == clipY && newW == clipW && newH == clipH) return
        clipX = nx0
        clipY = ny0
        clipW = newW
        clipH = newH
        if (useSkia) skiaClipDirty = true
    }

    fun translate(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        translateX += dx
        translateY += dy
        if (useSkia) skiaClipDirty = true
    }

    fun clear(argb: Int) {
        val solid = argb or (0xFF shl 24)
        if (useSkia) {
            backingBitmap!!.eraseColor(solid)
            skiaDirtyFromPixels = false
            pixelsDirtyFromSkia = true
            return
        }
        pixels.fill(solid)
    }

    fun clearRaw(argb: Int) {
        if (useSkia) {
            backingBitmap!!.eraseColor(argb)
            skiaDirtyFromPixels = false
            pixelsDirtyFromSkia = true
            return
        }
        pixels.fill(argb)
    }

    fun setPixel(x: Int, y: Int, color: Int = currentColor) {
        val alpha = (color ushr 24) and 0xFF
        if (alpha == 0 && !hasAlphaChannel) return
        val px = x + translateX
        val py = y + translateY
        if (px < clipX || px >= clipX + clipW || py < clipY || py >= clipY + clipH) return
        if (useSkia) {
            prepareSkiaWrite()
            val p = configureFillPaint(color, alpha)
            skiaCanvas!!.drawRect(x.toFloat(), y.toFloat(), (x + 1).toFloat(), (y + 1).toFloat(), p)
            return
        }
        pixels[py * width + px] = if (alpha == 0) 0 else color
    }

    fun blendPixel(x: Int, y: Int, color: Int, alpha: Int) {
        val a = alpha.coerceIn(0, 255)
        if (a == 0) return
        val px = x + translateX
        val py = y + translateY
        if (px < clipX || px >= clipX + clipW || py < clipY || py >= clipY + clipH) return
        if (useSkia) {
            prepareSkiaWrite()
            val p = configureFillPaint((a shl 24) or (color and 0x00FFFFFF), a)
            skiaCanvas!!.drawRect(x.toFloat(), y.toFloat(), (x + 1).toFloat(), (y + 1).toFloat(), p)
            return
        }
        if (a == 255) {
            pixels[py * width + px] = color or (0xFF shl 24)
            return
        }
        val idx = py * width + px
        val dst = pixels[idx]
        val inv = 255 - a
        val r = (((color ushr 16) and 0xFF) * a + ((dst ushr 16) and 0xFF) * inv) ushr 8
        val g = (((color ushr 8) and 0xFF) * a + ((dst ushr 8) and 0xFF) * inv) ushr 8
        val b = ((color and 0xFF) * a + (dst and 0xFF) * inv) ushr 8
        pixels[idx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun fillRect(x: Int, y: Int, w: Int, h: Int, color: Int = currentColor) {
        if (w <= 0 || h <= 0) return
        val alpha = (color ushr 24) and 0xFF
        if (alpha == 0 && !hasAlphaChannel) return
        val sx = x + translateX
        val sy = y + translateY
        if (sx + w <= clipX || sx >= clipX + clipW || sy + h <= clipY || sy >= clipY + clipH) return
        if (useSkia) {
            prepareSkiaWrite()
            val p = configureFillPaint(color, alpha)
            skiaCanvas!!.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), p)
            return
        }
        if (alpha in 1..254) {
            fillRectAlpha(x, y, w, h, color, alpha)
            return
        }
        val x0 = max(clipX, sx)
        val y0 = max(clipY, sy)
        val x1 = min(clipX + clipW, sx + w)
        val y1 = min(clipY + clipH, sy + h)
        if (x0 >= x1 || y0 >= y1) return
        val fillVal = if (alpha == 0) 0 else (color or (0xFF shl 24))
        for (row in y0 until y1) {
            pixels.fill(fillVal, row * width + x0, row * width + x1)
        }
    }

    fun fillRectAlpha(x: Int, y: Int, w: Int, h: Int, color: Int, alpha: Int) {
        if (w <= 0 || h <= 0 || alpha <= 0) return
        val a = alpha.coerceIn(0, 255)
        val sx = x + translateX
        val sy = y + translateY
        if (sx + w <= clipX || sx >= clipX + clipW || sy + h <= clipY || sy >= clipY + clipH) return
        if (useSkia) {
            prepareSkiaWrite()
            val p = configureFillPaint((a shl 24) or (color and 0x00FFFFFF), a)
            skiaCanvas!!.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), p)
            return
        }
        val x0 = max(clipX, x + translateX)
        val y0 = max(clipY, y + translateY)
        val x1 = min(clipX + clipW, x + translateX + w)
        val y1 = min(clipY + clipH, y + translateY + h)
        if (x0 >= x1 || y0 >= y1) return
        val inv = 255 - a
        val sr = (color ushr 16) and 0xFF
        val sg = (color ushr 8) and 0xFF
        val sb = color and 0xFF
        for (row in y0 until y1) {
            var idx = row * width + x0
            val end = row * width + x1
            while (idx < end) {
                val dst = pixels[idx]
                val r = (sr * a + ((dst ushr 16) and 0xFF) * inv) ushr 8
                val g = (sg * a + ((dst ushr 8) and 0xFF) * inv) ushr 8
                val b = (sb * a + (dst and 0xFF) * inv) ushr 8
                pixels[idx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                idx++
            }
        }
    }

    fun fillVerticalGradient(x: Int, y: Int, w: Int, h: Int, topColor: Int, bottomColor: Int) {
        if (w <= 0 || h <= 0) return
        val r0 = (topColor ushr 16) and 0xFF
        val g0 = (topColor ushr 8) and 0xFF
        val b0 = topColor and 0xFF
        val r1 = (bottomColor ushr 16) and 0xFF
        val g1 = (bottomColor ushr 8) and 0xFF
        val b1 = bottomColor and 0xFF
        val denom = max(1, h - 1)
        if (useSkia) {
            prepareSkiaWrite()
            val c = skiaCanvas!!
            val fx0 = x.toFloat()
            val fx1 = (x + w).toFloat()
            for (dy in 0 until h) {
                val r = r0 + ((r1 - r0) * dy) / denom
                val g = g0 + ((g1 - g0) * dy) / denom
                val b = b0 + ((b1 - b0) * dy) / denom
                val p = configureFillPaint((0xFF shl 24) or (r shl 16) or (g shl 8) or b, 255)
                val fy = (y + dy).toFloat()
                c.drawRect(fx0, fy, fx1, fy + 1f, p)
            }
            return
        }
        val x0 = max(clipX, x + translateX)
        val x1 = min(clipX + clipW, x + translateX + w)
        if (x0 >= x1) return
        for (dy in 0 until h) {
            val py = y + translateY + dy
            if (py < clipY || py >= clipY + clipH) continue
            val r = r0 + ((r1 - r0) * dy) / denom
            val g = g0 + ((g1 - g0) * dy) / denom
            val b = b0 + ((b1 - b0) * dy) / denom
            val c = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            pixels.fill(c, py * width + x0, py * width + x1)
        }
    }

    fun drawRect(x: Int, y: Int, w: Int, h: Int, color: Int = currentColor) {
        if (w < 0 || h < 0) return
        val alpha = (color ushr 24) and 0xFF
        if (alpha == 0) return
        if (useSkia) {
            prepareSkiaWrite()
            val p = configureStrokePaint(color, alpha)
            skiaCanvas!!.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), p)
            return
        }
        if (w <= 0 || h <= 0) return
        fillRect(x, y, w, 1, color)
        fillRect(x, y + h - 1, w, 1, color)
        fillRect(x, y, 1, h, color)
        fillRect(x + w - 1, y, 1, h, color)
    }

    fun drawRoundRect(x: Int, y: Int, w: Int, h: Int, arcW: Int, arcH: Int, color: Int = currentColor) {
        if (w <= 0 || h <= 0) return
        val alpha = (color ushr 24) and 0xFF
        if (alpha == 0) return
        if (useSkia) {
            prepareSkiaWrite()
            val p = configureStrokePaint(color, alpha)
            val rf = rectF!!
            rf.set(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat())
            skiaCanvas!!.drawRoundRect(rf, arcW * 0.5f, arcH * 0.5f, p)
            return
        }
        drawRect(x, y, w, h, color)
    }

    fun fillRoundRect(x: Int, y: Int, w: Int, h: Int, arcW: Int, arcH: Int, color: Int = currentColor) {
        if (w <= 0 || h <= 0) return
        val alpha = (color ushr 24) and 0xFF
        if (alpha == 0) return
        if (useSkia) {
            prepareSkiaWrite()
            val p = configureFillPaint(color, alpha)
            val rf = rectF!!
            rf.set(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat())
            skiaCanvas!!.drawRoundRect(rf, arcW * 0.5f, arcH * 0.5f, p)
            return
        }
        fillRect(x, y, w, h, color)
    }

    fun drawArc(x: Int, y: Int, w: Int, h: Int, startAngle: Int, arcAngle: Int, color: Int = currentColor) {
        if (w <= 0 || h <= 0 || arcAngle == 0) return
        val alpha = (color ushr 24) and 0xFF
        if (alpha == 0) return
        if (useSkia) {
            prepareSkiaWrite()
            val p = configureStrokePaint(color, alpha)
            val rf = rectF!!
            rf.set(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat())
            skiaCanvas!!.drawArc(rf, -startAngle.toFloat(), -arcAngle.toFloat(), false, p)
            return
        }
        drawCircle(x + w / 2, y + h / 2, min(w, h) / 2, color)
    }

    fun fillArc(x: Int, y: Int, w: Int, h: Int, startAngle: Int, arcAngle: Int, color: Int = currentColor) {
        if (w <= 0 || h <= 0 || arcAngle == 0) return
        val alpha = (color ushr 24) and 0xFF
        if (alpha == 0) return
        if (useSkia) {
            prepareSkiaWrite()
            val p = configureFillPaint(color, alpha)
            val rf = rectF!!
            rf.set(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat())
            skiaCanvas!!.drawArc(rf, -startAngle.toFloat(), -arcAngle.toFloat(), true, p)
            return
        }
        fillCircle(x + w / 2, y + h / 2, min(w, h) / 2, color)
    }

    fun drawLine(x0: Int, y0: Int, x1: Int, y1: Int, color: Int = currentColor) {
        val alpha = (color ushr 24) and 0xFF
        if (alpha == 0) return
        if (useSkia) {
            prepareSkiaWrite()
            val p = configureStrokePaint(color, alpha)
            skiaCanvas!!.drawLine(x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat(), p)
            return
        }
        var cx = x0
        var cy = y0
        val dx = abs(x1 - x0)
        val dy = -abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1
        val sy = if (y0 < y1) 1 else -1
        var err = dx + dy
        val solid = color or (0xFF shl 24)
        var guard = 0
        while (guard++ < 4096) {
            setPixel(cx, cy, solid)
            if (cx == x1 && cy == y1) break
            val e2 = 2 * err
            if (e2 >= dy) {
                err += dy
                cx += sx
            }
            if (e2 <= dx) {
                err += dx
                cy += sy
            }
        }
    }

    fun fillCircle(cx: Int, cy: Int, radius: Int, color: Int = currentColor) {
        if (radius <= 0) return
        val alpha = (color ushr 24) and 0xFF
        if (alpha == 0) return
        if (useSkia) {
            prepareSkiaWrite()
            val p = configureFillPaint(color, alpha)
            skiaCanvas!!.drawCircle(cx.toFloat(), cy.toFloat(), radius.toFloat(), p)
            return
        }
        val r2 = radius * radius
        val solid = color or (0xFF shl 24)
        for (dy in -radius..radius) {
            val py = cy + dy
            val span = sqrt((r2 - dy * dy).toDouble()).toInt()
            fillRect(cx - span, py, span * 2 + 1, 1, solid)
        }
    }

    fun drawCircle(cx: Int, cy: Int, radius: Int, color: Int = currentColor) {
        if (radius <= 0) return
        val alpha = (color ushr 24) and 0xFF
        if (alpha == 0) return
        if (useSkia) {
            prepareSkiaWrite()
            val p = configureStrokePaint(color, alpha)
            skiaCanvas!!.drawCircle(cx.toFloat(), cy.toFloat(), radius.toFloat(), p)
            return
        }
        var x = radius
        var y = 0
        var err = 1 - x
        val solid = color or (0xFF shl 24)
        while (x >= y) {
            setPixel(cx + x, cy + y, solid)
            setPixel(cx + y, cy + x, solid)
            setPixel(cx - y, cy + x, solid)
            setPixel(cx - x, cy + y, solid)
            setPixel(cx - x, cy - y, solid)
            setPixel(cx - y, cy - x, solid)
            setPixel(cx + y, cy - x, solid)
            setPixel(cx + x, cy - y, solid)
            y++
            if (err < 0) {
                err += 2 * y + 1
            } else {
                x--
                err += 2 * (y - x + 1)
            }
        }
    }

    fun fillTriangle(x1: Int, y1: Int, x2: Int, y2: Int, x3: Int, y3: Int, color: Int = currentColor) {
        val alpha = (color ushr 24) and 0xFF
        if (alpha == 0) return
        if (useSkia) {
            prepareSkiaWrite()
            val p = configureFillPaint(color, alpha)
            val path = drawPath!!
            path.rewind()
            path.moveTo(x1.toFloat(), y1.toFloat())
            path.lineTo(x2.toFloat(), y2.toFloat())
            path.lineTo(x3.toFloat(), y3.toFloat())
            path.close()
            skiaCanvas!!.drawPath(path, p)
            return
        }
        var ax = x1; var ay = y1
        var bx = x2; var by = y2
        var cx = x3; var cy = y3
        if (ay > by) { val tx = ax; ax = bx; bx = tx; val ty = ay; ay = by; by = ty }
        if (ay > cy) { val tx = ax; ax = cx; cx = tx; val ty = ay; ay = cy; cy = ty }
        if (by > cy) { val tx = bx; bx = cx; cx = tx; val ty = by; by = cy; cy = ty }
        val totalH = cy - ay
        if (totalH == 0) return
        for (y in ay..cy) {
            val secondHalf = y > by || by == ay
            val segH = if (secondHalf) (cy - by) else (by - ay)
            val a = (y - ay).toFloat() / totalH.toFloat()
            val b = if (segH == 0) 0f else (y - if (secondHalf) by else ay).toFloat() / segH.toFloat()
            var lx = (ax + (cx - ax) * a).toInt()
            var rx = if (secondHalf) (bx + (cx - bx) * b).toInt() else (ax + (bx - ax) * b).toInt()
            if (lx > rx) { val tmp = lx; lx = rx; rx = tmp }
            fillRect(lx, y, rx - lx + 1, 1, color)
        }
    }

    fun fillPolygon(xPoints: IntArray, xOff: Int, yPoints: IntArray, yOff: Int, nPoints: Int, color: Int = currentColor) {
        if (nPoints < 3) return
        val alpha = (color ushr 24) and 0xFF
        if (alpha == 0) return
        if (useSkia) {
            prepareSkiaWrite()
            val p = configureFillPaint(color, alpha)
            val path = drawPath!!
            path.rewind()
            val safeN = min(nPoints, min(xPoints.size - xOff, yPoints.size - yOff))
            if (safeN < 3) return
            path.moveTo(xPoints[xOff].toFloat(), yPoints[yOff].toFloat())
            for (i in 1 until safeN) {
                path.lineTo(xPoints[xOff + i].toFloat(), yPoints[yOff + i].toFloat())
            }
            path.close()
            skiaCanvas!!.drawPath(path, p)
            return
        }
        val safeN = min(nPoints, min(xPoints.size - xOff, yPoints.size - yOff))
        for (i in 1 until safeN - 1) {
            fillTriangle(
                xPoints[xOff], yPoints[yOff],
                xPoints[xOff + i], yPoints[yOff + i],
                xPoints[xOff + i + 1], yPoints[yOff + i + 1],
                color
            )
        }
    }

    fun drawPolygon(xPoints: IntArray, xOff: Int, yPoints: IntArray, yOff: Int, nPoints: Int, color: Int = currentColor) {
        if (nPoints < 2) return
        val alpha = (color ushr 24) and 0xFF
        if (alpha == 0) return
        val safeN = min(nPoints, min(xPoints.size - xOff, yPoints.size - yOff))
        if (safeN < 2) return
        if (useSkia) {
            prepareSkiaWrite()
            val p = configureStrokePaint(color, alpha)
            val path = drawPath!!
            path.rewind()
            path.moveTo(xPoints[xOff].toFloat(), yPoints[yOff].toFloat())
            for (i in 1 until safeN) {
                path.lineTo(xPoints[xOff + i].toFloat(), yPoints[yOff + i].toFloat())
            }
            path.close()
            skiaCanvas!!.drawPath(path, p)
            return
        }
        for (i in 0 until safeN) {
            val next = (i + 1) % safeN
            drawLine(xPoints[xOff + i], yPoints[yOff + i], xPoints[xOff + next], yPoints[yOff + next], color)
        }
    }

    fun drawRGB(
        rgbData: IntArray,
        offset: Int,
        scanlength: Int,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        processAlpha: Boolean,
        transform: Int = 0
    ) {
        if (w <= 0 || h <= 0 || rgbData.isEmpty()) return
        val swapped = (transform and 4) != 0
        val outW = if (swapped) h else w
        val outH = if (swapped) w else h
        val baseDstX = x + translateX
        val baseDstY = y + translateY
        val clipEndX = clipX + clipW
        val clipEndY = clipY + clipH
        // Fast reject completely off-clip draws before touching scratch buffers
        if (baseDstX + outW <= clipX || baseDstX >= clipEndX || baseDstY + outH <= clipY || baseDstY >= clipEndY) {
            return
        }

        val srcSize = rgbData.size
        val opaqueMask = 0xFF shl 24

        if (useSkia) {
            prepareSkiaWrite()
            val c = skiaCanvas!!
            val paint = if (processAlpha) alphaBitmapPaint else opaqueBitmapPaint
            val sr = srcRect!!
            val dr = dstRect!!

            if (transform == 0) {
                val startRow = max(0, clipY - baseDstY)
                val endRow = min(h, clipEndY - baseDstY)
                val startCol = max(0, clipX - baseDstX)
                val endCol = min(w, clipEndX - baseDstX)
                if (startRow >= endRow || startCol >= endCol) return

                val drawW = endCol - startCol
                val drawH = endRow - startRow
                val scratchBmp = ensureRgbScratchBitmap(drawW, drawH)

                val directBaseOff = offset + startRow * scanlength + startCol
                if (processAlpha &&
                    directBaseOff >= 0 &&
                    scanlength >= drawW &&
                    directBaseOff + (drawH - 1) * scanlength + drawW <= srcSize
                ) {
                    // Zero-copy fast path: upload directly from rgbData without touching scratchPx
                    scratchBmp.setPixels(rgbData, directBaseOff, scanlength, 0, 0, drawW, drawH)
                } else {
                    val scratchPx = ensureRgbScratchPixels(drawW * drawH)
                    if (!processAlpha) {
                        var outIdx = 0
                        for (row in startRow until endRow) {
                            val srcRowBase = offset + row * scanlength
                            val rowStartCol = max(startCol, -srcRowBase)
                            val rowEndCol = min(endCol, srcSize - srcRowBase)
                            val leadOob = (rowStartCol - startCol).coerceAtLeast(0)
                            if (leadOob > 0) {
                                scratchPx.fill(opaqueMask, outIdx, outIdx + leadOob)
                                outIdx += leadOob
                            }
                            if (rowStartCol < rowEndCol) {
                                var si = srcRowBase + rowStartCol
                                val sEnd = srcRowBase + rowEndCol
                                while (si < sEnd) {
                                    scratchPx[outIdx++] = rgbData[si++] or opaqueMask
                                }
                            }
                            val trailOob = (endCol - max(rowStartCol, rowEndCol)).coerceAtLeast(0)
                            if (trailOob > 0) {
                                scratchPx.fill(opaqueMask, outIdx, outIdx + trailOob)
                                outIdx += trailOob
                            }
                        }
                    } else {
                        var outIdx = 0
                        for (row in startRow until endRow) {
                            val srcRowBase = offset + row * scanlength
                            val rowStartCol = max(startCol, -srcRowBase)
                            val rowEndCol = min(endCol, srcSize - srcRowBase)
                            val leadOob = (rowStartCol - startCol).coerceAtLeast(0)
                            if (leadOob > 0) {
                                scratchPx.fill(0, outIdx, outIdx + leadOob)
                                outIdx += leadOob
                            }
                            val copyLen = (rowEndCol - rowStartCol).coerceAtLeast(0)
                            if (copyLen > 0) {
                                System.arraycopy(rgbData, srcRowBase + rowStartCol, scratchPx, outIdx, copyLen)
                                outIdx += copyLen
                            }
                            val trailOob = (endCol - max(rowStartCol, rowEndCol)).coerceAtLeast(0)
                            if (trailOob > 0) {
                                scratchPx.fill(0, outIdx, outIdx + trailOob)
                                outIdx += trailOob
                            }
                        }
                    }
                    scratchBmp.setPixels(scratchPx, 0, drawW, 0, 0, drawW, drawH)
                }
                sr.set(0, 0, drawW, drawH)
                dr.set(x + startCol, y + startRow, x + endCol, y + endRow)
                c.drawBitmap(scratchBmp, sr, dr, paint)
                return
            }

            // Transformed Skia drawRGB (eliminates full-screen Skia<->IntArray ping-pong on flipped sprites!)
            val scratchBmp = ensureRgbScratchBitmap(w, h)
            if (processAlpha &&
                offset >= 0 &&
                scanlength >= w &&
                offset + (h - 1) * scanlength + w <= srcSize
            ) {
                scratchBmp.setPixels(rgbData, offset, scanlength, 0, 0, w, h)
            } else {
                val scratchPx = ensureRgbScratchPixels(w * h)
                var outIdx = 0
                if (!processAlpha) {
                    for (row in 0 until h) {
                        val srcRowBase = offset + row * scanlength
                        val rowStartCol = max(0, -srcRowBase)
                        val rowEndCol = min(w, srcSize - srcRowBase)
                        if (rowStartCol > 0) {
                            scratchPx.fill(opaqueMask, outIdx, outIdx + rowStartCol)
                            outIdx += rowStartCol
                        }
                        if (rowStartCol < rowEndCol) {
                            var si = srcRowBase + rowStartCol
                            val sEnd = srcRowBase + rowEndCol
                            while (si < sEnd) {
                                scratchPx[outIdx++] = rgbData[si++] or opaqueMask
                            }
                        }
                        val trail = (w - max(rowStartCol, rowEndCol)).coerceAtLeast(0)
                        if (trail > 0) {
                            scratchPx.fill(opaqueMask, outIdx, outIdx + trail)
                            outIdx += trail
                        }
                    }
                } else {
                    for (row in 0 until h) {
                        val srcRowBase = offset + row * scanlength
                        val rowStartCol = max(0, -srcRowBase)
                        val rowEndCol = min(w, srcSize - srcRowBase)
                        if (rowStartCol > 0) {
                            scratchPx.fill(0, outIdx, outIdx + rowStartCol)
                            outIdx += rowStartCol
                        }
                        val copyLen = (rowEndCol - rowStartCol).coerceAtLeast(0)
                        if (copyLen > 0) {
                            System.arraycopy(rgbData, srcRowBase + rowStartCol, scratchPx, outIdx, copyLen)
                            outIdx += copyLen
                        }
                        val trail = (w - max(rowStartCol, rowEndCol)).coerceAtLeast(0)
                        if (trail > 0) {
                            scratchPx.fill(0, outIdx, outIdx + trail)
                            outIdx += trail
                        }
                    }
                }
                scratchBmp.setPixels(scratchPx, 0, w, 0, 0, w, h)
            }
            val m = drawMatrix!!
            m.reset()
            val fw = w.toFloat()
            val fh = h.toFloat()
            when (transform) {
                1 -> { m.setScale(1f, -1f); m.postTranslate(0f, fh) }
                2 -> { m.setScale(-1f, 1f); m.postTranslate(fw, 0f) }
                3 -> { m.setScale(-1f, -1f); m.postTranslate(fw, fh) }
                4 -> { m.setScale(-1f, 1f); m.postRotate(270f) }
                5 -> { m.setRotate(90f); m.postTranslate(fh, 0f) }
                6 -> { m.setRotate(270f); m.postTranslate(0f, fw) }
                7 -> { m.setScale(-1f, 1f); m.postRotate(90f); m.postTranslate(fh, fw) }
            }
            m.postTranslate(x.toFloat(), y.toFloat())
            sr.set(0, 0, w, h)
            dr.set(0, 0, w, h)
            c.save()
            c.concat(m)
            c.drawBitmap(scratchBmp, sr, dr, paint)
            c.restore()
            return
        }

        if (transform != 0) {
            val packed = IntArray(w * h)
            for (r in 0 until h) {
                val srcRowBase = offset + r * scanlength
                val dstRowBase = r * w
                for (col in 0 until w) {
                    val si = srcRowBase + col
                    val v = if (si in 0 until srcSize) rgbData[si] else 0
                    packed[dstRowBase + col] = if (processAlpha) v else (v or opaqueMask)
                }
            }
            blitRegion(packed, w, h, 0, 0, w, h, transform, x, y, srcOpaque = !processAlpha)
            return
        }

        val startRow = max(0, clipY - baseDstY)
        val endRow = min(h, clipEndY - baseDstY)
        val startCol = max(0, clipX - baseDstX)
        val endCol = min(w, clipEndX - baseDstX)
        if (startRow >= endRow || startCol >= endCol) return

        val dstPixels = pixels
        val dstStride = width

        if (!processAlpha) {
            for (row in startRow until endRow) {
                val srcRowBase = offset + row * scanlength
                val rowStartCol = max(startCol, -srcRowBase)
                val rowEndCol = min(endCol, srcSize - srcRowBase)
                if (rowStartCol >= rowEndCol) continue
                var sIdx = srcRowBase + rowStartCol
                var dIdx = (baseDstY + row) * dstStride + baseDstX + rowStartCol
                val dEnd = dIdx + (rowEndCol - rowStartCol)
                while (dIdx < dEnd) {
                    dstPixels[dIdx++] = rgbData[sIdx++] or opaqueMask
                }
            }
        } else {
            for (row in startRow until endRow) {
                val srcRowBase = offset + row * scanlength
                val rowStartCol = max(startCol, -srcRowBase)
                val rowEndCol = min(endCol, srcSize - srcRowBase)
                if (rowStartCol >= rowEndCol) continue
                var sIdx = srcRowBase + rowStartCol
                var dIdx = (baseDstY + row) * dstStride + baseDstX + rowStartCol
                val dEnd = dIdx + (rowEndCol - rowStartCol)
                while (dIdx < dEnd) {
                    val src = rgbData[sIdx++]
                    val a = src ushr 24
                    if (a == 0xFF) {
                        dstPixels[dIdx] = src
                    } else if (a > 0) {
                        val dst = dstPixels[dIdx]
                        val inv = 255 - a
                        val r = (((src ushr 16) and 0xFF) * a + ((dst ushr 16) and 0xFF) * inv) ushr 8
                        val g = (((src ushr 8) and 0xFF) * a + ((dst ushr 8) and 0xFF) * inv) ushr 8
                        val b = ((src and 0xFF) * a + (dst and 0xFF) * inv) ushr 8
                        dstPixels[dIdx] = opaqueMask or (r shl 16) or (g shl 8) or b
                    }
                    dIdx++
                }
            }
        }
    }

    /**
     * J2ME-Loader-style native Skia region blit directly from a source [Bitmap] with all 8
     * MIDP 2.0 Sprite.TRANS_* transforms via hardware/NEON [Matrix] compositing.
     * Returns true if handled natively by Skia, false if caller should fall back to [blitRegion].
     */
    fun blitBitmapRegion(
        srcBitmap: Bitmap?,
        srcX: Int,
        srcY: Int,
        regionW: Int,
        regionH: Int,
        transform: Int,
        dstX: Int,
        dstY: Int,
        srcOpaque: Boolean = false
    ): Boolean {
        if (!useSkia || srcBitmap == null || srcBitmap.isRecycled) return false
        if (srcBitmap.hasAlpha() && !srcBitmap.isPremultiplied) return false
        if (regionW <= 0 || regionH <= 0) return true
        // Fast reject completely off-clip sprites BEFORE touching Skia JNI
        val swapped = (transform and 4) != 0
        val outW = if (swapped) regionH else regionW
        val outH = if (swapped) regionW else regionH
        val baseDstX = dstX + translateX
        val baseDstY = dstY + translateY
        if (baseDstX + outW <= clipX || baseDstX >= clipX + clipW ||
            baseDstY + outH <= clipY || baseDstY >= clipY + clipH
        ) {
            return true
        }
        val bw = srcBitmap.width
        val bh = srcBitmap.height
        val safeSrcX = srcX.coerceIn(0, bw)
        val safeSrcY = srcY.coerceIn(0, bh)
        val safeEndX = (srcX + regionW).coerceIn(safeSrcX, bw)
        val safeEndY = (srcY + regionH).coerceIn(safeSrcY, bh)
        val rw = safeEndX - safeSrcX
        val rh = safeEndY - safeSrcY
        if (rw <= 0 || rh <= 0) return true

        prepareSkiaWrite()
        val selfSnapshot = if (srcBitmap === backingBitmap) {
            Bitmap.createBitmap(srcBitmap, safeSrcX, safeSrcY, rw, rh)
        } else {
            null
        }
        val effectiveBitmap = selfSnapshot ?: srcBitmap
        val effSrcX = if (selfSnapshot != null) 0 else safeSrcX
        val effSrcY = if (selfSnapshot != null) 0 else safeSrcY
        val effEndX = effSrcX + rw
        val effEndY = effSrcY + rh

        val c = skiaCanvas!!
        val paint = if (srcOpaque) opaqueBitmapPaint else alphaBitmapPaint
        val sr = srcRect!!
        val dr = dstRect!!

        try {
            if (transform == 0) {
                val dxOff = safeSrcX - srcX
                val dyOff = safeSrcY - srcY
                sr.set(effSrcX, effSrcY, effEndX, effEndY)
                dr.set(dstX + dxOff, dstY + dyOff, dstX + dxOff + rw, dstY + dyOff + rh)
                c.drawBitmap(effectiveBitmap, sr, dr, paint)
                return true
            }

            val m = drawMatrix!!
            m.reset()
            val fw = regionW.toFloat()
            val fh = regionH.toFloat()
            when (transform) {
                1 -> { // TRANS_MIRROR_ROT180 (vertical flip)
                    m.setScale(1f, -1f)
                    m.postTranslate(0f, fh)
                }
                2 -> { // TRANS_MIRROR (horizontal flip)
                    m.setScale(-1f, 1f)
                    m.postTranslate(fw, 0f)
                }
                3 -> { // TRANS_ROT180
                    m.setScale(-1f, -1f)
                    m.postTranslate(fw, fh)
                }
                4 -> { // TRANS_MIRROR_ROT270
                    m.setScale(-1f, 1f)
                    m.postRotate(270f)
                }
                5 -> { // TRANS_ROT90 (90 CW)
                    m.setRotate(90f)
                    m.postTranslate(fh, 0f)
                }
                6 -> { // TRANS_ROT270 (270 CW = 90 CCW)
                    m.setRotate(270f)
                    m.postTranslate(0f, fw)
                }
                7 -> { // TRANS_MIRROR_ROT90
                    m.setScale(-1f, 1f)
                    m.postRotate(90f)
                    m.postTranslate(fh, fw)
                }
            }

            m.postTranslate(dstX.toFloat(), dstY.toFloat())
            val dxOff = safeSrcX - srcX
            val dyOff = safeSrcY - srcY
            sr.set(effSrcX, effSrcY, effEndX, effEndY)
            dr.set(dxOff, dyOff, dxOff + rw, dyOff + rh)

            c.save()
            c.concat(m)
            c.drawBitmap(effectiveBitmap, sr, dr, paint)
            c.restore()
            return true
        } finally {
            selfSnapshot?.recycle()
        }
    }

    /**
     * Software pixel-array fallback blitter supporting all 8 MIDP Sprite.TRANS_* transforms.
     * Automatically used in JVM unit tests or when an image only has raw [IntArray] pixels.
     */
    fun blitRegion(
        srcPixels: IntArray,
        srcFullW: Int,
        srcFullH: Int,
        srcX: Int,
        srcY: Int,
        regionW: Int,
        regionH: Int,
        transform: Int,
        dstX: Int,
        dstY: Int,
        srcOpaque: Boolean = false
    ) {
        if (regionW <= 0 || regionH <= 0 || srcFullW <= 0 || srcFullH <= 0) return
        if (useSkia) {
            syncPixelsFromSkia()
        }
        val dstPixels = pixels
        val dstStride = width
        val cX0 = clipX
        val cY0 = clipY
        val cX1 = clipX + clipW
        val cY1 = clipY + clipH
        val baseDstX = dstX + translateX
        val baseDstY = dstY + translateY
        val srcSize = srcPixels.size
        val safeSrcH = min(srcFullH, srcSize / srcFullW)
        if (safeSrcH <= 0) return
        val opaqueMask = 0xFF shl 24

        // Fast path 0: TRANS_NONE (row-wise System.arraycopy when opaque!)
        if (transform == 0) {
            val startDy = max(0, max(cY0 - baseDstY, -srcY))
            val endDy = min(regionH, min(cY1 - baseDstY, safeSrcH - srcY))
            val startDx = max(0, max(cX0 - baseDstX, -srcX))
            val endDx = min(regionW, min(cX1 - baseDstX, srcFullW - srcX))
            if (startDy >= endDy || startDx >= endDx) return
            val copyLen = endDx - startDx
            if (srcOpaque) {
                for (dy in startDy until endDy) {
                    val sIdx = (srcY + dy) * srcFullW + srcX + startDx
                    val dIdx = (baseDstY + dy) * dstStride + baseDstX + startDx
                    System.arraycopy(srcPixels, sIdx, dstPixels, dIdx, copyLen)
                }
                markPixelsModified()
                return
            }
            for (dy in startDy until endDy) {
                var sIdx = (srcY + dy) * srcFullW + srcX + startDx
                var dIdx = (baseDstY + dy) * dstStride + baseDstX + startDx
                val dEnd = dIdx + copyLen
                while (dIdx < dEnd) {
                    val src = srcPixels[sIdx++]
                    val a = src ushr 24
                    if (a == 0xFF) {
                        dstPixels[dIdx] = src
                    } else if (a > 0) {
                        val dst = dstPixels[dIdx]
                        val inv = 255 - a
                        val r = (((src ushr 16) and 0xFF) * a + ((dst ushr 16) and 0xFF) * inv) ushr 8
                        val g = (((src ushr 8) and 0xFF) * a + ((dst ushr 8) and 0xFF) * inv) ushr 8
                        val b = ((src and 0xFF) * a + (dst and 0xFF) * inv) ushr 8
                        dstPixels[dIdx] = opaqueMask or (r shl 16) or (g shl 8) or b
                    }
                    dIdx++
                }
            }
            markPixelsModified()
            return
        }

        // Fast path 2: TRANS_MIRROR
        if (transform == 2) {
            val startDy = max(0, max(cY0 - baseDstY, -srcY))
            val endDy = min(regionH, min(cY1 - baseDstY, safeSrcH - srcY))
            val startDx = max(0, max(cX0 - baseDstX, srcX + regionW - srcFullW))
            val endDx = min(regionW, min(cX1 - baseDstX, srcX + regionW))
            if (startDy >= endDy || startDx >= endDx) return
            val copyLen = endDx - startDx
            val srcRightStart = srcX + regionW - 1 - startDx
            if (srcOpaque) {
                for (dy in startDy until endDy) {
                    var sIdx = (srcY + dy) * srcFullW + srcRightStart
                    var dIdx = (baseDstY + dy) * dstStride + baseDstX + startDx
                    val dEnd = dIdx + copyLen
                    while (dIdx < dEnd) {
                        dstPixels[dIdx++] = srcPixels[sIdx--]
                    }
                }
                markPixelsModified()
                return
            }
            for (dy in startDy until endDy) {
                var sIdx = (srcY + dy) * srcFullW + srcRightStart
                var dIdx = (baseDstY + dy) * dstStride + baseDstX + startDx
                val dEnd = dIdx + copyLen
                while (dIdx < dEnd) {
                    val src = srcPixels[sIdx--]
                    val a = src ushr 24
                    if (a == 0xFF) {
                        dstPixels[dIdx] = src
                    } else if (a > 0) {
                        val dst = dstPixels[dIdx]
                        val inv = 255 - a
                        val r = (((src ushr 16) and 0xFF) * a + ((dst ushr 16) and 0xFF) * inv) ushr 8
                        val g = (((src ushr 8) and 0xFF) * a + ((dst ushr 8) and 0xFF) * inv) ushr 8
                        val b = ((src and 0xFF) * a + (dst and 0xFF) * inv) ushr 8
                        dstPixels[dIdx] = opaqueMask or (r shl 16) or (g shl 8) or b
                    }
                    dIdx++
                }
            }
            markPixelsModified()
            return
        }

        // Fast path 1: TRANS_MIRROR_ROT180
        if (transform == 1) {
            val startDy = max(0, max(cY0 - baseDstY, srcY + regionH - safeSrcH))
            val endDy = min(regionH, min(cY1 - baseDstY, srcY + regionH))
            val startDx = max(0, max(cX0 - baseDstX, -srcX))
            val endDx = min(regionW, min(cX1 - baseDstX, srcFullW - srcX))
            if (startDy >= endDy || startDx >= endDx) return
            val copyLen = endDx - startDx
            if (srcOpaque) {
                for (dy in startDy until endDy) {
                    val sIdx = (srcY + regionH - 1 - dy) * srcFullW + srcX + startDx
                    val dIdx = (baseDstY + dy) * dstStride + baseDstX + startDx
                    System.arraycopy(srcPixels, sIdx, dstPixels, dIdx, copyLen)
                }
                markPixelsModified()
                return
            }
            for (dy in startDy until endDy) {
                var sIdx = (srcY + regionH - 1 - dy) * srcFullW + srcX + startDx
                var dIdx = (baseDstY + dy) * dstStride + baseDstX + startDx
                val dEnd = dIdx + copyLen
                while (dIdx < dEnd) {
                    val src = srcPixels[sIdx++]
                    val a = src ushr 24
                    if (a == 0xFF) {
                        dstPixels[dIdx] = src
                    } else if (a > 0) {
                        val dst = dstPixels[dIdx]
                        val inv = 255 - a
                        val r = (((src ushr 16) and 0xFF) * a + ((dst ushr 16) and 0xFF) * inv) ushr 8
                        val g = (((src ushr 8) and 0xFF) * a + ((dst ushr 8) and 0xFF) * inv) ushr 8
                        val b = ((src and 0xFF) * a + (dst and 0xFF) * inv) ushr 8
                        dstPixels[dIdx] = opaqueMask or (r shl 16) or (g shl 8) or b
                    }
                    dIdx++
                }
            }
            markPixelsModified()
            return
        }

        // Fast path 3: TRANS_ROT180
        if (transform == 3) {
            val startDy = max(0, max(cY0 - baseDstY, srcY + regionH - safeSrcH))
            val endDy = min(regionH, min(cY1 - baseDstY, srcY + regionH))
            val startDx = max(0, max(cX0 - baseDstX, srcX + regionW - srcFullW))
            val endDx = min(regionW, min(cX1 - baseDstX, srcX + regionW))
            if (startDy >= endDy || startDx >= endDx) return
            val copyLen = endDx - startDx
            val srcRightStart = srcX + regionW - 1 - startDx
            if (srcOpaque) {
                for (dy in startDy until endDy) {
                    var sIdx = (srcY + regionH - 1 - dy) * srcFullW + srcRightStart
                    var dIdx = (baseDstY + dy) * dstStride + baseDstX + startDx
                    val dEnd = dIdx + copyLen
                    while (dIdx < dEnd) {
                        dstPixels[dIdx++] = srcPixels[sIdx--]
                    }
                }
                markPixelsModified()
                return
            }
            for (dy in startDy until endDy) {
                var sIdx = (srcY + regionH - 1 - dy) * srcFullW + srcRightStart
                var dIdx = (baseDstY + dy) * dstStride + baseDstX + startDx
                val dEnd = dIdx + copyLen
                while (dIdx < dEnd) {
                    val src = srcPixels[sIdx--]
                    val a = src ushr 24
                    if (a == 0xFF) {
                        dstPixels[dIdx] = src
                    } else if (a > 0) {
                        val dst = dstPixels[dIdx]
                        val inv = 255 - a
                        val r = (((src ushr 16) and 0xFF) * a + ((dst ushr 16) and 0xFF) * inv) ushr 8
                        val g = (((src ushr 8) and 0xFF) * a + ((dst ushr 8) and 0xFF) * inv) ushr 8
                        val b = ((src and 0xFF) * a + (dst and 0xFF) * inv) ushr 8
                        dstPixels[dIdx] = opaqueMask or (r shl 16) or (g shl 8) or b
                    }
                    dIdx++
                }
            }
            markPixelsModified()
            return
        }

        val swapped = (transform and 4) != 0
        val outW = if (swapped) regionH else regionW
        val outH = if (swapped) regionW else regionH
        val startDy = max(0, cY0 - baseDstY)
        val endDy = min(outH, cY1 - baseDstY)
        val startDx = max(0, cX0 - baseDstX)
        val endDx = min(outW, cX1 - baseDstX)
        if (startDy >= endDy || startDx >= endDx) return

        for (dy in startDy until endDy) {
            val dstRowBase = (baseDstY + dy) * dstStride + baseDstX
            for (dx in startDx until endDx) {
                val sx: Int
                val sy: Int
                when (transform) {
                    4 -> { sx = dy; sy = dx }                                 // TRANS_MIRROR_ROT270
                    5 -> { sx = dy; sy = regionH - 1 - dx }                   // TRANS_ROT90
                    6 -> { sx = regionW - 1 - dy; sy = dx }                   // TRANS_ROT270
                    7 -> { sx = regionW - 1 - dy; sy = regionH - 1 - dx }     // TRANS_MIRROR_ROT90
                    else -> { sx = dx; sy = dy }
                }

                val fx = srcX + sx
                val fy = srcY + sy
                if (fx < 0 || fx >= srcFullW || fy < 0 || fy >= safeSrcH) continue
                val src = srcPixels[fy * srcFullW + fx]
                if (srcOpaque) {
                    dstPixels[dstRowBase + dx] = src
                    continue
                }
                val a = src ushr 24
                if (a == 0xFF) {
                    dstPixels[dstRowBase + dx] = src
                } else if (a > 0) {
                    val dIdx = dstRowBase + dx
                    val dst = dstPixels[dIdx]
                    val inv = 255 - a
                    val r = (((src ushr 16) and 0xFF) * a + ((dst ushr 16) and 0xFF) * inv) ushr 8
                    val g = (((src ushr 8) and 0xFF) * a + ((dst ushr 8) and 0xFF) * inv) ushr 8
                    val b = ((src and 0xFF) * a + (dst and 0xFF) * inv) ushr 8
                    dstPixels[dIdx] = opaqueMask or (r shl 16) or (g shl 8) or b
                }
            }
        }
        markPixelsModified()
    }

    fun copyArea(
        xSrc: Int,
        ySrc: Int,
        w: Int,
        h: Int,
        xDest: Int,
        yDest: Int,
        anchor: Int
    ) {
        if (w <= 0 || h <= 0) return
        if (useSkia) {
            prepareSkiaWrite()
            val rawSx = xSrc + translateX
            val rawSy = ySrc + translateY
            val sx0 = rawSx.coerceIn(0, width)
            val sy0 = rawSy.coerceIn(0, height)
            val cw = (rawSx + w).coerceIn(sx0, width) - sx0
            val ch = (rawSy + h).coerceIn(sy0, height) - sy0
            if (cw <= 0 || ch <= 0) return
            val dx0 = resolveAnchorX(xDest, w, anchor) + (sx0 - rawSx)
            val dy0 = resolveAnchorY(yDest, h, anchor) + (sy0 - rawSy)
            val snapshot = Bitmap.createBitmap(backingBitmap!!, sx0, sy0, cw, ch)
            try {
                skiaCanvas!!.drawBitmap(snapshot, dx0.toFloat(), dy0.toFloat(), opaqueBitmapPaint)
            } finally {
                snapshot.recycle()
            }
            return
        }
        val sx0 = xSrc + translateX
        val sy0 = ySrc + translateY
        val dx0 = resolveAnchorX(xDest, w, anchor) + translateX
        val dy0 = resolveAnchorY(yDest, h, anchor) + translateY
        val tmp = IntArray(w * h)
        for (row in 0 until h) {
            val sy = sy0 + row
            if (sy < 0 || sy >= height) continue
            for (col in 0 until w) {
                val sx = sx0 + col
                if (sx in 0 until width) {
                    tmp[row * w + col] = pixels[sy * width + sx]
                }
            }
        }
        for (row in 0 until h) {
            val dy = dy0 + row
            if (dy < clipY || dy >= clipY + clipH) continue
            for (col in 0 until w) {
                val dx = dx0 + col
                if (dx in clipX until (clipX + clipW)) {
                    pixels[dy * width + dx] = tmp[row * w + col]
                }
            }
        }
    }

    fun blitBitmap(bitmap: Bitmap, x: Int, y: Int) {
        if (useSkia && !bitmap.isRecycled) {
            prepareSkiaWrite()
            skiaCanvas!!.drawBitmap(bitmap, x.toFloat(), y.toFloat(), alphaBitmapPaint)
            return
        }
        val bw = bitmap.width
        val bh = bitmap.height
        val rowBuf = IntArray(bw)
        for (row in 0 until bh) {
            val py = y + translateY + row
            if (py < clipY || py >= clipY + clipH) continue
            bitmap.getPixels(rowBuf, 0, bw, 0, row, bw, 1)
            for (col in 0 until bw) {
                val px = x + translateX + col
                if (px < clipX || px >= clipX + clipW) continue
                val src = rowBuf[col]
                val a = (src ushr 24) and 0xFF
                if (a == 255) {
                    pixels[py * width + px] = src
                } else if (a > 0) {
                    blendPixel(x + col, y + row, src, a)
                }
            }
        }
    }

    fun drawText(
        text: String,
        x: Int,
        y: Int,
        color: Int = currentColor,
        scale: Int = 1,
        centered: Boolean = false
    ) {
        val upper = text.uppercase()
        val charW = 6 * scale
        val startX = if (centered) x - (upper.length * charW) / 2 else x
        var cursorX = startX
        val solid = color or (0xFF shl 24)
        for (ch in upper) {
            val glyph = RetroFont5x7.glyph(ch)
            for (row in 0 until 7) {
                val bits = glyph[row]
                if (bits == 0) continue
                for (col in 0 until 5) {
                    if ((bits and (1 shl (4 - col))) != 0) {
                        if (scale == 1) {
                            setPixel(cursorX + col, y + row, solid)
                        } else {
                            fillRect(cursorX + col * scale, y + row * scale, scale, scale, solid)
                        }
                    }
                }
            }
            cursorX += charW
        }
    }

    fun drawTextAnchored(text: String, x: Int, y: Int, anchor: Int, scale: Int = 1) {
        val textW = text.length * 6 * scale
        val textH = 7 * scale
        val ax = when {
            (anchor and 1) != 0 -> x - textW / 2  // HCENTER
            (anchor and 8) != 0 -> x - textW      // RIGHT
            else -> x                             // LEFT
        }
        val ay = when {
            (anchor and 32) != 0 -> y - textH     // BOTTOM
            (anchor and 64) != 0 -> y - textH + 1 // BASELINE
            (anchor and 2) != 0 -> y - textH / 2  // VCENTER
            else -> y                             // TOP
        }
        drawText(text, ax, ay, currentColor, scale, centered = false)
    }

    fun copyFrom(other: J2meFramebuffer) {
        if (other.width != width || other.height != height) return
        if (useSkia && other.useSkia) {
            other.syncSkiaFromPixels()
            val c = skiaCanvas!!
            val syncedIdentity = syncedTransX == 0 && syncedTransY == 0 &&
                syncedClipX == 0 && syncedClipY == 0 && syncedClipW == width && syncedClipH == height
            if (syncedIdentity) {
                c.drawBitmap(other.backingBitmap!!, 0f, 0f, opaqueBitmapPaint)
            } else {
                c.restoreToCount(baseSaveCount)
                c.save()
                syncedClipX = 0
                syncedClipY = 0
                syncedClipW = width
                syncedClipH = height
                syncedTransX = 0
                syncedTransY = 0
                c.drawBitmap(other.backingBitmap!!, 0f, 0f, opaqueBitmapPaint)
                skiaClipDirty = true
            }
            skiaDirtyFromPixels = false
            pixelsDirtyFromSkia = true
            return
        }
        if (other.useSkia) other.syncPixelsFromSkia()
        System.arraycopy(other.pixels, 0, pixels, 0, pixels.size)
        markPixelsModified()
    }

    /**
     * Copies a rectangular sub-region from [other] (used by MIDP 2.0 4-arg GameCanvas.flushGraphics(x,y,w,h)).
     */
    fun copyRegionFrom(other: J2meFramebuffer, x: Int, y: Int, w: Int, h: Int) {
        if (other.width != width || other.height != height || w <= 0 || h <= 0) return
        val x0 = x.coerceIn(0, width)
        val y0 = y.coerceIn(0, height)
        val x1 = (x + w).coerceIn(x0, width)
        val y1 = (y + h).coerceIn(y0, height)
        if (x0 >= x1 || y0 >= y1) return
        if (useSkia && other.useSkia) {
            other.syncSkiaFromPixels()
            syncSkiaFromPixels()
            val c = skiaCanvas!!
            val sr = srcRect!!
            val dr = dstRect!!
            sr.set(x0, y0, x1, y1)
            dr.set(x0, y0, x1, y1)
            val syncedIdentity = syncedTransX == 0 && syncedTransY == 0 &&
                syncedClipX == 0 && syncedClipY == 0 && syncedClipW == width && syncedClipH == height
            if (syncedIdentity) {
                c.drawBitmap(other.backingBitmap!!, sr, dr, opaqueBitmapPaint)
            } else {
                c.restoreToCount(baseSaveCount)
                c.save()
                syncedClipX = 0
                syncedClipY = 0
                syncedClipW = width
                syncedClipH = height
                syncedTransX = 0
                syncedTransY = 0
                c.drawBitmap(other.backingBitmap!!, sr, dr, opaqueBitmapPaint)
                skiaClipDirty = true
            }
            pixelsDirtyFromSkia = true
            return
        }
        if (other.useSkia) other.syncPixelsFromSkia()
        if (useSkia) syncPixelsFromSkia()
        val copyW = x1 - x0
        for (row in y0 until y1) {
            val off = row * width + x0
            System.arraycopy(other.pixels, off, pixels, off, copyW)
        }
        markPixelsModified()
    }

    fun copyToBitmap(target: Bitmap) {
        if (useSkia) {
            syncSkiaFromPixels()
            var c: Canvas? = null
            for (i in 0 until 4) {
                if (targetBitmaps[i] === target) {
                    c = targetCanvases[i]
                    break
                }
            }
            if (c == null) {
                val slot = nextTargetSlot and 3
                nextTargetSlot = slot + 1
                c = Canvas(target)
                targetBitmaps[slot] = target
                targetCanvases[slot] = c
            }
            c.drawBitmap(backingBitmap!!, 0f, 0f, opaqueBitmapPaint)
            return
        }
        target.setPixels(pixels, 0, width, 0, 0, width, height)
    }

    companion object {
        fun createOffscreen(width: Int, height: Int, hasAlphaChannel: Boolean = false): J2meFramebuffer {
            val safeW = width.coerceIn(1, 2048)
            val safeH = height.coerceIn(1, 2048)
            return J2meFramebuffer(safeW, safeH, allowArbitrarySize = true, hasAlphaChannel = hasAlphaChannel).apply {
                clear(0xFFFFFFFF.toInt())
            }
        }

        fun resolveAnchorX(x: Int, w: Int, anchor: Int): Int = when {
            (anchor and 1) != 0 -> x - w / 2 // HCENTER
            (anchor and 8) != 0 -> x - w     // RIGHT
            else -> x                        // LEFT
        }

        fun resolveAnchorY(y: Int, h: Int, anchor: Int): Int = when {
            (anchor and 2) != 0 -> y - h / 2  // VCENTER
            (anchor and 32) != 0 -> y - h     // BOTTOM
            (anchor and 64) != 0 -> y - h     // BASELINE
            else -> y                         // TOP
        }
    }
}

private object RetroFont5x7 {
    private val EMPTY = intArrayOf(0, 0, 0, 0, 0, 0, 0)
    private val GLYPHS: Map<Char, IntArray> = mapOf(
        'A' to intArrayOf(0x0E, 0x11, 0x11, 0x1F, 0x11, 0x11, 0x11),
        'B' to intArrayOf(0x1E, 0x11, 0x11, 0x1E, 0x11, 0x11, 0x1E),
        'C' to intArrayOf(0x0E, 0x11, 0x10, 0x10, 0x10, 0x11, 0x0E),
        'D' to intArrayOf(0x1C, 0x12, 0x11, 0x11, 0x11, 0x12, 0x1C),
        'E' to intArrayOf(0x1F, 0x10, 0x10, 0x1E, 0x10, 0x10, 0x1F),
        'F' to intArrayOf(0x1F, 0x10, 0x10, 0x1E, 0x10, 0x10, 0x10),
        'G' to intArrayOf(0x0E, 0x11, 0x10, 0x17, 0x11, 0x11, 0x0F),
        'H' to intArrayOf(0x11, 0x11, 0x11, 0x1F, 0x11, 0x11, 0x11),
        'I' to intArrayOf(0x0E, 0x04, 0x04, 0x04, 0x04, 0x04, 0x0E),
        'J' to intArrayOf(0x07, 0x02, 0x02, 0x02, 0x02, 0x12, 0x0C),
        'K' to intArrayOf(0x11, 0x12, 0x14, 0x18, 0x14, 0x12, 0x11),
        'L' to intArrayOf(0x10, 0x10, 0x10, 0x10, 0x10, 0x10, 0x1F),
        'M' to intArrayOf(0x11, 0x1B, 0x15, 0x15, 0x11, 0x11, 0x11),
        'N' to intArrayOf(0x11, 0x19, 0x15, 0x13, 0x11, 0x11, 0x11),
        'O' to intArrayOf(0x0E, 0x11, 0x11, 0x11, 0x11, 0x11, 0x0E),
        'P' to intArrayOf(0x1E, 0x11, 0x11, 0x1E, 0x10, 0x10, 0x10),
        'Q' to intArrayOf(0x0E, 0x11, 0x11, 0x11, 0x15, 0x12, 0x0D),
        'R' to intArrayOf(0x1E, 0x11, 0x11, 0x1E, 0x14, 0x12, 0x11),
        'S' to intArrayOf(0x0F, 0x10, 0x10, 0x0E, 0x01, 0x01, 0x1E),
        'T' to intArrayOf(0x1F, 0x04, 0x04, 0x04, 0x04, 0x04, 0x04),
        'U' to intArrayOf(0x11, 0x11, 0x11, 0x11, 0x11, 0x11, 0x0E),
        'V' to intArrayOf(0x11, 0x11, 0x11, 0x11, 0x11, 0x0A, 0x04),
        'W' to intArrayOf(0x11, 0x11, 0x11, 0x15, 0x15, 0x1B, 0x11),
        'X' to intArrayOf(0x11, 0x11, 0x0A, 0x04, 0x0A, 0x11, 0x11),
        'Y' to intArrayOf(0x11, 0x11, 0x0A, 0x04, 0x04, 0x04, 0x04),
        'Z' to intArrayOf(0x1F, 0x01, 0x02, 0x04, 0x08, 0x10, 0x1F),
        '0' to intArrayOf(0x0E, 0x11, 0x13, 0x15, 0x19, 0x11, 0x0E),
        '1' to intArrayOf(0x04, 0x0C, 0x04, 0x04, 0x04, 0x04, 0x0E),
        '2' to intArrayOf(0x0E, 0x11, 0x01, 0x06, 0x08, 0x10, 0x1F),
        '3' to intArrayOf(0x1E, 0x01, 0x01, 0x0E, 0x01, 0x01, 0x1E),
        '4' to intArrayOf(0x02, 0x06, 0x0A, 0x12, 0x1F, 0x02, 0x02),
        '5' to intArrayOf(0x1F, 0x10, 0x1E, 0x01, 0x01, 0x11, 0x0E),
        '6' to intArrayOf(0x0E, 0x10, 0x10, 0x1E, 0x11, 0x11, 0x0E),
        '7' to intArrayOf(0x1F, 0x01, 0x02, 0x04, 0x08, 0x08, 0x08),
        '8' to intArrayOf(0x0E, 0x11, 0x11, 0x0E, 0x11, 0x11, 0x0E),
        '9' to intArrayOf(0x0E, 0x11, 0x11, 0x0F, 0x01, 0x01, 0x0E),
        ':' to intArrayOf(0x00, 0x04, 0x04, 0x00, 0x04, 0x04, 0x00),
        '-' to intArrayOf(0x00, 0x00, 0x00, 0x1F, 0x00, 0x00, 0x00),
        '+' to intArrayOf(0x00, 0x04, 0x04, 0x1F, 0x04, 0x04, 0x00),
        '/' to intArrayOf(0x01, 0x02, 0x02, 0x04, 0x08, 0x08, 0x10),
        '.' to intArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x0C, 0x0C),
        ',' to intArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x04, 0x08),
        '!' to intArrayOf(0x04, 0x04, 0x04, 0x04, 0x04, 0x00, 0x04),
        '?' to intArrayOf(0x0E, 0x11, 0x01, 0x06, 0x04, 0x00, 0x04),
        '*' to intArrayOf(0x00, 0x15, 0x0E, 0x1F, 0x0E, 0x15, 0x00),
        '#' to intArrayOf(0x0A, 0x0A, 0x1F, 0x0A, 0x1F, 0x0A, 0x0A),
        '[' to intArrayOf(0x0E, 0x08, 0x08, 0x08, 0x08, 0x08, 0x0E),
        ']' to intArrayOf(0x0E, 0x02, 0x02, 0x02, 0x02, 0x02, 0x0E),
        '(' to intArrayOf(0x02, 0x04, 0x08, 0x08, 0x08, 0x04, 0x02),
        ')' to intArrayOf(0x08, 0x04, 0x02, 0x02, 0x02, 0x04, 0x08),
        '%' to intArrayOf(0x18, 0x19, 0x02, 0x04, 0x08, 0x13, 0x03),
        '<' to intArrayOf(0x02, 0x04, 0x08, 0x10, 0x08, 0x04, 0x02),
        '>' to intArrayOf(0x08, 0x04, 0x02, 0x01, 0x02, 0x04, 0x08),
        '=' to intArrayOf(0x00, 0x00, 0x1F, 0x00, 0x1F, 0x00, 0x00),
        '_' to intArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x1F),
        '\'' to intArrayOf(0x04, 0x04, 0x08, 0x00, 0x00, 0x00, 0x00),
        '"' to intArrayOf(0x0A, 0x0A, 0x00, 0x00, 0x00, 0x00, 0x00),
        ';' to intArrayOf(0x00, 0x04, 0x04, 0x00, 0x04, 0x04, 0x08),
        '&' to intArrayOf(0x0C, 0x12, 0x14, 0x08, 0x15, 0x12, 0x0D),
        '$' to intArrayOf(0x04, 0x0F, 0x14, 0x0E, 0x05, 0x1E, 0x04),
        '@' to intArrayOf(0x0E, 0x11, 0x17, 0x15, 0x17, 0x10, 0x0E),
        '\\' to intArrayOf(0x10, 0x08, 0x08, 0x04, 0x02, 0x02, 0x01),
        '|' to intArrayOf(0x04, 0x04, 0x04, 0x04, 0x04, 0x04, 0x04),
        '^' to intArrayOf(0x04, 0x0A, 0x11, 0x00, 0x00, 0x00, 0x00),
        '~' to intArrayOf(0x00, 0x00, 0x08, 0x15, 0x02, 0x00, 0x00),
        ' ' to EMPTY
    )

    fun glyph(ch: Char): IntArray = GLYPHS[ch] ?: EMPTY
}
