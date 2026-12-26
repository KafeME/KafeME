package com.example.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.EmulatorSettings
import com.example.engine.AmbientEdgeFrames
import com.example.engine.DetectedInputProfile
import com.example.engine.shader.ShaderPreset
import com.example.ui.components.EmulatorKeyboardOverlay
import com.example.ui.components.GameLaunchOverlay
import com.example.ui.components.J2meGlViewport
import com.example.ui.components.LandscapeLeftControlPanel
import com.example.ui.components.LandscapeRightControlPanel
import com.example.ui.components.LiquidGlassMorphingQuickMenuOverlay
import com.example.ui.components.PortraitControlDeck
import com.example.ui.components.rememberLiquidGlassMenuMorphState
import com.example.ui.components.rememberResolvedControlTheme
import com.example.ui.theme.AdaptiveAppButton
import com.example.ui.theme.AdaptiveAppCard
import com.example.ui.theme.AdaptiveAppDialog
import com.example.ui.theme.AdaptiveAppSwitch
import com.example.ui.theme.AdaptiveGlassFilterChip
import com.example.ui.theme.GlassButtonVariant
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.isLiquidGlassStyle
import com.example.viewmodel.ActiveSessionUiState
import com.example.viewmodel.GameFramePacket
import kotlinx.coroutines.flow.StateFlow

/**
 * High-performance full-screen pixel-perfect J2ME Emulator screen supporting:
 * - Portrait 240x320 (edge-to-edge full-width 3:4 LCD viewport + bottom control deck with L / ⋮ / R)
 * - Landscape 320x240 (left 8-way joystick + edge-to-edge full-height 4:3 LCD viewport + right 5, 0, *, # cluster)
 */
@Composable
fun EmulatorScreen(
    session: ActiveSessionUiState,
    settings: EmulatorSettings,
    onKeyDown: (Int) -> Unit,
    onKeyUp: (Int) -> Unit,
    onRawKeyDown: (Int) -> Unit = onKeyDown,
    onRawKeyUp: (Int) -> Unit = onKeyUp,
    onToggleLiveAmbient: (Boolean) -> Unit,
    onToggleCrtScanlines: (Boolean) -> Unit,
    onSelectShaderPreset: (ShaderPreset) -> Unit,
    onShaderError: ((String?) -> Unit)? = null,
    onToggleAudio: (Boolean) -> Unit,
    onToggleAutoSave: (Boolean) -> Unit,
    onSaveNow: () -> Unit,
    onResetGame: () -> Unit,
    onExitGame: () -> Unit,
    gameFrameFlow: StateFlow<GameFramePacket?>? = null,
    ambientEdgeFramesFlow: StateFlow<AmbientEdgeFrames>? = null,
    modifier: Modifier = Modifier
) {
    var showQuickMenu by remember { mutableStateOf(false) }
    var showKeyboard by remember { mutableStateOf(false) }

    BackHandler {
        when {
            showQuickMenu -> showQuickMenu = false
            showKeyboard -> showKeyboard = false
            else -> onExitGame()
        }
    }

    val resolvedTheme = rememberResolvedControlTheme(
        settings = settings,
        ambientPalette = session.ambientPalette
    )

    val isLandscapeGame = session.game.resolution.isLandscape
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
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onGloballyPositioned { coords -> rootBounds = coords.boundsInRoot() }
    ) {
        if (isLandscapeGame) {
            // 320x240 LANDSCAPE LAYOUT: Symmetric Left Panel ([L][⋮]) | 4:3 Game | Right Panel ([R])
            // Distributes safe horizontal space equally between both sides regardless of display cutout,
            // while keeping full edge-to-edge ambient light bleed behind cutouts.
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
                        pressedKeys = session.pressedKeyCodes,
                        onKeyDown = onKeyDown,
                        onKeyUp = onKeyUp,
                        onOpenMenu = {
                            showKeyboard = false
                            showQuickMenu = true
                        },
                        startInset = leftInset,
                        edgeBitmap = session.ambientEdgeFrames.leftExtension,
                        edgeRevision = session.ambientEdgeFrames.revision,
                        ambientEdgeFramesFlow = ambientEdgeFramesFlow,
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
                        PixelPerfectLcdViewport(
                            session = session,
                            settings = settings,
                            gameFrameFlow = gameFrameFlow,
                            onShaderError = onShaderError,
                            modifier = Modifier.fillMaxSize()
                        )

                        androidx.compose.animation.AnimatedVisibility(
                            visible = session.isLaunching || session.launchError != null,
                            enter = fadeIn(tween(150)),
                            exit = fadeOut(tween(260)),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            GameLaunchOverlay(
                                game = session.game,
                                statusText = session.launchStatus,
                                errorText = session.launchError,
                                isLandscape = true,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        if (settings.showFpsCounter && !session.isLaunching) {
                            FpsTelemetryPill(
                                resolutionLabel = session.game.resolution.label,
                                inputVendorLabel = session.inputProfile.shortBadge,
                                fps = session.fps,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                            )
                        }
                    }

                    LandscapeRightControlPanel(
                        theme = resolvedTheme,
                        settings = settings,
                        pressedKeys = session.pressedKeyCodes,
                        onKeyDown = onKeyDown,
                        onKeyUp = onKeyUp,
                        onToggleKeyboard = {
                            if (!showKeyboard) showQuickMenu = false
                            showKeyboard = !showKeyboard
                        },
                        isKeyboardOpen = showKeyboard,
                        endInset = rightInset,
                        edgeBitmap = session.ambientEdgeFrames.rightExtension,
                        edgeRevision = session.ambientEdgeFrames.revision,
                        ambientEdgeFramesFlow = ambientEdgeFramesFlow,
                        onKeyboardButtonBoundsChanged = { keyboardAnchorRect = it },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            // 240x320 PORTRAIT LAYOUT: Full-Width Edge-to-Edge 3:4 Screen + Bottom Control Deck (with ⋮ between L and R)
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
                        PixelPerfectLcdViewport(
                            session = session,
                            settings = settings,
                            gameFrameFlow = gameFrameFlow,
                            onShaderError = onShaderError,
                            modifier = Modifier
                                .width(viewportWidth)
                                .height(viewportHeight)
                        )

                        androidx.compose.animation.AnimatedVisibility(
                            visible = session.isLaunching || session.launchError != null,
                            enter = fadeIn(tween(150)),
                            exit = fadeOut(tween(260)),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            GameLaunchOverlay(
                                game = session.game,
                                statusText = session.launchStatus,
                                errorText = session.launchError,
                                isLandscape = false,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        if (settings.showFpsCounter && !session.isLaunching) {
                            FpsTelemetryPill(
                                resolutionLabel = session.game.resolution.label,
                                inputVendorLabel = session.inputProfile.shortBadge,
                                fps = session.fps,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                            )
                        }
                    }

                    PortraitControlDeck(
                        theme = resolvedTheme,
                        settings = settings,
                        pressedKeys = session.pressedKeyCodes,
                        onKeyDown = onKeyDown,
                        onKeyUp = onKeyUp,
                        onOpenMenu = {
                            showKeyboard = false
                            showQuickMenu = true
                        },
                        onToggleKeyboard = {
                            if (!showKeyboard) showQuickMenu = false
                            showKeyboard = !showKeyboard
                        },
                        isKeyboardOpen = showKeyboard,
                        edgeBitmap = session.ambientEdgeFrames.bottomExtension,
                        edgeRevision = session.ambientEdgeFrames.revision,
                        ambientEdgeFramesFlow = ambientEdgeFramesFlow,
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
            pressedKeys = session.pressedKeyCodes,
            hapticEnabled = settings.hapticFeedback,
            onKeyDown = onKeyDown,
            onKeyUp = onKeyUp,
            onDismiss = { showKeyboard = false }
        )

        if (liquid) {
            LiquidGlassMorphingQuickMenuOverlay(
                visible = showQuickMenu,
                morphState = menuMorphState,
                isLandscape = isLandscapeGame,
                anchorRectInRoot = menuAnchorRect,
                rootBoundsInRoot = rootBounds,
                anchorIconTint = resolvedTheme.onButton,
                gameTitle = session.game.title,
                resolutionLabel = session.game.resolution.label,
                inputProfile = session.inputProfile,
                lastAutoSaveMs = session.lastAutoSaveMs,
                settings = settings,
                onToggleLiveAmbient = onToggleLiveAmbient,
                onToggleCrtScanlines = onToggleCrtScanlines,
                onSelectShaderPreset = onSelectShaderPreset,
                onToggleAudio = onToggleAudio,
                onToggleAutoSave = onToggleAutoSave,
                onSaveNow = {
                    onSaveNow()
                    showQuickMenu = false
                },
                onReset = {
                    onResetGame()
                    showQuickMenu = false
                },
                onExit = {
                    showQuickMenu = false
                    onExitGame()
                },
                onDismiss = { showQuickMenu = false }
            )
        } else if (showQuickMenu) {
            EmulatorQuickMenuDialog(
                gameTitle = session.game.title,
                resolutionLabel = session.game.resolution.label,
                inputProfile = session.inputProfile,
                lastAutoSaveMs = session.lastAutoSaveMs,
                settings = settings,
                onToggleLiveAmbient = onToggleLiveAmbient,
                onToggleCrtScanlines = onToggleCrtScanlines,
                onSelectShaderPreset = onSelectShaderPreset,
                onToggleAudio = onToggleAudio,
                onToggleAutoSave = onToggleAutoSave,
                onSaveNow = {
                    onSaveNow()
                    showQuickMenu = false
                },
                onReset = {
                    onResetGame()
                    showQuickMenu = false
                },
                onExit = {
                    showQuickMenu = false
                    onExitGame()
                },
                onDismiss = { showQuickMenu = false }
            )
        }
    }
}

@Composable
private fun PixelPerfectLcdViewport(
    session: ActiveSessionUiState,
    settings: EmulatorSettings,
    gameFrameFlow: StateFlow<GameFramePacket?>? = null,
    onShaderError: ((String?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    J2meGlViewport(
        frameBitmap = session.frameBitmap,
        frameTick = session.frameTick,
        srcWidth = session.game.resolution.width,
        srcHeight = session.game.resolution.height,
        shaderPreset = settings.shaderPreset,
        shaderIntensity = settings.shaderIntensity,
        customShaderSource = settings.customShaderSource,
        integerPixelScaling = settings.integerPixelScaling,
        gameFrameFlow = gameFrameFlow,
        onShaderError = onShaderError,
        modifier = modifier
    )
}

@Composable
private fun FpsTelemetryPill(
    resolutionLabel: String,
    inputVendorLabel: String,
    fps: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.56f),
        modifier = modifier
    ) {
        Text(
            text = "$resolutionLabel • $inputVendorLabel • $fps FPS",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF7BF1A8),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun EmulatorQuickMenuDialog(
    gameTitle: String,
    resolutionLabel: String,
    inputProfile: DetectedInputProfile,
    lastAutoSaveMs: Long?,
    settings: EmulatorSettings,
    onToggleLiveAmbient: (Boolean) -> Unit,
    onToggleCrtScanlines: (Boolean) -> Unit,
    onSelectShaderPreset: (ShaderPreset) -> Unit,
    onToggleAudio: (Boolean) -> Unit,
    onToggleAutoSave: (Boolean) -> Unit,
    onSaveNow: () -> Unit,
    onReset: () -> Unit,
    onExit: () -> Unit,
    onDismiss: () -> Unit
) {
    val saveStatusText = remember(lastAutoSaveMs, settings.autoSaveEnabled) {
        when {
            lastAutoSaveMs != null -> {
                val secs = ((System.currentTimeMillis() - lastAutoSaveMs) / 1000L).coerceAtLeast(0L)
                if (secs < 5L) "Auto-saved just now" else "Auto-saved ${secs}s ago"
            }
            settings.autoSaveEnabled -> "Auto-save active (RMS & exit)"
            else -> "Auto-save paused"
        }
    }

    val liquid = isLiquidGlassStyle()
    val isDark = LocalIsDarkTheme.current
    AdaptiveAppDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = gameTitle,
                    style = if (liquid) {
                        MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.25).sp
                        )
                    } else {
                        MaterialTheme.typography.headlineSmall
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$resolutionLabel • $saveStatusText",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (liquid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AdaptiveAppCard(
                    shape = RoundedCornerShape(18.dp),
                    isTinted = true,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_detected_input_profile")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Gamepad,
                            contentDescription = null,
                            tint = if (liquid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Synced Input: ${inputProfile.variantLabel}",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (liquid) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = inputProfile.detailSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (liquid) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (liquid) {
                    val dividerColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFC6C6CC)
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (isDark) Color(0xFF262933).copy(alpha = 0.62f) else Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            QuickMenuToggleRow(
                                icon = Icons.Rounded.ColorLens,
                                label = "Live Ambient Theme",
                                checked = settings.liveAmbientTheme,
                                onCheckedChange = onToggleLiveAmbient,
                                switchTestTag = "quick_switch_ambient",
                                liquid = true,
                                appleTintTop = Color(0xFFC86BF5),
                                appleTintBottom = Color(0xFF9A3CD4)
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 54.dp, end = 14.dp),
                                thickness = 0.65.dp,
                                color = dividerColor
                            )
                            QuickMenuToggleRow(
                                icon = Icons.Rounded.Save,
                                label = "Auto-Save Progress",
                                checked = settings.autoSaveEnabled,
                                onCheckedChange = onToggleAutoSave,
                                switchTestTag = "quick_switch_autosave",
                                liquid = true,
                                appleTintTop = Color(0xFF44DF6B),
                                appleTintBottom = Color(0xFF24B347)
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 54.dp, end = 14.dp),
                                thickness = 0.65.dp,
                                color = dividerColor
                            )
                            QuickMenuToggleRow(
                                icon = Icons.Rounded.Tv,
                                label = "Retro LCD Scanlines",
                                checked = settings.crtScanlines,
                                onCheckedChange = onToggleCrtScanlines,
                                switchTestTag = "quick_switch_scanlines",
                                liquid = true,
                                appleTintTop = Color(0xFF98989D),
                                appleTintBottom = Color(0xFF636366)
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 54.dp, end = 14.dp),
                                thickness = 0.65.dp,
                                color = dividerColor
                            )
                            QuickMenuToggleRow(
                                icon = if (settings.enableRetroAudio) {
                                    Icons.AutoMirrored.Rounded.VolumeUp
                                } else {
                                    Icons.AutoMirrored.Rounded.VolumeOff
                                },
                                label = "Retro Tone Audio",
                                checked = settings.enableRetroAudio,
                                onCheckedChange = onToggleAudio,
                                switchTestTag = "quick_switch_audio",
                                liquid = true,
                                appleTintTop = Color(0xFFFF5A52),
                                appleTintBottom = Color(0xFFD92B22)
                            )
                        }
                    }
                } else {
                    QuickMenuToggleRow(
                        icon = Icons.Rounded.AutoAwesome,
                        label = "Live Ambient Theme",
                        checked = settings.liveAmbientTheme,
                        onCheckedChange = onToggleLiveAmbient,
                        switchTestTag = "quick_switch_ambient"
                    )

                    QuickMenuToggleRow(
                        icon = Icons.Rounded.Save,
                        label = "Auto-Save Progress",
                        checked = settings.autoSaveEnabled,
                        onCheckedChange = onToggleAutoSave,
                        switchTestTag = "quick_switch_autosave"
                    )

                    QuickMenuToggleRow(
                        icon = Icons.Rounded.Tv,
                        label = "Retro LCD Scanlines",
                        checked = settings.crtScanlines,
                        onCheckedChange = onToggleCrtScanlines,
                        switchTestTag = "quick_switch_scanlines"
                    )

                    QuickMenuToggleRow(
                        icon = if (settings.enableRetroAudio) {
                            Icons.AutoMirrored.Rounded.VolumeUp
                        } else {
                            Icons.AutoMirrored.Rounded.VolumeOff
                        },
                        label = "Retro Tone Audio",
                        checked = settings.enableRetroAudio,
                        onCheckedChange = onToggleAudio,
                        switchTestTag = "quick_switch_audio"
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "GPU Shader (${settings.shaderPreset.label})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val availableShaders = remember(settings.customShaderSource) {
                        ShaderPreset.entries.filter { preset ->
                            preset != ShaderPreset.CUSTOM_GLSL || settings.customShaderSource.isNotBlank()
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        availableShaders.forEach { preset ->
                            val chipLabel = if (preset == ShaderPreset.CUSTOM_GLSL && settings.customShaderName.isNotBlank()) {
                                settings.customShaderName.substringBeforeLast('.')
                            } else {
                                preset.label
                            }
                            AdaptiveGlassFilterChip(
                                selected = settings.shaderPreset == preset,
                                onClick = { onSelectShaderPreset(preset) },
                                label = chipLabel,
                                modifier = Modifier.testTag("quick_shader_${preset.name.lowercase()}")
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AdaptiveAppButton(
                        onClick = onSaveNow,
                        variant = GlassButtonVariant.TONAL_GLASS,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_save_now")
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_save_now),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    AdaptiveAppButton(
                        onClick = onReset,
                        variant = GlassButtonVariant.TONAL_GLASS,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_reset_game")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_reset_game),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        confirmButton = {
            AdaptiveAppButton(
                onClick = onExit,
                variant = GlassButtonVariant.PRIMARY_TINTED,
                modifier = Modifier.testTag("quick_exit_game")
            ) {
                Icon(Icons.AutoMirrored.Rounded.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_exit_game))
            }
        },
        dismissButton = {
            AdaptiveAppButton(
                onClick = onDismiss,
                variant = GlassButtonVariant.SUBTLE_TEXT
            ) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
private fun QuickMenuToggleRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTestTag: String,
    liquid: Boolean = false,
    appleTintTop: Color = Color(0xFF2896FF),
    appleTintBottom: Color = Color(0xFF0066E6)
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(
                horizontal = if (liquid) 12.dp else 0.dp,
                vertical = if (liquid) 8.dp else 2.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (liquid) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Brush.verticalGradient(listOf(appleTintTop, appleTintBottom))),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(17.dp)
                )
            }
        } else {
            Surface(
                shape = CircleShape,
                color = if (checked) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (checked) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = if (liquid) FontWeight.Medium else MaterialTheme.typography.titleSmall.fontWeight
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        AdaptiveAppSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            testTag = switchTestTag
        )
    }
}
