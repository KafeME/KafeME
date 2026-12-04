package com.example.ui.components

import android.graphics.Bitmap
import android.opengl.GLSurfaceView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.engine.shader.J2meGlShaderRenderer
import com.example.engine.shader.ShaderPreset
import com.example.viewmodel.GameFramePacket
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.floor

/**
 * Hardware-accelerated OpenGL ES 2.0/3.0 J2ME viewport using [GLSurfaceView] and
 * [J2meGlShaderRenderer] (`RENDERMODE_WHEN_DIRTY` so idle frames consume zero GPU power).
 *
 * Renders the 240×320 / 320×240 framebuffer through the active [ShaderPreset] (Pixel Perfect,
 * Bilinear, Sharp Bilinear, CRT Scanlines, Nokia TFT LCD, xBR Pixel Upscaler, HQ2x Smooth,
 * Vivid Retro, or user-imported Custom GLSL `.fsh` shader).
 */
@Composable
fun J2meGlViewport(
    frameBitmap: Bitmap,
    frameTick: Long,
    srcWidth: Int,
    srcHeight: Int,
    shaderPreset: ShaderPreset,
    shaderIntensity: Float,
    customShaderSource: String,
    integerPixelScaling: Boolean,
    modifier: Modifier = Modifier,
    gameFrameFlow: StateFlow<GameFramePacket?>? = null,
    onShaderError: ((String?) -> Unit)? = null
) {
    val isInspection = LocalInspectionMode.current
    if (isInspection) {
        PreviewFallbackCanvas(
            frameBitmap = frameBitmap,
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            integerPixelScaling = integerPixelScaling,
            modifier = modifier
        )
        return
    }

    val renderer = remember { J2meGlShaderRenderer(onShaderError = onShaderError) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val glViewHolder = remember { arrayOfNulls<GLSurfaceView>(1) }

    // Push incoming game frames directly into OpenGL without triggering Compose recomposition
    LaunchedEffect(gameFrameFlow, renderer) {
        gameFrameFlow?.collect { packet ->
            if (packet != null) {
                renderer.submitFrame(packet.bitmap, packet.tick)
                glViewHolder[0]?.requestRender()
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glViewHolder[0]?.onResume()
                Lifecycle.Event.ON_PAUSE -> glViewHolder[0]?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glViewHolder[0]?.onPause()
            glViewHolder[0] = null
        }
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .testTag("j2me_lcd_canvas")
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                GLSurfaceView(context).apply {
                    setEGLContextClientVersion(2)
                    preserveEGLContextOnPause = true
                    renderer.updateConfig(
                        preset = shaderPreset,
                        intensity = shaderIntensity,
                        customSource = customShaderSource,
                        integerPixelScaling = integerPixelScaling
                    )
                    val latest = gameFrameFlow?.value
                    if (latest != null) {
                        renderer.submitFrame(latest.bitmap, latest.tick)
                    } else {
                        renderer.submitFrame(frameBitmap, frameTick)
                    }
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                    glViewHolder[0] = this
                }
            },
            update = { glView ->
                glViewHolder[0] = glView
                renderer.updateConfig(
                    preset = shaderPreset,
                    intensity = shaderIntensity,
                    customSource = customShaderSource,
                    integerPixelScaling = integerPixelScaling
                )
                if (gameFrameFlow == null) {
                    renderer.submitFrame(frameBitmap, frameTick)
                }
                glView.requestRender()
            }
        )
    }
}

@Composable
private fun PreviewFallbackCanvas(
    frameBitmap: Bitmap,
    srcWidth: Int,
    srcHeight: Int,
    integerPixelScaling: Boolean,
    modifier: Modifier
) {
    val imageBitmap = frameBitmap.asImageBitmap()
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("j2me_lcd_canvas")
    ) {
        val dstW: Int
        val dstH: Int
        if (integerPixelScaling) {
            val intScale = minOf(
                floor(size.width / srcWidth.toFloat()).toInt(),
                floor(size.height / srcHeight.toFloat()).toInt()
            ).coerceAtLeast(1)
            dstW = srcWidth * intScale
            dstH = srcHeight * intScale
        } else {
            val fit = minOf(size.width / srcWidth.toFloat(), size.height / srcHeight.toFloat())
            dstW = (srcWidth * fit).toInt().coerceAtLeast(1)
            dstH = (srcHeight * fit).toInt().coerceAtLeast(1)
        }
        val offX = ((size.width.toInt() - dstW) / 2).coerceAtLeast(0)
        val offY = ((size.height.toInt() - dstH) / 2).coerceAtLeast(0)
        drawImage(
            image = imageBitmap,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(srcWidth, srcHeight),
            dstOffset = IntOffset(offX, offY),
            dstSize = IntSize(dstW, dstH),
            filterQuality = FilterQuality.None
        )
    }
}
