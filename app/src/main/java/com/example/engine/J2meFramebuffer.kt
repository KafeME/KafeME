package com.example.engine

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * High-performance lock-free pixel framebuffer.
 * Primary display framebuffers are strictly locked to 240x320 or 320x240;
 * offscreen mutable MIDP Image buffers can be created via [createOffscreen].
 */
class J2meFramebuffer private constructor(
    val width: Int,
    val height: Int,
    @Suppress("UNUSED_PARAMETER") allowArbitrarySize: Boolean
) {
    constructor(width: Int, height: Int) : this(width, height, false) {
        require(
            (width == 240 && height == 320) || (width == 320 && height == 240)
        ) {
            "KafeME strictly enforces 240x320 portrait or 320x240 landscape resolution (got ${width}x${height})."
        }
    }

    val pixels: IntArray = IntArray(width * height)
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

    fun resetState() {
        translateX = 0
        translateY = 0
        clipX = 0
        clipY = 0
        clipW = width
        clipH = height
        currentColor = 0xFF000000.toInt()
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
        clipX = x0
        clipY = y0
        clipW = x1 - x0
        clipH = y1 - y0
    }

    fun clipRect(x: Int, y: Int, w: Int, h: Int) {
        val sx = x + translateX
        val sy = y + translateY
        val nx0 = max(clipX, sx).coerceIn(0, width)
        val ny0 = max(clipY, sy).coerceIn(0, height)
        val nx1 = min(clipX + clipW, sx + w).coerceIn(nx0, width)
        val ny1 = min(clipY + clipH, sy + h).coerceIn(ny0, height)
        clipX = nx0
        clipY = ny0
        clipW = nx1 - nx0
        clipH = ny1 - ny0
    }

    fun translate(dx: Int, dy: Int) {
        translateX += dx
        translateY += dy
    }

    fun clear(argb: Int) {
        pixels.fill(argb or (0xFF shl 24))
    }

    fun clearRaw(argb: Int) {
        pixels.fill(argb)
    }

    fun setPixel(x: Int, y: Int, color: Int = currentColor) {
        val px = x + translateX
        val py = y + translateY
        if (px >= clipX && px < clipX + clipW && py >= clipY && py < clipY + clipH) {
            pixels[py * width + px] = color
        }
    }

    fun blendPixel(x: Int, y: Int, color: Int, alpha: Int) {
        val px = x + translateX
        val py = y + translateY
        if (px < clipX || px >= clipX + clipW || py < clipY || py >= clipY + clipH) return
        val a = alpha.coerceIn(0, 255)
        if (a == 0) return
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
        if (alpha == 0) return
        if (alpha < 255) {
            fillRectAlpha(x, y, w, h, color, alpha)
            return
        }
        val x0 = max(clipX, x + translateX)
        val y0 = max(clipY, y + translateY)
        val x1 = min(clipX + clipW, x + translateX + w)
        val y1 = min(clipY + clipH, y + translateY + h)
        if (x0 >= x1 || y0 >= y1) return
        val solid = color or (0xFF shl 24)
        for (row in y0 until y1) {
            pixels.fill(solid, row * width + x0, row * width + x1)
        }
    }

    fun fillRectAlpha(x: Int, y: Int, w: Int, h: Int, color: Int, alpha: Int) {
        if (w <= 0 || h <= 0 || alpha <= 0) return
        val x0 = max(clipX, x + translateX)
        val y0 = max(clipY, y + translateY)
        val x1 = min(clipX + clipW, x + translateX + w)
        val y1 = min(clipY + clipH, y + translateY + h)
        if (x0 >= x1 || y0 >= y1) return
        val a = alpha.coerceIn(0, 255)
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
        if (w <= 0 || h <= 0) return
        fillRect(x, y, w, 1, color)
        fillRect(x, y + h - 1, w, 1, color)
        fillRect(x, y, 1, h, color)
        fillRect(x + w - 1, y, 1, h, color)
    }

    fun drawLine(x0: Int, y0: Int, x1: Int, y1: Int, color: Int = currentColor) {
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
            val alpha = (y - ay).toFloat() / totalH.toFloat()
            val beta = if (segH == 0) 0f else (y - if (secondHalf) by else ay).toFloat() / segH.toFloat()
            var lx = (ax + (cx - ax) * alpha).toInt()
            var rx = if (secondHalf) (bx + (cx - bx) * beta).toInt() else (ax + (bx - ax) * beta).toInt()
            if (lx > rx) { val tmp = lx; lx = rx; rx = tmp }
            fillRect(lx, y, rx - lx + 1, 1, color)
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
        processAlpha: Boolean
    ) {
        if (w <= 0 || h <= 0 || rgbData.isEmpty()) return
        val baseDstX = x + translateX
        val baseDstY = y + translateY
        val startRow = max(0, clipY - baseDstY)
        val endRow = min(h, clipY + clipH - baseDstY)
        val startCol = max(0, clipX - baseDstX)
        val endCol = min(w, clipX + clipW - baseDstX)
        if (startRow >= endRow || startCol >= endCol) return

        val dstPixels = pixels
        val dstStride = width
        val srcSize = rgbData.size
        val opaqueMask = 0xFF shl 24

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
     * Blits a region of a source ARGB pixel buffer supporting all 8 MIDP Sprite.TRANS_* transforms.
     * Transforms:
     * 0=NONE, 1=MIRROR_ROT180, 2=MIRROR, 3=ROT180,
     * 4=MIRROR_ROT270, 5=ROT90, 6=ROT270, 7=MIRROR_ROT90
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
            return
        }

        // Fast path 2: TRANS_MIRROR (horizontal flip — heavily used by left-facing sprites!)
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
            return
        }

        // Fast path 1: TRANS_MIRROR_ROT180 (vertical flip)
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
        if (other.width == width && other.height == height) {
            System.arraycopy(other.pixels, 0, pixels, 0, pixels.size)
        }
    }

    fun copyToBitmap(target: Bitmap) {
        target.setPixels(pixels, 0, width, 0, 0, width, height)
    }

    companion object {
        fun createOffscreen(width: Int, height: Int): J2meFramebuffer {
            val safeW = width.coerceIn(1, 2048)
            val safeH = height.coerceIn(1, 2048)
            return J2meFramebuffer(safeW, safeH, allowArbitrarySize = true).apply {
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
        ' ' to EMPTY
    )

    fun glyph(ch: Char): IntArray = GLYPHS[ch] ?: EMPTY
}
