package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

enum class GlassButtonVariant {
    PRIMARY_TINTED,
    TONAL_GLASS,
    OUTLINED_CLEAR,
    SUBTLE_TEXT,
    DESTRUCTIVE
}

/**
 * Adaptive Button ("Press" GlassButton in Liquid Glass mode — clear or tinted glass that swells
 * smoothly under the pointer with lens bloom; standard Material 3 Button variants in KafeME mode).
 */
@Composable
fun AdaptiveAppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: GlassButtonVariant = GlassButtonVariant.PRIMARY_TINTED,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit
) {
    val liquid = isLiquidGlassStyle()
    if (!liquid) {
        when (variant) {
            GlassButtonVariant.PRIMARY_TINTED -> Button(
                onClick = onClick,
                enabled = enabled,
                shape = shape,
                contentPadding = contentPadding,
                modifier = modifier,
                content = content
            )
            GlassButtonVariant.TONAL_GLASS -> FilledTonalButton(
                onClick = onClick,
                enabled = enabled,
                shape = shape,
                contentPadding = contentPadding,
                modifier = modifier,
                content = content
            )
            GlassButtonVariant.OUTLINED_CLEAR -> OutlinedButton(
                onClick = onClick,
                enabled = enabled,
                shape = shape,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                contentPadding = contentPadding,
                modifier = modifier,
                content = content
            )
            GlassButtonVariant.SUBTLE_TEXT -> TextButton(
                onClick = onClick,
                enabled = enabled,
                shape = shape,
                contentPadding = contentPadding,
                modifier = modifier,
                content = content
            )
            GlassButtonVariant.DESTRUCTIVE -> Button(
                onClick = onClick,
                enabled = enabled,
                shape = shape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                contentPadding = contentPadding,
                modifier = modifier,
                content = content
            )
        }
        return
    }

    val isDark = LocalIsDarkTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    // Liquid Glass "Press" verb: swells physically outward under touch
    val swellScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 1.055f else 1f,
        animationSpec = spring(dampingRatio = 0.50f, stiffness = 520f),
        label = "glass_button_swell"
    )
    val lensClarity by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.55f else if (variant == GlassButtonVariant.SUBTLE_TEXT) 0.45f else 0.10f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 480f),
        label = "glass_button_clarity"
    )

    val isTinted = variant == GlassButtonVariant.PRIMARY_TINTED
    val isDestructive = variant == GlassButtonVariant.DESTRUCTIVE
    val isElevated = variant == GlassButtonVariant.PRIMARY_TINTED ||
        variant == GlassButtonVariant.TONAL_GLASS ||
        variant == GlassButtonVariant.DESTRUCTIVE

    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        isDestructive -> Color.White
        isTinted -> Color.White
        else -> MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 46.dp)
            .alpha(if (enabled) 1f else 0.52f)
            .graphicsLayer {
                scaleX = swellScale
                scaleY = swellScale
            }
            .then(
                if (variant != GlassButtonVariant.SUBTLE_TEXT) {
                    Modifier.shadow(
                        elevation = if (isDark) 8.dp else 7.dp,
                        shape = shape,
                        ambientColor = Color.Black.copy(alpha = if (isDark) 0.45f else 0.16f),
                        spotColor = Color.Black.copy(alpha = if (isDark) 0.45f else 0.20f)
                    )
                } else {
                    Modifier
                }
            )
            .liquidGlassSurface(
                shape = shape,
                isTinted = isTinted,
                isElevated = isElevated,
                isDestructive = isDestructive,
                isPressed = pressed && enabled,
                lensClarity = lensClarity,
                borderWidth = if (variant == GlassButtonVariant.SUBTLE_TEXT) 0.85.dp else 1.2.dp
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClick = onClick
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            ProvideTextStyle(
                MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    content = content
                )
            }
        }
    }
}

/**
 * Adaptive circular icon button ("Press" circular GlassButton with swell physics in Liquid Glass mode,
 * Material 3 circular Surface + IconButton in KafeME mode).
 */
@Composable
fun AdaptiveCircleIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonTestTag: String? = null,
    isActive: Boolean = false,
    isDestructive: Boolean = false,
    size: Dp = 48.dp,
    content: @Composable () -> Unit
) {
    val liquid = isLiquidGlassStyle()
    if (!liquid) {
        val bgColor = when {
            isDestructive -> MaterialTheme.colorScheme.errorContainer
            isActive -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        }
        Surface(
            shape = CircleShape,
            color = bgColor,
            modifier = modifier.size(size)
        ) {
            IconButton(
                onClick = onClick,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (buttonTestTag != null) Modifier.testTag(buttonTestTag) else Modifier)
            ) {
                content()
            }
        }
        return
    }

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val swellScale by animateFloatAsState(
        targetValue = if (pressed) 1.09f else 1f,
        animationSpec = spring(dampingRatio = 0.50f, stiffness = 520f),
        label = "glass_btn_swell"
    )
    val clarity by animateFloatAsState(
        targetValue = if (pressed) 0.65f else 0.12f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "glass_btn_clarity"
    )

    val isDark = LocalIsDarkTheme.current
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = swellScale
                scaleY = swellScale
            }
            .shadow(
                elevation = if (isDark) 10.dp else 8.dp,
                shape = CircleShape,
                ambientColor = Color.Black.copy(alpha = if (isDark) 0.48f else 0.16f),
                spotColor = Color.Black.copy(alpha = if (isDark) 0.52f else 0.20f)
            )
            .liquidGlassSurface(
                shape = CircleShape,
                isTinted = isActive,
                isElevated = true,
                isDestructive = isDestructive,
                isPressed = pressed,
                lensClarity = clarity,
                borderWidth = 1.15.dp
            )
            .then(if (buttonTestTag != null) Modifier.testTag(buttonTestTag) else Modifier)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * Native SwiftUI iOS 26/27 circular Liquid Glass confirmation checkmark button
 * (`ToolbarItem(placement: .confirmationAction)` / `.buttonStyle(.glassProminent)`):
 * - Perfect circular orb with shadow-free translucent glassy accent color strictly inside the circle
 * - Top curved-glass specular highlight, delicate bottom refraction bounce, and crisp Fresnel rim
 * - Auto-contrasting checkmark (`✓`) with subtle 1.dp lift so it never blends into the glassy fill
 * - Authentic spring swell + optical clarity shift when pressed
 */
@Composable
fun SwiftUiCheckmarkButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    buttonTestTag: String? = null
) {
    val isDark = LocalIsDarkTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val swellScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 1.09f else 1f,
        animationSpec = spring(dampingRatio = 0.50f, stiffness = 520f),
        label = "swiftui_confirm_swell"
    )
    val clarityShift by animateFloatAsState(
        targetValue = if (pressed && enabled) -0.08f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "swiftui_confirm_clarity"
    )

    val accent = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.tertiary
    val useDarkCheck = accent.luminance() > 0.52f
    val checkTint = if (useDarkCheck) Color(0xFF0A0A0F) else Color.White
    val checkContrastLift = if (useDarkCheck) {
        Color.White.copy(alpha = 0.28f)
    } else {
        Color.Black.copy(alpha = 0.28f)
    }

    Box(
        modifier = modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.40f)
            .graphicsLayer {
                scaleX = swellScale
                scaleY = swellScale
            }
            .clip(CircleShape)
            .drawWithCache {
                val strokePx = 1.35.dp.toPx()
                val topAlpha = ((if (isDark) 0.74f else 0.78f) + clarityShift).coerceIn(0.45f, 0.88f)
                val midAlpha = ((if (isDark) 0.58f else 0.64f) + clarityShift).coerceIn(0.36f, 0.76f)
                val botAlpha = ((if (isDark) 0.68f else 0.72f) + clarityShift).coerceIn(0.42f, 0.84f)

                val bodyBrush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.00f to accent.copy(alpha = topAlpha),
                        0.52f to accent.copy(alpha = midAlpha),
                        1.00f to secondary.copy(alpha = botAlpha)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.toPx(), size.toPx())
                )

                val glassSheenBrush = Brush.verticalGradient(
                    0.00f to Color.White.copy(alpha = if (isDark) 0.38f else 0.48f),
                    0.24f to Color.White.copy(alpha = 0.08f),
                    0.34f to Color.Transparent,
                    0.82f to Color.Transparent,
                    1.00f to Color.White.copy(alpha = if (isDark) 0.20f else 0.28f)
                )

                val rimBrush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.00f to Color.White.copy(alpha = if (isDark) 0.78f else 0.90f),
                        0.32f to accent.copy(alpha = 0.55f),
                        0.64f to Color.White.copy(alpha = 0.22f),
                        1.00f to Color.White.copy(alpha = if (isDark) 0.54f else 0.68f)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.toPx(), size.toPx())
                )

                onDrawBehind {
                    drawCircle(brush = bodyBrush)
                    drawCircle(brush = glassSheenBrush)
                    drawCircle(
                        brush = rimBrush,
                        radius = (this.size.minDimension - strokePx) / 2f,
                        style = Stroke(width = strokePx)
                    )
                }
            }
            .then(if (buttonTestTag != null) Modifier.testTag(buttonTestTag) else Modifier)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = null,
            tint = checkContrastLift,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer { translationY = 1.dp.toPx() }
        )
        Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = contentDescription,
            tint = checkTint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Native SwiftUI iOS 26/27 Liquid Glass grouped trailing toolbar capsule (`ToolbarItemGroup` with `.glassEffect()`):
 * Houses contextual selection actions (such as Edit + Delete) inside one unified frosted translucent glass pill
 * (or a single circular glass orb when only 1 action is visible), with zero heavy drop shadow, crisp Fresnel
 * rim, SF-Symbol tinted glyphs (Apple Blue for Edit, Apple System Red for Delete), and spring press swell.
 */
@Composable
fun SwiftUiSelectionActionGroup(
    showEdit: Boolean,
    editIcon: androidx.compose.ui.graphics.vector.ImageVector,
    editContentDescription: String,
    onEditClick: () -> Unit,
    deleteIcon: androidx.compose.ui.graphics.vector.ImageVector,
    deleteContentDescription: String,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val appleRed = if (isDark) Color(0xFFFF453A) else Color(0xFFFF3B30)
    val appleAccent = MaterialTheme.colorScheme.primary

    Row(
        modifier = modifier
            .height(48.dp)
            .clip(CircleShape)
            .drawWithCache {
                val strokePx = 1.25.dp.toPx()
                val bodyBrush = if (isDark) {
                    Brush.verticalGradient(
                        0.00f to Color(0xFF282C36).copy(alpha = 0.78f),
                        0.50f to Color(0xFF1B1E26).copy(alpha = 0.72f),
                        1.00f to Color(0xFF14171F).copy(alpha = 0.80f)
                    )
                } else {
                    Brush.verticalGradient(
                        0.00f to Color.White.copy(alpha = 0.88f),
                        0.55f to Color(0xFFF3F5FA).copy(alpha = 0.80f),
                        1.00f to Color(0xFFE8ECF5).copy(alpha = 0.84f)
                    )
                }
                val topSheen = Brush.verticalGradient(
                    0.00f to Color.White.copy(alpha = if (isDark) 0.24f else 0.75f),
                    0.34f to Color.Transparent,
                    0.82f to Color.Transparent,
                    1.00f to Color.White.copy(alpha = if (isDark) 0.10f else 0.35f)
                )
                val rimBrush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.00f to Color.White.copy(alpha = if (isDark) 0.44f else 0.96f),
                        0.45f to (if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFF9EA6B8).copy(alpha = 0.42f)),
                        1.00f to Color.White.copy(alpha = if (isDark) 0.28f else 0.82f)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
                val cornerR = CornerRadius(size.height / 2f, size.height / 2f)
                onDrawBehind {
                    drawRoundRect(brush = bodyBrush, cornerRadius = cornerR)
                    drawRoundRect(brush = topSheen, cornerRadius = cornerR)
                    drawRoundRect(
                        brush = rimBrush,
                        topLeft = Offset(strokePx / 2f, strokePx / 2f),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = CornerRadius(
                            (size.height - strokePx) / 2f,
                            (size.height - strokePx) / 2f
                        ),
                        style = Stroke(width = strokePx)
                    )
                }
            }
            .padding(horizontal = if (showEdit) 4.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (showEdit) {
            SwiftUiToolbarGlyphButton(
                icon = editIcon,
                contentDescription = editContentDescription,
                tint = appleAccent,
                buttonTestTag = "btn_selection_edit",
                onClick = onEditClick
            )

            Box(
                modifier = Modifier
                    .width(0.75.dp)
                    .height(20.dp)
                    .background(
                        if (isDark) Color.White.copy(alpha = 0.14f)
                        else Color.Black.copy(alpha = 0.10f)
                    )
            )
        }

        SwiftUiToolbarGlyphButton(
            icon = deleteIcon,
            contentDescription = deleteContentDescription,
            tint = appleRed,
            buttonTestTag = "btn_selection_delete",
            onClick = onDeleteClick
        )
    }
}

@Composable
private fun SwiftUiToolbarGlyphButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    buttonTestTag: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 1.14f else 1f,
        animationSpec = spring(dampingRatio = 0.50f, stiffness = 540f),
        label = "swiftui_toolbar_glyph_scale_$buttonTestTag"
    )
    val pressBg = if (pressed) tint.copy(alpha = 0.16f) else Color.Transparent

    Box(
        modifier = Modifier
            .size(48.dp)
            .padding(4.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(pressBg)
            .testTag(buttonTestTag)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = tint),
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
    }
}

/**
 * Adaptive Switch:
 * - KafeME mode: Material 3 Expressive Switch with check/close icon thumb.
 * - Liquid Glass mode (Apple iOS 26 / liquidglass.onemorethink.dev Switch):
 *   Sleek 62x28dp Apple pill track (iOS green when ON, subtle translucent gray when OFF) with an
 *   elongated pure-white capsule knob (37x24dp, zero icons inside) at rest. While pressed, dragged,
 *   or gliding across the track, the knob blooms past the track edges (45x36dp) into a crystal-clear
 *   refracting liquid glass lens with Fresnel rim highlights and chromatic dispersion, then settles
 *   back into crisp solid white with spring bounce.
 */
@Composable
fun AdaptiveAppSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val liquid = isLiquidGlassStyle()
    if (!liquid) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            thumbContent = {
                Icon(
                    imageVector = if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize)
                )
            },
            modifier = modifier.testTag(testTag)
        )
        return
    }

    val isDark = LocalIsDarkTheme.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val checkedRef by rememberUpdatedState(checked)
    val onCheckedRef by rememberUpdatedState(onCheckedChange)

    // Authentic Apple iOS 26 Liquid Glass switch proportions (track 62x28dp, pill knob 37x24dp)
    val trackWidthDp = 62.dp
    val trackHeightDp = 28.dp
    val restKnobW = 37.dp
    val restKnobH = 24.dp
    val lensKnobW = 45.dp
    val lensKnobH = 36.dp
    val sideInsetDp = 2.dp
    val travelDp = trackWidthDp - restKnobW - sideInsetDp * 2f // 21.dp
    val travelPx = with(density) { travelDp.toPx() }

    var isPressed by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(if (checked) 1f else 0f) }

    // Brief lens pulse whenever checked flips (even via quick tap on the row or switch)
    var isTransitionPulse by remember { mutableStateOf(false) }
    var previousChecked by remember { mutableStateOf(checked) }
    LaunchedEffect(checked) {
        if (checked != previousChecked) {
            previousChecked = checked
            isTransitionPulse = true
            delay(200L)
            isTransitionPulse = false
        }
    }

    val targetFraction = if (isDragging) dragFraction else if (checked) 1f else 0f
    val animFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 430f),
        label = "apple_glass_switch_pos"
    )

    val isCrossing = abs(animFraction - (if (checked) 1f else 0f)) > 0.05f
    val lensActive = isPressed || isDragging || isCrossing || isTransitionPulse

    // Apple iOS 26 lens swell (overhangs track top & bottom by 4dp while crossing/held)
    val knobWidth by animateDpAsState(
        targetValue = if (lensActive) lensKnobW else restKnobW,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 460f),
        label = "apple_glass_knob_w"
    )
    val knobHeight by animateDpAsState(
        targetValue = if (lensActive) lensKnobH else restKnobH,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 460f),
        label = "apple_glass_knob_h"
    )
    val lensClarity by animateFloatAsState(
        targetValue = if (lensActive) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 480f),
        label = "apple_glass_clarity"
    )

    val effectiveChecked = animFraction >= 0.5f
    val appleGreen = if (isDark) Color(0xFF30D158) else Color(0xFF34C759)
    val appleOffTrack = if (isDark) Color(0xFF3A3A3D).copy(alpha = 0.88f) else Color(0xFF787880).copy(alpha = 0.34f)

    val trackColor by animateColorAsState(
        targetValue = if (effectiveChecked) appleGreen else appleOffTrack,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "apple_glass_track_color"
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    isPressed = true
                    var dragged = false
                    val startFrac = if (checkedRef) 1f else 0f
                    dragFraction = startFrac
                    val slop = viewConfiguration.touchSlop * 0.4f

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                val nextChecked = if (dragged) dragFraction >= 0.5f else !checkedRef
                                if (nextChecked != checkedRef) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCheckedRef(nextChecked)
                                }
                                break
                            }
                            val dx = change.position.x - down.position.x
                            if (!dragged && abs(dx) > slop) {
                                dragged = true
                                isDragging = true
                            }
                            if (dragged) {
                                dragFraction = (startFrac + dx / travelPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                change.consume()
                            }
                        }
                    } finally {
                        isPressed = false
                        isDragging = false
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Extra outer breathing room so the swollen liquid-glass lens overhangs smoothly without clipping
        val horizontalPadDp = 5.dp
        Box(
            modifier = Modifier
                .width(trackWidthDp + horizontalPadDp * 2f)
                .height(40.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            // Smooth Apple Track Pill (with delicate recessed inner depth shadow, zero clunky outline)
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(trackWidthDp)
                    .height(trackHeightDp)
                    .clip(CircleShape)
                    .background(trackColor)
                    .drawWithCache {
                        val radius = size.height * 0.5f
                        val innerTopShadow = Brush.verticalGradient(
                            0.00f to Color.Black.copy(alpha = if (isDark) 0.22f else 0.10f),
                            0.28f to Color.Transparent,
                            0.82f to Color.Transparent,
                            1.00f to Color.White.copy(alpha = if (isDark) 0.12f else 0.35f)
                        )
                        val subtleEdge = Color.White.copy(alpha = if (isDark) 0.10f else 0.22f)
                        onDrawWithContent {
                            drawContent()
                            drawRoundRect(
                                brush = innerTopShadow,
                                cornerRadius = CornerRadius(radius, radius)
                            )
                            drawRoundRect(
                                color = subtleEdge,
                                cornerRadius = CornerRadius(radius, radius),
                                style = Stroke(width = 0.6.dp.toPx())
                            )
                        }
                    }
            )

            // Apple Elongated Pill Knob: pure crisp white at rest -> dissolves into a clear optical lens while active!
            val trackLeftPx = with(density) { horizontalPadDp.toPx() }
            val minCenterPx = trackLeftPx + with(density) { (sideInsetDp + restKnobW * 0.5f).toPx() }
            val maxCenterPx = trackLeftPx + with(density) { (trackWidthDp - sideInsetDp - restKnobW * 0.5f).toPx() }
            val centerX = minCenterPx + (maxCenterPx - minCenterPx) * animFraction
            val knobWpx = with(density) { knobWidth.toPx() }
            val knobLeftPx = (centerX - knobWpx * 0.5f).roundToInt()

            Box(
                modifier = Modifier
                    .offset { IntOffset(x = knobLeftPx, y = 0) }
                    .width(knobWidth)
                    .height(knobHeight)
                    .shadow(
                        elevation = if (lensActive) 10.dp else 3.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = if (lensActive) 0.38f else 0.28f),
                        spotColor = Color.Black.copy(alpha = if (lensActive) 0.42f else 0.30f)
                    )
                    .clip(CircleShape)
                    .drawWithCache {
                        val r = size.height * 0.5f
                        val c = lensClarity.coerceIn(0f, 1f)
                        val strokePx = (1.35.dp.toPx())
                        val dispPx = 0.85.dp.toPx() * c

                        // Solid pure Apple white fades cleanly away into transparent clear liquid glass
                        val whiteFillAlpha = (1f - c * 0.94f).coerceIn(0.05f, 1f)
                        val solidKnobBrush = Brush.verticalGradient(
                            0.00f to Color.White.copy(alpha = whiteFillAlpha),
                            0.85f to Color(0xFFF7F8FA).copy(alpha = whiteFillAlpha),
                            1.00f to Color(0xFFECEEF2).copy(alpha = whiteFillAlpha)
                        )

                        // Clear optical lens interior refraction & curved top/bottom caustic crescents
                        val lensCausticBrush = Brush.verticalGradient(
                            0.00f to Color.White.copy(alpha = 0.62f * c),
                            0.18f to Color.White.copy(alpha = 0.22f * c),
                            0.46f to Color.Transparent,
                            0.76f to Color.Black.copy(alpha = 0.08f * c),
                            0.92f to Color.White.copy(alpha = 0.28f * c),
                            1.00f to Color.White.copy(alpha = 0.50f * c)
                        )

                        // Chromatic dispersion glints along the swollen optical lens rim
                        val cyanFringe = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF5CE1FF).copy(alpha = 0.45f * c),
                                Color.Transparent,
                                Color(0xFF7BE3FF).copy(alpha = 0.22f * c)
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height)
                        )
                        val roseFringe = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFFFF78B4).copy(alpha = 0.26f * c),
                                Color(0xFFB388FF).copy(alpha = 0.42f * c)
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height)
                        )

                        // Crisp Fresnel white specular rim around the clear glass bubble
                        val fresnelRim = Brush.linearGradient(
                            0.00f to Color.White.copy(alpha = 0.96f * c),
                            0.28f to Color.White.copy(alpha = 0.42f * c),
                            0.55f to Color.White.copy(alpha = 0.16f * c),
                            0.82f to Color.White.copy(alpha = 0.58f * c),
                            1.00f to Color.White.copy(alpha = 0.90f * c),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height)
                        )

                        // Subtle upper inner specular sheen bar inside the clear lens
                        val topHighlight = Brush.horizontalGradient(
                            0.00f to Color.Transparent,
                            0.25f to Color.White.copy(alpha = 0.48f * c),
                            0.50f to Color.White.copy(alpha = 0.65f * c),
                            0.75f to Color.White.copy(alpha = 0.48f * c),
                            1.00f to Color.Transparent
                        )

                        onDrawBehind {
                            drawRoundRect(
                                brush = solidKnobBrush,
                                cornerRadius = CornerRadius(r, r)
                            )
                            if (c > 0.01f) {
                                drawRoundRect(
                                    brush = lensCausticBrush,
                                    cornerRadius = CornerRadius(r, r)
                                )
                                drawRoundRect(
                                    brush = topHighlight,
                                    topLeft = Offset(size.width * 0.16f, size.height * 0.09f),
                                    size = Size(size.width * 0.68f, size.height * 0.16f),
                                    cornerRadius = CornerRadius(r, r)
                                )
                                translate(left = -dispPx, top = -dispPx) {
                                    drawRoundRect(
                                        brush = cyanFringe,
                                        cornerRadius = CornerRadius(r, r),
                                        style = Stroke(width = strokePx)
                                    )
                                }
                                translate(left = dispPx, top = dispPx) {
                                    drawRoundRect(
                                        brush = roseFringe,
                                        cornerRadius = CornerRadius(r, r),
                                        style = Stroke(width = strokePx)
                                    )
                                }
                                if (!isDark) {
                                    drawRoundRect(
                                        color = Color(0xFF7A8294).copy(alpha = 0.55f * c),
                                        cornerRadius = CornerRadius(r, r),
                                        style = Stroke(width = strokePx * 1.1f)
                                    )
                                }
                                drawRoundRect(
                                    brush = fresnelRim,
                                    cornerRadius = CornerRadius(r, r),
                                    style = Stroke(width = strokePx)
                                )
                            }
                        }
                    }
            )
        }
    }
}

/**
 * Adaptive Slider:
 * - KafeME mode: Standard Material 3 Slider.
 * - Liquid Glass mode ("GlassSlider / RangeSlider" from liquidglass.onemorethink.dev):
 *   "A range slider with a glass thumb that opens into a wide lens while held."
 *   Features a recessed refractive glass track, luminous accent fill, and a droplet thumb that
 *   springs open into a wide, crystal-clear refracting optical lens while held/dragged.
 */
@Composable
fun AdaptiveAppSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null
) {
    val liquid = isLiquidGlassStyle()
    if (!liquid) {
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = enabled,
            onValueChangeFinished = onValueChangeFinished,
            modifier = modifier
        )
        return
    }

    val isDark = LocalIsDarkTheme.current
    val density = LocalDensity.current
    val primary = MaterialTheme.colorScheme.primary
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    val onValueChangeRef by rememberUpdatedState(onValueChange)
    val onFinishedRef by rememberUpdatedState(onValueChangeFinished)
    val enabledRef by rememberUpdatedState(enabled)

    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var isHeld by remember { mutableStateOf(false) }

    // Liquid Glass RangeSlider verb: thumb opens into a wide crystal-clear lens while held
    val thumbWidth by animateDpAsState(
        targetValue = if (isHeld && enabled) 44.dp else 24.dp,
        animationSpec = spring(dampingRatio = 0.54f, stiffness = 460f),
        label = "glass_slider_thumb_w"
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (isHeld && enabled) 30.dp else 20.dp,
        animationSpec = spring(dampingRatio = 0.54f, stiffness = 460f),
        label = "glass_slider_thumb_h"
    )
    val lensClarity by animateFloatAsState(
        targetValue = if (isHeld && enabled) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f),
        label = "glass_slider_clarity"
    )

    val padPx = with(density) { 14.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(valueRange) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!enabledRef) return@awaitEachGesture
                    isHeld = true

                    fun emitAt(xPx: Float) {
                        val usable = (trackWidthPx - padPx * 2f).coerceAtLeast(1f)
                        val norm = ((xPx - padPx) / usable).coerceIn(0f, 1f)
                        onValueChangeRef(valueRange.start + norm * span)
                    }

                    emitAt(down.position.x)
                    down.consume()

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            emitAt(change.position.x)
                            change.consume()
                        }
                    } finally {
                        isHeld = false
                        onFinishedRef?.invoke()
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        // Recessed iOS track capsule (clearly visible on both white Light Mode cards and dark cards)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .height(8.dp)
                .clip(CircleShape)
                .background(
                    if (isDark) {
                        Color(0xFF787880).copy(alpha = 0.36f)
                    } else {
                        Color(0xFF787880).copy(alpha = 0.28f)
                    }
                )
        ) {
            // Active refractive accent fill
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceAtLeast(0.01f))
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                primary.copy(alpha = if (isDark) 0.72f else 0.68f),
                                primary.copy(alpha = if (isDark) 0.96f else 0.92f)
                            )
                        )
                    )
            )
        }

        // Sliding Glass Thumb -> opens into a wide clear refracting lens while held
        val usable = (trackWidthPx - padPx * 2f).coerceAtLeast(1f)
        val thumbCenterX = padPx + usable * fraction
        val thumbWpx = with(density) { thumbWidth.toPx() }
        val thumbLeftPx = (thumbCenterX - thumbWpx * 0.5f).roundToInt()

        Box(
            modifier = Modifier
                .offset { IntOffset(x = thumbLeftPx, y = 0) }
                .width(thumbWidth)
                .height(thumbHeight)
                .shadow(
                    elevation = if (isHeld) 12.dp else 5.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.45f),
                    spotColor = primary.copy(alpha = if (isHeld) 0.36f else 0.16f)
                )
                .liquidGlassSurface(
                    shape = CircleShape,
                    isTinted = false,
                    isElevated = true,
                    isPressed = isHeld,
                    lensClarity = lensClarity,
                    borderWidth = if (isHeld) 1.6.dp else 1.05.dp
                )
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = (0.96f * (1f - lensClarity * 0.84f)).coerceIn(0.12f, 0.96f)),
                            Color(0xFFE5ECF6).copy(alpha = (0.86f * (1f - lensClarity * 0.90f)).coerceIn(0.05f, 0.86f))
                        )
                    ),
                    CircleShape
                )
        )
    }
}

/**
 * Adaptive Filter Chip (used for GPU shader quick-select pills in Emulator Quick Menu).
 */
@Composable
fun AdaptiveGlassFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    val liquid = isLiquidGlassStyle()
    if (!liquid) {
        FilterChip(
            selected = selected,
            onClick = onClick,
            label = {
                Text(
                    text = label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            modifier = modifier
        )
        return
    }

    val isDark = LocalIsDarkTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 520f),
        label = "glass_chip_swell"
    )
    val fgColor = when {
        selected -> Color.White
        else -> MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = modifier
            .height(36.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .liquidGlassSurface(
                shape = CircleShape,
                isTinted = selected,
                isElevated = selected,
                isPressed = pressed,
                lensClarity = if (pressed) 0.45f else 0.12f,
                borderWidth = if (selected) 1.25.dp else 1.dp
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                role = Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
