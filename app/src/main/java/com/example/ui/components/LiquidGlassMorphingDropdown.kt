package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AdaptiveDropdownMenuItem
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.liquidGlassSurface
import com.example.viewmodel.GameSortOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Shared-geometry Liquid Glass Sort Menu overlay that morphs seamlessly out of and back into the
 * circular Sort button in the Home header:
 * - Opening: stretches vertically downward first into a glossy vertical glass pill, then blooms
 *   horizontally leftward into the frosted Liquid Glass sort list without text reflow.
 * - Closing: contracts horizontally rightward back through the glossy vertical pill, then pulls
 *   vertically back into the exact circular Sort button bounds.
 */
@Composable
fun LiquidGlassMorphingSortMenuOverlay(
    visible: Boolean,
    morphState: LiquidGlassMenuMorphState,
    anchorRectInRoot: Rect?,
    rootBoundsInRoot: Rect?,
    sortOrder: GameSortOrder,
    onSelectSortOrder: (GameSortOrder) -> Unit,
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

    // Peaks during the vertical-capsule stretch (opening & closing) for refractive liquid sheen
    val morphEnergy = (abs(clampedH - clampedW) * 1.75f + sin(clampedH * PI).toFloat() * 0.42f)
        .coerceIn(0f, 1f)
    val liveClarity = (0.12f + morphEnergy * 0.34f).coerceIn(0.10f, 0.48f)
    val contentAlpha = ((minOf(clampedW, clampedH) - 0.34f) / 0.52f).coerceIn(0f, 1f)
    val iconAlpha = (1f - maxOf(clampedH, clampedW) * 3.1f).coerceIn(0f, 1f)
    val scrimAlpha = (if (isDark) 0.24f else 0.12f) * clampedH

    val isWide = com.example.ui.theme.isHorizontalOrTabletLayout()
    val itemCount = GameSortOrder.entries.size
    val itemRowHeight = if (isWide) 42.dp else 46.dp
    val itemSpacing = 2.dp
    val verticalPadding = 6.dp
    val targetH = itemRowHeight * itemCount + itemSpacing * (itemCount - 1) + verticalPadding * 2

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerW = maxWidth
        val containerH = maxHeight

        val anchorW = if (anchorRectInRoot != null && anchorRectInRoot.width > 0f) {
            with(density) { anchorRectInRoot.width.toDp() }.coerceIn(40.dp, 56.dp)
        } else {
            44.dp
        }
        val anchorH = if (anchorRectInRoot != null && anchorRectInRoot.height > 0f) {
            with(density) { anchorRectInRoot.height.toDp() }.coerceIn(40.dp, 56.dp)
        } else {
            44.dp
        }
        val anchorRight = if (anchorRectInRoot != null && rootBoundsInRoot != null) {
            with(density) { (anchorRectInRoot.right - rootBoundsInRoot.left).toDp() }
        } else {
            containerW - 20.dp
        }
        val anchorTop = if (anchorRectInRoot != null && rootBoundsInRoot != null) {
            with(density) { (anchorRectInRoot.top - rootBoundsInRoot.top).toDp() }
        } else {
            52.dp
        }

        val endClearance = if (isWide) com.example.ui.theme.HorizontalNavRailEndClearance else 12.dp
        val maxMenuWidth = (containerW - endClearance - 16.dp).coerceAtLeast(224.dp)
        val targetW = maxMenuWidth.coerceIn(224.dp, if (isWide) 272.dp else 252.dp)
        val maxRight = (containerW - endClearance).coerceAtLeast(targetW + 12.dp)
        val targetRight = anchorRight.coerceIn(targetW + 12.dp, maxRight)
        val targetTop = (anchorTop + 4.dp).coerceIn(12.dp, (containerH - targetH - 16.dp).coerceAtLeast(12.dp))

        val liveW = (anchorW + (targetW - anchorW) * wProg)
            .coerceIn(anchorW * 0.90f, (containerW - 16.dp).coerceAtLeast(anchorW))
        val liveH = (anchorH + (targetH - anchorH) * hProg)
            .coerceIn(anchorH * 0.90f, (containerH - 24.dp).coerceAtLeast(anchorH))

        val liveRight = anchorRight + (targetRight - anchorRight) * pProg
        val liveLeft = (liveRight - liveW).coerceIn(8.dp, (containerW - liveW - 8.dp).coerceAtLeast(8.dp))
        val liveTop = anchorTop + (targetTop - anchorTop) * pProg

        val liveLeftPx = with(density) { liveLeft.toPx() }
        val liveTopPx = with(density) { liveTop.toPx() }

        val startCorner = minOf(anchorW, anchorH) / 2f
        val capsuleBoost = (14f * morphEnergy).dp
        val liveCorner = (startCorner + (24.dp - startCorner) * clampedW + capsuleBoost)
            .coerceAtMost(minOf(liveW, liveH) / 2f)
        val liveShape = RoundedCornerShape(liveCorner)

        // Frosted backing fades smoothly with expansion so game titles behind the open menu stay obscured
        val frostedBackdrop = if (isDark) {
            Color(0xFF141821).copy(alpha = 0.72f * clampedW * (1f - morphEnergy * 0.35f))
        } else {
            Color(0xFFF7F8FC).copy(alpha = 0.78f * clampedW * (1f - morphEnergy * 0.35f))
        }

        // Quiet scrim; tapping outside dismisses with reverse morph back into the Sort button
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

        // Morphing Liquid Glass sort container
        Box(
            modifier = Modifier
                .offset { IntOffset(liveLeftPx.roundToInt(), liveTopPx.roundToInt()) }
                .size(width = liveW, height = liveH)
                .shadow(
                    elevation = ((if (isDark) 20f else 12f) * clampedH).dp,
                    shape = liveShape,
                    ambientColor = Color.Black.copy(alpha = 0.62f),
                    spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                )
                .background(frostedBackdrop, liveShape)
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
            // Glossy vertical droplet refraction highlight during the pill transition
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

            // Fixed-size sort list so option text never wraps or shifts during the morph
            if (contentAlpha > 0.005f) {
                Column(
                    modifier = Modifier
                        .requiredSize(width = targetW, height = targetH)
                        .graphicsLayer {
                            alpha = contentAlpha
                            val scale = 0.94f + 0.06f * contentAlpha
                            scaleX = scale
                            scaleY = scale
                        }
                        .padding(vertical = verticalPadding, horizontal = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(itemSpacing)
                ) {
                    GameSortOrder.entries.forEach { order ->
                        AdaptiveDropdownMenuItem(
                            text = order.label,
                            selected = order == sortOrder,
                            trailingIcon = if (order == sortOrder) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = if (isDark) Color.White else MaterialTheme.colorScheme.primary
                                    )
                                }
                            } else null,
                            onClick = { onSelectSortOrder(order) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(itemRowHeight)
                                .testTag("sort_option_${order.name.lowercase()}")
                        )
                    }
                }
            }

            // Sort icon crossfades out as the circle detaches and back in as it returns
            if (iconAlpha > 0.005f) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = iconAlpha),
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer {
                            val iconScale = 0.78f + 0.22f * iconAlpha
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                )
            }
        }
    }
}
