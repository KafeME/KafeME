package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppColorStyle
import com.example.data.model.AppStyle
import com.example.data.model.AppThemeMode
import com.example.data.model.ControlPalettePreset
import com.example.data.model.DiamondButtonMapping
import com.example.data.model.EmulatorSettings
import com.example.data.model.JoystickStyle
import com.example.data.model.LandscapeControlLayout
import com.example.data.model.PortraitControlLayout
import com.example.data.model.UpdateChannel
import com.example.engine.shader.ShaderPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.emulatorPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "kafeme_emulator_settings"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val LIVE_AMBIENT_THEME = booleanPreferencesKey("live_ambient_theme")
        val AMBIENT_INTENSITY = floatPreferencesKey("ambient_intensity_v2")
        val AMBIENT_SMOOTHING = floatPreferencesKey("ambient_smoothing_v2")
        val AMBIENT_BLUR = floatPreferencesKey("ambient_blur_v2")
        val CONTROL_PRESET = stringPreferencesKey("control_preset_v2")
        val CONTROL_BG_COLOR = intPreferencesKey("control_bg_color_argb")
        val CONTROL_OPACITY = floatPreferencesKey("control_opacity")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        val GAME_HAPTICS = booleanPreferencesKey("game_haptics")
        val PROGRESSIVE_BLUR = booleanPreferencesKey("progressive_blur")
        val SHOW_JOYSTICK_HINTS = booleanPreferencesKey("show_joystick_hints_v2")
        val JOYSTICK_STYLE = stringPreferencesKey("joystick_style")
        val INTEGER_PIXEL_SCALING = booleanPreferencesKey("integer_pixel_scaling")
        val CRT_SCANLINES = booleanPreferencesKey("crt_scanlines")
        val SHADER_PRESET = stringPreferencesKey("shader_preset")
        val SHADER_INTENSITY = floatPreferencesKey("shader_intensity")
        val CUSTOM_SHADER_NAME = stringPreferencesKey("custom_shader_name")
        val CUSTOM_SHADER_SOURCE = stringPreferencesKey("custom_shader_source")
        val SHOW_FPS_COUNTER = booleanPreferencesKey("show_fps_counter_v2")
        val TARGET_FPS = intPreferencesKey("target_fps")
        val ENABLE_RETRO_AUDIO = booleanPreferencesKey("enable_retro_audio")
        val AUTO_SAVE_ENABLED = booleanPreferencesKey("auto_save_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val APP_STYLE = stringPreferencesKey("app_style")
        val COLOR_STYLE = stringPreferencesKey("app_color_style")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val APP_ACCENT_COLOR = intPreferencesKey("app_accent_color_argb")
        val PURE_BLACK_BACKGROUND = booleanPreferencesKey("pure_black_background")
        val SHOW_NSFW_LISTINGS = booleanPreferencesKey("show_nsfw_listings")
        val CUSTOM_FILE_PICKER = booleanPreferencesKey("custom_file_picker")
        val UPDATE_CHANNEL = stringPreferencesKey("update_channel")

        // Portrait control customization
        val PORTRAIT_JOY_X = floatPreferencesKey("portrait_joy_x")
        val PORTRAIT_JOY_Y = floatPreferencesKey("portrait_joy_y")
        val PORTRAIT_JOY_SCALE = floatPreferencesKey("portrait_joy_scale")
        val PORTRAIT_ACT_X = floatPreferencesKey("portrait_act_x")
        val PORTRAIT_ACT_Y = floatPreferencesKey("portrait_act_y")
        val PORTRAIT_ACT_SCALE = floatPreferencesKey("portrait_act_scale")
        val PORTRAIT_BTN_MAP = stringPreferencesKey("portrait_btn_map")

        // Landscape control customization
        val LAND_JOY_X = floatPreferencesKey("land_joy_x")
        val LAND_JOY_Y = floatPreferencesKey("land_joy_y")
        val LAND_JOY_SCALE = floatPreferencesKey("land_joy_scale")
        val LAND_ACT_X = floatPreferencesKey("land_act_x")
        val LAND_ACT_Y = floatPreferencesKey("land_act_y")
        val LAND_ACT_SCALE = floatPreferencesKey("land_act_scale")
        val LAND_SWAP_SIDES = booleanPreferencesKey("land_swap_sides")
        val LAND_BTN_MAP = stringPreferencesKey("land_btn_map")

        // In-app update snooze state
        val UPDATE_SNOOZED_UNTIL_MS = longPreferencesKey("update_snoozed_until_ms")
        val UPDATE_SNOOZED_VERSION = stringPreferencesKey("update_snoozed_version")
    }

    private fun readSettings(prefs: Preferences): EmulatorSettings {
        val portraitLayout = PortraitControlLayout(
            joystickX = (prefs[Keys.PORTRAIT_JOY_X] ?: 0.0f).coerceIn(0f, 1f),
            joystickY = (prefs[Keys.PORTRAIT_JOY_Y] ?: 0.5f).coerceIn(0f, 1f),
            joystickScale = (prefs[Keys.PORTRAIT_JOY_SCALE] ?: 1.0f).coerceIn(0.65f, 1.35f),
            actionX = (prefs[Keys.PORTRAIT_ACT_X] ?: 1.0f).coerceIn(0f, 1f),
            actionY = (prefs[Keys.PORTRAIT_ACT_Y] ?: 0.5f).coerceIn(0f, 1f),
            actionScale = (prefs[Keys.PORTRAIT_ACT_SCALE] ?: 1.0f).coerceIn(0.65f, 1.35f),
            actionButtons = DiamondButtonMapping.deserialize(prefs[Keys.PORTRAIT_BTN_MAP])
        )
        val landscapeLayout = LandscapeControlLayout(
            joystickX = (prefs[Keys.LAND_JOY_X] ?: 0.5f).coerceIn(0f, 1f),
            joystickY = (prefs[Keys.LAND_JOY_Y] ?: 0.5f).coerceIn(0f, 1f),
            joystickScale = (prefs[Keys.LAND_JOY_SCALE] ?: 1.0f).coerceIn(0.65f, 1.35f),
            actionX = (prefs[Keys.LAND_ACT_X] ?: 0.5f).coerceIn(0f, 1f),
            actionY = (prefs[Keys.LAND_ACT_Y] ?: 0.5f).coerceIn(0f, 1f),
            actionScale = (prefs[Keys.LAND_ACT_SCALE] ?: 1.0f).coerceIn(0.65f, 1.35f),
            swapSides = prefs[Keys.LAND_SWAP_SIDES] ?: false,
            actionButtons = DiamondButtonMapping.deserialize(prefs[Keys.LAND_BTN_MAP])
        )
        return EmulatorSettings(
            liveAmbientTheme = prefs[Keys.LIVE_AMBIENT_THEME] ?: true,
            ambientIntensity = (prefs[Keys.AMBIENT_INTENSITY] ?: EmulatorSettings.DEFAULT_AMBIENT_INTENSITY).coerceIn(0f, 1.0f),
            ambientSmoothing = (prefs[Keys.AMBIENT_SMOOTHING] ?: EmulatorSettings.DEFAULT_AMBIENT_SMOOTHING).coerceIn(0f, 2.0f),
            ambientBlur = (prefs[Keys.AMBIENT_BLUR] ?: EmulatorSettings.DEFAULT_AMBIENT_BLUR).coerceIn(0f, 1.0f),
            controlPreset = prefs[Keys.CONTROL_PRESET]
                ?.let { runCatching { ControlPalettePreset.valueOf(it) }.getOrNull() }
                ?: ControlPalettePreset.MONOCHROME,
            controlBackgroundColorArgb = (prefs[Keys.CONTROL_BG_COLOR]
                ?: EmulatorSettings.DEFAULT_CONTROL_BG_COLOR_ARGB) or 0xFF000000.toInt(),
            controlOpacity = prefs[Keys.CONTROL_OPACITY] ?: 0.96f,
            hapticFeedback = prefs[Keys.HAPTIC_FEEDBACK] ?: true,
            gameHaptics = prefs[Keys.GAME_HAPTICS] ?: true,
            progressiveBlur = prefs[Keys.PROGRESSIVE_BLUR] ?: true,
            showJoystickKeyHints = prefs[Keys.SHOW_JOYSTICK_HINTS] ?: false,
            joystickStyle = prefs[Keys.JOYSTICK_STYLE]
                ?.let { runCatching { JoystickStyle.valueOf(it) }.getOrNull() }
                ?: JoystickStyle.BUTTONS,
            integerPixelScaling = prefs[Keys.INTEGER_PIXEL_SCALING] ?: false,
            crtScanlines = prefs[Keys.CRT_SCANLINES] ?: false,
            shaderPreset = run {
                val saved = prefs[Keys.SHADER_PRESET]
                    ?.let { runCatching { ShaderPreset.valueOf(it) }.getOrNull() }
                saved ?: if (prefs[Keys.CRT_SCANLINES] == true) {
                    ShaderPreset.CRT_SCANLINES
                } else {
                    ShaderPreset.PIXEL_PERFECT
                }
            },
            shaderIntensity = (prefs[Keys.SHADER_INTENSITY] ?: EmulatorSettings.DEFAULT_SHADER_INTENSITY)
                .coerceIn(0f, 1.0f),
            customShaderName = prefs[Keys.CUSTOM_SHADER_NAME] ?: "",
            customShaderSource = prefs[Keys.CUSTOM_SHADER_SOURCE] ?: "",
            showFpsCounter = prefs[Keys.SHOW_FPS_COUNTER] ?: false,
            targetFps = prefs[Keys.TARGET_FPS] ?: 60,
            enableRetroAudio = prefs[Keys.ENABLE_RETRO_AUDIO] ?: true,
            autoSaveEnabled = prefs[Keys.AUTO_SAVE_ENABLED] ?: true,
            themeMode = prefs[Keys.THEME_MODE]
                ?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                ?: AppThemeMode.DARK,
            appStyle = prefs[Keys.APP_STYLE]
                ?.let { runCatching { AppStyle.valueOf(it) }.getOrNull() }
                ?: AppStyle.KAFEME,
            colorStyle = prefs[Keys.COLOR_STYLE]
                ?.let { runCatching { AppColorStyle.valueOf(it) }.getOrNull() }
                ?: AppColorStyle.MATERIAL_YOU,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
            appAccentColorArgb = run {
                val raw = prefs[Keys.APP_ACCENT_COLOR] ?: EmulatorSettings.NO_ACCENT_COLOR_ARGB
                if (raw == EmulatorSettings.NO_ACCENT_COLOR_ARGB) {
                    EmulatorSettings.NO_ACCENT_COLOR_ARGB
                } else {
                    raw or 0xFF000000.toInt()
                }
            },
            pureBlackBackground = prefs[Keys.PURE_BLACK_BACKGROUND] ?: false,
            showNsfwListings = prefs[Keys.SHOW_NSFW_LISTINGS] ?: false,
            customFilePicker = prefs[Keys.CUSTOM_FILE_PICKER] ?: true,
            updateChannel = prefs[Keys.UPDATE_CHANNEL]
                ?.let { runCatching { UpdateChannel.valueOf(it) }.getOrNull() }
                ?: UpdateChannel.STABLE,
            portraitLayout = portraitLayout,
            landscapeLayout = landscapeLayout
        )
    }

    val settingsFlow: Flow<EmulatorSettings> = context.emulatorPrefsDataStore.data.map { prefs ->
        readSettings(prefs)
    }

    suspend fun update(transform: (EmulatorSettings) -> EmulatorSettings) {
        context.emulatorPrefsDataStore.edit { prefs ->
            val current = readSettings(prefs)
            val next = transform(current)
            prefs[Keys.LIVE_AMBIENT_THEME] = next.liveAmbientTheme
            prefs[Keys.AMBIENT_INTENSITY] = next.ambientIntensity.coerceIn(0f, 1.0f)
            prefs[Keys.AMBIENT_SMOOTHING] = next.ambientSmoothing.coerceIn(0f, 2.0f)
            prefs[Keys.AMBIENT_BLUR] = next.ambientBlur.coerceIn(0f, 1.0f)
            prefs[Keys.CONTROL_PRESET] = next.controlPreset.name
            prefs[Keys.CONTROL_BG_COLOR] = next.controlBackgroundColorArgb or 0xFF000000.toInt()
            prefs[Keys.CONTROL_OPACITY] = next.controlOpacity.coerceIn(0.45f, 1.0f)
            prefs[Keys.HAPTIC_FEEDBACK] = next.hapticFeedback
            prefs[Keys.GAME_HAPTICS] = next.gameHaptics
            prefs[Keys.PROGRESSIVE_BLUR] = next.progressiveBlur
            prefs[Keys.SHOW_JOYSTICK_HINTS] = next.showJoystickKeyHints
            prefs[Keys.JOYSTICK_STYLE] = next.joystickStyle.name
            prefs[Keys.INTEGER_PIXEL_SCALING] = next.integerPixelScaling
            prefs[Keys.CRT_SCANLINES] = next.crtScanlines
            prefs[Keys.SHADER_PRESET] = next.shaderPreset.name
            prefs[Keys.SHADER_INTENSITY] = next.shaderIntensity.coerceIn(0f, 1.0f)
            prefs[Keys.CUSTOM_SHADER_NAME] = next.customShaderName
            prefs[Keys.CUSTOM_SHADER_SOURCE] = next.customShaderSource
            prefs[Keys.SHOW_FPS_COUNTER] = next.showFpsCounter
            prefs[Keys.TARGET_FPS] = if (next.targetFps == 30) 30 else 60
            prefs[Keys.ENABLE_RETRO_AUDIO] = next.enableRetroAudio
            prefs[Keys.AUTO_SAVE_ENABLED] = next.autoSaveEnabled
            prefs[Keys.THEME_MODE] = next.themeMode.name
            prefs[Keys.APP_STYLE] = next.appStyle.name
            prefs[Keys.COLOR_STYLE] = next.colorStyle.name
            prefs[Keys.DYNAMIC_COLOR] = next.colorStyle == AppColorStyle.MATERIAL_YOU
            prefs[Keys.APP_ACCENT_COLOR] = if (next.appAccentColorArgb == EmulatorSettings.NO_ACCENT_COLOR_ARGB) {
                EmulatorSettings.NO_ACCENT_COLOR_ARGB
            } else {
                next.appAccentColorArgb or 0xFF000000.toInt()
            }
            prefs[Keys.PURE_BLACK_BACKGROUND] = next.pureBlackBackground
            prefs[Keys.SHOW_NSFW_LISTINGS] = next.showNsfwListings
            prefs[Keys.CUSTOM_FILE_PICKER] = next.customFilePicker
            prefs[Keys.UPDATE_CHANNEL] = next.updateChannel.name

            val p = next.portraitLayout
            prefs[Keys.PORTRAIT_JOY_X] = p.joystickX.coerceIn(0f, 1f)
            prefs[Keys.PORTRAIT_JOY_Y] = p.joystickY.coerceIn(0f, 1f)
            prefs[Keys.PORTRAIT_JOY_SCALE] = p.joystickScale.coerceIn(0.65f, 1.35f)
            prefs[Keys.PORTRAIT_ACT_X] = p.actionX.coerceIn(0f, 1f)
            prefs[Keys.PORTRAIT_ACT_Y] = p.actionY.coerceIn(0f, 1f)
            prefs[Keys.PORTRAIT_ACT_SCALE] = p.actionScale.coerceIn(0.65f, 1.35f)
            prefs[Keys.PORTRAIT_BTN_MAP] = p.actionButtons.serialize()

            val l = next.landscapeLayout
            prefs[Keys.LAND_JOY_X] = l.joystickX.coerceIn(0f, 1f)
            prefs[Keys.LAND_JOY_Y] = l.joystickY.coerceIn(0f, 1f)
            prefs[Keys.LAND_JOY_SCALE] = l.joystickScale.coerceIn(0.65f, 1.35f)
            prefs[Keys.LAND_ACT_X] = l.actionX.coerceIn(0f, 1f)
            prefs[Keys.LAND_ACT_Y] = l.actionY.coerceIn(0f, 1f)
            prefs[Keys.LAND_ACT_SCALE] = l.actionScale.coerceIn(0.65f, 1.35f)
            prefs[Keys.LAND_SWAP_SIDES] = l.swapSides
            prefs[Keys.LAND_BTN_MAP] = l.actionButtons.serialize()
        }
    }

    suspend fun getUpdateChannel(): UpdateChannel {
        val prefs = context.emulatorPrefsDataStore.data.first()
        return prefs[Keys.UPDATE_CHANNEL]
            ?.let { runCatching { UpdateChannel.valueOf(it) }.getOrNull() }
            ?: UpdateChannel.STABLE
    }

    data class UpdateSnoozeState(
        val version: String,
        val snoozedUntilMs: Long
    )

    suspend fun getUpdateSnooze(): UpdateSnoozeState {
        val prefs = context.emulatorPrefsDataStore.data.first()
        return UpdateSnoozeState(
            version = prefs[Keys.UPDATE_SNOOZED_VERSION] ?: "",
            snoozedUntilMs = prefs[Keys.UPDATE_SNOOZED_UNTIL_MS] ?: 0L
        )
    }

    suspend fun snoozeUpdate(version: String, untilMs: Long) {
        context.emulatorPrefsDataStore.edit { prefs ->
            prefs[Keys.UPDATE_SNOOZED_VERSION] = version
            prefs[Keys.UPDATE_SNOOZED_UNTIL_MS] = untilMs
        }
    }

    suspend fun clearUpdateSnooze() {
        context.emulatorPrefsDataStore.edit { prefs ->
            prefs.remove(Keys.UPDATE_SNOOZED_VERSION)
            prefs.remove(Keys.UPDATE_SNOOZED_UNTIL_MS)
        }
    }
}
