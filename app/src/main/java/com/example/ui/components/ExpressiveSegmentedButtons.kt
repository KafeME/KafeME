package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class SegmentedButtonOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

/**
 * Material 3 Expressive Connected Segmented Button Group:
 * - Unselected outer ends use full pill outer corners and subtle 8.dp inner corners
 * - Unselected middle segments use subtle 8.dp corners on all sides
 * - Selected segment morphs smoothly into a full pill with a 2.dp primary border and tonal container fill
 * - Vertical icon-above-label layout with centered typography
 */
@Composable
fun <T> ExpressiveSegmentedButtonRow(
    options: List<SegmentedButtonOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val segmentHeight = if (compact) 58.dp else 82.dp
    val pillRadius = segmentHeight / 2f
    val innerRadius = 8.dp
    val iconSize = if (compact) 18.dp else 23.dp
    val labelSize = when {
        compact -> 11.5.sp
        options.size >= 4 -> 11.5.sp
        else -> 13.5.sp
    }
    val lineHeight = when {
        compact -> 13.5.sp
        options.size >= 4 -> 14.sp
        else -> 16.sp
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { index, option ->
            val isSelected = option.value == selectedValue
            val isFirst = index == 0
            val isLast = index == options.lastIndex

            val shapeSpec = spring<androidx.compose.ui.unit.Dp>(
                dampingRatio = 0.78f,
                stiffness = 520f
            )
            val topStart by animateDpAsState(
                targetValue = if (isSelected || isFirst) pillRadius else innerRadius,
                animationSpec = shapeSpec,
                label = "seg_ts_$index"
            )
            val bottomStart by animateDpAsState(
                targetValue = if (isSelected || isFirst) pillRadius else innerRadius,
                animationSpec = shapeSpec,
                label = "seg_bs_$index"
            )
            val topEnd by animateDpAsState(
                targetValue = if (isSelected || isLast) pillRadius else innerRadius,
                animationSpec = shapeSpec,
                label = "seg_te_$index"
            )
            val bottomEnd by animateDpAsState(
                targetValue = if (isSelected || isLast) pillRadius else innerRadius,
                animationSpec = shapeSpec,
                label = "seg_be_$index"
            )

            val containerColor by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                animationSpec = tween(220),
                label = "seg_bg_$index"
            )
            val iconColor by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.primary
                },
                animationSpec = tween(220),
                label = "seg_icon_$index"
            )
            val labelColor by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f)
                },
                animationSpec = tween(220),
                label = "seg_label_$index"
            )

            val shape = RoundedCornerShape(
                topStart = topStart,
                topEnd = topEnd,
                bottomEnd = bottomEnd,
                bottomStart = bottomStart
            )

            Surface(
                onClick = { onSelect(option.value) },
                shape = shape,
                color = containerColor,
                border = if (isSelected) {
                    BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                } else {
                    null
                },
                modifier = Modifier
                    .weight(1f)
                    .height(segmentHeight)
                    .semantics {
                        role = Role.RadioButton
                        selected = isSelected
                    }
                    .testTag(option.testTag)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = if (options.size >= 4 || compact) 6.dp else 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = option.icon,
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.size(iconSize)
                    )
                    Spacer(modifier = Modifier.height(if (compact) 3.dp else 6.dp))
                    Text(
                        text = option.label,
                        fontSize = labelSize,
                        lineHeight = lineHeight,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = labelColor,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
