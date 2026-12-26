package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.J2meGame
import com.example.ui.screens.KafeMeBrandMark
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-resolution Compose launch overlay rendered inside the emulator viewport while
 * the J2ME runtime converts, initializes, and pushes the game's first frame.
 * Replaces low-resolution framebuffer text drawing with crisp typography, game artwork,
 * and an authentic Windows 10–style orbiting dots progress ring anchored at the bottom.
 */
@Composable
fun GameLaunchOverlay(
    game: J2meGame,
    statusText: String,
    errorText: String?,
    isLandscape: Boolean,
    modifier: Modifier = Modifier
) {
    val isError = !errorText.isNullOrBlank()
    val iconSize = if (isLandscape) 52.dp else 58.dp
    val iconCorner = if (isLandscape) 14.dp else 16.dp
    val resolvedStatus = statusText.ifBlank { "Preparing game…" }
    val showFirstLaunchHint = !isError && (
        resolvedStatus.contains("optimiz", ignoreCase = true) ||
            resolvedStatus.contains("first launch", ignoreCase = true)
        )

    val gameIcon = remember(game.iconLocalPath) {
        val path = game.iconLocalPath
        if (path.isNullOrBlank()) null
        else runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
    }

    val glowColor = if (isError) Color(0xFFE5484D) else Color(0xFF2B8CF0)
    val secondaryGlowColor = if (isError) Color(0xFF99222B) else Color(0xFF6E56CF)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF05070C))
    ) {
        // Soft ambient radial glow behind the center icon block
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width * 0.5f, size.height * (if (isLandscape) 0.42f else 0.44f))
            val radius = size.minDimension * 0.78f
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to glowColor.copy(alpha = 0.20f),
                        0.45f to secondaryGlowColor.copy(alpha = 0.08f),
                        1.0f to Color.Transparent
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
        }

        // Center artwork, title, and crossfading launch stage message
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(
                    start = 22.dp,
                    end = 22.dp,
                    bottom = if (isLandscape) 34.dp else 44.dp
                )
                .widthIn(max = 260.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (isError) {
                Box(
                    modifier = Modifier
                        .size(iconSize)
                        .clip(CircleShape)
                        .background(Color(0xFFE5484D).copy(alpha = 0.16f))
                        .border(1.dp, Color(0xFFFF7A7A).copy(alpha = 0.34f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = Color(0xFFFF8080),
                        modifier = Modifier.size(if (isLandscape) 26.dp else 30.dp)
                    )
                }
            } else if (gameIcon != null) {
                Box(
                    modifier = Modifier
                        .size(iconSize)
                        .shadow(
                            elevation = 16.dp,
                            shape = RoundedCornerShape(iconCorner),
                            ambientColor = glowColor.copy(alpha = 0.45f),
                            spotColor = glowColor.copy(alpha = 0.45f)
                        )
                        .clip(RoundedCornerShape(iconCorner))
                        .background(Color(0xFF121620))
                        .border(
                            width = 0.75.dp,
                            color = Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(iconCorner)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = gameIcon,
                        contentDescription = game.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                KafeMeBrandMark(
                    size = iconSize,
                    cornerRadius = iconCorner,
                    modifier = Modifier
                        .shadow(
                            elevation = 16.dp,
                            shape = RoundedCornerShape(iconCorner),
                            ambientColor = glowColor.copy(alpha = 0.45f),
                            spotColor = glowColor.copy(alpha = 0.45f)
                        )
                        .border(
                            width = 0.75.dp,
                            color = Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(iconCorner)
                        )
                )
            }

            Spacer(modifier = Modifier.height(if (isLandscape) 12.dp else 16.dp))

            Text(
                text = if (isError) "Couldn't launch game" else game.title,
                color = Color(0xFFF5F7FB),
                fontSize = if (isLandscape) 15.5.sp else 16.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            if (isError) {
                Text(
                    text = errorText.orEmpty(),
                    color = Color(0xFFFFB4B4),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                AnimatedContent(
                    targetState = resolvedStatus to showFirstLaunchHint,
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 3 }) togetherWith
                            (fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 3 })
                    },
                    label = "launch_status_transition"
                ) { (label, showHint) ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = label,
                            color = Color(0xFFC5CEE0),
                            fontSize = if (isLandscape) 12.5.sp else 13.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.1.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (showHint) {
                            Text(
                                text = "First-time setup · only happens once",
                                color = Color(0xFF7B869C),
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Authentic Windows 10–style orbiting dots buffer anchored near the bottom
        if (!isError) {
            Windows10ProgressRing(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (isLandscape) 18.dp else 28.dp),
                size = if (isLandscape) 30.dp else 34.dp,
                dotColor = Color(0xFFF2F6FF)
            )
        }
    }
}

/**
 * Windows 10 `ProgressRing` indeterminate spinner: 5 staggered dots orbiting clockwise
 * over two revolutions with smooth sinusoidal deceleration near the top (bunching) and
 * acceleration through the bottom (fanning apart), plus a clean fade-out rest gap.
 */
@Composable
fun Windows10ProgressRing(
    modifier: Modifier = Modifier,
    size: Dp = 34.dp,
    dotColor: Color = Color.White,
    dotCount: Int = 5,
    cycleDurationMs: Int = 3100
) {
    val transition = rememberInfiniteTransition(label = "win10_progress_ring")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = cycleDurationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "win10_ring_progress"
    )

    Canvas(modifier = modifier.size(size)) {
        val diameter = this.size.minDimension
        val dotRadius = diameter * 0.082f
        val orbitRadius = (diameter / 2f) - dotRadius - 1f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)

        val activeWindow = 0.74f
        val stagger = 0.052f
        val fadeInEnd = 0.055f
        val fadeOutStart = activeWindow - 0.065f
        val modulationStrength = 0.72f

        for (i in 0 until dotCount) {
            var u = progress - (i * stagger)
            if (u < 0f) u += 1f

            if (u > activeWindow) continue

            val alpha = when {
                u < fadeInEnd -> (u / fadeInEnd).coerceIn(0f, 1f)
                u > fadeOutStart -> ((activeWindow - u) / (activeWindow - fadeOutStart)).coerceIn(0f, 1f)
                else -> 1f
            }
            if (alpha <= 0.01f) continue

            val p = (u / activeWindow).coerceIn(0f, 1f)
            // C-infinity monotonic easing: slows at top (-90°, 270°), speeds through bottom (90°)
            val eased = p - (modulationStrength / (4.0 * PI)) * sin(4.0 * PI * p)
            val angleRad = ((-90.0) + 720.0 * eased) * (PI / 180.0)

            val dotCenter = Offset(
                x = center.x + (orbitRadius * cos(angleRad)).toFloat(),
                y = center.y + (orbitRadius * sin(angleRad)).toFloat()
            )

            // Subtle halo for crisp optical softness on matte dark backdrop
            drawCircle(
                color = dotColor.copy(alpha = alpha * 0.16f),
                radius = dotRadius * 1.65f,
                center = dotCenter
            )
            drawCircle(
                color = dotColor.copy(alpha = alpha),
                radius = dotRadius,
                center = dotCenter
            )
        }
    }
}
