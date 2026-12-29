package com.example.ui.theme

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/**
 * Adaptive Modal Dialog ("GlassDialog" from liquidglass.onemorethink.dev in Liquid Glass mode,
 * Material 3 Expressive AlertDialog in KafeME mode).
 * Features a spring-blooming deep refractive glass body with chromatic Fresnel rim over a quiet scrim.
 */
@Composable
fun AdaptiveAppDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null
) {
    val liquid = isLiquidGlassStyle()
    if (!liquid) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            shape = RoundedCornerShape(30.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = icon,
            title = title,
            text = text,
            confirmButton = confirmButton,
            dismissButton = dismissButton,
            modifier = modifier
        )
        return
    }

    val isDark = LocalIsDarkTheme.current
    val visibleState = remember { MutableTransitionState(false) }
    LaunchedEffect(Unit) {
        visibleState.targetState = true
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dialogWindow != null) {
                dialogWindow.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                dialogWindow.attributes = dialogWindow.attributes.apply {
                    blurBehindRadius = 26
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isDark) Color.Black.copy(alpha = 0.46f) else Color(0xFF0A101C).copy(alpha = 0.30f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest
                )
                .padding(horizontal = 20.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visibleState = visibleState,
                enter = scaleIn(
                    initialScale = 0.90f,
                    animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f)
                ) + fadeIn(animationSpec = tween(160)),
                exit = scaleOut(targetScale = 0.94f) + fadeOut(animationSpec = tween(120))
            ) {
                val dialogShape = RoundedCornerShape(30.dp)
                Box(
                    modifier = modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .liquidGlassSurface(
                            shape = dialogShape,
                            isTinted = false,
                            isElevated = true,
                            lensClarity = 0.24f,
                            borderWidth = 1.25.dp
                        )
                        // Consume clicks inside the dialog body so backdrop tap does not dismiss it
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (icon != null) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                icon()
                            }
                        }

                        if (title != null) {
                            CompositionLocalProvider(
                                LocalContentColor provides MaterialTheme.colorScheme.onSurface
                            ) {
                                ProvideTextStyle(
                                    MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold)
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = if (icon != null) Alignment.Center else Alignment.CenterStart
                                    ) {
                                        title()
                                    }
                                }
                            }
                        }

                        if (text != null) {
                            CompositionLocalProvider(
                                LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant
                            ) {
                                ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f, fill = false)
                                    ) {
                                        text()
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (dismissButton != null) {
                                dismissButton()
                            }
                            confirmButton()
                        }
                    }
                }
            }
        }
    }
}

/**
 * Native SwiftUI iOS 26/27 Liquid Glass destructive confirmation alert (`.alert(..., role: .destructive)`):
 * - Compact centered frosted glass sheet (`34.dp` concentric corner radius) with crisp Fresnel rim
 * - Pure iOS centered bold title + clean muted description (no Android Material top icon chrome)
 * - Concentric side-by-side full-pill (`CircleShape`) buttons: translucent neutral Cancel pill left
 *   and luminous Apple System Red `.glassProminent` destructive confirmation pill right
 */
@Composable
fun SwiftUiDestructiveAlertDialog(
    title: String,
    message: String,
    confirmLabel: String,
    cancelLabel: String,
    onConfirm: () -> Unit,
    onDismissRequest: () -> Unit,
    confirmTestTag: String = "btn_confirm_delete",
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val appleRed = if (isDark) Color(0xFFFF453A) else Color(0xFFFF3B30)
    val appleRedDeep = if (isDark) Color(0xFFD92B20) else Color(0xFFE0281E)
    val visibleState = remember { MutableTransitionState(false) }
    LaunchedEffect(Unit) {
        visibleState.targetState = true
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isDark) Color.Black.copy(alpha = 0.48f)
                    else Color(0xFF0A101C).copy(alpha = 0.24f)
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest
                )
                .padding(horizontal = 32.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visibleState = visibleState,
                enter = scaleIn(
                    initialScale = 0.88f,
                    animationSpec = spring(dampingRatio = 0.70f, stiffness = 480f)
                ) + fadeIn(animationSpec = tween(150)),
                exit = scaleOut(targetScale = 0.94f) + fadeOut(animationSpec = tween(110))
            ) {
                val alertShape = RoundedCornerShape(34.dp)
                val frostedBackdrop = if (isDark) {
                    Color(0xFF1C1E26).copy(alpha = 0.88f)
                } else {
                    Color(0xFFF8F9FC).copy(alpha = 0.92f)
                }

                Column(
                    modifier = modifier
                        .fillMaxWidth()
                        .widthIn(max = 316.dp)
                        .clip(alertShape)
                        .background(frostedBackdrop)
                        .liquidGlassSurface(
                            shape = alertShape,
                            isTinted = false,
                            isElevated = true,
                            lensClarity = 0f,
                            borderWidth = 1.25.dp
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .padding(start = 18.dp, end = 18.dp, top = 24.dp, bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            lineHeight = 23.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.25).sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            lineHeight = 19.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    Spacer(modifier = Modifier.height(22.dp))

                    // Concentric iOS 26/27 side-by-side full-pill glass action buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left: Neutral frosted glass Cancel pill
                        val cancelInteraction = remember { MutableInteractionSource() }
                        val cancelPressed by cancelInteraction.collectIsPressedAsState()
                        val cancelScale by animateFloatAsState(
                            targetValue = if (cancelPressed) 1.04f else 1f,
                            animationSpec = spring(dampingRatio = 0.56f, stiffness = 540f),
                            label = "swiftui_alert_cancel_scale"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .graphicsLayer {
                                    scaleX = cancelScale
                                    scaleY = cancelScale
                                }
                                .clip(CircleShape)
                                .background(
                                    if (isDark) {
                                        Color.White.copy(alpha = if (cancelPressed) 0.22f else 0.13f)
                                    } else {
                                        Color(0xFF787880).copy(alpha = if (cancelPressed) 0.22f else 0.14f)
                                    }
                                )
                                .clickable(
                                    interactionSource = cancelInteraction,
                                    indication = ripple(bounded = true),
                                    role = Role.Button,
                                    onClick = onDismissRequest
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = cancelLabel,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }

                        // Right: Prominent glassy Apple System Red Delete pill
                        val confirmInteraction = remember { MutableInteractionSource() }
                        val confirmPressed by confirmInteraction.collectIsPressedAsState()
                        val confirmScale by animateFloatAsState(
                            targetValue = if (confirmPressed) 1.04f else 1f,
                            animationSpec = spring(dampingRatio = 0.56f, stiffness = 540f),
                            label = "swiftui_alert_confirm_scale"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .graphicsLayer {
                                    scaleX = confirmScale
                                    scaleY = confirmScale
                                }
                                .clip(CircleShape)
                                .drawWithCache {
                                    val strokePx = 1.25.dp.toPx()
                                    val cornerR = CornerRadius(size.height / 2f, size.height / 2f)
                                    val redBody = Brush.linearGradient(
                                        colors = listOf(
                                            appleRed.copy(alpha = if (confirmPressed) 0.80f else 0.90f),
                                            appleRedDeep.copy(alpha = if (confirmPressed) 0.72f else 0.82f)
                                        ),
                                        start = Offset(0f, 0f),
                                        end = Offset(size.width, size.height)
                                    )
                                    val redSheen = Brush.verticalGradient(
                                        0.00f to Color.White.copy(alpha = 0.34f),
                                        0.30f to Color.Transparent,
                                        0.85f to Color.Transparent,
                                        1.00f to Color.White.copy(alpha = 0.18f)
                                    )
                                    val redRim = Brush.linearGradient(
                                        colorStops = arrayOf(
                                            0.00f to Color.White.copy(alpha = 0.68f),
                                            0.45f to appleRed.copy(alpha = 0.45f),
                                            1.00f to Color.White.copy(alpha = 0.42f)
                                        ),
                                        start = Offset(0f, 0f),
                                        end = Offset(size.width, size.height)
                                    )
                                    onDrawBehind {
                                        drawRoundRect(brush = redBody, cornerRadius = cornerR)
                                        drawRoundRect(brush = redSheen, cornerRadius = cornerR)
                                        drawRoundRect(
                                            brush = redRim,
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
                                .testTag(confirmTestTag)
                                .clickable(
                                    interactionSource = confirmInteraction,
                                    indication = ripple(bounded = true, color = Color.White),
                                    role = Role.Button,
                                    onClick = onConfirm
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = confirmLabel,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Adaptive Dropdown Menu ("GlassDropdownMenu" from liquidglass.onemorethink.dev in Liquid Glass mode):
 * Swells cleanly out of the trigger button as one unified body of refractive glass.
 */
@Composable
fun AdaptiveDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: androidx.compose.ui.unit.DpOffset = androidx.compose.ui.unit.DpOffset.Zero,
    content: @Composable ColumnScope.() -> Unit
) {
    val liquid = isLiquidGlassStyle()
    if (!liquid) {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            offset = offset,
            shape = RoundedCornerShape(20.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = modifier,
            content = content
        )
        return
    }

    val isDark = LocalIsDarkTheme.current
    val density = LocalDensity.current
    val visibleState = remember { MutableTransitionState(false) }
    visibleState.targetState = expanded

    if (visibleState.currentState || visibleState.targetState) {
        val offsetY = with(density) { 54.dp.roundToPx() }
        Popup(
            alignment = Alignment.TopEnd,
            offset = IntOffset(x = 0, y = offsetY),
            onDismissRequest = onDismissRequest,
            properties = PopupProperties(focusable = true)
        ) {
            AnimatedVisibility(
                visibleState = visibleState,
                enter = scaleIn(
                    initialScale = 0.72f,
                    transformOrigin = TransformOrigin(0.92f, 0.05f),
                    animationSpec = spring(dampingRatio = 0.64f, stiffness = 480f)
                ) + fadeIn(animationSpec = tween(140)),
                exit = scaleOut(
                    targetScale = 0.84f,
                    transformOrigin = TransformOrigin(0.92f, 0.05f),
                    animationSpec = tween(110)
                ) + fadeOut(animationSpec = tween(110))
            ) {
                val menuShape = RoundedCornerShape(24.dp)
                val frostedBackdrop = if (isDark) {
                    Color(0xFF141821).copy(alpha = 0.84f)
                } else {
                    Color(0xFFF7F8FC).copy(alpha = 0.88f)
                }
                Column(
                    modifier = modifier
                        .widthIn(min = 216.dp, max = 280.dp)
                        .shadow(
                            elevation = if (isDark) 22.dp else 14.dp,
                            shape = menuShape,
                            ambientColor = Color.Black.copy(alpha = 0.65f),
                            spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                        )
                        .clip(menuShape)
                        .background(frostedBackdrop)
                        .liquidGlassSurface(
                            shape = menuShape,
                            isTinted = false,
                            isElevated = true,
                            lensClarity = 0f,
                            borderWidth = 1.25.dp
                        )
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    content = content
                )
            }
        }
    }
}

/**
 * Adaptive Dropdown Menu Item with a refractive tinted glass highlight pill for selected/pressed items.
 */
@Composable
fun AdaptiveDropdownMenuItem(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    val liquid = isLiquidGlassStyle()
    if (!liquid) {
        DropdownMenuItem(
            text = {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            trailingIcon = trailingIcon,
            onClick = onClick,
            modifier = modifier
        )
        return
    }

    val isDark = LocalIsDarkTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val itemScale by animateFloatAsState(
        targetValue = if (pressed) 1.03f else 1f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 520f),
        label = "glass_menu_item_swell"
    )
    val itemShape = RoundedCornerShape(14.dp)
    val rowBg = when {
        pressed -> if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
        selected -> if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.045f)
        else -> Color.Transparent
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = itemScale
                scaleY = itemScale
            }
            .clip(itemShape)
            .background(rowBg)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (trailingIcon != null) {
            trailingIcon()
        }
    }
}

/**
 * Adaptive SnackbarHost rendering a floating frosted glass capsule toast in Liquid Glass mode.
 */
@Composable
fun AdaptiveSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    val liquid = isLiquidGlassStyle()
    val isDark = LocalIsDarkTheme.current
    if (!liquid) {
        SnackbarHost(hostState = hostState, modifier = modifier)
        return
    }

    SnackbarHost(
        hostState = hostState,
        modifier = modifier
    ) { data ->
        Box(
            modifier = Modifier
                .shadow(
                    elevation = if (isDark) 18.dp else 10.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.6f),
                    spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                )
                .liquidGlassSurface(
                    shape = CircleShape,
                    isTinted = false,
                    isElevated = true,
                    lensClarity = 0.14f,
                    borderWidth = 1.2.dp
                )
                .padding(horizontal = 20.dp, vertical = 13.dp)
        ) {
            Text(
                text = data.visuals.message,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
