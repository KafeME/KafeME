package com.example.engine.vm

import com.example.data.model.J2meGame
import com.example.data.model.ResolutionProfile
import com.example.engine.DetectedInputProfile
import com.example.engine.GameHapticsController
import com.example.engine.J2meFramebuffer
import com.example.engine.RetroToneSynth
import com.example.engine.games.J2meMidletGame
import java.io.File

/**
 * Runs a resolution-verified (240x320 or 320x240) J2ME .jar MIDlet inside KafeME's
 * J2ME-Loader-architected engine (native Skia Bitmap/Canvas pipeline + serialized MIDP
 * [J2meEventQueue] + pre-decoded Wordcode IR VM).
 */
class JarMidletRuntime(
    private val game: J2meGame,
    private val rmsRootDir: File,
    private val synth: RetroToneSynth,
    private val haptics: GameHapticsController? = null
) : J2meMidletGame {

    override val resolution: ResolutionProfile = game.resolution
    override var softKeyLeftLabel: String = "L"
    override var softKeyRightLabel: String = "R"

    @Volatile
    override var inputProfile: DetectedInputProfile = DetectedInputProfile.NOKIA_DEFAULT
        private set

    @Volatile
    private var interpreter: JvmInterpreter? = null

    @Volatile
    private var eventQueue: J2meEventQueue? = null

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
        val eq = J2meEventQueue(
            threadName = "KafeME-EventQueue-${game.id}",
            vm = vm
        )
        vm.attachEventQueue(eq)
        interpreter = vm
        eventQueue = eq
        eq.start(game.midletClass)
    }

    override fun reset() {
        elapsed = 0f
        startApp()
    }

    override fun keyPressed(keyCode: Int) {
        eventQueue?.postKeyPressed(keyCode)
    }

    override fun keyReleased(keyCode: Int) {
        eventQueue?.postKeyReleased(keyCode)
    }

    override fun rawKeyPressed(keyCode: Int) {
        eventQueue?.postKeyPressed(keyCode, raw = true)
    }

    override fun rawKeyReleased(keyCode: Int) {
        eventQueue?.postKeyReleased(keyCode, raw = true)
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

    override fun awaitNextFrame(lastGen: Long, timeoutMs: Long): Long {
        val vm = interpreter ?: return -1L
        val waitFrom = if (lastGen < 0L) 0L else lastGen
        val gen = vm.awaitNextFrame(waitFrom, timeoutMs)
        return if (vm.hasRenderedFrame()) gen else -1L
    }

    override fun paintToBitmap(target: android.graphics.Bitmap, fallbackFb: J2meFramebuffer): Boolean {
        val vm = interpreter
        if (vm != null && vm.hasRenderedFrame()) {
            vm.copyFrontBufferToBitmap(target)
            return true
        }
        return false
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
        eventQueue?.clearHeldKeys()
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
        val eq = eventQueue
        eventQueue = null
        eq?.stop()
        val vm = interpreter
        interpreter = null
        vm?.gracefulDestroyAndSave()
    }
}
