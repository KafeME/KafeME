package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.model.ControlPalettePreset
import com.example.data.model.EmulatorSettings
import com.example.engine.AmbientPalette

enum class AmbientEdgeDirection {
    /** Portrait control deck: touches the bottom of the game screen; light bleeds downward. */
    TOP_SEAM,
    /** Landscape left panel: touches the left edge of the game screen; light bleeds leftward. */
    RIGHT_SEAM,
    /** Landscape right panel: touches the right edge of the game screen; light bleeds rightward. */
    LEFT_SEAM
}

/**
 * Material 3 Expressive semantic color set for the virtual J2ME gamepad deck.
 * Harmonizes with the active MaterialTheme.colorScheme and smoothly tints with
 * Live Ambient Theme colors from the running game framebuffer.
 */
data class ResolvedControlTheme(
    val deckTop: Color,
    val deckBottom: Color,
    val ambientBloom: Color,
    val padHousing: Color,
    val padHub: Color,
    val buttonSurface: Color,
    val buttonPressed: Color,
    val onButton: Color,
    val onButtonPressed: Color,
    val primaryActionSurface: Color,
    val onPrimaryAction: Color,
    val secondaryActionSurface: Color,
    val onSecondaryAction: Color,
    val outline: Color,
    val accent: Color
)

@Composable
fun rememberResolvedControlTheme(
    settings: EmulatorSettings,
    ambientPalette: AmbientPalette
): ResolvedControlTheme {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.5f

    val base = when (settings.controlPreset) {
        ControlPalettePreset.MATERIAL_TONAL -> ResolvedControlTheme(
            deckTop = cs.surfaceContainerLowest,
            deckBottom = cs.surfaceContainerLow,
            ambientBloom = cs.primary,
            padHousing = cs.surfaceContainer,
            padHub = cs.surfaceContainerLow,
            buttonSurface = cs.surfaceContainerHigh,
            buttonPressed = cs.primary,
            onButton = cs.onSurface,
            onButtonPressed = cs.onPrimary,
            primaryActionSurface = cs.primaryContainer,
            onPrimaryAction = cs.onPrimaryContainer,
            secondaryActionSurface = cs.secondaryContainer,
            onSecondaryAction = cs.onSecondaryContainer,
            outline = cs.outlineVariant.copy(alpha = if (isDark) 0.55f else 0.72f),
            accent = cs.primary
        )

        ControlPalettePreset.INDIGO_SURFACE -> if (isDark) {
            ResolvedControlTheme(
                deckTop = Color(0xFF131522),
                deckBottom = Color(0xFF1A1D2E),
                ambientBloom = Color(0xFF8FA8FF),
                padHousing = Color(0xFF1F2336),
                padHub = Color(0xFF171A29),
                buttonSurface = Color(0xFF282D45),
                buttonPressed = Color(0xFF8FA8FF),
                onButton = Color(0xFFE6E9F8),
                onButtonPressed = Color(0xFF101936),
                primaryActionSurface = Color(0xFF334273),
                onPrimaryAction = Color(0xFFDEE6FF),
                secondaryActionSurface = Color(0xFF2B304A),
                onSecondaryAction = Color(0xFFDCE1F5),
                outline = Color(0xFF454B6B).copy(alpha = 0.65f),
                accent = Color(0xFF8FA8FF)
            )
        } else {
            ResolvedControlTheme(
                deckTop = Color(0xFFF3F5FC),
                deckBottom = Color(0xFFE9EDF9),
                ambientBloom = Color(0xFF455BB8),
                padHousing = Color(0xFFE1E6F5),
                padHub = Color(0xFFECF0FA),
                buttonSurface = Color(0xFFD5DCF0),
                buttonPressed = Color(0xFF455BB8),
                onButton = Color(0xFF191E33),
                onButtonPressed = Color(0xFFFFFFFF),
                primaryActionSurface = Color(0xFFD6E0FF),
                onPrimaryAction = Color(0xFF16275E),
                secondaryActionSurface = Color(0xFFDFE4F5),
                onSecondaryAction = Color(0xFF1E243B),
                outline = Color(0xFFBAC2DA),
                accent = Color(0xFF455BB8)
            )
        }

        ControlPalettePreset.TEAL_SURFACE -> if (isDark) {
            ResolvedControlTheme(
                deckTop = Color(0xFF10191B),
                deckBottom = Color(0xFF162225),
                ambientBloom = Color(0xFF66D9CE),
                padHousing = Color(0xFF1B292D),
                padHub = Color(0xFF131E21),
                buttonSurface = Color(0xFF23353A),
                buttonPressed = Color(0xFF66D9CE),
                onButton = Color(0xFFE2F1F0),
                onButtonPressed = Color(0xFF072B28),
                primaryActionSurface = Color(0xFF1F4D49),
                onPrimaryAction = Color(0xFFCFF7F2),
                secondaryActionSurface = Color(0xFF25383D),
                onSecondaryAction = Color(0xFFD8EBE9),
                outline = Color(0xFF3D565C).copy(alpha = 0.65f),
                accent = Color(0xFF66D9CE)
            )
        } else {
            ResolvedControlTheme(
                deckTop = Color(0xFFF1F8F7),
                deckBottom = Color(0xFFE5F2F0),
                ambientBloom = Color(0xFF1F7A72),
                padHousing = Color(0xFFDCECE9),
                padHub = Color(0xFFEAF4F2),
                buttonSurface = Color(0xFFCEE3DF),
                buttonPressed = Color(0xFF1F7A72),
                onButton = Color(0xFF122624),
                onButtonPressed = Color(0xFFFFFFFF),
                primaryActionSurface = Color(0xFFC1ECE6),
                onPrimaryAction = Color(0xFF0A3834),
                secondaryActionSurface = Color(0xFFD5E6E3),
                onSecondaryAction = Color(0xFF162B29),
                outline = Color(0xFFB0CCC7),
                accent = Color(0xFF1F7A72)
            )
        }

        ControlPalettePreset.MONOCHROME -> if (isDark) {
            ResolvedControlTheme(
                deckTop = Color(0xFF121214),
                deckBottom = Color(0xFF18181B),
                ambientBloom = Color(0xFFD4D4DC),
                padHousing = Color(0xFF1F1F24),
                padHub = Color(0xFF16161A),
                buttonSurface = Color(0xFF2A2A30),
                buttonPressed = Color(0xFFE6E6EE),
                onButton = Color(0xFFF0F0F5),
                onButtonPressed = Color(0xFF141418),
                primaryActionSurface = Color(0xFF3A3A44),
                onPrimaryAction = Color(0xFFF5F5FA),
                secondaryActionSurface = Color(0xFF2B2B32),
                onSecondaryAction = Color(0xFFE8E8F0),
                outline = Color(0xFF474752).copy(alpha = 0.6f),
                accent = Color(0xFFD8D8E2)
            )
        } else {
            ResolvedControlTheme(
                deckTop = Color(0xFFF6F6F8),
                deckBottom = Color(0xFFECECF0),
                ambientBloom = Color(0xFF42424A),
                padHousing = Color(0xFFE4E4EA),
                padHub = Color(0xFFF0F0F4),
                buttonSurface = Color(0xFFD8D8E0),
                buttonPressed = Color(0xFF2C2C33),
                onButton = Color(0xFF19191E),
                onButtonPressed = Color(0xFFFFFFFF),
                primaryActionSurface = Color(0xFFCBCBD6),
                onPrimaryAction = Color(0xFF141418),
                secondaryActionSurface = Color(0xFFDDDDE4),
                onSecondaryAction = Color(0xFF1D1D22),
                outline = Color(0xFFBDBDC7),
                accent = Color(0xFF3E3E48)
            )
        }
    }

    // When Live Ambient Theme is off, apply the user's chosen Controls Background Colour (default pure black)
    // and derive harmonious, high-contrast 3D button surfaces for both dark and light backgrounds.
    val customBg = Color(settings.controlBackgroundColorArgb or 0xFF000000.toInt())
    val customBgLum = customBg.luminance()
    val customBgIsLight = customBgLum >= 0.45f

    val staticTheme = if (!settings.liveAmbientTheme) {
        if (customBgIsLight) {
            val housing = lerp(customBg, Color.Black, 0.11f)
            val hub = lerp(customBg, Color.Black, 0.17f)
            val btnFace = if (customBgLum > 0.88f) {
                Color(0xFFE7E9F0)
            } else {
                lerp(customBg, Color.White, 0.34f)
            }
            val outlineColor = lerp(customBg, Color.Black, 0.34f).copy(alpha = 0.72f)
            base.copy(
                deckTop = customBg,
                deckBottom = customBg,
                ambientBloom = customBg,
                padHousing = housing,
                padHub = hub,
                buttonSurface = btnFace,
                buttonPressed = lerp(btnFace, Color.Black, 0.18f),
                onButton = Color(0xFF151720),
                onButtonPressed = Color(0xFF0E1016),
                primaryActionSurface = btnFace,
                onPrimaryAction = Color(0xFF151720),
                secondaryActionSurface = btnFace,
                onSecondaryAction = Color(0xFF151720),
                outline = outlineColor,
                accent = cs.primary
            )
        } else {
            val housing = lerp(Color(0xFF161820), customBg, 0.30f)
            val hub = lerp(Color(0xFF0D0F14), customBg, 0.45f)
            val btnFace = lerp(Color(0xFF242732), customBg, 0.25f)
            val outlineColor = lerp(Color(0xFF565B6E), Color.White, 0.10f).copy(alpha = 0.62f)
            base.copy(
                deckTop = customBg,
                deckBottom = customBg,
                ambientBloom = customBg,
                padHousing = housing,
                padHub = hub,
                buttonSurface = btnFace,
                buttonPressed = lerp(btnFace, Color.White, 0.14f),
                onButton = Color(0xFFF2F4F8),
                onButtonPressed = Color(0xFFFFFFFF),
                primaryActionSurface = btnFace,
                onPrimaryAction = Color(0xFFF2F4F8),
                secondaryActionSurface = btnFace,
                onSecondaryAction = Color(0xFFF2F4F8),
                outline = outlineColor,
                accent = cs.primary
            )
        }
    } else {
        base
    }

    // Subtle Material You-style tonal tinting from the running game's framebuffer when Live Ambient is active
    val intensity = if (settings.liveAmbientTheme) settings.ambientIntensity.coerceIn(0f, 1f) else 0f
    val deckBlend = intensity * (if (isDark) 0.42f else 0.24f)
    val housingBlend = intensity * (if (isDark) 0.30f else 0.18f)
    val buttonBlend = intensity * (if (isDark) 0.26f else 0.16f)
    val primaryBlend = intensity * (if (isDark) 0.45f else 0.28f)

    val targetTop = if (settings.liveAmbientTheme) {
        lerp(base.deckTop, ambientPalette.topColor, deckBlend)
    } else staticTheme.deckTop

    val targetBottom = if (settings.liveAmbientTheme) {
        lerp(base.deckBottom, ambientPalette.bottomColor, deckBlend)
    } else staticTheme.deckBottom

    val targetBloom = if (settings.liveAmbientTheme) {
        lerp(base.ambientBloom, ambientPalette.dockHighlight, intensity * 0.85f)
    } else staticTheme.ambientBloom

    val targetHousing = if (settings.liveAmbientTheme) {
        lerp(base.padHousing, ambientPalette.bottomColor, housingBlend)
    } else staticTheme.padHousing

    val targetButton = if (settings.liveAmbientTheme) {
        lerp(base.buttonSurface, ambientPalette.topColor, buttonBlend)
    } else staticTheme.buttonSurface

    val targetPrimaryAction = if (settings.liveAmbientTheme) {
        lerp(base.primaryActionSurface, ambientPalette.dockHighlight, primaryBlend)
    } else staticTheme.primaryActionSurface

    val targetSecondaryAction = if (settings.liveAmbientTheme) {
        lerp(base.secondaryActionSurface, ambientPalette.bottomColor, buttonBlend)
    } else staticTheme.secondaryActionSurface

    val targetAccent = if (settings.liveAmbientTheme) {
        lerp(base.accent, ambientPalette.dockHighlight, intensity * 0.72f)
    } else staticTheme.accent

    val animTop by animateColorAsState(targetTop, tween(420), label = "m3_deck_top")
    val animBottom by animateColorAsState(targetBottom, tween(420), label = "m3_deck_bottom")
    val animBloom by animateColorAsState(targetBloom, tween(420), label = "m3_deck_bloom")
    val animHousing by animateColorAsState(targetHousing, tween(420), label = "m3_pad_housing")
    val animButton by animateColorAsState(targetButton, tween(420), label = "m3_btn_surface")
    val animPrimaryAction by animateColorAsState(targetPrimaryAction, tween(420), label = "m3_primary_action")
    val animSecondaryAction by animateColorAsState(targetSecondaryAction, tween(420), label = "m3_secondary_action")
    val animAccent by animateColorAsState(targetAccent, tween(420), label = "m3_accent")

    return staticTheme.copy(
        deckTop = animTop,
        deckBottom = animBottom,
        ambientBloom = animBloom,
        padHousing = animHousing,
        buttonSurface = animButton,
        primaryActionSurface = animPrimaryAction,
        secondaryActionSurface = animSecondaryAction,
        accent = animAccent
    )
}

/**
 * YouTube-style Ambient Mode backdrop for the virtual control deck:
 * - When Live Ambient is ON: extends the blurred, mirrored edge of the running game framebuffer
 *   outward from the seam (downward in Portrait, leftward/rightward in Landscape) over a pure
 *   OLED black base with heavy optical blur and smooth exponential cinema falloff into black.
 * - When Live Ambient is OFF: renders the user's chosen Controls Background Colour (default black).
 */
@Composable
fun AmbientControlBackdrop(
    theme: ResolvedControlTheme,
    isLiveAmbient: Boolean,
    modifier: Modifier = Modifier,
    edgeBitmap: Bitmap? = null,
    edgeRevision: Long = 0L,
    edgeDirection: AmbientEdgeDirection = AmbientEdgeDirection.TOP_SEAM,
    ambientIntensity: Float = EmulatorSettings.DEFAULT_AMBIENT_INTENSITY,
    ambientBlur: Float = EmulatorSettings.DEFAULT_AMBIENT_BLUR,
    content: @Composable BoxScope.() -> Unit
) {
    val glowAlpha = ambientIntensity.coerceIn(0f, 1.0f)
    val clampedBlur = ambientBlur.coerceIn(0f, 1.0f)
    val gpuBlurRadius = (clampedBlur * 52f).dp

    Box(
        modifier = modifier
            .clipToBounds()
            .then(if (isLiveAmbient) Modifier.background(Color.Black) else Modifier)
    ) {
        if (isLiveAmbient) {
            if (glowAlpha > 0.005f) {
                // Layer 1: Extended mirrored game edge; at Light blur = 0% skips GPU blur so
                // game shapes remain recognizable, and scales smoothly up to 52.dp optical diffusion
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (clampedBlur > 0.01f) {
                                Modifier.blur(
                                    radius = gpuBlurRadius,
                                    edgeTreatment = BlurredEdgeTreatment.Unbounded
                                )
                            } else {
                                Modifier
                            }
                        )
                        .alpha(glowAlpha)
                ) {
                    if (edgeBitmap != null && edgeRevision >= 0L) {
                        val img = edgeBitmap.asImageBitmap()
                        drawImage(
                            image = img,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(edgeBitmap.width, edgeBitmap.height),
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(
                                size.width.toInt().coerceAtLeast(1),
                                size.height.toInt().coerceAtLeast(1)
                            ),
                            filterQuality = if (clampedBlur <= 0.01f) FilterQuality.Medium else FilterQuality.High
                        )
                    } else {
                        val previewColors = listOf(theme.ambientBloom, theme.deckTop, theme.accent)
                        val previewBrush = when (edgeDirection) {
                            AmbientEdgeDirection.TOP_SEAM -> Brush.horizontalGradient(colors = previewColors)
                            AmbientEdgeDirection.RIGHT_SEAM, AmbientEdgeDirection.LEFT_SEAM ->
                                Brush.verticalGradient(colors = previewColors)
                        }
                        drawRect(brush = previewBrush)
                    }
                }
            }

            // Layer 2: YouTube-style smooth exponential cinema falloff melting into pure OLED black
            Canvas(modifier = Modifier.fillMaxSize()) {
                val falloffBrush = when (edgeDirection) {
                    AmbientEdgeDirection.TOP_SEAM -> Brush.verticalGradient(
                        0.00f to Color.Black.copy(alpha = 0.08f),
                        0.18f to Color.Black.copy(alpha = 0.24f),
                        0.44f to Color.Black.copy(alpha = 0.58f),
                        0.74f to Color.Black.copy(alpha = 0.86f),
                        1.00f to Color.Black.copy(alpha = 0.98f),
                        startY = 0f,
                        endY = size.height
                    )

                    AmbientEdgeDirection.RIGHT_SEAM -> Brush.horizontalGradient(
                        0.00f to Color.Black.copy(alpha = 0.98f),
                        0.26f to Color.Black.copy(alpha = 0.86f),
                        0.56f to Color.Black.copy(alpha = 0.58f),
                        0.82f to Color.Black.copy(alpha = 0.24f),
                        1.00f to Color.Black.copy(alpha = 0.08f),
                        startX = 0f,
                        endX = size.width
                    )

                    AmbientEdgeDirection.LEFT_SEAM -> Brush.horizontalGradient(
                        0.00f to Color.Black.copy(alpha = 0.08f),
                        0.18f to Color.Black.copy(alpha = 0.24f),
                        0.44f to Color.Black.copy(alpha = 0.58f),
                        0.74f to Color.Black.copy(alpha = 0.86f),
                        1.00f to Color.Black.copy(alpha = 0.98f),
                        startX = 0f,
                        endX = size.width
                    )
                }
                drawRect(brush = falloffBrush)

                // Soft perpendicular atmospheric edge vignette so light feels organic across the deck
                val sideVignette = when (edgeDirection) {
                    AmbientEdgeDirection.TOP_SEAM -> Brush.horizontalGradient(
                        0.00f to Color.Black.copy(alpha = 0.18f),
                        0.14f to Color.Transparent,
                        0.86f to Color.Transparent,
                        1.00f to Color.Black.copy(alpha = 0.18f)
                    )

                    AmbientEdgeDirection.RIGHT_SEAM, AmbientEdgeDirection.LEFT_SEAM -> Brush.verticalGradient(
                        0.00f to Color.Black.copy(alpha = 0.18f),
                        0.14f to Color.Transparent,
                        0.86f to Color.Transparent,
                        1.00f to Color.Black.copy(alpha = 0.18f)
                    )
                }
                drawRect(brush = sideVignette)
            }
        } else {
            // Static Controls Background Colour (default pure Black)
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(theme.deckTop, theme.deckBottom)
                    )
                )

                // Subtle hairline divider along the seam separating game screen from static deck
                val dividerColor = theme.outline.copy(alpha = 0.30f)
                when (edgeDirection) {
                    AmbientEdgeDirection.TOP_SEAM -> drawLine(
                        color = dividerColor,
                        start = Offset(0f, 0.5.dp.toPx()),
                        end = Offset(size.width, 0.5.dp.toPx()),
                        strokeWidth = 1.dp.toPx()
                    )

                    AmbientEdgeDirection.RIGHT_SEAM -> drawLine(
                        color = dividerColor,
                        start = Offset(size.width - 0.5.dp.toPx(), 0f),
                        end = Offset(size.width - 0.5.dp.toPx(), size.height),
                        strokeWidth = 1.dp.toPx()
                    )

                    AmbientEdgeDirection.LEFT_SEAM -> drawLine(
                        color = dividerColor,
                        start = Offset(0.5.dp.toPx(), 0f),
                        end = Offset(0.5.dp.toPx(), size.height),
                        strokeWidth = 1.dp.toPx()
                    )
                }
            }
        }
        content()
    }
}
