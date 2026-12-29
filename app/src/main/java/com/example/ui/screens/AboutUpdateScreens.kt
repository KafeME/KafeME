package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.AppUpdateDownloadState
import com.example.data.model.AppUpdateStatus
import com.example.data.model.AppUpdateUiState
import com.example.data.model.AppVersionUtils
import com.example.data.model.CategorizedPatchNotes
import com.example.data.model.PatchNoteCategory
import com.example.data.model.ReleaseNoteLine
import com.example.data.model.ReleaseNotesParser
import com.example.data.model.UpdateChannel
import com.example.data.updater.AppUpdateManager
import com.example.ui.components.ProgressiveBlurScrollContainer
import com.example.ui.theme.LocalIsDarkTheme
import java.util.Locale

internal val UpdateAccentBlueStart = Color(0xFF1677FF)
internal val UpdateAccentBlueEnd = Color(0xFF2E97FF)
internal val UpdateAccentBlueSolid = Color(0xFF1A7BFF)

/**
 * Reusable KafeME app icon mark derived from the launcher foreground vector & brand gradient.
 */
@Composable
fun KafeMeBrandMark(
    size: Dp,
    monochromeTint: Color? = null,
    cornerRadius: Dp = size * 0.24f,
    modifier: Modifier = Modifier
) {
    if (monochromeTint != null) {
        Box(
            modifier = modifier.size(size),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_foreground),
                contentDescription = null,
                colorFilter = ColorFilter.tint(monochromeTint),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .scale(1.85f)
            )
        }
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF7B5CFA), Color(0xFF2B8CF0)),
                        start = Offset.Zero,
                        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_foreground),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .scale(1.55f)
            )
        }
    }
}

/**
 * Full-page KafeME About view styled to match the unified App update page & popup aesthetics
 * across both KafeME and Liquid Glass app styles (top-left Back button is handled by the host).
 */
@Composable
fun AboutKafeMeContent(
    updateState: AppUpdateUiState,
    updateChannel: UpdateChannel = UpdateChannel.STABLE,
    onOpenUpdateInfo: () -> Unit,
    onRetryCheck: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = LocalIsDarkTheme.current
    val updateAvailable = updateState.isUpdateAvailable
    val latestVersion = updateState.latestRelease?.versionName

    val cardColor = if (isDark) Color(0xFF151923) else Color(0xFFFFFFFF)
    val cardBorderColor = if (isDark) Color.White.copy(alpha = 0.09f) else Color(0xFFE3E7F0)
    val titleColor = if (isDark) Color(0xFFF5F7FB) else Color(0xFF10131A)
    val subtitleColor = if (isDark) Color(0xFFA0A8B8) else Color(0xFF5D6575)
    val badgeBgColor = if (isDark) UpdateAccentBlueSolid.copy(alpha = 0.22f) else Color(0xFFE6F1FF)
    val badgeFgColor = if (isDark) Color(0xFF72B5FF) else Color(0xFF146CE6)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            KafeMeBrandMark(
                size = 70.dp,
                cornerRadius = 18.dp,
                modifier = Modifier.shadow(
                    elevation = if (isDark) 18.dp else 12.dp,
                    shape = RoundedCornerShape(18.dp),
                    ambientColor = Color(0xFF5A6CF0).copy(alpha = 0.45f),
                    spotColor = Color(0xFF2B8CF0).copy(alpha = 0.50f)
                )
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.6).sp
                    ),
                    color = titleColor
                )
                Text(
                    text = stringResource(R.string.about_kafeme_subtitle),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = subtitleColor
                )
            }
        }

        VersionStatusCard(
            currentVersion = updateState.currentVersion,
            status = updateState.status,
            latestVersion = latestVersion,
            isLatestBeta = updateState.latestRelease?.isPrerelease == true,
            isBetaSubscribed = updateChannel == UpdateChannel.BETA,
            errorMessage = updateState.errorMessage,
            updateAvailable = updateAvailable,
            isDark = isDark,
            onClickUpdate = onOpenUpdateInfo,
            onRetryCheck = onRetryCheck
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.about_official_links),
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.1.sp
                ),
                color = subtitleColor,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            val linkCardShape = RoundedCornerShape(28.dp)
            Surface(
                shape = linkCardShape,
                color = cardColor,
                border = BorderStroke(1.dp, cardBorderColor),
                shadowElevation = if (isDark) 0.dp else 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(linkCardShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true),
                        onClick = { AppUpdateManager.openExternalUrl(context, AppUpdateManager.GITHUB_ORG_URL) }
                    )
                    .testTag("btn_about_github_org")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(badgeBgColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = null,
                            tint = badgeFgColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.about_github),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = titleColor
                        )
                        Text(
                            text = "github.com/KafeME",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = subtitleColor
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        tint = subtitleColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun VersionStatusCard(
    currentVersion: String,
    status: AppUpdateStatus,
    latestVersion: String?,
    isLatestBeta: Boolean = false,
    isBetaSubscribed: Boolean = false,
    errorMessage: String?,
    updateAvailable: Boolean,
    isDark: Boolean,
    onClickUpdate: () -> Unit,
    onRetryCheck: () -> Unit
) {
    val cardColor = if (isDark) Color(0xFF151923) else Color(0xFFFFFFFF)
    val neutralBorderColor = if (isDark) Color.White.copy(alpha = 0.09f) else Color(0xFFE3E7F0)
    val titleColor = if (isDark) Color(0xFFF5F7FB) else Color(0xFF10131A)
    val subtitleColor = if (isDark) Color(0xFFA0A8B8) else Color(0xFF5D6575)
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE8ECF4)
    val badgeBgColor = if (isDark) UpdateAccentBlueSolid.copy(alpha = 0.22f) else Color(0xFFE6F1FF)
    val badgeFgColor = if (isDark) Color(0xFF72B5FF) else Color(0xFF146CE6)
    val chipBgColor = if (isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFEDF1F8)

    val infiniteTransition = rememberInfiniteTransition(label = "version_glow_pulse")
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.38f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "version_glow_alpha"
    )

    val cornerDp = 28.dp
    val cardShape = RoundedCornerShape(cornerDp)
    val animatedBorderColor by animateColorAsState(
        targetValue = if (updateAvailable) {
            UpdateAccentBlueSolid.copy(alpha = 0.55f + 0.45f * glowPulse)
        } else {
            neutralBorderColor
        },
        label = "version_border_color"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (updateAvailable) {
                    Modifier.drawBehind {
                        val r = cornerDp.toPx()
                        val layers = listOf(
                            14.dp.toPx() to 0.10f * glowPulse,
                            8.dp.toPx() to 0.18f * glowPulse,
                            3.dp.toPx() to 0.28f * glowPulse
                        )
                        layers.forEach { (spread, alpha) ->
                            drawRoundRect(
                                color = UpdateAccentBlueSolid.copy(alpha = alpha),
                                topLeft = Offset(-spread, -spread),
                                size = Size(size.width + spread * 2f, size.height + spread * 2f),
                                cornerRadius = CornerRadius(r + spread, r + spread)
                            )
                        }
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    UpdateAccentBlueStart.copy(alpha = 0.55f + 0.45f * glowPulse),
                                    UpdateAccentBlueEnd.copy(alpha = 0.55f + 0.45f * glowPulse)
                                )
                            ),
                            topLeft = Offset(0f, 0f),
                            size = size,
                            cornerRadius = CornerRadius(r, r),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                } else {
                    Modifier
                }
            )
    ) {
        Surface(
            shape = cardShape,
            color = cardColor,
            border = BorderStroke(
                width = if (updateAvailable) 1.5.dp else 1.dp,
                color = animatedBorderColor
            ),
            shadowElevation = if (isDark) 0.dp else 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("card_about_version")
                .then(
                    if (updateAvailable) {
                        Modifier
                            .clip(cardShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(bounded = true),
                                onClick = onClickUpdate
                            )
                    } else {
                        Modifier
                    }
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.app_version_label),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = subtitleColor
                        )
                        if (isBetaSubscribed) {
                            Surface(
                                shape = CircleShape,
                                color = if (isDark) Color(0xFF6B4EFF).copy(alpha = 0.24f) else Color(0xFFEDE8FF)
                            ) {
                                Text(
                                    text = stringResource(R.string.about_channel_beta),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.5.sp
                                    ),
                                    color = if (isDark) Color(0xFFC2B2FF) else Color(0xFF5A3EE0),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    if (updateAvailable && latestVersion != null) {
                        Surface(
                            shape = CircleShape,
                            color = badgeBgColor
                        ) {
                            Text(
                                text = if (isLatestBeta) "v$latestVersion · Beta" else "v$latestVersion",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = badgeFgColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Text(
                    text = currentVersion,
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp
                    ),
                    color = titleColor
                )

                HorizontalDivider(
                    thickness = 0.85.dp,
                    color = if (updateAvailable) {
                        UpdateAccentBlueSolid.copy(alpha = 0.28f)
                    } else {
                        dividerColor
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    when (status) {
                        AppUpdateStatus.CHECKING -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = UpdateAccentBlueSolid
                                )
                                Text(
                                    text = stringResource(R.string.about_checking_updates),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = subtitleColor
                                )
                            }
                        }

                        AppUpdateStatus.UPDATE_AVAILABLE -> {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (latestVersion != null) {
                                        "Update available · v$latestVersion"
                                    } else {
                                        stringResource(R.string.about_update_available)
                                    },
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = badgeFgColor
                                )
                                Text(
                                    text = "Tap to view update details",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = subtitleColor
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(badgeBgColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = badgeFgColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        AppUpdateStatus.ERROR -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(onClick = onRetryCheck)
                                    .testTag("btn_about_retry_check"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.about_update_check_failed),
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = titleColor
                                    )
                                    if (!errorMessage.isNullOrBlank()) {
                                        Text(
                                            text = errorMessage,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = subtitleColor,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(chipBgColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Retry",
                                        tint = badgeFgColor,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }

                        AppUpdateStatus.IDLE, AppUpdateStatus.UP_TO_DATE -> {
                            Text(
                                text = stringResource(R.string.about_up_to_date),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = titleColor
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Unified full-screen "App update" page shared identically across both KafeME and Liquid Glass
 * app styles (inspired by the attached reference layout, without a background wallpaper image):
 * - Top bar: ← "App update" + ⋮ overflow menu
 * - Centered KafeME app logo hero
 * - Rounded elevated card: "App version" + version/size, collapsible "About this update", changelog
 * - Floating bottom pill action button / dual-color progress bar with tap-to-pause & X cancel button
 */
@Composable
fun AppUpdateFullScreen(
    updateState: AppUpdateUiState,
    progressiveBlurEnabled: Boolean = true,
    onBack: () -> Unit,
    onRetryCheck: () -> Unit,
    onStartDownload: () -> Unit,
    onPauseDownload: () -> Unit,
    onResumeDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallUpdate: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val isDark = LocalIsDarkTheme.current
    val listState = rememberLazyListState()
    val release = updateState.latestRelease
    val bgColor = if (isDark) Color(0xFF0A0C12) else Color(0xFFF3F5FA)
    val cardColor = if (isDark) Color(0xFF151923) else Color(0xFFFFFFFF)
    val cardBorderColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE3E7F0)
    val titleColor = if (isDark) Color(0xFFF5F7FB) else Color(0xFF10131A)
    val subtitleColor = if (isDark) Color(0xFFA0A8B8) else Color(0xFF5D6575)
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE8ECF4)
    val chipBgColor = if (isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFEDF1F8)

    var menuExpanded by remember { mutableStateOf(false) }
    var notesExpanded by remember { mutableStateOf(true) }

    val categorizedNotes = remember(release?.body) {
        ReleaseNotesParser.parseCategorized(release?.body.orEmpty())
    }
    val sizeLabel = remember(release?.apkSizeBytes) {
        AppVersionUtils.formatBytes(release?.apkSizeBytes)
    }
    val dateLabel = remember(release?.publishedAtIso) {
        release?.publishedAtIso?.take(10)
    }

    ProgressiveBlurScrollContainer(
        listState = listState,
        progressiveBlurEnabled = progressiveBlurEnabled,
        bottomBlurEnabled = release != null,
        bottomBlurTopInset = 18.dp,
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .testTag("screen_app_update"),
        header = {
            // Floating Top bar: ← App update    ⋮
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .windowInsetsPadding(
                        androidx.compose.foundation.layout.WindowInsets.displayCutout.only(
                            androidx.compose.foundation.layout.WindowInsetsSides.Horizontal
                        )
                    )
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("btn_app_update_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = titleColor
                    )
                }
                Text(
                    text = stringResource(R.string.app_update_title),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = (-0.2).sp
                    ),
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                )
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("btn_app_update_more")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More options",
                            tint = titleColor
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Check again") },
                            onClick = {
                                menuExpanded = false
                                onRetryCheck()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.update_view_github)) },
                            onClick = {
                                menuExpanded = false
                                AppUpdateManager.openExternalUrl(
                                    context,
                                    release?.htmlUrl ?: AppUpdateManager.GITHUB_RELEASES_URL
                                )
                            }
                        )
                    }
                }
            }
        },
        bottomOverlay = if (release != null) {
            {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .windowInsetsPadding(
                            androidx.compose.foundation.layout.WindowInsets.displayCutout.only(
                                androidx.compose.foundation.layout.WindowInsetsSides.Horizontal
                            )
                        )
                        .padding(horizontal = 22.dp, vertical = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(modifier = Modifier.widthIn(max = 520.dp)) {
                        UpdateBottomActionArea(
                            releaseHasApk = !release.apkDownloadUrl.isNullOrBlank(),
                            downloadState = updateState.downloadState,
                            isDark = isDark,
                            onStartDownload = onStartDownload,
                            onPauseDownload = onPauseDownload,
                            onResumeDownload = onResumeDownload,
                            onCancelDownload = onCancelDownload,
                            onInstallUpdate = onInstallUpdate
                        )
                    }
                }
            }
        } else null
    ) { topContentPadding ->
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        androidx.compose.foundation.layout.WindowInsets.displayCutout.only(
                            androidx.compose.foundation.layout.WindowInsetsSides.Horizontal
                        )
                    )
                    .widthIn(max = if (com.example.ui.theme.isHorizontalOrTabletLayout()) 800.dp else 580.dp),
                contentPadding = PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = topContentPadding + 16.dp,
                    bottom = 126.dp
                ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                    // Centered App Logo Hero (replaces software logo)
                    item(key = "app_update_hero") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, bottom = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            KafeMeBrandMark(
                                size = 86.dp,
                                cornerRadius = 22.dp,
                                modifier = Modifier.shadow(
                                    elevation = if (isDark) 24.dp else 14.dp,
                                    shape = RoundedCornerShape(22.dp),
                                    ambientColor = Color(0xFF5A6CF0).copy(alpha = 0.45f),
                                    spotColor = Color(0xFF2B8CF0).copy(alpha = 0.50f)
                                )
                            )
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.6).sp
                                ),
                                color = titleColor
                            )
                            Text(
                                text = if (release != null) {
                                    "v${release.versionName}"
                                } else {
                                    "v${updateState.currentVersion}"
                                },
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.2.sp
                                ),
                                color = subtitleColor
                            )
                        }
                    }

                    // Main rounded "App version" & "About this update" Card
                    item(key = "app_update_card") {
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = cardColor,
                            border = BorderStroke(1.dp, cardBorderColor),
                            shadowElevation = if (isDark) 0.dp else 6.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 22.dp, vertical = 22.dp)
                            ) {
                                if (release == null) {
                                    Text(
                                        text = stringResource(R.string.app_version_label),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontSize = 19.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = titleColor
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "KafeME v${updateState.currentVersion} • ${stringResource(R.string.about_up_to_date)}",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                        color = subtitleColor
                                    )
                                } else {
                                    // App version row
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.app_version_label),
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontSize = 19.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = titleColor
                                        )
                                        Text(
                                            text = if (release.isPrerelease) "Beta" else "Release",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium
                                            ),
                                            color = if (release.isPrerelease) {
                                                if (isDark) Color(0xFFC2B2FF) else Color(0xFF5A3EE0)
                                            } else {
                                                subtitleColor
                                            }
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    val versionMeta = buildString {
                                        append("KafeME_v${release.versionName}")
                                        if (sizeLabel != null) {
                                            append(" | ")
                                            append(sizeLabel)
                                        } else if (dateLabel != null) {
                                            append(" | ")
                                            append(dateLabel)
                                        }
                                    }
                                    Text(
                                        text = versionMeta,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 15.sp,
                                            letterSpacing = 0.1.sp
                                        ),
                                        color = titleColor.copy(alpha = 0.88f)
                                    )

                                    Spacer(modifier = Modifier.height(18.dp))
                                    HorizontalDivider(thickness = 0.9.dp, color = dividerColor)
                                    Spacer(modifier = Modifier.height(16.dp))

                                    // Collapsible "About this update" section
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = ripple(bounded = true),
                                                onClick = { notesExpanded = !notesExpanded }
                                            )
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = stringResource(R.string.update_whats_new),
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = titleColor
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(chipBgColor),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (notesExpanded) {
                                                    Icons.Rounded.KeyboardArrowUp
                                                } else {
                                                    Icons.Rounded.KeyboardArrowDown
                                                },
                                                contentDescription = if (notesExpanded) "Collapse" else "Expand",
                                                tint = titleColor.copy(alpha = 0.85f),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }

                                    AnimatedVisibility(
                                        visible = notesExpanded,
                                        enter = expandVertically() + fadeIn(),
                                        exit = shrinkVertically() + fadeOut()
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 18.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            // Lead headline like reference screenshot
                                            Text(
                                                text = release.title.ifBlank { "KafeME v${release.versionName}" },
                                                style = MaterialTheme.typography.titleLarge.copy(
                                                    fontSize = 20.sp,
                                                    lineHeight = 27.sp,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = titleColor
                                            )

                                            if (categorizedNotes.isEmpty) {
                                                Text(
                                                    text = "Performance improvements, bug fixes, and the latest updates from GitHub Releases.",
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        fontSize = 15.sp,
                                                        lineHeight = 23.sp
                                                    ),
                                                    color = subtitleColor
                                                )
                                            } else {
                                                val sections = categorizedNotes.sections()
                                                Column(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalArrangement = Arrangement.spacedBy(22.dp)
                                                ) {
                                                    sections.forEach { (category, items) ->
                                                        PatchNoteSectionCard(
                                                            category = category,
                                                            items = items,
                                                            isDark = isDark,
                                                            titleColor = titleColor,
                                                            subtitleColor = subtitleColor
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                        }
                    }
                }
            }
        }
    }
}

private fun patchNoteTileColor(category: PatchNoteCategory): Color = when (category) {
    PatchNoteCategory.HOTFIXES -> Color(0xFFF04E37)
    PatchNoteCategory.FEATURES -> Color(0xFF81B8E8)
    PatchNoteCategory.FIXES -> Color(0xFF10CF7B)
    PatchNoteCategory.DETAILS -> Color(0xFF64748B)
}

@Composable
private fun PatchNoteSectionCard(
    category: PatchNoteCategory,
    items: List<String>,
    isDark: Boolean,
    titleColor: Color,
    subtitleColor: Color
) {
    val tileColor = patchNoteTileColor(category)
    val icon = when (category) {
        PatchNoteCategory.HOTFIXES -> Icons.Rounded.LocalFireDepartment
        PatchNoteCategory.FEATURES -> Icons.Rounded.GridView
        PatchNoteCategory.FIXES -> Icons.Rounded.Build
        PatchNoteCategory.DETAILS -> Icons.Rounded.Code
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(tileColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = category.title,
                    tint = Color.White,
                    modifier = Modifier.size(19.dp)
                )
            }
            Text(
                text = category.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp
                ),
                color = titleColor
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            items.forEach { itemText ->
                Text(
                    text = itemText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.5.sp,
                        lineHeight = 22.sp
                    ),
                    color = subtitleColor
                )
            }
        }
    }
}

@Composable
private fun UpdateBottomActionArea(
    releaseHasApk: Boolean,
    downloadState: AppUpdateDownloadState,
    isDark: Boolean,
    onStartDownload: () -> Unit,
    onPauseDownload: () -> Unit,
    onResumeDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallUpdate: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when (downloadState) {
            is AppUpdateDownloadState.Downloading -> {
                val pct = (downloadState.progressFraction ?: 0f).coerceIn(0f, 1f)
                val label = if (downloadState.progressFraction != null) {
                    String.format(Locale.US, "Downloading... %.1f%%", pct * 100f)
                } else {
                    "Downloading..."
                }
                SplitColorProgressPill(
                    progress = pct,
                    label = label,
                    isDark = isDark,
                    onClick = onPauseDownload,
                    showCancel = false,
                    onCancel = onCancelDownload,
                    testTag = "btn_update_progress_pause"
                )
            }

            is AppUpdateDownloadState.Paused -> {
                val pct = (downloadState.progressFraction ?: 0f).coerceIn(0f, 1f)
                val label = if (downloadState.progressFraction != null) {
                    String.format(Locale.US, "Paused · %.1f%% · Resume", pct * 100f)
                } else {
                    "Paused · Tap to resume"
                }
                SplitColorProgressPill(
                    progress = pct,
                    label = label,
                    isDark = isDark,
                    onClick = onResumeDownload,
                    showCancel = true,
                    onCancel = onCancelDownload,
                    testTag = "btn_update_progress_resume"
                )
            }

            is AppUpdateDownloadState.ReadyToInstall -> {
                VibrantUpdatePillButton(
                    label = stringResource(R.string.update_install_now),
                    onClick = onInstallUpdate,
                    testTag = "btn_update_install"
                )
            }

            is AppUpdateDownloadState.NeedsInstallPermission -> {
                Text(
                    text = "Allow KafeME to install unknown apps to finish updating.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isDark) Color(0xFFA0A8B8) else Color(0xFF5D6575),
                    textAlign = TextAlign.Center
                )
                VibrantUpdatePillButton(
                    label = stringResource(R.string.update_grant_permission),
                    onClick = onInstallUpdate,
                    testTag = "btn_update_grant_permission"
                )
            }

            is AppUpdateDownloadState.Error -> {
                Text(
                    text = downloadState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                VibrantUpdatePillButton(
                    label = "Retry download",
                    onClick = onStartDownload,
                    testTag = "btn_update_retry_download"
                )
            }

            AppUpdateDownloadState.Idle -> {
                VibrantUpdatePillButton(
                    label = if (releaseHasApk) {
                        stringResource(R.string.update_download_install)
                    } else {
                        stringResource(R.string.update_view_github)
                    },
                    onClick = onStartDownload,
                    testTag = "btn_update_download_install"
                )
            }
        }
    }
}

@Composable
internal fun VibrantUpdatePillButton(
    label: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .shadow(
                elevation = 10.dp,
                shape = CircleShape,
                ambientColor = UpdateAccentBlueStart.copy(alpha = 0.35f),
                spotColor = UpdateAccentBlueStart.copy(alpha = 0.45f)
            )
            .clip(CircleShape)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(UpdateAccentBlueStart, UpdateAccentBlueEnd)
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = Color.White),
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.1.sp
            ),
            color = Color.White
        )
    }
}

/**
 * ColorOS-style dual-color pill progress bar (matching attached pic 2):
 * - Unfilled track: soft light blue
 * - Filled portion: vibrant blue gradient sweeping smoothly left → right
 * - Centered text cleanly sliced at progress boundary: pure white inside fill, blue on track
 * - Clicking pauses/resumes; circular X button smoothly appears on the right once paused to cancel
 */
@Composable
private fun SplitColorProgressPill(
    progress: Float,
    label: String,
    isDark: Boolean,
    onClick: () -> Unit,
    showCancel: Boolean,
    onCancel: () -> Unit,
    testTag: String
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 240f),
        label = "update_pill_progress"
    )
    val trackColor = if (isDark) Color(0xFF1C355C) else Color(0xFFC8E0FF)
    val trackTextColor = if (isDark) Color(0xFF7BB7FF) else Color(0xFF186CEB)
    val fillBrush = remember {
        Brush.horizontalGradient(colors = listOf(UpdateAccentBlueStart, UpdateAccentBlueEnd))
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(54.dp)
                .clip(CircleShape)
                .background(trackColor)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = true),
                    onClick = onClick
                )
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            // Unfilled track text (blue)
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.1.sp
                ),
                color = trackTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // Filled blue layer + pure white text clipped cleanly at the progress edge
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val splitX = size.width * animatedProgress.coerceIn(0f, 1f)
                        clipRect(left = 0f, top = 0f, right = splitX, bottom = size.height) {
                            drawRect(brush = fillBrush, size = size)
                            this@drawWithContent.drawContent()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.1.sp
                    ),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        AnimatedVisibility(
            visible = showCancel,
            enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(),
            exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color(0xFF232938) else Color(0xFFE7ECF5))
                        .border(
                            width = 1.dp,
                            color = if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFD2DAE8),
                            shape = CircleShape
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = true),
                            onClick = onCancel
                        )
                        .testTag("btn_update_cancel"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Cancel download",
                        tint = if (isDark) Color(0xFFF2F5FA) else Color(0xFF1A202C),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}
