package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SettingsSuggest
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.AppColorStyle
import com.example.data.model.EmulatorSettings
import com.example.engine.shader.ShaderPreset
import com.example.ui.components.ProgressiveBlurScrollContainer
import com.example.ui.components.formatAppAccentLabel
import com.example.ui.components.formatControlBgColorLabel
import com.example.viewmodel.SettingsSubPage
import kotlin.math.roundToInt

private data class SettingsRowModel(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val isSwitch: Boolean = false,
    val checked: Boolean = false,
    val trailingSwatchColor: Color? = null,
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
 * Material 3 Expressive Settings Screen:
 * - Bold "Settings" title + circular Search button in top bar
 * - Clean icon + label section headers (General, Controls, Engine)
 * - Segmented grouped list items (24.dp outer radius, 6.dp inner radius, 3.dp vertical gap)
 * - Expressive switches with check/cross thumb icons & chevron navigation rows opening dedicated sub-pages
 */
@Composable
fun SettingsScreen(
    settings: EmulatorSettings,
    onOpenCustomizeControls: () -> Unit,
    onOpenSubPage: (SettingsSubPage) -> Unit,
    onToggleProgressiveBlur: (Boolean) -> Unit,
    onToggleLiveAmbient: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onToggleGameHaptics: (Boolean) -> Unit,
    onToggleIntegerScaling: (Boolean) -> Unit,
    onToggleCrtScanlines: (Boolean) -> Unit,
    onToggleAutoSave: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    val allSections = listOf(
        SettingsSectionModel(
            title = "General",
            icon = Icons.Outlined.SettingsSuggest,
            rows = listOf(
                SettingsRowModel(
                    id = "appearance",
                    title = "Appearance",
                    subtitle = buildList {
                        add("${settings.themeMode.label} theme")
                        add(settings.colorStyle.label)
                        if (settings.colorStyle == AppColorStyle.MONOCHROME &&
                            settings.appAccentColorArgb != EmulatorSettings.NO_ACCENT_COLOR_ARGB
                        ) {
                            add(formatAppAccentLabel(settings.appAccentColorArgb).substringBefore(" •"))
                        }
                        if (settings.pureBlackBackground) add("Pure Black")
                    }.joinToString(" • "),
                    icon = Icons.Outlined.Palette,
                    onClick = { onOpenSubPage(SettingsSubPage.APPEARANCE) },
                    testTag = "settings_row_appearance"
                ),
                SettingsRowModel(
                    id = "progressive_blur",
                    title = "Progressive blur",
                    subtitle = "Soft frosted header blur when scrolling Home and Settings",
                    icon = Icons.Outlined.BlurOn,
                    isSwitch = true,
                    checked = settings.progressiveBlur,
                    onToggle = onToggleProgressiveBlur,
                    testTag = "switch_progressive_blur"
                ),
                SettingsRowModel(
                    id = "live_ambient",
                    title = "Live ambient theme",
                    subtitle = "Match control background to running game colors",
                    icon = Icons.Outlined.AutoAwesome,
                    isSwitch = true,
                    checked = settings.liveAmbientTheme,
                    onToggle = onToggleLiveAmbient,
                    testTag = "switch_live_ambient"
                ),
                if (settings.liveAmbientTheme) {
                    SettingsRowModel(
                        id = "control_backdrop",
                        title = "Ambient mode settings",
                        subtitle = "Strength ${(settings.ambientIntensity * 100).roundToInt()}% • Smoothing ${formatAmbientSmoothing(settings.ambientSmoothing)} • Blur ${(settings.ambientBlur * 100).roundToInt()}%",
                        icon = Icons.Outlined.ColorLens,
                        onClick = { onOpenSubPage(SettingsSubPage.AMBIENT_STYLE) },
                        testTag = "settings_row_control_backdrop"
                    )
                } else {
                    SettingsRowModel(
                        id = "controls_background_color",
                        title = "Controls background colour",
                        subtitle = formatControlBgColorLabel(settings.controlBackgroundColorArgb),
                        icon = Icons.Outlined.ColorLens,
                        trailingSwatchColor = Color(settings.controlBackgroundColorArgb or 0xFF000000.toInt()),
                        onClick = { onOpenSubPage(SettingsSubPage.CONTROLS_BACKGROUND_COLOR) },
                        testTag = "settings_row_controls_bg_color"
                    )
                }
            )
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
                    onClick = onOpenCustomizeControls,
                    testTag = "settings_row_customize_controls"
                ),
                SettingsRowModel(
                    id = "haptics",
                    title = "Haptic feedback",
                    subtitle = "Tactile pulse on joystick sectors and buttons",
                    icon = Icons.Outlined.TouchApp,
                    isSwitch = true,
                    checked = settings.hapticFeedback,
                    onToggle = onToggleHaptics,
                    testTag = "switch_haptics"
                ),
                SettingsRowModel(
                    id = "game_haptics",
                    title = "Game haptics",
                    subtitle = "Vibrate on in-game events triggered by J2ME titles",
                    icon = Icons.Outlined.Vibration,
                    isSwitch = true,
                    checked = settings.gameHaptics,
                    onToggle = onToggleGameHaptics,
                    testTag = "switch_game_haptics"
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
                    onClick = { onOpenSubPage(SettingsSubPage.SHADERS) },
                    testTag = "settings_row_shaders"
                ),
                SettingsRowModel(
                    id = "scanlines",
                    title = "Retro LCD scanlines",
                    subtitle = "Quick toggle for CRT scanlines shader",
                    icon = Icons.Outlined.Tv,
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
                    onClick = { onOpenSubPage(SettingsSubPage.ENGINE_PERFORMANCE) },
                    testTag = "settings_row_performance"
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

    ProgressiveBlurScrollContainer(
        listState = listState,
        progressiveBlurEnabled = settings.progressiveBlur,
        modifier = modifier.fillMaxSize(),
        header = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
            ) {
                // Settings Top Bar matching Reference Image 3 ("Settings" + circular Search button)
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
                    fontSize = 28.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onBackground
            )

            Surface(
                shape = CircleShape,
                color = if (searchExpanded || searchQuery.isNotEmpty()) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier.size(48.dp)
            ) {
                IconButton(
                    onClick = {
                        if (searchExpanded) {
                            searchQuery = ""
                            searchExpanded = false
                        } else {
                            searchExpanded = true
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("btn_settings_search")
                ) {
                    Icon(
                        imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.cd_search_settings),
                        tint = if (searchExpanded || searchQuery.isNotEmpty()) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = searchExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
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
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_clear))
                        }
                    }
                } else null,
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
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
                top = topContentPadding + 4.dp,
                bottom = 136.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            filteredSections.forEach { section ->
                item(key = "section_${section.title}") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Section Header matching Reference Image 3 (small primary icon + bold title)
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

@Composable
private fun ExpressiveSettingsRow(
    model: SettingsRowModel,
    shape: RoundedCornerShape
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable {
                if (model.isSwitch) {
                    model.onToggle?.invoke(!model.checked)
                } else {
                    model.onClick?.invoke()
                }
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = model.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )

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
                ExpressiveIconSwitch(
                    checked = model.checked,
                    onCheckedChange = { model.onToggle?.invoke(it) },
                    testTag = model.testTag
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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

/**
 * Material 3 Expressive Switch with checkmark/cross inside thumb.
 */
@Composable
private fun ExpressiveIconSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        thumbContent = {
            Icon(
                imageVector = if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize)
            )
        },
        modifier = Modifier.testTag(testTag)
    )
}
