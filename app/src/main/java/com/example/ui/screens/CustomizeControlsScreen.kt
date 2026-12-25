package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.StayCurrentLandscape
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.DiamondSlot
import com.example.data.model.EmulatorSettings
import com.example.data.model.JoystickStyle
import com.example.data.model.LandscapeControlLayout
import com.example.data.model.PortraitControlLayout
import com.example.engine.AmbientPalette
import com.example.ui.components.AmbientControlBackdrop
import com.example.ui.components.AmbientEdgeDirection
import com.example.ui.components.ControlGroupTarget
import com.example.ui.components.ControlLayoutSolver
import com.example.ui.components.ExpressiveSegmentedButtonRow
import com.example.ui.components.KafeMeJoystick
import com.example.ui.components.MaterialCenterMenuButton
import com.example.ui.components.MaterialDiamondActionCluster
import com.example.ui.components.MaterialKeyboardButton
import com.example.ui.components.MaterialSoftKeyPill
import com.example.ui.components.ResolvedControlTheme
import com.example.ui.components.SegmentedButtonOption
import com.example.ui.components.rememberResolvedControlTheme
import com.example.ui.theme.AdaptiveAppButton
import com.example.ui.theme.AdaptiveAppCard
import com.example.ui.theme.AdaptiveAppSlider
import com.example.ui.theme.AdaptiveAppSwitch
import com.example.ui.theme.AdaptiveCircleIconButton
import com.example.ui.theme.GlassButtonVariant
import com.example.ui.theme.SwiftUiCheckmarkButton
import com.example.ui.theme.isLiquidGlassStyle
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Interactive 1:1 Control Customizer supporting separate Portrait (240x320) and Landscape (320x240)
 * layouts:
 * - Drag Joystick or whole Action Cluster (5, *, #, 0) within the safe area below L / ⋮ / R
 * - Strict collision prevention: controls never overlap L/R/⋮ and never overlap each other
 * - Resize selected group cleanly with safe-area & non-overlap clamping
 * - Tap any two action buttons (5, *, #, 0) to swap their positions
 * - Landscape mode includes one-tap Left ↔ Right side swap for Joystick and Action Cluster
 */
@Composable
fun CustomizeControlsScreen(
    settings: EmulatorSettings,
    isLandscapeMode: Boolean,
    onSwitchOrientationMode: (Boolean) -> Unit,
    onUpdatePortraitLayout: (PortraitControlLayout) -> Unit,
    onUpdateLandscapeLayout: (LandscapeControlLayout) -> Unit,
    onControlOpacityChange: (Float) -> Unit,
    onToggleJoystickHints: (Boolean) -> Unit,
    onSelectJoystickStyle: (JoystickStyle) -> Unit = {},
    onResetPortraitLayout: () -> Unit,
    onResetLandscapeLayout: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var selectedTarget by remember { mutableStateOf(ControlGroupTarget.JOYSTICK) }
    var swapSourceSlot by remember(isLandscapeMode) { mutableStateOf<DiamondSlot?>(null) }

    // Synchronous local draft layouts prevent async DataStore round-trip lag/jitter while dragging or sliding
    var draftPortrait by remember { mutableStateOf(settings.portraitLayout) }
    var draftLandscape by remember { mutableStateOf(settings.landscapeLayout) }
    var isDraggingControl by remember { mutableStateOf(false) }

    LaunchedEffect(settings.portraitLayout) {
        if (!isDraggingControl) {
            draftPortrait = settings.portraitLayout
        }
    }
    LaunchedEffect(settings.landscapeLayout) {
        if (!isDraggingControl) {
            draftLandscape = settings.landscapeLayout
        }
    }

    fun commitAndClose() {
        if (draftPortrait != settings.portraitLayout) {
            onUpdatePortraitLayout(draftPortrait)
        }
        if (draftLandscape != settings.landscapeLayout) {
            onUpdateLandscapeLayout(draftLandscape)
        }
        onClose()
    }

    BackHandler { commitAndClose() }

    // Track live safe-area dimensions so the Resize slider applies exact safe-area & non-overlap math
    var portraitSafeW by remember { mutableFloatStateOf(360f) }
    var portraitSafeH by remember { mutableFloatStateOf(210f) }
    var leftPanelSafeW by remember { mutableFloatStateOf(160f) }
    var leftPanelSafeH by remember { mutableFloatStateOf(240f) }
    var rightPanelSafeW by remember { mutableFloatStateOf(160f) }
    var rightPanelSafeH by remember { mutableFloatStateOf(240f) }

    val previewAmbient = remember {
        AmbientPalette(
            topColor = Color(0xFF22A6F2),
            bottomColor = Color(0xFF6B5CE7),
            dockHighlight = Color(0xFF4C8BF5),
            accentGlow = Color(0xFF2CC5B8)
        )
    }
    val resolvedTheme = rememberResolvedControlTheme(
        settings = settings,
        ambientPalette = previewAmbient
    )

    val activeScale = if (isLandscapeMode) {
        if (selectedTarget == ControlGroupTarget.JOYSTICK) {
            draftLandscape.joystickScale
        } else {
            draftLandscape.actionScale
        }
    } else {
        if (selectedTarget == ControlGroupTarget.JOYSTICK) {
            draftPortrait.joystickScale
        } else {
            draftPortrait.actionScale
        }
    }

    val activeMapping = if (isLandscapeMode) {
        draftLandscape.actionButtons
    } else {
        draftPortrait.actionButtons
    }

    fun handleActionSlotTap(slot: DiamondSlot) {
        selectedTarget = ControlGroupTarget.ACTION_CLUSTER
        val existing = swapSourceSlot
        if (existing == null) {
            swapSourceSlot = slot
            if (settings.hapticFeedback) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        } else if (existing == slot) {
            swapSourceSlot = null
        } else {
            if (isLandscapeMode) {
                val updated = draftLandscape.copy(
                    actionButtons = draftLandscape.actionButtons.swap(existing, slot)
                )
                draftLandscape = updated
                onUpdateLandscapeLayout(updated)
            } else {
                val updated = draftPortrait.copy(
                    actionButtons = draftPortrait.actionButtons.swap(existing, slot)
                )
                draftPortrait = updated
                onUpdatePortraitLayout(updated)
            }
            swapSourceSlot = null
            if (settings.hapticFeedback) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
        }
    }

    fun handleScaleChange(newScale: Float) {
        if (isLandscapeMode) {
            val isJoyOnRight = draftLandscape.swapSides
            val targetIsOnLeft = when (selectedTarget) {
                ControlGroupTarget.JOYSTICK -> !isJoyOnRight
                ControlGroupTarget.ACTION_CLUSTER -> isJoyOnRight
            }
            val safeW = if (targetIsOnLeft) leftPanelSafeW else rightPanelSafeW
            val safeH = if (targetIsOnLeft) leftPanelSafeH else rightPanelSafeH
            draftLandscape = ControlLayoutSolver.resizeLandscapeGroup(
                layout = draftLandscape,
                target = selectedTarget,
                requestedScale = newScale,
                safeW = safeW,
                safeH = safeH
            )
        } else {
            draftPortrait = ControlLayoutSolver.resizePortraitGroup(
                layout = draftPortrait,
                target = selectedTarget,
                requestedScale = newScale,
                safeW = portraitSafeW,
                safeH = portraitSafeH
            )
        }
    }

    fun commitScaleChange() {
        if (isLandscapeMode) {
            onUpdateLandscapeLayout(draftLandscape)
        } else {
            onUpdatePortraitLayout(draftPortrait)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("customize_controls_screen")
    ) {
        if (isLandscapeMode) {
            // LANDSCAPE 1:1 CUSTOMIZER: exact symmetric match to EmulatorScreen so both left and right
            // panels have identical customization space and R matches L + ⋮ combined width.
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val layoutDir = LocalLayoutDirection.current
                val cutoutPadding = WindowInsets.displayCutout.asPaddingValues()
                val leftInset = cutoutPadding.calculateLeftPadding(layoutDir)
                val rightInset = cutoutPadding.calculateRightPadding(layoutDir)
                val safeAvailW = (maxWidth - leftInset - rightInset).coerceAtLeast(160.dp)
                val naturalGameW = maxHeight * (320f / 240f)
                val gameW = minOf(naturalGameW, (safeAvailW - 160.dp).coerceAtLeast(160.dp))
                val usableSideW = ((safeAvailW - gameW) / 2f).coerceAtLeast(0.dp)
                val leftPanelW = leftInset + usableSideW

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LandscapeCustomizablePanel(
                        isLeftPanel = true,
                        sideInset = leftInset,
                        theme = resolvedTheme,
                        settings = settings,
                        layout = draftLandscape,
                        selectedTarget = selectedTarget,
                        swapSourceSlot = swapSourceSlot,
                        onSelectTarget = {
                            selectedTarget = it
                            if (it != ControlGroupTarget.ACTION_CLUSTER) swapSourceSlot = null
                        },
                        onActionSlotTap = ::handleActionSlotTap,
                        onDraggingChanged = { isDraggingControl = it },
                        onDraftLayoutChange = { draftLandscape = it },
                        onCommitLayout = {
                            draftLandscape = it
                            onUpdateLandscapeLayout(it)
                        },
                        onSafeAreaMeasured = { w, h ->
                            leftPanelSafeW = w
                            leftPanelSafeH = h
                        },
                        modifier = Modifier.width(leftPanelW)
                    )

                    // Center 4:3 mock game viewport: identical height/width to EmulatorScreen's 320x240 viewport
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(gameW)
                    ) {
                        CustomizerInspectorPanel(
                            isLandscapeMode = true,
                            selectedTarget = selectedTarget,
                            activeScale = activeScale,
                            controlOpacity = settings.controlOpacity,
                            showJoystickKeyHints = settings.showJoystickKeyHints,
                            joystickStyle = settings.joystickStyle,
                            swapSourceLabel = swapSourceSlot?.let { activeMapping.keyFor(it).label },
                            sidesSwapped = draftLandscape.swapSides,
                            onSwitchOrientationMode = { targetLandscape ->
                                if (draftPortrait != settings.portraitLayout) onUpdatePortraitLayout(draftPortrait)
                                if (draftLandscape != settings.landscapeLayout) onUpdateLandscapeLayout(draftLandscape)
                                onSwitchOrientationMode(targetLandscape)
                            },
                            onSelectTarget = {
                                selectedTarget = it
                                if (it != ControlGroupTarget.ACTION_CLUSTER) swapSourceSlot = null
                            },
                            onScaleChange = ::handleScaleChange,
                            onScaleChangeFinished = ::commitScaleChange,
                            onControlOpacityChange = onControlOpacityChange,
                            onToggleJoystickHints = onToggleJoystickHints,
                            onSelectJoystickStyle = onSelectJoystickStyle,
                            onCancelSwap = { swapSourceSlot = null },
                            onToggleSwapSides = {
                                val updated = draftLandscape.copy(swapSides = !draftLandscape.swapSides)
                                draftLandscape = updated
                                onUpdateLandscapeLayout(updated)
                                if (settings.hapticFeedback) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            },
                            onReset = {
                                swapSourceSlot = null
                                draftLandscape = LandscapeControlLayout()
                                onResetLandscapeLayout()
                            },
                            onClose = ::commitAndClose,
                            modifier = Modifier.windowInsetsPadding(
                                WindowInsets.displayCutout.only(WindowInsetsSides.Vertical)
                            )
                        )
                    }

                    LandscapeCustomizablePanel(
                        isLeftPanel = false,
                        sideInset = rightInset,
                        theme = resolvedTheme,
                        settings = settings,
                        layout = draftLandscape,
                        selectedTarget = selectedTarget,
                        swapSourceSlot = swapSourceSlot,
                        onSelectTarget = {
                            selectedTarget = it
                            if (it != ControlGroupTarget.ACTION_CLUSTER) swapSourceSlot = null
                        },
                        onActionSlotTap = ::handleActionSlotTap,
                        onDraggingChanged = { isDraggingControl = it },
                        onDraftLayoutChange = { draftLandscape = it },
                        onCommitLayout = {
                            draftLandscape = it
                            onUpdateLandscapeLayout(it)
                        },
                        onSafeAreaMeasured = { w, h ->
                            rightPanelSafeW = w
                            rightPanelSafeH = h
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            // PORTRAIT 1:1 CUSTOMIZER: Top 3:4 Inspector Viewport + Bottom Interactive Safe-Area Control Deck
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .statusBarsPadding()
            ) {
                val minDeckHeight = 264.dp
                val maxGameHeight = (maxHeight - minDeckHeight).coerceAtLeast(240.dp)
                val fullWidthGameHeight = maxWidth * (320f / 240f)
                val viewportHeight = minOf(fullWidthGameHeight, maxGameHeight)

                Column(modifier = Modifier.fillMaxSize()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(viewportHeight)
                    ) {
                        val portraitSidesSwapped = draftPortrait.joystickX > draftPortrait.actionX
                        CustomizerInspectorPanel(
                            isLandscapeMode = false,
                            selectedTarget = selectedTarget,
                            activeScale = activeScale,
                            controlOpacity = settings.controlOpacity,
                            showJoystickKeyHints = settings.showJoystickKeyHints,
                            joystickStyle = settings.joystickStyle,
                            swapSourceLabel = swapSourceSlot?.let { activeMapping.keyFor(it).label },
                            sidesSwapped = portraitSidesSwapped,
                            onSwitchOrientationMode = { targetLandscape ->
                                if (draftPortrait != settings.portraitLayout) onUpdatePortraitLayout(draftPortrait)
                                if (draftLandscape != settings.landscapeLayout) onUpdateLandscapeLayout(draftLandscape)
                                onSwitchOrientationMode(targetLandscape)
                            },
                            onSelectTarget = {
                                selectedTarget = it
                                if (it != ControlGroupTarget.ACTION_CLUSTER) swapSourceSlot = null
                            },
                            onScaleChange = ::handleScaleChange,
                            onScaleChangeFinished = ::commitScaleChange,
                            onControlOpacityChange = onControlOpacityChange,
                            onToggleJoystickHints = onToggleJoystickHints,
                            onSelectJoystickStyle = onSelectJoystickStyle,
                            onCancelSwap = { swapSourceSlot = null },
                            onToggleSwapSides = {
                                val updated = draftPortrait.copy(
                                    joystickX = draftPortrait.actionX,
                                    joystickY = draftPortrait.actionY,
                                    actionX = draftPortrait.joystickX,
                                    actionY = draftPortrait.joystickY
                                )
                                draftPortrait = updated
                                onUpdatePortraitLayout(updated)
                                if (settings.hapticFeedback) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            },
                            onReset = {
                                swapSourceSlot = null
                                draftPortrait = PortraitControlLayout()
                                onResetPortraitLayout()
                            },
                            onClose = ::commitAndClose
                        )
                    }

                    PortraitCustomizableDeck(
                        theme = resolvedTheme,
                        settings = settings,
                        layout = draftPortrait,
                        selectedTarget = selectedTarget,
                        swapSourceSlot = swapSourceSlot,
                        onSelectTarget = {
                            selectedTarget = it
                            if (it != ControlGroupTarget.ACTION_CLUSTER) swapSourceSlot = null
                        },
                        onActionSlotTap = ::handleActionSlotTap,
                        onDraggingChanged = { isDraggingControl = it },
                        onDraftLayoutChange = { draftPortrait = it },
                        onCommitLayout = {
                            draftPortrait = it
                            onUpdatePortraitLayout(it)
                        },
                        onSafeAreaMeasured = { w, h ->
                            portraitSafeW = w
                            portraitSafeH = h
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomizerInspectorPanel(
    isLandscapeMode: Boolean,
    selectedTarget: ControlGroupTarget,
    activeScale: Float,
    controlOpacity: Float,
    showJoystickKeyHints: Boolean,
    joystickStyle: JoystickStyle,
    swapSourceLabel: String?,
    sidesSwapped: Boolean,
    onSwitchOrientationMode: (Boolean) -> Unit,
    onSelectTarget: (ControlGroupTarget) -> Unit,
    onScaleChange: (Float) -> Unit,
    onScaleChangeFinished: () -> Unit,
    onControlOpacityChange: (Float) -> Unit,
    onToggleJoystickHints: (Boolean) -> Unit,
    onSelectJoystickStyle: (JoystickStyle) -> Unit,
    onCancelSwap: () -> Unit,
    onToggleSwapSides: () -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val liquid = isLiquidGlassStyle()
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isLandscapeMode) 14.dp else 18.dp, vertical = if (isLandscapeMode) 10.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(if (isLandscapeMode) 8.dp else 12.dp)
    ) {
        // Header Row: Back + Title + Done
        if (liquid) {
            Box(modifier = Modifier.fillMaxWidth()) {
                AdaptiveCircleIconButton(
                    onClick = onClose,
                    buttonTestTag = "btn_customizer_back",
                    size = 42.dp,
                    modifier = Modifier.align(Alignment.CenterStart)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Text(
                    text = "Customize Controls",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = if (isLandscapeMode) 16.sp else 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.25).sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 52.dp)
                )

                SwiftUiCheckmarkButton(
                    onClick = onClose,
                    contentDescription = "Done",
                    size = 42.dp,
                    iconSize = 21.dp,
                    buttonTestTag = "btn_customizer_done",
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AdaptiveCircleIconButton(
                        onClick = onClose,
                        buttonTestTag = "btn_customizer_back",
                        size = 42.dp
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "Customize Controls",
                        style = if (isLandscapeMode) {
                            MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        } else {
                            MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                        },
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                AdaptiveAppButton(
                    onClick = onClose,
                    variant = GlassButtonVariant.PRIMARY_TINTED,
                    modifier = Modifier.testTag("btn_customizer_done")
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Done")
                }
            }
        }

        // Separate Portrait vs Landscape Customization Switcher
        ExpressiveSegmentedButtonRow(
            options = listOf(
                SegmentedButtonOption(
                    value = false,
                    label = "Portrait",
                    icon = Icons.Rounded.StayCurrentPortrait,
                    testTag = "chip_customizer_portrait"
                ),
                SegmentedButtonOption(
                    value = true,
                    label = "Landscape",
                    icon = Icons.Rounded.StayCurrentLandscape,
                    testTag = "chip_customizer_landscape"
                )
            ),
            selectedValue = isLandscapeMode,
            onSelect = onSwitchOrientationMode,
            compact = true
        )

        // Swap Sides Action (Joystick ↔ Action Buttons) in both Portrait & Landscape
        AdaptiveAppButton(
            onClick = onToggleSwapSides,
            variant = GlassButtonVariant.TONAL_GLASS,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(if (isLandscapeMode) "btn_landscape_swap_sides" else "btn_portrait_swap_sides")
        ) {
            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (sidesSwapped) {
                    "Sides: Actions Left • Joystick Right"
                } else {
                    "Swap Sides (Joystick Left • Actions Right)"
                },
                fontSize = 12.sp
            )
        }

        // Global Control Opacity & Per-Group Settings (Joystick vs 5 * # 0)
        AdaptiveAppCard(
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Control Opacity",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${(controlOpacity * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                AdaptiveAppSlider(
                    value = controlOpacity.coerceIn(0.45f, 1.0f),
                    onValueChange = onControlOpacityChange,
                    valueRange = 0.45f..1.0f,
                    modifier = Modifier.testTag("slider_control_opacity")
                )

                ExpressiveSegmentedButtonRow(
                    options = listOf(
                        SegmentedButtonOption(
                            value = ControlGroupTarget.JOYSTICK,
                            label = "Joystick",
                            icon = Icons.Rounded.Gamepad,
                            testTag = "chip_select_joystick"
                        ),
                        SegmentedButtonOption(
                            value = ControlGroupTarget.ACTION_CLUSTER,
                            label = "Actions",
                            icon = Icons.Rounded.TouchApp,
                            testTag = "chip_select_actions"
                        )
                    ),
                    selectedValue = selectedTarget,
                    onSelect = onSelectTarget,
                    compact = true
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (selectedTarget == ControlGroupTarget.JOYSTICK) "Joystick Size" else "Action Buttons Size",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${(activeScale * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                AdaptiveAppSlider(
                    value = activeScale.coerceIn(ControlLayoutSolver.MIN_SCALE, ControlLayoutSolver.MAX_SCALE),
                    onValueChange = onScaleChange,
                    onValueChangeFinished = onScaleChangeFinished,
                    valueRange = ControlLayoutSolver.MIN_SCALE..ControlLayoutSolver.MAX_SCALE,
                    modifier = Modifier.testTag("slider_control_scale")
                )

                AnimatedVisibility(
                    visible = selectedTarget == ControlGroupTarget.JOYSTICK,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ExpressiveSegmentedButtonRow(
                            options = listOf(
                                SegmentedButtonOption(
                                    value = JoystickStyle.BUTTONS,
                                    label = "Buttons",
                                    icon = Icons.Rounded.Gamepad,
                                    testTag = "chip_joystick_style_buttons"
                                ),
                                SegmentedButtonOption(
                                    value = JoystickStyle.FULL_JOYSTICK,
                                    label = "Full Joystick",
                                    icon = Icons.Rounded.RadioButtonChecked,
                                    testTag = "chip_joystick_style_full"
                                )
                            ),
                            selectedValue = joystickStyle,
                            onSelect = onSelectJoystickStyle,
                            compact = true
                        )

                        AnimatedVisibility(
                            visible = joystickStyle == JoystickStyle.BUTTONS,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Diagonal key badges",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Show 1, 3, 7, 9 markers on joystick",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                AdaptiveAppSwitch(
                                    checked = showJoystickKeyHints,
                                    onCheckedChange = onToggleJoystickHints,
                                    testTag = "switch_joystick_hints"
                                )
                            }
                        }
                    }
                }
            }
        }

        // Contextual Swap Banner or Editing Instructions
        if (swapSourceLabel != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Tap another button to swap with '$swapSourceLabel'",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onCancelSwap,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_cancel),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        } else {
            Text(
                text = "Drag joystick or the 5 / * / # / 0 cluster inside the dashed safe area below L & R. Tap any two action buttons to swap them.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Reset Current Orientation Layout
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            AdaptiveAppButton(
                onClick = onReset,
                variant = GlassButtonVariant.TONAL_GLASS,
                modifier = Modifier.testTag("btn_customizer_reset")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isLandscapeMode) "Reset Landscape" else "Reset Portrait")
            }
        }
    }
}

@Composable
private fun PortraitCustomizableDeck(
    theme: ResolvedControlTheme,
    settings: EmulatorSettings,
    layout: PortraitControlLayout,
    selectedTarget: ControlGroupTarget,
    swapSourceSlot: DiamondSlot?,
    onSelectTarget: (ControlGroupTarget) -> Unit,
    onActionSlotTap: (DiamondSlot) -> Unit,
    onDraggingChanged: (Boolean) -> Unit,
    onDraftLayoutChange: (PortraitControlLayout) -> Unit,
    onCommitLayout: (PortraitControlLayout) -> Unit,
    onSafeAreaMeasured: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val layoutRef by rememberUpdatedState(layout)
    val onDraftRef by rememberUpdatedState(onDraftLayoutChange)
    val onCommitRef by rememberUpdatedState(onCommitLayout)
    val onDraggingRef by rememberUpdatedState(onDraggingChanged)
    val onSelectRef by rememberUpdatedState(onSelectTarget)
    val onSlotTapRef by rememberUpdatedState(onActionSlotTap)
    val selectionColor = MaterialTheme.colorScheme.primary

    AmbientControlBackdrop(
        theme = theme,
        isLiveAmbient = settings.liveAmbientTheme,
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
                .alpha(settings.controlOpacity),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Locked Top Softkey Row: L | ⋮ | ⌨ | R (controls below cannot overlap this row)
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
                    isPressed = false,
                    hapticEnabled = false,
                    onPress = {},
                    onRelease = {},
                    contentDesc = stringResource(R.string.cd_softkey_left),
                    testTag = "preview_soft_left",
                    interactive = false,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                )
                MaterialCenterMenuButton(
                    theme = theme,
                    hapticEnabled = false,
                    onClick = {},
                    contentDesc = stringResource(R.string.cd_quick_menu),
                    testTag = "preview_menu",
                    interactive = false,
                    modifier = Modifier.size(48.dp)
                )
                MaterialKeyboardButton(
                    theme = theme,
                    hapticEnabled = false,
                    isActive = false,
                    onClick = {},
                    contentDesc = stringResource(R.string.cd_keyboard),
                    testTag = "preview_keyboard",
                    interactive = false,
                    modifier = Modifier.size(48.dp)
                )
                MaterialSoftKeyPill(
                    label = "R",
                    theme = theme,
                    isPressed = false,
                    hapticEnabled = false,
                    onPress = {},
                    onRelease = {},
                    contentDesc = stringResource(R.string.cd_softkey_right),
                    testTag = "preview_soft_right",
                    interactive = false,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                )
            }

            // Safe Area strictly below L | ⋮ | R
            // Pointer input lives on this STATIONARY container so dragging never causes coordinate feedback shake!
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 6.dp, start = 14.dp, end = 14.dp)
            ) {
                val safeW = maxWidth.value
                val safeH = maxHeight.value
                LaunchedEffect(safeW, safeH) {
                    onSafeAreaMeasured(safeW, safeH)
                }
                val safeWRef by rememberUpdatedState(safeW)
                val safeHRef by rememberUpdatedState(safeH)

                val resolved = ControlLayoutSolver.resolvePortrait(
                    layout = layout,
                    safeW = safeW,
                    safeH = safeH
                )
                val resolvedRef by rememberUpdatedState(resolved)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val downXdp = down.position.x / density.density
                                val downYdp = down.position.y / density.density
                                val snap = resolvedRef
                                val joyBox = snap.joystick
                                val actBox = snap.actionCluster

                                val hitJoy = downXdp in joyBox.left..(joyBox.left + joyBox.size) &&
                                    downYdp in joyBox.top..(joyBox.top + joyBox.size)
                                val hitAct = downXdp in actBox.left..(actBox.left + actBox.size) &&
                                    downYdp in actBox.top..(actBox.top + actBox.size)

                                val target = when {
                                    hitJoy && hitAct -> {
                                        val dJoy = hypot((downXdp - joyBox.centerX).toDouble(), (downYdp - joyBox.centerY).toDouble())
                                        val dAct = hypot((downXdp - actBox.centerX).toDouble(), (downYdp - actBox.centerY).toDouble())
                                        if (dJoy <= dAct) ControlGroupTarget.JOYSTICK else ControlGroupTarget.ACTION_CLUSTER
                                    }
                                    hitJoy -> ControlGroupTarget.JOYSTICK
                                    hitAct -> ControlGroupTarget.ACTION_CLUSTER
                                    else -> return@awaitEachGesture
                                }

                                onSelectRef(target)
                                val startBox = if (target == ControlGroupTarget.JOYSTICK) joyBox else actBox
                                var workingLayout = layoutRef
                                var dragged = false
                                val slop = viewConfiguration.touchSlop
                                onDraggingRef(true)

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Main)
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            if (!dragged && target == ControlGroupTarget.ACTION_CLUSTER) {
                                                val localTapPx = Offset(
                                                    x = down.position.x - startBox.left * density.density,
                                                    y = down.position.y - startBox.top * density.density
                                                )
                                                val tappedSlot = detectDiamondSlotAt(
                                                    pos = localTapPx,
                                                    clusterSizePx = startBox.size * density.density
                                                )
                                                if (tappedSlot != null) {
                                                    onSlotTapRef(tappedSlot)
                                                }
                                            }
                                            break
                                        }
                                        val totalMovePx = hypot(
                                            (change.position.x - down.position.x).toDouble(),
                                            (change.position.y - down.position.y).toDouble()
                                        ).toFloat()
                                        if (!dragged && totalMovePx > slop) {
                                            dragged = true
                                        }
                                        if (dragged) {
                                            val totalDxDp = (change.position.x - down.position.x) / density.density
                                            val totalDyDp = (change.position.y - down.position.y) / density.density
                                            val next = ControlLayoutSolver.movePortraitGroupTo(
                                                layout = workingLayout,
                                                target = target,
                                                desiredLeft = startBox.left + totalDxDp,
                                                desiredTop = startBox.top + totalDyDp,
                                                safeW = safeWRef,
                                                safeH = safeHRef
                                            )
                                            workingLayout = next
                                            onDraftRef(next)
                                        }
                                        change.consume()
                                    }
                                } finally {
                                    onDraggingRef(false)
                                    if (dragged) {
                                        onCommitRef(workingLayout)
                                    }
                                }
                            }
                        }
                ) {
                    SafeAreaGuideOutline(
                        color = selectionColor.copy(alpha = 0.42f),
                        modifier = Modifier.fillMaxSize()
                    )

                    // Joystick Group (visual only; drag handled smoothly in stationary parent safe-area coordinates)
                    Box(
                        modifier = Modifier
                            .offset(x = resolved.joystick.left.dp, y = resolved.joystick.top.dp)
                            .size(resolved.joystick.size.dp)
                            .testTag("customizer_portrait_joystick")
                    ) {
                        KafeMeJoystick(
                            style = settings.joystickStyle,
                            theme = theme,
                            pressedKeys = emptySet(),
                            showHints = settings.showJoystickKeyHints,
                            hapticEnabled = false,
                            onKeyDown = {},
                            onKeyUp = {},
                            interactive = false,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (selectedTarget == ControlGroupTarget.JOYSTICK) {
                            SelectionRingOverlay(color = selectionColor, isCircle = true)
                        }
                    }

                    // Action Cluster Group (visual only; drag & tap-to-swap handled in stationary parent safe-area)
                    Box(
                        modifier = Modifier
                            .offset(x = resolved.actionCluster.left.dp, y = resolved.actionCluster.top.dp)
                            .size(resolved.actionCluster.size.dp)
                            .testTag("customizer_portrait_actions")
                    ) {
                        MaterialDiamondActionCluster(
                            theme = theme,
                            mapping = layout.actionButtons,
                            pressedKeys = emptySet(),
                            hapticEnabled = false,
                            onKeyDown = {},
                            onKeyUp = {},
                            buttonSize = (resolved.actionCluster.size / ControlLayoutSolver.DIAMOND_CLUSTER_RATIO).dp,
                            interactive = false,
                            highlightedSlot = swapSourceSlot,
                            highlightColor = selectionColor
                        )
                        if (selectedTarget == ControlGroupTarget.ACTION_CLUSTER) {
                            SelectionRingOverlay(color = selectionColor, isCircle = true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LandscapeCustomizablePanel(
    isLeftPanel: Boolean,
    sideInset: Dp,
    theme: ResolvedControlTheme,
    settings: EmulatorSettings,
    layout: LandscapeControlLayout,
    selectedTarget: ControlGroupTarget,
    swapSourceSlot: DiamondSlot?,
    onSelectTarget: (ControlGroupTarget) -> Unit,
    onActionSlotTap: (DiamondSlot) -> Unit,
    onDraggingChanged: (Boolean) -> Unit,
    onDraftLayoutChange: (LandscapeControlLayout) -> Unit,
    onCommitLayout: (LandscapeControlLayout) -> Unit,
    onSafeAreaMeasured: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val layoutRef by rememberUpdatedState(layout)
    val onDraftRef by rememberUpdatedState(onDraftLayoutChange)
    val onCommitRef by rememberUpdatedState(onCommitLayout)
    val onDraggingRef by rememberUpdatedState(onDraggingChanged)
    val onSelectRef by rememberUpdatedState(onSelectTarget)
    val onSlotTapRef by rememberUpdatedState(onActionSlotTap)
    val selectionColor = MaterialTheme.colorScheme.primary

    val panelTarget = if (isLeftPanel) {
        if (layout.swapSides) ControlGroupTarget.ACTION_CLUSTER else ControlGroupTarget.JOYSTICK
    } else {
        if (layout.swapSides) ControlGroupTarget.JOYSTICK else ControlGroupTarget.ACTION_CLUSTER
    }
    val panelTargetRef by rememberUpdatedState(panelTarget)

    AmbientControlBackdrop(
        theme = theme,
        isLiveAmbient = settings.liveAmbientTheme,
        edgeDirection = if (isLeftPanel) AmbientEdgeDirection.RIGHT_SEAM else AmbientEdgeDirection.LEFT_SEAM,
        ambientIntensity = settings.ambientIntensity,
        ambientBlur = settings.ambientBlur,
        modifier = modifier.fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isLeftPanel) Modifier.padding(start = sideInset)
                    else Modifier.padding(end = sideInset)
                )
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Vertical))
                .padding(vertical = 12.dp, horizontal = 10.dp)
                .alpha(settings.controlOpacity),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isLeftPanel) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MaterialSoftKeyPill(
                        label = "L",
                        theme = theme,
                        isPressed = false,
                        hapticEnabled = false,
                        onPress = {},
                        onRelease = {},
                        contentDesc = stringResource(R.string.cd_softkey_left),
                        testTag = "preview_soft_left_land",
                        interactive = false,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    )
                    MaterialCenterMenuButton(
                        theme = theme,
                        hapticEnabled = false,
                        onClick = {},
                        contentDesc = stringResource(R.string.cd_quick_menu),
                        testTag = "preview_menu_land",
                        interactive = false,
                        modifier = Modifier.size(48.dp)
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MaterialKeyboardButton(
                        theme = theme,
                        hapticEnabled = false,
                        isActive = false,
                        onClick = {},
                        contentDesc = stringResource(R.string.cd_keyboard),
                        testTag = "preview_keyboard_land",
                        interactive = false,
                        modifier = Modifier.size(48.dp)
                    )
                    MaterialSoftKeyPill(
                        label = "R",
                        theme = theme,
                        isPressed = false,
                        hapticEnabled = false,
                        onPress = {},
                        onRelease = {},
                        contentDesc = stringResource(R.string.cd_softkey_right),
                        testTag = "preview_soft_right_land",
                        interactive = false,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Safe area strictly below L (or ⋮/R) — matches VirtualGamepad 1:1 down to the sub-pixel
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                val safeW = maxWidth.value
                val safeH = maxHeight.value
                LaunchedEffect(safeW, safeH) {
                    onSafeAreaMeasured(safeW, safeH)
                }
                val safeWRef by rememberUpdatedState(safeW)
                val safeHRef by rememberUpdatedState(safeH)

                val box = ControlLayoutSolver.resolveLandscapeControl(
                    layout = layout,
                    target = panelTarget,
                    safeW = safeW,
                    safeH = safeH
                )
                val boxRef by rememberUpdatedState(box)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val currentTarget = panelTargetRef
                                val startBox = boxRef
                                val downXdp = down.position.x / density.density
                                val downYdp = down.position.y / density.density

                                val hitControl = downXdp in startBox.left..(startBox.left + startBox.size) &&
                                    downYdp in startBox.top..(startBox.top + startBox.size)
                                if (!hitControl) return@awaitEachGesture

                                onSelectRef(currentTarget)
                                var workingLayout = layoutRef
                                var dragged = false
                                val slop = viewConfiguration.touchSlop
                                onDraggingRef(true)

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Main)
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            if (!dragged && currentTarget == ControlGroupTarget.ACTION_CLUSTER) {
                                                val localTapPx = Offset(
                                                    x = down.position.x - startBox.left * density.density,
                                                    y = down.position.y - startBox.top * density.density
                                                )
                                                val tappedSlot = detectDiamondSlotAt(
                                                    pos = localTapPx,
                                                    clusterSizePx = startBox.size * density.density
                                                )
                                                if (tappedSlot != null) {
                                                    onSlotTapRef(tappedSlot)
                                                }
                                            }
                                            break
                                        }
                                        val totalMovePx = hypot(
                                            (change.position.x - down.position.x).toDouble(),
                                            (change.position.y - down.position.y).toDouble()
                                        ).toFloat()
                                        if (!dragged && totalMovePx > slop) {
                                            dragged = true
                                        }
                                        if (dragged) {
                                            val totalDxDp = (change.position.x - down.position.x) / density.density
                                            val totalDyDp = (change.position.y - down.position.y) / density.density
                                            val next = ControlLayoutSolver.moveLandscapeGroupTo(
                                                layout = workingLayout,
                                                target = currentTarget,
                                                desiredLeft = startBox.left + totalDxDp,
                                                desiredTop = startBox.top + totalDyDp,
                                                safeW = safeWRef,
                                                safeH = safeHRef
                                            )
                                            workingLayout = next
                                            onDraftRef(next)
                                        }
                                        change.consume()
                                    }
                                } finally {
                                    onDraggingRef(false)
                                    if (dragged) {
                                        onCommitRef(workingLayout)
                                    }
                                }
                            }
                        }
                ) {
                    SafeAreaGuideOutline(
                        color = selectionColor.copy(alpha = 0.42f),
                        modifier = Modifier.fillMaxSize()
                    )

                    Box(
                        modifier = Modifier
                            .offset(x = box.left.dp, y = box.top.dp)
                            .size(box.size.dp)
                            .testTag(
                                if (panelTarget == ControlGroupTarget.JOYSTICK) {
                                    "customizer_landscape_joystick"
                                } else {
                                    "customizer_landscape_actions"
                                }
                            )
                    ) {
                        if (panelTarget == ControlGroupTarget.JOYSTICK) {
                            KafeMeJoystick(
                                style = settings.joystickStyle,
                                theme = theme,
                                pressedKeys = emptySet(),
                                showHints = settings.showJoystickKeyHints,
                                hapticEnabled = false,
                                onKeyDown = {},
                                onKeyUp = {},
                                interactive = false,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            MaterialDiamondActionCluster(
                                theme = theme,
                                mapping = layout.actionButtons,
                                pressedKeys = emptySet(),
                                hapticEnabled = false,
                                onKeyDown = {},
                                onKeyUp = {},
                                buttonSize = (box.size / ControlLayoutSolver.DIAMOND_CLUSTER_RATIO).dp,
                                interactive = false,
                                highlightedSlot = swapSourceSlot,
                                highlightColor = selectionColor
                            )
                        }

                        if (selectedTarget == panelTarget) {
                            SelectionRingOverlay(color = selectionColor, isCircle = true)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Resolves which of the 4 diamond action button slots (TOP, LEFT, RIGHT, BOTTOM) was tapped
 * inside a square action cluster of [clusterSizePx].
 */
private fun detectDiamondSlotAt(pos: Offset, clusterSizePx: Float): DiamondSlot? {
    if (clusterSizePx <= 1f) return null
    val btnSize = clusterSizePx / ControlLayoutSolver.DIAMOND_CLUSTER_RATIO
    val halfBtn = btnSize * 0.5f
    val hitRadius = btnSize * 0.62f
    val halfCluster = clusterSizePx * 0.5f

    val centers = listOf(
        DiamondSlot.TOP to Offset(halfCluster, halfBtn),
        DiamondSlot.LEFT to Offset(halfBtn, halfCluster),
        DiamondSlot.RIGHT to Offset(clusterSizePx - halfBtn, halfCluster),
        DiamondSlot.BOTTOM to Offset(halfCluster, clusterSizePx - halfBtn)
    )

    val nearest = centers.minByOrNull { (_, center) ->
        hypot((pos.x - center.x).toDouble(), (pos.y - center.y).toDouble())
    } ?: return null

    val dist = hypot((pos.x - nearest.second.x).toDouble(), (pos.y - nearest.second.y).toDouble()).toFloat()
    return if (dist <= hitRadius) nearest.first else null
}

@Composable
private fun SafeAreaGuideOutline(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val dash = 6.dp.toPx()
        val stroke = 1.4.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(stroke, stroke),
            size = Size((size.width - stroke * 2f).coerceAtLeast(1f), (size.height - stroke * 2f).coerceAtLeast(1f)),
            cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
            style = Stroke(
                width = stroke,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash), 0f)
            )
        )
    }
}

@Composable
private fun SelectionRingOverlay(
    color: Color,
    isCircle: Boolean
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val stroke = 2.2.dp.toPx()
        if (isCircle) {
            drawCircle(
                color = color.copy(alpha = 0.85f),
                radius = size.minDimension * 0.5f - stroke * 0.5f,
                style = Stroke(
                    width = stroke,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx()), 0f)
                )
            )
        } else {
            drawRoundRect(
                color = color.copy(alpha = 0.85f),
                cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
                style = Stroke(width = stroke)
            )
        }
    }
}
