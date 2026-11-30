package com.example.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.EmulatorSettings
import com.example.engine.AmbientPalette
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily

/**
 * 16 curated control deck background swatches shown in the 3×6 grid alongside
 * Slot 0 ([X] default Pure Black #000000) and Slot 17 ([Pencil] custom colour picker).
 */
val ControlBackgroundPresets: List<PaletteColorSwatch> = listOf(
    PaletteColorSwatch("Obsidian", 0xFF121318.toInt()),
    PaletteColorSwatch("Charcoal", 0xFF23262E.toInt()),
    PaletteColorSwatch("Slate", 0xFF333B4A.toInt()),
    PaletteColorSwatch("Midnight", 0xFF0D1B2A.toInt()),
    PaletteColorSwatch("Deep Indigo", 0xFF1E1B4B.toInt()),
    PaletteColorSwatch("Royal Cobalt", 0xFF1D3557.toInt()),
    PaletteColorSwatch("Forest Pine", 0xFF0B2922.toInt()),
    PaletteColorSwatch("Deep Teal", 0xFF11383D.toInt()),
    PaletteColorSwatch("Moss Olive", 0xFF25321E.toInt()),
    PaletteColorSwatch("Espresso", 0xFF241712.toInt()),
    PaletteColorSwatch("Crimson Velvet", 0xFF3B0D18.toInt()),
    PaletteColorSwatch("Plum Night", 0xFF2E103B.toInt()),
    PaletteColorSwatch("Retro Gray", 0xFFC8C9C3.toInt()),
    PaletteColorSwatch("Warm Sand", 0xFFE8DFD1.toInt()),
    PaletteColorSwatch("Soft Sky", 0xFFDCEAF7.toInt()),
    PaletteColorSwatch("White", 0xFFFFFFFF.toInt())
)

fun formatArgbHex(argb: Int): String {
    val rgb = argb and 0x00FFFFFF
    return String.format("#%06X", rgb)
}

fun formatControlBgColorLabel(argb: Int): String {
    val opaque = argb or 0xFF000000.toInt()
    if (opaque == EmulatorSettings.DEFAULT_CONTROL_BG_COLOR_ARGB) {
        return "Black • #000000"
    }
    val preset = ControlBackgroundPresets.firstOrNull { it.argb == opaque }
    val hex = formatArgbHex(opaque)
    return if (preset != null) "${preset.name} • $hex" else "Custom • $hex"
}

/**
 * Material 3 Expressive colour palette picker for customizing the static controls deck background
 * when Live Ambient Theme is turned off (defaults to pure Black #000000).
 * Uses the exact same 3×6 rounded-square palette grid + modal custom colour picker as Appearance.
 */
@Composable
fun ControlBackgroundColorPaletteContent(
    settings: EmulatorSettings,
    onSelectColorArgb: (Int) -> Unit,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") showHeaderTitle: Boolean = true
) {
    val currentArgb = settings.controlBackgroundColorArgb or 0xFF000000.toInt()
    val previewTheme = rememberResolvedControlTheme(
        settings = settings.copy(liveAmbientTheme = false),
        ambientPalette = AmbientPalette()
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Live control deck preview showing chosen colour with miniature 3D controls
        AmbientControlBackdrop(
            theme = previewTheme,
            isLiveAmbient = false,
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
                .clip(RoundedCornerShape(20.dp))
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(20.dp)
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = previewTheme.padHousing,
                        modifier = Modifier
                            .size(44.dp)
                            .border(1.dp, previewTheme.outline, CircleShape)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = previewTheme.buttonSurface,
                                modifier = Modifier.size(18.dp)
                            ) {}
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("5", "*").forEach { key ->
                            Surface(
                                shape = CircleShape,
                                color = previewTheme.buttonSurface,
                                modifier = Modifier
                                    .size(34.dp)
                                    .border(1.dp, previewTheme.outline, CircleShape)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = key,
                                        fontFamily = SpaceGroteskFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = previewTheme.onButton
                                    )
                                }
                            }
                        }
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = previewTheme.buttonSurface,
                    modifier = Modifier.border(1.dp, previewTheme.outline, CircleShape)
                ) {
                    Text(
                        text = formatArgbHex(currentArgb),
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = previewTheme.onButton,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // Unified 3×6 rounded-square palette grid with [X] Pure Black default & [Pencil] custom colour modal
        ExpressiveColorPaletteGrid(
            title = "Background colour",
            dialogTitle = "Background colour",
            presets = ControlBackgroundPresets,
            selectedArgb = currentArgb,
            defaultArgb = EmulatorSettings.DEFAULT_CONTROL_BG_COLOR_ARGB,
            initialPickerArgb = currentArgb,
            defaultContentDescription = "Default pure black background colour",
            testTagPrefix = "swatch_bg",
            onSelectColorArgb = onSelectColorArgb,
            onSelectDefault = { onSelectColorArgb(EmulatorSettings.DEFAULT_CONTROL_BG_COLOR_ARGB) }
        )
    }
}

@Composable
internal fun SaturationValuePad(
    hue: Float,
    saturation: Float,
    brightness: Float,
    selectedColor: Color,
    onChange: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val onChangeRef by rememberUpdatedState(onChange)
    val pureHueColor = remember(hue) {
        Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
    }

    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fun updateAt(pos: Offset) {
                        val s = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val v = (1f - pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onChangeRef(s, v)
                    }
                    updateAt(down.position)
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        updateAt(change.position)
                        change.consume()
                    }
                }
            }
    ) {
        // Horizontal white -> pure hue gradient
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.White, pureHueColor)
            )
        )
        // Vertical transparent -> pure black gradient
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black)
            )
        )

        // Thumb indicator clamped cleanly inside the pad edges
        val radius = 12.dp.toPx()
        val cx = (saturation.coerceIn(0f, 1f) * (size.width - radius * 2f)) + radius
        val cy = ((1f - brightness.coerceIn(0f, 1f)) * (size.height - radius * 2f)) + radius
        drawCircle(
            color = Color.Black.copy(alpha = 0.45f),
            radius = radius + 2.dp.toPx(),
            center = Offset(cx, cy)
        )
        drawCircle(
            color = selectedColor,
            radius = radius,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = Color.White,
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = 2.5.dp.toPx())
        )
    }
}

@Composable
internal fun HueSpectrumBar(
    hue: Float,
    onHueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val rainbowColors = remember {
        listOf(
            Color(0xFFFF0000),
            Color(0xFFFFFF00),
            Color(0xFF00FF00),
            Color(0xFF00FFFF),
            Color(0xFF0000FF),
            Color(0xFFFF00FF),
            Color(0xFFFF0000)
        )
    }
    val onHueChangeRef by rememberUpdatedState(onHueChange)
    val thumbColor = remember(hue) {
        Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
    }

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fun updateAt(pos: Offset) {
                        val h = ((pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)) * 360f
                        onHueChangeRef(h)
                    }
                    updateAt(down.position)
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        updateAt(change.position)
                        change.consume()
                    }
                }
            }
    ) {
        val barHeight = 22.dp.toPx()
        val barTop = (size.height - barHeight) / 2f
        val barRadius = CornerRadius(barHeight / 2f, barHeight / 2f)

        drawRoundRect(
            brush = Brush.horizontalGradient(colors = rainbowColors),
            topLeft = Offset(0f, barTop),
            size = androidx.compose.ui.geometry.Size(size.width, barHeight),
            cornerRadius = barRadius
        )

        val thumbRadius = 11.dp.toPx()
        val cx = (hue.coerceIn(0f, 360f) / 360f) * (size.width - thumbRadius * 2f) + thumbRadius
        val cy = size.height / 2f

        drawCircle(
            color = Color.Black.copy(alpha = 0.35f),
            radius = thumbRadius + 1.5.dp.toPx(),
            center = Offset(cx, cy)
        )
        drawCircle(
            color = thumbColor,
            radius = thumbRadius,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = Color.White,
            radius = thumbRadius,
            center = Offset(cx, cy),
            style = Stroke(width = 2.5.dp.toPx())
        )
    }
}
