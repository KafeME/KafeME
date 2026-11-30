package com.example.engine

import com.example.data.model.DiamondActionKey
import com.example.data.model.DiamondButtonMapping
import com.example.data.model.DiamondSlot
import com.example.data.model.LandscapeControlLayout
import com.example.data.model.PortraitControlLayout
import com.example.ui.components.ControlGroupTarget
import com.example.ui.components.ControlLayoutSolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlLayoutSolverTest {

    @Test
    fun portraitDragNeverOverlapsSiblingOrLeavesSafeArea() {
        val safeW = 360f
        val safeH = 220f
        var layout = PortraitControlLayout()

        // Drag joystick aggressively all the way into the action cluster and past all edges
        val drags = listOf(
            300f to 0f,
            100f to -200f,
            0f to 300f,
            -400f to -300f,
            180f to 50f
        )
        for ((dx, dy) in drags) {
            layout = ControlLayoutSolver.dragPortraitGroup(
                layout = layout,
                target = ControlGroupTarget.JOYSTICK,
                deltaX = dx,
                deltaY = dy,
                safeW = safeW,
                safeH = safeH
            )
            val resolved = ControlLayoutSolver.resolvePortrait(layout, safeW, safeH)
            assertTrue("Joystick left >= 0", resolved.joystick.left >= -0.01f)
            assertTrue("Joystick top >= 0", resolved.joystick.top >= -0.01f)
            assertTrue("Joystick right <= safeW", resolved.joystick.left + resolved.joystick.size <= safeW + 0.01f)
            assertTrue("Joystick bottom <= safeH", resolved.joystick.top + resolved.joystick.size <= safeH + 0.01f)
            assertFalse(
                "Joystick and Action Cluster must never overlap",
                ControlLayoutSolver.isOverlapping(resolved.joystick, resolved.actionCluster)
            )
        }
    }

    @Test
    fun portraitResizeCapsScaleBeforeOverlap() {
        val safeW = 360f
        val safeH = 200f
        var layout = PortraitControlLayout()

        layout = ControlLayoutSolver.resizePortraitGroup(
            layout = layout,
            target = ControlGroupTarget.JOYSTICK,
            requestedScale = 1.32f,
            safeW = safeW,
            safeH = safeH
        )
        layout = ControlLayoutSolver.resizePortraitGroup(
            layout = layout,
            target = ControlGroupTarget.ACTION_CLUSTER,
            requestedScale = 1.32f,
            safeW = safeW,
            safeH = safeH
        )

        val resolved = ControlLayoutSolver.resolvePortrait(layout, safeW, safeH)
        assertTrue(resolved.joystick.left >= -0.01f && resolved.joystick.top >= -0.01f)
        assertTrue(resolved.actionCluster.left >= -0.01f && resolved.actionCluster.top >= -0.01f)
        assertTrue(resolved.joystick.left + resolved.joystick.size <= safeW + 0.01f)
        assertTrue(resolved.actionCluster.left + resolved.actionCluster.size <= safeW + 0.01f)
        assertFalse(ControlLayoutSolver.isOverlapping(resolved.joystick, resolved.actionCluster))
    }

    @Test
    fun landscapeDragAndResizeStayInsideSidePanelSafeArea() {
        val safeW = 170f
        val safeH = 240f
        var layout = LandscapeControlLayout(swapSides = true)

        layout = ControlLayoutSolver.resizeLandscapeGroup(
            layout = layout,
            target = ControlGroupTarget.JOYSTICK,
            requestedScale = 1.30f,
            safeW = safeW,
            safeH = safeH
        )
        layout = ControlLayoutSolver.dragLandscapeGroup(
            layout = layout,
            target = ControlGroupTarget.JOYSTICK,
            deltaX = 500f,
            deltaY = -500f,
            safeW = safeW,
            safeH = safeH
        )

        val box = ControlLayoutSolver.resolveLandscapeControl(
            layout = layout,
            target = ControlGroupTarget.JOYSTICK,
            safeW = safeW,
            safeH = safeH
        )
        assertTrue(box.left >= -0.01f)
        assertTrue(box.top >= -0.01f)
        assertTrue(box.left + box.size <= safeW + 0.01f)
        assertTrue(box.top + box.size <= safeH + 0.01f)
        assertTrue(layout.swapSides)
    }

    @Test
    fun diamondButtonSwapPreservesUniquenessAndSerialization() {
        val initial = DiamondButtonMapping()
        assertEquals(DiamondActionKey.STAR, initial.top)
        assertEquals(DiamondActionKey.FIVE, initial.left)
        assertEquals(DiamondActionKey.ZERO, initial.right)
        assertEquals(DiamondActionKey.POUND, initial.bottom)

        val swapped = initial.swap(DiamondSlot.LEFT, DiamondSlot.BOTTOM)
        assertEquals(DiamondActionKey.POUND, swapped.left)
        assertEquals(DiamondActionKey.FIVE, swapped.bottom)
        assertEquals(DiamondActionKey.STAR, swapped.top)
        assertEquals(DiamondActionKey.ZERO, swapped.right)

        val roundTripped = DiamondButtonMapping.deserialize(swapped.serialize())
        assertEquals(swapped, roundTripped)
    }
}
