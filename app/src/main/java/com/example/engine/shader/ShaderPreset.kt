package com.example.engine.shader

/**
 * Hardware-accelerated OpenGL ES 2.0/3.0 post-processing shader presets
 * matching J2ME-Loader's shader engine (Pixel Perfect, Bilinear, Sharp Bilinear,
 * CRT Scanlines, Nokia TFT LCD Grid, xBR Pixel Art Upscaler, HQ2x Smooth, Vivid Retro,
 * and Custom GLSL / J2ME-Loader .fsh shader import).
 */
enum class ShaderPreset(
    val label: String,
    val subtitle: String,
    val linearFilter: Boolean,
    val supportsIntensity: Boolean
) {
    PIXEL_PERFECT(
        label = "Pixel Perfect",
        subtitle = "Crisp nearest-neighbor pixels with zero blur",
        linearFilter = false,
        supportsIntensity = false
    ),
    BILINEAR(
        label = "Smooth Bilinear",
        subtitle = "Hardware bilinear interpolation for soft scaling",
        linearFilter = true,
        supportsIntensity = false
    ),
    SHARP_BILINEAR(
        label = "Sharp Bilinear",
        subtitle = "Anti-shimmer sharp texel scaling for non-integer screens",
        linearFilter = true,
        supportsIntensity = true
    ),
    CRT_SCANLINES(
        label = "CRT Scanlines",
        subtitle = "Retro scanlines, aperture grille & subtle phosphor warmth",
        linearFilter = true,
        supportsIntensity = true
    ),
    LCD_TFT_GRID(
        label = "Nokia TFT LCD",
        subtitle = "Classic 2006 mobile TFT sub-pixel RGB grid & contrast",
        linearFilter = false,
        supportsIntensity = true
    ),
    XBR_PIXEL_ART(
        label = "xBR Pixel Upscaler",
        subtitle = "Edge-directed diagonal pixel-art upscaling shader",
        linearFilter = false,
        supportsIntensity = true
    ),
    HQ_SMOOTH(
        label = "HQ2x Smooth",
        subtitle = "Edge-aware sprite smoothing while keeping sharp outlines",
        linearFilter = false,
        supportsIntensity = true
    ),
    RETRO_VIVID(
        label = "Vivid Retro",
        subtitle = "Subtle color vibrance & crisp unsharp enhancement",
        linearFilter = true,
        supportsIntensity = true
    ),
    CUSTOM_GLSL(
        label = "Custom GLSL",
        subtitle = "User-imported J2ME-Loader / PPSSPP .fsh or .glsl shader",
        linearFilter = true,
        supportsIntensity = true
    )
}

/**
 * Built-in GLSL ES 1.00 / 2.00 vertex & fragment shader library plus automatic
 * compatibility adapter for external J2ME-Loader / PPSSPP `.fsh` / `.glsl` shaders.
 */
object J2meShaderLibrary {

    const val DEFAULT_VERTEX_SHADER = """
        attribute vec4 a_position;
        attribute vec2 a_texCoord;
        varying vec2 v_texCoord;
        varying vec2 v_texcoord0;
        void main() {
            gl_Position = a_position;
            v_texCoord = a_texCoord;
            v_texcoord0 = a_texCoord;
        }
    """

    const val PASSTHROUGH_FRAGMENT_SHADER = """
        precision mediump float;
        uniform sampler2D u_texture;
        varying vec2 v_texCoord;
        void main() {
            gl_FragColor = vec4(texture2D(u_texture, v_texCoord).rgb, 1.0);
        }
    """

    private const val SHARP_BILINEAR_FRAGMENT_SHADER = """
        precision mediump float;
        uniform sampler2D u_texture;
        uniform vec2 u_texSize;
        uniform vec2 u_outputSize;
        uniform float u_intensity;
        varying vec2 v_texCoord;

        void main() {
            vec2 texel = v_texCoord * u_texSize;
            vec2 scale = max(floor(u_outputSize / max(u_texSize, vec2(1.0))), vec2(1.0));
            vec2 regionRange = 0.5 - 0.5 / mix(vec2(1.0), scale, clamp(u_intensity, 0.0, 1.0));
            vec2 f = fract(texel);
            vec2 centerDist = f - 0.5;
            vec2 snapped = (centerDist - clamp(centerDist, -regionRange, regionRange)) * (1.0 / max(1.0 - 2.0 * regionRange, 0.0001)) + 0.5;
            vec2 finalUv = (floor(texel) + snapped) / u_texSize;
            gl_FragColor = vec4(texture2D(u_texture, finalUv).rgb, 1.0);
        }
    """

    private const val CRT_SCANLINES_FRAGMENT_SHADER = """
        precision mediump float;
        uniform sampler2D u_texture;
        uniform vec2 u_texSize;
        uniform vec2 u_outputSize;
        uniform float u_intensity;
        varying vec2 v_texCoord;

        void main() {
            float strength = clamp(u_intensity, 0.0, 1.0);
            vec2 uv = v_texCoord;

            // Sharp-snapped base sample for crisp text even with scanlines
            vec2 texel = uv * u_texSize;
            vec2 f = fract(texel);
            vec2 smoothF = smoothstep(0.0, 1.0, f);
            vec2 sampleUv = (floor(texel) + mix(f, smoothF, 0.35)) / u_texSize;
            vec3 col = texture2D(u_texture, sampleUv).rgb;

            // Horizontal CRT scanlines locked to source J2ME scanlines
            float scanPhase = fract(uv.y * u_texSize.y);
            float scanWave = 0.5 + 0.5 * cos((scanPhase - 0.5) * 6.2831853);
            float scanFactor = mix(1.0, 0.62 + 0.38 * scanWave, strength * 0.85);

            // Subtle RGB phosphor aperture grille on output pixels
            float grillePhase = mod(floor(gl_FragCoord.x), 3.0);
            vec3 grille = vec3(1.0);
            if (grillePhase < 0.5) grille = vec3(1.04, 0.96, 0.96);
            else if (grillePhase < 1.5) grille = vec3(0.96, 1.04, 0.96);
            else grille = vec3(0.96, 0.96, 1.04);
            col *= mix(vec3(1.0), grille, strength * 0.45);

            // Gentle bloom lift to compensate for scanline darkening
            col *= scanFactor * mix(1.0, 1.14, strength);

            // Subtle corner vignette
            vec2 centered = uv * 2.0 - 1.0;
            float vig = 1.0 - dot(centered, centered) * 0.08 * strength;
            col *= clamp(vig, 0.78, 1.0);

            gl_FragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
        }
    """

    private const val LCD_TFT_GRID_FRAGMENT_SHADER = """
        precision mediump float;
        uniform sampler2D u_texture;
        uniform vec2 u_texSize;
        uniform float u_intensity;
        varying vec2 v_texCoord;

        void main() {
            float strength = clamp(u_intensity, 0.0, 1.0);
            vec3 base = texture2D(u_texture, v_texCoord).rgb;

            // Source pixel sub-coordinates (0..1 per J2ME TFT pixel)
            vec2 sub = fract(v_texCoord * u_texSize);

            // Crisp dark inter-pixel gap on bottom and right borders
            float hGap = smoothstep(0.0, 0.11, sub.x) * smoothstep(1.0, 0.88, sub.x);
            float vGap = smoothstep(0.0, 0.11, sub.y) * smoothstep(1.0, 0.88, sub.y);
            float gridMask = mix(1.0, 0.74 + 0.26 * (hGap * vGap), strength);

            // Subtle R|G|B vertical TFT stripe tint inside each pixel
            vec3 subMask = vec3(1.0);
            if (sub.x < 0.333) subMask = vec3(1.08, 0.95, 0.95);
            else if (sub.x < 0.666) subMask = vec3(0.95, 1.08, 0.95);
            else subMask = vec3(0.95, 0.95, 1.08);

            vec3 outCol = base * mix(vec3(1.0), subMask, strength * 0.45) * gridMask;
            // Mild TFT backlight brightness compensation
            outCol *= mix(1.0, 1.08, strength);
            gl_FragColor = vec4(clamp(outCol, 0.0, 1.0), 1.0);
        }
    """

    /**
     * Real edge-directed diagonal pixel-art upscaler inspired by xBR / Scale2x-3x.
     * Detects 45-degree sprite silhouettes in the 3x3 neighborhood and interpolates cleanly
     * across diagonal corners without blurring orthogonal pixel art or HUD text.
     */
    private const val XBR_PIXEL_ART_FRAGMENT_SHADER = """
        precision mediump float;
        uniform sampler2D u_texture;
        uniform vec2 u_texSize;
        uniform vec2 u_texelDelta;
        uniform float u_intensity;
        varying vec2 v_texCoord;

        float colorDist(vec3 a, vec3 b) {
            vec3 d = abs(a - b);
            return dot(d, vec3(0.299, 0.587, 0.114)) + max(d.r, max(d.g, d.b)) * 0.35;
        }

        void main() {
            vec2 fp = fract(v_texCoord * u_texSize);
            vec2 centerUv = (floor(v_texCoord * u_texSize) + 0.5) * u_texelDelta;
            vec2 dx = vec2(u_texelDelta.x, 0.0);
            vec2 dy = vec2(0.0, u_texelDelta.y);

            vec3 E = texture2D(u_texture, centerUv).rgb;
            vec3 B = texture2D(u_texture, centerUv - dy).rgb;
            vec3 H = texture2D(u_texture, centerUv + dy).rgb;
            vec3 D = texture2D(u_texture, centerUv - dx).rgb;
            vec3 F = texture2D(u_texture, centerUv + dx).rgb;
            vec3 A = texture2D(u_texture, centerUv - dx - dy).rgb;
            vec3 C = texture2D(u_texture, centerUv + dx - dy).rgb;
            vec3 G = texture2D(u_texture, centerUv - dx + dy).rgb;
            vec3 I = texture2D(u_texture, centerUv + dx + dy).rgb;

            vec3 res = E;
            float thresh = 0.11;

            // Top-left quadrant
            if (fp.x < 0.5 && fp.y < 0.5) {
                float dBD = colorDist(B, D);
                float dEB = colorDist(E, B);
                float dED = colorDist(E, D);
                float dBH = colorDist(B, H);
                float dDF = colorDist(D, F);
                if (dBD < thresh && dBH > thresh && dDF > thresh && (dEB > thresh * 0.5 || dED > thresh * 0.5)) {
                    float diag = (0.5 - fp.x) + (0.5 - fp.y);
                    float w = smoothstep(0.42, 0.62, diag);
                    vec3 cornerCol = (colorDist(B, A) < colorDist(D, A)) ? B : mix(B, D, 0.5);
                    res = mix(E, cornerCol, w);
                }
            }
            // Top-right quadrant
            else if (fp.x >= 0.5 && fp.y < 0.5) {
                float dBF = colorDist(B, F);
                float dEB = colorDist(E, B);
                float dEF = colorDist(E, F);
                float dBH = colorDist(B, H);
                float dDF = colorDist(D, F);
                if (dBF < thresh && dBH > thresh && dDF > thresh && (dEB > thresh * 0.5 || dEF > thresh * 0.5)) {
                    float diag = (fp.x - 0.5) + (0.5 - fp.y);
                    float w = smoothstep(0.42, 0.62, diag);
                    vec3 cornerCol = (colorDist(B, C) < colorDist(F, C)) ? B : mix(B, F, 0.5);
                    res = mix(E, cornerCol, w);
                }
            }
            // Bottom-left quadrant
            else if (fp.x < 0.5 && fp.y >= 0.5) {
                float dHD = colorDist(H, D);
                float dEH = colorDist(E, H);
                float dED = colorDist(E, D);
                float dBH = colorDist(B, H);
                float dDF = colorDist(D, F);
                if (dHD < thresh && dBH > thresh && dDF > thresh && (dEH > thresh * 0.5 || dED > thresh * 0.5)) {
                    float diag = (0.5 - fp.x) + (fp.y - 0.5);
                    float w = smoothstep(0.42, 0.62, diag);
                    vec3 cornerCol = (colorDist(H, G) < colorDist(D, G)) ? H : mix(H, D, 0.5);
                    res = mix(E, cornerCol, w);
                }
            }
            // Bottom-right quadrant
            else {
                float dHF = colorDist(H, F);
                float dEH = colorDist(E, H);
                float dEF = colorDist(E, F);
                float dBH = colorDist(B, H);
                float dDF = colorDist(D, F);
                if (dHF < thresh && dBH > thresh && dDF > thresh && (dEH > thresh * 0.5 || dEF > thresh * 0.5)) {
                    float diag = (fp.x - 0.5) + (fp.y - 0.5);
                    float w = smoothstep(0.42, 0.62, diag);
                    vec3 cornerCol = (colorDist(H, I) < colorDist(F, I)) ? H : mix(H, F, 0.5);
                    res = mix(E, cornerCol, w);
                }
            }

            vec3 finalCol = mix(E, res, clamp(u_intensity, 0.0, 1.0));
            gl_FragColor = vec4(finalCol, 1.0);
        }
    """

    private const val HQ_SMOOTH_FRAGMENT_SHADER = """
        precision mediump float;
        uniform sampler2D u_texture;
        uniform vec2 u_texelDelta;
        uniform float u_intensity;
        varying vec2 v_texCoord;

        void main() {
            vec2 d = u_texelDelta * 0.5;
            vec3 c00 = texture2D(u_texture, v_texCoord + vec2(-d.x, -d.y)).rgb;
            vec3 c20 = texture2D(u_texture, v_texCoord + vec2( d.x, -d.y)).rgb;
            vec3 c02 = texture2D(u_texture, v_texCoord + vec2(-d.x,  d.y)).rgb;
            vec3 c22 = texture2D(u_texture, v_texCoord + vec2( d.x,  d.y)).rgb;
            vec3 c11 = texture2D(u_texture, v_texCoord).rgb;

            vec3 dt = vec3(1.0, 1.0, 1.0);
            float md1 = dot(abs(c00 - c22), dt);
            float md2 = dot(abs(c20 - c02), dt);

            float w1 = dot(abs(c22 - c11), dt) * md2;
            float w2 = dot(abs(c02 - c11), dt) * md1;
            float w3 = dot(abs(c00 - c11), dt) * md2;
            float w4 = dot(abs(c20 - c11), dt) * md1;

            float t1 = w1 + w3;
            float t2 = w2 + w4;
            float ww = max(t1, t2) + 0.001;

            vec3 blended = (w1 * c00 + w2 * c20 + w3 * c22 + w4 * c02 + ww * c11) / (t1 + t2 + ww);
            vec3 finalCol = mix(c11, blended, clamp(u_intensity, 0.0, 1.0));
            gl_FragColor = vec4(finalCol, 1.0);
        }
    """

    private const val RETRO_VIVID_FRAGMENT_SHADER = """
        precision mediump float;
        uniform sampler2D u_texture;
        uniform vec2 u_texelDelta;
        uniform float u_intensity;
        varying vec2 v_texCoord;

        void main() {
            float strength = clamp(u_intensity, 0.0, 1.0);
            vec3 c = texture2D(u_texture, v_texCoord).rgb;
            vec3 n = texture2D(u_texture, v_texCoord + vec2(0.0, -u_texelDelta.y)).rgb;
            vec3 s = texture2D(u_texture, v_texCoord + vec2(0.0,  u_texelDelta.y)).rgb;
            vec3 w = texture2D(u_texture, v_texCoord + vec2(-u_texelDelta.x, 0.0)).rgb;
            vec3 e = texture2D(u_texture, v_texCoord + vec2( u_texelDelta.x, 0.0)).rgb;

            // Gentle unsharp mask for crisp retro edges
            vec3 blur = (n + s + w + e) * 0.25;
            vec3 sharp = clamp(c + (c - blur) * (0.45 * strength), 0.0, 1.0);

            // Balanced retro color vibrance + mild S-curve contrast
            float luma = dot(sharp, vec3(0.299, 0.587, 0.114));
            vec3 vibrant = mix(vec3(luma), sharp, 1.0 + 0.28 * strength);
            vec3 contrasted = mix(vibrant, vibrant * vibrant * (3.0 - 2.0 * vibrant), 0.18 * strength);

            gl_FragColor = vec4(clamp(contrasted, 0.0, 1.0), 1.0);
        }
    """

    fun fragmentSourceFor(preset: ShaderPreset, customSource: String = ""): String = when (preset) {
        ShaderPreset.PIXEL_PERFECT, ShaderPreset.BILINEAR -> PASSTHROUGH_FRAGMENT_SHADER
        ShaderPreset.SHARP_BILINEAR -> SHARP_BILINEAR_FRAGMENT_SHADER
        ShaderPreset.CRT_SCANLINES -> CRT_SCANLINES_FRAGMENT_SHADER
        ShaderPreset.LCD_TFT_GRID -> LCD_TFT_GRID_FRAGMENT_SHADER
        ShaderPreset.XBR_PIXEL_ART -> XBR_PIXEL_ART_FRAGMENT_SHADER
        ShaderPreset.HQ_SMOOTH -> HQ_SMOOTH_FRAGMENT_SHADER
        ShaderPreset.RETRO_VIVID -> RETRO_VIVID_FRAGMENT_SHADER
        ShaderPreset.CUSTOM_GLSL -> adaptExternalFragmentShader(customSource)
    }

    /**
     * Adapts external J2ME-Loader / PPSSPP `.fsh` / `.glsl` fragment shaders so their standard
     * uniforms (`sampler0`, `v_texcoord0`, `u_texelDelta`, `u_pixelDelta`, `u_time`, `u_setting`)
     * bind seamlessly to KafeME's OpenGL ES 2.0 renderer.
     */
    fun adaptExternalFragmentShader(rawSource: String): String {
        val trimmed = rawSource.trim()
        if (trimmed.isEmpty() || !trimmed.contains("main")) {
            return PASSTHROUGH_FRAGMENT_SHADER
        }
        var src = trimmed
            .replace("\r\n", "\n")
            .replace(Regex("(?m)^\\s*#version\\s+\\d+.*$"), "")
            .replace("texture(", "texture2D(")
            .trim()

        // Ensure GLSL ES precision header exists
        if (!src.contains("precision ")) {
            src = "precision mediump float;\n$src"
        }
        return src
    }

    /**
     * Basic static validation for user-imported `.fsh` / `.glsl` shader text before saving.
     */
    fun validateCustomShaderText(rawSource: String): String? {
        val trimmed = rawSource.trim()
        if (trimmed.isEmpty()) return "Shader file is empty."
        if (trimmed.length > 128_000) return "Shader file is too large (max 128 KB)."
        if (!trimmed.contains("void main")) return "Missing GLSL entry point: void main()."
        if (!trimmed.contains("gl_FragColor")) return "Fragment shader must assign gl_FragColor."
        return null
    }
}
