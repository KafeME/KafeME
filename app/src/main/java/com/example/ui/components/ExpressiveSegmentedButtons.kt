package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.isLiquidGlassStyle
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

data class SegmentedButtonOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

/**
 * Adaptive Segmented Control:
 * - KafeME mode: Material 3 Expressive connected segments that morph into a pill on selection.
 * - Liquid Glass mode: Native SwiftUI iOS 26/27 Liquid Glass `Picker(.segmented)` — sleek recessed
 *   capsule track, auto-fading hairline vertical dividers between inactive segments, crisp floating
 *   capsule thumb at rest that blooms past the track into a crystal-clear magnifying Liquid Glass
 *   droplet with velocity-coupled squash/stretch and rubber-band drag-to-scrub while held or moving.
 */
@Composable
fun <T> ExpressiveSegmentedButtonRow(
    options: List<SegmentedButtonOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val segmentHeight = if (compact) 58.dp else 82.dp
    val pillRadius = segmentHeight / 2f
    val innerRadius = 8.dp
    val iconSize = if (compact) 18.dp else 23.dp
    val labelSize = when {
        compact -> 11.5.sp
        options.size >= 4 -> 11.5.sp
        else -> 13.5.sp
    }
    val lineHeight = when {
        compact -> 13.5.sp
        options.size >= 4 -> 14.sp
        else -> 16.sp
    }

    if (isLiquidGlassStyle() && options.isNotEmpty()) {
        SwiftUiSegmentedPicker(
            options = options,
            selectedValue = selectedValue,
            onSelect = onSelect,
            compact = compact,
            modifier = modifier
        )
        return
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { index, option ->
            val isSelected = option.value == selectedValue
            val isFirst = index == 0
            val isLast = index == options.lastIndex

            val shapeSpec = spring<androidx.compose.ui.unit.Dp>(
                dampingRatio = 0.78f,
                stiffness = 520f
            )
            val topStart by animateDpAsState(
                targetValue = if (isSelected || isFirst) pillRadius else innerRadius,
                animationSpec = shapeSpec,
                label = "seg_ts_$index"
            )
            val bottomStart by animateDpAsState(
                targetValue = if (isSelected || isFirst) pillRadius else innerRadius,
                animationSpec = shapeSpec,
                label = "seg_bs_$index"
            )
            val topEnd by animateDpAsState(
                targetValue = if (isSelected || isLast) pillRadius else innerRadius,
                animationSpec = shapeSpec,
                label = "seg_te_$index"
            )
            val bottomEnd by animateDpAsState(
                targetValue = if (isSelected || isLast) pillRadius else innerRadius,
                animationSpec = shapeSpec,
                label = "seg_be_$index"
            )

            val containerColor by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                animationSpec = tween(220),
                label = "seg_bg_$index"
            )
            val iconColor by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.primary
                },
                animationSpec = tween(220),
                label = "seg_icon_$index"
            )
            val labelColor by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f)
                },
                animationSpec = tween(220),
                label = "seg_label_$index"
            )

            val shape = RoundedCornerShape(
                topStart = topStart,
                topEnd = topEnd,
                bottomEnd = bottomEnd,
                bottomStart = bottomStart
            )

            Surface(
                onClick = { onSelect(option.value) },
                shape = shape,
                color = containerColor,
                border = if (isSelected) {
                    BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                } else {
                    null
                },
                modifier = Modifier
                    .weight(1f)
                    .height(segmentHeight)
                    .semantics {
                        role = Role.RadioButton
                        selected = isSelected
                    }
                    .testTag(option.testTag)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = if (options.size >= 4 || compact) 6.dp else 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = option.icon,
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.size(iconSize)
                    )
                    Spacer(modifier = Modifier.height(if (compact) 3.dp else 6.dp))
                    Text(
                        text = option.label,
                        fontSize = labelSize,
                        lineHeight = lineHeight,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = labelColor,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Native SwiftUI iOS 26/27 `Picker(..., selection: ...).pickerStyle(.segmented)` with Liquid Glass:
 * - Sleek recessed capsule track (38.dp compact / 40.dp standard inside an unclipped 48.dp touch host)
 * - Auto-fading hairline vertical dividers between inactive segments
 * - Crisp pure-white (Light) / luminous charcoal (Dark) floating capsule thumb at rest
 * - Unclipped Liquid Glass droplet lens while held, dragged, or gliding: velocity-coupled squash/stretch,
 *   chromatic edge refraction, curved inner glass bevel, rubber-band drag-to-scrub, and live label magnification
 */
@Composable
private fun <T> SwiftUiSegmentedPicker(
    options: List<SegmentedButtonOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val selectedIndex = options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)
    val optionsRef by rememberUpdatedState(options)
    val onSelectRef by rememberUpdatedState(onSelect)
    val selectedIndexRef by rememberUpdatedState(selectedIndex)

    val hostHeight = 48.dp
    val trackHeight = if (compact) 36.dp else 40.dp
    val trackInset = 3.dp
    val thumbHeight = trackHeight - trackInset * 2f

    val thumbPos = remember { Animatable(selectedIndex.toFloat()) }
    var isScrubbing by remember { mutableStateOf(false) }
    var isHolding by remember { mutableStateOf(false) }
    var dragSpeed by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(selectedIndex, isScrubbing) {
        if (!isScrubbing) {
            thumbPos.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = spring(
                    dampingRatio = 0.62f,
                    stiffness = 380f
                )
            )
        }
    }

    val currentPos = thumbPos.value
    val liveVelocity = if (isScrubbing) dragSpeed else abs(thumbPos.velocity)
    val speedFactor = (liveVelocity / 7.5f).coerceIn(0f, 1f)
    val isEngaged = isScrubbing || isHolding || abs(currentPos - selectedIndex.toFloat()) > 0.03f

    // SwiftUI 26/27 Liquid Glass thumb blooms outward past the track edges while held/scrubbed
    val targetScaleX = 1f + (if (isEngaged) 0.035f else 0f) + speedFactor * 0.10f
    val targetScaleY = 1f + (if (isEngaged) 0.14f else 0f) - speedFactor * 0.04f
    val lensScaleX by animateFloatAsState(
        targetValue = targetScaleX,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 460f),
        label = "swiftui_picker_sx"
    )
    val lensScaleY by animateFloatAsState(
        targetValue = targetScaleY,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 460f),
        label = "swiftui_picker_sy"
    )
    val lensClarity by animateFloatAsState(
        targetValue = if (isEngaged) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 440f),
        label = "swiftui_picker_clarity"
    )

    val labelSize = when {
        options.size >= 4 -> 12.sp
        compact -> 13.sp
        else -> 13.5.sp
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(hostHeight)
            .pointerInput(options.size) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val count = optionsRef.size
                    if (count <= 1) return@awaitEachGesture

                    val insetPx = with(density) { trackInset.toPx() }
                    val usableW = (size.width.toFloat() - insetPx * 2f).coerceAtLeast(1f)
                    val slotW = usableW / count

                    isHolding = true
                    var dragged = false
                    var lastX = down.position.x
                    var lastSlot = selectedIndexRef
                    val slop = viewConfiguration.touchSlop * 0.45f

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                dragSpeed = 0f
                                if (dragged) {
                                    val snapped = thumbPos.value.roundToInt().coerceIn(0, count - 1)
                                    if (snapped != selectedIndexRef) {
                                        onSelectRef(optionsRef[snapped].value)
                                    }
                                    coroutineScope.launch {
                                        thumbPos.animateTo(
                                            targetValue = snapped.toFloat(),
                                            animationSpec = spring(dampingRatio = 0.60f, stiffness = 380f)
                                        )
                                    }
                                }
                                break
                            }

                            val totalDx = change.position.x - down.position.x
                            if (!dragged && abs(totalDx) > slop) {
                                dragged = true
                                isScrubbing = true
                            }
                            if (dragged) {
                                val stepDx = change.position.x - lastX
                                lastX = change.position.x
                                dragSpeed = (abs(stepDx) / slotW) * 28f

                                val rawIndex = ((change.position.x - insetPx) / slotW) - 0.5f
                                val clamped = when {
                                    rawIndex < 0f -> rawIndex * 0.18f
                                    rawIndex > (count - 1).toFloat() ->
                                        (count - 1).toFloat() + (rawIndex - (count - 1).toFloat()) * 0.18f
                                    else -> rawIndex
                                }
                                coroutineScope.launch {
                                    thumbPos.snapTo(clamped)
                                }
                                val hovered = rawIndex.roundToInt().coerceIn(0, count - 1)
                                if (hovered != lastSlot) {
                                    lastSlot = hovered
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectRef(optionsRef[hovered].value)
                                }
                                change.consume()
                            }
                        }
                    } finally {
                        isHolding = false
                        isScrubbing = false
                        dragSpeed = 0f
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val innerTrackWidth = (maxWidth - trackInset * 2f).coerceAtLeast(1.dp)
        val slotWidth = innerTrackWidth / options.size
        val slotWidthPx = with(density) { slotWidth.toPx() }
        val trackInsetPx = with(density) { trackInset.toPx() }
        val thumbLeftPx = (trackInsetPx + slotWidthPx * currentPos).roundToInt()

        // Layer 1: Native SwiftUI recessed capsule track + auto-fading hairline vertical dividers
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(trackHeight)
                .clip(CircleShape)
                .drawWithCache {
                    val r = size.height * 0.5f
                    val corner = CornerRadius(r, r)
                    val trackFill = if (isDark) {
                        Color(0xFF767680).copy(alpha = 0.28f)
                    } else {
                        Color(0xFF767680).copy(alpha = 0.16f)
                    }
                    val topBevel = Brush.verticalGradient(
                        0.00f to Color.Black.copy(alpha = if (isDark) 0.22f else 0.06f),
                        0.26f to Color.Transparent,
                        0.82f to Color.Transparent,
                        1.00f to Color.White.copy(alpha = if (isDark) 0.08f else 0.26f)
                    )
                    val dividerBaseColor = if (isDark) {
                        Color.White.copy(alpha = 0.18f)
                    } else {
                        Color(0xFF3C3C43).copy(alpha = 0.22f)
                    }
                    val divW = 0.8.dp.toPx()
                    val divH = 15.dp.toPx()
                    val divRadius = CornerRadius(divW * 0.5f, divW * 0.5f)
                    val innerW = (size.width - trackInsetPx * 2f).coerceAtLeast(1f)
                    val segW = innerW / options.size

                    onDrawBehind {
                        drawRoundRect(color = trackFill, cornerRadius = corner)
                        drawRoundRect(brush = topBevel, cornerRadius = corner)

                        // Auto-fading SwiftUI vertical separators between inactive segments
                        for (i in 0 until options.lastIndex) {
                            val distLeft = abs(currentPos - i.toFloat())
                            val distRight = abs(currentPos - (i + 1).toFloat())
                            val minNeighborDist = minOf(distLeft, distRight)
                            val dividerAlpha = ((minNeighborDist - 0.65f) / 0.35f).coerceIn(0f, 1f)
                            if (dividerAlpha > 0.01f) {
                                val divX = trackInsetPx + segW * (i + 1) - divW * 0.5f
                                val divY = (size.height - divH) * 0.5f
                                drawRoundRect(
                                    color = dividerBaseColor.copy(alpha = dividerBaseColor.alpha * dividerAlpha),
                                    topLeft = Offset(divX, divY),
                                    size = Size(divW, divH),
                                    cornerRadius = divRadius
                                )
                            }
                        }
                    }
                }
        )

        // Layer 2: Unclipped native SwiftUI iOS 26/27 Liquid Glass selection capsule
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset(x = thumbLeftPx, y = 0) }
                .width(slotWidth)
                .height(thumbHeight)
                .graphicsLayer {
                    scaleX = lensScaleX
                    scaleY = lensScaleY
                }
                .shadow(
                    elevation = if (isEngaged) 10.dp else if (isDark) 4.dp else 3.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = if (isDark) 0.42f else if (isEngaged) 0.18f else 0.10f),
                    spotColor = Color.Black.copy(alpha = if (isDark) 0.48f else if (isEngaged) 0.22f else 0.14f)
                )
                .drawWithCache {
                    val r = size.height * 0.5f
                    val corner = CornerRadius(r, r)
                    val c = lensClarity.coerceIn(0f, 1f)
                    val outerStroke = 1.dp.toPx()
                    val innerStroke = 1.25.dp.toPx()
                    val bevelInset = 1.6.dp.toPx()
                    val disp = 0.85.dp.toPx() * c

                    val restAlpha = (1f - c * 0.86f).coerceIn(0.12f, 1f)
                    val restFill = if (isDark) {
                        Brush.verticalGradient(
                            0.0f to Color(0xFF424246).copy(alpha = restAlpha),
                            1.0f to Color(0xFF343438).copy(alpha = restAlpha)
                        )
                    } else {
                        Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = restAlpha),
                            1.0f to Color.White.copy(alpha = restAlpha)
                        )
                    }

                    // Crystal-clear Liquid Glass refraction dome while held or gliding
                    val glassLensBody = if (isDark) {
                        Brush.verticalGradient(
                            0.00f to Color.White.copy(alpha = 0.22f * c),
                            0.28f to Color.White.copy(alpha = 0.06f * c),
                            0.55f to Color.Transparent,
                            0.84f to Color.White.copy(alpha = 0.08f * c),
                            1.00f to Color.White.copy(alpha = 0.18f * c)
                        )
                    } else {
                        Brush.verticalGradient(
                            0.00f to Color.White.copy(alpha = 0.72f * c),
                            0.24f to Color(0xFFF4F7FF).copy(alpha = 0.26f * c),
                            0.55f to Color(0xFFEAF0FB).copy(alpha = 0.12f * c),
                            0.84f to Color.White.copy(alpha = 0.36f * c),
                            1.00f to Color.White.copy(alpha = 0.74f * c)
                        )
                    }

                    val innerBevel = Brush.verticalGradient(
                        0.00f to Color(0xFF1A2233).copy(alpha = (if (isDark) 0.24f else 0.11f) * c),
                        0.22f to Color.Transparent,
                        0.78f to Color.Transparent,
                        1.00f to Color(0xFF1A2233).copy(alpha = (if (isDark) 0.28f else 0.13f) * c)
                    )

                    val restRim = if (isDark) {
                        Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = 0.18f * (1f - c)),
                            0.5f to Color.White.copy(alpha = 0.05f * (1f - c)),
                            1.0f to Color.Black.copy(alpha = 0.12f * (1f - c))
                        )
                    } else {
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.05f * (1f - c)),
                            1.0f to Color.Black.copy(alpha = 0.08f * (1f - c))
                        )
                    }

                    val glassSpecularRim = Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = (if (isDark) 0.65f else 0.96f) * c),
                        0.5f to Color.White.copy(alpha = (if (isDark) 0.20f else 0.72f) * c),
                        1.0f to Color.White.copy(alpha = (if (isDark) 0.48f else 0.94f) * c)
                    )

                    val lightGlassEdge = Color(0xFF8C94A6).copy(alpha = 0.68f * c)
                    val chromaCyan = Color(0xFF5AC8FA).copy(alpha = (if (isDark) 0.34f else 0.24f) * c)
                    val chromaViolet = Color(0xFFAF52DE).copy(alpha = (if (isDark) 0.28f else 0.20f) * c)

                    onDrawBehind {
                        drawRoundRect(brush = restFill, cornerRadius = corner)
                        if (c < 0.98f) {
                            drawRoundRect(
                                brush = restRim,
                                topLeft = Offset(outerStroke * 0.5f, outerStroke * 0.5f),
                                size = Size(size.width - outerStroke, size.height - outerStroke),
                                cornerRadius = corner,
                                style = Stroke(width = 0.6.dp.toPx())
                            )
                        }
                        if (c > 0.01f) {
                            drawRoundRect(brush = glassLensBody, cornerRadius = corner)
                            drawRoundRect(brush = innerBevel, cornerRadius = corner)
                            drawRoundRect(
                                color = chromaCyan,
                                topLeft = Offset(outerStroke - disp, outerStroke - disp),
                                size = Size(size.width - outerStroke * 2f, size.height - outerStroke * 2f),
                                cornerRadius = corner,
                                style = Stroke(width = 0.85.dp.toPx())
                            )
                            drawRoundRect(
                                color = chromaViolet,
                                topLeft = Offset(outerStroke + disp, outerStroke + disp),
                                size = Size(size.width - outerStroke * 2f, size.height - outerStroke * 2f),
                                cornerRadius = corner,
                                style = Stroke(width = 0.85.dp.toPx())
                            )
                            drawRoundRect(
                                brush = glassSpecularRim,
                                topLeft = Offset(bevelInset, bevelInset),
                                size = Size(size.width - bevelInset * 2f, size.height - bevelInset * 2f),
                                cornerRadius = CornerRadius((r - bevelInset).coerceAtLeast(0f)),
                                style = Stroke(width = innerStroke)
                            )
                            if (!isDark) {
                                drawRoundRect(
                                    color = lightGlassEdge,
                                    topLeft = Offset(outerStroke * 0.5f, outerStroke * 0.5f),
                                    size = Size(size.width - outerStroke, size.height - outerStroke),
                                    cornerRadius = corner,
                                    style = Stroke(width = outerStroke)
                                )
                            }
                        }
                    }
                }
        )

        // Layer 3: Crisp single-line SwiftUI segment labels with live optical lens magnification
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(trackHeight)
                .padding(horizontal = trackInset),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, option ->
                val isSelected = option.value == selectedValue
                val proximity = (1f - abs(currentPos - index.toFloat())).coerceIn(0f, 1f)
                val opticalScale = 1f + 0.05f * proximity * lensClarity

                val inactiveText = if (isDark) Color.White.copy(alpha = 0.72f) else Color(0xFF3C3C43).copy(alpha = 0.82f)
                val activeText = if (isDark) Color.White else Color.Black
                val textColor = lerp(inactiveText, activeText, proximity)

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .semantics {
                            role = Role.RadioButton
                            selected = isSelected
                        }
                        .testTag(option.testTag)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                if (!isSelected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(option.value)
                                }
                            }
                        )
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = option.label,
                        fontSize = labelSize,
                        fontWeight = if (proximity > 0.5f) FontWeight.SemiBold else FontWeight.Medium,
                        letterSpacing = (-0.15).sp,
                        color = textColor,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.graphicsLayer {
                            scaleX = opticalScale
                            scaleY = opticalScale
                        }
                    )
                }
            }
        }
    }
}

