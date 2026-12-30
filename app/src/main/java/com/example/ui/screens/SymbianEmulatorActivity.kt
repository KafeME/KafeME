package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.data.model.EmulatorSettings
import com.example.data.model.GamePlatform
import com.example.data.model.GameSourceType
import com.example.data.model.J2meGame
import com.example.data.model.ResolutionProfile
import com.example.engine.AmbientPalette
import com.example.engine.J2meKeyCode
import com.example.engine.shader.ShaderPreset
import com.example.engine.symbian.SymbianDeviceManager
import com.example.ui.components.EmulatorKeyboardOverlay
import com.example.ui.components.GameLaunchOverlay
import com.example.ui.components.LandscapeLeftControlPanel
import com.example.ui.components.LandscapeRightControlPanel
import com.example.ui.components.LiquidGlassMenuMorphState
import com.example.ui.components.PortraitControlDeck
import com.example.ui.components.rememberLiquidGlassMenuMorphState
import com.example.ui.components.rememberResolvedControlTheme
import com.example.ui.theme.KafeMETheme
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.isLiquidGlassStyle
import com.example.ui.theme.liquidGlassSurface
import com.github.eka2l1.emu.Emulator
import com.github.eka2l1.emu.Keycode
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Headless Symbian game runtime activity powered by EKA2L1.
 *
 * Runs inside the isolated `:symbian` process, silently boots the Nokia N95 (S60v3) device,
 * and launches the target game UID directly. Reuses KafeME's exact customizable controls
 * stack (`PortraitControlDeck`, `LandscapeLeft/RightControlPanel`, `EmulatorKeyboardOverlay`)
 * configured from the user's [EmulatorSettings] snapshot passed via Intent.
 */
class SymbianEmulatorActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_GAME_ID = "symbian_game_id"
        private const val EXTRA_UID = "symbian_uid"
        private const val EXTRA_TITLE = "symbian_title"
        private const val EXTRA_ICON = "symbian_icon"
        private const val EXTRA_LANDSCAPE = "symbian_landscape"
        private const val EXTRA_GAME_SHADER = "symbian_game_shader"
        private const val EXTRA_SETTINGS_JSON = "symbian_settings_json"
        private const val EXTRA_DEVICE_MODE = "symbian_device_mode"
        private const val EXTRA_DEVICE_PROFILE = "symbian_device_profile"

        // Upstream EKA2L1 key_state enum: pressed = 0, released = 1
        private const val EKA_KEY_PRESSED = 0
        private const val EKA_KEY_RELEASED = 1
        private const val PROCESS_EXIT_DELAY_MS = 50L

        // Verified Nokia S60v3 system shell UIDs (from N95 & E71 RPKG _reg.rsc files)
        private const val S60_MENU_UID = 0x101F4CD2L
        private const val S60_IDLE_UID = 0x101FD64CL
        private const val S60_FILEMANAGER_UID = 0x101F84EBL

        fun createIntent(
            context: Context,
            game: J2meGame,
            settings: EmulatorSettings = EmulatorSettings()
        ): Intent = Intent(context, SymbianEmulatorActivity::class.java).apply {
            putExtra(EXTRA_GAME_ID, game.id)
            putExtra(EXTRA_UID, game.symbianUid)
            putExtra(EXTRA_TITLE, game.title)
            putExtra(EXTRA_ICON, game.iconLocalPath)
            putExtra(EXTRA_LANDSCAPE, game.resolution.isLandscape)
            putExtra(EXTRA_GAME_SHADER, game.shaderPreset)
            putExtra(EXTRA_SETTINGS_JSON, settings.toJson())
        }

        fun createDeviceIntent(
            context: Context,
            profile: com.example.engine.symbian.SymbianDeviceProfile,
            settings: EmulatorSettings = EmulatorSettings()
        ): Intent = Intent(context, SymbianEmulatorActivity::class.java).apply {
            putExtra(EXTRA_GAME_ID, 0L)
            putExtra(EXTRA_UID, 0L)
            putExtra(EXTRA_TITLE, profile.displayName)
            putExtra(EXTRA_LANDSCAPE, profile == com.example.engine.symbian.SymbianDeviceProfile.E71)
            putExtra(EXTRA_DEVICE_MODE, true)
            putExtra(EXTRA_DEVICE_PROFILE, profile.id)
            putExtra(EXTRA_SETTINGS_JSON, settings.toJson())
        }
    }

    private val launched = AtomicBoolean(false)
    private val surfaceAttached = AtomicBoolean(false)
    private val exitHandler = android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile
    private var activeGameId: Long = 0L
    @Volatile
    private var pendingSurface: Triple<android.view.Surface, Int, Int>? = null
    @Volatile
    private var activeUid: Long = 0L
    private val keyLock = Any()
    private val heldNativeCounts = HashMap<Int, Int>()
    private val activeGamepadKeys = HashMap<Int, List<Int>>()
    private val activeRawKeys = HashMap<Int, List<Int>>()

    private var pressedUiKeys by mutableStateOf<Set<Int>>(emptySet())
    private var activeShaderPreset by mutableStateOf(ShaderPreset.PIXEL_PERFECT)
    private var integerScalingEnabled = false
    private var launchStatus by mutableStateOf("Preparing Nokia N95…")
    private var launchError by mutableStateOf<String?>(null)
    private var isLaunching by mutableStateOf(true)
    private var showExitDialog by mutableStateOf(false)
    private var isDeviceMode by mutableStateOf(false)
    private var deviceApps by mutableStateOf<List<Pair<Long, String>>>(emptyList())
    private var showDeviceAppsDialog by mutableStateOf(false)

    private var isLandscapeMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = AndroidColor.BLACK
        window.navigationBarColor = AndroidColor.BLACK

        activeGameId = intent.getLongExtra(EXTRA_GAME_ID, 0L)
        isDeviceMode = intent.getBooleanExtra(EXTRA_DEVICE_MODE, false)
        val uid = intent.getLongExtra(EXTRA_UID, 0L)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Symbian Game"
        val iconPath = intent.getStringExtra(EXTRA_ICON)
        val isLandscape = intent.getBooleanExtra(EXTRA_LANDSCAPE, false)
        isLandscapeMode = isLandscape
        val settings = EmulatorSettings.fromJson(intent.getStringExtra(EXTRA_SETTINGS_JSON))
        val savedShader = intent.getStringExtra(EXTRA_GAME_SHADER)
            ?.let { runCatching { ShaderPreset.valueOf(it) }.getOrNull() }
        activeShaderPreset = savedShader ?: settings.shaderPreset
        integerScalingEnabled = settings.integerPixelScaling

        requestedOrientation = if (isLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        applySystemBarsVisibility()

        val stubGame = J2meGame(
            title = title,
            vendor = "Symbian S60v3",
            version = "",
            midletClass = "",
            resolutionKey = if (isLandscape) ResolutionProfile.LANDSCAPE_320X240.name else ResolutionProfile.PORTRAIT_240X320.name,
            sourceType = GameSourceType.STORE_SYMBIAN.name,
            iconLocalPath = iconPath,
            platform = GamePlatform.SYMBIAN.name,
            symbianUid = uid
        )

        Emulator.setContext(applicationContext)
        Emulator.setHostActivity(this)
        Emulator.setExitListener { finish() }

        setContent {
            KafeMETheme(
                themeMode = settings.themeMode,
                colorStyle = settings.colorStyle,
                accentColorArgb = settings.appAccentColorArgb,
                pureBlackBackground = settings.effectivePureBlackBackground,
                appStyle = settings.appStyle
            ) {
                SymbianHeadlessScreen(
                    game = stubGame,
                    settings = settings,
                    activeShaderPreset = activeShaderPreset,
                    pressedKeys = pressedUiKeys,
                    isLaunching = isLaunching,
                    launchStatus = launchStatus,
                    launchError = launchError,
                    onSurfaceReady = { surface, w, h ->
                        // Never invoke native surfaceChanged before startNative(0) allocates `state`,
                        // otherwise upstream native-lib.cpp dereferences a null `state` pointer (SIGSEGV).
                        pendingSurface = Triple(surface, w, h)
                        if (Emulator.isInitialized()) {
                            surfaceAttached.set(true)
                            runCatching { Emulator.surfaceChanged(surface, w, h) }
                        }
                        if (launched.compareAndSet(false, true)) {
                            bootAndLaunchGame(uid, title)
                        }
                    },
                    onSurfaceDestroyed = {
                        pendingSurface = null
                        if (!isFinishing && surfaceAttached.compareAndSet(true, false) && Emulator.isInitialized()) {
                            runCatching { Emulator.surfaceDestroyed() }
                        }
                    },
                    onGamepadKeyDown = { code -> dispatchGamepadKey(code, pressed = true) },
                    onGamepadKeyUp = { code -> dispatchGamepadKey(code, pressed = false) },
                    onRawKeyDown = { code -> dispatchRawKey(code, pressed = true) },
                    onRawKeyUp = { code -> dispatchRawKey(code, pressed = false) },
                    onSelectShaderPreset = { preset -> applyLiveShaderPreset(preset) },
                    onSaveState = { saveSymbianState() },
                    onLoadState = { loadLatestSymbianState() },
                    onRequestExit = {
                        if (launchError != null) finish() else showExitDialog = true
                    },
                    isDeviceMode = isDeviceMode,
                    onOpenDeviceApps = {
                        refreshDeviceAppsList()
                        showDeviceAppsDialog = true
                    }
                )

                if (showDeviceAppsDialog) {
                    AlertDialog(
                        onDismissRequest = { showDeviceAppsDialog = false },
                        title = { Text("Device apps (${deviceApps.size})") },
                        text = {
                            if (deviceApps.isEmpty()) {
                                Text("No apps indexed yet. Try again in a moment.")
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(300.dp)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    deviceApps.forEach { (appUid, appName) ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable {
                                                    showDeviceAppsDialog = false
                                                    launchDeviceApp(appUid, appName)
                                                }
                                                .padding(horizontal = 10.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = appName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "0x${appUid.toUInt().toString(16).uppercase()}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { showDeviceAppsDialog = false }) { Text("Close") }
                        }
                    )
                }

                if (showExitDialog) {
                    AlertDialog(
                        onDismissRequest = { showExitDialog = false },
                        title = { Text("Exit $title?") },
                        text = {
                            Text(
                                if (isDeviceMode) "Exit Symbian device and return to KafeME?"
                                else "Return to your KafeME library?"
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                showExitDialog = false
                                finish()
                            }) { Text("Exit") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showExitDialog = false }) { Text("Cancel") }
                        }
                    )
                }
            }
        }
    }

    private fun mapGamepadKeyToSymbian(j2meCode: Int): List<Int> = when (j2meCode) {
        J2meKeyCode.KEY_NUM2, J2meKeyCode.KEY_UP -> listOf(Keycode.KEY_UP)
        J2meKeyCode.KEY_NUM8, J2meKeyCode.KEY_DOWN -> listOf(Keycode.KEY_DOWN)
        J2meKeyCode.KEY_NUM4, J2meKeyCode.KEY_LEFT -> listOf(Keycode.KEY_LEFT)
        J2meKeyCode.KEY_NUM6, J2meKeyCode.KEY_RIGHT -> listOf(Keycode.KEY_RIGHT)
        J2meKeyCode.KEY_NUM1 -> listOf(Keycode.KEY_UP, Keycode.KEY_LEFT)
        J2meKeyCode.KEY_NUM3 -> listOf(Keycode.KEY_UP, Keycode.KEY_RIGHT)
        J2meKeyCode.KEY_NUM7 -> listOf(Keycode.KEY_DOWN, Keycode.KEY_LEFT)
        J2meKeyCode.KEY_NUM9 -> listOf(Keycode.KEY_DOWN, Keycode.KEY_RIGHT)
        J2meKeyCode.KEY_NUM5, J2meKeyCode.KEY_FIRE -> listOf(Keycode.KEY_FIRE)
        else -> mapRawKeyToSymbian(j2meCode)
    }

    private fun mapRawKeyToSymbian(j2meCode: Int): List<Int> = when (j2meCode) {
        J2meKeyCode.KEY_NUM0 -> listOf(Keycode.KEY_NUM0)
        J2meKeyCode.KEY_NUM1 -> listOf(Keycode.KEY_NUM1)
        J2meKeyCode.KEY_NUM2 -> listOf(Keycode.KEY_NUM2)
        J2meKeyCode.KEY_NUM3 -> listOf(Keycode.KEY_NUM3)
        J2meKeyCode.KEY_NUM4 -> listOf(Keycode.KEY_NUM4)
        J2meKeyCode.KEY_NUM5 -> listOf(Keycode.KEY_NUM5)
        J2meKeyCode.KEY_NUM6 -> listOf(Keycode.KEY_NUM6)
        J2meKeyCode.KEY_NUM7 -> listOf(Keycode.KEY_NUM7)
        J2meKeyCode.KEY_NUM8 -> listOf(Keycode.KEY_NUM8)
        J2meKeyCode.KEY_NUM9 -> listOf(Keycode.KEY_NUM9)
        J2meKeyCode.KEY_STAR -> listOf(Keycode.KEY_STAR)
        J2meKeyCode.KEY_POUND -> listOf(Keycode.KEY_POUND)
        J2meKeyCode.KEY_UP -> listOf(Keycode.KEY_UP)
        J2meKeyCode.KEY_DOWN -> listOf(Keycode.KEY_DOWN)
        J2meKeyCode.KEY_LEFT -> listOf(Keycode.KEY_LEFT)
        J2meKeyCode.KEY_RIGHT -> listOf(Keycode.KEY_RIGHT)
        J2meKeyCode.KEY_FIRE -> listOf(Keycode.KEY_FIRE)
        J2meKeyCode.KEY_SOFT_LEFT -> listOf(Keycode.KEY_SOFT_LEFT)
        J2meKeyCode.KEY_SOFT_RIGHT -> listOf(Keycode.KEY_SOFT_RIGHT)
        J2meKeyCode.KEY_CLEAR -> listOf(Keycode.KEY_CLEAR)
        else -> emptyList()
    }

    private fun dispatchGamepadKey(j2meCode: Int, pressed: Boolean) {
        dispatchMapped(j2meCode, pressed, activeGamepadKeys, mapGamepadKeyToSymbian(j2meCode))
    }

    private fun dispatchRawKey(j2meCode: Int, pressed: Boolean) {
        dispatchMapped(j2meCode, pressed, activeRawKeys, mapRawKeyToSymbian(j2meCode))
    }

    private fun dispatchMapped(
        j2meCode: Int,
        pressed: Boolean,
        tracker: HashMap<Int, List<Int>>,
        nativeCodes: List<Int>
    ) {
        if (nativeCodes.isEmpty()) return
        val toSend = ArrayList<Pair<Int, Int>>()
        val uiSnapshot: Set<Int>
        synchronized(keyLock) {
            if (pressed) {
                if (tracker.containsKey(j2meCode)) return
                tracker[j2meCode] = nativeCodes
                for (nk in nativeCodes) {
                    val prev = heldNativeCounts[nk] ?: 0
                    heldNativeCounts[nk] = prev + 1
                    if (prev == 0) toSend.add(nk to EKA_KEY_PRESSED)
                }
            } else {
                val active = tracker.remove(j2meCode) ?: return
                for (nk in active) {
                    val next = (heldNativeCounts[nk] ?: 1) - 1
                    if (next <= 0) {
                        heldNativeCounts.remove(nk)
                        toSend.add(nk to EKA_KEY_RELEASED)
                    } else {
                        heldNativeCounts[nk] = next
                    }
                }
            }
            uiSnapshot = (activeGamepadKeys.keys + activeRawKeys.keys).toSet()
        }
        pressedUiKeys = uiSnapshot
        if (Emulator.isInitialized()) {
            for ((nk, state) in toSend) {
                runCatching { Emulator.pressKey(nk, state) }
            }
        }
    }

    private fun releaseAllHeldKeys() {
        val toRelease = ArrayList<Int>()
        synchronized(keyLock) {
            toRelease.addAll(heldNativeCounts.keys)
            heldNativeCounts.clear()
            activeGamepadKeys.clear()
            activeRawKeys.clear()
        }
        pressedUiKeys = emptySet()
        if (Emulator.isInitialized()) {
            for (nk in toRelease) {
                runCatching { Emulator.pressKey(nk, EKA_KEY_RELEASED) }
            }
        }
    }

    private fun applyLiveShaderPreset(preset: ShaderPreset) {
        activeShaderPreset = preset
        val uidSnapshot = activeUid
        val gameIdSnapshot = activeGameId
        Thread({
            runCatching {
                val dao = com.example.data.local.KafeDatabase.getInstance(applicationContext).gameDao()
                kotlinx.coroutines.runBlocking {
                    if (gameIdSnapshot > 0L) {
                        dao.updateShaderPreset(gameIdSnapshot, preset.name)
                    } else if (uidSnapshot != 0L) {
                        dao.updateSymbianShaderPresetByUid(uidSnapshot, preset.name)
                    }
                }
            }
            SymbianDeviceManager.applyGlobalDisplayConfig(this, preset, integerScalingEnabled)
            if (uidSnapshot != 0L) {
                SymbianDeviceManager.applyAppShaderConfig(this, uidSnapshot, preset)
            }
            if (Emulator.isInitialized()) {
                runCatching { Emulator.loadConfig() }
                if (uidSnapshot != 0L) {
                    runCatching { Emulator.updateAppSetting(uidSnapshot.toInt()) }
                }
            }
            runOnUiThread {
                val mapped = SymbianDeviceManager.mapShaderPresetToSymbian(preset).filterShaderName
                val note = if (mapped.isNotEmpty()) {
                    "Shader: ${preset.label} ($mapped) — relaunch if unchanged"
                } else {
                    "Shader: ${preset.label}"
                }
                Toast.makeText(this, note, Toast.LENGTH_SHORT).show()
            }
        }, "KafeME-SymbianShader").start()
    }

    private fun saveSymbianState() {
        if (!Emulator.isInitialized()) return
        Thread({
            val res = runCatching { Emulator.saveState() }.getOrDefault(-1)
            runOnUiThread {
                val msg = if (res == Emulator.STATE_OK) "State saved" else "Save state unavailable"
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }, "KafeME-SymbianSave").start()
    }

    private fun loadLatestSymbianState() {
        if (!Emulator.isInitialized()) return
        Thread({
            val states = runCatching { Emulator.getSaveStates() }.getOrNull()
            val latest = states?.lastOrNull()
            val ok = latest != null && runCatching { Emulator.loadState(latest) == Emulator.STATE_OK }.getOrDefault(false)
            runOnUiThread {
                val msg = if (ok) "State loaded" else "No saved state found"
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }, "KafeME-SymbianLoad").start()
    }

    private fun refreshDeviceAppsList() {
        Thread({
            if (!Emulator.isInitialized()) return@Thread
            val apps = runCatching {
                SymbianDeviceManager.parseApps(Emulator.getAppsSafe())
            }.getOrDefault(emptyMap())
            val sorted = apps.entries
                .map { it.key to it.value }
                .sortedBy { it.second.lowercase() }
            runOnUiThread { deviceApps = sorted }
        }, "KafeME-SymbianApps").start()
    }

    private fun launchDeviceApp(appUid: Long, appName: String) {
        Thread({
            try {
                activeUid = appUid
                SymbianDeviceManager.applyAppShaderConfig(this, appUid, activeShaderPreset)
                runCatching { Emulator.updateAppSetting(appUid.toInt()) }
                Emulator.setScreenParams(AndroidColor.BLACK, 100, 1, 0, "", 0f, true)
                Emulator.launchApp(appUid.toInt())
                runOnUiThread {
                    Toast.makeText(this, "Launched $appName", Toast.LENGTH_SHORT).show()
                }
            } catch (t: Throwable) {
                runOnUiThread {
                    Toast.makeText(this, t.message ?: "Failed to launch $appName", Toast.LENGTH_SHORT).show()
                }
            }
        }, "KafeME-SymbianAppLaunch").start()
    }

    private fun bootAndLaunchGame(uid: Long, title: String) {
        Thread({
            try {
                val explicitProfileId = intent.getStringExtra(EXTRA_DEVICE_PROFILE)
                val isLandscapeGame = intent.getBooleanExtra(EXTRA_LANDSCAPE, false)
                val deviceProfile = explicitProfileId?.let { id ->
                    com.example.engine.symbian.SymbianDeviceProfile.entries.firstOrNull { it.id == id }
                } ?: if (isLandscapeGame) {
                    com.example.engine.symbian.SymbianDeviceProfile.E71
                } else {
                    com.example.engine.symbian.SymbianDeviceProfile.N95
                }
                if (!SymbianDeviceManager.isDeviceInstalled(this, deviceProfile)) {
                    runOnUiThread {
                        launchError = "${deviceProfile.shortName} Symbian ROM is missing. Re-download it from the Store."
                        isLaunching = true
                    }
                    return@Thread
                }

                // Apply display filter & integer-scaling preferences to config.yml before booting EKA2L1.
                SymbianDeviceManager.applyGlobalDisplayConfig(this, activeShaderPreset, integerScalingEnabled)
                if (uid != 0L) {
                    SymbianDeviceManager.applyAppShaderConfig(this, uid, activeShaderPreset)
                }

                runOnUiThread { launchStatus = "Booting ${deviceProfile.shortName}…" }
                SymbianDeviceManager.ensureDeviceSelected(
                    context = this,
                    profile = deviceProfile,
                    includeSystemApps = isDeviceMode
                )

                pendingSurface?.let { (surface, w, h) ->
                    surfaceAttached.set(true)
                    runCatching { Emulator.surfaceChanged(surface, w, h) }
                }

                // Always initialize applist_server before launchApp(), which dereferences
                // alserv->get_registration(uid) directly without checking AL_INITED.
                val installedApps = SymbianDeviceManager.parseApps(Emulator.getAppsSafe())

                if (isDeviceMode) {
                    val sortedApps = installedApps.entries
                        .map { it.key to it.value }
                        .sortedBy { it.second.lowercase() }
                    val shellEntry = installedApps.entries.firstOrNull { it.key == S60_MENU_UID }
                        ?: installedApps.entries.firstOrNull { it.key == S60_IDLE_UID }
                        ?: installedApps.entries.firstOrNull { it.key == S60_FILEMANAGER_UID }
                        ?: sortedApps.firstOrNull {
                            val n = it.second.lowercase()
                            n == "menu" || n == "menu2" || n == "idle" || n.contains("standby") ||
                                n.contains("active idle") || n.contains("file manager") || n == "filemanager"
                        }?.let { java.util.AbstractMap.SimpleEntry(it.first, it.second) }

                    Emulator.setScreenParams(AndroidColor.BLACK, 100, 1, 0, "", 0f, true)
                    if (shellEntry != null) {
                        activeUid = shellEntry.key
                        runOnUiThread { launchStatus = "Opening ${shellEntry.value}…" }
                        Emulator.launchApp(shellEntry.key.toInt())
                    }
                    Thread.sleep(700L)
                    runOnUiThread {
                        deviceApps = sortedApps
                        isLaunching = false
                        if (shellEntry == null) {
                            showDeviceAppsDialog = true
                        }
                    }
                    return@Thread
                }

                val resolvedUid = if (uid != 0L && uid in installedApps) {
                    uid
                } else {
                    val pkgNames = runCatching {
                        SymbianDeviceManager.parsePackages(Emulator.getPackages() ?: emptyArray())
                    }.getOrDefault(emptyMap())
                    val titleWords = title.lowercase()
                        .replace(Regex("[^a-z0-9]+"), " ")
                        .split(' ')
                        .filter { it.length >= 4 && it !in setOf("game", "games", "symbian", "nokia", "mobile", "edition", "full") }
                    val matchingPkgs = pkgNames.filter { (_, pkgName) ->
                        val normPkg = pkgName.lowercase().replace(Regex("[^a-z0-9]+"), " ")
                        titleWords.any { normPkg.contains(it) }
                    }
                    SymbianDeviceManager.matchAppUid(
                        apps = installedApps,
                        fallbackTitle = title,
                        preferredPackageUids = matchingPkgs.keys,
                        preferredNames = matchingPkgs.values
                    )?.key ?: 0L
                }

                if (resolvedUid == 0L) {
                    runOnUiThread {
                        launchError = "Game UID is unavailable (${installedApps.size} apps indexed). Please reinstall from the Store."
                        isLaunching = true
                    }
                    return@Thread
                }

                activeUid = resolvedUid
                // Ensure per-app compat/<UID_HEX>.yml carries the selected upscale shader before launch.
                SymbianDeviceManager.applyAppShaderConfig(this, resolvedUid, activeShaderPreset)
                runCatching { Emulator.updateAppSetting(resolvedUid.toInt()) }

                runOnUiThread { launchStatus = "Launching…" }
                Emulator.setScreenParams(AndroidColor.BLACK, 100, 1, 0, "", 0f, true)
                Emulator.launchApp(resolvedUid.toInt())

                Thread.sleep(900L)
                runOnUiThread { isLaunching = false }
            } catch (t: Throwable) {
                runOnUiThread {
                    launchError = t.message ?: "Failed to launch Symbian game"
                    isLaunching = true
                }
            }
        }, "KafeME-SymbianBoot").apply {
            isDaemon = true
            start()
        }
    }

    private fun applySystemBarsVisibility() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (isLandscapeMode) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onResume() {
        super.onResume()
        applySystemBarsVisibility()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applySystemBarsVisibility()
        }
    }

    override fun onPause() {
        if (!isFinishing) {
            releaseAllHeldKeys()
        } else {
            synchronized(keyLock) {
                heldNativeCounts.clear()
                activeGamepadKeys.clear()
                activeRawKeys.clear()
            }
            pressedUiKeys = emptySet()
        }
        super.onPause()
    }

    override fun onDestroy() {
        val shouldTerminateProcess = isFinishing
        if (!shouldTerminateProcess) {
            releaseAllHeldKeys()
        } else {
            synchronized(keyLock) {
                heldNativeCounts.clear()
                activeGamepadKeys.clear()
                activeRawKeys.clear()
            }
            pressedUiKeys = emptySet()
        }
        Emulator.setExitListener(null)
        Emulator.setHostActivity(null)
        if (!shouldTerminateProcess && surfaceAttached.compareAndSet(true, false) && Emulator.isInitialized()) {
            runCatching { Emulator.surfaceDestroyed() }
        }
        super.onDestroy()
        if (shouldTerminateProcess) {
            // Defer kill until after ActivityThread.handleDestroyActivity() finishes its Binder
            // reply to system_server so Android does not display a brief ANR popup on exit.
            exitHandler.postDelayed({
                android.os.Process.killProcess(android.os.Process.myPid())
            }, PROCESS_EXIT_DELAY_MS)
        }
    }
}

@Composable
private fun SymbianHeadlessScreen(
    game: J2meGame,
    settings: EmulatorSettings,
    activeShaderPreset: ShaderPreset,
    pressedKeys: Set<Int>,
    isLaunching: Boolean,
    launchStatus: String,
    launchError: String?,
    onSurfaceReady: (android.view.Surface, Int, Int) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onGamepadKeyDown: (Int) -> Unit,
    onGamepadKeyUp: (Int) -> Unit,
    onRawKeyDown: (Int) -> Unit,
    onRawKeyUp: (Int) -> Unit,
    onSelectShaderPreset: (ShaderPreset) -> Unit,
    onSaveState: () -> Unit,
    onLoadState: () -> Unit,
    onRequestExit: () -> Unit,
    isDeviceMode: Boolean = false,
    onOpenDeviceApps: () -> Unit = {}
) {
    var showQuickMenu by remember { mutableStateOf(false) }
    var showKeyboard by remember { mutableStateOf(false) }

    BackHandler {
        when {
            showQuickMenu -> showQuickMenu = false
            showKeyboard -> showKeyboard = false
            else -> onRequestExit()
        }
    }

    val resolvedTheme = rememberResolvedControlTheme(
        settings = settings,
        ambientPalette = AmbientPalette()
    )
    val isLandscapeGame = game.resolution.isLandscape
    val liquid = isLiquidGlassStyle()
    var rootBounds by remember { mutableStateOf<Rect?>(null) }
    var menuAnchorRect by remember(isLandscapeGame) { mutableStateOf<Rect?>(null) }
    var keyboardAnchorRect by remember(isLandscapeGame) { mutableStateOf<Rect?>(null) }
    val menuMorphState = rememberLiquidGlassMenuMorphState(visible = liquid && showQuickMenu)
    val keyboardMorphState = rememberLiquidGlassMenuMorphState(visible = liquid && showKeyboard)
    val menuButtonAlpha = if (liquid && menuMorphState.isMounted) 0f else 1f
    val quickMenuBackdropBlur = if (liquid) {
        (8f * menuMorphState.heightProgress.coerceIn(0f, 1f)).dp
    } else {
        0.dp
    }
    val backdropBlurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && quickMenuBackdropBlur > 0.2.dp) {
        Modifier.blur(
            radius = quickMenuBackdropBlur,
            edgeTreatment = BlurredEdgeTreatment.Unbounded
        )
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onGloballyPositioned { coords -> rootBounds = coords.boundsInRoot() }
    ) {
        if (isLandscapeGame) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .then(backdropBlurModifier)
            ) {
                val layoutDir = LocalLayoutDirection.current
                val safePadding = WindowInsets.displayCutout.asPaddingValues()
                val leftInset = safePadding.calculateLeftPadding(layoutDir)
                val rightInset = safePadding.calculateRightPadding(layoutDir)
                val safeAvailW = (maxWidth - leftInset - rightInset).coerceAtLeast(160.dp)
                val naturalGameW = maxHeight * (320f / 240f)
                val gameW = minOf(naturalGameW, (safeAvailW - 160.dp).coerceAtLeast(160.dp))
                val usableSideW = ((safeAvailW - gameW) / 2f).coerceAtLeast(0.dp)
                val leftPanelW = leftInset + usableSideW

                // Render the SurfaceView viewport behind the control Row so the left
                // control panel is never interleaved before an AndroidView surface hole-punch.
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = leftPanelW)
                        .fillMaxHeight()
                        .width(gameW)
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    SymbianSurfaceViewport(
                        onSurfaceReady = onSurfaceReady,
                        onSurfaceDestroyed = onSurfaceDestroyed,
                        modifier = Modifier.fillMaxSize()
                    )

                    androidx.compose.animation.AnimatedVisibility(
                        visible = isLaunching || launchError != null,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(260)),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        GameLaunchOverlay(
                            game = game,
                            statusText = launchStatus,
                            errorText = launchError,
                            isLandscape = true,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LandscapeLeftControlPanel(
                        theme = resolvedTheme,
                        settings = settings,
                        pressedKeys = pressedKeys,
                        onKeyDown = onGamepadKeyDown,
                        onKeyUp = onGamepadKeyUp,
                        onOpenMenu = {
                            showKeyboard = false
                            showQuickMenu = true
                        },
                        startInset = leftInset,
                        onMenuButtonBoundsChanged = { menuAnchorRect = it },
                        menuButtonAlpha = menuButtonAlpha,
                        modifier = Modifier.width(leftPanelW)
                    )

                    Spacer(modifier = Modifier.width(gameW))

                    LandscapeRightControlPanel(
                        theme = resolvedTheme,
                        settings = settings,
                        pressedKeys = pressedKeys,
                        onKeyDown = onGamepadKeyDown,
                        onKeyUp = onGamepadKeyUp,
                        onToggleKeyboard = {
                            if (!showKeyboard) showQuickMenu = false
                            showKeyboard = !showKeyboard
                        },
                        isKeyboardOpen = showKeyboard,
                        endInset = rightInset,
                        onKeyboardButtonBoundsChanged = { keyboardAnchorRect = it },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .statusBarsPadding()
                    .then(backdropBlurModifier)
            ) {
                val minDeckHeight = 264.dp
                val maxGameHeight = (maxHeight - minDeckHeight).coerceAtLeast(240.dp)
                val fullWidthGameHeight = maxWidth * (320f / 240f)
                val viewportHeight = minOf(fullWidthGameHeight, maxGameHeight)
                val viewportWidth = viewportHeight * (240f / 320f)

                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(viewportHeight)
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        SymbianSurfaceViewport(
                            onSurfaceReady = onSurfaceReady,
                            onSurfaceDestroyed = onSurfaceDestroyed,
                            modifier = Modifier
                                .width(viewportWidth)
                                .height(viewportHeight)
                        )

                        androidx.compose.animation.AnimatedVisibility(
                            visible = isLaunching || launchError != null,
                            enter = fadeIn(tween(150)),
                            exit = fadeOut(tween(260)),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            GameLaunchOverlay(
                                game = game,
                                statusText = launchStatus,
                                errorText = launchError,
                                isLandscape = false,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    PortraitControlDeck(
                        theme = resolvedTheme,
                        settings = settings,
                        pressedKeys = pressedKeys,
                        onKeyDown = onGamepadKeyDown,
                        onKeyUp = onGamepadKeyUp,
                        onOpenMenu = {
                            showKeyboard = false
                            showQuickMenu = true
                        },
                        onToggleKeyboard = {
                            if (!showKeyboard) showQuickMenu = false
                            showKeyboard = !showKeyboard
                        },
                        isKeyboardOpen = showKeyboard,
                        onMenuButtonBoundsChanged = { menuAnchorRect = it },
                        onKeyboardButtonBoundsChanged = { keyboardAnchorRect = it },
                        menuButtonAlpha = menuButtonAlpha,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }
            }
        }

        EmulatorKeyboardOverlay(
            visible = showKeyboard,
            liquidStyle = liquid,
            morphState = keyboardMorphState,
            isLandscape = isLandscapeGame,
            anchorRectInRoot = keyboardAnchorRect,
            rootBoundsInRoot = rootBounds,
            theme = resolvedTheme,
            pressedKeys = pressedKeys,
            hapticEnabled = settings.hapticFeedback,
            onKeyDown = onRawKeyDown,
            onKeyUp = onRawKeyUp,
            onDismiss = { showKeyboard = false }
        )

        if (liquid) {
            LiquidGlassSymbianQuickMenuOverlay(
                visible = showQuickMenu,
                morphState = menuMorphState,
                isLandscape = isLandscapeGame,
                anchorRectInRoot = menuAnchorRect,
                rootBoundsInRoot = rootBounds,
                anchorIconTint = resolvedTheme.onButton,
                gameTitle = game.title,
                activeShaderPreset = activeShaderPreset,
                isDeviceMode = isDeviceMode,
                onOpenDeviceApps = {
                    showQuickMenu = false
                    onOpenDeviceApps()
                },
                onSelectShaderPreset = { preset ->
                    showQuickMenu = false
                    onSelectShaderPreset(preset)
                },
                onSaveState = {
                    showQuickMenu = false
                    onSaveState()
                },
                onLoadState = {
                    showQuickMenu = false
                    onLoadState()
                },
                onExit = {
                    showQuickMenu = false
                    onRequestExit()
                },
                onDismiss = { showQuickMenu = false }
            )
        } else if (showQuickMenu) {
            SymbianQuickMenuDialog(
                gameTitle = game.title,
                activeShaderPreset = activeShaderPreset,
                isDeviceMode = isDeviceMode,
                onOpenDeviceApps = {
                    showQuickMenu = false
                    onOpenDeviceApps()
                },
                onSelectShaderPreset = { preset ->
                    showQuickMenu = false
                    onSelectShaderPreset(preset)
                },
                onSaveState = {
                    showQuickMenu = false
                    onSaveState()
                },
                onLoadState = {
                    showQuickMenu = false
                    onLoadState()
                },
                onExit = {
                    showQuickMenu = false
                    onRequestExit()
                },
                onDismiss = { showQuickMenu = false }
            )
        }
    }
}

@Composable
private fun SymbianSurfaceViewport(
    onSurfaceReady: (android.view.Surface, Int, Int) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    modifier: Modifier = Modifier
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SurfaceView(ctx).apply {
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) {}
                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                        onSurfaceReady(holder.surface, width, height)
                    }
                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                        onSurfaceDestroyed()
                    }
                })
                setOnTouchListener { _, ev ->
                    val action = when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> 0
                        MotionEvent.ACTION_MOVE -> 1
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> 2
                        else -> return@setOnTouchListener false
                    }
                    val idx = ev.actionIndex
                    if (Emulator.isInitialized()) {
                        runCatching {
                            Emulator.touchScreen(ev.getX(idx).toInt(), ev.getY(idx).toInt(), 0, action, ev.getPointerId(idx))
                        }
                    }
                    true
                }
            }
        }
    )
}

private val SYMBIAN_MENU_SHADERS = listOf(
    ShaderPreset.PIXEL_PERFECT,
    ShaderPreset.BILINEAR,
    ShaderPreset.SHARP_BILINEAR,
    ShaderPreset.XBR_PIXEL_ART,
    ShaderPreset.HQ_SMOOTH,
    ShaderPreset.RETRO_VIVID,
    ShaderPreset.LCD_TFT_GRID,
    ShaderPreset.CRT_SCANLINES
)

private fun shaderBadgeColors(preset: ShaderPreset): Pair<Color, Color> = when (preset) {
    ShaderPreset.PIXEL_PERFECT -> Color(0xFF4F9CFF) to Color(0xFF226BFF)
    ShaderPreset.BILINEAR -> Color(0xFF60A5FA) to Color(0xFF3B82F6)
    ShaderPreset.SHARP_BILINEAR -> Color(0xFF38BDF8) to Color(0xFF0284C7)
    ShaderPreset.XBR_PIXEL_ART -> Color(0xFFC86BF5) to Color(0xFF9A3CD4)
    ShaderPreset.HQ_SMOOTH -> Color(0xFF818CF8) to Color(0xFF4F46E5)
    ShaderPreset.RETRO_VIVID -> Color(0xFF44DF6B) to Color(0xFF24B347)
    ShaderPreset.LCD_TFT_GRID -> Color(0xFFFBBF24) to Color(0xFFD97706)
    ShaderPreset.CRT_SCANLINES -> Color(0xFF98989D) to Color(0xFF636366)
    ShaderPreset.CUSTOM_GLSL -> Color(0xFFF472B6) to Color(0xFFDB2777)
}

/**
 * Shared-geometry Liquid Glass Quick Menu overlay matching J2ME's exact two-phase droplet morph
 * animation (`height` stretches first into a glossy vertical capsule, then `width` blooms out;
 * closing reverses) and iOS-style rounded-square gradient icon badges.
 */
@Composable
private fun LiquidGlassSymbianQuickMenuOverlay(
    visible: Boolean,
    morphState: LiquidGlassMenuMorphState,
    isLandscape: Boolean,
    anchorRectInRoot: Rect?,
    rootBoundsInRoot: Rect?,
    anchorIconTint: Color,
    gameTitle: String,
    activeShaderPreset: ShaderPreset,
    isDeviceMode: Boolean = false,
    onOpenDeviceApps: () -> Unit = {},
    onSelectShaderPreset: (ShaderPreset) -> Unit,
    onSaveState: () -> Unit,
    onLoadState: () -> Unit,
    onExit: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!morphState.isMounted) return

    val isDark = LocalIsDarkTheme.current
    val density = LocalDensity.current
    val hProg = morphState.heightProgress
    val wProg = morphState.widthProgress
    val pProg = morphState.posProgress

    val clampedH = hProg.coerceIn(0f, 1f)
    val clampedW = wProg.coerceIn(0f, 1f)

    val morphEnergy = (abs(clampedH - clampedW) * 1.75f + sin(clampedH * PI).toFloat() * 0.42f)
        .coerceIn(0f, 1f)
    val liveClarity = (0.24f + morphEnergy * 0.24f).coerceIn(0.20f, 0.50f)
    val contentAlpha = ((minOf(clampedW, clampedH) - 0.34f) / 0.52f).coerceIn(0f, 1f)
    val dotsAlpha = (1f - maxOf(clampedH, clampedW) * 3.1f).coerceIn(0f, 1f)
    val scrimAlpha = (if (isDark) 0.44f else 0.24f) * clampedH

    var showShaders by remember(visible) { mutableStateOf(false) }

    val shaderLabel: (ShaderPreset) -> String = { preset ->
        val mapped = SymbianDeviceManager.mapShaderPresetToSymbian(preset).filterShaderName
        if (mapped.isNotEmpty()) "${preset.label} ($mapped)" else preset.label
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val containerW = maxWidth
        val containerH = maxHeight

        val anchorW = if (anchorRectInRoot != null && anchorRectInRoot.width > 0f) {
            with(density) { anchorRectInRoot.width.toDp() }.coerceIn(40.dp, 64.dp)
        } else {
            48.dp
        }
        val anchorH = if (anchorRectInRoot != null && anchorRectInRoot.height > 0f) {
            with(density) { anchorRectInRoot.height.toDp() }.coerceIn(40.dp, 64.dp)
        } else {
            48.dp
        }
        val anchorCenterX = if (anchorRectInRoot != null && rootBoundsInRoot != null) {
            with(density) { (anchorRectInRoot.center.x - rootBoundsInRoot.left).toDp() }
        } else {
            if (isLandscape) containerW * 0.14f else containerW * 0.42f
        }
        val anchorCenterY = if (anchorRectInRoot != null && rootBoundsInRoot != null) {
            with(density) { (anchorRectInRoot.center.y - rootBoundsInRoot.top).toDp() }
        } else {
            if (isLandscape) 36.dp else containerH * 0.62f
        }

        val targetW = if (isLandscape) {
            (containerW - 48.dp).coerceIn(280.dp, 404.dp)
        } else {
            (containerW - 36.dp).coerceIn(280.dp, 384.dp)
        }
        val targetH = if (showShaders) {
            if (isLandscape) (containerH - 28.dp).coerceIn(240.dp, 340.dp)
            else (containerH - 120.dp).coerceIn(360.dp, 500.dp)
        } else {
            if (isLandscape) (containerH - 40.dp).coerceIn(220.dp, if (isDeviceMode) 340.dp else 300.dp)
            else if (isDeviceMode) 368.dp else 316.dp
        }
        val targetCenterX = containerW / 2f
        val targetCenterY = containerH / 2f

        val liveW = (anchorW + (targetW - anchorW) * wProg)
            .coerceIn(anchorW * 0.90f, (containerW - 12.dp).coerceAtLeast(anchorW))
        val liveH = (anchorH + (targetH - anchorH) * hProg)
            .coerceIn(anchorH * 0.90f, (containerH - 12.dp).coerceAtLeast(anchorH))
        val liveCenterX = anchorCenterX + (targetCenterX - anchorCenterX) * pProg
        val liveCenterY = anchorCenterY + (targetCenterY - anchorCenterY) * pProg

        val liveLeftPx = with(density) { (liveCenterX - liveW / 2f).toPx() }
        val liveTopPx = with(density) { (liveCenterY - liveH / 2f).toPx() }

        val startCorner = minOf(anchorW, anchorH) / 2f
        val capsuleBoost = (14f * morphEnergy).dp
        val liveCorner = (startCorner + (30.dp - startCorner) * clampedW + capsuleBoost)
            .coerceAtMost(minOf(liveW, liveH) / 2f)
        val liveShape = RoundedCornerShape(liveCorner)
        val dividerColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFC6C6CC)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha))
                .then(
                    if (visible) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss
                        )
                    } else {
                        Modifier
                    }
                )
        )

        Box(
            modifier = Modifier
                .offset { IntOffset(liveLeftPx.roundToInt(), liveTopPx.roundToInt()) }
                .size(width = liveW, height = liveH)
                .liquidGlassSurface(
                    shape = liveShape,
                    isElevated = true,
                    lensClarity = liveClarity,
                    borderWidth = (1.15f + 0.35f * morphEnergy).dp
                )
                .then(
                    if (visible) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            if (morphEnergy > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.White.copy(alpha = (if (isDark) 0.17f else 0.30f) * morphEnergy),
                                    0.38f to Color.White.copy(alpha = (if (isDark) 0.04f else 0.08f) * morphEnergy),
                                    0.78f to Color.Transparent,
                                    1.0f to Color.White.copy(alpha = (if (isDark) 0.08f else 0.14f) * morphEnergy)
                                )
                            )
                        )
                )
            }

            if (contentAlpha > 0.005f) {
                Box(
                    modifier = Modifier
                        .requiredSize(width = targetW, height = targetH)
                        .graphicsLayer {
                            alpha = contentAlpha
                            val scale = 0.93f + 0.07f * contentAlpha
                            scaleX = scale
                            scaleY = scale
                        }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (showShaders) "Display Shader" else gameTitle,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = (-0.25).sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (showShaders) {
                                    "Choose EKA2L1 upscale filter"
                                } else if (isLandscape) {
                                    "Symbian S60v3 · Nokia E71"
                                } else {
                                    "Symbian S60v3 · Nokia N95"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                        ) {
                            if (showShaders) {
                                SYMBIAN_MENU_SHADERS.forEachIndexed { idx, preset ->
                                    val selected = preset == activeShaderPreset
                                    val (topCol, botCol) = shaderBadgeColors(preset)
                                    LiquidGlassSymbianIconRow(
                                        icon = if (selected) Icons.Rounded.Check else Icons.Rounded.AutoAwesome,
                                        label = shaderLabel(preset),
                                        tintTop = topCol,
                                        tintBottom = botCol,
                                        textColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        onClick = { onSelectShaderPreset(preset) }
                                    )
                                    if (idx < SYMBIAN_MENU_SHADERS.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 42.dp),
                                            thickness = 0.65.dp,
                                            color = dividerColor
                                        )
                                    }
                                }
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 42.dp),
                                    thickness = 0.65.dp,
                                    color = dividerColor
                                )
                                LiquidGlassSymbianIconRow(
                                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                    label = "Back",
                                    tintTop = Color(0xFF98989D),
                                    tintBottom = Color(0xFF636366),
                                    onClick = { showShaders = false }
                                )
                            } else {
                                if (isDeviceMode) {
                                    LiquidGlassSymbianIconRow(
                                        icon = Icons.Rounded.GridView,
                                        label = "Apps",
                                        tintTop = Color(0xFF5E8BFF),
                                        tintBottom = Color(0xFF3362E6),
                                        onClick = onOpenDeviceApps
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 42.dp),
                                        thickness = 0.65.dp,
                                        color = dividerColor
                                    )
                                }
                                LiquidGlassSymbianIconRow(
                                    icon = Icons.Rounded.AutoAwesome,
                                    label = "Shader: ${activeShaderPreset.label}",
                                    tintTop = Color(0xFFC86BF5),
                                    tintBottom = Color(0xFF9A3CD4),
                                    onClick = { showShaders = true }
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 42.dp),
                                    thickness = 0.65.dp,
                                    color = dividerColor
                                )
                                LiquidGlassSymbianIconRow(
                                    icon = Icons.Rounded.Save,
                                    label = "Save state",
                                    tintTop = Color(0xFF44DF6B),
                                    tintBottom = Color(0xFF24B347),
                                    onClick = onSaveState
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 42.dp),
                                    thickness = 0.65.dp,
                                    color = dividerColor
                                )
                                LiquidGlassSymbianIconRow(
                                    icon = Icons.Rounded.Restore,
                                    label = "Load latest state",
                                    tintTop = Color(0xFF40A0FF),
                                    tintBottom = Color(0xFF0A74FF),
                                    onClick = onLoadState
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 42.dp),
                                    thickness = 0.65.dp,
                                    color = dividerColor
                                )
                                LiquidGlassSymbianIconRow(
                                    icon = Icons.AutoMirrored.Rounded.ExitToApp,
                                    label = "Exit to library",
                                    tintTop = Color(0xFFFF5A52),
                                    tintBottom = Color(0xFFD92B22),
                                    textColor = MaterialTheme.colorScheme.error,
                                    onClick = onExit
                                )
                            }
                        }
                    }
                }
            }

            if (dotsAlpha > 0.005f) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = null,
                    tint = anchorIconTint.copy(alpha = dotsAlpha),
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer {
                            val iconScale = 0.78f + 0.22f * dotsAlpha
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                )
            }
        }
    }
}

@Composable
private fun LiquidGlassSymbianIconRow(
    icon: ImageVector,
    label: String,
    tintTop: Color,
    tintBottom: Color,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Brush.verticalGradient(listOf(tintTop, tintBottom))),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(17.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SymbianQuickMenuDialog(
    gameTitle: String,
    activeShaderPreset: ShaderPreset,
    isDeviceMode: Boolean = false,
    onOpenDeviceApps: () -> Unit = {},
    onSelectShaderPreset: (ShaderPreset) -> Unit,
    onSaveState: () -> Unit,
    onLoadState: () -> Unit,
    onExit: () -> Unit,
    onDismiss: () -> Unit
) {
    var showShaders by remember { mutableStateOf(false) }

    val shaderLabel: (ShaderPreset) -> String = { preset ->
        val mapped = SymbianDeviceManager.mapShaderPresetToSymbian(preset).filterShaderName
        if (mapped.isNotEmpty()) "${preset.label} ($mapped)" else preset.label
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (showShaders) "Display Shader" else gameTitle, maxLines = 1) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (showShaders) {
                    SYMBIAN_MENU_SHADERS.forEach { preset ->
                        val selected = preset == activeShaderPreset
                        SymbianMenuRow(
                            icon = if (selected) Icons.Rounded.Check else Icons.Rounded.AutoAwesome,
                            label = shaderLabel(preset),
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            onClick = { onSelectShaderPreset(preset) }
                        )
                    }
                } else {
                    if (isDeviceMode) {
                        SymbianMenuRow(
                            Icons.Rounded.GridView,
                            "Apps",
                            onClick = onOpenDeviceApps
                        )
                    }
                    SymbianMenuRow(
                        Icons.Rounded.AutoAwesome,
                        "Shader: ${activeShaderPreset.label}",
                        onClick = { showShaders = true }
                    )
                    SymbianMenuRow(Icons.Rounded.Save, "Save state", onClick = onSaveState)
                    SymbianMenuRow(Icons.Rounded.Restore, "Load latest state", onClick = onLoadState)
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    SymbianMenuRow(
                        Icons.AutoMirrored.Rounded.ExitToApp,
                        "Exit to library",
                        tint = MaterialTheme.colorScheme.error,
                        onClick = onExit
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (showShaders) showShaders = false else onDismiss() }) {
                Text(if (showShaders) "Back" else "Close")
            }
        }
    )
}

@Composable
private fun SymbianMenuRow(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(text = label, color = tint, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
    }
}
