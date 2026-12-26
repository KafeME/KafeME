package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.EmulatorSettings
import com.example.engine.DetectedInputProfile
import com.example.engine.shader.ShaderPreset
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.liquidGlassSurface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private fun j2meShaderBadgeColors(preset: ShaderPreset): Pair<Color, Color> = when (preset) {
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
@Suppress("UNUSED_PARAMETER")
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

    var showShaders by remember(visible) { mutableStateOf(false) }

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

        // Responsive target card dimensions matching Symbian's compact 3-dot menu
        val targetW = if (isLandscape) {
            (containerW - 48.dp).coerceIn(280.dp, 404.dp)
        } else {
            (containerW - 36.dp).coerceIn(280.dp, 384.dp)
        }
        val targetH = if (showShaders) {
            if (isLandscape) (containerH - 28.dp).coerceIn(240.dp, 340.dp)
            else (containerH - 120.dp).coerceIn(360.dp, 500.dp)
        } else {
            if (isLandscape) (containerH - 48.dp).coerceIn(220.dp, 300.dp)
            else 316.dp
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
        val dividerColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFC6C6CC)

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

            // Fixed-size menu content so text never reflows during expansion/contraction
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
                                text = if (showShaders) "Choose J2ME upscale filter" else "J2ME · $resolutionLabel",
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
                                availableShaders.forEachIndexed { idx, preset ->
                                    val selected = preset == settings.shaderPreset
                                    val (topCol, botCol) = j2meShaderBadgeColors(preset)
                                    LiquidGlassQuickIconRow(
                                        icon = if (selected) Icons.Rounded.Check else Icons.Rounded.AutoAwesome,
                                        label = shaderLabel(preset),
                                        tintTop = topCol,
                                        tintBottom = botCol,
                                        textColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.testTag("quick_shader_${preset.name.lowercase()}"),
                                        onClick = { onSelectShaderPreset(preset) }
                                    )
                                    if (idx < availableShaders.lastIndex) {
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
                                LiquidGlassQuickIconRow(
                                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                    label = "Back",
                                    tintTop = Color(0xFF98989D),
                                    tintBottom = Color(0xFF636366),
                                    onClick = { showShaders = false }
                                )
                            } else {
                                LiquidGlassQuickIconRow(
                                    icon = Icons.Rounded.AutoAwesome,
                                    label = "Shader: ${shaderLabel(settings.shaderPreset)}",
                                    tintTop = Color(0xFFC86BF5),
                                    tintBottom = Color(0xFF9A3CD4),
                                    onClick = { showShaders = true }
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 42.dp),
                                    thickness = 0.65.dp,
                                    color = dividerColor
                                )
                                LiquidGlassQuickIconRow(
                                    icon = Icons.Rounded.Save,
                                    label = "Save state",
                                    tintTop = Color(0xFF44DF6B),
                                    tintBottom = Color(0xFF24B347),
                                    modifier = Modifier.testTag("quick_save_now"),
                                    onClick = onSaveNow
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 42.dp),
                                    thickness = 0.65.dp,
                                    color = dividerColor
                                )
                                LiquidGlassQuickIconRow(
                                    icon = Icons.Rounded.Refresh,
                                    label = "Reset game",
                                    tintTop = Color(0xFF40A0FF),
                                    tintBottom = Color(0xFF0A74FF),
                                    modifier = Modifier.testTag("quick_reset_game"),
                                    onClick = onReset
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 42.dp),
                                    thickness = 0.65.dp,
                                    color = dividerColor
                                )
                                LiquidGlassQuickIconRow(
                                    icon = Icons.AutoMirrored.Rounded.ExitToApp,
                                    label = "Exit to library",
                                    tintTop = Color(0xFFFF5A52),
                                    tintBottom = Color(0xFFD92B22),
                                    textColor = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.testTag("quick_exit_game"),
                                    onClick = onExit
                                )
                            }
                        }
                    }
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
private fun LiquidGlassQuickIconRow(
    icon: ImageVector,
    label: String,
    tintTop: Color,
    tintBottom: Color,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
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
