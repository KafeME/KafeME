package com.example.engine.vm

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.Log
import android.util.SparseIntArray
import com.android.dx.command.dexer.Main as DexMain
import com.example.data.model.J2meGame
import com.example.data.model.ResolutionProfile
import com.example.engine.DetectedInputProfile
import com.example.engine.GameHapticsController
import com.example.engine.HandsetInputVendor
import com.example.engine.J2meFramebuffer
import com.example.engine.J2meInputDetector
import com.example.engine.J2meKeyCode
import com.example.engine.games.J2meMidletGame
import ru.playsoftware.j2meloader.EmulatorApplication
import ru.playsoftware.j2meloader.config.Config
import ru.playsoftware.j2meloader.config.ProfileModel
import ru.playsoftware.j2meloader.util.FileUtils
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.jar.JarFile
import java.util.zip.ZipFile
import javax.microedition.lcdui.Canvas as LcduiCanvas
import javax.microedition.lcdui.Display
import javax.microedition.lcdui.Displayable
import javax.microedition.midlet.MIDlet
import javax.microedition.shell.MicroActivity
import javax.microedition.shell.MicroLoader
import javax.microedition.shell.MidletThread
import javax.microedition.util.ContextHolder

/**
 * Full-speed native Android ART J2ME runtime powered by J2ME-Loader (Apache-2.0).
 *
 * Converts JAR bytecode to DEX once via `:dexlib` (cached under filesDir/j2me/converted/),
 * then executes the MIDlet natively via `DexClassLoader` + J2ME-Loader's full MIDP 2.0,
 * Nokia, Siemens, Sony Ericsson, Motorola, Samsung, M3G (OpenGL ES native), Micro3D,
 * RMS, and MMAPI (Sonivox EAS MIDI) API stack.
 *
 * Frames render into J2ME-Loader's virtual screen Bitmap and flow directly into KafeME's
 * OpenGL shader viewport, live ambient glow, virtual controls, haptics, and quick menu.
 */
class J2meLoaderRuntime(
    private val context: Context,
    private val game: J2meGame,
    private val haptics: GameHapticsController? = null,
    private val onStatusMessage: ((String) -> Unit)? = null
) : J2meMidletGame {

    companion object {
        private const val TAG = "J2meLoaderRuntime"
        private const val FINGERPRINT_FILE = "jar.fingerprint"
        private val dexConversionLock = Any()
        private val nextSessionToken = AtomicLong(0L)
        @Volatile private var activeSessionToken: Long = 0L
    }

    override val resolution: ResolutionProfile =
        ResolutionProfile.fromDimensions(game.resolution.width, game.resolution.height)
            ?: throw IllegalArgumentException(
                "Unsupported resolution ${game.resolution.width}x${game.resolution.height}. Only 240x320 and 320x240 are allowed."
            )

    override val softKeyLeftLabel: String
        get() = LcduiCanvas.getActiveHeadlessCanvas()?.headlessSoftKeyLeftLabel?.ifBlank { "Menu" } ?: "Menu"

    override val softKeyRightLabel: String
        get() = LcduiCanvas.getActiveHeadlessCanvas()?.headlessSoftKeyRightLabel?.ifBlank { "Back" } ?: "Back"

    @Volatile
    override var inputProfile: DetectedInputProfile = DetectedInputProfile.NOKIA_DEFAULT
        private set

    private val exitRequested = AtomicBoolean(false)
    override val hasRequestedExit: Boolean get() = exitRequested.get()

    private val destroyed = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)
    private val loadingState = AtomicLong(0L) // increments on status text change
    @Volatile private var statusText: String = "Preparing game…"
    @Volatile private var errorText: String? = null
    override val launchStatusText: String get() = statusText
    override val launchErrorText: String? get() = errorText
    @Volatile private var exitListener: (() -> Unit)? = null
    @Volatile private var autoSaveListener: (() -> Unit)? = null
    @Volatile private var midletInstance: MIDlet? = null
    @Volatile private var microLoader: MicroLoader? = null
    @Volatile private var microActivity: MicroActivity? = null
    @Volatile private var bootThread: Thread? = null

    private val safeId = "game_${game.id}"
    private val j2meRoot = File(context.applicationContext.filesDir, "j2me")
    private val appDir = File(j2meRoot, "converted/$safeId")
    @Volatile private var sessionToken: Long = 0L

    override fun setExitListener(listener: (() -> Unit)?) {
        exitListener = listener
    }

    override fun setAutoSaveListener(listener: (() -> Unit)?) {
        autoSaveListener = listener
    }

    override fun startApp() {
        val myToken = nextSessionToken.incrementAndGet()
        sessionToken = myToken
        activeSessionToken = myToken
        destroyed.set(false)
        exitRequested.set(false)
        paused.set(false)
        errorText = null
        updateStatus("Loading game…")

        val jarPath = game.jarLocalPath
        if (jarPath.isNullOrBlank()) {
            fail("JAR file path missing")
            return
        }
        val jarFile = File(jarPath)
        if (!jarFile.exists()) {
            fail("JAR file not found")
            return
        }

        EmulatorApplication.init(context.applicationContext)
        Config.initRoot(j2meRoot)
        ContextHolder.setVibration(haptics?.enabled ?: true)

        val hostActivity = microActivity ?: MicroActivity(
            context.applicationContext,
            MicroActivity.getGlobalHostActivity(),
            object : MicroActivity.HostCallback {
                override fun onCurrentChanged(current: Displayable?) {
                    // Canvas.showHeadless() already wakes KafeME's frame loop.
                }

                override fun onExitRequested() {
                    if (activeSessionToken == myToken && !destroyed.get()) {
                        requestHostExit()
                    }
                }

                override fun onToast(message: String) {
                    if (activeSessionToken == myToken && !destroyed.get()) {
                        onStatusMessage?.invoke(message)
                    }
                }
            }
        ).also { microActivity = it }

        hostActivity.setVisible(true)
        ContextHolder.setCurrentActivity(hostActivity)
        MidletThread.setExitListener {
            if (activeSessionToken == myToken && !destroyed.get()) {
                requestHostExit()
            }
        }
        runCatching { javax.microedition.media.Manager.closeAllPlayers() }
        runCatching { MidletThread.stopAndReset() }
        runCatching { Display.initDisplay() }
        LcduiCanvas.resetHeadlessState()

        val worker = Thread({
            try {
                val detectedProfile = detectInputProfileFromJar(jarFile)
                inputProfile = detectedProfile
                loadingState.incrementAndGet()
                Log.i(
                    TAG,
                    "Detected input profile for ${game.title}: ${detectedProfile.variantLabel} " +
                        "(${detectedProfile.detailSummary}) — ${detectedProfile.detectionReason}"
                )

                ensureConvertedDex(jarFile)
                if (destroyed.get()) return@Thread

                updateStatus("Starting engine…")
                val loader = MicroLoader(context.applicationContext, appDir.absolutePath)
                microLoader = loader

                val profile = buildProfile(detectedProfile)
                if (!loader.initWithProfile(profile)) {
                    fail("Failed to initialize J2ME runtime")
                    return@Thread
                }
                loader.applyConfiguration()
                javax.microedition.media.Manager.reloadPlugins()

                val midlets = loader.loadMIDletList()
                val mainClass = midlets.keys.firstOrNull()
                if (mainClass.isNullOrBlank()) {
                    fail("No MIDlet entry point found in JAR")
                    return@Thread
                }

                if (destroyed.get()) return@Thread
                updateStatus("Launching…")

                val instance = loader.loadMIDlet(mainClass)
                midletInstance = instance
                if (destroyed.get()) {
                    runCatching { instance.destroyApp(true) }
                    return@Thread
                }

                instance.startApp()
                autoSaveListener?.invoke()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to launch ${game.title} via J2ME-Loader", t)
                if (!destroyed.get()) {
                    fail(t.message?.take(160) ?: t.javaClass.simpleName)
                }
            }
        }, "KafeME-J2MELoader-${game.id}").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY + 1
        }
        bootThread = worker
        worker.start()
    }

    private fun ensureConvertedDex(jarFile: File) {
        synchronized(dexConversionLock) {
            val dexFile = File(appDir, "converted.dex")
            val confFile = File(appDir, "converted.dex.conf")
            val resJar = File(appDir, "res.jar")
            val fpFile = File(appDir, FINGERPRINT_FILE)
            val expectedFp = "${jarFile.length()}:${jarFile.lastModified()}"

            if (dexFile.exists() && dexFile.length() > 0 &&
                confFile.exists() && resJar.exists() &&
                fpFile.exists() && fpFile.readText().trim() == expectedFp
            ) {
                return
            }

            updateStatus("Optimizing game…")
            val tmpDir = File(j2meRoot, "converted/.tmp_$safeId")
            FileUtils.deleteDirectory(tmpDir)
            if (!tmpDir.mkdirs()) {
                throw IllegalStateException("Cannot create conversion directory: $tmpDir")
            }

            val tmpDex = File(tmpDir, "converted.dex")
            val tmpConf = File(tmpDir, "converted.dex.conf")
            val tmpResJar = File(tmpDir, "res.jar")

            // Copy original JAR as res.jar for fast resource streaming
            jarFile.inputStream().use { input ->
                FileOutputStream(tmpResJar).use { output -> input.copyTo(output) }
            }

            // Extract MANIFEST.MF verbatim for Descriptor parsing
            ZipFile(jarFile).use { zip ->
                val mfEntry = zip.getEntry(JarFile.MANIFEST_NAME)
                    ?: throw IllegalStateException("JAR is missing META-INF/MANIFEST.MF")
                zip.getInputStream(mfEntry).use { input ->
                    FileOutputStream(tmpConf).use { output -> input.copyTo(output) }
                }
            }

            // Run J2ME-Loader's dexlib converter (ASM bytecode rewriter + dx)
            DexMain.main(
                arrayOf(
                    "--no-optimize",
                    "--core-library",
                    "--output=${tmpDex.absolutePath}",
                    jarFile.absolutePath
                )
            )

            if (!tmpDex.exists() || tmpDex.length() == 0L) {
                throw IllegalStateException("DEX conversion produced no output")
            }

            File(tmpDir, FINGERPRINT_FILE).writeText(expectedFp)

            FileUtils.deleteDirectory(appDir)
            if (!tmpDir.renameTo(appDir)) {
                // Fallback copy if rename crosses mount boundary
                FileUtils.copyFiles(tmpDir, appDir, null)
                FileUtils.deleteDirectory(tmpDir)
            }
        }
    }

    private fun detectInputProfileFromJar(jarFile: File): DetectedInputProfile = runCatching {
        val classes = HashMap<String, ParsedClassFile>()
        val manifestProps = LinkedHashMap<String, String>()
        ZipFile(jarFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                when {
                    entry.name.equals("META-INF/MANIFEST.MF", ignoreCase = true) -> {
                        val bytes = zip.getInputStream(entry).use { it.readBytes() }
                        parseManifest(bytes, manifestProps)
                    }
                    entry.name.endsWith(".class", ignoreCase = true) -> {
                        val bytes = zip.getInputStream(entry).use { it.readBytes() }
                        ClassFileParser.parse(bytes)?.let { parsed ->
                            classes[parsed.thisClassName] = parsed
                        }
                    }
                }
            }
        }
        val hintName = "${game.title} ${jarFile.name}"
        J2meInputDetector.detect(classes, manifestProps, hintName)
    }.getOrElse { err ->
        Log.w(TAG, "Input profile detection failed for ${game.title}, defaulting to Nokia", err)
        DetectedInputProfile.NOKIA_DEFAULT
    }

    private fun parseManifest(bytes: ByteArray, out: MutableMap<String, String>) {
        val text = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
        val unfolded = mutableListOf<String>()
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trimEnd('\r')
            if (line.isEmpty()) continue
            if ((line.startsWith(' ') || line.startsWith('\t')) && unfolded.isNotEmpty()) {
                unfolded[unfolded.lastIndex] = unfolded.last() + line.trimStart()
            } else {
                unfolded.add(line)
            }
        }
        for (line in unfolded) {
            val colon = line.indexOf(':')
            if (colon > 0) {
                val key = line.substring(0, colon).trim()
                val value = line.substring(colon + 1).trim()
                if (key.isNotEmpty()) out[key] = value
            }
        }
    }

    private fun buildProfile(detected: DetectedInputProfile): ProfileModel {
        val model = ProfileModel(File(Config.getConfigsDir(), safeId))
        model.screenWidth = resolution.width
        model.screenHeight = resolution.height
        model.screenBackgroundColor = 0x000000
        model.screenScaleRatio = 100
        model.screenScaleType = 1
        model.screenGravity = 2
        model.screenFilter = false
        // Enable immediate event dispatch for MIDlets that tight-spin on a non-volatile flag
        // after repaint() (e.g., Castlevania: Aria of Sorrow Portrait), which otherwise starves
        // MIDletEventQueue on Android ART and drops all key input.
        model.immediateMode = detected.requiresImmediateMode
        // Mode 0 renders into offscreenCopy ARGB_8888 Bitmap for KafeME's GL shader viewport + ambient glow
        model.graphicsMode = 0
        model.parallelRedrawScreen = false
        model.forceFullscreen = true
        model.showFps = false
        model.fpsLimit = 60
        model.touchInput = true
        model.showKeyboard = false
        model.fontSizeSmall = 12
        model.fontSizeMedium = 14
        model.fontSizeLarge = 16
        model.fontAA = true
        model.m3gForceDisableLighting = false
        model.disablePause = false
        model.soundBank = game.soundBank?.takeIf { it.isNotBlank() }

        // Sync J2ME-Loader's KeyMapper layout with detected handset profile
        when (detected.vendor) {
            HandsetInputVendor.SIEMENS -> {
                model.keyCodesLayout = 1 // SIEMENS_LAYOUT
            }
            HandsetInputVendor.MOTOROLA -> {
                if (detected.downKey == -6 && detected.leftKey == -2 && detected.rightKey == -5) {
                    model.keyCodesLayout = 2 // MOTOROLA_LAYOUT (classic P2K)
                } else {
                    model.keyCodesLayout = 3 // CUSTOM_LAYOUT (Motorola Standard MIDP + -21/-22/-20)
                    model.keyCodeMap = SparseIntArray().apply {
                        put(LcduiCanvas.KEY_SOFT_LEFT, detected.softLeftKey)
                        put(LcduiCanvas.KEY_SOFT_RIGHT, detected.softRightKey)
                        put(LcduiCanvas.KEY_FIRE, detected.fireKey)
                    }
                }
            }
            HandsetInputVendor.NOKIA -> {
                model.keyCodesLayout = 0 // DEFAULT_LAYOUT
            }
        }

        val baseProps = runCatching {
            ContextHolder.getAssetAsString("defaults/system.props")
        }.getOrDefault(
            "microedition.encoding: ISO-8859-1\n" +
                "microedition.locale: en-US\n"
        )
        val filteredProps = baseProps.lineSequence()
            .filterNot { it.trimStart().startsWith("microedition.platform:") }
            .joinToString("\n")
        model.systemProperties = "microedition.platform: ${detected.platformProperty}\n$filteredProps\n"
        return model
    }

    private fun updateStatus(msg: String) {
        statusText = msg
        loadingState.incrementAndGet()
    }

    private fun fail(msg: String) {
        errorText = msg
        statusText = msg
        loadingState.incrementAndGet()
        onStatusMessage?.invoke("Error: $msg")
    }

    private fun requestHostExit() {
        if (exitRequested.compareAndSet(false, true)) {
            exitListener?.invoke()
        }
    }

    override fun reset() {
        destroyApp()
        startApp()
    }

    override fun keyPressed(keyCode: Int) {
        val canvas = LcduiCanvas.getActiveHeadlessCanvas() ?: return
        canvas.postKeyPressed(mapKey(keyCode))
    }

    override fun keyReleased(keyCode: Int) {
        val canvas = LcduiCanvas.getActiveHeadlessCanvas() ?: return
        canvas.postKeyReleased(mapKey(keyCode))
    }

    override fun rawKeyPressed(keyCode: Int) {
        LcduiCanvas.getActiveHeadlessCanvas()?.postKeyPressed(keyCode)
    }

    override fun rawKeyReleased(keyCode: Int) {
        LcduiCanvas.getActiveHeadlessCanvas()?.postKeyReleased(keyCode)
    }

    private fun mapKey(keyCode: Int): Int {
        val profile = inputProfile
        return when (keyCode) {
            J2meKeyCode.KEY_UP -> LcduiCanvas.KEY_UP
            J2meKeyCode.KEY_DOWN -> LcduiCanvas.KEY_DOWN
            J2meKeyCode.KEY_LEFT -> LcduiCanvas.KEY_LEFT
            J2meKeyCode.KEY_RIGHT -> LcduiCanvas.KEY_RIGHT
            J2meKeyCode.KEY_FIRE -> LcduiCanvas.KEY_FIRE
            J2meKeyCode.KEY_SOFT_LEFT -> LcduiCanvas.KEY_SOFT_LEFT
            J2meKeyCode.KEY_SOFT_RIGHT -> LcduiCanvas.KEY_SOFT_RIGHT
            J2meKeyCode.KEY_CLEAR -> LcduiCanvas.KEY_CLEAR
            J2meKeyCode.KEY_NUM2 -> if (profile.preferDpadForCardinals) LcduiCanvas.KEY_UP else LcduiCanvas.KEY_NUM2
            J2meKeyCode.KEY_NUM8 -> if (profile.preferDpadForCardinals) LcduiCanvas.KEY_DOWN else LcduiCanvas.KEY_NUM8
            J2meKeyCode.KEY_NUM4 -> if (profile.preferDpadForCardinals) LcduiCanvas.KEY_LEFT else LcduiCanvas.KEY_NUM4
            J2meKeyCode.KEY_NUM6 -> if (profile.preferDpadForCardinals) LcduiCanvas.KEY_RIGHT else LcduiCanvas.KEY_NUM6
            J2meKeyCode.KEY_NUM5 -> if (profile.preferFireKeyForNum5) LcduiCanvas.KEY_FIRE else LcduiCanvas.KEY_NUM5
            else -> keyCode
        }
    }

    override fun tick(deltaSeconds: Float) {
        // J2ME-Loader executes the MIDlet's own native ART threads and EventQueue.
    }

    override fun paint(fb: J2meFramebuffer) {
        fb.clear(0xFF000000.toInt())
    }

    override fun paintToBitmap(target: Bitmap, fallbackFb: J2meFramebuffer): Boolean {
        val canvas = LcduiCanvas.getActiveHeadlessCanvas()
        if (canvas != null && errorText == null) {
            if (canvas.copyHeadlessBitmapTo(target)) {
                return true
            }
        }
        drawStatusBitmap(target)
        return true
    }

    private fun drawStatusBitmap(target: Bitmap) {
        Canvas(target).drawColor(Color.BLACK)
    }

    override fun frameGeneration(): Long {
        val canvasGen = LcduiCanvas.getHeadlessFrameGeneration()
        return if (canvasGen > 0L) canvasGen else -(loadingState.get() + 1L)
    }

    override fun awaitNextFrame(lastGen: Long, timeoutMs: Long): Long {
        if (lastGen >= 0L) {
            return LcduiCanvas.awaitHeadlessNextFrame(lastGen, timeoutMs)
        }
        val gen = LcduiCanvas.awaitHeadlessNextFrame(0L, timeoutMs.coerceAtMost(50L))
        return if (gen > 0L) gen else -(loadingState.get() + 1L)
    }

    override fun saveProgress() {
        // J2ME-Loader flushes RMS records directly to disk inside filesDir/j2me/data/<id>/.
        autoSaveListener?.invoke()
    }

    override fun onPauseLifecycle() {
        if (paused.compareAndSet(false, true)) {
            microActivity?.setVisible(false)
            LcduiCanvas.getActiveHeadlessCanvas()?.hideHeadless()
            runCatching { midletInstance?.pauseApp() }
        }
    }

    override fun onResumeLifecycle() {
        if (paused.compareAndSet(true, false)) {
            microActivity?.setVisible(true)
            LcduiCanvas.getActiveHeadlessCanvas()?.showHeadless()
            runCatching { midletInstance?.startApp() }
        }
    }

    override fun setAudioEnabled(enabled: Boolean) {
        // Audio controls are respected by J2ME-Loader's MMAPI players during playback.
    }

    override fun setGameHapticsEnabled(enabled: Boolean) {
        ContextHolder.setVibration(enabled)
    }

    override fun destroyApp() {
        if (!destroyed.compareAndSet(false, true)) return
        val isStillActive = activeSessionToken == sessionToken
        if (isStillActive) {
            MidletThread.setExitListener(null)
        }
        microActivity?.setVisible(false)
        microActivity?.setHostCallback(null)

        val instance = midletInstance
        midletInstance = null
        instance?.markHostDestroyed()

        // Immediately silence any active MIDI/WAV/MP3/tone players only if no newer session took over.
        if (isStillActive) {
            runCatching { javax.microedition.media.Manager.closeAllPlayers() }
            runCatching { LcduiCanvas.getActiveHeadlessCanvas()?.hideHeadless() }
        }
        if (instance != null) {
            val t = Thread({
                runCatching { instance.destroyApp(true) }
            }, "KafeME-DestroyMIDlet")
            t.isDaemon = true
            t.start()
            runCatching { t.join(350L) }
        }
        if (activeSessionToken == sessionToken) {
            runCatching { MidletThread.stopAndReset() }
            // Clean up any player created or restarted during destroyApp() / teardown.
            runCatching { javax.microedition.media.Manager.closeAllPlayers() }
            runCatching { Display.initDisplay() }
            runCatching { LcduiCanvas.resetHeadlessState() }
        }
        bootThread?.interrupt()
        bootThread = null
    }
}
