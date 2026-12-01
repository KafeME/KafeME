package com.example.engine.vm

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * J2ME-Loader-style serialized MIDP 2.0 Event Queue (`javax.microedition.lcdui.event.EventQueue`).
 *
 * Runs a single dedicated 4MB-stack event dispatch thread that strictly serializes:
 * 1. Input events (`keyPressed`, `keyReleased`, and automatic Nokia/MIDP `keyRepeated`)
 * 2. Lifecycle & `Display.callSerially` runnables (`showNotify`, `hideNotify`, `sizeChanged`)
 * 3. Coalesced `Canvas.repaint()` / `Canvas.serviceRepaints()` paint barriers
 *
 * Strict serialization prevents the paint/keyPressed race conditions and screen flicker seen
 * in action games (e.g. Gangstar Crime City, Assassin's Creed III) when game threads and input
 * threads access Canvas state concurrently.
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

    fun start(entryMidletClass: String) {
        if (!running.compareAndSet(false, true)) return
        keyQueue.clear()
        heldKeys.clear()

        eventThread = Thread(
            null,
            {
                try {
                    vm.loadAndStart(entryMidletClass)
                } catch (_: Throwable) {
                    // Isolate uncaught VM errors/OOM during heavy game boot
                }

                while (running.get() && vm.isRunning()) {
                    var didWork = false

                    // 1. Drain ALL queued input events FIRST for sub-millisecond control latency
                    var inputCount = 0
                    while (inputCount++ < 32 && running.get() && vm.isRunning()) {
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

                    // 3. Drain Display.callSerially / lifecycle callbacks
                    if (running.get() && vm.isRunning() && vm.hasPendingSerialWork()) {
                        didWork = true
                        vm.drainSerialQueue()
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
                        vm.awaitEventSignal(waitMs)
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
    }

    fun postKeyPressed(keyCode: Int) {
        if (!running.get()) return
        keyQueue.offer(KeyEvent(keyCode, pressed = true))
        vm.notifyEventLoop()
    }

    fun postKeyReleased(keyCode: Int) {
        if (!running.get()) return
        keyQueue.offer(KeyEvent(keyCode, pressed = false))
        vm.notifyEventLoop()
    }

    fun clearHeldKeys() {
        heldKeys.clear()
    }

    fun isEventThread(): Boolean = Thread.currentThread() === eventThread

    /**
     * J2ME-Loader-style `Canvas.serviceRepaints()` barrier:
     * - If called from the EventQueue thread itself, paints inline to prevent self-deadlock.
     * - If called from a game worker thread while a repaint is pending, wakes the EventQueue
     *   thread and waits until the next paint epoch completes (bounded so buggy MIDlets never hang).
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
        eventThread?.interrupt()
        eventThread = null
    }

    companion object {
        private const val INITIAL_REPEAT_DELAY_MS = 400L
        private const val REPEAT_INTERVAL_MS = 100L
    }
}
