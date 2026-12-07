package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.StayCurrentLandscape
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.JarValidationResult
import com.example.ui.theme.AdaptiveAppButton
import com.example.ui.theme.AdaptiveAppCard
import com.example.ui.theme.AdaptiveAppDialog
import com.example.ui.theme.AdaptiveGlassBadge
import com.example.ui.theme.GlassButtonVariant
import com.example.ui.theme.isLiquidGlassStyle
import com.example.ui.theme.liquidGlassSurface

/**
 * Rejection Dialog displayed when a game fails KafeME's strict 240x320 Portrait or 320x240 Landscape
 * resolution guard. Adapts automatically to KafeME Material 3 Expressive or Liquid Glass.
 */
@Composable
fun ResolutionRejectedDialog(
    rejection: JarValidationResult.Rejected,
    onDismiss: () -> Unit
) {
    val liquid = isLiquidGlassStyle()
    AdaptiveAppDialog(
        onDismissRequest = onDismiss,
        icon = {
            if (liquid) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .liquidGlassSurface(
                            shape = CircleShape,
                            isDestructive = true,
                            isElevated = true,
                            lensClarity = 0.2f
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Block,
                        contentDescription = stringResource(R.string.resolution_rejected_title),
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            } else {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Block,
                        contentDescription = stringResource(R.string.resolution_rejected_title),
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        },
        title = {
            Text(
                text = stringResource(R.string.resolution_rejected_title),
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = rejection.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (!rejection.detectedResolution.isNullOrBlank()) {
                    AdaptiveGlassBadge(
                        text = "Detected: ${rejection.detectedResolution}",
                        isTinted = false,
                        isDestructive = true
                    )
                }

                Text(
                    text = rejection.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = "Required Pixel-Perfect Resolutions",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AdaptiveAppCard(
                        shape = RoundedCornerShape(16.dp),
                        isTinted = true,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.StayCurrentPortrait,
                                contentDescription = null,
                                tint = if (liquid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "240×320",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (liquid) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }

                    AdaptiveAppCard(
                        shape = RoundedCornerShape(16.dp),
                        isTinted = true,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.StayCurrentLandscape,
                                contentDescription = null,
                                tint = if (liquid) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "320×240",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (liquid) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            AdaptiveAppButton(
                onClick = onDismiss,
                variant = GlassButtonVariant.PRIMARY_TINTED,
                modifier = Modifier.testTag("dialog_rejection_dismiss")
            ) {
                Text(stringResource(R.string.resolution_rejected_action))
            }
        }
    )
}
