package com.example.engine.vm

import com.example.data.model.J2meGame
import com.example.data.model.ResolutionProfile
import com.example.engine.DetectedInputProfile
import com.example.engine.GameHapticsController
import com.example.engine.J2meFramebuffer
import com.example.engine.RetroToneSynth
import com.example.engine.games.J2meMidletGame
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs a resolution-verified (240x320 or 320x240) J2ME .jar MIDlet inside KafeME's
 * full pure-Kotlin CLDC 1.1 / MIDP 2.0 virtual machine.
 *
 * Uses a single dedicated 4MB-stack MIDP Event/Repaint thread (matching real MIDP spec) that:
 * - Processes all queued keyPressed / keyReleased events FIRST with sub-millisecond wakeup latency
 * - Drains Display.callSerially / showNotify / sizeChanged runnables
 * - Services coalesced Canvas.repaint() requests without blocking UI or Dispatchers.Default
 */
class JarMidletRuntime(
    private val game: J2meGame,
    private val rmsRootDir: File,
    private val synth: RetroToneSynth,
    private val haptics: GameHapticsController? = null
) : J2meMidletGame {

    private data class QueuedKeyEvent(val keyCode: Int, val pressed: Boolean)

    override val resolution: ResolutionProfile = game.resolution
    override var softKeyLeftLabel: String = "L"
    override var softKeyRightLabel: String = "R"

    @Volatile
    override var inputProfile: DetectedInputProfile = DetectedInputProfile.NOKIA_DEFAULT
        private set

    @Volatile
    private var interpreter: JvmInterpreter? = null
    private var eventThread: Thread? = null
    private val eventLoopRunning = AtomicBoolean(false)
    private val keyQueue = ConcurrentLinkedQueue<QueuedKeyEvent>()
    private var elapsed = 0f

    @Volatile
    private var exitListener: (() -> Unit)? = null

    @Volatile
    private var autoSaveListener: (() -> Unit)? = null

    @Volatile
    override var hasRequestedExit: Boolean = false
        private set

    override fun setExitListener(listener: (() -> Unit)?) {
        exitListener = listener
    }

    override fun setAutoSaveListener(listener: (() -> Unit)?) {
        autoSaveListener = listener
    }

    override fun startApp() {
        destroyApp()
        hasRequestedExit = false
        keyQueue.clear()
        val path = game.jarLocalPath ?: return
        val file = File(path)
        if (!file.exists()) return

        val gameRmsDir = File(rmsRootDir, "game_${game.id}").apply { mkdirs() }
        val vm = JvmInterpreter(
            jarFile = file,
            screenWidth = resolution.width,
            screenHeight = resolution.height,
            synth = synth,
            rmsRootDir = gameRmsDir,
            haptics = haptics,
            onMidletExit = {
                hasRequestedExit = true
                exitListener?.invoke()
            },
            onAutoSaved = {
                autoSaveListener?.invoke()
            },
            onInputProfileDetected = { detected ->
                inputProfile = detected
            }
        )
        interpreter = vm
        eventLoopRunning.set(true)

        // Single dedicated 4MB-stack MIDP Event/Boot/Repaint thread:
        // Never runs heavy game bytecode on Dispatchers.Default, preventing stack overflow / ANR crashes.
        eventThread = Thread(
            null,
            {
                try {
                    vm.loadAndStart(game.midletClass)
                } catch (_: Throwable) {
                    // Isolate uncaught VM errors/OOM during heavy game boot
                }

                while (eventLoopRunning.get() && vm.isRunning()) {
                    var didWork = false

                    // 1. Drain ALL queued input events FIRST so controls are never starved behind repaints
                    var inputCount = 0
                    while (inputCount++ < 32 && eventLoopRunning.get() && vm.isRunning()) {
                        val ev = keyQueue.poll() ?: break
                        didWork = true
                        try {
                            if (ev.pressed) {
                                vm.dispatchKeyPressed(ev.keyCode)
                            } else {
                                vm.dispatchKeyReleased(ev.keyCode)
                            }
                        } catch (_: Throwable) {
                        }
                    }

                    // 2. Drain Display.callSerially / lifecycle callbacks
                    if (eventLoopRunning.get() && vm.isRunning()) {
                        vm.drainSerialQueue()
                    }

                    // 3. Service coalesced Canvas.repaint() requests
                    if (eventLoopRunning.get() && vm.isRunning() && vm.hasPendingWork()) {
                        didWork = true
                        try {
                            vm.tickHost()
                        } catch (_: Throwable) {
                        }
                    }

                    if (!didWork && keyQueue.isEmpty() && eventLoopRunning.get() && vm.isRunning()) {
                        vm.awaitEventSignal(20L)
                    }
                }
            },
            "KafeME-Event-${game.id}",
            4L * 1024L * 1024L
        ).apply {
            isDaemon = true
            setUncaughtExceptionHandler { _, _ -> }
            start()
        }
    }

    override fun reset() {
        elapsed = 0f
        startApp()
    }

    override fun keyPressed(keyCode: Int) {
        val vm = interpreter ?: return
        keyQueue.offer(QueuedKeyEvent(keyCode, pressed = true))
        vm.notifyEventLoop()
    }

    override fun keyReleased(keyCode: Int) {
        val vm = interpreter ?: return
        keyQueue.offer(QueuedKeyEvent(keyCode, pressed = false))
        vm.notifyEventLoop()
    }

    /**
     * O(1) non-blocking UI sync: never runs game bytecode on Dispatchers.Default!
     */
    override fun tick(deltaSeconds: Float) {
        elapsed += deltaSeconds
        val vm = interpreter ?: return
        if (vm.hasMidletExited()) {
            hasRequestedExit = true
            return
        }
        inputProfile = vm.inputProfile
        softKeyLeftLabel = vm.leftSoftKeyLabel
        softKeyRightLabel = vm.rightSoftKeyLabel
    }

    override fun frameGeneration(): Long {
        val vm = interpreter ?: return -1L
        return if (vm.hasRenderedFrame()) vm.currentFrameGeneration() else -1L
    }

    override fun paint(fb: J2meFramebuffer) {
        val vm = interpreter
        if (vm != null && vm.hasRenderedFrame()) {
            vm.copyFrontBufferTo(fb)
            return
        }

        // Clean retro boot screen while the JAR's MIDlet initializes & paints its first frame
        fb.fillVerticalGradient(0, 0, fb.width, fb.height, 0xFF141622.toInt(), 0xFF0C0D14.toInt())
        fb.drawText(game.title.take(24), fb.width / 2, fb.height / 2 - 22, 0xFFFFFFFF.toInt(), centered = true)
        fb.drawText(
            "${resolution.label} MIDP-2.0",
            fb.width / 2,
            fb.height / 2 - 6,
            0xFFC0C4FF.toInt(),
            centered = true
        )
        val dots = ".".repeat(((elapsed * 3f).toInt() % 3) + 1)
        fb.drawText(
            "BOOTING VM$dots",
            fb.width / 2,
            fb.height / 2 + 14,
            0xFFA3A5B5.toInt(),
            centered = true
        )
    }

    override fun saveProgress() {
        interpreter?.flushSaves()
    }

    override fun onPauseLifecycle() {
        interpreter?.gracefulSaveAndPause()
    }

    override fun onResumeLifecycle() {
        interpreter?.resumeFromPause()
    }

    override fun setAudioEnabled(enabled: Boolean) {
        interpreter?.setAudioEnabled(enabled)
    }

    override fun setGameHapticsEnabled(enabled: Boolean) {
        haptics?.enabled = enabled
        interpreter?.setGameHapticsEnabled(enabled)
    }

    override fun destroyApp() {
        eventLoopRunning.set(false)
        keyQueue.clear()
        val vm = interpreter
        interpreter = null
        vm?.gracefulDestroyAndSave()
        eventThread?.interrupt()
        eventThread = null
    }
}
