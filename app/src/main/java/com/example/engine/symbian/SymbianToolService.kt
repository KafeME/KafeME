package com.example.engine.symbian

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.util.Log
import com.github.eka2l1.emu.Emulator
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Disposable helper service running in `android:process=":symbian_tool"` to isolate EKA2L1's
 * global C++ runtime state from KafeME's main UI process.
 *
 * Why this exists:
 * - Upstream EKA2L1's `startNative(0)` returns `false` when zero devices are installed yet
 *   (only `stage_one()` runs, `os_thread` does not start).
 * - Calling `startNative(0)` a second time in the same process crashes via `std::terminate()`
 *   because `gr_thread_obj` is already joinable.
 * - After installing the N95 ROM or a Symbian game package, this helper exits cleanly so the
 *   next install or game launch boots a fresh, consistent EKA2L1 instance with zero leaked RAM.
 */
class SymbianToolService : Service() {

    companion object {
        private const val TAG = "SymbianToolService"

        const val MSG_INSTALL_N95 = 1
        const val MSG_INSTALL_GAME = 2
        const val MSG_INSTALL_FIRMWARE = 3
        const val MSG_REPLY = 100

        const val KEY_ROM_PATH = "rom_path"
        const val KEY_RPKG_PATH = "rpkg_path"
        const val KEY_VPL_PATH = "vpl_path"
        const val KEY_DEVICE_PROFILE = "device_profile"
        const val KEY_PACKAGE_PATH = "package_path"
        const val KEY_FALLBACK_TITLE = "fallback_title"

        const val KEY_OK = "ok"
        const val KEY_ERROR = "error"
        const val KEY_RETRYABLE = "retryable"
        const val KEY_FIRMWARE_CODE = "firmware_code"
        const val KEY_UID = "uid"
        const val KEY_APP_NAME = "app_name"
        const val KEY_ICON_PATH = "icon_path"

        private const val FALLBACK_EXIT_DELAY_MS = 5_000L
        private const val UNBIND_EXIT_DELAY_MS = 50L
    }

    private val busy = AtomicBoolean(false)
    private val finishedWork = AtomicBoolean(false)
    private val unbindExitTriggered = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val exitRunnable = Runnable {
        runCatching { stopSelf() }
        Process.killProcess(Process.myPid())
    }

    private val incomingMessenger = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            val replyTo = msg.replyTo
            val payload = Bundle(msg.data)
            when (msg.what) {
                MSG_INSTALL_N95 -> runOnce(replyTo) { handleInstallN95(payload) }
                MSG_INSTALL_GAME -> runOnce(replyTo) { handleInstallGame(payload) }
                MSG_INSTALL_FIRMWARE -> runOnce(replyTo) { handleInstallFirmware(payload) }
                else -> sendReply(replyTo, Bundle().apply {
                    putBoolean(KEY_OK, false)
                    putString(KEY_ERROR, "Unknown Symbian tool request (${msg.what})")
                })
            }
        }
    })

    override fun onBind(intent: Intent?): IBinder = incomingMessenger.binder

    override fun onUnbind(intent: Intent?): Boolean {
        if (finishedWork.get() && unbindExitTriggered.compareAndSet(false, true)) {
            mainHandler.removeCallbacks(exitRunnable)
            mainHandler.postDelayed(exitRunnable, UNBIND_EXIT_DELAY_MS)
        }
        return false
    }

    private fun runOnce(replyTo: Messenger?, work: () -> Bundle) {
        if (!busy.compareAndSet(false, true) || unbindExitTriggered.get()) {
            sendReply(replyTo, Bundle().apply {
                putBoolean(KEY_OK, false)
                putBoolean(KEY_RETRYABLE, true)
                putString(KEY_ERROR, "Symbian installer is restarting. Please try again.")
            })
            return
        }
        Thread({
            val reply = try {
                work()
            } catch (t: Throwable) {
                Log.e(TAG, "Symbian tool operation failed", t)
                Bundle().apply {
                    putBoolean(KEY_OK, false)
                    putString(KEY_ERROR, t.message ?: t.javaClass.simpleName)
                }
            }
            finishedWork.set(true)
            sendReply(replyTo, reply)
            // Primary exit happens in onUnbind() after the client has received MSG_REPLY.
            // Fallback ensures a crashed/unbound client cannot leak :symbian_tool indefinitely.
            if (!unbindExitTriggered.get()) {
                mainHandler.postDelayed(exitRunnable, FALLBACK_EXIT_DELAY_MS)
            }
        }, "KafeME-SymbianTool").apply {
            isDaemon = true
            start()
        }
    }

    private fun sendReply(replyTo: Messenger?, data: Bundle) {
        if (replyTo == null) return
        try {
            val msg = Message.obtain(null, MSG_REPLY).apply {
                this.data = data
            }
            replyTo.send(msg)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed delivering reply to caller", t)
        }
    }

    private fun handleInstallN95(args: Bundle): Bundle {
        val romPath = args.getString(KEY_ROM_PATH).orEmpty()
        val rpkgPath = args.getString(KEY_RPKG_PATH).orEmpty()
        val profileId = args.getString(KEY_DEVICE_PROFILE).orEmpty()
        val profile = SymbianDeviceProfile.entries.firstOrNull { it.id == profileId } ?: SymbianDeviceProfile.N95
        if (romPath.isBlank() || rpkgPath.isBlank()) {
            error("Missing ${profile.shortName} ROM or RPKG file path.")
        }

        // Accepts startNative(0) == false on first-time setup (zero devices installed yet).
        Emulator.initializeForDeviceInstall(applicationContext)

        val resultCode = Emulator.installDevice(rpkgPath, romPath, true, false)
        if (resultCode != Emulator.INSTALL_DEVICE_ERROR_NONE &&
            resultCode != Emulator.INSTALL_DEVICE_ERROR_ALREADY_EXIST
        ) {
            error(SymbianDeviceManager.describeInstallDeviceError(resultCode, profile))
        }

        // Do NOT call Emulator.rescanDevices() here: installDevice() already adds the device and
        // saves devices.yml. On first install after Clear Data, symsys->startup() was skipped, so
        // rescan_devices() -> set_device(0) -> reset() crashes on null kern_. It also resets
        // conf_->device to 0 and wipes machine_uid.
        val codes = runCatching { Emulator.getDeviceFirmwareCodes() }.getOrNull().orEmpty()
        val fwCode = codes.firstOrNull {
            it.contains(profile.firmwarePrefix, ignoreCase = true) ||
                it.contains(profile.altFirmwarePrefix, ignoreCase = true)
        } ?: if (profile == SymbianDeviceProfile.N95) {
            codes.firstOrNull() ?: profile.firmwarePrefix
        } else {
            profile.firmwarePrefix
        }

        if (profile == SymbianDeviceProfile.N95 && codes.isNotEmpty()) {
            val targetIdx = codes.indexOfFirst { it.equals(fwCode, ignoreCase = true) }.takeIf { it >= 0 } ?: 0
            runCatching { Emulator.setCurrentDevice(targetIdx, false) }
        }

        return Bundle().apply {
            putBoolean(KEY_OK, true)
            putString(KEY_FIRMWARE_CODE, fwCode)
        }
    }

    private fun handleInstallFirmware(args: Bundle): Bundle {
        val vplPath = args.getString(KEY_VPL_PATH).orEmpty()
        val profileId = args.getString(KEY_DEVICE_PROFILE).orEmpty()
        val profile = SymbianDeviceProfile.entries.firstOrNull { it.id == profileId } ?: SymbianDeviceProfile.E71
        if (vplPath.isBlank() || !File(vplPath).exists()) {
            error("Missing ${profile.shortName} VPL firmware manifest.")
        }

        Emulator.initializeForDeviceInstall(applicationContext)

        // installRPKG = false invokes EKA2L1's native VPL/FPSX firmware installer.
        val resultCode = Emulator.installDevice("", vplPath, false, false)
        if (resultCode != Emulator.INSTALL_DEVICE_ERROR_NONE &&
            resultCode != Emulator.INSTALL_DEVICE_ERROR_ALREADY_EXIST
        ) {
            error(SymbianDeviceManager.describeInstallDeviceError(resultCode, profile))
        }

        val codes = runCatching { Emulator.getDeviceFirmwareCodes() }.getOrNull().orEmpty()
        val fwCode = codes.firstOrNull {
            it.contains(profile.firmwarePrefix, ignoreCase = true) ||
                it.contains(profile.altFirmwarePrefix, ignoreCase = true)
        } ?: profile.firmwarePrefix

        return Bundle().apply {
            putBoolean(KEY_OK, true)
            putString(KEY_FIRMWARE_CODE, fwCode)
        }
    }

    private fun handleInstallGame(args: Bundle): Bundle {
        val packagePath = args.getString(KEY_PACKAGE_PATH).orEmpty()
        val fallbackTitle = args.getString(KEY_FALLBACK_TITLE).orEmpty().ifBlank { "Symbian Game" }
        val profileId = args.getString(KEY_DEVICE_PROFILE).orEmpty()
        val profile = SymbianDeviceProfile.entries.firstOrNull { it.id == profileId } ?: SymbianDeviceProfile.N95
        val packageFile = File(packagePath)
        if (!packageFile.exists() || packageFile.length() == 0L) {
            error("Downloaded Symbian package file is missing.")
        }

        // Runs in a fresh process AFTER target device is on disk so stage_two() + os_thread start cleanly.
        SymbianDeviceManager.ensureDeviceSelected(applicationContext, profile)

        // IMPORTANT: Do NOT call Emulator.getAppsSafe() before installing!
        // Upstream applist_server::get_registerations() sets AL_INITED on first call and caches
        // only pre-install apps; subsequent calls after installApp() return the stale list.
        val beforePkgUids = runCatching {
            SymbianDeviceManager.parsePackages(Emulator.getPackages() ?: emptyArray()).keys.toSet()
        }.getOrDefault(emptySet())

        val lowerName = packageFile.name.lowercase()
        val isNGage = lowerName.endsWith(".n-gage") || lowerName.endsWith(".ngage")
        val code = if (isNGage) {
            Emulator.installNGageGame(packageFile.absolutePath)
        } else {
            Emulator.installApp(packageFile.absolutePath)
        }
        if (code != 0) {
            val detail = if (isNGage) {
                SymbianDeviceManager.describeNGageError(code)
            } else {
                "Installer returned code $code"
            }
            error("Symbian install failed: $detail")
        }

        val afterPackages = runCatching {
            SymbianDeviceManager.parsePackages(Emulator.getPackages() ?: emptyArray())
        }.getOrDefault(emptyMap())
        val newPackages = afterPackages.filterKeys { it !in beforePkgUids }

        // First call to getAppsSafe() triggers a fresh applist_server::rescan_registries()
        // across Z:/E:/C:, now including the newly installed Symbian game.
        val afterApps = SymbianDeviceManager.parseApps(Emulator.getAppsSafe())
        val matched = SymbianDeviceManager.matchAppUid(
            apps = afterApps,
            fallbackTitle = fallbackTitle,
            preferredPackageUids = newPackages.keys,
            preferredNames = newPackages.values
        )
        val uid = matched?.key ?: 0L
        val appName = matched?.value ?: newPackages.values.firstOrNull() ?: fallbackTitle
        Log.i(
            TAG,
            "Symbian install complete: apps=${afterApps.size} newPkgs=${newPackages.keys} resolvedUid=$uid name=$appName"
        )

        val iconPath = if (uid != 0L) {
            runCatching {
                val bmp = Emulator.getAppIcon(uid) ?: return@runCatching null
                val iconsDir = File(filesDir, "icons").apply { mkdirs() }
                val outFile = File(iconsDir, "symbian_icon_${UUID.randomUUID()}.png")
                outFile.outputStream().use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
                }
                bmp.recycle()
                outFile.absolutePath
            }.getOrNull()
        } else {
            null
        }

        return Bundle().apply {
            putBoolean(KEY_OK, true)
            putLong(KEY_UID, uid)
            putString(KEY_APP_NAME, appName)
            if (iconPath != null) putString(KEY_ICON_PATH, iconPath)
        }
    }
}
