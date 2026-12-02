package com.example.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.AppColorStyle
import com.example.data.model.AppThemeMode
import com.example.data.model.ControlPalettePreset
import com.example.data.model.EmulatorSettings
import com.example.engine.AmbientEdgeSampler
import com.example.engine.AmbientPalette
import com.example.engine.shader.ShaderPreset
import com.example.ui.components.AmbientControlBackdrop
import com.example.ui.components.AppAccentPresets
import com.example.ui.components.ControlBackgroundColorPaletteContent
import com.example.ui.components.ExpressiveColorPaletteGrid
import com.example.ui.components.ExpressiveSegmentedButtonRow
import com.example.ui.components.MaterialCenterMenuButton
import com.example.ui.components.MaterialDiamondActionCluster
import com.example.ui.components.MaterialEightWayJoystick
import com.example.ui.components.MaterialSoftKeyPill
import com.example.ui.components.ProgressiveBlurScrollContainer
import com.example.ui.components.SegmentedButtonOption
import com.example.ui.components.rememberResolvedControlTheme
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
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectColorStyle: (AppColorStyle) -> Unit,
    onSelectAppAccentColor: (Int) -> Unit,
    onResetAppAccentColor: () -> Unit,
    onTogglePureBlackBackground: (Boolean) -> Unit,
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
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val listState = rememberLazyListState()
    val pageTitle = when (page) {
        SettingsSubPage.APPEARANCE -> "Appearance"
        SettingsSubPage.AMBIENT_STYLE -> "Ambient mode settings"
        SettingsSubPage.CONTROLS_BACKGROUND_COLOR -> "Controls background colour"
        SettingsSubPage.SHADERS -> "Shaders engine"
        SettingsSubPage.ENGINE_PERFORMANCE -> "Performance & audio"
    }

    ProgressiveBlurScrollContainer(
        listState = listState,
        progressiveBlurEnabled = settings.progressiveBlur,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("settings_subpage_${page.name.lowercase()}"),
        header = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(48.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("btn_settings_subpage_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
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
                    .widthIn(max = 600.dp)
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
                        item(key = "appearance_section_header") {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, top = 4.dp),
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

                        item(key = "appearance_theme_and_style") {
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

                        if (settings.colorStyle == AppColorStyle.MONOCHROME) {
                            item(key = "appearance_monochrome_accent_and_black") {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(
                                            topStart = 24.dp,
                                            topEnd = 24.dp,
                                            bottomStart = 6.dp,
                                            bottomEnd = 6.dp
                                        ),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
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
                        } else {
                            item(key = "appearance_pure_black_only") {
                                PureBlackSwitchCard(
                                    checked = settings.pureBlackBackground,
                                    onCheckedChange = onTogglePureBlackBackground,
                                    shape = RoundedCornerShape(24.dp)
                                )
                            }
                        }
                    }

                    SettingsSubPage.AMBIENT_STYLE -> {
                        item(key = "ambient_preview") {
                            val previewAmbient = remember {
                                AmbientPalette(
                                    topColor = Color(0xFF22A6F2),
                                    bottomColor = Color(0xFF9C47E8),
                                    dockHighlight = Color(0xFF19D3FF),
                                    accentGlow = Color(0xFFFF4D9E)
                                )
                            }
                            val previewTheme = rememberResolvedControlTheme(settings, previewAmbient)
                            val previewEdgeBitmap = remember(settings.ambientBlur) {
                                AmbientEdgeSampler.createPreviewEdgeBitmap(settings.ambientBlur)
                            }

                            SubPageSectionCard {
                                Text(
                                    text = "Live Preview",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                AmbientControlBackdrop(
                                    theme = previewTheme,
                                    isLiveAmbient = settings.liveAmbientTheme,
                                    edgeBitmap = previewEdgeBitmap,
                                    edgeRevision = (settings.ambientBlur * 1000f).roundToInt().toLong(),
                                    ambientIntensity = settings.ambientIntensity,
                                    ambientBlur = settings.ambientBlur,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(164.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .border(
                                            width = 1.dp,
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                            shape = RoundedCornerShape(20.dp)
                                        )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            MaterialSoftKeyPill(
                                                label = "L",
                                                theme = previewTheme,
                                                isPressed = false,
                                                hapticEnabled = false,
                                                onPress = {},
                                                onRelease = {},
                                                contentDesc = stringResource(R.string.cd_softkey_left),
                                                testTag = "ambient_preview_soft_left",
                                                interactive = false,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(34.dp)
                                            )
                                            MaterialCenterMenuButton(
                                                theme = previewTheme,
                                                hapticEnabled = false,
                                                onClick = {},
                                                contentDesc = stringResource(R.string.cd_quick_menu),
                                                testTag = "ambient_preview_menu",
                                                interactive = false,
                                                modifier = Modifier.size(34.dp)
                                            )
                                            MaterialSoftKeyPill(
                                                label = "R",
                                                theme = previewTheme,
                                                isPressed = false,
                                                hapticEnabled = false,
                                                onPress = {},
                                                onRelease = {},
                                                contentDesc = stringResource(R.string.cd_softkey_right),
                                                testTag = "ambient_preview_soft_right",
                                                interactive = false,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(34.dp)
                                            )
                                        }

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f)
                                                .padding(top = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            MaterialEightWayJoystick(
                                                theme = previewTheme,
                                                pressedKeys = emptySet(),
                                                showHints = false,
                                                hapticEnabled = false,
                                                onKeyDown = {},
                                                onKeyUp = {},
                                                interactive = false,
                                                modifier = Modifier.size(96.dp)
                                            )

                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = Color.Black.copy(alpha = 0.52f)
                                                ) {
                                                    Text(
                                                        text = if (settings.liveAmbientTheme) "LIVE" else "STATIC",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color.White,
                                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                                    )
                                                }
                                                Surface(
                                                    shape = CircleShape,
                                                    color = Color.Black.copy(alpha = 0.44f)
                                                ) {
                                                    Text(
                                                        text = settings.controlPreset.label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color.White.copy(alpha = 0.92f),
                                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }

                                            MaterialDiamondActionCluster(
                                                theme = previewTheme,
                                                mapping = settings.portraitLayout.actionButtons,
                                                pressedKeys = emptySet(),
                                                hapticEnabled = false,
                                                onKeyDown = {},
                                                onKeyUp = {},
                                                buttonSize = 33.dp,
                                                interactive = false
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "ambient_sliders") {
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
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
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
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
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

                        item(key = "ambient_deck_preset") {
                            SubPageSectionCard {
                                Text(
                                    text = "Base Control Deck Style",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Base tonal palette blended with running game colors",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                ExpressiveSegmentedButtonRow(
                                    options = listOf(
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
                                        ),
                                        SegmentedButtonOption(
                                            value = ControlPalettePreset.MONOCHROME,
                                            label = "Mono",
                                            icon = Icons.Outlined.Contrast,
                                            testTag = "preset_monochrome"
                                        )
                                    ),
                                    selectedValue = settings.controlPreset,
                                    onSelect = onSelectControlPreset
                                )
                            }
                        }

                        item(key = "ambient_reset_default") {
                            FilledTonalButton(
                                onClick = onResetAmbientSettings,
                                shape = CircleShape,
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
                    }

                    SettingsSubPage.CONTROLS_BACKGROUND_COLOR -> {
                        item(key = "controls_bg_palette") {
                            SubPageSectionCard {
                                ControlBackgroundColorPaletteContent(
                                    settings = settings,
                                    onSelectColorArgb = onSelectControlBackgroundColor,
                                    showHeaderTitle = false
                                )
                            }
                        }
                    }

                    SettingsSubPage.SHADERS -> {
                        item(key = "shader_intensity_card") {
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
                                    Surface(
                                        shape = CircleShape,
                                        color = if (settings.shaderPreset.supportsIntensity) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        }
                                    ) {
                                        Text(
                                            text = if (settings.shaderPreset.supportsIntensity) {
                                                "${(settings.shaderIntensity * 100f).roundToInt()}%"
                                            } else {
                                                "Fixed"
                                            },
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (settings.shaderPreset.supportsIntensity) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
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
                                Slider(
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

                        item(key = "shaders_presets_header") {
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

                        item(key = "shaders_presets_list") {
                            val builtInPresets = remember {
                                ShaderPreset.entries.filter { it != ShaderPreset.CUSTOM_GLSL }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                builtInPresets.forEachIndexed { idx, preset ->
                                    val selected = settings.shaderPreset == preset
                                    val shape = segmentedItemShape(idx, builtInPresets.size)
                                    Surface(
                                        onClick = { onSelectShaderPreset(preset) },
                                        shape = shape,
                                        color = if (selected) {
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

                        item(key = "shaders_custom_glsl_card") {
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

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = onImportCustomShaderClick,
                                        shape = CircleShape,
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
                                        OutlinedButton(
                                            onClick = onClearCustomShader,
                                            shape = CircleShape,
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
                    }

                    SettingsSubPage.ENGINE_PERFORMANCE -> {
                        item(key = "engine_target_fps") {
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

                        item(key = "engine_fps_telemetry") {
                            SubPageSwitchCard(
                                title = "Show Live FPS Telemetry",
                                subtitle = "Display live frame rate & resolution pill during gameplay",
                                checked = settings.showFpsCounter,
                                onCheckedChange = onToggleFpsCounter,
                                testTag = "switch_fps_counter"
                            )
                        }

                        item(key = "engine_retro_audio") {
                            SubPageSwitchCard(
                                title = "MIDP Tone Audio Synthesizer",
                                subtitle = "Low-latency retro chiptune sound effects",
                                checked = settings.enableRetroAudio,
                                onCheckedChange = onToggleRetroAudio,
                                testTag = "switch_retro_audio"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubPageSectionCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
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
    Surface(
        onClick = { onCheckedChange(!checked) },
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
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
                modifier = Modifier.testTag("switch_pure_black_background")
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
    Surface(
        onClick = { onCheckedChange(!checked) },
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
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
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
    }
}
