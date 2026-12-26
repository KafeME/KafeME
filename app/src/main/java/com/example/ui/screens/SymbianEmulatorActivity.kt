package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import com.example.data.model.GamePlatform
import com.example.data.model.GameSourceType
import com.example.data.model.J2meGame
import com.example.data.model.ResolutionProfile
import com.example.engine.symbian.SymbianDeviceManager
import com.example.ui.components.GameLaunchOverlay
import com.github.eka2l1.emu.Emulator
import com.github.eka2l1.emu.Keycode
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Headless Symbian game runtime activity powered by EKA2L1.
 *
 * Silently boots the Nokia N95 (S60v3) device in the background and launches the target
 * game UID directly — users never see EKA2L1's device manager or Symbian home screen.
 */
class SymbianEmulatorActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_UID = "symbian_uid"
        private const val EXTRA_TITLE = "symbian_title"
        private const val EXTRA_ICON = "symbian_icon"
        private const val EXTRA_LANDSCAPE = "symbian_landscape"

        fun createIntent(context: Context, game: J2meGame): Intent =
            Intent(context, SymbianEmulatorActivity::class.java).apply {
                putExtra(EXTRA_UID, game.symbianUid)
                putExtra(EXTRA_TITLE, game.title)
                putExtra(EXTRA_ICON, game.iconLocalPath)
                putExtra(EXTRA_LANDSCAPE, game.resolution.isLandscape)
            }
    }

    private val launched = AtomicBoolean(false)
    @Volatile
    private var pendingSurface: Triple<android.view.Surface, Int, Int>? = null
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
            BackHandler {
                if (launchError != null) finish() else showExitDialog = true
            }

            SymbianHeadlessScreen(
                game = stubGame,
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
                        bootAndLaunchGame(uid)
                    }
                },
                onSurfaceDestroyed = {
                    pendingSurface = null
                    if (Emulator.isInitialized()) {
                        runCatching { Emulator.surfaceDestroyed() }
                    }
                },
                onKey = { code, pressed ->
                    if (Emulator.isInitialized()) {
                        runCatching { Emulator.pressKey(code, if (pressed) 1 else 0) }
                    }
                },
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

    private fun bootAndLaunchGame(uid: Long) {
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

                if (uid == 0L) {
                    runOnUiThread {
                        launchError = "Game UID is unavailable. Please reinstall from the Store."
                        isLaunching = true
                    }
                    return@Thread
                }

                runOnUiThread { launchStatus = "Launching…" }
                Emulator.setScreenParams(AndroidColor.BLACK, 100, 1, 0, "", 0f, true)
                Emulator.launchApp(uid.toInt())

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

    override fun onDestroy() {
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
    isLaunching: Boolean,
    launchStatus: String,
    launchError: String?,
    onSurfaceReady: (android.view.Surface, Int, Int) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onKey: (Int, Boolean) -> Unit,
    onRequestExit: () -> Unit
) {
    var showKeypad by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Minimal top strip with exit back to KafeME (no Symbian OS chrome)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onRequestExit)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Exit to KafeME",
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = game.title,
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
            Text(
                text = "N95 · HD",
                color = Color(0xFF4ADE80),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF22C55E).copy(alpha = 0.14f))
                    .border(1.dp, Color(0xFF22C55E).copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }

        // EKA2L1 Game Viewport + Modern KafeME Launch Overlay
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (game.resolution.isLandscape) 4f / 3f else 3f / 4f),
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
                    isLandscape = game.resolution.isLandscape,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Compact Virtual Symbian Control Deck
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0A0C12))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Softkeys + Keypad Toggle Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SymbianHoldKey(label = "LSK", keyCode = Keycode.KEY_SOFT_LEFT, onKey = onKey, modifier = Modifier.width(74.dp))
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (showKeypad) Color(0xFF1A7BFF).copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable { showKeypad = !showKeypad },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Dialpad,
                        contentDescription = "Toggle keypad",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                SymbianHoldKey(label = "RSK", keyCode = Keycode.KEY_SOFT_RIGHT, onKey = onKey, modifier = Modifier.width(74.dp))
            }

            if (showKeypad) {
                val rows = listOf(
                    listOf("1" to Keycode.KEY_NUM1, "2" to Keycode.KEY_NUM2, "3" to Keycode.KEY_NUM3),
                    listOf("4" to Keycode.KEY_NUM4, "5" to Keycode.KEY_NUM5, "6" to Keycode.KEY_NUM6),
                    listOf("7" to Keycode.KEY_NUM7, "8" to Keycode.KEY_NUM8, "9" to Keycode.KEY_NUM9),
                    listOf("*" to Keycode.KEY_STAR, "0" to Keycode.KEY_NUM0, "#" to Keycode.KEY_POUND)
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    rows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { (lbl, code) ->
                                SymbianHoldKey(
                                    label = lbl,
                                    keyCode = code,
                                    onKey = onKey,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // D-Pad
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SymbianIconKey(Icons.Rounded.KeyboardArrowUp, Keycode.KEY_UP, onKey)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            SymbianIconKey(Icons.Rounded.KeyboardArrowLeft, Keycode.KEY_LEFT, onKey)
                            SymbianHoldKey(label = "OK", keyCode = Keycode.KEY_FIRE, onKey = onKey, modifier = Modifier.size(48.dp))
                            SymbianIconKey(Icons.Rounded.KeyboardArrowRight, Keycode.KEY_RIGHT, onKey)
                        }
                        SymbianIconKey(Icons.Rounded.KeyboardArrowDown, Keycode.KEY_DOWN, onKey)
                    }

                    // Action Buttons (5 / 7 / 9 / 0 quick cluster)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SymbianHoldKey(label = "5", keyCode = Keycode.KEY_NUM5, onKey = onKey, modifier = Modifier.size(54.dp))
                            SymbianHoldKey(label = "7", keyCode = Keycode.KEY_NUM7, onKey = onKey, modifier = Modifier.size(54.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SymbianHoldKey(label = "9", keyCode = Keycode.KEY_NUM9, onKey = onKey, modifier = Modifier.size(54.dp))
                            SymbianHoldKey(label = "0", keyCode = Keycode.KEY_NUM0, onKey = onKey, modifier = Modifier.size(54.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SymbianHoldKey(
    label: String,
    keyCode: Int,
    onKey: (Int, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (pressed) Color(0xFF1A7BFF).copy(alpha = 0.45f) else Color.White.copy(alpha = 0.09f))
            .border(1.dp, Color.White.copy(alpha = if (pressed) 0.5f else 0.14f), RoundedCornerShape(14.dp))
            .pointerInput(keyCode) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    onKey(keyCode, true)
                    waitForUpOrCancellation()
                    pressed = false
                    onKey(keyCode, false)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SymbianIconKey(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    keyCode: Int,
    onKey: (Int, Boolean) -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (pressed) Color(0xFF1A7BFF).copy(alpha = 0.45f) else Color.White.copy(alpha = 0.09f))
            .border(1.dp, Color.White.copy(alpha = if (pressed) 0.5f else 0.14f), RoundedCornerShape(14.dp))
            .pointerInput(keyCode) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    onKey(keyCode, true)
                    waitForUpOrCancellation()
                    pressed = false
                    onKey(keyCode, false)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}
