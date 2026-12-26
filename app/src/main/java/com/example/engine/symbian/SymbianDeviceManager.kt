package com.example.engine.symbian

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.util.Log
import com.example.engine.shader.ShaderPreset
import com.github.eka2l1.emu.Emulator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class SymbianShaderConfig(
    val filterShaderName: String,
    val nearestNeighbor: Boolean,
    val lockUpscaleMethod: Boolean
)

data class SymbianRomDownloadState(
    val isDownloading: Boolean = false,
    val isInstalling: Boolean = false,
    val stageLabel: String = "",
    val activeFileName: String = "",
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = SymbianDeviceManager.TOTAL_N95_BYTES,
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class SymbianInstallOutcome(
    val uid: Long,
    val appName: String,
    val iconBitmap: Bitmap? = null,
    val iconPath: String? = null
)

/**
 * Manages the Nokia N95 (S60v3, RM-159) Symbian OS system ROM fetched on-demand
 * from KafeME/KafeME-DB, plus headless EKA2L1 device selection and game package installation.
 *
 * Users never see or interact with EKA2L1's standalone device manager or Symbian home screen.
 */
object SymbianDeviceManager {
    private const val TAG = "SymbianDeviceManager"

    const val N95_DISPLAY_NAME = "Nokia N95 (S60v3)"
    const val N95_ROM_BYTES = 60_600_320L
    const val N95_RPKG_BYTES = 100_104_625L
    const val TOTAL_N95_BYTES = N95_ROM_BYTES + N95_RPKG_BYTES

    const val N95_ROM_URL =
        "https://raw.githubusercontent.com/KafeME/KafeME-DB/main/Device%20roms/N95%20(S60v3)/N95.ROM"
    const val N95_RPKG_URL =
        "https://raw.githubusercontent.com/KafeME/KafeME-DB/main/Device%20roms/N95%20(S60v3)/N95.RPKG"

    const val EXTERNAL_REJECT_MESSAGE =
        "Due to complexity involved in symbian roms, only roms downloaded from store are accepted"

    private const val MARKER_FILE = "n95_installed.flag"
    private val SYMBIAN_EXTENSIONS = setOf("sis", "sisx", "n-gage", "ngage")

    private val _downloadState = MutableStateFlow(SymbianRomDownloadState())
    val downloadState: StateFlow<SymbianRomDownloadState> = _downloadState.asStateFlow()

    @Volatile
    private var cancelled = false

    fun isSymbianFileName(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        val lower = name.trim().lowercase()
        return SYMBIAN_EXTENSIONS.any { ext -> lower.endsWith(".$ext") }
    }

    fun getRootDir(context: Context): File =
        File(context.applicationContext.filesDir, "eka2l1")

    private fun markerFile(context: Context): File =
        File(getRootDir(context), MARKER_FILE)

    /**
     * Maps KafeME's Display [ShaderPreset] to EKA2L1's bundled GLSL ES 3.00 upscale shaders
     * located in `assets/resources/upscale/<name>.frag` plus texture filter mode.
     */
    fun mapShaderPresetToSymbian(preset: ShaderPreset): SymbianShaderConfig = when (preset) {
        ShaderPreset.PIXEL_PERFECT -> SymbianShaderConfig(
            filterShaderName = "",
            nearestNeighbor = true,
            lockUpscaleMethod = false
        )
        ShaderPreset.BILINEAR -> SymbianShaderConfig(
            filterShaderName = "",
            nearestNeighbor = false,
            lockUpscaleMethod = false
        )
        ShaderPreset.SHARP_BILINEAR -> SymbianShaderConfig(
            filterShaderName = "fxaa",
            nearestNeighbor = false,
            lockUpscaleMethod = true
        )
        ShaderPreset.CRT_SCANLINES -> SymbianShaderConfig(
            filterShaderName = "CRT-Lottes",
            nearestNeighbor = false,
            lockUpscaleMethod = true
        )
        ShaderPreset.LCD_TFT_GRID -> SymbianShaderConfig(
            filterShaderName = "zfast_lcd_mobile",
            nearestNeighbor = true,
            lockUpscaleMethod = true
        )
        ShaderPreset.XBR_PIXEL_ART -> SymbianShaderConfig(
            filterShaderName = "4xBR",
            nearestNeighbor = true,
            lockUpscaleMethod = true
        )
        ShaderPreset.HQ_SMOOTH -> SymbianShaderConfig(
            filterShaderName = "4xhq",
            nearestNeighbor = true,
            lockUpscaleMethod = true
        )
        ShaderPreset.RETRO_VIVID -> SymbianShaderConfig(
            filterShaderName = "natural",
            nearestNeighbor = false,
            lockUpscaleMethod = true
        )
        ShaderPreset.CUSTOM_GLSL -> SymbianShaderConfig(
            filterShaderName = "",
            nearestNeighbor = false,
            lockUpscaleMethod = false
        )
    }

    /**
     * Updates EKA2L1's `config.yml` display filtering & integer-scaling entries without
     * disturbing any other existing configuration keys.
     */
    fun applyGlobalDisplayConfig(
        context: Context,
        preset: ShaderPreset,
        integerScaling: Boolean
    ) {
        val cfg = mapShaderPresetToSymbian(preset)
        val root = getRootDir(context).apply { mkdirs() }
        val configFile = File(root, "config.yml")
        runCatching {
            upsertYamlKeys(
                file = configFile,
                updates = linkedMapOf(
                    "enable-nearest-neighbor-filter" to cfg.nearestNeighbor.toString(),
                    "integer-scaling" to integerScaling.toString()
                )
            )
        }.onFailure {
            Log.w(TAG, "Failed updating EKA2L1 config.yml display options", it)
        }
    }

    /**
     * Writes per-app `compat/<UID_HEX>.yml` so EKA2L1 activates the mapped bundled upscale
     * shader (`resources/upscale/<name>.frag`) when launching or updating the Symbian app.
     * Preserves all existing per-app compatibility keys (e.g., `t9-bypass-hack`, `time-delay`).
     */
    fun applyAppShaderConfig(
        context: Context,
        uid: Long,
        preset: ShaderPreset
    ) {
        if (uid == 0L) return
        val cfg = mapShaderPresetToSymbian(preset)
        val compatDir = File(getRootDir(context), "compat").apply { mkdirs() }
        val hexUid = uid.toUInt().toString(16).uppercase()
        val compatFile = File(compatDir, "$hexUid.yml")
        runCatching {
            upsertYamlKeys(
                file = compatFile,
                updates = linkedMapOf(
                    "screen-upscale-method" to if (cfg.lockUpscaleMethod) "1" else "0",
                    "filter-shader-path" to if (cfg.filterShaderName.isEmpty()) "\"\"" else cfg.filterShaderName
                )
            )
        }.onFailure {
            Log.w(TAG, "Failed updating EKA2L1 compat/$hexUid.yml shader config", it)
        }
    }

    private fun upsertYamlKeys(file: File, updates: Map<String, String>) {
        val lines = if (file.exists()) file.readLines().toMutableList() else mutableListOf()
        val remaining = LinkedHashMap(updates)
        for (i in lines.indices) {
            val trimmed = lines[i].trimStart()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            val colonIdx = trimmed.indexOf(':')
            if (colonIdx <= 0) continue
            val key = trimmed.substring(0, colonIdx).trim()
            val replacement = remaining.remove(key) ?: continue
            val indent = lines[i].takeWhile { it == ' ' || it == '\t' }
            lines[i] = "$indent$key: $replacement"
        }
        for ((k, v) in remaining) {
            lines.add("$k: $v")
        }
        file.parentFile?.mkdirs()
        file.writeText(lines.joinToString("\n", postfix = "\n"))
    }

    /**
     * Fast disk check so the Store/UI never has to load the 31 MB native EKA2L1 library
     * just to verify whether the N95 firmware is already installed.
     */
    fun isN95Installed(context: Context): Boolean {
        return markerFile(context).exists()
    }

    fun cancelDownload() {
        cancelled = true
    }

    /**
     * Downloads N95.ROM and N95.RPKG from KafeME-DB (reusing complete cached files on retry)
     * and installs them silently into EKA2L1 via the isolated `:symbian_tool` process.
     */
    suspend fun downloadAndInstallN95(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        if (isN95Installed(context)) {
            return@withContext Result.success(Unit)
        }
        cancelled = false
        val appCtx = context.applicationContext
        val cacheDir = File(getRootDir(appCtx), "firmware_cache").apply { mkdirs() }
        val romFile = File(cacheDir, "N95.ROM")
        val rpkgFile = File(cacheDir, "N95.RPKG")
        val romTmp = File(cacheDir, "N95.ROM.part")
        val rpkgTmp = File(cacheDir, "N95.RPKG.part")

        try {
            if (!romFile.exists() || romFile.length() != N95_ROM_BYTES) {
                _downloadState.value = SymbianRomDownloadState(
                    isDownloading = true,
                    stageLabel = "Downloading N95 ROM (1/2)…",
                    activeFileName = "N95.ROM",
                    downloadedBytes = 0L,
                    totalBytes = TOTAL_N95_BYTES
                )

                downloadWithProgress(N95_ROM_URL, romTmp) { fileBytes ->
                    _downloadState.value = SymbianRomDownloadState(
                        isDownloading = true,
                        stageLabel = "Downloading N95 ROM (1/2)…",
                        activeFileName = "N95.ROM",
                        downloadedBytes = fileBytes.coerceAtMost(N95_ROM_BYTES),
                        totalBytes = TOTAL_N95_BYTES
                    )
                }
                if (cancelled) error("Download cancelled")
                if (romFile.exists()) romFile.delete()
                if (!romTmp.renameTo(romFile)) {
                    romTmp.copyTo(romFile, overwrite = true)
                    romTmp.delete()
                }
            }

            if (!rpkgFile.exists() || rpkgFile.length() != N95_RPKG_BYTES) {
                _downloadState.value = SymbianRomDownloadState(
                    isDownloading = true,
                    stageLabel = "Downloading N95 System (2/2)…",
                    activeFileName = "N95.RPKG",
                    downloadedBytes = N95_ROM_BYTES,
                    totalBytes = TOTAL_N95_BYTES
                )

                downloadWithProgress(N95_RPKG_URL, rpkgTmp) { fileBytes ->
                    _downloadState.value = SymbianRomDownloadState(
                        isDownloading = true,
                        stageLabel = "Downloading N95 System (2/2)…",
                        activeFileName = "N95.RPKG",
                        downloadedBytes = N95_ROM_BYTES + fileBytes.coerceAtMost(N95_RPKG_BYTES),
                        totalBytes = TOTAL_N95_BYTES
                    )
                }
                if (cancelled) error("Download cancelled")
                if (rpkgFile.exists()) rpkgFile.delete()
                if (!rpkgTmp.renameTo(rpkgFile)) {
                    rpkgTmp.copyTo(rpkgFile, overwrite = true)
                    rpkgTmp.delete()
                }
            }

            _downloadState.value = SymbianRomDownloadState(
                isDownloading = false,
                isInstalling = true,
                stageLabel = "Installing Nokia N95 firmware…",
                activeFileName = "Nokia N95",
                downloadedBytes = TOTAL_N95_BYTES,
                totalBytes = TOTAL_N95_BYTES
            )

            val reply = runInToolProcess(
                context = appCtx,
                what = SymbianToolService.MSG_INSTALL_N95,
                args = Bundle().apply {
                    putString(SymbianToolService.KEY_ROM_PATH, romFile.absolutePath)
                    putString(SymbianToolService.KEY_RPKG_PATH, rpkgFile.absolutePath)
                }
            )
            if (!reply.getBoolean(SymbianToolService.KEY_OK, false)) {
                error(reply.getString(SymbianToolService.KEY_ERROR) ?: "Failed to install N95 Symbian ROM")
            }

            val fwCode = reply.getString(SymbianToolService.KEY_FIRMWARE_CODE).orEmpty().ifBlank { "RM-159" }
            markerFile(appCtx).parentFile?.mkdirs()
            markerFile(appCtx).writeText(fwCode)

            // Remove temporary download blobs after extraction to save ~154 MB
            romFile.delete()
            rpkgFile.delete()

            _downloadState.value = SymbianRomDownloadState()
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed installing N95 Symbian firmware", t)
            romTmp.delete()
            rpkgTmp.delete()
            val msg = t.message ?: "Failed to install N95 Symbian ROM"
            _downloadState.value = SymbianRomDownloadState(
                isDownloading = false,
                isInstalling = false,
                stageLabel = "",
                errorMessage = msg
            )
            Result.failure(t)
        }
    }

    fun clearDownloadError() {
        _downloadState.value = SymbianRomDownloadState()
    }

    /**
     * Silently initializes EKA2L1 and activates the Nokia N95 (RM-159) device in the background.
     * Should only be called inside isolated Symbian processes (`:symbian` or `:symbian_tool`).
     */
    fun ensureDeviceSelected(context: Context): Int {
        Emulator.initializeHeadless(context.applicationContext)
        Emulator.rescanDevices()
        val codes = runCatching { Emulator.getDeviceFirmwareCodes() }.getOrNull().orEmpty()
        val names = runCatching { Emulator.getDevices() }.getOrNull().orEmpty()
        if (codes.isEmpty() && names.isEmpty()) {
            markerFile(context).delete()
            throw IllegalStateException("Nokia N95 Symbian ROM is not installed.")
        }
        val n95Idx = codes.indexOfFirst { it.contains("RM-159", ignoreCase = true) || it.contains("RM-160", ignoreCase = true) }
            .takeIf { it >= 0 }
            ?: names.indexOfFirst { it.contains("N95", ignoreCase = true) }.takeIf { it >= 0 }
            ?: 0
        Emulator.setCurrentDevice(n95Idx, false)
        Emulator.loadConfig()
        return n95Idx
    }

    /**
     * Installs a store-downloaded `.sis`, `.sisx`, or `.n-gage` package into the headless N95 device
     * via the isolated `:symbian_tool` process, returning the discovered app UID and saved icon path.
     */
    suspend fun installGamePackage(
        context: Context,
        packageFile: File,
        fallbackTitle: String
    ): Result<SymbianInstallOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val reply = runInToolProcess(
                context = context.applicationContext,
                what = SymbianToolService.MSG_INSTALL_GAME,
                args = Bundle().apply {
                    putString(SymbianToolService.KEY_PACKAGE_PATH, packageFile.absolutePath)
                    putString(SymbianToolService.KEY_FALLBACK_TITLE, fallbackTitle)
                }
            )
            if (!reply.getBoolean(SymbianToolService.KEY_OK, false)) {
                val err = reply.getString(SymbianToolService.KEY_ERROR) ?: "Symbian game install failed"
                error(err)
            }
            SymbianInstallOutcome(
                uid = reply.getLong(SymbianToolService.KEY_UID, 0L),
                appName = reply.getString(SymbianToolService.KEY_APP_NAME).orEmpty().ifBlank { fallbackTitle },
                iconPath = reply.getString(SymbianToolService.KEY_ICON_PATH)
            )
        }
    }

    private suspend fun runInToolProcess(
        context: Context,
        what: Int,
        args: Bundle
    ): Bundle {
        val processDead = CompletableDeferred<Unit>()
        val result = suspendCancellableCoroutine<Bundle> { cont ->
            var bound = false
            var remoteBinder: IBinder? = null
            var deathRecipient: IBinder.DeathRecipient? = null

            val conn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    val selfConn = this
                    if (service == null) {
                        if (cont.isActive) cont.resumeWithException(IllegalStateException("Symbian installer binder unavailable"))
                        return
                    }
                    remoteBinder = service
                    val dr = IBinder.DeathRecipient {
                        processDead.complete(Unit)
                        if (cont.isActive) {
                            cont.resumeWithException(
                                IllegalStateException("Symbian runtime process exited unexpectedly during setup")
                            )
                        }
                    }
                    deathRecipient = dr
                    try {
                        service.linkToDeath(dr, 0)
                    } catch (_: Throwable) {
                        processDead.complete(Unit)
                    }

                    val replyMessenger = Messenger(object : Handler(Looper.getMainLooper()) {
                        override fun handleMessage(msg: Message) {
                            val data = Bundle(msg.data)
                            if (bound) {
                                bound = false
                                runCatching { context.unbindService(selfConn) }
                            }
                            if (cont.isActive) cont.resume(data)
                        }
                    })

                    try {
                        val req = Message.obtain(null, what).apply {
                            this.data = args
                            this.replyTo = replyMessenger
                        }
                        Messenger(service).send(req)
                    } catch (t: Throwable) {
                        if (bound) {
                            bound = false
                            runCatching { context.unbindService(selfConn) }
                        }
                        if (cont.isActive) cont.resumeWithException(t)
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    processDead.complete(Unit)
                }
            }

            cont.invokeOnCancellation {
                if (bound) {
                    bound = false
                    runCatching { context.unbindService(conn) }
                }
                val b = remoteBinder
                val dr = deathRecipient
                if (b != null && dr != null) {
                    runCatching { b.unlinkToDeath(dr, 0) }
                }
            }

            val intent = Intent(context, SymbianToolService::class.java)
            bound = context.bindService(intent, conn, Context.BIND_AUTO_CREATE)
            if (!bound) {
                processDead.complete(Unit)
                if (cont.isActive) {
                    cont.resumeWithException(IllegalStateException("Failed to start Symbian installer service"))
                }
            }
        }
        // Wait briefly for the disposable :symbian_tool process to exit so the next
        // operation always starts with a fresh EKA2L1 runtime.
        withTimeoutOrNull(2_000L) { processDead.await() }
        return result
    }

    internal fun parseApps(raw: Array<String>): Map<Long, String> {
        val out = LinkedHashMap<Long, String>()
        var i = 0
        while (i + 1 < raw.size) {
            val uid = raw[i].toLongOrNull()
            if (uid != null) out[uid] = raw[i + 1]
            i += 2
        }
        return out
    }

    /**
     * Parses `Emulator.getPackages()` which returns triples: `[uid, extIndex, packageName]`.
     */
    internal fun parsePackages(raw: Array<String>): Map<Long, String> {
        val out = LinkedHashMap<Long, String>()
        var i = 0
        while (i + 2 < raw.size) {
            val uid = raw[i].toLongOrNull()
            if (uid != null) out[uid] = raw[i + 2]
            i += 3
        }
        return out
    }

    private val GENERIC_MATCH_TOKENS = setOf(
        "the", "and", "for", "hd", "3d", "2d", "n95", "n81", "n82", "n73", "e71",
        "s60", "s60v3", "symbian", "nokia", "game", "games", "mobile", "edition",
        "full", "signed", "ssigned", "ngage", "sis", "sisx", "ver", "version", "v1"
    )

    private fun normalizeLabel(value: String): String =
        value.lowercase()
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()

    private fun significantTokens(value: String): Set<String> =
        normalizeLabel(value)
            .split(' ')
            .filter { it.length >= 3 && it !in GENERIC_MATCH_TOKENS }
            .toSet()

    /**
     * Matches a Symbian game's registered app UID from `applist_server` using:
     * 1) exact UID match with newly installed package UIDs,
     * 2) normalized exact/substring match against package names & fallback title,
     * 3) best significant-token overlap score (ignoring generic words like "HD", "N95").
     */
    internal fun matchAppUid(
        apps: Map<Long, String>,
        fallbackTitle: String,
        preferredPackageUids: Set<Long> = emptySet(),
        preferredNames: Collection<String> = emptyList()
    ): Map.Entry<Long, String>? {
        if (apps.isEmpty()) return null

        // 1. Exact UID hit from newly installed packages
        for (pkgUid in preferredPackageUids) {
            apps.entries.firstOrNull { it.key == pkgUid }?.let { return it }
        }

        val candidates = (preferredNames + fallbackTitle)
            .map { normalizeLabel(it) }
            .filter { it.isNotBlank() }
            .distinct()

        // 2. Exact normalized name match
        for (cand in candidates) {
            apps.entries.firstOrNull { normalizeLabel(it.value) == cand }?.let { return it }
        }

        // 3. Compact alphanumeric substring match (handles "AssassinsCreed" vs "Assassin's creed HD")
        val compactCandidates = candidates.map { it.replace(" ", "") }.filter { it.length >= 4 }
        for (cand in compactCandidates) {
            apps.entries.firstOrNull { entry ->
                val compactApp = normalizeLabel(entry.value).replace(" ", "")
                compactApp.length >= 4 && (compactApp.contains(cand) || cand.contains(compactApp))
            }?.let { return it }
        }

        // 4. Token overlap scoring against all candidate labels
        val candTokens = candidates.flatMap { significantTokens(it) }.toSet()
        if (candTokens.isNotEmpty()) {
            var bestEntry: Map.Entry<Long, String>? = null
            var bestScore = 0
            for (entry in apps.entries) {
                val appTokens = significantTokens(entry.value)
                val overlap = appTokens.intersect(candTokens).size
                if (overlap > bestScore) {
                    bestScore = overlap
                    bestEntry = entry
                }
            }
            if (bestEntry != null && bestScore > 0) return bestEntry
        }

        return null
    }

    private fun downloadWithProgress(
        urlString: String,
        target: File,
        onProgress: (Long) -> Unit
    ) {
        var currentUrl = urlString
        var redirects = 0
        while (redirects < 5) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 45_000
                setRequestProperty("User-Agent", "KafeME-Android/1.0")
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: error("Redirect missing Location")
                    currentUrl = URL(URL(currentUrl), loc).toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) {
                    error("HTTP $code downloading N95 ROM")
                }
                conn.inputStream.use { input ->
                    FileOutputStream(target).use { output ->
                        val buf = ByteArray(64 * 1024)
                        var total = 0L
                        var lastEmit = 0L
                        while (true) {
                            if (cancelled) error("Download cancelled")
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            total += read
                            if (total - lastEmit >= 256 * 1024) {
                                lastEmit = total
                                onProgress(total)
                            }
                        }
                        onProgress(total)
                    }
                }
                return
            } finally {
                conn.disconnect()
            }
        }
        error("Too many redirects")
    }

    internal fun describeInstallDeviceError(code: Int): String = when (code) {
        Emulator.INSTALL_DEVICE_ERROR_NOT_EXIST -> "N95 ROM or RPKG file missing"
        Emulator.INSTALL_DEVICE_ERROR_INSUFFICENT -> "Insufficient storage space"
        Emulator.INSTALL_DEVICE_ERROR_RPKG_CORRUPT -> "N95.RPKG archive is corrupted"
        Emulator.INSTALL_DEVICE_ERROR_DETERMINE_PRODUCT_FAIL -> "Unable to identify N95 firmware product"
        Emulator.INSTALL_DEVICE_ERROR_ROM_FAIL_TO_COPY -> "Failed copying N95.ROM"
        Emulator.INSTALL_DEVICE_ERROR_ROM_CORRUPTED -> "N95.ROM is corrupted"
        else -> "Device install failed (code $code)"
    }

    internal fun describeNGageError(code: Int): String = when (code) {
        Emulator.INSTALL_NG_GAME_ERROR_NO_GAME_DATA_FOLDER -> "Missing N-Gage game data folder"
        Emulator.INSTALL_NG_GAME_ERROR_MORE_THAN_ONE_DATA_FOLDER -> "Multiple data folders found"
        Emulator.INSTALL_NG_GAME_ERROR_NO_GAME_REGISTERATION_INFO -> "Missing game registration info"
        Emulator.INSTALL_NG_GAME_ERROR_REGISTERATION_CORRUPTED -> "Game registration data corrupted"
        else -> "N-Gage install error ($code)"
    }
}
