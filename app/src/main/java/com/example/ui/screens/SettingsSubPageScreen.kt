package com.example.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.AppColorStyle
import com.example.data.model.AppStyle
import com.example.data.model.AppThemeMode
import com.example.data.model.AppUpdateUiState
import com.example.data.model.ControlPalettePreset
import com.example.data.model.EmulatorSettings
import com.example.data.model.UpdateChannel
import com.example.engine.shader.ShaderPreset
import com.example.ui.components.AppAccentPresets
import com.example.ui.components.ControlBackgroundColorPaletteContent
import com.example.ui.components.ExpressiveColorPaletteGrid
import com.example.ui.components.ExpressiveSegmentedButtonRow
import com.example.ui.components.ProgressiveBlurScrollContainer
import com.example.ui.components.SegmentedButtonOption
import com.example.ui.theme.AdaptiveAppButton
import com.example.ui.theme.AdaptiveAppCard
import com.example.ui.theme.AdaptiveAppSlider
import com.example.ui.theme.AdaptiveAppSwitch
import com.example.ui.theme.AdaptiveCircleIconButton
import com.example.ui.theme.AdaptiveDropdownMenu
import com.example.ui.theme.AdaptiveDropdownMenuItem
import com.example.ui.theme.AdaptiveGlassBadge
import com.example.ui.theme.GlassButtonVariant
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.isLiquidGlassStyle
import com.example.viewmodel.SettingsSubPage
import java.util.Locale
import kotlin.math.roundToInt

internal fun formatAmbientSmoothing(seconds: Float): String {
    return if (seconds < 0.05f) "0s" else String.format(Locale.US, "%.1fs", seconds)
}

/**
 * Full-screen Material 3 Expressive sub-pages for Settings options
 * (replacing the previous slide-up modal sheets):
 * - Appearance
 * - Ambient mode settings
 * - Controls background colour
 * - Performance & audio
 */
@Composable
fun SettingsSubPageScreen(
    page: SettingsSubPage,
    settings: EmulatorSettings,
    onBack: () -> Unit,
    onSelectAppStyle: (AppStyle) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectColorStyle: (AppColorStyle) -> Unit,
    onSelectAppAccentColor: (Int) -> Unit,
    onResetAppAccentColor: () -> Unit,
    onTogglePureBlackBackground: (Boolean) -> Unit,
    onToggleLiveAmbient: (Boolean) -> Unit,
    onAmbientIntensityChange: (Float) -> Unit,
    onAmbientSmoothingChange: (Float) -> Unit,
    onAmbientBlurChange: (Float) -> Unit,
    onResetAmbientSettings: () -> Unit,
    onSelectControlPreset: (ControlPalettePreset) -> Unit,
    onSelectControlBackgroundColor: (Int) -> Unit,
    onSelectShaderPreset: (ShaderPreset) -> Unit,
    onShaderIntensityChange: (Float) -> Unit,
    onImportCustomShaderClick: () -> Unit,
    onClearCustomShader: () -> Unit,
    onSelectTargetFps: (Int) -> Unit,
    onToggleFpsCounter: (Boolean) -> Unit,
    onToggleRetroAudio: (Boolean) -> Unit,
    onToggleShowNsfwListings: (Boolean) -> Unit = {},
    updateUiState: AppUpdateUiState = AppUpdateUiState(currentVersion = "1.0.0"),
    onSelectUpdateChannel: (UpdateChannel) -> Unit = {},
    onOpenUpdateInfoPage: () -> Unit = {},
    onRetryUpdateCheck: () -> Unit = {},
    onStartUpdateDownload: () -> Unit = {},
    onInstallUpdate: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var showNsfwConfirmDialog by remember { mutableStateOf(false) }
    var aboutMenuExpanded by remember { mutableStateOf(false) }
    val isBetaSubscribed = settings.updateChannel == UpdateChannel.BETA

    val liquid = isLiquidGlassStyle()
    val isDark = LocalIsDarkTheme.current
    val iosSectionHeaderColor = if (isDark) Color(0xFF8E8E93) else Color(0xFF6D6D72)
    val listState = rememberLazyListState()
    val pageTitle = when (page) {
        SettingsSubPage.APPEARANCE -> "Appearance"
        SettingsSubPage.CONTENT_PREFERENCES -> "Content Preferences"
        SettingsSubPage.CONTROLS_THEME -> "Controls theme"
        SettingsSubPage.STORAGE_MANAGEMENT -> "Storage management"
        SettingsSubPage.SHADERS -> "Shaders engine"
        SettingsSubPage.ENGINE_PERFORMANCE -> "Performance & audio"
        SettingsSubPage.ABOUT_KAFEME -> "KafeME"
        SettingsSubPage.UPDATE_INFO -> "Update available"
    }

    val aboutOverflowMenu: @Composable (Modifier) -> Unit = { anchorMod ->
        Box(modifier = anchorMod) {
            AdaptiveCircleIconButton(
                onClick = { aboutMenuExpanded = true },
                buttonTestTag = "btn_about_more_menu"
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "More options",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            AdaptiveDropdownMenu(
                expanded = aboutMenuExpanded,
                onDismissRequest = { aboutMenuExpanded = false }
            ) {
                AdaptiveDropdownMenuItem(
                    text = "Beta updates",
                    selected = isBetaSubscribed,
                    onClick = {
                        aboutMenuExpanded = false
                        val next = if (isBetaSubscribed) UpdateChannel.STABLE else UpdateChannel.BETA
                        onSelectUpdateChannel(next)
                    },
                    trailingIcon = if (isBetaSubscribed) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Subscribed",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else null,
                    modifier = Modifier.testTag("menu_item_beta_updates")
                )
            }
        }
    }

    val isWideSubPage = com.example.ui.theme.isHorizontalOrTabletLayout()
    ProgressiveBlurScrollContainer(
        listState = listState,
        progressiveBlurEnabled = settings.effectiveProgressiveBlur,
        modifier = modifier
            .fillMaxSize()
            .then(
                if (liquid) Modifier else Modifier.background(MaterialTheme.colorScheme.background)
            )
            .testTag("settings_subpage_${page.name.lowercase()}"),
        header = {
            if (liquid) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    AdaptiveCircleIconButton(
                        onClick = onBack,
                        buttonTestTag = "btn_settings_subpage_back",
                        modifier = Modifier.align(Alignment.CenterStart)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Text(
                        text = pageTitle,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.25).sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 60.dp)
                    )

                    if (page == SettingsSubPage.ABOUT_KAFEME) {
                        aboutOverflowMenu(Modifier.align(Alignment.CenterEnd))
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AdaptiveCircleIconButton(
                        onClick = onBack,
                        buttonTestTag = "btn_settings_subpage_back"
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Text(
                        text = pageTitle,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (page == SettingsSubPage.ABOUT_KAFEME) {
                        aboutOverflowMenu(Modifier)
                    }
                }
            }
        }
    ) { topContentPadding ->
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    .widthIn(
                        max = if (isWideSubPage) {
                            when (page) {
                                SettingsSubPage.ABOUT_KAFEME,
                                SettingsSubPage.CONTENT_PREFERENCES -> 720.dp
                                else -> 980.dp
                            }
                        } else {
                            600.dp
                        }
                    )
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = topContentPadding + 8.dp,
                    bottom = 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (page) {
                    SettingsSubPage.APPEARANCE -> {
                        val appStyleCard: @Composable () -> Unit = {
                            SubPageSectionCard {
                                Text(
                                    text = "App Style",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (settings.isLiquidGlass) {
                                        "Refractive optical glass with adaptive canvas & progressive blur always active"
                                    } else {
                                        "Expressive Material 3 tactile surfaces and connected controls"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                ExpressiveSegmentedButtonRow(
                                    options = listOf(
                                        SegmentedButtonOption(
                                            value = AppStyle.KAFEME,
                                            label = AppStyle.KAFEME.label,
                                            icon = Icons.Outlined.Palette,
                                            testTag = "app_style_kafeme"
                                        ),
                                        SegmentedButtonOption(
                                            value = AppStyle.LIQUID_GLASS,
                                            label = AppStyle.LIQUID_GLASS.label,
                                            icon = Icons.Outlined.WaterDrop,
                                            testTag = "app_style_liquid_glass"
                                        )
                                    ),
                                    selectedValue = settings.appStyle,
                                    onSelect = onSelectAppStyle
                                )
                            }
                        }

                        val themeSectionHeader: @Composable () -> Unit = {
                            if (liquid) {
                                Text(
                                    text = "THEME",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 13.sp,
                                        lineHeight = 16.sp,
                                        fontWeight = FontWeight.Normal,
                                        letterSpacing = 0.45.sp
                                    ),
                                    color = iosSectionHeaderColor,
                                    modifier = Modifier.padding(start = 16.dp, top = if (isWideSubPage) 0.dp else 8.dp)
                                )
                            } else {
                                Row(
                                    modifier = Modifier.padding(start = 10.dp, top = if (isWideSubPage) 0.dp else 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Palette,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "Theme",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 15.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        val themeAndStyleCard: @Composable () -> Unit = {
                            SubPageSectionCard {
                                Text(
                                    text = "Theme mode",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                ExpressiveSegmentedButtonRow(
                                    options = listOf(
                                        SegmentedButtonOption(
                                            value = AppThemeMode.SYSTEM,
                                            label = AppThemeMode.SYSTEM.label,
                                            icon = Icons.Outlined.Smartphone,
                                            testTag = "theme_system"
                                        ),
                                        SegmentedButtonOption(
                                            value = AppThemeMode.LIGHT,
                                            label = AppThemeMode.LIGHT.label,
                                            icon = Icons.Outlined.LightMode,
                                            testTag = "theme_light"
                                        ),
                                        SegmentedButtonOption(
                                            value = AppThemeMode.DARK,
                                            label = AppThemeMode.DARK.label,
                                            icon = Icons.Outlined.DarkMode,
                                            testTag = "theme_dark"
                                        )
                                    ),
                                    selectedValue = settings.themeMode,
                                    onSelect = onSelectThemeMode
                                )

                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = "Color style",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                ExpressiveSegmentedButtonRow(
                                    options = listOf(
                                        SegmentedButtonOption(
                                            value = AppColorStyle.MATERIAL_YOU,
                                            label = AppColorStyle.MATERIAL_YOU.label,
                                            icon = Icons.Outlined.AutoAwesome,
                                            testTag = "color_style_material_you"
                                        ),
                                        SegmentedButtonOption(
                                            value = AppColorStyle.MONOCHROME,
                                            label = AppColorStyle.MONOCHROME.label,
                                            icon = Icons.Outlined.Contrast,
                                            testTag = "color_style_monochrome"
                                        )
                                    ),
                                    selectedValue = settings.colorStyle,
                                    onSelect = onSelectColorStyle
                                )
                            }
                        }

                        val accentOrBlackCard: (@Composable () -> Unit)? = when {
                            settings.colorStyle == AppColorStyle.MONOCHROME -> {
                                {
                                    val showPureBlack = !settings.isLiquidGlass
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        AdaptiveAppCard(
                                            shape = if (showPureBlack) {
                                                RoundedCornerShape(
                                                    topStart = 24.dp,
                                                    topEnd = 24.dp,
                                                    bottomStart = 6.dp,
                                                    bottomEnd = 6.dp
                                                )
                                            } else {
                                                RoundedCornerShape(24.dp)
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp)) {
                                                ExpressiveColorPaletteGrid(
                                                    title = "Accent colour",
                                                    dialogTitle = "Accent colour",
                                                    presets = AppAccentPresets,
                                                    selectedArgb = settings.appAccentColorArgb,
                                                    defaultArgb = EmulatorSettings.NO_ACCENT_COLOR_ARGB,
                                                    initialPickerArgb = 0xFF000000.toInt(),
                                                    defaultContentDescription = "Default monochrome accent",
                                                    testTagPrefix = "accent_preset",
                                                    onSelectColorArgb = onSelectAppAccentColor,
                                                    onSelectDefault = onResetAppAccentColor
                                                )
                                            }
                                        }

                                        if (showPureBlack) {
                                            PureBlackSwitchCard(
                                                checked = settings.pureBlackBackground,
                                                onCheckedChange = onTogglePureBlackBackground,
                                                shape = RoundedCornerShape(
                                                    topStart = 6.dp,
                                                    topEnd = 6.dp,
                                                    bottomStart = 24.dp,
                                                    bottomEnd = 24.dp
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                            !settings.isLiquidGlass -> {
                                {
                                    PureBlackSwitchCard(
                                        checked = settings.pureBlackBackground,
                                        onCheckedChange = onTogglePureBlackBackground,
                                        shape = RoundedCornerShape(24.dp)
                                    )
                                }
                            }
                            else -> null
                        }

                        if (isWideSubPage) {
                            item(key = "appearance_wide_columns") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        appStyleCard()
                                        accentOrBlackCard?.invoke()
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        themeSectionHeader()
                                        themeAndStyleCard()
                                    }
                                }
                            }
                        } else {
                            item(key = "appearance_app_style_card") { appStyleCard() }
                            item(key = "appearance_section_header") { themeSectionHeader() }
                            item(key = "appearance_theme_and_style") { themeAndStyleCard() }
                            if (accentOrBlackCard != null) {
                                item(key = "appearance_accent_or_black") { accentOrBlackCard() }
                            }
                        }
                    }

                    SettingsSubPage.CONTROLS_THEME -> {
                        val controlsStyleCard: @Composable () -> Unit = {
                            SubPageSectionCard {
                                Text(
                                    text = "Controls style",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Tonal palette applied to virtual controls in both background styles",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                ExpressiveSegmentedButtonRow(
                                    options = listOf(
                                        SegmentedButtonOption(
                                            value = ControlPalettePreset.MONOCHROME,
                                            label = "Mono",
                                            icon = Icons.Outlined.Contrast,
                                            testTag = "preset_monochrome"
                                        ),
                                        SegmentedButtonOption(
                                            value = ControlPalettePreset.MATERIAL_TONAL,
                                            label = "Tonal",
                                            icon = Icons.Outlined.AutoAwesome,
                                            testTag = "preset_material_tonal"
                                        ),
                                        SegmentedButtonOption(
                                            value = ControlPalettePreset.INDIGO_SURFACE,
                                            label = ControlPalettePreset.INDIGO_SURFACE.label,
                                            icon = Icons.Outlined.Palette,
                                            testTag = "preset_indigo_surface"
                                        ),
                                        SegmentedButtonOption(
                                            value = ControlPalettePreset.TEAL_SURFACE,
                                            label = ControlPalettePreset.TEAL_SURFACE.label,
                                            icon = Icons.Outlined.WaterDrop,
                                            testTag = "preset_teal_surface"
                                        )
                                    ),
                                    selectedValue = settings.controlPreset,
                                    onSelect = onSelectControlPreset
                                )

                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = "Background Style",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                ExpressiveSegmentedButtonRow(
                                    options = listOf(
                                        SegmentedButtonOption(
                                            value = true,
                                            label = "Ambient",
                                            icon = Icons.Outlined.AutoAwesome,
                                            testTag = "bg_style_ambient"
                                        ),
                                        SegmentedButtonOption(
                                            value = false,
                                            label = "Monochrome",
                                            icon = Icons.Outlined.Contrast,
                                            testTag = "bg_style_monochrome"
                                        )
                                    ),
                                    selectedValue = settings.liveAmbientTheme,
                                    onSelect = onToggleLiveAmbient
                                )
                            }
                        }

                        val ambientSlidersCard: @Composable () -> Unit = {
                            SubPageSectionCard {
                                AmbientSliderRow(
                                    title = "Light strength",
                                    description = "How strong the light is behind the controls",
                                    valueLabel = "${(settings.ambientIntensity * 100f).roundToInt()}%",
                                    value = settings.ambientIntensity.coerceIn(0f, 1.0f),
                                    valueRange = 0f..1.0f,
                                    onValueChange = onAmbientIntensityChange,
                                    testTag = "slider_ambient_intensity"
                                )

                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
                                )

                                AmbientSliderRow(
                                    title = "Light smoothing",
                                    description = "How long the light takes to follow the game. With 0 it follows the game closely",
                                    valueLabel = formatAmbientSmoothing(settings.ambientSmoothing),
                                    value = settings.ambientSmoothing.coerceIn(0f, 2.0f),
                                    valueRange = 0f..2.0f,
                                    onValueChange = { raw ->
                                        // Snap near 0 to exact 0.0s so users can easily choose zero-lag tracking
                                        val snapped = if (raw < 0.04f) 0f else (raw * 20f).roundToInt() / 20f
                                        onAmbientSmoothingChange(snapped)
                                    },
                                    testTag = "slider_ambient_smoothing"
                                )

                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
                                )

                                AmbientSliderRow(
                                    title = "Light blur",
                                    description = "How much the light next to the game is blurred. With 0 it keeps the shapes of the game",
                                    valueLabel = "${(settings.ambientBlur * 100f).roundToInt()}%",
                                    value = settings.ambientBlur.coerceIn(0f, 1.0f),
                                    valueRange = 0f..1.0f,
                                    onValueChange = onAmbientBlurChange,
                                    testTag = "slider_ambient_blur"
                                )
                            }
                        }

                        val ambientResetButton: @Composable () -> Unit = {
                            AdaptiveAppButton(
                                onClick = onResetAmbientSettings,
                                variant = GlassButtonVariant.TONAL_GLASS,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("btn_reset_ambient_settings")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Reset to default",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                                )
                            }
                        }

                        val bgPaletteCard: @Composable () -> Unit = {
                            SubPageSectionCard {
                                ControlBackgroundColorPaletteContent(
                                    settings = settings,
                                    onSelectColorArgb = onSelectControlBackgroundColor,
                                    showHeaderTitle = false
                                )
                            }
                        }

                        if (isWideSubPage) {
                            item(key = "controls_theme_wide_columns") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        controlsStyleCard()
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        if (settings.liveAmbientTheme) {
                                            ambientSlidersCard()
                                            ambientResetButton()
                                        } else {
                                            bgPaletteCard()
                                        }
                                    }
                                }
                            }
                        } else {
                            item(key = "controls_style_and_background") { controlsStyleCard() }
                            if (settings.liveAmbientTheme) {
                                item(key = "ambient_sliders") { ambientSlidersCard() }
                                item(key = "ambient_reset_default") { ambientResetButton() }
                            } else {
                                item(key = "controls_bg_palette") { bgPaletteCard() }
                            }
                        }
                    }

                    SettingsSubPage.SHADERS -> {
                        val intensityCard: @Composable () -> Unit = {
                            SubPageSectionCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Effect intensity",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    AdaptiveGlassBadge(
                                        text = if (settings.shaderPreset.supportsIntensity) {
                                            "${(settings.shaderIntensity * 100f).roundToInt()}%"
                                        } else {
                                            "Fixed"
                                        },
                                        isTinted = settings.shaderPreset.supportsIntensity
                                    )
                                }
                                Text(
                                    text = if (settings.shaderPreset.supportsIntensity) {
                                        "Controls scanline depth, LCD sub-pixel grid, upscaler strength, or custom u_setting uniform"
                                    } else {
                                        "Active shader (${settings.shaderPreset.label}) runs at native scaling without intensity blending"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                AdaptiveAppSlider(
                                    value = settings.shaderIntensity.coerceIn(0f, 1.0f),
                                    onValueChange = onShaderIntensityChange,
                                    valueRange = 0f..1.0f,
                                    enabled = settings.shaderPreset.supportsIntensity,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("slider_shader_intensity")
                                )
                            }
                        }

                        val customGlslCard: @Composable () -> Unit = {
                            val hasCustom = settings.customShaderSource.isNotBlank()
                            val customSelected = settings.shaderPreset == ShaderPreset.CUSTOM_GLSL && hasCustom
                            SubPageSectionCard {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Code,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Custom GLSL Shader (.fsh / .glsl)",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Compatible with J2ME-Loader & PPSSPP fragment shaders (sampler0, v_texcoord0, u_texelDelta, u_time)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                if (hasCustom) {
                                    if (liquid) {
                                        val customCheckScale by animateFloatAsState(
                                            targetValue = if (customSelected) 1f else 0.55f,
                                            animationSpec = spring(dampingRatio = 0.58f, stiffness = 560f),
                                            label = "swiftui_custom_shader_check_scale"
                                        )
                                        val customCheckAlpha by animateFloatAsState(
                                            targetValue = if (customSelected) 1f else 0f,
                                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 520f),
                                            label = "swiftui_custom_shader_check_alpha"
                                        )
                                        Surface(
                                            onClick = { onSelectShaderPreset(ShaderPreset.CUSTOM_GLSL) },
                                            shape = RoundedCornerShape(16.dp),
                                            color = if (isDark) Color(0xFF2C2C2E) else Color(0xFFF2F2F7),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("shader_preset_custom_glsl")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = settings.customShaderName.ifBlank { "Custom GLSL" },
                                                        style = MaterialTheme.typography.titleSmall.copy(
                                                            fontWeight = if (customSelected) FontWeight.SemiBold else FontWeight.Medium
                                                        ),
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = if (customSelected) "Active custom shader" else "Tap to activate imported shader",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier.size(24.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (customCheckAlpha > 0.01f) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Check,
                                                            contentDescription = if (customSelected) "Selected" else null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier
                                                                .size(22.dp)
                                                                .graphicsLayer {
                                                                    scaleX = customCheckScale
                                                                    scaleY = customCheckScale
                                                                    alpha = customCheckAlpha
                                                                }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        Surface(
                                            onClick = { onSelectShaderPreset(ShaderPreset.CUSTOM_GLSL) },
                                            shape = RoundedCornerShape(16.dp),
                                            color = if (customSelected) {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("shader_preset_custom_glsl")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = settings.customShaderName.ifBlank { "Custom GLSL" },
                                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                        color = if (customSelected) {
                                                            MaterialTheme.colorScheme.onSecondaryContainer
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurface
                                                        },
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = if (customSelected) "Active custom shader" else "Tap to activate imported shader",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                if (customSelected) {
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(24.dp)
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Check,
                                                                contentDescription = "Selected",
                                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                                modifier = Modifier.size(15.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AdaptiveAppButton(
                                        onClick = onImportCustomShaderClick,
                                        variant = GlassButtonVariant.TONAL_GLASS,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("btn_import_custom_shader")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.FileOpen,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (hasCustom) "Replace shader" else "Import .fsh / .glsl",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (hasCustom) {
                                        AdaptiveAppButton(
                                            onClick = onClearCustomShader,
                                            variant = GlassButtonVariant.OUTLINED_CLEAR,
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("btn_clear_custom_shader")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = "Remove custom shader",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (isWideSubPage) {
                            item(key = "shaders_top_row") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        intensityCard()
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        customGlslCard()
                                    }
                                }
                            }
                        } else {
                            item(key = "shader_intensity_card") { intensityCard() }
                        }

                        item(key = "shaders_presets_header") {
                            if (liquid) {
                                Text(
                                    text = "OPENGL ES 2.0/3.0 SHADERS",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 13.sp,
                                        lineHeight = 16.sp,
                                        fontWeight = FontWeight.Normal,
                                        letterSpacing = 0.45.sp
                                    ),
                                    color = iosSectionHeaderColor,
                                    modifier = Modifier.padding(start = 16.dp, top = 8.dp)
                                )
                            } else {
                                Row(
                                    modifier = Modifier.padding(start = 10.dp, top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Tune,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "OpenGL ES 2.0/3.0 Shaders",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 15.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        item(key = "shaders_presets_list") {
                            val builtInPresets = remember {
                                ShaderPreset.entries.filter { it != ShaderPreset.CUSTOM_GLSL }
                            }
                            if (isWideSubPage) {
                                val rows = remember(builtInPresets) { builtInPresets.chunked(2) }
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    rows.forEach { row ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            row.forEach { preset ->
                                                val selected = settings.shaderPreset == preset
                                                AdaptiveAppCard(
                                                    onClick = { onSelectShaderPreset(preset) },
                                                    shape = RoundedCornerShape(22.dp),
                                                    isTinted = !liquid && selected,
                                                    containerColor = when {
                                                        liquid && isDark -> Color(0xFF1C1C1E)
                                                        liquid -> Color.White
                                                        selected -> MaterialTheme.colorScheme.secondaryContainer
                                                        else -> MaterialTheme.colorScheme.surfaceContainer
                                                    },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("shader_preset_${preset.name.lowercase()}")
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                    ) {
                                                        Column(
                                                            modifier = Modifier.weight(1f),
                                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                                        ) {
                                                            Text(
                                                                text = preset.label,
                                                                style = MaterialTheme.typography.titleSmall.copy(
                                                                    fontSize = 15.sp,
                                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                                                ),
                                                                color = if (!liquid && selected) {
                                                                    MaterialTheme.colorScheme.onSecondaryContainer
                                                                } else {
                                                                    MaterialTheme.colorScheme.onSurface
                                                                },
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                text = preset.subtitle,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = if (!liquid && selected) {
                                                                    MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                                                } else {
                                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                                },
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                        if (selected) {
                                                            if (liquid) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.Check,
                                                                    contentDescription = "Selected",
                                                                    tint = MaterialTheme.colorScheme.primary,
                                                                    modifier = Modifier.size(20.dp)
                                                                )
                                                            } else {
                                                                Surface(
                                                                    shape = CircleShape,
                                                                    color = MaterialTheme.colorScheme.primary,
                                                                    modifier = Modifier.size(24.dp)
                                                                ) {
                                                                    Box(contentAlignment = Alignment.Center) {
                                                                        Icon(
                                                                            imageVector = Icons.Rounded.Check,
                                                                            contentDescription = "Selected",
                                                                            tint = MaterialTheme.colorScheme.onPrimary,
                                                                            modifier = Modifier.size(15.dp)
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            if (row.size == 1) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            } else if (liquid) {
                                val dividerColor = if (isDark) Color(0xFF38383A) else Color(0xFFC2C2CC)
                                val dividerThickness = if (isDark) 0.65.dp else 0.9.dp
                                AdaptiveAppCard(
                                    shape = RoundedCornerShape(26.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        builtInPresets.forEachIndexed { idx, preset ->
                                            val selected = settings.shaderPreset == preset
                                            val interactionSource = remember { MutableInteractionSource() }
                                            val pressed by interactionSource.collectIsPressedAsState()
                                            val checkScale by animateFloatAsState(
                                                targetValue = if (selected) 1f else 0.55f,
                                                animationSpec = spring(
                                                    dampingRatio = 0.58f,
                                                    stiffness = 560f
                                                ),
                                                label = "swiftui_shader_check_scale_${preset.name}"
                                            )
                                            val checkAlpha by animateFloatAsState(
                                                targetValue = if (selected) 1f else 0f,
                                                animationSpec = spring(
                                                    dampingRatio = 0.85f,
                                                    stiffness = 520f
                                                ),
                                                label = "swiftui_shader_check_alpha_${preset.name}"
                                            )
                                            val pressHighlight = if (pressed) {
                                                if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.045f)
                                            } else {
                                                Color.Transparent
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(pressHighlight)
                                                    .clickable(
                                                        interactionSource = interactionSource,
                                                        indication = ripple(bounded = true),
                                                        role = Role.RadioButton,
                                                        onClick = { onSelectShaderPreset(preset) }
                                                    )
                                                    .testTag("shader_preset_${preset.name.lowercase()}")
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 18.dp, vertical = 14.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                                ) {
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                                    ) {
                                                        Text(
                                                            text = preset.label,
                                                            style = MaterialTheme.typography.titleMedium.copy(
                                                                fontSize = 16.sp,
                                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                                            ),
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                        Text(
                                                            text = preset.subtitle,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    Box(
                                                        modifier = Modifier.size(24.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        if (checkAlpha > 0.01f) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Check,
                                                                contentDescription = if (selected) "Selected" else null,
                                                                tint = MaterialTheme.colorScheme.primary,
                                                                modifier = Modifier
                                                                    .size(22.dp)
                                                                    .graphicsLayer {
                                                                        scaleX = checkScale
                                                                        scaleY = checkScale
                                                                        alpha = checkAlpha
                                                                    }
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            if (idx < builtInPresets.lastIndex) {
                                                HorizontalDivider(
                                                    modifier = Modifier.padding(start = 18.dp, end = 16.dp),
                                                    thickness = dividerThickness,
                                                    color = dividerColor
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    builtInPresets.forEachIndexed { idx, preset ->
                                        val selected = settings.shaderPreset == preset
                                        val shape = segmentedItemShape(idx, builtInPresets.size)
                                        AdaptiveAppCard(
                                            onClick = { onSelectShaderPreset(preset) },
                                            shape = shape,
                                            isTinted = selected,
                                            containerColor = if (selected) {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainer
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("shader_preset_${preset.name.lowercase()}")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 18.dp, vertical = 16.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                                            ) {
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(
                                                        text = preset.label,
                                                        style = MaterialTheme.typography.titleMedium.copy(
                                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                                        ),
                                                        color = if (selected) {
                                                            MaterialTheme.colorScheme.onSecondaryContainer
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurface
                                                        }
                                                    )
                                                    Text(
                                                        text = preset.subtitle,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = if (selected) {
                                                            MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        }
                                                    )
                                                }
                                                if (selected) {
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(26.dp)
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Check,
                                                                contentDescription = "Selected",
                                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                                modifier = Modifier.size(16.dp)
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

                        if (!isWideSubPage) {
                            item(key = "shaders_custom_glsl_card") { customGlslCard() }
                        }
                    }

                    SettingsSubPage.ENGINE_PERFORMANCE -> {
                        val targetFpsCard: @Composable () -> Unit = {
                            SubPageSectionCard {
                                Text(
                                    text = "Target Frame Rate",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Fixed-timestep J2ME loop speed",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                ExpressiveSegmentedButtonRow(
                                    options = listOf(
                                        SegmentedButtonOption(
                                            value = 30,
                                            label = "30 FPS",
                                            icon = Icons.Outlined.Speed,
                                            testTag = "chip_fps_30"
                                        ),
                                        SegmentedButtonOption(
                                            value = 60,
                                            label = "60 FPS",
                                            icon = Icons.Outlined.Bolt,
                                            testTag = "chip_fps_60"
                                        )
                                    ),
                                    selectedValue = settings.targetFps,
                                    onSelect = onSelectTargetFps
                                )
                            }
                        }

                        val fpsTelemetryCard: @Composable () -> Unit = {
                            SubPageSwitchCard(
                                title = "Show Live FPS Telemetry",
                                subtitle = "Display live frame rate & resolution pill during gameplay",
                                checked = settings.showFpsCounter,
                                onCheckedChange = onToggleFpsCounter,
                                testTag = "switch_fps_counter"
                            )
                        }

                        val retroAudioCard: @Composable () -> Unit = {
                            SubPageSwitchCard(
                                title = "MIDP Tone Audio Synthesizer",
                                subtitle = "Low-latency retro chiptune sound effects",
                                checked = settings.enableRetroAudio,
                                onCheckedChange = onToggleRetroAudio,
                                testTag = "switch_retro_audio"
                            )
                        }

                        if (isWideSubPage) {
                            item(key = "engine_wide_columns") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        targetFpsCard()
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        fpsTelemetryCard()
                                        retroAudioCard()
                                    }
                                }
                            }
                        } else {
                            item(key = "engine_target_fps") { targetFpsCard() }
                            item(key = "engine_fps_telemetry") { fpsTelemetryCard() }
                            item(key = "engine_retro_audio") { retroAudioCard() }
                        }
                    }

                    SettingsSubPage.CONTENT_PREFERENCES -> {
                        item(key = "content_prefs_store_header") {
                            if (liquid) {
                                Text(
                                    text = "STORE",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 13.sp,
                                        lineHeight = 16.sp,
                                        fontWeight = FontWeight.Normal,
                                        letterSpacing = 0.45.sp
                                    ),
                                    color = iosSectionHeaderColor,
                                    modifier = Modifier.padding(start = 16.dp, top = 8.dp)
                                )
                            } else {
                                Row(
                                    modifier = Modifier.padding(start = 10.dp, top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Storefront,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "Store",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 15.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        item(key = "content_prefs_nsfw_toggle") {
                            SubPageSwitchCard(
                                title = "Show NSFW listings",
                                subtitle = "Show 18+ rated games in the Store feed, High Res tab, and search",
                                checked = settings.showNsfwListings,
                                onCheckedChange = { enable ->
                                    if (enable) {
                                        showNsfwConfirmDialog = true
                                    } else {
                                        onToggleShowNsfwListings(false)
                                    }
                                },
                                testTag = "switch_show_nsfw_listings"
                            )
                        }
                    }

                    SettingsSubPage.ABOUT_KAFEME -> {
                        item(key = "about_kafeme_content") {
                            AboutKafeMeContent(
                                updateState = updateUiState,
                                updateChannel = settings.updateChannel,
                                onOpenUpdateInfo = onOpenUpdateInfoPage,
                                onRetryCheck = onRetryUpdateCheck
                            )
                        }
                    }

                    SettingsSubPage.STORAGE_MANAGEMENT -> Unit
                    SettingsSubPage.UPDATE_INFO -> Unit
                }
            }
        }
    }

    if (showNsfwConfirmDialog) {
        com.example.ui.components.NsfwListingsConfirmDialog(
            onConfirm = {
                showNsfwConfirmDialog = false
                onToggleShowNsfwListings(true)
            },
            onGoBack = {
                showNsfwConfirmDialog = false
            }
        )
    }
}

@Composable
private fun SubPageSectionCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    AdaptiveAppCard(
        shape = RoundedCornerShape(24.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun PureBlackSwitchCard(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    shape: RoundedCornerShape
) {
    AdaptiveAppCard(
        onClick = { onCheckedChange(!checked) },
        shape = shape,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Contrast,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Pure Black",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Uses true black backgrounds",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AdaptiveAppSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                testTag = "switch_pure_black_background"
            )
        }
    }
}

@Composable
private fun SubPageSwitchCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    AdaptiveAppCard(
        onClick = { onCheckedChange(!checked) },
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AdaptiveAppSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                testTag = testTag
            )
        }
    }
}

@Composable
private fun AmbientSliderRow(
    title: String,
    description: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            AdaptiveGlassBadge(
                text = valueLabel,
                isTinted = true
            )
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AdaptiveAppSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
    }
}
