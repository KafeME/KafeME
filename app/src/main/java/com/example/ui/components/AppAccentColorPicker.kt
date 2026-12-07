package com.example.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.EmulatorSettings
import com.example.ui.theme.AdaptiveAppButton
import com.example.ui.theme.AdaptiveCircleIconButton
import com.example.ui.theme.GlassButtonVariant
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SwiftUiCheckmarkButton
import com.example.ui.theme.isLiquidGlassStyle
import com.example.ui.theme.liquidGlassSurface

data class PaletteColorSwatch(
    val name: String,
    val argb: Int
)

/**
 * 16 curated Accent colour swatches laid out in a 3×6 grid alongside
 * Slot 0 ([X] default monochrome) and Slot 17 ([Pencil] custom colour picker).
 */
val AppAccentPresets: List<PaletteColorSwatch> = listOf(
    PaletteColorSwatch("Crimson", 0xFFD93025.toInt()),
    PaletteColorSwatch("Orange", 0xFFE86C00.toInt()),
    PaletteColorSwatch("Amber", 0xFFFFC107.toInt()),
    PaletteColorSwatch("Olive", 0xFFA8B420.toInt()),
    PaletteColorSwatch("Green", 0xFF3FA34D.toInt()),
    PaletteColorSwatch("Forest", 0xFF3E6B42.toInt()),
    PaletteColorSwatch("Mint", 0xFF19E6A8.toInt()),
    PaletteColorSwatch("Teal", 0xFF00897B.toInt()),
    PaletteColorSwatch("Cyan", 0xFF00ACC1.toInt()),
    PaletteColorSwatch("Ocean", 0xFF026BB5.toInt()),
    PaletteColorSwatch("Indigo", 0xFF6370D8.toInt()),
    PaletteColorSwatch("Lavender", 0xFF7B61B8.toInt()),
    PaletteColorSwatch("Violet", 0xFF8E24AA.toInt()),
    PaletteColorSwatch("Rose", 0xFFD81B60.toInt()),
    PaletteColorSwatch("Espresso", 0xFF7B5647.toInt()),
    PaletteColorSwatch("Slate", 0xFF5D737E.toInt())
)

fun formatAppAccentLabel(argb: Int): String {
    if (argb == EmulatorSettings.NO_ACCENT_COLOR_ARGB) return "Default"
    val opaque = argb or 0xFF000000.toInt()
    val preset = AppAccentPresets.firstOrNull { it.argb == opaque }
    val hex = formatArgbHex(opaque)
    return if (preset != null) "${preset.name} • $hex" else "Custom • $hex"
}

/**
 * Shared 3×6 Material 3 Expressive rounded-square colour palette grid:
 * - Slot 0: [X] default / reset tile (morphs to circle with border when default is active)
 * - Slots 1..16: 16 vibrant rounded-square swatches (selected swatch morphs to circle with border)
 * - Slot 17: [Pencil] custom colour tile that opens [CustomColorPickerDialog]
 */
@Composable
fun ExpressiveColorPaletteGrid(
    title: String,
    dialogTitle: String,
    presets: List<PaletteColorSwatch>,
    selectedArgb: Int,
    defaultArgb: Int,
    initialPickerArgb: Int,
    defaultContentDescription: String,
    testTagPrefix: String,
    onSelectColorArgb: (Int) -> Unit,
    onSelectDefault: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCustomDialog by remember { mutableStateOf(false) }

    val isDefaultSelected = selectedArgb == defaultArgb
    val matchingPreset = remember(selectedArgb, presets, isDefaultSelected) {
        if (isDefaultSelected) {
            null
        } else {
            val opaque = selectedArgb or 0xFF000000.toInt()
            presets.firstOrNull { it.argb == opaque }
        }
    }
    val isCustomSelected = !isDefaultSelected && matchingPreset == null

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )

        // 3 rows × 6 columns = 18 slots: [X], 16 presets, [Pencil]
        val sixteenPresets = remember(presets) { presets.take(16) }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (rowIndex in 0 until 3) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (colIndex in 0 until 6) {
                        val slot = rowIndex * 6 + colIndex
                        when (slot) {
                            0 -> {
                                PaletteActionTile(
                                    isSelected = isDefaultSelected,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    icon = Icons.Rounded.Close,
                                    iconTint = MaterialTheme.colorScheme.onSurface,
                                    contentDesc = defaultContentDescription,
                                    testTag = "${testTagPrefix}_default",
                                    onClick = onSelectDefault,
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                )
                            }
                            17 -> {
                                val customFill = if (isCustomSelected) {
                                    Color(selectedArgb or 0xFF000000.toInt())
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                }
                                val customTint = if (isCustomSelected) {
                                    if (customFill.luminance() > 0.52f) Color.Black else Color.White
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                PaletteActionTile(
                                    isSelected = isCustomSelected,
                                    containerColor = customFill,
                                    icon = Icons.Outlined.Edit,
                                    iconTint = customTint,
                                    contentDesc = "Custom $title",
                                    testTag = "${testTagPrefix}_custom_pencil",
                                    onClick = { showCustomDialog = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                )
                            }
                            else -> {
                                val preset = sixteenPresets.getOrNull(slot - 1)
                                if (preset != null) {
                                    val isPresetSelected = !isDefaultSelected &&
                                        (selectedArgb or 0xFF000000.toInt()) == preset.argb
                                    PaletteSwatchTile(
                                        preset = preset,
                                        isSelected = isPresetSelected,
                                        testTag = "${testTagPrefix}_${preset.name.lowercase().replace(' ', '_')}",
                                        onClick = { onSelectColorArgb(preset.argb) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                    )
                                } else {
                                    Spacer(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCustomDialog) {
        val startColor = if (isDefaultSelected) {
            initialPickerArgb
        } else {
            selectedArgb or 0xFF000000.toInt()
        }
        CustomColorPickerDialog(
            title = dialogTitle,
            initialArgb = startColor,
            onDismiss = { showCustomDialog = false },
            onSave = { chosenArgb ->
                onSelectColorArgb(chosenArgb)
                showCustomDialog = false
            }
        )
    }
}

@Composable
private fun PaletteActionTile(
    isSelected: Boolean,
    containerColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    contentDesc: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val liquid = com.example.ui.theme.isLiquidGlassStyle()
    if (liquid) {
        val ringScale by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (isSelected) 1f else 0.94f,
            animationSpec = spring(dampingRatio = 0.62f, stiffness = 460f),
            label = "swiftui_action_swatch_scale"
        )
        Box(
            modifier = modifier
                .clip(CircleShape)
                .then(
                    if (isSelected) {
                        Modifier.border(
                            width = 2.2.dp,
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape
                        )
                    } else {
                        Modifier
                    }
                )
                .padding(if (isSelected) 3.5.dp else 0.dp)
                .clip(CircleShape)
                .background(containerColor)
                .border(
                    width = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    shape = CircleShape
                )
                .clickable(onClick = onClick)
                .semantics { contentDescription = contentDesc }
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size((21f * ringScale).dp)
            )
        }
        return
    }

    val cornerPercent by animateIntAsState(
        targetValue = if (isSelected) 50 else 28,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 500f),
        label = "tile_action_corner"
    )
    val shape = RoundedCornerShape(percent = cornerPercent)

    Box(
        modifier = modifier
            .clip(shape)
            .background(containerColor)
            .border(
                width = if (isSelected) 2.5.dp else 1.2.dp,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
                },
                shape = shape
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = contentDesc }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun PaletteSwatchTile(
    preset: PaletteColorSwatch,
    isSelected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val swatchColor = Color(preset.argb)
    val checkTint = if (swatchColor.luminance() > 0.52f) Color.Black else Color.White
    val liquid = com.example.ui.theme.isLiquidGlassStyle()
    if (liquid) {
        Box(
            modifier = modifier
                .clip(CircleShape)
                .then(
                    if (isSelected) {
                        Modifier.border(
                            width = 2.4.dp,
                            color = swatchColor,
                            shape = CircleShape
                        )
                    } else {
                        Modifier
                    }
                )
                .padding(if (isSelected) 3.5.dp else 0.dp)
                .clip(CircleShape)
                .background(swatchColor)
                .border(
                    width = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    shape = CircleShape
                )
                .clickable(onClick = onClick)
                .semantics { contentDescription = "${preset.name} colour" }
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = checkTint,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        return
    }

    val cornerPercent by animateIntAsState(
        targetValue = if (isSelected) 50 else 28,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 500f),
        label = "tile_swatch_corner"
    )
    val shape = RoundedCornerShape(percent = cornerPercent)

    Box(
        modifier = modifier
            .clip(shape)
            .background(swatchColor)
            .border(
                width = if (isSelected) 2.5.dp else 1.dp,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                },
                shape = shape
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = "${preset.name} colour" }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        if (isSelected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = checkTint,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Full-screen dimmed custom colour picker dialog matching the reference layout:
 * - Centered bold title ("Accent color" / "Background color")
 * - Left: 56.dp circular colour preview; Right: editable #RRGGBB outlined hex input
 * - Large 2D Saturation × Brightness gradient pad with circular thumb
 * - Horizontal rainbow Hue spectrum bar with circular thumb
 * - Equal-width Cancel (outlined pill) and Save (filled tonal pill) action buttons
 */
@Composable
fun CustomColorPickerDialog(
    title: String,
    initialArgb: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit
) {
    val startOpaque = initialArgb or 0xFF000000.toInt()
    val startHsv = remember(startOpaque) {
        FloatArray(3).also { AndroidColor.colorToHSV(startOpaque, it) }
    }
    var hue by remember { mutableFloatStateOf(startHsv[0]) }
    var saturation by remember { mutableFloatStateOf(startHsv[1]) }
    var brightness by remember { mutableFloatStateOf(startHsv[2]) }
    var draftArgb by remember { mutableStateOf(startOpaque) }
    var hexText by remember { mutableStateOf(formatArgbHex(startOpaque)) }

    fun updateFromHsv(h: Float, s: Float, v: Float) {
        hue = h.coerceIn(0f, 360f)
        saturation = s.coerceIn(0f, 1f)
        brightness = v.coerceIn(0f, 1f)
        val argb = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, brightness)) or 0xFF000000.toInt()
        draftArgb = argb
        hexText = formatArgbHex(argb)
    }

    fun onHexInput(raw: String) {
        val cleaned = raw.uppercase().filter { it in "#0123456789ABCDEF" }.take(7)
        val normalized = if (cleaned.startsWith("#")) cleaned else "#$cleaned"
        hexText = normalized
        val hexDigits = normalized.removePrefix("#")
        if (hexDigits.length == 6) {
            val parsed = hexDigits.toIntOrNull(16)
            if (parsed != null) {
                val opaque = parsed or 0xFF000000.toInt()
                draftArgb = opaque
                val hsv = FloatArray(3)
                AndroidColor.colorToHSV(opaque, hsv)
                if (hsv[1] > 0.02f && hsv[2] > 0.02f) {
                    hue = hsv[0]
                }
                saturation = hsv[1]
                brightness = hsv[2]
            }
        }
    }

    val liquid = isLiquidGlassStyle()
    val isDarkSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val scrimColor = when {
        liquid && isDarkSurface -> Color.Black.copy(alpha = 0.64f)
        liquid -> Color(0xFF0A101C).copy(alpha = 0.36f)
        isDarkSurface -> Color(0xF5000000)
        else -> MaterialTheme.colorScheme.background.copy(alpha = 0.96f)
    }
    val previewColor = Color(draftArgb)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor)
                .padding(horizontal = 24.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp)
                    .then(
                        if (liquid) {
                            Modifier
                                .liquidGlassSurface(
                                    shape = RoundedCornerShape(32.dp),
                                    isElevated = true,
                                    lensClarity = 0.08f,
                                    borderWidth = 1.35.dp
                                )
                                .padding(horizontal = 22.dp, vertical = 24.dp)
                        } else {
                            Modifier
                        }
                    )
                    .testTag("dialog_custom_color_picker"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                if (liquid) {
                    // Native SwiftUI iOS 26/27 modal sheet header:
                    // Circular glass close orb left, centered title, circular glassy checkmark save button right
                    Box(modifier = Modifier.fillMaxWidth()) {
                        AdaptiveCircleIconButton(
                            onClick = onDismiss,
                            size = 44.dp,
                            buttonTestTag = "btn_color_picker_cancel",
                            modifier = Modifier.align(Alignment.CenterStart)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cancel",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.25).sp
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 54.dp)
                        )

                        SwiftUiCheckmarkButton(
                            onClick = { onSave(draftArgb) },
                            contentDescription = "Save",
                            size = 44.dp,
                            iconSize = 22.dp,
                            buttonTestTag = "btn_color_picker_save",
                            modifier = Modifier.align(Alignment.CenterEnd)
                        )
                    }
                } else {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                }

                // Circular colour preview + Outlined #RRGGBB hex field
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(previewColor)
                            .border(
                                width = 1.2.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                shape = CircleShape
                            )
                            .semantics { contentDescription = "Selected colour preview $hexText" }
                            .testTag("custom_color_preview_circle")
                    )

                    OutlinedTextField(
                        value = hexText,
                        onValueChange = ::onHexInput,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 17.sp
                        ),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedBorderColor = MaterialTheme.colorScheme.outline,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            focusedTextColor = MaterialTheme.colorScheme.onBackground,
                            unfocusedTextColor = MaterialTheme.colorScheme.onBackground
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("input_custom_color_hex")
                    )
                }

                // 2D Saturation × Brightness gradient pad
                SaturationValuePad(
                    hue = hue,
                    saturation = saturation,
                    brightness = brightness,
                    selectedColor = previewColor,
                    onChange = { s, v -> updateFromHsv(hue, s, v) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .testTag("dialog_color_sv_pad")
                )

                // Rainbow Hue spectrum slider
                HueSpectrumBar(
                    hue = hue,
                    onHueChange = { h ->
                        val nextS = if (saturation < 0.05f && brightness < 0.05f) 0.85f else saturation
                        val nextV = if (brightness < 0.05f) 0.90f else brightness
                        updateFromHsv(h, nextS, nextV)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .testTag("dialog_color_hue_bar")
                )

                // Equal-width Cancel & Save pill buttons (KafeME mode; Liquid Glass uses top SwiftUI close/checkmark header)
                if (!liquid) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AdaptiveAppButton(
                            onClick = onDismiss,
                            variant = GlassButtonVariant.OUTLINED_CLEAR,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("btn_color_picker_cancel")
                        ) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium)
                            )
                        }

                        AdaptiveAppButton(
                            onClick = { onSave(draftArgb) },
                            variant = GlassButtonVariant.TONAL_GLASS,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("btn_color_picker_save")
                        ) {
                            Text(
                                text = "Save",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                    }
                }
            }
        }
    }
}
