package com.example.ui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.AppStyle

/**
 * Convenience accessor for whether the active UI theme uses the Liquid Glass style.
 */
@Composable
fun isLiquidGlassStyle(): Boolean = LocalAppStyle.current == AppStyle.LIQUID_GLASS

/**
 * Clean Apple iOS 26 grouped canvas backdrop:
 * - Dark mode: Pure AMOLED #000000
 * - Light mode: Clean iOS systemGroupedBackground #F2F2F7
 * Keeps content interfaces calm and uncluttered so Liquid Glass shines strictly on floating
 * chrome, navigation bars, search pills, toggles, sliders, and popups.
 */
@Composable
fun LiquidGlassBackdrop(
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val baseColor = if (isDark) Color(0xFF000000) else Color(0xFFE6E6EC)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseColor)
    )
}

/**
 * Optical Liquid Glass surface modifier modeled on liquidglass.onemorethink.dev:
 * - Frosted translucent gradient body with convex upper caustic sheen & lower inner bevel shadow
 * - Chromatic aberration dispersion along edges (micro-offset cyan + rose spectral rim glints)
 * - Dual-angle Fresnel specular rim highlight catching top-left & bottom-right curvature
 * - [lensClarity] (`0f..1f`): morphs the surface from frosted Hold glass (`0f`) into a
 *   crystal-clear magnifying optical lens (`1f`) when pressed, held, or crossing a track.
 */
fun Modifier.liquidGlassSurface(
    shape: Shape,
    isTinted: Boolean = false,
    isElevated: Boolean = false,
    isDestructive: Boolean = false,
    isPressed: Boolean = false,
    lensClarity: Float = 0f,
    borderWidth: Dp = 1.15.dp
): Modifier = composed {
    val isDark = LocalIsDarkTheme.current
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val error = MaterialTheme.colorScheme.error

    val accent = if (isDestructive) error else primary
    val clarity = lensClarity.coerceIn(0f, 1f)
    val pressBoost = if (isPressed) 0.10f else 0f

    this
        .clip(shape)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val strokePx = borderWidth.toPx()
            val dispPx = (0.75.dp.toPx()) * (1f + clarity * 0.9f)

            // Opacity reduces as lensClarity rises so moving/held lenses look crystal clear
            val bodyOpacityScale = 1f - clarity * 0.62f

            val bodyBrush = when {
                isDark && (isTinted || isDestructive) -> Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = ((0.92f + pressBoost * 0.08f) * bodyOpacityScale).coerceIn(0.32f, 0.98f)),
                        accent.copy(alpha = ((0.78f + pressBoost * 0.08f) * bodyOpacityScale).coerceIn(0.24f, 0.92f))
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
                isDark && isElevated -> Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = ((0.16f + pressBoost) * bodyOpacityScale).coerceIn(0.07f, 0.30f)),
                        Color(0xFF1A1F2B).copy(alpha = (0.80f * bodyOpacityScale).coerceIn(0.16f, 0.86f)),
                        Color(0xFF0B0D14).copy(alpha = (0.86f * bodyOpacityScale).coerceIn(0.18f, 0.90f))
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
                isDark -> Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = ((0.11f + pressBoost) * bodyOpacityScale).coerceIn(0.05f, 0.24f)),
                        Color(0xFF151923).copy(alpha = (0.68f * bodyOpacityScale).coerceIn(0.14f, 0.76f)),
                        Color(0xFF090B10).copy(alpha = (0.76f * bodyOpacityScale).coerceIn(0.16f, 0.82f))
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
                isTinted || isDestructive -> Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = ((0.94f + pressBoost * 0.06f) * bodyOpacityScale).coerceIn(0.36f, 0.98f)),
                        accent.copy(alpha = ((0.82f + pressBoost * 0.06f) * bodyOpacityScale).coerceIn(0.28f, 0.94f))
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
                isElevated -> Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFF9FAFE).copy(alpha = (0.92f * bodyOpacityScale).coerceIn(0.24f, 0.94f)),
                        Color(0xFFECEFF7).copy(alpha = (0.86f * bodyOpacityScale).coerceIn(0.20f, 0.90f)),
                        Color(0xFFE2E6F0).copy(alpha = (0.90f * bodyOpacityScale).coerceIn(0.20f, 0.92f))
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
                else -> Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFF7F8FC).copy(alpha = (0.88f * bodyOpacityScale).coerceIn(0.22f, 0.90f)),
                        Color(0xFFEAEEF6).copy(alpha = (0.80f * bodyOpacityScale).coerceIn(0.18f, 0.84f)),
                        Color(0xFFE1E5F0).copy(alpha = (0.84f * bodyOpacityScale).coerceIn(0.18f, 0.86f))
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
            }

            // Inner upper convex caustic dome + lower refraction depth bevel
            val isProminentGlass = isTinted || isDestructive
            val causticBrush = Brush.verticalGradient(
                0.00f to Color.White.copy(
                    alpha = when {
                        isProminentGlass -> (0.34f + pressBoost * 0.5f + clarity * 0.16f).coerceAtMost(0.56f)
                        isDark -> (0.18f + pressBoost * 0.7f + clarity * 0.22f).coerceAtMost(0.96f)
                        else -> (0.82f + clarity * 0.14f).coerceAtMost(0.96f)
                    }
                ),
                0.24f to Color.White.copy(
                    alpha = when {
                        isProminentGlass -> 0.10f
                        isDark -> 0.05f + clarity * 0.06f
                        else -> 0.24f
                    }
                ),
                0.55f to Color.Transparent,
                0.86f to Color.Black.copy(alpha = if (isDark || isProminentGlass) 0.12f else 0.07f),
                1.00f to Color.White.copy(alpha = if (isDark || isProminentGlass) (0.12f + clarity * 0.10f) else 0.36f)
            )

            // Chromatic aberration edge dispersion (subtle in light mode, luminous in dark mode)
            val chromaAlpha = (if (isDark) 0.18f else 0.10f) + clarity * (if (isDark) 0.22f else 0.16f)
            val cyanDispersionBrush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF5CE1FF).copy(alpha = chromaAlpha),
                    Color.Transparent,
                    Color(0xFF7BE3FF).copy(alpha = chromaAlpha * 0.45f)
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            )
            val roseDispersionBrush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color(0xFFFF78B4).copy(alpha = chromaAlpha * 0.55f),
                    Color(0xFFB388FF).copy(alpha = chromaAlpha)
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            )

            // Crisp Fresnel specular rim catching curved glass edges (razor-sharp on light #E6E6EC & #FFFFFF)
            val lightOuterEdge = Color(0xFF7E8799).copy(alpha = if (isTinted || isDestructive) 0.34f else 0.48f)
            val rimBrush = Brush.linearGradient(
                colorStops = if (isDark) {
                    arrayOf(
                        0.00f to Color.White.copy(alpha = (if (isTinted || isElevated) 0.56f else 0.34f) + clarity * 0.26f),
                        0.28f to accent.copy(alpha = (if (isTinted || isDestructive) 0.44f else 0.16f) + clarity * 0.14f),
                        0.55f to Color.White.copy(alpha = 0.09f + clarity * 0.12f),
                        0.82f to tertiary.copy(alpha = (if (isTinted) 0.28f else 0.14f) + clarity * 0.12f),
                        1.00f to Color.White.copy(alpha = (if (isTinted || isElevated) 0.40f else 0.24f) + clarity * 0.20f)
                    )
                } else {
                    arrayOf(
                        0.00f to Color.White.copy(alpha = 0.98f),
                        0.24f to (if (isTinted || isDestructive) accent.copy(alpha = 0.48f) else lightOuterEdge),
                        0.56f to Color(0xFF8891A4).copy(alpha = 0.50f),
                        0.84f to (if (isTinted || isDestructive) accent.copy(alpha = 0.34f) else lightOuterEdge),
                        1.00f to Color.White.copy(alpha = 0.92f)
                    )
                },
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            )

            onDrawWithContent {
                drawOutline(outline = outline, brush = bodyBrush)
                drawOutline(outline = outline, brush = causticBrush)
                drawContent()
                if (isDark || clarity > 0.25f) {
                    translate(left = -dispPx, top = -dispPx) {
                        drawOutline(
                            outline = outline,
                            brush = cyanDispersionBrush,
                            style = Stroke(width = strokePx * 0.9f)
                        )
                    }
                    translate(left = dispPx, top = dispPx) {
                        drawOutline(
                            outline = outline,
                            brush = roseDispersionBrush,
                            style = Stroke(width = strokePx * 0.9f)
                        )
                    }
                }
                if (!isDark) {
                    // Crisp outer glass edge contour so light-mode floating glass pops clearly
                    drawOutline(
                        outline = outline,
                        color = Color.Black.copy(alpha = 0.14f),
                        style = Stroke(width = strokePx * 1.2f)
                    )
                }
                drawOutline(
                    outline = outline,
                    brush = rimBrush,
                    style = Stroke(width = strokePx)
                )
            }
        }
}

/**
 * Adaptive content surface card:
 * - KafeME mode: Material 3 Surface with standard container color.
 * - Liquid Glass mode: Clean solid Apple iOS 26 grouped card (#FFFFFF light / #1C1C1E dark)
 *   without glass glare or chromatic borders, reserving Liquid Glass strictly for floating
 *   navigation chrome, search bars, popups, and interactive controls.
 */
@Composable
fun AdaptiveAppCard(
    shape: Shape = RoundedCornerShape(24.dp),
    modifier: Modifier = Modifier,
    isTinted: Boolean = false,
    isElevated: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    border: BorderStroke? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val liquid = isLiquidGlassStyle()
    if (!liquid) {
        if (onClick != null) {
            Surface(
                onClick = onClick,
                shape = shape,
                color = containerColor,
                border = border,
                modifier = modifier
            ) {
                Box(content = content)
            }
        } else {
            Surface(
                shape = shape,
                color = containerColor,
                border = border,
                modifier = modifier
            ) {
                Box(content = content)
            }
        }
        return
    }

    val isDark = LocalIsDarkTheme.current
    val primary = MaterialTheme.colorScheme.primary
    val resolvedBg = when {
        isTinted && isDark -> primary.copy(alpha = 0.18f)
        isTinted -> primary.copy(alpha = 0.10f)
        isElevated && isDark -> Color(0xFF242426)
        isDark -> Color(0xFF1C1C1E)
        else -> Color(0xFFFFFFFF)
    }
    val resolvedBorder = border ?: when {
        isTinted -> BorderStroke(1.25.dp, primary.copy(alpha = if (isDark) 0.72f else 0.65f))
        else -> null
    }
    val cardShadow = 0.dp

    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = shape,
            color = resolvedBg,
            shadowElevation = cardShadow,
            border = resolvedBorder,
            modifier = modifier
        ) {
            Box(content = content)
        }
    } else {
        Surface(
            shape = shape,
            color = resolvedBg,
            shadowElevation = cardShadow,
            border = resolvedBorder,
            modifier = modifier
        ) {
            Box(content = content)
        }
    }
}

/**
 * Adaptive interactive card supporting both click and long-click (used for game library rows).
 * Uses clean solid Apple grouped cards in Liquid Glass mode without noisy glass rims.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AdaptiveSelectableCard(
    shape: Shape,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val liquid = isLiquidGlassStyle()
    val isDark = LocalIsDarkTheme.current
    val bgColor = when {
        liquid && isSelected && isDark -> Color(0xFF263040)
        liquid && isSelected -> Color(0xFFEAF3FF)
        liquid && isDark -> Color(0xFF1C1C1E)
        liquid -> Color(0xFFFFFFFF)
        isSelected -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val borderStroke = when {
        !liquid && isSelected -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        else -> null
    }
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        shape = shape,
        color = bgColor,
        shadowElevation = 0.dp,
        border = borderStroke,
        modifier = modifier
            .clip(shape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Box(content = content)
    }
}

/**
 * Adaptive Badge ("Flow" GlassBadge in Liquid Glass mode, Material 3 pill Surface in KafeME mode).
 */
@Composable
fun AdaptiveGlassBadge(
    text: String,
    modifier: Modifier = Modifier,
    isTinted: Boolean = true,
    isDestructive: Boolean = false
) {
    val liquid = isLiquidGlassStyle()
    val isDark = LocalIsDarkTheme.current
    if (!liquid) {
        val bg = when {
            isDestructive -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
            isTinted -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainerHighest
        }
        val fg = when {
            isDestructive -> MaterialTheme.colorScheme.onErrorContainer
            isTinted -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
        Surface(
            shape = CircleShape,
            color = bg,
            modifier = modifier
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = fg,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        return
    }

    val textColor = when {
        isDestructive -> Color.White
        isTinted -> Color.White
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = modifier
            .liquidGlassSurface(
                shape = CircleShape,
                isTinted = isTinted && !isDestructive,
                isDestructive = isDestructive,
                isElevated = false,
                lensClarity = 0.25f,
                borderWidth = 1.dp
            )
            .padding(horizontal = 11.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = textColor
        )
    }
}
