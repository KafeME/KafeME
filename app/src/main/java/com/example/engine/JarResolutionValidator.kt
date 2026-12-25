package com.example.engine

import com.example.data.model.ResolutionProfile
import com.example.engine.vm.JvmInterpreter
import com.example.engine.vm.ResolutionProbeRecorder
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.net.URLDecoder
import java.util.zip.ZipFile

sealed class JarValidationResult {
    data class Accepted(
        val title: String,
        val vendor: String,
        val version: String,
        val midletClass: String,
        val resolution: ResolutionProfile,
        val iconEntryPath: String?,
        val detectionSource: String
    ) : JarValidationResult()

    data class Rejected(
        val title: String,
        val detectedResolution: String?,
        val reason: String
    ) : JarValidationResult()
}

/**
 * High-accuracy strict J2ME JAR/JAD parser & resolution validator.
 *
 * Strictly accepts ONLY:
 *  - 240x320 (Portrait)
 *  - 320x240 (Landscape)
 *
 * Prioritizes ACTUAL game resolution over potentially wrong metadata:
 *  1. Headless background VM runtime probe (runs the JAR offscreen on a neutral 480x640 canvas
 *     to inspect its real screen viewport, offscreen buffers, clips, fills, and painted bounds)
 *  2. Deep magic-byte scan of embedded screen images (raw PNG/JPEG/GIF + PNGs inside packed binary assets)
 *  3. Java .class bytecode screen-dimension & (320,240) vs (240,320) pair analysis
 *  4. MANIFEST.MF & filename metadata fallback ONLY when actual game resolution is dynamic/ambiguous
 */
object JarResolutionValidator {

    private val STRICT_DIM_REGEX = Regex("""(?<!\d)(\d{3,4})\s*[xX×*]\s*(\d{3,4})(?!\d)""")
    private val MANIFEST_DIM_REGEX = Regex("""(?<!\d)(\d{3,4})\s*[xX×*,_\s-]\s*(\d{3,4})(?!\d)""")
    private val UNDERSCORE_DIM_REGEX = Regex("""(?<!\d)(\d{3,4})_(\d{3,4})(?!\d)""")

    private val SUPPORTED_RESOLUTIONS = setOf(
        240 to 320,
        320 to 240
    )

    private val UNSUPPORTED_FULLSCREEN_RESOLUTIONS = setOf(
        128 to 160,
        160 to 128,
        132 to 176,
        176 to 208,
        176 to 220,
        220 to 176,
        240 to 400,
        400 to 240,
        240 to 432,
        352 to 416,
        360 to 640,
        640 to 360,
        480 to 800,
        800 to 480
    )

    private val ALL_KNOWN_J2ME_RESOLUTIONS = SUPPORTED_RESOLUTIONS +
        UNSUPPORTED_FULLSCREEN_RESOLUTIONS +
        setOf(128 to 128, 208 to 208, 240 to 240)

    fun validateJarFile(
        file: File,
        originalDisplayName: String,
        preferredResolution: ResolutionProfile? = null
    ): JarValidationResult {
        val decodedName = runCatching {
            URLDecoder.decode(originalDisplayName, "UTF-8")
        }.getOrDefault(originalDisplayName)

        if (decodedName.endsWith(".jad", ignoreCase = true)) {
            return JarValidationResult.Rejected(
                title = decodedName,
                detectedResolution = null,
                reason = "JAD descriptors only contain metadata. Please import the companion .jar archive with 240×320 or 320×240 resolution."
            )
        }

        return try {
            var title = decodedName.substringBeforeLast('.')
            var vendor = "Unknown Studio"
            var version = "1.0"
            var midletClass = "MainMIDlet"
            var iconPath: String? = null
            var manifestPrefersLandscape = false
            var manifestDims: Pair<Int, Int>? = null
            var textDims: Pair<Int, Int>? = null
            var hasClassFiles = false
            var imageScan = ImageScanResult()
            var bytecodeScan = BytecodeScanResult()

            ZipFile(file).use { zip ->
                val manifestEntry = zip.getEntry("META-INF/MANIFEST.MF")
                    ?: zip.entries().asSequence().firstOrNull {
                        it.name.equals("META-INF/MANIFEST.MF", ignoreCase = true)
                    }

                val manifest = if (manifestEntry != null) {
                    parseManifest(zip.getInputStream(manifestEntry))
                } else {
                    emptyMap()
                }

                hasClassFiles = zip.entries().asSequence().any {
                    it.name.endsWith(".class", ignoreCase = true)
                }

                if (manifest.isEmpty() && !hasClassFiles) {
                    return JarValidationResult.Rejected(
                        title = decodedName,
                        detectedResolution = null,
                        reason = "This file is not a valid J2ME MIDlet .jar archive (missing MANIFEST.MF and Java .class bytecode)."
                    )
                }

                val midlet1Parts = manifest["MIDlet-1"]?.split(",")?.map { it.trim() }.orEmpty()
                title = manifest["MIDlet-Name"]
                    ?.takeIf { it.isNotBlank() }
                    ?: midlet1Parts.getOrNull(0)?.takeIf { it.isNotBlank() }
                    ?: decodedName.substringBeforeLast('.')
                vendor = manifest["MIDlet-Vendor"]?.takeIf { it.isNotBlank() } ?: "Unknown Studio"
                version = manifest["MIDlet-Version"]?.takeIf { it.isNotBlank() } ?: "1.0"
                midletClass = midlet1Parts.getOrNull(2)?.takeIf { it.isNotBlank() } ?: "MainMIDlet"
                iconPath = manifest["MIDlet-Icon"]?.trim()?.removePrefix("/")
                    ?: midlet1Parts.getOrNull(1)?.trim()?.removePrefix("/")?.takeIf { it.isNotBlank() }

                manifestPrefersLandscape = manifest.entries.any { (k, v) ->
                    (k.contains("Orientation", ignoreCase = true) || k.contains("Rotation", ignoreCase = true)) &&
                        v.contains("landscape", ignoreCase = true)
                }

                manifestDims = extractDimensionsFromManifest(manifest)
                val textSources = listOfNotNull(
                    decodedName,
                    manifest["MIDlet-Name"],
                    manifest["MIDlet-Description"]
                )
                for (text in textSources) {
                    val d = extractKnownDimensionsFromText(text)
                    if (d != null) {
                        textDims = d
                        break
                    }
                }

                imageScan = scanEmbeddedImages(zip)
                bytecodeScan = scanClassBytecode(zip)
            }

            // =========================================================================
            // Stage 1 (HIGHEST PRIORITY): Live background VM probe for ACTUAL resolution
            // Overrides wrong MANIFEST.MF / filename metadata and rejects unsupported builds.
            // =========================================================================
            if (hasClassFiles) {
                val probeResult = probeJarResolutionRuntime(file, midletClass)
                if (probeResult.detectedSupported != null) {
                    val profile = when {
                        bytecodeScan.requiresPortraitMode -> ResolutionProfile.PORTRAIT_240X320
                        preferredResolution != null && bytecodeScan.has240And320 -> preferredResolution
                        else -> probeResult.detectedSupported
                    }
                    return JarValidationResult.Accepted(
                        title = title,
                        vendor = vendor,
                        version = version,
                        midletClass = midletClass,
                        resolution = profile,
                        iconEntryPath = iconPath,
                        detectionSource = if (preferredResolution != null && profile == preferredResolution) {
                            "Store catalog (${profile.label})"
                        } else {
                            "Live screen check (${profile.label})"
                        }
                    )
                }
                val hasStaticSupportedSignal =
                    imageScan.detectedSupported != null ||
                    bytecodeScan.has240And320 ||
                    (manifestDims != null &&
                        ResolutionProfile.fromDimensions(manifestDims.first, manifestDims.second) != null)
                if (probeResult.detectedUnsupported != null && !hasStaticSupportedSignal) {
                    val (uw, uh) = probeResult.detectedUnsupported
                    return JarValidationResult.Rejected(
                        title = title,
                        detectedResolution = "${uw}×${uh}",
                        reason = "Live screen check detected ${uw}×${uh}. KafeME strictly requires 240×320 (Portrait) or 320×240 (Landscape)."
                    )
                }
            }

            // =========================================================================
            // Stage 2: Deep embedded screen assets (including PNGs inside packed .dat files)
            // Overrides wrong metadata when real full-screen game graphics are present.
            // =========================================================================
            if (imageScan.detectedSupported != null) {
                val profile = when {
                    bytecodeScan.requiresPortraitMode -> ResolutionProfile.PORTRAIT_240X320
                    preferredResolution != null -> preferredResolution
                    else -> imageScan.detectedSupported
                }
                return JarValidationResult.Accepted(
                    title = title,
                    vendor = vendor,
                    version = version,
                    midletClass = midletClass,
                    resolution = profile,
                    iconEntryPath = iconPath,
                    detectionSource = if (preferredResolution != null && profile == preferredResolution) {
                        "Store catalog (${profile.label})"
                    } else {
                        "Embedded screen asset (${profile.label})"
                    }
                )
            }

            val manifestSupportsSupported = manifestDims != null &&
                ResolutionProfile.fromDimensions(manifestDims.first, manifestDims.second) != null

            if (imageScan.detectedUnsupported != null && !bytecodeScan.has240And320 && !manifestSupportsSupported) {
                val (uw, uh) = imageScan.detectedUnsupported
                return JarValidationResult.Rejected(
                    title = title,
                    detectedResolution = "${uw}×${uh}",
                    reason = "Embedded screen graphics are ${uw}×${uh}. KafeME strictly refuses games outside 240×320 (Portrait) and 320×240 (Landscape)."
                )
            }

            // =========================================================================
            // Stage 3: Java .class bytecode dimension & sequential (W,H) pair analysis
            // =========================================================================
            if (bytecodeScan.has240And320) {
                val metadataProfile = (manifestDims ?: textDims)?.let {
                    ResolutionProfile.fromDimensions(it.first, it.second)
                }
                val profile = when {
                    bytecodeScan.requiresPortraitMode ->
                        ResolutionProfile.PORTRAIT_240X320
                    preferredResolution != null ->
                        preferredResolution
                    bytecodeScan.pair320x240Count > bytecodeScan.pair240x320Count ->
                        ResolutionProfile.LANDSCAPE_320X240
                    bytecodeScan.pair240x320Count > bytecodeScan.pair320x240Count ->
                        ResolutionProfile.PORTRAIT_240X320
                    imageScan.landscapeHintCount > imageScan.portraitHintCount ->
                        ResolutionProfile.LANDSCAPE_320X240
                    imageScan.portraitHintCount > imageScan.landscapeHintCount ->
                        ResolutionProfile.PORTRAIT_240X320
                    manifestPrefersLandscape ->
                        ResolutionProfile.LANDSCAPE_320X240
                    metadataProfile != null ->
                        metadataProfile
                    else -> ResolutionProfile.LANDSCAPE_320X240
                }
                return JarValidationResult.Accepted(
                    title = title,
                    vendor = vendor,
                    version = version,
                    midletClass = midletClass,
                    resolution = profile,
                    iconEntryPath = iconPath,
                    detectionSource = when {
                        bytecodeScan.requiresPortraitMode -> "Portrait-only MIDlet (${profile.label})"
                        preferredResolution != null -> "Store catalog (${profile.label})"
                        else -> "Bytecode display metrics (${profile.label})"
                    }
                )
            }

            if (bytecodeScan.unsupportedResolution != null && !manifestSupportsSupported && preferredResolution == null) {
                val (uw, uh) = bytecodeScan.unsupportedResolution
                return JarValidationResult.Rejected(
                    title = title,
                    detectedResolution = "${uw}×${uh}",
                    reason = "Bytecode targets ${uw}×${uh}. KafeME strictly enforces 240×320 (Portrait) or 320×240 (Landscape)."
                )
            }

            // =========================================================================
            // Stage 4: Metadata fallback (MANIFEST.MF / filename) for dynamic games
            // =========================================================================
            if (manifestDims != null) {
                val profile = ResolutionProfile.fromDimensions(manifestDims.first, manifestDims.second)
                return if (profile != null) {
                    val chosen = when {
                        bytecodeScan.requiresPortraitMode -> ResolutionProfile.PORTRAIT_240X320
                        preferredResolution != null -> preferredResolution
                        else -> profile
                    }
                    JarValidationResult.Accepted(
                        title = title,
                        vendor = vendor,
                        version = version,
                        midletClass = midletClass,
                        resolution = chosen,
                        iconEntryPath = iconPath,
                        detectionSource = "MANIFEST.MF (${chosen.label})"
                    )
                } else {
                    JarValidationResult.Rejected(
                        title = title,
                        detectedResolution = "${manifestDims.first}×${manifestDims.second}",
                        reason = "Detected ${manifestDims.first}×${manifestDims.second} in MANIFEST.MF. KafeME strictly requires 240×320 (Portrait) or 320×240 (Landscape)."
                    )
                }
            }

            if (textDims != null) {
                val profile = ResolutionProfile.fromDimensions(textDims.first, textDims.second)
                return if (profile != null) {
                    val chosen = when {
                        bytecodeScan.requiresPortraitMode -> ResolutionProfile.PORTRAIT_240X320
                        preferredResolution != null -> preferredResolution
                        else -> profile
                    }
                    JarValidationResult.Accepted(
                        title = title,
                        vendor = vendor,
                        version = version,
                        midletClass = midletClass,
                        resolution = chosen,
                        iconEntryPath = iconPath,
                        detectionSource = "Archive metadata (${chosen.label})"
                    )
                } else {
                    JarValidationResult.Rejected(
                        title = title,
                        detectedResolution = "${textDims.first}×${textDims.second}",
                        reason = "Archive targets ${textDims.first}×${textDims.second}. Only 240×320 (Portrait) and 320×240 (Landscape) J2ME builds are permitted."
                    )
                }
            }

            // =========================================================================
            // Stage 5: Resolution-independent dynamic MIDP-2.0 Canvas fallback
            // =========================================================================
            if (bytecodeScan.usesDynamicCanvasSize) {
                val profile = when {
                    bytecodeScan.requiresPortraitMode -> ResolutionProfile.PORTRAIT_240X320
                    preferredResolution != null -> preferredResolution
                    imageScan.portraitHintCount > imageScan.landscapeHintCount -> ResolutionProfile.PORTRAIT_240X320
                    else -> ResolutionProfile.LANDSCAPE_320X240
                }
                return JarValidationResult.Accepted(
                    title = title,
                    vendor = vendor,
                    version = version,
                    midletClass = midletClass,
                    resolution = profile,
                    iconEntryPath = iconPath,
                    detectionSource = if (preferredResolution != null && profile == preferredResolution) {
                        "Store catalog (${profile.label})"
                    } else {
                        "Dynamic MIDP-2.0 Canvas (${profile.label})"
                    }
                )
            }

            JarValidationResult.Rejected(
                title = title,
                detectedResolution = "Unverified",
                reason = "Could not verify 240×320 or 320×240 display support in this .jar archive."
            )
        } catch (e: Exception) {
            JarValidationResult.Rejected(
                title = decodedName,
                detectedResolution = null,
                reason = "Could not open .jar archive: ${e.message ?: "corrupted or unsupported archive"}"
            )
        }
    }

    private data class RuntimeProbeResult(
        val detectedSupported: ResolutionProfile? = null,
        val detectedUnsupported: Pair<Int, Int>? = null
    )

    /**
     * Opens and boots the JAR briefly in a silent headless background VM on a neutral 480x640
     * offscreen canvas so the game reveals its real rendering resolution.
     */
    private fun probeJarResolutionRuntime(jarFile: File, midletClass: String): RuntimeProbeResult {
        val probeW = 480
        val probeH = 640
        val recorder = ResolutionProbeRecorder(probeW, probeH)
        val silentSynth = RetroToneSynth().apply { enabled = false }
        val dummyRmsDir = jarFile.parentFile ?: File(".")
        val vm = JvmInterpreter(
            jarFile = jarFile,
            screenWidth = probeW,
            screenHeight = probeH,
            synth = silentSynth,
            rmsRootDir = dummyRmsDir,
            haptics = null,
            probeMode = true,
            probeRecorder = recorder
        )

        val probeThread = Thread(
            null,
            {
                try {
                    vm.loadAndStart(midletClass)
                } catch (_: Throwable) {
                }
            },
            "KafeME-ResProbe",
            1536L * 1024L
        ).apply {
            isDaemon = true
            setUncaughtExceptionHandler { _, _ -> }
        }

        try {
            probeThread.start()
            val startMs = System.currentTimeMillis()
            val maxWaitMs = 1350L
            var nudgedKey = false

            while (System.currentTimeMillis() - startMs < maxWaitMs) {
                val elapsed = System.currentTimeMillis() - startMs
                if (!probeThread.isAlive && vm.isRunning()) {
                    vm.tickHost()
                    // Force a paint cycle if the game waits on repaint
                    if (recorder.paintFrames.get() < 3) {
                        vm.serviceRepaintNow()
                    }
                    // Some games start on a language list before painting their main canvas
                    if (!nudgedKey && elapsed > 400L && recorder.hasStrongSignal().not()) {
                        nudgedKey = true
                        runCatching { vm.dispatchKeyPressed(J2meKeyCode.KEY_NUM5) }
                        runCatching { vm.dispatchKeyReleased(J2meKeyCode.KEY_NUM5) }
                        vm.tickHost()
                    }
                }
                if (elapsed >= 260L && recorder.hasStrongSignal()) {
                    break
                }
                runCatching { Thread.sleep(35L) }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { vm.stopAll() }
            runCatching { probeThread.interrupt() }
            runCatching { probeThread.join(120L) }
        }

        return evaluateProbeVotes(recorder)
    }

    private fun evaluateProbeVotes(recorder: ResolutionProbeRecorder): RuntimeProbeResult {
        val weightedScores = HashMap<Pair<Int, Int>, Int>()

        fun absorb(source: Map<Pair<Int, Int>, Int>, multiplier: Int) {
            for ((dim, count) in source) {
                val (w, h) = dim
                // Normalize near-fullscreen sizes (e.g. 320x220 HUD-trimmed landscape -> 320x240)
                val normalized = when {
                    w == 240 && h == 320 -> 240 to 320
                    w == 320 && h == 240 -> 320 to 240
                    w == 240 && h in 260..319 -> 240 to 320
                    w == 320 && h in 200..239 -> 320 to 240
                    dim in UNSUPPORTED_FULLSCREEN_RESOLUTIONS -> dim
                    else -> ResolutionProbeRecorder.snapNearKnownResolution(w, h)
                }
                if (normalized != null) {
                    val exactBonus = if (normalized == dim) 2 else 1
                    weightedScores[normalized] = (weightedScores[normalized] ?: 0) + (count * multiplier * exactBonus)
                }
            }
        }

        // Priority weights: offscreen double-buffers & painted viewport bounds are the strongest ground truth
        absorb(recorder.offscreenBufferVotes, multiplier = 4)
        absorb(recorder.paintedBoundsVotes, multiplier = 3)
        absorb(recorder.clipOrFillVotes, multiplier = 3)
        absorb(recorder.drawExtentVotes, multiplier = 2)
        absorb(recorder.decodedImageVotes, multiplier = 2)

        if (weightedScores.isEmpty()) return RuntimeProbeResult()

        val score240x320 = weightedScores[240 to 320] ?: 0
        val score320x240 = weightedScores[320 to 240] ?: 0
        val bestSupportedScore = maxOf(score240x320, score320x240)

        val bestUnsupportedEntry = weightedScores.entries
            .filter { it.key in UNSUPPORTED_FULLSCREEN_RESOLUTIONS }
            .maxByOrNull { it.value }
        val bestUnsupportedScore = bestUnsupportedEntry?.value ?: 0

        if (bestSupportedScore >= 6) {
            val profile = if (score320x240 >= score240x320) {
                ResolutionProfile.LANDSCAPE_320X240
            } else {
                ResolutionProfile.PORTRAIT_240X320
            }
            return RuntimeProbeResult(detectedSupported = profile)
        }

        // Only reject on runtime probe when unsupported signal is genuinely strong & clear
        if (bestUnsupportedEntry != null && bestUnsupportedScore >= 12 && bestSupportedScore == 0) {
            return RuntimeProbeResult(detectedUnsupported = bestUnsupportedEntry.key)
        }

        return RuntimeProbeResult()
    }

    fun validateExplicitResolution(title: String, width: Int, height: Int): JarValidationResult {
        val profile = ResolutionProfile.fromDimensions(width, height)
        return if (profile != null) {
            JarValidationResult.Accepted(
                title = title,
                vendor = "Verified MIDP-2.0",
                version = "1.0",
                midletClass = "MainMIDlet",
                resolution = profile,
                iconEntryPath = null,
                detectionSource = "Resolution spec (${width}×${height})"
            )
        } else {
            JarValidationResult.Rejected(
                title = title,
                detectedResolution = "${width}×${height}",
                reason = "${width}×${height} is refused. KafeME strictly enforces 240×320 (Portrait) or 320×240 (Landscape) for pixel-perfect retro rendering."
            )
        }
    }

    private fun parseManifest(stream: InputStream): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        val lines = stream.bufferedReader(Charsets.UTF_8).readLines()
        var currentKey: String? = null
        val currentValue = StringBuilder()

        for (line in lines) {
            if (line.startsWith(" ") && currentKey != null) {
                currentValue.append(line.substring(1))
            } else {
                if (currentKey != null) {
                    map[currentKey] = currentValue.toString().trim()
                }
                val colonIdx = line.indexOf(':')
                if (colonIdx > 0) {
                    currentKey = line.substring(0, colonIdx).trim()
                    currentValue.clear()
                    currentValue.append(line.substring(colonIdx + 1).trim())
                } else {
                    currentKey = null
                    currentValue.clear()
                }
            }
        }
        if (currentKey != null) {
            map[currentKey] = currentValue.toString().trim()
        }
        return map
    }

    private fun extractDimensionsFromManifest(manifest: Map<String, String>): Pair<Int, Int>? {
        val singleTagKeys = listOf(
            "Nokia-MIDlet-Original-Display-Size",
            "Nokia-MIDlet-Target-Display-Size",
            "MIDlet-Screen-Size",
            "MIDlet-Target-Screen-Size",
            "MIDlet-Resolution",
            "Screen-Size",
            "Display-Size",
            "Canvas-Size",
            "SEMC-Screen-Size",
            "Samsung-Screen-Size",
            "KafeME-Resolution"
        )
        val allMatches = mutableListOf<Pair<Int, Int>>()
        for (key in singleTagKeys) {
            val value = manifest.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value
            if (value != null) {
                for (match in MANIFEST_DIM_REGEX.findAll(value)) {
                    val w = match.groupValues[1].toIntOrNull()
                    val h = match.groupValues[2].toIntOrNull()
                    if (w != null && h != null && w in 64..2000 && h in 64..2000) {
                        allMatches.add(w to h)
                    }
                }
            }
        }
        if (allMatches.isNotEmpty()) {
            if ((320 to 240) in allMatches) return 320 to 240
            if ((240 to 320) in allMatches) return 240 to 320
            return allMatches.first()
        }

        val widthKeys = listOf("Screen-Width", "Canvas-Width", "MIDlet-Screen-Width", "LGE-MIDlet-TargetLCD-Width")
        val heightKeys = listOf("Screen-Height", "Canvas-Height", "MIDlet-Screen-Height", "LGE-MIDlet-TargetLCD-Height")
        val width = widthKeys.firstNotNullOfOrNull { k ->
            manifest.entries.firstOrNull { it.key.equals(k, ignoreCase = true) }?.value?.trim()?.toIntOrNull()
        }
        val height = heightKeys.firstNotNullOfOrNull { k ->
            manifest.entries.firstOrNull { it.key.equals(k, ignoreCase = true) }?.value?.trim()?.toIntOrNull()
        }
        if (width != null && height != null) return width to height
        return null
    }

    private fun extractKnownDimensionsFromText(text: String): Pair<Int, Int>? {
        val strictMatches = STRICT_DIM_REGEX.findAll(text).mapNotNull { m ->
            val w = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            val h = m.groupValues[2].toIntOrNull() ?: return@mapNotNull null
            if (w in 64..2000 && h in 64..2000) w to h else null
        }.toList()

        if ((320 to 240) in strictMatches) return 320 to 240
        if ((240 to 320) in strictMatches) return 240 to 320
        strictMatches.firstOrNull { it in ALL_KNOWN_J2ME_RESOLUTIONS }?.let { return it }
        strictMatches.firstOrNull()?.let { return it }

        val underscoreMatches = UNDERSCORE_DIM_REGEX.findAll(text).mapNotNull { m ->
            val w = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            val h = m.groupValues[2].toIntOrNull() ?: return@mapNotNull null
            val pair = w to h
            if (pair in ALL_KNOWN_J2ME_RESOLUTIONS) pair else null
        }.toList()

        if ((320 to 240) in underscoreMatches) return 320 to 240
        if ((240 to 320) in underscoreMatches) return 240 to 320
        return underscoreMatches.firstOrNull()
    }

    private data class ImageScanResult(
        val detectedSupported: ResolutionProfile? = null,
        val detectedUnsupported: Pair<Int, Int>? = null,
        val portraitHintCount: Int = 0,
        val landscapeHintCount: Int = 0
    )

    private fun scanEmbeddedImages(zip: ZipFile): ImageScanResult {
        var exact240x320 = 0
        var exact320x240 = 0
        var near240Portrait = 0
        var near320Landscape = 0
        var portraitHints = 0
        var landscapeHints = 0
        val unsupportedCounts = HashMap<Pair<Int, Int>, Int>()

        fun tally(w: Int, h: Int) {
            when {
                w == 240 && h == 320 -> {
                    exact240x320++
                    portraitHints += 3
                }
                w == 320 && h == 240 -> {
                    exact320x240++
                    landscapeHints += 3
                }
                w == 240 && h in 260..319 -> {
                    near240Portrait++
                    portraitHints++
                }
                w == 320 && h in 200..239 -> {
                    near320Landscape++
                    landscapeHints++
                }
                (w to h) in UNSUPPORTED_FULLSCREEN_RESOLUTIONS -> {
                    unsupportedCounts[w to h] = (unsupportedCounts[w to h] ?: 0) + 1
                }
            }
        }

        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.isDirectory || entry.name.endsWith(".class", ignoreCase = true) || entry.size < 16) continue

            val directDims = runCatching {
                zip.getInputStream(entry).use { stream -> readImageDimensionsFromStream(stream) }
            }.getOrNull()

            if (directDims != null) {
                tally(directDims.first, directDims.second)
                continue
            }

            // Also scan packed binary resource archives (common in Gameloft / EA JARs) for embedded PNG headers
            if (entry.size in 256..(4 * 1024 * 1024)) {
                val bytes = runCatching { zip.getInputStream(entry).use { it.readBytes() } }.getOrNull()
                if (bytes != null) {
                    scanEmbeddedPngsInPack(bytes) { w, h -> tally(w, h) }
                }
            }
        }

        val supported = when {
            exact320x240 > 0 && exact320x240 >= exact240x320 -> ResolutionProfile.LANDSCAPE_320X240
            exact240x320 > 0 -> ResolutionProfile.PORTRAIT_240X320
            near320Landscape > 0 && near320Landscape >= near240Portrait -> ResolutionProfile.LANDSCAPE_320X240
            near240Portrait > 0 -> ResolutionProfile.PORTRAIT_240X320
            else -> null
        }

        val unsupported = if (supported == null) {
            unsupportedCounts.maxByOrNull { it.value }?.key
        } else null

        return ImageScanResult(
            detectedSupported = supported,
            detectedUnsupported = unsupported,
            portraitHintCount = portraitHints,
            landscapeHintCount = landscapeHints
        )
    }

    private fun scanEmbeddedPngsInPack(bytes: ByteArray, onFound: (Int, Int) -> Unit) {
        val limit = bytes.size - 24
        var i = 0
        while (i <= limit) {
            if (bytes[i] == 0x89.toByte() &&
                bytes[i + 1] == 0x50.toByte() &&
                bytes[i + 2] == 0x4E.toByte() &&
                bytes[i + 3] == 0x47.toByte() &&
                bytes[i + 4] == 0x0D.toByte() &&
                bytes[i + 5] == 0x0A.toByte() &&
                bytes[i + 6] == 0x1A.toByte() &&
                bytes[i + 7] == 0x0A.toByte()
            ) {
                val w = ((bytes[i + 16].toInt() and 0xFF) shl 24) or
                    ((bytes[i + 17].toInt() and 0xFF) shl 16) or
                    ((bytes[i + 18].toInt() and 0xFF) shl 8) or
                    (bytes[i + 19].toInt() and 0xFF)
                val h = ((bytes[i + 20].toInt() and 0xFF) shl 24) or
                    ((bytes[i + 21].toInt() and 0xFF) shl 16) or
                    ((bytes[i + 22].toInt() and 0xFF) shl 8) or
                    (bytes[i + 23].toInt() and 0xFF)
                if (w in 16..2048 && h in 16..2048) {
                    onFound(w, h)
                }
                i += 24
            } else {
                i++
            }
        }
    }

    private fun readImageDimensionsFromStream(stream: InputStream): Pair<Int, Int>? {
        val header = ByteArray(24)
        val read = readExact(stream, header, 24)
        if (read < 10) return null

        if (read >= 24 &&
            header[0] == 0x89.toByte() &&
            header[1] == 0x50.toByte() &&
            header[2] == 0x4E.toByte() &&
            header[3] == 0x47.toByte()
        ) {
            val w = ((header[16].toInt() and 0xFF) shl 24) or
                ((header[17].toInt() and 0xFF) shl 16) or
                ((header[18].toInt() and 0xFF) shl 8) or
                (header[19].toInt() and 0xFF)
            val h = ((header[20].toInt() and 0xFF) shl 24) or
                ((header[21].toInt() and 0xFF) shl 16) or
                ((header[22].toInt() and 0xFF) shl 8) or
                (header[23].toInt() and 0xFF)
            if (w in 16..2048 && h in 16..2048) return w to h
            return null
        }

        if (header[0] == 'G'.code.toByte() &&
            header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte()
        ) {
            val w = (header[6].toInt() and 0xFF) or ((header[7].toInt() and 0xFF) shl 8)
            val h = (header[8].toInt() and 0xFF) or ((header[9].toInt() and 0xFF) shl 8)
            if (w in 16..2048 && h in 16..2048) return w to h
            return null
        }

        if (header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte()) {
            val tail = stream.readBytes()
            val all = ByteArray(read + tail.size)
            System.arraycopy(header, 0, all, 0, read)
            System.arraycopy(tail, 0, all, read, tail.size)
            return parseJpegDimensions(all)
        }

        return null
    }

    private fun parseJpegDimensions(bytes: ByteArray): Pair<Int, Int>? {
        var i = 2
        while (i + 8 < bytes.size) {
            if (bytes[i] != 0xFF.toByte()) {
                i++
                continue
            }
            while (i < bytes.size && bytes[i] == 0xFF.toByte()) i++
            if (i >= bytes.size) break
            val marker = bytes[i].toInt() and 0xFF
            i++
            if (marker == 0xD9 || marker == 0xDA) break
            if (i + 1 >= bytes.size) break
            val segLen = ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
            if (marker == 0xC0 || marker == 0xC1 || marker == 0xC2) {
                if (i + 6 < bytes.size) {
                    val h = ((bytes[i + 3].toInt() and 0xFF) shl 8) or (bytes[i + 4].toInt() and 0xFF)
                    val w = ((bytes[i + 5].toInt() and 0xFF) shl 8) or (bytes[i + 6].toInt() and 0xFF)
                    if (w in 16..2048 && h in 16..2048) return w to h
                }
                return null
            }
            if (segLen < 2) break
            i += segLen
        }
        return null
    }

    private fun readExact(stream: InputStream, buffer: ByteArray, length: Int): Int {
        var total = 0
        while (total < length) {
            val n = stream.read(buffer, total, length - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private data class BytecodeScanResult(
        val has240And320: Boolean = false,
        val pair240x320Count: Int = 0,
        val pair320x240Count: Int = 0,
        val unsupportedResolution: Pair<Int, Int>? = null,
        val usesDynamicCanvasSize: Boolean = false,
        val requiresPortraitMode: Boolean = false
    )

    /**
     * Scans .class files for integer screen constants, sequential (240,320) vs (320,240)
     * sipush argument pairs, dynamic Canvas.getWidth()/getHeight() references, and
     * portrait-only screen rotation warnings (e.g. Connect2Media "Please switch to normal mode.").
     */
    private fun scanClassBytecode(zip: ZipFile): BytecodeScanResult {
        var count240 = 0
        var count320 = 0
        var pair240x320 = 0
        var pair320x240 = 0
        var count176 = 0
        var count220 = 0
        var count208 = 0
        var count128 = 0
        var count160 = 0
        var count360 = 0
        var count640 = 0
        var count480 = 0
        var count800 = 0
        var hasGetWidth = false
        var hasGetHeight = false
        var requiresPortraitMode = false

        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.isDirectory || !entry.name.endsWith(".class", ignoreCase = true)) continue
            val bytes = runCatching { zip.getInputStream(entry).readBytes() }.getOrNull() ?: continue
            if (bytes.size < 16) continue

            runCatching {
                val dis = DataInputStream(ByteArrayInputStream(bytes))
                if (dis.readInt() == 0xCAFEBABE.toInt()) {
                    dis.readUnsignedShort()
                    dis.readUnsignedShort()
                    val cpCount = dis.readUnsignedShort()
                    var idx = 1
                    while (idx < cpCount) {
                        when (dis.readUnsignedByte()) {
                            1 -> {
                                val utf = dis.readUTF()
                                when {
                                    utf == "getWidth" -> hasGetWidth = true
                                    utf == "getHeight" -> hasGetHeight = true
                                    utf.contains("switch to normal mode", ignoreCase = true) ->
                                        requiresPortraitMode = true
                                }
                            }
                            3 -> {
                                when (dis.readInt()) {
                                    240 -> count240++
                                    320 -> count320++
                                    176 -> count176++
                                    220 -> count220++
                                    208 -> count208++
                                    128 -> count128++
                                    160 -> count160++
                                    360 -> count360++
                                    640 -> count640++
                                    480 -> count480++
                                    800 -> count800++
                                }
                            }
                            4 -> dis.readFloat()
                            5 -> { dis.readLong(); idx++ }
                            6 -> { dis.readDouble(); idx++ }
                            7, 8, 16 -> dis.readUnsignedShort()
                            9, 10, 11, 12, 18 -> { dis.readUnsignedShort(); dis.readUnsignedShort() }
                            15 -> { dis.readUnsignedByte(); dis.readUnsignedShort() }
                            else -> break
                        }
                        idx++
                    }
                }
            }

            // Scan raw bytecode stream for sipush (0x11) constants & consecutive (W, H) argument pairs
            var i = 0
            val limit = bytes.size - 2
            while (i < limit) {
                if (bytes[i] == 0x11.toByte()) {
                    val v = ((bytes[i + 1].toInt() and 0xFF) shl 8) or (bytes[i + 2].toInt() and 0xFF)
                    when (v) {
                        240 -> {
                            count240++
                            if (i + 5 < bytes.size && bytes[i + 3] == 0x11.toByte()) {
                                val nextV = ((bytes[i + 4].toInt() and 0xFF) shl 8) or (bytes[i + 5].toInt() and 0xFF)
                                if (nextV == 320) pair240x320++
                            }
                        }
                        320 -> {
                            count320++
                            if (i + 5 < bytes.size && bytes[i + 3] == 0x11.toByte()) {
                                val nextV = ((bytes[i + 4].toInt() and 0xFF) shl 8) or (bytes[i + 5].toInt() and 0xFF)
                                if (nextV == 240) pair320x240++
                            }
                        }
                        176 -> count176++
                        220 -> count220++
                        208 -> count208++
                        128 -> count128++
                        160 -> count160++
                        360 -> count360++
                        640 -> count640++
                        480 -> count480++
                        800 -> count800++
                    }
                }
                i++
            }
        }

        val score240x320 = minOf(count240, count320)
        val candidatesUnsupported = listOf(
            (176 to 220) to minOf(count176, count220),
            (176 to 208) to minOf(count176, count208),
            (128 to 160) to minOf(count128, count160),
            (360 to 640) to minOf(count360, count640),
            (480 to 800) to minOf(count480, count800)
        )
        val bestUnsupported = candidatesUnsupported.maxByOrNull { it.second }

        // Multi-resolution JARs (e.g. Silent Hill 3, AC Revelations, Paris Nights) contain constants
        // for 128x160 / 176x220 / 240x320 / 320x240 together. Accept if 240x320 or 320x240 is supported.
        val has240And320 = score240x320 > 0 || pair240x320 > 0 || pair320x240 > 0
        val unsupported = if (!has240And320 && bestUnsupported != null && bestUnsupported.second >= 1) {
            bestUnsupported.first
        } else null

        return BytecodeScanResult(
            has240And320 = has240And320,
            pair240x320Count = pair240x320,
            pair320x240Count = pair320x240,
            unsupportedResolution = unsupported,
            usesDynamicCanvasSize = hasGetWidth && hasGetHeight,
            requiresPortraitMode = requiresPortraitMode
        )
    }
}
