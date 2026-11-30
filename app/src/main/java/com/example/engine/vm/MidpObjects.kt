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
    val isFullyOpaque: Boolean = false
) : VmObject("javax/microedition/lcdui/Image") {

    val isMutable: Boolean get() = mutableFb != null

    fun currentPixels(): IntArray = mutableFb?.pixels ?: pixels

    companion object {
        fun fromBitmap(bitmap: Bitmap): VmMidpImage {
            val w = bitmap.width
            val h = bitmap.height
            val px = IntArray(w * h)
            try {
                bitmap.getPixels(px, 0, w, 0, 0, w, h)
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
            var opaque = true
            var i = 0
            val n = px.size
            while (i < n) {
                if ((px[i] ushr 24) != 0xFF) {
                    opaque = false
                    break
                }
                i++
            }
            return VmMidpImage(w, h, px, null, isFullyOpaque = opaque)
        }

        fun createMutable(width: Int, height: Int, fillArgb: Int = 0xFFFFFFFF.toInt()): VmMidpImage {
            val fb = J2meFramebuffer.createOffscreen(width, height)
            fb.clearRaw(fillArgb)
            return VmMidpImage(fb.width, fb.height, fb.pixels, fb, isFullyOpaque = false)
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
    private var nextId = 1
    private var version = 1
    private var lastModified = System.currentTimeMillis()

    init {
        if (!inMemoryOnly) {
            loadFromDisk()
        }
    }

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
    private var ids: List<Int>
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
        ids = store.getRecordIds()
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

    fun totalRawFrames(): Int {
        val cols = maxOf(1, image.width / maxOf(1, frameWidth))
        val rows = maxOf(1, image.height / maxOf(1, frameHeight))
        return cols * rows
    }

    fun sequenceLength(): Int = frameSequence?.size ?: totalRawFrames()

    fun paintTo(fb: J2meFramebuffer) {
        if (!visible) return
        val rawIdx = frameSequence?.getOrNull(currentFrame) ?: currentFrame
        val cols = maxOf(1, image.width / maxOf(1, frameWidth))
        val sx = (rawIdx % cols) * frameWidth
        val sy = (rawIdx / cols) * frameHeight
        fb.blitRegion(
            srcPixels = image.currentPixels(),
            srcFullW = image.width,
            srcFullH = image.height,
            srcX = sx,
            srcY = sy,
            regionW = frameWidth,
            regionH = frameHeight,
            transform = transform,
            dstX = x,
            dstY = y,
            srcOpaque = image.isFullyOpaque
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

    fun paintTo(fb: J2meFramebuffer) {
        if (!visible) return
        val colsInSheet = maxOf(1, image.width / maxOf(1, tileWidth))
        val px = image.currentPixels()
        for (r in 0 until rows) {
            for (c in 0 until columns) {
                var tile = cells[r * columns + c]
                if (tile < 0) tile = animatedTiles[tile] ?: 0
                if (tile <= 0) continue
                val zeroIdx = tile - 1
                val sx = (zeroIdx % colsInSheet) * tileWidth
                val sy = (zeroIdx / colsInSheet) * tileHeight
                fb.blitRegion(
                    srcPixels = px,
                    srcFullW = image.width,
                    srcFullH = image.height,
                    srcX = sx,
                    srcY = sy,
                    regionW = tileWidth,
                    regionH = tileHeight,
                    transform = 0,
                    dstX = x + c * tileWidth,
                    dstY = y + r * tileHeight,
                    srcOpaque = image.isFullyOpaque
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
