package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.example.data.model.AppColorStyle
import com.example.data.model.AppStyle
import com.example.data.model.AppThemeMode
import com.example.data.model.EmulatorSettings

val LocalAppStyle = compositionLocalOf { AppStyle.KAFEME }
val LocalIsDarkTheme = compositionLocalOf { true }

private val DarkColorScheme = darkColorScheme(
    primary = M3PrimaryDark,
    onPrimary = M3OnPrimaryDark,
    primaryContainer = M3PrimaryContainerDark,
    onPrimaryContainer = M3OnPrimaryContainerDark,
    secondary = M3SecondaryDark,
    onSecondary = M3OnSecondaryDark,
    secondaryContainer = M3SecondaryContainerDark,
    onSecondaryContainer = M3OnSecondaryContainerDark,
    tertiary = M3TertiaryDark,
    onTertiary = M3OnTertiaryDark,
    tertiaryContainer = M3TertiaryContainerDark,
    onTertiaryContainer = M3OnTertiaryContainerDark,
    background = M3BackgroundDark,
    onBackground = M3OnBackgroundDark,
    surface = M3SurfaceDark,
    onSurface = M3OnSurfaceDark,
    surfaceVariant = M3SurfaceVariantDark,
    onSurfaceVariant = M3OnSurfaceVariantDark,
    surfaceContainerLowest = M3SurfaceContainerLowestDark,
    surfaceContainerLow = M3SurfaceContainerLowDark,
    surfaceContainer = M3SurfaceContainerDark,
    surfaceContainerHigh = M3SurfaceContainerHighDark,
    surfaceContainerHighest = M3SurfaceContainerHighestDark,
    outline = M3OutlineDark,
    outlineVariant = M3OutlineVariantDark,
    error = M3ErrorDark,
    onError = M3OnErrorDark,
    errorContainer = M3ErrorContainerDark,
    onErrorContainer = M3OnErrorContainerDark
)

private val LightColorScheme = lightColorScheme(
    primary = M3PrimaryLight,
    onPrimary = M3OnPrimaryLight,
    primaryContainer = M3PrimaryContainerLight,
    onPrimaryContainer = M3OnPrimaryContainerLight,
    secondary = M3SecondaryLight,
    onSecondary = M3OnSecondaryLight,
    secondaryContainer = M3SecondaryContainerLight,
    onSecondaryContainer = M3OnSecondaryContainerLight,
    tertiary = M3TertiaryLight,
    onTertiary = M3OnTertiaryLight,
    tertiaryContainer = M3TertiaryContainerLight,
    onTertiaryContainer = M3OnTertiaryContainerLight,
    background = M3BackgroundLight,
    onBackground = M3OnBackgroundLight,
    surface = M3SurfaceLight,
    onSurface = M3OnSurfaceLight,
    surfaceVariant = M3SurfaceVariantLight,
    onSurfaceVariant = M3OnSurfaceVariantLight,
    surfaceContainerLowest = M3SurfaceContainerLowestLight,
    surfaceContainerLow = M3SurfaceContainerLowLight,
    surfaceContainer = M3SurfaceContainerLight,
    surfaceContainerHigh = M3SurfaceContainerHighLight,
    surfaceContainerHighest = M3SurfaceContainerHighestLight,
    outline = M3OutlineLight,
    outlineVariant = M3OutlineVariantLight,
    error = M3ErrorLight,
    onError = M3OnErrorLight,
    errorContainer = M3ErrorContainerLight,
    onErrorContainer = M3OnErrorContainerLight
)

val KafeExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private val MonochromeDarkColorScheme = darkColorScheme(
    primary = Color(0xFFD7DAE0),
    onPrimary = Color(0xFF1A1C1F),
    primaryContainer = Color(0xFF3A3E45),
    onPrimaryContainer = Color(0xFFF0F2F5),
    secondary = Color(0xFFBFC4CC),
    onSecondary = Color(0xFF1F2226),
    secondaryContainer = Color(0xFF33363C),
    onSecondaryContainer = Color(0xFFECEEF2),
    tertiary = Color(0xFFAEB4BE),
    onTertiary = Color(0xFF1E2024),
    tertiaryContainer = Color(0xFF2D3036),
    onTertiaryContainer = Color(0xFFE5E8ED),
    background = Color(0xFF111214),
    onBackground = Color(0xFFE6E7EA),
    surface = Color(0xFF111214),
    onSurface = Color(0xFFE6E7EA),
    surfaceVariant = Color(0xFF282A2E),
    onSurfaceVariant = Color(0xFFBDC0C7),
    surfaceContainerLowest = Color(0xFF0B0C0D),
    surfaceContainerLow = Color(0xFF17181B),
    surfaceContainer = Color(0xFF1D1E21),
    surfaceContainerHigh = Color(0xFF26282C),
    surfaceContainerHighest = Color(0xFF303237),
    outline = Color(0xFF7D818A),
    outlineVariant = Color(0xFF3A3D44),
    error = M3ErrorDark,
    onError = M3OnErrorDark,
    errorContainer = M3ErrorContainerDark,
    onErrorContainer = M3OnErrorContainerDark
)

private val MonochromeLightColorScheme = lightColorScheme(
    primary = Color(0xFF2E3136),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE1E3E8),
    onPrimaryContainer = Color(0xFF16181B),
    secondary = Color(0xFF4C5058),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE5E7EC),
    onSecondaryContainer = Color(0xFF1B1D21),
    tertiary = Color(0xFF5D616A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE8EAEF),
    onTertiaryContainer = Color(0xFF1E2024),
    background = Color(0xFFFAFAFB),
    onBackground = Color(0xFF191B1E),
    surface = Color(0xFFFAFAFB),
    onSurface = Color(0xFF191B1E),
    surfaceVariant = Color(0xFFE6E8EC),
    onSurfaceVariant = Color(0xFF474A52),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F5F7),
    surfaceContainer = Color(0xFFEEEFF2),
    surfaceContainerHigh = Color(0xFFE7E9ED),
    surfaceContainerHighest = Color(0xFFE0E2E7),
    outline = Color(0xFF727680),
    outlineVariant = Color(0xFFC5C8D0),
    error = M3ErrorLight,
    onError = M3OnErrorLight,
    errorContainer = M3ErrorContainerLight,
    onErrorContainer = M3OnErrorContainerLight
)

private fun hslColor(hue: Float, sat: Float, light: Float): Color {
    val h = ((hue % 360f) + 360f) % 360f
    val argb = ColorUtils.HSLToColor(floatArrayOf(h, sat.coerceIn(0f, 1f), light.coerceIn(0f, 1f)))
    return Color(argb)
}

private fun buildMonochromeAccentedScheme(seedArgb: Int, darkTheme: Boolean): ColorScheme {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(seedArgb or 0xFF000000.toInt(), hsl)
    val hue = hsl[0]
    val rawSat = hsl[1]
    val isAchromatic = rawSat < 0.08f
    if (isAchromatic) {
        return if (darkTheme) MonochromeDarkColorScheme else MonochromeLightColorScheme
    }
    val primarySatDark = rawSat.coerceIn(0.45f, 0.90f)
    val primarySatLight = rawSat.coerceIn(0.45f, 0.85f)
    val secHue = (hue + 14f) % 360f
    val terHue = (hue + 48f) % 360f

    return if (darkTheme) {
        MonochromeDarkColorScheme.copy(
            primary = hslColor(hue, primarySatDark, 0.74f),
            onPrimary = hslColor(hue, primarySatDark * 0.75f, 0.12f),
            primaryContainer = hslColor(hue, (rawSat * 0.65f).coerceIn(0.28f, 0.65f), 0.27f),
            onPrimaryContainer = hslColor(hue, primarySatDark, 0.94f),
            secondary = hslColor(secHue, (rawSat * 0.48f).coerceIn(0.18f, 0.48f), 0.76f),
            onSecondary = hslColor(secHue, (rawSat * 0.45f).coerceIn(0.16f, 0.45f), 0.14f),
            secondaryContainer = hslColor(secHue, (rawSat * 0.36f).coerceIn(0.14f, 0.36f), 0.24f),
            onSecondaryContainer = hslColor(secHue, (rawSat * 0.55f).coerceIn(0.18f, 0.55f), 0.92f),
            tertiary = hslColor(terHue, (rawSat * 0.68f).coerceIn(0.32f, 0.76f), 0.76f),
            onTertiary = hslColor(terHue, (rawSat * 0.62f).coerceIn(0.28f, 0.68f), 0.14f),
            tertiaryContainer = hslColor(terHue, (rawSat * 0.46f).coerceIn(0.22f, 0.48f), 0.27f),
            onTertiaryContainer = hslColor(terHue, (rawSat * 0.72f).coerceIn(0.32f, 0.78f), 0.92f)
        )
    } else {
        MonochromeLightColorScheme.copy(
            primary = hslColor(hue, primarySatLight, 0.40f),
            onPrimary = Color.White,
            primaryContainer = hslColor(hue, primarySatLight, 0.90f),
            onPrimaryContainer = hslColor(hue, primarySatLight, 0.15f),
            secondary = hslColor(secHue, (rawSat * 0.42f).coerceIn(0.14f, 0.40f), 0.38f),
            onSecondary = Color.White,
            secondaryContainer = hslColor(secHue, (rawSat * 0.48f).coerceIn(0.16f, 0.46f), 0.89f),
            onSecondaryContainer = hslColor(secHue, (rawSat * 0.48f).coerceIn(0.16f, 0.46f), 0.15f),
            tertiary = hslColor(terHue, (rawSat * 0.64f).coerceIn(0.28f, 0.68f), 0.40f),
            onTertiary = Color.White,
            tertiaryContainer = hslColor(terHue, (rawSat * 0.72f).coerceIn(0.30f, 0.76f), 0.90f),
            onTertiaryContainer = hslColor(terHue, (rawSat * 0.68f).coerceIn(0.28f, 0.70f), 0.15f)
        )
    }
}

/**
 * Applies pure AMOLED #000000 background and neutral dark surfaces across the entire app
 * without modifying any primary/secondary/tertiary accent tokens.
 */
private fun ColorScheme.withPureBlackSurfaces(): ColorScheme = copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0A0A0C),
    surfaceContainer = Color(0xFF121215),
    surfaceContainerHigh = Color(0xFF1A1B1F),
    surfaceContainerHighest = Color(0xFF232429),
    surfaceVariant = Color(0xFF18191D),
    outlineVariant = Color(0xFF2D2E35)
)

/**
 * Apple iOS 26 Liquid Glass surface hierarchy:
 * - Light mode: Clean iOS systemGroupedBackground (#F2F2F7) canvas with crisp solid white (#FFFFFF)
 *   content cards, crisp secondary labels (#6C6C70), and Apple iOS Blue accent by default.
 * - Dark mode: Pure AMOLED #000000 canvas with clean Apple dark grouped cards (#1C1C1E).
 */
private fun ColorScheme.withLiquidGlassSurfaces(
    darkTheme: Boolean,
    useDefaultAppleBlue: Boolean
): ColorScheme {
    val withSurfaces = if (darkTheme) {
        copy(
            background = Color(0xFF000000),
            onBackground = Color(0xFFFFFFFF),
            surface = Color(0xFF000000),
            onSurface = Color(0xFFFFFFFF),
            onSurfaceVariant = Color(0xFF8E8E93),
            surfaceContainerLowest = Color(0xFF000000),
            surfaceContainerLow = Color(0xFF141416),
            surfaceContainer = Color(0xFF1C1C1E),
            surfaceContainerHigh = Color(0xFF2C2C2E),
            surfaceContainerHighest = Color(0xFF3A3A3C),
            surfaceVariant = Color(0xFF2C2C2E),
            outlineVariant = Color(0xFF38383A)
        )
    } else {
        copy(
            background = Color(0xFFE6E6EC),
            onBackground = Color(0xFF000000),
            surface = Color(0xFFE6E6EC),
            onSurface = Color(0xFF000000),
            onSurfaceVariant = Color(0xFF5C5C62),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFFFFFF),
            surfaceContainer = Color(0xFFFFFFFF),
            surfaceContainerHigh = Color(0xFFDADAE2),
            surfaceContainerHighest = Color(0xFFCECED8),
            surfaceVariant = Color(0xFFDADAE2),
            outlineVariant = Color(0xFFC2C2CC)
        )
    }
    if (!useDefaultAppleBlue) return withSurfaces
    return if (darkTheme) {
        withSurfaces.copy(
            primary = Color(0xFF0A84FF),
            onPrimary = Color.White,
            primaryContainer = Color(0xFF003B73),
            onPrimaryContainer = Color(0xFFD6EAFF),
            tertiary = Color(0xFF5AC8FA)
        )
    } else {
        withSurfaces.copy(
            primary = Color(0xFF007AFF),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFDCEEFF),
            onPrimaryContainer = Color(0xFF003366),
            tertiary = Color(0xFF32ADE6)
        )
    }
}

@Composable
fun KafeMETheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    appStyle: AppStyle = AppStyle.KAFEME,
    colorStyle: AppColorStyle = AppColorStyle.MATERIAL_YOU,
    accentColorArgb: Int = EmulatorSettings.NO_ACCENT_COLOR_ARGB,
    pureBlackBackground: Boolean = false,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val context = LocalContext.current

    val baseScheme = when (colorStyle) {
        AppColorStyle.MATERIAL_YOU -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (useDark) DarkColorScheme else LightColorScheme
            }
        }
        AppColorStyle.MONOCHROME -> {
            if (accentColorArgb == EmulatorSettings.NO_ACCENT_COLOR_ARGB) {
                if (useDark) MonochromeDarkColorScheme else MonochromeLightColorScheme
            } else {
                val normalized = accentColorArgb or 0xFF000000.toInt()
                remember(normalized, useDark) {
                    buildMonochromeAccentedScheme(normalized, useDark)
                }
            }
        }
    }

    val useDefaultAppleBlue = appStyle == AppStyle.LIQUID_GLASS &&
        colorStyle == AppColorStyle.MONOCHROME &&
        accentColorArgb == EmulatorSettings.NO_ACCENT_COLOR_ARGB

    val colorScheme = when {
        appStyle == AppStyle.LIQUID_GLASS -> remember(baseScheme, useDark, useDefaultAppleBlue) {
            baseScheme.withLiquidGlassSurfaces(useDark, useDefaultAppleBlue)
        }
        useDark && pureBlackBackground -> remember(baseScheme) {
            baseScheme.withPureBlackSurfaces()
        }
        else -> baseScheme
    }

    CompositionLocalProvider(
        LocalAppStyle provides appStyle,
        LocalIsDarkTheme provides useDark
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = KafeTypography,
            shapes = KafeExpressiveShapes,
            content = content
        )
    }
}
