package com.example.engine.games

import android.graphics.Bitmap
import com.example.data.model.ResolutionProfile
import com.example.engine.DetectedInputProfile
import com.example.engine.J2meFramebuffer

/**
 * Common MIDP 2.0 MIDlet runtime contract implemented by both bundled MIDlets
 * and the external JAR pure-Kotlin JVM interpreter runtime.
 */
interface J2meMidletGame {
    val resolution: ResolutionProfile
    val softKeyLeftLabel: String
    val softKeyRightLabel: String
    val inputProfile: DetectedInputProfile get() = DetectedInputProfile.NOKIA_DEFAULT
    val hasRequestedExit: Boolean get() = false
    val launchStatusText: String get() = ""
    val launchErrorText: String? get() = null

    fun setExitListener(listener: (() -> Unit)?) {}
    fun setAutoSaveListener(listener: (() -> Unit)?) {}

    fun startApp()
    fun reset()
    fun keyPressed(keyCode: Int)
    fun keyReleased(keyCode: Int)
    fun rawKeyPressed(keyCode: Int) = keyPressed(keyCode)
    fun rawKeyReleased(keyCode: Int) = keyReleased(keyCode)
    fun tick(deltaSeconds: Float)
    fun paint(fb: J2meFramebuffer)
    fun paintToBitmap(target: Bitmap, fallbackFb: J2meFramebuffer): Boolean = false
    fun frameGeneration(): Long = -1L
    fun awaitNextFrame(lastGen: Long, timeoutMs: Long): Long = frameGeneration()
    fun saveProgress() {}
    fun onPauseLifecycle() { saveProgress() }
    fun onResumeLifecycle() {}
    fun setAudioEnabled(enabled: Boolean) {}
    fun setGameHapticsEnabled(enabled: Boolean) {}
    fun destroyApp() {}
}
