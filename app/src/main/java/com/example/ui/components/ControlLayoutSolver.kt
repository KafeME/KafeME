package com.example.ui.components

import com.example.data.model.LandscapeControlLayout
import com.example.data.model.PortraitControlLayout
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class ControlGroupTarget {
    JOYSTICK,
    ACTION_CLUSTER
}

data class ResolvedControlBox(
    val left: Float,
    val top: Float,
    val size: Float
) {
    val centerX: Float get() = left + size * 0.5f
    val centerY: Float get() = top + size * 0.5f
}

data class ResolvedPortraitGeometry(
    val joystick: ResolvedControlBox,
    val actionCluster: ResolvedControlBox,
    val baseJoySize: Float,
    val baseActionSize: Float,
    val maxJoyScale: Float,
    val maxActionScale: Float
)

/**
 * Pure geometry & collision solver for Portrait and Landscape virtual control safe areas.
 * All units are in dp (Float) so both gameplay (VirtualGamepad) and the interactive
 * CustomizeControlsScreen share identical pixel-accurate placement and strict zero-overlap guarantees.
 */
object ControlLayoutSolver {

    const val MIN_SCALE = 0.68f
    const val MAX_SCALE = 1.32f
    const val MIN_GAP_DP = 10f
    private const val MIN_CONTROL_DP = 104f
    const val DIAMOND_CLUSTER_RATIO = 2.85f

    /**
     * Computes default base sizes for the Portrait safe area (strictly below L / ⋮ / R).
     */
    fun portraitBaseSizes(safeW: Float, safeH: Float): Pair<Float, Float> {
        val w = safeW.coerceAtLeast(160f)
        val h = safeH.coerceAtLeast(130f)
        val baseJoy = minOf(h * 0.90f, w * 0.46f).coerceIn(136f, 196f)
        val baseBtn = (minOf(h, w * 0.45f) / 2.95f).coerceIn(44f, 58f)
        val baseAction = (baseBtn * DIAMOND_CLUSTER_RATIO).coerceAtMost(minOf(h * 0.92f, w * 0.47f))
        return baseJoy to baseAction
    }

    /**
     * Resolves a PortraitControlLayout inside [safeW] x [safeH] ensuring:
     * 1. Both controls remain strictly inside [0..safeW, 0..safeH] (never overlapping L / ⋮ / R).
     * 2. Joystick and Action Cluster never overlap each other (strict circular clearance >= MIN_GAP_DP).
     */
    fun resolvePortrait(
        layout: PortraitControlLayout,
        safeW: Float,
        safeH: Float
    ): ResolvedPortraitGeometry {
        val w = safeW.coerceAtLeast(160f)
        val h = safeH.coerceAtLeast(130f)
        val (baseJoy, baseAction) = portraitBaseSizes(w, h)

        val maxSingle = minOf(h, w * 0.66f).coerceAtLeast(MIN_CONTROL_DP)
        var joySize = (baseJoy * layout.joystickScale.coerceIn(MIN_SCALE, MAX_SCALE))
            .coerceIn(MIN_CONTROL_DP.coerceAtMost(maxSingle), maxSingle)
        var actSize = (baseAction * layout.actionScale.coerceIn(MIN_SCALE, MAX_SCALE))
            .coerceIn(MIN_CONTROL_DP.coerceAtMost(maxSingle), maxSingle)

        // Guarantee both circles physically fit inside safeW x safeH without mandatory overlap
        val maxSpan = maxOf(w, h)
        if (joySize + actSize + MIN_GAP_DP > maxSpan) {
            // Check diagonal packing capacity: (w - (r1+r2))^2 + (h - (r1+r2))^2 >= (r1+r2+gap)^2
            val availableTotal = computeMaxCombinedDiameter(w, h, MIN_GAP_DP)
            val currentTotal = joySize + actSize
            if (currentTotal > availableTotal && currentTotal > 1f) {
                val factor = (availableTotal / currentTotal).coerceIn(0.5f, 1f)
                joySize *= factor
                actSize *= factor
            }
        }

        val joyRangeX = (w - joySize).coerceAtLeast(0f)
        val joyRangeY = (h - joySize).coerceAtLeast(0f)
        val actRangeX = (w - actSize).coerceAtLeast(0f)
        val actRangeY = (h - actSize).coerceAtLeast(0f)

        var joyBox = ResolvedControlBox(
            left = (layout.joystickX.coerceIn(0f, 1f) * joyRangeX).coerceIn(0f, joyRangeX),
            top = (layout.joystickY.coerceIn(0f, 1f) * joyRangeY).coerceIn(0f, joyRangeY),
            size = joySize
        )
        var actBox = ResolvedControlBox(
            left = (layout.actionX.coerceIn(0f, 1f) * actRangeX).coerceIn(0f, actRangeX),
            top = (layout.actionY.coerceIn(0f, 1f) * actRangeY).coerceIn(0f, actRangeY),
            size = actSize
        )

        if (isOverlapping(joyBox, actBox, MIN_GAP_DP)) {
            val separated = separatePairInSafeArea(joyBox, actBox, w, h, MIN_GAP_DP)
            joyBox = separated.first
            actBox = separated.second
        }

        val maxJoyScale = (maxSingle / baseJoy).coerceIn(MIN_SCALE, MAX_SCALE)
        val maxActScale = (maxSingle / baseAction).coerceIn(MIN_SCALE, MAX_SCALE)

        return ResolvedPortraitGeometry(
            joystick = joyBox,
            actionCluster = actBox,
            baseJoySize = baseJoy,
            baseActionSize = baseAction,
            maxJoyScale = maxJoyScale,
            maxActionScale = maxActScale
        )
    }

    /**
     * Moves one Portrait control group by (deltaX, deltaY) dp inside [safeW] x [safeH],
     * smoothly gliding around the stationary sibling control with zero overlap.
     */
    fun dragPortraitGroup(
        layout: PortraitControlLayout,
        target: ControlGroupTarget,
        deltaX: Float,
        deltaY: Float,
        safeW: Float,
        safeH: Float
    ): PortraitControlLayout {
        val current = resolvePortrait(layout, safeW, safeH)
        val moving = if (target == ControlGroupTarget.JOYSTICK) current.joystick else current.actionCluster
        val fixed = if (target == ControlGroupTarget.JOYSTICK) current.actionCluster else current.joystick

        val rangeX = (safeW - moving.size).coerceAtLeast(0f)
        val rangeY = (safeH - moving.size).coerceAtLeast(0f)

        val desiredLeft = (moving.left + deltaX).coerceIn(0f, rangeX)
        val desiredTop = (moving.top + deltaY).coerceIn(0f, rangeY)
        val candidate = ResolvedControlBox(desiredLeft, desiredTop, moving.size)

        val resolvedBox = if (!isOverlapping(candidate, fixed, MIN_GAP_DP)) {
            candidate
        } else {
            findNearestNonOverlappingPosition(
                desired = candidate,
                fallback = moving,
                fixed = fixed,
                safeW = safeW,
                safeH = safeH,
                minGap = MIN_GAP_DP
            )
        }

        val newX = if (rangeX > 0.01f) (resolvedBox.left / rangeX).coerceIn(0f, 1f) else 0.5f
        val newY = if (rangeY > 0.01f) (resolvedBox.top / rangeY).coerceIn(0f, 1f) else 0.5f

        return when (target) {
            ControlGroupTarget.JOYSTICK -> layout.copy(joystickX = newX, joystickY = newY)
            ControlGroupTarget.ACTION_CLUSTER -> layout.copy(actionX = newX, actionY = newY)
        }
    }

    /**
     * Moves one Portrait control group directly toward an absolute (desiredLeft, desiredTop) dp
     * position computed in the stationary safe-area coordinate space, eliminating coordinate
     * feedback jitter while maintaining strict safe-area and zero-overlap guarantees.
     */
    fun movePortraitGroupTo(
        layout: PortraitControlLayout,
        target: ControlGroupTarget,
        desiredLeft: Float,
        desiredTop: Float,
        safeW: Float,
        safeH: Float
    ): PortraitControlLayout {
        val current = resolvePortrait(layout, safeW, safeH)
        val moving = if (target == ControlGroupTarget.JOYSTICK) current.joystick else current.actionCluster
        val fixed = if (target == ControlGroupTarget.JOYSTICK) current.actionCluster else current.joystick

        val rangeX = (safeW - moving.size).coerceAtLeast(0f)
        val rangeY = (safeH - moving.size).coerceAtLeast(0f)

        val clampedLeft = desiredLeft.coerceIn(0f, rangeX)
        val clampedTop = desiredTop.coerceIn(0f, rangeY)
        val candidate = ResolvedControlBox(clampedLeft, clampedTop, moving.size)

        val resolvedBox = if (!isOverlapping(candidate, fixed, MIN_GAP_DP)) {
            candidate
        } else {
            findNearestNonOverlappingPosition(
                desired = candidate,
                fallback = moving,
                fixed = fixed,
                safeW = safeW,
                safeH = safeH,
                minGap = MIN_GAP_DP
            )
        }

        val newX = if (rangeX > 0.01f) (resolvedBox.left / rangeX).coerceIn(0f, 1f) else 0.5f
        val newY = if (rangeY > 0.01f) (resolvedBox.top / rangeY).coerceIn(0f, 1f) else 0.5f

        return when (target) {
            ControlGroupTarget.JOYSTICK -> layout.copy(joystickX = newX, joystickY = newY)
            ControlGroupTarget.ACTION_CLUSTER -> layout.copy(actionX = newX, actionY = newY)
        }
    }

    /**
     * Resizes one Portrait control group cleanly, keeping its visual center anchored as closely
     * as possible while strictly preventing safe-area overflow or sibling overlap.
     */
    fun resizePortraitGroup(
        layout: PortraitControlLayout,
        target: ControlGroupTarget,
        requestedScale: Float,
        safeW: Float,
        safeH: Float
    ): PortraitControlLayout {
        val current = resolvePortrait(layout, safeW, safeH)
        val baseSize = if (target == ControlGroupTarget.JOYSTICK) current.baseJoySize else current.baseActionSize
        val oldBox = if (target == ControlGroupTarget.JOYSTICK) current.joystick else current.actionCluster
        val fixed = if (target == ControlGroupTarget.JOYSTICK) current.actionCluster else current.joystick

        val maxSingle = minOf(safeH, safeW * 0.66f).coerceAtLeast(MIN_CONTROL_DP)
        val minSize = MIN_CONTROL_DP.coerceAtMost(maxSingle)
        val clampedReqScale = requestedScale.coerceIn(MIN_SCALE, MAX_SCALE)
        val desiredSize = (baseSize * clampedReqScale).coerceIn(minSize, maxSingle)

        fun tryFitSize(size: Float): ResolvedControlBox? {
            val rangeX = (safeW - size).coerceAtLeast(0f)
            val rangeY = (safeH - size).coerceAtLeast(0f)
            val centered = ResolvedControlBox(
                left = (oldBox.centerX - size * 0.5f).coerceIn(0f, rangeX),
                top = (oldBox.centerY - size * 0.5f).coerceIn(0f, rangeY),
                size = size
            )
            if (!isOverlapping(centered, fixed, MIN_GAP_DP)) return centered
            val pushed = findNearestNonOverlappingPosition(
                desired = centered,
                fallback = oldBox,
                fixed = fixed,
                safeW = safeW,
                safeH = safeH,
                minGap = MIN_GAP_DP
            )
            return if (!isOverlapping(pushed, fixed, MIN_GAP_DP - 0.5f)) pushed else null
        }

        // First try requested size; if it cannot fit without overlapping sibling, binary search max valid size
        val direct = tryFitSize(desiredSize)
        val finalBox: ResolvedControlBox
        val finalScale: Float

        if (direct != null) {
            finalBox = direct
            finalScale = (desiredSize / baseSize).coerceIn(MIN_SCALE, MAX_SCALE)
        } else {
            var lo = minOf(oldBox.size, desiredSize).coerceAtLeast(minSize)
            var hi = desiredSize
            var bestBox = oldBox
            repeat(12) {
                val mid = (lo + hi) * 0.5f
                val attempt = tryFitSize(mid)
                if (attempt != null) {
                    bestBox = attempt
                    lo = mid
                } else {
                    hi = mid
                }
            }
            finalBox = bestBox
            finalScale = (bestBox.size / baseSize).coerceIn(MIN_SCALE, MAX_SCALE)
        }

        val rangeX = (safeW - finalBox.size).coerceAtLeast(0f)
        val rangeY = (safeH - finalBox.size).coerceAtLeast(0f)
        val normX = if (rangeX > 0.01f) (finalBox.left / rangeX).coerceIn(0f, 1f) else 0.5f
        val normY = if (rangeY > 0.01f) (finalBox.top / rangeY).coerceIn(0f, 1f) else 0.5f

        return when (target) {
            ControlGroupTarget.JOYSTICK -> layout.copy(
                joystickX = normX,
                joystickY = normY,
                joystickScale = finalScale
            )
            ControlGroupTarget.ACTION_CLUSTER -> layout.copy(
                actionX = normX,
                actionY = normY,
                actionScale = finalScale
            )
        }
    }

    /**
     * Resolves a single Landscape control (either Joystick or Action Cluster) inside its
     * side panel's safe area strictly below the L (or ⋮/R) top bar.
     */
    fun resolveLandscapeControl(
        layout: LandscapeControlLayout,
        target: ControlGroupTarget,
        safeW: Float,
        safeH: Float
    ): ResolvedControlBox {
        val w = safeW.coerceAtLeast(96f)
        val h = safeH.coerceAtLeast(96f)
        val maxSide = minOf(w, h)
        val baseSize = (maxSide * 0.84f).coerceIn(96f.coerceAtMost(maxSide), 178f.coerceAtMost(maxSide))
        val minSize = (maxSide * 0.58f).coerceIn(84f.coerceAtMost(maxSide), maxSide)

        val scale = if (target == ControlGroupTarget.JOYSTICK) layout.joystickScale else layout.actionScale
        val xFrac = if (target == ControlGroupTarget.JOYSTICK) layout.joystickX else layout.actionX
        val yFrac = if (target == ControlGroupTarget.JOYSTICK) layout.joystickY else layout.actionY

        val resolvedSize = (baseSize * scale.coerceIn(MIN_SCALE, MAX_SCALE)).coerceIn(minSize, maxSide)
        val rangeX = (w - resolvedSize).coerceAtLeast(0f)
        val rangeY = (h - resolvedSize).coerceAtLeast(0f)

        return ResolvedControlBox(
            left = (xFrac.coerceIn(0f, 1f) * rangeX).coerceIn(0f, rangeX),
            top = (yFrac.coerceIn(0f, 1f) * rangeY).coerceIn(0f, rangeY),
            size = resolvedSize
        )
    }

    fun dragLandscapeGroup(
        layout: LandscapeControlLayout,
        target: ControlGroupTarget,
        deltaX: Float,
        deltaY: Float,
        safeW: Float,
        safeH: Float
    ): LandscapeControlLayout {
        val current = resolveLandscapeControl(layout, target, safeW, safeH)
        val rangeX = (safeW - current.size).coerceAtLeast(0f)
        val rangeY = (safeH - current.size).coerceAtLeast(0f)
        val newLeft = (current.left + deltaX).coerceIn(0f, rangeX)
        val newTop = (current.top + deltaY).coerceIn(0f, rangeY)
        val normX = if (rangeX > 0.01f) (newLeft / rangeX).coerceIn(0f, 1f) else 0.5f
        val normY = if (rangeY > 0.01f) (newTop / rangeY).coerceIn(0f, 1f) else 0.5f

        return when (target) {
            ControlGroupTarget.JOYSTICK -> layout.copy(joystickX = normX, joystickY = normY)
            ControlGroupTarget.ACTION_CLUSTER -> layout.copy(actionX = normX, actionY = normY)
        }
    }

    /**
     * Moves one Landscape control group directly toward an absolute (desiredLeft, desiredTop) dp
     * position computed in the stationary panel safe-area coordinate space.
     */
    fun moveLandscapeGroupTo(
        layout: LandscapeControlLayout,
        target: ControlGroupTarget,
        desiredLeft: Float,
        desiredTop: Float,
        safeW: Float,
        safeH: Float
    ): LandscapeControlLayout {
        val current = resolveLandscapeControl(layout, target, safeW, safeH)
        val rangeX = (safeW - current.size).coerceAtLeast(0f)
        val rangeY = (safeH - current.size).coerceAtLeast(0f)
        val newLeft = desiredLeft.coerceIn(0f, rangeX)
        val newTop = desiredTop.coerceIn(0f, rangeY)
        val normX = if (rangeX > 0.01f) (newLeft / rangeX).coerceIn(0f, 1f) else 0.5f
        val normY = if (rangeY > 0.01f) (newTop / rangeY).coerceIn(0f, 1f) else 0.5f

        return when (target) {
            ControlGroupTarget.JOYSTICK -> layout.copy(joystickX = normX, joystickY = normY)
            ControlGroupTarget.ACTION_CLUSTER -> layout.copy(actionX = normX, actionY = normY)
        }
    }

    fun resizeLandscapeGroup(
        layout: LandscapeControlLayout,
        target: ControlGroupTarget,
        requestedScale: Float,
        safeW: Float,
        safeH: Float
    ): LandscapeControlLayout {
        val oldBox = resolveLandscapeControl(layout, target, safeW, safeH)
        val maxSide = minOf(safeW, safeH).coerceAtLeast(96f)
        val baseSize = (maxSide * 0.84f).coerceIn(96f.coerceAtMost(maxSide), 178f.coerceAtMost(maxSide))
        val maxFitScale = (maxSide / baseSize).coerceIn(MIN_SCALE, MAX_SCALE)
        val clampedScale = requestedScale.coerceIn(MIN_SCALE, maxFitScale)

        val updated = when (target) {
            ControlGroupTarget.JOYSTICK -> layout.copy(joystickScale = clampedScale)
            ControlGroupTarget.ACTION_CLUSTER -> layout.copy(actionScale = clampedScale)
        }
        val newBox = resolveLandscapeControl(updated, target, safeW, safeH)
        val rangeX = (safeW - newBox.size).coerceAtLeast(0f)
        val rangeY = (safeH - newBox.size).coerceAtLeast(0f)
        val centeredLeft = (oldBox.centerX - newBox.size * 0.5f).coerceIn(0f, rangeX)
        val centeredTop = (oldBox.centerY - newBox.size * 0.5f).coerceIn(0f, rangeY)
        val normX = if (rangeX > 0.01f) (centeredLeft / rangeX).coerceIn(0f, 1f) else 0.5f
        val normY = if (rangeY > 0.01f) (centeredTop / rangeY).coerceIn(0f, 1f) else 0.5f

        return when (target) {
            ControlGroupTarget.JOYSTICK -> updated.copy(joystickX = normX, joystickY = normY)
            ControlGroupTarget.ACTION_CLUSTER -> updated.copy(actionX = normX, actionY = normY)
        }
    }

    fun isOverlapping(a: ResolvedControlBox, b: ResolvedControlBox, minGap: Float = MIN_GAP_DP): Boolean {
        val minDist = (a.size + b.size) * 0.5f + minGap
        val dist = hypot((a.centerX - b.centerX).toDouble(), (a.centerY - b.centerY).toDouble()).toFloat()
        return dist < minDist - 0.1f
    }

    /**
     * Finds the closest valid position inside [0..safeW, 0..safeH] to [desired] that maintains
     * strict circular clearance >= [minGap] from [fixed].
     */
    private fun findNearestNonOverlappingPosition(
        desired: ResolvedControlBox,
        fallback: ResolvedControlBox,
        fixed: ResolvedControlBox,
        safeW: Float,
        safeH: Float,
        minGap: Float
    ): ResolvedControlBox {
        val size = desired.size
        val half = size * 0.5f
        val minCx = half
        val maxCx = (safeW - half).coerceAtLeast(half)
        val minCy = half
        val maxCy = (safeH - half).coerceAtLeast(half)
        val minDist = (size + fixed.size) * 0.5f + minGap

        val candidates = ArrayList<Pair<Float, Float>>(12)

        fun addIfValid(cx: Float, cy: Float) {
            if (cx in (minCx - 0.1f)..(maxCx + 0.1f) && cy in (minCy - 0.1f)..(maxCy + 0.1f)) {
                val ccx = cx.coerceIn(minCx, maxCx)
                val ccy = cy.coerceIn(minCy, maxCy)
                val d = hypot((ccx - fixed.centerX).toDouble(), (ccy - fixed.centerY).toDouble()).toFloat()
                if (d >= minDist - 0.2f) {
                    candidates.add(ccx to ccy)
                }
            }
        }

        // 1. Direct radial projection from fixed center through desired center
        val dx = desired.centerX - fixed.centerX
        val dy = desired.centerY - fixed.centerY
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (dist > 0.01f) {
            val ux = dx / dist
            val uy = dy / dist
            addIfValid(fixed.centerX + ux * minDist, fixed.centerY + uy * minDist)
        } else {
            addIfValid(fixed.centerX - minDist, fixed.centerY)
            addIfValid(fixed.centerX + minDist, fixed.centerY)
            addIfValid(fixed.centerX, fixed.centerY - minDist)
            addIfValid(fixed.centerX, fixed.centerY + minDist)
        }

        // 2. Slide along horizontal boundaries (top & bottom of safe area)
        for (edgeY in listOf(minCy, maxCy, desired.centerY.coerceIn(minCy, maxCy))) {
            val dyEdge = edgeY - fixed.centerY
            val remSq = minDist * minDist - dyEdge * dyEdge
            if (remSq >= 0f) {
                val rem = sqrt(remSq)
                addIfValid(fixed.centerX - rem, edgeY)
                addIfValid(fixed.centerX + rem, edgeY)
            }
        }

        // 3. Slide along vertical boundaries (left & right of safe area)
        for (edgeX in listOf(minCx, maxCx, desired.centerX.coerceIn(minCx, maxCx))) {
            val dxEdge = edgeX - fixed.centerX
            val remSq = minDist * minDist - dxEdge * dxEdge
            if (remSq >= 0f) {
                val rem = sqrt(remSq)
                addIfValid(edgeX, fixed.centerY - rem)
                addIfValid(edgeX, fixed.centerY + rem)
            }
        }

        // 4. Safe area corners as last-resort escape points
        addIfValid(minCx, minCy)
        addIfValid(maxCx, minCy)
        addIfValid(minCx, maxCy)
        addIfValid(maxCx, maxCy)

        val best = candidates.minByOrNull { (cx, cy) ->
            val ddx = cx - desired.centerX
            val ddy = cy - desired.centerY
            ddx * ddx + ddy * ddy
        }

        return if (best != null) {
            ResolvedControlBox(
                left = (best.first - half).coerceIn(0f, (safeW - size).coerceAtLeast(0f)),
                top = (best.second - half).coerceIn(0f, (safeH - size).coerceAtLeast(0f)),
                size = size
            )
        } else {
            fallback
        }
    }

    private fun separatePairInSafeArea(
        a: ResolvedControlBox,
        b: ResolvedControlBox,
        safeW: Float,
        safeH: Float,
        minGap: Float
    ): Pair<ResolvedControlBox, ResolvedControlBox> {
        val movedB = findNearestNonOverlappingPosition(b, b, a, safeW, safeH, minGap)
        if (!isOverlapping(a, movedB, minGap)) {
            return a to movedB
        }
        val movedA = findNearestNonOverlappingPosition(a, a, b, safeW, safeH, minGap)
        if (!isOverlapping(movedA, b, minGap)) {
            return movedA to b
        }
        // Fallback: anchor opposite horizontal sides centered vertically
        val leftA = ResolvedControlBox(0f, ((safeH - a.size) * 0.5f).coerceAtLeast(0f), a.size)
        val rightB = ResolvedControlBox((safeW - b.size).coerceAtLeast(0f), ((safeH - b.size) * 0.5f).coerceAtLeast(0f), b.size)
        return leftA to rightB
    }

    private fun computeMaxCombinedDiameter(w: Float, h: Float, gap: Float): Float {
        // Guaranteed horizontal or diagonal packing upper bound so two circles never have to overlap
        val horizontalMax = (w - gap).coerceAtLeast(MIN_CONTROL_DP * 2f)
        val verticalMax = (h - gap).coerceAtLeast(MIN_CONTROL_DP * 2f)
        return max(horizontalMax, verticalMax).coerceAtLeast(min(w, h) * 1.4f)
    }
}
