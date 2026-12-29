package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.isHorizontalOrTabletLayout
import com.example.ui.theme.isLiquidGlassStyle
import com.example.viewmodel.MainTab
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Floating Capsule Navigation Bar supporting both app styles:
 * - Portrait phone: horizontal bottom-center capsule.
 * - Horizontal / Tablet: vertical icon-only rail anchored to the bottom-right edge.
 *   - KafeME: vertical sliding primaryContainer pill; search remains top-right on each screen.
 *   - Liquid Glass: vertical frosted glass icon capsule above a detached circular Search orb;
 *     tapping Search morphs all tabs downward into the Search orb while expanding it horizontally
 *     leftward above the keyboard.
 */
@Composable
fun FloatingNavBar(
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    isSearchActive: Boolean = false,
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    searchPlaceholder: String = "Search",
    onToggleSearch: () -> Unit = {},
    showSettingsBadge: Boolean = false,
    isWideOverride: Boolean? = null,
    modifier: Modifier = Modifier
) {
    val isWide = isWideOverride ?: isHorizontalOrTabletLayout()
    if (isLiquidGlassStyle()) {
        if (isWide) {
            SwiftUiVerticalLiquidGlassTabBar(
                selectedTab = selectedTab,
                onSelectTab = onSelectTab,
                isSearchActive = isSearchActive,
                searchQuery = searchQuery,
                onSearchQueryChange = onSearchQueryChange,
                searchPlaceholder = searchPlaceholder,
                onToggleSearch = onToggleSearch,
                showSettingsBadge = showSettingsBadge,
                modifier = modifier
            )
        } else {
            SwiftUiLiquidGlassTabBar(
                selectedTab = selectedTab,
                onSelectTab = onSelectTab,
                isSearchActive = isSearchActive,
                searchQuery = searchQuery,
                onSearchQueryChange = onSearchQueryChange,
                searchPlaceholder = searchPlaceholder,
                onToggleSearch = onToggleSearch,
                showSettingsBadge = showSettingsBadge,
                modifier = modifier
            )
        }
        return
    }

    if (isWide) {
        VerticalKafeMeNavRail(
            selectedTab = selectedTab,
            onSelectTab = onSelectTab,
            showSettingsBadge = showSettingsBadge,
            modifier = modifier
        )
        return
    }

    val navTabs = listOf(
        Triple(MainTab.HOME, stringResource(R.string.nav_home), Icons.Rounded.Apps to "nav_tab_home"),
        Triple(MainTab.SETTINGS, stringResource(R.string.nav_settings), Icons.Outlined.Settings to "nav_tab_settings"),
        Triple(MainTab.STORE, stringResource(R.string.nav_store), Icons.Rounded.Storefront to "nav_tab_store")
    )
    val activeIndex = navTabs.indexOfFirst { it.first == selectedTab }.coerceAtLeast(0)
    val indicatorPos = remember { Animatable(activeIndex.toFloat()) }
    LaunchedEffect(activeIndex) {
        indicatorPos.animateTo(
            targetValue = activeIndex.toFloat(),
            animationSpec = spring(
                dampingRatio = 0.90f,
                stiffness = 420f
            )
        )
    }
    val clampedPos = indicatorPos.value.coerceIn(0f, navTabs.lastIndex.toFloat())
    val navDensity = LocalDensity.current
    val navPad = 6.dp
    val navGap = 5.dp

    Surface(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .widthIn(max = 368.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        )
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = navPad, vertical = navPad)
        ) {
            val totalGap = navGap * (navTabs.size - 1)
            val slotWidth = ((maxWidth - totalGap) / navTabs.size).coerceAtLeast(1.dp)
            val stepPx = with(navDensity) { (slotWidth + navGap).toPx() }
            val indicatorOffsetX = (clampedPos * stepPx).roundToInt()

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(
                    width = 1.2.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                ),
                modifier = Modifier
                    .offset { IntOffset(x = indicatorOffsetX, y = 0) }
                    .width(slotWidth)
                    .height(60.dp)
            ) {}

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(navGap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                navTabs.forEachIndexed { idx, (tab, label, iconAndTag) ->
                    FloatingNavPillItem(
                        label = label,
                        icon = iconAndTag.first,
                        selected = idx == activeIndex,
                        selectionProgress = (1f - abs(clampedPos - idx.toFloat())).coerceIn(0f, 1f),
                        onClick = { onSelectTab(tab) },
                        testTag = iconAndTag.second,
                        showBadge = showSettingsBadge && tab == MainTab.SETTINGS,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

private data class SwiftUiTabEntry(
    val index: Int,
    val tab: MainTab,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

@Composable
private fun SwiftUiLiquidGlassTabBar(
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    isSearchActive: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    searchPlaceholder: String,
    onToggleSearch: () -> Unit,
    showSettingsBadge: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val searchFocusRequester = remember { FocusRequester() }

    // Pressing Back when SwiftUI Search is active smoothly collapses back into the tab bar
    BackHandler(enabled = isSearchActive) {
        keyboardController?.hide()
        focusManager.clearFocus()
        onToggleSearch()
    }

    // Automatically focus the search input field when the Search orb morphs open
    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            delay(110L)
            runCatching { searchFocusRequester.requestFocus() }
            keyboardController?.show()
        } else {
            keyboardController?.hide()
            focusManager.clearFocus()
        }
    }

    val onSelectTabRef by rememberUpdatedState(onSelectTab)
    val onToggleSearchRef by rememberUpdatedState(onToggleSearch)

    val tabs = listOf(
        SwiftUiTabEntry(
            index = 0,
            tab = MainTab.HOME,
            label = stringResource(R.string.nav_home),
            icon = Icons.Rounded.GridView,
            testTag = "nav_tab_home"
        ),
        SwiftUiTabEntry(
            index = 1,
            tab = MainTab.SETTINGS,
            label = stringResource(R.string.nav_settings),
            icon = Icons.Rounded.Settings,
            testTag = "nav_tab_settings"
        ),
        SwiftUiTabEntry(
            index = 2,
            tab = MainTab.STORE,
            label = stringResource(R.string.nav_store),
            icon = Icons.Rounded.Storefront,
            testTag = "nav_tab_store"
        )
    )

    val activeIndex = when (selectedTab) {
        MainTab.HOME -> 0
        MainTab.SETTINGS -> 1
        MainTab.STORE -> 2
    }
    val activeIndexRef by rememberUpdatedState(activeIndex)

    // Smooth SwiftUI spring morph (0f = normal [Home|Settings] + (🔍), 1f = (ActiveTab) + [🔍 Search...])
    val searchMorph by animateFloatAsState(
        targetValue = if (isSearchActive) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f),
        label = "swiftui_tab_search_morph"
    )

    // Animatable tab lens position (0f..1f) exposing live velocity for liquid droplet physics
    val lensPos = remember { Animatable(activeIndex.toFloat()) }
    var isScrubbing by remember { mutableStateOf(false) }
    var isHolding by remember { mutableStateOf(false) }
    var dragSpeed by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(activeIndex, isScrubbing) {
        if (!isScrubbing) {
            lensPos.animateTo(
                targetValue = activeIndex.toFloat(),
                animationSpec = spring(
                    dampingRatio = 0.92f,
                    stiffness = 430f
                )
            )
        }
    }

    val currentPos = lensPos.value
    val visualPos = if (isScrubbing) {
        currentPos.coerceIn(-0.08f, tabs.lastIndex.toFloat() + 0.08f)
    } else {
        currentPos.coerceIn(0f, tabs.lastIndex.toFloat())
    }
    val liveVelocity = if (isScrubbing) dragSpeed else abs(lensPos.velocity)
    val speedFactor = (liveVelocity / 8.5f).coerceIn(0f, 1f)
    val isDropletEngaged = !isSearchActive && (isScrubbing || isHolding || abs(visualPos - activeIndex.toFloat()) > 0.025f)

    // Native SwiftUI 26/27 Liquid Glass droplet lens physics:
    // - At rest: crisp translucent inner selection pill inside the dock
    // - While held, scrubbed, or gliding: blooms smoothly into a clear magnifying droplet
    //   without overshooting outside the dock edges.
    val dropletScaleX by animateFloatAsState(
        targetValue = if (isDropletEngaged) 1.025f + speedFactor * 0.045f else 1f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f),
        label = "swiftui_tab_droplet_sx"
    )
    val dropletScaleY by animateFloatAsState(
        targetValue = if (isDropletEngaged) 1.15f - speedFactor * 0.03f else 1f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 460f),
        label = "swiftui_tab_droplet_sy"
    )
    val dropletClarity by animateFloatAsState(
        targetValue = if (isDropletEngaged) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 440f),
        label = "swiftui_tab_droplet_clarity"
    )

    // Unclipped vertical host (76.dp) so the blooming Liquid Glass lens overflows cleanly above/below the 60.dp capsule
    val dockHeight = 60.dp
    val hostHeight = 76.dp
    val gapWidth = 10.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 460.dp)
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .padding(horizontal = 16.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        val availableWidth = maxWidth
        val expandedTabPillWidth = 268.dp.coerceAtMost((availableWidth - 74.dp).coerceAtLeast(196.dp))
        val collapsedTabOrbWidth = 56.dp
        val collapsedSearchOrbWidth = 60.dp
        val expandedSearchPillWidth = (availableWidth - collapsedTabOrbWidth - gapWidth).coerceAtLeast(180.dp)

        val currentTabDockWidth = lerpDp(expandedTabPillWidth, collapsedTabOrbWidth, searchMorph)
        val currentTabDockHeight = lerpDp(dockHeight, 56.dp, searchMorph)
        val currentSearchWidth = lerpDp(collapsedSearchOrbWidth, expandedSearchPillWidth, searchMorph)
        val currentSearchHeight = lerpDp(dockHeight, 56.dp, searchMorph)

        val dockSidePad = 4.dp
        val slotWidth = ((expandedTabPillWidth - dockSidePad * 2f) / tabs.size).coerceAtLeast(1.dp)
        val slotWidthPx = with(density) { slotWidth.toPx() }
        val dockSidePadPx = with(density) { dockSidePad.toPx() }

        Row(
            modifier = Modifier.height(hostHeight),
            horizontalArrangement = Arrangement.spacedBy(gapWidth, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // LEFT CAPSULE: Main SwiftUI 26/27 Tab Dock ([Home | Settings]) <-> Collapsed Active Tab Orb
            val tabOrbInteraction = remember { MutableInteractionSource() }
            val tabOrbPressed by tabOrbInteraction.collectIsPressedAsState()
            val tabOrbPressScale by animateFloatAsState(
                targetValue = if (isSearchActive && tabOrbPressed) 1.09f else 1f,
                animationSpec = spring(dampingRatio = 0.52f, stiffness = 520f),
                label = "swiftui_collapsed_tab_swell"
            )

            Box(
                modifier = Modifier
                    .width(currentTabDockWidth)
                    .height(hostHeight)
                    .graphicsLayer {
                        scaleX = tabOrbPressScale
                        scaleY = tabOrbPressScale
                    }
                    .then(
                        if (!isSearchActive) {
                            Modifier.pointerInput(tabs.size, expandedTabPillWidth) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    isHolding = true
                                    var dragged = false
                                    var lastX = down.position.x
                                    var lastSlot = activeIndexRef
                                    val slop = viewConfiguration.touchSlop * 0.45f

                                    try {
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) {
                                                dragSpeed = 0f
                                                if (dragged) {
                                                    val snapped = lensPos.value.roundToInt().coerceIn(0, tabs.lastIndex)
                                                    if (snapped != activeIndexRef) {
                                                        onSelectTabRef(tabs[snapped].tab)
                                                    }
                                                    coroutineScope.launch {
                                                        lensPos.animateTo(
                                                            targetValue = snapped.toFloat(),
                                                            animationSpec = spring(
                                                                dampingRatio = 0.92f,
                                                                stiffness = 430f
                                                            )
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
                                                dragSpeed = (abs(stepDx) / slotWidthPx) * 28f

                                                val rawIndex = ((change.position.x - dockSidePadPx) / slotWidthPx) - 0.5f
                                                // Tight rubber-band resistance past outer tabs so the glass pill stays in dock
                                                val clamped = when {
                                                    rawIndex < 0f -> (rawIndex * 0.12f).coerceAtLeast(-0.08f)
                                                    rawIndex > tabs.lastIndex.toFloat() ->
                                                        (tabs.lastIndex.toFloat() + (rawIndex - tabs.lastIndex.toFloat()) * 0.12f)
                                                            .coerceAtMost(tabs.lastIndex.toFloat() + 0.08f)
                                                    else -> rawIndex
                                                }
                                                coroutineScope.launch {
                                                    lensPos.snapTo(clamped)
                                                }
                                                val hovered = rawIndex.roundToInt().coerceIn(0, tabs.lastIndex)
                                                if (hovered != lastSlot) {
                                                    lastSlot = hovered
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onSelectTabRef(tabs[hovered].tab)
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
                            }
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.CenterStart
            ) {
                // Layer 1: Frosted Liquid Glass Capsule Shell
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .width(currentTabDockWidth)
                        .height(currentTabDockHeight)
                        .swiftUiGlassDockSurface(isDark = isDark)
                        .then(
                            if (isSearchActive) {
                                Modifier
                                    .testTag("nav_tab_collapse_search")
                                    .clickable(
                                        interactionSource = tabOrbInteraction,
                                        indication = null,
                                        role = Role.Button,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onToggleSearchRef()
                                        }
                                    )
                            } else {
                                Modifier
                            }
                        )
                )

                // Layer 2: Unclipped SwiftUI 26/27 Liquid Glass Selection Pill -> Protruding Droplet Lens
                if (searchMorph < 0.85f) {
                    val lensAlpha = (1f - searchMorph * 1.4f).coerceIn(0f, 1f)
                    val lensLeftPx = (dockSidePadPx + slotWidthPx * visualPos).roundToInt()

                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .offset { IntOffset(x = lensLeftPx, y = 0) }
                            .width(slotWidth)
                            .height(dockHeight - 8.dp)
                            .graphicsLayer {
                                alpha = lensAlpha
                                scaleX = dropletScaleX
                                scaleY = dropletScaleY
                            }
                            .shadow(
                                elevation = if (isDropletEngaged) 14.dp else 0.dp,
                                shape = CircleShape,
                                ambientColor = Color.Black.copy(alpha = if (isDark) 0.52f else 0.22f),
                                spotColor = Color.Black.copy(alpha = if (isDark) 0.60f else 0.26f)
                            )
                            .drawWithCache {
                                val r = size.height * 0.5f
                                val corner = CornerRadius(r, r)
                                val c = dropletClarity.coerceIn(0f, 1f)
                                val outerStroke = 1.1.dp.toPx()
                                val innerStroke = 1.35.dp.toPx()
                                val bevelInset = 1.8.dp.toPx()
                                val disp = 0.95.dp.toPx() * c

                                // Resting subtle SwiftUI 26/27 inner selection pill
                                val restPillColor = if (isDark) {
                                    Color.White.copy(alpha = 0.14f * (1f - c))
                                } else {
                                    Color(0xFF000000).copy(alpha = 0.068f * (1f - c))
                                }

                                // Engaged crystal-clear magnifying Liquid Glass droplet interior
                                val dropletBody = if (isDark) {
                                    Brush.verticalGradient(
                                        0.00f to Color.White.copy(alpha = 0.24f * c),
                                        0.26f to Color.White.copy(alpha = 0.06f * c),
                                        0.55f to Color.Transparent,
                                        0.84f to Color.White.copy(alpha = 0.08f * c),
                                        1.00f to Color.White.copy(alpha = 0.20f * c)
                                    )
                                } else {
                                    Brush.verticalGradient(
                                        0.00f to Color.White.copy(alpha = 0.78f * c),
                                        0.24f to Color(0xFFF5F8FF).copy(alpha = 0.28f * c),
                                        0.55f to Color(0xFFEAF0FB).copy(alpha = 0.14f * c),
                                        0.84f to Color.White.copy(alpha = 0.38f * c),
                                        1.00f to Color.White.copy(alpha = 0.80f * c)
                                    )
                                }

                                val innerBevel = Brush.verticalGradient(
                                    0.00f to Color(0xFF1A2233).copy(alpha = (if (isDark) 0.24f else 0.13f) * c),
                                    0.20f to Color.Transparent,
                                    0.80f to Color.Transparent,
                                    1.00f to Color(0xFF1A2233).copy(alpha = (if (isDark) 0.28f else 0.15f) * c)
                                )

                                val specularRim = Brush.verticalGradient(
                                    0.0f to Color.White.copy(alpha = (if (isDark) 0.68f else 0.98f) * c),
                                    0.5f to Color.White.copy(alpha = (if (isDark) 0.20f else 0.74f) * c),
                                    1.0f to Color.White.copy(alpha = (if (isDark) 0.48f else 0.96f) * c)
                                )

                                val outerGlassEdge = if (isDark) {
                                    Color.White.copy(alpha = 0.24f * c)
                                } else {
                                    Color(0xFF8C94A6).copy(alpha = 0.74f * c)
                                }
                                val chromaCyan = Color(0xFF5AC8FA).copy(alpha = (if (isDark) 0.36f else 0.24f) * c)
                                val chromaViolet = Color(0xFFAF52DE).copy(alpha = (if (isDark) 0.30f else 0.20f) * c)

                                onDrawBehind {
                                    if (c < 0.98f) {
                                        drawRoundRect(color = restPillColor, cornerRadius = corner)
                                    }
                                    if (c > 0.01f) {
                                        drawRoundRect(brush = dropletBody, cornerRadius = corner)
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
                                            brush = specularRim,
                                            topLeft = Offset(bevelInset, bevelInset),
                                            size = Size(size.width - bevelInset * 2f, size.height - bevelInset * 2f),
                                            cornerRadius = CornerRadius((r - bevelInset).coerceAtLeast(0f)),
                                            style = Stroke(width = innerStroke)
                                        )
                                        drawRoundRect(
                                            color = outerGlassEdge,
                                            topLeft = Offset(outerStroke * 0.5f, outerStroke * 0.5f),
                                            size = Size(size.width - outerStroke, size.height - outerStroke),
                                            cornerRadius = corner,
                                            style = Stroke(width = outerStroke)
                                        )
                                    }
                                }
                            }
                    )
                }

                // Layer 3A: Expanded 3-Tab Items (Home, Store & Settings)
                if (searchMorph < 0.65f) {
                    val itemsAlpha = (1f - searchMorph * 1.8f).coerceIn(0f, 1f)
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .width(currentTabDockWidth)
                            .height(dockHeight)
                            .padding(horizontal = dockSidePad)
                            .alpha(itemsAlpha),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        tabs.forEach { entry ->
                            val proximity = (1f - abs(visualPos - entry.index.toFloat())).coerceIn(0f, 1f)
                            SwiftUiTabItem(
                                label = entry.label,
                                icon = entry.icon,
                                lensProximity = proximity,
                                dropletClarity = dropletClarity,
                                isSelected = entry.index == activeIndex,
                                showBadge = showSettingsBadge && entry.tab == MainTab.SETTINGS,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectTab(entry.tab)
                                },
                                testTag = entry.testTag,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(dockHeight)
                            )
                        }
                    }
                }

                // Layer 3B: Collapsed Active-Tab Orb Icon (visible while Search is expanded)
                if (searchMorph > 0.35f) {
                    val orbAlpha = ((searchMorph - 0.35f) / 0.65f).coerceIn(0f, 1f)
                    val activeIcon = when (selectedTab) {
                        MainTab.HOME -> Icons.Rounded.GridView
                        MainTab.STORE -> Icons.Rounded.Storefront
                        MainTab.SETTINGS -> Icons.Rounded.Settings
                    }
                    val activeLabel = when (selectedTab) {
                        MainTab.HOME -> stringResource(R.string.nav_home)
                        MainTab.STORE -> stringResource(R.string.nav_store)
                        MainTab.SETTINGS -> stringResource(R.string.nav_settings)
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(56.dp)
                            .alpha(orbAlpha),
                        contentAlignment = Alignment.Center
                    ) {
                        Box {
                            Icon(
                                imageVector = activeIcon,
                                contentDescription = activeLabel,
                                tint = if (isDark) Color.White else Color(0xFF1C1C1E),
                                modifier = Modifier.size(24.dp)
                            )
                            if (showSettingsBadge && selectedTab == MainTab.SETTINGS) {
                                NavUpdateRedDot(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 3.dp, y = (-2).dp)
                                )
                            }
                        }
                    }
                }
            }

            // RIGHT ORB <-> EXPANDED SEARCH PILL: Native SwiftUI `Tab(role: .search)`
            val searchOrbInteraction = remember { MutableInteractionSource() }
            val searchOrbPressed by searchOrbInteraction.collectIsPressedAsState()
            val searchOrbPressScale by animateFloatAsState(
                targetValue = if (!isSearchActive && searchOrbPressed) 1.09f else 1f,
                animationSpec = spring(dampingRatio = 0.52f, stiffness = 520f),
                label = "swiftui_search_orb_swell"
            )

            Box(
                modifier = Modifier
                    .width(currentSearchWidth)
                    .height(currentSearchHeight)
                    .graphicsLayer {
                        scaleX = searchOrbPressScale
                        scaleY = searchOrbPressScale
                    }
                    .swiftUiGlassDockSurface(isDark = isDark)
                    .then(
                        if (!isSearchActive) {
                            Modifier
                                .testTag("nav_tab_search")
                                .clickable(
                                    interactionSource = searchOrbInteraction,
                                    indication = null,
                                    role = Role.Tab,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleSearch()
                                    }
                                )
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                // Collapsed Search Orb Icon
                if (searchMorph < 0.45f) {
                    val iconAlpha = (1f - searchMorph * 2.4f).coerceIn(0f, 1f)
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.nav_search),
                        tint = if (isDark) Color.White else Color(0xFF1C1C1E),
                        modifier = Modifier
                            .size(24.dp)
                            .alpha(iconAlpha)
                    )
                }

                // Expanded Native SwiftUI 26/27 Morphing Search Input Field
                if (searchMorph > 0.30f) {
                    val fieldAlpha = ((searchMorph - 0.30f) / 0.70f).coerceIn(0f, 1f)
                    val textColor = if (isDark) Color.White else Color(0xFF000000)
                    val hintColor = if (isDark) Color(0xFF8E8E93) else Color(0xFF6C6C70)

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(fieldAlpha)
                            .padding(start = 16.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = hintColor,
                            modifier = Modifier.size(21.dp)
                        )

                        Spacer(modifier = Modifier.width(10.dp))

                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = searchPlaceholder,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Normal
                                    ),
                                    color = hintColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onSearchQueryChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = textColor
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        keyboardController?.hide()
                                        focusManager.clearFocus()
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocusRequester)
                                    .testTag("input_swiftui_bottom_search")
                            )
                        }

                        // Clear text or collapse Search orb back to normal Tab Bar (48.dp touch target)
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .testTag("btn_swiftui_search_close")
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(bounded = true),
                                    role = Role.Button,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (searchQuery.isNotEmpty()) {
                                            onSearchQueryChange("")
                                        } else {
                                            onToggleSearch()
                                        }
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_clear),
                                    tint = if (isDark) Color.White.copy(alpha = 0.85f) else Color(0xFF3C3C43),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Shared crystal frosted SwiftUI iOS 26/27 floating Liquid Glass capsule modifier used for the
 * main tab bar dock, the detached circular Search orb, and the expanded morphing Search pill.
 */
private fun Modifier.swiftUiGlassDockSurface(isDark: Boolean): Modifier = this
    .shadow(
        elevation = if (isDark) 20.dp else 16.dp,
        shape = CircleShape,
        ambientColor = Color.Black.copy(alpha = if (isDark) 0.65f else 0.16f),
        spotColor = Color.Black.copy(alpha = if (isDark) 0.72f else 0.20f)
    )
    .clip(CircleShape)
    .drawWithCache {
        val r = size.height * 0.5f
        val corner = CornerRadius(r, r)
        val strokeW = 1.05.dp.toPx()

        val bodyBrush = if (isDark) {
            Brush.verticalGradient(
                0.00f to Color(0xFF28292E).copy(alpha = 0.90f),
                0.50f to Color(0xFF1B1C20).copy(alpha = 0.88f),
                1.00f to Color(0xFF141519).copy(alpha = 0.92f)
            )
        } else {
            Brush.verticalGradient(
                0.00f to Color(0xFFFAFBFD).copy(alpha = 0.94f),
                0.55f to Color(0xFFF1F3F8).copy(alpha = 0.92f),
                1.00f to Color(0xFFE7EAF3).copy(alpha = 0.94f)
            )
        }

        val topSheen = Brush.verticalGradient(
            0.00f to Color.White.copy(alpha = if (isDark) 0.12f else 0.72f),
            0.28f to Color.Transparent,
            1.00f to Color.Transparent
        )

        val rimBrush = if (isDark) {
            Brush.verticalGradient(
                0.0f to Color.White.copy(alpha = 0.30f),
                0.5f to Color.White.copy(alpha = 0.10f),
                1.0f to Color.White.copy(alpha = 0.18f)
            )
        } else {
            Brush.verticalGradient(
                0.0f to Color(0xFFC2C7D4).copy(alpha = 0.90f),
                0.5f to Color(0xFFACB3C2).copy(alpha = 0.80f),
                1.0f to Color(0xFFBFC5D2).copy(alpha = 0.90f)
            )
        }

        onDrawBehind {
            drawRoundRect(brush = bodyBrush, cornerRadius = corner)
            drawRoundRect(brush = topSheen, cornerRadius = corner)
            drawRoundRect(
                brush = rimBrush,
                topLeft = Offset(strokeW * 0.5f, strokeW * 0.5f),
                size = Size(size.width - strokeW, size.height - strokeW),
                cornerRadius = corner,
                style = Stroke(width = strokeW)
            )
        }
    }

@Composable
private fun SwiftUiTabItem(
    label: String,
    icon: ImageVector,
    lensProximity: Float,
    dropletClarity: Float,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    showBadge: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 560f),
        label = "swiftui_tab_item_press"
    )
    // Live optical magnification underneath the Liquid Glass droplet (subtle at rest, up to 1.12x when lens engages)
    val opticalScale = (1f + (0.04f + 0.08f * dropletClarity) * lensProximity) * pressScale

    val inactiveColor = if (isDark) Color(0xFFF2F2F7).copy(alpha = 0.86f) else Color(0xFF1C1C1E)
    val activeAccent = MaterialTheme.colorScheme.primary
    val tintColor = lerp(inactiveColor, activeAccent, lensProximity)

    Column(
        modifier = modifier
            .testTag(testTag)
            .graphicsLayer {
                scaleX = opticalScale
                scaleY = opticalScale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tintColor,
                modifier = Modifier.size(23.dp)
            )
            if (showBadge) {
                NavUpdateRedDot(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-2).dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                lineHeight = 12.sp,
                fontWeight = if (isSelected || lensProximity > 0.5f) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = 0.1.sp
            ),
            color = tintColor,
            maxLines = 1
        )
    }
}

@Composable
private fun FloatingNavPillItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    selectionProgress: Float,
    onClick: () -> Unit,
    testTag: String,
    showBadge: Boolean = false,
    modifier: Modifier = Modifier
) {
    val contentColor = lerp(
        MaterialTheme.colorScheme.onSurfaceVariant,
        MaterialTheme.colorScheme.onPrimaryContainer,
        selectionProgress.coerceIn(0f, 1f)
    )

    Box(
        modifier = modifier
            .testTag(testTag)
            .defaultMinSize(minHeight = 60.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true),
                role = Role.Tab,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = contentColor,
                    modifier = Modifier.size(23.dp)
                )
                if (showBadge) {
                    NavUpdateRedDot(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 3.dp, y = (-2).dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 12.5.sp,
                    fontWeight = if (selected || selectionProgress > 0.5f) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NavUpdateRedDot(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(9.dp)
            .clip(CircleShape)
            .background(Color(0xFFFF3B30))
            .testTag("badge_nav_settings_update")
    )
}

/**
 * Horizontal / Tablet KafeME style vertical bottom-right icon navigation rail.
 * Keeps search at the top-right of each screen while rendering icon-only tabs inside a
 * floating pill with a smoothly sliding vertical primaryContainer indicator.
 */
@Composable
private fun VerticalKafeMeNavRail(
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    showSettingsBadge: Boolean = false,
    modifier: Modifier = Modifier
) {
    val navTabs = listOf(
        Triple(MainTab.HOME, stringResource(R.string.nav_home), Icons.Rounded.Apps to "nav_tab_home"),
        Triple(MainTab.SETTINGS, stringResource(R.string.nav_settings), Icons.Outlined.Settings to "nav_tab_settings"),
        Triple(MainTab.STORE, stringResource(R.string.nav_store), Icons.Rounded.Storefront to "nav_tab_store")
    )
    val activeIndex = navTabs.indexOfFirst { it.first == selectedTab }.coerceAtLeast(0)
    val indicatorPos = remember { Animatable(activeIndex.toFloat()) }
    LaunchedEffect(activeIndex) {
        indicatorPos.animateTo(
            targetValue = activeIndex.toFloat(),
            animationSpec = spring(
                dampingRatio = 0.90f,
                stiffness = 420f
            )
        )
    }
    val clampedPos = indicatorPos.value.coerceIn(0f, navTabs.lastIndex.toFloat())
    val density = LocalDensity.current
    val navPad = 6.dp
    val navGap = 4.dp
    val slotSize = 48.dp
    val stepPx = with(density) { (slotSize + navGap).toPx() }
    val indicatorOffsetY = (clampedPos * stepPx).roundToInt()

    Surface(
        modifier = modifier
            .windowInsetsPadding(
                WindowInsets.navigationBars.union(
                    WindowInsets.displayCutout.only(WindowInsetsSides.End)
                )
            )
            .padding(end = 16.dp, bottom = 14.dp)
            .width(slotSize + navPad * 2),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        )
    ) {
        Box(modifier = Modifier.padding(navPad)) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(
                    width = 1.2.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                ),
                modifier = Modifier
                    .offset { IntOffset(x = 0, y = indicatorOffsetY) }
                    .size(slotSize)
            ) {}

            Column(
                verticalArrangement = Arrangement.spacedBy(navGap),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                navTabs.forEachIndexed { idx, (tab, label, iconAndTag) ->
                    val selectionProgress = (1f - abs(clampedPos - idx.toFloat())).coerceIn(0f, 1f)
                    val contentColor = lerp(
                        MaterialTheme.colorScheme.onSurfaceVariant,
                        MaterialTheme.colorScheme.onPrimaryContainer,
                        selectionProgress
                    )
                    Box(
                        modifier = Modifier
                            .size(slotSize)
                            .testTag(iconAndTag.second)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(bounded = true),
                                role = Role.Tab,
                                onClick = { onSelectTab(tab) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box {
                            Icon(
                                imageVector = iconAndTag.first,
                                contentDescription = label,
                                tint = contentColor,
                                modifier = Modifier.size(23.dp)
                            )
                            if (showSettingsBadge && tab == MainTab.SETTINGS) {
                                NavUpdateRedDot(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 3.dp, y = (-2).dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Horizontal / Tablet Liquid Glass bottom-right vertical icon rail + detached Search orb.
 *
 * - Normal state: vertical frosted glass icon capsule (Home / Settings / Store) above a
 *   separate circular Search orb anchored bottom-right, with vertical droplet-lens scrubbing.
 * - Search state: all navbar tabs smoothly collapse/morph downward into the Search orb while
 *   the Search orb expands horizontally leftward above the keyboard with auto-focused input.
 */
@Composable
private fun SwiftUiVerticalLiquidGlassTabBar(
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    isSearchActive: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    searchPlaceholder: String,
    onToggleSearch: () -> Unit,
    showSettingsBadge: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val searchFocusRequester = remember { FocusRequester() }

    BackHandler(enabled = isSearchActive) {
        keyboardController?.hide()
        focusManager.clearFocus()
        onToggleSearch()
    }

    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            delay(110L)
            runCatching { searchFocusRequester.requestFocus() }
            keyboardController?.show()
        } else {
            keyboardController?.hide()
            focusManager.clearFocus()
        }
    }

    val onSelectTabRef by rememberUpdatedState(onSelectTab)
    val tabs = listOf(
        SwiftUiTabEntry(
            index = 0,
            tab = MainTab.HOME,
            label = stringResource(R.string.nav_home),
            icon = Icons.Rounded.GridView,
            testTag = "nav_tab_home"
        ),
        SwiftUiTabEntry(
            index = 1,
            tab = MainTab.SETTINGS,
            label = stringResource(R.string.nav_settings),
            icon = Icons.Rounded.Settings,
            testTag = "nav_tab_settings"
        ),
        SwiftUiTabEntry(
            index = 2,
            tab = MainTab.STORE,
            label = stringResource(R.string.nav_store),
            icon = Icons.Rounded.Storefront,
            testTag = "nav_tab_store"
        )
    )
    val activeIndex = when (selectedTab) {
        MainTab.HOME -> 0
        MainTab.SETTINGS -> 1
        MainTab.STORE -> 2
    }
    val activeIndexRef by rememberUpdatedState(activeIndex)

    val searchMorph by animateFloatAsState(
        targetValue = if (isSearchActive) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = 360f),
        label = "swiftui_vertical_search_morph"
    )

    val lensPos = remember { Animatable(activeIndex.toFloat()) }
    var isScrubbing by remember { mutableStateOf(false) }
    var isHolding by remember { mutableStateOf(false) }
    var dragSpeed by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(activeIndex, isScrubbing) {
        if (!isScrubbing) {
            lensPos.animateTo(
                targetValue = activeIndex.toFloat(),
                animationSpec = spring(dampingRatio = 0.92f, stiffness = 430f)
            )
        }
    }

    val currentPos = lensPos.value
    val visualPos = if (isScrubbing) {
        currentPos.coerceIn(-0.08f, tabs.lastIndex.toFloat() + 0.08f)
    } else {
        currentPos.coerceIn(0f, tabs.lastIndex.toFloat())
    }
    val liveVelocity = if (isScrubbing) dragSpeed else abs(lensPos.velocity)
    val speedFactor = (liveVelocity / 8.5f).coerceIn(0f, 1f)
    val isDropletEngaged = !isSearchActive && (isScrubbing || isHolding || abs(visualPos - activeIndex.toFloat()) > 0.025f)

    val dropletScaleX by animateFloatAsState(
        targetValue = if (isDropletEngaged) 1.14f - speedFactor * 0.03f else 1f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 460f),
        label = "swiftui_vtab_droplet_sx"
    )
    val dropletScaleY by animateFloatAsState(
        targetValue = if (isDropletEngaged) 1.03f + speedFactor * 0.045f else 1f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f),
        label = "swiftui_vtab_droplet_sy"
    )
    val dropletClarity by animateFloatAsState(
        targetValue = if (isDropletEngaged) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 440f),
        label = "swiftui_vtab_droplet_clarity"
    )

    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val railWidth = 60.dp
    val dockPad = 4.dp
    val slotHeight = 52.dp
    val slotWidth = railWidth - dockPad * 2
    val expandedRailHeight = slotHeight * tabs.size + dockPad * 2
    val slotHeightPx = with(density) { slotHeight.toPx() }
    val dockPadPx = with(density) { dockPad.toPx() }
    val searchOrbSize = 60.dp
    val expandedSearchHeight = if (imeVisible) 46.dp else 56.dp
    val verticalOuterPad = if (imeVisible) 6.dp else 14.dp
    val gapHeight = 10.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.navigationBars
                    .union(WindowInsets.ime)
                    .union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            )
            .padding(horizontal = 16.dp, vertical = verticalOuterPad),
        contentAlignment = Alignment.BottomEnd
    ) {
        val availableWidth = maxWidth
        val expandedSearchWidth = (availableWidth - 16.dp).coerceIn(220.dp, 540.dp)
        val currentSearchWidth = lerpDp(searchOrbSize, expandedSearchWidth, searchMorph)
        val currentSearchHeight = lerpDp(searchOrbSize, expandedSearchHeight, searchMorph)

        // All navbar tabs smoothly shrink & slide downward directly into the Search orb
        val morphClamped = searchMorph.coerceIn(0f, 1f)
        val railAlpha = (1f - morphClamped * 1.45f).coerceIn(0f, 1f)
        val railScale = 1f - morphClamped * 0.28f
        val railDropPx = with(density) { ((expandedRailHeight * 0.45f + gapHeight) * morphClamped).toPx() }

        Box(contentAlignment = Alignment.BottomEnd) {
            if (searchMorph < 0.92f) {
                Box(
                    modifier = Modifier
                        .padding(bottom = searchOrbSize + gapHeight)
                        .graphicsLayer {
                            alpha = railAlpha
                            scaleX = railScale
                            scaleY = railScale
                            translationY = railDropPx
                        }
                        .width(railWidth)
                        .height(expandedRailHeight)
                        .then(
                            if (!isSearchActive) {
                                Modifier.pointerInput(tabs.size) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        isHolding = true
                                        var dragged = false
                                        var lastY = down.position.y
                                        var lastSlot = activeIndexRef
                                        val slop = viewConfiguration.touchSlop * 0.45f

                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) {
                                                    dragSpeed = 0f
                                                    if (dragged) {
                                                        val snapped = lensPos.value.roundToInt().coerceIn(0, tabs.lastIndex)
                                                        if (snapped != activeIndexRef) {
                                                            onSelectTabRef(tabs[snapped].tab)
                                                        }
                                                        coroutineScope.launch {
                                                            lensPos.animateTo(
                                                                targetValue = snapped.toFloat(),
                                                                animationSpec = spring(dampingRatio = 0.92f, stiffness = 430f)
                                                            )
                                                        }
                                                    }
                                                    break
                                                }
                                                val totalDy = change.position.y - down.position.y
                                                if (!dragged && abs(totalDy) > slop) {
                                                    dragged = true
                                                    isScrubbing = true
                                                }
                                                if (dragged) {
                                                    val stepDy = change.position.y - lastY
                                                    lastY = change.position.y
                                                    dragSpeed = (abs(stepDy) / slotHeightPx) * 28f

                                                    val rawIndex = ((change.position.y - dockPadPx) / slotHeightPx) - 0.5f
                                                    val clamped = when {
                                                        rawIndex < 0f -> (rawIndex * 0.12f).coerceAtLeast(-0.08f)
                                                        rawIndex > tabs.lastIndex.toFloat() ->
                                                            (tabs.lastIndex.toFloat() + (rawIndex - tabs.lastIndex.toFloat()) * 0.12f)
                                                                .coerceAtMost(tabs.lastIndex.toFloat() + 0.08f)
                                                        else -> rawIndex
                                                    }
                                                    coroutineScope.launch { lensPos.snapTo(clamped) }
                                                    val hovered = rawIndex.roundToInt().coerceIn(0, tabs.lastIndex)
                                                    if (hovered != lastSlot) {
                                                        lastSlot = hovered
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        onSelectTabRef(tabs[hovered].tab)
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
                                }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    // Frosted Liquid Glass Vertical Capsule
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .swiftUiGlassDockSurface(isDark = isDark)
                    )

                    // Vertical Droplet Lens
                    val lensTopPx = (dockPadPx + slotHeightPx * visualPos).roundToInt()
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset { IntOffset(x = 0, y = lensTopPx) }
                            .width(slotWidth)
                            .height(slotHeight)
                            .graphicsLayer {
                                scaleX = dropletScaleX
                                scaleY = dropletScaleY
                            }
                            .shadow(
                                elevation = if (isDropletEngaged) 14.dp else 0.dp,
                                shape = CircleShape,
                                ambientColor = Color.Black.copy(alpha = if (isDark) 0.52f else 0.22f),
                                spotColor = Color.Black.copy(alpha = if (isDark) 0.60f else 0.26f)
                            )
                            .drawWithCache {
                                val r = size.minDimension * 0.5f
                                val corner = CornerRadius(r, r)
                                val c = dropletClarity.coerceIn(0f, 1f)
                                val outerStroke = 1.1.dp.toPx()
                                val bevelInset = 1.8.dp.toPx()
                                val disp = 0.95.dp.toPx() * c

                                val restPillColor = if (isDark) {
                                    Color.White.copy(alpha = 0.14f * (1f - c))
                                } else {
                                    Color.Black.copy(alpha = 0.068f * (1f - c))
                                }
                                val dropletBody = if (isDark) {
                                    Brush.verticalGradient(
                                        0.00f to Color.White.copy(alpha = 0.24f * c),
                                        0.26f to Color.White.copy(alpha = 0.06f * c),
                                        0.55f to Color.Transparent,
                                        0.84f to Color.White.copy(alpha = 0.08f * c),
                                        1.00f to Color.White.copy(alpha = 0.20f * c)
                                    )
                                } else {
                                    Brush.verticalGradient(
                                        0.00f to Color.White.copy(alpha = 0.78f * c),
                                        0.24f to Color(0xFFF5F8FF).copy(alpha = 0.28f * c),
                                        0.55f to Color(0xFFEAF0FB).copy(alpha = 0.14f * c),
                                        0.84f to Color.White.copy(alpha = 0.38f * c),
                                        1.00f to Color.White.copy(alpha = 0.80f * c)
                                    )
                                }
                                val specularRim = Brush.verticalGradient(
                                    0.0f to Color.White.copy(alpha = (if (isDark) 0.68f else 0.98f) * c),
                                    0.5f to Color.White.copy(alpha = (if (isDark) 0.20f else 0.74f) * c),
                                    1.0f to Color.White.copy(alpha = (if (isDark) 0.48f else 0.96f) * c)
                                )
                                val chromaCyan = Color(0xFF5AC8FA).copy(alpha = (if (isDark) 0.36f else 0.24f) * c)
                                val chromaViolet = Color(0xFFAF52DE).copy(alpha = (if (isDark) 0.30f else 0.20f) * c)
                                val outerGlassEdge = if (isDark) {
                                    Color.White.copy(alpha = 0.24f * c)
                                } else {
                                    Color(0xFF8C94A6).copy(alpha = 0.74f * c)
                                }

                                onDrawBehind {
                                    if (c < 0.98f) {
                                        drawRoundRect(color = restPillColor, cornerRadius = corner)
                                    }
                                    if (c > 0.01f) {
                                        drawRoundRect(brush = dropletBody, cornerRadius = corner)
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
                                            brush = specularRim,
                                            topLeft = Offset(bevelInset, bevelInset),
                                            size = Size(size.width - bevelInset * 2f, size.height - bevelInset * 2f),
                                            cornerRadius = CornerRadius((r - bevelInset).coerceAtLeast(0f)),
                                            style = Stroke(width = 1.35.dp.toPx())
                                        )
                                        drawRoundRect(
                                            color = outerGlassEdge,
                                            topLeft = Offset(outerStroke * 0.5f, outerStroke * 0.5f),
                                            size = Size(size.width - outerStroke, size.height - outerStroke),
                                            cornerRadius = corner,
                                            style = Stroke(width = outerStroke)
                                        )
                                    }
                                }
                            }
                    )

                    // Icon-only vertical tabs
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = dockPad, horizontal = dockPad),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        tabs.forEach { entry ->
                            val proximity = (1f - abs(visualPos - entry.index.toFloat())).coerceIn(0f, 1f)
                            val opticalScale = 1f + (0.04f + 0.08f * dropletClarity) * proximity
                            val inactiveColor = if (isDark) Color(0xFFF2F2F7).copy(alpha = 0.86f) else Color(0xFF1C1C1E)
                            val tintColor = lerp(inactiveColor, MaterialTheme.colorScheme.primary, proximity)

                            Box(
                                modifier = Modifier
                                    .width(slotWidth)
                                    .height(slotHeight)
                                    .testTag(entry.testTag)
                                    .graphicsLayer {
                                        scaleX = opticalScale
                                        scaleY = opticalScale
                                    }
                                    .clip(CircleShape)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Tab,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelectTab(entry.tab)
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Box {
                                    Icon(
                                        imageVector = entry.icon,
                                        contentDescription = entry.label,
                                        tint = tintColor,
                                        modifier = Modifier.size(23.dp)
                                    )
                                    if (showSettingsBadge && entry.tab == MainTab.SETTINGS) {
                                        NavUpdateRedDot(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = 3.dp, y = (-2).dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // BOTTOM-RIGHT SEARCH ORB <-> HORIZONTALLY EXPANDED SEARCH BAR
            val searchOrbInteraction = remember { MutableInteractionSource() }
            val searchOrbPressed by searchOrbInteraction.collectIsPressedAsState()
            val searchOrbPressScale by animateFloatAsState(
                targetValue = if (!isSearchActive && searchOrbPressed) 1.09f else 1f,
                animationSpec = spring(dampingRatio = 0.52f, stiffness = 520f),
                label = "swiftui_vsearch_orb_swell"
            )

            Box(
                modifier = Modifier
                    .width(currentSearchWidth)
                    .height(currentSearchHeight)
                    .graphicsLayer {
                        scaleX = searchOrbPressScale
                        scaleY = searchOrbPressScale
                    }
                    .swiftUiGlassDockSurface(isDark = isDark)
                    .then(
                        if (!isSearchActive) {
                            Modifier
                                .testTag("nav_tab_search")
                                .clickable(
                                    interactionSource = searchOrbInteraction,
                                    indication = null,
                                    role = Role.Tab,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleSearch()
                                    }
                                )
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (searchMorph < 0.45f) {
                    val iconAlpha = (1f - searchMorph * 2.4f).coerceIn(0f, 1f)
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.nav_search),
                        tint = if (isDark) Color.White else Color(0xFF1C1C1E),
                        modifier = Modifier
                            .size(24.dp)
                            .alpha(iconAlpha)
                    )
                }

                if (searchMorph > 0.30f) {
                    val fieldAlpha = ((searchMorph - 0.30f) / 0.70f).coerceIn(0f, 1f)
                    val textColor = if (isDark) Color.White else Color(0xFF000000)
                    val hintColor = if (isDark) Color(0xFF8E8E93) else Color(0xFF6C6C70)

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(fieldAlpha)
                            .padding(start = 16.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = hintColor,
                            modifier = Modifier.size(21.dp)
                        )

                        Spacer(modifier = Modifier.width(10.dp))

                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = searchPlaceholder,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Normal
                                    ),
                                    color = hintColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onSearchQueryChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = textColor
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        keyboardController?.hide()
                                        focusManager.clearFocus()
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocusRequester)
                                    .testTag("input_swiftui_bottom_search")
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .testTag("btn_swiftui_search_close")
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(bounded = true),
                                    role = Role.Button,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (searchQuery.isNotEmpty()) {
                                            onSearchQueryChange("")
                                        } else {
                                            onToggleSearch()
                                        }
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_clear),
                                    tint = if (isDark) Color.White.copy(alpha = 0.85f) else Color(0xFF3C3C43),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
