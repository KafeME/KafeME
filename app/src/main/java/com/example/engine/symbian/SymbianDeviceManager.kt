package com.example.engine.symbian

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.github.eka2l1.emu.Emulator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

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
    val iconBitmap: Bitmap?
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
     * Fast disk check so the Store/UI never has to load the 31 MB native EKA2L1 library
     * just to verify whether the N95 firmware is already installed.
     */
    fun isN95Installed(context: Context): Boolean {
        val marker = markerFile(context)
        if (marker.exists()) return true
        // Fallback check if EKA2L1 was already initialized with a device
        if (Emulator.isInitialized()) {
            val codes = runCatching { Emulator.getDeviceFirmwareCodes() }.getOrNull()
            if (!codes.isNullOrEmpty()) {
                marker.parentFile?.mkdirs()
                marker.writeText(codes.first())
                return true
            }
        }
        return false
    }

    fun cancelDownload() {
        cancelled = true
    }

    /**
     * Downloads N95.ROM and N95.RPKG from KafeME-DB and installs them silently into EKA2L1.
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

            _downloadState.value = SymbianRomDownloadState(
                isDownloading = false,
                isInstalling = true,
                stageLabel = "Installing Nokia N95 firmware…",
                activeFileName = "Nokia N95",
                downloadedBytes = TOTAL_N95_BYTES,
                totalBytes = TOTAL_N95_BYTES
            )

            Emulator.initializeHeadless(appCtx)
            val resultCode = Emulator.installDevice(
                rpkgFile.absolutePath,
                romFile.absolutePath,
                true,
                false
            )
            if (resultCode != Emulator.INSTALL_DEVICE_ERROR_NONE &&
                resultCode != Emulator.INSTALL_DEVICE_ERROR_ALREADY_EXIST
            ) {
                error(describeInstallDeviceError(resultCode))
            }

            ensureDeviceSelected(appCtx)
            val codes = runCatching { Emulator.getDeviceFirmwareCodes() }.getOrNull()
            markerFile(appCtx).parentFile?.mkdirs()
            markerFile(appCtx).writeText(codes?.firstOrNull() ?: "RM-159")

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
     */
    fun ensureDeviceSelected(context: Context): Int {
        Emulator.initializeHeadless(context.applicationContext)
        Emulator.rescanDevices()
        val codes = runCatching { Emulator.getDeviceFirmwareCodes() }.getOrNull().orEmpty()
        val names = runCatching { Emulator.getDevices() }.getOrNull().orEmpty()
        if (codes.isEmpty() && names.isEmpty()) {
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
     * Installs a store-downloaded `.sis`, `.sisx`, or `.n-gage` package into the headless N95 device,
     * returning the discovered app UID and icon bitmap so KafeME can launch it directly later.
     */
    fun installGamePackage(
        context: Context,
        packageFile: File,
        fallbackTitle: String
    ): Result<SymbianInstallOutcome> = runCatching {
        ensureDeviceSelected(context)
        val beforeApps = parseApps(Emulator.getAppsSafe())
        val beforeUids = beforeApps.keys.toSet()

        val lowerName = packageFile.name.lowercase()
        val isNGage = lowerName.endsWith(".n-gage") || lowerName.endsWith(".ngage")
        val code = if (isNGage) {
            Emulator.installNGageGame(packageFile.absolutePath)
        } else {
            Emulator.installApp(packageFile.absolutePath)
        }
        if (code != 0) {
            val detail = if (isNGage) describeNGageError(code) else "Installer returned code $code"
            throw IllegalStateException("Symbian install failed: $detail")
        }

        val afterApps = parseApps(Emulator.getAppsSafe())
        val newlyAdded = afterApps.entries.firstOrNull { (uid, _) -> uid !in beforeUids }
        val matched = newlyAdded ?: afterApps.entries.firstOrNull { (_, name) ->
            name.equals(fallbackTitle, ignoreCase = true) ||
                name.contains(fallbackTitle.take(10), ignoreCase = true)
        }
        val uid = matched?.key ?: 0L
        val appName = matched?.value ?: fallbackTitle
        val icon = if (uid != 0L) runCatching { Emulator.getAppIcon(uid) }.getOrNull() else null
        SymbianInstallOutcome(uid = uid, appName = appName, iconBitmap = icon)
    }

    private fun parseApps(raw: Array<String>): Map<Long, String> {
        val out = LinkedHashMap<Long, String>()
        var i = 0
        while (i + 1 < raw.size) {
            val uid = raw[i].toLongOrNull()
            if (uid != null) out[uid] = raw[i + 1]
            i += 2
        }
        return out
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

    private fun describeInstallDeviceError(code: Int): String = when (code) {
        Emulator.INSTALL_DEVICE_ERROR_NOT_EXIST -> "N95 ROM or RPKG file missing"
        Emulator.INSTALL_DEVICE_ERROR_INSUFFICENT -> "Insufficient storage space"
        Emulator.INSTALL_DEVICE_ERROR_RPKG_CORRUPT -> "N95.RPKG archive is corrupted"
        Emulator.INSTALL_DEVICE_ERROR_DETERMINE_PRODUCT_FAIL -> "Unable to identify N95 firmware product"
        Emulator.INSTALL_DEVICE_ERROR_ROM_FAIL_TO_COPY -> "Failed copying N95.ROM"
        Emulator.INSTALL_DEVICE_ERROR_ROM_CORRUPTED -> "N95.ROM is corrupted"
        else -> "Device install failed (code $code)"
    }

    private fun describeNGageError(code: Int): String = when (code) {
        Emulator.INSTALL_NG_GAME_ERROR_NO_GAME_DATA_FOLDER -> "Missing N-Gage game data folder"
        Emulator.INSTALL_NG_GAME_ERROR_MORE_THAN_ONE_DATA_FOLDER -> "Multiple data folders found"
        Emulator.INSTALL_NG_GAME_ERROR_NO_GAME_REGISTERATION_INFO -> "Missing game registration info"
        Emulator.INSTALL_NG_GAME_ERROR_REGISTERATION_CORRUPTED -> "Game registration data corrupted"
        else -> "N-Gage install error ($code)"
    }
}
