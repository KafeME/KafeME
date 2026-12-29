package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.engine.rememberControlHaptics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.DiamondActionKey
import com.example.data.model.DiamondButtonMapping
import com.example.data.model.DiamondSlot
import com.example.data.model.EmulatorSettings
import com.example.engine.AmbientEdgeFrames
import com.example.engine.J2meKeyCode
import com.example.engine.JoystickSector
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import com.example.data.model.JoystickStyle
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Material 3 Expressive Portrait 240x320 Control Deck:
 * - Top row: Material tonal pill L softkey, circular ⋮ menu button, circular ⌨ keyboard button, and R softkey
 * - Left: Sculpted Material 3 Expressive 8-way D-pad/joystick (2,4,6,8 + diagonals 1,3,7,9)
 * - Right: Material 3 Expressive morphing diamond action cluster: Top=*, Left=5, Right=0, Bottom=#
 */
@Composable
fun PortraitControlDeck(
    theme: ResolvedControlTheme,
    settings: EmulatorSettings,
    pressedKeys: Set<Int>,
    onKeyDown: (Int) -> Unit,
    onKeyUp: (Int) -> Unit,
    onOpenMenu: () -> Unit,
    onToggleKeyboard: () -> Unit = {},
    isKeyboardOpen: Boolean = false,
    modifier: Modifier = Modifier,
    edgeBitmap: Bitmap? = null,
    edgeRevision: Long = 0L,
    ambientEdgeFramesFlow: StateFlow<AmbientEdgeFrames>? = null,
    onMenuButtonBoundsChanged: ((Rect) -> Unit)? = null,
    onKeyboardButtonBoundsChanged: ((Rect) -> Unit)? = null,
    menuButtonAlpha: Float = 1f
) {
    AmbientControlBackdrop(
        theme = theme,
        isLiveAmbient = settings.liveAmbientTheme,
        edgeBitmap = edgeBitmap,
        edgeRevision = edgeRevision,
        ambientEdgeFramesFlow = ambientEdgeFramesFlow,
        edgeDirection = AmbientEdgeDirection.TOP_SEAM,
        ambientIntensity = settings.ambientIntensity,
        ambientBlur = settings.ambientBlur,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(top = 10.dp, bottom = 10.dp)
                .then(if (settings.controlOpacity < 0.999f) Modifier.alpha(settings.controlOpacity) else Modifier),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Softkey Row: L | ⋮ (three-dot menu) | ⌨/✕ (keyboard) | R
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MaterialSoftKeyPill(
                    label = "L",
                    theme = theme,
                    isPressed = J2meKeyCode.KEY_SOFT_LEFT in pressedKeys,
                    hapticEnabled = settings.hapticFeedback,
                    onPress = { onKeyDown(J2meKeyCode.KEY_SOFT_LEFT) },
                    onRelease = { onKeyUp(J2meKeyCode.KEY_SOFT_LEFT) },
                    contentDesc = stringResource(R.string.cd_softkey_left),
                    testTag = "btn_soft_left",
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                )
                MaterialCenterMenuButton(
                    theme = theme,
                    hapticEnabled = settings.hapticFeedback,
                    onClick = onOpenMenu,
                    contentDesc = stringResource(R.string.cd_quick_menu),
                    testTag = "btn_emulator_menu",
                    modifier = Modifier
                        .size(48.dp)
                        .then(if (menuButtonAlpha < 0.999f) Modifier.alpha(menuButtonAlpha) else Modifier)
                        .onGloballyPositioned { coords ->
                            onMenuButtonBoundsChanged?.invoke(coords.boundsInRoot())
                        }
                )
                MaterialKeyboardButton(
                    theme = theme,
                    hapticEnabled = settings.hapticFeedback,
                    isActive = isKeyboardOpen,
                    onClick = onToggleKeyboard,
                    contentDesc = if (isKeyboardOpen) stringResource(R.string.action_close) else stringResource(R.string.cd_keyboard),
                    testTag = "btn_emulator_keyboard",
                    modifier = Modifier
                        .size(48.dp)
                        .onGloballyPositioned { coords ->
                            onKeyboardButtonBoundsChanged?.invoke(coords.boundsInRoot())
                        }
                )
                MaterialSoftKeyPill(
                    label = "R",
                    theme = theme,
                    isPressed = J2meKeyCode.KEY_SOFT_RIGHT in pressedKeys,
                    hapticEnabled = settings.hapticFeedback,
                    onPress = { onKeyDown(J2meKeyCode.KEY_SOFT_RIGHT) },
                    onRelease = { onKeyUp(J2meKeyCode.KEY_SOFT_RIGHT) },
                    contentDesc = stringResource(R.string.cd_softkey_right),
                    testTag = "btn_soft_right",
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                )
            }

            // Main Control Deck Safe Area strictly below L | ⋮ | R
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 6.dp, start = 14.dp, end = 14.dp)
            ) {
                val resolved = ControlLayoutSolver.resolvePortrait(
                    layout = settings.portraitLayout,
                    safeW = maxWidth.value,
                    safeH = maxHeight.value
                )

                KafeMeJoystick(
                    style = settings.joystickStyle,
                    theme = theme,
                    pressedKeys = pressedKeys,
                    showHints = settings.showJoystickKeyHints,
                    hapticEnabled = settings.hapticFeedback,
                    onKeyDown = onKeyDown,
                    onKeyUp = onKeyUp,
                    modifier = Modifier
                        .offset(x = resolved.joystick.left.dp, y = resolved.joystick.top.dp)
                        .size(resolved.joystick.size.dp)
                )

                MaterialDiamondActionCluster(
                    theme = theme,
                    mapping = settings.portraitLayout.actionButtons,
                    pressedKeys = pressedKeys,
                    hapticEnabled = settings.hapticFeedback,
                    onKeyDown = onKeyDown,
                    onKeyUp = onKeyUp,
                    buttonSize = (resolved.actionCluster.size / ControlLayoutSolver.DIAMOND_CLUSTER_RATIO).dp,
                    modifier = Modifier.offset(
                        x = resolved.actionCluster.left.dp,
                        y = resolved.actionCluster.top.dp
                    )
                )
            }
        }
    }
}

/**
 * Material 3 Expressive Landscape 320x240 Left Panel:
 * L softkey + ⋮ menu at top (same combined width as R on the right) + safe area below
 * holding Joystick (default) or Action Cluster (when swapped).
 */
@Composable
fun LandscapeLeftControlPanel(
    theme: ResolvedControlTheme,
    settings: EmulatorSettings,
    pressedKeys: Set<Int>,
    onKeyDown: (Int) -> Unit,
    onKeyUp: (Int) -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier,
    startInset: Dp = 0.dp,
    edgeBitmap: Bitmap? = null,
    edgeRevision: Long = 0L,
    ambientEdgeFramesFlow: StateFlow<AmbientEdgeFrames>? = null,
    onMenuButtonBoundsChanged: ((Rect) -> Unit)? = null,
    menuButtonAlpha: Float = 1f
) {
    val landscapeLayout = settings.landscapeLayout
    val showActionHere = landscapeLayout.swapSides

    AmbientControlBackdrop(
        theme = theme,
        isLiveAmbient = settings.liveAmbientTheme,
        edgeBitmap = edgeBitmap,
        edgeRevision = edgeRevision,
        ambientEdgeFramesFlow = ambientEdgeFramesFlow,
        edgeDirection = AmbientEdgeDirection.RIGHT_SEAM,
        ambientIntensity = settings.ambientIntensity,
        ambientBlur = settings.ambientBlur,
        modifier = modifier.fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Vertical))
                .padding(start = startInset)
                .padding(vertical = 12.dp, horizontal = 10.dp)
                .then(if (settings.controlOpacity < 0.999f) Modifier.alpha(settings.controlOpacity) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MaterialSoftKeyPill(
                    label = "L",
                    theme = theme,
                    isPressed = J2meKeyCode.KEY_SOFT_LEFT in pressedKeys,
                    hapticEnabled = settings.hapticFeedback,
                    onPress = { onKeyDown(J2meKeyCode.KEY_SOFT_LEFT) },
                    onRelease = { onKeyUp(J2meKeyCode.KEY_SOFT_LEFT) },
                    contentDesc = stringResource(R.string.cd_softkey_left),
                    testTag = "btn_soft_left_land",
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                )
                MaterialCenterMenuButton(
                    theme = theme,
                    hapticEnabled = settings.hapticFeedback,
                    onClick = onOpenMenu,
                    contentDesc = stringResource(R.string.cd_quick_menu),
                    testTag = "btn_emulator_menu",
                    modifier = Modifier
                        .size(48.dp)
                        .then(if (menuButtonAlpha < 0.999f) Modifier.alpha(menuButtonAlpha) else Modifier)
                        .onGloballyPositioned { coords ->
                            onMenuButtonBoundsChanged?.invoke(coords.boundsInRoot())
                        }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                val target = if (showActionHere) ControlGroupTarget.ACTION_CLUSTER else ControlGroupTarget.JOYSTICK
                val box = ControlLayoutSolver.resolveLandscapeControl(
                    layout = landscapeLayout,
                    target = target,
                    safeW = maxWidth.value,
                    safeH = maxHeight.value
                )
                if (showActionHere) {
                    MaterialDiamondActionCluster(
                        theme = theme,
                        mapping = landscapeLayout.actionButtons,
                        pressedKeys = pressedKeys,
                        hapticEnabled = settings.hapticFeedback,
                        onKeyDown = onKeyDown,
                        onKeyUp = onKeyUp,
                        buttonSize = (box.size / ControlLayoutSolver.DIAMOND_CLUSTER_RATIO).dp,
                        modifier = Modifier.offset(x = box.left.dp, y = box.top.dp)
                    )
                } else {
                    KafeMeJoystick(
                        style = settings.joystickStyle,
                        theme = theme,
                        pressedKeys = pressedKeys,
                        showHints = settings.showJoystickKeyHints,
                        hapticEnabled = settings.hapticFeedback,
                        onKeyDown = onKeyDown,
                        onKeyUp = onKeyUp,
                        modifier = Modifier
                            .offset(x = box.left.dp, y = box.top.dp)
                            .size(box.size.dp)
                    )
                }
            }
        }
    }
}

/**
 * Material 3 Expressive Landscape 320x240 Right Panel:
 * ⌨ keyboard button + R softkey at top (exact mirror of L + ⋮ on the left) + symmetric safe area
 * below holding Action Cluster (default) or Joystick (when swapped).
 */
@Composable
fun LandscapeRightControlPanel(
    theme: ResolvedControlTheme,
    settings: EmulatorSettings,
    pressedKeys: Set<Int>,
    onKeyDown: (Int) -> Unit,
    onKeyUp: (Int) -> Unit,
    onToggleKeyboard: () -> Unit = {},
    isKeyboardOpen: Boolean = false,
    modifier: Modifier = Modifier,
    endInset: Dp = 0.dp,
    edgeBitmap: Bitmap? = null,
    edgeRevision: Long = 0L,
    ambientEdgeFramesFlow: StateFlow<AmbientEdgeFrames>? = null,
    onKeyboardButtonBoundsChanged: ((Rect) -> Unit)? = null
) {
    val landscapeLayout = settings.landscapeLayout
    val showJoystickHere = landscapeLayout.swapSides

    AmbientControlBackdrop(
        theme = theme,
        isLiveAmbient = settings.liveAmbientTheme,
        edgeBitmap = edgeBitmap,
        edgeRevision = edgeRevision,
        ambientEdgeFramesFlow = ambientEdgeFramesFlow,
        edgeDirection = AmbientEdgeDirection.LEFT_SEAM,
        ambientIntensity = settings.ambientIntensity,
        ambientBlur = settings.ambientBlur,
        modifier = modifier.fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Vertical))
                .padding(end = endInset)
                .padding(vertical = 12.dp, horizontal = 10.dp)
                .then(if (settings.controlOpacity < 0.999f) Modifier.alpha(settings.controlOpacity) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MaterialKeyboardButton(
                    theme = theme,
                    hapticEnabled = settings.hapticFeedback,
                    isActive = isKeyboardOpen,
                    onClick = onToggleKeyboard,
                    contentDesc = if (isKeyboardOpen) stringResource(R.string.action_close) else stringResource(R.string.cd_keyboard),
                    testTag = "btn_emulator_keyboard_land",
                    modifier = Modifier
                        .size(48.dp)
                        .onGloballyPositioned { coords ->
                            onKeyboardButtonBoundsChanged?.invoke(coords.boundsInRoot())
                        }
                )
                MaterialSoftKeyPill(
                    label = "R",
                    theme = theme,
                    isPressed = J2meKeyCode.KEY_SOFT_RIGHT in pressedKeys,
                    hapticEnabled = settings.hapticFeedback,
                    onPress = { onKeyDown(J2meKeyCode.KEY_SOFT_RIGHT) },
                    onRelease = { onKeyUp(J2meKeyCode.KEY_SOFT_RIGHT) },
                    contentDesc = stringResource(R.string.cd_softkey_right),
                    testTag = "btn_soft_right_land",
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                val target = if (showJoystickHere) ControlGroupTarget.JOYSTICK else ControlGroupTarget.ACTION_CLUSTER
                val box = ControlLayoutSolver.resolveLandscapeControl(
                    layout = landscapeLayout,
                    target = target,
                    safeW = maxWidth.value,
                    safeH = maxHeight.value
                )
                if (showJoystickHere) {
                    KafeMeJoystick(
                        style = settings.joystickStyle,
                        theme = theme,
                        pressedKeys = pressedKeys,
                        showHints = settings.showJoystickKeyHints,
                        hapticEnabled = settings.hapticFeedback,
                        onKeyDown = onKeyDown,
                        onKeyUp = onKeyUp,
                        modifier = Modifier
                            .offset(x = box.left.dp, y = box.top.dp)
                            .size(box.size.dp)
                    )
                } else {
                    MaterialDiamondActionCluster(
                        theme = theme,
                        mapping = landscapeLayout.actionButtons,
                        pressedKeys = pressedKeys,
                        hapticEnabled = settings.hapticFeedback,
                        onKeyDown = onKeyDown,
                        onKeyUp = onKeyUp,
                        buttonSize = (box.size / ControlLayoutSolver.DIAMOND_CLUSTER_RATIO).dp,
                        modifier = Modifier.offset(x = box.left.dp, y = box.top.dp)
                    )
                }
            }
        }
    }
}

/**
 * Draws a physical 3D keycap that sits raised above a fixed base socket at rest (pressProgress = 0f)
 * and plunges vertically down into its socket with inverted concave lighting when pressed (pressProgress = 1f),
 * keeping its exact shape and tonal color without Material ripple/morph/flash effects.
 */
internal fun DrawScope.drawPhysical3DKeycap(
    topLeft: Offset,
    keySize: Size,
    cornerRadius: CornerRadius,
    faceColor: Color,
    outlineColor: Color,
    pressProgress: Float,
    pressedColor: Color? = null
) {
    val p = pressProgress.coerceIn(0f, 1f)
    val maxTravel = 3.8.dp.toPx()
    val pressOffsetY = maxTravel * p
    val baseTopLeft = Offset(topLeft.x, topLeft.y + maxTravel)
    val faceTopLeft = Offset(topLeft.x, topLeft.y + pressOffsetY)

    // 1. Grounded contact shadow beneath the fixed 3D socket
    val shadowAlpha = 0.48f * (1f - p * 0.45f)
    drawRoundRect(
        color = Color.Black.copy(alpha = shadowAlpha),
        topLeft = Offset(baseTopLeft.x, baseTopLeft.y + (1.6.dp.toPx() * (1f - p * 0.6f))),
        size = keySize,
        cornerRadius = cornerRadius
    )

    // 2. Fixed 3D extruded keycap wall (visible when raised, collapses smoothly as cap plunges)
    val wallColor = lerp(faceColor, Color.Black, 0.46f)
    val wallHighlight = lerp(faceColor, Color.Black, 0.28f)
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(wallHighlight, wallColor),
            startY = faceTopLeft.y,
            endY = baseTopLeft.y + keySize.height
        ),
        topLeft = baseTopLeft,
        size = keySize,
        cornerRadius = cornerRadius
    )
    // Outer seam around the 3D wall so the button stays cleanly separated from any live ambient color
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.46f),
        topLeft = baseTopLeft,
        size = keySize,
        cornerRadius = cornerRadius,
        style = Stroke(width = 1.6.dp.toPx())
    )

    // 3. Keycap top face: raised convex top-lit gradient at rest -> deepened concave shading with preset tint when pressed
    val depressedFace = if (pressedColor != null) {
        lerp(lerp(faceColor, Color.Black, 0.12f), pressedColor, 0.24f)
    } else {
        lerp(faceColor, Color.Black, 0.14f)
    }
    val pressedBaseFace = lerp(faceColor, depressedFace, p)
    val raisedTop = lerp(pressedBaseFace, Color.White, 0.12f)
    val raisedBottom = lerp(pressedBaseFace, Color.Black, 0.12f)
    val sunkenTop = lerp(pressedBaseFace, Color.Black, 0.18f)
    val sunkenBottom = lerp(pressedBaseFace, Color.White, 0.05f)

    val faceGradTop = lerp(raisedTop, sunkenTop, p)
    val faceGradBottom = lerp(raisedBottom, sunkenBottom, p)

    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(faceGradTop, pressedBaseFace, faceGradBottom),
            startY = faceTopLeft.y,
            endY = faceTopLeft.y + keySize.height
        ),
        topLeft = faceTopLeft,
        size = keySize,
        cornerRadius = cornerRadius
    )

    // 4. Crisp dark silhouette rim around the moving keycap edge
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.40f),
        topLeft = faceTopLeft,
        size = keySize,
        cornerRadius = cornerRadius,
        style = Stroke(width = 1.6.dp.toPx())
    )

    // 5. 3D beveled border: flips from raised top-lit bevel (light top / dark bottom)
    //    to depressed inset bevel (dark top / subtle light bottom) on press
    val topBevel = lerp(
        Color.White.copy(alpha = 0.50f),
        Color.Black.copy(alpha = 0.52f),
        p
    )
    val midBevel = lerp(outlineColor, Color.White, 0.18f * (1f - p)).copy(alpha = 0.72f)
    val bottomBevel = lerp(
        Color.Black.copy(alpha = 0.44f),
        Color.White.copy(alpha = 0.24f),
        p
    )
    val inset = 0.9.dp.toPx()
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(topBevel, midBevel, bottomBevel),
            startY = faceTopLeft.y,
            endY = faceTopLeft.y + keySize.height
        ),
        topLeft = Offset(faceTopLeft.x + inset, faceTopLeft.y + inset),
        size = Size(
            (keySize.width - inset * 2f).coerceAtLeast(1f),
            (keySize.height - inset * 2f).coerceAtLeast(1f)
        ),
        cornerRadius = CornerRadius(
            (cornerRadius.x - inset).coerceAtLeast(0f),
            (cornerRadius.y - inset).coerceAtLeast(0f)
        ),
        style = Stroke(width = 1.6.dp.toPx())
    )
}

@Composable
internal fun MaterialKeyboardButton(
    theme: ResolvedControlTheme,
    hapticEnabled: Boolean,
    isActive: Boolean,
    onClick: () -> Unit,
    contentDesc: String,
    testTag: String,
    modifier: Modifier = Modifier,
    interactive: Boolean = true
) {
    MaterialCenterMenuButton(
        theme = theme,
        hapticEnabled = hapticEnabled,
        onClick = onClick,
        contentDesc = contentDesc,
        testTag = testTag,
        modifier = modifier,
        interactive = interactive,
        icon = if (isActive) androidx.compose.material.icons.Icons.Rounded.Close else Icons.Rounded.Keyboard,
        isActive = isActive,
        animateIconRotation = true
    )
}

@Composable
internal fun MaterialCenterMenuButton(
    theme: ResolvedControlTheme,
    hapticEnabled: Boolean,
    onClick: () -> Unit,
    contentDesc: String,
    testTag: String,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    icon: ImageVector = Icons.Rounded.MoreVert,
    isActive: Boolean = false,
    animateIconRotation: Boolean = false
) {
    val controlHaptics = rememberControlHaptics()
    val onClickRef by rememberUpdatedState(onClick)
    val hapticRef by rememberUpdatedState(hapticEnabled)
    var isPressed by remember { mutableStateOf(false) }

    val pressProgress by animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 1400f),
        label = "menu_3d_press"
    )

    val faceColor = if (isActive) {
        lerp(theme.buttonSurface, theme.accent, 0.28f)
    } else {
        theme.buttonSurface
    }
    val outlineColor = if (isActive) theme.accent else theme.outline
    val iconTint = if (isActive) {
        lerp(theme.onButton, theme.accent, 0.32f)
    } else {
        theme.onButton
    }

    Box(
        modifier = modifier
            .testTag(testTag)
            .semantics { contentDescription = contentDesc }
            .then(
                if (interactive) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            isPressed = true
                            if (hapticRef) controlHaptics.triggerButtonPress()
                            val up = waitForUpOrCancellation()
                            isPressed = false
                            if (up != null) {
                                onClickRef()
                            }
                        }
                    }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val lipReserve = 4.dp.toPx()
            val keySide = (size.minDimension - lipReserve).coerceAtLeast(1f)
            val left = (size.width - keySide) / 2f
            val r = keySide / 2f
            drawPhysical3DKeycap(
                topLeft = Offset(left, 0f),
                keySize = Size(keySide, keySide),
                cornerRadius = CornerRadius(r, r),
                faceColor = faceColor,
                outlineColor = outlineColor,
                pressProgress = pressProgress,
                pressedColor = theme.buttonPressed
            )
        }
        if (animateIconRotation) {
            val rotation by animateFloatAsState(
                targetValue = if (isActive) 90f else 0f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
                label = "kbd_icon_rotate"
            )
            androidx.compose.animation.AnimatedContent(
                targetState = icon,
                transitionSpec = {
                    (androidx.compose.animation.fadeIn(
                        animationSpec = androidx.compose.animation.core.tween(160)
                    ) + androidx.compose.animation.scaleIn(
                        initialScale = 0.62f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f)
                    )) togetherWith (androidx.compose.animation.fadeOut(
                        animationSpec = androidx.compose.animation.core.tween(120)
                    ) + androidx.compose.animation.scaleOut(
                        targetScale = 0.62f,
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f)
                    ))
                },
                label = "kbd_to_close_icon",
                modifier = Modifier.offset(y = (-2f + 3.6f * pressProgress).dp)
            ) { targetIcon ->
                Icon(
                    imageVector = targetIcon,
                    contentDescription = null,
                    tint = iconTint.copy(alpha = 1f - 0.12f * pressProgress),
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer {
                            rotationZ = if (isActive) rotation - 90f else rotation
                        }
                )
            }
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint.copy(alpha = 1f - 0.12f * pressProgress),
                modifier = Modifier
                    .size(22.dp)
                    .offset(y = (-2f + 3.6f * pressProgress).dp)
            )
        }
    }
}

@Composable
internal fun MaterialSoftKeyPill(
    label: String,
    theme: ResolvedControlTheme,
    isPressed: Boolean,
    hapticEnabled: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    contentDesc: String,
    testTag: String,
    modifier: Modifier = Modifier,
    interactive: Boolean = true
) {
    val controlHaptics = rememberControlHaptics()
    val onPressRef by rememberUpdatedState(onPress)
    val onReleaseRef by rememberUpdatedState(onRelease)
    val hapticRef by rememberUpdatedState(hapticEnabled)

    val pressProgress by animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 1400f),
        label = "softkey_3d_press"
    )

    Box(
        modifier = modifier
            .testTag(testTag)
            .semantics { contentDescription = contentDesc }
            .then(
                if (interactive) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            if (hapticRef) controlHaptics.triggerButtonPress()
                            onPressRef()
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        change.consume()
                                        break
                                    }
                                    change.consume()
                                }
                            } finally {
                                onReleaseRef()
                            }
                        }
                    }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val lipReserve = 4.dp.toPx()
            val keyH = (size.height - lipReserve).coerceAtLeast(1f)
            val r = keyH / 2f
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
        Text(
            text = label,
            fontFamily = SpaceGroteskFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 17.sp,
            color = theme.onButton.copy(alpha = 1f - 0.12f * pressProgress),
            modifier = Modifier.offset(y = (-2f + 3.6f * pressProgress).dp)
        )
    }
}

/**
 * Dispatches between the classic 8-way button ring ([JoystickStyle.BUTTONS]) and the
 * modern Android-game-style analog thumbstick ([JoystickStyle.FULL_JOYSTICK]).
 */
@Composable
internal fun KafeMeJoystick(
    style: JoystickStyle,
    theme: ResolvedControlTheme,
    pressedKeys: Set<Int>,
    showHints: Boolean,
    hapticEnabled: Boolean,
    onKeyDown: (Int) -> Unit,
    onKeyUp: (Int) -> Unit,
    modifier: Modifier = Modifier,
    interactive: Boolean = true
) {
    when (style) {
        JoystickStyle.BUTTONS -> MaterialEightWayJoystick(
            theme = theme,
            pressedKeys = pressedKeys,
            showHints = showHints,
            hapticEnabled = hapticEnabled,
            onKeyDown = onKeyDown,
            onKeyUp = onKeyUp,
            modifier = modifier,
            interactive = interactive
        )
        JoystickStyle.FULL_JOYSTICK -> MaterialAnalogThumbstick(
            theme = theme,
            pressedKeys = pressedKeys,
            hapticEnabled = hapticEnabled,
            onKeyDown = onKeyDown,
            onKeyUp = onKeyUp,
            modifier = modifier,
            interactive = interactive
        )
    }
}

private fun resolveJoystickSectorFromVector(dx: Float, dy: Float, deadzone: Float): JoystickSector? {
    val dist = hypot(dx, dy)
    if (dist < deadzone) return null
    val deg = atan2(dy.toDouble(), dx.toDouble()) * (180.0 / PI)
    return when {
        deg >= -157.5 && deg < -112.5 -> JoystickSector.UP_LEFT      // 1
        deg >= -112.5 && deg < -67.5 -> JoystickSector.UP            // 2
        deg >= -67.5 && deg < -22.5 -> JoystickSector.UP_RIGHT       // 3
        deg >= -22.5 && deg < 22.5 -> JoystickSector.RIGHT           // 6
        deg >= 22.5 && deg < 67.5 -> JoystickSector.DOWN_RIGHT       // 9
        deg >= 67.5 && deg < 112.5 -> JoystickSector.DOWN            // 8
        deg >= 112.5 && deg < 157.5 -> JoystickSector.DOWN_LEFT      // 7
        else -> JoystickSector.LEFT                                  // 4
    }
}

/**
 * Modern Android-game-style floating thumbstick joystick:
 * - Recessed circular base track with crisp beveled rim & cardinal direction ticks
 * - Smooth spring-centered 3D circular thumb cap with concentric grip rings & directional glow arc
 * - Continuous 360-degree tracking clamped to track radius, mapping cleanly to 8-way J2ME keys
 */
@Composable
internal fun MaterialAnalogThumbstick(
    theme: ResolvedControlTheme,
    pressedKeys: Set<Int>,
    hapticEnabled: Boolean,
    onKeyDown: (Int) -> Unit,
    onKeyUp: (Int) -> Unit,
    modifier: Modifier = Modifier,
    interactive: Boolean = true
) {
    val controlHaptics = rememberControlHaptics()
    val onKeyDownRef by rememberUpdatedState(onKeyDown)
    val onKeyUpRef by rememberUpdatedState(onKeyUp)
    val hapticRef by rememberUpdatedState(hapticEnabled)
    val scope = rememberCoroutineScope()
    val knobOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var activeSector by remember { mutableStateOf<JoystickSector?>(null) }
    var isEngaged by remember { mutableStateOf(false) }

    val engageProgress by animateFloatAsState(
        targetValue = if (isEngaged) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 900f),
        label = "thumbstick_engage"
    )
    val cd = stringResource(R.string.cd_joystick)

    Box(
        modifier = modifier
            .testTag("joystick_full_analog")
            .semantics { contentDescription = cd }
            .then(
                if (interactive) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            val minDim = minOf(size.width, size.height).toFloat()
                            val maxTravel = minDim * 0.255f
                            val deadzone = maxTravel * 0.20f

                            isEngaged = true

                            fun clampToTrack(pos: Offset): Offset {
                                val dx = pos.x - cx
                                val dy = pos.y - cy
                                val dist = hypot(dx, dy)
                                return if (dist > maxTravel && dist > 0.01f) {
                                    val scale = maxTravel / dist
                                    Offset(dx * scale, dy * scale)
                                } else {
                                    Offset(dx, dy)
                                }
                            }

                            val initialVec = clampToTrack(down.position)
                            scope.launch { knobOffset.snapTo(initialVec) }
                            var current = resolveJoystickSectorFromVector(initialVec.x, initialVec.y, deadzone)
                            activeSector = current
                            if (current != null) {
                                if (hapticRef) controlHaptics.triggerJoystickTick()
                                onKeyDownRef(current.keyCode)
                            }

                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        change.consume()
                                        break
                                    }
                                    val vec = clampToTrack(change.position)
                                    scope.launch { knobOffset.snapTo(vec) }
                                    val next = resolveJoystickSectorFromVector(vec.x, vec.y, deadzone)
                                    if (next != current) {
                                        current?.let { onKeyUpRef(it.keyCode) }
                                        current = next
                                        activeSector = next
                                        if (next != null) {
                                            if (hapticRef) controlHaptics.triggerJoystickTick()
                                            onKeyDownRef(next.keyCode)
                                        }
                                    }
                                    change.consume()
                                }
                            } finally {
                                current?.let { onKeyUpRef(it.keyCode) }
                                activeSector = null
                                isEngaged = false
                                scope.launch {
                                    knobOffset.animateTo(
                                        targetValue = Offset.Zero,
                                        animationSpec = spring(dampingRatio = 0.62f, stiffness = 560f)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        val activeCode = activeSector?.keyCode
        val upLit = activeCode == J2meKeyCode.KEY_NUM2 || activeCode == J2meKeyCode.KEY_NUM1 || activeCode == J2meKeyCode.KEY_NUM3 || J2meKeyCode.KEY_NUM2 in pressedKeys
        val downLit = activeCode == J2meKeyCode.KEY_NUM8 || activeCode == J2meKeyCode.KEY_NUM7 || activeCode == J2meKeyCode.KEY_NUM9 || J2meKeyCode.KEY_NUM8 in pressedKeys
        val leftLit = activeCode == J2meKeyCode.KEY_NUM4 || activeCode == J2meKeyCode.KEY_NUM1 || activeCode == J2meKeyCode.KEY_NUM7 || J2meKeyCode.KEY_NUM4 in pressedKeys
        val rightLit = activeCode == J2meKeyCode.KEY_NUM6 || activeCode == J2meKeyCode.KEY_NUM3 || activeCode == J2meKeyCode.KEY_NUM9 || J2meKeyCode.KEY_NUM6 in pressedKeys

        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = size.minDimension
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val outerR = minDim * 0.485f
            val trackR = minDim * 0.425f
            val maxTravel = minDim * 0.255f
            val knobR = minDim * (0.215f + 0.015f * engageProgress)
            val vec = knobOffset.value
            val mag = hypot(vec.x, vec.y)
            val normMag = if (maxTravel > 0.01f) (mag / maxTravel).coerceIn(0f, 1f) else 0f

            // Outer recessed socket shadow + beveled base disc
            drawCircle(
                color = Color.Black.copy(alpha = 0.40f),
                radius = outerR,
                center = Offset(cx, cy + 2.dp.toPx())
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        lerp(theme.padHousing, Color.Black, 0.24f),
                        lerp(theme.padHousing, Color.Black, 0.08f),
                        lerp(theme.padHousing, Color.White, 0.06f)
                    ),
                    startY = cy - outerR,
                    endY = cy + outerR
                ),
                radius = outerR,
                center = Offset(cx, cy)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.26f),
                        Color.Black.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = trackR
                ),
                radius = trackR,
                center = Offset(cx, cy)
            )
            // Crisp outer bezel rim
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.30f),
                        theme.outline.copy(alpha = 0.72f),
                        Color.Black.copy(alpha = 0.38f)
                    ),
                    startY = cy - outerR,
                    endY = cy + outerR
                ),
                radius = outerR - 1.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 1.6.dp.toPx())
            )
            // Inner subtle ring guide
            drawCircle(
                color = theme.onButton.copy(alpha = 0.14f),
                radius = maxTravel + knobR * 0.42f,
                center = Offset(cx, cy),
                style = Stroke(width = 1.1.dp.toPx())
            )

            // Directional glow arc when thumbstick is deflected
            if (normMag > 0.18f) {
                val angleDeg = (atan2(vec.y.toDouble(), vec.x.toDouble()) * (180.0 / PI)).toFloat()
                val arcR = outerR - 2.dp.toPx()
                drawArc(
                    color = theme.accent.copy(alpha = 0.35f + 0.50f * normMag),
                    startAngle = angleDeg - 36f,
                    sweepAngle = 72f,
                    useCenter = false,
                    topLeft = Offset(cx - arcR, cy - arcR),
                    size = Size(arcR * 2f, arcR * 2f),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Subtle cardinal tick chevrons around track perimeter
            val chevDist = outerR * 0.80f
            val chev = minDim * 0.036f
            fun drawCardinalTick(deg: Float, lit: Boolean) {
                val rad = deg * (PI / 180.0)
                val tx = cx + (cos(rad) * chevDist).toFloat()
                val ty = cy + (sin(rad) * chevDist).toFloat()
                val tint = if (lit) theme.accent else theme.onButton.copy(alpha = 0.32f)
                val path = Path().apply {
                    when (deg) {
                        -90f -> {
                            moveTo(tx - chev, ty + chev * 0.5f)
                            lineTo(tx, ty - chev * 0.5f)
                            lineTo(tx + chev, ty + chev * 0.5f)
                        }
                        90f -> {
                            moveTo(tx - chev, ty - chev * 0.5f)
                            lineTo(tx, ty + chev * 0.5f)
                            lineTo(tx + chev, ty - chev * 0.5f)
                        }
                        180f -> {
                            moveTo(tx + chev * 0.5f, ty - chev)
                            lineTo(tx - chev * 0.5f, ty)
                            lineTo(tx + chev * 0.5f, ty + chev)
                        }
                        else -> {
                            moveTo(tx - chev * 0.5f, ty - chev)
                            lineTo(tx + chev * 0.5f, ty)
                            lineTo(tx - chev * 0.5f, ty + chev)
                        }
                    }
                }
                drawPath(
                    path = path,
                    color = tint,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            drawCardinalTick(-90f, upLit)
            drawCardinalTick(90f, downLit)
            drawCardinalTick(180f, leftLit)
            drawCardinalTick(0f, rightLit)

            // Center stem shadow line connecting socket center to thumb cap
            val knobCenter = Offset(cx + vec.x, cy + vec.y)
            if (normMag > 0.08f) {
                drawLine(
                    color = theme.accent.copy(alpha = 0.22f * normMag),
                    start = Offset(cx, cy),
                    end = knobCenter,
                    strokeWidth = knobR * 0.48f,
                    cap = StrokeCap.Round
                )
            }

            // Floating 3D thumb cap shadow
            drawCircle(
                color = Color.Black.copy(alpha = 0.45f),
                radius = knobR + 1.dp.toPx(),
                center = Offset(knobCenter.x, knobCenter.y + 4.dp.toPx())
            )
            // Thumb cap outer skirt
            val capBaseColor = lerp(theme.buttonSurface, theme.accent, 0.14f * engageProgress)
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        lerp(capBaseColor, Color.White, 0.22f),
                        capBaseColor,
                        lerp(capBaseColor, Color.Black, 0.28f)
                    ),
                    startY = knobCenter.y - knobR,
                    endY = knobCenter.y + knobR
                ),
                radius = knobR,
                center = knobCenter
            )
            // Concentric tactile grip dish on thumb cap
            val dishR = knobR * 0.72f
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        lerp(capBaseColor, Color.Black, 0.20f),
                        lerp(capBaseColor, Color.White, 0.08f)
                    ),
                    startY = knobCenter.y - dishR,
                    endY = knobCenter.y + dishR
                ),
                radius = dishR,
                center = knobCenter
            )
            drawCircle(
                color = theme.onButton.copy(alpha = 0.18f),
                radius = dishR,
                center = knobCenter,
                style = Stroke(width = 1.2.dp.toPx())
            )
            drawCircle(
                color = theme.onButton.copy(alpha = 0.12f),
                radius = dishR * 0.56f,
                center = knobCenter,
                style = Stroke(width = 1.dp.toPx())
            )
            // Specular highlight + accent active ring
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.42f),
                        if (isEngaged) theme.accent.copy(alpha = 0.75f) else theme.outline.copy(alpha = 0.65f),
                        Color.Black.copy(alpha = 0.35f)
                    ),
                    startY = knobCenter.y - knobR,
                    endY = knobCenter.y + knobR
                ),
                radius = knobR - 0.8.dp.toPx(),
                center = knobCenter,
                style = Stroke(width = if (isEngaged) 2.2.dp.toPx() else 1.5.dp.toPx())
            )
        }
    }
}

/**
 * Material 3 Expressive 8-Way D-Pad / Joystick:
 * - Clean tonal circular-squircle housing with M3 outline
 * - 4 sculpted tonal cardinal segments (2=Up, 4=Left, 6=Right, 8=Down) with crisp rounded chevrons
 * - Full 360-degree continuous drag supporting all 4 diagonals (1, 3, 7, 9); diagonal numbers hidden by default
 */
@Composable
internal fun MaterialEightWayJoystick(
    theme: ResolvedControlTheme,
    pressedKeys: Set<Int>,
    showHints: Boolean,
    hapticEnabled: Boolean,
    onKeyDown: (Int) -> Unit,
    onKeyUp: (Int) -> Unit,
    modifier: Modifier = Modifier,
    interactive: Boolean = true
) {
    val controlHaptics = rememberControlHaptics()
    val onKeyDownRef by rememberUpdatedState(onKeyDown)
    val onKeyUpRef by rememberUpdatedState(onKeyUp)
    val hapticRef by rememberUpdatedState(hapticEnabled)
    var activeSector by remember { mutableStateOf<JoystickSector?>(null) }

    val cd = stringResource(R.string.cd_joystick)

    BoxWithConstraints(
        modifier = modifier
            .testTag("joystick_8way")
            .semantics { contentDescription = cd }
            .then(
                if (interactive) {
                    Modifier.pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f

                    fun resolveSector(pos: Offset): JoystickSector? {
                        val dx = pos.x - cx
                        val dy = pos.y - cy
                        val dist = hypot(dx, dy)
                        if (dist < minOf(size.width, size.height) * 0.04f) return null
                        val deg = atan2(dy.toDouble(), dx.toDouble()) * (180.0 / PI)
                        return when {
                            deg >= -157.5 && deg < -112.5 -> JoystickSector.UP_LEFT      // 1
                            deg >= -112.5 && deg < -67.5 -> JoystickSector.UP            // 2
                            deg >= -67.5 && deg < -22.5 -> JoystickSector.UP_RIGHT       // 3
                            deg >= -22.5 && deg < 22.5 -> JoystickSector.RIGHT           // 6
                            deg >= 22.5 && deg < 67.5 -> JoystickSector.DOWN_RIGHT       // 9
                            deg >= 67.5 && deg < 112.5 -> JoystickSector.DOWN            // 8
                            deg >= 112.5 && deg < 157.5 -> JoystickSector.DOWN_LEFT      // 7
                            else -> JoystickSector.LEFT                                  // 4
                        }
                    }

                    var current = resolveSector(down.position)
                    if (current != null) {
                        activeSector = current
                        if (hapticRef) controlHaptics.triggerJoystickTick()
                        onKeyDownRef(current.keyCode)
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            val next = resolveSector(change.position)
                            if (next != current) {
                                current?.let { onKeyUpRef(it.keyCode) }
                                current = next
                                activeSector = next
                                if (next != null) {
                                    if (hapticRef) controlHaptics.triggerJoystickTick()
                                    onKeyDownRef(next.keyCode)
                                }
                            }
                            change.consume()
                        }
                    } finally {
                        current?.let { onKeyUpRef(it.keyCode) }
                        activeSector = null
                    }
                }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        val activeCode = activeSector?.keyCode
        val upLit = activeCode == J2meKeyCode.KEY_NUM2 || activeCode == J2meKeyCode.KEY_NUM1 || activeCode == J2meKeyCode.KEY_NUM3 || J2meKeyCode.KEY_NUM2 in pressedKeys
        val downLit = activeCode == J2meKeyCode.KEY_NUM8 || activeCode == J2meKeyCode.KEY_NUM7 || activeCode == J2meKeyCode.KEY_NUM9 || J2meKeyCode.KEY_NUM8 in pressedKeys
        val leftLit = activeCode == J2meKeyCode.KEY_NUM4 || activeCode == J2meKeyCode.KEY_NUM1 || activeCode == J2meKeyCode.KEY_NUM7 || J2meKeyCode.KEY_NUM4 in pressedKeys
        val rightLit = activeCode == J2meKeyCode.KEY_NUM6 || activeCode == J2meKeyCode.KEY_NUM3 || activeCode == J2meKeyCode.KEY_NUM9 || J2meKeyCode.KEY_NUM6 in pressedKeys

        val upPress by animateFloatAsState(if (upLit) 1f else 0f, spring(0.85f, 1400f), label = "dpad_up_3d")
        val downPress by animateFloatAsState(if (downLit) 1f else 0f, spring(0.85f, 1400f), label = "dpad_down_3d")
        val leftPress by animateFloatAsState(if (leftLit) 1f else 0f, spring(0.85f, 1400f), label = "dpad_left_3d")
        val rightPress by animateFloatAsState(if (rightLit) 1f else 0f, spring(0.85f, 1400f), label = "dpad_right_3d")

        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = size.minDimension
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val outerR = minDim * 0.49f

            // Material 3 Tonal Circular Housing with crisp recessed 3D outer rim
            drawCircle(
                color = Color.Black.copy(alpha = 0.42f),
                radius = outerR,
                center = Offset(cx, cy + 2.dp.toPx())
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        lerp(theme.padHousing, Color.Black, 0.14f),
                        theme.padHousing,
                        lerp(theme.padHousing, Color.White, 0.05f)
                    ),
                    startY = cy - outerR,
                    endY = cy + outerR
                ),
                radius = outerR,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = Color.Black.copy(alpha = 0.38f),
                radius = outerR,
                center = Offset(cx, cy),
                style = Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.34f),
                        theme.outline.copy(alpha = 0.72f),
                        Color.Black.copy(alpha = 0.42f)
                    ),
                    startY = cy - outerR,
                    endY = cy + outerR
                ),
                radius = outerR - 1.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 1.6.dp.toPx())
            )

            val padThick = minDim * 0.255f
            val padLen = minDim * 0.305f
            val centerOffset = minDim * 0.135f
            val cornerR = CornerRadius(14.dp.toPx(), 14.dp.toPx())
            val maxTravel = 3.8.dp.toPx()

            fun drawDirectionalKey(dirX: Int, dirY: Int, pressProgress: Float) {
                val topLeft: Offset
                val keySize: Size
                val baseIconCenter: Offset
                if (dirY != 0) {
                    val left = cx - padThick / 2f
                    val top = (if (dirY < 0) cy - centerOffset - padLen else cy + centerOffset) - maxTravel * 0.45f
                    topLeft = Offset(left, top)
                    keySize = Size(padThick, padLen)
                    baseIconCenter = Offset(cx, top + padLen * 0.5f)
                } else {
                    val left = if (dirX < 0) cx - centerOffset - padLen else cx + centerOffset
                    val top = cy - padThick / 2f - maxTravel * 0.45f
                    topLeft = Offset(left, top)
                    keySize = Size(padLen, padThick)
                    baseIconCenter = Offset(left + padLen * 0.5f, top + padThick * 0.5f)
                }

                drawPhysical3DKeycap(
                    topLeft = topLeft,
                    keySize = keySize,
                    cornerRadius = cornerR,
                    faceColor = theme.buttonSurface,
                    outlineColor = theme.outline,
                    pressProgress = pressProgress,
                    pressedColor = theme.buttonPressed
                )

                val iconCenter = Offset(
                    baseIconCenter.x,
                    baseIconCenter.y + maxTravel * pressProgress
                )
                val iconTint = theme.onButton.copy(alpha = 1f - 0.12f * pressProgress)

                // Clean Material Symbols-style directional chevron
                val chev = minDim * 0.055f
                val chevronPath = Path().apply {
                    when {
                        dirY < 0 -> {
                            moveTo(iconCenter.x - chev, iconCenter.y + chev * 0.45f)
                            lineTo(iconCenter.x, iconCenter.y - chev * 0.55f)
                            lineTo(iconCenter.x + chev, iconCenter.y + chev * 0.45f)
                        }
                        dirY > 0 -> {
                            moveTo(iconCenter.x - chev, iconCenter.y - chev * 0.45f)
                            lineTo(iconCenter.x, iconCenter.y + chev * 0.55f)
                            lineTo(iconCenter.x + chev, iconCenter.y - chev * 0.45f)
                        }
                        dirX < 0 -> {
                            moveTo(iconCenter.x + chev * 0.45f, iconCenter.y - chev)
                            lineTo(iconCenter.x - chev * 0.55f, iconCenter.y)
                            lineTo(iconCenter.x + chev * 0.45f, iconCenter.y + chev)
                        }
                        else -> {
                            moveTo(iconCenter.x - chev * 0.45f, iconCenter.y - chev)
                            lineTo(iconCenter.x + chev * 0.55f, iconCenter.y)
                            lineTo(iconCenter.x - chev * 0.45f, iconCenter.y + chev)
                        }
                    }
                }
                drawPath(
                    path = chevronPath,
                    color = iconTint,
                    style = Stroke(
                        width = 2.6.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }

            drawDirectionalKey(0, -1, upPress)    // 2
            drawDirectionalKey(0, 1, downPress)   // 8
            drawDirectionalKey(-1, 0, leftPress)  // 4
            drawDirectionalKey(1, 0, rightPress)  // 6

            // Center recessed tonal pivot disc with subtle bevel
            val hubR = minDim * 0.092f
            drawCircle(
                color = theme.padHub,
                radius = hubR,
                center = Offset(cx, cy)
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.45f),
                        Color.White.copy(alpha = 0.25f)
                    ),
                    startY = cy - hubR,
                    endY = cy + hubR
                ),
                radius = hubR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.4.dp.toPx())
            )

            // Subtle physical diagonal dimples for 1, 3, 7, 9
            val diagOffset = minDim * 0.275f
            val diagonals = listOf(
                Triple(-1f, -1f, J2meKeyCode.KEY_NUM1),
                Triple(1f, -1f, J2meKeyCode.KEY_NUM3),
                Triple(-1f, 1f, J2meKeyCode.KEY_NUM7),
                Triple(1f, 1f, J2meKeyCode.KEY_NUM9)
            )
            for ((dx, dy, code) in diagonals) {
                val isDiagLit = activeCode == code || code in pressedKeys
                val pt = Offset(cx + dx * diagOffset, cy + dy * diagOffset)
                if (isDiagLit) {
                    val r = if (showHints) 10.dp.toPx() else 5.dp.toPx()
                    drawCircle(
                        color = lerp(theme.buttonSurface, theme.accent, 0.45f),
                        radius = r,
                        center = Offset(pt.x, pt.y + 1.dp.toPx())
                    )
                    drawCircle(
                        color = theme.accent.copy(alpha = 0.65f),
                        radius = r,
                        center = Offset(pt.x, pt.y + 1.dp.toPx()),
                        style = Stroke(width = 1.dp.toPx())
                    )
                } else if (showHints) {
                    drawCircle(
                        color = theme.buttonSurface.copy(alpha = 0.85f),
                        radius = 10.dp.toPx(),
                        center = pt
                    )
                    drawCircle(
                        color = theme.outline.copy(alpha = 0.55f),
                        radius = 10.dp.toPx(),
                        center = pt,
                        style = Stroke(width = 0.8.dp.toPx())
                    )
                } else {
                    drawCircle(
                        color = theme.onButton.copy(alpha = 0.16f),
                        radius = 2.6.dp.toPx(),
                        center = pt
                    )
                }
            }
        }

        // Optional numeric hints for 1, 3, 7, 9 diagonal sectors (OFF by default),
        // centered identically to the Canvas diagonal circles (cx + dx * minDim * 0.275f)
        if (showHints) {
            val diagOffsetDp = minOf(maxWidth, maxHeight) * 0.275f
            val hintSpecs = listOf(
                Triple(-1f, -1f, Pair("1", J2meKeyCode.KEY_NUM1)),
                Triple(1f, -1f, Pair("3", J2meKeyCode.KEY_NUM3)),
                Triple(-1f, 1f, Pair("7", J2meKeyCode.KEY_NUM7)),
                Triple(1f, 1f, Pair("9", J2meKeyCode.KEY_NUM9))
            )
            for ((dx, dy, labelAndCode) in hintSpecs) {
                val (label, code) = labelAndCode
                val isDiagLit = activeCode == code || code in pressedKeys
                DiagonalHintLabel(
                    text = label,
                    theme = theme,
                    isLit = isDiagLit,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(
                            x = diagOffsetDp * dx,
                            y = diagOffsetDp * dy + if (isDiagLit) 1.dp else 0.dp
                        )
                        .size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun DiagonalHintLabel(
    text: String,
    theme: ResolvedControlTheme,
    isLit: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            lineHeight = 11.sp,
            textAlign = TextAlign.Center,
            style = TextStyle(
                platformStyle = PlatformTextStyle(includeFontPadding = false)
            ),
            color = if (isLit) theme.onButton else theme.onButton.copy(alpha = 0.78f)
        )
    }
}

/**
 * Material 3 Expressive Diamond 4-button action cluster with customizable slot mapping for (*, 5, 0, #).
 */
@Composable
internal fun MaterialDiamondActionCluster(
    theme: ResolvedControlTheme,
    mapping: DiamondButtonMapping = DiamondButtonMapping(),
    pressedKeys: Set<Int>,
    hapticEnabled: Boolean,
    onKeyDown: (Int) -> Unit,
    onKeyUp: (Int) -> Unit,
    buttonSize: Dp,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    highlightedSlot: DiamondSlot? = null,
    highlightColor: Color = Color(0xFF7B9CFF)
) {
    val clusterSize = buttonSize * ControlLayoutSolver.DIAMOND_CLUSTER_RATIO
    val slotPlacements = listOf(
        DiamondSlot.TOP to Alignment.TopCenter,
        DiamondSlot.LEFT to Alignment.CenterStart,
        DiamondSlot.RIGHT to Alignment.CenterEnd,
        DiamondSlot.BOTTOM to Alignment.BottomCenter
    )

    Box(
        modifier = modifier.size(clusterSize),
        contentAlignment = Alignment.Center
    ) {
        slotPlacements.forEach { (slot, alignment) ->
            val key = mapping.keyFor(slot)
            val cdRes = when (key) {
                DiamondActionKey.STAR -> R.string.cd_btn_star
                DiamondActionKey.FIVE -> R.string.cd_btn_five
                DiamondActionKey.ZERO -> R.string.cd_btn_zero
                DiamondActionKey.POUND -> R.string.cd_btn_pound
            }
            val tag = when (key) {
                DiamondActionKey.STAR -> "btn_action_star"
                DiamondActionKey.FIVE -> "btn_action_5"
                DiamondActionKey.ZERO -> "btn_action_0"
                DiamondActionKey.POUND -> "btn_action_pound"
            }

            MaterialExpressiveActionButton(
                label = key.label,
                theme = theme,
                isPrimaryAccent = key == DiamondActionKey.FIVE,
                isPressed = key.keyCode in pressedKeys,
                hapticEnabled = hapticEnabled,
                onPress = { onKeyDown(key.keyCode) },
                onRelease = { onKeyUp(key.keyCode) },
                contentDesc = stringResource(cdRes),
                testTag = tag,
                interactive = interactive,
                isHighlightedForSwap = highlightedSlot == slot,
                highlightColor = highlightColor,
                modifier = Modifier
                    .align(alignment)
                    .size(buttonSize)
            )
        }
    }
}

/**
 * Physical 3D circular action button that plunges cleanly downward into its recessed 3D socket
 * on press without shape morphing or Material color flashing.
 */
@Composable
private fun MaterialExpressiveActionButton(
    label: String,
    theme: ResolvedControlTheme,
    isPrimaryAccent: Boolean,
    isPressed: Boolean,
    hapticEnabled: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    contentDesc: String,
    testTag: String,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    isHighlightedForSwap: Boolean = false,
    highlightColor: Color = Color(0xFF7B9CFF)
) {
    val controlHaptics = rememberControlHaptics()
    val onPressRef by rememberUpdatedState(onPress)
    val onReleaseRef by rememberUpdatedState(onRelease)
    val hapticRef by rememberUpdatedState(hapticEnabled)

    val pressProgress by animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 1400f),
        label = "action_3d_press"
    )

    val faceColor = if (isPrimaryAccent) theme.primaryActionSurface else theme.secondaryActionSurface
    val labelColor = if (isPrimaryAccent) theme.onPrimaryAction else theme.onSecondaryAction

    Box(
        modifier = modifier
            .testTag(testTag)
            .semantics { contentDescription = contentDesc }
            .then(
                if (interactive) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            if (hapticRef) controlHaptics.triggerButtonPress()
                            onPressRef()
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        change.consume()
                                        break
                                    }
                                    change.consume()
                                }
                            } finally {
                                onReleaseRef()
                            }
                        }
                    }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val lipReserve = 4.dp.toPx()
            val keySide = (size.minDimension - lipReserve).coerceAtLeast(1f)
            val left = (size.width - keySide) / 2f
            val r = keySide / 2f
            drawPhysical3DKeycap(
                topLeft = Offset(left, 0f),
                keySize = Size(keySide, keySide),
                cornerRadius = CornerRadius(r, r),
                faceColor = if (isHighlightedForSwap) lerp(faceColor, highlightColor, 0.34f) else faceColor,
                outlineColor = if (isHighlightedForSwap) highlightColor else theme.outline,
                pressProgress = pressProgress,
                pressedColor = theme.buttonPressed
            )
            if (isHighlightedForSwap) {
                drawCircle(
                    color = highlightColor,
                    radius = r + 1.5.dp.toPx(),
                    center = Offset(left + r, r),
                    style = Stroke(width = 2.4.dp.toPx())
                )
            }
        }
        Text(
            text = label,
            fontFamily = SpaceGroteskFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (label == "*") 26.sp else 20.sp,
            color = labelColor.copy(alpha = 1f - 0.12f * pressProgress),
            modifier = Modifier.offset(y = (-2f + 3.6f * pressProgress).dp)
        )
    }
}
