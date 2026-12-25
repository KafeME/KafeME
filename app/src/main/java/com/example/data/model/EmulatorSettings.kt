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
    val portraitLayout: PortraitControlLayout = PortraitControlLayout(),
    val landscapeLayout: LandscapeControlLayout = LandscapeControlLayout()
) {
    val isLiquidGlass: Boolean
        get() = appStyle == AppStyle.LIQUID_GLASS

    val effectivePureBlackBackground: Boolean
        get() = isLiquidGlass || pureBlackBackground

    val effectiveProgressiveBlur: Boolean
        get() = isLiquidGlass || progressiveBlur
    companion object {
        const val DEFAULT_AMBIENT_INTENSITY: Float = 0.40f
        const val DEFAULT_AMBIENT_SMOOTHING: Float = 0.20f
        const val DEFAULT_AMBIENT_BLUR: Float = 0.25f
        const val DEFAULT_SHADER_INTENSITY: Float = 0.75f
        const val DEFAULT_CONTROL_BG_COLOR_ARGB: Int = 0xFF000000.toInt()
        const val DEFAULT_APP_ACCENT_COLOR_ARGB: Int = 0xFF6370D8.toInt()
        const val NO_ACCENT_COLOR_ARGB: Int = 0
    }
}
