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
        fb.syncPixelsFromSkia()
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
 * Per-thread reusable unboxed evaluation slab (zero primitive boxing & zero per-call frame allocation)
 * plus iterative call-frame stack (eliminates Kotlin recursion and per-call try/finally on hot calls).
 */
private class ThreadEvalSlab {
    var prim = LongArray(4096)
    var ref = arrayOfNulls<Any>(4096)
    var tag = ByteArray(4096)
    var top: Int = 0
    var highWaterRef: Int = 0

    // Iterative call-frame stack (pre-allocated once per VM thread)
    val frameCls = arrayOfNulls<ParsedClassFile>(FRAME_STACK_CAP)
    val frameMethod = arrayOfNulls<ParsedMethod>(FRAME_STACK_CAP)
    val frameIr = arrayOfNulls<CompiledMethodIr>(FRAME_STACK_CAP)
    val frameBaseArr = IntArray(FRAME_STACK_CAP)
    val frameStackBaseArr = IntArray(FRAME_STACK_CAP)
    val frameEndArr = IntArray(FRAME_STACK_CAP)
    val framePcArr = IntArray(FRAME_STACK_CAP)
    val frameSpArr = IntArray(FRAME_STACK_CAP)
    val frameRetKindArr = ByteArray(FRAME_STACK_CAP)
    var frameDepth: Int = 0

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

    companion object {
        const val FRAME_STACK_CAP = 240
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
    private val subclassCache = ConcurrentHashMap<String, Boolean>()
    private val initializedClasses = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val activeThreads = Collections.synchronizedList(ArrayList<Thread>())
    private val lifecycleQueue = ConcurrentLinkedQueue<() -> Unit>()
    private val serialQueue = ConcurrentLinkedQueue<() -> Unit>()
    private val running = AtomicBoolean(true)
    private val midletExited = AtomicBoolean(false)
    private val repaintRequested = AtomicBoolean(true)
    private val hasPaintedOnce = AtomicBoolean(false)
    private val keyStateMask = AtomicInteger(0)
    private val latchedKeyStateMask = AtomicInteger(0)
    private val frameGeneration = AtomicLong(0L)

    // Event loop wakeup monitor (signaled on repaint, lifecycle, key input, stop)
    internal val eventSignal = Object()
    // Dedicated callSerially wakeup monitor so looping callSerially runnables never starve keys/repaints
    internal val serialSignal = Object()
    // Display presenter wakeup monitor (signaled immediately on new rendered frame or stop)
    private val frameSignal = Object()

    @Volatile
    private var attachedEventQueue: J2meEventQueue? = null

    fun attachEventQueue(eq: J2meEventQueue?) {
        attachedEventQueue = eq
    }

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

    internal val monitorManager = MidpMonitorManager()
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

    fun notifySerialLoop() {
        synchronized(serialSignal) {
            serialSignal.notifyAll()
        }
    }

    fun awaitEventSignal(timeoutMs: Long, hasExtraWork: () -> Boolean = { false }) {
        if (!running.get()) return
        synchronized(eventSignal) {
            if (!running.get() || repaintRequested.get() || lifecycleQueue.isNotEmpty() || hasExtraWork()) return
            try {
                eventSignal.wait(timeoutMs)
            } catch (_: InterruptedException) {
            }
        }
    }

    fun awaitSerialSignal(timeoutMs: Long) {
        if (!running.get()) return
        synchronized(serialSignal) {
            if (!running.get() || serialQueue.isNotEmpty()) return
            try {
                serialSignal.wait(timeoutMs)
            } catch (_: InterruptedException) {
            }
        }
    }

    fun currentFrameGeneration(): Long = frameGeneration.get()

    private fun publishFrameGeneration() {
        frameGeneration.incrementAndGet()
        synchronized(frameSignal) {
            frameSignal.notifyAll()
        }
    }

    /**
     * Blocks the display presenter until [frameGeneration] advances past [lastGen],
     * the VM stops, or [timeoutMs] elapses — eliminating 4ms polling jitter.
     */
    fun awaitNextFrame(lastGen: Long, timeoutMs: Long): Long {
        val current = frameGeneration.get()
        if (current != lastGen || !running.get() || timeoutMs <= 0L) return current
        synchronized(frameSignal) {
            val recheck = frameGeneration.get()
            if (recheck != lastGen || !running.get()) return recheck
            try {
                frameSignal.wait(timeoutMs)
            } catch (_: InterruptedException) {
            }
            return frameGeneration.get()
        }
    }

    fun hasPendingRepaint(): Boolean = repaintRequested.get()

    fun hasPendingLifecycleWork(): Boolean = lifecycleQueue.isNotEmpty()

    fun hasPendingSerialWork(): Boolean = serialQueue.isNotEmpty()

    fun hasPendingWork(): Boolean = repaintRequested.get() || lifecycleQueue.isNotEmpty() || serialQueue.isNotEmpty()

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

            if (attachedEventQueue != null) {
                requestRepaint()
                notifyEventLoop()
                notifySerialLoop()
            } else {
                drainLifecycleQueue()
                drainSerialQueue()
                serviceRepaintNow()
                drainLifecycleQueue()
                drainSerialQueue()
                notifyEventLoop()
            }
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
        notifySerialLoop()
        synchronized(frameSignal) { frameSignal.notifyAll() }
        monitorManager.wakeAllForShutdown()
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
        synchronized(frameSignal) { frameSignal.notifyAll() }
        monitorManager.wakeAllForShutdown()
    }

    fun requestMidletExit() {
        if (probeMode) {
            running.set(false)
            notifyEventLoop()
            synchronized(frameSignal) { frameSignal.notifyAll() }
            monitorManager.wakeAllForShutdown()
            return
        }
        haptics?.cancel()
        mediaManager.releaseAll()
        bridge.flushAllRecordStores()
        onAutoSaved?.invoke()
        running.set(false)
        notifyEventLoop()
        synchronized(frameSignal) { frameSignal.notifyAll() }
        monitorManager.wakeAllForShutdown()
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

    fun copyFrontBufferToBitmap(target: android.graphics.Bitmap) {
        synchronized(bufferLock) {
            frontBuffer.copyToBitmap(target)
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
            frontBuffer.syncPixelsFromSkia()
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
            frontBuffer.markPixelsModified()
            hasPaintedOnce.set(true)
            publishFrameGeneration()
        }
    }

    /**
     * Services pending serial runnables and repaints. Used by the dedicated MIDP Event Thread
     * in [JarMidletRuntime] and by headless [JarResolutionValidator] probes.
     */
    fun tickHost() {
        if (!running.get()) return
        drainLifecycleQueue()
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
        notifySerialLoop()
        notifyEventLoop()
    }

    fun drainLifecycleQueue() {
        var count = 0
        while (running.get() && count++ < 16) {
            val task = lifecycleQueue.poll() ?: break
            try {
                task()
            } catch (_: Throwable) {
            }
        }
    }

    fun pollAndRunNextSerialTask(): Boolean {
        val task = serialQueue.poll() ?: return false
        try {
            task()
        } catch (_: Throwable) {
        }
        return true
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

    fun serviceRepaintFromEventQueue() {
        if (repaintRequested.getAndSet(false)) {
            serviceRepaintNow()
        }
    }

    fun servicePendingRepaint() {
        val eq = attachedEventQueue
        if (eq != null) {
            eq.serviceRepaintsBarrier()
            return
        }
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
                        publishFrameGeneration()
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
                    publishFrameGeneration()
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
            publishFrameGeneration()
        }
    }

    fun flushGameCanvas(x: Int, y: Int, w: Int, h: Int) {
        if (x <= 0 && y <= 0 && w >= screenWidth && h >= screenHeight) {
            flushGameCanvas()
            return
        }
        synchronized(bufferLock) {
            if (probeMode) {
                probeRecorder?.recordPaintedFrame(gameCanvasBuffer, PROBE_SENTINEL_ARGB)
            }
            if (!hasPaintedOnce.get()) {
                frontBuffer.copyFrom(gameCanvasBuffer)
            } else {
                frontBuffer.copyRegionFrom(gameCanvasBuffer, x, y, w, h)
            }
            hasPaintedOnce.set(true)
            publishFrameGeneration()
        }
    }

    fun setCurrentDisplayable(disp: VmObject) {
        val prev = canvasObject
        canvasObject = disp
        updateSoftKeyLabelsFor(disp)
        lifecycleQueue.offer {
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

    fun dispatchKeyPressed(keyCode: Int, raw: Boolean = false) {
        try {
            updateKeyBitmask(keyCode, pressed = true)
            val disp = canvasObject ?: return

            if (isHighLevelDisplayable(disp)) {
                handleHighLevelKey(disp, keyCode)
                requestRepaint()
                return
            }

            val deviceKeyCode = if (raw) keyCode else inputProfile.translateControlKey(keyCode)

            val hasCanvasKey = resolveMethod(disp.className, "keyPressed", "(I)V") != null
            if (hasCanvasKey) {
                invokeVirtual(disp, "keyPressed", "(I)V", arrayOf(disp, deviceKeyCode), unlimitedSteps = !probeMode)
            }
            if (!raw && (keyCode == J2meKeyCode.KEY_SOFT_LEFT || keyCode == J2meKeyCode.KEY_SOFT_RIGHT)) {
                dispatchSoftKeyCommand(disp, isLeft = (keyCode == J2meKeyCode.KEY_SOFT_LEFT))
            }
            // Note: Real MIDP Canvas does NOT auto-repaint on keyPressed; forcing an out-of-cycle
            // paint() causes black flicker mid-state-transition in games like Gangstar Crime City.
        } catch (_: Throwable) {
        }
    }

    fun dispatchKeyRepeated(keyCode: Int, raw: Boolean = false) {
        try {
            val disp = canvasObject ?: return
            if (!isHighLevelDisplayable(disp)) {
                val deviceKeyCode = if (raw) keyCode else inputProfile.translateControlKey(keyCode)
                if (resolveMethod(disp.className, "keyRepeated", "(I)V") != null) {
                    invokeVirtual(disp, "keyRepeated", "(I)V", arrayOf(disp, deviceKeyCode), unlimitedSteps = !probeMode)
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun dispatchKeyReleased(keyCode: Int, raw: Boolean = false) {
        try {
            updateKeyBitmask(keyCode, pressed = false)
            val disp = canvasObject ?: return
            if (!isHighLevelDisplayable(disp)) {
                val deviceKeyCode = if (raw) keyCode else inputProfile.translateControlKey(keyCode)
                invokeVirtual(disp, "keyReleased", "(I)V", arrayOf(disp, deviceKeyCode), unlimitedSteps = !probeMode)
            }
        } catch (_: Throwable) {
        }
    }

    fun getGameCanvasKeyStates(): Int = keyStateMask.get() or latchedKeyStateMask.getAndSet(0)

    fun updateKeyBitmaskImmediate(keyCode: Int, pressed: Boolean) {
        updateKeyBitmask(keyCode, pressed)
    }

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
        if (pressed) {
            while (true) {
                val prev = latchedKeyStateMask.get()
                if (latchedKeyStateMask.compareAndSet(prev, prev or bit)) break
            }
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
        if (disp.className == "javax/microedition/lcdui/TextBox") {
            val curText = (disp.getField("__alertText") as? String) ?: ""
            val maxSize = ((disp.getField("__maxSize") as? Int) ?: 128).coerceAtLeast(1)
            when {
                keyCode == -8 || keyCode == 8 -> {
                    if (curText.isNotEmpty()) {
                        disp.setField("__alertText", curText.dropLast(1))
                    }
                    return
                }
                keyCode in 32..126 -> {
                    if (curText.length < maxSize) {
                        disp.setField("__alertText", curText + keyCode.toChar())
                    }
                    return
                }
            }
        }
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
            owner == "javax/microedition/lcdui/AlertType" -> StaticFieldCell(VmTypeKind.REF).apply {
                refVal = VmObject("javax/microedition/lcdui/AlertType").apply { setField("__name", name) }
            }
            owner == "java/lang/Integer" && name == "MAX_VALUE" -> StaticFieldCell(VmTypeKind.INT).apply { primVal = Int.MAX_VALUE.toLong() }
            owner == "java/lang/Integer" && name == "MIN_VALUE" -> StaticFieldCell(VmTypeKind.INT).apply { primVal = Int.MIN_VALUE.toLong() }
            owner == "java/lang/Long" && name == "MAX_VALUE" -> StaticFieldCell(VmTypeKind.LONG).apply { primVal = Long.MAX_VALUE }
            owner == "java/lang/Long" && name == "MIN_VALUE" -> StaticFieldCell(VmTypeKind.LONG).apply { primVal = Long.MIN_VALUE }
            owner == "java/lang/Short" && name == "MAX_VALUE" -> StaticFieldCell(VmTypeKind.INT).apply { primVal = Short.MAX_VALUE.toLong() }
            owner == "java/lang/Short" && name == "MIN_VALUE" -> StaticFieldCell(VmTypeKind.INT).apply { primVal = Short.MIN_VALUE.toLong() }
            owner == "java/lang/Byte" && name == "MAX_VALUE" -> StaticFieldCell(VmTypeKind.INT).apply { primVal = Byte.MAX_VALUE.toLong() }
            owner == "java/lang/Byte" && name == "MIN_VALUE" -> StaticFieldCell(VmTypeKind.INT).apply { primVal = Byte.MIN_VALUE.toLong() }
            owner == "java/lang/Float" && name == "NaN" -> StaticFieldCell(VmTypeKind.FLOAT).apply { primVal = java.lang.Float.floatToRawIntBits(Float.NaN).toLong() }
            owner == "java/lang/Float" && name == "POSITIVE_INFINITY" -> StaticFieldCell(VmTypeKind.FLOAT).apply { primVal = java.lang.Float.floatToRawIntBits(Float.POSITIVE_INFINITY).toLong() }
            owner == "java/lang/Float" && name == "NEGATIVE_INFINITY" -> StaticFieldCell(VmTypeKind.FLOAT).apply { primVal = java.lang.Float.floatToRawIntBits(Float.NEGATIVE_INFINITY).toLong() }
            owner == "java/lang/Double" && name == "NaN" -> StaticFieldCell(VmTypeKind.DOUBLE).apply { primVal = java.lang.Double.doubleToRawLongBits(Double.NaN) }
            owner == "java/lang/Double" && name == "POSITIVE_INFINITY" -> StaticFieldCell(VmTypeKind.DOUBLE).apply { primVal = java.lang.Double.doubleToRawLongBits(Double.POSITIVE_INFINITY) }
            owner == "java/lang/Double" && name == "NEGATIVE_INFINITY" -> StaticFieldCell(VmTypeKind.DOUBLE).apply { primVal = java.lang.Double.doubleToRawLongBits(Double.NEGATIVE_INFINITY) }
            owner == "java/lang/Math" && name == "PI" -> StaticFieldCell(VmTypeKind.DOUBLE).apply { primVal = java.lang.Double.doubleToRawLongBits(Math.PI) }
            owner == "java/lang/Math" && name == "E" -> StaticFieldCell(VmTypeKind.DOUBLE).apply { primVal = java.lang.Double.doubleToRawLongBits(Math.E) }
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
        if (className === targetName || className == targetName || targetName == "java/lang/Object") return true
        val cacheKey = "$className>$targetName"
        subclassCache[cacheKey]?.let { return it }
        val queue = ArrayDeque<String>(4)
        queue.addLast(className)
        var guard = 0
        var matched = false
        while (queue.isNotEmpty() && guard++ < 32) {
            val cur = queue.removeFirst()
            if (cur == targetName) {
                matched = true
                break
            }
            val cls = classes[cur]
            if (cls != null) {
                if (targetName in cls.interfaces) {
                    matched = true
                    break
                }
                for (iface in cls.interfaces) queue.addLast(iface)
                cls.superClassName?.let { queue.addLast(it) }
            } else {
                for (parent in builtInParents(cur)) {
                    if (parent == targetName) {
                        matched = true
                        break
                    }
                    queue.addLast(parent)
                }
                if (matched) break
            }
        }
        subclassCache[cacheKey] = matched
        return matched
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

    private val toStringDepth = ThreadLocal.withInitial { 0 }

    internal fun invokeObjectToString(receiver: VmObject): String? {
        val resolved = resolveMethod(receiver.className, "toString", "()Ljava/lang/String;") ?: return null
        val d = toStringDepth.get() ?: 0
        if (d >= 4) return null
        toStringDepth.set(d + 1)
        return try {
            val res = executeMethod(resolved.first, resolved.second, arrayOf(receiver), depth = d + 1, unlimitedSteps = false)
            when (res) {
                is String -> res
                is VmObject -> res.getField("__str") as? String
                else -> null
            }
        } catch (_: Throwable) {
            null
        } finally {
            toStringDepth.set(d)
        }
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

    private fun resolveReadyStaticCellForCompile(m: ResolvedMember, sameClass: Boolean): StaticFieldCell? {
        val owner = m.owner
        val ownerReady = m.ownerInitialized || initializedClasses.contains(owner) || !classes.containsKey(owner)
        if (!ownerReady) return null
        m.cachedStaticCell?.let { return it }
        if (!classes.containsKey(owner)) {
            return resolveStaticCell(m)
        }
        val key = m.cachedFieldKeyResolved ?: resolveFieldKey(owner, m.name, m.descriptor).also {
            m.cachedFieldKeyResolved = it
        }
        val declOwner = key.substringBefore('.')
        if (declOwner != owner && classes.containsKey(declOwner) && !initializedClasses.contains(declOwner)) {
            return null
        }
        val cell = staticCells.computeIfAbsent(key) { StaticFieldCell(m.fieldKind) }
        m.cachedStaticCell = cell
        return cell
    }

    private fun compileMethodIr(cls: ParsedClassFile, method: ParsedMethod): CompiledMethodIr? {
        method.compiledIr?.let { return it }
        return BytecodeIrCompiler.compile(
            cls = cls,
            method = method,
            resolveFieldSlot = { m -> m.cachedFieldSlot ?: resolveInstanceFieldSlot(m) },
            resolveReadyStaticCell = { m, sameClass -> resolveReadyStaticCellForCompile(m, sameClass) },
            allowFastNative = !probeMode
        )?.also { method.compiledIr = it }
    }

    private fun execLeafMethod(
        targetIr: CompiledMethodIr,
        prim: LongArray,
        ref: Array<Any?>,
        tag: ByteArray,
        argsStart: Int,
        callerHasCat2: Boolean
    ): Int = when (targetIr.leafKind) {
        LeafKind.EMPTY_VOID -> argsStart
        LeafKind.CONST_INT -> {
            prim[argsStart] = targetIr.leafIntA.toLong()
            if (callerHasCat2) tag[argsStart] = VmTypeKind.INT
            argsStart + 1
        }
        LeafKind.GET_THIS_PRIM -> {
            val target = ref[argsStart] as? VmObject
            val fi = targetIr.leafIntA
            prim[argsStart] = if (target != null && fi < target.primFields.size) target.primFields[fi] else 0L
            if (callerHasCat2) tag[argsStart] = targetIr.leafIntB.toByte()
            argsStart + 1
        }
        LeafKind.GET_THIS_REF -> {
            val target = ref[argsStart] as? VmObject
            val fi = targetIr.leafIntA
            ref[argsStart] = if (target != null && fi < target.refFields.size) target.refFields[fi] else null
            if (callerHasCat2) tag[argsStart] = VmTypeKind.REF
            argsStart + 1
        }
        LeafKind.PUT_THIS_PRIM -> {
            val target = ref[argsStart] as? VmObject
            val fi = targetIr.leafIntA
            if (target != null && fi < target.primFields.size) {
                val raw = prim[argsStart + 1]
                val storage = targetIr.leafIntB.toByte()
                target.primFields[fi] = if (storage != VmFieldStorage.OTHER) truncateFieldValue(raw, storage) else raw
            }
            argsStart
        }
        LeafKind.GET_STATIC_PRIM -> {
            val cell = targetIr.leafObj as StaticFieldCell
            prim[argsStart] = cell.primVal
            if (callerHasCat2) tag[argsStart] = cell.kind
            argsStart + 1
        }
        LeafKind.GET_STATIC_REF -> {
            val cell = targetIr.leafObj as StaticFieldCell
            ref[argsStart] = cell.refVal
            if (callerHasCat2) tag[argsStart] = VmTypeKind.REF
            argsStart + 1
        }
        else -> argsStart
    }

    /**
     * Core zero-boxing bytecode execution loop operating directly on [ThreadEvalSlab] with an
     * iterative call-frame stack for non-synchronized bytecode calls and trivial leaf inlining.
     * Caller must have populated arguments into [frameBase .. frameBase + paramSlots - 1].
     * Writes return value to [slab.retPrim]/[slab.retRef]/[slab.retTag].
     */
    private fun executeMethodSlab(
        cls: ParsedClassFile,
        method: ParsedMethod,
        slab: ThreadEvalSlab,
        frameBaseIn: Int,
        localsLen: Int,
        stackLen: Int,
        depth: Int,
        unlimitedSteps: Boolean
    ) {
        if (depth > MAX_CALL_DEPTH || !running.get()) {
            slab.retPrim = 0L
            slab.retRef = null
            slab.retTag = method.returnKind
            return
        }
        val initialIr = method.compiledIr ?: compileMethodIr(cls, method)
        if (initialIr == null) {
            slab.retPrim = 0L
            slab.retRef = null
            slab.retTag = method.returnKind
            return
        }

        val entryFrameDepth = slab.frameDepth
        val prevTop = slab.top

        var curCls = cls
        var curMethod = method
        var curIr = initialIr
        var frameBase = frameBaseIn
        var stackBase = frameBaseIn + localsLen
        var frameEnd = stackBase + stackLen
        slab.top = frameEnd
        if (frameEnd > slab.highWaterRef) slab.highWaterRef = frameEnd

        var prim = slab.prim
        var ref = slab.ref
        var tag = slab.tag
        var sp = stackBase

        // Iterative call-frame stack local handles
        val fCls = slab.frameCls
        val fMethod = slab.frameMethod
        val fIr = slab.frameIr
        val fBase = slab.frameBaseArr
        val fStackBase = slab.frameStackBaseArr
        val fEnd = slab.frameEndArr
        val fPc = slab.framePcArr
        val fSp = slab.frameSpArr
        val fRetKind = slab.frameRetKindArr

        var ops = curIr.ops
        var argA = curIr.argA
        var argB = curIr.argB
        var argC = curIr.argC
        var objs = curIr.objs
        var longConsts = curIr.longConsts
        var exStartIp = curIr.exStartIp
        var exEndIp = curIr.exEndIp
        var exHandlerIp = curIr.exHandlerIp
        var exCatchType = curIr.exCatchType
        var exCount = exStartIp.size
        var hasExHandlers = exCount > 0
        var hasCat2 = curIr.hasCat2StackOps

        var pc = 0
        var backedges = 0
        val boundedSteps = probeMode || !unlimitedSteps
        val maxBackedges = if (probeMode) 400_000 else 10_000_000

        // Real ACC_SYNCHRONIZED method monitor & lazy frame-local monitorenter stack
        val methodMonitor: VmMonitor? = if (method.isSynchronized) {
            if (method.isStatic) {
                monitorManager.classMonitorFor(cls.thisClassName).also { it.lock.lock() }
            } else {
                monitorManager.enter(ref[frameBaseIn])
            }
        } else null
        var enteredMonitors: ArrayList<VmMonitor>? = null

        try {
            while (true) {
                try {
                    while (true) {
                        val op = ops[pc].toInt() and 0xFF
                        when (op) {
                        // Compile-time specialized direct-slot field, static & fast-native opcodes (hottest!)
                        IrOp.Q_ALOAD0_GETFIELD_PRIM -> {
                            val target = ref[frameBase] as? VmObject
                            if (target != null) {
                                val fi = argA[pc]
                                prim[sp] = if (fi < target.primFields.size) target.primFields[fi] else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            if (hasCat2) tag[sp] = argB[pc].toByte()
                            sp++; pc++
                        }
                        IrOp.Q_ALOAD0_GETFIELD_REF -> {
                            val target = ref[frameBase] as? VmObject
                            if (target != null) {
                                val fi = argA[pc]
                                ref[sp] = if (fi < target.refFields.size) target.refFields[fi] else null
                            } else if (hasExHandlers) throw npe() else ref[sp] = null
                            if (hasCat2) tag[sp] = VmTypeKind.REF
                            sp++; pc++
                        }
                        IrOp.Q_GETFIELD_PRIM -> {
                            val target = ref[--sp] as? VmObject
                            if (target != null) {
                                val fi = argA[pc]
                                prim[sp] = if (fi < target.primFields.size) target.primFields[fi] else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            if (hasCat2) tag[sp] = argB[pc].toByte()
                            sp++; pc++
                        }
                        IrOp.Q_GETFIELD_REF -> {
                            val target = ref[--sp] as? VmObject
                            if (target != null) {
                                val fi = argA[pc]
                                ref[sp] = if (fi < target.refFields.size) target.refFields[fi] else null
                            } else if (hasExHandlers) throw npe() else ref[sp] = null
                            if (hasCat2) tag[sp] = VmTypeKind.REF
                            sp++; pc++
                        }
                        IrOp.Q_PUTFIELD_PRIM -> {
                            val raw = prim[--sp]
                            val target = ref[--sp] as? VmObject
                            if (target != null) {
                                val fi = argA[pc]
                                if (fi < target.primFields.size) {
                                    val st = argB[pc]
                                    target.primFields[fi] = if (st != 0) truncateFieldValue(raw, st.toByte()) else raw
                                }
                            } else if (hasExHandlers) throw npe()
                            pc++
                        }
                        IrOp.Q_PUTFIELD_REF -> {
                            val v = ref[--sp]
                            val target = ref[--sp] as? VmObject
                            if (target != null) {
                                val fi = argA[pc]
                                if (fi < target.refFields.size) target.refFields[fi] = v
                            } else if (hasExHandlers) throw npe()
                            pc++
                        }
                        IrOp.Q_ALOAD0_ILOAD_PUTFIELD -> {
                            val target = ref[frameBase] as? VmObject
                            if (target != null) {
                                val fi = argB[pc]
                                if (fi < target.primFields.size) {
                                    val raw = prim[frameBase + argA[pc]]
                                    val st = argC[pc]
                                    target.primFields[fi] = if (st != 0) truncateFieldValue(raw, st.toByte()) else raw
                                }
                            } else if (hasExHandlers) throw npe()
                            pc++
                        }
                        IrOp.Q_GETSTATIC_PRIM -> {
                            val cell = objs[pc] as StaticFieldCell
                            prim[sp] = cell.primVal
                            if (hasCat2) tag[sp] = argA[pc].toByte()
                            sp++; pc++
                        }
                        IrOp.Q_GETSTATIC_REF -> {
                            val cell = objs[pc] as StaticFieldCell
                            ref[sp] = cell.refVal
                            if (hasCat2) tag[sp] = VmTypeKind.REF
                            sp++; pc++
                        }
                        IrOp.Q_PUTSTATIC_PRIM -> {
                            val cell = objs[pc] as StaticFieldCell
                            val raw = prim[--sp]
                            val st = argA[pc]
                            cell.primVal = if (st != 0) truncateFieldValue(raw, st.toByte()) else raw
                            pc++
                        }
                        IrOp.Q_PUTSTATIC_REF -> {
                            val cell = objs[pc] as StaticFieldCell
                            cell.refVal = ref[--sp]
                            pc++
                        }
                        IrOp.Q_INVOKE_FAST_NATIVE -> {
                            val argsStart = sp - argB[pc]
                            if (tryInvokeFastNative(argA[pc], prim, ref, tag, argsStart, argsStart)) {
                                sp = argsStart + (argC[pc] and 1)
                            } else {
                                val m = objs[pc] as? ResolvedMember
                                if (m != null) {
                                    sp = execInvoke(argC[pc] ushr 8, m, slab, sp, frameEnd, depth + (slab.frameDepth - entryFrameDepth), unlimitedSteps, hasExHandlers)
                                    prim = slab.prim; ref = slab.ref; tag = slab.tag
                                }
                            }
                            pc++
                        }
                        IrOp.Q_ALOAD0_GETFIELD_IF_ZERO -> {
                            val target = ref[frameBase] as? VmObject
                            if (target == null && hasExHandlers) throw npe()
                            val packed = argA[pc]
                            val fi = packed and 0xFFFF
                            val v = if (target != null && fi < target.primFields.size) target.primFields[fi].toInt() else 0
                            val cond = when (packed ushr 16) {
                                IrOp.CMP_EQ -> v == 0
                                IrOp.CMP_NE -> v != 0
                                IrOp.CMP_LT -> v < 0
                                IrOp.CMP_GE -> v >= 0
                                IrOp.CMP_GT -> v > 0
                                else -> v <= 0
                            }
                            if (cond) {
                                val t = argC[pc]
                                if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break
                                pc = t
                            } else pc++
                        }
                        IrOp.Q_GETSTATIC_IF_ZERO -> {
                            val v = (objs[pc] as StaticFieldCell).primVal.toInt()
                            val cond = when (argA[pc]) {
                                IrOp.CMP_EQ -> v == 0
                                IrOp.CMP_NE -> v != 0
                                IrOp.CMP_LT -> v < 0
                                IrOp.CMP_GE -> v >= 0
                                IrOp.CMP_GT -> v > 0
                                else -> v <= 0
                            }
                            if (cond) {
                                val t = argC[pc]
                                if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break
                                pc = t
                            } else pc++
                        }
                        IrOp.Q_ALOAD0_GETFIELD_ILOAD_IALOAD -> {
                            val target = ref[frameBase] as? VmObject
                            val fi = argA[pc]
                            val arr = if (target != null && fi < target.refFields.size) target.refFields[fi] as? IntArray else null
                            val idx = prim[frameBase + argB[pc]].toInt()
                            if (arr != null) {
                                prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].toLong() else if (hasExHandlers) throw arrayOob() else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            if (hasCat2) tag[sp] = VmTypeKind.INT
                            sp++; pc++
                        }
                        IrOp.Q_ALOAD0_GETFIELD_ILOAD_BALOAD -> {
                            val target = ref[frameBase] as? VmObject
                            val fi = argA[pc]
                            val rawArr = if (target != null && fi < target.refFields.size) target.refFields[fi] else null
                            val idx = prim[frameBase + argB[pc]].toInt()
                            when (rawArr) {
                                is ByteArray -> prim[sp] = if (idx >= 0 && idx < rawArr.size) rawArr[idx].toInt().toLong() else if (hasExHandlers) throw arrayOob() else 0L
                                is BooleanArray -> prim[sp] = if (idx >= 0 && idx < rawArr.size) (if (rawArr[idx]) 1L else 0L) else if (hasExHandlers) throw arrayOob() else 0L
                                null -> if (hasExHandlers) throw npe() else prim[sp] = 0L
                                else -> prim[sp] = 0L
                            }
                            if (hasCat2) tag[sp] = VmTypeKind.INT
                            sp++; pc++
                        }
                        IrOp.Q_ALOAD0_GETFIELD_ILOAD_BALOAD_U8 -> {
                            val target = ref[frameBase] as? VmObject
                            val fi = argA[pc]
                            val rawArr = if (target != null && fi < target.refFields.size) target.refFields[fi] else null
                            val idx = prim[frameBase + argB[pc]].toInt()
                            when (rawArr) {
                                is ByteArray -> prim[sp] = if (idx >= 0 && idx < rawArr.size) (rawArr[idx].toInt() and 0xFF).toLong() else if (hasExHandlers) throw arrayOob() else 0L
                                is BooleanArray -> prim[sp] = if (idx >= 0 && idx < rawArr.size) (if (rawArr[idx]) 1L else 0L) else if (hasExHandlers) throw arrayOob() else 0L
                                null -> if (hasExHandlers) throw npe() else prim[sp] = 0L
                                else -> prim[sp] = 0L
                            }
                            if (hasCat2) tag[sp] = VmTypeKind.INT
                            sp++; pc++
                        }
                        IrOp.Q_ALOAD0_GETFIELD_ILOAD_SALOAD -> {
                            val target = ref[frameBase] as? VmObject
                            val fi = argA[pc]
                            val arr = if (target != null && fi < target.refFields.size) target.refFields[fi] as? ShortArray else null
                            val idx = prim[frameBase + argB[pc]].toInt()
                            if (arr != null) {
                                prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].toInt().toLong() else if (hasExHandlers) throw arrayOob() else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            if (hasCat2) tag[sp] = VmTypeKind.INT
                            sp++; pc++
                        }
                        IrOp.Q_GETSTATIC_ILOAD_IALOAD -> {
                            val arr = (objs[pc] as StaticFieldCell).refVal as? IntArray
                            val idx = prim[frameBase + argB[pc]].toInt()
                            if (arr != null) {
                                prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].toLong() else if (hasExHandlers) throw arrayOob() else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            if (hasCat2) tag[sp] = VmTypeKind.INT
                            sp++; pc++
                        }
                        IrOp.Q_GETSTATIC_ILOAD_BALOAD -> {
                            val idx = prim[frameBase + argB[pc]].toInt()
                            when (val arr = (objs[pc] as StaticFieldCell).refVal) {
                                is ByteArray -> prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].toInt().toLong() else if (hasExHandlers) throw arrayOob() else 0L
                                is BooleanArray -> prim[sp] = if (idx >= 0 && idx < arr.size) (if (arr[idx]) 1L else 0L) else if (hasExHandlers) throw arrayOob() else 0L
                                null -> if (hasExHandlers) throw npe() else prim[sp] = 0L
                                else -> prim[sp] = 0L
                            }
                            if (hasCat2) tag[sp] = VmTypeKind.INT
                            sp++; pc++
                        }
                        IrOp.Q_GETSTATIC_ILOAD_BALOAD_U8 -> {
                            val idx = prim[frameBase + argB[pc]].toInt()
                            when (val arr = (objs[pc] as StaticFieldCell).refVal) {
                                is ByteArray -> prim[sp] = if (idx >= 0 && idx < arr.size) (arr[idx].toInt() and 0xFF).toLong() else if (hasExHandlers) throw arrayOob() else 0L
                                is BooleanArray -> prim[sp] = if (idx >= 0 && idx < arr.size) (if (arr[idx]) 1L else 0L) else if (hasExHandlers) throw arrayOob() else 0L
                                null -> if (hasExHandlers) throw npe() else prim[sp] = 0L
                                else -> prim[sp] = 0L
                            }
                            if (hasCat2) tag[sp] = VmTypeKind.INT
                            sp++; pc++
                        }
                        IrOp.Q_GETSTATIC_ILOAD_SALOAD -> {
                            val arr = (objs[pc] as StaticFieldCell).refVal as? ShortArray
                            val idx = prim[frameBase + argB[pc]].toInt()
                            if (arr != null) {
                                prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].toInt().toLong() else if (hasExHandlers) throw arrayOob() else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            if (hasCat2) tag[sp] = VmTypeKind.INT
                            sp++; pc++
                        }
                        IrOp.Q_GETSTATIC_ILOAD_AALOAD -> {
                            val arr = (objs[pc] as StaticFieldCell).refVal as? Array<*>
                            val idx = prim[frameBase + argB[pc]].toInt()
                            if (arr != null) {
                                ref[sp] = if (idx >= 0 && idx < arr.size) arr[idx] else if (hasExHandlers) throw arrayOob() else null
                            } else if (hasExHandlers) throw npe() else ref[sp] = null
                            if (hasCat2) tag[sp] = VmTypeKind.REF
                            sp++; pc++
                        }

                        // Fused superinstructions (hot Gameloft / J2ME inner loops)
                        IrOp.PUSH_INT -> { prim[sp] = argA[pc].toLong(); if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        IrOp.PUSH_FLOAT -> { prim[sp] = argA[pc].toLong(); if (hasCat2) tag[sp] = VmTypeKind.FLOAT; sp++; pc++ }
                        IrOp.PUSH_REF -> { ref[sp] = objs[pc]; if (hasCat2) tag[sp] = VmTypeKind.REF; sp++; pc++ }
                        IrOp.PUSH_LONG -> { prim[sp] = longConsts[argA[pc]]; if (hasCat2) tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        IrOp.PUSH_DOUBLE -> { prim[sp] = longConsts[argA[pc]]; if (hasCat2) tag[sp] = VmTypeKind.DOUBLE; sp++; pc++ }
                        IrOp.ALOAD_ILOAD_BALOAD_U8 -> {
                            val idx = prim[frameBase + argB[pc]].toInt()
                            when (val arr = ref[frameBase + argA[pc]]) {
                                is ByteArray -> prim[sp] = if (idx >= 0 && idx < arr.size) (arr[idx].toInt() and 0xFF).toLong() else if (hasExHandlers) throw arrayOob() else 0L
                                is BooleanArray -> prim[sp] = if (idx >= 0 && idx < arr.size) (if (arr[idx]) 1L else 0L) else if (hasExHandlers) throw arrayOob() else 0L
                                null -> if (hasExHandlers) throw npe() else prim[sp] = 0L
                                else -> prim[sp] = 0L
                            }
                            if (hasCat2) tag[sp] = VmTypeKind.INT
                            sp++; pc++
                        }
                        IrOp.BALOAD_U8 -> {
                            val idx = prim[--sp].toInt()
                            when (val arr = ref[--sp]) {
                                is ByteArray -> prim[sp] = if (idx >= 0 && idx < arr.size) (arr[idx].toInt() and 0xFF).toLong() else if (hasExHandlers) throw arrayOob() else 0L
                                is BooleanArray -> prim[sp] = if (idx >= 0 && idx < arr.size) (if (arr[idx]) 1L else 0L) else if (hasExHandlers) throw arrayOob() else 0L
                                null -> if (hasExHandlers) throw npe() else prim[sp] = 0L
                                else -> prim[sp] = 0L
                            }
                            if (hasCat2) tag[sp] = VmTypeKind.INT
                            sp++; pc++
                        }
                        IrOp.ILOAD_CONST_ISHR -> {
                            prim[sp] = (prim[frameBase + argA[pc]].toInt() shr (argB[pc] and 0x1F)).toLong()
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.ILOAD_CONST_ISHL -> {
                            prim[sp] = (prim[frameBase + argA[pc]].toInt() shl (argB[pc] and 0x1F)).toLong()
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.ILOAD_CONST_IAND -> {
                            prim[sp] = (prim[frameBase + argA[pc]].toInt() and argB[pc]).toLong()
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.ILOAD_ILOAD_ISUB -> {
                            prim[sp] = (prim[frameBase + argA[pc]].toInt() - prim[frameBase + argB[pc]].toInt()).toLong()
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.ILOAD_ILOAD_IMUL -> {
                            prim[sp] = (prim[frameBase + argA[pc]].toInt() * prim[frameBase + argB[pc]].toInt()).toLong()
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.ALOAD_ILOAD_ILOAD_IASTORE -> {
                            val arr = ref[frameBase + argA[pc]] as? IntArray
                            val idx = prim[frameBase + argB[pc]].toInt()
                            val v = prim[frameBase + argC[pc]].toInt()
                            if (arr != null) { if (idx >= 0 && idx < arr.size) arr[idx] = v else if (hasExHandlers) throw arrayOob() }
                            else if (hasExHandlers) throw npe()
                            pc++
                        }
                        IrOp.ALOAD_ILOAD_ILOAD_SASTORE -> {
                            val arr = ref[frameBase + argA[pc]] as? ShortArray
                            val idx = prim[frameBase + argB[pc]].toInt()
                            val v = prim[frameBase + argC[pc]].toShort()
                            if (arr != null) { if (idx >= 0 && idx < arr.size) arr[idx] = v else if (hasExHandlers) throw arrayOob() }
                            else if (hasExHandlers) throw npe()
                            pc++
                        }
                        IrOp.ALOAD_ILOAD_ILOAD_BASTORE -> {
                            val idx = prim[frameBase + argB[pc]].toInt()
                            val v = prim[frameBase + argC[pc]].toInt()
                            when (val arr = ref[frameBase + argA[pc]]) {
                                is ByteArray -> if (idx >= 0 && idx < arr.size) arr[idx] = v.toByte() else if (hasExHandlers) throw arrayOob()
                                is BooleanArray -> if (idx >= 0 && idx < arr.size) arr[idx] = (v and 1) != 0 else if (hasExHandlers) throw arrayOob()
                                null -> if (hasExHandlers) throw npe()
                            }
                            pc++
                        }
                        IrOp.ALOAD0_GETFIELD -> {
                            val m = objs[pc] as? ResolvedMember
                            val target = ref[frameBase] as? VmObject
                            if (m != null && target != null) {
                                val slot = m.cachedFieldSlot ?: resolveInstanceFieldSlot(m)
                                if (slot != null) {
                                    if (slot.isPrimitive) {
                                        prim[sp] = if (slot.index < target.primFields.size) target.primFields[slot.index] else 0L
                                    } else {
                                        ref[sp] = if (slot.index < target.refFields.size) target.refFields[slot.index] else null
                                    }
                                    if (hasCat2) tag[sp] = m.fieldKind
                                } else {
                                    execSlowGetField(m, target, prim, ref, tag, sp)
                                }
                                sp++
                            } else if (m != null && hasExHandlers) {
                                throw npe()
                            } else {
                                prim[sp] = 0L; ref[sp] = null; if (hasCat2) tag[sp] = m?.fieldKind ?: VmTypeKind.REF; sp++
                            }
                            pc++
                        }
                        IrOp.ALOAD0_GETFIELD_ILOAD_IALOAD -> {
                            val m = objs[pc] as? ResolvedMember
                            val target = ref[frameBase] as? VmObject
                            val idx = prim[frameBase + argB[pc]].toInt()
                            val arr = if (m != null && target != null) {
                                val slot = m.cachedFieldSlot ?: resolveInstanceFieldSlot(m)
                                (if (slot != null && !slot.isPrimitive && slot.index < target.refFields.size) {
                                    target.refFields[slot.index]
                                } else {
                                    execSlowGetFieldRef(m, target)
                                }) as? IntArray
                            } else null
                            if (arr != null) {
                                prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].toLong() else if (hasExHandlers) throw arrayOob() else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.ALOAD0_GETFIELD_ILOAD_BALOAD -> {
                            val m = objs[pc] as? ResolvedMember
                            val target = ref[frameBase] as? VmObject
                            val idx = prim[frameBase + argB[pc]].toInt()
                            val rawArr = if (m != null && target != null) {
                                val slot = m.cachedFieldSlot ?: resolveInstanceFieldSlot(m)
                                if (slot != null && !slot.isPrimitive && slot.index < target.refFields.size) {
                                    target.refFields[slot.index]
                                } else {
                                    execSlowGetFieldRef(m, target)
                                }
                            } else null
                            when (rawArr) {
                                is ByteArray -> prim[sp] = if (idx >= 0 && idx < rawArr.size) rawArr[idx].toInt().toLong() else if (hasExHandlers) throw arrayOob() else 0L
                                is BooleanArray -> prim[sp] = if (idx >= 0 && idx < rawArr.size) (if (rawArr[idx]) 1L else 0L) else if (hasExHandlers) throw arrayOob() else 0L
                                null -> if (hasExHandlers) throw npe() else prim[sp] = 0L
                                else -> prim[sp] = 0L
                            }
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.ALOAD0_GETFIELD_ILOAD_BALOAD_U8 -> {
                            val m = objs[pc] as? ResolvedMember
                            val target = ref[frameBase] as? VmObject
                            val idx = prim[frameBase + argB[pc]].toInt()
                            val rawArr = if (m != null && target != null) {
                                val slot = m.cachedFieldSlot ?: resolveInstanceFieldSlot(m)
                                if (slot != null && !slot.isPrimitive && slot.index < target.refFields.size) {
                                    target.refFields[slot.index]
                                } else {
                                    execSlowGetFieldRef(m, target)
                                }
                            } else null
                            when (rawArr) {
                                is ByteArray -> prim[sp] = if (idx >= 0 && idx < rawArr.size) (rawArr[idx].toInt() and 0xFF).toLong() else if (hasExHandlers) throw arrayOob() else 0L
                                is BooleanArray -> prim[sp] = if (idx >= 0 && idx < rawArr.size) (if (rawArr[idx]) 1L else 0L) else if (hasExHandlers) throw arrayOob() else 0L
                                null -> if (hasExHandlers) throw npe() else prim[sp] = 0L
                                else -> prim[sp] = 0L
                            }
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.ALOAD0_GETFIELD_ILOAD_SALOAD -> {
                            val m = objs[pc] as? ResolvedMember
                            val target = ref[frameBase] as? VmObject
                            val idx = prim[frameBase + argB[pc]].toInt()
                            val arr = if (m != null && target != null) {
                                val slot = m.cachedFieldSlot ?: resolveInstanceFieldSlot(m)
                                (if (slot != null && !slot.isPrimitive && slot.index < target.refFields.size) {
                                    target.refFields[slot.index]
                                } else {
                                    execSlowGetFieldRef(m, target)
                                }) as? ShortArray
                            } else null
                            if (arr != null) {
                                prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].toInt().toLong() else if (hasExHandlers) throw arrayOob() else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.ALOAD_ILOAD_IALOAD -> {
                            val arr = ref[frameBase + argA[pc]] as? IntArray
                            val idx = prim[frameBase + argB[pc]].toInt()
                            if (arr != null) {
                                prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].toLong() else if (hasExHandlers) throw arrayOob() else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.ALOAD_ILOAD_BALOAD -> {
                            val idx = prim[frameBase + argB[pc]].toInt()
                            when (val arr = ref[frameBase + argA[pc]]) {
                                is ByteArray -> prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].toInt().toLong() else if (hasExHandlers) throw arrayOob() else 0L
                                is BooleanArray -> prim[sp] = if (idx >= 0 && idx < arr.size) (if (arr[idx]) 1L else 0L) else if (hasExHandlers) throw arrayOob() else 0L
                                null -> if (hasExHandlers) throw npe() else prim[sp] = 0L
                                else -> prim[sp] = 0L
                            }
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.ALOAD_ILOAD_SALOAD -> {
                            val arr = ref[frameBase + argA[pc]] as? ShortArray
                            val idx = prim[frameBase + argB[pc]].toInt()
                            if (arr != null) {
                                prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].toInt().toLong() else if (hasExHandlers) throw arrayOob() else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.ALOAD_ILOAD_AALOAD -> {
                            val arr = ref[frameBase + argA[pc]] as? Array<*>
                            val idx = prim[frameBase + argB[pc]].toInt()
                            if (arr != null) {
                                ref[sp] = if (idx >= 0 && idx < arr.size) arr[idx] else if (hasExHandlers) throw arrayOob() else null
                            } else if (hasExHandlers) throw npe() else ref[sp] = null
                            if (hasCat2) tag[sp] = VmTypeKind.REF; sp++; pc++
                        }
                        IrOp.GETSTATIC_ILOAD_IALOAD -> {
                            val m = objs[pc] as? ResolvedMember
                            if (m != null) {
                                val cell = getInitializedStaticCell(m, slab)
                                prim = slab.prim; ref = slab.ref; tag = slab.tag
                                val idx = prim[frameBase + argB[pc]].toInt()
                                val arr = cell.refVal as? IntArray
                                if (arr != null) {
                                    prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].toLong() else if (hasExHandlers) throw arrayOob() else 0L
                                } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            } else prim[sp] = 0L
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.GETSTATIC_ILOAD_BALOAD -> {
                            val m = objs[pc] as? ResolvedMember
                            if (m != null) {
                                val cell = getInitializedStaticCell(m, slab)
                                prim = slab.prim; ref = slab.ref; tag = slab.tag
                                val idx = prim[frameBase + argB[pc]].toInt()
                                when (val arr = cell.refVal) {
                                    is ByteArray -> prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].toInt().toLong() else if (hasExHandlers) throw arrayOob() else 0L
                                    is BooleanArray -> prim[sp] = if (idx >= 0 && idx < arr.size) (if (arr[idx]) 1L else 0L) else if (hasExHandlers) throw arrayOob() else 0L
                                    null -> if (hasExHandlers) throw npe() else prim[sp] = 0L
                                    else -> prim[sp] = 0L
                                }
                            } else prim[sp] = 0L
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.GETSTATIC_ILOAD_BALOAD_U8 -> {
                            val m = objs[pc] as? ResolvedMember
                            if (m != null) {
                                val cell = getInitializedStaticCell(m, slab)
                                prim = slab.prim; ref = slab.ref; tag = slab.tag
                                val idx = prim[frameBase + argB[pc]].toInt()
                                when (val arr = cell.refVal) {
                                    is ByteArray -> prim[sp] = if (idx >= 0 && idx < arr.size) (arr[idx].toInt() and 0xFF).toLong() else if (hasExHandlers) throw arrayOob() else 0L
                                    is BooleanArray -> prim[sp] = if (idx >= 0 && idx < arr.size) (if (arr[idx]) 1L else 0L) else if (hasExHandlers) throw arrayOob() else 0L
                                    null -> if (hasExHandlers) throw npe() else prim[sp] = 0L
                                    else -> prim[sp] = 0L
                                }
                            } else prim[sp] = 0L
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.GETSTATIC_ILOAD_SALOAD -> {
                            val m = objs[pc] as? ResolvedMember
                            if (m != null) {
                                val cell = getInitializedStaticCell(m, slab)
                                prim = slab.prim; ref = slab.ref; tag = slab.tag
                                val idx = prim[frameBase + argB[pc]].toInt()
                                val arr = cell.refVal as? ShortArray
                                if (arr != null) {
                                    prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].toInt().toLong() else if (hasExHandlers) throw arrayOob() else 0L
                                } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            } else prim[sp] = 0L
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.GETSTATIC_ILOAD_AALOAD -> {
                            val m = objs[pc] as? ResolvedMember
                            if (m != null) {
                                val cell = getInitializedStaticCell(m, slab)
                                prim = slab.prim; ref = slab.ref; tag = slab.tag
                                val idx = prim[frameBase + argB[pc]].toInt()
                                val arr = cell.refVal as? Array<*>
                                if (arr != null) {
                                    ref[sp] = if (idx >= 0 && idx < arr.size) arr[idx] else if (hasExHandlers) throw arrayOob() else null
                                } else if (hasExHandlers) throw npe() else ref[sp] = null
                            } else ref[sp] = null
                            if (hasCat2) tag[sp] = VmTypeKind.REF; sp++; pc++
                        }
                        IrOp.IINC_ILOAD_ILOAD_IF_ICMP -> {
                            val packedA = argA[pc]
                            val packedB = argB[pc]
                            val vSlot = frameBase + (packedA and 0xFFFF)
                            val a = prim[vSlot].toInt() + ((packedB ushr 16) and 0xFF).toByte().toInt()
                            prim[vSlot] = a.toLong()
                            val b = prim[frameBase + (packedB and 0xFFFF)].toInt()
                            val cond = when (packedA ushr 16) {
                                IrOp.CMP_EQ -> a == b
                                IrOp.CMP_NE -> a != b
                                IrOp.CMP_LT -> a < b
                                IrOp.CMP_GE -> a >= b
                                IrOp.CMP_GT -> a > b
                                else -> a <= b
                            }
                            if (cond) {
                                val target = argC[pc]
                                if (target <= pc && (++backedges and 0x3FF) == 0) {
                                    if (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges)) break
                                }
                                pc = target
                            } else {
                                pc++
                            }
                        }
                        IrOp.ILOAD_ILOAD_IF_ICMP -> {
                            val a = prim[frameBase + argA[pc]].toInt()
                            val packed = argB[pc]
                            val b = prim[frameBase + (packed and 0xFFFF)].toInt()
                            val cond = when (packed ushr 16) {
                                IrOp.CMP_EQ -> a == b
                                IrOp.CMP_NE -> a != b
                                IrOp.CMP_LT -> a < b
                                IrOp.CMP_GE -> a >= b
                                IrOp.CMP_GT -> a > b
                                else -> a <= b
                            }
                            if (cond) {
                                val target = argC[pc]
                                if (target <= pc && (++backedges and 0x3FF) == 0) {
                                    if (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges)) break
                                }
                                pc = target
                            } else {
                                pc++
                            }
                        }
                        IrOp.ILOAD_CONST_IF_ICMP -> {
                            val packed = argA[pc]
                            val a = prim[frameBase + (packed and 0xFFFF)].toInt()
                            val b = argB[pc]
                            val cond = when (packed ushr 16) {
                                IrOp.CMP_EQ -> a == b
                                IrOp.CMP_NE -> a != b
                                IrOp.CMP_LT -> a < b
                                IrOp.CMP_GE -> a >= b
                                IrOp.CMP_GT -> a > b
                                else -> a <= b
                            }
                            if (cond) {
                                val target = argC[pc]
                                if (target <= pc && (++backedges and 0x3FF) == 0) {
                                    if (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges)) break
                                }
                                pc = target
                            } else {
                                pc++
                            }
                        }
                        IrOp.IINC_GOTO -> {
                            val slot = frameBase + argA[pc]
                            prim[slot] = (prim[slot].toInt() + argB[pc]).toLong()
                            val target = argC[pc]
                            if (target <= pc && (++backedges and 0x3FF) == 0) {
                                if (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges)) break
                            }
                            pc = target
                        }
                        IrOp.CONST_ISTORE -> {
                            prim[frameBase + argA[pc]] = argB[pc].toLong()
                            pc++
                        }
                        IrOp.ILOAD_CONST_IADD -> {
                            prim[sp] = (prim[frameBase + argA[pc]].toInt() + argB[pc]).toLong()
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.ILOAD_CONST_ISUB -> {
                            prim[sp] = (prim[frameBase + argA[pc]].toInt() - argB[pc]).toLong()
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.ILOAD_CONST_IMUL -> {
                            prim[sp] = (prim[frameBase + argA[pc]].toInt() * argB[pc]).toLong()
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.ILOAD_ILOAD_IADD -> {
                            prim[sp] = (prim[frameBase + argA[pc]].toInt() + prim[frameBase + argB[pc]].toInt()).toLong()
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        IrOp.ALOAD0_ILOAD_PUTFIELD -> {
                            val m = objs[pc] as? ResolvedMember
                            val target = ref[frameBase] as? VmObject
                            val rawVal = prim[frameBase + argA[pc]]
                            if (m != null && target != null) {
                                val slot = m.cachedFieldSlot ?: resolveInstanceFieldSlot(m)
                                val truncVal = if (m.fieldStorage != VmFieldStorage.OTHER) {
                                    truncateFieldValue(rawVal, m.fieldStorage)
                                } else rawVal
                                if (slot != null) {
                                    if (slot.isPrimitive && slot.index < target.primFields.size) {
                                        target.primFields[slot.index] = truncVal
                                    }
                                } else {
                                    val key = m.cachedFieldKeyResolved ?: resolveFieldKey(m.owner, m.name, m.descriptor).also {
                                        m.cachedFieldKeyResolved = it
                                    }
                                    target.setField(key, truncVal.toInt())
                                }
                            } else if (target == null && hasExHandlers) {
                                throw npe()
                            }
                            pc++
                        }
                        IrOp.ILOAD_IF_ZERO -> {
                            val packed = argA[pc]
                            val v = prim[frameBase + (packed and 0xFFFF)].toInt()
                            val cond = when (packed ushr 16) {
                                IrOp.CMP_EQ -> v == 0
                                IrOp.CMP_NE -> v != 0
                                IrOp.CMP_LT -> v < 0
                                IrOp.CMP_GE -> v >= 0
                                IrOp.CMP_GT -> v > 0
                                else -> v <= 0
                            }
                            if (cond) {
                                val target = argC[pc]
                                if (target <= pc && (++backedges and 0x3FF) == 0) {
                                    if (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges)) break
                                }
                                pc = target
                            } else {
                                pc++
                            }
                        }
                        IrOp.ILOAD_ISTORE -> {
                            prim[frameBase + argB[pc]] = prim[frameBase + argA[pc]]
                            pc++
                        }

                        0x00 -> pc++ // nop
                        0x01 -> { ref[sp] = null; if (hasCat2) tag[sp] = VmTypeKind.REF; sp++; pc++ } // aconst_null

                        // Normalized local loads (zero boxing!)
                        0x15 -> { prim[sp] = prim[frameBase + argA[pc]]; if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x16 -> { prim[sp] = prim[frameBase + argA[pc]]; if (hasCat2) tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x17 -> { prim[sp] = prim[frameBase + argA[pc]]; if (hasCat2) tag[sp] = VmTypeKind.FLOAT; sp++; pc++ }
                        0x18 -> { prim[sp] = prim[frameBase + argA[pc]]; if (hasCat2) tag[sp] = VmTypeKind.DOUBLE; sp++; pc++ }
                        0x19 -> {
                            val s = frameBase + argA[pc]
                            ref[sp] = ref[s]; prim[sp] = prim[s]; if (hasCat2) tag[sp] = VmTypeKind.REF; sp++; pc++
                        }

                        // Typed array loads (direct array cast, zero boxing)
                        0x2E -> { // iaload
                            val idx = prim[--sp].toInt(); val arr = ref[--sp] as? IntArray
                            if (arr != null) {
                                prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].toLong() else if (hasExHandlers) throw arrayOob() else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        0x2F -> { // laload
                            val idx = prim[--sp].toInt(); val arr = ref[--sp] as? LongArray
                            if (arr != null) {
                                prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx] else if (hasExHandlers) throw arrayOob() else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            if (hasCat2) tag[sp] = VmTypeKind.LONG; sp++; pc++
                        }
                        0x30 -> { // faload
                            val idx = prim[--sp].toInt(); val arr = ref[--sp] as? FloatArray
                            if (arr != null) {
                                val f = if (idx >= 0 && idx < arr.size) arr[idx] else if (hasExHandlers) throw arrayOob() else 0f
                                prim[sp] = java.lang.Float.floatToRawIntBits(f).toLong()
                            } else if (hasExHandlers) throw npe() else prim[sp] = FLOAT_ZERO_BITS
                            if (hasCat2) tag[sp] = VmTypeKind.FLOAT; sp++; pc++
                        }
                        0x31 -> { // daload
                            val idx = prim[--sp].toInt(); val arr = ref[--sp] as? DoubleArray
                            if (arr != null) {
                                val d = if (idx >= 0 && idx < arr.size) arr[idx] else if (hasExHandlers) throw arrayOob() else 0.0
                                prim[sp] = java.lang.Double.doubleToRawLongBits(d)
                            } else if (hasExHandlers) throw npe() else prim[sp] = DOUBLE_ZERO_BITS
                            if (hasCat2) tag[sp] = VmTypeKind.DOUBLE; sp++; pc++
                        }
                        0x32 -> { // aaload
                            val idx = prim[--sp].toInt(); val arr = ref[--sp] as? Array<*>
                            if (arr != null) {
                                ref[sp] = if (idx >= 0 && idx < arr.size) arr[idx] else if (hasExHandlers) throw arrayOob() else null
                            } else if (hasExHandlers) throw npe() else ref[sp] = null
                            if (hasCat2) tag[sp] = VmTypeKind.REF; sp++; pc++
                        }
                        0x33 -> { // baload (byte[] or boolean[])
                            val idx = prim[--sp].toInt()
                            when (val arr = ref[--sp]) {
                                is ByteArray -> prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].toInt().toLong() else if (hasExHandlers) throw arrayOob() else 0L
                                is BooleanArray -> prim[sp] = if (idx >= 0 && idx < arr.size) (if (arr[idx]) 1L else 0L) else if (hasExHandlers) throw arrayOob() else 0L
                                null -> if (hasExHandlers) throw npe() else prim[sp] = 0L
                                else -> prim[sp] = 0L
                            }
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        0x34 -> { // caload
                            val idx = prim[--sp].toInt(); val arr = ref[--sp] as? CharArray
                            if (arr != null) {
                                prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].code.toLong() else if (hasExHandlers) throw arrayOob() else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        0x35 -> { // saload
                            val idx = prim[--sp].toInt(); val arr = ref[--sp] as? ShortArray
                            if (arr != null) {
                                prim[sp] = if (idx >= 0 && idx < arr.size) arr[idx].toInt().toLong() else if (hasExHandlers) throw arrayOob() else 0L
                            } else if (hasExHandlers) throw npe() else prim[sp] = 0L
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }

                        // Normalized local stores
                        0x36, 0x37, 0x38, 0x39 -> {
                            prim[frameBase + argA[pc]] = prim[--sp]
                            pc++
                        }
                        0x3A -> { // astore (preserves prim too for jsr/ret returnAddress)
                            val d = frameBase + argA[pc]
                            --sp
                            ref[d] = ref[sp]; prim[d] = prim[sp]
                            pc++
                        }

                        // Typed array stores
                        0x4F -> { // iastore
                            val v = prim[--sp].toInt(); val idx = prim[--sp].toInt(); val arr = ref[--sp] as? IntArray
                            if (arr != null) { if (idx >= 0 && idx < arr.size) arr[idx] = v else if (hasExHandlers) throw arrayOob() }
                            else if (hasExHandlers) throw npe()
                            pc++
                        }
                        0x50 -> { // lastore
                            val v = prim[--sp]; val idx = prim[--sp].toInt(); val arr = ref[--sp] as? LongArray
                            if (arr != null) { if (idx >= 0 && idx < arr.size) arr[idx] = v else if (hasExHandlers) throw arrayOob() }
                            else if (hasExHandlers) throw npe()
                            pc++
                        }
                        0x51 -> { // fastore
                            val v = java.lang.Float.intBitsToFloat(prim[--sp].toInt()); val idx = prim[--sp].toInt(); val arr = ref[--sp] as? FloatArray
                            if (arr != null) { if (idx >= 0 && idx < arr.size) arr[idx] = v else if (hasExHandlers) throw arrayOob() }
                            else if (hasExHandlers) throw npe()
                            pc++
                        }
                        0x52 -> { // dastore
                            val v = java.lang.Double.longBitsToDouble(prim[--sp]); val idx = prim[--sp].toInt(); val arr = ref[--sp] as? DoubleArray
                            if (arr != null) { if (idx >= 0 && idx < arr.size) arr[idx] = v else if (hasExHandlers) throw arrayOob() }
                            else if (hasExHandlers) throw npe()
                            pc++
                        }
                        0x53 -> { // aastore
                            val v = ref[--sp]; val idx = prim[--sp].toInt(); val arr = ref[--sp] as? Array<*>
                            if (arr != null) {
                                @Suppress("UNCHECKED_CAST")
                                if (idx >= 0 && idx < arr.size) (arr as Array<Any?>)[idx] = v else if (hasExHandlers) throw arrayOob()
                            } else if (hasExHandlers) throw npe()
                            pc++
                        }
                        0x54 -> { // bastore (byte[] or boolean[])
                            val v = prim[--sp].toInt(); val idx = prim[--sp].toInt()
                            when (val arr = ref[--sp]) {
                                is ByteArray -> if (idx >= 0 && idx < arr.size) arr[idx] = v.toByte() else if (hasExHandlers) throw arrayOob()
                                is BooleanArray -> if (idx >= 0 && idx < arr.size) arr[idx] = (v and 1) != 0 else if (hasExHandlers) throw arrayOob()
                                null -> if (hasExHandlers) throw npe()
                            }
                            pc++
                        }
                        0x55 -> { // castore
                            val v = prim[--sp].toInt().toChar(); val idx = prim[--sp].toInt(); val arr = ref[--sp] as? CharArray
                            if (arr != null) { if (idx >= 0 && idx < arr.size) arr[idx] = v else if (hasExHandlers) throw arrayOob() }
                            else if (hasExHandlers) throw npe()
                            pc++
                        }
                        0x56 -> { // sastore
                            val v = prim[--sp].toShort(); val idx = prim[--sp].toInt(); val arr = ref[--sp] as? ShortArray
                            if (arr != null) { if (idx >= 0 && idx < arr.size) arr[idx] = v else if (hasExHandlers) throw arrayOob() }
                            else if (hasExHandlers) throw npe()
                            pc++
                        }

                        // Stack manipulation (cold cat-2 ops outlined to keep hot loop register-resident!)
                        0x57 -> { if (sp > stackBase) sp--; pc++ } // pop
                        0x59 -> { // dup
                            if (sp > stackBase) {
                                val s = sp - 1
                                prim[sp] = prim[s]; ref[sp] = ref[s]; if (hasCat2) tag[sp] = tag[s]; sp++
                            }
                            pc++
                        }
                        0x58, 0x5A, 0x5B, 0x5C, 0x5D, 0x5E, 0x5F -> {
                            sp = execCat2StackOp(op, prim, ref, tag, sp, stackBase)
                            pc++
                        }

                        // Arithmetic: int (100% unboxed)
                        0x60 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a + b).toLong(); if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x64 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a - b).toLong(); if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x68 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a * b).toLong(); if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x6C -> {
                            val b = prim[--sp].toInt(); val a = prim[--sp].toInt()
                            prim[sp] = (if (b != 0) a / b else if (hasExHandlers) throw VmThrowable(VmObject("java/lang/ArithmeticException")) else 0).toLong()
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        0x70 -> {
                            val b = prim[--sp].toInt(); val a = prim[--sp].toInt()
                            prim[sp] = (if (b != 0) a % b else if (hasExHandlers) throw VmThrowable(VmObject("java/lang/ArithmeticException")) else 0).toLong()
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        0x74 -> { prim[sp - 1] = (-prim[sp - 1].toInt()).toLong(); pc++ }
                        0x78 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a shl (b and 0x1F)).toLong(); if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x7A -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a shr (b and 0x1F)).toLong(); if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x7C -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a ushr (b and 0x1F)).toLong(); if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x7E -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a and b).toLong(); if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x80 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a or b).toLong(); if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x82 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); prim[sp] = (a xor b).toLong(); if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++ }
                        0x84 -> { // iinc
                            val slot = frameBase + argA[pc]
                            prim[slot] = (prim[slot].toInt() + argB[pc]).toLong()
                            pc++
                        }
                        0x91 -> { prim[sp - 1] = prim[sp - 1].toInt().toByte().toInt().toLong(); pc++ }
                        0x92 -> { prim[sp - 1] = (prim[sp - 1].toInt() and 0xFFFF).toLong(); pc++ }
                        0x93 -> { prim[sp - 1] = prim[sp - 1].toInt().toShort().toInt().toLong(); pc++ }

                        // Arithmetic: long (inline hot ops)
                        0x61 -> { val b = prim[--sp]; val a = prim[--sp]; prim[sp] = a + b; if (hasCat2) tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x65 -> { val b = prim[--sp]; val a = prim[--sp]; prim[sp] = a - b; if (hasCat2) tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x69 -> { val b = prim[--sp]; val a = prim[--sp]; prim[sp] = a * b; if (hasCat2) tag[sp] = VmTypeKind.LONG; sp++; pc++ }
                        0x94 -> {
                            val b = prim[--sp]; val a = prim[--sp]
                            prim[sp] = if (a > b) 1L else if (a < b) -1L else 0L
                            if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }

                        // Cold long div/bit, float, double, conversions & float/double comparisons (outlined!)
                        0x62, 0x63, 0x66, 0x67, 0x6A, 0x6B, 0x6D, 0x6E, 0x6F,
                        0x71, 0x72, 0x73, 0x75, 0x76, 0x77, 0x79, 0x7B, 0x7D,
                        0x7F, 0x81, 0x83, 0x85, 0x86, 0x87, 0x88, 0x89, 0x8A,
                        0x8B, 0x8C, 0x8D, 0x8E, 0x8F, 0x90, 0x95, 0x96, 0x97, 0x98 -> {
                            sp = execColdNumericOp(op, prim, tag, sp, hasExHandlers)
                            pc++
                        }

                        // Branches (pre-resolved IP targets; interruption checked ONLY on backward jumps!)
                        0x99 -> { if (prim[--sp].toInt() == 0) { val t = argA[pc]; if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break; pc = t } else pc++ }
                        0x9A -> { if (prim[--sp].toInt() != 0) { val t = argA[pc]; if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break; pc = t } else pc++ }
                        0x9B -> { if (prim[--sp].toInt() < 0) { val t = argA[pc]; if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break; pc = t } else pc++ }
                        0x9C -> { if (prim[--sp].toInt() >= 0) { val t = argA[pc]; if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break; pc = t } else pc++ }
                        0x9D -> { if (prim[--sp].toInt() > 0) { val t = argA[pc]; if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break; pc = t } else pc++ }
                        0x9E -> { if (prim[--sp].toInt() <= 0) { val t = argA[pc]; if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break; pc = t } else pc++ }
                        0x9F -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); if (a == b) { val t = argA[pc]; if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break; pc = t } else pc++ }
                        0xA0 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); if (a != b) { val t = argA[pc]; if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break; pc = t } else pc++ }
                        0xA1 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); if (a < b) { val t = argA[pc]; if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break; pc = t } else pc++ }
                        0xA2 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); if (a >= b) { val t = argA[pc]; if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break; pc = t } else pc++ }
                        0xA3 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); if (a > b) { val t = argA[pc]; if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break; pc = t } else pc++ }
                        0xA4 -> { val b = prim[--sp].toInt(); val a = prim[--sp].toInt(); if (a <= b) { val t = argA[pc]; if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break; pc = t } else pc++ }
                        0xA5 -> { val b = ref[--sp]; val a = ref[--sp]; if (a === b) { val t = argA[pc]; if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break; pc = t } else pc++ }
                        0xA6 -> { val b = ref[--sp]; val a = ref[--sp]; if (a !== b) { val t = argA[pc]; if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break; pc = t } else pc++ }
                        0xA7 -> {
                            val t = argA[pc]
                            if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break
                            pc = t
                        }
                        0xA8 -> { // jsr / jsr_w
                            prim[sp] = argB[pc].toLong(); ref[sp] = null; if (hasCat2) tag[sp] = VmTypeKind.INT; sp++
                            val t = argA[pc]
                            if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break
                            pc = t
                        }
                        0xA9 -> {
                            val t = prim[frameBase + argA[pc]].toInt()
                            if (t !in ops.indices) break
                            if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break
                            pc = t
                        }
                        0xAA, 0xAB -> {
                            val t = execSwitchOp(op, prim[--sp].toInt(), objs[pc])
                            if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break
                            pc = t
                        }

                        // Returns (iterative frame pop when nested; zero-boxing slab return at root!)
                        0xAC, 0xAD, 0xAE, 0xAF, 0xB0, 0xB1 -> {
                            val retP: Long
                            val retR: Any?
                            val retT: Byte
                            when (op) {
                                0xAC -> { retP = if (sp > stackBase) prim[--sp].toInt().toLong() else 0L; retR = null; retT = VmTypeKind.INT }
                                0xAD -> { retP = if (sp > stackBase) prim[--sp] else 0L; retR = null; retT = VmTypeKind.LONG }
                                0xAE -> { retP = if (sp > stackBase) prim[--sp] else FLOAT_ZERO_BITS; retR = null; retT = VmTypeKind.FLOAT }
                                0xAF -> { retP = if (sp > stackBase) prim[--sp] else DOUBLE_ZERO_BITS; retR = null; retT = VmTypeKind.DOUBLE }
                                0xB0 -> { retP = 0L; retR = if (sp > stackBase) ref[--sp] else null; retT = VmTypeKind.REF }
                                else -> { retP = 0L; retR = null; retT = VmTypeKind.VOID }
                            }
                            val fd = slab.frameDepth - 1
                            if (fd >= entryFrameDepth) {
                                slab.frameDepth = fd
                                curCls = fCls[fd]!!
                                curMethod = fMethod[fd]!!
                                val restoredIr = fIr[fd]!!
                                curIr = restoredIr
                                ops = restoredIr.ops
                                argA = restoredIr.argA
                                argB = restoredIr.argB
                                argC = restoredIr.argC
                                objs = restoredIr.objs
                                longConsts = restoredIr.longConsts
                                exStartIp = restoredIr.exStartIp
                                exEndIp = restoredIr.exEndIp
                                exHandlerIp = restoredIr.exHandlerIp
                                exCatchType = restoredIr.exCatchType
                                exCount = exStartIp.size
                                hasExHandlers = exCount > 0
                                hasCat2 = restoredIr.hasCat2StackOps
                                frameBase = fBase[fd]
                                stackBase = fStackBase[fd]
                                frameEnd = fEnd[fd]
                                slab.top = frameEnd
                                pc = fPc[fd]
                                sp = fSp[fd]
                                val expectedRet = fRetKind[fd]
                                if (expectedRet != VmTypeKind.VOID) {
                                    if (expectedRet == VmTypeKind.REF) ref[sp] = retR else prim[sp] = retP
                                    if (hasCat2) tag[sp] = expectedRet
                                    sp++
                                }
                            } else {
                                slab.retPrim = retP
                                slab.retRef = retR
                                slab.retTag = retT
                                return
                            }
                        }

                        // Static & Instance Fields (fallback for uninitialized/dynamic fields)
                        0xB2 -> { // getstatic
                            val m = objs[pc] as? ResolvedMember
                            if (m != null) {
                                val cell = if (m.ownerInitialized && m.cachedStaticCell != null) {
                                    m.cachedStaticCell!!
                                } else {
                                    getInitializedStaticCell(m, slab).also {
                                        prim = slab.prim; ref = slab.ref; tag = slab.tag
                                    }
                                }
                                val fk = cell.kind
                                if (fk == VmTypeKind.REF) ref[sp] = cell.refVal else prim[sp] = cell.primVal
                                if (hasCat2) tag[sp] = fk; sp++
                            } else {
                                ref[sp] = null; if (hasCat2) tag[sp] = VmTypeKind.REF; sp++
                            }
                            pc++
                        }
                        0xB3 -> { // putstatic
                            val m = objs[pc] as? ResolvedMember
                            val valIdx = --sp
                            if (m != null) {
                                val cell = m.cachedStaticCell
                                if (m.ownerInitialized && cell != null) {
                                    if (cell.kind == VmTypeKind.REF) {
                                        cell.refVal = ref[valIdx]
                                    } else {
                                        val raw = prim[valIdx]
                                        cell.primVal = if (m.fieldStorage != VmFieldStorage.OTHER) truncateFieldValue(raw, m.fieldStorage) else raw
                                    }
                                } else {
                                    execSlowPutStatic(m, slab, valIdx)
                                    prim = slab.prim; ref = slab.ref; tag = slab.tag
                                }
                            }
                            pc++
                        }
                        0xB4 -> { // getfield
                            val m = objs[pc] as? ResolvedMember
                            val target = ref[--sp] as? VmObject
                            if (m != null && target != null) {
                                val slot = m.cachedFieldSlot ?: resolveInstanceFieldSlot(m)
                                if (slot != null) {
                                    if (slot.isPrimitive) {
                                        prim[sp] = if (slot.index < target.primFields.size) target.primFields[slot.index] else 0L
                                    } else {
                                        ref[sp] = if (slot.index < target.refFields.size) target.refFields[slot.index] else null
                                    }
                                    if (hasCat2) tag[sp] = m.fieldKind
                                } else {
                                    execSlowGetField(m, target, prim, ref, tag, sp)
                                }
                                sp++
                            } else if (m != null && hasExHandlers) {
                                throw npe()
                            } else {
                                prim[sp] = 0L; ref[sp] = null; if (hasCat2) tag[sp] = m?.fieldKind ?: VmTypeKind.REF; sp++
                            }
                            pc++
                        }
                        0xB5 -> { // putfield
                            val m = objs[pc] as? ResolvedMember
                            val valIdx = --sp
                            val target = ref[--sp] as? VmObject
                            if (m != null && target != null) {
                                val slot = m.cachedFieldSlot ?: resolveInstanceFieldSlot(m)
                                if (slot != null) {
                                    if (slot.isPrimitive) {
                                        if (slot.index < target.primFields.size) {
                                            val raw = prim[valIdx]
                                            target.primFields[slot.index] = if (m.fieldStorage != VmFieldStorage.OTHER) truncateFieldValue(raw, m.fieldStorage) else raw
                                        }
                                    } else {
                                        if (slot.index < target.refFields.size) target.refFields[slot.index] = ref[valIdx]
                                    }
                                } else {
                                    execSlowPutField(m, target, prim, ref, valIdx)
                                }
                            } else if (target == null && hasExHandlers) {
                                throw npe()
                            }
                            pc++
                        }

                        // Method invocations (hot leaf inline + iterative frame push; cold/native outlined!)
                        0xB6, 0xB7, 0xB8, 0xB9 -> {
                            val m = objs[pc] as? ResolvedMember
                            if (m != null) {
                                val isStatic = op == 0xB8
                                val totalArgs = m.argCount + if (isStatic) 0 else 1
                                val argsStart = sp - totalArgs
                                var targetCls: ParsedClassFile? = null
                                var targetMethod: ParsedMethod? = null

                                if (isStatic) {
                                    if (m.ownerInitialized && m.cachedDirectResolved) {
                                        targetCls = m.cachedDirectClass
                                        targetMethod = m.cachedDirectMethod
                                    }
                                } else if (op == 0xB7) {
                                    if (m.cachedDirectResolved) {
                                        targetCls = m.cachedDirectClass
                                        targetMethod = m.cachedDirectMethod
                                    }
                                } else {
                                    val recv = ref[argsStart]
                                    if (recv is VmObject) {
                                        val recvClsName = recv.className
                                        if (m.icReceiverClass === recvClsName || m.icReceiverClass == recvClsName) {
                                            targetCls = m.icTargetClass
                                            targetMethod = m.icTargetMethod
                                        } else if (m.icReceiverClass2 === recvClsName || m.icReceiverClass2 == recvClsName) {
                                            targetCls = m.icTargetClass2
                                            targetMethod = m.icTargetMethod2
                                        }
                                    }
                                }

                                if (targetMethod != null && targetCls != null) {
                                    val targetIr = targetMethod.compiledIr ?: compileMethodIr(targetCls, targetMethod)
                                    if (targetIr == null) {
                                        sp = argsStart
                                        if (!m.isVoidReturn) {
                                            prim[sp] = 0L; ref[sp] = null
                                            if (hasCat2) tag[sp] = m.returnKind
                                            sp++
                                        }
                                        pc++
                                    } else if (targetIr.leafKind != LeafKind.NONE) {
                                        sp = execLeafMethod(targetIr, prim, ref, tag, argsStart, hasCat2)
                                        pc++
                                    } else if (!targetMethod.isSynchronized && !targetIr.hasMonitorOps &&
                                        depth + (slab.frameDepth - entryFrameDepth) < MAX_CALL_DEPTH &&
                                        slab.frameDepth < ThreadEvalSlab.FRAME_STACK_CAP
                                    ) {
                                        val calleeLocalsLen = targetMethod.localSlotsNeeded
                                        val calleeStackLen = maxOf(6, targetMethod.maxStack + 4)
                                        val calleeBase = frameEnd
                                        val calleeEnd = calleeBase + calleeLocalsLen + calleeStackLen
                                        if (calleeEnd > prim.size) {
                                            slab.ensureCapacity(calleeEnd)
                                            prim = slab.prim; ref = slab.ref; tag = slab.tag
                                        }
                                        var src = argsStart
                                        var dst = calleeBase
                                        if (!isStatic) {
                                            ref[dst] = ref[src]
                                            src++; dst++
                                        }
                                        val pKinds = targetMethod.paramKinds
                                        val pLen = pKinds.size
                                        if (targetMethod.hasNoCat2Params) {
                                            var kIdx = 0
                                            while (kIdx < pLen) {
                                                if (pKinds[kIdx] == VmTypeKind.REF) ref[dst] = ref[src] else prim[dst] = prim[src]
                                                src++; dst++; kIdx++
                                            }
                                        } else {
                                            var kIdx = 0
                                            while (kIdx < pLen) {
                                                val pk = pKinds[kIdx]
                                                if (pk == VmTypeKind.REF) {
                                                    ref[dst] = ref[src]; dst++
                                                } else {
                                                    prim[dst] = prim[src]
                                                    dst += if (pk == VmTypeKind.LONG || pk == VmTypeKind.DOUBLE) 2 else 1
                                                }
                                                src++; kIdx++
                                            }
                                        }
                                        val fd = slab.frameDepth
                                        slab.frameDepth = fd + 1
                                        fCls[fd] = curCls
                                        fMethod[fd] = curMethod
                                        fIr[fd] = curIr
                                        fBase[fd] = frameBase
                                        fStackBase[fd] = stackBase
                                        fEnd[fd] = frameEnd
                                        fPc[fd] = pc + 1
                                        fSp[fd] = argsStart
                                        fRetKind[fd] = m.returnKind

                                        curCls = targetCls
                                        curMethod = targetMethod
                                        curIr = targetIr
                                        ops = targetIr.ops
                                        argA = targetIr.argA
                                        argB = targetIr.argB
                                        argC = targetIr.argC
                                        objs = targetIr.objs
                                        longConsts = targetIr.longConsts
                                        exStartIp = targetIr.exStartIp
                                        exEndIp = targetIr.exEndIp
                                        exHandlerIp = targetIr.exHandlerIp
                                        exCatchType = targetIr.exCatchType
                                        exCount = exStartIp.size
                                        hasExHandlers = exCount > 0
                                        hasCat2 = targetIr.hasCat2StackOps
                                        frameBase = calleeBase
                                        stackBase = calleeBase + calleeLocalsLen
                                        frameEnd = calleeEnd
                                        slab.top = calleeEnd
                                        if (calleeEnd > slab.highWaterRef) slab.highWaterRef = calleeEnd
                                        sp = stackBase
                                        pc = 0
                                    } else {
                                        sp = execInvoke(op, m, slab, sp, frameEnd, depth + (slab.frameDepth - entryFrameDepth), unlimitedSteps, hasExHandlers)
                                        prim = slab.prim; ref = slab.ref; tag = slab.tag
                                        pc++
                                    }
                                } else {
                                    sp = execInvoke(op, m, slab, sp, frameEnd, depth + (slab.frameDepth - entryFrameDepth), unlimitedSteps, hasExHandlers)
                                    prim = slab.prim; ref = slab.ref; tag = slab.tag
                                    pc++
                                }
                            } else {
                                pc++
                            }
                        }

                        // Array length & throw (inline), alloc/cast/instanceof/multianewarray (outlined)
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
                            prim[sp] = len.toLong(); if (hasCat2) tag[sp] = VmTypeKind.INT; sp++; pc++
                        }
                        0xBF -> { // athrow
                            val thrown = ref[--sp]
                            throw VmThrowable((thrown as? VmObject) ?: VmObject("java/lang/Exception"))
                        }
                        0xBB, 0xBC, 0xBD, 0xC0, 0xC1, 0xC5 -> {
                            sp = execAllocCastOp(op, argA[pc], objs[pc], slab, sp, stackBase, hasExHandlers)
                            prim = slab.prim; ref = slab.ref; tag = slab.tag
                            pc++
                        }
                        0xC2 -> { // monitorenter
                            if (sp > stackBase) {
                                val target = ref[--sp]
                                if (target != null) {
                                    val mon = monitorManager.enter(target)
                                    if (mon != null) {
                                        var list = enteredMonitors
                                        if (list == null) {
                                            list = ArrayList(2)
                                            enteredMonitors = list
                                        }
                                        list.add(mon)
                                    }
                                }
                            }
                            pc++
                        }
                        0xC3 -> { // monitorexit
                            if (sp > stackBase) {
                                val target = ref[--sp]
                                if (target != null) {
                                    val mon = monitorManager.monitorFor(target)
                                    if (mon != null) {
                                        val list = enteredMonitors
                                        if (list != null) {
                                            val idx = list.lastIndexOf(mon)
                                            if (idx >= 0) list.removeAt(idx)
                                        }
                                        monitorManager.exitMonitor(mon)
                                    }
                                }
                            }
                            pc++
                        }
                        0xC6 -> {
                            if (ref[--sp] == null) {
                                val t = argA[pc]
                                if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break
                                pc = t
                            } else pc++
                        }
                        0xC7 -> {
                            if (ref[--sp] != null) {
                                val t = argA[pc]
                                if (t <= pc && (++backedges and 0x3FF) == 0 && (!running.get() || Thread.currentThread().isInterrupted || (boundedSteps && backedges > maxBackedges))) break
                                pc = t
                            } else pc++
                        }
                        else -> pc++
                        }
                    }
                    break
                } catch (ex: VmThrowable) {
                    prim = slab.prim; ref = slab.ref; tag = slab.tag
                    val exCls = ex.vmObj.className
                    var handled = false
                    while (true) {
                        var matchedHandler = -1
                        if (hasExHandlers) {
                            for (h in 0 until exCount) {
                                if (pc >= exStartIp[h] && pc < exEndIp[h] && isExceptionMatch(exCls, exCatchType[h])) {
                                    matchedHandler = exHandlerIp[h]
                                    break
                                }
                            }
                        }
                        if (matchedHandler >= 0) {
                            sp = stackBase
                            ref[sp] = ex.vmObj
                            if (hasCat2) tag[sp] = VmTypeKind.REF
                            sp++
                            pc = matchedHandler
                            handled = true
                            break
                        }
                        val fd = slab.frameDepth - 1
                        if (fd >= entryFrameDepth) {
                            slab.frameDepth = fd
                            curCls = fCls[fd]!!
                            curMethod = fMethod[fd]!!
                            val restoredIr = fIr[fd]!!
                            curIr = restoredIr
                            ops = restoredIr.ops
                            argA = restoredIr.argA
                            argB = restoredIr.argB
                            argC = restoredIr.argC
                            objs = restoredIr.objs
                            longConsts = restoredIr.longConsts
                            exStartIp = restoredIr.exStartIp
                            exEndIp = restoredIr.exEndIp
                            exHandlerIp = restoredIr.exHandlerIp
                            exCatchType = restoredIr.exCatchType
                            exCount = exStartIp.size
                            hasExHandlers = exCount > 0
                            hasCat2 = restoredIr.hasCat2StackOps
                            frameBase = fBase[fd]
                            stackBase = fStackBase[fd]
                            frameEnd = fEnd[fd]
                            slab.top = frameEnd
                            // fPc[fd] points to pc + 1; the throwing invoke is at pc - 1
                            pc = fPc[fd] - 1
                            sp = fSp[fd]
                        } else {
                            break
                        }
                    }
                    if (!handled) {
                        throw ex
                    }
                }
            }
            slab.retPrim = 0L
            slab.retRef = null
            slab.retTag = method.returnKind
        } finally {
            slab.frameDepth = entryFrameDepth
            val mons = enteredMonitors
            if (mons != null && mons.isNotEmpty()) {
                for (i in mons.lastIndex downTo 0) {
                    monitorManager.exitMonitor(mons[i])
                }
                mons.clear()
            }
            if (methodMonitor != null) {
                monitorManager.exitMonitor(methodMonitor)
            }
            slab.top = prevTop
            if (depth == 0) {
                val clearEnd = minOf(maxOf(frameEnd, slab.highWaterRef), slab.ref.size)
                if (clearEnd > frameBaseIn) {
                    Arrays.fill(slab.ref, frameBaseIn, clearEnd, null)
                }
                slab.highWaterRef = frameBaseIn
            } else if (depth == 1 && slab.highWaterRef > frameBaseIn + 64) {
                val clearEnd = minOf(slab.highWaterRef, slab.ref.size)
                if (clearEnd > frameBaseIn) {
                    Arrays.fill(slab.ref, frameBaseIn, clearEnd, null)
                }
                slab.highWaterRef = frameBaseIn
            }
        }
    }

    private fun getInitializedStaticCell(m: ResolvedMember, @Suppress("UNUSED_PARAMETER") slab: ThreadEvalSlab): StaticFieldCell {
        if (!m.ownerInitialized) {
            ensureClassInitialized(m.owner)
            m.ownerInitialized = true
        }
        return m.cachedStaticCell ?: resolveStaticCell(m)
    }

    private fun execSlowGetField(
        m: ResolvedMember,
        target: VmObject,
        prim: LongArray,
        ref: Array<Any?>,
        tag: ByteArray,
        sp: Int
    ) {
        val key = m.cachedFieldKeyResolved ?: resolveFieldKey(m.owner, m.name, m.descriptor).also {
            m.cachedFieldKeyResolved = it
        }
        val v = target.getField(key)
        val fk = m.fieldKind
        when (fk) {
            VmTypeKind.INT -> prim[sp] = asInt(v).toLong()
            VmTypeKind.FLOAT -> prim[sp] = java.lang.Float.floatToRawIntBits(asFloat(v)).toLong()
            VmTypeKind.LONG -> prim[sp] = asLong(v)
            VmTypeKind.DOUBLE -> prim[sp] = java.lang.Double.doubleToRawLongBits(asDouble(v))
            else -> ref[sp] = v
        }
        tag[sp] = fk
    }

    private fun execSlowGetFieldRef(m: ResolvedMember, target: VmObject): Any? {
        val key = m.cachedFieldKeyResolved ?: resolveFieldKey(m.owner, m.name, m.descriptor).also {
            m.cachedFieldKeyResolved = it
        }
        return target.getField(key)
    }

    private fun execSlowPutField(
        m: ResolvedMember,
        target: VmObject,
        prim: LongArray,
        ref: Array<Any?>,
        valIdx: Int
    ) {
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

    private fun execSlowPutStatic(m: ResolvedMember, slab: ThreadEvalSlab, valIdx: Int) {
        val rawP = slab.prim[valIdx]
        val savedP = if (m.fieldStorage != VmFieldStorage.OTHER) truncateFieldValue(rawP, m.fieldStorage) else rawP
        val savedR = slab.ref[valIdx]
        if (!m.ownerInitialized) {
            ensureClassInitialized(m.owner)
            m.ownerInitialized = true
        }
        val resolvedCell = m.cachedStaticCell ?: resolveStaticCell(m)
        if (resolvedCell.kind == VmTypeKind.REF) resolvedCell.refVal = savedR else resolvedCell.primVal = savedP
    }

    private fun execSwitchOp(op: Int, key: Int, swObj: Any?): Int {
        if (op == 0xAA) {
            val sw = swObj as IrTableSwitch
            return if (key in sw.low..sw.high) sw.targets[key - sw.low] else sw.defaultIp
        }
        val sw = swObj as IrLookupSwitch
        val keys = sw.keys
        var lo = 0
        var hi = keys.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val pairKey = keys[mid]
            if (pairKey == key) return sw.targets[mid]
            if (pairKey < key) lo = mid + 1 else hi = mid - 1
        }
        return sw.defaultIp
    }

    private fun execCat2StackOp(
        op: Int,
        prim: LongArray,
        ref: Array<Any?>,
        tag: ByteArray,
        spIn: Int,
        stackBase: Int
    ): Int {
        var sp = spIn
        when (op) {
            0x58 -> { // pop2
                if (sp > stackBase) {
                    val t = tag[--sp]
                    if (t != VmTypeKind.LONG && t != VmTypeKind.DOUBLE && sp > stackBase) sp--
                }
            }
            0x5A -> { // dup_x1
                val i1 = --sp; val p1 = prim[i1]; val r1 = ref[i1]; val t1 = tag[i1]
                val i2 = --sp; val p2 = prim[i2]; val r2 = ref[i2]; val t2 = tag[i2]
                prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
                prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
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
            }
            0x5F -> { // swap
                val i1 = --sp; val p1 = prim[i1]; val r1 = ref[i1]; val t1 = tag[i1]
                val i2 = --sp; val p2 = prim[i2]; val r2 = ref[i2]; val t2 = tag[i2]
                prim[sp] = p1; ref[sp] = r1; tag[sp] = t1; sp++
                prim[sp] = p2; ref[sp] = r2; tag[sp] = t2; sp++
            }
        }
        return sp
    }

    private fun execColdNumericOp(
        op: Int,
        prim: LongArray,
        tag: ByteArray,
        spIn: Int,
        hasExHandlers: Boolean
    ): Int {
        var sp = spIn
        when (op) {
            0x6D -> {
                val b = prim[--sp]; val a = prim[--sp]
                prim[sp] = if (b != 0L) a / b else if (hasExHandlers) throw VmThrowable(VmObject("java/lang/ArithmeticException")) else 0L
                tag[sp] = VmTypeKind.LONG; sp++
            }
            0x71 -> {
                val b = prim[--sp]; val a = prim[--sp]
                prim[sp] = if (b != 0L) a % b else if (hasExHandlers) throw VmThrowable(VmObject("java/lang/ArithmeticException")) else 0L
                tag[sp] = VmTypeKind.LONG; sp++
            }
            0x75 -> prim[sp - 1] = -prim[sp - 1]
            0x79 -> { val b = prim[--sp].toInt(); val a = prim[--sp]; prim[sp] = a shl (b and 0x3F); tag[sp] = VmTypeKind.LONG; sp++ }
            0x7B -> { val b = prim[--sp].toInt(); val a = prim[--sp]; prim[sp] = a shr (b and 0x3F); tag[sp] = VmTypeKind.LONG; sp++ }
            0x7D -> { val b = prim[--sp].toInt(); val a = prim[--sp]; prim[sp] = a ushr (b and 0x3F); tag[sp] = VmTypeKind.LONG; sp++ }
            0x7F -> { val b = prim[--sp]; val a = prim[--sp]; prim[sp] = a and b; tag[sp] = VmTypeKind.LONG; sp++ }
            0x81 -> { val b = prim[--sp]; val a = prim[--sp]; prim[sp] = a or b; tag[sp] = VmTypeKind.LONG; sp++ }
            0x83 -> { val b = prim[--sp]; val a = prim[--sp]; prim[sp] = a xor b; tag[sp] = VmTypeKind.LONG; sp++ }
            0x62 -> {
                val b = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                val a = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                prim[sp] = java.lang.Float.floatToRawIntBits(a + b).toLong(); tag[sp] = VmTypeKind.FLOAT; sp++
            }
            0x66 -> {
                val b = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                val a = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                prim[sp] = java.lang.Float.floatToRawIntBits(a - b).toLong(); tag[sp] = VmTypeKind.FLOAT; sp++
            }
            0x6A -> {
                val b = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                val a = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                prim[sp] = java.lang.Float.floatToRawIntBits(a * b).toLong(); tag[sp] = VmTypeKind.FLOAT; sp++
            }
            0x6E -> {
                val b = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                val a = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                prim[sp] = java.lang.Float.floatToRawIntBits(a / b).toLong(); tag[sp] = VmTypeKind.FLOAT; sp++
            }
            0x72 -> {
                val b = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                val a = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                prim[sp] = java.lang.Float.floatToRawIntBits(a % b).toLong(); tag[sp] = VmTypeKind.FLOAT; sp++
            }
            0x76 -> {
                val a = java.lang.Float.intBitsToFloat(prim[sp - 1].toInt())
                prim[sp - 1] = java.lang.Float.floatToRawIntBits(-a).toLong()
            }
            0x63 -> {
                val b = java.lang.Double.longBitsToDouble(prim[--sp])
                val a = java.lang.Double.longBitsToDouble(prim[--sp])
                prim[sp] = java.lang.Double.doubleToRawLongBits(a + b); tag[sp] = VmTypeKind.DOUBLE; sp++
            }
            0x67 -> {
                val b = java.lang.Double.longBitsToDouble(prim[--sp])
                val a = java.lang.Double.longBitsToDouble(prim[--sp])
                prim[sp] = java.lang.Double.doubleToRawLongBits(a - b); tag[sp] = VmTypeKind.DOUBLE; sp++
            }
            0x6B -> {
                val b = java.lang.Double.longBitsToDouble(prim[--sp])
                val a = java.lang.Double.longBitsToDouble(prim[--sp])
                prim[sp] = java.lang.Double.doubleToRawLongBits(a * b); tag[sp] = VmTypeKind.DOUBLE; sp++
            }
            0x6F -> {
                val b = java.lang.Double.longBitsToDouble(prim[--sp])
                val a = java.lang.Double.longBitsToDouble(prim[--sp])
                prim[sp] = java.lang.Double.doubleToRawLongBits(a / b); tag[sp] = VmTypeKind.DOUBLE; sp++
            }
            0x73 -> {
                val b = java.lang.Double.longBitsToDouble(prim[--sp])
                val a = java.lang.Double.longBitsToDouble(prim[--sp])
                prim[sp] = java.lang.Double.doubleToRawLongBits(a % b); tag[sp] = VmTypeKind.DOUBLE; sp++
            }
            0x77 -> {
                val a = java.lang.Double.longBitsToDouble(prim[sp - 1])
                prim[sp - 1] = java.lang.Double.doubleToRawLongBits(-a)
            }
            0x85 -> { prim[sp - 1] = prim[sp - 1].toInt().toLong(); tag[sp - 1] = VmTypeKind.LONG }
            0x86 -> { prim[sp - 1] = java.lang.Float.floatToRawIntBits(prim[sp - 1].toInt().toFloat()).toLong(); tag[sp - 1] = VmTypeKind.FLOAT }
            0x87 -> { prim[sp - 1] = java.lang.Double.doubleToRawLongBits(prim[sp - 1].toInt().toDouble()); tag[sp - 1] = VmTypeKind.DOUBLE }
            0x88 -> { prim[sp - 1] = prim[sp - 1].toInt().toLong(); tag[sp - 1] = VmTypeKind.INT }
            0x89 -> { prim[sp - 1] = java.lang.Float.floatToRawIntBits(prim[sp - 1].toFloat()).toLong(); tag[sp - 1] = VmTypeKind.FLOAT }
            0x8A -> { prim[sp - 1] = java.lang.Double.doubleToRawLongBits(prim[sp - 1].toDouble()); tag[sp - 1] = VmTypeKind.DOUBLE }
            0x8B -> { prim[sp - 1] = java.lang.Float.intBitsToFloat(prim[sp - 1].toInt()).toInt().toLong(); tag[sp - 1] = VmTypeKind.INT }
            0x8C -> { prim[sp - 1] = java.lang.Float.intBitsToFloat(prim[sp - 1].toInt()).toLong(); tag[sp - 1] = VmTypeKind.LONG }
            0x8D -> { prim[sp - 1] = java.lang.Double.doubleToRawLongBits(java.lang.Float.intBitsToFloat(prim[sp - 1].toInt()).toDouble()); tag[sp - 1] = VmTypeKind.DOUBLE }
            0x8E -> { prim[sp - 1] = java.lang.Double.longBitsToDouble(prim[sp - 1]).toInt().toLong(); tag[sp - 1] = VmTypeKind.INT }
            0x8F -> { prim[sp - 1] = java.lang.Double.longBitsToDouble(prim[sp - 1]).toLong(); tag[sp - 1] = VmTypeKind.LONG }
            0x90 -> { prim[sp - 1] = java.lang.Float.floatToRawIntBits(java.lang.Double.longBitsToDouble(prim[sp - 1]).toFloat()).toLong(); tag[sp - 1] = VmTypeKind.FLOAT }
            0x95, 0x96 -> {
                val b = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                val a = java.lang.Float.intBitsToFloat(prim[--sp].toInt())
                prim[sp] = (if (a.isNaN() || b.isNaN()) (if (op == 0x96) 1 else -1) else a.compareTo(b)).toLong()
                tag[sp] = VmTypeKind.INT; sp++
            }
            0x97, 0x98 -> {
                val b = java.lang.Double.longBitsToDouble(prim[--sp])
                val a = java.lang.Double.longBitsToDouble(prim[--sp])
                prim[sp] = (if (a.isNaN() || b.isNaN()) (if (op == 0x98) 1 else -1) else a.compareTo(b)).toLong()
                tag[sp] = VmTypeKind.INT; sp++
            }
        }
        return sp
    }

    private fun execAllocCastOp(
        op: Int,
        argAVal: Int,
        objMeta: Any?,
        slab: ThreadEvalSlab,
        spIn: Int,
        stackBase: Int,
        hasExHandlers: Boolean
    ): Int {
        var sp = spIn
        when (op) {
            0xBB -> { // new
                val clsName = (objMeta as? String) ?: "java/lang/Object"
                ensureClassInitialized(clsName)
                slab.ref[sp] = newVmObject(clsName)
                slab.tag[sp] = VmTypeKind.REF
                sp++
            }
            0xBC -> { // newarray
                val rawLen = slab.prim[--sp].toInt()
                if (rawLen < 0) throw VmThrowable(VmObject("java/lang/NegativeArraySizeException"))
                val maxCap = if (argAVal == 8) 8_388_608 else 2_097_152
                val len = rawLen.coerceAtMost(maxCap)
                slab.ref[sp] = try {
                    when (argAVal) {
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
                slab.tag[sp] = VmTypeKind.REF
                sp++
            }
            0xBD -> { // anewarray
                val rawLen = slab.prim[--sp].toInt()
                if (rawLen < 0) throw VmThrowable(VmObject("java/lang/NegativeArraySizeException"))
                val len = rawLen.coerceAtMost(2_097_152)
                slab.ref[sp] = try {
                    arrayOfNulls<Any>(len)
                } catch (_: OutOfMemoryError) {
                    throw VmThrowable(VmObject("java/lang/OutOfMemoryError"))
                }
                slab.tag[sp] = VmTypeKind.REF
                sp++
            }
            0xC0 -> { // checkcast
                if (hasExHandlers && sp > stackBase) {
                    val obj = slab.ref[sp - 1]
                    if (obj != null) {
                        val targetType = (objMeta as? String) ?: "java/lang/Object"
                        if (!matchesType(obj, targetType)) {
                            throw VmThrowable(VmObject("java/lang/ClassCastException").apply {
                                setField("message", "Cannot cast to $targetType")
                            })
                        }
                    }
                }
            }
            0xC1 -> { // instanceof
                val targetType = (objMeta as? String) ?: "java/lang/Object"
                val obj = slab.ref[--sp]
                slab.prim[sp] = if (obj != null && matchesType(obj, targetType)) 1L else 0L
                slab.tag[sp] = VmTypeKind.INT
                sp++
            }
            0xC5 -> { // multianewarray
                val typeName = (objMeta as? String) ?: "[Ljava/lang/Object;"
                val counts = IntArray(argAVal)
                for (d in argAVal - 1 downTo 0) counts[d] = slab.prim[--sp].toInt().coerceIn(0, 131072)
                slab.ref[sp] = try {
                    createMultiArray(typeName, counts, 0)
                } catch (_: OutOfMemoryError) {
                    throw VmThrowable(VmObject("java/lang/OutOfMemoryError"))
                }
                slab.tag[sp] = VmTypeKind.REF
                sp++
            }
        }
        return sp
    }

    private fun matchesType(obj: Any, targetType: String): Boolean = when (obj) {
        is VmObject -> obj.className === targetType || obj.className == targetType || isSubclassOf(obj.className, targetType)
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

    private fun execInvoke(
        op: Int,
        m: ResolvedMember,
        slab: ThreadEvalSlab,
        spIn: Int,
        frameEnd: Int,
        depth: Int,
        unlimitedSteps: Boolean,
        hasExHandlers: Boolean
    ): Int {
        val isStatic = op == 0xB8
        val isSpecial = op == 0xB7
        val totalArgs = m.argCount + if (isStatic) 0 else 1
        val argsStart = spIn - totalArgs
        var sp = argsStart

        if (isStatic && !m.ownerInitialized) {
            ensureClassInitialized(m.owner)
            m.ownerInitialized = true
        }

        if (isStatic || isSpecial) {
            if (!m.cachedDirectResolved) {
                resolveDirectCallTarget(m)
            }
            val targetMethod = m.cachedDirectMethod
            if (targetMethod != null) {
                invokeBytecodeFromSlab(
                    targetCls = m.cachedDirectClass!!,
                    targetMethod = targetMethod,
                    slab = slab,
                    argsStart = argsStart,
                    calleeBase = frameEnd,
                    isStatic = isStatic,
                    depth = depth + 1,
                    unlimitedSteps = unlimitedSteps
                )
                if (!m.isVoidReturn) {
                    slab.prim[sp] = slab.retPrim
                    slab.ref[sp] = slab.retRef
                    slab.tag[sp] = m.returnKind
                    sp++
                }
            } else {
                val fastId = m.fastNativeId
                if (!probeMode && fastId != FastNativeId.NONE &&
                    tryInvokeFastNative(fastId, slab.prim, slab.ref, slab.tag, argsStart, sp)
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
                    if (!m.isVoidReturn) {
                        pushBoxedResult(slab.prim, slab.ref, slab.tag, sp, m.returnKind, res)
                        sp++
                    }
                }
            }
            return sp
        }

        // invokevirtual (0xB6) or invokeinterface (0xB9)
        val recv = slab.ref[argsStart]
        if (recv == null) {
            if (hasExHandlers) throw npe()
            if (!m.isVoidReturn) {
                slab.prim[sp] = 0L; slab.ref[sp] = null; slab.tag[sp] = m.returnKind; sp++
            }
            return sp
        }

        val fastId = m.fastNativeId
        if (recv is VmObject) {
            // Fast path for final engine graphics/image objects (never subclassed in J2ME JARs)
            if (!probeMode && fastId != FastNativeId.NONE &&
                (recv is VmGraphics || recv is VmMidpImage) &&
                tryInvokeFastNative(fastId, slab.prim, slab.ref, slab.tag, argsStart, sp)
            ) {
                if (!m.isVoidReturn) sp++
                return sp
            }

            val recvClsName = recv.className
            var targetCls: ParsedClassFile? = null
            var targetMethod: ParsedMethod? = null
            var nativeOwner: String? = null

            if (m.icReceiverClass === recvClsName || m.icReceiverClass == recvClsName) {
                targetCls = m.icTargetClass
                targetMethod = m.icTargetMethod
                nativeOwner = m.icNativeOwner
            } else if (m.icReceiverClass2 === recvClsName || m.icReceiverClass2 == recvClsName) {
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
                if (!m.isVoidReturn) {
                    slab.prim[sp] = slab.retPrim
                    slab.ref[sp] = slab.retRef
                    slab.tag[sp] = m.returnKind
                    sp++
                }
            } else if (!probeMode && fastId != FastNativeId.NONE &&
                tryInvokeFastNative(fastId, slab.prim, slab.ref, slab.tag, argsStart, sp)
            ) {
                if (!m.isVoidReturn) sp++
            } else {
                val res = invokeNativeFromSlab(
                    owner = nativeOwner ?: recvClsName,
                    declaredOwner = m.owner,
                    m = m,
                    slab = slab,
                    argsStart = argsStart,
                    isStatic = false
                )
                if (!m.isVoidReturn) {
                    pushBoxedResult(slab.prim, slab.ref, slab.tag, sp, m.returnKind, res)
                    sp++
                }
            }
        } else {
            // Host/native receiver (String, arrays, etc.)
            if (!probeMode && fastId != FastNativeId.NONE &&
                tryInvokeFastNative(fastId, slab.prim, slab.ref, slab.tag, argsStart, sp)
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
                if (!m.isVoidReturn) {
                    pushBoxedResult(slab.prim, slab.ref, slab.tag, sp, m.returnKind, res)
                    sp++
                }
            }
        }
        return sp
    }

    private fun truncateFieldValue(raw: Long, storage: Byte): Long = when (storage) {
        VmFieldStorage.BYTE -> raw.toInt().toByte().toInt().toLong()
        VmFieldStorage.SHORT -> raw.toInt().toShort().toInt().toLong()
        VmFieldStorage.CHAR -> (raw.toInt() and 0xFFFF).toLong()
        VmFieldStorage.BOOLEAN -> (raw.toInt() and 1).toLong()
        else -> raw
    }

    /**
     * Zero-boxing, zero-allocation fast path for the hottest MIDP Graphics, DirectGraphics,
     * Canvas/GameCanvas, Image, Math, System, String, StringBuffer, Vector, Stream, and Thread calls.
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
                    img.blitTo(g.fb, 0, 0, img.width, img.height, 0, dx, dy)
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
                    img.blitTo(g.fb, 0, 0, img.width, img.height, transform, dx, dy)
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
                    img.blitTo(g.fb, sx, sy, w, h, transform, dx, dy)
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
            FastNativeId.DG_DRAW_PIXELS_SHORT -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                val px = ref[argsStart + 1] as? ShortArray ?: return true
                val transparency = prim[argsStart + 2].toInt() != 0
                val offset = prim[argsStart + 3].toInt()
                val scan = prim[argsStart + 4].toInt()
                val x = prim[argsStart + 5].toInt()
                val y = prim[argsStart + 6].toInt()
                val w = prim[argsStart + 7].toInt()
                val h = prim[argsStart + 8].toInt()
                val transform = MidpNativeBridge.nokiaManipulationToTransform(prim[argsStart + 9].toInt())
                val format = prim[argsStart + 10].toInt()
                bridge.drawNokiaShortPixels(g.fb, px, transparency, offset, scan, x, y, w, h, transform, format)
                return true
            }
            FastNativeId.DG_DRAW_PIXELS_INT -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                val px = ref[argsStart + 1] as? IntArray ?: return true
                val format = prim[argsStart + 10].toInt()
                val transparency = (prim[argsStart + 2].toInt() != 0) && format != 888
                val transform = MidpNativeBridge.nokiaManipulationToTransform(prim[argsStart + 9].toInt())
                g.fb.drawRGB(
                    rgbData = px,
                    offset = prim[argsStart + 3].toInt(),
                    scanlength = prim[argsStart + 4].toInt(),
                    x = prim[argsStart + 5].toInt(),
                    y = prim[argsStart + 6].toInt(),
                    w = prim[argsStart + 7].toInt(),
                    h = prim[argsStart + 8].toInt(),
                    processAlpha = transparency,
                    transform = transform
                )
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
            FastNativeId.G_GET_COLOR -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                prim[sp] = (g.fb.currentColor and 0x00FFFFFF).toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.G_DRAW_ARC -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.drawArc(
                    prim[argsStart + 1].toInt(), prim[argsStart + 2].toInt(),
                    prim[argsStart + 3].toInt(), prim[argsStart + 4].toInt(),
                    prim[argsStart + 5].toInt(), prim[argsStart + 6].toInt()
                )
                return true
            }
            FastNativeId.G_FILL_ARC -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.fillArc(
                    prim[argsStart + 1].toInt(), prim[argsStart + 2].toInt(),
                    prim[argsStart + 3].toInt(), prim[argsStart + 4].toInt(),
                    prim[argsStart + 5].toInt(), prim[argsStart + 6].toInt()
                )
                return true
            }
            FastNativeId.G_DRAW_ROUND_RECT -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.drawRoundRect(
                    prim[argsStart + 1].toInt(), prim[argsStart + 2].toInt(),
                    prim[argsStart + 3].toInt(), prim[argsStart + 4].toInt(),
                    prim[argsStart + 5].toInt(), prim[argsStart + 6].toInt()
                )
                return true
            }
            FastNativeId.G_FILL_ROUND_RECT -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.fillRoundRect(
                    prim[argsStart + 1].toInt(), prim[argsStart + 2].toInt(),
                    prim[argsStart + 3].toInt(), prim[argsStart + 4].toInt(),
                    prim[argsStart + 5].toInt(), prim[argsStart + 6].toInt()
                )
                return true
            }
            FastNativeId.G_DRAW_STRING -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                val str = (ref[argsStart + 1] as? String) ?: return false
                g.fb.drawTextAnchored(
                    str,
                    prim[argsStart + 2].toInt(),
                    prim[argsStart + 3].toInt(),
                    prim[argsStart + 4].toInt(),
                    g.font.scale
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
            FastNativeId.CANVAS_REPAINT_0 -> {
                requestRepaint()
                return true
            }
            FastNativeId.CANVAS_REPAINT_4 -> {
                requestRepaint(
                    prim[argsStart + 1].toInt(),
                    prim[argsStart + 2].toInt(),
                    prim[argsStart + 3].toInt(),
                    prim[argsStart + 4].toInt()
                )
                return true
            }
            FastNativeId.CANVAS_SERVICE_REPAINTS -> {
                servicePendingRepaint()
                return true
            }
            FastNativeId.CANVAS_GET_WIDTH -> {
                prim[sp] = screenWidth.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.CANVAS_GET_HEIGHT -> {
                prim[sp] = screenHeight.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.GC_GET_KEY_STATES -> {
                prim[sp] = getGameCanvasKeyStates().toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.GC_FLUSH_GRAPHICS_0 -> {
                flushGameCanvas()
                return true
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
                prim[sp] = (if (idx >= 0 && idx < s.length) s[idx].code else 0).toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.STR_EQUALS -> {
                val s = ref[argsStart] as? String ?: return false
                val other = ref[argsStart + 1]
                val otherStr = when (other) {
                    is String -> other
                    is VmObject -> if (other.className == "java/lang/String") (other.getField("__str") as? String ?: "") else null
                    else -> null
                }
                prim[sp] = if (otherStr != null && s == otherStr) 1L else 0L; tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.STR_SUBSTRING_1 -> {
                val s = ref[argsStart] as? String ?: return false
                val start = prim[argsStart + 1].toInt().coerceIn(0, s.length)
                ref[sp] = s.substring(start); tag[sp] = VmTypeKind.REF; return true
            }
            FastNativeId.STR_SUBSTRING_2 -> {
                val s = ref[argsStart] as? String ?: return false
                val start = prim[argsStart + 1].toInt().coerceIn(0, s.length)
                val end = prim[argsStart + 2].toInt().coerceIn(start, s.length)
                ref[sp] = s.substring(start, end); tag[sp] = VmTypeKind.REF; return true
            }
            FastNativeId.SB_APPEND_STR -> {
                val self = ref[argsStart] as? VmObject ?: return false
                val sb = self.getField("__sb") as? StringBuilder ?: return false
                val arg = ref[argsStart + 1]
                val str = when (arg) {
                    null -> "null"
                    is String -> arg
                    is VmObject -> (arg.getField("__str") as? String) ?: return false
                    else -> arg.toString()
                }
                sb.append(str)
                ref[sp] = self; tag[sp] = VmTypeKind.REF; return true
            }
            FastNativeId.SB_APPEND_INT -> {
                val self = ref[argsStart] as? VmObject ?: return false
                val sb = self.getField("__sb") as? StringBuilder ?: return false
                sb.append(prim[argsStart + 1].toInt())
                ref[sp] = self; tag[sp] = VmTypeKind.REF; return true
            }
            FastNativeId.SB_APPEND_CHAR -> {
                val self = ref[argsStart] as? VmObject ?: return false
                val sb = self.getField("__sb") as? StringBuilder ?: return false
                sb.append(prim[argsStart + 1].toInt().toChar())
                ref[sp] = self; tag[sp] = VmTypeKind.REF; return true
            }
            FastNativeId.SB_TO_STRING -> {
                val self = ref[argsStart] as? VmObject ?: return false
                val sb = self.getField("__sb") as? StringBuilder ?: return false
                ref[sp] = sb.toString(); tag[sp] = VmTypeKind.REF; return true
            }
            FastNativeId.SB_SET_LENGTH -> {
                val self = ref[argsStart] as? VmObject ?: return false
                val sb = self.getField("__sb") as? StringBuilder ?: return false
                sb.setLength(prim[argsStart + 1].toInt().coerceAtLeast(0))
                return true
            }
            FastNativeId.SB_LENGTH -> {
                val self = ref[argsStart] as? VmObject ?: return false
                val sb = self.getField("__sb") as? StringBuilder ?: return false
                prim[sp] = sb.length.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.VEC_SIZE -> {
                val self = ref[argsStart] as? VmObject ?: return false
                val vec = self.getField("__vec") as? java.util.Vector<*> ?: return false
                prim[sp] = vec.size.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.VEC_ELEMENT_AT -> {
                val self = ref[argsStart] as? VmObject ?: return false
                val vec = self.getField("__vec") as? java.util.Vector<*> ?: return false
                val idx = prim[argsStart + 1].toInt()
                ref[sp] = if (idx >= 0 && idx < vec.size) vec.elementAt(idx) else null
                tag[sp] = VmTypeKind.REF; return true
            }
            FastNativeId.VEC_ADD_ELEMENT -> {
                val self = ref[argsStart] as? VmObject ?: return false
                @Suppress("UNCHECKED_CAST")
                val vec = self.getField("__vec") as? java.util.Vector<Any?> ?: return false
                vec.addElement(ref[argsStart + 1])
                return true
            }
            FastNativeId.DIS_READ_BYTE -> {
                val dis = (ref[argsStart] as? VmObject)?.getField("__stream") as? java.io.DataInputStream ?: return false
                val b = try { dis.readByte().toInt() } catch (_: Throwable) { return false }
                prim[sp] = b.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.DIS_READ_UBYTE -> {
                val dis = (ref[argsStart] as? VmObject)?.getField("__stream") as? java.io.DataInputStream ?: return false
                val b = try { dis.readUnsignedByte() } catch (_: Throwable) { return false }
                prim[sp] = b.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.DIS_READ_SHORT -> {
                val dis = (ref[argsStart] as? VmObject)?.getField("__stream") as? java.io.DataInputStream ?: return false
                val s = try { dis.readShort().toInt() } catch (_: Throwable) { return false }
                prim[sp] = s.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.DIS_READ_USHORT -> {
                val dis = (ref[argsStart] as? VmObject)?.getField("__stream") as? java.io.DataInputStream ?: return false
                val s = try { dis.readUnsignedShort() } catch (_: Throwable) { return false }
                prim[sp] = s.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.DIS_READ_INT -> {
                val dis = (ref[argsStart] as? VmObject)?.getField("__stream") as? java.io.DataInputStream ?: return false
                val v = try { dis.readInt() } catch (_: Throwable) { return false }
                prim[sp] = v.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.DIS_READ_BOOL -> {
                val dis = (ref[argsStart] as? VmObject)?.getField("__stream") as? java.io.DataInputStream ?: return false
                val v = try { if (dis.readBoolean()) 1L else 0L } catch (_: Throwable) { return false }
                prim[sp] = v; tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.BAIS_READ_0 -> {
                val ins = (ref[argsStart] as? VmObject)?.getField("__stream") as? java.io.InputStream ?: return false
                val v = try { ins.read() } catch (_: Throwable) { return false }
                prim[sp] = v.toLong(); tag[sp] = VmTypeKind.INT; return true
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
            FastNativeId.THREAD_SLEEP -> {
                val raw = prim[argsStart]
                if (raw <= 0L) {
                    Thread.yield()
                } else {
                    runCatching { Thread.sleep(raw.coerceIn(1L, 10_000L)) }
                }
                return true
            }
            FastNativeId.OBJ_INIT, FastNativeId.SYS_GC -> return true
            FastNativeId.DU_GET_DIRECT_GRAPHICS -> {
                ref[sp] = ref[argsStart]; tag[sp] = VmTypeKind.REF; return true
            }
            FastNativeId.G_SET_FONT -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                (ref[argsStart + 1] as? VmFont)?.let { g.font = it }
                return true
            }
            FastNativeId.G_GET_FONT -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                ref[sp] = g.font; tag[sp] = VmTypeKind.REF; return true
            }
            FastNativeId.G_COPY_AREA -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.copyArea(
                    xSrc = prim[argsStart + 1].toInt(),
                    ySrc = prim[argsStart + 2].toInt(),
                    w = prim[argsStart + 3].toInt(),
                    h = prim[argsStart + 4].toInt(),
                    xDest = prim[argsStart + 5].toInt(),
                    yDest = prim[argsStart + 6].toInt(),
                    anchor = prim[argsStart + 7].toInt()
                )
                return true
            }
            FastNativeId.G_DRAW_SUBSTRING -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                val str = ref[argsStart + 1] as? String ?: return false
                val off = prim[argsStart + 2].toInt().coerceIn(0, str.length)
                val len = prim[argsStart + 3].toInt().coerceIn(0, str.length - off)
                g.fb.drawTextAnchored(
                    str.substring(off, off + len),
                    prim[argsStart + 4].toInt(),
                    prim[argsStart + 5].toInt(),
                    prim[argsStart + 6].toInt(),
                    g.font.scale
                )
                return true
            }
            FastNativeId.G_DRAW_CHAR -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.drawTextAnchored(
                    prim[argsStart + 1].toInt().toChar().toString(),
                    prim[argsStart + 2].toInt(),
                    prim[argsStart + 3].toInt(),
                    prim[argsStart + 4].toInt(),
                    g.font.scale
                )
                return true
            }
            FastNativeId.DG_FILL_TRIANGLE -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                g.fb.fillTriangle(
                    prim[argsStart + 1].toInt(), prim[argsStart + 2].toInt(),
                    prim[argsStart + 3].toInt(), prim[argsStart + 4].toInt(),
                    prim[argsStart + 5].toInt(), prim[argsStart + 6].toInt(),
                    prim[argsStart + 7].toInt()
                )
                return true
            }
            FastNativeId.DG_FILL_POLYGON -> {
                val g = ref[argsStart] as? VmGraphics ?: return false
                val xs = ref[argsStart + 1] as? IntArray ?: return true
                val xOff = prim[argsStart + 2].toInt()
                val ys = ref[argsStart + 3] as? IntArray ?: return true
                val yOff = prim[argsStart + 4].toInt()
                val n = prim[argsStart + 5].toInt()
                if (n >= 3) {
                    g.fb.fillPolygon(xs, xOff, ys, yOff, n, prim[argsStart + 6].toInt())
                }
                return true
            }
            FastNativeId.IMG_CREATE_RGB -> {
                val rgb = ref[argsStart] as? IntArray ?: IntArray(0)
                val w = prim[argsStart + 1].toInt().coerceAtLeast(1)
                val h = prim[argsStart + 2].toInt().coerceAtLeast(1)
                val processAlpha = prim[argsStart + 3].toInt() != 0
                val copy = IntArray(w * h)
                val count = minOf(copy.size, rgb.size)
                if (processAlpha) {
                    System.arraycopy(rgb, 0, copy, 0, count)
                } else {
                    val opaqueMask = 0xFF shl 24
                    var i = 0
                    while (i < count) {
                        copy[i] = rgb[i] or opaqueMask
                        i++
                    }
                }
                ref[sp] = VmMidpImage(w, h, copy, null, isFullyOpaque = !processAlpha)
                tag[sp] = VmTypeKind.REF
                return true
            }
            FastNativeId.STR_INDEX_OF_CH_1 -> {
                val s = ref[argsStart] as? String ?: return false
                prim[sp] = s.indexOf(prim[argsStart + 1].toInt().toChar()).toLong()
                tag[sp] = VmTypeKind.INT
                return true
            }
            FastNativeId.STR_INDEX_OF_CH_2 -> {
                val s = ref[argsStart] as? String ?: return false
                prim[sp] = s.indexOf(prim[argsStart + 1].toInt().toChar(), prim[argsStart + 2].toInt()).toLong()
                tag[sp] = VmTypeKind.INT
                return true
            }
            FastNativeId.IS_READ_BYTES_3 -> {
                val ins = (ref[argsStart] as? VmObject)?.getField("__stream") as? java.io.InputStream ?: return false
                val buf = ref[argsStart + 1] as? ByteArray ?: return false
                val off = prim[argsStart + 2].toInt()
                val len = prim[argsStart + 3].toInt()
                val read = try { ins.read(buf, off, len) } catch (_: Throwable) { return false }
                prim[sp] = read.toLong(); tag[sp] = VmTypeKind.INT; return true
            }
            FastNativeId.IS_SKIP -> {
                val ins = (ref[argsStart] as? VmObject)?.getField("__stream") as? java.io.InputStream ?: return false
                val skipped = try { ins.skip(prim[argsStart + 1]) } catch (_: Throwable) { return false }
                prim[sp] = skipped; tag[sp] = VmTypeKind.LONG; return true
            }
            FastNativeId.CANVAS_GET_GAME_ACTION -> {
                prim[sp] = inputProfile.toGameAction(prim[argsStart + 1].toInt()).toLong()
                tag[sp] = VmTypeKind.INT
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

        var src = argsStart
        var dst = calleeBase
        if (!isStatic) {
            ref[dst] = ref[src]
            src++
            dst++
        }
        val paramKinds = targetMethod.paramKinds
        if (targetMethod.hasNoCat2Params) {
            for (i in paramKinds.indices) {
                if (paramKinds[i] == VmTypeKind.REF) {
                    ref[dst] = ref[src]
                } else {
                    prim[dst] = prim[src]
                }
                src++
                dst++
            }
        } else {
            for (i in paramKinds.indices) {
                val k = paramKinds[i]
                if (k == VmTypeKind.REF) {
                    ref[dst] = ref[src]
                    dst++
                } else {
                    prim[dst] = prim[src]
                    dst += if (k == VmTypeKind.LONG || k == VmTypeKind.DOUBLE) 2 else 1
                }
                src++
            }
        }

        executeMethodSlab(
            cls = targetCls,
            method = targetMethod,
            slab = slab,
            frameBaseIn = calleeBase,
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
