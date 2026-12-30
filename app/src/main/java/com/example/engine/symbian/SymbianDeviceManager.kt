package com.example.engine.symbian

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.util.Log
import com.example.engine.shader.ShaderPreset
import com.github.eka2l1.emu.Emulator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

enum class SymbianDeviceProfile(
    val id: String,
    val displayName: String,
    val shortName: String,
    val firmwarePrefix: String,
    val altFirmwarePrefix: String,
    val nameToken: String,
    val markerFileName: String,
    val totalBytes: Long,
    val sizeLabel: String,
    val extraFirmwarePrefixes: List<String> = emptyList()
) {
    N95(
        id = "n95",
        displayName = "Nokia N95 (S60v3)",
        shortName = "Nokia N95",
        firmwarePrefix = "RM-159",
        altFirmwarePrefix = "RM-160",
        nameToken = "N95",
        markerFileName = "n95_installed.flag",
        totalBytes = SymbianDeviceManager.TOTAL_N95_BYTES,
        sizeLabel = "153.3 MB",
        extraFirmwarePrefixes = listOf("RM-320", "RM-245", "RM-321")
    ),
    E71(
        id = "e71",
        displayName = "Nokia E71 (S60v3 Landscape)",
        shortName = "Nokia E71",
        firmwarePrefix = "RM-346",
        altFirmwarePrefix = "RM-357",
        nameToken = "E71",
        markerFileName = "e71_installed.flag",
        totalBytes = SymbianDeviceManager.TOTAL_E71_BYTES,
        sizeLabel = "105.4 MB",
        extraFirmwarePrefixes = listOf("RM-407", "RM-493")
    );

    fun allMatchTokens(): List<String> =
        listOf(firmwarePrefix, altFirmwarePrefix) + extraFirmwarePrefixes + listOf(nameToken)

    fun matchesFirmwareCode(raw: String): Boolean {
        if (raw.isBlank()) return false
        val norm = raw.lowercase(java.util.Locale.US).replace("-", "").replace("_", "")
        return allMatchTokens().any { token ->
            val t = token.lowercase(java.util.Locale.US).replace("-", "").replace("_", "")
            norm.contains(t)
        }
    }
}

data class SymbianRomDownloadState(
    val isDownloading: Boolean = false,
    val isInstalling: Boolean = false,
    val deviceProfile: SymbianDeviceProfile = SymbianDeviceProfile.N95,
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
 * Manages the Nokia N95 (S60v3, RM-159, 240×320 Portrait) and Nokia E71 (S60v3, RM-346,
 * 320×240 Landscape) Symbian OS system ROMs fetched on-demand from KafeME/KafeME-DB, plus
 * headless EKA2L1 device selection and game package installation.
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

    const val E71_DISPLAY_NAME = "Nokia E71 (S60v3 Landscape)"
    const val E71_ROM_BYTES = 18_423_808L
    const val E71_RPKG_BYTES = 92_050_289L
    const val TOTAL_E71_BYTES = E71_ROM_BYTES + E71_RPKG_BYTES

    const val E71_ROM_URL =
        "https://raw.githubusercontent.com/KafeME/KafeME-DB/main/Device%20roms/E71/E71.ROM"
    const val E71_RPKG_URL =
        "https://raw.githubusercontent.com/KafeME/KafeME-DB/main/Device%20roms/E71/E71.RPKG"

    const val EXTERNAL_REJECT_MESSAGE =
        "Due to complexity involved in symbian roms, only roms downloaded from store are accepted"

    private val SYMBIAN_EXTENSIONS = setOf("sis", "sisx", "n-gage", "ngage")

    private val _downloadState = MutableStateFlow(SymbianRomDownloadState())
    val downloadState: StateFlow<SymbianRomDownloadState> = _downloadState.asStateFlow()

    @Volatile
    private var cancelled = false

    fun profileForResolution(resolutionHint: String?): SymbianDeviceProfile {
        val norm = resolutionHint?.trim()?.lowercase()?.replace('×', 'x').orEmpty()
        return if (norm == "320x240" || norm == "landscape") {
            SymbianDeviceProfile.E71
        } else {
            SymbianDeviceProfile.N95
        }
    }

    fun isSymbianFileName(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        val lower = name.trim().lowercase()
        return SYMBIAN_EXTENSIONS.any { ext -> lower.endsWith(".$ext") }
    }

    fun getRootDir(context: Context): File =
        File(context.applicationContext.filesDir, "eka2l1")

    private fun markerFile(context: Context, profile: SymbianDeviceProfile = SymbianDeviceProfile.N95): File =
        File(getRootDir(context), profile.markerFileName)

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

    fun isDeviceInstalled(context: Context, profile: SymbianDeviceProfile): Boolean {
        return markerFile(context, profile).exists()
    }

    /**
     * Fast disk check so the Store/UI never has to load the 31 MB native EKA2L1 library
     * just to verify whether the N95 firmware is already installed.
     */
    fun isN95Installed(context: Context): Boolean = isDeviceInstalled(context, SymbianDeviceProfile.N95)

    fun isE71Installed(context: Context): Boolean = isDeviceInstalled(context, SymbianDeviceProfile.E71)

    fun cancelDownload() {
        cancelled = true
    }

    suspend fun downloadAndInstallDevice(
        context: Context,
        profile: SymbianDeviceProfile
    ): Result<Unit> = when (profile) {
        SymbianDeviceProfile.N95 -> downloadAndInstallN95(context)
        SymbianDeviceProfile.E71 -> downloadAndInstallE71(context)
    }

    /**
     * Downloads E71.ROM and E71.RPKG from KafeME-DB (reusing complete cached files on retry)
     * and installs them silently into EKA2L1 via the isolated `:symbian_tool` process.
     */
    suspend fun downloadAndInstallE71(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        val profile = SymbianDeviceProfile.E71
        if (isDeviceInstalled(context, profile)) {
            return@withContext Result.success(Unit)
        }
        cancelled = false
        val appCtx = context.applicationContext
        val cacheDir = File(getRootDir(appCtx), "firmware_cache/e71").apply { mkdirs() }
        val romFile = File(cacheDir, "E71.ROM")
        val rpkgFile = File(cacheDir, "E71.RPKG")
        val romTmp = File(cacheDir, "E71.ROM.part")
        val rpkgTmp = File(cacheDir, "E71.RPKG.part")

        try {
            if (!romFile.exists() || romFile.length() != E71_ROM_BYTES) {
                _downloadState.value = SymbianRomDownloadState(
                    isDownloading = true,
                    deviceProfile = profile,
                    stageLabel = "Downloading E71 ROM (1/2)…",
                    activeFileName = "E71.ROM",
                    downloadedBytes = 0L,
                    totalBytes = TOTAL_E71_BYTES
                )

                downloadWithProgress(E71_ROM_URL, romTmp) { fileBytes ->
                    _downloadState.value = SymbianRomDownloadState(
                        isDownloading = true,
                        deviceProfile = profile,
                        stageLabel = "Downloading E71 ROM (1/2)…",
                        activeFileName = "E71.ROM",
                        downloadedBytes = fileBytes.coerceAtMost(E71_ROM_BYTES),
                        totalBytes = TOTAL_E71_BYTES
                    )
                }
                if (cancelled) error("Download cancelled")
                if (romFile.exists()) romFile.delete()
                if (!romTmp.renameTo(romFile)) {
                    romTmp.copyTo(romFile, overwrite = true)
                    romTmp.delete()
                }
            }

            if (!rpkgFile.exists() || rpkgFile.length() != E71_RPKG_BYTES) {
                _downloadState.value = SymbianRomDownloadState(
                    isDownloading = true,
                    deviceProfile = profile,
                    stageLabel = "Downloading E71 System (2/2)…",
                    activeFileName = "E71.RPKG",
                    downloadedBytes = E71_ROM_BYTES,
                    totalBytes = TOTAL_E71_BYTES
                )

                downloadWithProgress(E71_RPKG_URL, rpkgTmp) { fileBytes ->
                    _downloadState.value = SymbianRomDownloadState(
                        isDownloading = true,
                        deviceProfile = profile,
                        stageLabel = "Downloading E71 System (2/2)…",
                        activeFileName = "E71.RPKG",
                        downloadedBytes = E71_ROM_BYTES + fileBytes.coerceAtMost(E71_RPKG_BYTES),
                        totalBytes = TOTAL_E71_BYTES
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
                deviceProfile = profile,
                stageLabel = "Installing Nokia E71 firmware…",
                activeFileName = profile.shortName,
                downloadedBytes = TOTAL_E71_BYTES,
                totalBytes = TOTAL_E71_BYTES
            )

            val reply = runInToolProcess(
                context = appCtx,
                what = SymbianToolService.MSG_INSTALL_N95,
                args = Bundle().apply {
                    putString(SymbianToolService.KEY_ROM_PATH, romFile.absolutePath)
                    putString(SymbianToolService.KEY_RPKG_PATH, rpkgFile.absolutePath)
                    putString(SymbianToolService.KEY_DEVICE_PROFILE, profile.id)
                }
            )
            if (!reply.getBoolean(SymbianToolService.KEY_OK, false)) {
                error(reply.getString(SymbianToolService.KEY_ERROR) ?: "Failed to install E71 Symbian ROM")
            }

            val fwCode = reply.getString(SymbianToolService.KEY_FIRMWARE_CODE).orEmpty().ifBlank { profile.firmwarePrefix }
            markerFile(appCtx, profile).parentFile?.mkdirs()
            markerFile(appCtx, profile).writeText(fwCode)

            // Clean up temporary download cache (~105.4 MB)
            cacheDir.deleteRecursively()

            _downloadState.value = SymbianRomDownloadState(deviceProfile = profile)
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed installing E71 Symbian ROM", t)
            cacheDir.listFiles()?.filter { it.name.endsWith(".part") }?.forEach { it.delete() }
            val msg = t.message ?: "Failed to install E71 Symbian ROM"
            _downloadState.value = SymbianRomDownloadState(
                isDownloading = false,
                isInstalling = false,
                deviceProfile = profile,
                stageLabel = "",
                errorMessage = msg
            )
            Result.failure(t)
        }
    }

    /**
     * Downloads N95.ROM and N95.RPKG from KafeME-DB (reusing complete cached files on retry)
     * and installs them silently into EKA2L1 via the isolated `:symbian_tool` process.
     */
    suspend fun downloadAndInstallN95(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        val profile = SymbianDeviceProfile.N95
        if (isDeviceInstalled(context, profile)) {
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
                    deviceProfile = profile,
                    stageLabel = "Downloading N95 ROM (1/2)…",
                    activeFileName = "N95.ROM",
                    downloadedBytes = 0L,
                    totalBytes = TOTAL_N95_BYTES
                )

                downloadWithProgress(N95_ROM_URL, romTmp) { fileBytes ->
                    _downloadState.value = SymbianRomDownloadState(
                        isDownloading = true,
                        deviceProfile = profile,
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
                    deviceProfile = profile,
                    stageLabel = "Downloading N95 System (2/2)…",
                    activeFileName = "N95.RPKG",
                    downloadedBytes = N95_ROM_BYTES,
                    totalBytes = TOTAL_N95_BYTES
                )

                downloadWithProgress(N95_RPKG_URL, rpkgTmp) { fileBytes ->
                    _downloadState.value = SymbianRomDownloadState(
                        isDownloading = true,
                        deviceProfile = profile,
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
                deviceProfile = profile,
                stageLabel = "Installing Nokia N95 firmware…",
                activeFileName = profile.shortName,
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
            markerFile(appCtx, profile).parentFile?.mkdirs()
            markerFile(appCtx, profile).writeText(fwCode)

            // Remove temporary download blobs after extraction to save ~154 MB
            romFile.delete()
            rpkgFile.delete()

            _downloadState.value = SymbianRomDownloadState(deviceProfile = profile)
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed installing N95 Symbian firmware", t)
            romTmp.delete()
            rpkgTmp.delete()
            val msg = t.message ?: "Failed to install N95 Symbian ROM"
            _downloadState.value = SymbianRomDownloadState(
                isDownloading = false,
                isInstalling = false,
                deviceProfile = profile,
                stageLabel = "",
                errorMessage = msg
            )
            Result.failure(t)
        }
    }

    fun clearDownloadError() {
        _downloadState.value = SymbianRomDownloadState()
    }

    private fun resolveDeviceIndexFromYaml(context: Context, profile: SymbianDeviceProfile): Int? {
        val devicesFile = File(getRootDir(context), "devices.yml")
        if (!devicesFile.exists()) return null
        val entries = mutableListOf<Triple<String, String, Boolean>>() // key, model, pendingDeletion
        var currentKey: String? = null
        var currentModel = ""
        var currentPendingDeletion = false

        fun flush() {
            val k = currentKey ?: return
            if (!currentPendingDeletion) {
                entries.add(Triple(k, currentModel, false))
            }
            currentKey = null
            currentModel = ""
            currentPendingDeletion = false
        }

        runCatching {
            for (raw in devicesFile.readLines()) {
                val trimmed = raw.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                val isTopLevel = !raw[0].isWhitespace()
                if (isTopLevel) {
                    val colon = trimmed.indexOf(':')
                    if (colon > 0) {
                        flush()
                        currentKey = trimmed.substring(0, colon).trim().trim('"', '\'')
                    }
                } else if (currentKey != null) {
                    val colon = trimmed.indexOf(':')
                    if (colon > 0) {
                        val k = trimmed.substring(0, colon).trim()
                        val v = trimmed.substring(colon + 1).trim().trim('"', '\'')
                        when (k) {
                            "model" -> currentModel = v
                            "pending-deletion" -> currentPendingDeletion = v.equals("true", ignoreCase = true)
                        }
                    }
                }
            }
            flush()
        }.onFailure { return null }

        if (entries.isEmpty()) return null
        return entries.indexOfFirst { (fw, _, _) ->
            profile.matchesFirmwareCode(fw)
        }.takeIf { it >= 0 }
            ?: entries.indexOfFirst { (_, model, _) ->
                model.contains(profile.nameToken, ignoreCase = true)
            }.takeIf { it >= 0 }
    }

    private fun readYamlValue(configFile: File, keys: List<String>): String? {
        if (!configFile.exists()) return null
        return runCatching {
            configFile.readLines().firstNotNullOfOrNull { raw ->
                val trimmed = raw.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) return@firstNotNullOfOrNull null
                val colon = trimmed.indexOf(':')
                if (colon <= 0) return@firstNotNullOfOrNull null
                val k = trimmed.substring(0, colon).trim()
                if (k in keys) trimmed.substring(colon + 1).trim().trim('"', '\'') else null
            }
        }.getOrNull()
    }

    private fun readConfiguredDeviceIndex(configFile: File): Int? =
        readYamlValue(configFile, listOf("device"))?.toIntOrNull()

    fun resolveStorageDir(context: Context): File {
        val root = getRootDir(context)
        val raw = readYamlValue(File(root, "config.yml"), listOf("data-storage", "storage"))
            ?.takeIf { it.isNotBlank() }
            ?: "data"
        val candidate = File(raw)
        return if (candidate.isAbsolute) candidate else File(root, raw)
    }

    private fun copyBundledFallbackFont(context: Context, target: File) {
        val expectedSize = runCatching {
            context.assets.openFd("Roboto-Regular.ttf").use { it.length }
        }.getOrDefault(-1L)
        if (target.exists() && target.length() > 0L && (expectedSize <= 0L || target.length() == expectedSize)) {
            return
        }
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        context.assets.open("Roboto-Regular.ttf").use { input ->
            FileOutputStream(tmp).use { output -> input.copyTo(output) }
        }
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    /**
     * Installs KafeME's bundled `Roboto-Regular.ttf` into:
     * 1. `<storage>/fonts/Roboto-Regular.ttf` — EKA2L1's official cross-device fallback font
     *    directory (loaded with `user_font = true` and attached to every ROM font).
     * 2. `<storage>/drives/z/<fw>/resource/Fonts/Roboto-Regular.ttf` for any installed device
     *    whose `Z:\resource\Fonts\` lacks a usable text `.ttf`/`.gdr` (e.g. N95's compressed
     *    `S60SC.ccc`/`S60TCHK.ccc` fonts are rejected by EKA2L1's FreeType validator, leaving
     *    only the digits-only `S60ZDIGI.ttf`, which causes all letters to render as boxes).
     */
    fun ensureFallbackFontInstalled(context: Context) {
        val appCtx = context.applicationContext
        runCatching {
            val storageDir = resolveStorageDir(appCtx)
            copyBundledFallbackFont(appCtx, File(storageDir, "fonts/Roboto-Regular.ttf"))

            val zRoot = File(storageDir, "drives/z")
            zRoot.listFiles()?.filter { it.isDirectory }?.forEach { fwDir ->
                val fontsDir = File(fwDir, "resource/Fonts").takeIf { it.isDirectory } ?: return@forEach
                val files = fontsDir.listFiles().orEmpty()
                val hasUsableTextFont = files.any { f ->
                    val lower = f.name.lowercase()
                    (lower.endsWith(".ttf") || lower.endsWith(".gdr")) &&
                        lower != "s60zdigi.ttf"
                }
                if (!hasUsableTextFont) {
                    copyBundledFallbackFont(appCtx, File(fontsDir, "Roboto-Regular.ttf"))
                }
            }
        }.onFailure {
            Log.w(TAG, "Failed installing fallback Symbian font", it)
        }
    }

    /**
     * Picks the best English language ID supported by the installed Symbian device ROM.
     * - For package installation (`forPackageInstall = true`), returns `1` (UK English) so
     *   multi-language `.sis`/`.sisx` installers select English (`.r01`) instead of Chinese.
     * - For runtime, reads `<storage>/drives/z/<fw>/resource/bootdata/languages.txt` and prefers
     *   `1` (E71), then APAC English codes `158` (N95 RM-320), `159`, `157`, `129` so built-in
     *   ROM apps (Menu2, Messages, Maps, Options, Exit) render in English instead of falling back
     *   to Chinese (`.r30`/`.r31`), which displays as boxes under Latin fallback fonts.
     */
    private fun resolvePreferredEnglishLanguage(
        context: Context,
        profile: SymbianDeviceProfile,
        forPackageInstall: Boolean
    ): Int {
        if (forPackageInstall) return 1
        val storageDir = resolveStorageDir(context)
        val zRoot = File(storageDir, "drives/z")
        val fwDir = zRoot.listFiles()
            ?.firstOrNull { it.isDirectory && profile.matchesFirmwareCode(it.name) }
        val langFile = fwDir?.let { dir ->
            File(dir, "resource/Bootdata/languages.txt").takeIf { it.exists() }
                ?: File(dir, "resource/bootdata/languages.txt").takeIf { it.exists() }
                ?: File(dir, "Resource/Bootdata/languages.txt").takeIf { it.exists() }
        }
        val available = langFile?.let { f ->
            runCatching {
                val bytes = f.readBytes()
                val text = if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                    String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
                } else {
                    String(bytes, Charsets.UTF_8)
                }
                text.lines().mapNotNull { line ->
                    line.trim().substringBefore(',').trim().toIntOrNull()
                }.toSet()
            }.getOrNull()
        }.orEmpty()

        for (candidate in listOf(1, 158, 159, 157, 129)) {
            if (candidate in available) return candidate
        }
        return if (profile == SymbianDeviceProfile.N95) 158 else 1
    }

    /**
     * Silently initializes EKA2L1 and boots directly into the target Symbian device (N95 portrait
     * 240×320 or E71 landscape 320×240). Should only be called inside isolated Symbian processes.
     *
     * Upstream `state::stage_one()` mounts drives, loads ROM, and initializes `window_server` from
     * `config.yml`'s `device` index *before* returning from `startNative(0)`. Calling
     * `setCurrentDevice(idx, false)` afterwards only updates `devices.yml`/`config.yml` without
     * switching the live `window_server` (causing E71 320×240 games to render into N95's 240×320
     * framebuffer). We therefore pre-write `device: <idx>` into `config.yml` before starting.
     */
    fun ensureDeviceSelected(
        context: Context,
        profile: SymbianDeviceProfile = SymbianDeviceProfile.N95,
        includeSystemApps: Boolean = false,
        forPackageInstall: Boolean = false
    ): Int {
        val appCtx = context.applicationContext
        ensureFallbackFontInstalled(appCtx)
        val configFile = File(getRootDir(appCtx), "config.yml")
        val preIdx = resolveDeviceIndexFromYaml(appCtx, profile)
        val targetLang = resolvePreferredEnglishLanguage(appCtx, profile, forPackageInstall)
        if (!Emulator.isNativeStarted()) {
            runCatching {
                val updates = linkedMapOf(
                    "hide-system-apps" to (!includeSystemApps).toString(),
                    "language" to targetLang.toString()
                )
                if (preIdx != null) {
                    updates["device"] = preIdx.toString()
                }
                upsertYamlKeys(configFile, updates)
            }.onFailure {
                Log.w(TAG, "Failed pre-configuring EKA2L1 config.yml for ${profile.shortName}", it)
            }
        }

        Emulator.initializeHeadless(appCtx)
        // Do NOT call Emulator.rescanDevices() here: stage_one() already loaded devices.yml and
        // booted the pre-selected device. rescan_devices() resets conf_->device = 0, wipes
        // machine_uid to 0, and triggers an extra set_device(0) reset back to N95.
        val codes = runCatching { Emulator.getDeviceFirmwareCodes() }.getOrNull().orEmpty()
        val names = runCatching { Emulator.getDevices() }.getOrNull().orEmpty()
        if (codes.isEmpty() && names.isEmpty()) {
            markerFile(appCtx, profile).delete()
            throw IllegalStateException("${profile.shortName} Symbian ROM is not installed.")
        }
        val idx = codes.indexOfFirst {
            profile.matchesFirmwareCode(it)
        }
            .takeIf { it >= 0 }
            ?: names.indexOfFirst { it.contains(profile.nameToken, ignoreCase = true) }.takeIf { it >= 0 }
            ?: if (profile == SymbianDeviceProfile.E71) {
                markerFile(appCtx, profile).delete()
                throw IllegalStateException("${profile.shortName} Symbian ROM is not installed.")
            } else {
                0
            }

        if (preIdx == null || preIdx != idx) {
            // Live fallback if devices.yml differed from loaded order: persist permanently AND
            // trigger sys->set_device(idx) + retrieve_servers() via temporary = true.
            Emulator.setCurrentDevice(idx, false)
            Emulator.setCurrentDevice(idx, true)
        }
        runCatching { Emulator.setLanguage(targetLang) }
        Emulator.loadConfig()
        return idx
    }

    /**
     * Installs a store-downloaded `.sis`, `.sisx`, or `.n-gage` package into the target Symbian
     * device via the isolated `:symbian_tool` process.
     */
    suspend fun installGamePackage(
        context: Context,
        packageFile: File,
        fallbackTitle: String,
        profile: SymbianDeviceProfile = SymbianDeviceProfile.N95
    ): Result<SymbianInstallOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val reply = runInToolProcess(
                context = context.applicationContext,
                what = SymbianToolService.MSG_INSTALL_GAME,
                args = Bundle().apply {
                    putString(SymbianToolService.KEY_PACKAGE_PATH, packageFile.absolutePath)
                    putString(SymbianToolService.KEY_FALLBACK_TITLE, fallbackTitle)
                    putString(SymbianToolService.KEY_DEVICE_PROFILE, profile.id)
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

    /**
     * Returns true strictly for beta builds (`versionName` contains "beta", e.g. `1.0.24-beta.5`).
     */
    fun isBetaBuild(): Boolean =
        com.example.BuildConfig.VERSION_NAME.contains("beta", ignoreCase = true)

    /**
     * Checks whether a `.n-gage`/`.ngage` file is an N-Gage 1.0 (S60v1) MMC card archive
     * containing a `system/apps/` directory (supported by `Emulator.installNGageGame`).
     * N-Gage 2.0 (S60v3) `.n-gage` packages do NOT use this layout and instead go in `E:\n-gage\`.
     */
    private fun isNGage1CardArchive(file: File): Boolean = runCatching {
        java.util.zip.ZipFile(file).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val norm = entries.nextElement().name.replace('\\', '/').lowercase()
                if (norm.contains("system/apps/")) return@use true
            }
            false
        }
    }.getOrDefault(false)

    private fun uniqueTargetFile(dir: File, safeName: String): File {
        var target = File(dir, safeName)
        if (!target.exists()) return target
        val base = safeName.substringBeforeLast('.', safeName)
        val ext = safeName.substringAfterLast('.', "").let {
            if (it.isNotEmpty() && safeName.contains('.')) ".$it" else ""
        }
        var idx = 1
        while (target.exists() && idx < 1000) {
            target = File(dir, "${base}_$idx$ext")
            idx++
        }
        return target
    }

    /**
     * Beta-only helper: imports a user-selected file into the target Symbian device.
     * - `.sis`/`.sisx` packages are installed directly via the isolated `:symbian_tool` service.
     * - `.n-gage`/`.ngage` N-Gage 1.0 card archives (with `system/apps/`) are installed via
     *   `Emulator.installNGageGame`; N-Gage 2.0 `.n-gage` games are copied to
     *   `<storage>/drives/e/n-gage/` (virtual `E:\n-gage\`) for the N-Gage 2.0 launcher.
     * - Any other file (`.jar`, `.jad`, media, archives, documents, etc.) is copied into
     *   `<storage>/drives/e/Imports/` (virtual Memory Card `E:\Imports\`).
     */
    suspend fun importFileToDevice(
        context: Context,
        uri: android.net.Uri,
        profile: SymbianDeviceProfile
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val appCtx = context.applicationContext
            val resolver = appCtx.contentResolver
            val rawName = if (uri.scheme == "file") {
                uri.lastPathSegment?.substringAfterLast('/')
            } else {
                resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }?.takeIf { it.isNotBlank() } ?: "imported_file"

            val safeName = rawName.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().ifBlank { "imported_file" }
            val lowerName = safeName.lowercase()
            val isSis = lowerName.endsWith(".sis") || lowerName.endsWith(".sisx")
            val isNGage = lowerName.endsWith(".n-gage") || lowerName.endsWith(".ngage")

            when {
                isSis -> {
                    val stagingDir = File(appCtx.cacheDir, "symbian_beta_import").apply { mkdirs() }
                    val tempPkg = File(stagingDir, safeName)
                    try {
                        resolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(tempPkg).use { output -> input.copyTo(output) }
                        } ?: error("Unable to open selected file")
                        if (tempPkg.length() == 0L) error("Selected file is empty")
                        val fallbackTitle = safeName.substringBeforeLast('.').ifBlank { safeName }
                        val outcome = installGamePackage(appCtx, tempPkg, fallbackTitle, profile).getOrThrow()
                        "Installed ${outcome.appName} on ${profile.shortName}"
                    } finally {
                        tempPkg.delete()
                    }
                }
                isNGage -> {
                    val stagingDir = File(appCtx.cacheDir, "symbian_beta_import").apply { mkdirs() }
                    val tempPkg = File(stagingDir, safeName)
                    try {
                        resolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(tempPkg).use { output -> input.copyTo(output) }
                        } ?: error("Unable to open selected file")
                        if (tempPkg.length() == 0L) error("Selected file is empty")
                        if (isNGage1CardArchive(tempPkg)) {
                            val fallbackTitle = safeName.substringBeforeLast('.').ifBlank { safeName }
                            val outcome = installGamePackage(appCtx, tempPkg, fallbackTitle, profile).getOrThrow()
                            "Installed ${outcome.appName} on ${profile.shortName}"
                        } else {
                            // N-Gage 2.0 (S60v3) games belong in E:\n-gage\ where the N-Gage app
                            // detects and installs them automatically.
                            val nGageDir = File(resolveStorageDir(appCtx), "drives/e/n-gage").apply { mkdirs() }
                            val target = uniqueTargetFile(nGageDir, safeName)
                            if (!tempPkg.renameTo(target)) {
                                tempPkg.copyTo(target, overwrite = true)
                            }
                            "Copied ${target.name} to ${profile.shortName} (E:\\n-gage\\). Open the N-Gage app to install it."
                        }
                    } finally {
                        tempPkg.delete()
                    }
                }
                else -> {
                    val importsDir = File(resolveStorageDir(appCtx), "drives/e/Imports").apply { mkdirs() }
                    val target = uniqueTargetFile(importsDir, safeName)
                    resolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(target).use { output -> input.copyTo(output) }
                    } ?: error("Unable to open selected file")
                    "Imported ${target.name} to ${profile.shortName} (E:\\Imports\\)"
                }
            }
        }
    }

    private val toolMutex = Mutex()

    private class ToolProcessDiedException(message: String) : IllegalStateException(message)

    private fun isToolProcessAlive(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        val target = "${context.packageName}:symbian_tool"
        return runCatching {
            am.runningAppProcesses?.any { it.processName == target } == true
        }.getOrDefault(false)
    }

    private suspend fun awaitToolProcessExit(context: Context, timeoutMs: Long = 8_000L) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (isToolProcessAlive(context) && System.currentTimeMillis() < deadline) {
            delay(100L)
        }
    }

    private suspend fun runInToolProcess(
        context: Context,
        what: Int,
        args: Bundle
    ): Bundle = toolMutex.withLock {
        val maxAttempts = 2
        var lastError: Throwable? = null
        for (attempt in 1..maxAttempts) {
            // Ensure any previous :symbian_tool instance has fully exited before binding.
            awaitToolProcessExit(context, timeoutMs = 8_000L)
            try {
                val reply = runInToolProcessOnce(context, what, args)
                if (reply.getBoolean(SymbianToolService.KEY_RETRYABLE, false) && attempt < maxAttempts) {
                    Log.w(TAG, "Symbian tool requested retry (attempt $attempt/$maxAttempts)")
                    awaitToolProcessExit(context, timeoutMs = 8_000L)
                    continue
                }
                return@withLock reply
            } catch (t: ToolProcessDiedException) {
                lastError = t
                if (attempt < maxAttempts) {
                    Log.w(TAG, "Symbian tool exited unexpectedly (attempt $attempt/$maxAttempts); retrying cleanly")
                    awaitToolProcessExit(context, timeoutMs = 8_000L)
                    delay(350L)
                    continue
                }
                throw t
            }
        }
        throw lastError ?: IllegalStateException("Symbian runtime process exited unexpectedly during setup")
    }

    private suspend fun runInToolProcessOnce(
        context: Context,
        what: Int,
        args: Bundle
    ): Bundle {
        val processDead = CompletableDeferred<Unit>()
        val replyThread = HandlerThread("KafeME-SymbianReply").apply { start() }
        val result = try {
            suspendCancellableCoroutine<Bundle> { cont ->
                var bound = false
                var remoteBinder: IBinder? = null
                var deathRecipient: IBinder.DeathRecipient? = null

                val conn = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                        val selfConn = this
                        if (service == null) {
                            if (cont.isActive) {
                                cont.resumeWithException(IllegalStateException("Symbian installer binder unavailable"))
                            }
                            return
                        }
                        remoteBinder = service
                        val dr = IBinder.DeathRecipient {
                            processDead.complete(Unit)
                            if (cont.isActive) {
                                cont.resumeWithException(
                                    ToolProcessDiedException("Symbian runtime process exited unexpectedly during setup")
                                )
                            }
                        }
                        deathRecipient = dr
                        try {
                            service.linkToDeath(dr, 0)
                        } catch (_: Throwable) {
                            processDead.complete(Unit)
                            if (cont.isActive) {
                                cont.resumeWithException(
                                    ToolProcessDiedException("Symbian runtime process exited unexpectedly during setup")
                                )
                            }
                            return
                        }

                        // Deliver replies on a dedicated background thread so UI load on low-end
                        // devices cannot delay MSG_REPLY behind binderDied().
                        val replyMessenger = Messenger(object : Handler(replyThread.looper) {
                            override fun handleMessage(msg: Message) {
                                val data = Bundle(msg.data)
                                val drRef = deathRecipient
                                val bRef = remoteBinder
                                if (bRef != null && drRef != null) {
                                    runCatching { bRef.unlinkToDeath(drRef, 0) }
                                }
                                if (cont.isActive) cont.resume(data)
                                if (bound) {
                                    bound = false
                                    runCatching { context.unbindService(selfConn) }
                                }
                            }
                        })

                        try {
                            val req = Message.obtain(null, what).apply {
                                this.data = Bundle(args)
                                this.replyTo = replyMessenger
                            }
                            Messenger(service).send(req)
                        } catch (t: Throwable) {
                            if (bound) {
                                bound = false
                                runCatching { context.unbindService(selfConn) }
                            }
                            if (cont.isActive) cont.resumeWithException(ToolProcessDiedException(t.message ?: "Symbian installer IPC failed"))
                        }
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        processDead.complete(Unit)
                        if (cont.isActive) {
                            cont.resumeWithException(
                                ToolProcessDiedException("Symbian runtime process exited unexpectedly during setup")
                            )
                        }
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
                val flags = Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT
                bound = context.bindService(intent, conn, flags)
                if (!bound) {
                    processDead.complete(Unit)
                    if (cont.isActive) {
                        cont.resumeWithException(IllegalStateException("Failed to start Symbian installer service"))
                    }
                }
            }
        } finally {
            replyThread.quitSafely()
        }
        // Wait for the disposable :symbian_tool process to exit so the next operation always
        // starts with a fresh EKA2L1 runtime.
        withTimeoutOrNull(8_000L) { processDead.await() }
        awaitToolProcessExit(context, timeoutMs = 4_000L)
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

    internal fun describeInstallDeviceError(
        code: Int,
        profile: SymbianDeviceProfile = SymbianDeviceProfile.N95
    ): String = when (code) {
        Emulator.INSTALL_DEVICE_ERROR_NOT_EXIST -> "${profile.shortName} firmware file missing"
        Emulator.INSTALL_DEVICE_ERROR_INSUFFICENT -> "Insufficient storage space"
        Emulator.INSTALL_DEVICE_ERROR_RPKG_CORRUPT -> "${profile.shortName} RPKG archive is corrupted"
        Emulator.INSTALL_DEVICE_ERROR_DETERMINE_PRODUCT_FAIL -> "Unable to identify ${profile.shortName} firmware product"
        Emulator.INSTALL_DEVICE_ERROR_ROM_FAIL_TO_COPY -> "Failed copying ${profile.shortName} ROM"
        Emulator.INSTALL_DEVICE_ERROR_ROM_CORRUPTED -> "${profile.shortName} ROM is corrupted"
        Emulator.INSTALL_DEVICE_ERROR_VPL_FILE_INVALID -> "${profile.shortName} VPL manifest is invalid"
        Emulator.INSTALL_DEVICE_ERROR_ROFS_CORRUPTED -> "${profile.shortName} ROFS partition is corrupted"
        Emulator.INSTALL_DEVICE_ERROR_FPSX_CORRUPTED -> "${profile.shortName} FPSX firmware file is corrupted"
        else -> "Device install failed (code $code)"
    }

    internal fun describeNGageError(code: Int): String = when (code) {
        Emulator.INSTALL_NG_GAME_ERROR_NO_GAME_DATA_FOLDER -> "Missing N-Gage game data folder"
        Emulator.INSTALL_NG_GAME_ERROR_MORE_THAN_ONE_DATA_FOLDER -> "Multiple data folders found"
        Emulator.INSTALL_NG_GAME_ERROR_NO_GAME_REGISTERATION_INFO -> "Missing game registration info"
        Emulator.INSTALL_NG_GAME_ERROR_REGISTERATION_CORRUPTED -> "Game registration data corrupted"
        Emulator.INSTALL_NG_GAME_ERROR_GENERAL -> "Not a valid N-Gage 1.0 card archive (N-Gage 2.0 .n-gage files belong in E:\\n-gage\\)"
        else -> "N-Gage install error ($code)"
    }
}
