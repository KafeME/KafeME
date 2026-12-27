package com.example.ui.components

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.isLiquidGlassStyle

/**
 * Scroll container with a floating top header and a real multi-band progressive blur backdrop
 * that smoothly engages whenever content scrolls up behind the header.
 *
 * - At rest (scroll offset 0): completely transparent and zero extra blur passes.
 * - When scrolled up with [progressiveBlurEnabled] = true: renders 3 stacked Gaussian blur bands
 *   (Android 12+) feathered via vertical DstIn alpha masks plus a translucent atmospheric tint,
 *   producing a true sharp -> soft -> deeply frosted progressive transition from bottom to top.
 * - When [progressiveBlurEnabled] = false: displays a clean solid surface header backdrop with
 *   a subtle scrolled hairline border and zero GPU blur cost.
 */
@Composable
fun ProgressiveBlurScrollContainer(
    listState: LazyListState,
    progressiveBlurEnabled: Boolean,
    modifier: Modifier = Modifier,
    bottomBlurEnabled: Boolean = false,
    bottomBlurTopInset: Dp = 0.dp,
    header: @Composable () -> Unit,
    bottomOverlay: (@Composable () -> Unit)? = null,
    content: @Composable (topContentPadding: Dp) -> Unit
) {
    val density = LocalDensity.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val fallbackHeaderHeight = statusBarTop + 76.dp
    var measuredHeaderPx by remember { mutableIntStateOf(0) }
    var measuredBottomPx by remember { mutableIntStateOf(0) }

    val headerHeightDp = if (measuredHeaderPx > 0) {
        with(density) { measuredHeaderPx.toDp() }
    } else {
        fallbackHeaderHeight
    }

    val bottomHeightDp = if (measuredBottomPx > 0) {
        with(density) { measuredBottomPx.toDp() }
    } else {
        92.dp
    }

    val scrollProgress by remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / 88f).coerceIn(0f, 1f)
            }
        }
    }

    val bottomScrollProgress by remember(listState, bottomBlurEnabled) {
        derivedStateOf {
            if (!bottomBlurEnabled) 0f
            else if (listState.canScrollForward) 1f
            else 0f
        }
    }

    val blurAlpha by animateFloatAsState(
        targetValue = if (progressiveBlurEnabled) scrollProgress else 0f,
        animationSpec = spring(dampingRatio = 0.92f, stiffness = 620f),
        label = "progressive_blur_alpha"
    )

    val bottomBlurAlpha by animateFloatAsState(
        targetValue = if (progressiveBlurEnabled && bottomBlurEnabled) bottomScrollProgress else 0f,
        animationSpec = spring(dampingRatio = 0.92f, stiffness = 620f),
        label = "progressive_bottom_blur_alpha"
    )

    val solidDividerAlpha by animateFloatAsState(
        targetValue = if (!progressiveBlurEnabled) scrollProgress else 0f,
        animationSpec = spring(dampingRatio = 0.92f, stiffness = 620f),
        label = "solid_header_divider_alpha"
    )

    val solidBottomDividerAlpha by animateFloatAsState(
        targetValue = if (!progressiveBlurEnabled && bottomBlurEnabled) bottomScrollProgress else 0f,
        animationSpec = spring(dampingRatio = 0.92f, stiffness = 620f),
        label = "solid_bottom_divider_alpha"
    )

    val canUseHardwareBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val shouldCaptureLayer = progressiveBlurEnabled && canUseHardwareBlur &&
        (blurAlpha > 0.01f || bottomBlurAlpha > 0.01f)
    val contentLayer = rememberGraphicsLayer()

    Box(modifier = modifier.fillMaxSize()) {
        // Layer 1: Scrollable content (passes underneath the floating header & optional bottom overlay)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (shouldCaptureLayer) {
                        Modifier.drawWithContent {
                            contentLayer.record {
                                this@drawWithContent.drawContent()
                            }
                            drawLayer(contentLayer)
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            content(headerHeightDp)
        }

        // Layer 2A: Top progressive blur overlay (when enabled & scrolled) OR clean solid header backdrop
        if (progressiveBlurEnabled) {
            if (blurAlpha > 0.01f) {
                val featherTail = 42.dp
                val blurZoneHeight = headerHeightDp + featherTail
                val surfaceBg = MaterialTheme.colorScheme.background

                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(blurZoneHeight)
                        .clipToBounds()
                        .graphicsLayer { alpha = blurAlpha }
                ) {
                    if (canUseHardwareBlur) {
                        ProgressiveBlurBand(
                            contentLayer = contentLayer,
                            blurRadius = 7.dp,
                            maskStops = arrayOf(
                                0.00f to Color.Black,
                                0.66f to Color.Black,
                                0.88f to Color.Black.copy(alpha = 0.35f),
                                1.00f to Color.Transparent
                            )
                        )
                        ProgressiveBlurBand(
                            contentLayer = contentLayer,
                            blurRadius = 15.dp,
                            maskStops = arrayOf(
                                0.00f to Color.Black,
                                0.48f to Color.Black,
                                0.74f to Color.Black.copy(alpha = 0.30f),
                                0.90f to Color.Transparent
                            )
                        )
                        ProgressiveBlurBand(
                            contentLayer = contentLayer,
                            blurRadius = 26.dp,
                            maskStops = arrayOf(
                                0.00f to Color.Black,
                                0.28f to Color.Black,
                                0.56f to Color.Black.copy(alpha = 0.28f),
                                0.76f to Color.Transparent
                            )
                        )
                    }

                    val liquid = isLiquidGlassStyle()
                    val isDark = LocalIsDarkTheme.current
                    val topTintAlpha = when {
                        liquid && canUseHardwareBlur -> 0.64f
                        liquid -> 0.88f
                        canUseHardwareBlur -> 0.74f
                        else -> 0.94f
                    }
                    val midTintAlpha = when {
                        liquid && canUseHardwareBlur -> 0.40f
                        liquid -> 0.72f
                        canUseHardwareBlur -> 0.52f
                        else -> 0.82f
                    }
                    val lowTintAlpha = when {
                        liquid && canUseHardwareBlur -> 0.10f
                        liquid -> 0.24f
                        canUseHardwareBlur -> 0.16f
                        else -> 0.32f
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.00f to surfaceBg.copy(alpha = topTintAlpha),
                                    0.56f to surfaceBg.copy(alpha = midTintAlpha),
                                    0.82f to surfaceBg.copy(alpha = lowTintAlpha),
                                    1.00f to Color.Transparent
                                )
                            )
                    )
                    if (liquid) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(headerHeightDp)
                                .background(
                                    Brush.verticalGradient(
                                        0.00f to Color.White.copy(alpha = if (isDark) 0.06f else 0.32f),
                                        0.65f to Color.Transparent,
                                        0.98f to Color.White.copy(alpha = if (isDark) 0.05f else 0.22f),
                                        1.00f to Color.Transparent
                                    )
                                )
                        )
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(headerHeightDp)
                    .background(MaterialTheme.colorScheme.background)
            ) {
                if (solidDividerAlpha > 0.01f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(
                                MaterialTheme.colorScheme.outlineVariant.copy(
                                    alpha = 0.45f * solidDividerAlpha
                                )
                            )
                    )
                }
            }
        }

        // Layer 2B: Optional bottom progressive blur (used ONLY on AppUpdateFullScreen behind/below the Download button)
        if (bottomBlurEnabled && bottomOverlay != null) {
            val clampedBottomHeightDp = (bottomHeightDp - bottomBlurTopInset).coerceAtLeast(0.dp)
            if (progressiveBlurEnabled) {
                if (bottomBlurAlpha > 0.01f && clampedBottomHeightDp > 0.dp) {
                    val surfaceBg = MaterialTheme.colorScheme.background

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(clampedBottomHeightDp)
                            .clipToBounds()
                            .graphicsLayer { alpha = bottomBlurAlpha }
                    ) {
                        if (canUseHardwareBlur) {
                            ProgressiveBlurBand(
                                contentLayer = contentLayer,
                                blurRadius = 7.dp,
                                alignBottom = true,
                                maskStops = arrayOf(
                                    0.00f to Color.Transparent,
                                    0.12f to Color.Black.copy(alpha = 0.35f),
                                    0.34f to Color.Black,
                                    1.00f to Color.Black
                                )
                            )
                            ProgressiveBlurBand(
                                contentLayer = contentLayer,
                                blurRadius = 15.dp,
                                alignBottom = true,
                                maskStops = arrayOf(
                                    0.10f to Color.Transparent,
                                    0.26f to Color.Black.copy(alpha = 0.30f),
                                    0.52f to Color.Black,
                                    1.00f to Color.Black
                                )
                            )
                            ProgressiveBlurBand(
                                contentLayer = contentLayer,
                                blurRadius = 26.dp,
                                alignBottom = true,
                                maskStops = arrayOf(
                                    0.24f to Color.Transparent,
                                    0.44f to Color.Black.copy(alpha = 0.28f),
                                    0.72f to Color.Black,
                                    1.00f to Color.Black
                                )
                            )
                        }

                        val liquid = isLiquidGlassStyle()
                        val lowTintAlpha = when {
                            liquid && canUseHardwareBlur -> 0.12f
                            liquid -> 0.26f
                            canUseHardwareBlur -> 0.16f
                            else -> 0.34f
                        }
                        val midTintAlpha = when {
                            liquid && canUseHardwareBlur -> 0.48f
                            liquid -> 0.76f
                            canUseHardwareBlur -> 0.58f
                            else -> 0.84f
                        }
                        val bottomTintAlpha = when {
                            liquid && canUseHardwareBlur -> 0.76f
                            liquid -> 0.92f
                            canUseHardwareBlur -> 0.82f
                            else -> 0.96f
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.00f to Color.Transparent,
                                        0.20f to surfaceBg.copy(alpha = lowTintAlpha),
                                        0.48f to surfaceBg.copy(alpha = midTintAlpha),
                                        1.00f to surfaceBg.copy(alpha = bottomTintAlpha)
                                    )
                                )
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(clampedBottomHeightDp)
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    if (solidBottomDividerAlpha > 0.01f) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(
                                    MaterialTheme.colorScheme.outlineVariant.copy(
                                        alpha = 0.45f * solidBottomDividerAlpha
                                    )
                                )
                        )
                    }
                }
            }
        }

        // Layer 3A: Floating Top App Bar & optional Search field
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { measuredHeaderPx = it.height }
        ) {
            header()
        }

        // Layer 3B: Optional Floating Bottom Action Bar
        if (bottomOverlay != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { measuredBottomPx = it.height }
            ) {
                bottomOverlay()
            }
        }
    }
}

@Composable
private fun ProgressiveBlurBand(
    contentLayer: GraphicsLayer,
    blurRadius: Dp,
    maskStops: Array<Pair<Float, Color>>,
    alignBottom: Boolean = false
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(colorStops = maskStops),
                    blendMode = BlendMode.DstIn
                )
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .blur(
                    radius = blurRadius,
                    edgeTreatment = BlurredEdgeTreatment.Unbounded
                )
                .drawWithContent {
                    if (contentLayer.size.width > 0 && contentLayer.size.height > 0) {
                        if (alignBottom) {
                            val offsetY = size.height - contentLayer.size.height.toFloat()
                            translate(left = 0f, top = offsetY) {
                                drawLayer(contentLayer)
                            }
                        } else {
                            drawLayer(contentLayer)
                        }
                    }
                }
        )
    }
}
