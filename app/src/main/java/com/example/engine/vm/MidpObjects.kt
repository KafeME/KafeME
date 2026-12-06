package com.example.engine.vm

import android.graphics.Bitmap
import com.example.engine.J2meFramebuffer
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Runtime object representations for KafeME's pure-Kotlin CLDC 1.1 / MIDP 2.0 Virtual Machine.
 */
open class VmObject(
    val className: String,
    primFieldCount: Int = 0,
    refFieldCount: Int = 0
) {
    val primFields: LongArray = if (primFieldCount > 0) LongArray(primFieldCount) else EMPTY_LONG_ARRAY
    val refFields: Array<Any?> = if (refFieldCount > 0) arrayOfNulls(refFieldCount) else EMPTY_REF_ARRAY

    @Volatile
    private var extraFields: ConcurrentHashMap<String, Any>? = null

    @Volatile
    private var monitorObj: Object? = null

    @Volatile
    internal var monitorState: VmMonitor? = null

    fun getMonitor(): Object {
        var m = monitorObj
        if (m == null) {
            synchronized(this) {
                m = monitorObj
                if (m == null) {
                    m = Object()
                    monitorObj = m
                }
            }
        }
        return m!!
    }

    fun getField(name: String): Any? {
        val raw = extraFields?.get(name) ?: return null
        return if (raw === NULL_SENTINEL) null else raw
    }

    fun setField(name: String, value: Any?) {
        var map = extraFields
        if (map == null) {
            synchronized(this) {
                map = extraFields
                if (map == null) {
                    map = ConcurrentHashMap(4)
                    extraFields = map
                }
            }
        }
        map!![name] = value ?: NULL_SENTINEL
    }

    override fun toString(): String {
        (getField("__str") as? String)?.let { return it }
        (getField("__sb") as? StringBuilder)?.let { return it.toString() }
        return when (className) {
            "java/lang/Integer",
            "java/lang/Long",
            "java/lang/Short",
            "java/lang/Byte",
            "java/lang/Float",
            "java/lang/Double",
            "java/lang/Boolean" -> getField("value")?.toString()
                ?: "${className.replace('/', '.')}@${Integer.toHexString(System.identityHashCode(this))}"
            "java/lang/Character" -> (getField("value") as? Number)?.toInt()?.toChar()?.toString() ?: ""
            "java/util/Date" -> java.util.Date((getField("__time") as? Number)?.toLong() ?: 0L).toString()
            "java/io/ByteArrayOutputStream" -> (getField("__baos") as? java.io.ByteArrayOutputStream)
                ?.let { runCatching { it.toString("UTF-8") }.getOrNull() } ?: ""
            "javax/microedition/lcdui/TextBox" -> (getField("__alertText") as? String) ?: ""
            else -> "${className.replace('/', '.')}@${Integer.toHexString(System.identityHashCode(this))}"
        }
    }

    companion object {
        val NULL_SENTINEL = Any()
        private val EMPTY_LONG_ARRAY = LongArray(0)
        private val EMPTY_REF_ARRAY = emptyArray<Any?>()
    }
}

class VmMidpImage(
    val width: Int,
    val height: Int,
    val pixels: IntArray,
    val mutableFb: J2meFramebuffer? = null,
    val isFullyOpaque: Boolean = false,
    private var nativeBitmap: Bitmap? = null
) : VmObject("javax/microedition/lcdui/Image") {

    val isMutable: Boolean get() = mutableFb != null

    @Volatile
    private var bitmapCreationAttempted: Boolean = nativeBitmap != null

    fun currentPixels(): IntArray {
        val fb = mutableFb
        if (fb != null) {
            fb.syncPixelsFromSkia()
            return fb.pixels
        }
        return pixels
    }

    fun currentBitmap(): Bitmap? {
        val fb = mutableFb
        if (fb != null) {
            fb.syncSkiaFromPixels()
            return fb.backingBitmap
        }
        val existing = nativeBitmap
        if (existing != null && !existing.isRecycled) return existing
        if (!bitmapCreationAttempted && width > 0 && height > 0 && pixels.size >= width * height) {
            bitmapCreationAttempted = true
            nativeBitmap = runCatching {
                Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
            }.getOrNull()
        }
        return nativeBitmap
    }

    /**
     * J2ME-Loader-style hardware/Skia region blit with automatic software IntArray fallback.
     */
    fun blitTo(
        fb: J2meFramebuffer,
        srcX: Int,
        srcY: Int,
        regionW: Int,
        regionH: Int,
        transform: Int,
        dstX: Int,
        dstY: Int
    ) {
        if (fb.useSkia) {
            val bmp = currentBitmap()
            if (bmp != null && fb.blitBitmapRegion(bmp, srcX, srcY, regionW, regionH, transform, dstX, dstY, isFullyOpaque)) {
                return
            }
        }
        fb.blitRegion(
            srcPixels = currentPixels(),
            srcFullW = width,
            srcFullH = height,
            srcX = srcX,
            srcY = srcY,
            regionW = regionW,
            regionH = regionH,
            transform = transform,
            dstX = dstX,
            dstY = dstY,
            srcOpaque = isFullyOpaque
        )
    }

    companion object {
        fun fromBitmap(bitmap: Bitmap): VmMidpImage {
            val w = bitmap.width
            val h = bitmap.height
            val px = IntArray(w * h)
            bitmap.getPixels(px, 0, w, 0, 0, w, h)
            var opaque = !bitmap.hasAlpha()
            if (!opaque) {
                opaque = true
                var i = 0
                val n = px.size
                while (i < n) {
                    if ((px[i] ushr 24) != 0xFF) {
                        opaque = false
                        break
                    }
                    i++
                }
            }
            // Keep the native Android Bitmap alive (J2ME-Loader style) for zero-copy Skia blitting.
            // Android Canvas.drawBitmap() throws RuntimeException if a bitmap hasAlpha() && !isPremultiplied,
            // so always guarantee a premultiplied ARGB_8888 nativeBitmap while keeping unpremultiplied ARGB in px.
            val needsRebuild = bitmap.config != Bitmap.Config.ARGB_8888 ||
                (bitmap.hasAlpha() && !bitmap.isPremultiplied)
            val keptBitmap = if (!needsRebuild) {
                bitmap
            } else {
                val rebuilt = runCatching {
                    if (bitmap.hasAlpha() && !bitmap.isPremultiplied) {
                        Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
                    } else {
                        bitmap.copy(Bitmap.Config.ARGB_8888, false)
                    }
                }.getOrNull()
                if (rebuilt != null && rebuilt !== bitmap && !bitmap.isRecycled) {
                    bitmap.recycle()
                }
                rebuilt ?: bitmap
            }
            return VmMidpImage(w, h, px, null, isFullyOpaque = opaque, nativeBitmap = keptBitmap)
        }

        fun createMutable(
            width: Int,
            height: Int,
            fillArgb: Int = 0xFFFFFFFF.toInt(),
            hasAlphaChannel: Boolean = false
        ): VmMidpImage {
            val fb = J2meFramebuffer.createOffscreen(width, height, hasAlphaChannel = hasAlphaChannel)
            fb.clearRaw(fillArgb)
            return VmMidpImage(
                fb.width,
                fb.height,
                fb.pixels,
                fb,
                isFullyOpaque = false,
                nativeBitmap = fb.backingBitmap
            )
        }
    }
}

class VmGraphics(
    val fb: J2meFramebuffer
) : VmObject("javax/microedition/lcdui/Graphics") {
    var font: VmFont = VmFont.DEFAULT
    var strokeStyle: Int = 0
}

class VmFont(
    val face: Int = 0,
    val style: Int = 0,
    val size: Int = 0
) : VmObject("javax/microedition/lcdui/Font") {
    val scale: Int get() = if (size == 16) 2 else 1
    val heightPx: Int get() = if (size == 16) 15 else if (size == 8) 9 else 11
    val charWidthPx: Int get() = 6 * scale
    val isPlain: Boolean get() = style == 0
    val isBold: Boolean get() = (style and 1) != 0
    val isItalic: Boolean get() = (style and 2) != 0
    val isUnderlined: Boolean get() = (style and 4) != 0

    companion object {
        val DEFAULT = VmFont()
    }
}

class VmClassToken(val targetClassName: String) : VmObject("java/lang/Class")

class VmThrowable(
    val vmObj: VmObject,
    message: String? = null
) : RuntimeException(message ?: vmObj.className)

/**
 * File-backed MIDP 2.0 RecordStore (RMS) persisted atomically inside app-private storage.
 */
class VmRecordStore(
    val storeName: String,
    private val storeDir: File,
    private val inMemoryOnly: Boolean = false
) : VmObject("javax/microedition/rms/RecordStore") {

    private val records = LinkedHashMap<Int, ByteArray>()
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<VmObject>()
    private var nextId = 1
    private var version = 1
    private var lastModified = System.currentTimeMillis()

    init {
        if (!inMemoryOnly) {
            loadFromDisk()
        }
    }

    fun addRecordListener(listener: VmObject) {
        if (!listeners.contains(listener)) listeners.add(listener)
    }

    fun removeRecordListener(listener: VmObject) {
        listeners.remove(listener)
    }

    fun listenersSnapshot(): List<VmObject> = listeners.toList()

    @Synchronized
    fun addRecord(data: ByteArray?, offset: Int, numBytes: Int): Int {
        val id = nextId++
        val slice = if (data != null && numBytes > 0) {
            val start = offset.coerceIn(0, data.size)
            val end = (offset + numBytes).coerceIn(start, data.size)
            data.copyOfRange(start, end)
        } else {
            ByteArray(0)
        }
        records[id] = slice
        version++
        lastModified = System.currentTimeMillis()
        saveRecordToDisk(id, slice)
        saveMetaToDisk()
        return id
    }

    @Synchronized
    fun setRecord(recordId: Int, data: ByteArray?, offset: Int, numBytes: Int) {
        val slice = if (data != null && numBytes > 0) {
            val start = offset.coerceIn(0, data.size)
            val end = (offset + numBytes).coerceIn(start, data.size)
            data.copyOfRange(start, end)
        } else {
            ByteArray(0)
        }
        records[recordId] = slice
        if (recordId >= nextId) nextId = recordId + 1
        version++
        lastModified = System.currentTimeMillis()
        saveRecordToDisk(recordId, slice)
        saveMetaToDisk()
    }

    @Synchronized
    fun getRecord(recordId: Int): ByteArray {
        val rec = records[recordId]
            ?: throw VmThrowable(VmObject("javax/microedition/rms/InvalidRecordIDException"))
        return rec.copyOf()
    }

    @Synchronized
    fun getRecordSize(recordId: Int): Int {
        val rec = records[recordId]
            ?: throw VmThrowable(VmObject("javax/microedition/rms/InvalidRecordIDException"))
        return rec.size
    }

    @Synchronized
    fun getNumRecords(): Int = records.size

    @Synchronized
    fun getNextRecordID(): Int = nextId

    @Synchronized
    fun getVersion(): Int = version

    @Synchronized
    fun getLastModified(): Long = lastModified

    @Synchronized
    fun getTotalSize(): Int = records.values.sumOf { it.size }

    @Synchronized
    fun getRecordIds(): List<Int> = records.keys.toList()

    @Synchronized
    fun deleteRecord(recordId: Int) {
        if (!records.containsKey(recordId)) {
            throw VmThrowable(VmObject("javax/microedition/rms/InvalidRecordIDException"))
        }
        records.remove(recordId)
        version++
        lastModified = System.currentTimeMillis()
        File(storeDir, "rec_$recordId.bin").delete()
        saveMetaToDisk()
    }

    @Synchronized
    fun flushToDisk() {
        if (inMemoryOnly) return
        runCatching {
            storeDir.mkdirs()
            for ((id, data) in records) {
                saveRecordToDisk(id, data)
            }
            saveMetaToDisk()
        }
    }

    private fun loadFromDisk() {
        storeDir.mkdirs()
        val metaFile = File(storeDir, "store_meta.txt")
        if (metaFile.exists()) {
            runCatching {
                metaFile.readLines().forEach { line ->
                    val parts = line.split('=', limit = 2)
                    if (parts.size == 2) {
                        when (parts[0]) {
                            "nextId" -> parts[1].toIntOrNull()?.let { nextId = maxOf(nextId, it) }
                            "version" -> parts[1].toIntOrNull()?.let { version = it }
                            "lastModified" -> parts[1].toLongOrNull()?.let { lastModified = it }
                        }
                    }
                }
            }
        }
        storeDir.listFiles()
            ?.filter { it.name.startsWith("rec_") && it.name.endsWith(".bin") }
            ?.sortedBy { it.name.removePrefix("rec_").removeSuffix(".bin").toIntOrNull() ?: Int.MAX_VALUE }
            ?.forEach { file ->
                val id = file.name.removePrefix("rec_").removeSuffix(".bin").toIntOrNull()
                if (id != null) {
                    runCatching {
                        records[id] = file.readBytes()
                        if (id >= nextId) nextId = id + 1
                    }
                }
            }
    }

    private fun saveRecordToDisk(id: Int, data: ByteArray) {
        if (inMemoryOnly) return
        runCatching {
            storeDir.mkdirs()
            val target = File(storeDir, "rec_$id.bin")
            val tmp = File(storeDir, "rec_$id.bin.tmp")
            tmp.writeBytes(data)
            if (!tmp.renameTo(target)) {
                target.writeBytes(data)
                tmp.delete()
            }
        }
    }

    private fun saveMetaToDisk() {
        if (inMemoryOnly) return
        runCatching {
            storeDir.mkdirs()
            val target = File(storeDir, "store_meta.txt")
            val tmp = File(storeDir, "store_meta.txt.tmp")
            tmp.writeText("name=$storeName\nnextId=$nextId\nversion=$version\nlastModified=$lastModified\n")
            if (!tmp.renameTo(target)) {
                target.writeText("name=$storeName\nnextId=$nextId\nversion=$version\nlastModified=$lastModified\n")
                tmp.delete()
            }
        }
    }
}

class VmRecordEnumeration(
    private val store: VmRecordStore,
    private var ids: List<Int>,
    private val filterFn: ((ByteArray) -> Boolean)? = null,
    private val comparatorFn: ((ByteArray, ByteArray) -> Int)? = null
) : VmObject("javax/microedition/rms/RecordEnumeration") {
    private var cursor = 0
    private var keptUpdated = false

    fun numRecords(): Int = ids.size
    fun hasNextElement(): Boolean = cursor < ids.size
    fun hasPreviousElement(): Boolean = cursor > 0
    fun nextRecordId(): Int {
        if (cursor >= ids.size) {
            throw VmThrowable(VmObject("javax/microedition/rms/InvalidRecordIDException"))
        }
        return ids[cursor++]
    }
    fun previousRecordId(): Int {
        if (cursor <= 0) {
            throw VmThrowable(VmObject("javax/microedition/rms/InvalidRecordIDException"))
        }
        return ids[--cursor]
    }
    fun nextRecord(): ByteArray = store.getRecord(nextRecordId())
    fun previousRecord(): ByteArray = store.getRecord(previousRecordId())
    fun reset() { cursor = 0 }
    fun rebuild() {
        var nextIds = store.getRecordIds()
        val f = filterFn
        if (f != null) {
            nextIds = nextIds.filter { id ->
                runCatching { f(store.getRecord(id)) }.getOrDefault(true)
            }
        }
        val cmp = comparatorFn
        if (cmp != null && nextIds.size > 1) {
            val cache = HashMap<Int, ByteArray>(nextIds.size)
            nextIds.forEach { id -> runCatching { cache[id] = store.getRecord(id) } }
            nextIds = nextIds.sortedWith { a, b ->
                val ba = cache[a] ?: ByteArray(0)
                val bb = cache[b] ?: ByteArray(0)
                runCatching { cmp(ba, bb) }.getOrDefault(0)
            }
        }
        ids = nextIds
        cursor = cursor.coerceIn(0, ids.size)
    }
    fun keepUpdated(flag: Boolean) { keptUpdated = flag }
    fun isKeptUpdated(): Boolean = keptUpdated
    fun destroy() { ids = emptyList(); cursor = 0 }
}

class VmSprite(
    var image: VmMidpImage,
    var frameWidth: Int,
    var frameHeight: Int
) : VmObject("javax/microedition/lcdui/game/Sprite") {
    var x: Int = 0
    var y: Int = 0
    var visible: Boolean = true
    var currentFrame: Int = 0
    var transform: Int = 0
    var refPixelX: Int = 0
    var refPixelY: Int = 0
    var frameSequence: IntArray? = null

    var collisionX: Int = 0
    var collisionY: Int = 0
    var collisionW: Int = frameWidth
    var collisionH: Int = frameHeight

    fun copyFrom(other: VmSprite) {
        image = other.image
        frameWidth = other.frameWidth
        frameHeight = other.frameHeight
        x = other.x
        y = other.y
        visible = other.visible
        currentFrame = other.currentFrame
        transform = other.transform
        refPixelX = other.refPixelX
        refPixelY = other.refPixelY
        frameSequence = other.frameSequence?.copyOf()
        collisionX = other.collisionX
        collisionY = other.collisionY
        collisionW = other.collisionW
        collisionH = other.collisionH
    }

    fun setImage(newImage: VmMidpImage, newFrameWidth: Int, newFrameHeight: Int) {
        val prevCount = totalRawFrames()
        image = newImage
        frameWidth = newFrameWidth.coerceAtLeast(1)
        frameHeight = newFrameHeight.coerceAtLeast(1)
        if (totalRawFrames() < prevCount) {
            frameSequence = null
            currentFrame = 0
        }
        collisionX = 0
        collisionY = 0
        collisionW = frameWidth
        collisionH = frameHeight
    }

    fun defineCollisionRectangle(cx: Int, cy: Int, cw: Int, ch: Int) {
        collisionX = cx
        collisionY = cy
        collisionW = cw.coerceAtLeast(0)
        collisionH = ch.coerceAtLeast(0)
    }

    fun transformedWidth(): Int = if ((transform and 4) != 0) frameHeight else frameWidth
    fun transformedHeight(): Int = if ((transform and 4) != 0) frameWidth else frameHeight

    fun worldRefPixelX(): Int = x + transformedRefOffsetX()
    fun worldRefPixelY(): Int = y + transformedRefOffsetY()

    fun setRefPixelPosition(rx: Int, ry: Int) {
        x = rx - transformedRefOffsetX()
        y = ry - transformedRefOffsetY()
    }

    fun setTransformKeepRef(newTransform: Int) {
        val oldRx = worldRefPixelX()
        val oldRy = worldRefPixelY()
        transform = newTransform
        setRefPixelPosition(oldRx, oldRy)
    }

    private fun transformedRefOffsetX(): Int = when (transform) {
        2, 3 -> frameWidth - 1 - refPixelX
        4, 6 -> refPixelY
        5, 7 -> frameHeight - 1 - refPixelY
        else -> refPixelX
    }

    private fun transformedRefOffsetY(): Int = when (transform) {
        1, 3 -> frameHeight - 1 - refPixelY
        4, 5 -> refPixelX
        6, 7 -> frameWidth - 1 - refPixelX
        else -> refPixelY
    }

    fun totalRawFrames(): Int {
        val cols = maxOf(1, image.width / maxOf(1, frameWidth))
        val rows = maxOf(1, image.height / maxOf(1, frameHeight))
        return cols * rows
    }

    fun sequenceLength(): Int = frameSequence?.size ?: totalRawFrames()

    private fun currentFrameSrcOrigin(): Pair<Int, Int> {
        val rawIdx = frameSequence?.getOrNull(currentFrame) ?: currentFrame
        val cols = maxOf(1, image.width / maxOf(1, frameWidth))
        val sx = (rawIdx % cols) * frameWidth
        val sy = (rawIdx / cols) * frameHeight
        return sx to sy
    }

    private fun collisionBoundsInWorld(): IntArray {
        val tw = transformedWidth()
        val th = transformedHeight()
        val (rx0, ry0, rx1, ry1) = when (transform) {
            1 -> intArrayOf(collisionX, frameHeight - collisionY - collisionH, collisionX + collisionW, frameHeight - collisionY)
            2 -> intArrayOf(frameWidth - collisionX - collisionW, collisionY, frameWidth - collisionX, collisionY + collisionH)
            3 -> intArrayOf(frameWidth - collisionX - collisionW, frameHeight - collisionY - collisionH, frameWidth - collisionX, frameHeight - collisionY)
            4 -> intArrayOf(collisionY, collisionX, collisionY + collisionH, collisionX + collisionW)
            5 -> intArrayOf(frameHeight - collisionY - collisionH, collisionX, frameHeight - collisionY, collisionX + collisionW)
            6 -> intArrayOf(collisionY, frameWidth - collisionX - collisionW, collisionY + collisionH, frameWidth - collisionX)
            7 -> intArrayOf(frameHeight - collisionY - collisionH, frameWidth - collisionX - collisionW, frameHeight - collisionY, frameWidth - collisionX)
            else -> intArrayOf(collisionX, collisionY, collisionX + collisionW, collisionY + collisionH)
        }
        return intArrayOf(
            x + rx0.coerceIn(0, tw),
            y + ry0.coerceIn(0, th),
            x + rx1.coerceIn(0, tw),
            y + ry1.coerceIn(0, th)
        )
    }

    private fun isOpaqueAtWorld(wx: Int, wy: Int, srcPx: IntArray, frameSx: Int, frameSy: Int): Boolean {
        val dx = wx - x
        val dy = wy - y
        val (lx, ly) = when (transform) {
            1 -> dx to (frameHeight - 1 - dy)
            2 -> (frameWidth - 1 - dx) to dy
            3 -> (frameWidth - 1 - dx) to (frameHeight - 1 - dy)
            4 -> dy to dx
            5 -> dy to (frameHeight - 1 - dx)
            6 -> (frameWidth - 1 - dy) to dx
            7 -> (frameWidth - 1 - dy) to (frameHeight - 1 - dx)
            else -> dx to dy
        }
        if (lx !in 0 until frameWidth || ly !in 0 until frameHeight) return false
        val sx = frameSx + lx
        val sy = frameSy + ly
        if (sx !in 0 until image.width || sy !in 0 until image.height) return false
        val idx = sy * image.width + sx
        if (idx !in srcPx.indices) return false
        return ((srcPx[idx] ushr 24) and 0xFF) > 0
    }

    fun collidesWith(other: VmSprite, pixelLevel: Boolean): Boolean {
        if (!visible || !other.visible) return false
        val a = collisionBoundsInWorld()
        val b = other.collisionBoundsInWorld()
        val ix0 = maxOf(a[0], b[0])
        val iy0 = maxOf(a[1], b[1])
        val ix1 = minOf(a[2], b[2])
        val iy1 = minOf(a[3], b[3])
        if (ix0 >= ix1 || iy0 >= iy1) return false
        if (!pixelLevel) return true

        val pxA = image.currentPixels()
        val pxB = other.image.currentPixels()
        val (sxA, syA) = currentFrameSrcOrigin()
        val (sxB, syB) = other.currentFrameSrcOrigin()
        for (wy in iy0 until iy1) {
            for (wx in ix0 until ix1) {
                if (isOpaqueAtWorld(wx, wy, pxA, sxA, syA) && other.isOpaqueAtWorld(wx, wy, pxB, sxB, syB)) {
                    return true
                }
            }
        }
        return false
    }

    fun collidesWith(img: VmMidpImage, imgX: Int, imgY: Int, pixelLevel: Boolean): Boolean {
        if (!visible) return false
        val a = collisionBoundsInWorld()
        val ix0 = maxOf(a[0], imgX)
        val iy0 = maxOf(a[1], imgY)
        val ix1 = minOf(a[2], imgX + img.width)
        val iy1 = minOf(a[3], imgY + img.height)
        if (ix0 >= ix1 || iy0 >= iy1) return false
        if (!pixelLevel) return true

        val pxA = image.currentPixels()
        val pxB = img.currentPixels()
        val (sxA, syA) = currentFrameSrcOrigin()
        for (wy in iy0 until iy1) {
            val rowB = (wy - imgY) * img.width
            for (wx in ix0 until ix1) {
                if (isOpaqueAtWorld(wx, wy, pxA, sxA, syA)) {
                    val bIdx = rowB + (wx - imgX)
                    if (bIdx in pxB.indices && ((pxB[bIdx] ushr 24) and 0xFF) > 0) {
                        return true
                    }
                }
            }
        }
        return false
    }

    fun collidesWith(tl: VmTiledLayer, pixelLevel: Boolean): Boolean {
        if (!visible || !tl.visible) return false
        val a = collisionBoundsInWorld()
        val tlW = tl.columns * tl.tileWidth
        val tlH = tl.rows * tl.tileHeight
        val ix0 = maxOf(a[0], tl.x)
        val iy0 = maxOf(a[1], tl.y)
        val ix1 = minOf(a[2], tl.x + tlW)
        val iy1 = minOf(a[3], tl.y + tlH)
        if (ix0 >= ix1 || iy0 >= iy1) return false

        val startCol = ((ix0 - tl.x) / tl.tileWidth).coerceIn(0, tl.columns - 1)
        val endCol = ((ix1 - 1 - tl.x) / tl.tileWidth).coerceIn(0, tl.columns - 1)
        val startRow = ((iy0 - tl.y) / tl.tileHeight).coerceIn(0, tl.rows - 1)
        val endRow = ((iy1 - 1 - tl.y) / tl.tileHeight).coerceIn(0, tl.rows - 1)

        if (!pixelLevel) {
            for (r in startRow..endRow) {
                for (c in startCol..endCol) {
                    if (tl.resolveStaticTile(c, r) > 0) return true
                }
            }
            return false
        }

        val pxA = image.currentPixels()
        val pxT = tl.image.currentPixels()
        val (sxA, syA) = currentFrameSrcOrigin()
        for (wy in iy0 until iy1) {
            val localTy = wy - tl.y
            val row = localTy / tl.tileHeight
            val inTileY = localTy % tl.tileHeight
            for (wx in ix0 until ix1) {
                if (!isOpaqueAtWorld(wx, wy, pxA, sxA, syA)) continue
                val localTx = wx - tl.x
                val col = localTx / tl.tileWidth
                val inTileX = localTx % tl.tileWidth
                if (tl.isTilePixelOpaque(col, row, inTileX, inTileY, pxT)) {
                    return true
                }
            }
        }
        return false
    }

    fun paintTo(fb: J2meFramebuffer) {
        if (!visible) return
        val (sx, sy) = currentFrameSrcOrigin()
        image.blitTo(
            fb = fb,
            srcX = sx,
            srcY = sy,
            regionW = frameWidth,
            regionH = frameHeight,
            transform = transform,
            dstX = x,
            dstY = y
        )
    }
}

class VmTiledLayer(
    val columns: Int,
    val rows: Int,
    var image: VmMidpImage,
    var tileWidth: Int,
    var tileHeight: Int
) : VmObject("javax/microedition/lcdui/game/TiledLayer") {
    var x: Int = 0
    var y: Int = 0
    var visible: Boolean = true
    private val cells = IntArray(columns * rows)
    private val animatedTiles = HashMap<Int, Int>()
    private var nextAnimId = -1

    fun setStaticTileSet(newImage: VmMidpImage, newTileW: Int, newTileH: Int) {
        val oldCount = maxOf(1, image.width / maxOf(1, tileWidth)) * maxOf(1, image.height / maxOf(1, tileHeight))
        image = newImage
        tileWidth = newTileW.coerceAtLeast(1)
        tileHeight = newTileH.coerceAtLeast(1)
        val newCount = maxOf(1, image.width / tileWidth) * maxOf(1, image.height / tileHeight)
        if (newCount < oldCount) {
            cells.fill(0)
            animatedTiles.clear()
        }
    }

    fun setCell(col: Int, row: Int, tileIndex: Int) {
        if (col in 0 until columns && row in 0 until rows) {
            cells[row * columns + col] = tileIndex
        }
    }

    fun getCell(col: Int, row: Int): Int =
        if (col in 0 until columns && row in 0 until rows) cells[row * columns + col] else 0

    fun fillCells(col: Int, row: Int, numCols: Int, numRows: Int, tileIndex: Int) {
        for (r in row until (row + numRows)) {
            for (c in col until (col + numCols)) {
                setCell(c, r, tileIndex)
            }
        }
    }

    fun createAnimatedTile(staticTileIndex: Int): Int {
        val id = nextAnimId--
        animatedTiles[id] = staticTileIndex
        return id
    }

    fun setAnimatedTile(animIndex: Int, staticTileIndex: Int) {
        animatedTiles[animIndex] = staticTileIndex
    }

    fun getAnimatedTile(animIndex: Int): Int = animatedTiles[animIndex] ?: 0

    fun resolveStaticTile(col: Int, row: Int): Int {
        if (col !in 0 until columns || row !in 0 until rows) return 0
        var tile = cells[row * columns + col]
        if (tile < 0) tile = animatedTiles[tile] ?: 0
        return tile
    }

    fun isTilePixelOpaque(col: Int, row: Int, inTileX: Int, inTileY: Int, tilePixels: IntArray): Boolean {
        val tile = resolveStaticTile(col, row)
        if (tile <= 0) return false
        val colsInSheet = maxOf(1, image.width / maxOf(1, tileWidth))
        val zeroIdx = tile - 1
        val sx = (zeroIdx % colsInSheet) * tileWidth + inTileX
        val sy = (zeroIdx / colsInSheet) * tileHeight + inTileY
        if (sx !in 0 until image.width || sy !in 0 until image.height) return false
        val idx = sy * image.width + sx
        return idx in tilePixels.indices && ((tilePixels[idx] ushr 24) and 0xFF) > 0
    }

    fun paintTo(fb: J2meFramebuffer) {
        if (!visible || tileWidth <= 0 || tileHeight <= 0 || columns <= 0 || rows <= 0) return
        val baseX = x + fb.translateX
        val baseY = y + fb.translateY
        val clipX0 = fb.clipX
        val clipY0 = fb.clipY
        val clipX1 = clipX0 + fb.clipW
        val clipY1 = clipY0 + fb.clipH
        if (clipX0 >= clipX1 || clipY0 >= clipY1) return
        if (baseX >= clipX1 || baseY >= clipY1 ||
            baseX + columns * tileWidth <= clipX0 ||
            baseY + rows * tileHeight <= clipY0
        ) {
            return
        }

        val startCol = if (clipX0 <= baseX) 0 else (clipX0 - baseX) / tileWidth
        val endCol = ((clipX1 - 1 - baseX) / tileWidth + 1).coerceAtMost(columns)
        val startRow = if (clipY0 <= baseY) 0 else (clipY0 - baseY) / tileHeight
        val endRow = ((clipY1 - 1 - baseY) / tileHeight + 1).coerceAtMost(rows)
        if (startCol >= endCol || startRow >= endRow) return

        val colsInSheet = maxOf(1, image.width / tileWidth)
        for (r in startRow until endRow) {
            val dstY = y + r * tileHeight
            for (c in startCol until endCol) {
                val tile = resolveStaticTile(c, r)
                if (tile <= 0) continue
                val zeroIdx = tile - 1
                val sx = (zeroIdx % colsInSheet) * tileWidth
                val sy = (zeroIdx / colsInSheet) * tileHeight
                image.blitTo(
                    fb = fb,
                    srcX = sx,
                    srcY = sy,
                    regionW = tileWidth,
                    regionH = tileHeight,
                    transform = 0,
                    dstX = x + c * tileWidth,
                    dstY = dstY
                )
            }
        }
    }
}

class VmLayerManager : VmObject("javax/microedition/lcdui/game/LayerManager") {
    val layers = ArrayList<VmObject>()
    var viewX: Int = 0
    var viewY: Int = 0
    var viewW: Int = Int.MAX_VALUE
    var viewH: Int = Int.MAX_VALUE

    fun paintTo(fb: J2meFramebuffer, dx: Int, dy: Int) {
        val oldTx = fb.translateX
        val oldTy = fb.translateY
        val oldCx = fb.clipX
        val oldCy = fb.clipY
        val oldCw = fb.clipW
        val oldCh = fb.clipH

        if (viewW < Int.MAX_VALUE && viewH < Int.MAX_VALUE) {
            fb.clipRect(dx, dy, viewW, viewH)
        }
        fb.translate(dx - viewX, dy - viewY)
        for (i in layers.lastIndex downTo 0) {
            when (val layer = layers[i]) {
                is VmSprite -> layer.paintTo(fb)
                is VmTiledLayer -> layer.paintTo(fb)
            }
        }
        fb.translate(oldTx - fb.translateX, oldTy - fb.translateY)
        fb.setClip(oldCx - fb.translateX, oldCy - fb.translateY, oldCw, oldCh)
    }
}
