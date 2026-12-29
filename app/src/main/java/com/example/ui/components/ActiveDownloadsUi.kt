package com.example.ui.components

import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.StayCurrentLandscape
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.example.data.model.ActiveDownloadItem
import com.example.data.model.ActiveDownloadKind
import com.example.data.model.ActiveDownloadStatus
import com.example.data.model.formatDownloadSize
import com.example.ui.screens.KafeMeBrandMark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.isLiquidGlassStyle
import com.example.ui.theme.liquidGlassSurface
import kotlin.math.absoluteValue

/**
 * Confirmation popup shown before downloading additional required Symbian ROMs.
 *
 * - M3E mode: rounded Material 3 Expressive dialog with stacked `[Continue]` / `[Cancel]` buttons.
 * - Liquid Glass mode: frosted SwiftUI alert matching the game removal popup with side-by-side
 *   `[Cancel]` / `[Continue]` full-pill glass buttons.
 */
@Composable
fun SymbianRomRequiredDialog(
    romName: String,
    romSizeLabel: String,
    onContinue: () -> Unit,
    onCancel: () -> Unit
) {
    val liquid = isLiquidGlassStyle()
    val isDark = LocalIsDarkTheme.current

    if (!liquid) {
        Dialog(
            onDismissRequest = onCancel,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 360.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(30.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 8.dp,
                shadowElevation = 18.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhoneAndroid,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "This game requires additional roms to be installed. Would you like to continue?",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.Medium,
                            lineHeight = 22.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = romName,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = romSizeLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                    // M3E stacked buttons: [Continue] on top, [Cancel] below
                    Button(
                        onClick = onContinue,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Continue", fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        onClick = onCancel,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Text("Cancel", fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        return
    }

    // Liquid Glass mode (mirrors SwiftUiDestructiveAlertDialog from game removal popup)
    val appleBlue = if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF)
    val appleBlueDeep = if (isDark) Color(0xFF0066D6) else Color(0xFF0062CC)

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dialogWindow != null) {
                dialogWindow.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                dialogWindow.attributes = dialogWindow.attributes.apply {
                    blurBehindRadius = 26
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isDark) Color.Black.copy(alpha = 0.48f)
                    else Color(0xFF0A101C).copy(alpha = 0.24f)
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onCancel
                )
                .padding(horizontal = 32.dp),
            contentAlignment = Alignment.Center
        ) {
            val alertShape = RoundedCornerShape(34.dp)
            val frostedBackdrop = if (isDark) {
                Color(0xFF1C1E26).copy(alpha = 0.88f)
            } else {
                Color(0xFFF8F9FC).copy(alpha = 0.92f)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 316.dp)
                    .clip(alertShape)
                    .background(frostedBackdrop)
                    .liquidGlassSurface(
                        shape = alertShape,
                        isTinted = false,
                        isElevated = true,
                        lensClarity = 0f,
                        borderWidth = 1.25.dp
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(start = 18.dp, end = 18.dp, top = 24.dp, bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "This game requires additional roms to be installed. Would you like to continue?",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (isDark) Color.White.copy(alpha = 0.08f)
                            else Color.Black.copy(alpha = 0.05f)
                        )
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = romName,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = romSizeLabel,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
                // Liquid Glass side-by-side buttons: [Cancel] [Continue]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val cancelInteraction = remember { MutableInteractionSource() }
                    val cancelPressed by cancelInteraction.collectIsPressedAsState()
                    val cancelScale by animateFloatAsState(
                        targetValue = if (cancelPressed) 1.04f else 1f,
                        animationSpec = spring(dampingRatio = 0.56f, stiffness = 540f),
                        label = "sym_cancel_scale"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .graphicsLayer {
                                scaleX = cancelScale
                                scaleY = cancelScale
                            }
                            .clip(CircleShape)
                            .background(
                                if (isDark) Color.White.copy(alpha = 0.12f)
                                else Color.Black.copy(alpha = 0.07f)
                            )
                            .border(
                                width = 0.85.dp,
                                color = if (isDark) Color.White.copy(alpha = 0.18f)
                                else Color.Black.copy(alpha = 0.10f),
                                shape = CircleShape
                            )
                            .clickable(
                                interactionSource = cancelInteraction,
                                indication = null,
                                onClick = onCancel
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Cancel",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    val contInteraction = remember { MutableInteractionSource() }
                    val contPressed by contInteraction.collectIsPressedAsState()
                    val contScale by animateFloatAsState(
                        targetValue = if (contPressed) 1.04f else 1f,
                        animationSpec = spring(dampingRatio = 0.56f, stiffness = 540f),
                        label = "sym_continue_scale"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .graphicsLayer {
                                scaleX = contScale
                                scaleY = contScale
                            }
                            .clip(CircleShape)
                            .background(
                                Brush.verticalGradient(listOf(appleBlue, appleBlueDeep))
                            )
                            .border(
                                width = 0.85.dp,
                                color = Color.White.copy(alpha = 0.34f),
                                shape = CircleShape
                            )
                            .clickable(
                                interactionSource = contInteraction,
                                indication = null,
                                onClick = onContinue
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Continue",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

/**
 * Matches the FloatingNavBar transparency, rim sheen, and elevation in both app styles.
 */
@Composable
private fun Modifier.navbarMatchedSurface(shape: Shape): Modifier {
    val liquid = isLiquidGlassStyle()
    val isDark = LocalIsDarkTheme.current
    if (!liquid) {
        return this
            .shadow(12.dp, shape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f))
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), shape)
    }
    return this
        .shadow(
            elevation = if (isDark) 20.dp else 16.dp,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = if (isDark) 0.65f else 0.16f),
            spotColor = Color.Black.copy(alpha = if (isDark) 0.72f else 0.20f)
        )
        .clip(shape)
        .drawWithCache {
            val strokeW = 1.05.dp.toPx()
            val radius = if (shape == CircleShape) size.height * 0.5f else 28.dp.toPx()
            val corner = CornerRadius(radius, radius)
            val bodyBrush = if (isDark) {
                Brush.verticalGradient(
                    0.00f to Color(0xFF28292E).copy(alpha = 0.90f),
                    0.50f to Color(0xFF1B1C20).copy(alpha = 0.88f),
                    1.00f to Color(0xFF141519).copy(alpha = 0.92f)
                )
            } else {
                Brush.verticalGradient(
                    0.00f to Color(0xFFFAFBFD).copy(alpha = 0.94f),
                    0.55f to Color(0xFFF1F3F8).copy(alpha = 0.92f),
                    1.00f to Color(0xFFE7EAF3).copy(alpha = 0.94f)
                )
            }
            val topSheen = Brush.verticalGradient(
                0.00f to Color.White.copy(alpha = if (isDark) 0.12f else 0.72f),
                0.30f to Color.Transparent,
                1.00f to Color.Transparent
            )
            val rimBrush = if (isDark) {
                Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = 0.30f),
                    0.5f to Color.White.copy(alpha = 0.12f),
                    1.0f to Color.White.copy(alpha = 0.20f)
                )
            } else {
                Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = 0.90f),
                    0.5f to Color.Black.copy(alpha = 0.08f),
                    1.0f to Color.White.copy(alpha = 0.65f)
                )
            }
            onDrawBehind {
                drawRoundRect(brush = bodyBrush, cornerRadius = corner)
                drawRoundRect(brush = topSheen, cornerRadius = corner)
                drawRoundRect(
                    brush = rimBrush,
                    cornerRadius = corner,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokeW)
                )
            }
        }
}

/**
 * Compact swipeable rounded pill anchored right above the bottom FloatingNavBar.
 * - Morphs into view ONLY in Liquid Glass mode (subtle slide/fade in M3E).
 * - Matches navbar transparency in both modes.
 * - `[Game/ROM/App icon] [Name & status aligned left-to-right] [Merged rounded progress ring + %]`
 */
@Composable
fun FloatingActiveDownloadsPill(
    items: List<ActiveDownloadItem>,
    morphFromDialog: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val liquid = isLiquidGlassStyle()
    val visible = items.isNotEmpty()

    AnimatedVisibility(
        visible = visible,
        enter = if (liquid) {
            scaleIn(
                initialScale = if (morphFromDialog) 0.78f else 0.90f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f)
            ) + slideInVertically(
                initialOffsetY = { if (morphFromDialog) -it * 4 else it },
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
            ) + fadeIn(tween(180))
        } else {
            slideInVertically(initialOffsetY = { it / 2 }, animationSpec = tween(200)) + fadeIn(tween(180))
        },
        exit = if (liquid) {
            scaleOut(targetScale = 0.88f, animationSpec = tween(160)) + fadeOut(tween(150))
        } else {
            slideOutVertically(targetOffsetY = { it / 2 }, animationSpec = tween(180)) + fadeOut(tween(150))
        },
        modifier = modifier
            .then(
                if (liquid) {
                    Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                } else {
                    Modifier.navigationBarsPadding()
                }
            )
            .padding(bottom = if (liquid) 84.dp else 94.dp, start = 20.dp, end = 20.dp)
            .widthIn(max = 368.dp)
            .fillMaxWidth()
    ) {
        if (items.isEmpty()) return@AnimatedVisibility
        val pagerState = rememberPagerState(pageCount = { items.size })

        val pillShape = CircleShape
        val containerHeight by animateDpAsState(
            targetValue = if (items.size > 1) 60.dp else 54.dp,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "downloads_pill_height"
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(containerHeight)
                .navbarMatchedSurface(pillShape)
                .clickable(onClick = onClick)
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val item = items.getOrNull(page) ?: return@HorizontalPager
                val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = 10.dp,
                            end = 9.dp,
                            bottom = if (items.size > 1) 6.dp else 0.dp
                        )
                        .graphicsLayer {
                            if (liquid) {
                                // Smooth liquid-glass optical scale & drift while sliding between downloads
                                val s = lerp(0.92f, 1f, 1f - pageOffset)
                                scaleX = s
                                scaleY = lerp(0.88f, 1f, 1f - pageOffset)
                                alpha = lerp(0.45f, 1f, 1f - pageOffset)
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left: Game / ROM / App Update icon
                    DownloadPillLeadingIcon(item = item)

                    Spacer(modifier = Modifier.width(10.dp))

                    // Middle (left-to-right): Title + compact status subtitle
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.Start,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = item.pillName,
                            fontSize = 13.5.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Start,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val statusColor = when (item.status) {
                            ActiveDownloadStatus.READY_TO_INSTALL -> Color(0xFF34D399)
                            ActiveDownloadStatus.ERROR -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(
                            text = item.pillStatusLabel,
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                            fontWeight = if (item.status == ActiveDownloadStatus.READY_TO_INSTALL) {
                                FontWeight.SemiBold
                            } else {
                                FontWeight.Normal
                            },
                            color = statusColor,
                            textAlign = TextAlign.Start,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    // Extreme right: Merged rounded circular progress ring + percentage badge
                    DownloadMergedProgressBadge(item = item)
                }
            }

            // Tiny swipe indicator dots when multiple downloads are active
            if (items.size > 1) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    repeat(items.size) { idx ->
                        val active = idx == pagerState.currentPage
                        Box(
                            modifier = Modifier
                                .size(if (active) 5.dp else 3.5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                )
                        )
                    }
                }
            }
        }
    }
}

private val downloadIconCache = LruCache<String, Bitmap>(32)

@Composable
private fun rememberRemoteIconBitmap(iconUrl: String?): Bitmap? {
    var bitmap by remember(iconUrl) {
        mutableStateOf(iconUrl?.let { downloadIconCache.get(it) })
    }
    LaunchedEffect(iconUrl) {
        val url = iconUrl?.takeIf { it.startsWith("https://") } ?: return@LaunchedEffect
        downloadIconCache.get(url)?.let {
            bitmap = it
            return@LaunchedEffect
        }
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    setRequestProperty("User-Agent", "KafeME-Android/1.0")
                }
                try {
                    if (conn.responseCode in 200..299) {
                        conn.inputStream.use { BitmapFactory.decodeStream(it) }
                    } else null
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }
        if (loaded != null) {
            downloadIconCache.put(url, loaded)
            bitmap = loaded
        }
    }
    return bitmap
}

private fun systemRomIcon(item: ActiveDownloadItem): androidx.compose.ui.graphics.vector.ImageVector {
    val probe = "${item.id} ${item.fileName} ${item.displayName.orEmpty()}".lowercase()
    return when {
        probe.contains("n95") -> Icons.Rounded.StayCurrentLandscape
        probe.contains("e71") -> Icons.Rounded.StayCurrentPortrait
        else -> Icons.Rounded.PhoneAndroid
    }
}

@Composable
private fun DownloadPillLeadingIcon(item: ActiveDownloadItem) {
    val isDark = LocalIsDarkTheme.current
    val iconShape = RoundedCornerShape(11.dp)
    if (item.kind == ActiveDownloadKind.APP_UPDATE) {
        KafeMeBrandMark(size = 36.dp, cornerRadius = 11.dp)
        return
    }
    if (item.kind == ActiveDownloadKind.SYSTEM_ROM) {
        val tint = when (item.status) {
            ActiveDownloadStatus.READY_TO_INSTALL -> Color(0xFF34D399)
            ActiveDownloadStatus.ERROR -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.primary
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(iconShape)
                .background(tint.copy(alpha = if (isDark) 0.24f else 0.16f))
                .border(
                    width = 1.dp,
                    color = tint.copy(alpha = if (isDark) 0.42f else 0.30f),
                    shape = iconShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = systemRomIcon(item),
                contentDescription = item.pillName,
                tint = tint,
                modifier = Modifier.size(21.dp)
            )
        }
        return
    }
    val remoteBitmap = rememberRemoteIconBitmap(item.iconUrl)

    if (remoteBitmap != null) {
        Image(
            bitmap = remoteBitmap.asImageBitmap(),
            contentDescription = item.pillName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(36.dp)
                .clip(iconShape)
        )
    } else {
        val tint = when (item.status) {
            ActiveDownloadStatus.READY_TO_INSTALL -> Color(0xFF34D399)
            ActiveDownloadStatus.ERROR -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.primary
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(iconShape)
                .background(tint.copy(alpha = if (isDark) 0.22f else 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.SportsEsports,
                contentDescription = item.pillName,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun DownloadMergedProgressBadge(item: ActiveDownloadItem) {
    val isDark = LocalIsDarkTheme.current
    val readyColor = Color(0xFF34D399)
    val accentColor = when (item.status) {
        ActiveDownloadStatus.READY_TO_INSTALL -> readyColor
        ActiveDownloadStatus.ERROR -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }

    // Queued items show "In queue" instead of a circular progress bar and percentage.
    if (item.status == ActiveDownloadStatus.QUEUED) {
        Surface(
            shape = CircleShape,
            color = accentColor.copy(alpha = if (isDark) 0.18f else 0.12f),
            border = BorderStroke(
                width = 1.dp,
                color = accentColor.copy(alpha = if (isDark) 0.36f else 0.26f)
            )
        ) {
            Text(
                text = "In queue",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = accentColor,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
        return
    }

    val trackColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f)
    val bgFill = accentColor.copy(alpha = if (isDark) 0.14f else 0.10f)
    val fraction = item.effectiveFraction

    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(bgFill),
        contentAlignment = Alignment.Center
    ) {
        when (item.status) {
            ActiveDownloadStatus.READY_TO_INSTALL -> {
                CircularProgressIndicator(
                    progress = { 1f },
                    modifier = Modifier.fillMaxSize(),
                    color = readyColor,
                    trackColor = trackColor,
                    strokeWidth = 3.dp,
                    strokeCap = StrokeCap.Round
                )
                Text(
                    text = "100%",
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = readyColor,
                    maxLines = 1
                )
            }
            ActiveDownloadStatus.ERROR -> {
                CircularProgressIndicator(
                    progress = { 1f },
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.error,
                    trackColor = trackColor,
                    strokeWidth = 3.dp,
                    strokeCap = StrokeCap.Round
                )
                Text(
                    text = "!",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
            }
            ActiveDownloadStatus.PAUSED -> {
                CircularProgressIndicator(
                    progress = { fraction ?: 0f },
                    modifier = Modifier.fillMaxSize(),
                    color = accentColor.copy(alpha = 0.72f),
                    trackColor = trackColor,
                    strokeWidth = 3.dp,
                    strokeCap = StrokeCap.Round
                )
                Icon(
                    imageVector = Icons.Rounded.Pause,
                    contentDescription = "Paused",
                    tint = accentColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            else -> {
                if (fraction != null && item.status == ActiveDownloadStatus.DOWNLOADING) {
                    CircularProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxSize(),
                        color = accentColor,
                        trackColor = trackColor,
                        strokeWidth = 3.dp,
                        strokeCap = StrokeCap.Round
                    )
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.fillMaxSize(),
                        color = accentColor,
                        trackColor = trackColor,
                        strokeWidth = 3.dp,
                        strokeCap = StrokeCap.Round
                    )
                }
                val pct = item.percentageInt
                val label = if (pct != null && item.status == ActiveDownloadStatus.DOWNLOADING) "$pct%" else "…"
                Text(
                    text = label,
                    fontSize = if (label.length >= 4) 8.sp else 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Full-page Download Manager opened when tapping the floating pill.
 * Lists all active ROM, Store game, and App Update downloads together.
 * Morphs from the bottom pill into a full page in Liquid Glass mode.
 * Uses top-only progressive blur honoring [progressiveBlurEnabled].
 */
@Composable
fun ActiveDownloadsSheet(
    visible: Boolean,
    items: List<ActiveDownloadItem>,
    onDismiss: () -> Unit,
    onPauseItem: (ActiveDownloadItem) -> Unit,
    onResumeItem: (ActiveDownloadItem) -> Unit,
    onCancelItem: (ActiveDownloadItem) -> Unit,
    onInstallItem: (ActiveDownloadItem) -> Unit,
    progressiveBlurEnabled: Boolean = true
) {
    val liquid = isLiquidGlassStyle()
    val listState = rememberLazyListState()

    BackHandler(enabled = visible, onBack = onDismiss)

    AnimatedVisibility(
        visible = visible,
        enter = if (liquid) {
            scaleIn(
                initialScale = 0.86f,
                transformOrigin = TransformOrigin(0.5f, 0.90f),
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 400f)
            ) + slideInVertically(
                initialOffsetY = { it / 5 },
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f)
            ) + fadeIn(tween(180))
        } else {
            slideInVertically(
                initialOffsetY = { it / 6 },
                animationSpec = tween(220)
            ) + fadeIn(tween(180))
        },
        exit = if (liquid) {
            scaleOut(
                targetScale = 0.88f,
                transformOrigin = TransformOrigin(0.5f, 0.90f),
                animationSpec = tween(170)
            ) + slideOutVertically(
                targetOffsetY = { it / 5 },
                animationSpec = tween(180)
            ) + fadeOut(tween(150))
        } else {
            slideOutVertically(
                targetOffsetY = { it / 6 },
                animationSpec = tween(180)
            ) + fadeOut(tween(140))
        }
    ) {
        val bgColor = MaterialTheme.colorScheme.background
        val activeCount = items.count {
            it.status == ActiveDownloadStatus.DOWNLOADING || it.status == ActiveDownloadStatus.INSTALLING
        }
        val queuedCount = items.count { it.status == ActiveDownloadStatus.QUEUED }
        val readyCount = items.count { it.status == ActiveDownloadStatus.READY_TO_INSTALL }
        val pausedCount = items.count { it.status == ActiveDownloadStatus.PAUSED }
        val summaryParts = buildList {
            if (activeCount > 0) add("$activeCount downloading")
            if (queuedCount > 0) add("$queuedCount queued")
            if (readyCount > 0) add("$readyCount ready to install")
            if (pausedCount > 0) add("$pausedCount paused")
        }
        val summarySubtitle = if (summaryParts.isNotEmpty()) {
            summaryParts.joinToString(" · ")
        } else {
            "${items.size} ${if (items.size == 1) "task" else "tasks"}"
        }

        ProgressiveBlurScrollContainer(
            listState = listState,
            progressiveBlurEnabled = progressiveBlurEnabled,
            bottomBlurEnabled = false,
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            header = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp)
                    ) {
                        Text(
                            text = "Downloads",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.2).sp
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = summarySubtitle,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        ) { topContentPadding ->
            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = topContentPadding)
                        .navigationBarsPadding(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DownloadDone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "No active downloads",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Store games, Symbian system ROMs, and app updates will appear here while downloading.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = topContentPadding + 8.dp,
                        bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    items(items, key = { it.id }) { item ->
                        ActiveDownloadRowCard(
                            item = item,
                            onPause = { onPauseItem(item) },
                            onResume = { onResumeItem(item) },
                            onCancel = { onCancelItem(item) },
                            onInstall = { onInstallItem(item) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveDownloadRowCard(
    item: ActiveDownloadItem,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val kindIcon = when (item.kind) {
        ActiveDownloadKind.SYSTEM_ROM -> systemRomIcon(item)
        ActiveDownloadKind.APP_UPDATE -> Icons.Rounded.SystemUpdate
        ActiveDownloadKind.GAME -> Icons.Rounded.SportsEsports
    }
    val statusColor = when (item.status) {
        ActiveDownloadStatus.READY_TO_INSTALL -> Color(0xFF34D399)
        ActiveDownloadStatus.ERROR -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (isDark) Color.White.copy(alpha = 0.06f)
                else Color.Black.copy(alpha = 0.04f)
            )
            .border(
                width = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                shape = RoundedCornerShape(18.dp)
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(statusColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = kindIcon,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.fileName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val metaText = when (item.status) {
                    ActiveDownloadStatus.READY_TO_INSTALL -> "Ready to install"
                    ActiveDownloadStatus.QUEUED -> item.subtitle.ifBlank { "Queued · Waiting for device ROM…" }
                    ActiveDownloadStatus.ERROR -> item.errorMessage ?: "Download failed"
                    ActiveDownloadStatus.INSTALLING -> item.subtitle.ifBlank { "Installing…" }
                    ActiveDownloadStatus.PAUSED -> {
                        val sizePart = if (item.totalBytes > 0L) {
                            "${formatDownloadSize(item.bytesDownloaded)} / ${formatDownloadSize(item.totalBytes)}"
                        } else {
                            formatDownloadSize(item.bytesDownloaded)
                        }
                        if (sizePart.isNotBlank()) "Paused · $sizePart" else "Paused"
                    }
                    ActiveDownloadStatus.DOWNLOADING -> {
                        val sizePart = if (item.totalBytes > 0L) {
                            "${formatDownloadSize(item.bytesDownloaded)} / ${formatDownloadSize(item.totalBytes)}"
                        } else {
                            formatDownloadSize(item.bytesDownloaded)
                        }
                        if (sizePart.isNotBlank()) sizePart else item.subtitle.ifBlank { "Downloading…" }
                    }
                }
                Text(
                    text = metaText,
                    fontSize = 12.sp,
                    color = if (item.status == ActiveDownloadStatus.READY_TO_INSTALL) {
                        Color(0xFF34D399)
                    } else if (item.status == ActiveDownloadStatus.ERROR) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            when (item.status) {
                ActiveDownloadStatus.READY_TO_INSTALL -> {
                    Button(
                        onClick = onInstall,
                        shape = CircleShape,
                        modifier = Modifier.height(34.dp),
                        border = BorderStroke(0.dp, Color.Transparent)
                    ) {
                        Text("Install", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                ActiveDownloadStatus.QUEUED -> {
                    IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Remove from queue",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                ActiveDownloadStatus.DOWNLOADING -> {
                    if (item.kind == ActiveDownloadKind.APP_UPDATE) {
                        IconButton(onClick = onPause, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Rounded.Pause,
                                contentDescription = "Pause",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (item.kind != ActiveDownloadKind.GAME) {
                        IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Cancel",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                ActiveDownloadStatus.PAUSED -> {
                    IconButton(onClick = onResume, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = "Resume",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Cancel",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                ActiveDownloadStatus.ERROR -> {
                    IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Dismiss",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                ActiveDownloadStatus.INSTALLING -> Unit
            }
        }

        if (item.status == ActiveDownloadStatus.QUEUED ||
            item.status == ActiveDownloadStatus.DOWNLOADING ||
            item.status == ActiveDownloadStatus.PAUSED ||
            item.status == ActiveDownloadStatus.INSTALLING
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val frac = item.effectiveFraction
                if (frac != null &&
                    item.status != ActiveDownloadStatus.INSTALLING &&
                    item.status != ActiveDownloadStatus.QUEUED
                ) {
                    LinearProgressIndicator(
                        progress = { frac },
                        modifier = Modifier
                            .weight(1f)
                            .height(5.dp)
                            .clip(CircleShape)
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .weight(1f)
                            .height(5.dp)
                            .clip(CircleShape)
                    )
                }
                Text(
                    text = if (item.status == ActiveDownloadStatus.QUEUED) {
                        "Queued"
                    } else {
                        item.percentageInt?.let { "$it%" } ?: "…"
                    },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
