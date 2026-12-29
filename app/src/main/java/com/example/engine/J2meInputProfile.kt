package com.example.engine

import com.example.engine.vm.CpEntry
import com.example.engine.vm.ParsedClassFile
import com.example.engine.vm.ParsedMethod
import java.util.Locale

enum class HandsetInputVendor(val displayName: String) {
    NOKIA("Nokia"),
    MOTOROLA("Motorola"),
    SIEMENS("Siemens")
}

/**
 * Auto-detected J2ME handset input profile (Nokia, Motorola, or Siemens).
 * Synchronizes KafeME's virtual gamepad controls, Canvas.getGameAction(),
 * Canvas.getKeyCode(), Canvas.getKeyName(), and System.getProperty("microedition.platform")
 * to match the exact key codes accepted by the running JAR.
 */
data class DetectedInputProfile(
    val vendor: HandsetInputVendor,
    val variantLabel: String,
    val softLeftKey: Int,
    val softRightKey: Int,
    val upKey: Int,
    val downKey: Int,
    val leftKey: Int,
    val rightKey: Int,
    val fireKey: Int,
    val preferDpadForCardinals: Boolean,
    val preferFireKeyForNum5: Boolean,
    val platformProperty: String,
    val detectionReason: String,
    val requiresImmediateMode: Boolean = false
) {
    val shortBadge: String
        get() = vendor.displayName

    val detailSummary: String
        get() {
            val dirMode = if (preferDpadForCardinals) {
                "D-pad $upKey/$downKey/$leftKey/$rightKey"
            } else {
                "Keypad 2/8/4/6"
            }
            return "L:$softLeftKey  R:$softRightKey • $dirMode"
        }

    /**
     * Translates a canonical KafeME VirtualGamepad key code into the exact key code
     * expected by the detected handset profile (Nokia, Motorola, or Siemens).
     */
    fun translateControlKey(canonicalKeyCode: Int): Int = when (canonicalKeyCode) {
        J2meKeyCode.KEY_SOFT_LEFT -> softLeftKey
        J2meKeyCode.KEY_SOFT_RIGHT -> softRightKey
        J2meKeyCode.KEY_UP -> upKey
        J2meKeyCode.KEY_DOWN -> downKey
        J2meKeyCode.KEY_LEFT -> leftKey
        J2meKeyCode.KEY_RIGHT -> rightKey
        J2meKeyCode.KEY_FIRE -> fireKey
        J2meKeyCode.KEY_NUM2 -> if (preferDpadForCardinals) upKey else J2meKeyCode.KEY_NUM2
        J2meKeyCode.KEY_NUM8 -> if (preferDpadForCardinals) downKey else J2meKeyCode.KEY_NUM8
        J2meKeyCode.KEY_NUM4 -> if (preferDpadForCardinals) leftKey else J2meKeyCode.KEY_NUM4
        J2meKeyCode.KEY_NUM6 -> if (preferDpadForCardinals) rightKey else J2meKeyCode.KEY_NUM6
        J2meKeyCode.KEY_NUM5 -> if (preferFireKeyForNum5) fireKey else J2meKeyCode.KEY_NUM5
        else -> canonicalKeyCode
    }

    /**
     * Implements javax.microedition.lcdui.Canvas.getGameAction(int keyCode)
     * strictly synchronized with the detected vendor's key layout.
     */
    fun toGameAction(deviceKeyCode: Int): Int = when (deviceKeyCode) {
        upKey, J2meKeyCode.KEY_NUM2 -> J2meKeyCode.ACTION_UP
        downKey, J2meKeyCode.KEY_NUM8 -> J2meKeyCode.ACTION_DOWN
        leftKey, J2meKeyCode.KEY_NUM4 -> J2meKeyCode.ACTION_LEFT
        rightKey, J2meKeyCode.KEY_NUM6 -> J2meKeyCode.ACTION_RIGHT
        fireKey, J2meKeyCode.KEY_NUM5 -> J2meKeyCode.ACTION_FIRE
        J2meKeyCode.KEY_NUM1 -> J2meKeyCode.ACTION_GAME_A
        J2meKeyCode.KEY_NUM3 -> J2meKeyCode.ACTION_GAME_B
        J2meKeyCode.KEY_NUM7 -> J2meKeyCode.ACTION_GAME_C
        J2meKeyCode.KEY_NUM9 -> J2meKeyCode.ACTION_GAME_D
        else -> 0
    }

    /**
     * Implements javax.microedition.lcdui.Canvas.getKeyCode(int gameAction)
     * strictly synchronized with the detected vendor's key layout.
     */
    fun keyCodeForGameAction(action: Int): Int = when (action) {
        J2meKeyCode.ACTION_UP -> if (preferDpadForCardinals) upKey else J2meKeyCode.KEY_NUM2
        J2meKeyCode.ACTION_DOWN -> if (preferDpadForCardinals) downKey else J2meKeyCode.KEY_NUM8
        J2meKeyCode.ACTION_LEFT -> if (preferDpadForCardinals) leftKey else J2meKeyCode.KEY_NUM4
        J2meKeyCode.ACTION_RIGHT -> if (preferDpadForCardinals) rightKey else J2meKeyCode.KEY_NUM6
        J2meKeyCode.ACTION_FIRE -> if (preferFireKeyForNum5) fireKey else J2meKeyCode.KEY_NUM5
        J2meKeyCode.ACTION_GAME_A -> J2meKeyCode.KEY_NUM1
        J2meKeyCode.ACTION_GAME_B -> J2meKeyCode.KEY_NUM3
        J2meKeyCode.ACTION_GAME_C -> J2meKeyCode.KEY_NUM7
        J2meKeyCode.ACTION_GAME_D -> J2meKeyCode.KEY_NUM9
        else -> 0
    }

    /**
     * Implements javax.microedition.lcdui.Canvas.getKeyName(int keyCode).
     * Returns standard MIDP key names ("SOFT1", "SOFT2", "UP", etc.) only for this vendor's
     * key codes so multi-vendor games probing getKeyName() lock onto the exact same profile.
     */
    fun keyNameFor(deviceKeyCode: Int): String = when (deviceKeyCode) {
        softLeftKey -> "SOFT1"
        softRightKey -> "SOFT2"
        upKey -> "UP"
        downKey -> "DOWN"
        leftKey -> "LEFT"
        rightKey -> "RIGHT"
        fireKey -> "SELECT"
        J2meKeyCode.KEY_NUM0 -> "0"
        J2meKeyCode.KEY_NUM1 -> "1"
        J2meKeyCode.KEY_NUM2 -> "2"
        J2meKeyCode.KEY_NUM3 -> "3"
        J2meKeyCode.KEY_NUM4 -> "4"
        J2meKeyCode.KEY_NUM5 -> "5"
        J2meKeyCode.KEY_NUM6 -> "6"
        J2meKeyCode.KEY_NUM7 -> "7"
        J2meKeyCode.KEY_NUM8 -> "8"
        J2meKeyCode.KEY_NUM9 -> "9"
        J2meKeyCode.KEY_STAR -> "*"
        J2meKeyCode.KEY_POUND -> "#"
        else -> ""
    }

    companion object {
        val NOKIA_DEFAULT = DetectedInputProfile(
            vendor = HandsetInputVendor.NOKIA,
            variantLabel = "Nokia",
            softLeftKey = -6,
            softRightKey = -7,
            upKey = -1,
            downKey = -2,
            leftKey = -3,
            rightKey = -4,
            fireKey = -5,
            preferDpadForCardinals = false,
            preferFireKeyForNum5 = false,
            platformProperty = "NokiaN95/10.0.018",
            detectionReason = "Standard MIDP / Nokia layout"
        )

        val MOTOROLA_CLASSIC = DetectedInputProfile(
            vendor = HandsetInputVendor.MOTOROLA,
            variantLabel = "Motorola (Classic)",
            softLeftKey = -21,
            softRightKey = -22,
            upKey = -1,
            downKey = -6,
            leftKey = -2,
            rightKey = -5,
            fireKey = -20,
            preferDpadForCardinals = true,
            preferFireKeyForNum5 = false,
            platformProperty = "MotorolaV3/MIDP-2.0",
            detectionReason = "Motorola P2K key map"
        )

        val MOTOROLA_STANDARD = DetectedInputProfile(
            vendor = HandsetInputVendor.MOTOROLA,
            variantLabel = "Motorola",
            softLeftKey = -21,
            softRightKey = -22,
            upKey = -1,
            downKey = -2,
            leftKey = -3,
            rightKey = -4,
            fireKey = -20,
            preferDpadForCardinals = true,
            preferFireKeyForNum5 = false,
            platformProperty = "MotorolaV3x/MIDP-2.0",
            detectionReason = "Motorola MIDP key map"
        )

        val SIEMENS_DEFAULT = DetectedInputProfile(
            vendor = HandsetInputVendor.SIEMENS,
            variantLabel = "Siemens",
            softLeftKey = -1,
            softRightKey = -4,
            upKey = -59,
            downKey = -60,
            leftKey = -61,
            rightKey = -62,
            fireKey = -26,
            preferDpadForCardinals = true,
            preferFireKeyForNum5 = false,
            platformProperty = "SiemensS65/MIDP-2.0",
            detectionReason = "Siemens SMTK key map"
        )
    }
}

/**
 * Pure-Kotlin static bytecode & manifest analyzer that automatically identifies whether a
 * J2ME JAR expects Nokia, Motorola, or Siemens control input (including exact softkeys,
 * D-pad vs numpad preference, and Motorola Classic vs Standard D-pad variant).
 */
object J2meInputDetector {

    private val SIEMENS_META_REGEX = Regex(
        """(?i)(^|[^a-z0-9])(siemens|benq|cx65|c65|m65|s65|sl65|c75|cx70|m75|me75|s75|el71|ef81)([^a-z0-9]|$)"""
    )
    private val MOTOROLA_META_REGEX = Regex(
        """(?i)(^|[^a-z0-9])(motorola|moto|razr|rokr|e398|v3xx|v3x|v3i|v3|v600|v500|v300|k1|l7|e1|e2|z6|a1200)([^a-z0-9]|$)"""
    )
    private val NOKIA_META_REGEX = Regex(
        """(?i)(^|[^a-z0-9])(nokia|s40|s60|n70|n73|n95|n80|n82|6230|6300|5310|5800|sony\s*ericsson|k750|k800|w810)([^a-z0-9]|$)"""
    )

    fun detect(
        classes: Map<String, ParsedClassFile>,
        manifest: Map<String, String>,
        jarFileName: String
    ): DetectedInputProfile {
        if (classes.isEmpty()) return DetectedInputProfile.NOKIA_DEFAULT

        var nokiaScore = 0
        var motorolaScore = 0
        var siemensScore = 0
        val reasons = mutableListOf<String>()

        // 1. Direct vendor API & superclass references (strongest structural indicator)
        var hasSiemensApi = false
        var hasMotorolaApi = false
        var extendsNokiaFullCanvas = false
        var hasNokiaUiRef = false
        var usesGameAction = false

        val canvasClasses = HashSet<String>()
        for (cls in classes.values) {
            if (isCanvasHierarchy(cls.thisClassName, classes)) {
                canvasClasses.add(cls.thisClassName)
            }
            if (cls.superClassName == "com/nokia/mid/ui/FullCanvas") {
                extendsNokiaFullCanvas = true
            }
            for (ref in cls.resolvedClassNames) {
                if (ref == null) continue
                when {
                    ref.startsWith("com/siemens/mp/") -> hasSiemensApi = true
                    ref.startsWith("com/motorola/") -> hasMotorolaApi = true
                    ref.startsWith("com/nokia/mid/ui/") || ref.startsWith("com/nokia/mid/sound/") -> hasNokiaUiRef = true
                }
            }
            for (member in cls.resolvedMembers) {
                if (member != null && member.name == "getGameAction") {
                    usesGameAction = true
                }
            }
        }

        if (hasSiemensApi) {
            siemensScore += 95
            reasons.add("com.siemens.mp API")
        }
        if (hasMotorolaApi) {
            motorolaScore += 95
            reasons.add("com.motorola API")
        }
        if (extendsNokiaFullCanvas) {
            nokiaScore += 55
            reasons.add("Nokia FullCanvas")
        } else if (hasNokiaUiRef) {
            nokiaScore += 20
        }

        // 2. Collect Tier 1 (keyPressed / keyReleased / keyRepeated + 1-hop callees + Canvas key methods)
        //    and Tier 2 (all methods / <clinit> tables) integer constants from JVM bytecode.
        val tier1Methods = LinkedHashSet<Pair<ParsedClassFile, ParsedMethod>>()
        val directCalleeTargets = HashSet<Pair<String, String>>() // (owner, name+desc)

        for (cls in classes.values) {
            val isCanvas = cls.thisClassName in canvasClasses
            for (m in cls.methods) {
                val isKeyCallback = m.name == "keyPressed" || m.name == "keyReleased" || m.name == "keyRepeated"
                if (isKeyCallback) {
                    tier1Methods.add(cls to m)
                    collectDirectCallees(cls, m, directCalleeTargets)
                } else if (isCanvas && (m.name == "<init>" || m.name == "<clinit>" || m.descriptor.startsWith("(I)"))) {
                    tier1Methods.add(cls to m)
                }
            }
        }
        // Include 1-hop helper methods invoked directly by keyPressed / keyReleased / keyRepeated
        for ((owner, sig) in directCalleeTargets) {
            val targetCls = classes[owner] ?: continue
            val m = targetCls.methods.firstOrNull { "${it.name}${it.descriptor}" == sig } ?: continue
            tier1Methods.add(targetCls to m)
        }

        val tier1Consts = HashSet<Int>()
        val tier1SwitchConsts = HashSet<Int>()
        var tier1CallsGameAction = false

        for ((cls, method) in tier1Methods) {
            val scan = scanMethodBytecode(cls, method)
            val isInitMethod = method.name == "<init>" || method.name == "<clinit>"
            tier1Consts.addAll(if (isInitMethod) scan.nonArrayInts else scan.allInts)
            tier1SwitchConsts.addAll(scan.switchInts)
            if (scan.callsGameAction) tier1CallsGameAction = true
        }

        // Scan Tier 2 methods for co-occurring vendor key tables (e.g. static int[] in separate Keys class)
        var tier2SiemensTable = false
        var tier2MotorolaTable = false
        var tier2NokiaTable = false
        var tier2MotoPosSoftkeys = false
        var tier2HasNumpadTable = false
        var tier2HasNum5 = false

        for (cls in classes.values) {
            for (method in cls.methods) {
                if ((cls to method) in tier1Methods) continue
                val scan = scanMethodBytecode(cls, method)
                val ints = scan.allInts
                if (ints.size < 4) continue

                val isCompactKeyHelper = ints.size <= 48 &&
                    (method.name == "<clinit>" || method.descriptor.startsWith("(I)"))
                val siemensDpadCount = countPresent(ints, -59, -60, -61, -62)
                val siemensSwitchCount = countPresent(scan.switchInts, -59, -60, -61, -62)
                val hasSiemensContext = siemensSwitchCount >= 2 ||
                    scan.callsGameAction || scan.callsKeyName || isCompactKeyHelper
                if (hasSiemensContext && -6 !in ints && -7 !in ints &&
                    (siemensDpadCount >= 3 || (siemensDpadCount >= 2 && -1 in ints && -4 in ints))
                ) {
                    tier2SiemensTable = true
                }
                val numpadCount = countPresent(ints, 48, 49, 50, 51, 52, 53, 54, 55, 56, 57)
                val hasNumpadContext = numpadCount >= 3 ||
                    scan.callsGameAction || scan.callsKeyName || scan.switchInts.isNotEmpty()
                if (numpadCount >= 5 && countPresent(ints, 50, 52, 54, 56) >= 4) {
                    tier2HasNumpadTable = true
                    if (53 in ints) tier2HasNum5 = true
                }
                if (hasNumpadContext) {
                    val motoSwitchContext = -21 in scan.switchInts && -22 in scan.switchInts
                    val hasMotoContext = motoSwitchContext ||
                        scan.callsGameAction || scan.callsKeyName || isCompactKeyHelper
                    if (hasMotoContext && -21 in ints && -22 in ints && -7 !in ints) {
                        tier2MotorolaTable = true
                    }
                    if (-6 in ints && -7 in ints && -21 !in ints && -22 !in ints) {
                        tier2NokiaTable = true
                    }
                }
                if (21 in scan.switchInts && 22 in scan.switchInts && -6 !in ints && -7 !in ints && -21 !in ints) {
                    tier2MotoPosSoftkeys = true
                }
            }
        }

        // 3. Score Tier 1 key-code signatures
        val siemensDpadT1 = countPresent(tier1Consts, -59, -60, -61, -62)
        val hasSiemensFireT1 = -26 in tier1Consts
        val hasNokiaSoftT1 = -6 in tier1Consts && -7 in tier1Consts
        val hasMotoSoftT1 = -21 in tier1Consts && -22 in tier1Consts
        val hasMotoFireT1 = -20 in tier1Consts
        val hasSiemensSoftOnlyT1 = (-1 in tier1Consts && -4 in tier1Consts &&
            -2 !in tier1Consts && -3 !in tier1Consts &&
            -6 !in tier1Consts && -7 !in tier1Consts &&
            -21 !in tier1Consts && -22 !in tier1Consts)

        if (siemensDpadT1 >= 3) {
            siemensScore += if (siemensDpadT1 == 4) 130 else 85
            reasons.add("Siemens D-pad (-59..-62)")
        } else if (tier2SiemensTable && !hasNokiaSoftT1 && !hasMotoSoftT1) {
            siemensScore += 100
            reasons.add("Siemens key table (-59..-62)")
        }
        if (hasSiemensFireT1 && -1 in tier1Consts && -4 in tier1Consts && !hasNokiaSoftT1) {
            siemensScore += 60
            reasons.add("Siemens soft/fire (-1/-4/-26)")
        }
        if (hasSiemensSoftOnlyT1) {
            siemensScore += 85
            reasons.add("Siemens softkeys (-1/-4)")
        }

        if (hasMotoSoftT1) {
            if (!hasNokiaSoftT1) {
                motorolaScore += 125
                reasons.add("Motorola softkeys (-21/-22)")
            } else {
                // Multi-vendor handler checks both -6/-7 and -21/-22
                motorolaScore += 25
                nokiaScore += 25
            }
            if (hasMotoFireT1) {
                motorolaScore += 40
                reasons.add("Motorola select (-20)")
            }
        } else if (tier2MotorolaTable && !hasNokiaSoftT1 && siemensDpadT1 < 3) {
            motorolaScore += 95
            reasons.add("Motorola key table (-21/-22)")
        } else if (hasMotoFireT1 && -6 in tier1Consts && -2 in tier1Consts && -5 in tier1Consts && -7 !in tier1Consts && -3 !in tier1Consts && -4 !in tier1Consts) {
            motorolaScore += 90
            reasons.add("Motorola P2K D-pad (-1/-6/-2/-5/-20)")
        }

        if (hasNokiaSoftT1 && !hasMotoSoftT1) {
            nokiaScore += 95
            reasons.add("Nokia softkeys (-6/-7)")
        } else if (tier2NokiaTable && !hasMotoSoftT1 && siemensDpadT1 < 3) {
            nokiaScore += 65
        }
        if (countPresent(tier1Consts, -1, -2, -3, -4, -5) >= 4 && siemensDpadT1 == 0) {
            nokiaScore += 35
        }

        // 4. Manifest & JAR filename hints (tie-breaker & reinforcer)
        val metaBlob = buildString {
            append(jarFileName).append(' ')
            manifest.forEach { (k, v) ->
                append(k).append('=').append(v).append(' ')
            }
        }
        if (SIEMENS_META_REGEX.containsMatchIn(metaBlob)) {
            siemensScore += 45
            reasons.add("Siemens metadata")
        }
        if (MOTOROLA_META_REGEX.containsMatchIn(metaBlob)) {
            motorolaScore += 45
            reasons.add("Motorola metadata")
        }
        if (NOKIA_META_REGEX.containsMatchIn(metaBlob)) {
            nokiaScore += 35
            reasons.add("Nokia metadata")
        }

        // 5. Pick winning vendor (defaulting to Nokia/standard MIDP on ties or generic games)
        val winner = when {
            siemensScore > nokiaScore && siemensScore >= motorolaScore && siemensScore >= 40 ->
                HandsetInputVendor.SIEMENS
            motorolaScore > nokiaScore && motorolaScore > siemensScore && motorolaScore >= 40 ->
                HandsetInputVendor.MOTOROLA
            else -> HandsetInputVendor.NOKIA
        }

        // 6. Determine exact key layout & directional/fire sync for the winning vendor
        val hasNumpadCardinals = countPresent(tier1Consts, 50, 52, 54, 56) >= 3 || tier2HasNumpadTable
        val hasNum5 = (53 in tier1Consts) || tier2HasNum5
        val effectiveUsesGameAction = tier1CallsGameAction || usesGameAction
        val reasonText = reasons.distinct().take(2).joinToString(" + ").ifBlank {
            "${winner.displayName} MIDP layout"
        }

        val requiresImmediateMode = detectBusySpinRepaintLoop(classes)

        return when (winner) {
            HandsetInputVendor.SIEMENS -> {
                val hasSiemensDpad = siemensDpadT1 >= 2 || tier2SiemensTable
                val hasSiemensFire = -26 in tier1Consts
                val preferDpad = when {
                    hasSiemensDpad && !hasNumpadCardinals -> true
                    !hasSiemensDpad && hasNumpadCardinals -> false
                    hasSiemensDpad || effectiveUsesGameAction -> true
                    else -> false
                }
                val preferFire = hasSiemensFire && !hasNum5
                DetectedInputProfile.SIEMENS_DEFAULT.copy(
                    preferDpadForCardinals = preferDpad,
                    preferFireKeyForNum5 = preferFire,
                    detectionReason = reasonText,
                    requiresImmediateMode = requiresImmediateMode
                )
            }

            HandsetInputVendor.MOTOROLA -> {
                // Distinguish Motorola Classic P2K D-pad (-1/-6/-2/-5/-20) vs Standard MIDP D-pad (-1/-2/-3/-4/-5|-20)
                val hasStdLeftRight = (-3 in tier1Consts && -4 in tier1Consts)
                val hasClassicDown = (-6 in tier1Consts && -7 !in tier1Consts)
                val isClassicP2k = !hasStdLeftRight && (hasClassicDown || -20 in tier1Consts)

                val usePositiveSoftkeys = !hasMotoSoftT1 && tier2MotoPosSoftkeys
                val softL = if (usePositiveSoftkeys) 21 else -21
                val softR = if (usePositiveSoftkeys) 22 else -22

                val up = -1
                val down = if (isClassicP2k) -6 else -2
                val left = if (isClassicP2k) -2 else -3
                val right = if (isClassicP2k) -5 else -4
                val fire = when {
                    isClassicP2k -> -20
                    -20 in tier1Consts && -5 !in tier1Consts -> -20
                    else -> -5
                }

                val hasMotoDpad = countPresent(tier1Consts, up, down, left, right) >= 3
                val hasMotoFire = fire in tier1Consts
                val preferDpad = when {
                    hasMotoDpad && !hasNumpadCardinals -> true
                    !hasMotoDpad && hasNumpadCardinals -> false
                    hasMotoDpad || effectiveUsesGameAction -> true
                    else -> false
                }
                val preferFire = hasMotoFire && !hasNum5

                DetectedInputProfile(
                    vendor = HandsetInputVendor.MOTOROLA,
                    variantLabel = if (isClassicP2k) "Motorola (Classic)" else "Motorola",
                    softLeftKey = softL,
                    softRightKey = softR,
                    upKey = up,
                    downKey = down,
                    leftKey = left,
                    rightKey = right,
                    fireKey = fire,
                    preferDpadForCardinals = preferDpad,
                    preferFireKeyForNum5 = preferFire,
                    platformProperty = if (isClassicP2k) "MotorolaV3/MIDP-2.0" else "MotorolaV3x/MIDP-2.0",
                    detectionReason = reasonText,
                    requiresImmediateMode = requiresImmediateMode
                )
            }

            HandsetInputVendor.NOKIA -> {
                val hasNokiaDpad = countPresent(tier1Consts, -1, -2, -3, -4) >= 3
                val hasNokiaFire = -5 in tier1Consts
                val preferDpad = when {
                    hasNokiaDpad && !hasNumpadCardinals -> true
                    !hasNokiaDpad && hasNumpadCardinals -> false
                    hasNokiaDpad -> true
                    else -> false
                }
                val preferFire = hasNokiaFire && !hasNum5
                DetectedInputProfile.NOKIA_DEFAULT.copy(
                    preferDpadForCardinals = preferDpad,
                    preferFireKeyForNum5 = preferFire,
                    detectionReason = reasonText,
                    requiresImmediateMode = requiresImmediateMode
                )
            }
        }
    }

    private fun isCanvasHierarchy(className: String, classes: Map<String, ParsedClassFile>): Boolean {
        var cur: String? = className
        var guard = 0
        while (cur != null && guard++ < 16) {
            if (cur == "javax/microedition/lcdui/Canvas" ||
                cur == "javax/microedition/lcdui/game/GameCanvas" ||
                cur == "com/nokia/mid/ui/FullCanvas" ||
                cur == "com/siemens/mp/color_game/GameCanvas"
            ) {
                return true
            }
            cur = classes[cur]?.superClassName
        }
        return false
    }

    private fun collectDirectCallees(
        cls: ParsedClassFile,
        method: ParsedMethod,
        out: MutableSet<Pair<String, String>>
    ) {
        val code = method.code ?: return
        var pc = 0
        while (pc < code.size) {
            val op = code[pc].toInt() and 0xFF
            if (op in 0xB6..0xB9 && pc + 2 < code.size) {
                val idx = u16(code, pc + 1)
                val member = cls.resolvedMembers.getOrNull(idx)
                if (member != null && !member.owner.startsWith("java/") && !member.owner.startsWith("javax/")) {
                    out.add(member.owner to "${member.name}${member.descriptor}")
                }
            }
            pc = nextInstructionPc(code, pc)
        }
    }

    private data class MethodScanResult(
        val allInts: Set<Int>,
        val nonArrayInts: Set<Int>,
        val arrayLiteralInts: Set<Int>,
        val switchInts: Set<Int>,
        val aaStoreCount: Int,
        val callsGameAction: Boolean,
        val callsKeyName: Boolean
    )

    private fun scanMethodBytecode(cls: ParsedClassFile, method: ParsedMethod): MethodScanResult {
        val code = method.code ?: return MethodScanResult(
            emptySet(), emptySet(), emptySet(), emptySet(), 0, false, false
        )
        val allInts = HashSet<Int>()
        val nonArrayInts = HashSet<Int>()
        val arrayLiteralInts = HashSet<Int>()
        val switchInts = HashSet<Int>()
        var aaStoreCount = 0
        var callsGameAction = false
        var callsKeyName = false

        var pc = 0
        while (pc < code.size) {
            val op = code[pc].toInt() and 0xFF
            val nextPc = nextInstructionPc(code, pc)
            val nextOp = if (nextPc < code.size) code[nextPc].toInt() and 0xFF else -1
            val feedsIaStore = nextOp == 0x4F // iastore
            fun recordConst(v: Int) {
                allInts.add(v)
                if (feedsIaStore) {
                    arrayLiteralInts.add(v)
                } else {
                    nonArrayInts.add(v)
                }
            }
            when (op) {
                0x53 -> aaStoreCount++ // aastore (2D array entry, e.g. sprite offset tables)
                0x02 -> recordConst(-1) // iconst_m1
                0x10 -> if (pc + 1 < code.size) {
                    recordConst(code[pc + 1].toInt()) // bipush (signed byte)
                }
                0x11 -> if (pc + 2 < code.size) {
                    recordConst(s16(code, pc + 1)) // sipush (signed short)
                }
                0x12 -> if (pc + 1 < code.size) {
                    val idx = code[pc + 1].toInt() and 0xFF
                    (cls.constantPool.getOrNull(idx) as? CpEntry.IntVal)?.let { recordConst(it.value) }
                }
                0x13 -> if (pc + 2 < code.size) {
                    val idx = u16(code, pc + 1)
                    (cls.constantPool.getOrNull(idx) as? CpEntry.IntVal)?.let { recordConst(it.value) }
                }
                0xAA -> { // tableswitch
                    val aligned = (pc + 4) and 3.inv()
                    if (aligned + 12 <= code.size) {
                        val low = s32(code, aligned + 4)
                        val high = s32(code, aligned + 8)
                        if (high >= low && (high - low) <= 256) {
                            for (v in low..high) {
                                allInts.add(v)
                                nonArrayInts.add(v)
                                switchInts.add(v)
                            }
                        }
                    }
                }
                0xAB -> { // lookupswitch
                    val aligned = (pc + 4) and 3.inv()
                    if (aligned + 8 <= code.size) {
                        val npairs = s32(code, aligned + 4)
                        if (npairs in 1..256) {
                            var off = aligned + 8
                            for (i in 0 until npairs) {
                                if (off + 8 > code.size) break
                                val match = s32(code, off)
                                allInts.add(match)
                                nonArrayInts.add(match)
                                switchInts.add(match)
                                off += 8
                            }
                        }
                    }
                }
                in 0xB6..0xB9 -> if (pc + 2 < code.size) {
                    val idx = u16(code, pc + 1)
                    val member = cls.resolvedMembers.getOrNull(idx)
                    if (member != null) {
                        if (member.name == "getGameAction") callsGameAction = true
                        if (member.name == "getKeyName") callsKeyName = true
                    }
                }
            }
            pc = nextPc
        }

        return MethodScanResult(
            allInts, nonArrayInts, arrayLiteralInts, switchInts, aaStoreCount, callsGameAction, callsKeyName
        )
    }

    private fun nextInstructionPc(code: ByteArray, pc: Int): Int {
        if (pc >= code.size) return code.size
        val op = code[pc].toInt() and 0xFF
        return when (op) {
            0x10, 0x12, 0x15, 0x16, 0x17, 0x18, 0x19,
            0x36, 0x37, 0x38, 0x39, 0x3A, 0xA9, 0xBC -> pc + 2

            0x11, 0x13, 0x14, 0x84,
            in 0x99..0xA8,
            in 0xB2..0xB8,
            0xBB, 0xBD, 0xC0, 0xC1, 0xC6, 0xC7 -> pc + 3

            0xC5 -> pc + 4 // multianewarray
            0xB9, 0xBA, 0xC8, 0xC9 -> pc + 5 // invokeinterface, invokedynamic, goto_w, jsr_w

            0xC4 -> { // wide
                val nextOp = if (pc + 1 < code.size) code[pc + 1].toInt() and 0xFF else 0
                if (nextOp == 0x84) pc + 6 else pc + 4
            }

            0xAA -> { // tableswitch
                val aligned = (pc + 4) and 3.inv()
                if (aligned + 12 > code.size) return code.size
                val low = s32(code, aligned + 4)
                val high = s32(code, aligned + 8)
                val count = if (high >= low && (high - low) < 65536) (high - low + 1) else 0
                (aligned + 12 + count * 4).coerceAtLeast(pc + 1)
            }

            0xAB -> { // lookupswitch
                val aligned = (pc + 4) and 3.inv()
                if (aligned + 8 > code.size) return code.size
                val npairs = s32(code, aligned + 4).coerceIn(0, 65536)
                (aligned + 8 + npairs * 8).coerceAtLeast(pc + 1)
            }

            else -> pc + 1
        }
    }

    /**
     * Detects MIDlets that execute a tight busy-spin loop polling a field immediately after
     * calling `repaint()` with no `sleep()`, `yield()`, `wait()`, or `serviceRepaints()` inside
     * the loop (e.g., Castlevania: Aria of Sorrow Portrait `GameClass.Renderer_RepaintNow`).
     *
     * Such loops run on a game thread (often at `Thread.MAX_PRIORITY`) and starve or deadlock
     * `MIDletEventQueue` on Android ART unless EventQueue immediate mode is enabled.
     */
    internal fun detectBusySpinRepaintLoop(classes: Map<String, ParsedClassFile>): Boolean {
        for (cls in classes.values) {
            for (method in cls.methods) {
                val code = method.code ?: continue
                if (code.size < 8) continue
                val pcs = ArrayList<Int>()
                var pc = 0
                while (pc < code.size) {
                    pcs.add(pc)
                    val next = nextInstructionPc(code, pc)
                    if (next <= pc) break
                    pc = next
                }
                for (i in pcs.indices) {
                    val insPc = pcs[i]
                    val op = code[insPc].toInt() and 0xFF
                    if (op != 0xB6 || insPc + 2 >= code.size) continue // invokevirtual
                    val member = cls.resolvedMembers.getOrNull(u16(code, insPc + 1)) ?: continue
                    if (member.name != "repaint" || member.descriptor != "()V") continue

                    val lookAheadEnd = minOf(pcs.size, i + 12)
                    for (j in i + 1 until lookAheadEnd) {
                        val bPc = pcs[j]
                        val bOp = code[bPc].toInt() and 0xFF
                        if (bOp !in 0x99..0xA4 || bPc + 2 >= code.size) continue // if<cond> / if_icmp<cond>
                        val targetPc = bPc + s16(code, bPc + 1)
                        if (targetPc <= insPc || targetPc >= bPc) continue // must loop back after repaint()

                        var readsField = false
                        var hasAnyInvoke = false
                        var kPc = targetPc
                        while (kPc < bPc) {
                            val kOp = code[kPc].toInt() and 0xFF
                            if (kOp == 0xB4 || kOp == 0xB2) readsField = true // getfield / getstatic
                            if (kOp in 0xB6..0xB9) {
                                hasAnyInvoke = true
                                break
                            }
                            val nextK = nextInstructionPc(code, kPc)
                            if (nextK <= kPc) break
                            kPc = nextK
                        }
                        if (readsField && !hasAnyInvoke) {
                            return true
                        }
                    }
                }
            }
        }
        return false
    }

    private fun countPresent(set: Set<Int>, vararg values: Int): Int {
        var c = 0
        for (v in values) {
            if (v in set) c++
        }
        return c
    }

    private fun u16(code: ByteArray, offset: Int): Int =
        ((code[offset].toInt() and 0xFF) shl 8) or (code[offset + 1].toInt() and 0xFF)

    private fun s16(code: ByteArray, offset: Int): Int =
        ((code[offset].toInt()) shl 8) or (code[offset + 1].toInt() and 0xFF)

    private fun s32(code: ByteArray, offset: Int): Int =
        ((code[offset].toInt() and 0xFF) shl 24) or
            ((code[offset + 1].toInt() and 0xFF) shl 16) or
            ((code[offset + 2].toInt() and 0xFF) shl 8) or
            (code[offset + 3].toInt() and 0xFF)
}
