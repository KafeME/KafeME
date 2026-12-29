package com.example.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

                // Render the GLSurfaceView viewport behind the control Row so the left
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

                    Spacer(modifier = Modifier.width(gameW))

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

        val activeEffectiveShader = remember(session.game.shaderPreset, settings.shaderPreset) {
            session.game.shaderPreset
                ?.let { runCatching { com.example.engine.shader.ShaderPreset.valueOf(it) }.getOrNull() }
                ?: settings.shaderPreset
        }
        val quickMenuSettings = remember(settings, activeEffectiveShader) {
            settings.copy(
                shaderPreset = activeEffectiveShader,
                crtScanlines = activeEffectiveShader == com.example.engine.shader.ShaderPreset.CRT_SCANLINES
            )
        }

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
                settings = quickMenuSettings,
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
                settings = quickMenuSettings,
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
    val effectivePreset = session.game.shaderPreset
        ?.let { runCatching { com.example.engine.shader.ShaderPreset.valueOf(it) }.getOrNull() }
        ?: settings.shaderPreset
    J2meGlViewport(
        frameBitmap = session.frameBitmap,
        frameTick = session.frameTick,
        srcWidth = session.game.resolution.width,
        srcHeight = session.game.resolution.height,
        shaderPreset = effectivePreset,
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

@Suppress("UNUSED_PARAMETER")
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
    var showShaders by remember { mutableStateOf(false) }

    val availableShaders = remember(settings.customShaderSource) {
        ShaderPreset.entries.filter { preset ->
            preset != ShaderPreset.CUSTOM_GLSL || settings.customShaderSource.isNotBlank()
        }
    }
    val shaderLabel: (ShaderPreset) -> String = { preset ->
        if (preset == ShaderPreset.CUSTOM_GLSL && settings.customShaderName.isNotBlank()) {
            settings.customShaderName.substringBeforeLast('.')
        } else {
            preset.label
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (showShaders) "Display Shader" else gameTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (showShaders) {
                    availableShaders.forEach { preset ->
                        val selected = preset == settings.shaderPreset
                        QuickMenuRow(
                            icon = if (selected) Icons.Rounded.Check else Icons.Rounded.AutoAwesome,
                            label = shaderLabel(preset),
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("quick_shader_${preset.name.lowercase()}"),
                            onClick = { onSelectShaderPreset(preset) }
                        )
                    }
                } else {
                    QuickMenuRow(
                        icon = Icons.Rounded.AutoAwesome,
                        label = "Shader: ${shaderLabel(settings.shaderPreset)}",
                        onClick = { showShaders = true }
                    )
                    QuickMenuRow(
                        icon = Icons.Rounded.Save,
                        label = "Save state",
                        modifier = Modifier.testTag("quick_save_now"),
                        onClick = onSaveNow
                    )
                    QuickMenuRow(
                        icon = Icons.Rounded.Refresh,
                        label = "Reset game",
                        modifier = Modifier.testTag("quick_reset_game"),
                        onClick = onReset
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    QuickMenuRow(
                        icon = Icons.AutoMirrored.Rounded.ExitToApp,
                        label = "Exit to library",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("quick_exit_game"),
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
private fun QuickMenuRow(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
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
