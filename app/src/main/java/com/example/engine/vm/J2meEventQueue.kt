package com.example.engine.vm

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * J2ME-Loader-style serialized MIDP 2.0 Event Queue (`javax.microedition.lcdui.event.EventQueue`).
 *
 * Keeps the core Input + Lifecycle + Coalesced Paint queue strictly serialized on [eventThread],
 * while isolating `MIDlet.startApp()` ([starterThread]) and `Display.callSerially(Runnable)`
 * ([serialThread]) so games that run blocking loops inside `startApp()` or `callSerially(this)`
 * (common in Gameloft titles such as Assassin's Creed III) can NEVER freeze or starve keypad input.
 */
class J2meEventQueue(
    private val threadName: String,
    private val vm: JvmInterpreter
) {
    private data class KeyEvent(val keyCode: Int, val pressed: Boolean, val raw: Boolean = false)

    private data class HeldKeyState(
        val keyCode: Int,
        val raw: Boolean,
        val pressedAtMs: Long,
        val pressedPaintEpoch: Long,
        var nextRepeatAtMs: Long
    )

    private data class DeferredRelease(
        val keyCode: Int,
        val raw: Boolean,
        val pressedAtMs: Long,
        val pressedPaintEpoch: Long
    )

    private val running = AtomicBoolean(false)
    private val keyQueue = ConcurrentLinkedQueue<KeyEvent>()
    private val heldKeys = ConcurrentHashMap<Int, HeldKeyState>()
    private val deferredReleases = ConcurrentHashMap<Int, DeferredRelease>()
    private val paintEpoch = AtomicLong(0L)
    private val paintWaitMonitor = Object()
    private var isPainting = false

    @Volatile
    private var eventThread: Thread? = null

    @Volatile
    private var starterThread: Thread? = null

    @Volatile
    private var serialThread: Thread? = null

    fun start(entryMidletClass: String) {
        if (!running.compareAndSet(false, true)) return
        keyQueue.clear()
        heldKeys.clear()
        deferredReleases.clear()

        // 1. Start the fast serialized Input + Lifecycle + Paint EventQueue FIRST so controls
        //    are responsive immediately and never blocked by startApp() or callSerially() loops.
        eventThread = Thread(
            null,
            {
                while (running.get() && vm.isRunning()) {
                    var didWork = false
                    val now = System.currentTimeMillis()
                    val curEpoch = paintEpoch.get()

                    // 1a. Flush any deferred quick-tap releases whose minimum 1-frame hold has elapsed
                    if (deferredReleases.isNotEmpty()) {
                        val iter = deferredReleases.entries.iterator()
                        while (iter.hasNext()) {
                            val entry = iter.next()
                            val d = entry.value
                            val elapsed = now - d.pressedAtMs
                            val frameAdvanced = curEpoch > d.pressedPaintEpoch
                            if ((frameAdvanced && elapsed >= MIN_TAP_HOLD_WITH_FRAME_MS) ||
                                elapsed >= MAX_TAP_HOLD_MS
                            ) {
                                iter.remove()
                                didWork = true
                                try {
                                    vm.dispatchKeyReleased(d.keyCode, d.raw)
                                } catch (_: Throwable) {
                                }
                            }
                        }
                    }

                    // 1b. Drain queued input events with quick-tap release latching so fast taps
                    //     are NEVER swallowed before the game's next tick/paint observes keyPressed.
                    var inputCount = 0
                    while (inputCount++ < 64 && running.get() && vm.isRunning()) {
                        val ev = keyQueue.poll() ?: break
                        didWork = true
                        try {
                            val evNow = System.currentTimeMillis()
                            val evEpoch = paintEpoch.get()
                            if (ev.pressed) {
                                // If the user rapidly double-taps while a prior release is deferred,
                                // emit the pending release first so the new press registers cleanly.
                                val prevDeferred = deferredReleases.remove(ev.keyCode)
                                if (prevDeferred != null) {
                                    vm.dispatchKeyReleased(prevDeferred.keyCode, prevDeferred.raw)
                                }
                                heldKeys[ev.keyCode] = HeldKeyState(
                                    keyCode = ev.keyCode,
                                    raw = ev.raw,
                                    pressedAtMs = evNow,
                                    pressedPaintEpoch = evEpoch,
                                    nextRepeatAtMs = evNow + INITIAL_REPEAT_DELAY_MS
                                )
                                vm.dispatchKeyPressed(ev.keyCode, ev.raw)
                            } else {
                                val held = heldKeys.remove(ev.keyCode)
                                val elapsed = if (held != null) evNow - held.pressedAtMs else MAX_TAP_HOLD_MS
                                val frameAdvanced = held == null || evEpoch > held.pressedPaintEpoch
                                if ((frameAdvanced && elapsed >= MIN_TAP_HOLD_WITH_FRAME_MS) ||
                                    elapsed >= MAX_TAP_HOLD_MS
                                ) {
                                    deferredReleases.remove(ev.keyCode)
                                    vm.dispatchKeyReleased(ev.keyCode, ev.raw)
                                } else {
                                    deferredReleases[ev.keyCode] = DeferredRelease(
                                        keyCode = ev.keyCode,
                                        raw = ev.raw,
                                        pressedAtMs = held!!.pressedAtMs,
                                        pressedPaintEpoch = held.pressedPaintEpoch
                                    )
                                }
                            }
                        } catch (_: Throwable) {
                        }
                    }

                    // 2. Fire MIDP Canvas.keyRepeated(keyCode) for held buttons (J2ME-Loader behavior)
                    if (heldKeys.isNotEmpty() && running.get() && vm.isRunning()) {
                        val repNow = System.currentTimeMillis()
                        for (held in heldKeys.values) {
                            if (repNow >= held.nextRepeatAtMs) {
                                held.nextRepeatAtMs = repNow + REPEAT_INTERVAL_MS
                                didWork = true
                                try {
                                    vm.dispatchKeyRepeated(held.keyCode, held.raw)
                                } catch (_: Throwable) {
                                }
                            }
                        }
                    }

                    // 3. Drain Displayable lifecycle callbacks (hideNotify, sizeChanged, showNotify)
                    if (running.get() && vm.isRunning() && vm.hasPendingLifecycleWork()) {
                        didWork = true
                        vm.drainLifecycleQueue()
                    }

                    // 4. Service coalesced Canvas.repaint() requests and notify serviceRepaints() waiters
                    if (running.get() && vm.isRunning() && vm.hasPendingRepaint()) {
                        didWork = true
                        synchronized(paintWaitMonitor) { isPainting = true }
                        try {
                            vm.serviceRepaintFromEventQueue()
                        } catch (_: Throwable) {
                        } finally {
                            signalPaintCompleted()
                        }
                    }

                    if (!didWork && keyQueue.isEmpty() && running.get() && vm.isRunning()) {
                        val waitMs = when {
                            deferredReleases.isNotEmpty() -> 8L
                            heldKeys.isNotEmpty() -> 12L
                            else -> 20L
                        }
                        vm.awaitEventSignal(waitMs) { keyQueue.isNotEmpty() }
                    }
                }
                signalPaintCompleted()
            },
            threadName,
            4L * 1024L * 1024L
        ).apply {
            isDaemon = true
            setUncaughtExceptionHandler { _, _ -> }
            start()
        }

        // 2. Dedicated Display.callSerially(Runnable) pump so infinite callSerially game loops
        //    execute freely without ever starving keyPressed/keyReleased or repaint().
        serialThread = Thread(
            null,
            {
                while (running.get() && vm.isRunning()) {
                    if (vm.hasPendingRepaint() || isPaintingNow()) {
                        serviceRepaintsBarrier()
                    }
                    if (!vm.pollAndRunNextSerialTask()) {
                        vm.awaitSerialSignal(25L)
                    }
                }
            },
            "$threadName-Serial",
            4L * 1024L * 1024L
        ).apply {
            isDaemon = true
            setUncaughtExceptionHandler { _, _ -> }
            start()
        }

        // 3. Dedicated MIDlet bootstrapper (matches J2ME-Loader's separate startApp lifecycle)
        starterThread = Thread(
            null,
            {
                try {
                    vm.loadAndStart(entryMidletClass)
                } catch (_: Throwable) {
                    // Isolate uncaught VM errors/OOM during heavy game boot
                }
            },
            "$threadName-Start",
            4L * 1024L * 1024L
        ).apply {
            isDaemon = true
            setUncaughtExceptionHandler { _, _ -> }
            start()
        }
    }

    fun postKeyPressed(keyCode: Int, raw: Boolean = false) {
        if (!running.get()) return
        // Immediately set GameCanvas.getKeyStates() bitmask + MIDP tap latch for 0ms response
        vm.updateKeyBitmaskImmediate(keyCode, pressed = true)
        keyQueue.offer(KeyEvent(keyCode, pressed = true, raw = raw))
        vm.notifyEventLoop()
    }

    fun postKeyReleased(keyCode: Int, raw: Boolean = false) {
        if (!running.get()) return
        // GameCanvas.getKeyStates() has its own MIDP latchedKeyStateMask for short taps;
        // clear live bitmask immediately while deferring Canvas.keyReleased() by >=1 frame on eventThread.
        vm.updateKeyBitmaskImmediate(keyCode, pressed = false)
        keyQueue.offer(KeyEvent(keyCode, pressed = false, raw = raw))
        vm.notifyEventLoop()
    }

    fun clearHeldKeys() {
        for (code in heldKeys.keys.toList()) {
            vm.updateKeyBitmaskImmediate(code, pressed = false)
            keyQueue.offer(KeyEvent(code, pressed = false))
        }
        for (code in deferredReleases.keys.toList()) {
            vm.updateKeyBitmaskImmediate(code, pressed = false)
        }
        heldKeys.clear()
        deferredReleases.clear()
        vm.notifyEventLoop()
    }

    fun isEventThread(): Boolean = Thread.currentThread() === eventThread

    private fun isPaintingNow(): Boolean = synchronized(paintWaitMonitor) { isPainting }

    /**
     * J2ME-Loader-style `Canvas.serviceRepaints()` barrier:
     * - If called from the EventQueue thread itself, paints inline to prevent self-deadlock.
     * - If called from a game worker/serial thread while a repaint is pending or in flight,
     *   wakes the EventQueue thread and waits until the next paint epoch completes (bounded).
     */
    fun serviceRepaintsBarrier() {
        if (!running.get() || !vm.isRunning()) return
        if (isEventThread()) {
            synchronized(paintWaitMonitor) { isPainting = true }
            try {
                vm.serviceRepaintFromEventQueue()
            } finally {
                signalPaintCompleted()
            }
            return
        }
        val startEpoch: Long
        synchronized(paintWaitMonitor) {
            if (!vm.hasPendingRepaint() && !isPainting) return
            startEpoch = paintEpoch.get()
        }
        vm.notifyEventLoop()
        val deadline = System.currentTimeMillis() + 1500L
        synchronized(paintWaitMonitor) {
            while (running.get() && vm.isRunning() &&
                (vm.hasPendingRepaint() || isPainting) &&
                paintEpoch.get() == startEpoch
            ) {
                val rem = deadline - System.currentTimeMillis()
                if (rem <= 0L) break
                try {
                    paintWaitMonitor.wait(rem)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
    }

    private fun signalPaintCompleted() {
        synchronized(paintWaitMonitor) {
            isPainting = false
            paintEpoch.incrementAndGet()
            paintWaitMonitor.notifyAll()
        }
    }

    fun stop() {
        running.set(false)
        keyQueue.clear()
        heldKeys.clear()
        deferredReleases.clear()
        signalPaintCompleted()
        vm.notifyEventLoop()
        vm.notifySerialLoop()
        starterThread?.interrupt()
        starterThread = null
        serialThread?.interrupt()
        serialThread = null
        eventThread?.interrupt()
        eventThread = null
    }

    companion object {
        private const val INITIAL_REPEAT_DELAY_MS = 400L
        private const val REPEAT_INTERVAL_MS = 100L
        private const val MIN_TAP_HOLD_WITH_FRAME_MS = 40L
        private const val MAX_TAP_HOLD_MS = 75L
    }
}
