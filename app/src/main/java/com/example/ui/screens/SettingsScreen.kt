package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SettingsSuggest
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.AppColorStyle
import com.example.data.model.EmulatorSettings
import com.example.engine.shader.ShaderPreset
import com.example.ui.components.ProgressiveBlurScrollContainer
import com.example.ui.components.formatAppAccentLabel
import com.example.ui.components.formatControlBgColorLabel
import com.example.ui.theme.AdaptiveAppCard
import com.example.ui.theme.AdaptiveAppSwitch
import com.example.ui.theme.AdaptiveCircleIconButton
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.isLiquidGlassStyle
import com.example.viewmodel.SettingsSubPage
import kotlin.math.roundToInt

private data class SettingsRowModel(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val appleIcon: ImageVector,
    val appleTintTop: Color,
    val appleTintBottom: Color,
    val appleTrailingValue: String? = null,
    val isSwitch: Boolean = false,
    val checked: Boolean = false,
    val trailingSwatchColor: Color? = null,
    val isKafeMeBrandRow: Boolean = false,
    val showUpdateDot: Boolean = false,
    val onToggle: ((Boolean) -> Unit)? = null,
    val onClick: (() -> Unit)? = null,
    val testTag: String
)

private data class SettingsSectionModel(
    val title: String,
    val icon: ImageVector,
    val rows: List<SettingsRowModel>
)

/**
 * Adaptive Settings Screen:
 * - KafeME mode: Material 3 Expressive segmented grouped cards, outlined icons, and icon+title headers.
 * - Liquid Glass mode: Apple iOS 26 Settings layout with bold large navigation title, frosted glass
 *   search capsule, inset-grouped unified glass containers with indented hairline separators,
 *   vibrant iOS colorful squircle icon tiles, right-aligned detail values, and iOS 26 glass toggles.
 */
@Composable
fun SettingsScreen(
    settings: EmulatorSettings,
    currentVersion: String = "1.0.0",
    showAboutUpdateDot: Boolean = false,
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    searchExpanded: Boolean = false,
    onSearchExpandedChange: (Boolean) -> Unit = {},
    onOpenCustomizeControls: () -> Unit,
    onOpenSubPage: (SettingsSubPage) -> Unit,
    onToggleProgressiveBlur: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onToggleGameHaptics: (Boolean) -> Unit,
    onToggleIntegerScaling: (Boolean) -> Unit,
    onToggleCrtScanlines: (Boolean) -> Unit,
    onToggleAutoSave: (Boolean) -> Unit,
    onToggleCustomFilePicker: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(searchExpanded) {
        if (!searchExpanded && searchQuery.isNotEmpty()) {
            onSearchQueryChange("")
        }
    }

    val allSections = listOf(
        SettingsSectionModel(
            title = "General",
            icon = Icons.Outlined.SettingsSuggest,
            rows = buildList {
                add(
                    SettingsRowModel(
                        id = "appearance",
                        title = "Appearance",
                        subtitle = buildList {
                            if (settings.isLiquidGlass) add(settings.appStyle.label)
                            add("${settings.themeMode.label} theme")
                            add(settings.colorStyle.label)
                            if (settings.colorStyle == AppColorStyle.MONOCHROME &&
                                settings.appAccentColorArgb != EmulatorSettings.NO_ACCENT_COLOR_ARGB
                            ) {
                                add(formatAppAccentLabel(settings.appAccentColorArgb).substringBefore(" •"))
                            }
                            if (!settings.isLiquidGlass && settings.pureBlackBackground) add("Pure Black")
                        }.joinToString(" • "),
                        icon = Icons.Outlined.Palette,
                        appleIcon = Icons.Rounded.Palette,
                        appleTintTop = Color(0xFF2896FF),
                        appleTintBottom = Color(0xFF0066E6),
                        appleTrailingValue = settings.themeMode.label,
                        onClick = { onOpenSubPage(SettingsSubPage.APPEARANCE) },
                        testTag = "settings_row_appearance"
                    )
                )
                if (!settings.isLiquidGlass) {
                    add(
                        SettingsRowModel(
                            id = "progressive_blur",
                            title = "Progressive blur",
                            subtitle = "Soft frosted header blur when scrolling Home and Settings",
                            icon = Icons.Outlined.BlurOn,
                            appleIcon = Icons.Rounded.BlurOn,
                            appleTintTop = Color(0xFF66D4CF),
                            appleTintBottom = Color(0xFF2EB8B2),
                            isSwitch = true,
                            checked = settings.progressiveBlur,
                            onToggle = onToggleProgressiveBlur,
                            testTag = "switch_progressive_blur"
                        )
                    )
                }
                add(
                    SettingsRowModel(
                        id = "content_preferences",
                        title = "Content Preferences",
                        subtitle = if (settings.showNsfwListings) "Store • NSFW listings shown" else "Store • NSFW listings hidden",
                        icon = Icons.Outlined.Tune,
                        appleIcon = Icons.Rounded.Tune,
                        appleTintTop = Color(0xFF5E5CE6),
                        appleTintBottom = Color(0xFF3A37C8),
                        appleTrailingValue = if (settings.showNsfwListings) "NSFW on" else "Filtered",
                        onClick = { onOpenSubPage(SettingsSubPage.CONTENT_PREFERENCES) },
                        testTag = "settings_row_content_preferences"
                    )
                )
                add(
                    SettingsRowModel(
                        id = "game_haptics",
                        title = "Game haptics",
                        subtitle = "Vibrate on in-game events triggered by J2ME titles",
                        icon = Icons.Outlined.Vibration,
                        appleIcon = Icons.Rounded.Vibration,
                        appleTintTop = Color(0xFFFF4D73),
                        appleTintBottom = Color(0xFFE01E48),
                        isSwitch = true,
                        checked = settings.gameHaptics,
                        onToggle = onToggleGameHaptics,
                        testTag = "switch_game_haptics"
                    )
                )
            }
        ),
        SettingsSectionModel(
            title = "Controls",
            icon = Icons.Outlined.AutoFixHigh,
            rows = listOf(
                SettingsRowModel(
                    id = "customize_controls",
                    title = "Customize controls",
                    subtitle = "Layout, size, opacity ${(settings.controlOpacity * 100).roundToInt()}%, diagonal badges & key swap",
                    icon = Icons.Outlined.DashboardCustomize,
                    appleIcon = Icons.Rounded.SportsEsports,
                    appleTintTop = Color(0xFF706EF2),
                    appleTintBottom = Color(0xFF4845C7),
                    appleTrailingValue = "${(settings.controlOpacity * 100).roundToInt()}%",
                    onClick = onOpenCustomizeControls,
                    testTag = "settings_row_customize_controls"
                ),
                SettingsRowModel(
                    id = "controls_theme",
                    title = "Controls theme",
                    subtitle = if (settings.liveAmbientTheme) {
                        "${settings.controlPreset.label} • Ambient • Strength ${(settings.ambientIntensity * 100).roundToInt()}%"
                    } else {
                        "${settings.controlPreset.label} • Monochrome • ${formatControlBgColorLabel(settings.controlBackgroundColorArgb).substringBefore(" •")}"
                    },
                    icon = Icons.Outlined.ColorLens,
                    appleIcon = Icons.Rounded.ColorLens,
                    appleTintTop = Color(0xFFC86BF5),
                    appleTintBottom = Color(0xFF9A3CD4),
                    appleTrailingValue = if (settings.liveAmbientTheme) "Ambient" else "Monochrome",
                    trailingSwatchColor = if (!settings.liveAmbientTheme) {
                        Color(settings.controlBackgroundColorArgb or 0xFF000000.toInt())
                    } else {
                        null
                    },
                    onClick = { onOpenSubPage(SettingsSubPage.CONTROLS_THEME) },
                    testTag = "settings_row_controls_theme"
                ),
                SettingsRowModel(
                    id = "haptics",
                    title = "Controls haptics",
                    subtitle = "Tactile pulse on joystick sectors and buttons",
                    icon = Icons.Outlined.TouchApp,
                    appleIcon = Icons.Rounded.TouchApp,
                    appleTintTop = Color(0xFFFFAE2B),
                    appleTintBottom = Color(0xFFE87E00),
                    isSwitch = true,
                    checked = settings.hapticFeedback,
                    onToggle = onToggleHaptics,
                    testTag = "switch_haptics"
                )
            )
        ),
        SettingsSectionModel(
            title = "Files",
            icon = Icons.Outlined.Folder,
            rows = listOf(
                SettingsRowModel(
                    id = "custom_file_picker",
                    title = "Custom file picker",
                    subtitle = "Uses KafeME's built-in file picker instead of the system one",
                    icon = Icons.Outlined.Folder,
                    appleIcon = Icons.Rounded.Folder,
                    appleTintTop = Color(0xFF7B77F5),
                    appleTintBottom = Color(0xFF544FD6),
                    isSwitch = true,
                    checked = settings.customFilePicker,
                    onToggle = onToggleCustomFilePicker,
                    testTag = "switch_custom_file_picker"
                ),
                SettingsRowModel(
                    id = "storage_management",
                    title = "Storage management",
                    subtitle = "Shows disk usage and clears cached files",
                    icon = Icons.Outlined.Storage,
                    appleIcon = Icons.Rounded.Storage,
                    appleTintTop = Color(0xFF8E8CF7),
                    appleTintBottom = Color(0xFF5C58D9),
                    onClick = { onOpenSubPage(SettingsSubPage.STORAGE_MANAGEMENT) },
                    testTag = "settings_row_storage_management"
                )
            )
        ),
        SettingsSectionModel(
            title = "Engine",
            icon = Icons.Outlined.Memory,
            rows = listOf(
                SettingsRowModel(
                    id = "auto_save",
                    title = "Auto-save progress",
                    subtitle = "Automatically persist RMS & game saves periodically and on exit",
                    icon = Icons.Outlined.Save,
                    appleIcon = Icons.Rounded.Save,
                    appleTintTop = Color(0xFF44DF6B),
                    appleTintBottom = Color(0xFF24B347),
                    isSwitch = true,
                    checked = settings.autoSaveEnabled,
                    onToggle = onToggleAutoSave,
                    testTag = "switch_auto_save"
                ),
                SettingsRowModel(
                    id = "pixel_perfect",
                    title = "Strict integer scaling",
                    subtitle = "Lock to whole-pixel multiples instead of edge-to-edge full screen",
                    icon = Icons.Outlined.GridOn,
                    appleIcon = Icons.Rounded.GridOn,
                    appleTintTop = Color(0xFF64D2FF),
                    appleTintBottom = Color(0xFF1D96D8),
                    isSwitch = true,
                    checked = settings.integerPixelScaling,
                    onToggle = onToggleIntegerScaling,
                    testTag = "switch_integer_scaling"
                ),
                SettingsRowModel(
                    id = "shaders_engine",
                    title = "Shaders engine",
                    subtitle = buildString {
                        if (settings.shaderPreset == ShaderPreset.CUSTOM_GLSL && settings.customShaderName.isNotBlank()) {
                            append("Custom • ${settings.customShaderName}")
                        } else {
                            append(settings.shaderPreset.label)
                        }
                        if (settings.shaderPreset.supportsIntensity) {
                            append(" • ${(settings.shaderIntensity * 100f).roundToInt()}%")
                        }
                    },
                    icon = Icons.Outlined.Tune,
                    appleIcon = Icons.Rounded.AutoFixHigh,
                    appleTintTop = Color(0xFF3399FF),
                    appleTintBottom = Color(0xFF4E54E8),
                    appleTrailingValue = if (settings.shaderPreset == ShaderPreset.CUSTOM_GLSL && settings.customShaderName.isNotBlank()) {
                        "Custom"
                    } else {
                        settings.shaderPreset.label
                    },
                    onClick = { onOpenSubPage(SettingsSubPage.SHADERS) },
                    testTag = "settings_row_shaders"
                ),
                SettingsRowModel(
                    id = "scanlines",
                    title = "Retro LCD scanlines",
                    subtitle = "Quick toggle for CRT scanlines shader",
                    icon = Icons.Outlined.Tv,
                    appleIcon = Icons.Rounded.Tv,
                    appleTintTop = Color(0xFF98989D),
                    appleTintBottom = Color(0xFF636366),
                    isSwitch = true,
                    checked = settings.crtScanlines,
                    onToggle = onToggleCrtScanlines,
                    testTag = "switch_crt_scanlines"
                ),
                SettingsRowModel(
                    id = "performance",
                    title = "Performance & audio",
                    subtitle = "${settings.targetFps} FPS • ${if (settings.showFpsCounter) "FPS overlay on" else "FPS hidden"} • ${if (settings.enableRetroAudio) "Audio on" else "Muted"}",
                    icon = Icons.Outlined.Speed,
                    appleIcon = Icons.Rounded.Speed,
                    appleTintTop = Color(0xFFFF5A52),
                    appleTintBottom = Color(0xFFD92B22),
                    appleTrailingValue = "${settings.targetFps} FPS",
                    onClick = { onOpenSubPage(SettingsSubPage.ENGINE_PERFORMANCE) },
                    testTag = "settings_row_performance"
                )
            )
        ),
        SettingsSectionModel(
            title = "About",
            icon = Icons.Outlined.Info,
            rows = listOf(
                SettingsRowModel(
                    id = "about_kafeme",
                    title = "KafeME",
                    subtitle = "Version $currentVersion",
                    icon = Icons.Outlined.Info,
                    appleIcon = Icons.Outlined.Info,
                    appleTintTop = Color(0xFF7B5CFA),
                    appleTintBottom = Color(0xFF2B8CF0),
                    appleTrailingValue = "Version $currentVersion",
                    isKafeMeBrandRow = true,
                    showUpdateDot = showAboutUpdateDot,
                    onClick = { onOpenSubPage(SettingsSubPage.ABOUT_KAFEME) },
                    testTag = "settings_row_about_kafeme"
                )
            )
        )
    )

    val filteredSections = remember(allSections, searchQuery) {
        if (searchQuery.isBlank()) {
            allSections
        } else {
            val q = searchQuery.trim()
            allSections.mapNotNull { section ->
                val matched = section.rows.filter {
                    it.title.contains(q, ignoreCase = true) ||
                        it.subtitle.contains(q, ignoreCase = true) ||
                        section.title.contains(q, ignoreCase = true)
                }
                if (matched.isEmpty()) null else section.copy(rows = matched)
            }
        }
    }

    val liquid = isLiquidGlassStyle()
    val isDark = LocalIsDarkTheme.current

    ProgressiveBlurScrollContainer(
        listState = listState,
        progressiveBlurEnabled = settings.effectiveProgressiveBlur,
        modifier = modifier.fillMaxSize(),
        header = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.nav_settings),
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = if (liquid) 34.sp else 28.sp,
                            lineHeight = if (liquid) 40.sp else 34.sp,
                            fontWeight = if (liquid) FontWeight.Bold else FontWeight.SemiBold,
                            letterSpacing = if (liquid) (-0.8).sp else 0.sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    if (!liquid) {
                        val searchActive = searchExpanded || searchQuery.isNotEmpty()
                        AdaptiveCircleIconButton(
                            onClick = {
                                if (searchExpanded) {
                                    onSearchQueryChange("")
                                    onSearchExpandedChange(false)
                                } else {
                                    onSearchExpandedChange(true)
                                }
                            },
                            isActive = searchActive,
                            buttonTestTag = "btn_settings_search"
                        ) {
                            Icon(
                                imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.cd_search_settings),
                                tint = if (searchActive) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = !liquid && searchExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.search_settings_hint),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    if (searchQuery.isNotEmpty()) {
                                        onSearchQueryChange("")
                                    } else {
                                        onSearchExpandedChange(false)
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_clear))
                            }
                        },
                        shape = CircleShape,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = if (liquid) {
                                if (isDark) Color(0xFF1C1C1E) else Color.White
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            unfocusedContainerColor = if (liquid) {
                                if (isDark) Color(0xFF1C1C1E) else Color.White
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = if (liquid) {
                                if (isDark) Color(0xFF38383A) else Color(0xFFD1D1D6)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 12.dp)
                            .testTag("input_settings_search")
                    )
                }
            }
        }
    ) { topContentPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = topContentPadding + if (liquid) 6.dp else 4.dp,
                bottom = 136.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            filteredSections.forEach { section ->
                item(key = "section_${section.title}") {
                    if (liquid) {
                        AppleSettingsSectionCard(section = section)
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Material 3 Expressive Section Header (small primary icon + bold title)
                            Row(
                                modifier = Modifier.padding(start = 14.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = section.icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = section.title,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            // Segmented Grouped List Cards
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                section.rows.forEachIndexed { idx, row ->
                                    val shape = segmentedItemShape(idx, section.rows.size)
                                    ExpressiveSettingsRow(
                                        model = row,
                                        shape = shape
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Apple iOS 26 Inset-Grouped Settings Section Card:
 * - Clean uppercase iOS section header (e.g. GENERAL, CONTROLS, ENGINE) above the grouped card
 * - Clean solid rounded container (#FFFFFF light / #1C1C1E dark, 26.dp corners) — NOT Liquid Glass
 * - Crisp indented hairline separators aligned to row title text, clearly visible in both Dark and Light modes
 */
@Composable
private fun AppleSettingsSectionCard(
    section: SettingsSectionModel
) {
    val isDark = LocalIsDarkTheme.current
    val headerColor = if (isDark) Color(0xFF8E8E93) else Color(0xFF6D6D72)
    val dividerColor = if (isDark) {
        Color(0xFF38383A)
    } else {
        Color(0xFFC2C2CC)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = section.title.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.45.sp
            ),
            color = headerColor,
            modifier = Modifier.padding(start = 16.dp, bottom = 7.dp)
        )

        AdaptiveAppCard(
            shape = RoundedCornerShape(26.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                section.rows.forEachIndexed { idx, row ->
                    AppleSettingsRow(model = row)
                    if (idx < section.rows.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 60.dp, end = 16.dp),
                            thickness = if (isDark) 0.65.dp else 0.9.dp,
                            color = dividerColor
                        )
                    }
                }
            }
        }
    }
}

/**
 * Apple iOS 26 Settings Row:
 * - Vibrant 30.dp iOS rounded-square icon tile with crisp white symbol
 * - Clean single-line title matching native iOS Settings density (52.dp min height)
 * - Trailing Apple iOS 26 Liquid Glass toggle OR right-aligned muted value + muted chevron
 */
@Composable
private fun AppleSettingsRow(
    model: SettingsRowModel
) {
    val isDark = LocalIsDarkTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val chevronTint = if (isDark) Color(0xFF5A5A5E) else Color(0xFFAEAEB6)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = {
                    if (model.isSwitch) {
                        model.onToggle?.invoke(!model.checked)
                    } else {
                        model.onClick?.invoke()
                    }
                }
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (model.isKafeMeBrandRow) {
            KafeMeBrandMark(
                size = 30.dp,
                cornerRadius = 7.5.dp
            )
        } else {
            AppleSquircleIconBadge(
                icon = model.appleIcon,
                tintTop = model.appleTintTop,
                tintBottom = model.appleTintBottom
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Text(
            text = model.title,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 17.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = (-0.25).sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.width(10.dp))

        if (model.isSwitch) {
            AdaptiveAppSwitch(
                checked = model.checked,
                onCheckedChange = { model.onToggle?.invoke(it) },
                testTag = model.testTag
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (model.showUpdateDot) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF3B30))
                            .testTag("badge_settings_kafeme_update")
                    )
                }
                model.trailingSwatchColor?.let { swatch ->
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .border(
                                width = 0.75.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                shape = CircleShape
                            )
                    )
                }
                model.appleTrailingValue?.let { valueText ->
                    Text(
                        text = valueText,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Normal
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = chevronTint,
                    modifier = Modifier
                        .size(20.dp)
                        .testTag(model.testTag)
                )
            }
        }
    }
}

/**
 * Clean Apple iOS rounded-square (squircle) icon badge with crisp solid/subtle-gradient
 * system tint and centered pure-white symbol.
 */
@Composable
private fun AppleSquircleIconBadge(
    icon: ImageVector,
    tintTop: Color,
    tintBottom: Color,
    modifier: Modifier = Modifier
) {
    val badgeShape = RoundedCornerShape(7.5.dp)
    Box(
        modifier = modifier
            .size(30.dp)
            .clip(badgeShape)
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(tintTop, tintBottom)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ExpressiveSettingsRow(
    model: SettingsRowModel,
    shape: RoundedCornerShape
) {
    AdaptiveAppCard(
        shape = shape,
        onClick = {
            if (model.isSwitch) {
                model.onToggle?.invoke(!model.checked)
            } else {
                model.onClick?.invoke()
            }
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (model.isKafeMeBrandRow) {
                KafeMeBrandMark(
                    size = 28.dp,
                    monochromeTint = MaterialTheme.colorScheme.primary
                )
            } else {
                Icon(
                    imageVector = model.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(18.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = model.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = model.subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            if (model.isSwitch) {
                AdaptiveAppSwitch(
                    checked = model.checked,
                    onCheckedChange = { model.onToggle?.invoke(it) },
                    testTag = model.testTag
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (model.showUpdateDot) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF3B30))
                                .testTag("badge_settings_kafeme_update")
                        )
                    }
                    model.trailingSwatchColor?.let { swatch ->
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(
                                    width = 1.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    shape = CircleShape
                                )
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(22.dp)
                            .testTag(model.testTag)
                    )
                }
            }
        }
    }
}
