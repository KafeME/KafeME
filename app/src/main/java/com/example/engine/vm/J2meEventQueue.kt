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
    private data class KeyEvent(val keyCode: Int, val pressed: Boolean)

    private data class HeldKeyState(
        val keyCode: Int,
        var nextRepeatAtMs: Long
    )

    private val running = AtomicBoolean(false)
    private val keyQueue = ConcurrentLinkedQueue<KeyEvent>()
    private val heldKeys = ConcurrentHashMap<Int, HeldKeyState>()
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

        // 1. Start the fast serialized Input + Lifecycle + Paint EventQueue FIRST so controls
        //    are responsive immediately and never blocked by startApp() or callSerially() loops.
        eventThread = Thread(
            null,
            {
                while (running.get() && vm.isRunning()) {
                    var didWork = false

                    // 1. Drain ALL queued input events FIRST for sub-millisecond control latency
                    var inputCount = 0
                    while (inputCount++ < 64 && running.get() && vm.isRunning()) {
                        val ev = keyQueue.poll() ?: break
                        didWork = true
                        try {
                            if (ev.pressed) {
                                val now = System.currentTimeMillis()
                                heldKeys[ev.keyCode] = HeldKeyState(ev.keyCode, now + INITIAL_REPEAT_DELAY_MS)
                                vm.dispatchKeyPressed(ev.keyCode)
                            } else {
                                heldKeys.remove(ev.keyCode)
                                vm.dispatchKeyReleased(ev.keyCode)
                            }
                        } catch (_: Throwable) {
                        }
                    }

                    // 2. Fire MIDP Canvas.keyRepeated(keyCode) for held buttons (J2ME-Loader behavior)
                    if (heldKeys.isNotEmpty() && running.get() && vm.isRunning()) {
                        val now = System.currentTimeMillis()
                        for (held in heldKeys.values) {
                            if (now >= held.nextRepeatAtMs) {
                                held.nextRepeatAtMs = now + REPEAT_INTERVAL_MS
                                didWork = true
                                try {
                                    vm.dispatchKeyRepeated(held.keyCode)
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
                        val waitMs = if (heldKeys.isEmpty()) 20L else 12L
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

    fun postKeyPressed(keyCode: Int) {
        if (!running.get()) return
        // Immediately update GameCanvas.getKeyStates() bitmask + MIDP tap latch for 0ms response
        vm.updateKeyBitmaskImmediate(keyCode, pressed = true)
        keyQueue.offer(KeyEvent(keyCode, pressed = true))
        vm.notifyEventLoop()
    }

    fun postKeyReleased(keyCode: Int) {
        if (!running.get()) return
        vm.updateKeyBitmaskImmediate(keyCode, pressed = false)
        keyQueue.offer(KeyEvent(keyCode, pressed = false))
        vm.notifyEventLoop()
    }

    fun clearHeldKeys() {
        for (code in heldKeys.keys.toList()) {
            vm.updateKeyBitmaskImmediate(code, pressed = false)
        }
        heldKeys.clear()
    }

    fun isEventThread(): Boolean = Thread.currentThread() === eventThread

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
        val deadline = System.currentTimeMillis() + 100L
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
    }
}
