package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.EmulatorSettings
import com.example.engine.DetectedInputProfile
import com.example.engine.shader.ShaderPreset
import com.example.ui.theme.AdaptiveAppButton
import com.example.ui.theme.AdaptiveAppCard
import com.example.ui.theme.AdaptiveAppSwitch
import com.example.ui.theme.AdaptiveGlassFilterChip
import com.example.ui.theme.GlassButtonVariant
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.liquidGlassSurface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Synchronous spring state driving the two-phase Liquid Glass droplet morph from the circular
 * three-dot (⋮) button into the quick menu card and back:
 * - Opening: height stretches first into a glossy vertical pill, then width blooms horizontally.
 * - Closing: width contracts first back into that glossy vertical pill, then height shrinks back
 *   into the exact circular three-dot button bounds.
 */
@Stable
class LiquidGlassMenuMorphState(
    val heightProgress: Float,
    val widthProgress: Float,
    val posProgress: Float,
    val isMounted: Boolean
)

@Composable
fun rememberLiquidGlassMenuMorphState(visible: Boolean): LiquidGlassMenuMorphState {
    val heightProgress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (visible) {
            spring(dampingRatio = 0.72f, stiffness = 460f)
        } else {
            spring(dampingRatio = 0.80f, stiffness = 195f)
        },
        label = "lg_menu_morph_height"
    )
    val widthProgress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (visible) {
            spring(dampingRatio = 0.76f, stiffness = 195f)
        } else {
            spring(dampingRatio = 0.76f, stiffness = 490f)
        },
        label = "lg_menu_morph_width"
    )
    val posProgress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (visible) {
            spring(dampingRatio = 0.78f, stiffness = 310f)
        } else {
            spring(dampingRatio = 0.82f, stiffness = 290f)
        },
        label = "lg_menu_morph_pos"
    )

    val isMounted = visible ||
        heightProgress > 0.006f ||
        widthProgress > 0.006f ||
        posProgress > 0.006f

    return remember(heightProgress, widthProgress, posProgress, isMounted) {
        LiquidGlassMenuMorphState(
            heightProgress = heightProgress,
            widthProgress = widthProgress,
            posProgress = posProgress,
            isMounted = isMounted
        )
    }
}

/**
 * Shared-geometry Liquid Glass Quick Menu overlay for both Portrait and Landscape emulator views.
 * Morphs seamlessly out of and back into the exact three-dot (⋮) control button without window
 * spawn flicker or text reflow.
 */
@Composable
fun LiquidGlassMorphingQuickMenuOverlay(
    visible: Boolean,
    morphState: LiquidGlassMenuMorphState,
    isLandscape: Boolean,
    anchorRectInRoot: Rect?,
    rootBoundsInRoot: Rect?,
    anchorIconTint: Color,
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
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!morphState.isMounted) return

    val isDark = LocalIsDarkTheme.current
    val density = LocalDensity.current
    val hProg = morphState.heightProgress
    val wProg = morphState.widthProgress
    val pProg = morphState.posProgress

    val clampedH = hProg.coerceIn(0f, 1f)
    val clampedW = wProg.coerceIn(0f, 1f)

    // Peaks during the vertical capsule transition (both opening and closing) for glossy refraction
    val morphEnergy = (abs(clampedH - clampedW) * 1.75f + sin(clampedH * PI).toFloat() * 0.42f)
        .coerceIn(0f, 1f)
    val liveClarity = (0.24f + morphEnergy * 0.24f).coerceIn(0.20f, 0.50f)
    val contentAlpha = ((minOf(clampedW, clampedH) - 0.34f) / 0.52f).coerceIn(0f, 1f)
    val dotsAlpha = (1f - maxOf(clampedH, clampedW) * 3.1f).coerceIn(0f, 1f)
    val scrimAlpha = (if (isDark) 0.44f else 0.24f) * clampedH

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

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerW = maxWidth
        val containerH = maxHeight

        // Exact local anchor coordinates of the ⋮ button inside EmulatorScreen's root Box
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

        // Responsive target card dimensions for both Landscape and Portrait
        val targetW = if (isLandscape) {
            (containerW - 48.dp).coerceIn(280.dp, 424.dp)
        } else {
            (containerW - 32.dp).coerceIn(280.dp, 404.dp)
        }
        val targetH = if (isLandscape) {
            (containerH - 24.dp).coerceIn(240.dp, 352.dp)
        } else {
            (containerH - 96.dp).coerceIn(320.dp, 540.dp)
        }
        val targetCenterX = containerW / 2f
        val targetCenterY = containerH / 2f

        // Live animated droplet geometry (allows gentle elastic spring overshoot within screen bounds)
        val liveW = (anchorW + (targetW - anchorW) * wProg)
            .coerceIn(anchorW * 0.90f, (containerW - 12.dp).coerceAtLeast(anchorW))
        val liveH = (anchorH + (targetH - anchorH) * hProg)
            .coerceIn(anchorH * 0.90f, (containerH - 12.dp).coerceAtLeast(anchorH))
        val liveCenterX = anchorCenterX + (targetCenterX - anchorCenterX) * pProg
        val liveCenterY = anchorCenterY + (targetCenterY - anchorCenterY) * pProg

        val liveLeftPx = with(density) { (liveCenterX - liveW / 2f).toPx() }
        val liveTopPx = with(density) { (liveCenterY - liveH / 2f).toPx() }

        // Smooth pill-capsule corner radius during the vertical stretch, settling cleanly to 30.dp
        val startCorner = minOf(anchorW, anchorH) / 2f
        val capsuleBoost = (14f * morphEnergy).dp
        val liveCorner = (startCorner + (30.dp - startCorner) * clampedW + capsuleBoost)
            .coerceAtMost(minOf(liveW, liveH) / 2f)
        val liveShape = RoundedCornerShape(liveCorner)

        // Backdrop dimming scrim (tap outside to dismiss and play reverse morph)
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

        // Morphing Liquid Glass container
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
            // Subtle liquid caustic highlight that gleams across the vertical capsule mid-morph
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

            // Fixed-size menu content so text and switches never reflow during expansion/contraction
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
                    LiquidGlassQuickMenuCardContent(
                        gameTitle = gameTitle,
                        resolutionLabel = resolutionLabel,
                        saveStatusText = saveStatusText,
                        inputProfile = inputProfile,
                        settings = settings,
                        isDark = isDark,
                        onToggleLiveAmbient = onToggleLiveAmbient,
                        onToggleCrtScanlines = onToggleCrtScanlines,
                        onSelectShaderPreset = onSelectShaderPreset,
                        onToggleAudio = onToggleAudio,
                        onToggleAutoSave = onToggleAutoSave,
                        onSaveNow = onSaveNow,
                        onReset = onReset,
                        onExit = onExit,
                        onDismiss = onDismiss
                    )
                }
            }

            // Three-dot icon crossfades out on detach and back in right as droplet returns to socket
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
private fun LiquidGlassQuickMenuCardContent(
    gameTitle: String,
    resolutionLabel: String,
    saveStatusText: String,
    inputProfile: DetectedInputProfile,
    settings: EmulatorSettings,
    isDark: Boolean,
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
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFC6C6CC)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 22.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Pinned Header
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = gameTitle,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.25).sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$resolutionLabel • $saveStatusText",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Scrollable Body (fits comfortably in both compact Landscape and tall Portrait)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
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
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Synced Input: ${inputProfile.variantLabel}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = inputProfile.detailSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Toggle rows synced 1:1 with Settings icons & colors, placed directly on the glass surface
            Column(modifier = Modifier.fillMaxWidth()) {
                LiquidQuickToggleRow(
                    icon = Icons.Rounded.ColorLens,
                    label = "Live Ambient Theme",
                    checked = settings.liveAmbientTheme,
                    onCheckedChange = onToggleLiveAmbient,
                    switchTestTag = "quick_switch_ambient",
                    appleTintTop = Color(0xFFC86BF5),
                    appleTintBottom = Color(0xFF9A3CD4)
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 42.dp),
                    thickness = 0.65.dp,
                    color = dividerColor
                )
                LiquidQuickToggleRow(
                    icon = Icons.Rounded.Save,
                    label = "Auto-Save Progress",
                    checked = settings.autoSaveEnabled,
                    onCheckedChange = onToggleAutoSave,
                    switchTestTag = "quick_switch_autosave",
                    appleTintTop = Color(0xFF44DF6B),
                    appleTintBottom = Color(0xFF24B347)
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 42.dp),
                    thickness = 0.65.dp,
                    color = dividerColor
                )
                LiquidQuickToggleRow(
                    icon = Icons.Rounded.Tv,
                    label = "Retro LCD Scanlines",
                    checked = settings.crtScanlines,
                    onCheckedChange = onToggleCrtScanlines,
                    switchTestTag = "quick_switch_scanlines",
                    appleTintTop = Color(0xFF98989D),
                    appleTintBottom = Color(0xFF636366)
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 42.dp),
                    thickness = 0.65.dp,
                    color = dividerColor
                )
                LiquidQuickToggleRow(
                    icon = if (settings.enableRetroAudio) {
                        Icons.AutoMirrored.Rounded.VolumeUp
                    } else {
                        Icons.AutoMirrored.Rounded.VolumeOff
                    },
                    label = "Retro Tone Audio",
                    checked = settings.enableRetroAudio,
                    onCheckedChange = onToggleAudio,
                    switchTestTag = "quick_switch_audio",
                    appleTintTop = Color(0xFFFF5A52),
                    appleTintBottom = Color(0xFFD92B22)
                )
            }

            // GPU Shader horizontal strip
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

            Spacer(modifier = Modifier.height(2.dp))

            // Quick Actions: Save Now / Reset MIDlet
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

        // Pinned Footer: Close & Save & Exit
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AdaptiveAppButton(
                onClick = onDismiss,
                variant = GlassButtonVariant.SUBTLE_TEXT
            ) {
                Text(stringResource(R.string.action_close))
            }
            AdaptiveAppButton(
                onClick = onExit,
                variant = GlassButtonVariant.PRIMARY_TINTED,
                modifier = Modifier.testTag("quick_exit_game")
            ) {
                Icon(Icons.AutoMirrored.Rounded.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_exit_game))
            }
        }
    }
}

@Composable
private fun LiquidQuickToggleRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTestTag: String,
    appleTintTop: Color,
    appleTintBottom: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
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
