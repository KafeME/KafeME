package com.example.engine.vm

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.audiofx.Equalizer
import com.example.engine.RetroToneSynth
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/**
 * High-clarity MIDP 2.0 MMAPI (JSR-135) & Nokia Sound audio engine for KafeME.
 * - Sanitizes J2ME MIDI tracks (taming muddy Sonivox hall reverb CC91 & chorus CC93, lifting brightness CC74)
 * - Attaches a clean treble/presence clarity Equalizer to MediaPlayer sessions to eliminate muffling
 * - Upsamples uncompressed low-rate J2ME PCM WAV SFX directly to crisp 44.1 kHz playback
 * - Renders MIDP ToneControl sequences & Nokia tones at native 44.1 kHz
 */
class J2meMediaPlayerManager(
    private val vm: JvmInterpreter,
    private val synth: RetroToneSynth,
    private val cacheRootDir: File
) {
    private val cacheDir = File(cacheRootDir, "_audio_cache").apply { mkdirs() }
    private val players = CopyOnWriteArrayList<VmMediaPlayer>()
    private val fileCounter = AtomicInteger(0)
    private val listenerExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(null, r, "KafeME-AudioEvents", 2L * 1024L * 1024L).apply {
            isDaemon = true
            setUncaughtExceptionHandler { _, _ -> }
        }
    }

    internal fun executeAsync(task: () -> Unit) {
        if (!vm.isRunning()) return
        runCatching {
            listenerExecutor.execute {
                try {
                    task()
                } catch (_: Throwable) {
                }
            }
        }
    }

    @Volatile
    var globalAudioEnabled: Boolean = synth.enabled
        private set

    fun setGlobalAudioEnabled(enabled: Boolean) {
        globalAudioEnabled = enabled
        players.forEach { it.applyCurrentVolume() }
    }

    fun createStreamPlayer(data: ByteArray, contentType: String?): VmMediaPlayer {
        val detectedType = detectContentType(data, contentType)
        val processedData = if (detectedType == "audio/midi") {
            sanitizeMidiForClarity(data)
        } else {
            data
        }
        val player = VmMediaPlayer(
            manager = this,
            contentType = detectedType,
            rawBytes = processedData
        )
        players.add(player)
        return player
    }

    fun createToneDevicePlayer(): VmMediaPlayer {
        val player = VmMediaPlayer(
            manager = this,
            contentType = "audio/x-tone-seq",
            rawBytes = null
        )
        players.add(player)
        return player
    }

    fun createNokiaTonePlayer(freqHz: Int, durationMs: Long): VmMediaPlayer {
        val player = VmMediaPlayer(
            manager = this,
            contentType = "audio/x-nokia-tone",
            rawBytes = null,
            nokiaFreqHz = freqHz,
            nokiaDurationMs = durationMs.toInt().coerceIn(20, 4000)
        )
        players.add(player)
        return player
    }

    internal fun writeTempMediaFile(bytes: ByteArray, contentType: String): File {
        cacheDir.mkdirs()
        val ext = when {
            contentType.contains("midi", ignoreCase = true) -> "mid"
            contentType.contains("wav", ignoreCase = true) -> "wav"
            contentType.contains("amr", ignoreCase = true) -> "amr"
            contentType.contains("ogg", ignoreCase = true) -> "ogg"
            contentType.contains("mpeg", ignoreCase = true) || contentType.contains("mp3", ignoreCase = true) -> "mp3"
            contentType.contains("aac", ignoreCase = true) || contentType.contains("mp4", ignoreCase = true) -> "m4a"
            else -> "mid"
        }
        val f = File(cacheDir, "track_${fileCounter.incrementAndGet()}.$ext")
        f.writeBytes(bytes)
        return f
    }

    internal fun playPcmSequence(pcm: ShortArray, sampleRate: Int = RetroToneSynth.NATIVE_SAMPLE_RATE) {
        if (!globalAudioEnabled) return
        synth.playPcmBlocking(pcm, sampleRate)
    }

    internal fun playSimpleTone(freqHz: Float, durationMs: Int, volume: Float) {
        if (!globalAudioEnabled) return
        synth.playTone(freqHz, durationMs, volume, squareWave = true)
    }

    internal fun dispatchPlayerEvent(player: VmMediaPlayer, event: String, eventData: Any? = null) {
        val listeners = player.listenersSnapshot()
        if (listeners.isEmpty() || !vm.isRunning()) return
        runCatching {
            listenerExecutor.execute {
                for (listener in listeners) {
                    if (!vm.isRunning()) break
                    runCatching {
                        vm.invokeVirtual(
                            listener,
                            "playerUpdate",
                            "(Ljavax/microedition/media/Player;Ljava/lang/String;Ljava/lang/Object;)V",
                            arrayOf(listener, player, event, eventData)
                        )
                    }
                }
            }
        }
    }

    internal fun unregister(player: VmMediaPlayer) {
        players.remove(player)
    }

    fun pauseAll() {
        players.forEach { it.pauseForBackground() }
    }

    fun resumePaused() {
        players.forEach { it.resumeFromBackground() }
    }

    fun releaseAll() {
        val snapshot = players.toList()
        players.clear()
        snapshot.forEach { runCatching { it.closeInternal() } }
        runCatching { listenerExecutor.shutdownNow() }
        runCatching { cacheDir.deleteRecursively() }
    }

    companion object {
        fun detectContentType(data: ByteArray, declaredType: String?): String {
            if (data.size >= 4) {
                if (data[0] == 'M'.code.toByte() && data[1] == 'T'.code.toByte() &&
                    data[2] == 'h'.code.toByte() && data[3] == 'd'.code.toByte()
                ) {
                    return "audio/midi"
                }
                if (data[0] == 'R'.code.toByte() && data[1] == 'I'.code.toByte() &&
                    data[2] == 'F'.code.toByte() && data[3] == 'F'.code.toByte()
                ) {
                    return "audio/x-wav"
                }
                if (data[0] == 'O'.code.toByte() && data[1] == 'g'.code.toByte() &&
                    data[2] == 'g'.code.toByte() && data[3] == 'S'.code.toByte()
                ) {
                    return "audio/ogg"
                }
                if (data[0] == '#'.code.toByte() && data[1] == '!'.code.toByte() &&
                    data[2] == 'A'.code.toByte() && data[3] == 'M'.code.toByte()
                ) {
                    return "audio/amr"
                }
                if ((data[0] == 'I'.code.toByte() && data[1] == 'D'.code.toByte() && data[2] == '3'.code.toByte()) ||
                    (data[0] == 0xFF.toByte() && (data[1].toInt() and 0xE0) == 0xE0)
                ) {
                    return "audio/mpeg"
                }
            }
            val clean = declaredType?.trim()?.lowercase().orEmpty()
            return when {
                clean.contains("tone") -> "audio/x-tone-seq"
                clean.contains("midi") || clean.contains("sp-midi") -> "audio/midi"
                clean.contains("wav") -> "audio/x-wav"
                clean.contains("amr") -> "audio/amr"
                clean.contains("ogg") -> "audio/ogg"
                clean.contains("mpeg") || clean.contains("mp3") -> "audio/mpeg"
                clean.contains("aac") || clean.contains("mp4") -> "audio/aac"
                else -> "audio/midi"
            }
        }

        /**
         * In-place MIDI clarity sanitizer (preserves exact file length & timing):
         * - Tames muddy Sonivox hall Reverb (CC 91) and Chorus (CC 93) that muffle J2ME MIDI on Android
         * - Lifts low Brightness / Low-Pass Filter Cutoff (CC 74) for crisp treble clarity
         */
        fun sanitizeMidiForClarity(original: ByteArray): ByteArray {
            if (original.size < 14) return original
            if (original[0] != 'M'.code.toByte() || original[1] != 'T'.code.toByte() ||
                original[2] != 'h'.code.toByte() || original[3] != 'd'.code.toByte()
            ) {
                return original
            }

            return runCatching {
                val out = original.copyOf()
                fun readU32(pos: Int): Int {
                    return ((out[pos].toInt() and 0xFF) shl 24) or
                        ((out[pos + 1].toInt() and 0xFF) shl 16) or
                        ((out[pos + 2].toInt() and 0xFF) shl 8) or
                        (out[pos + 3].toInt() and 0xFF)
                }

                val headerLen = readU32(4)
                var pos = 8 + headerLen
                if (headerLen < 6 || pos >= out.size) return original

                while (pos + 8 <= out.size) {
                    val isMTrk = out[pos] == 'M'.code.toByte() && out[pos + 1] == 'T'.code.toByte() &&
                        out[pos + 2] == 'r'.code.toByte() && out[pos + 3] == 'k'.code.toByte()
                    val chunkLen = readU32(pos + 4)
                    val chunkStart = pos + 8
                    val chunkEnd = chunkStart + chunkLen
                    if (chunkLen < 0 || chunkEnd > out.size) return original

                    if (isMTrk) {
                        var p = chunkStart
                        var runningStatus = 0
                        while (p < chunkEnd) {
                            // Read variable-length delta time
                            var vlqBytes = 0
                            while (p < chunkEnd && vlqBytes < 4) {
                                val b = out[p++].toInt() and 0xFF
                                vlqBytes++
                                if ((b and 0x80) == 0) break
                            }
                            if (p >= chunkEnd) break

                            val peek = out[p].toInt() and 0xFF
                            val status: Int
                            if (peek >= 0x80) {
                                status = peek
                                p++
                                if (status < 0xF0) runningStatus = status else runningStatus = 0
                            } else {
                                if (runningStatus == 0) return original
                                status = runningStatus
                            }

                            when {
                                status in 0x80..0xEF -> {
                                    val msgType = status and 0xF0
                                    if (msgType == 0xC0 || msgType == 0xD0) {
                                        p += 1
                                    } else {
                                        if (p + 1 >= chunkEnd) return original
                                        val data1 = out[p].toInt() and 0xFF
                                        val data2 = out[p + 1].toInt() and 0xFF
                                        if (msgType == 0xB0) {
                                            when (data1) {
                                                91 -> out[p + 1] = minOf(data2, 6).toByte() // Kill muddy hall reverb
                                                93 -> out[p + 1] = minOf(data2, 8).toByte() // Kill muddy chorus smear
                                                74 -> if (data2 in 1..96) {
                                                    out[p + 1] = minOf(122, data2 + 26).toByte() // Crisp brightness
                                                }
                                            }
                                        }
                                        p += 2
                                    }
                                }
                                status == 0xF0 || status == 0xF7 -> {
                                    var len = 0
                                    var cnt = 0
                                    while (p < chunkEnd && cnt < 4) {
                                        val b = out[p++].toInt() and 0xFF
                                        len = (len shl 7) or (b and 0x7F)
                                        cnt++
                                        if ((b and 0x80) == 0) break
                                    }
                                    p += len
                                }
                                status == 0xFF -> {
                                    if (p >= chunkEnd) return original
                                    p++ // meta type
                                    var len = 0
                                    var cnt = 0
                                    while (p < chunkEnd && cnt < 4) {
                                        val b = out[p++].toInt() and 0xFF
                                        len = (len shl 7) or (b and 0x7F)
                                        cnt++
                                        if ((b and 0x80) == 0) break
                                    }
                                    p += len
                                }
                                else -> return original
                            }
                        }
                    }
                    pos = chunkEnd
                }
                out
            }.getOrDefault(original)
        }

        /**
         * Decodes standard uncompressed PCM WAV (8-bit or 16-bit, mono or stereo, any sample rate)
         * and upsamples cleanly to 44.1 kHz 16-bit mono PCM with subtle presence sharpening so
         * retro 8 kHz / 11 kHz J2ME sound effects play crisply without Android MediaPlayer muffle.
         */
        fun decodeUncompressedWavToPcm44k(wavBytes: ByteArray): ShortArray? {
            if (wavBytes.size < 44) return null
            if (wavBytes[0] != 'R'.code.toByte() || wavBytes[1] != 'I'.code.toByte() ||
                wavBytes[2] != 'F'.code.toByte() || wavBytes[3] != 'F'.code.toByte() ||
                wavBytes[8] != 'W'.code.toByte() || wavBytes[9] != 'A'.code.toByte() ||
                wavBytes[10] != 'V'.code.toByte() || wavBytes[11] != 'E'.code.toByte()
            ) {
                return null
            }

            fun u16LE(i: Int): Int = (wavBytes[i].toInt() and 0xFF) or ((wavBytes[i + 1].toInt() and 0xFF) shl 8)
            fun u32LE(i: Int): Int = (wavBytes[i].toInt() and 0xFF) or
                ((wavBytes[i + 1].toInt() and 0xFF) shl 8) or
                ((wavBytes[i + 2].toInt() and 0xFF) shl 16) or
                ((wavBytes[i + 3].toInt() and 0xFF) shl 24)

            var audioFormat = -1
            var numChannels = 0
            var sampleRate = 0
            var bitsPerSample = 0
            var dataOffset = -1
            var dataSize = 0

            var pos = 12
            while (pos + 8 <= wavBytes.size) {
                val id0 = wavBytes[pos].toInt().toChar()
                val id1 = wavBytes[pos + 1].toInt().toChar()
                val id2 = wavBytes[pos + 2].toInt().toChar()
                val id3 = wavBytes[pos + 3].toInt().toChar()
                val chunkSize = u32LE(pos + 4)
                val body = pos + 8
                if (chunkSize < 0 || body + chunkSize > wavBytes.size) break

                if (id0 == 'f' && id1 == 'm' && id2 == 't' && id3 == ' ' && chunkSize >= 16) {
                    audioFormat = u16LE(body)
                    numChannels = u16LE(body + 2)
                    sampleRate = u32LE(body + 4)
                    bitsPerSample = u16LE(body + 14)
                } else if (id0 == 'd' && id1 == 'a' && id2 == 't' && id3 == 'a') {
                    dataOffset = body
                    dataSize = chunkSize
                }
                pos = body + chunkSize + (chunkSize and 1)
            }

            if (audioFormat != 1 || dataOffset < 0 || dataSize <= 0) return null
            if (numChannels !in 1..2 || (bitsPerSample != 8 && bitsPerSample != 16)) return null
            if (sampleRate !in 4000..48000) return null

            val bytesPerSample = bitsPerSample / 8
            val frameSize = bytesPerSample * numChannels
            val frameCount = dataSize / frameSize
            if (frameCount <= 0 || frameCount > sampleRate * 15) return null // Keep very long WAVs on MediaPlayer

            val srcMono = FloatArray(frameCount)
            for (f in 0 until frameCount) {
                val base = dataOffset + f * frameSize
                var sum = 0f
                for (ch in 0 until numChannels) {
                    val off = base + ch * bytesPerSample
                    val sample = if (bitsPerSample == 8) {
                        ((wavBytes[off].toInt() and 0xFF) - 128) / 128f
                    } else {
                        val s = (wavBytes[off].toInt() and 0xFF) or (wavBytes[off + 1].toInt() shl 8)
                        s.toShort() / 32768f
                    }
                    sum += sample
                }
                srcMono[f] = sum / numChannels
            }

            val dstRate = RetroToneSynth.NATIVE_SAMPLE_RATE
            val dstCount = ((frameCount.toLong() * dstRate) / sampleRate).toInt().coerceAtLeast(1)
            val ratio = sampleRate.toDouble() / dstRate.toDouble()
            val out = ShortArray(dstCount)

            // Linear upsampling + subtle high-shelf crispness (pre-emphasis on low-rate retro WAVs)
            val brighten = if (sampleRate <= 16000) 0.24f else 0.08f
            var prev = 0f
            for (i in 0 until dstCount) {
                val srcPos = i * ratio
                val idx = srcPos.toInt().coerceIn(0, frameCount - 1)
                val nextIdx = (idx + 1).coerceAtMost(frameCount - 1)
                val frac = (srcPos - idx).toFloat()
                val raw = srcMono[idx] * (1f - frac) + srcMono[nextIdx] * frac
                val crisp = (raw + brighten * (raw - prev)).coerceIn(-0.98f, 0.98f)
                prev = raw
                out[i] = (crisp * Short.MAX_VALUE).toInt().toShort()
            }
            return out
        }
    }
}

class VmVolumeControl(val player: VmMediaPlayer) : VmObject("javax/microedition/media/control/VolumeControl")

class VmToneControl(val player: VmMediaPlayer) : VmObject("javax/microedition/media/control/ToneControl")

/**
 * Concrete MIDP 2.0 Player backed by Android MediaPlayer + Clarity Equalizer (MIDI/MP3/AMR/OGG)
 * or direct 44.1 kHz AudioTrack PCM (uncompressed WAV SFX, ToneControl, Nokia Sound).
 */
class VmMediaPlayer(
    private val manager: J2meMediaPlayerManager,
    val contentType: String,
    private val rawBytes: ByteArray?,
    private var nokiaFreqHz: Int = 0,
    private var nokiaDurationMs: Int = 0
) : VmObject("javax/microedition/media/Player") {

    companion object {
        const val CLOSED = 0
        const val UNREALIZED = 100
        const val REALIZED = 200
        const val PREFETCHED = 300
        const val STARTED = 400
    }

    @Volatile
    var state: Int = UNREALIZED
        private set

    @Volatile
    var volumeLevel: Int = 100
        private set

    @Volatile
    var muted: Boolean = false
        private set

    @Volatile
    private var loopCount: Int = 1

    @Volatile
    private var remainingLoops: Int = 1

    @Volatile
    private var wasPlayingBeforePause: Boolean = false

    @Volatile
    private var toneSequence: ByteArray? = null

    private var directWavPcm: ShortArray? = null
    private var mediaPlayer: MediaPlayer? = null
    private var clarityEq: Equalizer? = null
    private var mediaFile: File? = null
    private var toneThread: Thread? = null
    private val listeners = CopyOnWriteArrayList<VmObject>()

    val volumeControl: VmVolumeControl by lazy { VmVolumeControl(this) }
    val toneControl: VmToneControl by lazy { VmToneControl(this) }

    fun addPlayerListener(listener: VmObject) {
        if (!listeners.contains(listener)) listeners.add(listener)
    }

    fun removePlayerListener(listener: VmObject) {
        listeners.remove(listener)
    }

    internal fun listenersSnapshot(): List<VmObject> = listeners.toList()

    @Synchronized
    fun setToneSequence(seq: ByteArray?) {
        toneSequence = seq?.copyOf()
    }

    @Synchronized
    fun updateNokiaTone(freqHz: Int, durationMs: Int) {
        stop()
        nokiaFreqHz = freqHz
        nokiaDurationMs = durationMs.coerceIn(20, 4000)
    }

    @Synchronized
    fun setLoopCount(count: Int) {
        if (count == 0) return
        loopCount = count
        remainingLoops = count
        runCatching {
            mediaPlayer?.isLooping = (count < 0)
        }
    }

    @Synchronized
    fun setVolumeLevel(level: Int): Int {
        volumeLevel = level.coerceIn(0, 100)
        applyCurrentVolume()
        manager.dispatchPlayerEvent(this, "volumeChanged", volumeControl)
        return volumeLevel
    }

    @Synchronized
    fun setMuted(flag: Boolean) {
        muted = flag
        applyCurrentVolume()
        manager.dispatchPlayerEvent(this, "volumeChanged", volumeControl)
    }

    @Synchronized
    fun applyCurrentVolume() {
        val gain = if (!manager.globalAudioEnabled || muted) {
            0f
        } else {
            (volumeLevel / 100f).coerceIn(0f, 1f)
        }
        runCatching {
            mediaPlayer?.setVolume(gain, gain)
        }
    }

    @Synchronized
    fun realize() {
        if (state == CLOSED) return
        if (state < REALIZED) {
            val bytes = rawBytes
            if (bytes != null && bytes.isNotEmpty() && contentType != "audio/x-tone-seq") {
                if (contentType == "audio/x-wav" && directWavPcm == null) {
                    directWavPcm = J2meMediaPlayerManager.decodeUncompressedWavToPcm44k(bytes)
                }
                if (directWavPcm == null && mediaFile == null) {
                    mediaFile = runCatching { manager.writeTempMediaFile(bytes, contentType) }.getOrNull()
                }
            }
            state = REALIZED
        }
    }

    @Synchronized
    fun prefetch() {
        if (state == CLOSED) return
        if (state < REALIZED) realize()
        if (state >= PREFETCHED) return

        if (directWavPcm == null) {
            val file = mediaFile
            if (file != null && file.exists() && mediaPlayer == null) {
                mediaPlayer = createAndPrepareMediaPlayer(file)
            }
        }
        state = PREFETCHED
    }

    @Synchronized
    fun start() {
        if (state == CLOSED) return
        if (state < PREFETCHED) prefetch()
        if (state == STARTED) return

        remainingLoops = loopCount

        if (contentType == "audio/x-tone-seq") {
            startToneSequencePlayback()
            return
        }
        if (contentType == "audio/x-nokia-tone") {
            startNokiaTonePlayback()
            return
        }
        val wavPcm = directWavPcm
        if (wavPcm != null) {
            startDirectPcmPlayback(wavPcm)
            return
        }

        val file = mediaFile
        if (mediaPlayer == null && file != null && file.exists()) {
            mediaPlayer = createAndPrepareMediaPlayer(file)
        }

        val mp = mediaPlayer
        if (mp != null) {
            runCatching {
                applyCurrentVolume()
                mp.isLooping = (loopCount < 0)
                if (!mp.isPlaying) {
                    mp.start()
                }
                state = STARTED
                manager.dispatchPlayerEvent(this, "started", getMediaTimeUs())
            }.onFailure {
                releaseMediaPlayerOnly()
                if (file != null && file.exists()) {
                    mediaPlayer = createAndPrepareMediaPlayer(file)
                    runCatching {
                        mediaPlayer?.isLooping = (loopCount < 0)
                        applyCurrentVolume()
                        mediaPlayer?.start()
                        state = STARTED
                        manager.dispatchPlayerEvent(this, "started", getMediaTimeUs())
                    }
                }
            }
        } else {
            state = STARTED
            manager.dispatchPlayerEvent(this, "started", 0L)
        }
    }

    @Synchronized
    fun stop() {
        if (state == CLOSED || state < PREFETCHED) return
        wasPlayingBeforePause = false
        toneThread?.interrupt()
        toneThread = null
        val mp = mediaPlayer
        if (mp != null) {
            runCatching {
                if (mp.isPlaying) {
                    mp.pause()
                }
            }
        }
        if (state == STARTED) {
            state = PREFETCHED
            manager.dispatchPlayerEvent(this, "stopped", getMediaTimeUs())
        }
    }

    @Synchronized
    fun deallocate() {
        if (state == CLOSED) return
        stop()
        releaseMediaPlayerOnly()
        if (state > REALIZED) {
            state = REALIZED
        }
    }

    @Synchronized
    fun close() {
        manager.unregister(this)
        closeInternal()
    }

    @Synchronized
    internal fun closeInternal() {
        if (state == CLOSED) return
        wasPlayingBeforePause = false
        toneThread?.interrupt()
        toneThread = null
        releaseMediaPlayerOnly()
        runCatching { mediaFile?.delete() }
        mediaFile = null
        directWavPcm = null
        state = CLOSED
        manager.dispatchPlayerEvent(this, "closed", null)
    }

    @Synchronized
    fun pauseForBackground() {
        if (state == STARTED) {
            wasPlayingBeforePause = true
            runCatching {
                if (mediaPlayer?.isPlaying == true) {
                    mediaPlayer?.pause()
                }
            }
        }
    }

    @Synchronized
    fun resumeFromBackground() {
        if (wasPlayingBeforePause && state == STARTED) {
            wasPlayingBeforePause = false
            runCatching {
                applyCurrentVolume()
                mediaPlayer?.start()
            }
        }
    }

    @Synchronized
    fun getMediaTimeUs(): Long {
        val mp = mediaPlayer ?: return 0L
        return runCatching { mp.currentPosition.toLong() * 1000L }.getOrDefault(0L)
    }

    @Synchronized
    fun setMediaTimeUs(timeUs: Long): Long {
        val ms = (timeUs / 1000L).coerceAtLeast(0L).toInt()
        val mp = mediaPlayer
        if (mp != null) {
            runCatching { mp.seekTo(ms) }
        }
        return ms.toLong() * 1000L
    }

    @Synchronized
    fun getDurationUs(): Long {
        val wav = directWavPcm
        if (wav != null) {
            return (wav.size.toLong() * 1_000_000L) / RetroToneSynth.NATIVE_SAMPLE_RATE
        }
        val mp = mediaPlayer ?: return -1L
        return runCatching {
            val durMs = mp.duration
            if (durMs <= 0) -1L else durMs.toLong() * 1000L
        }.getOrDefault(-1L)
    }

    private fun createAndPrepareMediaPlayer(file: File): MediaPlayer? {
        return runCatching {
            val mp = MediaPlayer()
            // USAGE_MEDIA + CONTENT_TYPE_MUSIC avoids game/voice low-pass filtering on Android mixers
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            mp.setDataSource(file.absolutePath)
            mp.isLooping = (loopCount < 0)
            mp.setOnCompletionListener { completed ->
                manager.executeAsync {
                    synchronized(this@VmMediaPlayer) {
                        if (state != STARTED || mediaPlayer !== completed) return@synchronized
                        if (loopCount < 0) {
                            runCatching {
                                completed.seekTo(0)
                                completed.start()
                            }
                        } else if (remainingLoops > 1) {
                            remainingLoops--
                            runCatching {
                                completed.seekTo(0)
                                completed.start()
                            }
                        } else {
                            state = PREFETCHED
                            manager.dispatchPlayerEvent(this@VmMediaPlayer, "endOfMedia", getMediaTimeUs())
                        }
                    }
                }
            }
            mp.setOnErrorListener { _, _, _ ->
                manager.executeAsync {
                    synchronized(this@VmMediaPlayer) {
                        if (state == STARTED) state = PREFETCHED
                    }
                }
                true
            }
            mp.prepare()
            attachClarityEqualizer(mp.audioSessionId)
            val gain = if (!manager.globalAudioEnabled || muted) 0f else (volumeLevel / 100f).coerceIn(0f, 1f)
            mp.setVolume(gain, gain)
            mp
        }.getOrNull()
    }

    /**
     * Applies a clean, subtle clarity EQ curve to MediaPlayer audio sessions so Android's
     * Sonivox MIDI synthesizer and legacy low-bitrate J2ME tracks sound crisp instead of muffled.
     */
    private fun attachClarityEqualizer(audioSessionId: Int) {
        if (audioSessionId == 0) return
        runCatching {
            clarityEq?.release()
            val eq = Equalizer(0, audioSessionId)
            val bands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            if (bands > 0 && range != null && range.size >= 2) {
                val minLevel = range[0].toInt()
                val maxLevel = range[1].toInt()
                for (b in 0 until bands) {
                    val centerHz = eq.getCenterFreq(b.toShort()) / 1000 // milliHz -> Hz
                    val targetMb = when {
                        centerHz < 120 -> -100      // Clean sub-rumble
                        centerHz in 120..500 -> -220 // Trim muddy low-mid boxiness
                        centerHz in 501..1500 -> 100 // Clear melody body
                        centerHz in 1501..5000 -> 380 // Crisp presence / attack
                        else -> 520                   // Bright upper treble air
                    }
                    val clamped = targetMb.coerceIn(minLevel, maxLevel).toShort()
                    eq.setBandLevel(b.toShort(), clamped)
                }
                eq.enabled = true
            }
            clarityEq = eq
        }
    }

    private fun releaseMediaPlayerOnly() {
        val eq = clarityEq
        clarityEq = null
        if (eq != null) {
            runCatching { eq.enabled = false }
            runCatching { eq.release() }
        }
        val mp = mediaPlayer
        mediaPlayer = null
        if (mp != null) {
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
    }

    private fun startDirectPcmPlayback(pcm: ShortArray) {
        state = STARTED
        toneThread?.interrupt()
        val loops = loopCount
        val gain = if (muted) 0f else (volumeLevel / 100f).coerceIn(0f, 1f)
        val scaledPcm = if (gain >= 0.99f) {
            pcm
        } else {
            ShortArray(pcm.size) { i -> (pcm[i] * gain).toInt().toShort() }
        }
        manager.dispatchPlayerEvent(this, "started", 0L)
        toneThread = Thread({
            var left = if (loops < 0) Int.MAX_VALUE else loops
            while (left > 0 && state == STARTED && !Thread.currentThread().isInterrupted) {
                if (scaledPcm.isNotEmpty() && manager.globalAudioEnabled && !muted) {
                    manager.playPcmSequence(scaledPcm, RetroToneSynth.NATIVE_SAMPLE_RATE)
                } else {
                    break
                }
                if (loops > 0) left--
            }
            synchronized(this@VmMediaPlayer) {
                if (state == STARTED) {
                    state = PREFETCHED
                    manager.dispatchPlayerEvent(this@VmMediaPlayer, "endOfMedia", getDurationUs())
                }
            }
        }, "KafeME-WavPcm").apply {
            isDaemon = true
            start()
        }
    }

    private fun startNokiaTonePlayback() {
        state = STARTED
        val gain = if (muted) 0f else (volumeLevel / 100f) * 0.60f
        val freq = nokiaFreqHz.toFloat()
        val dur = nokiaDurationMs
        if (freq > 20f && dur > 0 && gain > 0.01f) {
            manager.playSimpleTone(freq, dur, gain)
        }
        state = PREFETCHED
    }

    private fun startToneSequencePlayback() {
        val seq = toneSequence ?: rawBytes
        if (seq == null || seq.isEmpty()) {
            state = PREFETCHED
            return
        }
        state = STARTED
        toneThread?.interrupt()
        val loops = loopCount
        toneThread = Thread({
            val pcm = synthesizeToneSequence(seq, if (muted) 0f else volumeLevel / 100f)
            var left = if (loops < 0) Int.MAX_VALUE else loops
            while (left > 0 && state == STARTED && !Thread.currentThread().isInterrupted) {
                if (pcm.isNotEmpty() && manager.globalAudioEnabled && !muted) {
                    manager.playPcmSequence(pcm, RetroToneSynth.NATIVE_SAMPLE_RATE)
                } else {
                    break
                }
                if (loops > 0) left--
            }
            synchronized(this@VmMediaPlayer) {
                if (state == STARTED) {
                    state = PREFETCHED
                    manager.dispatchPlayerEvent(this@VmMediaPlayer, "endOfMedia", 0L)
                }
            }
        }, "KafeME-ToneSeq").apply {
            isDaemon = true
            start()
        }
    }

    /**
     * Renders JSR-135 MIDP ToneControl byte sequence into crisp 16-bit 44.1 kHz mono PCM.
     */
    private fun synthesizeToneSequence(seq: ByteArray, masterGain: Float): ShortArray {
        val sampleRate = RetroToneSynth.NATIVE_SAMPLE_RATE
        var tempoBpm = 120
        var resolution = 64
        var localVol = 100

        val blocks = HashMap<Int, List<Pair<Int, Int>>>()
        val notes = ArrayList<Triple<Int, Int, Int>>()

        var i = 0
        var activeBlockId: Int? = null
        var activeBlockNotes: ArrayList<Pair<Int, Int>>? = null

        while (i + 1 < seq.size) {
            val cmd = seq[i].toInt()
            val arg = seq[i + 1].toInt()
            when (cmd) {
                -2 -> i += 2
                -3 -> { tempoBpm = (arg.coerceIn(5, 127) * 4); i += 2 }
                -4 -> { resolution = arg.coerceIn(1, 127); i += 2 }
                -5 -> {
                    activeBlockId = arg
                    activeBlockNotes = ArrayList()
                    i += 2
                }
                -6 -> {
                    if (activeBlockId != null && activeBlockNotes != null) {
                        blocks[activeBlockId] = activeBlockNotes
                    }
                    activeBlockId = null
                    activeBlockNotes = null
                    i += 2
                }
                -7 -> {
                    blocks[arg]?.forEach { (n, d) -> notes.add(Triple(n, d, localVol)) }
                    i += 2
                }
                -8 -> { localVol = arg.coerceIn(0, 100); i += 2 }
                -9 -> {
                    if (i + 3 < seq.size) {
                        val mult = arg.coerceIn(1, 32)
                        val note = seq[i + 2].toInt()
                        val dur = seq[i + 3].toInt().coerceAtLeast(1)
                        repeat(mult) {
                            if (activeBlockNotes != null) activeBlockNotes.add(note to dur)
                            else notes.add(Triple(note, dur, localVol))
                        }
                        i += 4
                    } else {
                        i += 2
                    }
                }
                else -> {
                    val dur = arg.coerceAtLeast(1)
                    if (activeBlockNotes != null) activeBlockNotes.add(cmd to dur)
                    else notes.add(Triple(cmd, dur, localVol))
                    i += 2
                }
            }
        }

        if (notes.isEmpty()) return ShortArray(0)

        val secPerUnit = (240.0 / tempoBpm.coerceAtLeast(20)) / resolution.coerceAtLeast(1)
        val out = ArrayList<Short>(sampleRate)
        val maxSamples = sampleRate * 12

        for ((note, durUnits, vol) in notes) {
            if (out.size >= maxSamples) break
            val count = (secPerUnit * durUnits * sampleRate).toInt().coerceIn(160, sampleRate * 2)
            if (note < 0) {
                repeat(count) { if (out.size < maxSamples) out.add(0) }
            } else {
                val freq = 440.0 * 2.0.pow((note - 69) / 12.0)
                val amp = (Short.MAX_VALUE * 0.52 * masterGain * (vol / 100.0)).toInt()
                val attack = minOf(88, count / 6).coerceAtLeast(1)
                val release = minOf(180, count / 4).coerceAtLeast(1)
                for (s in 0 until count) {
                    if (out.size >= maxSamples) break
                    val env = when {
                        s < attack -> s.toDouble() / attack
                        s > count - release -> (count - s).toDouble() / release
                        else -> 1.0
                    }
                    val phase = 2.0 * PI * freq * s / sampleRate
                    val wave = ((sin(phase) + sin(phase * 3.0) / 3.0 + sin(phase * 5.0) / 5.0) * 1.15).coerceIn(-1.0, 1.0)
                    out.add((wave * amp * env).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
                }
            }
        }

        return ShortArray(out.size) { out[it] }
    }
}
