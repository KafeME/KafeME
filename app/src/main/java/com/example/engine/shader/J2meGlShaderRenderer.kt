package com.example.engine.shader

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.floor

/**
 * Hardware-accelerated OpenGL ES 2.0/3.0 framebuffer presenter & shader engine for KafeME.
 *
 * Mirrors J2ME-Loader's GLES shader pipeline:
 * - Zero-reallocation persistent GL_TEXTURE_2D updated via GLUtils.texSubImage2D
 * - Live shader hot-swapping across all built-in presets & user-imported .fsh/.glsl shaders
 * - Full J2ME-Loader / PPSSPP uniform compatibility (u_texture / sampler0, u_texSize,
 *   u_outputSize, u_texelDelta, u_pixelDelta, u_intensity, u_time, u_setting)
 * - Automatic pass-through fallback if a custom GLSL shader fails compilation
 */
class J2meGlShaderRenderer(
    private val onShaderError: ((String?) -> Unit)? = null
) : GLSurfaceView.Renderer {

    private val lock = Any()

    private var pendingBitmap: Bitmap? = null
    private var pendingRevision: Long = -1L
    private var uploadedRevision: Long = -2L
    private var uploadedTexW: Int = 0
    private var uploadedTexH: Int = 0

    private var activePreset: ShaderPreset = ShaderPreset.PIXEL_PERFECT
    private var activeIntensity: Float = 0.75f
    private var activeCustomSource: String = ""
    private var integerScaling: Boolean = false
    private var shaderDirty: Boolean = true

    private var surfaceW: Int = 1
    private var surfaceH: Int = 1
    private var startTimeNs: Long = System.nanoTime()

    private var programId: Int = 0
    private var textureId: Int = 0

    // Cached attribute & uniform locations
    private var attrPos: Int = -1
    private var attrTex: Int = -1
    private var uniTexture: Int = -1
    private var uniSampler0: Int = -1
    private var uniTexSize: Int = -1
    private var uniOutputSize: Int = -1
    private var uniTexelDelta: Int = -1
    private var uniPixelDelta: Int = -1
    private var uniIntensity: Int = -1
    private var uniTime: Int = -1
    private var uniSetting: Int = -1

    // Full-screen triangle-strip quad (NDC x, y + UV u, v)
    private val quadBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(16 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(
                floatArrayOf(
                    -1f, -1f, 0f, 1f,
                     1f, -1f, 1f, 1f,
                    -1f,  1f, 0f, 0f,
                     1f,  1f, 1f, 0f
                )
            )
            position(0)
        }

    fun updateConfig(
        preset: ShaderPreset,
        intensity: Float,
        customSource: String,
        integerPixelScaling: Boolean
    ) {
        synchronized(lock) {
            val shaderChanged = preset != activePreset ||
                (preset == ShaderPreset.CUSTOM_GLSL && customSource != activeCustomSource)
            activePreset = preset
            activeIntensity = intensity.coerceIn(0f, 1f)
            activeCustomSource = customSource
            integerScaling = integerPixelScaling
            if (shaderChanged) {
                shaderDirty = true
            }
        }
    }

    fun submitFrame(bitmap: Bitmap, revision: Long) {
        synchronized(lock) {
            pendingBitmap = bitmap
            pendingRevision = revision
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glClearColor(0f, 0f, 0f, 1f)

        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        textureId = texIds[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        uploadedTexW = 0
        uploadedTexH = 0
        uploadedRevision = -2L
        startTimeNs = System.nanoTime()

        synchronized(lock) {
            shaderDirty = true
        }
        rebuildShaderIfNeeded()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfaceW = width.coerceAtLeast(1)
        surfaceH = height.coerceAtLeast(1)
    }

    override fun onDrawFrame(gl: GL10?) {
        rebuildShaderIfNeeded()

        val bmp: Bitmap?
        val rev: Long
        val preset: ShaderPreset
        val intensity: Float
        val useIntScale: Boolean
        synchronized(lock) {
            bmp = pendingBitmap
            rev = pendingRevision
            preset = activePreset
            intensity = activeIntensity
            useIntScale = integerScaling
        }

        GLES20.glViewport(0, 0, surfaceW, surfaceH)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        if (bmp == null || bmp.isRecycled || programId == 0 || textureId == 0) {
            return
        }

        val srcW = bmp.width.coerceAtLeast(1)
        val srcH = bmp.height.coerceAtLeast(1)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)

        val filter = if (preset.linearFilter) GLES20.GL_LINEAR else GLES20.GL_NEAREST
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, filter)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, filter)

        if (rev != uploadedRevision || srcW != uploadedTexW || srcH != uploadedTexH) {
            synchronized(bmp) {
                if (!bmp.isRecycled) {
                    GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 4)
                    if (srcW != uploadedTexW || srcH != uploadedTexH) {
                        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
                        uploadedTexW = srcW
                        uploadedTexH = srcH
                    } else {
                        GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bmp)
                    }
                    uploadedRevision = rev
                }
            }
        }

        // Compute centered aspect-preserving viewport (matching integerPixelScaling setting)
        val dstW: Int
        val dstH: Int
        if (useIntScale) {
            val intScale = minOf(
                floor(surfaceW.toFloat() / srcW.toFloat()).toInt(),
                floor(surfaceH.toFloat() / srcH.toFloat()).toInt()
            )
            if (intScale >= 1) {
                dstW = srcW * intScale
                dstH = srcH * intScale
            } else {
                val fit = minOf(surfaceW.toFloat() / srcW.toFloat(), surfaceH.toFloat() / srcH.toFloat())
                dstW = (srcW * fit).toInt().coerceAtLeast(1)
                dstH = (srcH * fit).toInt().coerceAtLeast(1)
            }
        } else {
            val fit = minOf(surfaceW.toFloat() / srcW.toFloat(), surfaceH.toFloat() / srcH.toFloat())
            dstW = (srcW * fit).toInt().coerceAtLeast(1)
            dstH = (srcH * fit).toInt().coerceAtLeast(1)
        }
        val offX = ((surfaceW - dstW) / 2).coerceAtLeast(0)
        val offY = ((surfaceH - dstH) / 2).coerceAtLeast(0)
        GLES20.glViewport(offX, offY, dstW, dstH)

        GLES20.glUseProgram(programId)

        if (uniTexture >= 0) GLES20.glUniform1i(uniTexture, 0)
        if (uniSampler0 >= 0) GLES20.glUniform1i(uniSampler0, 0)
        if (uniTexSize >= 0) GLES20.glUniform2f(uniTexSize, srcW.toFloat(), srcH.toFloat())
        if (uniOutputSize >= 0) GLES20.glUniform2f(uniOutputSize, dstW.toFloat(), dstH.toFloat())
        if (uniTexelDelta >= 0) GLES20.glUniform2f(uniTexelDelta, 1f / srcW.toFloat(), 1f / srcH.toFloat())
        if (uniPixelDelta >= 0) GLES20.glUniform2f(uniPixelDelta, 1f / dstW.toFloat(), 1f / dstH.toFloat())
        if (uniIntensity >= 0) GLES20.glUniform1f(uniIntensity, intensity)
        if (uniTime >= 0) {
            val secs = ((System.nanoTime() - startTimeNs) / 1_000_000_000.0).toFloat()
            GLES20.glUniform1f(uniTime, secs)
        }
        if (uniSetting >= 0) {
            GLES20.glUniform4f(uniSetting, intensity, 0f, 0f, 0f)
        }

        if (attrPos >= 0) {
            quadBuffer.position(0)
            GLES20.glEnableVertexAttribArray(attrPos)
            GLES20.glVertexAttribPointer(attrPos, 2, GLES20.GL_FLOAT, false, 16, quadBuffer)
        }
        if (attrTex >= 0) {
            quadBuffer.position(2)
            GLES20.glEnableVertexAttribArray(attrTex)
            GLES20.glVertexAttribPointer(attrTex, 2, GLES20.GL_FLOAT, false, 16, quadBuffer)
        }

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        if (attrPos >= 0) GLES20.glDisableVertexAttribArray(attrPos)
        if (attrTex >= 0) GLES20.glDisableVertexAttribArray(attrTex)
    }

    private fun rebuildShaderIfNeeded() {
        val preset: ShaderPreset
        val customSrc: String
        synchronized(lock) {
            if (!shaderDirty) return
            shaderDirty = false
            preset = activePreset
            customSrc = activeCustomSource
        }

        if (programId != 0) {
            GLES20.glDeleteProgram(programId)
            programId = 0
        }

        val fragSource = J2meShaderLibrary.fragmentSourceFor(preset, customSrc)
        val (compiled, errorLog) = compileAndLink(J2meShaderLibrary.DEFAULT_VERTEX_SHADER, fragSource)
        if (compiled != 0) {
            programId = compiled
            onShaderError?.invoke(null)
        } else {
            // Guaranteed safe fallback so an invalid custom shader never causes a black screen
            val (fallback, _) = compileAndLink(
                J2meShaderLibrary.DEFAULT_VERTEX_SHADER,
                J2meShaderLibrary.PASSTHROUGH_FRAGMENT_SHADER
            )
            programId = fallback
            onShaderError?.invoke(errorLog ?: "Shader compilation failed; using pass-through.")
        }

        if (programId != 0) {
            attrPos = GLES20.glGetAttribLocation(programId, "a_position")
            attrTex = GLES20.glGetAttribLocation(programId, "a_texCoord")
            uniTexture = GLES20.glGetUniformLocation(programId, "u_texture")
            uniSampler0 = GLES20.glGetUniformLocation(programId, "sampler0")
            uniTexSize = GLES20.glGetUniformLocation(programId, "u_texSize")
            uniOutputSize = GLES20.glGetUniformLocation(programId, "u_outputSize")
            uniTexelDelta = GLES20.glGetUniformLocation(programId, "u_texelDelta")
            uniPixelDelta = GLES20.glGetUniformLocation(programId, "u_pixelDelta")
            uniIntensity = GLES20.glGetUniformLocation(programId, "u_intensity")
            uniTime = GLES20.glGetUniformLocation(programId, "u_time")
            uniSetting = GLES20.glGetUniformLocation(programId, "u_setting")
        }
    }

    private fun compileAndLink(vertexSrc: String, fragmentSrc: String): Pair<Int, String?> {
        val vs = compileStage(GLES20.GL_VERTEX_SHADER, vertexSrc)
        if (vs.first == 0) return 0 to vs.second
        val fs = compileStage(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        if (fs.first == 0) {
            GLES20.glDeleteShader(vs.first)
            return 0 to fs.second
        }
        val prog = GLES20.glCreateProgram()
        if (prog == 0) {
            GLES20.glDeleteShader(vs.first)
            GLES20.glDeleteShader(fs.first)
            return 0 to "glCreateProgram failed"
        }
        GLES20.glAttachShader(prog, vs.first)
        GLES20.glAttachShader(prog, fs.first)
        GLES20.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vs.first)
        GLES20.glDeleteShader(fs.first)
        if (linkStatus[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(prog)
            GLES20.glDeleteProgram(prog)
            return 0 to log
        }
        return prog to null
    }

    private fun compileStage(type: Int, source: String): Pair<Int, String?> {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) return 0 to "glCreateShader failed"
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            return 0 to log
        }
        return shader to null
    }
}
