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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import com.example.data.model.EmulatorSettings
import com.example.data.model.GamePlatform
import com.example.data.model.GameSourceType
import com.example.data.model.J2meGame
import com.example.data.model.ResolutionProfile
import com.example.engine.AmbientPalette
import com.example.engine.J2meKeyCode
import com.example.engine.symbian.SymbianDeviceManager
import com.example.ui.components.EmulatorKeyboardOverlay
import com.example.ui.components.GameLaunchOverlay
import com.example.ui.components.LandscapeLeftControlPanel
import com.example.ui.components.LandscapeRightControlPanel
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
        private const val EXTRA_UID = "symbian_uid"
        private const val EXTRA_TITLE = "symbian_title"
        private const val EXTRA_ICON = "symbian_icon"
        private const val EXTRA_LANDSCAPE = "symbian_landscape"
        private const val EXTRA_SETTINGS_JSON = "symbian_settings_json"

        // Upstream EKA2L1 key_state enum: pressed = 0, released = 1
        private const val EKA_KEY_PRESSED = 0
        private const val EKA_KEY_RELEASED = 1

        fun createIntent(
            context: Context,
            game: J2meGame,
            settings: EmulatorSettings = EmulatorSettings()
        ): Intent = Intent(context, SymbianEmulatorActivity::class.java).apply {
            putExtra(EXTRA_UID, game.symbianUid)
            putExtra(EXTRA_TITLE, game.title)
            putExtra(EXTRA_ICON, game.iconLocalPath)
            putExtra(EXTRA_LANDSCAPE, game.resolution.isLandscape)
            putExtra(EXTRA_SETTINGS_JSON, settings.toJson())
        }
    }

    private val launched = AtomicBoolean(false)
    @Volatile
    private var pendingSurface: Triple<android.view.Surface, Int, Int>? = null
    private val keyLock = Any()
    private val heldNativeCounts = HashMap<Int, Int>()
    private val activeGamepadKeys = HashMap<Int, List<Int>>()
    private val activeRawKeys = HashMap<Int, List<Int>>()

    private var pressedUiKeys by mutableStateOf<Set<Int>>(emptySet())
    private var launchStatus by mutableStateOf("Preparing Nokia N95…")
    private var launchError by mutableStateOf<String?>(null)
    private var isLaunching by mutableStateOf(true)
    private var showExitDialog by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = AndroidColor.BLACK
        window.navigationBarColor = AndroidColor.BLACK

        val uid = intent.getLongExtra(EXTRA_UID, 0L)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Symbian Game"
        val iconPath = intent.getStringExtra(EXTRA_ICON)
        val isLandscape = intent.getBooleanExtra(EXTRA_LANDSCAPE, false)
        val settings = EmulatorSettings.fromJson(intent.getStringExtra(EXTRA_SETTINGS_JSON))

        requestedOrientation = if (isLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }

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
                    pressedKeys = pressedUiKeys,
                    isLaunching = isLaunching,
                    launchStatus = launchStatus,
                    launchError = launchError,
                    onSurfaceReady = { surface, w, h ->
                        // Never invoke native surfaceChanged before startNative(0) allocates `state`,
                        // otherwise upstream native-lib.cpp dereferences a null `state` pointer (SIGSEGV).
                        pendingSurface = Triple(surface, w, h)
                        if (Emulator.isInitialized()) {
                            runCatching { Emulator.surfaceChanged(surface, w, h) }
                        }
                        if (launched.compareAndSet(false, true)) {
                            bootAndLaunchGame(uid, title)
                        }
                    },
                    onSurfaceDestroyed = {
                        pendingSurface = null
                        if (Emulator.isInitialized()) {
                            runCatching { Emulator.surfaceDestroyed() }
                        }
                    },
                    onGamepadKeyDown = { code -> dispatchGamepadKey(code, pressed = true) },
                    onGamepadKeyUp = { code -> dispatchGamepadKey(code, pressed = false) },
                    onRawKeyDown = { code -> dispatchRawKey(code, pressed = true) },
                    onRawKeyUp = { code -> dispatchRawKey(code, pressed = false) },
                    onSaveState = { saveSymbianState() },
                    onLoadState = { loadLatestSymbianState() },
                    onRequestExit = {
                        if (launchError != null) finish() else showExitDialog = true
                    }
                )

                if (showExitDialog) {
                    AlertDialog(
                        onDismissRequest = { showExitDialog = false },
                        title = { Text("Exit $title?") },
                        text = { Text("Return to your KafeME library?") },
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

    private fun bootAndLaunchGame(uid: Long, title: String) {
        Thread({
            try {
                if (!SymbianDeviceManager.isN95Installed(this)) {
                    runOnUiThread {
                        launchError = "Nokia N95 Symbian ROM is missing. Re-download the game from the Store."
                        isLaunching = true
                    }
                    return@Thread
                }

                runOnUiThread { launchStatus = "Booting Nokia N95…" }
                SymbianDeviceManager.ensureDeviceSelected(this)

                pendingSurface?.let { (surface, w, h) ->
                    runCatching { Emulator.surfaceChanged(surface, w, h) }
                }

                // Always initialize applist_server before launchApp(), which dereferences
                // alserv->get_registration(uid) directly without checking AL_INITED.
                val installedApps = SymbianDeviceManager.parseApps(Emulator.getAppsSafe())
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

    override fun onPause() {
        releaseAllHeldKeys()
        super.onPause()
    }

    override fun onDestroy() {
        releaseAllHeldKeys()
        Emulator.setExitListener(null)
        Emulator.setHostActivity(null)
        if (Emulator.isInitialized()) {
            runCatching { Emulator.surfaceDestroyed() }
        }
        val shouldTerminateProcess = isFinishing
        super.onDestroy()
        if (shouldTerminateProcess) {
            // Cleanly release EKA2L1's single-shot global runtime inside this isolated :symbian process.
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }
}

@Composable
private fun SymbianHeadlessScreen(
    game: J2meGame,
    settings: EmulatorSettings,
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
    onSaveState: () -> Unit,
    onLoadState: () -> Unit,
    onRequestExit: () -> Unit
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

                    Box(
                        modifier = Modifier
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

        if (showQuickMenu) {
            SymbianQuickMenuOverlay(
                gameTitle = game.title,
                liquid = liquid,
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

@Composable
private fun SymbianQuickMenuOverlay(
    gameTitle: String,
    liquid: Boolean,
    onSaveState: () -> Unit,
    onLoadState: () -> Unit,
    onExit: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    if (!liquid) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(gameTitle, maxLines = 1) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
            },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (isDark) 0.44f else 0.24f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        val shape = RoundedCornerShape(28.dp)
        Column(
            modifier = Modifier
                .padding(horizontal = 28.dp)
                .widthIn(max = 320.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(
                    if (isDark) Color(0xFF1C1E26).copy(alpha = 0.88f)
                    else Color(0xFFF8F9FC).copy(alpha = 0.92f)
                )
                .liquidGlassSurface(
                    shape = shape,
                    isTinted = false,
                    isElevated = true,
                    lensClarity = 0f,
                    borderWidth = 1.25.dp
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(vertical = 14.dp, horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = gameTitle,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
            SymbianMenuRow(Icons.Rounded.Save, "Save state", onClick = onSaveState)
            SymbianMenuRow(Icons.Rounded.Restore, "Load latest state", onClick = onLoadState)
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                modifier = Modifier.padding(vertical = 4.dp, horizontal = 6.dp)
            )
            SymbianMenuRow(
                Icons.AutoMirrored.Rounded.ExitToApp,
                "Exit to library",
                tint = MaterialTheme.colorScheme.error,
                onClick = onExit
            )
        }
    }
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
