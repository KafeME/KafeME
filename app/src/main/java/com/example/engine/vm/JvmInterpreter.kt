package com.example.engine.vm

import com.example.engine.DetectedInputProfile
import com.example.engine.GameHapticsController
import com.example.engine.J2meFramebuffer
import com.example.engine.J2meInputDetector
import com.example.engine.J2meKeyCode
import com.example.engine.RetroToneSynth
import java.io.File
import java.util.Arrays
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipFile

/**
 * Records actual runtime graphics dimensions while running a JAR headlessly in a background
 * resolution probe (using a neutral 480x640 offscreen canvas so hardcoded 320x240 / 240x320 /
 * 176x220 / 128x160 games reveal their true native viewport regardless of wrong metadata).
 */
class ResolutionProbeRecorder(
    val probeWidth: Int,
    val probeHeight: Int
) {
    val clipOrFillVotes = ConcurrentHashMap<Pair<Int, Int>, Int>()
    val offscreenBufferVotes = ConcurrentHashMap<Pair<Int, Int>, Int>()
    val drawExtentVotes = ConcurrentHashMap<Pair<Int, Int>, Int>()
    val decodedImageVotes = ConcurrentHashMap<Pair<Int, Int>, Int>()
    val paintedBoundsVotes = ConcurrentHashMap<Pair<Int, Int>, Int>()
    val paintFrames = AtomicInteger(0)
    val getWidthCalls = AtomicInteger(0)
    val getHeightCalls = AtomicInteger(0)

    private fun addVote(map: ConcurrentHashMap<Pair<Int, Int>, Int>, w: Int, h: Int, weight: Int) {
        if (w < 96 || h < 96 || w > 1024 || h > 1024) return
        if (w == probeWidth && h == probeHeight) return
        val key = w to h
        map.merge(key, weight) { a, b -> a + b }
    }

    fun recordClipOrFill(x: Int, y: Int, w: Int, h: Int) {
        if (w == probeWidth && h == probeHeight) return
        if (x in -4..4 && y in -4..4 && w >= 120 && h >= 120) {
            addVote(clipOrFillVotes, w, h, 3)
        }
    }

    fun recordOffscreenBuffer(w: Int, h: Int) {
        if (w == probeWidth && h == probeHeight) return
        if (w >= 120 && h >= 120) {
            addVote(offscreenBufferVotes, w, h, 5)
        }
    }

    fun recordDecodedImage(w: Int, h: Int) {
        if (w >= 120 && h >= 120) {
            addVote(decodedImageVotes, w, h, 2)
        }
    }

    fun recordDrawExtent(x: Int, y: Int, w: Int, h: Int) {
        if (w == probeWidth && h == probeHeight) return
        if (w >= 120 && h >= 120) {
            val weight = if (x in -4..4 && y in -4..4) 3 else 1
            addVote(drawExtentVotes, w, h, weight)
        }
    }

    fun recordPaintedFrame(fb: J2meFramebuffer, sentinelArgb: Int) {
        paintFrames.incrementAndGet()
        val px = fb.pixels
        val w = fb.width
        val h = fb.height
        if (px.size < w * h) return

        val cornerColor = px[(h - 1) * w + (w - 1)]
        val bgColor = if (cornerColor == sentinelArgb) sentinelArgb else cornerColor

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        var y = 0
        while (y < h) {
            val rowOff = y * w
            var x = 0
            while (x < w) {
                if (px[rowOff + x] != bgColor) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
                x += 2
            }
            y += 2
        }

        if (maxX > minX && maxY > minY) {
            if (maxX + 1 < w && px[maxY * w + maxX + 1] != bgColor) maxX++
            if (maxY + 1 < h && px[(maxY + 1) * w + maxX] != bgColor) maxY++

            val spanW = maxX - minX + 1
            val spanH = maxY - minY + 1
            if (spanW < w - 16 || spanH < h - 16) {
                val snapped = snapNearKnownResolution(spanW, spanH)
                if (snapped != null) {
                    addVote(paintedBoundsVotes, snapped.first, snapped.second, 4)
                } else {
                    val extentW = maxX + 1
                    val extentH = maxY + 1
                    val snappedExtent = snapNearKnownResolution(extentW, extentH)
                    if (snappedExtent != null) {
                        addVote(paintedBoundsVotes, snappedExtent.first, snappedExtent.second, 4)
                    } else if (spanW >= 110 && spanH >= 110) {
                        addVote(paintedBoundsVotes, extentW, extentH, 1)
                    }
                }
            }
        }
    }

    fun hasStrongSignal(): Boolean {
        val frames = paintFrames.get()
        if (frames < 1) return false
        val maxKnown = listOf(clipOrFillVotes, offscreenBufferVotes, drawExtentVotes, paintedBoundsVotes)
            .flatMap { it.entries }
            .filter { isExactKnownResolution(it.key) }
            .maxOfOrNull { it.value } ?: 0
        return (frames >= 2 && maxKnown >= 6) || frames >= 6
    }

    companion object {
        private val KNOWN_RESOLUTIONS = listOf(
            240 to 320,
            320 to 240,
            128 to 160,
            160 to 128,
            128 to 128,
            132 to 176,
            176 to 208,
            176 to 220,
            220 to 176,
            208 to 208,
            240 to 240,
            240 to 400,
            400 to 240,
            240 to 432,
            352 to 416,
            360 to 640,
            640 to 360
        )

        fun isExactKnownResolution(dim: Pair<Int, Int>): Boolean = dim in KNOWN_RESOLUTIONS

        fun snapNearKnownResolution(w: Int, h: Int): Pair<Int, Int>? {
            for ((kw, kh) in KNOWN_RESOLUTIONS) {
                if (kotlin.math.abs(w - kw) <= 6 && kotlin.math.abs(h - kh) <= 6) {
                    return kw to kh
                }
            }
            return null
        }
    }
}

/**
 * Per-thread reusable unboxed evaluation slab (zero primitive boxing & zero per-call frame allocation).
 */
private class ThreadEvalSlab {
    var prim = LongArray(4096)
    var ref = arrayOfNulls<Any>(4096)
    var tag = ByteArray(4096)
    var top: Int = 0
    var highWaterRef: Int = 0

    // Unboxed return registers populated by executeMethodSlab
    var retPrim: Long = 0L
    var retRef: Any? = null
    var retTag: Byte = VmTypeKind.VOID

    fun ensureCapacity(needed: Int) {
        if (needed <= prim.size) return
        var newCap = prim.size
        while (newCap < needed) newCap = newCap shl 1
        prim = prim.copyOf(newCap)
        ref = ref.copyOf(newCap)
        tag = tag.copyOf(newCap)
    }
}

/**
 * High-performance pure-Kotlin CLDC 1.1 / MIDP 2.0 JVM bytecode interpreter.
 * Executes real J2ME .jar archives without DexClassLoader (100% Play-policy compliant):
 * - Zero-boxing per-thread evaluation slab with unboxed int/long/float/double frames & calls
 * - Direct flat-array instance fields, direct StaticFieldCell statics, and inline method caches
 * - Flicker-free atomic double-buffering with partial dirty-rect clipping & aborted-paint rollback
 * - Multi-threaded java.lang.Thread execution with 4MB VM stacks and OOM/StackOverflow isolation
 */
class JvmInterpreter(
    private val jarFile: File,
    val screenWidth: Int,
    val screenHeight: Int,
    private val synth: RetroToneSynth,
    rmsRootDir: File,
    private val haptics: GameHapticsController? = null,
    private val onMidletExit: (() -> Unit)? = null,
    private val onAutoSaved: (() -> Unit)? = null,
    private val onInputProfileDetected: ((DetectedInputProfile) -> Unit)? = null,
    val probeMode: Boolean = false,
    val probeRecorder: ResolutionProbeRecorder? = null
) {
    private val classes = ConcurrentHashMap<String, ParsedClassFile>()
    private val resources = ConcurrentHashMap<String, ByteArray>()
    private val manifestProperties = ConcurrentHashMap<String, String>()
    private val staticCells = ConcurrentHashMap<String, StaticFieldCell>()
    private val fieldKeyCache = ConcurrentHashMap<String, String>()
    private val methodCache = ConcurrentHashMap<String, Any>()
    private val initializedClasses = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val activeThreads = Collections.synchronizedList(ArrayList<Thread>())
    private val serialQueue = ConcurrentLinkedQueue<() -> Unit>()
    private val running = AtomicBoolean(true)
    private val midletExited = AtomicBoolean(false)
    private val repaintRequested = AtomicBoolean(true)
    private val hasPaintedOnce = AtomicBoolean(false)
    private val keyStateMask = AtomicInteger(0)
    private val frameGeneration = AtomicLong(0L)

    // Event loop wakeup monitor (signaled on repaint, callSerially, key input, stop)
    internal val eventSignal = Object()

    // Partial repaint dirty region (protected by dirtyLock)
    private val dirtyLock = Any()
    private var dirtyFull = true
    private var dirtyMinX = 0
    private var dirtyMinY = 0
    private var dirtyMaxX = screenWidth
    private var dirtyMaxY = screenHeight

    internal val backBuffer: J2meFramebuffer = if (probeMode) {
        J2meFramebuffer.createOffscreen(screenWidth, screenHeight)
    } else {
        J2meFramebuffer(screenWidth, screenHeight)
    }
    private val frontBuffer: J2meFramebuffer = if (probeMode) {
        J2meFramebuffer.createOffscreen(screenWidth, screenHeight)
    } else {
        J2meFramebuffer(screenWidth, screenHeight)
    }
    internal val gameCanvasBuffer: J2meFramebuffer = if (probeMode) {
        J2meFramebuffer.createOffscreen(screenWidth, screenHeight)
    } else {
        J2meFramebuffer(screenWidth, screenHeight)
    }

    // paintLock serializes Canvas.paint(g) without ever blocking frontBuffer reads!
    private val paintLock = Any()
    // bufferLock is held ONLY during fast IntArray copies into/out of frontBuffer.
    private val bufferLock = Any()
    private val screenGraphics = VmGraphics(backBuffer)
    private val gameCanvasGraphics = VmGraphics(gameCanvasBuffer)
    private val paintArgs = arrayOfNulls<Any>(2)

    internal val mediaManager = J2meMediaPlayerManager(this, synth, rmsRootDir).apply {
        if (probeMode) setGlobalAudioEnabled(false)
    }
    private val bridge = MidpNativeBridge(this, rmsRootDir)

    private val currentVmThread = ThreadLocal<VmObject>()
    private val evalSlabLocal = ThreadLocal.withInitial { ThreadEvalSlab() }
    private val initializingOnThread = ThreadLocal.withInitial { HashSet<String>() }
    private val mainThreadFallback = VmObject("java/lang/Thread")

    // Cached built-in static field cells
    private val sysPrintStreamCell = StaticFieldCell(VmTypeKind.REF).apply {
        refVal = VmObject("java/io/PrintStream")
    }
    private val boolTrueCell = StaticFieldCell(VmTypeKind.REF).apply {
        refVal = VmObject("java/lang/Boolean").apply { setField("value", true) }
    }
    private val boolFalseCell = StaticFieldCell(VmTypeKind.REF).apply {
        refVal = VmObject("java/lang/Boolean").apply { setField("value", false) }
    }
    private val listSelectCmdCell = StaticFieldCell(VmTypeKind.REF).apply {
        refVal = VmObject("javax/microedition/lcdui/Command").apply {
            setField("__cmdLabel", "SELECT")
            setField("__cmdType", 1)
        }
    }
    private val toneLocatorCell = StaticFieldCell(VmTypeKind.REF).apply {
        refVal = "device://tone"
    }

    @Volatile
    var canvasObject: VmObject? = null
        private set

    @Volatile
    var midletObject: VmObject? = null
        private set

    @Volatile
    var loadedClassCount: Int = 0
        private set

    @Volatile
    var leftSoftKeyLabel: String = "L"
        private set

    @Volatile
    var rightSoftKeyLabel: String = "R"
        private set

    @Volatile
    var statusMessage: String = "Loading MIDP-2.0 archive..."
        private set

    @Volatile
    var inputProfile: DetectedInputProfile = DetectedInputProfile.NOKIA_DEFAULT
        private set

    fun notifyEventLoop() {
        synchronized(eventSignal) {
            eventSignal.notifyAll()
        }
    }

    fun awaitEventSignal(timeoutMs: Long) {
        if (!running.get()) return
        synchronized(eventSignal) {
            if (!running.get() || repaintRequested.get() || serialQueue.isNotEmpty()) return
            try {
                eventSignal.wait(timeoutMs)
            } catch (_: InterruptedException) {
            }
        }
    }

    fun currentFrameGeneration(): Long = frameGeneration.get()

    fun hasPendingWork(): Boolean = repaintRequested.get() || serialQueue.isNotEmpty()

    fun loadAndStart(entryMidletClass: String): Boolean {
        return try {
            ZipFile(jarFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val bytes = zip.getInputStream(entry).readBytes()
                    when {
                        entry.name.equals("META-INF/MANIFEST.MF", ignoreCase = true) -> {
                            parseManifest(bytes)
                        }
                        entry.name.endsWith(".class", ignoreCase = true) -> {
                            ClassFileParser.parse(bytes)?.let { parsed ->
                                classes[parsed.thisClassName] = parsed
                            }
                        }
                        else -> {
                            val clean = entry.name.removePrefix("/")
                            resources[clean] = bytes
                            resources["/$clean"] = bytes
                        }
                    }
                }
            }
            loadedClassCount = classes.size

            val detectedInput = J2meInputDetector.detect(classes, manifestProperties, jarFile.name)
            inputProfile = detectedInput
            onInputProfileDetected?.invoke(detectedInput)

            val normalized = entryMidletClass.replace('.', '/')
            val midletCls = classes[normalized]
                ?: classes.values.firstOrNull { isSubclassOf(it.thisClassName, "javax/microedition/midlet/MIDlet") }
                ?: classes.values.firstOrNull()

            if (midletCls != null && running.get()) {
                ensureClassInitialized(midletCls.thisClassName)
                val obj = newVmObject(midletCls.thisClassName)
                midletObject = obj
                runCatching { invokeVirtual(obj, "<init>", "()V", arrayOf(obj), unlimitedSteps = !probeMode) }
                runCatching { invokeVirtual(obj, "startApp", "()V", arrayOf(obj), unlimitedSteps = !probeMode) }
            }

            if (canvasObject == null && running.get()) {
                val canvasCls = classes.values.firstOrNull { cls ->
                    isSubclassOf(cls.thisClassName, "javax/microedition/lcdui/Canvas") ||
                        isSubclassOf(cls.thisClassName, "com/nokia/mid/ui/FullCanvas") ||
                        cls.findMethod("paint") != null
                }
                if (canvasCls != null) {
                    val cObj = instantiateClass(canvasCls.thisClassName)
                    if (cObj != null) {
                        setCurrentDisplayable(cObj)
                    }
                }
            }

            drainSerialQueue()
            serviceRepaintNow()
            drainSerialQueue()
            notifyEventLoop()
            statusMessage = "Running ($loadedClassCount classes)"
            true
        } catch (ex: Throwable) {
            statusMessage = "VM Error: ${ex.message}"
            false
        }
    }

    fun stopAll() {
        running.set(false)
        notifyEventLoop()
        haptics?.cancel()
        mediaManager.releaseAll()
        if (!probeMode) {
            bridge.flushAllRecordStores()
        }
        synchronized(activeThreads) {
            activeThreads.forEach { t -> runCatching { t.interrupt() } }
            activeThreads.clear()
        }
    }

    fun requestStop() {
        running.set(false)
        notifyEventLoop()
    }

    fun requestMidletExit() {
        if (probeMode) {
            running.set(false)
            notifyEventLoop()
            return
        }
        haptics?.cancel()
        mediaManager.releaseAll()
        bridge.flushAllRecordStores()
        onAutoSaved?.invoke()
        running.set(false)
        notifyEventLoop()
        synchronized(activeThreads) {
            activeThreads.forEach { t -> runCatching { t.interrupt() } }
        }
        if (midletExited.compareAndSet(false, true)) {
            onMidletExit?.invoke()
        }
    }

    fun hasMidletExited(): Boolean = midletExited.get()

    fun notifyAutoSaved() {
        if (!probeMode) onAutoSaved?.invoke()
    }

    fun flushSaves() {
        if (probeMode) return
        bridge.flushAllRecordStores()
        onAutoSaved?.invoke()
    }

    fun setAudioEnabled(enabled: Boolean) {
        if (!probeMode) {
            mediaManager.setGlobalAudioEnabled(enabled)
        }
    }

    fun setGameHapticsEnabled(enabled: Boolean) {
        if (!probeMode) {
            haptics?.enabled = enabled
        }
    }

    internal fun vibrateDevice(durationMs: Long, intensityPercent: Int = 78): Boolean {
        if (probeMode) return false
        return haptics?.vibrate(durationMs, intensityPercent) ?: false
    }

    internal fun cancelVibration() {
        if (!probeMode) haptics?.cancel()
    }

    internal fun isVibrationSupported(): Boolean {
        if (probeMode) return false
        return haptics?.isSupported() ?: false
    }

    fun gracefulSaveAndPause() {
        haptics?.cancel()
        mediaManager.pauseAll()
        if (!running.get() || probeMode) {
            if (!probeMode) bridge.flushAllRecordStores()
            return
        }
        val t = Thread(
            null,
            {
                try {
                    canvasObject?.let { invokeVirtual(it, "hideNotify", "()V", arrayOf(it)) }
                    midletObject?.let { invokeVirtual(it, "pauseApp", "()V", arrayOf(it)) }
                } catch (_: Throwable) {
                }
            },
            "KafeME-PauseSave",
            2L * 1024L * 1024L
        )
        t.isDaemon = true
        t.setUncaughtExceptionHandler { _, _ -> }
        t.start()
        runCatching { t.join(450L) }
        bridge.flushAllRecordStores()
        onAutoSaved?.invoke()
    }

    fun resumeFromPause() {
        if (!running.get() || probeMode) return
        mediaManager.resumePaused()
        canvasObject?.let { disp ->
            serialQueue.offer {
                try {
                    invokeVirtual(disp, "showNotify", "()V", arrayOf(disp))
                } catch (_: Throwable) {
                }
                requestRepaint()
            }
            notifyEventLoop()
        }
    }

    fun gracefulDestroyAndSave() {
        if (!probeMode && !midletExited.get() && running.get()) {
            val midlet = midletObject
            if (midlet != null) {
                val t = Thread(
                    null,
                    {
                        try {
                            invokeVirtual(midlet, "destroyApp", "(Z)V", arrayOf(midlet, 1))
                        } catch (_: Throwable) {
                        }
                    },
                    "KafeME-DestroySave",
                    2L * 1024L * 1024L
                )
                t.isDaemon = true
                t.setUncaughtExceptionHandler { _, _ -> }
                t.start()
                runCatching { t.join(550L) }
            }
        }
        mediaManager.releaseAll()
        if (!probeMode) {
            bridge.flushAllRecordStores()
            onAutoSaved?.invoke()
        }
        stopAll()
    }

    fun isRunning(): Boolean = running.get()

    fun hasRenderedFrame(): Boolean = hasPaintedOnce.get()

    fun copyFrontBufferTo(dst: J2meFramebuffer) {
        synchronized(bufferLock) {
            dst.copyFrom(frontBuffer)
        }
    }

    internal fun blitVideoFrame(
        pixels: IntArray,
        srcW: Int,
        srcH: Int,
        dstX: Int,
        dstY: Int,
        dstW: Int,
        dstH: Int
    ) {
        if (srcW <= 0 || srcH <= 0 || dstW <= 0 || dstH <= 0 || pixels.isEmpty()) return
        synchronized(bufferLock) {
            val dstPx = frontBuffer.pixels
            val fw = frontBuffer.width
            val fh = frontBuffer.height
            val x0 = dstX.coerceIn(0, fw)
            val y0 = dstY.coerceIn(0, fh)
            val x1 = (dstX + dstW).coerceIn(x0, fw)
            val y1 = (dstY + dstH).coerceIn(y0, fh)
            if (x0 >= x1 || y0 >= y1) return
            val opaqueMask = 0xFF shl 24
            if (srcW == dstW && srcH == dstH) {
                val copyW = x1 - x0
                val srcOffX = x0 - dstX
                for (y in y0 until y1) {
                    val sy = y - dstY
                    if (sy !in 0 until srcH) continue
                    val sIdx = sy * srcW + srcOffX
                    val dIdx = y * fw + x0
                    if (sIdx >= 0 && sIdx + copyW <= pixels.size) {
                        System.arraycopy(pixels, sIdx, dstPx, dIdx, copyW)
                    }
                }
            } else {
                for (y in y0 until y1) {
                    val sy = ((y - dstY) * srcH) / dstH
                    if (sy !in 0 until srcH) continue
                    val srcRow = sy * srcW
                    val dstRow = y * fw
                    for (x in x0 until x1) {
                        val sx = ((x - dstX) * srcW) / dstW
                        if (sx in 0 until srcW) {
                            dstPx[dstRow + x] = pixels[srcRow + sx] or opaqueMask
                        }
                    }
                }
            }
            hasPaintedOnce.set(true)
            frameGeneration.incrementAndGet()
        }
    }

    /**
     * Services pending serial runnables and repaints. Used by the dedicated MIDP Event Thread
     * in [JarMidletRuntime] and by headless [JarResolutionValidator] probes.
     */
    fun tickHost() {
        if (!running.get()) return
        drainSerialQueue()
        if (repaintRequested.getAndSet(false)) {
            serviceRepaintNow()
        }
    }

    fun enqueueSerially(runnable: VmObject) {
        if (!running.get()) return
        serialQueue.offer {
            try {
                invokeVirtual(runnable, "run", "()V", arrayOf(runnable), unlimitedSteps = !probeMode)
            } catch (_: Throwable) {
            }
        }
        notifyEventLoop()
    }

    fun drainSerialQueue() {
        var count = 0
        while (running.get() && count++ < 16) {
            val task = serialQueue.poll() ?: break
            try {
                task()
            } catch (_: Throwable) {
            }
        }
    }

    fun requestRepaint() {
        synchronized(dirtyLock) {
            dirtyFull = true
            dirtyMinX = 0
            dirtyMinY = 0
            dirtyMaxX = screenWidth
            dirtyMaxY = screenHeight
        }
        repaintRequested.set(true)
        notifyEventLoop()
    }

    fun requestRepaint(x: Int, y: Int, w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val x1 = x.coerceIn(0, screenWidth)
        val y1 = y.coerceIn(0, screenHeight)
        val x2 = (x + w).coerceIn(0, screenWidth)
        val y2 = (y + h).coerceIn(0, screenHeight)
        if (x2 <= x1 || y2 <= y1) return
        synchronized(dirtyLock) {
            if (x1 == 0 && y1 == 0 && x2 >= screenWidth && y2 >= screenHeight) {
                dirtyFull = true
                dirtyMinX = 0
                dirtyMinY = 0
                dirtyMaxX = screenWidth
                dirtyMaxY = screenHeight
            } else if (!dirtyFull) {
                if (x1 < dirtyMinX) dirtyMinX = x1
                if (y1 < dirtyMinY) dirtyMinY = y1
                if (x2 > dirtyMaxX) dirtyMaxX = x2
                if (y2 > dirtyMaxY) dirtyMaxY = y2
            }
        }
        repaintRequested.set(true)
        notifyEventLoop()
    }

    fun servicePendingRepaint() {
        if (repaintRequested.getAndSet(false)) {
            serviceRepaintNow()
        } else {
            // MIDP 2.0 spec: serviceRepaints() blocks until any in-flight paint() completes
            synchronized(paintLock) {}
        }
    }

    fun serviceRepaintNow() {
        val disp = canvasObject ?: return
        if (!running.get()) return
        val paintTarget = resolveMethod(disp.className, "paint", "(Ljavax/microedition/lcdui/Graphics;)V")
            ?: resolveMethod(disp.className, "paint", null)

        if (paintTarget != null) {
            synchronized(paintLock) {
                var useFull: Boolean
                var rx: Int
                var ry: Int
                var rw: Int
                var rh: Int
                synchronized(dirtyLock) {
                    useFull = dirtyFull || !hasPaintedOnce.get() || dirtyMinX >= dirtyMaxX || dirtyMinY >= dirtyMaxY
                    rx = dirtyMinX
                    ry = dirtyMinY
                    rw = dirtyMaxX - dirtyMinX
                    rh = dirtyMaxY - dirtyMinY
                    dirtyFull = false
                    dirtyMinX = Int.MAX_VALUE
                    dirtyMinY = Int.MAX_VALUE
                    dirtyMaxX = 0
                    dirtyMaxY = 0
                }

                backBuffer.resetState()
                if (probeMode) {
                    backBuffer.clearRaw(PROBE_SENTINEL_ARGB)
                } else if (!useFull && rw > 0 && rh > 0) {
                    backBuffer.setClip(rx, ry, rw, rh)
                }

                screenGraphics.font = VmFont.DEFAULT
                screenGraphics.strokeStyle = 0
                paintArgs[0] = disp
                paintArgs[1] = screenGraphics
                var paintSucceeded = false
                try {
                    executeMethod(
                        cls = paintTarget.first,
                        method = paintTarget.second,
                        args = paintArgs,
                        depth = 0,
                        unlimitedSteps = !probeMode
                    )
                    paintSucceeded = true
                } catch (_: Throwable) {
                    // Never publish a half-drawn or cleared-black frame if paint() aborted mid-frame!
                } finally {
                    paintArgs[0] = null
                    paintArgs[1] = null
                }

                if (paintSucceeded) {
                    if (probeMode) {
                        probeRecorder?.recordPaintedFrame(backBuffer, PROBE_SENTINEL_ARGB)
                    }
                    synchronized(bufferLock) {
                        frontBuffer.copyFrom(backBuffer)
                        hasPaintedOnce.set(true)
                        frameGeneration.incrementAndGet()
                    }
                } else if (hasPaintedOnce.get()) {
                    // Roll back backBuffer to last clean frame so partial repaints never carry black artifacts
                    synchronized(bufferLock) {
                        backBuffer.copyFrom(frontBuffer)
                    }
                }
            }
            return
        }

        if (isHighLevelDisplayable(disp)) {
            synchronized(paintLock) {
                backBuffer.resetState()
                renderHighLevelDisplayable(disp, backBuffer)
                synchronized(bufferLock) {
                    frontBuffer.copyFrom(backBuffer)
                    hasPaintedOnce.set(true)
                    frameGeneration.incrementAndGet()
                }
            }
        }
    }

    fun getGameCanvasGraphics(): VmGraphics {
        gameCanvasBuffer.resetState()
        gameCanvasGraphics.font = VmFont.DEFAULT
        gameCanvasGraphics.strokeStyle = 0
        if (probeMode) {
            gameCanvasBuffer.clearRaw(PROBE_SENTINEL_ARGB)
        }
        return gameCanvasGraphics
    }

    fun copyGameCanvasTo(dst: J2meFramebuffer) {
        synchronized(bufferLock) {
            dst.copyFrom(gameCanvasBuffer)
        }
    }

    fun flushGameCanvas() {
        synchronized(bufferLock) {
            if (probeMode) {
                probeRecorder?.recordPaintedFrame(gameCanvasBuffer, PROBE_SENTINEL_ARGB)
            }
            frontBuffer.copyFrom(gameCanvasBuffer)
            hasPaintedOnce.set(true)
            frameGeneration.incrementAndGet()
        }
    }

    fun setCurrentDisplayable(disp: VmObject) {
        val prev = canvasObject
        canvasObject = disp
        updateSoftKeyLabelsFor(disp)
        serialQueue.offer {
            if (prev != null && prev !== disp) {
                try { invokeVirtual(prev, "hideNotify", "()V", arrayOf(prev)) } catch (_: Throwable) {}
            }
            try { invokeVirtual(disp, "sizeChanged", "(II)V", arrayOf(disp, screenWidth, screenHeight)) } catch (_: Throwable) {}
            try { invokeVirtual(disp, "showNotify", "()V", arrayOf(disp)) } catch (_: Throwable) {}
            requestRepaint()
        }
        requestRepaint()
    }

    fun updateSoftKeyLabelsFor(disp: VmObject) {
        @Suppress("UNCHECKED_CAST")
        val cmds = disp.getField("__commands") as? List<VmObject> ?: emptyList()
        val positive = cmds.firstOrNull { ((it.getField("__cmdType") as? Int) ?: 1) in setOf(4, 8, 1) }
            ?: cmds.firstOrNull()
        val negative = cmds.firstOrNull { ((it.getField("__cmdType") as? Int) ?: 1) in setOf(2, 3, 7, 6) }
            ?: cmds.getOrNull(1)
        leftSoftKeyLabel = (positive?.getField("__cmdLabel") as? String)?.take(8)?.ifBlank { "L" } ?: "L"
        rightSoftKeyLabel = (negative?.getField("__cmdLabel") as? String)?.take(8)?.ifBlank { "R" } ?: "R"
    }

    fun dispatchKeyPressed(keyCode: Int) {
        try {
            updateKeyBitmask(keyCode, pressed = true)
            val disp = canvasObject ?: return

            if (isHighLevelDisplayable(disp)) {
                handleHighLevelKey(disp, keyCode)
                requestRepaint()
                return
            }

            val deviceKeyCode = inputProfile.translateControlKey(keyCode)

            val hasCanvasKey = resolveMethod(disp.className, "keyPressed", "(I)V") != null
            if (hasCanvasKey) {
                invokeVirtual(disp, "keyPressed", "(I)V", arrayOf(disp, deviceKeyCode), unlimitedSteps = !probeMode)
            }
            if (keyCode == J2meKeyCode.KEY_SOFT_LEFT || keyCode == J2meKeyCode.KEY_SOFT_RIGHT) {
                dispatchSoftKeyCommand(disp, isLeft = (keyCode == J2meKeyCode.KEY_SOFT_LEFT))
            }
            // Note: Real MIDP Canvas does NOT auto-repaint on keyPressed; forcing an out-of-cycle
            // paint() causes black flicker mid-state-transition in games like Gangstar Crime City.
        } catch (_: Throwable) {
        }
    }

    fun dispatchKeyReleased(keyCode: Int) {
        try {
            updateKeyBitmask(keyCode, pressed = false)
            val disp = canvasObject ?: return
            if (!isHighLevelDisplayable(disp)) {
                val deviceKeyCode = inputProfile.translateControlKey(keyCode)
                invokeVirtual(disp, "keyReleased", "(I)V", arrayOf(disp, deviceKeyCode), unlimitedSteps = !probeMode)
            }
        } catch (_: Throwable) {
        }
    }

    fun getGameCanvasKeyStates(): Int = keyStateMask.get()

    fun getCurrentVmThread(): VmObject = currentVmThread.get() ?: mainThreadFallback

    private fun updateKeyBitmask(keyCode: Int, pressed: Boolean) {
        val bit = when (keyCode) {
            J2meKeyCode.KEY_NUM2, J2meKeyCode.KEY_UP -> 1 shl 1
            J2meKeyCode.KEY_NUM4, J2meKeyCode.KEY_LEFT -> 1 shl 2
            J2meKeyCode.KEY_NUM6, J2meKeyCode.KEY_RIGHT -> 1 shl 5
            J2meKeyCode.KEY_NUM8, J2meKeyCode.KEY_DOWN -> 1 shl 6
            J2meKeyCode.KEY_NUM5, J2meKeyCode.KEY_FIRE -> 1 shl 8
            J2meKeyCode.KEY_NUM1 -> (1 shl 9) or (1 shl 1) or (1 shl 2)
            J2meKeyCode.KEY_NUM3 -> (1 shl 10) or (1 shl 1) or (1 shl 5)
            J2meKeyCode.KEY_NUM7 -> (1 shl 11) or (1 shl 6) or (1 shl 2)
            J2meKeyCode.KEY_NUM9 -> (1 shl 12) or (1 shl 6) or (1 shl 5)
            else -> 0
        }
        if (bit == 0) return
        while (true) {
            val prev = keyStateMask.get()
            val next = if (pressed) (prev or bit) else (prev and bit.inv())
            if (keyStateMask.compareAndSet(prev, next)) break
        }
    }

    fun startVmThread(threadObj: VmObject, runnableObj: VmObject) {
        if (!running.get()) return
        lateinit var thread: Thread
        thread = Thread(
            null,
            {
                currentVmThread.set(threadObj)
                threadObj.setField("__alive", true)
                try {
                    val resolved = resolveMethod(runnableObj.className, "run", "()V")
                    if (resolved != null) {
                        executeMethod(
                            cls = resolved.first,
                            method = resolved.second,
                            args = arrayOf(runnableObj),
                            depth = 0,
                            unlimitedSteps = !probeMode
                        )
                    }
                } catch (_: Throwable) {
                } finally {
                    threadObj.setField("__alive", false)
                    currentVmThread.remove()
                    evalSlabLocal.remove()
                    activeThreads.remove(thread)
                }
            },
            "KafeME-VM-${runnableObj.className}",
            4L * 1024L * 1024L
        )
        thread.isDaemon = true
        thread.setUncaughtExceptionHandler { _, _ -> }
        threadObj.setField("__hostThread", thread)
        activeThreads.add(thread)
        thread.start()
    }

    fun startVmTimerTask(timerObj: VmObject, taskObj: VmObject, delayMs: Long, periodMs: Long) {
        if (!running.get()) return
        lateinit var thread: Thread
        thread = Thread(
            null,
            {
                val vmThread = VmObject("java/lang/Thread")
                currentVmThread.set(vmThread)
                try {
                    val clampedDelay = if (probeMode) delayMs.coerceAtMost(10L) else delayMs.coerceAtMost(5_000L)
                    if (clampedDelay > 0L) Thread.sleep(clampedDelay)
                    while (running.get() && timerObj.getField("__cancelled") != true && taskObj.getField("__cancelled") != true) {
                        val startNs = System.nanoTime()
                        try {
                            invokeVirtual(taskObj, "run", "()V", arrayOf(taskObj), unlimitedSteps = !probeMode)
                        } catch (_: Throwable) {
                        }
                        if (periodMs <= 0L) break
                        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                        val targetPeriod = if (probeMode) periodMs.coerceAtMost(12L) else periodMs
                        val sleepMs = (targetPeriod - elapsedMs).coerceAtLeast(1L)
                        Thread.sleep(sleepMs)
                    }
                } catch (_: InterruptedException) {
                } catch (_: Throwable) {
                } finally {
                    currentVmThread.remove()
                    evalSlabLocal.remove()
                    activeThreads.remove(thread)
                }
            },
            "KafeME-Timer-${taskObj.className}",
            4L * 1024L * 1024L
        )
        thread.isDaemon = true
        thread.setUncaughtExceptionHandler { _, _ -> }
        activeThreads.add(thread)
        thread.start()
    }

    private fun isHighLevelDisplayable(disp: VmObject): Boolean {
        val c = disp.className
        return c == "javax/microedition/lcdui/List" ||
            c == "javax/microedition/lcdui/Form" ||
            c == "javax/microedition/lcdui/Alert" ||
            c == "javax/microedition/lcdui/TextBox" ||
            isSubclassOf(c, "javax/microedition/lcdui/List") ||
            isSubclassOf(c, "javax/microedition/lcdui/Form") ||
            isSubclassOf(c, "javax/microedition/lcdui/Alert")
    }

    private fun dispatchSoftKeyCommand(disp: VmObject, isLeft: Boolean) {
        val listener = disp.getField("__cmdListener") as? VmObject ?: return
        @Suppress("UNCHECKED_CAST")
        val cmds = disp.getField("__commands") as? List<VmObject> ?: return
        if (cmds.isEmpty()) return
        val chosen = if (isLeft) {
            cmds.firstOrNull { ((it.getField("__cmdType") as? Int) ?: 1) in setOf(4, 8, 1) } ?: cmds.first()
        } else {
            cmds.firstOrNull { ((it.getField("__cmdType") as? Int) ?: 1) in setOf(2, 3, 7, 6) } ?: cmds.last()
        }
        invokeVirtual(
            listener,
            "commandAction",
            "(Ljavax/microedition/lcdui/Command;Ljavax/microedition/lcdui/Displayable;)V",
            arrayOf(listener, chosen, disp),
            unlimitedSteps = !probeMode
        )
    }

    private fun handleHighLevelKey(disp: VmObject, keyCode: Int) {
        @Suppress("UNCHECKED_CAST")
        val items = (disp.getField("__items") as? MutableList<String>) ?: mutableListOf()
        val selected = (disp.getField("__selectedIndex") as? Int) ?: 0
        when (keyCode) {
            J2meKeyCode.KEY_NUM2, J2meKeyCode.KEY_UP -> {
                if (items.isNotEmpty()) {
                    disp.setField("__selectedIndex", (selected - 1 + items.size) % items.size)
                }
            }
            J2meKeyCode.KEY_NUM8, J2meKeyCode.KEY_DOWN -> {
                if (items.isNotEmpty()) {
                    disp.setField("__selectedIndex", (selected + 1) % items.size)
                }
            }
            J2meKeyCode.KEY_NUM5, J2meKeyCode.KEY_FIRE, J2meKeyCode.KEY_SOFT_LEFT -> {
                val listener = disp.getField("__cmdListener") as? VmObject
                val selectCmd = (disp.getField("__selectCmd") as? VmObject)
                    ?: VmObject("javax/microedition/lcdui/Command").apply {
                        setField("__cmdLabel", "SELECT")
                        setField("__cmdType", 1)
                    }
                if (listener != null) {
                    @Suppress("UNCHECKED_CAST")
                    val cmds = disp.getField("__commands") as? List<VmObject> ?: emptyList()
                    val cmd = if (disp.className.endsWith("List") && keyCode != J2meKeyCode.KEY_SOFT_LEFT) {
                        selectCmd
                    } else {
                        cmds.firstOrNull { ((it.getField("__cmdType") as? Int) ?: 1) in setOf(4, 8, 1) }
                            ?: cmds.firstOrNull()
                            ?: selectCmd
                    }
                    invokeVirtual(
                        listener,
                        "commandAction",
                        "(Ljavax/microedition/lcdui/Command;Ljavax/microedition/lcdui/Displayable;)V",
                        arrayOf(listener, cmd, disp),
                        unlimitedSteps = !probeMode
                    )
                } else {
                    val next = disp.getField("__nextDisplayable") as? VmObject
                    if (next != null) setCurrentDisplayable(next)
                }
            }
            J2meKeyCode.KEY_SOFT_RIGHT -> {
                dispatchSoftKeyCommand(disp, isLeft = false)
            }
        }
    }

    private fun renderHighLevelDisplayable(disp: VmObject, fb: J2meFramebuffer) {
        fb.fillVerticalGradient(0, 0, fb.width, fb.height, 0xFF1A1D2E.toInt(), 0xFF11131E.toInt())
        val title = (disp.getField("__title") as? String)?.ifBlank { "MIDP MENU" } ?: "MIDP MENU"
        fb.fillRect(0, 0, fb.width, 22, 0xFF2E3354.toInt())
        fb.drawText(title.take(28), fb.width / 2, 7, 0xFFFFFFFF.toInt(), centered = true)

        @Suppress("UNCHECKED_CAST")
        val items = (disp.getField("__items") as? List<String>) ?: emptyList()
        val selected = ((disp.getField("__selectedIndex") as? Int) ?: 0).coerceIn(0, (items.size - 1).coerceAtLeast(0))
        val alertText = disp.getField("__alertText") as? String

        if (alertText != null && alertText.isNotBlank()) {
            val words = alertText.chunked((fb.width - 24) / 6)
            words.take(10).forEachIndexed { idx, line ->
                fb.drawText(line, 12, 34 + idx * 14, 0xFFE5E6F0.toInt())
            }
        } else {
            val maxVisible = ((fb.height - 52) / 18).coerceAtLeast(1)
            val startIdx = (selected - maxVisible / 2).coerceIn(0, (items.size - maxVisible).coerceAtLeast(0))
            val endIdx = (startIdx + maxVisible).coerceAtMost(items.size)
            for (i in startIdx until endIdx) {
                val y = 30 + (i - startIdx) * 18
                val isSel = i == selected
                if (isSel) {
                    fb.fillRect(6, y - 2, fb.width - 12, 16, 0xFF47508A.toInt())
                }
                val label = items[i].take((fb.width - 24) / 6)
                fb.drawText(label, 12, y + 2, if (isSel) 0xFFFFFFFF.toInt() else 0xFFC5C7D4.toInt())
            }
        }

        fb.fillRect(0, fb.height - 18, fb.width, 18, 0xFF1E2133.toInt())
        fb.drawText(leftSoftKeyLabel, 6, fb.height - 13, 0xFFC0C4FF.toInt())
        fb.drawText(rightSoftKeyLabel, fb.width - rightSoftKeyLabel.length * 6 - 6, fb.height - 13, 0xFFC0C4FF.toInt())
    }

    fun activeThreadCount(): Int = synchronized(activeThreads) {
        activeThreads.count { it.isAlive }
    }

    fun hasClass(internalName: String): Boolean = classes.containsKey(internalName)

    fun loadResourceBytes(path: String, contextClass: String? = null): ByteArray? {
        resources[path]?.let { return it }
        val raw = path.replace('\\', '/')
        val normalized = normalizeResourcePath(raw)
        if (!raw.startsWith("/") && contextClass != null) {
            val pkg = contextClass.substringBeforeLast('/', "")
            if (pkg.isNotEmpty()) {
                val rel = normalizeResourcePath("$pkg/$raw")
                resources[rel]?.let { return it }
                resources["/$rel"]?.let { return it }
            }
        }
        val noSlash = normalized.removePrefix("/")
        resources[normalized]?.let { return it }
        resources[noSlash]?.let { return it }
        resources["/$noSlash"]?.let { return it }
        val trimmed = normalizeResourcePath(raw.trim()).removePrefix("/")
        if (trimmed != noSlash) {
            resources[trimmed]?.let { return it }
            resources["/$trimmed"]?.let { return it }
        }
        val lower = noSlash.lowercase()
        return resources.entries.firstOrNull { it.key.removePrefix("/").lowercase() == lower }?.value
    }

    private fun normalizeResourcePath(raw: String): String {
        val parts = ArrayList<String>(8)
        for (seg in raw.split('/')) {
            when (seg) {
                "", "." -> continue
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts.add(seg)
            }
        }
        return parts.joinToString("/")
    }

    fun getManifestProperty(key: String): String? =
        manifestProperties[key] ?: manifestProperties.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value

    fun playTone(freqHz: Float, durationMs: Int, volume: Float = 0.48f) {
        if (probeMode || !mediaManager.globalAudioEnabled) return
        synth.playTone(freqHz, durationMs, volume)
    }

    internal fun newVmObject(className: String): VmObject {
        val layout = getClassFieldLayout(className)
        return if (layout != null) {
            VmObject(className, layout.primCount, layout.refCount)
        } else {
            VmObject(className)
        }
    }

    fun instantiateClass(className: String): VmObject? {
        val norm = className.replace('.', '/')
        classes[norm] ?: return null
        ensureClassInitialized(norm)
        val obj = newVmObject(norm)
        invokeVirtual(obj, "<init>", "()V", arrayOf(obj), unlimitedSteps = !probeMode)
        return obj
    }

    /**
     * Lazily computes inherited flat-array field slots for a loaded class.
     * Superclass fields come first so every [FieldSlot] index is invariant across subclasses.
     */
    private fun getClassFieldLayout(className: String): ClassFieldLayout? {
        val cls = classes[className] ?: return null
        cls.fieldLayout?.let { return it }
        synchronized(cls) {
            cls.fieldLayout?.let { return it }
            val superLayout = cls.superClassName?.let { getClassFieldLayout(it) }
            var primIdx = superLayout?.primCount ?: 0
            var refIdx = superLayout?.refCount ?: 0
            val fullMap = HashMap<String, FieldSlot>((superLayout?.slotsByFullKey?.size ?: 0) + cls.fields.size + 4)
            val shortMap = HashMap<String, FieldSlot>((superLayout?.slotsByShortKey?.size ?: 0) + cls.fields.size + 4)
            if (superLayout != null) {
                fullMap.putAll(superLayout.slotsByFullKey)
                shortMap.putAll(superLayout.slotsByShortKey)
            }
            for (field in cls.fields) {
                if (!field.isStatic) {
                    val isPrim = VmTypeKind.isPrimitive(field.kind)
                    val slot = FieldSlot(
                        index = if (isPrim) primIdx++ else refIdx++,
                        kind = field.kind,
                        isPrimitive = isPrim
                    )
                    fullMap["${cls.thisClassName}.${field.name}:${field.descriptor}"] = slot
                    shortMap["${field.name}:${field.descriptor}"] = slot
                }
            }
            val layout = ClassFieldLayout(primIdx, refIdx, fullMap, shortMap)
            cls.fieldLayout = layout
            return layout
        }
    }

    private fun resolveInstanceFieldSlot(m: ResolvedMember): FieldSlot? {
        m.cachedFieldSlot?.let { return it }
        val fullKey = m.cachedFieldKeyResolved ?: resolveFieldKey(m.owner, m.name, m.descriptor).also {
            m.cachedFieldKeyResolved = it
        }
        val layout = getClassFieldLayout(m.owner)
        val slot = layout?.slotsByFullKey?.get(fullKey) ?: layout?.slotsByShortKey?.get(m.fieldKey)
        if (slot != null) {
            m.cachedFieldSlot = slot
        }
        return slot
    }

    private fun resolveStaticCell(m: ResolvedMember): StaticFieldCell {
        m.cachedStaticCell?.let { return it }
        val owner = m.owner
        val name = m.name
        val builtIn: StaticFieldCell? = when {
            owner == "java/lang/System" && (name == "out" || name == "err") -> sysPrintStreamCell
            owner == "java/lang/Boolean" && name == "TRUE" -> boolTrueCell
            owner == "java/lang/Boolean" && name == "FALSE" -> boolFalseCell
            owner == "javax/microedition/lcdui/List" && name == "SELECT_COMMAND" -> listSelectCmdCell
            owner == "javax/microedition/media/Manager" && name == "TONE_DEVICE_LOCATOR" -> toneLocatorCell
            owner == "javax/microedition/media/PlayerListener" -> StaticFieldCell(VmTypeKind.REF).apply {
                refVal = when (name) {
                    "STARTED" -> "started"
                    "STOPPED" -> "stopped"
                    "END_OF_MEDIA" -> "endOfMedia"
                    "CLOSED" -> "closed"
                    "ERROR" -> "error"
                    "VOLUME_CHANGED" -> "volumeChanged"
                    "DEVICE_AVAILABLE" -> "deviceAvailable"
                    "DEVICE_UNAVAILABLE" -> "deviceUnavailable"
                    else -> name.lowercase()
                }
            }
            else -> null
        }
        if (builtIn != null) {
            m.cachedStaticCell = builtIn
            return builtIn
        }
        val key = m.cachedFieldKeyResolved ?: resolveFieldKey(owner, name, m.descriptor).also {
            m.cachedFieldKeyResolved = it
        }
        val declOwner = key.substringBefore('.')
        if (declOwner != owner) {
            ensureClassInitialized(declOwner)
        }
        val cell = staticCells.computeIfAbsent(key) { StaticFieldCell(m.fieldKind) }
        m.cachedStaticCell = cell
        return cell
    }

    private fun parseManifest(bytes: ByteArray) {
        val lines = String(bytes, Charsets.UTF_8).lines()
        var currentKey: String? = null
        val currentVal = StringBuilder()
        for (line in lines) {
            if (line.startsWith(" ") && currentKey != null) {
                currentVal.append(line.substring(1))
            } else {
                if (currentKey != null) manifestProperties[currentKey] = currentVal.toString().trim()
                val colon = line.indexOf(':')
                if (colon > 0) {
                    currentKey = line.substring(0, colon).trim()
                    currentVal.clear()
                    currentVal.append(line.substring(colon + 1).trim())
                } else {
                    currentKey = null
                    currentVal.clear()
                }
            }
        }
        if (currentKey != null) manifestProperties[currentKey] = currentVal.toString().trim()
    }

    private fun ensureClassInitialized(className: String) {
        if (initializedClasses.contains(className)) return
        val cls = classes[className] ?: return
        val inProgress = initializingOnThread.get()!!
        if (className in inProgress) return
        synchronized(cls) {
            if (initializedClasses.contains(className)) return
            inProgress.add(className)
            try {
                cls.superClassName?.let { ensureClassInitialized(it) }
                // Populate ConstantValue static final fields directly into StaticFieldCell before <clinit>
                for (field in cls.fields) {
                    if (field.isStatic && field.constantValue != null) {
                        val key = "$className.${field.name}:${field.descriptor}"
                        val cell = staticCells.computeIfAbsent(key) { StaticFieldCell(field.kind) }
                        writeBoxedToStaticCell(cell, field.constantValue)
                    }
                }
                cls.findMethod("<clinit>", "()V")?.let { clinit ->
                    try {
                        executeMethod(cls, clinit, emptyArray(), depth = 0, unlimitedSteps = !probeMode)
                    } catch (_: Throwable) {
                    }
                }
                initializedClasses.add(className)
            } finally {
                inProgress.remove(className)
            }
        }
    }

    private fun writeBoxedToStaticCell(cell: StaticFieldCell, value: Any?) {
        when (cell.kind) {
            VmTypeKind.INT -> cell.primVal = asInt(value).toLong()
            VmTypeKind.FLOAT -> cell.primVal = java.lang.Float.floatToRawIntBits(asFloat(value)).toLong()
            VmTypeKind.LONG -> cell.primVal = asLong(value)
            VmTypeKind.DOUBLE -> cell.primVal = java.lang.Double.doubleToRawLongBits(asDouble(value))
            else -> cell.refVal = value
        }
    }

    private fun resolveFieldKey(startOwner: String, name: String, desc: String): String {
        val cacheKey = "$startOwner#$name:$desc"
        fieldKeyCache[cacheKey]?.let { return it }
        var cur: String? = startOwner
        var guard = 0
        while (cur != null && guard++ < 24) {
            val cls = classes[cur] ?: break
            if (cls.hasField(name, desc)) {
                val resolved = "$cur.$name:$desc"
                fieldKeyCache[cacheKey] = resolved
                return resolved
            }
            for (iface in cls.interfaces) {
                if (classes[iface]?.hasField(name, desc) == true) {
                    val resolved = "$iface.$name:$desc"
                    fieldKeyCache[cacheKey] = resolved
                    return resolved
                }
            }
            cur = cls.superClassName
        }
        val fallback = "$startOwner.$name:$desc"
        fieldKeyCache[cacheKey] = fallback
        return fallback
    }

    internal fun isSubclassOf(className: String?, targetName: String): Boolean {
        if (className == null) return false
        if (className == targetName || targetName == "java/lang/Object") return true
        val queue = ArrayDeque<String>(4)
        queue.addLast(className)
        var guard = 0
        while (queue.isNotEmpty() && guard++ < 32) {
            val cur = queue.removeFirst()
            if (cur == targetName) return true
            val cls = classes[cur]
            if (cls != null) {
                if (targetName in cls.interfaces) return true
                for (iface in cls.interfaces) queue.addLast(iface)
                cls.superClassName?.let { queue.addLast(it) }
            } else {
                for (parent in builtInParents(cur)) {
                    if (parent == targetName) return true
                    queue.addLast(parent)
                }
            }
        }
        return false
    }

    private fun builtInParents(clsName: String): List<String> = when (clsName) {
        "javax/microedition/lcdui/Canvas",
        "javax/microedition/lcdui/Screen" -> listOf("javax/microedition/lcdui/Displayable")
        "javax/microedition/lcdui/game/GameCanvas",
        "com/nokia/mid/ui/FullCanvas",
        "com/siemens/mp/color_game/GameCanvas" -> listOf("javax/microedition/lcdui/Canvas")
        "javax/microedition/lcdui/List",
        "javax/microedition/lcdui/Form",
        "javax/microedition/lcdui/Alert",
        "javax/microedition/lcdui/TextBox" -> listOf("javax/microedition/lcdui/Screen")
        "javax/microedition/lcdui/StringItem",
        "javax/microedition/lcdui/ImageItem",
        "javax/microedition/lcdui/Gauge",
        "javax/microedition/lcdui/TextField",
        "javax/microedition/lcdui/ChoiceGroup" -> listOf("javax/microedition/lcdui/Item")
        "javax/microedition/lcdui/game/Sprite",
        "javax/microedition/lcdui/game/TiledLayer" -> listOf("javax/microedition/lcdui/game/Layer")
        "javax/microedition/media/Player" -> listOf("javax/microedition/media/Controllable")
        "javax/microedition/media/control/VideoControl" -> listOf("javax/microedition/media/control/GUIControl", "javax/microedition/media/Control")
        "javax/microedition/media/control/GUIControl",
        "javax/microedition/media/control/VolumeControl",
        "javax/microedition/media/control/ToneControl" -> listOf("javax/microedition/media/Control")
        "java/io/ByteArrayInputStream",
        "java/io/DataInputStream",
        "java/io/FilterInputStream" -> listOf("java/io/InputStream")
        "java/io/ByteArrayOutputStream",
        "java/io/DataOutputStream",
        "java/io/PrintStream" -> listOf("java/io/OutputStream")
        "java/io/InputStreamReader" -> listOf("java/io/Reader")
        "java/util/Stack" -> listOf("java/util/Vector")
        "java/lang/Thread" -> listOf("java/lang/Runnable")
        else -> emptyList()
    }

    private fun isExceptionMatch(thrownClass: String, catchType: String?): Boolean {
        if (catchType == null) return true
        if (thrownClass == catchType || catchType == "java/lang/Throwable") return true
        if (catchType == "java/lang/Exception") return !thrownClass.endsWith("Error")
        if (isSubclassOf(thrownClass, catchType)) return true
        return when (catchType) {
            "java/io/IOException" -> thrownClass == "java/io/EOFException" ||
                thrownClass == "java/io/UTFDataFormatException" ||
                thrownClass == "java/io/UnsupportedEncodingException"
            "javax/microedition/rms/RecordStoreException" ->
                thrownClass.startsWith("javax/microedition/rms/")
            "java/lang/RuntimeException" -> thrownClass == "java/lang/NullPointerException" ||
                thrownClass == "java/lang/IllegalArgumentException" ||
                thrownClass == "java/lang/NumberFormatException" ||
                thrownClass == "java/lang/IndexOutOfBoundsException" ||
                thrownClass == "java/lang/ArrayIndexOutOfBoundsException" ||
                thrownClass == "java/lang/StringIndexOutOfBoundsException" ||
                thrownClass == "java/lang/ClassCastException" ||
                thrownClass == "java/lang/ArithmeticException" ||
                thrownClass == "java/lang/IllegalStateException" ||
                thrownClass == "java/lang/SecurityException" ||
                thrownClass == "java/lang/NegativeArraySizeException"
            "java/lang/IndexOutOfBoundsException" ->
                thrownClass == "java/lang/ArrayIndexOutOfBoundsException" ||
                    thrownClass == "java/lang/StringIndexOutOfBoundsException"
            "java/lang/IllegalArgumentException" ->
                thrownClass == "java/lang/NumberFormatException"
            else -> false
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun resolveMethod(
        startClassName: String,
        name: String,
        descriptor: String?
    ): Pair<ParsedClassFile, ParsedMethod>? {
        val key = if (descriptor != null) "$startClassName#$name$descriptor" else "$startClassName#$name"
        val cached = methodCache[key]
        if (cached != null) {
            return if (cached === METHOD_MISS_SENTINEL) null else cached as Pair<ParsedClassFile, ParsedMethod>
        }
        var cur: String? = startClassName
        var guard = 0
        while (cur != null && guard++ < 24) {
            val cls = classes[cur] ?: break
            val exact = cls.findMethod(name, descriptor)
            if (exact != null) {
                val pair = cls to exact
                methodCache[key] = pair
                return pair
            }
            cur = cls.superClassName
        }
        methodCache[key] = METHOD_MISS_SENTINEL
        return null
    }

    internal fun invokeVirtual(
        receiver: VmObject,
        name: String,
        desc: String,
        args: Array<Any?>,
        unlimitedSteps: Boolean = !probeMode
    ): Any? {
        val resolved = resolveMethod(receiver.className, name, desc) ?: return null
        return executeMethod(resolved.first, resolved.second, args, depth = 0, unlimitedSteps = unlimitedSteps)
    }

    private fun asInt(v: Any?): Int = when (v) {
        is Int -> v
        is Number -> v.toInt()
        is Boolean -> if (v) 1 else 0
        is Char -> v.code
        else -> 0
    }

    private fun asLong(v: Any?): Long = when (v) {
        is Long -> v
        is Number -> v.toLong()
        else -> 0L
    }

    private fun asFloat(v: Any?): Float = when (v) {
        is Float -> v
        is Number -> v.toFloat()
        else -> 0f
    }

    private fun asDouble(v: Any?): Double = when (v) {
        is Double -> v
        is Number -> v.toDouble()
        else -> 0.0
    }

    /**
     * External/boxed entry point into the zero-boxing slab engine.
     * Re-entrant safe: allocates the new frame at [ThreadEvalSlab.top] so callbacks from
     * [MidpNativeBridge] back into VM methods (e.g. custom InputStream.read) never clobber callers.
     */
    private fun executeMethod(
        cls: ParsedClassFile,
        method: ParsedMethod,
        args: Array<Any?>,
        depth: Int,
        unlimitedSteps: Boolean = false
    ): Any? {
        if (method.code == null) return null
        val slab = evalSlabLocal.get()!!
        val frameBase = slab.top
        val localsLen = maxOf(method.localSlotsNeeded, args.size * 2 + 4)
        val stackLen = maxOf(6, method.maxStack + 4)
        slab.ensureCapacity(frameBase + localsLen + stackLen)

        val prim = slab.prim
        val ref = slab.ref
        val tag = slab.tag

        var localSlot = frameBase
        var argIdx = 0
        if (!method.isStatic && argIdx < args.size) {
            ref[localSlot] = args[argIdx++]
            tag[localSlot] = VmTypeKind.REF
            localSlot++
        }
        val paramKinds = method.paramKinds
        for (i in paramKinds.indices) {
            val k = paramKinds[i]
            val argVal = if (argIdx < args.size) args[argIdx++] else null
            when (k) {
                VmTypeKind.INT -> {
                    prim[localSlot] = asInt(argVal).toLong()
                    tag[localSlot] = VmTypeKind.INT
                    localSlot++
                }
                VmTypeKind.FLOAT -> {
                    prim[localSlot] = java.lang.Float.floatToRawIntBits(asFloat(argVal)).toLong()
                    tag[localSlot] = VmTypeKind.FLOAT
                    localSlot++
                }
                VmTypeKind.LONG -> {
                    prim[localSlot] = asLong(argVal)
                    tag[localSlot] = VmTypeKind.LONG
                    localSlot += 2
                }
                VmTypeKind.DOUBLE -> {
                    prim[localSlot] = java.lang.Double.doubleToRawLongBits(asDouble(argVal))
                    tag[localSlot] = VmTypeKind.DOUBLE
                    localSlot += 2
                }
                else -> {
                    ref[localSlot] = argVal
                    tag[localSlot] = VmTypeKind.REF
                    localSlot++
                }
            }
        }

        executeMethodSlab(cls, method, slab, frameBase, localsLen, stackLen, depth, unlimitedSteps)
        return when (slab.retTag) {
            VmTypeKind.VOID -> null
            VmTypeKind.INT -> slab.retPrim.toInt()
            VmTypeKind.FLOAT -> java.lang.Float.intBitsToFloat(slab.retPrim.toInt())
            VmTypeKind.LONG -> slab.retPrim
            VmTypeKind.DOUBLE -> java.lang.Double.longBitsToDouble(slab.retPrim)
            else -> slab.retRef
        }
    }

    /**
     * Core zero-boxing bytecode execution loop operating directly on [ThreadEvalSlab].
     * Caller must have populated arguments into [frameBase .. frameBase + paramSlots - 1].
     * Writes return value to [slab.retPrim]/[slab.retRef]/[slab.retTag].
     */
    private fun executeMethodSlab(
        cls: ParsedClassFile,
        method: ParsedMethod,
        slab: ThreadEvalSlab,
        frameBase: Int,
        localsLen: Int,
        stackLen: Int,
        depth: Int,
        unlimitedSteps: Boolean
    ) {
        val code = method.code
        if (code == null || depth > MAX_CALL_DEPTH || !running.get()) {
            slab.retPrim = 0L
            slab.retRef = null
            slab.retTag = method.returnKind
            return
        }

        val stackBase = frameBase + localsLen
        val frameEnd = stackBase + stackLen
        val prevTop = slab.top
        slab.top = frameEnd
        if (frameEnd > slab.highWaterRef) slab.highWaterRef = frameEnd

        var prim = slab.prim
        var ref = slab.ref
        var tag = slab.tag
        var sp = stackBase

        val resolvedMembers = cls.resolvedMembers
        val resolvedClassNames = cls.resolvedClassNames
        val resolvedLdcs = cls.resolvedLdcs
        val resolvedLdcKinds = cls.resolvedLdcKinds
        val hasExHandlers = method.exceptionHandlers.isNotEmpty()
        val codeLen = code.size

        var pc = 0
        var steps = 0L
        val maxSteps = when {
            probeMode -> 4_000_000L
            unlimitedSteps -> Long.MAX_VALUE
            else -> 100_000_000L
        }

        try {
            while (pc in 0 until codeLen && steps < maxSteps) {
                try {
                    while (pc in 0 until codeLen && steps < maxSteps) {
                        steps++
                        if ((steps and 0xFFFFL) == 0L) {
                            if (!running.get() || Thread.currentThread().isInterrupted) break
                        }

                        val op = code[pc].toInt() and 0xFF
                        when (op) {
                        0x00 -> pc++ // nop
                        0x01 -> { ref[sp] = null; tag[sp] = VmTypeKind.REF; sp++; pc++ } // aconst_null
                        0x02 -> { prim[sp] = -1L; tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x03 -> { prim[sp] = 0L; tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x04 -> { prim[sp] = 1L; tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x05 -> { prim[sp] = 2L; tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x06 -> { prim[sp] = 3L; tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x07 -> { prim[sp] = 4L; tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x08 -> { prim[sp] = 5L; tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x09 -> { prim[sp] = 0L; tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x0A -> { prim[sp] = 1L; tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x0B -> { prim[sp] = FLOAT_ZERO_BITS; tag[sp] = VmTypeKind.FLOAT; sp++; pc++ }
                        0x0C -> { prim[sp] = FLOAT_ONE_BITS; tag[sp] = VmTypeKind.FLOAT; sp++; pc++ }
                        0x0D -> { prim[sp] = FLOAT_TWO_BITS; tag[sp] = VmTypeKind.FLOAT; sp++; pc++ }
                        0x0E -> { prim[sp] = DOUBLE_ZERO_BITS; tag[sp] = VmTypeKind.DOUBLE; sp++; pc++ }
                        0x0F -> { prim[sp] = DOUBLE_ONE_BITS; tag[sp] = VmTypeKind.DOUBLE; sp++; pc++ }
                        0x10 -> { // bipush
                            prim[sp] = code[pc + 1].toInt().toLong()
                            tag[sp] = VmTypeKind.INT
                            sp++
                            pc += 2
                        }
                        0x11 -> { // sipush
                            prim[sp] = ((code[pc + 1].toInt() shl 8) or (code[pc + 2].toInt() and 0xFF)).toLong()
                            tag[sp] = VmTypeKind.INT
                            sp++
                            pc += 3
                        }
                        0x12 -> { // ldc
                            val idx = code[pc + 1].toInt() and 0xFF
                            if (idx < resolvedLdcs.size) {
                                val k = resolvedLdcKinds[idx]
                                val v = resolvedLdcs[idx]
                                when (k) {
                                    VmTypeKind.INT -> { prim[sp] = (v as Int).toLong(); tag[sp] = VmTypeKind.INT }
                                    VmTypeKind.FLOAT -> { prim[sp] = java.lang.Float.floatToRawIntBits(v as Float).toLong(); tag[sp] = VmTypeKind.FLOAT }
                                    VmTypeKind.LONG -> { prim[sp] = v as Long; tag[sp] = VmTypeKind.LONG }
                                    VmTypeKind.DOUBLE -> { prim[sp] = java.lang.Double.doubleToRawLongBits(v as Double); tag[sp] = VmTypeKind.DOUBLE }
                                    else -> { ref[sp] = v; tag[sp] = VmTypeKind.REF }
                                }
                            } else {
                                prim[sp] = 0L; tag[sp] = VmTypeKind.INT
                            }
                            sp++
                            pc += 2
                        }
                        0x13, 0x14 -> { // ldc_w / ldc2_w
                            val idx = ((code[pc + 1].toInt() and 0xFF) shl 8) or (code[pc + 2].toInt() and 0xFF)
                            if (idx < resolvedLdcs.size) {
                                val k = resolvedLdcKinds[idx]
                                val v = resolvedLdcs[idx]
                                when (k) {
                                    VmTypeKind.INT -> { prim[sp] = (v as Int).toLong(); tag[sp] = VmTypeKind.INT }
                                    VmTypeKind.FLOAT -> { prim[sp] = java.lang.Float.floatToRawIntBits(v as Float).toLong(); tag[sp] = VmTypeKind.FLOAT }
                                    VmTypeKind.LONG -> { prim[sp] = v as Long; tag[sp] = VmTypeKind.LONG }
                                    VmTypeKind.DOUBLE -> { prim[sp] = java.lang.Double.doubleToRawLongBits(v as Double); tag[sp] = VmTypeKind.DOUBLE }
                                    else -> { ref[sp] = v; tag[sp] = VmTypeKind.REF }
                                }
                            } else {
                                prim[sp] = 0L; tag[sp] = VmTypeKind.INT
                            }
                            sp++
                            pc += 3
                        }

                        // Local loads (zero boxing!)
                        0x15 -> { prim[sp] = prim[frameBase + (code[pc + 1].toInt() and 0xFF)]; tag[sp] = VmTypeKind.INT; sp++; pc += 2 }
                        0x16 -> { prim[sp] = prim[frameBase + (code[pc + 1].toInt() and 0xFF)]; tag[sp] = VmTypeKind.LONG; sp++; pc += 2 }
                        0x17 -> { prim[sp] = prim[frameBase + (code[pc + 1].toInt() and 0xFF)]; tag[sp] = VmTypeKind.FLOAT; sp++; pc += 2 }
                        0x18 -> { prim[sp] = prim[frameBase + (code[pc + 1].toInt() and 0xFF)]; tag[sp] = VmTypeKind.DOUBLE; sp++; pc += 2 }
                        0x19 -> {
                            val s = frameBase + (code[pc + 1].toInt() and 0xFF)
                            ref[sp] = ref[s]; prim[sp] = prim[s]; tag[sp] = VmTypeKind.REF; sp++; pc += 2
                        }
                        0x1A -> { prim[sp] = prim[frameBase]; tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x1B -> { prim[sp] = prim[frameBase + 1]; tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x1C -> { prim[sp] = prim[frameBase + 2]; tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x1D -> { prim[sp] = prim[frameBase + 3]; tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x1E -> { prim[sp] = prim[frameBase]; tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x1F -> { prim[sp] = prim[frameBase + 1]; tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x20 -> { prim[sp] = prim[frameBase + 2]; tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x21 -> { prim[sp] = prim[frameBase + 3]; tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x22 -> { prim[sp] = prim[frameBase]; tag[sp] = VmTypeKind.FLOAT; sp++; pc++ }
                        0x23 -> { prim[sp] = prim[frameBase + 1]; tag[sp] = VmTypeKind.FLOAT; sp++; pc++ }
                        0x24 -> { prim[sp] = prim[frameBase + 2]; tag[sp] = VmTypeKind.FLOAT; sp++; pc++ }
                        0x25 -> { prim[sp] = prim[frameBase + 3]; tag[sp] = VmTypeKind.FLOAT; sp++; pc++ }
                        0x26 -> { prim[sp] = prim[frameBase]; tag[sp] = VmTypeKind.DOUBLE; sp++; pc++ }
                        0x27 -> { prim[sp] = prim[frameBase + 1]; tag[sp] = VmTypeKind.DOUBLE; sp++; pc++ }
                        0x28 -> { prim[sp] = prim[frameBase + 2]; tag[sp] = VmTypeKind.DOUBLE; sp++; pc++ }
                        0x29 -> { prim[sp] = prim[frameBase + 3]; tag[sp] = VmTypeKind.DOUBLE; sp++; pc++ }
                        0x2A -> { ref[sp] = ref[frameBase]; prim[sp] = prim[frameBase]; tag[sp] = VmTypeKind.REF; sp++; pc++ }
                        0x2B -> { ref[sp] = ref[frameBase + 1]; prim[sp] = prim[frameBase + 1]; tag[sp] = VmTypeKind.REF; sp++; pc++ }
                        0x2C -> { ref[sp] = ref[frameBase + 2]; prim[sp] = prim[frameBase + 2]; tag[sp] = VmTypeKind.REF; sp++; pc++ }
                        0x2D -> { ref[sp] = ref[frameBase + 3]; prim[sp] = prim[frameBase + 3]; tag[sp] = VmTypeKind.REF; sp++; pc++ }

                        // Typed array loads (direct array cast, zero boxing)
                        0x2E -> { // iaload
                            val idx = prim[--sp].toInt()
                            val arr = ref[--sp] as? IntArray
                            if (arr != null) {
                                prim[sp] = if (idx in arr.indices) arr[idx].toLong() else if (hasExHandlers) throw arrayOob() else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        0x2F -> { // laload
                            val idx = prim[--sp].toInt()
                            val arr = ref[--sp] as? LongArray
                            if (arr != null) {
                                prim[sp] = if (idx in arr.indices) arr[idx] else if (hasExHandlers) throw arrayOob() else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            tag[sp] = VmTypeKind.LONG; sp++; pc++
                        }
                        0x30 -> { // faload
                            val idx = prim[--sp].toInt()
                            val arr = ref[--sp] as? FloatArray
                            if (arr != null) {
                                val f = if (idx in arr.indices) arr[idx] else if (hasExHandlers) throw arrayOob() else 0f
                                prim[sp] = java.lang.Float.floatToRawIntBits(f).toLong()
                            } else if (hasExHandlers) throw npe() else prim[sp] = FLOAT_ZERO_BITS
                            tag[sp] = VmTypeKind.FLOAT; sp++; pc++
                        }
                        0x31 -> { // daload
                            val idx = prim[--sp].toInt()
                            val arr = ref[--sp] as? DoubleArray
                            if (arr != null) {
                                val d = if (idx in arr.indices) arr[idx] else if (hasExHandlers) throw arrayOob() else 0.0
                                prim[sp] = java.lang.Double.doubleToRawLongBits(d)
                            } else if (hasExHandlers) throw npe() else prim[sp] = DOUBLE_ZERO_BITS
                            tag[sp] = VmTypeKind.DOUBLE; sp++; pc++
                        }
                        0x32 -> { // aaload
                            val idx = prim[--sp].toInt()
                            val arr = ref[--sp] as? Array<*>
                            if (arr != null) {
                                ref[sp] = if (idx in arr.indices) arr[idx] else if (hasExHandlers) throw arrayOob() else null
                            } else if (hasExHandlers) throw npe() else ref[sp] = null
                            tag[sp] = VmTypeKind.REF; sp++; pc++
                        }
                        0x33 -> { // baload (byte[] or boolean[])
                            val idx = prim[--sp].toInt()
                            when (val arr = ref[--sp]) {
                                is ByteArray -> prim[sp] = if (idx in arr.indices) arr[idx].toInt().toLong() else if (hasExHandlers) throw arrayOob() else 0L
                                is BooleanArray -> prim[sp] = if (idx in arr.indices) (if (arr[idx]) 1L else 0L) else if (hasExHandlers) throw arrayOob() else 0L
                                null -> if (hasExHandlers) throw npe() else prim[sp] = 0L
                                else -> prim[sp] = 0L
                            }
                            tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        0x34 -> { // caload
                            val idx = prim[--sp].toInt()
                            val arr = ref[--sp] as? CharArray
                            if (arr != null) {
                                prim[sp] = if (idx in arr.indices) arr[idx].code.toLong() else if (hasExHandlers) throw arrayOob() else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        0x35 -> { // saload
                            val idx = prim[--sp].toInt()
                            val arr = ref[--sp] as? ShortArray
                            if (arr != null) {
                                prim[sp] = if (idx in arr.indices) arr[idx].toInt().toLong() else if (hasExHandlers) throw arrayOob() else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            tag[sp] = VmTypeKind.INT; sp++; pc++
                        }

                        // Local stores
                        0x36, 0x37, 0x38, 0x39 -> {
                            val d = frameBase + (code[pc + 1].toInt() and 0xFF)
                            --sp
                            prim[d] = prim[sp]; tag[d] = tag[sp]
                            pc += 2
                        }
                        0x3A -> { // astore (preserves prim too for jsr/ret returnAddress)
                            val d = frameBase + (code[pc + 1].toInt() and 0xFF)
                            --sp
                            ref[d] = ref[sp]; prim[d] = prim[sp]; tag[d] = tag[sp]
                            pc += 2
                        }
                        0x3B, 0x3F, 0x43, 0x47 -> { --sp; prim[frameBase] = prim[sp]; tag[frameBase] = tag[sp]; pc++ }
                        0x3C, 0x40, 0x44, 0x48 -> { --sp; prim[frameBase + 1] = prim[sp]; tag[frameBase + 1] = tag[sp]; pc++ }
                        0x3D, 0x41, 0x45, 0x49 -> { --sp; prim[frameBase + 2] = prim[sp]; tag[frameBase + 2] = tag[sp]; pc++ }
                        0x3E, 0x42, 0x46, 0x4A -> { --sp; prim[frameBase + 3] = prim[sp]; tag[frameBase + 3] = tag[sp]; pc++ }
                        0x4B -> { --sp; ref[frameBase] = ref[sp]; prim[frameBase] = prim[sp]; tag[frameBase] = tag[sp]; pc++ }
                        0x4C -> { --sp; ref[frameBase + 1] = ref[sp]; prim[frameBase + 1] = prim[sp]; tag[frameBase + 1] = tag[sp]; pc++ }
                        0x4D -> { --sp; ref[frameBase + 2] = ref[sp]; prim[frameBase + 2] = prim[sp]; tag[frameBase + 2] = tag[sp]; pc++ }
                        0x4E -> { --sp; ref[frameBase + 3] = ref[sp]; prim[frameBase + 3] = prim[sp]; tag[frameBase + 3] = tag[sp]; pc++ }

                        // Typed array stores
                        0x4F -> { // iastore
                            val v = prim[--sp].toInt(); val idx = prim[--sp].toInt(); val arr = ref[--sp] as? IntArray
                            if (arr != null) { if (idx in arr.indices) arr[idx] = v else if (hasExHandlers) throw arrayOob() }
                            else if (hasExHandlers) throw npe()
                            pc++
                        }
                        0x50 -> { // lastore
                            val v = prim[--sp]; val idx = prim[--sp].toInt(); val arr = ref[--sp] as? LongArray
                            if (arr != null) { if (idx in arr.indices) arr[idx] = v else if (hasExHandlers) throw arrayOob() }
                            else if (hasExHandlers) throw npe()
                            pc++
                        }
                        0x51 -> { // fastore
                            val v = java.lang.Float.intBitsToFloat(prim[--sp].toInt()); val idx = prim[--sp].toInt(); val arr = ref[--sp] as? FloatArray
                            if (arr != null) { if (idx in arr.indices) arr[idx] = v else if (hasExHandlers) throw arrayOob() }
                            else if (hasExHandlers) throw npe()
                            pc++
                        }
                        0x52 -> { // dastore
                            val v = java.lang.Double.longBitsToDouble(prim[--sp]); val idx = prim[--sp].toInt(); val arr = ref[--sp] as? DoubleArray
                            if (arr != null) { if (idx in arr.indices) arr[idx] = v else if (hasExHandlers) throw arrayOob() }
                            else if (hasExHandlers) throw npe()
                            pc++
                        }
                        0x53 -> { // aastore
                            val v = ref[--sp]; val idx = prim[--sp].toInt(); val arr = ref[--sp] as? Array<*>
                            if (arr != null) {
                                @Suppress("UNCHECKED_CAST")
                                if (idx in arr.indices) (arr as Array<Any?>)[idx] = v else if (hasExHandlers) throw arrayOob()
                            } else if (hasExHandlers) throw npe()
                            pc++
                        }
                        0x54 -> { // bastore (byte[] or boolean[])
                            val v = prim[--sp].toInt(); val idx = prim[--sp].toInt()
                            when (val arr = ref[--sp]) {
                                is ByteArray -> if (idx in arr.indices) arr[idx] = v.toByte() else if (hasExHandlers) throw arrayOob()
                                is BooleanArray -> if (idx in arr.indices) arr[idx] = (v and 1) != 0 else if (hasExHandlers) throw arrayOob()
                                null -> if (hasExHandlers) throw npe()
                            }
                            pc++
                        }
                        0x55 -> { // castore
                            val v = prim[--sp].toInt().toChar(); val idx = prim[--sp].toInt(); val arr = ref[--sp] as? CharArray
                            if (arr != null) { if (idx in arr.indices) arr[idx] = v else if (hasExHandlers) throw arrayOob() }
                            else if (hasExHandlers) throw npe()
                            pc++
                        }
                        0x56 -> { // sastore
                            val v = prim[--sp].toShort(); val idx = prim[--sp].toInt(); val arr = ref[--sp] as? ShortArray
                            if (arr != null) { if (idx in arr.indices) arr[idx] = v else if (hasExHandlers) throw arrayOob() }
                            else if (hasExHandlers) throw npe()
                            pc++
                        }

                        // Stack manipulation
                        0x57 -> { if (sp > stackBase) sp--; pc++ } // pop
                        0x58 -> { // pop2
                            if (sp > stackBase) {
                                val t = tag[--sp]
                                if (t != VmTypeKind.LONG && t != VmTypeKind.DOUBLE && sp > stackBase) sp--
                            }
                            pc++
                        }
                        0x59 -> { // dup
                            if (sp > stackBase) {
                                val s = sp - 1
                                prim[sp] = prim[s]; ref[sp] = ref[s]; tag[sp] = tag[s]; sp++
                            }
                            pc++
                        }
                        0x5A -> { // dup_x1
                            val i1 = --sp; val p1 = prim[i1]; val r1 = ref[i1]; val t1 = tag[i1]
                            val i2 = --sp; val p2 = prim[i2]; val r2 = ref[i2]; val t2 = tag[i2]
                            prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                            prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
                            prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                            pc++
                        }
                        0x5B -> { // dup_x2
                            val i1 = --sp; val p1 = prim[i1]; val r1 = ref[i1]; val t1 = tag[i1]
                            val i2 = --sp; val p2 = prim[i2]; val r2 = ref[i2]; val t2 = tag[i2]
                            if (t2 == VmTypeKind.LONG || t2 == VmTypeKind.DOUBLE) {
                                prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                                prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
                                prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                            } else {
                                val i3 = --sp; val p3 = prim[i3]; val r3 = ref[i3]; val t3 = tag[i3]
                                prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                                prim[sp] = p3; ref[sp] = r3; tag[sp] = t3; sp++
                                prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
                                prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                            }
                            pc++
                        }
                        0x5C -> { // dup2
                            val i1 = --sp; val p1 = prim[i1]; val r1 = ref[i1]; val t1 = tag[i1]
                            if (t1 == VmTypeKind.LONG || t1 == VmTypeKind.DOUBLE) {
                                prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                                prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                            } else {
                                val i2 = --sp; val p2 = prim[i2]; val r2 = ref[i2]; val t2 = tag[i2]
                                prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
                                prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                                prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
                                prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                            }
                            pc++
                        }
                        0x5D -> { // dup2_x1
                            val i1 = --sp; val p1 = prim[i1]; val r1 = ref[i1]; val t1 = tag[i1]
                            if (t1 == VmTypeKind.LONG || t1 == VmTypeKind.DOUBLE) {
                                val i2 = --sp; val p2 = prim[i2]; val r2 = ref[i2]; val t2 = tag[i2]
                                prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                                prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
                                prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                            } else {
                                val i2 = --sp; val p2 = prim[i2]; val r2 = ref[i2]; val t2 = tag[i2]
                                val i3 = --sp; val p3 = prim[i3]; val r3 = ref[i3]; val t3 = tag[i3]
                                prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
                                prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                                prim[sp] = p3; ref[sp] = r3; tag[sp] = t3; sp++
                                prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
                                prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                            }
                            pc++
                        }
                        0x5E -> { // dup2_x2
                            val i1 = --sp; val p1 = prim[i1]; val r1 = ref[i1]; val t1 = tag[i1]
                            if (t1 == VmTypeKind.LONG || t1 == VmTypeKind.DOUBLE) {
                                val i2 = --sp; val p2 = prim[i2]; val r2 = ref[i2]; val t2 = tag[i2]
                                if (t2 == VmTypeKind.LONG || t2 == VmTypeKind.DOUBLE) {
                                    prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                                    prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
                                    prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                                } else {
                                    val i3 = --sp; val p3 = prim[i3]; val r3 = ref[i3]; val t3 = tag[i3]
                                    prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                                    prim[sp] = p3; ref[sp] = r3; tag[sp] = t3; sp++
                                    prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
                                    prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                                }
                            } else {
                                val i2 = --sp; val p2 = prim[i2]; val r2 = ref[i2]; val t2 = tag[i2]
                                val i3 = --sp; val p3 = prim[i3]; val r3 = ref[i3]; val t3 = tag[i3]
                                if (t3 == VmTypeKind.LONG || t3 == VmTypeKind.DOUBLE) {
                                    prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
                                    prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                                    prim[sp] = p3; ref[sp] = r3; tag[sp] = t3; sp++
                                    prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
                                    prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                                } else {
                                    val i4 = --sp; val p4 = prim[i4]; val r4 = ref[i4]; val t4 = tag[i4]
                                    prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
                                    prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                                    prim[sp] = p4; ref[sp] = r4; tag[sp] = t4; sp++
                                    prim[sp] = p3; ref[sp] = r3; tag[sp] = t3; sp++
                                    prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
                                    prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                                }
                            }
                            pc++
                        }
                        0x5F -> { // swap
                            val i1 = --sp; val p1 = prim[i1]; val r1 = ref[i1]; val t1 = tag[i1]
                            val i2 = --sp; val p2 = prim[i2]; val r2 = ref[i2]; val t2 = tag[i2]
                            prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                            prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
                            pc++
                        }

                        // Arithmetic: int (100% unboxed)
                        0x60 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a + b).toLong(); tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x64 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a - b).toLong(); tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x68 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a * b).toLong(); tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x6C -> {
                            val b = prim[--sp].toInt(); val a = prim[--sp].toInt()
                            prim[sp] = (if (b != 0) a / b else if (hasExHandlers) throw VmThrowable(VmObject("java/lang/ArithmeticException")) else 0).toLong()
                            tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        0x70 -> {
                            val b = prim[--sp].toInt(); val a = prim[--sp].toInt()
                            prim[sp] = (if (b != 0) a % b else if (hasExHandlers) throw VmThrowable(VmObject("java/lang/ArithmeticException")) else 0).toLong()
                            tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        0x74 -> { prim[sp - 1] = (-prim[sp - 1].toInt()).toLong(); pc++ }
                        0x78 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a shl (b and 0x1F)).toLong(); tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x7A -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a shr (b and 0x1F)).toLong(); tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x7C -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a ushr (b and 0x1F)).toLong(); tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x7E -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a and b).toLong(); tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x80 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a or b).toLong(); tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x82 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a xor b).toLong(); tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x84 -> { // iinc
                            val slot = frameBase + (code[pc + 1].toInt() and 0xFF)
                            val inc = code[pc + 2].toInt()
                            prim[slot] = (prim[slot].toInt() + inc).toLong()
                            pc += 3
                        }

                        // Arithmetic: long
                        0x61 -> { val b = prim[--sp]; val a = prim[--sp]; prim[sp] = a + b; tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x65 -> { val b = prim[--sp]; val a = prim[--sp]; prim[sp] = a - b; tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x69 -> { val b = prim[--sp]; val a = prim[--sp]; prim[sp] = a * b; tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x6D -> {
                            val b = prim[--sp]; val a = prim[--sp]
                            prim[sp] = if (b != 0L) a / b else if (hasExHandlers) throw VmThrowable(VmObject("java/lang/ArithmeticException")) else 0L
                            tag[sp] = VmTypeKind.LONG; sp++; pc++
                        }
                        0x71 -> {
                            val b = prim[--sp]; val a = prim[--sp]
                            prim[sp] = if (b != 0L) a % b else if (hasExHandlers) throw VmThrowable(VmObject("java/lang/ArithmeticException")) else 0L
                            tag[sp] = VmTypeKind.LONG; sp++; pc++
                        }
                        0x75 -> { prim[sp - 1] = -prim[sp - 1]; pc++ }
                        0x79 -> { val b = prim[--sp].toInt(); val a = prim[--sp]; prim[sp] = a shl (b and 0x3F); tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x7B -> { val b = prim[--sp].toInt(); val a = prim[--sp]; prim[sp] = a shr (b and 0x3F); tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x7D -> { val b = prim[--sp].toInt(); val a = prim[--sp]; prim[sp] = a ushr (b and 0x3F); tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x7F -> { val b = prim[--sp]; val a = prim[--sp]; prim[sp] = a and b; tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x81 -> { val b = prim[--sp]; val a = prim[--sp]; prim[sp] = a or b; tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x83 -> { val b = prim[--sp]; val a = prim[--sp]; prim[sp] = a xor b; tag[sp] = VmTypeKind.LONG; sp++; pc++ }

                        // Arithmetic: float & double (bit-packed unboxed)
                        0x62 -> {
                            val b = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                            val a = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                            prim[sp] = java.lang.Float.floatToRawIntBits(a + b).toLong(); tag[sp] = VmTypeKind.FLOAT; sp++; pc++
                        }
                        0x66 -> {
                            val b = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                            val a = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                            prim[sp] = java.lang.Float.floatToRawIntBits(a - b).toLong(); tag[sp] = VmTypeKind.FLOAT; sp++; pc++
                        }
                        0x6A -> {
                            val b = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                            val a = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                            prim[sp] = java.lang.Float.floatToRawIntBits(a * b).toLong(); tag[sp] = VmTypeKind.FLOAT; sp++; pc++
                        }
                        0x6E -> {
                            val b = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                            val a = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                            prim[sp] = java.lang.Float.floatToRawIntBits(a / b).toLong(); tag[sp] = VmTypeKind.FLOAT; sp++; pc++
                        }
                        0x72 -> {
                            val b = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                            val a = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                            prim[sp] = java.lang.Float.floatToRawIntBits(a % b).toLong(); tag[sp] = VmTypeKind.FLOAT; sp++; pc++
                        }
                        0x76 -> {
                            val a = java.lang.Float.intBitsToFloat(prim[sp - 1].toInt())
                            prim[sp - 1] = java.lang.Float.floatToRawIntBits(-a).toLong(); pc++
                        }
                        0x63 -> {
                            val b = java.lang.Double.longBitsToDouble(prim[--sp])
                            val a = java.lang.Double.longBitsToDouble(prim[--sp])
                            prim[sp] = java.lang.Double.doubleToRawLongBits(a + b); tag[sp] = VmTypeKind.DOUBLE; sp++; pc++
                        }
                        0x67 -> {
                            val b = java.lang.Double.longBitsToDouble(prim[--sp])
                            val a = java.lang.Double.longBitsToDouble(prim[--sp])
                            prim[sp] = java.lang.Double.doubleToRawLongBits(a - b); tag[sp] = VmTypeKind.DOUBLE; sp++; pc++
                        }
                        0x6B -> {
                            val b = java.lang.Double.longBitsToDouble(prim[--sp])
                            val a = java.lang.Double.longBitsToDouble(prim[--sp])
                            prim[sp] = java.lang.Double.doubleToRawLongBits(a * b); tag[sp] = VmTypeKind.DOUBLE; sp++; pc++
                        }
                        0x6F -> {
                            val b = java.lang.Double.longBitsToDouble(prim[--sp])
                            val a = java.lang.Double.longBitsToDouble(prim[--sp])
                            prim[sp] = java.lang.Double.doubleToRawLongBits(a / b); tag[sp] = VmTypeKind.DOUBLE; sp++; pc++
                        }
                        0x73 -> {
                            val b = java.lang.Double.longBitsToDouble(prim[--sp])
                            val a = java.lang.Double.longBitsToDouble(prim[--sp])
                            prim[sp] = java.lang.Double.doubleToRawLongBits(a % b); tag[sp] = VmTypeKind.DOUBLE; sp++; pc++
                        }
                        0x77 -> {
                            val a = java.lang.Double.longBitsToDouble(prim[sp - 1])
                            prim[sp - 1] = java.lang.Double.doubleToRawLongBits(-a); pc++
                        }

                        // Conversions
                        0x85 -> { prim[sp - 1] = prim[sp - 1].toInt().toLong(); tag[sp - 1] = VmTypeKind.LONG; pc++ }
                        0x86 -> { prim[sp - 1] = java.lang.Float.floatToRawIntBits(prim[sp - 1].toInt().toFloat()).toLong(); tag[sp - 1] = VmTypeKind.FLOAT; pc++ }
                        0x87 -> { prim[sp - 1] = java.lang.Double.doubleToRawLongBits(prim[sp - 1].toInt().toDouble()); tag[sp - 1] = VmTypeKind.DOUBLE; pc++ }
                        0x88 -> { prim[sp - 1] = prim[sp - 1].toInt().toLong(); tag[sp - 1] = VmTypeKind.INT; pc++ }
                        0x89 -> { prim[sp - 1] = java.lang.Float.floatToRawIntBits(prim[sp - 1].toFloat()).toLong(); tag[sp - 1] = VmTypeKind.FLOAT; pc++ }
                        0x8A -> { prim[sp - 1] = java.lang.Double.doubleToRawLongBits(prim[sp - 1].toDouble()); tag[sp - 1] = VmTypeKind.DOUBLE; pc++ }
                        0x8B -> { prim[sp - 1] = java.lang.Float.intBitsToFloat(prim[sp - 1].toInt()).toInt().toLong(); tag[sp - 1] = VmTypeKind.INT; pc++ }
                        0x8C -> { prim[sp - 1] = java.lang.Float.intBitsToFloat(prim[sp - 1].toInt()).toLong(); tag[sp - 1] = VmTypeKind.LONG; pc++ }
                        0x8D -> { prim[sp - 1] = java.lang.Double.doubleToRawLongBits(java.lang.Float.intBitsToFloat(prim[sp - 1].toInt()).toDouble()); tag[sp - 1] = VmTypeKind.DOUBLE; pc++ }
                        0x8E -> { prim[sp - 1] = java.lang.Double.longBitsToDouble(prim[sp - 1]).toInt().toLong(); tag[sp - 1] = VmTypeKind.INT; pc++ }
                        0x8F -> { prim[sp - 1] = java.lang.Double.longBitsToDouble(prim[sp - 1]).toLong(); tag[sp - 1] = VmTypeKind.LONG; pc++ }
                        0x90 -> { prim[sp - 1] = java.lang.Float.floatToRawIntBits(java.lang.Double.longBitsToDouble(prim[sp - 1]).toFloat()).toLong(); tag[sp - 1] = VmTypeKind.FLOAT; pc++ }
                        0x91 -> { prim[sp - 1] = prim[sp - 1].toInt().toByte().toInt().toLong(); pc++ }
                        0x92 -> { prim[sp - 1] = (prim[sp - 1].toInt() and 0xFFFF).toLong(); pc++ }
                        0x93 -> { prim[sp - 1] = prim[sp - 1].toInt().toShort().toInt().toLong(); pc++ }

                        // Comparisons
                        0x94 -> {
                            val b = prim[--sp]; val a = prim[--sp]
                            prim[sp] = if (a > b) 1L else if (a < b) -1L else 0L
                            tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        0x95, 0x96 -> {
                            val b = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                            val a = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                            prim[sp] = (if (a.isNaN() || b.isNaN()) (if (op == 0x96) 1 else -1) else a.compareTo(b)).toLong()
                            tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        0x97, 0x98 -> {
                            val b = java.lang.Double.longBitsToDouble(prim[--sp])
                            val a = java.lang.Double.longBitsToDouble(prim[--sp])
                            prim[sp] = (if (a.isNaN() || b.isNaN()) (if (op == 0x98) 1 else -1) else a.compareTo(b)).toLong()
                            tag[sp] = VmTypeKind.INT; sp++; pc++
                        }

                        // Branches
                        0x99 -> { pc += if (prim[--sp].toInt() == 0) readS2(code, pc + 1) else 3 }
                        0x9A -> { pc += if (prim[--sp].toInt() != 0) readS2(code, pc + 1) else 3 }
                        0x9B -> { pc += if (prim[--sp].toInt() < 0) readS2(code, pc + 1) else 3 }
                        0x9C -> { pc += if (prim[--sp].toInt() >= 0) readS2(code, pc + 1) else 3 }
                        0x9D -> { pc += if (prim[--sp].toInt() > 0) readS2(code, pc + 1) else 3 }
                        0x9E -> { pc += if (prim[--sp].toInt() <= 0) readS2(code, pc + 1) else 3 }
                        0x9F -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); pc += if (a == b) readS2(code, pc + 1) else 3 }
                        0xA0 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); pc += if (a != b) readS2(code, pc + 1) else 3 }
                        0xA1 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); pc += if (a < b) readS2(code, pc + 1) else 3 }
                        0xA2 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); pc += if (a >= b) readS2(code, pc + 1) else 3 }
                        0xA3 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); pc += if (a > b) readS2(code, pc + 1) else 3 }
                        0xA4 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); pc += if (a <= b) readS2(code, pc + 1) else 3 }
                        0xA5 -> { val b = ref[--sp]; val a = ref[--sp]; pc += if (a === b) readS2(code, pc + 1) else 3 }
                        0xA6 -> { val b = ref[--sp]; val a = ref[--sp]; pc += if (a !== b) readS2(code, pc + 1) else 3 }
                        0xA7 -> { pc += readS2(code, pc + 1) } // goto
                        0xC8 -> { pc += readS4(code, pc + 1) } // goto_w
                        0xA8 -> { // jsr
                            prim[sp] = (pc + 3).toLong(); ref[sp] = null; tag[sp] = VmTypeKind.INT; sp++
                            pc += readS2(code, pc + 1)
                        }
                        0xC9 -> { // jsr_w
                            prim[sp] = (pc + 5).toLong(); ref[sp] = null; tag[sp] = VmTypeKind.INT; sp++
                            pc += readS4(code, pc + 1)
                        }
                        0xA9 -> { pc = prim[frameBase + (code[pc + 1].toInt() and 0xFF)].toInt() } // ret

                        // tableswitch
                        0xAA -> {
                            val key = prim[--sp].toInt()
                            val pad = (4 - ((pc + 1) and 3)) and 3
                            val base = pc + 1 + pad
                            val defaultOff = readS4(code, base)
                            val low = readS4(code, base + 4)
                            val high = readS4(code, base + 8)
                            pc += if (key in low..high) readS4(code, base + 12 + (key - low) * 4) else defaultOff
                        }

                        // lookupswitch
                        0xAB -> {
                            val key = prim[--sp].toInt()
                            val pad = (4 - ((pc + 1) and 3)) and 3
                            val base = pc + 1 + pad
                            val defaultOff = readS4(code, base)
                            val npairs = readS4(code, base + 4)
                            var jump = defaultOff
                            var lo = 0
                            var hi = npairs - 1
                            while (lo <= hi) {
                                val mid = (lo + hi) ushr 1
                                val pairKey = readS4(code, base + 8 + mid * 8)
                                if (pairKey == key) {
                                    jump = readS4(code, base + 12 + mid * 8)
                                    break
                                } else if (pairKey < key) {
                                    lo = mid + 1
                                } else {
                                    hi = mid - 1
                                }
                            }
                            pc += jump
                        }

                        // Returns (zero boxing via slab return registers!)
                        0xAC -> { // ireturn
                            slab.retPrim = if (sp > stackBase) prim[--sp].toInt().toLong() else 0L
                            slab.retRef = null
                            slab.retTag = VmTypeKind.INT
                            return
                        }
                        0xAD -> { // lreturn
                            slab.retPrim = if (sp > stackBase) prim[--sp] else 0L
                            slab.retRef = null
                            slab.retTag = VmTypeKind.LONG
                            return
                        }
                        0xAE -> { // freturn
                            slab.retPrim = if (sp > stackBase) prim[--sp] else FLOAT_ZERO_BITS
                            slab.retRef = null
                            slab.retTag = VmTypeKind.FLOAT
                            return
                        }
                        0xAF -> { // dreturn
                            slab.retPrim = if (sp > stackBase) prim[--sp] else DOUBLE_ZERO_BITS
                            slab.retRef = null
                            slab.retTag = VmTypeKind.DOUBLE
                            return
                        }
                        0xB0 -> { // areturn
                            slab.retPrim = 0L
                            slab.retRef = if (sp > stackBase) ref[--sp] else null
                            slab.retTag = VmTypeKind.REF
                            return
                        }
                        0xB1 -> { // return
                            slab.retPrim = 0L
                            slab.retRef = null
                            slab.retTag = VmTypeKind.VOID
                            return
                        }

                        // Static & Instance Fields (cached flat slots / StaticFieldCell — zero boxing, zero String alloc)
                        0xB2 -> { // getstatic
                            val m = resolvedMembers[readU2(code, pc + 1)]
                            if (m != null) {
                                if (!m.ownerInitialized) {
                                    ensureClassInitialized(m.owner)
                                    m.ownerInitialized = true
                                    prim = slab.prim; ref = slab.ref; tag = slab.tag
                                }
                                var cell = m.cachedStaticCell
                                if (cell == null) {
                                    cell = resolveStaticCell(m)
                                    prim = slab.prim; ref = slab.ref; tag = slab.tag
                                }
                                val fk = cell.kind
                                if (fk == VmTypeKind.REF) {
                                    ref[sp] = cell.refVal
                                } else {
                                    prim[sp] = cell.primVal
                                }
                                tag[sp] = fk
                                sp++
                            } else {
                                ref[sp] = null; tag[sp] = VmTypeKind.REF; sp++
                            }
                            pc += 3
                        }
                        0xB3 -> { // putstatic
                            val m = resolvedMembers[readU2(code, pc + 1)]
                            val valIdx = --sp
                            if (m != null) {
                                val cell = m.cachedStaticCell
                                if (m.ownerInitialized && cell != null) {
                                    if (cell.kind == VmTypeKind.REF) {
                                        cell.refVal = ref[valIdx]
                                    } else {
                                        val raw = prim[valIdx]
                                        cell.primVal = if (m.fieldStorage != VmFieldStorage.OTHER) {
                                            truncateFieldValue(raw, m.fieldStorage)
                                        } else raw
                                    }
                                } else {
                                    val rawP = prim[valIdx]
                                    val savedP = if (m.fieldStorage != VmFieldStorage.OTHER) {
                                        truncateFieldValue(rawP, m.fieldStorage)
                                    } else rawP
                                    val savedR = ref[valIdx]
                                    if (!m.ownerInitialized) {
                                        ensureClassInitialized(m.owner)
                                        m.ownerInitialized = true
                                    }
                                    val resolvedCell = m.cachedStaticCell ?: resolveStaticCell(m)
                                    prim = slab.prim; ref = slab.ref; tag = slab.tag
                                    if (resolvedCell.kind == VmTypeKind.REF) resolvedCell.refVal = savedR else resolvedCell.primVal = savedP
                                }
                            }
                            pc += 3
                        }
                        0xB4 -> { // getfield
                            val m = resolvedMembers[readU2(code, pc + 1)]
                            val target = ref[--sp] as? VmObject
                            if (m != null) {
                                val fk = m.fieldKind
                                if (target != null) {
                                    val slot = m.cachedFieldSlot ?: resolveInstanceFieldSlot(m)
                                    if (slot != null) {
                                        if (slot.isPrimitive) {
                                            prim[sp] = if (slot.index < target.primFields.size) target.primFields[slot.index] else 0L
                                        } else {
                                            ref[sp] = if (slot.index < target.refFields.size) target.refFields[slot.index] else null
                                        }
                                    } else {
                                        val key = m.cachedFieldKeyResolved ?: resolveFieldKey(m.owner, m.name, m.descriptor).also {
                                            m.cachedFieldKeyResolved = it
                                        }
                                        val v = target.getField(key)
                                        when (fk) {
                                            VmTypeKind.INT -> prim[sp] = asInt(v).toLong()
                                            VmTypeKind.FLOAT -> prim[sp] = java.lang.Float.floatToRawIntBits(asFloat(v)).toLong()
                                            VmTypeKind.LONG -> prim[sp] = asLong(v)
                                            VmTypeKind.DOUBLE -> prim[sp] = java.lang.Double.doubleToRawLongBits(asDouble(v))
                                            else -> ref[sp] = v
                                        }
                                    }
                                    tag[sp] = fk
                                } else if (hasExHandlers) {
                                    throw npe()
                                } else {
                                    prim[sp] = 0L; ref[sp] = null; tag[sp] = fk
                                }
                                sp++
                            } else {
                                ref[sp] = null; tag[sp] = VmTypeKind.REF; sp++
                            }
                            pc += 3
                        }
                        0xB5 -> { // putfield
                            val m = resolvedMembers[readU2(code, pc + 1)]
                            val valIdx = --sp
                            val target = ref[--sp] as? VmObject
                            if (m != null && target != null) {
                                val slot = m.cachedFieldSlot ?: resolveInstanceFieldSlot(m)
                                if (slot != null) {
                                    if (slot.isPrimitive) {
                                        if (slot.index < target.primFields.size) {
                                            val raw = prim[valIdx]
                                            target.primFields[slot.index] = if (m.fieldStorage != VmFieldStorage.OTHER) {
                                                truncateFieldValue(raw, m.fieldStorage)
                                            } else raw
                                        }
                                    } else {
                                        if (slot.index < target.refFields.size) target.refFields[slot.index] = ref[valIdx]
                                    }
                                } else {
                                    val key = m.cachedFieldKeyResolved ?: resolveFieldKey(m.owner, m.name, m.descriptor).also {
                                        m.cachedFieldKeyResolved = it
                                    }
                                    val pVal = if (m.fieldStorage != VmFieldStorage.OTHER) {
                                        truncateFieldValue(prim[valIdx], m.fieldStorage)
                                    } else prim[valIdx]
                                    val boxed: Any? = when (m.fieldKind) {
                                        VmTypeKind.INT -> pVal.toInt()
                                        VmTypeKind.FLOAT -> java.lang.Float.intBitsToFloat(pVal.toInt())
                                        VmTypeKind.LONG -> pVal
                                        VmTypeKind.DOUBLE -> java.lang.Double.longBitsToDouble(pVal)
                                        else -> ref[valIdx]
                                    }
                                    target.setField(key, boxed)
                                }
                            } else if (target == null && hasExHandlers) {
                                throw npe()
                            }
                            pc += 3
                        }

                        // Method invocations (zero-boxing bytecode->bytecode + fast native + 2-entry polymorphic IC!)
                        0xB6, 0xB7, 0xB8, 0xB9 -> {
                            val m = resolvedMembers[readU2(code, pc + 1)]
                            val nextPc = pc + if (op == 0xB9) 5 else 3
                            if (m != null) {
                                val isStatic = op == 0xB8
                                val isSpecial = op == 0xB7
                                val argCount = m.argCount
                                val totalArgs = argCount + if (isStatic) 0 else 1
                                val argsStart = sp - totalArgs
                                sp = argsStart

                                if (isStatic && !m.ownerInitialized) {
                                    ensureClassInitialized(m.owner)
                                    m.ownerInitialized = true
                                    prim = slab.prim; ref = slab.ref; tag = slab.tag
                                }

                                if (isStatic || isSpecial) {
                                    if (!m.cachedDirectResolved) {
                                        resolveDirectCallTarget(m)
                                    }
                                    val targetMethod = m.cachedDirectMethod
                                    if (targetMethod != null) {
                                        val targetCls = m.cachedDirectClass!!
                                        invokeBytecodeFromSlab(
                                            targetCls = targetCls,
                                            targetMethod = targetMethod,
                                            slab = slab,
                                            argsStart = argsStart,
                                            calleeBase = frameEnd,
                                            isStatic = isStatic,
                                            depth = depth + 1,
                                            unlimitedSteps = unlimitedSteps
                                        )
                                        prim = slab.prim; ref = slab.ref; tag = slab.tag
                                        if (!m.isVoidReturn) {
                                            prim[sp] = slab.retPrim
                                            ref[sp] = slab.retRef
                                            tag[sp] = m.returnKind
                                            sp++
                                        }
                                    } else {
                                        val fastId = m.fastNativeId
                                        if (!probeMode && fastId != FastNativeId.NONE &&
                                            tryInvokeFastNative(fastId, prim, ref, tag, argsStart, sp)
                                        ) {
                                            if (!m.isVoidReturn) sp++
                                        } else {
                                            val nativeOwner = m.cachedDirectNativeOwner ?: m.owner
                                            val res = invokeNativeFromSlab(
                                                owner = nativeOwner,
                                                declaredOwner = m.owner,
                                                m = m,
                                                slab = slab,
                                                argsStart = argsStart,
                                                isStatic = isStatic
                                            )
                                            prim = slab.prim; ref = slab.ref; tag = slab.tag
                                            if (!m.isVoidReturn) {
                                                pushBoxedResult(prim, ref, tag, sp, m.returnKind, res)
                                                sp++
                                            }
                                        }
                                    }
                                } else {
                                    // invokevirtual (0xB6) or invokeinterface (0xB9)
                                    val recv = ref[argsStart]
                                    if (recv == null) {
                                        if (hasExHandlers) throw npe()
                                        if (!m.isVoidReturn) {
                                            prim[sp] = 0L; ref[sp] = null; tag[sp] = m.returnKind; sp++
                                        }
                                    } else if (recv is VmObject) {
                                        val fastId = m.fastNativeId
                                        if (!probeMode && fastId != FastNativeId.NONE &&
                                            (recv is VmGraphics || recv is VmMidpImage || recv.className == "java/util/Random") &&
                                            tryInvokeFastNative(fastId, prim, ref, tag, argsStart, sp)
                                        ) {
                                            if (!m.isVoidReturn) sp++
                                        } else {
                                            val recvClsName = recv.className
                                            var targetCls: ParsedClassFile? = null
                                            var targetMethod: ParsedMethod? = null
                                            var nativeOwner: String? = null

                                            if (m.icReceiverClass == recvClsName) {
                                                targetCls = m.icTargetClass
                                                targetMethod = m.icTargetMethod
                                                nativeOwner = m.icNativeOwner
                                            } else if (m.icReceiverClass2 == recvClsName) {
                                                targetCls = m.icTargetClass2
                                                targetMethod = m.icTargetMethod2
                                                nativeOwner = m.icNativeOwner2
                                            } else {
                                                val resolved = resolveMethod(recvClsName, m.name, m.descriptor)
                                                if (resolved != null) {
                                                    targetCls = resolved.first
                                                    targetMethod = resolved.second
                                                    if (m.icReceiverClass == null) {
                                                        m.icTargetClass = targetCls
                                                        m.icTargetMethod = targetMethod
                                                        m.icNativeOwner = null
                                                        m.icReceiverClass = recvClsName
                                                    } else if (m.icReceiverClass2 == null) {
                                                        m.icTargetClass2 = targetCls
                                                        m.icTargetMethod2 = targetMethod
                                                        m.icNativeOwner2 = null
                                                        m.icReceiverClass2 = recvClsName
                                                    }
                                                } else {
                                                    nativeOwner = if (classes.containsKey(recvClsName)) null else recvClsName
                                                    if (nativeOwner != null) {
                                                        if (m.icReceiverClass == null) {
                                                            m.icTargetClass = null
                                                            m.icTargetMethod = null
                                                            m.icNativeOwner = nativeOwner
                                                            m.icReceiverClass = recvClsName
                                                        } else if (m.icReceiverClass2 == null) {
                                                            m.icTargetClass2 = null
                                                            m.icTargetMethod2 = null
                                                            m.icNativeOwner2 = nativeOwner
                                                            m.icReceiverClass2 = recvClsName
                                                        }
                                                    }
                                                }
                                            }

                                            if (targetMethod != null && targetCls != null) {
                                                invokeBytecodeFromSlab(
                                                    targetCls = targetCls,
                                                    targetMethod = targetMethod,
                                                    slab = slab,
                                                    argsStart = argsStart,
                                                    calleeBase = frameEnd,
                                                    isStatic = false,
                                                    depth = depth + 1,
                                                    unlimitedSteps = unlimitedSteps
                                                )
                                                prim = slab.prim; ref = slab.ref; tag = slab.tag
                                                if (!m.isVoidReturn) {
                                                    prim[sp] = slab.retPrim
                                                    ref[sp] = slab.retRef
                                                    tag[sp] = m.returnKind
                                                    sp++
                                                }
                                            } else {
                                                val res = invokeNativeFromSlab(
                                                    owner = nativeOwner ?: recvClsName,
                                                    declaredOwner = m.owner,
                                                    m = m,
                                                    slab = slab,
                                                    argsStart = argsStart,
                                                    isStatic = false
                                                )
                                                prim = slab.prim; ref = slab.ref; tag = slab.tag
                                                if (!m.isVoidReturn) {
                                                    pushBoxedResult(prim, ref, tag, sp, m.returnKind, res)
                                                    sp++
                                                }
                                            }
                                        }
                                    } else {
                                        // Host/native receiver (String, arrays, StringBuilder, etc.)
                                        val fastId = m.fastNativeId
                                        if (!probeMode && fastId != FastNativeId.NONE &&
                                            tryInvokeFastNative(fastId, prim, ref, tag, argsStart, sp)
                                        ) {
                                            if (!m.isVoidReturn) sp++
                                        } else {
                                            val res = invokeNativeFromSlab(
                                                owner = m.owner,
                                                declaredOwner = m.owner,
                                                m = m,
                                                slab = slab,
                                                argsStart = argsStart,
                                                isStatic = false
                                            )
                                            prim = slab.prim; ref = slab.ref; tag = slab.tag
                                            if (!m.isVoidReturn) {
                                                pushBoxedResult(prim, ref, tag, sp, m.returnKind, res)
                                                sp++
                                            }
                                        }
                                    }
                                }
                            }
                            pc = nextPc
                        }

                        // Object & Array creation (with OOM protection so heavy games never crash Android!)
                        0xBB -> { // new
                            val clsName = resolvedClassNames[readU2(code, pc + 1)] ?: "java/lang/Object"
                            ensureClassInitialized(clsName)
                            prim = slab.prim; ref = slab.ref; tag = slab.tag
                            ref[sp] = newVmObject(clsName)
                            tag[sp] = VmTypeKind.REF
                            sp++
                            pc += 3
                        }
                        0xBC -> { // newarray
                            val rawLen = prim[--sp].toInt()
                            if (rawLen < 0) throw VmThrowable(VmObject("java/lang/NegativeArraySizeException"))
                            val atype = code[pc + 1].toInt() and 0xFF
                            val maxCap = if (atype == 8) 8_388_608 else 2_097_152
                            val len = rawLen.coerceAtMost(maxCap)
                            ref[sp] = try {
                                when (atype) {
                                    4 -> BooleanArray(len)
                                    5 -> CharArray(len)
                                    6 -> FloatArray(len)
                                    7 -> DoubleArray(len)
                                    8 -> ByteArray(len)
                                    9 -> ShortArray(len)
                                    10 -> IntArray(len)
                                    11 -> LongArray(len)
                                    else -> IntArray(len)
                                }
                            } catch (_: OutOfMemoryError) {
                                throw VmThrowable(VmObject("java/lang/OutOfMemoryError"))
                            }
                            tag[sp] = VmTypeKind.REF
                            sp++
                            pc += 2
                        }
                        0xBD -> { // anewarray
                            val rawLen = prim[--sp].toInt()
                            if (rawLen < 0) throw VmThrowable(VmObject("java/lang/NegativeArraySizeException"))
                            val len = rawLen.coerceAtMost(2_097_152)
                            ref[sp] = try {
                                arrayOfNulls<Any>(len)
                            } catch (_: OutOfMemoryError) {
                                throw VmThrowable(VmObject("java/lang/OutOfMemoryError"))
                            }
                            tag[sp] = VmTypeKind.REF
                            sp++
                            pc += 3
                        }
                        0xBE -> { // arraylength
                            val len = when (val arr = ref[--sp]) {
                                is IntArray -> arr.size
                                is ByteArray -> arr.size
                                is ShortArray -> arr.size
                                is CharArray -> arr.size
                                is BooleanArray -> arr.size
                                is LongArray -> arr.size
                                is FloatArray -> arr.size
                                is DoubleArray -> arr.size
                                is Array<*> -> arr.size
                                null -> if (hasExHandlers) throw npe() else 0
                                else -> 0
                            }
                            prim[sp] = len.toLong()
                            tag[sp] = VmTypeKind.INT
                            sp++
                            pc++
                        }
                        0xBF -> { // athrow
                            val thrown = ref[--sp]
                            val vmEx = (thrown as? VmObject) ?: VmObject("java/lang/Exception")
                            throw VmThrowable(vmEx)
                        }
                        0xC0 -> { // checkcast
                            pc += 3
                        }
                        0xC1 -> { // instanceof
                            val targetType = resolvedClassNames[readU2(code, pc + 1)] ?: "java/lang/Object"
                            val obj = ref[--sp]
                            val matches = when (obj) {
                                null -> false
                                is VmObject -> obj.className == targetType || isSubclassOf(obj.className, targetType)
                                is String -> targetType == "java/lang/String" || targetType == "java/lang/Object"
                                is ByteArray -> targetType == "[B" || targetType == "java/lang/Object"
                                is ShortArray -> targetType == "[S" || targetType == "java/lang/Object"
                                is IntArray -> targetType == "[I" || targetType == "java/lang/Object"
                                is LongArray -> targetType == "[J" || targetType == "java/lang/Object"
                                is FloatArray -> targetType == "[F" || targetType == "java/lang/Object"
                                is DoubleArray -> targetType == "[D" || targetType == "java/lang/Object"
                                is CharArray -> targetType == "[C" || targetType == "java/lang/Object"
                                is BooleanArray -> targetType == "[Z" || targetType == "java/lang/Object"
                                is Array<*> -> targetType.startsWith("[") || targetType == "java/lang/Object"
                                else -> targetType == "java/lang/Object"
                            }
                            prim[sp] = if (matches) 1L else 0L
                            tag[sp] = VmTypeKind.INT
                            sp++
                            pc += 3
                        }
                        0xC2, 0xC3 -> { if (sp > stackBase) sp--; pc++ } // monitorenter / monitorexit
                        0xC4 -> { // wide
                            val subOp = code[pc + 1].toInt() and 0xFF
                            val idx = readU2(code, pc + 2)
                            val slot = frameBase + idx
                            when (subOp) {
                                0x15 -> { prim[sp] = prim[slot]; tag[sp] = VmTypeKind.INT; sp++; pc += 4 }
                                0x16 -> { prim[sp] = prim[slot]; tag[sp] = VmTypeKind.LONG; sp++; pc += 4 }
                                0x17 -> { prim[sp] = prim[slot]; tag[sp] = VmTypeKind.FLOAT; sp++; pc += 4 }
                                0x18 -> { prim[sp] = prim[slot]; tag[sp] = VmTypeKind.DOUBLE; sp++; pc += 4 }
                                0x19 -> { ref[sp] = ref[slot]; prim[sp] = prim[slot]; tag[sp] = VmTypeKind.REF; sp++; pc += 4 }
                                0x36, 0x37, 0x38, 0x39 -> { --sp; prim[slot] = prim[sp]; tag[slot] = tag[sp]; pc += 4 }
                                0x3A -> { --sp; ref[slot] = ref[sp]; prim[slot] = prim[sp]; tag[slot] = tag[sp]; pc += 4 }
                                0x84 -> {
                                    val inc = readS2(code, pc + 4)
                                    prim[slot] = (prim[slot].toInt() + inc).toLong()
                                    pc += 6
                                }
                                else -> pc += 4
                            }
                        }
                        0xC5 -> { // multianewarray
                            val typeName = resolvedClassNames[readU2(code, pc + 1)] ?: "[Ljava/lang/Object;"
                            val dims = code[pc + 3].toInt() and 0xFF
                            val counts = IntArray(dims)
                            for (d in dims - 1 downTo 0) counts[d] = prim[--sp].toInt().coerceIn(0, 131072)
                            ref[sp] = try {
                                createMultiArray(typeName, counts, 0)
                            } catch (_: OutOfMemoryError) {
                                throw VmThrowable(VmObject("java/lang/OutOfMemoryError"))
                            }
                            tag[sp] = VmTypeKind.REF
                            sp++
                            pc += 4
                        }
                        0xC6 -> { pc += if (ref[--sp] == null) readS2(code, pc + 1) else 3 }
                        0xC7 -> { pc += if (ref[--sp] != null) readS2(code, pc + 1) else 3 }
                        else -> pc++
                        }
                    }
                    break
                } catch (ex: VmThrowable) {
                    prim = slab.prim; ref = slab.ref; tag = slab.tag
                    val handler = if (hasExHandlers) {
                        method.exceptionHandlers.firstOrNull { h ->
                            pc >= h.startPc && pc < h.endPc && isExceptionMatch(ex.vmObj.className, h.catchType)
                        }
                    } else null
                    if (handler != null) {
                        sp = stackBase
                        ref[sp] = ex.vmObj
                        tag[sp] = VmTypeKind.REF
                        sp++
                        pc = handler.handlerPc
                    } else {
                        throw ex
                    }
                }
            }
            slab.retPrim = 0L
            slab.retRef = null
            slab.retTag = method.returnKind
        } finally {
            slab.top = prevTop
            if (depth == 0) {
                val clearEnd = minOf(maxOf(frameEnd, slab.highWaterRef), slab.ref.size)
                if (clearEnd > frameBase) {
                    Arrays.fill(slab.ref, frameBase, clearEnd, null)
                }
                slab.highWaterRef = frameBase
            } else if (depth == 1 && slab.highWaterRef > frameBase + 64) {
                val clearEnd = minOf(slab.highWaterRef, slab.ref.size)
                if (clearEnd > frameBase) {
                    Arrays.fill(slab.ref, frameBase, clearEnd, null)
                }
                slab.highWaterRef = frameBase
            }
        }
    }

    private fun truncateFieldValue(raw: Long, storage: Byte): Long = when (storage) {
        VmFieldStorage.BYTE -> raw.toInt().toByte().toInt().toLong()
        VmFieldStorage.SHORT -> raw.toInt().toShort().toInt().toLong()
        VmFieldStorage.CHAR -> (raw.toInt() and 0xFFFF).toLong()
        VmFieldStorage.BOOLEAN -> (raw.toInt() and 1).toLong()
        else -> raw
    }

    /**
     * Zero-boxing, zero-allocation fast path for the hottest MIDP Graphics, Image, Math, System,
     * String, and Random calls executed thousands of times per frame.
     */
    private fun tryInvokeFastNative(
        fastId: Int,
        prim: LongArray,
        ref: Array<Any?>,
        tag: ByteArray,
        argsStart: Int,
        sp: Int
    ): Boolean {
        when (fastId) {
            FastNativeId.G_SET_COLOR_1 -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.setColor(prim[argsStart + 1].toInt())
                return true
            }
            FastNativeId.G_SET_COLOR_3 -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.setColor(prim[argsStart + 1].toInt(), prim[argsStart + 2].toInt(), prim[argsStart + 3].toInt())
                return true
            }
            FastNativeId.G_SET_ARGB_COLOR -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.setARGBColor(prim[argsStart + 1].toInt())
                return true
            }
            FastNativeId.G_SET_CLIP -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.setClip(
                    prim[argsStart + 1].toInt(),
                    prim[argsStart + 2].toInt(),
                    prim[argsStart + 3].toInt(),
                    prim[argsStart + 4].toInt()
                )
                return true
            }
            FastNativeId.G_CLIP_RECT -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.clipRect(
                    prim[argsStart + 1].toInt(),
                    prim[argsStart + 2].toInt(),
                    prim[argsStart + 3].toInt(),
                    prim[argsStart + 4].toInt()
                )
                return true
            }
            FastNativeId.G_TRANSLATE -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.translate(prim[argsStart + 1].toInt(), prim[argsStart + 2].toInt())
                return true
            }
            FastNativeId.G_FILL_RECT -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.fillRect(
                    prim[argsStart + 1].toInt(),
                    prim[argsStart + 2].toInt(),
                    prim[argsStart + 3].toInt(),
                    prim[argsStart + 4].toInt()
                )
                return true
            }
            FastNativeId.G_DRAW_RECT -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.drawRect(
                    prim[argsStart + 1].toInt(),
                    prim[argsStart + 2].toInt(),
                    prim[argsStart + 3].toInt(),
                    prim[argsStart + 4].toInt()
                )
                return true
            }
            FastNativeId.G_DRAW_LINE -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.drawLine(
                    prim[argsStart + 1].toInt(),
                    prim[argsStart + 2].toInt(),
                    prim[argsStart + 3].toInt(),
                    prim[argsStart + 4].toInt()
                )
                return true
            }
            FastNativeId.G_DRAW_IMAGE -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                val img = ref[argsStart + 1] as? VmMidpImage
                if (img != null) {
                    val x = prim[argsStart + 2].toInt()
                    val y = prim[argsStart + 3].toInt()
                    val anchor = prim[argsStart + 4].toInt()
                    val dx = J2meFramebuffer.resolveAnchorX(x, img.width, anchor)
                    val dy = J2meFramebuffer.resolveAnchorY(y, img.height, anchor)
                    g.fb.blitRegion(
                        img.currentPixels(), img.width, img.height,
                        0, 0, img.width, img.height,
                        0, dx, dy, img.isFullyOpaque
                    )
                }
                return true
            }
            FastNativeId.DG_DRAW_IMAGE -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                val img = ref[argsStart + 1] as? VmMidpImage
                if (img != null) {
                    val x = prim[argsStart + 2].toInt()
                    val y = prim[argsStart + 3].toInt()
                    val anchor = prim[argsStart + 4].toInt()
                    val transform = MidpNativeBridge.nokiaManipulationToTransform(prim[argsStart + 5].toInt())
                    val swapped = (transform and 4) != 0
                    val dw = if (swapped) img.height else img.width
                    val dh = if (swapped) img.width else img.height
                    val dx = J2meFramebuffer.resolveAnchorX(x, dw, anchor)
                    val dy = J2meFramebuffer.resolveAnchorY(y, dh, anchor)
                    g.fb.blitRegion(
                        img.currentPixels(), img.width, img.height,
                        0, 0, img.width, img.height,
                        transform, dx, dy, img.isFullyOpaque
                    )
                }
                return true
            }
            FastNativeId.G_DRAW_REGION -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                val img = ref[argsStart + 1] as? VmMidpImage
                if (img != null) {
                    val sx = prim[argsStart + 2].toInt()
                    val sy = prim[argsStart + 3].toInt()
                    val w = prim[argsStart + 4].toInt()
                    val h = prim[argsStart + 5].toInt()
                    val transform = prim[argsStart + 6].toInt()
                    val xDst = prim[argsStart + 7].toInt()
                    val yDst = prim[argsStart + 8].toInt()
                    val anchor = prim[argsStart + 9].toInt()
                    val swapped = (transform and 4) != 0
                    val dw = if (swapped) h else w
                    val dh = if (swapped) w else h
                    val dx = J2meFramebuffer.resolveAnchorX(xDst, dw, anchor)
                    val dy = J2meFramebuffer.resolveAnchorY(yDst, dh, anchor)
                    g.fb.blitRegion(
                        img.currentPixels(), img.width, img.height,
                        sx, sy, w, h,
                        transform, dx, dy, img.isFullyOpaque
                    )
                }
                return true
            }
            FastNativeId.G_DRAW_RGB -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                val rgb = ref[argsStart + 1] as? IntArray
                if (rgb != null) {
                    g.fb.drawRGB(
                        rgbData = rgb,
                        offset = prim[argsStart + 2].toInt(),
                        scanlength = prim[argsStart + 3].toInt(),
                        x = prim[argsStart + 4].toInt(),
                        y = prim[argsStart + 5].toInt(),
                        w = prim[argsStart + 6].toInt(),
                        h = prim[argsStart + 7].toInt(),
                        processAlpha = prim[argsStart + 8].toInt() != 0
                    )
                }
                return true
            }
            FastNativeId.G_GET_CLIP_X -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                prim[sp] = (g.fb.clipX - g.fb.translateX).toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.G_GET_CLIP_Y -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                prim[sp] = (g.fb.clipY - g.fb.translateY).toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.G_GET_CLIP_W -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                prim[sp] = g.fb.clipW.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.G_GET_CLIP_H -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                prim[sp] = g.fb.clipH.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.G_GET_TRANSLATE_X -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                prim[sp] = g.fb.translateX.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.G_GET_TRANSLATE_Y -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                prim[sp] = g.fb.translateY.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.G_FILL_TRIANGLE -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.fillTriangle(
                    prim[argsStart + 1].toInt(), prim[argsStart + 2].toInt(),
                    prim[argsStart + 3].toInt(), prim[argsStart + 4].toInt(),
                    prim[argsStart + 5].toInt(), prim[argsStart + 6].toInt()
                )
                return true
            }
            FastNativeId.IMG_GET_WIDTH -> {
                val img = ref[argsStart] as? VmMidpImage ?: return false
                prim[sp] = img.width.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.IMG_GET_HEIGHT -> {
                val img = ref[argsStart] as? VmMidpImage ?: return false
                prim[sp] = img.height.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.SYS_CURRENT_TIME_MILLIS -> {
                prim[sp] = System.currentTimeMillis(); tag[sp] = VmTypeKind.LONG; return true
            }
            FastNativeId.SYS_ARRAYCOPY -> {
                val src = ref[argsStart]
                val srcPos = prim[argsStart + 1].toInt()
                val dst = ref[argsStart + 2]
                val dstPos = prim[argsStart + 3].toInt()
                val len = prim[argsStart + 4].toInt()
                if (src != null && dst != null && len > 0) {
                    runCatching { System.arraycopy(src, srcPos, dst, dstPos, len) }
                }
                return true
            }
            FastNativeId.MATH_ABS_I -> {
                val v = prim[argsStart].toInt()
                prim[sp] = (if (v < 0) -v else v).toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.MATH_MIN_I -> {
                val a = prim[argsStart].toInt(); val b = prim[argsStart + 1].toInt()
                prim[sp] = (if (a < b) a else b).toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.MATH_MAX_I -> {
                val a = prim[argsStart].toInt(); val b = prim[argsStart + 1].toInt()
                prim[sp] = (if (a > b) a else b).toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.MATH_ABS_L -> {
                val v = prim[argsStart]
                prim[sp] = if (v < 0L) -v else v; tag[sp] = VmTypeKind.LONG; return true
            }
            FastNativeId.MATH_MIN_L -> {
                val a = prim[argsStart]; val b = prim[argsStart + 1]
                prim[sp] = if (a < b) a else b; tag[sp] = VmTypeKind.LONG; return true
            }
            FastNativeId.MATH_MAX_L -> {
                val a = prim[argsStart]; val b = prim[argsStart + 1]
                prim[sp] = if (a > b) a else b; tag[sp] = VmTypeKind.LONG; return true
            }
            FastNativeId.STR_LENGTH -> {
                val s = ref[argsStart] as? String ?: return false
                prim[sp] = s.length.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.STR_CHAR_AT -> {
                val s = ref[argsStart] as? String ?: return false
                val idx = prim[argsStart + 1].toInt()
                prim[sp] = (if (idx in s.indices) s[idx].code else 0).toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.RNG_NEXT_INT_0 -> {
                val rng = (ref[argsStart] as? VmObject)?.getField("__rng") as? java.util.Random ?: return false
                prim[sp] = rng.nextInt().toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.RNG_NEXT_INT_1 -> {
                val rng = (ref[argsStart] as? VmObject)?.getField("__rng") as? java.util.Random ?: return false
                val bound = prim[argsStart + 1].toInt()
                prim[sp] = rng.nextInt(if (bound > 0) bound else 1).toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.THREAD_YIELD -> {
                Thread.yield()
                return true
            }
            else -> return false
        }
    }

    private fun resolveDirectCallTarget(m: ResolvedMember) {
        if (m.isNativePrefix && !classes.containsKey(m.owner)) {
            m.cachedDirectNativeOwner = m.owner
            m.cachedDirectResolved = true
            return
        }
        val resolved = resolveMethod(m.owner, m.name, m.descriptor)
        if (resolved != null) {
            m.cachedDirectClass = resolved.first
            m.cachedDirectMethod = resolved.second
            m.cachedDirectNativeOwner = null
        } else {
            m.cachedDirectClass = null
            m.cachedDirectMethod = null
            m.cachedDirectNativeOwner = m.owner
        }
        m.cachedDirectResolved = true
    }

    /**
     * Copies unboxed arguments directly from caller's slab stack slice into callee's local slots
     * and invokes [executeMethodSlab] with ZERO allocations and ZERO primitive boxing.
     */
    private fun invokeBytecodeFromSlab(
        targetCls: ParsedClassFile,
        targetMethod: ParsedMethod,
        slab: ThreadEvalSlab,
        argsStart: Int,
        calleeBase: Int,
        isStatic: Boolean,
        depth: Int,
        unlimitedSteps: Boolean
    ) {
        val calleeLocalsLen = targetMethod.localSlotsNeeded
        val calleeStackLen = maxOf(6, targetMethod.maxStack + 4)
        slab.ensureCapacity(calleeBase + calleeLocalsLen + calleeStackLen)

        val prim = slab.prim
        val ref = slab.ref
        val tag = slab.tag

        var src = argsStart
        var dst = calleeBase
        if (!isStatic) {
            ref[dst] = ref[src]
            tag[dst] = VmTypeKind.REF
            src++
            dst++
        }
        val paramKinds = targetMethod.paramKinds
        for (i in paramKinds.indices) {
            val k = paramKinds[i]
            if (k == VmTypeKind.REF) {
                ref[dst] = ref[src]
                tag[dst] = VmTypeKind.REF
                dst++
            } else {
                prim[dst] = prim[src]
                tag[dst] = k
                dst += if (k == VmTypeKind.LONG || k == VmTypeKind.DOUBLE) 2 else 1
            }
            src++
        }

        executeMethodSlab(
            cls = targetCls,
            method = targetMethod,
            slab = slab,
            frameBase = calleeBase,
            localsLen = calleeLocalsLen,
            stackLen = calleeStackLen,
            depth = depth,
            unlimitedSteps = unlimitedSteps
        )
    }

    /**
     * Boxes arguments from the slab ONLY when crossing into [MidpNativeBridge].
     */
    private fun invokeNativeFromSlab(
        owner: String,
        declaredOwner: String,
        m: ResolvedMember,
        slab: ThreadEvalSlab,
        argsStart: Int,
        isStatic: Boolean
    ): Any? {
        val paramKinds = m.paramKinds
        val offset = if (isStatic) 0 else 1
        val totalArgs = paramKinds.size + offset
        val callArgs = if (totalArgs == 0) EMPTY_ARGS else arrayOfNulls<Any>(totalArgs)
        val prim = slab.prim
        val ref = slab.ref

        if (!isStatic) {
            callArgs[0] = ref[argsStart]
        }
        for (i in paramKinds.indices) {
            val slot = argsStart + offset + i
            callArgs[offset + i] = when (paramKinds[i]) {
                VmTypeKind.INT -> prim[slot].toInt()
                VmTypeKind.FLOAT -> java.lang.Float.intBitsToFloat(prim[slot].toInt())
                VmTypeKind.LONG -> prim[slot]
                VmTypeKind.DOUBLE -> java.lang.Double.longBitsToDouble(prim[slot])
                else -> ref[slot]
            }
        }

        if (owner.startsWith("[")) {
            val (handled, res) = bridge.invokeNative(owner, m.name, m.descriptor, callArgs, isStatic)
            if (handled) return res
        }

        if (m.isNativePrefix || !classes.containsKey(owner)) {
            val (handled, res) = bridge.invokeNative(owner, m.name, m.descriptor, callArgs, isStatic)
            if (handled) return res
        }

        val fallbackOwners = buildNativeOwnerCandidates(owner, declaredOwner)
        for (cand in fallbackOwners) {
            if (cand == owner) continue
            val (handled, res) = bridge.invokeNative(cand, m.name, m.descriptor, callArgs, isStatic)
            if (handled) return res
        }
        return null
    }

    private fun pushBoxedResult(
        prim: LongArray,
        ref: Array<Any?>,
        tag: ByteArray,
        sp: Int,
        returnKind: Byte,
        res: Any?
    ) {
        when (returnKind) {
            VmTypeKind.INT -> {
                prim[sp] = asInt(res).toLong()
                tag[sp] = VmTypeKind.INT
            }
            VmTypeKind.FLOAT -> {
                prim[sp] = java.lang.Float.floatToRawIntBits(asFloat(res)).toLong()
                tag[sp] = VmTypeKind.FLOAT
            }
            VmTypeKind.LONG -> {
                prim[sp] = asLong(res)
                tag[sp] = VmTypeKind.LONG
            }
            VmTypeKind.DOUBLE -> {
                prim[sp] = java.lang.Double.doubleToRawLongBits(asDouble(res))
                tag[sp] = VmTypeKind.DOUBLE
            }
            else -> {
                ref[sp] = res
                tag[sp] = VmTypeKind.REF
            }
        }
    }

    private fun arrayOob(): VmThrowable = VmThrowable(VmObject("java/lang/ArrayIndexOutOfBoundsException"))
    private fun npe(): VmThrowable = VmThrowable(VmObject("java/lang/NullPointerException"))

    private fun readU2(code: ByteArray, offset: Int): Int =
        ((code[offset].toInt() and 0xFF) shl 8) or (code[offset + 1].toInt() and 0xFF)

    private fun readS2(code: ByteArray, offset: Int): Int =
        (code[offset].toInt() shl 8) or (code[offset + 1].toInt() and 0xFF)

    private fun readS4(code: ByteArray, offset: Int): Int =
        ((code[offset].toInt() and 0xFF) shl 24) or
            ((code[offset + 1].toInt() and 0xFF) shl 16) or
            ((code[offset + 2].toInt() and 0xFF) shl 8) or
            (code[offset + 3].toInt() and 0xFF)

    private fun buildNativeOwnerCandidates(startClass: String, declaredOwner: String): List<String> {
        val list = ArrayList<String>(4)
        var cur: String? = startClass
        var guard = 0
        while (cur != null && guard++ < 16) {
            if (!classes.containsKey(cur)) list.add(cur)
            cur = classes[cur]?.superClassName
        }
        if (declaredOwner !in list) list.add(declaredOwner)
        if ("java/lang/Object" !in list) list.add("java/lang/Object")
        return list
    }

    private fun createMultiArray(typeDesc: String, dims: IntArray, depth: Int): Any {
        val len = dims[depth]
        if (depth == dims.lastIndex) {
            val elemType = typeDesc.drop(dims.size)
            return when {
                elemType.startsWith("I") -> IntArray(len)
                elemType.startsWith("B") -> ByteArray(len)
                elemType.startsWith("S") -> ShortArray(len)
                elemType.startsWith("C") -> CharArray(len)
                elemType.startsWith("Z") -> BooleanArray(len)
                elemType.startsWith("J") -> LongArray(len)
                elemType.startsWith("F") -> FloatArray(len)
                elemType.startsWith("D") -> DoubleArray(len)
                else -> arrayOfNulls<Any>(len)
            }
        }
        return Array<Any?>(len) { createMultiArray(typeDesc, dims, depth + 1) }
    }

    companion object {
        private val METHOD_MISS_SENTINEL = Any()
        private val EMPTY_ARGS = emptyArray<Any?>()
        private const val PROBE_SENTINEL_ARGB = 0xFF010203.toInt()
        private const val MAX_CALL_DEPTH = 220
        private val FLOAT_ZERO_BITS = java.lang.Float.floatToRawIntBits(0f).toLong()
        private val FLOAT_ONE_BITS = java.lang.Float.floatToRawIntBits(1f).toLong()
        private val FLOAT_TWO_BITS = java.lang.Float.floatToRawIntBits(2f).toLong()
        private val DOUBLE_ZERO_BITS = java.lang.Double.doubleToRawLongBits(0.0)
        private val DOUBLE_ONE_BITS = java.lang.Double.doubleToRawLongBits(1.0)
    }
}
