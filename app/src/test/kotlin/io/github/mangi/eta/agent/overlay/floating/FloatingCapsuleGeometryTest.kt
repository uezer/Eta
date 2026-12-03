package io.github.mangi.eta.agent.overlay.floating

import io.github.mangi.eta.agent.overlay.AgentOverlayVisibilityPolicy
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeWire
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingCapsuleGeometryTest {

    @Test
    fun snapToEdge_choosesRightOrLeftAndClampsY() {
        val right = FloatingCapsuleGeometry.snapToEdge(
            centerX = 900f,
            centerY = 10f,
            screenWidth = 1080,
            screenHeight = 2400,
        )
        assertTrue(right.edgeRight)
        assertEquals(FloatingCapsuleGeometry.MIN_Y_FRACTION, right.yFraction, 1e-4f)

        val left = FloatingCapsuleGeometry.snapToEdge(
            centerX = 120f,
            centerY = 2390f,
            screenWidth = 1080,
            screenHeight = 2400,
        )
        assertFalse(left.edgeRight)
        assertEquals(FloatingCapsuleGeometry.MAX_Y_FRACTION, left.yFraction, 1e-4f)
    }

    @Test
    fun actionsFor_switchesBetweenFiveIdleAndSixActive() {
        val idle = FloatingCapsuleGeometry.actionsFor(0)
        assertEquals(5, idle.size)
        assertEquals(124, FloatingCapsuleGeometry.radiusDp(idle.size))

        val active = FloatingCapsuleGeometry.actionsFor(2)
        assertEquals(6, active.size)
        assertEquals(FloatingArcAction.PROGRESS, active.first())
        assertEquals(165, FloatingCapsuleGeometry.radiusDp(active.size))
    }

    @Test
    fun layoutArc_isStrictlyMirroredBetweenRightAndLeftEdges() {
        val rightSlots = FloatingCapsuleGeometry.layoutArc(
            actions = FloatingCapsuleGeometry.ACTIVE_ACTIONS,
            edgeRight = true,
            anchorX = 1080,
            anchorY = 1200,
            topBound = 100,
            bottomBound = 2300,
            density = 3f,
        )
        val leftSlots = FloatingCapsuleGeometry.layoutArc(
            actions = FloatingCapsuleGeometry.ACTIVE_ACTIONS,
            edgeRight = false,
            anchorX = 0,
            anchorY = 1200,
            topBound = 100,
            bottomBound = 2300,
            density = 3f,
        )
        assertEquals(6, rightSlots.size)
        assertEquals(6, leftSlots.size)
        rightSlots.zip(leftSlots).forEach { (r, l) ->
            assertEquals(1080 - r.centerX, l.centerX)
            assertEquals(r.centerY, l.centerY)
        }
    }

    @Test
    fun layoutArc_clampsInsideVerticalSafeBounds() {
        val slots = FloatingCapsuleGeometry.layoutArc(
            actions = FloatingCapsuleGeometry.IDLE_ACTIONS,
            edgeRight = true,
            anchorX = 1080,
            anchorY = 200,
            topBound = 120,
            bottomBound = 2200,
            density = 3f,
        )
        val halfButton = (FloatingCapsuleGeometry.BUTTON_DP * 3f / 2f).toInt()
        assertTrue(slots.first().centerY - halfButton >= 120)
        assertTrue(slots.last().centerY + halfButton <= 2200)
    }

    @Test
    fun virtualDisplayTopCapsuleToggle_suppressesOverlayWhenDisabled() {
        assertFalse(
            AgentOverlayVisibilityPolicy.shouldShowVirtualDisplayTopCapsule(
                virtualDisplayActive = true,
                topCapsuleEnabled = false,
            ),
        )
        assertTrue(
            AgentOverlayVisibilityPolicy.shouldSuppressOverlayInEtaUi(
                handoffSource = AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
                etaUiInForeground = false,
                virtualDisplayActive = true,
                virtualDisplayTopCapsuleEnabled = false,
            ),
        )
        assertFalse(
            AgentOverlayVisibilityPolicy.shouldSuppressOverlayInEtaUi(
                handoffSource = AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
                etaUiInForeground = true,
                virtualDisplayActive = true,
                virtualDisplayTopCapsuleEnabled = true,
            ),
        )
    }
}
