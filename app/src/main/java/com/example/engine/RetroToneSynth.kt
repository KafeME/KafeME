package com.example.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * High-clarity 44.1 kHz MIDP 2.0 ToneControl / retro PCM audio synthesizer.
 * Renders at native 44100 Hz via USAGE_MEDIA to eliminate low-rate Android resampling muffle,
 * running asynchronously on Dispatchers.IO so it never stalls the 60 FPS game loop.
 */
class RetroToneSynth {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var enabled: Boolean = true

    fun playTone(freqHz: Float, durationMs: Int = 55, volume: Float = 0.45f, squareWave: Boolean = true) {
        if (!enabled || freqHz <= 20f || durationMs <= 0) return
        scope.launch {
            runCatching {
                val sampleRate = NATIVE_SAMPLE_RATE
                val sampleCount = ((sampleRate.toLong() * durationMs) / 1000L).toInt().coerceAtLeast(1)
                val pcm = ShortArray(sampleCount)
                val amp = (Short.MAX_VALUE * volume.coerceIn(0.05f, 0.80f)).toInt()
                val fadeSamples = minOf(132, sampleCount / 5).coerceAtLeast(1) // ~3 ms anti-click ramp
                for (i in 0 until sampleCount) {
                    val env = when {
                        i < fadeSamples -> i.toFloat() / fadeSamples
                        i > sampleCount - fadeSamples -> (sampleCount - i).toFloat() / fadeSamples
                        else -> 1f
                    }
                    val phase = (2.0 * PI * freqHz * i) / sampleRate
                    val wave = if (squareWave) {
                        // Crisp bright chiptune square wave with clean odd harmonics
                        val s1 = sin(phase)
                        val s3 = sin(phase * 3.0) / 3.0
                        val s5 = sin(phase * 5.0) / 5.0
                        ((s1 + s3 + s5) * 1.15).coerceIn(-1.0, 1.0)
                    } else {
                        sin(phase)
                    }
                    pcm[i] = (wave * amp * env).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                playPcmBlocking(pcm, sampleRate)
            }
        }
    }

    /**
     * Plays a raw 16-bit mono PCM buffer asynchronously (used for MIDP ToneControl & WAV SFX).
     */
    fun playPcmAsync(pcm: ShortArray, sampleRate: Int = NATIVE_SAMPLE_RATE) {
        if (!enabled || pcm.isEmpty()) return
        scope.launch {
            runCatching {
                playPcmBlocking(pcm, sampleRate)
            }
        }
    }

    /**
     * Plays 16-bit mono PCM cleanly on Android devices & emulators using MODE_STREAM at native rate
     * with USAGE_MEDIA / CONTENT_TYPE_MUSIC to avoid game/voice downmixing or muffling.
     */
    fun playPcmBlocking(pcm: ShortArray, sampleRate: Int = NATIVE_SAMPLE_RATE) {
        if (!enabled || pcm.isEmpty()) return
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val paddedSamples = maxOf(pcm.size, minBuf / 2)
        val buffer = if (paddedSamples == pcm.size) pcm else pcm.copyOf(paddedSamples)
        val builder = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(minBuf, minOf(buffer.size * 2, sampleRate * 2)))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }

        val track = builder.build()
        try {
            track.play()
            var offset = 0
            while (offset < buffer.size && enabled && !Thread.currentThread().isInterrupted) {
                val chunk = minOf(4096, buffer.size - offset)
                val written = track.write(buffer, offset, chunk)
                if (written <= 0) break
                offset += written
            }
            val drainMs = ((minBuf.toLong() * 1000L) / (sampleRate * 2L)).coerceIn(30L, 120L)
            Thread.sleep(drainMs)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    fun playPickup() = playTone(784f, 50, 0.36f, squareWave = true)
    fun playLaser() = playTone(520f, 40, 0.30f, squareWave = true)
    fun playJump() = playTone(440f, 60, 0.36f, squareWave = false)
    fun playHit() = playTone(165f, 100, 0.44f, squareWave = true)
    fun playKeyClick() = playTone(980f, 18, 0.16f, squareWave = false)

    companion object {
        const val NATIVE_SAMPLE_RATE = 44100
    }
}
