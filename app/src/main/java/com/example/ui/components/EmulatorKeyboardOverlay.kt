package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.J2meKeyCode
import com.example.engine.rememberControlHaptics
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.liquidGlassSurface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private data class T9KeySpec(
    val digit: String,
    val letters: String,
    val keyCode: Int,
    val tag: String
)

private val T9_ROWS: List<List<T9KeySpec>> = listOf(
    listOf(
        T9KeySpec("1", ".,?!", J2meKeyCode.KEY_NUM1, "t9_key_1"),
        T9KeySpec("2", "ABC", J2meKeyCode.KEY_NUM2, "t9_key_2"),
        T9KeySpec("3", "DEF", J2meKeyCode.KEY_NUM3, "t9_key_3")
    ),
    listOf(
        T9KeySpec("4", "GHI", J2meKeyCode.KEY_NUM4, "t9_key_4"),
        T9KeySpec("5", "JKL", J2meKeyCode.KEY_NUM5, "t9_key_5"),
        T9KeySpec("6", "MNO", J2meKeyCode.KEY_NUM6, "t9_key_6")
    ),
    listOf(
        T9KeySpec("7", "PQRS", J2meKeyCode.KEY_NUM7, "t9_key_7"),
        T9KeySpec("8", "TUV", J2meKeyCode.KEY_NUM8, "t9_key_8"),
        T9KeySpec("9", "WXYZ", J2meKeyCode.KEY_NUM9, "t9_key_9")
    ),
    listOf(
        T9KeySpec("*", "+", J2meKeyCode.KEY_STAR, "t9_key_star"),
        T9KeySpec("0", "␣", J2meKeyCode.KEY_NUM0, "t9_key_0"),
        T9KeySpec("#", "⇧", J2meKeyCode.KEY_POUND, "t9_key_pound")
    )
)

/**
 * In-app T9 keypad positioned strictly below the top softkey row (L | ⋮ | ⌨/✕ | R).
 *
 * - In Liquid Glass style, reuses the exact two-phase droplet morph animation from the
 *   three-dot quick menu ([LiquidGlassMenuMorphState]): stretching vertically downward from the
 *   keyboard button into a glossy vertical glass pill, then blooming horizontally into the T9 pad,
 *   and reversing cleanly back into the button on close.
 * - In KafeME (Material 3 Expressive) style, expands smoothly downward beneath the L/⋮/⌨/R row
 *   using sculpted physical 3D keycaps matching the rest of the control deck.
 */
@Composable
fun EmulatorKeyboardOverlay(
    visible: Boolean,
    liquidStyle: Boolean,
    morphState: LiquidGlassMenuMorphState,
    isLandscape: Boolean,
    anchorRectInRoot: Rect?,
    rootBoundsInRoot: Rect?,
    theme: ResolvedControlTheme,
    pressedKeys: Set<Int>,
    hapticEnabled: Boolean,
    onKeyDown: (Int) -> Unit,
    onKeyUp: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (liquidStyle) {
        LiquidGlassMorphingT9KeyboardOverlay(
            visible = visible,
            morphState = morphState,
            isLandscape = isLandscape,
            anchorRectInRoot = anchorRectInRoot,
            rootBoundsInRoot = rootBoundsInRoot,
            theme = theme,
            pressedKeys = pressedKeys,
            hapticEnabled = hapticEnabled,
            onKeyDown = onKeyDown,
            onKeyUp = onKeyUp,
            modifier = modifier
        )
    } else {
        MaterialT9KeyboardOverlay(
            visible = visible,
            isLandscape = isLandscape,
            anchorRectInRoot = anchorRectInRoot,
            rootBoundsInRoot = rootBoundsInRoot,
            theme = theme,
            pressedKeys = pressedKeys,
            hapticEnabled = hapticEnabled,
            onKeyDown = onKeyDown,
            onKeyUp = onKeyUp,
            onDismiss = onDismiss,
            modifier = modifier
        )
    }
}

@Composable
private fun LiquidGlassMorphingT9KeyboardOverlay(
    visible: Boolean,
    morphState: LiquidGlassMenuMorphState,
    isLandscape: Boolean,
    anchorRectInRoot: Rect?,
    rootBoundsInRoot: Rect?,
    theme: ResolvedControlTheme,
    pressedKeys: Set<Int>,
    hapticEnabled: Boolean,
    onKeyDown: (Int) -> Unit,
    onKeyUp: (Int) -> Unit,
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

    // Matches LiquidGlassMorphingQuickMenuOverlay refractive droplet sheen & timing identically
    val morphEnergy = (abs(clampedH - clampedW) * 1.75f + sin(clampedH * PI).toFloat() * 0.42f)
        .coerceIn(0f, 1f)
    val liveClarity = (0.20f + morphEnergy * 0.28f).coerceIn(0.18f, 0.50f)
    val contentAlpha = ((minOf(clampedW, clampedH) - 0.34f) / 0.52f).coerceIn(0f, 1f)
    val iconAlpha = (1f - maxOf(clampedH, clampedW) * 3.1f).coerceIn(0f, 1f)

    val navBottomInset = WindowInsets.navigationBars.let {
        with(density) { it.getBottom(density).toDp() }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val containerW = maxWidth
        val containerH = maxHeight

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
            if (isLandscape) containerW * 0.78f else containerW * 0.58f
        }
        val anchorCenterY = if (anchorRectInRoot != null && rootBoundsInRoot != null) {
            with(density) { (anchorRectInRoot.center.y - rootBoundsInRoot.top).toDp() }
        } else {
            if (isLandscape) 36.dp else containerH * 0.62f
        }
        val anchorBottom = if (anchorRectInRoot != null && rootBoundsInRoot != null) {
            with(density) { (anchorRectInRoot.bottom - rootBoundsInRoot.top).toDp() }
        } else {
            anchorCenterY + anchorH / 2f
        }

        // Always position the open T9 pad STRICTLY BELOW the L | ⋮ | ⌨/✕ | R row
        val usableBottom = containerH - navBottomInset - 10.dp
        val topClearance = (anchorBottom + 10.dp).coerceAtMost((usableBottom - 168.dp).coerceAtLeast(12.dp))
        val availableH = (usableBottom - topClearance).coerceAtLeast(164.dp)

        val targetW = if (isLandscape) {
            (containerW * 0.34f).coerceIn(200.dp, 268.dp)
        } else {
            (containerW - 28.dp).coerceIn(248.dp, 380.dp)
        }
        val targetH = if (isLandscape) {
            availableH.coerceIn(168.dp, 264.dp)
        } else {
            availableH.coerceIn(196.dp, 296.dp)
        }
        val targetCenterX = if (isLandscape) {
            (containerW - targetW / 2f - 10.dp).coerceAtLeast(targetW / 2f + 8.dp)
        } else {
            containerW / 2f
        }
        val targetCenterY = topClearance + targetH / 2f

        val liveW = (anchorW + (targetW - anchorW) * wProg)
            .coerceIn(anchorW * 0.90f, (containerW - 12.dp).coerceAtLeast(anchorW))
        val liveH = (anchorH + (targetH - anchorH) * hProg)
            .coerceIn(anchorH * 0.90f, (containerH - 12.dp).coerceAtLeast(anchorH))
        val liveCenterX = anchorCenterX + (targetCenterX - anchorCenterX) * pProg
        val liveCenterY = anchorCenterY + (targetCenterY - anchorCenterY) * pProg

        val liveLeftPx = with(density) { (liveCenterX - liveW / 2f).toPx() }
        val liveTopPx = with(density) { (liveCenterY - liveH / 2f).toPx() }

        val startCorner = minOf(anchorW, anchorH) / 2f
        val capsuleBoost = (14f * morphEnergy).dp
        val liveCorner = (startCorner + (28.dp - startCorner) * clampedW + capsuleBoost)
            .coerceAtMost(minOf(liveW, liveH) / 2f)
        val liveShape = RoundedCornerShape(liveCorner)

        // Subtle opaque frosted backing prevents hidden D-pad/action controls from showing through loudly
        val frostedBacking = if (isDark) {
            Color(0xFF10131B).copy(alpha = 0.78f * clampedW * (1f - morphEnergy * 0.25f))
        } else {
            Color(0xFFF6F7FB).copy(alpha = 0.84f * clampedW * (1f - morphEnergy * 0.25f))
        }

        Box(
            modifier = Modifier
                .offset { IntOffset(liveLeftPx.roundToInt(), liveTopPx.roundToInt()) }
                .size(width = liveW, height = liveH)
                .shadow(
                    elevation = ((if (isDark) 18f else 12f) * clampedH).dp,
                    shape = liveShape,
                    ambientColor = Color.Black.copy(alpha = 0.58f),
                    spotColor = theme.accent.copy(alpha = 0.18f)
                )
                .background(frostedBacking, liveShape)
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
                )
                .testTag("t9_keyboard_panel"),
            contentAlignment = Alignment.Center
        ) {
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
                    T9KeypadGrid(
                        liquidStyle = true,
                        isDark = isDark,
                        theme = theme,
                        pressedKeys = pressedKeys,
                        hapticEnabled = hapticEnabled,
                        onKeyDown = onKeyDown,
                        onKeyUp = onKeyUp
                    )
                }
            }

            if (iconAlpha > 0.005f) {
                Icon(
                    imageVector = Icons.Rounded.Keyboard,
                    contentDescription = null,
                    tint = theme.onButton.copy(alpha = iconAlpha),
                    modifier = Modifier
                        .size(22.dp)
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

@Composable
private fun MaterialT9KeyboardOverlay(
    visible: Boolean,
    isLandscape: Boolean,
    anchorRectInRoot: Rect?,
    rootBoundsInRoot: Rect?,
    theme: ResolvedControlTheme,
    pressedKeys: Set<Int>,
    hapticEnabled: Boolean,
    onKeyDown: (Int) -> Unit,
    onKeyUp: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val density = LocalDensity.current

    val navBottomInset = WindowInsets.navigationBars.let {
        with(density) { it.getBottom(density).toDp() }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val containerW = maxWidth
        val containerH = maxHeight

        val anchorBottom = if (anchorRectInRoot != null && rootBoundsInRoot != null) {
            with(density) { (anchorRectInRoot.bottom - rootBoundsInRoot.top).toDp() }
        } else {
            if (isLandscape) 64.dp else containerH * 0.66f
        }
        val usableBottom = containerH - navBottomInset - 10.dp
        val topClearance = (anchorBottom + 10.dp).coerceAtMost((usableBottom - 168.dp).coerceAtLeast(12.dp))
        val availableH = (usableBottom - topClearance).coerceAtLeast(164.dp)

        val targetW = if (isLandscape) {
            (containerW * 0.34f).coerceIn(200.dp, 268.dp)
        } else {
            (containerW - 28.dp).coerceIn(248.dp, 380.dp)
        }
        val targetH = if (isLandscape) {
            availableH.coerceIn(168.dp, 264.dp)
        } else {
            availableH.coerceIn(196.dp, 296.dp)
        }
        val targetLeft = if (isLandscape) {
            (containerW - targetW - 10.dp).coerceAtLeast(8.dp)
        } else {
            (containerW - targetW) / 2f
        }

        Box(
            modifier = Modifier
                .offset(x = targetLeft, y = topClearance)
                .size(width = targetW, height = targetH)
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = expandVertically(
                    expandFrom = Alignment.Top,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)
                ) + fadeIn(animationSpec = spring(stiffness = 480f)),
                exit = shrinkVertically(
                    shrinkTowards = Alignment.Top,
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 480f)
                ) + fadeOut(animationSpec = spring(stiffness = 520f))
            ) {
                val shape = RoundedCornerShape(26.dp)
                val panelBg = lerp(theme.padHousing, Color.Black, if (isDark) 0.16f else 0.04f)
                    .copy(alpha = 0.96f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .shadow(14.dp, shape)
                        .clip(shape)
                        .background(panelBg, shape)
                        .border(1.2.dp, theme.outline.copy(alpha = 0.45f), shape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .testTag("t9_keyboard_panel")
                ) {
                    T9KeypadGrid(
                        liquidStyle = false,
                        isDark = isDark,
                        theme = theme,
                        pressedKeys = pressedKeys,
                        hapticEnabled = hapticEnabled,
                        onKeyDown = onKeyDown,
                        onKeyUp = onKeyUp
                    )
                }
            }
        }
    }
}

@Composable
private fun T9KeypadGrid(
    liquidStyle: Boolean,
    isDark: Boolean,
    theme: ResolvedControlTheme,
    pressedKeys: Set<Int>,
    hapticEnabled: Boolean,
    onKeyDown: (Int) -> Unit,
    onKeyUp: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        T9_ROWS.forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { spec ->
                    T9KeyButton(
                        spec = spec,
                        liquidStyle = liquidStyle,
                        isDark = isDark,
                        theme = theme,
                        isPressed = spec.keyCode in pressedKeys,
                        hapticEnabled = hapticEnabled,
                        onPress = { onKeyDown(spec.keyCode) },
                        onRelease = { onKeyUp(spec.keyCode) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        }
    }
}

@Composable
private fun T9KeyButton(
    spec: T9KeySpec,
    liquidStyle: Boolean,
    isDark: Boolean,
    theme: ResolvedControlTheme,
    isPressed: Boolean,
    hapticEnabled: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier
) {
    val controlHaptics = rememberControlHaptics()
    val onPressRef by rememberUpdatedState(onPress)
    val onReleaseRef by rememberUpdatedState(onRelease)
    val hapticRef by rememberUpdatedState(hapticEnabled)
    var localPressed by remember { mutableStateOf(false) }
    val active = isPressed || localPressed

    val pressProgress by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 1350f),
        label = "t9_key_press_${spec.tag}"
    )

    val textColor = if (liquidStyle) {
        MaterialTheme.colorScheme.onSurface
    } else {
        theme.onButton
    }
    val subTextColor = textColor.copy(alpha = 0.64f)
    val shape = RoundedCornerShape(16.dp)

    Box(
        modifier = modifier
            .testTag(spec.tag)
            .semantics { contentDescription = "Key ${spec.digit} ${spec.letters}" }
            .pointerInput(spec.keyCode) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    localPressed = true
                    if (hapticRef) controlHaptics.triggerButtonPress()
                    onPressRef()
                    waitForUpOrCancellation()
                    localPressed = false
                    onReleaseRef()
                }
            }
            .graphicsLayer {
                val scale = 1f - 0.045f * pressProgress
                scaleX = scale
                scaleY = scale
            },
        contentAlignment = Alignment.Center
    ) {
        if (liquidStyle) {
            val baseFill = if (isDark) {
                Color.White.copy(alpha = 0.09f + 0.12f * pressProgress)
            } else {
                Color.White.copy(alpha = 0.56f + 0.24f * pressProgress)
            }
            val borderCol = if (active) {
                theme.accent.copy(alpha = 0.72f)
            } else if (isDark) {
                Color.White.copy(alpha = 0.18f)
            } else {
                Color.White.copy(alpha = 0.78f)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(baseFill, shape)
                    .border(1.dp, borderCol, shape)
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val lipReserve = 3.dp.toPx()
                val keyH = (size.height - lipReserve).coerceAtLeast(1f)
                val r = 14.dp.toPx().coerceAtMost(minOf(size.width, keyH) / 2f)
                drawPhysical3DKeycap(
                    topLeft = Offset.Zero,
                    keySize = Size(size.width, keyH),
                    cornerRadius = CornerRadius(r, r),
                    faceColor = theme.buttonSurface,
                    outlineColor = theme.outline,
                    pressProgress = pressProgress,
                    pressedColor = theme.buttonPressed
                )
            }
        }

        Column(
            modifier = Modifier.offset(y = if (liquidStyle) 0.dp else (-1.4f + 2.6f * pressProgress).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = spec.digit,
                fontSize = 18.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor
            )
            if (spec.letters.isNotEmpty()) {
                Text(
                    text = spec.letters,
                    fontSize = 9.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.6.sp,
                    color = subTextColor
                )
            }
        }
    }
}
