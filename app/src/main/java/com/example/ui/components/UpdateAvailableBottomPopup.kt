package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.AppReleaseInfo
import com.example.data.model.AppVersionUtils
import com.example.data.model.ReleaseNoteLine
import com.example.data.model.ReleaseNotesParser
import com.example.ui.screens.KafeMeBrandMark
import com.example.ui.screens.UpdateAccentBlueSolid
import com.example.ui.screens.VibrantUpdatePillButton
import com.example.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Unified bottom "App update" popup shared identically across both KafeME and Liquid Glass styles,
 * matching the ColorOS-inspired App update full page aesthetic:
 * - Clean elevated surface (#151923 dark / #FFFFFF light) with subtle border and zero transparency issues
 * - Vibrant blue pill "Update now" CTA above "Update Later"
 * - Swiping down, pressing Back, or tapping the blurred scrim snoozes for 24h and shows the red dots
 */
@Composable
fun UpdateAvailableBottomPopup(
    visible: Boolean,
    currentVersion: String,
    release: AppReleaseInfo?,
    onUpdateNow: () -> Unit,
    onUpdateLater: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val scope = rememberCoroutineScope()
    val dragOffsetPx = remember { Animatable(0f) }
    val dismissThresholdPx = with(LocalDensity.current) { 96.dp.toPx() }

    LaunchedEffect(visible) {
        if (visible) {
            dragOffsetPx.snapTo(0f)
        }
    }

    BackHandler(enabled = visible && release != null) {
        onUpdateLater()
    }

    AnimatedVisibility(
        visible = visible && release != null,
        enter = fadeIn(animationSpec = tween(180)),
        exit = fadeOut(animationSpec = tween(150)),
        modifier = modifier.fillMaxSize()
    ) {
        val activeRelease = release ?: return@AnimatedVisibility
        val sizeLabel = remember(activeRelease.apkSizeBytes) {
            AppVersionUtils.formatBytes(activeRelease.apkSizeBytes)
        }
        val previewLine = remember(activeRelease.body) {
            ReleaseNotesParser.parse(activeRelease.body)
                .firstOrNull { it is ReleaseNoteLine.Bullet || it is ReleaseNoteLine.Paragraph }
                ?.let {
                    when (it) {
                        is ReleaseNoteLine.Bullet -> it.text
                        is ReleaseNoteLine.Paragraph -> it.text
                        else -> null
                    }
                }
        }

        val cardColor = if (isDark) Color(0xFF151923) else Color(0xFFFFFFFF)
        val borderColor = if (isDark) Color.White.copy(alpha = 0.09f) else Color(0xFFE3E7F0)
        val titleColor = if (isDark) Color(0xFFF5F7FB) else Color(0xFF10131A)
        val subtitleColor = if (isDark) Color(0xFFA0A8B8) else Color(0xFF5D6575)
        val dividerColor = if (isDark) Color.White.copy(alpha = 0.09f) else Color(0xFFE8ECF4)
        val badgeBgColor = if (isDark) UpdateAccentBlueSolid.copy(alpha = 0.22f) else Color(0xFFE6F1FF)
        val badgeFgColor = if (isDark) Color(0xFF72B5FF) else Color(0xFF146CE6)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (isDark) 0.44f else 0.28f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onUpdateLater
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            val sheetShape = RoundedCornerShape(28.dp)
            Surface(
                shape = sheetShape,
                color = cardColor,
                border = BorderStroke(1.dp, borderColor),
                shadowElevation = if (isDark) 18.dp else 14.dp,
                modifier = Modifier
                    .animateEnterExit(
                        enter = slideInVertically(
                            initialOffsetY = { it },
                            animationSpec = spring(
                                dampingRatio = 0.80f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ),
                        exit = slideOutVertically(
                            targetOffsetY = { it },
                            animationSpec = tween(180)
                        )
                    )
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 14.dp)
                    .offset { IntOffset(0, dragOffsetPx.value.roundToInt().coerceAtLeast(0)) }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val next = (dragOffsetPx.value + dragAmount).coerceAtLeast(0f)
                                scope.launch { dragOffsetPx.snapTo(next) }
                            },
                            onDragEnd = {
                                if (dragOffsetPx.value >= dismissThresholdPx) {
                                    onUpdateLater()
                                } else {
                                    scope.launch {
                                        dragOffsetPx.animateTo(
                                            0f,
                                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f)
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    dragOffsetPx.animateTo(0f, animationSpec = spring(stiffness = 420f))
                                }
                            }
                        )
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .testTag("popup_update_available")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Swipe-down drag handle
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.5.dp)
                            .clip(CircleShape)
                            .background(
                                if (isDark) Color.White.copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.16f)
                            )
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        KafeMeBrandMark(
                            size = 54.dp,
                            cornerRadius = 15.dp,
                            modifier = Modifier.shadow(
                                elevation = 8.dp,
                                shape = RoundedCornerShape(15.dp),
                                ambientColor = Color(0xFF5A6CF0).copy(alpha = 0.35f),
                                spotColor = Color(0xFF2B8CF0).copy(alpha = 0.40f)
                            )
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.app_update_title),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.2).sp
                                ),
                                color = titleColor
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = badgeBgColor
                                ) {
                                    Text(
                                        text = "v${activeRelease.versionName}",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = badgeFgColor,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = buildString {
                                        append("from v$currentVersion")
                                        if (sizeLabel != null) {
                                            append(" · ")
                                            append(sizeLabel)
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = subtitleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (!previewLine.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(thickness = 0.8.dp, color = dividerColor)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = previewLine,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.5.sp,
                                lineHeight = 21.sp
                            ),
                            color = subtitleColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    VibrantUpdatePillButton(
                        label = stringResource(R.string.update_now),
                        onClick = onUpdateNow,
                        testTag = "btn_popup_update_now"
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    TextButton(
                        onClick = onUpdateLater,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .testTag("btn_popup_update_later")
                    ) {
                        Text(
                            text = stringResource(R.string.update_later),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = subtitleColor
                        )
                    }
                }
            }
        }
    }
}
