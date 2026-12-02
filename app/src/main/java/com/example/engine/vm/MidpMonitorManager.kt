package com.example.engine.vm

import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.Condition
import java.util.concurrent.locks.ReentrantLock

/**
 * Reentrant monitor + condition variable backing a single JVM object or class lock.
 */
class VmMonitor {
    val lock = ReentrantLock()
    val condition: Condition = lock.newCondition()
}

/**
 * Real JVM monitor synchronization manager for KafeME's bytecode interpreter.
 *
 * Implements genuine Java semantics for:
 * - `monitorenter` (0xC2) and `monitorexit` (0xC3)
 * - `ACC_SYNCHRONIZED` (0x0020) instance and static methods
 * - `Object.wait()`, `Object.wait(long)`, `Object.notify()`, and `Object.notifyAll()`
 *
 * Also supports clean shutdown wakeup ([wakeAllForShutdown]) so MIDlets blocked in
 * `wait()` exit immediately when the user leaves the game.
 */
class MidpMonitorManager {
    private val classMonitors = ConcurrentHashMap<String, VmMonitor>()
    private val foreignMonitors = WeakHashMap<Any, VmMonitor>()
    private val activeMonitors = java.util.Collections.newSetFromMap(
        WeakHashMap<VmMonitor, Boolean>()
    )

    fun monitorFor(obj: Any?): VmMonitor? {
        if (obj == null) return null
        if (obj is VmObject) {
            var m = obj.monitorState
            if (m == null) {
                synchronized(obj) {
                    m = obj.monitorState
                    if (m == null) {
                        m = VmMonitor()
                        obj.monitorState = m
                        synchronized(activeMonitors) { activeMonitors.add(m!!) }
                    }
                }
            }
            return m
        }
        synchronized(foreignMonitors) {
            return foreignMonitors.getOrPut(obj) {
                VmMonitor().also { m ->
                    synchronized(activeMonitors) { activeMonitors.add(m) }
                }
            }
        }
    }

    fun classMonitorFor(className: String): VmMonitor {
        return classMonitors.computeIfAbsent(className) {
            VmMonitor().also { m ->
                synchronized(activeMonitors) { activeMonitors.add(m) }
            }
        }
    }

    fun enter(obj: Any?): VmMonitor? {
        val m = monitorFor(obj) ?: return null
        m.lock.lock()
        return m
    }

    fun exit(obj: Any?) {
        val m = monitorFor(obj) ?: return
        if (m.lock.isHeldByCurrentThread) {
            m.lock.unlock()
        }
    }

    fun exitMonitor(monitor: VmMonitor?) {
        if (monitor != null && monitor.lock.isHeldByCurrentThread) {
            monitor.lock.unlock()
        }
    }

    /**
     * Implements `Object.wait(timeoutMs)` honoring reentrant monitor lock depth.
     * If the caller entered via `monitorenter` / `ACC_SYNCHRONIZED`, awaits directly on
     * the monitor's [Condition] (atomically releasing & re-acquiring the lock).
     * Even if a game calls `wait()` without holding the monitor, falls back safely to a
     * timed condition wait so real-world obfuscated MIDlets never crash with IllegalMonitorStateException.
     */
    fun waitOn(obj: Any?, rawTimeoutMs: Long, probeMode: Boolean, isRunning: () -> Boolean) {
        val m = monitorFor(obj)
        val timeoutMs = when {
            probeMode -> if (rawTimeoutMs <= 0L) 12L else rawTimeoutMs.coerceIn(1L, 20L)
            rawTimeoutMs <= 0L -> 5_000L
            else -> rawTimeoutMs.coerceIn(1L, 15_000L)
        }
        if (m == null) {
            if (isRunning()) runCatching { Thread.sleep(timeoutMs.coerceAtMost(50L)) }
            return
        }
        val alreadyHeld = m.lock.isHeldByCurrentThread
        if (!alreadyHeld) {
            m.lock.lock()
        }
        try {
            if (!isRunning()) return
            if (rawTimeoutMs <= 0L && !probeMode) {
                // Bounded loop so shutdown wakes up cleanly even on indefinite wait()
                m.condition.await(timeoutMs, TimeUnit.MILLISECONDS)
            } else {
                m.condition.await(timeoutMs, TimeUnit.MILLISECONDS)
            }
        } catch (_: InterruptedException) {
            // Standard Object.wait interruption semantics
        } finally {
            if (!alreadyHeld && m.lock.isHeldByCurrentThread) {
                m.lock.unlock()
            }
        }
    }

    fun notifyOne(obj: Any?) {
        val m = monitorFor(obj) ?: return
        val alreadyHeld = m.lock.isHeldByCurrentThread
        if (!alreadyHeld) m.lock.lock()
        try {
            m.condition.signal()
        } finally {
            if (!alreadyHeld && m.lock.isHeldByCurrentThread) m.lock.unlock()
        }
    }

    fun notifyAll(obj: Any?) {
        val m = monitorFor(obj) ?: return
        val alreadyHeld = m.lock.isHeldByCurrentThread
        if (!alreadyHeld) m.lock.lock()
        try {
            m.condition.signalAll()
        } finally {
            if (!alreadyHeld && m.lock.isHeldByCurrentThread) m.lock.unlock()
        }
    }

    fun wakeAllForShutdown() {
        val snapshot = synchronized(activeMonitors) { activeMonitors.toList() }
        for (m in snapshot) {
            if (m.lock.tryLock()) {
                try {
                    m.condition.signalAll()
                } finally {
                    m.lock.unlock()
                }
            }
        }
    }
}
