package com.example.data.model

import com.example.engine.J2meKeyCode
import com.example.engine.shader.ShaderPreset

enum class AppThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System")
}

enum class AppStyle(val label: String) {
    KAFEME("KafeME"),
    LIQUID_GLASS("Liquid Glass")
}

enum class AppColorStyle(val label: String) {
    MATERIAL_YOU("Material You"),
    MONOCHROME("Monochrome")
}

enum class ControlPalettePreset(val label: String) {
    MATERIAL_TONAL("Material Tonal"),
    INDIGO_SURFACE("Indigo"),
    TEAL_SURFACE("Teal"),
    MONOCHROME("Monochrome")
}

enum class JoystickStyle(val label: String) {
    BUTTONS("Buttons"),
    FULL_JOYSTICK("Full Joystick")
}

enum class DiamondActionKey(val label: String, val keyCode: Int) {
    STAR("*", J2meKeyCode.KEY_STAR),
    FIVE("5", J2meKeyCode.KEY_NUM5),
    ZERO("0", J2meKeyCode.KEY_NUM0),
    POUND("#", J2meKeyCode.KEY_POUND)
}

enum class DiamondSlot(val label: String) {
    TOP("Top"),
    LEFT("Left"),
    RIGHT("Right"),
    BOTTOM("Bottom")
}

/**
 * Unique 1-to-1 assignment of the 4 action buttons (5, *, #, 0) onto the
 * Top, Left, Right, and Bottom diamond slots.
 */
data class DiamondButtonMapping(
    val top: DiamondActionKey = DiamondActionKey.STAR,
    val left: DiamondActionKey = DiamondActionKey.FIVE,
    val right: DiamondActionKey = DiamondActionKey.ZERO,
    val bottom: DiamondActionKey = DiamondActionKey.POUND
) {
    fun keyFor(slot: DiamondSlot): DiamondActionKey = when (slot) {
        DiamondSlot.TOP -> top
        DiamondSlot.LEFT -> left
        DiamondSlot.RIGHT -> right
        DiamondSlot.BOTTOM -> bottom
    }

    fun swap(a: DiamondSlot, b: DiamondSlot): DiamondButtonMapping {
        if (a == b) return this
        val keyA = keyFor(a)
        val keyB = keyFor(b)
        return withKey(a, keyB).withKey(b, keyA)
    }

    fun assignKeyToSlot(slot: DiamondSlot, key: DiamondActionKey): DiamondButtonMapping {
        val currentSlot = DiamondSlot.entries.firstOrNull { keyFor(it) == key } ?: return this
        return swap(slot, currentSlot)
    }

    private fun withKey(slot: DiamondSlot, key: DiamondActionKey): DiamondButtonMapping = when (slot) {
        DiamondSlot.TOP -> copy(top = key)
        DiamondSlot.LEFT -> copy(left = key)
        DiamondSlot.RIGHT -> copy(right = key)
        DiamondSlot.BOTTOM -> copy(bottom = key)
    }

    fun serialize(): String = "${top.name},${left.name},${right.name},${bottom.name}"

    companion object {
        fun deserialize(raw: String?): DiamondButtonMapping {
            if (raw.isNullOrBlank()) return DiamondButtonMapping()
            val parts = raw.split(',')
            if (parts.size != 4) return DiamondButtonMapping()
            val parsed = parts.mapNotNull { name ->
                runCatching { DiamondActionKey.valueOf(name) }.getOrNull()
            }
            if (parsed.size != 4 || parsed.toSet().size != 4) return DiamondButtonMapping()
            return DiamondButtonMapping(
                top = parsed[0],
                left = parsed[1],
                right = parsed[2],
                bottom = parsed[3]
            )
        }
    }
}

data class PortraitControlLayout(
    val joystickX: Float = 0.0f,
    val joystickY: Float = 0.5f,
    val joystickScale: Float = 1.0f,
    val actionX: Float = 1.0f,
    val actionY: Float = 0.5f,
    val actionScale: Float = 1.0f,
    val actionButtons: DiamondButtonMapping = DiamondButtonMapping()
)

data class LandscapeControlLayout(
    val joystickX: Float = 0.5f,
    val joystickY: Float = 0.5f,
    val joystickScale: Float = 1.0f,
    val actionX: Float = 0.5f,
    val actionY: Float = 0.5f,
    val actionScale: Float = 1.0f,
    val swapSides: Boolean = false,
    val actionButtons: DiamondButtonMapping = DiamondButtonMapping()
)

data class EmulatorSettings(
    val liveAmbientTheme: Boolean = true,
    val ambientIntensity: Float = DEFAULT_AMBIENT_INTENSITY,
    val ambientSmoothing: Float = DEFAULT_AMBIENT_SMOOTHING,
    val ambientBlur: Float = DEFAULT_AMBIENT_BLUR,
    val controlPreset: ControlPalettePreset = ControlPalettePreset.MONOCHROME,
    val controlBackgroundColorArgb: Int = DEFAULT_CONTROL_BG_COLOR_ARGB,
    val controlOpacity: Float = 0.96f,
    val hapticFeedback: Boolean = true,
    val gameHaptics: Boolean = true,
    val progressiveBlur: Boolean = true,
    val showJoystickKeyHints: Boolean = false,
    val joystickStyle: JoystickStyle = JoystickStyle.BUTTONS,
    val integerPixelScaling: Boolean = false,
    val crtScanlines: Boolean = false,
    val shaderPreset: ShaderPreset = ShaderPreset.PIXEL_PERFECT,
    val shaderIntensity: Float = DEFAULT_SHADER_INTENSITY,
    val customShaderName: String = "",
    val customShaderSource: String = "",
    val showFpsCounter: Boolean = false,
    val targetFps: Int = 60,
    val enableRetroAudio: Boolean = true,
    val autoSaveEnabled: Boolean = true,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val appStyle: AppStyle = AppStyle.KAFEME,
    val colorStyle: AppColorStyle = AppColorStyle.MATERIAL_YOU,
    val dynamicColor: Boolean = true,
    val appAccentColorArgb: Int = NO_ACCENT_COLOR_ARGB,
    val pureBlackBackground: Boolean = false,
    val showNsfwListings: Boolean = false,
    val customFilePicker: Boolean = true,
    val updateChannel: UpdateChannel = UpdateChannel.STABLE,
    val portraitLayout: PortraitControlLayout = PortraitControlLayout(),
    val landscapeLayout: LandscapeControlLayout = LandscapeControlLayout()
) {
    val isLiquidGlass: Boolean
        get() = appStyle == AppStyle.LIQUID_GLASS

    val effectivePureBlackBackground: Boolean
        get() = isLiquidGlass || pureBlackBackground

    val effectiveProgressiveBlur: Boolean
        get() = isLiquidGlass || progressiveBlur
    fun toJson(): String = org.json.JSONObject().apply {
        put("liveAmbientTheme", liveAmbientTheme)
        put("ambientIntensity", ambientIntensity.toDouble())
        put("ambientSmoothing", ambientSmoothing.toDouble())
        put("ambientBlur", ambientBlur.toDouble())
        put("controlPreset", controlPreset.name)
        put("controlBackgroundColorArgb", controlBackgroundColorArgb)
        put("controlOpacity", controlOpacity.toDouble())
        put("hapticFeedback", hapticFeedback)
        put("gameHaptics", gameHaptics)
        put("progressiveBlur", progressiveBlur)
        put("showJoystickKeyHints", showJoystickKeyHints)
        put("joystickStyle", joystickStyle.name)
        put("integerPixelScaling", integerPixelScaling)
        put("shaderPreset", shaderPreset.name)
        put("shaderIntensity", shaderIntensity.toDouble())
        put("themeMode", themeMode.name)
        put("appStyle", appStyle.name)
        put("colorStyle", colorStyle.name)
        put("dynamicColor", dynamicColor)
        put("appAccentColorArgb", appAccentColorArgb)
        put("pureBlackBackground", pureBlackBackground)
        put("showNsfwListings", showNsfwListings)
        put("customFilePicker", customFilePicker)
        put("updateChannel", updateChannel.name)
        put("p_jx", portraitLayout.joystickX.toDouble())
        put("p_jy", portraitLayout.joystickY.toDouble())
        put("p_js", portraitLayout.joystickScale.toDouble())
        put("p_ax", portraitLayout.actionX.toDouble())
        put("p_ay", portraitLayout.actionY.toDouble())
        put("p_as", portraitLayout.actionScale.toDouble())
        put("p_ab", portraitLayout.actionButtons.serialize())
        put("l_jx", landscapeLayout.joystickX.toDouble())
        put("l_jy", landscapeLayout.joystickY.toDouble())
        put("l_js", landscapeLayout.joystickScale.toDouble())
        put("l_ax", landscapeLayout.actionX.toDouble())
        put("l_ay", landscapeLayout.actionY.toDouble())
        put("l_as", landscapeLayout.actionScale.toDouble())
        put("l_sw", landscapeLayout.swapSides)
        put("l_ab", landscapeLayout.actionButtons.serialize())
    }.toString()

    companion object {
        const val DEFAULT_AMBIENT_INTENSITY: Float = 0.40f
        const val DEFAULT_AMBIENT_SMOOTHING: Float = 0.20f
        const val DEFAULT_AMBIENT_BLUR: Float = 0.25f
        const val DEFAULT_SHADER_INTENSITY: Float = 0.75f
        const val DEFAULT_CONTROL_BG_COLOR_ARGB: Int = 0xFF000000.toInt()
        const val DEFAULT_APP_ACCENT_COLOR_ARGB: Int = 0xFF6370D8.toInt()
        const val NO_ACCENT_COLOR_ARGB: Int = 0

        fun fromJson(raw: String?): EmulatorSettings {
            if (raw.isNullOrBlank()) return EmulatorSettings()
            return runCatching {
                val j = org.json.JSONObject(raw)
                val d = EmulatorSettings()
                EmulatorSettings(
                    liveAmbientTheme = j.optBoolean("liveAmbientTheme", d.liveAmbientTheme),
                    ambientIntensity = j.optDouble("ambientIntensity", d.ambientIntensity.toDouble()).toFloat(),
                    ambientSmoothing = j.optDouble("ambientSmoothing", d.ambientSmoothing.toDouble()).toFloat(),
                    ambientBlur = j.optDouble("ambientBlur", d.ambientBlur.toDouble()).toFloat(),
                    controlPreset = runCatching { ControlPalettePreset.valueOf(j.optString("controlPreset")) }
                        .getOrDefault(d.controlPreset),
                    controlBackgroundColorArgb = j.optInt("controlBackgroundColorArgb", d.controlBackgroundColorArgb),
                    controlOpacity = j.optDouble("controlOpacity", d.controlOpacity.toDouble()).toFloat(),
                    hapticFeedback = j.optBoolean("hapticFeedback", d.hapticFeedback),
                    gameHaptics = j.optBoolean("gameHaptics", d.gameHaptics),
                    progressiveBlur = j.optBoolean("progressiveBlur", d.progressiveBlur),
                    showJoystickKeyHints = j.optBoolean("showJoystickKeyHints", d.showJoystickKeyHints),
                    joystickStyle = runCatching { JoystickStyle.valueOf(j.optString("joystickStyle")) }
                        .getOrDefault(d.joystickStyle),
                    integerPixelScaling = j.optBoolean("integerPixelScaling", d.integerPixelScaling),
                    shaderPreset = runCatching { ShaderPreset.valueOf(j.optString("shaderPreset")) }
                        .getOrDefault(d.shaderPreset),
                    shaderIntensity = j.optDouble("shaderIntensity", d.shaderIntensity.toDouble()).toFloat(),
                    themeMode = runCatching { AppThemeMode.valueOf(j.optString("themeMode")) }
                        .getOrDefault(d.themeMode),
                    appStyle = runCatching { AppStyle.valueOf(j.optString("appStyle")) }
                        .getOrDefault(d.appStyle),
                    colorStyle = runCatching { AppColorStyle.valueOf(j.optString("colorStyle")) }
                        .getOrDefault(d.colorStyle),
                    dynamicColor = j.optBoolean("dynamicColor", d.dynamicColor),
                    appAccentColorArgb = j.optInt("appAccentColorArgb", d.appAccentColorArgb),
                    pureBlackBackground = j.optBoolean("pureBlackBackground", d.pureBlackBackground),
                    showNsfwListings = j.optBoolean("showNsfwListings", d.showNsfwListings),
                    customFilePicker = j.optBoolean("customFilePicker", d.customFilePicker),
                    updateChannel = runCatching { UpdateChannel.valueOf(j.optString("updateChannel")) }
                        .getOrDefault(d.updateChannel),
                    portraitLayout = PortraitControlLayout(
                        joystickX = j.optDouble("p_jx", d.portraitLayout.joystickX.toDouble()).toFloat(),
                        joystickY = j.optDouble("p_jy", d.portraitLayout.joystickY.toDouble()).toFloat(),
                        joystickScale = j.optDouble("p_js", d.portraitLayout.joystickScale.toDouble()).toFloat(),
                        actionX = j.optDouble("p_ax", d.portraitLayout.actionX.toDouble()).toFloat(),
                        actionY = j.optDouble("p_ay", d.portraitLayout.actionY.toDouble()).toFloat(),
                        actionScale = j.optDouble("p_as", d.portraitLayout.actionScale.toDouble()).toFloat(),
                        actionButtons = DiamondButtonMapping.deserialize(j.optString("p_ab"))
                    ),
                    landscapeLayout = LandscapeControlLayout(
                        joystickX = j.optDouble("l_jx", d.landscapeLayout.joystickX.toDouble()).toFloat(),
                        joystickY = j.optDouble("l_jy", d.landscapeLayout.joystickY.toDouble()).toFloat(),
                        joystickScale = j.optDouble("l_js", d.landscapeLayout.joystickScale.toDouble()).toFloat(),
                        actionX = j.optDouble("l_ax", d.landscapeLayout.actionX.toDouble()).toFloat(),
                        actionY = j.optDouble("l_ay", d.landscapeLayout.actionY.toDouble()).toFloat(),
                        actionScale = j.optDouble("l_as", d.landscapeLayout.actionScale.toDouble()).toFloat(),
                        swapSides = j.optBoolean("l_sw", d.landscapeLayout.swapSides),
                        actionButtons = DiamondButtonMapping.deserialize(j.optString("l_ab"))
                    )
                )
            }.getOrDefault(EmulatorSettings())
        }
    }
}
