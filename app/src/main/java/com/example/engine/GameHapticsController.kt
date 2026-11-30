package com.example.engine

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

/**
 * Hardware vibration bridge for J2ME in-game haptics:
 * - MIDP 2.0 Display.vibrate(duration)
 * - Nokia UI DeviceControl.startVibra(freq, duration) / stopVibra()
 * - Samsung Vibration & Siemens Vibrator vendor extensions
 */
class GameHapticsController(context: Context) {

    private val vibrator: Vibrator? = resolveVibrator(context)

    @Volatile
    var enabled: Boolean = true
        set(value) {
            field = value
            if (!value) {
                cancel()
            }
        }

    fun isSupported(): Boolean {
        return runCatching { vibrator?.hasVibrator() == true }.getOrDefault(false)
    }

    /**
     * Triggers hardware vibration for an in-game J2ME haptic event.
     * - durationMs <= 0 or intensityPercent <= 0 cancels any running vibration.
     * - Returns true if haptics are enabled and hardware vibration is available.
     */
    fun vibrate(durationMs: Long, intensityPercent: Int = 78): Boolean {
        if (durationMs <= 0L || intensityPercent <= 0) {
            cancel()
            return enabled && isSupported()
        }
        if (!enabled) return false
        val v = vibrator ?: return false
        if (!runCatching { v.hasVibrator() }.getOrDefault(false)) return false

        val clampedMs = durationMs.coerceIn(14L, 2500L)
        val clampedPct = intensityPercent.coerceIn(1, 100)

        return runCatching {
            val amplitude = if (v.hasAmplitudeControl()) {
                ((clampedPct * 255) / 100).coerceIn(32, 255)
            } else {
                VibrationEffect.DEFAULT_AMPLITUDE
            }
            val effect = VibrationEffect.createOneShot(clampedMs, amplitude)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_MEDIA)
                    .build()
                v.vibrate(effect, attrs)
            } else {
                @Suppress("DEPRECATION")
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                v.vibrate(effect, audioAttrs)
            }
            true
        }.getOrDefault(false)
    }

    fun cancel() {
        runCatching { vibrator?.cancel() }
    }

    companion object {
        internal fun resolveVibrator(context: Context): Vibrator? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(VibratorManager::class.java)
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()
    }
}

/**
 * Reliable hardware tactile feedback controller for the virtual gamepad controls.
 * Uses direct Android Vibrator/VibratorManager one-shot pulses (with View fallback) so
 * tactile clicks work consistently across Android 11+ OEMs even when Compose TextHandleMove
 * or system keyboard touch feedback is suppressed.
 */
class ControlHaptics(
    context: Context,
    private val view: View
) {
    private val vibrator: Vibrator? = GameHapticsController.resolveVibrator(context)
    private val hasHardwareVibrator: Boolean = runCatching { vibrator?.hasVibrator() == true }.getOrDefault(false)
    private val hasAmplitudeControl: Boolean = runCatching { vibrator?.hasAmplitudeControl() == true }.getOrDefault(false)

    fun triggerButtonPress() {
        if (!vibrateOneShot(durationMs = 18L, amplitude = 195)) {
            @Suppress("DEPRECATION")
            view.performHapticFeedback(
                HapticFeedbackConstants.KEYBOARD_TAP,
                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
            )
        }
    }

    fun triggerJoystickTick() {
        if (!vibrateOneShot(durationMs = 11L, amplitude = 140)) {
            @Suppress("DEPRECATION")
            view.performHapticFeedback(
                HapticFeedbackConstants.CLOCK_TICK,
                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
            )
        }
    }

    private fun vibrateOneShot(durationMs: Long, amplitude: Int): Boolean {
        val v = vibrator ?: return false
        if (!hasHardwareVibrator) return false
        return runCatching {
            val amp = if (hasAmplitudeControl) amplitude else VibrationEffect.DEFAULT_AMPLITUDE
            val effect = VibrationEffect.createOneShot(durationMs, amp)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK)
                    .build()
                v.vibrate(effect, attrs)
            } else {
                @Suppress("DEPRECATION")
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                v.vibrate(effect, audioAttrs)
            }
            true
        }.getOrDefault(false)
    }
}

@Composable
fun rememberControlHaptics(): ControlHaptics {
    val context = LocalContext.current
    val view = LocalView.current
    return remember(context, view) { ControlHaptics(context.applicationContext, view) }
}
