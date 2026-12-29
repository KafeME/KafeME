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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ControlPalettePreset
import com.example.data.model.EmulatorSettings
import com.example.engine.AmbientEdgeFrames
import com.example.engine.AmbientPalette
import kotlinx.coroutines.flow.StateFlow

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
 * Stays cleanly synced with the user's chosen Base Control Deck Style (Tonal / Indigo / Teal / Mono)
 * in both Live Ambient Mode and Static Custom Background Mode.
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
    val appIsDark = cs.surface.luminance() < 0.5f

    val customBg = Color(settings.controlBackgroundColorArgb or 0xFF000000.toInt())
    val customBgLum = customBg.luminance()
    // Live Ambient renders over pure OLED black, so dark controls always maximize contrast;
    // when Live Ambient is off, adapt light/dark polarity to the chosen custom background colour.
    val useDarkControls = if (settings.liveAmbientTheme) true else (customBgLum < 0.45f)

    val base = when (settings.controlPreset) {
        ControlPalettePreset.MATERIAL_TONAL -> if (useDarkControls) {
            if (appIsDark) {
                val housing = lerp(cs.surfaceContainer, cs.primaryContainer, 0.24f)
                val btnFace = lerp(cs.surfaceContainerHigh, cs.primaryContainer, 0.34f)
                val secAction = lerp(cs.surfaceContainerHigh, cs.secondaryContainer, 0.38f)
                val priAction = lerp(cs.primaryContainer, cs.primary, 0.20f)
                ResolvedControlTheme(
                    deckTop = cs.surfaceContainerLowest,
                    deckBottom = cs.surfaceContainerLow,
                    ambientBloom = cs.primary,
                    padHousing = housing,
                    padHub = lerp(cs.surfaceContainerLowest, cs.primary, 0.08f),
                    buttonSurface = btnFace,
                    buttonPressed = cs.primary,
                    onButton = cs.onSurface,
                    onButtonPressed = cs.onPrimary,
                    primaryActionSurface = priAction,
                    onPrimaryAction = cs.onPrimaryContainer,
                    secondaryActionSurface = secAction,
                    onSecondaryAction = cs.onSurface,
                    outline = lerp(cs.outline, cs.primary, 0.38f).copy(alpha = 0.72f),
                    accent = cs.primary
                )
            } else {
                // App is in Light theme, but controls sit on a dark/OLED deck: derive dark tonal surfaces from primary
                val tonalSeed = cs.primary
                val housing = lerp(Color(0xFF171922), tonalSeed, 0.22f)
                val btnFace = lerp(Color(0xFF252836), tonalSeed, 0.30f)
                val secAction = lerp(Color(0xFF282C3B), tonalSeed, 0.34f)
                val priAction = lerp(Color(0xFF333B54), tonalSeed, 0.46f)
                ResolvedControlTheme(
                    deckTop = Color(0xFF0F1118),
                    deckBottom = Color(0xFF161924),
                    ambientBloom = tonalSeed,
                    padHousing = housing,
                    padHub = lerp(Color(0xFF101219), tonalSeed, 0.14f),
                    buttonSurface = btnFace,
                    buttonPressed = lerp(tonalSeed, Color.White, 0.25f),
                    onButton = Color(0xFFF0F2FA),
                    onButtonPressed = Color(0xFF10131C),
                    primaryActionSurface = priAction,
                    onPrimaryAction = Color(0xFFFFFFFF),
                    secondaryActionSurface = secAction,
                    onSecondaryAction = Color(0xFFF0F2FA),
                    outline = lerp(Color(0xFF6B728A), tonalSeed, 0.45f).copy(alpha = 0.74f),
                    accent = lerp(tonalSeed, Color.White, 0.22f)
                )
            }
        } else {
            val tonalSeed = cs.primary
            val housing = lerp(Color(0xFFE4E6EE), tonalSeed, 0.14f)
            val btnFace = lerp(Color(0xFFD5D8E4), tonalSeed, 0.22f)
            val secAction = lerp(Color(0xFFD0D4E2), tonalSeed, 0.25f)
            val priAction = lerp(Color(0xFFBEC6DF), tonalSeed, 0.38f)
            ResolvedControlTheme(
                deckTop = Color(0xFFF5F6FA),
                deckBottom = Color(0xFFECEEF5),
                ambientBloom = tonalSeed,
                padHousing = housing,
                padHub = lerp(Color(0xFFEEEFF5), tonalSeed, 0.08f),
                buttonSurface = btnFace,
                buttonPressed = tonalSeed,
                onButton = Color(0xFF161924),
                onButtonPressed = Color(0xFFFFFFFF),
                primaryActionSurface = priAction,
                onPrimaryAction = Color(0xFF101526),
                secondaryActionSurface = secAction,
                onSecondaryAction = Color(0xFF161924),
                outline = lerp(Color(0xFF8B92A6), tonalSeed, 0.35f).copy(alpha = 0.76f),
                accent = tonalSeed
            )
        }

        ControlPalettePreset.INDIGO_SURFACE -> if (useDarkControls) {
            ResolvedControlTheme(
                deckTop = Color(0xFF111528),
                deckBottom = Color(0xFF181E38),
                ambientBloom = Color(0xFF88A2FF),
                padHousing = Color(0xFF1D254A),
                padHub = Color(0xFF121731),
                buttonSurface = Color(0xFF2D3970),
                buttonPressed = Color(0xFF7D97FF),
                onButton = Color(0xFFEDF0FF),
                onButtonPressed = Color(0xFF0E1638),
                primaryActionSurface = Color(0xFF4254A6),
                onPrimaryAction = Color(0xFFFFFFFF),
                secondaryActionSurface = Color(0xFF313E7A),
                onSecondaryAction = Color(0xFFEDF0FF),
                outline = Color(0xFF7A92F5).copy(alpha = 0.72f),
                accent = Color(0xFF8FA8FF)
            )
        } else {
            ResolvedControlTheme(
                deckTop = Color(0xFFF2F5FD),
                deckBottom = Color(0xFFE7ECFA),
                ambientBloom = Color(0xFF455BB8),
                padHousing = Color(0xFFD4DCF7),
                padHub = Color(0xFFE5EAFC),
                buttonSurface = Color(0xFFC0CDFA),
                buttonPressed = Color(0xFF455BB8),
                onButton = Color(0xFF141C3D),
                onButtonPressed = Color(0xFFFFFFFF),
                primaryActionSurface = Color(0xFF9EB1F5),
                onPrimaryAction = Color(0xFF0E1638),
                secondaryActionSurface = Color(0xFFBAC7F7),
                onSecondaryAction = Color(0xFF141C3D),
                outline = Color(0xFF687ED4).copy(alpha = 0.76f),
                accent = Color(0xFF455BB8)
            )
        }

        ControlPalettePreset.TEAL_SURFACE -> if (useDarkControls) {
            ResolvedControlTheme(
                deckTop = Color(0xFF0D1B1E),
                deckBottom = Color(0xFF13262A),
                ambientBloom = Color(0xFF5CE0D4),
                padHousing = Color(0xFF133238),
                padHub = Color(0xFF0B2024),
                buttonSurface = Color(0xFF1E4E56),
                buttonPressed = Color(0xFF5CE0D4),
                onButton = Color(0xFFE5FAF8),
                onButtonPressed = Color(0xFF062926),
                primaryActionSurface = Color(0xFF286F76),
                onPrimaryAction = Color(0xFFFFFFFF),
                secondaryActionSurface = Color(0xFF21555E),
                onSecondaryAction = Color(0xFFE5FAF8),
                outline = Color(0xFF5DD4C8).copy(alpha = 0.72f),
                accent = Color(0xFF66D9CE)
            )
        } else {
            ResolvedControlTheme(
                deckTop = Color(0xFFF0F9F8),
                deckBottom = Color(0xFFE2F2F0),
                ambientBloom = Color(0xFF1B7A72),
                padHousing = Color(0xFFCBEBE7),
                padHub = Color(0xFFDEF4F1),
                buttonSurface = Color(0xFFB1E0DA),
                buttonPressed = Color(0xFF1B7A72),
                onButton = Color(0xFF0B2A27),
                onButtonPressed = Color(0xFFFFFFFF),
                primaryActionSurface = Color(0xFF8BD0C7),
                onPrimaryAction = Color(0xFF07211E),
                secondaryActionSurface = Color(0xFFA8DBD4),
                onSecondaryAction = Color(0xFF0B2A27),
                outline = Color(0xFF43A69B).copy(alpha = 0.76f),
                accent = Color(0xFF1B7A72)
            )
        }

        ControlPalettePreset.MONOCHROME -> if (useDarkControls) {
            ResolvedControlTheme(
                deckTop = Color(0xFF101012),
                deckBottom = Color(0xFF16161A),
                ambientBloom = Color(0xFFD4D4DC),
                padHousing = Color(0xFF1A1A1E),
                padHub = Color(0xFF101013),
                buttonSurface = Color(0xFF2C2C32),
                buttonPressed = Color(0xFFEAEAF0),
                onButton = Color(0xFFF5F5F8),
                onButtonPressed = Color(0xFF121216),
                primaryActionSurface = Color(0xFF3E3E46),
                onPrimaryAction = Color(0xFFFFFFFF),
                secondaryActionSurface = Color(0xFF303036),
                onSecondaryAction = Color(0xFFF5F5F8),
                outline = Color(0xFF7D7D88).copy(alpha = 0.68f),
                accent = Color(0xFFE0E0E8)
            )
        } else {
            ResolvedControlTheme(
                deckTop = Color(0xFFF5F5F7),
                deckBottom = Color(0xFFEBEBEF),
                ambientBloom = Color(0xFF3E3E46),
                padHousing = Color(0xFFE0E0E5),
                padHub = Color(0xFFEEEEF2),
                buttonSurface = Color(0xFFCFD0D7),
                buttonPressed = Color(0xFF24242A),
                onButton = Color(0xFF141418),
                onButtonPressed = Color(0xFFFFFFFF),
                primaryActionSurface = Color(0xFFBABBC4),
                onPrimaryAction = Color(0xFF0E0E12),
                secondaryActionSurface = Color(0xFFC9CAD2),
                onSecondaryAction = Color(0xFF141418),
                outline = Color(0xFF8A8A95).copy(alpha = 0.74f),
                accent = Color(0xFF34343C)
            )
        }
    }

    // When Live Ambient Theme is off, apply the user's chosen Controls Background Colour to the deck
    // while keeping the selected Base Control Deck Style (Tonal / Indigo / Teal / Mono) in full sync.
    val staticTheme = if (!settings.liveAmbientTheme) {
        val housingTint = if (settings.controlPreset == ControlPalettePreset.MONOCHROME) 0f else 0.10f
        base.copy(
            deckTop = customBg,
            deckBottom = customBg,
            ambientBloom = customBg,
            padHousing = lerp(base.padHousing, customBg, housingTint),
            padHub = lerp(base.padHub, customBg, housingTint * 1.4f)
        )
    } else {
        base
    }

    // Harmonize controls smoothly with ONE unified scene tint when Live Ambient is active,
    // respecting each preset's identity (Tonal adapts expressively; Indigo/Teal stay unmistakable; Mono stays pure grayscale).
    val intensity = if (settings.liveAmbientTheme) settings.ambientIntensity.coerceIn(0f, 1f) else 0f
    val unifiedSceneTint = lerp(ambientPalette.topColor, ambientPalette.bottomColor, 0.5f)
    val controlTintStrength = when (settings.controlPreset) {
        ControlPalettePreset.MATERIAL_TONAL -> 0.22f
        ControlPalettePreset.INDIGO_SURFACE -> 0.07f
        ControlPalettePreset.TEAL_SURFACE -> 0.07f
        ControlPalettePreset.MONOCHROME -> 0.0f
    }
    val deckBlend = intensity * 0.36f
    val surfaceBlend = intensity * controlTintStrength
    val accentBlend = when (settings.controlPreset) {
        ControlPalettePreset.MATERIAL_TONAL -> intensity * 0.32f
        ControlPalettePreset.INDIGO_SURFACE -> intensity * 0.10f
        ControlPalettePreset.TEAL_SURFACE -> intensity * 0.10f
        ControlPalettePreset.MONOCHROME -> 0.0f
    }

    val targetTop = if (settings.liveAmbientTheme) {
        lerp(base.deckTop, ambientPalette.topColor, deckBlend)
    } else staticTheme.deckTop

    val targetBottom = if (settings.liveAmbientTheme) {
        lerp(base.deckBottom, ambientPalette.bottomColor, deckBlend)
    } else staticTheme.deckBottom

    val targetBloom = if (settings.liveAmbientTheme) {
        lerp(base.ambientBloom, ambientPalette.dockHighlight, intensity * 0.80f)
    } else staticTheme.ambientBloom

    val targetHousing = if (settings.liveAmbientTheme && surfaceBlend > 0f) {
        lerp(base.padHousing, unifiedSceneTint, surfaceBlend)
    } else staticTheme.padHousing

    val targetButton = if (settings.liveAmbientTheme && surfaceBlend > 0f) {
        lerp(base.buttonSurface, unifiedSceneTint, surfaceBlend)
    } else staticTheme.buttonSurface

    val targetPrimaryAction = if (settings.liveAmbientTheme && accentBlend > 0f) {
        lerp(base.primaryActionSurface, ambientPalette.dockHighlight, accentBlend)
    } else staticTheme.primaryActionSurface

    val targetSecondaryAction = if (settings.liveAmbientTheme && surfaceBlend > 0f) {
        lerp(base.secondaryActionSurface, unifiedSceneTint, surfaceBlend)
    } else staticTheme.secondaryActionSurface

    val targetAccent = if (settings.liveAmbientTheme && accentBlend > 0f) {
        lerp(base.accent, ambientPalette.dockHighlight, accentBlend)
    } else staticTheme.accent

    val targetOutline = if (settings.liveAmbientTheme && surfaceBlend > 0f) {
        lerp(base.outline, unifiedSceneTint.copy(alpha = base.outline.alpha), surfaceBlend)
    } else staticTheme.outline

    val animTop by animateColorAsState(targetTop, tween(280), label = "m3_deck_top")
    val animBottom by animateColorAsState(targetBottom, tween(280), label = "m3_deck_bottom")
    val animBloom by animateColorAsState(targetBloom, tween(280), label = "m3_deck_bloom")
    val animHousing by animateColorAsState(targetHousing, tween(280), label = "m3_pad_housing")
    val animButton by animateColorAsState(targetButton, tween(280), label = "m3_btn_surface")
    val animPrimaryAction by animateColorAsState(targetPrimaryAction, tween(280), label = "m3_primary_action")
    val animSecondaryAction by animateColorAsState(targetSecondaryAction, tween(280), label = "m3_secondary_action")
    val animAccent by animateColorAsState(targetAccent, tween(280), label = "m3_accent")
    val animOutline by animateColorAsState(targetOutline, tween(280), label = "m3_outline")

    return staticTheme.copy(
        deckTop = animTop,
        deckBottom = animBottom,
        ambientBloom = animBloom,
        padHousing = animHousing,
        buttonSurface = animButton,
        primaryActionSurface = animPrimaryAction,
        secondaryActionSurface = animSecondaryAction,
        accent = animAccent,
        outline = animOutline
    )
}

/**
 * YouTube-style Ambient Mode backdrop for the virtual control deck:
 * - When Live Ambient is ON: extends the mirrored edge of the running game framebuffer outward from
 *   the seam (downward in Portrait, leftward/rightward in Landscape) over a pure OLED black base.
 *   At Light blur = 0% it reflects at exact native pixel resolution with zero blur or patches;
 *   as Light blur increases (1%..100%) it smoothly diffuses via hardware GPU blur into cinema glow.
 * - When Live Ambient is OFF: renders the user's chosen Controls Background Colour (default black).
 */
@Composable
fun AmbientControlBackdrop(
    theme: ResolvedControlTheme,
    isLiveAmbient: Boolean,
    modifier: Modifier = Modifier,
    edgeBitmap: Bitmap? = null,
    edgeRevision: Long = 0L,
    ambientEdgeFramesFlow: StateFlow<AmbientEdgeFrames>? = null,
    edgeDirection: AmbientEdgeDirection = AmbientEdgeDirection.TOP_SEAM,
    ambientIntensity: Float = EmulatorSettings.DEFAULT_AMBIENT_INTENSITY,
    ambientBlur: Float = EmulatorSettings.DEFAULT_AMBIENT_BLUR,
    content: @Composable BoxScope.() -> Unit
) {
    val glowAlpha = ambientIntensity.coerceIn(0f, 1.0f)
    val clampedBlur = ambientBlur.coerceIn(0f, 1.0f)
    val isUnblurred = clampedBlur <= 0.01f
    val gpuBlurRadius = (clampedBlur * 48f).dp

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clipToBounds()
                .then(if (isLiveAmbient) Modifier.background(Color.Black) else Modifier)
        ) {
            if (isLiveAmbient) {
                if (glowAlpha > 0.005f) {
                    AmbientLiveEdgeLayer(
                    theme = theme,
                    fallbackBitmap = edgeBitmap,
                    fallbackRevision = edgeRevision,
                    ambientEdgeFramesFlow = ambientEdgeFramesFlow,
                    edgeDirection = edgeDirection,
                    isUnblurred = isUnblurred,
                    gpuBlurRadius = gpuBlurRadius,
                    glowAlpha = glowAlpha
                )
            }

            // Layer 2: Smooth exponential cinema falloff melting cleanly into pure OLED black
            Canvas(modifier = Modifier.fillMaxSize()) {
                val seamAlpha = if (isUnblurred) 0.02f else 0.08f
                val falloffBrush = when (edgeDirection) {
                    AmbientEdgeDirection.TOP_SEAM -> Brush.verticalGradient(
                        0.00f to Color.Black.copy(alpha = seamAlpha),
                        0.18f to Color.Black.copy(alpha = 0.22f),
                        0.46f to Color.Black.copy(alpha = 0.56f),
                        0.76f to Color.Black.copy(alpha = 0.85f),
                        1.00f to Color.Black.copy(alpha = 0.98f),
                        startY = 0f,
                        endY = size.height
                    )

                    AmbientEdgeDirection.RIGHT_SEAM -> Brush.horizontalGradient(
                        0.00f to Color.Black.copy(alpha = 0.98f),
                        0.24f to Color.Black.copy(alpha = 0.85f),
                        0.54f to Color.Black.copy(alpha = 0.56f),
                        0.82f to Color.Black.copy(alpha = 0.22f),
                        1.00f to Color.Black.copy(alpha = seamAlpha),
                        startX = 0f,
                        endX = size.width
                    )

                    AmbientEdgeDirection.LEFT_SEAM -> Brush.horizontalGradient(
                        0.00f to Color.Black.copy(alpha = seamAlpha),
                        0.18f to Color.Black.copy(alpha = 0.22f),
                        0.46f to Color.Black.copy(alpha = 0.56f),
                        0.76f to Color.Black.copy(alpha = 0.85f),
                        1.00f to Color.Black.copy(alpha = 0.98f),
                        startX = 0f,
                        endX = size.width
                    )
                }
                drawRect(brush = falloffBrush)

                val vignetteAlpha = if (isUnblurred) 0.10f else 0.18f
                val sideVignette = when (edgeDirection) {
                    AmbientEdgeDirection.TOP_SEAM -> Brush.horizontalGradient(
                        0.00f to Color.Black.copy(alpha = vignetteAlpha),
                        0.12f to Color.Transparent,
                        0.88f to Color.Transparent,
                        1.00f to Color.Black.copy(alpha = vignetteAlpha)
                    )

                    AmbientEdgeDirection.RIGHT_SEAM, AmbientEdgeDirection.LEFT_SEAM -> Brush.verticalGradient(
                        0.00f to Color.Black.copy(alpha = vignetteAlpha),
                        0.12f to Color.Transparent,
                        0.88f to Color.Transparent,
                        1.00f to Color.Black.copy(alpha = vignetteAlpha)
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
        }
        content()
    }
}

@Composable
private fun AmbientLiveEdgeLayer(
    theme: ResolvedControlTheme,
    fallbackBitmap: Bitmap?,
    fallbackRevision: Long,
    ambientEdgeFramesFlow: StateFlow<AmbientEdgeFrames>?,
    edgeDirection: AmbientEdgeDirection,
    isUnblurred: Boolean,
    gpuBlurRadius: androidx.compose.ui.unit.Dp,
    glowAlpha: Float
) {
    val liveFrames = ambientEdgeFramesFlow?.collectAsStateWithLifecycle()?.value
    val activeBitmap = if (liveFrames != null) {
        when (edgeDirection) {
            AmbientEdgeDirection.TOP_SEAM -> liveFrames.bottomExtension
            AmbientEdgeDirection.RIGHT_SEAM -> liveFrames.leftExtension
            AmbientEdgeDirection.LEFT_SEAM -> liveFrames.rightExtension
        }
    } else {
        fallbackBitmap
    }
    val activeRevision = liveFrames?.revision ?: fallbackRevision

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (!isUnblurred) {
                    Modifier.blur(
                        radius = gpuBlurRadius,
                        edgeTreatment = BlurredEdgeTreatment.Rectangle
                    )
                } else {
                    Modifier
                }
            )
            .alpha(glowAlpha)
    ) {
        if (activeBitmap != null && !activeBitmap.isRecycled && activeRevision >= 0L) {
            val img = activeBitmap.asImageBitmap()
            drawImage(
                image = img,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(activeBitmap.width, activeBitmap.height),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(
                    size.width.toInt().coerceAtLeast(1),
                    size.height.toInt().coerceAtLeast(1)
                ),
                filterQuality = if (isUnblurred) FilterQuality.None else FilterQuality.Low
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
